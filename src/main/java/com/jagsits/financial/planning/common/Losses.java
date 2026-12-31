package com.jagsits.financial.planning.common;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import lombok.Builder;

/**
 * ITA s. 111(1)(a), (b).
 *
 * @param netCapital the taxable part
 */
@Builder(toBuilder = true)
public record Losses(Money netCapital, Money nonCapital) {

    public static final Losses NONE =
            Losses.builder().netCapital(Money.ZERO).nonCapital(Money.ZERO).build();

    public Losses {
        requireNonNull(netCapital);
        requireNonNull(nonCapital);
    }

    public Losses plus(Losses other) {
        return Losses.builder()
                .netCapital(netCapital.plus(other.netCapital))
                .nonCapital(nonCapital.plus(other.nonCapital))
                .build();
    }

    public enum Type {
        NET_CAPITAL {
            @Override
            public Losses losses(Money amount) {
                return NONE.toBuilder().netCapital(amount).build();
            }

            @Override
            public Money in(Losses losses) {
                return losses.netCapital();
            }
        },
        NON_CAPITAL {
            @Override
            public Losses losses(Money amount) {
                return NONE.toBuilder().nonCapital(amount).build();
            }

            @Override
            public Money in(Losses losses) {
                return losses.nonCapital();
            }
        };

        public abstract Losses losses(Money amount);

        /** This kind's part of the losses. */
        public abstract Money in(Losses losses);
    }
}
