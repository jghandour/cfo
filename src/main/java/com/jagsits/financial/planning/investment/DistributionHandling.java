package com.jagsits.financial.planning.investment;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import lombok.Builder;

public enum DistributionHandling {

    /**
     * Return of capital lowers the cost base when it becomes payable, past zero a gain (s. 53(2)(h)(i.1), s. 40(3)),
     * before the units it pays for are bought, whose cost the distribution's cash then adds.
     */
    REINVEST {
        @Override
        Distributed distribute(Money costBase, Distributions distributions) {
            var returned = returnCapital(costBase, distributions);
            return Distributed.of(returned.costBase().plus(distributions.getCash()), returned.distributions());
        }

        @Override
        public Money paidOut(Distributions distributions, Money balance) {
            return Money.ZERO;
        }

        @Override
        Money reinvested(Distributions distributions) {
            return distributions.getCash();
        }
    },

    /** Not a sale. They stay in the value until paid; return of capital lowers the cost base, past zero a gain. */
    PAY_OUT {
        @Override
        Distributed distribute(Money costBase, Distributions distributions) {
            return returnCapital(costBase, distributions);
        }

        @Override
        public Money paidOut(Distributions distributions, Money balance) {
            return distributions.getCash().min(balance.atLeastZero());
        }

        @Override
        Money reinvested(Distributions distributions) {
            return Money.ZERO;
        }
    },

    /**
     * Kept inside the account's cash holding rather than reinvested into the paying holding or swept to the cash-flow
     * account; return of capital lowers the paying holding's cost base, past zero a gain.
     */
    TO_CASH {
        @Override
        Distributed distribute(Money costBase, Distributions distributions) {
            return returnCapital(costBase, distributions);
        }

        @Override
        public Money paidOut(Distributions distributions, Money balance) {
            return Money.ZERO;
        }

        @Override
        Money reinvested(Distributions distributions) {
            return Money.ZERO;
        }

        @Override
        boolean movesToCash() {
            return true;
        }
    };

    abstract Distributed distribute(Money costBase, Distributions distributions);

    abstract Money reinvested(Distributions distributions);

    boolean movesToCash() {
        return false;
    }

    /** The cost base less the return of capital, at least nil; what it took past nil a gain (s. 40(3)). */
    private static Distributed returnCapital(Money costBase, Distributions distributions) {
        Money roc = distributions.returnOfCapital();
        if (!roc.isPositive()) {
            return Distributed.of(costBase, distributions);
        }
        return Distributed.of(
                costBase.minus(roc).atLeastZero(),
                distributions.withReturnOfCapitalGain(roc.minus(costBase).atLeastZero()));
    }

    public abstract Money paidOut(Distributions distributions, Money balance);

    @Builder(toBuilder = true)
    record Distributed(Money costBase, Distributions distributions) {

        Distributed {
            requireNonNull(costBase);
            requireNonNull(distributions);
        }

        static Distributed of(Money costBase, Distributions distributions) {
            return Distributed.builder()
                    .costBase(costBase)
                    .distributions(distributions)
                    .build();
        }
    }
}
