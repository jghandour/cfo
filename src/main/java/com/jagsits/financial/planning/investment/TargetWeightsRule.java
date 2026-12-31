package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import lombok.RequiredArgsConstructor;

/** The shares add up to 1, so the gaps a trade closes add up to at least the trade: none is overshot. */
@RequiredArgsConstructor
final class TargetWeightsRule implements TradingRule {

    private final Rate[] shares;
    private final Rebalance rebalance;

    @Override
    public void sell(Money[] values, Money[] costBases, Money value, Money amount) {
        var takes = takes(values, value, amount);
        for (int i = 0; i < values.length; i++) {
            if (takes[i].isPositive()) {
                costBases[i] = costBases[i].minus(
                        costBases[i].proRata(takes[i], values[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                values[i] = values[i].minus(takes[i]);
            }
        }
    }

    @Override
    public void rebalance(Money[] values, Money[] costBases, Money value) {
        rebalance.rebalance(shares, values, costBases, value);
    }

    @Override
    public void buy(Money[] values, Money[] costBases, Money value, Money amount, boolean[] cash) {
        Money after = value.plus(amount);
        var under = new Money[values.length];
        for (int i = 0; i < values.length; i++) {
            under[i] = after.times(shares[i])
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .minus(values[i])
                    .atLeastZero();
        }
        var shares = TradingRule.shared(amount, under);
        for (int i = 0; i < values.length; i++) {
            values[i] = values[i].plus(shares[i]);
            costBases[i] = costBases[i].plus(shares[i]);
        }
    }

    private Money[] takes(Money[] values, Money value, Money amount) {
        Money sold = amount.min(value);
        Money after = value.minus(sold);
        var over = new Money[values.length];
        for (int i = 0; i < values.length; i++) {
            over[i] = values[i]
                    .minus(after.times(shares[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .atLeastZero();
        }
        return TradingRule.shared(sold, over);
    }
}
