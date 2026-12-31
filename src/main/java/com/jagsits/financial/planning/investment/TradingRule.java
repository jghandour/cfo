package com.jagsits.financial.planning.investment;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import java.util.LinkedHashMap;

/** The arrays are the portfolio's holdings, in its order; `value` their sum. */
interface TradingRule {

    void sell(Money[] values, Money[] costBases, Money value, Money amount);

    /**
     * Restores its targets by trading, where the rule has them and rebalances: each holding's value and cost base moved
     * in place, the value unchanged.
     */
    default void rebalance(Money[] values, Money[] costBases, Money value) {}

    default void buy(Money[] values, Money[] costBases, Money value, Money amount, boolean[] cash) {
        boolean hasNonCash = false;
        Money nonCashTotal = Money.ZERO;
        for (int i = 0; i < values.length; i++) {
            if (!cash[i]) {
                hasNonCash = true;
                nonCashTotal = nonCashTotal.plus(values[i]);
            }
        }
        var weights = new Money[values.length];
        if (hasNonCash) {
            for (int i = 0; i < values.length; i++) {
                weights[i] = cash[i] ? Money.ZERO : (nonCashTotal.isPositive() ? values[i] : Money.CENT);
            }
        } else {
            for (int i = 0; i < values.length; i++) {
                weights[i] = value.isPositive() ? values[i] : Money.CENT;
            }
        }
        var shares = shared(amount, weights);
        for (int i = 0; i < values.length; i++) {
            values[i] = values[i].plus(shares[i]);
            costBases[i] = costBases[i].plus(shares[i]);
        }
    }

    /**
     * {@code amount} shared among the holdings by {@code weights} (none negative) at the cent by the largest remainder
     * (docs/model/conventions.md), a tie to the holding of the larger weight, then the one listed first in the portfolio.
     */
    static Money[] shared(Money amount, Money[] weights) {
        var byHolding = new LinkedHashMap<Integer, WorkingMoney>();
        for (int i = 0; i < weights.length; i++) {
            byHolding.put(i, weights[i].atLeastZero().toWorking());
        }
        var parts = amount.sharedAmongByFigures(byHolding);
        var shares = new Money[weights.length];
        for (int i = 0; i < weights.length; i++) {
            shares[i] = getRequired(parts, i);
        }
        return shares;
    }
}
