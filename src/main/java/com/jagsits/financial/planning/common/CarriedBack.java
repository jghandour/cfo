package com.jagsits.financial.planning.common;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A person's or a corporation's losses of later years carried back to a year (ITA s. 111(1)(a), (b); T1A, T2 Schedule
 * 4), and a person's final return's gifts carried back to the year before their death (s. 118.1(1) "total charitable
 * gifts" (c)(i)(B), reassessed under s. 152(6)(c)). Each loss year is keyed by its last day ({@code LocalDate}), so two
 * corporate taxation years ending in the same calendar year stay distinct at their own inclusion rates.
 *
 * @param netCapital by loss taxation year's last day, each at its loss year's inclusion rate: a balance of its own in
 *     the year it goes to (T4037 ch. 5)
 * @param netCapitalRates by loss taxation year's last day, the inclusion rate of a carried-back net capital loss where
 *     it differs from the rate in force by its calendar year (a stress case's change inside the loss year, s.
 *     111(1.1)(a) C); empty otherwise
 * @param nonCapital by loss taxation year's last day, the non-capital losses carried back to the year: a balance of its
 *     own there
 * @param gifts the person's gifts of the year after (their year of death) that went back to the year's pool: their own,
 *     claimed after the year's other gifts (s. 118.1(2.1))
 * @param estateGifts of the person's estate's gifts their final return left, those that went back to the year (s.
 *     118.1(1) "total charitable gifts" (c)(i)(C)): claimed after every other gift
 * @param giftsClaimed the year's Schedule 9 line 34000 held where a final return's gifts reassessed the year (s.
 *     118.1(3)): the deceased's as reassessed, another's as last assessed; null, chosen with the year's other claims
 */
@Builder(toBuilder = true)
public record CarriedBack(
        Map<LocalDate, Money> netCapital,
        Map<LocalDate, Rate> netCapitalRates,
        Map<LocalDate, Money> nonCapital,
        Money gifts,
        Money estateGifts,
        @Nullable Money giftsClaimed) {

    public static final CarriedBack NONE = CarriedBack.builder()
            .netCapital(Map.of())
            .netCapitalRates(Map.of())
            .nonCapital(Map.of())
            .gifts(Money.ZERO)
            .estateGifts(Money.ZERO)
            .build();

    public CarriedBack {
        netCapital = unmodifiableMap(new LinkedHashMap<>(netCapital));
        netCapitalRates = netCapitalRates == null || netCapitalRates.isEmpty()
                ? Map.of()
                : unmodifiableMap(new LinkedHashMap<>(netCapitalRates));
        nonCapital = unmodifiableMap(new LinkedHashMap<>(nonCapital));
        requireNonNull(gifts);
        requireNonNull(estateGifts);
    }

    public static CarriedBack of(LocalDate lossYearEnd, Losses losses) {
        return of(lossYearEnd, losses, null);
    }

    /**
     * A loss year's losses carried back, naming the loss year's blended inclusion rate where it differs from the rate
     * in force by its calendar year (s. 111(1.1)(a) C).
     */
    public static CarriedBack of(LocalDate lossYearEnd, Losses losses, @Nullable Rate netCapitalRate) {
        boolean hasCapital = !losses.netCapital().isZero();
        return NONE.toBuilder()
                .netCapital(hasCapital ? Map.of(lossYearEnd, losses.netCapital()) : Map.of())
                .netCapitalRates(hasCapital && netCapitalRate != null ? Map.of(lossYearEnd, netCapitalRate) : Map.of())
                .nonCapital(losses.nonCapital().isZero() ? Map.of() : Map.of(lossYearEnd, losses.nonCapital()))
                .build();
    }

    /**
     * A year reassessed for a final return's gifts: {@code gifts} of the year after in the pool, {@code estateGifts}
     * past them, the claim held.
     */
    public static CarriedBack ofGifts(Money gifts, Money estateGifts, Money giftsClaimed) {
        return NONE.toBuilder()
                .gifts(gifts)
                .estateGifts(estateGifts)
                .giftsClaimed(giftsClaimed)
                .build();
    }

    /** With {@code other}'s added: its losses and gifts, and its held claim where it holds one. */
    public CarriedBack plus(CarriedBack other) {
        var netCapitals = new LinkedHashMap<>(netCapital);
        other.netCapital.forEach((lossYear, loss) -> netCapitals.merge(lossYear, loss, Money::plus));
        Map<LocalDate, Rate> rates;
        if (netCapitalRates.isEmpty() && other.netCapitalRates.isEmpty()) {
            rates = Map.of();
        } else {
            var merged = new LinkedHashMap<>(netCapitalRates);
            merged.putAll(other.netCapitalRates);
            rates = merged;
        }
        var nonCapitals = new LinkedHashMap<>(nonCapital);
        other.nonCapital.forEach((lossYear, loss) -> nonCapitals.merge(lossYear, loss, Money::plus));
        return CarriedBack.builder()
                .netCapital(netCapitals)
                .netCapitalRates(rates)
                .nonCapital(nonCapitals)
                .gifts(gifts.plus(other.gifts))
                .estateGifts(estateGifts.plus(other.estateGifts))
                .giftsClaimed(other.giftsClaimed == null ? giftsClaimed : other.giftsClaimed)
                .build();
    }

    /**
     * With {@code lossYearEnd}'s net capital loss inclusion rate set to {@code rate}, or removed when {@code rate} is
     * null (e.g. a superficial-loss rework returning a straddling year's rate to the calendar year's rate).
     */
    public CarriedBack withNetCapitalRate(LocalDate lossYearEnd, @Nullable Rate rate) {
        if (rate == null && !netCapitalRates.containsKey(lossYearEnd)) {
            return this;
        }
        var updated = new LinkedHashMap<>(netCapitalRates);
        if (rate == null) {
            updated.remove(lossYearEnd);
        } else {
            updated.put(lossYearEnd, rate);
        }
        return toBuilder().netCapitalRates(updated).build();
    }
}
