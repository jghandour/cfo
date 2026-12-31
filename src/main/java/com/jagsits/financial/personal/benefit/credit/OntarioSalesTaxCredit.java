package com.jagsits.financial.personal.benefit.credit;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.benefit.payment.PaymentCalendar;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.util.function.SingletonSupplier;

/**
 * The Ontario sales tax credit, paid in the Ontario trillium benefit with the energy and property tax and Northern
 * Ontario energy credits (s. 103.4(1): ITA s. 122.5's adjusted income).
 */
@RequiredArgsConstructor
final class OntarioSalesTaxCredit implements ProvincialSalesTaxCredit {

    private final IndexedByYear<OntarioSalesTaxCreditTables> tables;
    /** reference/benefits/payment-dates/on.json. */
    private final PaymentCalendar trilliumBenefit;

    private final OasRules oas;
    /**
     * The GIS with GAINS, Ontario's top-up to it.
     */
    private final GisCalculator gis;
    /**
     * Each benefit year's with the seniors' income threshold's, combined once.
     */
    private final TablesByYear withSeniorsThreshold = new TablesByYear();

    @Override
    public LocalDate paymentDate(YearMonth month) {
        return trilliumBenefit.paymentDate(month);
    }

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed(Year benefitYear) {
        if (isPublished(benefitYear)) {
            return own(benefitYear);
        }
        return withSeniorsThreshold.get(benefitYear, y -> {
            Year baseYear = BenefitYear.starting(y).baseYear();
            return own(y).plus(oas.tablesUsed(baseYear)).plus(gis.tablesUsed(baseYear));
        });
    }

    @Override
    public TablesUsed tablesUsed(Year benefitYear, Family family) {
        return seniorsThresholdApplies(benefitYear, family) ? tablesUsed(benefitYear) : own(benefitYear);
    }

    /**
     * CRA pays the credit to the senior of a couple when only one is a senior at the end of the base year, the first
     * assessed when both are (its OSTC seniors' income threshold Q&A, questions 2 and 6; s. 103.7 applies ITA s.
     * 122.5(5)'s designation): the federal credit's recipient stands for the first assessed.
     */
    @Override
    public boolean designatesSpouse(Year benefitYear, LocalDate birthDate, LocalDate spouseBirthDate) {
        return isSenior(benefitYear, spouseBirthDate) && !isSenior(benefitYear, birthDate);
    }

    /**
     * s. 103.8(3) a year at a time (twelve times the month's), or for a shared-custody parent the average of that with
     * and without the children shared (s. 103.8(4)).
     */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.8(3)", name = "Ontario sales tax credit")
    public WorkingMoney annual(Year benefitYear, Family family, InflationIndex inflation) {
        WorkingMoney credit = credit(benefitYear, family, inflation);
        if (!family.hasSharedCustody()) {
            return credit;
        }
        return credit.plus(credit(benefitYear, family.withoutSharedCustody(), inflation))
                .dividedBy(2);
    }

    /** s. 103.8(2), ITA s. 122.5(1), (2); the month's credit is s. 103.8(3)'s year ÷ 12, held here as the year. */
    @Override
    public WorkingMoney forMonth(YearMonth month, WorkingMoney annual, Recipient recipient) {
        return recipient.isResidentIn(Province.ON, month) && recipient.isEligible(month) ? annual : WorkingMoney.ZERO;
    }

    /** s. 103.15(2): none of an excess of $2 or less for a year; what was paid short is paid. */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.15(1)", name = "Repayment of amounts")
    public Money repayable(Year benefitYear, Money excess) {
        Money threshold = tables.published().forYear(benefitYear).getRepaymentThreshold();
        return excess.isPositive() && !excess.isGreaterThan(threshold) ? Money.ZERO : excess;
    }

    /**
     * s. 103.3(3.0.1): monthly; a year over $500 at once in its last month if the recipient asked for it in their
     * return (para. 2, (3.1)) and the request wasn't deemed revoked by their death or their ceasing to reside during
     * the year ((3.3): then monthly, each month's in its month); a year over $2 and at most $500 in one payment (para.
     * 3), which O. Reg. 468/11 s. 3 makes $10 where it is under $10, paid in the first month with a credit over half a
     * cent (the administration's "first payment month", docs/model/sales-tax-credits.md's convention); a year of $2 or
     * less is nil (s. 103.3(2)). The year is s. 103.2(2.1)'s sum of the months, each month twelve times itself, so the
     * tests compare twelve times their amounts: nothing rounds a month or the year.
     */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.3(3.0.1)", name = "Payment arrangements")
    public SortedMap<YearMonth, WorkingMoney> paid(SortedMap<YearMonth, WorkingMoney> credits, Recipient recipient) {
        if (credits.isEmpty()) {
            return credits;
        }
        var benefitYear = BenefitYear.of(credits.firstKey());
        var o = tables.published().forYear(benefitYear.startYear());
        WorkingMoney year = credits.values().stream().reduce(WorkingMoney.ZERO, WorkingMoney::plus);
        if (year.isGreaterThan(o.getSmallAnnualAmount().times(12).toWorking())) {
            return recipient.keepsSinglePaymentThrough(benefitYear.months())
                    ? atOnce(credits, benefitYear.months().getLast(), year)
                    : credits;
        }
        if (!year.isGreaterThan(o.getNilAnnualAmount().times(12).toWorking())) {
            return atOnce(credits, credits.firstKey(), WorkingMoney.ZERO);
        }
        var first = credits.entrySet().stream()
                .filter(credit -> credit.getValue()
                        .dividedBy(12)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        .isPositive())
                .findFirst()
                .orElseThrow()
                .getKey();
        return atOnce(
                credits, first, year.max(o.getMinimumSinglePayment().times(12).toWorking()));
    }

