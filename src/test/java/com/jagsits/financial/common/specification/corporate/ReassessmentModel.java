package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.Builder;

/**
 * What reassessing a year changes of its return as last assessed: each refundable dividend tax on hand at the year's
 * end, the dividend refund from each, the general rate income pool, the Part III.1 tax and the T2's balance (Part I,
 * III.1 and IV and the province's, less the dividend refund; Part III, assessed apart, on no line of it).
 *
 * <p>Sources (read 2026-11-07, src/test/resources/law): ITA s. 129(4) "eligible refundable dividend tax on hand" and
 * "non-eligible refundable dividend tax on hand" ("the amount, if any, by which ... exceeds"), s. 129(1)(a), s. 89(1)
 * "general rate income pool" (A: the pool at the end of the year "before taking into consideration the specified
 * future tax consequences for the year") and "excessive eligible dividend designation" (which reads that pool), s.
 * 185.1(1), s. 248(1) "specified future tax consequence" ((a): a deduction in respect of a loss carried back from a
 * later year, s. 111), s. 152(6)(c).
 *
 * <p>Readings, where the words leave a choice: each RDTOH is the year's as each return has it, so the change is the
 * difference of two amounts each nil at least, never below what was assessed. The pool, the excessive designation and
 * Part III.1 are each return's as {@link GripModel} works them, before the losses carried back to the year (a
 * specified future tax consequence for it), so a reassessment for them changes none of them; the loss year's own pool
 * takes the loss, its B. The balance is what money changes hands on, so each return's is to the cent, half up (the
 * engine's convention, docs/model/corporate-tax.md, Rounding), and the change is the difference of two such.
 */
public final class ReassessmentModel {

    private ReassessmentModel() {}

    /**
     * The year's return as last assessed.
     *
     * @param erdtoh             T2 line 530
     * @param nerdtoh            T2 line 545
     * @param refundFromErdtoh   the dividend refund from the eligible RDTOH, s. 129(1)(a)(i) and (ii)(B)
     * @param refundFromNerdtoh  the dividend refund from the non-eligible RDTOH, s. 129(1)(a)(ii)(A)
     * @param grip               Schedule 53 line 590
     * @param partIII1Tax        Schedule 55 line 190
     * @param balance            what it was assessed to owe for the year, before the instalments: line 770 less the
     *                           dividend refund (784), and its Part III tax (the request's {@code asAssessed.netTax},
     *                           the planner's figure: no form line holds it)
     */
    @Builder(toBuilder = true)
    public record AsAssessed(
            BigDecimal erdtoh,
            BigDecimal nerdtoh,
            BigDecimal refundFromErdtoh,
            BigDecimal refundFromNerdtoh,
            BigDecimal grip,
            BigDecimal partIII1Tax,
            BigDecimal balance,
            BigDecimal excessiveEligibleDividends) {

        public static AsAssessedBuilder builder() {
            return new AsAssessedBuilder().excessiveEligibleDividends(BigDecimal.ZERO);
        }

        @SuppressWarnings("ConstantValue")
        public AsAssessed {
            requireNonNull(erdtoh);
            requireNonNull(nerdtoh);
            requireNonNull(refundFromErdtoh);
            requireNonNull(refundFromNerdtoh);
            requireNonNull(grip);
            requireNonNull(partIII1Tax);
            requireNonNull(balance);
            excessiveEligibleDividends =
                    excessiveEligibleDividends == null ? BigDecimal.ZERO : excessiveEligibleDividends;
        }

        public static AsAssessed of(T2 t2) {
            var refunds = t2.refundableDividendTax();
            var s55 = t2.schedule55();
            return builder()
                    .erdtoh(refunds.erdtoh())
                    .nerdtoh(refunds.nerdtoh())
                    .refundFromErdtoh(
                            refunds.eligibleDividendRefund().add(refunds.additionalNonEligibleDividendRefund()))
                    .refundFromNerdtoh(refunds.nonEligibleDividendRefund())
                    .grip(t2.schedule53().grip())
                    .excessiveEligibleDividends(s55.excessiveDesignation().add(s55.artificialDesignation()))
                    .partIII1Tax(s55.partIII1TaxPayable())
                    .balance(ReassessmentModel.balance(t2).setScale(2, RoundingMode.HALF_UP))
                    .build();
        }
    }

    /** Each the return now less as assessed. */
    @Form("REASSESSMENT")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("530") BigDecimal erdtoh,
            @Line("545") BigDecimal nerdtoh,
            @Line("REFUND_ERDTOH") BigDecimal refundFromErdtoh,
            @Line("REFUND_NERDTOH") BigDecimal refundFromNerdtoh,
            @Line("590") BigDecimal grip,
            @Line("EXCESS_ELIGIBLE") BigDecimal excessiveEligibleDividends,
            @Line("190") BigDecimal partIII1Tax,
            @Line("BALANCE") BigDecimal balance) {

        public static final Lines NONE = new Lines(
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO);

        /** s. 89(1) C − G: GRIP change plus excessive designation change (which reduces G). */
        public BigDecimal gripAfterDividends() {
            return grip.add(excessiveEligibleDividends);
        }
    }

    public static Lines of(AsAssessed assessed, T2 now) {
        var refunds = now.refundableDividendTax();
        var s55 = now.schedule55();
        return Lines.builder()
                .erdtoh(refunds.erdtoh().subtract(assessed.erdtoh()))
                .nerdtoh(refunds.nerdtoh().subtract(assessed.nerdtoh()))
                .refundFromErdtoh(refunds.eligibleDividendRefund()
                        .add(refunds.additionalNonEligibleDividendRefund())
                        .subtract(assessed.refundFromErdtoh()))
                .refundFromNerdtoh(refunds.nonEligibleDividendRefund().subtract(assessed.refundFromNerdtoh()))
                .grip(now.schedule53().grip().subtract(assessed.grip()))
                .excessiveEligibleDividends(s55.excessiveDesignation()
                        .add(s55.artificialDesignation())
                        .subtract(assessed.excessiveEligibleDividends()))
                .partIII1Tax(s55.partIII1TaxPayable().subtract(assessed.partIII1Tax()))
                .balance(balance(now).setScale(2, RoundingMode.HALF_UP).subtract(assessed.balance()))
                .build();
    }

    /**
     * Its net tax before the instalments, which a reassessment leaves as they were: line 770 (Part I, III.1, IV and the
     * province's) less the dividend refund (784), and the Part III tax (s. 184(2)), which is on no line of the T2's
     * balance: the planner's net tax, as the request's {@code asAssessed.netTax} gives it (a convention, not the law's).
     * The province's is Schedule 500's tax less its small business deduction: its foreign tax credit isn't in the model.
     */
    public static BigDecimal balance(T2 t2) {
        return CorporateTaxModel.totalTaxPayable(t2)
                .subtract(t2.refundableDividendTax().dividendRefund())
                .add(t2.schedule89().partIIITax());
    }
}
