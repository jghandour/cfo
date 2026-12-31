package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;

/**
 * T1032, the joint election to split pension income: what a giver may split, and the split on each return. How much
 * to split is the household's choice ({@link PensionSplitting}).
 */
final class T1032 {

    private T1032() {}

    static boolean maySplit(TaxTables.Federal federal, TaxpayerIncome giver) {
        return splittable(federal, giver).isPositive();
    }

    static Money maximumSplit(TaxTables.Federal federal, TaxpayerIncome giver) {
        var status = giver.status();
        return splittable(federal, giver)
                .times(federal.getPensionSplitMaximumShare())
                .times(status.marriedMonthsFactor())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    static T1032Lines lines(TaxTables.Federal federal, TaxpayerIncome giver, Money elected) {
        Money eligible = splittable(federal, giver);
        Money prorated =
                eligible.times(giver.status().marriedMonthsFactor()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return T1032Lines.builder()
                .eligiblePensionIncome(eligible)
                .proratedEligiblePensionIncome(prorated)
                .maximumSplitPensionAmount(maximumSplit(federal, giver))
                .electedSplitPensionAmount(elected)
                .build();
    }

    /**
     * What a giver may split (s. 60.03(1) "eligible pension income"): at 65+ their eligible pension income, before it
     * their qualified pension income.
     */
    private static Money splittable(TaxTables.Federal federal, TaxpayerIncome giver) {
        var pension = giver.pension();
        return giver.age() >= federal.getCredits().getPensionIncomeFromAge() ? pension.eligible() : pension.qualified();
    }

    /**
     * Form T1032 Step 4 Part B Note 1 (s. 60.03(2)(b)(ii)): the part of {@code split} that counts as qualified pension
     * income for a transferee under 65. Under 65, the pensioner only splits qualified pension income; at 65+, if the
     * pensioner's qualified pension income is at least twice the pension credit maximum ($4,000), the full split counts
     * as qualified, else up to the maximum split computed on qualified pension income alone.
     */
    @FormLine(
            form = Form.T1032,
            line = "33",
            name = "Receiving spouse's split-pension amount eligible for pension income amount",
            precision = Precision.CENTS)
    static Money qualifiedSplit(TaxTables.Federal federal, TaxpayerIncome giver, Money split) {
        var credits = federal.getCredits();
        if (giver.age() < credits.getPensionIncomeFromAge()) {
            return split;
        }
        Money qualified = giver.pension().qualified();
        if (!qualified.isLessThan(credits.getPensionIncomeMax().times(2))) {
            return split;
        }
        Money cap = qualified
                .times(federal.getPensionSplitMaximumShare())
                .times(giver.status().marriedMonthsFactor())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return split.min(cap);
    }

    /**
     * Splits pension income in (+, the receiver's line 11600) or out (−, the giver's deduction on line 21000: their
     * pension stays in their income). It moves as eligible pension income, and {@code qualifiedDelta} as qualified
     * pension income (s. 60.03(2)): a receiver under 65 has the pension credit on that part only.
     */
    static TaxpayerIncome withSplit(TaxpayerIncome income, Money delta, Money qualifiedDelta) {
        var pension = income.pension();
        Money eligibleAfter = delta.isNegative()
                ? transferringPensionAfterSplit(pension.eligible(), delta.negate())
                : receivingPensionAfterSplit(receivingOwnEligiblePension(income), delta);
        var updatedPension = pension.toBuilder()
                .eligible(eligibleAfter)
                .qualified(pension.qualified().plus(qualifiedDelta));
        if (delta.isNegative()) {
            return income.withPension(updatedPension
                    .splitDeduction(pension.splitDeduction().plus(delta.negate()))
                    .build());
        }
        var lines = income.lines();
        return income.toBuilder()
                .lines(lines.toBuilder()
                        .electedSplitPensionAmount(
                                lines.electedSplitPensionAmount().plus(delta))
                        .build())
                .pension(updatedPension.build())
                .build();
    }

    @FormLine(
            form = Form.T1032,
            line = "31",
            name = "Transferring spouse's remaining eligible pension income",
            precision = Precision.CENTS)
    private static Money transferringPensionAfterSplit(Money eligible, Money elected) {
        return eligible.minus(elected);
    }

    @FormLine(
            form = Form.T1032,
            line = "32",
            name = "Receiving spouse's own eligible pension income",
            precision = Precision.CENTS)
    private static Money receivingOwnEligiblePension(TaxpayerIncome receiver) {
        return receiver.pension().eligible();
    }

    @FormLine(
            form = Form.T1032,
            line = "34",
            name = "Receiving spouse's total eligible pension income",
            precision = Precision.CENTS)
    private static Money receivingPensionAfterSplit(Money ownEligible, Money elected) {
        return ownEligible.plus(elected);
    }
}