    @Override
    @FormLine(
            form = Form.ON_BEN,
            line = "61100",
            name = "Rent paid for a principal residence",
            precision = Precision.CENTS)
    public Money rentPaid(SalesTaxCreditsRequest.Residence residence) {
        return residence.getRent();
    }

    @Override
    @FormLine(
            form = Form.ON_BEN,
            line = "61120",
            name = "Property tax paid for a principal residence",
            precision = Precision.CENTS)
    public Money propertyTaxPaid(SalesTaxCreditsRequest.Residence residence) {
        return residence.getPropertyTax();
    }

    /**
     * The trillium benefit's energy and property tax credit and Northern Ontario energy credit (s. 103.2(2) paras. 2,
     * 3). Where nothing else decides who of a couple has them, they follow this credit's designation: the spouse's
     * where they are its senior, or the couple's designated one unless the individual is. The rent and property tax it
     * works them from are the application's lines 61100 and 61120.
     */
    @Override
    public BenefitCredits benefitCredits(SalesTaxCreditsRequest request, InflationIndex inflation) {
        Year benefitYear = request.getBenefitYear().startYear();
        boolean toSpouse = request.findSpouse()
                .map(spouse -> {
                    LocalDate birthDate = request.getIndividual().getBirthDate();
                    return designatesSpouse(benefitYear, birthDate, spouse.getBirthDate())
                            || (request.isSpouseDesignated()
                                    && !designatesSpouse(benefitYear, spouse.getBirthDate(), birthDate));
                })
                .orElse(false);
        return new OntarioResidenceCredits(
                request,
                tables.forYear(benefitYear, inflation),
                SingletonSupplier.of(() -> seniorsIncomeThreshold(benefitYear, inflation)),
                toSpouse,
                tablesUsed(benefitYear));
    }

    private static SortedMap<YearMonth, WorkingMoney> atOnce(
            SortedMap<YearMonth, WorkingMoney> credits, YearMonth month, WorkingMoney amount) {
        var paid = new TreeMap<YearMonth, WorkingMoney>();
        credits.keySet().forEach(m -> paid.put(m, WorkingMoney.ZERO));
        paid.put(month, amount);
        return paid;
    }

    private WorkingMoney credit(Year benefitYear, Family family, InflationIndex inflation) {
        var o = tables.forYear(benefitYear, inflation);
        boolean single = !family.spouse();
        Money threshold = single && family.children() == 0
                ? o.getSingleThreshold()
                : seniorsThresholdApplies(benefitYear, family)
                        ? o.getFamilyThreshold().max(seniorsIncomeThreshold(benefitYear, inflation))
                        : o.getFamilyThreshold();
        return o.getPerPerson()
                .times(1 + (family.spouse() ? 1 : 0) + family.children())
                .toWorking()
                .minus(family.adjustedIncome()
                        .minus(threshold)
                        .atLeastZero()
                        .toWorking()
                        .times(o.getReductionRate()))
                .atLeastZero();
    }

    private TablesUsed own(Year benefitYear) {
        return tables.used(benefitYear).plus(trilliumBenefit.tablesUsed());
    }

    /**
     * s. 103.8(5): a recipient who is a senior at the end of the base year, with a spouse or a child.
     */
    private boolean seniorsThresholdApplies(Year benefitYear, Family family) {
        return (family.spouse() || family.children() > 0) && isSenior(benefitYear, family.birthDate());
    }

    /** s. 103.4(1). */
    private boolean isSenior(Year benefitYear, LocalDate birthDate) {
        int seniorAge = tables.published().forYear(benefitYear).getSeniorAge();
        return !birthDate
                .plusYears(seniorAge)
                .isAfter(Years.lastDay(BenefitYear.starting(benefitYear).baseYear()));
    }

    /**
     * s. 103.4(1) "seniors' income threshold" for the benefit year's base year: CRA's figure where the year's table has
     * one; else the most paid in the base year to a couple both pensioners, of the OAS pension (from 75, Service
     * Canada's maximum), the GIS and GAINS, month by month, rounded up to the dollar (s. 103.4(2)).
     */
    private Money seniorsIncomeThreshold(Year benefitYear, InflationIndex inflation) {
        if (isPublished(benefitYear)) {
            return tables.published().forYear(benefitYear).getSeniorsIncomeThreshold();
        }
        Map<Year, Money> cache = inflation.tables().of(this, ConcurrentHashMap::new);
        return cache.computeIfAbsent(benefitYear, y -> {
            Year baseYear = BenefitYear.starting(y).baseYear();
            var maximums = gis.calculate(GisRequest.builder()
                    .year(baseYear)
                    .spouse(GisRequest.Spouse.RECEIVES_OAS)
                    .province(Province.ON)
                    .income(Money.ZERO)
                    .prices(InflationIndexRequest.of(inflation))
                    .build());
            Money each = Money.ZERO;
            for (var month : maximums.months()) {
                each = each.plus(oas.fullPensionFrom75(month.month(), inflation))
                        .plus(month.gis().total())
                        .plus(month.provincialSupplement());
            }
            return each.times(2).roundedTo(Money.DOLLAR, RoundingMode.CEILING);
        });
    }

    private boolean isPublished(Year benefitYear) {
        return tables.published().years().contains(benefitYear);
    }
}
