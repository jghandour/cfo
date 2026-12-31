package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import lombok.Builder;

/**
 * What a year's losses carry back to one earlier year, each type (ITA s. 111(1)(a), (b)): a person's T1A lines to the
 * year, a corporation's Schedule 4 lines 901 to 903 and 951 to 953, as the year's return deducts them.
 */
@Builder(toBuilder = true)
public record LossesCarriedBack(Money nonCapital, Money netCapital) {

    public static final LossesCarriedBack NONE = LossesCarriedBack.builder().build();

    /** A loss's type: s. 111(1)(a)'s non-capital loss or (b)'s net capital loss. */
    public enum Type {
        NON_CAPITAL,
        NET_CAPITAL
    }

    public LossesCarriedBack {
        requireNonNull(nonCapital);
        requireNonNull(netCapital);
    }

    public static LossesCarriedBackBuilder builder() {
        return new LossesCarriedBackBuilder().nonCapital(Money.ZERO).netCapital(Money.ZERO);
    }

    public static LossesCarriedBack of(Type type, Money amount) {
        return NONE.plus(type, amount);
    }

    public Money of(Type type) {
        return switch (type) {
            case NON_CAPITAL -> nonCapital;
            case NET_CAPITAL -> netCapital;
        };
    }

    public LossesCarriedBack plus(Type type, Money amount) {
        return switch (type) {
            case NON_CAPITAL -> toBuilder().nonCapital(nonCapital.plus(amount)).build();
            case NET_CAPITAL -> toBuilder().netCapital(netCapital.plus(amount)).build();
        };
    }

    public LossesCarriedBack plus(LossesCarriedBack other) {
        return LossesCarriedBack.builder()
                .nonCapital(nonCapital.plus(other.nonCapital))
                .netCapital(netCapital.plus(other.netCapital))
                .build();
    }

    public boolean isNone() {
        return !nonCapital.isPositive() && !netCapital.isPositive();
    }
}
