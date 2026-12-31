package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import lombok.Builder;

/**
 * What reassessing the year changes of its return as last assessed, each this return's less that one's: each RDTOH
 * at the year's end (both nil at least, s. 129(4) "the amount, if any"), the dividend refund from each (s.
 * 129(1)(a)), the GRIP and the Part III.1 tax, and the net tax. Reassessed for losses carried back to it from a later
 * year, a specified future tax consequence (s. 248(1)), its GRIP is before them (s. 89(1) "general rate income
 * pool" A) and so is its excessive designation: neither changes, and the net tax's change leaves Part III.1 out; the
 * loss year's pool takes the loss (B).
 *
 * @param netTax its net tax's change (negative: refunded)
 */
@Builder(toBuilder = true)
public record ReassessmentChange(
        @Statute(act = Act.INCOME_TAX_ACT, section = "129(4)", name = "Refundable dividend tax on hand")
        Money eligibleRdtoh,

        @Statute(act = Act.INCOME_TAX_ACT, section = "129(4)", name = "Refundable dividend tax on hand")
        Money nonEligibleRdtoh,

        @Statute(act = Act.INCOME_TAX_ACT, section = "129(1)", name = "Dividend refund")
        Money dividendRefundFromEligibleRdtoh,

        @Statute(act = Act.INCOME_TAX_ACT, section = "129(1)", name = "Dividend refund")
        Money dividendRefundFromNonEligibleRdtoh,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"general rate income pool\"",
                name = "General rate income pool")
        Money grip,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"excessive eligible dividend designation\"",
                name = "Excessive eligible dividend designation")
        Money excessiveEligibleDividends,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "185.1(1)(a)",
                name = "Tax on excessive eligible dividend designations")
        Money partIII1Tax,

        @Planner Money netTax)
        implements Deflatable<ReassessmentChange> {

    public static ReassessmentChangeBuilder builder() {
        return new ReassessmentChangeBuilder().excessiveEligibleDividends(Money.ZERO);
    }

    public ReassessmentChange {
        requireNonNull(eligibleRdtoh);
        requireNonNull(nonEligibleRdtoh);
        requireNonNull(dividendRefundFromEligibleRdtoh);
        requireNonNull(dividendRefundFromNonEligibleRdtoh);
        requireNonNull(grip);
        requireNonNull(excessiveEligibleDividends);
        requireNonNull(partIII1Tax);
        requireNonNull(netTax);
    }

    /**
     * The GRIP and Part III.1 are the return's own, before its own losses carried back to it (s. 89(1) "general rate
     * income pool" A, s. 248(1)), so a reassessment for its own carry-backs changes neither; a connected payer's
     * carry-back moving a holder's Part IV and s. 55(2) gain is not a specified future tax consequence of the holder
     * and moves both.
     */
    static ReassessmentChange of(AsAssessed assessed, CorporateTax now) {
        return builder()
                .eligibleRdtoh(now.eligibleRdtohBeforeRefund().minus(assessed.getEligibleRdtoh()))
                .nonEligibleRdtoh(now.nonEligibleRdtohBeforeRefund().minus(assessed.getNonEligibleRdtoh()))
                .dividendRefundFromEligibleRdtoh(
                        now.eligibleRdtoh().reductions().minus(assessed.getDividendRefundFromEligibleRdtoh()))
                .dividendRefundFromNonEligibleRdtoh(
                        now.nonEligibleRdtoh().reductions().minus(assessed.getDividendRefundFromNonEligibleRdtoh()))
                .grip(now.grip().closing().minus(assessed.getGrip()))
                .excessiveEligibleDividends(
                        now.excessEligibleDividends().minus(assessed.getExcessiveEligibleDividends()))
                .partIII1Tax(now.partIII1Tax().minus(assessed.getPartIII1Tax()))
                .netTax(now.netTax().minus(assessed.getNetTax()))
                .build();
    }

    public static final ReassessmentChange NONE = builder()
            .eligibleRdtoh(Money.ZERO)
            .nonEligibleRdtoh(Money.ZERO)
            .dividendRefundFromEligibleRdtoh(Money.ZERO)
            .dividendRefundFromNonEligibleRdtoh(Money.ZERO)
            .grip(Money.ZERO)
            .excessiveEligibleDividends(Money.ZERO)
            .partIII1Tax(Money.ZERO)
            .netTax(Money.ZERO)
            .build();

    /** Two reassessments' changes, one after the other. */
    public ReassessmentChange plus(ReassessmentChange other) {
        return builder()
                .eligibleRdtoh(eligibleRdtoh.plus(other.eligibleRdtoh))
                .nonEligibleRdtoh(nonEligibleRdtoh.plus(other.nonEligibleRdtoh))
                .dividendRefundFromEligibleRdtoh(
                        dividendRefundFromEligibleRdtoh.plus(other.dividendRefundFromEligibleRdtoh))
                .dividendRefundFromNonEligibleRdtoh(
                        dividendRefundFromNonEligibleRdtoh.plus(other.dividendRefundFromNonEligibleRdtoh))
                .grip(grip.plus(other.grip))
                .excessiveEligibleDividends(excessiveEligibleDividends.plus(other.excessiveEligibleDividends))
                .partIII1Tax(partIII1Tax.plus(other.partIII1Tax))
                .netTax(netTax.plus(other.netTax))
                .build();
    }

    /**
     * No pool moves (its tax may), exactly: next year opens with the RDTOH and GRIP at this year's end less the year's
     * refunds and eligible dividends within GRIP (s. 129(4), s. 89(1)), however small the change.
     */
    public boolean leavesPools() {
        return eligibleRdtohAfterRefund().equals(Money.ZERO)
                && nonEligibleRdtohAfterRefund().equals(Money.ZERO)
                && gripAfterDividends().equals(Money.ZERO);
    }

    /** Its RDTOH as next year opens with them: each at the year's end less its refund. */
    public Money eligibleRdtohAfterRefund() {
        return eligibleRdtoh.minus(dividendRefundFromEligibleRdtoh);
    }

    public Money nonEligibleRdtohAfterRefund() {
        return nonEligibleRdtoh.minus(dividendRefundFromNonEligibleRdtoh);
    }

    /**
     * Its GRIP as next year opens with it (s. 89(1) C − G): GRIP at the year's end less eligible dividends within GRIP
     * (eligible dividends paid less excessive designations, so a rise in excessive designations reduces G).
     */
    public Money gripAfterDividends() {
        return grip.plus(excessiveEligibleDividends);
    }

    @Override
    public ReassessmentChange deflate(Factor inflationFactor) {
        return toBuilder()
                .eligibleRdtoh(eligibleRdtoh.deflate(inflationFactor))
                .nonEligibleRdtoh(nonEligibleRdtoh.deflate(inflationFactor))
                .dividendRefundFromEligibleRdtoh(dividendRefundFromEligibleRdtoh.deflate(inflationFactor))
                .dividendRefundFromNonEligibleRdtoh(dividendRefundFromNonEligibleRdtoh.deflate(inflationFactor))
                .grip(grip.deflate(inflationFactor))
                .excessiveEligibleDividends(excessiveEligibleDividends.deflate(inflationFactor))
                .partIII1Tax(partIII1Tax.deflate(inflationFactor))
                .netTax(netTax.deflate(inflationFactor))
                .build();
    }
}
