package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.RoundingMode;
import org.jspecify.annotations.Nullable;

/**
 * Ontario's CARE credit (the Ontario childcare access and relief from expenses tax credit, ON479 line 63050, worked on
 * Schedule ON479-A; Taxation Act, 2007 s. 103.0.2): the line 21400 deduction at a rate by family adjusted income.
 * Refundable (s. 84(1) para. 14.2).
 */
final class OntarioCareCredit {

    private OntarioCareCredit() {}

    /**
     * s. 103.0.2(2): A × B, B the line 21400 deduction; nil where A is below nil, the claim being of an amount "not
     * exceeding" the credit.
     *
     * @param ownIncome     the taxpayer's adjusted income (s. 103.0.2(1))
     * @param partnerIncome their cohabiting spouse's, a supporting person of the children; null without one
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.0.2(1) \"adjusted income\"", name = "Adjusted income")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "103.0.2(1) \"eligible individual\"",
            name = "Eligible individual")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "103.0.2(1) \"family adjusted income\"",
            name = "Family adjusted income")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "103.0.2(1) \"total adjusted income\"",
            name = "Total adjusted income")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.0.2(1) \"supporting person\"", name = "Supporting person")
    static Money credit(
            OntarioTaxTables.Care care, Money childCareDeduction, Money ownIncome, @Nullable Money partnerIncome) {
        if (!childCareDeduction.isPositive()) {
            return Money.ZERO;
        }
        Money family = ownIncome.atLeastZero().plus(partnerIncome == null ? Money.ZERO : partnerIncome.atLeastZero());
        Rate rate = rate(care, family);
        // ON479 line 63050, written to the cent.
        return rate.isPositive()
                ? childCareDeduction.times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                : Money.ZERO;
    }

    /** s. 103.0.2(3): the band the income is over, its rate less the step rate for each step "or part thereof". */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "103.0.2(3)", name = "Applicable rate for the credit")
    static Rate rate(OntarioTaxTables.Care care, Money familyAdjustedIncome) {
        var band = care.getBands().getFirst();
        for (var b : care.getBands()) {
            if (familyAdjustedIncome.isGreaterThan(b.getOver())) {
                band = b;
            }
        }
        Money step = band.getStep();
        if (step == null) {
            return band.getRate();
        }
        long parts = familyAdjustedIncome.minus(band.getOver()).wholeSteps(step, RoundingMode.CEILING);
        return band.getRate().minus(care.getStepRate().times(Factor.of(parts)));
    }
}
