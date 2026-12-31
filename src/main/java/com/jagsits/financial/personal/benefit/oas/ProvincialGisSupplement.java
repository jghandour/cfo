package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.AbstractMoney;
import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;

/**
 * A province's top-up for a GIS recipient, paid with the GIS on the income it counted.
 * Another province is another implementation, a bean of the province's own config; the projection
 * picks by the recipient's province.
 */
public interface ProvincialGisSupplement {

    Province province();

    /**
     * A month's top-up on the income the GIS counted (the person's, or with a spouse the couple's combined), in the
     * GIS's case, with a spouse receiving the OAS pension who is or isn't entitled to the top-up; {@code maximumPension}
     * is the month's maximum OAS pension for the recipient (with the increase from 75). Each province's Act says which
     * of {@code income}'s two it reads.
     */
    Money monthly(
            YearMonth month,
            Income income,
            GisCase gisCase,
            boolean spouseReceivesSupplement,
            Money maximumPension,
            InflationIndex inflation);

    Money maximumMonthly(YearMonth month, InflationIndex inflation);

    /**
     * The day of the month the province's Act tests the recipient's residence on: none is paid for the month where
     * they don't reside in Canada that day.
     */
    LocalDate residenceDay(YearMonth month);

    /**
     * The province's own statement of estimated income for the payment period, worked out on its Act's terms: none where
     * its Act gives none for the event.
     */
    Optional<InPlace> estimate(BenefitYear period, GisRequest.ProvincialEstimatedIncome statement);

    /**
     * The province's own statement of estimated income a person could file for the payment period after an event, its
     * figures from what the person's calendar years hold: none where the province's Act gives none for the event, or
     * none for the event's kind (a loss of a pension it doesn't count).
     *
     * @param month the event's month (OAS Regulations s. 13)
     * @param years each calendar year the statement may read, after the event; empty for one not known
     */
    Optional<GisRequest.ProvincialEstimatedIncome> statement(
            BenefitYear period,
            GisRequest.EstimatedIncome.Event event,
            YearMonth month,
            Function<Year, Optional<EstimatedYear>> years);

    /**
     * What the province's Act does with the top-up paid on the income an earlier determination showed, once the base
     * year's income is determined: for each period its Act adjusts by, what it pays, what it recovers out of the top-up
     * paid after, and the last month whose payment the recovery may begin with.
     *
     * @param paid the top-up paid each month on the shown income
     * @param onActual what it would have paid each of those months on the applicant's own actual income
     * @param actual the applicant's own actual income against the shown
     */
    List<Adjustment> adjustments(Map<YearMonth, Money> paid, Map<YearMonth, Money> onActual, ActualIncome actual);

    /**
     * Whether a recovery of the top-up, once something of it has been withheld by the last month it may begin with,
     * may go on out of the top-up paid after that month.
     */
    boolean recoveryContinuesOnceBegun();

    /** The applicant's own income for the base calendar year as determined, against the income shown. */
    enum ActualIncome {
        ABOVE_SHOWN,
        BELOW_SHOWN,
        AS_SHOWN;

        public static <T extends AbstractMoney<T>> ActualIncome of(T actual, T shown) {
            int compared = actual.compareTo(shown);
            return compared > 0 ? ABOVE_SHOWN : compared < 0 ? BELOW_SHOWN : AS_SHOWN;
        }
    }

    /**
     * A province's adjustment of the top-up paid on a statement of estimated income.
     *
     * @param firstDeductionBy the last month out of whose top-up the recovery may begin to be taken; whether it goes on
     *     after once begun is {@link #recoveryContinuesOnceBegun}
     */
    @Builder(toBuilder = true)
    record Adjustment(
            @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "adjustments")
            Money payment,

