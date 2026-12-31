package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The loss offsets the owner's capital gains of the year. A loss nothing uses that year is worth no more realized than
 * not (it would only carry forward against the gain its lower cost makes), and unrealized it can still be the final
 * return's (s. 111(2)). Switching, not buying the same property back within 30 days, keeps it from being a
 * superficial loss (ITA s. 54), which would be denied.
 */
public enum LossHarvesting {
    ON {
        @Override
        public Money harvest(Portfolio portfolio, Money gains, Consumer<Investment> sold) {
            return portfolio.harvestLosses(gains, sold);
        }

        @Override
        public Money harvestSwitched(Portfolio portfolio, Money gains, Predicate<Investment> mayReturn) {
            return portfolio.harvestSwitched(gains, mayReturn);
        }
    },
    OFF {
        @Override
        public Money harvest(Portfolio portfolio, Money gains, Consumer<Investment> sold) {
            return Money.ZERO;
        }

        @Override
        public Money harvestSwitched(Portfolio portfolio, Money gains, Predicate<Investment> mayReturn) {
            return Money.ZERO;
        }
    };

    /**
     * The security's own units sold for the similar fund, each holding sold from to {@code sold}. Negative, at most
     * {@code gains} (the owner's this year); none when it doesn't harvest.
     */
    public abstract Money harvest(Portfolio portfolio, Money gains, Consumer<Investment> sold);

    /** The switched fund's units sold for the security again, where {@code mayReturn}; as {@link #harvest}. */
    public abstract Money harvestSwitched(Portfolio portfolio, Money gains, Predicate<Investment> mayReturn);

    public static LossHarvesting of(boolean harvest) {
        return harvest ? ON : OFF;
    }
}
