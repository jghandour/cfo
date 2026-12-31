package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.payroll.PayrollCalculator.PayPeriodDeductions;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public interface PayPeriodCalculator extends Calculator {

    /**
     * The months of the request's year CPP is deducted in (CPP Act ss. 12, 17, 17.1, 19, T4127's PM): its pensionable
     * months, or by the age reached in the year all 12 from 18 to 69 and none otherwise, the year's last in the year CPP
     * starts (the age reached is its start age) and else its first (the year of the 70th birthday, of death or of a
     * CPT30); to the month an election to stop is made in, or from the month after one is revoked in. For a request
     * with its year and age: not validated.
     */
    ContributoryPeriod contributoryMonths(PayPeriodRequest request);

    /**
     * An employee's year of pays from one employer, in order: each pay's deductions with what the pays before it
     * deducted as its year to date (each request's own is ignored). Tax amounts grow with {@code prices}, the CPP and EI
     * maximums with {@code wages}.
     */
    PaidYear payYear(Employment employment, InflationIndex prices, InflationIndex wages);

    /**
     * The year's pays' deductions and what's still recoverable after them.
     *
     * @param notRecovered the earlier payments' CPP and EI not deducted and not recovered whose 12 months end after the
     *                     year: the next year's {@code deductionsNotRecovered}
     * @param worked       each pay as deducted, beside its deductions: the pays given, a lapse's benefit among their
     *                     taxable benefits, then the pays of their own for what lapses after the last
     */
    @Builder(toBuilder = true)
    record PaidYear(
            List<PayPeriodDeductions> pays,
            List<Pay> worked,
            List<PayPeriodRequest.DeductionNotRecovered> notRecovered) {

        public PaidYear {
            pays = List.copyOf(pays);
            worked = List.copyOf(worked);
            notRecovered = List.copyOf(notRecovered);
        }
    }

    /**
     * An employee's year with one employer.
     *
     * @param opening            what the employer paid and deducted this year before the first pay
     * @param contributoryPeriod the employee's CPP months, which the year's maximums are prorated by
     * @param notRecovered       earlier payments' CPP and EI not deducted and not recovered before the first pay
     */
    @Builder(toBuilder = true)
    record Employment(
            PayPeriodRequest.YearToDate opening,
            ContributoryPeriod contributoryPeriod,
            List<PayPeriodRequest.DeductionNotRecovered> notRecovered,
            List<Pay> pays) {

        public Employment {
            requireNonNull(opening);
            requireNonNull(contributoryPeriod);
            notRecovered = List.copyOf(notRecovered);
            pays = List.copyOf(pays);
        }
    }

    /**
     * One of the year's pays.
     *
     * @param payPeriods the pay periods ending in the year on the employer's schedule for the pay (T4127's P; CPP
     *                   Regulations s. 5(6))
     * @param paidOn     the day it's made, or an undated pay's place in the year
     * @param deductionsNotRecoveredBenefit
     *                   of its taxable benefits, what lapsed before it of earlier pays' CPP and EI not deducted: a
     *                   benefit enjoyed once (ITA s. 6(1)(a)), so not in the year's other pays (Income Tax
     *                   Regulations s. 106(1))
     * @param earlierOrdinary the ordinary remuneration of the payments made earlier of its pay period (the same pay
     *                   day's): the pay period's to date, worked with this one as a whole (CPP Regulations s. 5(2)'s A
     *                   and B)
     * @param earlierInPeriod the payments made earlier of its pay period, each as worked: its pay period's to date,
     *                   which Income Tax Regulations s. 106(1)'s expected year holds
     * @param recoveredEnhancedCpp
     *                   the enhanced part (ITA s. 60(e.1)) of an earlier pay's CPP not deducted that it recovers: deducted
     *                   from the payment (Income Tax Regulations s. 100(3)(e)) once, so not in the year's other pays
     * @param own        with a recovery, the pay worked without it: its own deductions, held, as the recovery is
     *                   deducted in addition to them (CPP Act s. 21(4)); null otherwise
     */
    @Builder(toBuilder = true)
    record Pay(
            PayPeriodRequest request,
            int payPeriods,
            LocalDate paidOn,
            Money deductionsNotRecoveredBenefit,
            Money earlierOrdinary,
            List<EarlierPayment> earlierInPeriod,
            Money recoveredEnhancedCpp,
            @Nullable PayPeriodDeductions own) {

        public Pay {
            requireNonNull(request);
            requireNonNull(paidOn);
            requireNonNull(deductionsNotRecoveredBenefit);
            requireNonNull(earlierOrdinary);
            earlierInPeriod = List.copyOf(earlierInPeriod);
            requireNonNull(recoveredEnhancedCpp);
        }

        public static PayBuilder builder() {
            return new PayBuilder()
                    .deductionsNotRecoveredBenefit(Money.ZERO)
                    .earlierOrdinary(Money.ZERO)
                    .earlierInPeriod(List.of())
                    .recoveredEnhancedCpp(Money.ZERO);
        }

        /** The pay day of its pay period (CPP Regulations s. 3): its request's payDay, else the day it's made. */
        LocalDate payDay() {
            return request.findPayDay().orElse(paidOn);
        }
    }

    /**
     * A payment made earlier in a pay's pay period, as it was worked, with the year to date before it and what it
     * deducted.
     */
    @Builder(toBuilder = true)
    record EarlierPayment(Pay pay, PayPeriodRequest.YearToDate before, PayPeriodDeductions deducted) {

        public EarlierPayment {
            requireNonNull(pay);
            requireNonNull(before);
            requireNonNull(deducted);
        }
    }
}