            @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "adjustments")
            Money recovery,

            YearMonth firstDeductionBy) {
        public Adjustment {
            requireNonNull(payment);
            requireNonNull(recovery);
            requireNonNull(firstDeductionBy);
        }
    }

    /**
     * A calendar year's income as a person expects or had it, for a statement of estimated income; each list is its
     * twelve months, January first.
     *
     * @param asThough the year's return as though without the office or employment that ceased and without CPP
     *     benefits and U.S. social security benefits: its net income so, its employment income, EI premiums and CPP contributions those of every office
     *     or employment but the one that ceased, its OAS pension and net federal supplements those its net income holds
     *     (none on a return worked again without them). The statement works the year's employment and other income
     *     from it as OAS Act s. 2 "income" counts them, the other income below nil where the year's deductions are more
     *     than the rest
     * @param oasBenefits the OAS pension, the GIS and the Allowances received in each month
     * @param provincialSupplements the province's top-up to the GIS received in each month
     * @param cppBenefits CPP benefits, but the death benefit, received in each month
     * @param cppSurvivorAndDisabilityPensions of those, the survivor's and disability pensions
     * @param usSocialSecurityBenefits benefits under the United States' social security legislation received in each
     *     month
     */
    @Builder(toBuilder = true)
    record EstimatedYear(
            YearReturn asThough,
            List<Money> oasBenefits,
            List<Money> provincialSupplements,
            List<Money> cppBenefits,
            List<Money> cppSurvivorAndDisabilityPensions,
            List<Money> usSocialSecurityBenefits) {
        public EstimatedYear {
            requireNonNull(asThough);
            oasBenefits = List.copyOf(oasBenefits);
            provincialSupplements = List.copyOf(provincialSupplements);
            cppBenefits = List.copyOf(cppBenefits);
            cppSurvivorAndDisabilityPensions = List.copyOf(cppSurvivorAndDisabilityPensions);
            usSocialSecurityBenefits = List.copyOf(usSocialSecurityBenefits);
        }

        /** A month's amount fell from the month before's, by more than a negligible amount. */
        public static boolean fell(Money was, Money is) {
            return is.isLessThan(was) && !was.minus(is).isZero();
        }
    }

    /**
     * A calendar year's return as the income for the GIS reads it, and the year it's for, whose factor on the unused
     * dividend tax credit (OAS Act s. 2 "income" (d)) it's worked with.
     */
    @Builder(toBuilder = true)
    record YearReturn(Year year, GisRequest.BaseYearReturn filed) {
        public YearReturn {
            requireNonNull(year);
            requireNonNull(filed);
        }
    }

    /**
     * A province's statement of estimated income as it applies in the payment period: its months from {@code from} take
     * {@code income} in place of the base year's.
     *
     * @param provision the province's Act's provision the event's month falls under
     * @param year the calendar year estimated
     * @param employmentIncome of income, what the employment exemption (OAS Act s. 2 "income" (b.1)) reads
     */
    @Builder(toBuilder = true)
    record Estimate(
            String provision,
            Year year,
            YearMonth from,

            @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "estimate")
            Money income,

            @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "estimate")
            Money employmentIncome) {
        public Estimate {
            requireNonNull(provision);
            requireNonNull(year);
            requireNonNull(from);
            requireNonNull(income);
            requireNonNull(employmentIncome);
        }

        boolean appliesIn(YearMonth month) {
            return !month.isBefore(from);
        }
    }

    /**
     * A province's statement as it applies: what the response shows, each figure at the cent, and its income
     * unrounded (an annualized part the province's Act doesn't round), which takes the base year's income's place from
     * the statement's first month.
     */
    @Builder(toBuilder = true)
    record InPlace(Estimate shown, WorkingMoney income) implements IncomeInPlace {
        public InPlace {
            requireNonNull(shown);
            requireNonNull(income);
        }

        @Override
        public boolean appliesIn(YearMonth month) {
            return shown.appliesIn(month);
        }

        @Override
        public Money shownIncome() {
            return shown.income();
        }

        @Override
        public Money employmentIncome() {
            return shown.employmentIncome();
        }
    }

    /**
     * The income the GIS counted for the month, both ways.
     *
     * @param provincial the base calendar year's own (OAS Act s. 2), or the province's own statement of estimated
     *     income's ({@link #estimate}) where one applies
     * @param counted what the GIS counted: a statement of estimated income's (s. 14) where one applies, else the base
     *     year's
     */
    @Builder(toBuilder = true)
    record Income(WorkingMoney provincial, WorkingMoney counted) {
        public Income {
            requireNonNull(provincial);
            requireNonNull(counted);
        }
    }

    TablesUsed tablesUsed(YearMonth month);
}
