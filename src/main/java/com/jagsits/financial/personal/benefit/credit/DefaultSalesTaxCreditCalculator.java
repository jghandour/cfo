package com.jagsits.financial.personal.benefit.credit;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.credit.ProvincialSalesTaxCredit.BenefitCredits;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Child;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Refunded;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.CreditMonth;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.GroceriesPayment;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.Overpaid;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.PaidTo;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.ProvincialCredit;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultSalesTaxCreditCalculator implements SalesTaxCreditCalculator {

    /**
     * The months specified for a taxation year (ITA s. 122.5(4), (4.5)): a quarter of the year's amount in each.
     */
    private static final Set<Month> SPECIFIED_MONTHS = Set.of(Month.JULY, Month.OCTOBER, Month.JANUARY, Month.APRIL);

    private final TablesByYear tablesUsed = new TablesByYear();

    private static final SortedMap<YearMonth, WorkingMoney> NONE = new TreeMap<>();

    private final IndexedByYear<GroceriesBenefitTables> federal;
    private final ByProvince<ProvincialSalesTaxCredit> provinces;

    private final BenefitPaymentDates paymentDates;
    private final String engineVersion;

    @Override
    public TablesUsed tablesUsed(Year benefitYear) {
        return tablesUsed.get(benefitYear, federal::used, provinces.all(), ProvincialSalesTaxCredit::tablesUsed);
    }

    @Override
    public SalesTaxCreditsResponse calculate(SalesTaxCreditsRequest request) {
        var inflation = prices(request);
        var year = households(request, inflation);
        var others = provinces.get(request.getIndividual().getProvince()).benefitCredits(request, inflation);
        var individualsMonths = new ArrayList<Household>(year.size());
        for (int i = 0; i < year.size(); i++) {
            var h = year.get(i);
            if (isIndividuals(request, h, others)) {
                individualsMonths.add(h);
            }
        }
        var quarters = groceriesBenefitPaid(request, individualsMonths, inflation);
        var additional = additionalPayment(request, individualsMonths, quarters, inflation);
        SortedMap<YearMonth, WorkingMoney> groceries;
        if (additional.isEmpty()) {
            groceries = quarters;
        } else {
            groceries = new TreeMap<>(quarters);
            additional.forEach((month, amount) -> groceries.merge(month, amount, WorkingMoney::plus));
        }
        var provincial = provincialBenefitPaid(request, year, others);
        var payments = Payments.builder()
                .groceriesAndEssentials(payments(groceries, 1))
                .provincialBenefit(payments(provincial.getOrDefault(PaidTo.INDIVIDUAL, NONE), 12))
                .provincialBenefitToSpouse(payments(provincial.getOrDefault(PaidTo.SPOUSE, NONE), 12))
                .build();
        return response(
                request,
                individualsMonths,
                GroceriesAmounts.builder()
                        .total(groceries)
                        .additional(additional)
                        .build(),
                provincial,
                payments,
                others);
    }

    /**
     * Each month's payment of amounts held as {@code times} times themselves: the running total at the cent less what
     * the months before paid, so a year's payments add up to its total at the cent (a convention, the owner's,
     * 2026-11-19: docs/model/sales-tax-credits.md).
     */
    private static SortedMap<YearMonth, Money> payments(SortedMap<YearMonth, WorkingMoney> amounts, int times) {
        var payments = new TreeMap<YearMonth, Money>();
        WorkingMoney total = WorkingMoney.ZERO;
        Money paid = Money.ZERO;
        for (var amount : amounts.entrySet()) {
            total = total.plus(amount.getValue());
            Money owed = cents(total.dividedBy(times));
            payments.put(amount.getKey(), owed.minus(paid));
            paid = owed;
        }
        return payments;
    }

    /**
     * The individual's months: those they are alive at the beginning of, and those after their death in which a credit
     * of the province's benefit is still theirs: an entitlement, however small, makes the month theirs (a question of
     * law, not of what a row shows), its amounts written to the cent.
     */
    private static boolean isIndividuals(SalesTaxCreditsRequest request, Household household, BenefitCredits others) {
        return isAlive(request.getIndividual(), household.month())
                || others.forMonth(household.month())
                        .getOrDefault(PaidTo.INDIVIDUAL, WorkingMoney.ZERO)
                        .isGreaterThan(WorkingMoney.ZERO);
    }

    /**
     * The benefit year's months, each with its household and credits. The response is the individual's months, those
     * they are alive at the beginning of (one who died before a month is neither eligible individual nor qualified
     * relation in it, ITA s. 122.5(2)(a)); a designated spouse's 12 months of the province's credit go on after the
     * individual's death, as what is paid at once is their total.
     */
    private List<Household> households(SalesTaxCreditsRequest request, InflationIndex inflation) {
        var credits = new HashMap<Annual, Credits>(4);
        var months = request.getBenefitYear().months();
        var year = new ArrayList<Household>(months.size());
        for (int i = 0; i < months.size(); i++) {
            year.add(household(request, months.get(i), inflation, credits));
        }
        return year;
    }

    private Household household(
            SalesTaxCreditsRequest request, YearMonth month, InflationIndex inflation, Map<Annual, Credits> credits) {
        BenefitYear benefitYear = request.getBenefitYear();
        var individual = request.getIndividual();
        var spouse = qualifiedRelation(request, month);
        var family =
                family(individual, spouse.orElse(null), request.findSpouse().orElse(null), month, month);
        var own = credits(credits, benefitYear, individual.getProvince(), family, inflation);
        var designated = designatedSpouse(request, month);
        var payee = designated.orElse(individual);
        return Household.builder()
                .month(month)
                .spouse(spouse.isPresent())
                .family(family)
                .credits(own)
                .payee(payee)
                .paidTo(designated.isPresent() ? PaidTo.SPOUSE : PaidTo.INDIVIDUAL)
                .payeeCredits(designated.isEmpty() ? own : designatedCredits(request, payee, month, credits, inflation))
                .build();
    }

    /**
     * The designated spouse's credits, on their own household: the individual is their qualified relation only while
     * alive and not a non-resident at the month's beginning (ITA s. 122.5(1), (2)), and then with the individual's children and income.
     */
    private Credits designatedCredits(
            SalesTaxCreditsRequest request,
            Person spouse,
            YearMonth month,
            Map<Annual, Credits> credits,
            InflationIndex inflation) {
        var individual = request.getIndividual();
        var relation = isQualifiedRelation(request, individual, month) ? individual : null;
        return credits(
                credits,
                request.getBenefitYear(),
                spouse.getProvince(),
                family(/* individual= */ spouse, /* spouse= */ relation, /* other= */ individual, month, month),
                inflation);
    }

    /**
     * The spouse the province designates as its eligible individual (ITA s. 122.5(5) as the province's act applies it),
     * while they are one in the month and the couple haven't separated (nor yet formed, a later union's months the
     * individual's own); else the individual has the credit, if eligible.
     */
    private Optional<Person> designatedSpouse(SalesTaxCreditsRequest request, YearMonth month) {
        var individual = request.getIndividual();
        var province = provinces.get(individual.getProvince());
        return request.findSpouse()
                .filter(s -> request.isSpouseDesignated()
                        ? !province.designatesSpouse(
                                request.getBenefitYear().startYear(), s.getBirthDate(), individual.getBirthDate())
                        : province.designatesSpouse(
                                request.getBenefitYear().startYear(), individual.getBirthDate(), s.getBirthDate()))
                .filter(s -> request.cohabitsAtTheBeginningOf(month)
                        && isAlive(s, month)
                        && recipient(s).isResidentIn(province.province(), month)
                        && recipient(s).isEligible(month));
    }

    /**
     * Each specified month's Canada Groceries and Essentials Benefit (s. 122.5(3.005)): a quarter of the year's amount
     * on the month's household to an eligible individual in relation to it; but from the first month whose amount is
     * under $50 and the later months' reasonably expected to be too, those expected are paid with it (s. 122.5(3.1),
     * (3.2)), and a later month pays only what it has over what was expected of it.
     */
    private SortedMap<YearMonth, WorkingMoney> groceriesBenefitPaid(
            SalesTaxCreditsRequest request, List<Household> year, InflationIndex inflation) {
        var paid = new TreeMap<YearMonth, WorkingMoney>();
        Map<YearMonth, WorkingMoney> expected = null;
        WorkingMoney small = null;
        for (int i = 0; i < year.size(); i++) {
            var household = year.get(i);
            YearMonth month = household.month();
            if (!SPECIFIED_MONTHS.contains(month.getMonth())) {
                continue;
            }
            boolean claims = claimsFederal(request, month);
            WorkingMoney quarter =
                    claims ? household.credits().groceriesAndEssentials().dividedBy(4) : WorkingMoney.ZERO;
            if (expected != null) {
                paid.put(
                        month,
                        quarter.minus(expected.getOrDefault(month, WorkingMoney.ZERO))
                                .atLeastZero());
                continue;
            }
            if (claims && quarter.toMoney(Precision.CENTS, RoundingMode.HALF_UP).isPositive()) {
                if (small == null) {
                    small = smallQuarter(request, inflation).toWorking();
                }
                if (quarter.isLessThan(small)) {
                    var later = expectedQuarters(request, month, inflation);
                    boolean allSmall = true;
                    for (var q : later.values()) {
                        if (!q.isLessThan(small)) {
                            allSmall = false;
                            break;
                        }
                    }
                    if (allSmall) {
                        expected = new HashMap<>(later);
                        for (var q : later.values()) {
                            quarter = quarter.plus(q);
                        }
                    }
                }
            }
            paid.put(month, quarter);
        }
        return paid;
    }

    /**
     * ITA s. 122.5(3.004): in the month (4.4) specifies, where the benefit year has it, 0.25 × (A − B) − C on the
     * month's household, C what (3) deems paid in it, nil where negative (s. 257): the month's own quarter, the lesser
     * of it and what {@code quarters} pays in the month. Where an earlier month's advance took the quarter, (3.2) deems
     * it "except for the purpose of this subsection, not to have been paid" (nil, or the excess the month pays); where
     * the month is the advance's own, (3.2), not (3), deems the later quarters paid in it, so C is its own quarter; for a
     * shared-custody parent, half the total of that with and without the children shared, each nil where negative
     * ((3.05)). Paid to the one the federal credit is paid to (s. 122.5(5)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.5(3.004)", name = "Additional deemed payment — January 2026")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.5(3.05)", name = "January 2026 payment — shared-custody parent")
    private SortedMap<YearMonth, WorkingMoney> additionalPayment(
            SalesTaxCreditsRequest request,
            List<Household> year,
            SortedMap<YearMonth, WorkingMoney> quarters,
            InflationIndex inflation) {
        var payment = groceries(request.getBenefitYear().startYear(), inflation).getAdditionalPayment();
        if (payment == null) {
            return NONE;
        }
        var additional = new TreeMap<YearMonth, WorkingMoney>();
        for (var household : year) {
            YearMonth month = household.month();
            if (!month.equals(payment.getMonth())) {
                continue;
            }
            WorkingMoney c = quarters.getOrDefault(month, WorkingMoney.ZERO)
                    .min(household.credits().groceriesAndEssentials().dividedBy(4));
            var family = household.family();
            WorkingMoney amount = claimsFederal(request, month) ? additional(payment, family, c) : WorkingMoney.ZERO;
            if (family.hasSharedCustody() && claimsFederal(request, month)) {
                amount = amount.plus(additional(payment, family.withoutSharedCustody(), c))
                        .dividedBy(2);
            }
            additional.put(month, amount);
        }
        return additional;
    }

    private static WorkingMoney additional(
            GroceriesBenefitTables.AdditionalPayment payment, Family family, WorkingMoney c) {
        return formula(payment.getAmounts(), family)
                .times(payment.getShare())
                .minus(c)
                .atLeastZero();
    }

    /**
     * Whether the federal credit for the month is the individual's: an eligible individual, and not of a couple whose
     * designated one is the spouse while both are eligible and the spouse their qualified relation (s. 122.5(5)).
     */
    private static boolean claimsFederal(SalesTaxCreditsRequest request, YearMonth month) {
        return recipient(request.getIndividual()).isEligible(month)
                && !(request.isSpouseDesignated()
                        && qualifiedRelation(request, month)
                                .filter(s -> recipient(s).isEligible(month))
                                .isPresent());
    }

    /**
     * The quarters of the specified months after {@code month} as reasonably expected at it: its household (the
     * qualified relation, the children then under 19 at the ages they'll be), the recipient still eligible.
     */
    private SortedMap<YearMonth, WorkingMoney> expectedQuarters(
            SalesTaxCreditsRequest request, YearMonth month, InflationIndex inflation) {
        var individual = request.getIndividual();
        var spouse = qualifiedRelation(request, month).orElse(null);
        var expected = new TreeMap<YearMonth, WorkingMoney>();
        for (var later : BenefitYear.of(month).months()) {
            if (later.isAfter(month) && SPECIFIED_MONTHS.contains(later.getMonth())) {
                var family = family(individual, spouse, request.findSpouse().orElse(null), later, month);
                expected.put(
                        later,
                        groceriesBenefit(request.getBenefitYear().startYear(), family, inflation)
                                .dividedBy(4));
            }
        }
        return expected;
    }

    /**
     * What the province's benefit pays each of the couple each month, as twelve times itself: each person's months of
     * all its credits (the sales tax credit's and the others', each to the one who has it), their year paid as the
     * province pays a year; the spouse's left to their own request where the request says the spouse is the couple's
     * designated one.
     */
    private Map<PaidTo, SortedMap<YearMonth, WorkingMoney>> provincialBenefitPaid(
            SalesTaxCreditsRequest request, List<Household> year, BenefitCredits others) {
        var byPayee = new EnumMap<PaidTo, SortedMap<YearMonth, WorkingMoney>>(PaidTo.class);
        for (var household : year) {
            YearMonth month = household.month();
            var province = provinces.get(household.payee().getProvince());
            byPayee.computeIfAbsent(household.paidTo(), _ -> new TreeMap<>())
                    .merge(
                            month,
                            province.forMonth(
                                    month,
                                    household.payeeCredits().provincialSalesTaxCredit(),
                                    recipient(household.payee())),
                            WorkingMoney::plus);
            others.forMonth(month)
                    .forEach((who, credit) -> byPayee.computeIfAbsent(who, _ -> new TreeMap<>())
                            .merge(month, credit, WorkingMoney::plus));
        }
        if (request.isSpouseDesignated()) {
            byPayee.remove(PaidTo.SPOUSE);
        }
        var paid = new EnumMap<PaidTo, SortedMap<YearMonth, WorkingMoney>>(PaidTo.class);
        byPayee.forEach((who, credits) -> {
            var payee = who == PaidTo.INDIVIDUAL ? request.getIndividual() : spouse(request);
            paid.put(who, provinces.get(payee.getProvince()).paid(credits, recipient(payee)));
        });
        return paid;
    }

    private static Person spouse(SalesTaxCreditsRequest request) {
        return request.findSpouse().orElseThrow(() -> new IllegalStateException("No spouse"));
    }

    @Builder(toBuilder = true)
    private record GroceriesAmounts(
            @SharedMutable("transient read-once parameter record")
            Map<YearMonth, WorkingMoney> total,

            @SharedMutable("transient read-once parameter record")
            Map<YearMonth, WorkingMoney> additional) {

        private GroceriesAmounts {
            requireNonNull(total);
            requireNonNull(additional);
        }
    }

    /**
     * The months asked for, and what they pay: the sum of their payments; what is determined for them, against what
     * was refunded, the unrounded credits, the province's totalled as twelve times its months and divided once.
     */
    private SalesTaxCreditsResponse response(
            SalesTaxCreditsRequest request,
            List<Household> year,
            GroceriesAmounts groceries,
            Map<PaidTo, SortedMap<YearMonth, WorkingMoney>> provincial,
            Payments payments,
            BenefitCredits others) {
        var months = new ArrayList<CreditMonth>();
        WorkingMoney groceriesPaid = WorkingMoney.ZERO;
        WorkingMoney provincialTimesTwelve = WorkingMoney.ZERO;
        Money groceriesPayments = Money.ZERO;
        Money provincialPayments = Money.ZERO;
        var tables = TablesUsed.NONE;
        YearMonth july = request.getBenefitYear().firstMonth();
        YearMonth first = request.findFirstMonth().orElse(july);
        YearMonth last = request.findLastMonth().orElse(july.plusMonths(11));
        for (var household : year) {
            if (household.month().isBefore(first) || household.month().isAfter(last)) {
                continue;
            }
            var month = creditMonth(household, payments, groceries.additional(), others);
            months.add(month);
            groceriesPaid = groceriesPaid.plus(groceries.total().getOrDefault(household.month(), WorkingMoney.ZERO));
            provincialTimesTwelve = provincialTimesTwelve.plus(provincialTimesTwelve(provincial, household.month()));
            groceriesPayments =
                    groceriesPayments.plus(month.groceriesAndEssentials().paid());
            provincialPayments = provincialPayments
                    .plus(month.provincialBenefit().paid())
                    .plus(month.provincialBenefit().paidToSpouse());
            tables = tables.plus(month.groceriesAndEssentials().tables())
                    .plus(month.provincialBenefit().tables());
        }
        var paid = SalesTaxCredits.builder()
                .groceriesAndEssentials(groceriesPayments)
                .provincialBenefit(provincialPayments)
                .build();
        var determined = Determined.builder()
                .groceriesAndEssentials(groceriesPaid)
                .provincialBenefit(provincialTimesTwelve.dividedBy(12))
                .build();
        return SalesTaxCreditsResponse.builder()
                .engine(Engine.of(engineVersion, months.isEmpty() ? tables : tables.plus(paymentDates.tablesUsed())))
                .province(request.getIndividual().getProvince())
                .benefitYear(request.getBenefitYear())
                .months(months)
                .paid(paid)
                .overpaid(request.findRefunded()
                        .map(refunded -> overpaid(request, refunded, determined))
                        .orElse(null))
                .build();
    }

    /** ITA s. 160.1(1): the excess of what was refunded over what is now determined; the province's by its rule. */
    private Overpaid overpaid(SalesTaxCreditsRequest request, Refunded refunded, Determined determined) {
        return Overpaid.builder()
                .groceriesAndEssentials(cents(
                        refunded.getGroceriesAndEssentials().toWorking().minus(determined.groceriesAndEssentials())))
                .provincialBenefit(provinces
                        .get(request.getIndividual().getProvince())
                        .repayable(
                                request.getBenefitYear().startYear(),
                                cents(refunded.getProvincialBenefit()
                                        .toWorking()
                                        .minus(determined.provincialBenefit()))))
                .build();
    }

    /** What the months' payments come to before they're paid at the cent. */
    @Builder(toBuilder = true)
    private record Determined(WorkingMoney groceriesAndEssentials, WorkingMoney provincialBenefit) {

        private Determined {
            requireNonNull(groceriesAndEssentials);
            requireNonNull(provincialBenefit);
        }
    }

    /** Each month's payments at the cent, of the months that pay. */
    @Builder(toBuilder = true)
    private record Payments(
            SortedMap<YearMonth, Money> groceriesAndEssentials,
            SortedMap<YearMonth, Money> provincialBenefit,
            SortedMap<YearMonth, Money> provincialBenefitToSpouse) {

        private Payments {
            groceriesAndEssentials = Maps.copyOfSorted(groceriesAndEssentials);
            provincialBenefit = Maps.copyOfSorted(provincialBenefit);
            provincialBenefitToSpouse = Maps.copyOfSorted(provincialBenefitToSpouse);
        }
    }

    private CreditMonth creditMonth(
            Household household, Payments payments, Map<YearMonth, WorkingMoney> additional, BenefitCredits others) {
        YearMonth month = household.month();
        Money groceriesPaid = payments.groceriesAndEssentials().getOrDefault(month, Money.ZERO);
        Money paid = payments.provincialBenefit().getOrDefault(month, Money.ZERO);
        Money paidToSpouse = payments.provincialBenefitToSpouse().getOrDefault(month, Money.ZERO);
        var province = provinces.get(household.payee().getProvince());
        return CreditMonth.builder()
                .month(month)
                .spouse(household.spouse())
                .children(household.family().children())
                .groceriesAndEssentials(GroceriesPayment.builder()
                        .annual(cents(household.credits().groceriesAndEssentials()))
                        .paid(groceriesPaid)
                        .additionalPayment(Optional.ofNullable(additional.get(month))
                                .map(DefaultSalesTaxCreditCalculator::cents)
                                .orElse(null))
                        .paymentDate(
                                groceriesPaid.isPositive() ? paymentDates.groceriesBenefitPaymentDate(month) : null)
                        .tables(household.credits().tables())
                        .build())
                .provincialSalesTaxCredit(ProvincialCredit.builder()
                        .paidTo(household.paidTo())
                        .annual(cents(household.payeeCredits().provincialSalesTaxCredit()))
                        .build())
                .provincialBenefit(others.benefit(
                        month,
                        paid,
                        paidToSpouse,
                        paid.plus(paidToSpouse).isPositive() ? province.paymentDate(month) : null,
                        household.payeeCredits().tables()))
                .build();
    }

    private static WorkingMoney provincialTimesTwelve(
            Map<PaidTo, SortedMap<YearMonth, WorkingMoney>> provincial, YearMonth month) {
        WorkingMoney total = WorkingMoney.ZERO;
        for (var paid : provincial.values()) {
            var amount = paid.get(month);
            if (amount != null) {
                total = total.plus(amount);
            }
        }
        return total;
    }

    /** Half up to the cent: a payment, or a year's amount as shown. */
    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private Credits credits(
            Map<Annual, Credits> credits,
            BenefitYear benefitYear,
            Province province,
            Family family,
            InflationIndex inflation) {
        Year startYear = benefitYear.startYear();
        return credits.computeIfAbsent(
                Annual.builder()
                        .benefitYear(benefitYear)
                        .province(province)
                        .family(family)
                        .build(),
                _ -> Credits.builder()
                        .groceriesAndEssentials(groceriesBenefit(startYear, family, inflation))
                        .provincialSalesTaxCredit(provinces.get(province).annual(startYear, family, inflation))
                        .tables(federal.used(startYear)
                                .plus(provinces.get(province).tablesUsed(startYear, family)))
                        .build());
    }

    /**
     * The year's amount (four times a specified month's, s. 122.5(3.005)), or for a shared-custody parent the average
     * of that with and without the children shared (s. 122.5(3.06)).
     */
    private WorkingMoney groceriesBenefit(Year benefitYear, Family family, InflationIndex inflation) {
        WorkingMoney amount = groceriesBenefitFormula(benefitYear, family, inflation);
        if (!family.hasSharedCustody()) {
            return amount;
        }
        return amount.plus(groceriesBenefitFormula(benefitYear, family.withoutSharedCustody(), inflation))
                .dividedBy(2);
    }

    /**
     * A − B (ITA s. 122.5(3.005), (3) after the increase): the individual's amount, the qualified relation's (or
     * without one, the same for a qualified dependant they could claim as an eligible dependant for the base year),
     * each other qualified dependant's, and without a qualified relation the single supplement (in full with a
     * dependant, else phased in on their own income); less the reduction on adjusted income.
     */
    private WorkingMoney groceriesBenefitFormula(Year benefitYear, Family family, InflationIndex inflation) {
        return formula(groceries(benefitYear, inflation).formula(), family);
    }

    private static WorkingMoney formula(GroceriesBenefitTables.Formula g, Family family) {
        boolean single = !family.spouse();
        boolean eligibleDependant = single && family.hasEligibleDependant();
        WorkingMoney supplement = !single
                ? WorkingMoney.ZERO
                : family.children() > 0
                        ? g.getSingleSupplement().toWorking()
                        : g.getSingleSupplement()
                                .toWorking()
                                .min(family.ownNetIncome()
                                        .minus(g.getSingleSupplementThreshold())
                                        .atLeastZero()
                                        .toWorking()
                                        .times(g.getSingleSupplementRate()));
        return g.getIndividual()
                .plus(family.spouse() || eligibleDependant ? g.getSpouse() : Money.ZERO)
                .plus(g.getChild().times(eligibleDependant ? family.children() - 1 : family.children()))
                .toWorking()
                .plus(supplement)
                .minus(family.adjustedIncome()
                        .minus(g.getThreshold())
                        .atLeastZero()
                        .toWorking()
                        .times(g.getReductionRate()))
                .atLeastZero();
    }

    private Money smallQuarter(SalesTaxCreditsRequest request, InflationIndex inflation) {
        return groceries(request.getBenefitYear().startYear(), inflation).getSmallQuarterlyPayment();
    }

    /**
     * The year's table: through the temporary increase's last year, the published one indexed by every year's factor,
     * the increase's amounts with the rest (ITA s. 117.1(2)(m.1)); after it, the increase taken off.
     */
    private GroceriesBenefitTables groceries(Year benefitYear, InflationIndex inflation) {
        var g = federal.forYear(benefitYear, inflation);
        var increase = g.getIncrease();
        return increase != null && benefitYear.isAfter(increase.getLastYear()) ? g.withoutIncrease() : g;
    }

    /**
     * The spouse who is the individual's qualified relation at the month's beginning: cohabiting with them (s. 122.5(1)
     * "qualified relation"), alive and not a non-resident then (s. 122.5(2)(a), (c)).
     */
    private static Optional<Person> qualifiedRelation(SalesTaxCreditsRequest request, YearMonth month) {
        return request.findSpouse().filter(s -> isQualifiedRelation(request, s, month));
    }

    private static boolean isQualifiedRelation(SalesTaxCreditsRequest request, Person person, YearMonth month) {
        return request.cohabitsAtTheBeginningOf(month)
                && isAlive(person, month)
                && person.isResidentAtTheBeginningOf(month);
    }

    /**
     * The household for {@code month} as known at the beginning of {@code knownAt}: the qualified dependants are the
     * children born before then and under 19 at the month's beginning, the individual's, their qualified relation's,
     * and, the request's {@code other} person having died or left Canada, the children of both listed under them, who
     * stay with the parent that remains; each living with its parent and shared or not as it is at {@code knownAt}'s
     * beginning (a later change isn't foreseen).
     */
    private static Family family(
            Person individual, @Nullable Person spouse, @Nullable Person other, YearMonth month, YearMonth knownAt) {
        var dependants = qualifiedDependants(individual.childrenLivingWith(spouse, other, knownAt), month, knownAt);
        return Family.builder()
                .birthDate(individual.getBirthDate())
                .spouse(spouse != null)
                .dependants(dependants)
                .ownNetIncome(individual.getNetIncome())
                .adjustedIncome(
                        individual.getAdjustedIncome().plus(spouse == null ? Money.ZERO : spouse.getAdjustedIncome()))
                .build();
    }

    /**
     * Those born before {@code knownAt} and "under the age of 19 years" at the month's beginning (ITA s. 122.5(1)
     * "qualified dependant" (c)): still counted in the month of the 19th birthday unless it is the 1st, an age being
     * attained at the start of the birthday (Interpretation Act s. 30); and not one that "died before the specified
     * month" (s. 122.5(2)(a)), a death after {@code knownAt}'s beginning not foreseen.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "122.5(2)",
            name = "Persons not eligible individuals, qualified relations or qualified dependants")
    private static List<Family.Dependant> qualifiedDependants(
            List<Child> children, YearMonth month, YearMonth knownAt) {
        if (children.isEmpty()) {
            return List.of();
        }
        LocalDate start = month.atDay(1);
        LocalDate knownStart = knownAt.atDay(1);
        var result = new ArrayList<Family.Dependant>(children.size());
        for (int i = 0; i < children.size(); i++) {
            var child = children.get(i);
            var birthDate = child.getBirthDate();
            if (knownAt.isAfter(YearMonth.from(birthDate))
                    && birthDate.plusYears(19).isAfter(start)
                    && child.findDied()
                            .filter(died -> died.isBefore(knownStart))
                            .isEmpty()) {
                result.add(Family.Dependant.builder()
                        .sharedCustody(child.isSharedIn(knownAt))
                        .eligibleDependant(child.isEligibleDependant())
                        .build());
            }
        }
        return result.isEmpty() ? List.of() : result;
    }

    private static Recipient recipient(Person person) {
        return Recipient.builder().person(person).build();
    }

    private static boolean isAlive(Person person, YearMonth month) {
        return person.isAliveAt(month.atDay(1));
    }

    private static InflationIndex prices(SalesTaxCreditsRequest request) {
        return request.findPrices()
                .map(InflationIndexRequest::index)
                .orElseGet(() -> InflationIndex.of(request.getBenefitYear().startYear(), request.getInflationRate()));
    }

    @Builder(toBuilder = true)
    private record Household(
            YearMonth month,
            boolean spouse,
            Family family,
            Credits credits,
            Person payee,
            PaidTo paidTo,
            Credits payeeCredits) {

        private Household {
            requireNonNull(month);
            requireNonNull(family);
            requireNonNull(credits);
            requireNonNull(payee);
            requireNonNull(paidTo);
            requireNonNull(payeeCredits);
        }
    }

    @Builder(toBuilder = true)
    private record Annual(BenefitYear benefitYear, Province province, Family family) {

        private Annual {
            requireNonNull(benefitYear);
            requireNonNull(province);
            requireNonNull(family);
        }
    }

    @Builder(toBuilder = true)
    private record Credits(
            WorkingMoney groceriesAndEssentials, WorkingMoney provincialSalesTaxCredit, TablesUsed tables) {

        private Credits {
            requireNonNull(groceriesAndEssentials);
            requireNonNull(provincialSalesTaxCredit);
            requireNonNull(tables);
        }
    }
}
