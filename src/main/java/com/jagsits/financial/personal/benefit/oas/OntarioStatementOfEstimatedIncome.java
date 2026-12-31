package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.RoundingMode;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * GAINS's statement of estimated income in a fiscal year (Ontario Guaranteed Annual Income Act s. 6(2) to (6)), for
 * the event of the OAS Act statement it's filed with: the subsection the event's month falls under, the estimate it
 * deems the base calendar year's income, and the first month it applies to.
 */
final class OntarioStatementOfEstimatedIncome {

    private static final int LAST_MONTHS_OF_THE_PREVIOUS_FISCAL_YEAR = 3;

    private OntarioStatementOfEstimatedIncome() {}

    /** None for a loss of other than private pension income. */
    static Optional<ProvincialGisSupplement.InPlace> in(
            BenefitYear fiscal, GisRequest.ProvincialEstimatedIncome statement) {
        var part = (OntarioEstimatedIncome) statement;
        boolean ceases = part.getEvent().ceases();
        if (!ceases && !part.findPrivatePensionLoss().orElse(false)) {
            return Optional.empty();
        }
        return provision(fiscal, part.getMonth(), ceases).map(provision -> estimate(provision, part));
    }

    /**
     * The statement a person could file for the fiscal year after the event, from the year it estimates: (a) or (i)'s
     * employment and other income (OAS Act s. 2 "income", worked from the year's return as though without the office
     * or employment that ceased and without defined income: its employment income (a)(ii), (iii), and the rest of its
     * income, below nil where its deductions are more than the rest), and the defined income received in the part (b)
     * or (ii) counts, the last months of the year (after a cessation's month, from a loss's: the OAS pension, the GIS
     * and the Allowances, the increment, "a payment similar to a supplement ... under a law of a province", CPP benefits
     * but the death benefit, and private pension income, U.S. social security benefits in the plan); for an event in
     * the base calendar year (s. 6(4)(a), (5)(a)) the year's own as s. 2 "income" counts it, its CPP benefits and U.S.
     * social security benefits (s. 2 (c)(i) leaving out the rest). A pension's loss reaches s. 6(3), (5) only where it
     * is of private pension income, the CPP survivor's or disability pensions (Reg. 874 s. 1(1) "private pension
     * income" (e)) or U.S. social security benefits (its (f), pension payments under another law than the OAS Act, the
     * CPP or a province's) falling that month: none for another.
     */
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "1(1) \"defined income\"",
            name = "Defined income")
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_REGULATION,
            section = "1(1) \"private pension income\"",
            name = "Private pension income")
    static Optional<OntarioEstimatedIncome> filed(
            BenefitYear fiscal,
            GisRequest.EstimatedIncome.Event event,
            YearMonth month,
            Function<Year, Optional<ProvincialGisSupplement.EstimatedYear>> years,
            Function<Year, Factor> unusedCreditFactors) {
        boolean ceases = event.ceases();
        if (!ceases && !privatePensionFell(month, years)) {
            return Optional.empty();
        }
        var provision = provision(fiscal, month, ceases);
        if (provision.isEmpty()) {
            return Optional.empty();
        }
        var estimated = years.apply(provision.get().year());
        if (estimated.isEmpty()) {
            return Optional.empty();
        }
        var year = estimated.get();
        var asThough = year.asThough().filed();
        Money employmentIncome = IncomeForTheGis.employmentIncome(asThough);
        Money income = IncomeForTheGis.income(
                asThough, unusedCreditFactors.apply(year.asThough().year()));
        var statement = OntarioEstimatedIncome.builder()
                .event(event)
                .month(month)
                .employmentIncome(employmentIncome)
                .otherIncome(income.minus(employmentIncome))
                .definedIncome(definedIncomeReceived(provision.get(), year));
        if (!ceases) {
            statement.privatePensionLoss(true);
        }
        return Optional.of(statement.build());
    }

    private static Money definedIncomeReceived(Provision provision, ProvincialGisSupplement.EstimatedYear year) {
        OptionalInt months = provision.findMonthsCounted();
        if (months.isEmpty()) {
            return Money.sum(year.cppBenefits()).plus(Money.sum(year.usSocialSecurityBenefits()));
        }
        int first = 12 - months.getAsInt();
        return Money.sum(year.oasBenefits().subList(first, 12))
                .plus(Money.sum(year.provincialSupplements().subList(first, 12)))
                .plus(Money.sum(year.cppBenefits().subList(first, 12)))
                .plus(Money.sum(year.usSocialSecurityBenefits().subList(first, 12)));
    }

    private static boolean privatePensionFell(
            YearMonth month, Function<Year, Optional<ProvincialGisSupplement.EstimatedYear>> years) {
        YearMonth before = month.minusMonths(1);
        var now = years.apply(Year.from(month)).map(y -> privatePension(y, month));
        var then = years.apply(Year.from(before)).map(y -> privatePension(y, before));
        return now.isPresent() && then.isPresent() && ProvincialGisSupplement.EstimatedYear.fell(then.get(), now.get());
    }

    private static Money privatePension(ProvincialGisSupplement.EstimatedYear year, YearMonth month) {
        int m = month.getMonthValue() - 1;
        return year.cppSurvivorAndDisabilityPensions()
                .get(m)
                .plus(year.usSocialSecurityBenefits().get(m));
    }

    /** s. 6(2) to (5)'s windows: the fiscal year, the base calendar year, the previous fiscal year's last three months. */
    static boolean isFor(BenefitYear fiscal, YearMonth event) {
        return provision(fiscal, event, true).isPresent();
    }

    /**
     * The estimate: (a) or (i), the year's employment and other income, plus (b) or (ii)'s defined income; for an event
     * in the base calendar year the year's whole income, its defined income with the rest.
     */
    private static ProvincialGisSupplement.InPlace estimate(Provision provision, OntarioEstimatedIncome part) {
        WorkingMoney income = part.getEmploymentIncome()
                .plus(part.getOtherIncome())
                .toWorking()
                .plus(definedIncome(provision, part.getDefinedIncome()));
        var shown = ProvincialGisSupplement.Estimate.builder()
                .provision(provision.provision())
                .year(provision.year())
                .from(provision.from())
                .income(income.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .employmentIncome(part.getEmploymentIncome())
                .build();
        return ProvincialGisSupplement.InPlace.builder()
                .shown(shown)
                .income(income)
                .build();
    }

    /**
     * "divided by the number of months in that part of that calendar year and multiplied by twelve"; a December
     * cessation's part after the month is empty, so nothing is received in it.
     */
    private static WorkingMoney definedIncome(Provision provision, Money received) {
        OptionalInt months = provision.findMonthsCounted();
        if (months.isEmpty()) {
            return received.toWorking();
        }
        if (months.getAsInt() == 0) {
            return WorkingMoney.ZERO;
        }
        return received.toWorking().times(12).dividedBy(months.getAsInt());
    }

    private static Optional<Provision> provision(BenefitYear fiscal, YearMonth event, boolean ceases) {
        if (BenefitYear.of(event).equals(fiscal)) {
            return Optional.of(ceases ? cessationInTheYear(event) : lossInTheYear(event));
        }
        if (Year.from(event).equals(fiscal.baseYear())) {
            return Optional.of(inTheBaseYear(fiscal, ceases));
        }
        if (!event.isBefore(fiscal.firstMonth().minusMonths(LAST_MONTHS_OF_THE_PREVIOUS_FISCAL_YEAR))
                && event.isBefore(fiscal.firstMonth())) {
            return Optional.of(inThePreviousYearsLastMonths(fiscal, event, ceases));
        }
        return Optional.empty();
    }

    /** s. 6(2): the cessation's calendar year, defined income after its month; from the month after (s. 6(6)(a)). */
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "6(2)",
            name = "Estimated income after a cessation in the fiscal year")
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "6(6)",
            name = "Months an estimate of income applies to")
    private static Provision cessationInTheYear(YearMonth event) {
        return Provision.builder()
                .provision("6(2)")
                .year(Year.from(event))
                .from(event.plusMonths(1))
                .monthsCounted(monthsAfter(event))
                .build();
    }

    /** s. 6(3): the loss's calendar year, defined income from its month; from that month (s. 6(6)(b)). */
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "6(3)",
            name = "Estimated income after a loss of pension income in the fiscal year")
    private static Provision lossInTheYear(YearMonth event) {
        return Provision.builder()
                .provision("6(3)")
                .year(Year.from(event))
                .from(event)
                .monthsCounted(monthsAfter(event) + 1)
                .build();
    }

    /** s. 6(4)(a), (5)(a): the calendar year ending in the fiscal year, its whole income; from the year's start. */
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "6(4)(a)",
            name = "Estimated income after a cessation in the base calendar year")
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "6(5)(a)",
            name = "Estimated income after a loss of pension income in the base calendar year")
    private static Provision inTheBaseYear(BenefitYear fiscal, boolean ceases) {
        return Provision.builder()
                .provision(ceases ? "6(4)(a)" : "6(5)(a)")
                .year(fiscal.startYear())
                .from(fiscal.firstMonth())
                .build();
    }

    /**
     * s. 6(4)(b), (5)(b): an event from April to June before the fiscal year, the calendar year ending in it, defined
     * income after a cessation's month or from a loss's; from the year's start.
     */
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "6(4)(b)",
            name = "Estimated income after a cessation in the previous fiscal year's last three months")
    @Statute(
            act = Act.ONTARIO_GUARANTEED_ANNUAL_INCOME_ACT,
            section = "6(5)(b)",
            name = "Estimated income after a loss of pension income in the previous fiscal year's last three months")
    private static Provision inThePreviousYearsLastMonths(BenefitYear fiscal, YearMonth event, boolean ceases) {
        return Provision.builder()
                .provision(ceases ? "6(4)(b)" : "6(5)(b)")
                .year(fiscal.startYear())
                .from(fiscal.firstMonth())
                .monthsCounted(ceases ? monthsAfter(event) : monthsAfter(event) + 1)
                .build();
    }

    private static int monthsAfter(YearMonth event) {
        return Month.DECEMBER.getValue() - event.getMonthValue();
    }

    /** @param monthsCounted the months (b) or (ii) divides by; none where the year's whole income is deemed */
    @Builder(toBuilder = true)
    private record Provision(
            String provision,
            Year year,
            YearMonth from,
            @Nullable Integer monthsCounted) {
        Provision {
            requireNonNull(provision);
            requireNonNull(year);
            requireNonNull(from);
        }

        OptionalInt findMonthsCounted() {
            return monthsCounted == null ? OptionalInt.empty() : OptionalInt.of(monthsCounted);
        }
    }
}
