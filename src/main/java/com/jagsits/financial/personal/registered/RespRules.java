package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.NavigableSet;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public interface RespRules {

    /**
     * The years a request may be for: from the year after the first stored thresholds, as a year carries the learning
     * bond of the benefit year begun the July before (a birth from January to May: CESA s. 6(2)(a)).
     */
    NavigableSet<Year> publishedYears();

    /** The first year whose thresholds are stored: a benefit year begun before it isn't worked. */
    Year firstStoredThresholds();

    @Statute(
            act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
            section = "4(1)(d)",
            name = "Contributions within the RESP lifetime limit")
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.9(1)", name = "RESP lifetime limit")
    Money lifetimeContributionLimit();

    Rate basicCesgRate();

    Money annualBasicCesgRoom();

    Money annualBasicCesgMax();

    Money lifetimeCesgMax();

    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(1)", name = "CES grants")
    int cesgMaxAgeAtPrevYearEnd();

    /** CESR s. 4(1)(c): the ages attained in the year that hold a contribution's grant to (i) or (ii). */
    List<Integer> age16And17Ages();

    Money age16And17MinCumulative();

    Money age16And17MinAnnual();

    int age16And17MinYears();

    Rate additionalCesgTier1Rate();

    Money additionalCesgTier1Max();

    Rate additionalCesgTier2Rate();

    Money additionalCesgTier2Max();

    Money clbFirstYearAmount();

    Money clbSubsequentYearAmount();

    Money clbLifetimeMax();

    int clbMaxAgeAtBenefitYearStart();

    int clbMaxApplicationAge();

    Year clbFirstEligibleBirthYear();

    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(5)", name = "Additional payment for administration")
    Money clbAdminFee();

    /**
     * s. 146.1(2)(g.1)(ii)(A)(II) as it reads on the day: a full-time student's educational assistance payments in the
     * 12-month period that ends at a payment on the day, at most this until they have been enrolled 13 consecutive weeks
     * in it.
     */
    Money eapTwelveMonthLimit(LocalDate day);

    /**
     * s. 146.1(2)(g.1)(ii)(B) as it reads on the day: a part-time student's educational assistance payments in the
     * 13-week period ending at a payment on the day.
     */
    Money eapThirteenWeekLimit(LocalDate day);

    /** s. 146.1(2)(g.1)(i)(B): a specified educational program's payment is to a beneficiary this age or older. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(g.1)", name = "Educational assistance payment conditions")
    int eapSpecifiedProgramMinAge();

    /**
     * s. 146.1(2)(g.1)(ii)'s limit, as the paragraph reads on the payment's day, on the payments of the period ending at
     * it: the 12 months' for a qualifying program not yet enrolled 13 consecutive weeks ((A)(II)), the 13 weeks' for a
     * specified one ((B)), the greater amount approved where given; empty: none once enrolled the 13 weeks ((A)(I)).
     */
    default Optional<Money> eapLimit(
            LocalDate day,
            RespCalculator.RespRequest.EducationalProgram program,
            boolean thirteenWeeks,
            @Nullable Money approved) {
        if (program == RespCalculator.RespRequest.EducationalProgram.QUALIFYING && thirteenWeeks) {
            return Optional.empty();
        }
        Money limit = program == RespCalculator.RespRequest.EducationalProgram.SPECIFIED
                ? eapThirteenWeekLimit(day)
                : eapTwelveMonthLimit(day);
        return Optional.of(approved != null && approved.isGreaterThan(limit) ? approved : limit);
    }

    /**
     * The last day before the period the limit counts a payment's in: the period that "ends at that time" holds the
     * same date 13 weeks or a year before (Interpretation Act s. 28).
     */
    default LocalDate eapPeriodStartsAfter(LocalDate day, RespCalculator.RespRequest.EducationalProgram program) {
        return (program == RespCalculator.RespRequest.EducationalProgram.SPECIFIED
                        ? day.minusWeeks(13)
                        : day.minusYears(1))
                .minusDays(1);
    }

    /** Whether a payment on the day may be made to the beneficiary in the program ((i)(B)). */
    default boolean eapAgeReached(
            LocalDate birthDate, LocalDate day, RespCalculator.RespRequest.EducationalProgram program) {
        return program != RespCalculator.RespRequest.EducationalProgram.SPECIFIED
                || !birthDate.plusYears(eapSpecifiedProgramMinAge()).isAfter(day);
    }

    @FormLine(form = Form.T1E_OVP, line = "Area 3 line 4", name = "Rate of tax on RESP excess contributions")
    Rate overContributionTaxPerMonthRate();

    @Statute(
            act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
            section = "11(2)",
            name = "No repayment on a withdrawal of an excess")
    Money noGrantRepaymentExcessCap();

    @FormLine(form = Form.T1172, line = "9", name = "Rate of the additional tax on AIPs")
    @FormLine(form = Form.T1172, line = "12", name = "Rate of the additional tax on AIPs (Part B)")
    Rate aipAdditionalTaxRate();

    @FormLine(
            form = Form.T1172,
            line = "4",
            name = "Maximum lifetime RRSP contribution limit",
            precision = Precision.CENTS)
    Money aipRrspRolloverLifetimeMax();

    /** s. 146.1(2)(d.1)(iii)(A): an accumulated income payment is after this year following the plan's entry into. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(d.1)", name = "Accumulated income payment conditions")
    int aipYearsAfterOpening();

    /** s. 146.1(2)(d.1)(iii)(A): the age each beneficiary attained before an accumulated income payment. */
    int aipMinAge();

    @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(h)", name = "Contribution period")
    int contributionPeriodYears(boolean specifiedPlan);

    int terminationYears(boolean specifiedPlan);

    /** CESA s. 2(1) "first threshold": ITA s. 117(2)(a)'s amount, as adjusted for the year. */
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "2(1) \"first threshold\"", name = "First threshold")
    Money firstThreshold(Year year, InflationIndex prices);

    /** CESA s. 2(1) "second threshold": ITA s. 117(2)(b)'s amount, as adjusted for the year. */
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "2(1) \"second threshold\"", name = "Second threshold")
    Money secondThreshold(Year year, InflationIndex prices);

    /** CESA s. 6(2.1)'s figures for a benefit year beginning in {@code year} (s. 6(2.3)). */
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(2.1)", name = "Larger family’s threshold")
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(2.2)", name = "Annual adjustment")
    @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(2.3)", name = "Adjustment for a benefit year")
    ClbFormula clbFormula(Year year, InflationIndex prices);

    /**
     * CESA s. 6(2.1): A + [(B + C + (D × E))/Y], A being F − (B/{@code bDivisor}); B, C and D adjusted as ITA s. 117.1
     * sets out for each year after 2016 (s. 6(2.2)).
     */
    @Builder
    record ClbFormula(Money b, Money c, Money d, Rate bDivisor, Rate y) {}

    TablesUsed tablesUsed(Year year);
}
