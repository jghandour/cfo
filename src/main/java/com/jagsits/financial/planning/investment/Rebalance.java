package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;

/**
 * Restored on December 31, before the year's gains realized on purpose and its losses harvested; harvesting then counts
 * them.
 */
public enum Rebalance {
    NONE {
        @Override
        void rebalance(Rate[] shares, Money[] values, Money[] costBases, Money value) {}
    },
    YEARLY {
        @Override
        void rebalance(Rate[] shares, Money[] values, Money[] costBases, Money value) {
            for (int i = 0; i < values.length; i++) {
                Money target = value.times(shares[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                if (values[i].isGreaterThan(target)) {
                    Money sold = values[i].minus(target);
                    costBases[i] = costBases[i].minus(
                            costBases[i].proRata(sold, values[i]).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                } else {
                    costBases[i] = costBases[i].plus(target.minus(values[i]));
                }
                values[i] = target;
            }
        }
    };

    abstract void rebalance(Rate[] shares, Money[] values, Money[] costBases, Money value);
}
