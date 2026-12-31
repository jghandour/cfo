package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import lombok.Value;

public interface RrspRules {

    TablesUsed tablesUsed();

    /**
     * The years whose spousal premiums a payment in the year may attribute, ascending: the year and the two before (s.
     * 146(8.3)(a), 146.3(5.1)).
     */
    List<Year> spousalPremiumYears(Year year);

    /**
     * Past the deduction limit untaxed (s. 204.2(1.1) C), for a year after the one the individual attained {@link
     * #overContributionBufferAge()}.
     */
    Money overContributionBuffer();

    /** The age to have attained in a preceding year for the buffer (s. 204.2(1.1) C). */
    int overContributionBufferAge();

    /** s. 204.1(2.1). */
    Rate overContributionTaxPerMonthRate();

    /** E of s. 204.2(1.1) is at most this (s. 204.2(1.5)(a)). */
    Money transitionalAmountMaximum();

    /** E is only for someone who attained {@link #overContributionBufferAge()} before this year. */
    Year transitionalAmountBufferAgeBefore();

    /** s. 146(2)(b.4): the last year an RRSP may mature; a conversion is that year's December 31 at the latest. */
    int latestConversionAge();

    /**
     * Federal tax withheld on a lump sum (or a RRIF withdrawal above the minimum): one rate for the whole amount, by
     * its size (Reg. 103(4)). The province's part is its own ({@link LumpSumWithholding}).
     */
    Rate withholdingRate(Money amount);

    /** Each tier's upper limit, ascending. */
    List<Money> withholdingTierLimits();

    Rate earnedIncomeRate();

    /** s. 146(5)(a): a premium paid within this many days after the year's end is deductible for the year. */
    int premiumDaysAfterYearEnd();

    /** Beyond the published years, the last one grown with wages. */
    Money dollarLimit(Year year, InflationIndex wages);

    /** The first year an RRSP dollar limit is stored for: an earlier year's is refused, never read from a later one. */
    Year firstDollarLimitYear();

    /**
     * The year's earned income past which next year's new room is the dollar limit (s. 146(1) "RRSP deduction limit"
     * B: the lesser of next year's RRSP dollar limit and 18% of the year's earned income).
     */
    Money earnedIncomeForDollarLimit(Year year, InflationIndex wages);

    HomeBuyersPlan homeBuyersPlan();

    LifelongLearningPlan lifelongLearningPlan();

    /** s. 146.01's figures. */
    @Value
    @Builder
    class HomeBuyersPlan {

        /**
         * s. 146.01(1) "regular eligible amount" (h), "supplemental eligible amount" (g), Reg. 104(3)(e): each limit
         * from its first day, in order (the amending acts' application rules), the first (2009's) before any year the
         * calculator takes.
         */
        List<MaxWithdrawal> maxWithdrawals;

        /** The limit for an amount received on the day. */
        Money maxWithdrawal(LocalDate day) {
            Money limit = maxWithdrawals.getFirst().getAmount();
            for (var m : maxWithdrawals) {
                if (!m.getFrom().isAfter(day)) {
                    limit = m.getAmount();
                }
            }
            return limit;
        }

        /** s. 146.01(4): 15 − D, D at most 14. */
        int repaymentYears;

        /** s. 146.01(1) "completion date" (c): October 1 of the year after the amount's. */
        MonthDay completionDay;

        /** s. 146.01(1) "regular eligible amount" (d): not acquired more than these days before the withdrawal. */
        int acquiredBeforeDays;

        /** s. 146.01(5)(b), 146.02(5)(b): the designations of payments not later than these days after a departure. */
        int departureRepaymentDays;

        /** The completion date of an amount received in the year (s. 146.01(1) "completion date" (c)). */
        LocalDate completionDateFor(Year received) {
            return completionDay.atYear(received.plusYears(1).getValue());
        }

        /** s. 146.01(4.1), (4.2). */
        Deferral deferred;
    }

    @Value
    @Builder
    class MaxWithdrawal {
        LocalDate from;
        Money amount;
    }

    /** s. 146.01(4.1), (4.2): completion dates in these years start the repayment years these years later. */
    @Value
    @Builder
    class Deferral {
        Year completionFrom;
        Year completionTo;
        int years;
    }

    /** s. 146.02's figures, the calendar years counted within the participation period from 1. */
    @Value
    @Builder
    class LifelongLearningPlan {

        /** s. 146.02(1) "eligible amount" (c); Reg. 104.1(1)(c). */
        Money maxPerYear;

        /** s. 146.02(1) "eligible amount" (d); Reg. 104.1(1)(d). */
        Money maxTotal;

        /** s. 146.02(4): 10 − D, D at most 9. */
        int repaymentYears;

        /** s. 146.02(5)(b): the designations of payments not later than these days after a departure. */
        int departureRepaymentDays;

        /** s. 146.02(1) "repayment period" (a)(i): the first year it may begin. */
        int earliestRepaymentYearOfPeriod;

        /** s. 146.02(1) "repayment period" (a)(iii): the last year a student test may begin it. */
        int latestStudentTestedYearOfPeriod;

        /** s. 146.02(1) "repayment period" (a)(iv). */
        int latestRepaymentYearOfPeriod;

        /** s. 146.02(1) "eligible amount" (i)(ii): none after January of this year. */
        int lastWithdrawalYearOfPeriod;
    }
}
