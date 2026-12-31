package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.List;

/**
 * Used by {@link SummaryHoldings} when paired with a cash holding: withdrawals draw cash first before selling the
 * summary investment; deposits buy the summary investment.
 */
final class SummaryCashRule implements TradingRule {

    private final boolean[] cash;

    SummaryCashRule(List<Investment> investments) {
        this.cash = new boolean[investments.size()];
        for (int i = 0; i < investments.size(); i++) {
            this.cash[i] = investments.get(i).isCash();
        }
    }

    @Override
    public void sell(Money[] values, Money[] costBases, Money value, Money amount) {
        Money left = amount.min(value);
        for (int i = 0; i < values.length && left.isPositive(); i++) {
            if (cash[i] && values[i].isPositive()) {
                Money take = left.min(values[i]);
                values[i] = values[i].minus(take);
                costBases[i] = values[i];
                left = left.minus(take);
            }
        }
        for (int i = 0; i < values.length && left.isPositive(); i++) {
            if (!cash[i] && values[i].isPositive()) {
                Money take = left.min(values[i]);
                costBases[i] = costBases[i].minus(
                        costBases[i].proRata(take, values[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                values[i] = values[i].minus(take);
                left = left.minus(take);
            }
        }
    }

    @Override
    public void buy(Money[] values, Money[] costBases, Money value, Money amount, boolean[] cashHoldings) {
        for (int i = 0; i < values.length; i++) {
            if (!cashHoldings[i]) {
                values[i] = values[i].plus(amount);
                costBases[i] = costBases[i].plus(amount);
                return;
            }
        }
        if (values.length > 0) {
            values[0] = values[0].plus(amount);
            costBases[0] = values[0];
        }
    }
}
