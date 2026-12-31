package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import lombok.Builder;

/**
 * The refundable portion of Part I tax (T2 line 450) and the two RDTOH accounts before the year's dividend refund (lines
 * 530 and 545, s. 129(4)): the subsidiaries' wound up into it in the year (lines 525 and 540); Part IV on eligible portfolio dividends and the connected payers' eligible refunds into the
 * eligible account; the rest, with the refundable Part I tax, into the non-eligible one. Each line written in whole
 * dollars, half up, from Schedule 3's written lines.
 *
 * @param eligible    the eligible RDTOH at the year end, before the refund (line 530)
 * @param nonEligible the non-eligible RDTOH at the year end, before the refund (line 545)
 */
@Builder(toBuilder = true)
record RefundableDividendTaxOnHand(
        Money refundablePartI,
        T2Schedule3Additions eligibleAdditions,
        T2Schedule3Additions nonEligibleAdditions,
        Money eligibleAdded,
        Money nonEligibleAdded,
        Money eligible,
        Money nonEligible) {

    RefundableDividendTaxOnHand {
        requireNonNull(refundablePartI);
        requireNonNull(eligibleAdditions);
        requireNonNull(nonEligibleAdditions);
        requireNonNull(eligibleAdded);
        requireNonNull(nonEligibleAdded);
        requireNonNull(eligible);
        requireNonNull(nonEligible);
    }

    /** The eligible RDTOH at the end of last year as this year's return writes it, in whole dollars. */
    Money eligibleOpening() {
        return eligible.minus(eligibleAdded);
    }

    /** The non-eligible RDTOH at the end of last year, the same. */
    Money nonEligibleOpening() {
        return nonEligible.minus(nonEligibleAdded);
    }

    static RefundableDividendTaxOnHand of(
            CorporateTaxTables.InvestmentIncome rates,
            T2Schedule7 income,
            T2TaxableIncome taxable,
            T2PartI partI,
            T2Schedule3 received,
            CorporateTaxYear c) {
        var opening = c.getOpening().getNotionalAtStart();
        var woundUp = c.getReceivedOnWindingUp();
        Money refundablePartI = refundablePartI(rates, income, taxable, partI);
        Money eligiblePartIV = received.eligiblePortfolioPartIV().plus(received.connectedEligible());
        Money otherPartIV = received.nonEligiblePortfolioPartIV().plus(received.connectedNonEligible());
        // s. 129(4.2): the losses' Part IV reduction comes off the non-eligible account's first; what's left of it, off
        // the eligible one's (A + B - C, C what passes the others: nothing when it doesn't).
        Money reduction = received.partIV().lossReduction();
        Money offOthers = reduction.min(otherPartIV);
        Money offEligible = reduction.minus(offOthers).min(eligiblePartIV);
        var eligibleAdditions = T2Schedule3Additions.builder()
                .partI(Money.ZERO)
                .portfolioDividends(received.eligiblePortfolioPartIV())
                .connectedDividends(received.connectedEligible())
                .lossReduction(offEligible)
                .transferred(woundUp.stream()
                        .map(w -> w.transferred().eligibleRdtoh())
                        .collect(Money.summing()))
                .build();
        var nonEligibleAdditions = T2Schedule3Additions.builder()
                .partI(refundablePartI)
                .portfolioDividends(received.nonEligiblePortfolioPartIV())
                .connectedDividends(received.connectedNonEligible())
                .lossReduction(offOthers)
                .transferred(woundUp.stream()
                        .map(w -> w.transferred().nonEligibleRdtoh())
                        .collect(Money.summing()))
                .build();
        // T2 lines 525 and 540: the subsidiaries' accounts left after their last year's refund, added for the year it
        // receives their assets (s. 87(2)(aa)(i), read by s. 88(1)(e.2)(iv)).
        Money toEligible = eligiblePartIV.minus(offEligible).plus(eligibleAdditions.transferred());
        Money toNonEligible =
                otherPartIV.minus(offOthers).plus(refundablePartI).plus(nonEligibleAdditions.transferred());
        return RefundableDividendTaxOnHand.builder()
                .refundablePartI(refundablePartI)
                .eligibleAdditions(eligibleAdditions)
                .nonEligibleAdditions(nonEligibleAdditions)
                .eligibleAdded(toEligible)
                .nonEligibleAdded(toNonEligible)
                .eligible(opening.eligibleRdtoh().roundedToDollar().plus(toEligible))
                .nonEligible(opening.nonEligibleRdtoh().roundedToDollar().plus(toNonEligible))
                .build();
    }

    /**
     * The least of the share of investment income (less the foreign tax credit above the allowance), the same share of
     * taxable income not eligible for the small business deduction (less the grossed-up foreign tax credit), and Part I
     * tax (s. 129(4) "refundable portion of Part I tax"). B is the amount deducted under s. 126(1), line 632's credit
     * as claimed; C reads the foreign investment income as Schedule 7 writes it (line 079, the T2's line 445).
     */
    private static Money refundablePartI(
            CorporateTaxTables.InvestmentIncome rates, T2Schedule7 income, T2TaxableIncome taxable, T2PartI partI) {
        Money federalCredit = partI.federal().nonBusinessForeignTaxCredit();
        WorkingMoney onInvestmentIncome = income.aggregateInvestmentIncome()
                .toWorking()
                .times(rates.getRefundableRate())
                .minus(federalCredit
                        .toWorking()
                        .minus(income.lines()
                                .foreignInvestmentIncome()
                                .toWorking()
                                .times(rates.getForeignIncomeAllowanceRate()))
                        .atLeastZero());
        WorkingMoney onTaxableIncome = taxable.taxableIncome()
                .minus(partI.federal().smallBusinessIncome())
                .toWorking()
                .minus(federalCredit.toWorking().dividedBy(rates.getForeignTaxCreditDivisorRate()))
                .atLeastZero()
                .times(rates.getRefundableRate());
        return onInvestmentIncome
                .min(onTaxableIncome)
                .min(partI.federal().total().toWorking())
                .atLeastZero()
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
    }
}
