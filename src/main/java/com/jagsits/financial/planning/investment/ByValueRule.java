package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;

/**
 * The sale is shared among the holdings by value, so each holding's gain is its part sold − cost base × part / value,
 * as for a single holding.
 */
final class ByValueRule implements TradingRule {

    @Override
    public void sell(Money[] values, Money[] costBases, Money value, Money amount) {
        var takes = TradingRule.shared(amount.min(value), values);
        for (int i = 0; i < values.length; i++) {
            if (takes[i].isPositive()) {
                costBases[i] = costBases[i].minus(
                        costBases[i].proRata(takes[i], values[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                values[i] = values[i].minus(takes[i]);
            }
        }
    }
}
