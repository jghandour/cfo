package com.jagsits.financial.planning.funding;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The tranches fill in the funding order; past them, non-eligible. A top-up's dividends fill its own tranches (its
 * entries' pools in the income targets). Each dividend is typed when it's paid, against what those before it used of
 * each type (PoolUse).
 *
 * @param recipientLimits personId → the most the household's dividends from it may pay them this year (a classic
 *                        freeze's preferred dividend entitlement); one not listed has no limit
 * @param eligibleElected day → the share of its eligible dividends paid that day the corporation elects a separate
 *                        taxable dividend (s. 185.1(2)): their excessive designation (s. 89(1) "excessive eligible
 *                        dividend designation" (a)); a day not listed, none
 */
@Builder(toBuilder = true)
public record DividendCapacity(
        Money maximum,
        List<Tranche> tranches,
        List<Tranche> topUpTranches,
        Map<PersonId, Money> recipientLimits,
        SortedMap<LocalDate, Ratio> eligibleElected) {

    public static DividendCapacityBuilder builder() {
        return new DividendCapacityBuilder()
                .tranches(List.of())
                .topUpTranches(List.of())
                .recipientLimits(Map.of());
    }

    public static final DividendCapacity NONE = DividendCapacity.builder()
            .maximum(Money.ZERO)
            .eligibleElected(Collections.emptySortedMap())
            .build();

    public DividendCapacity {
        requireNonNull(maximum);
        eligibleElected = Collections.unmodifiableSortedMap(new TreeMap<>(eligibleElected));
        tranches = List.copyOf(tranches);
        topUpTranches = List.copyOf(topUpTranches);
        recipientLimits = unmodifiableMap(new LinkedHashMap<>(recipientLimits));
    }

    /**
     * The dividends as paid, those drawn each day ({@code byDay}) added up: of those drawn eligible, each day's share
     * elected paid as non-eligible (s. 185.1(2)(b), (c)). What the tranches leave is worked out on them as drawn, the
     * elected ones' GRIP used all the same.
     */
    public Dividends elected(SortedMap<LocalDate, Dividends> byDay) {
        var drawn = Dividends.NONE;
        for (var types : byDay.values()) {
            drawn = drawn.plus(types);
        }
        Money moved = electedOf(byDay);
        if (!moved.isPositive()) {
            return drawn;
        }
        return drawn.toBuilder()
                .eligible(drawn.eligible().minus(moved))
                .nonEligible(drawn.nonEligible().plus(moved))
                .build();
    }

    /** The dividends drawn on the day as paid: of those drawn eligible, the day's share elected paid non-eligible. */
    public Dividends elected(LocalDate day, Dividends drawn) {
        Money moved = electedOf(day, drawn);
        if (!moved.isPositive()) {
            return drawn;
        }
        return drawn.toBuilder()
                .eligible(drawn.eligible().minus(moved))
                .nonEligible(drawn.nonEligible().plus(moved))
                .build();
    }

    /** Of the dividends drawn each day, what {@link #elected} pays non-eligible: each day's at the cent, added up. */
    public Money electedOf(SortedMap<LocalDate, Dividends> byDay) {
        Money moved = Money.ZERO;
        for (var day : byDay.entrySet()) {
            moved = moved.plus(electedOf(day.getKey(), day.getValue()));
        }
        return moved;
    }

    /** Of the dividends drawn on the day, the elected part of those drawn eligible, at the cent. */
    public Money electedOf(LocalDate day, Dividends drawn) {
        Ratio share = eligibleElected.get(day);
        if (share == null) {
            return Money.ZERO;
        }
        return drawn.eligible().times(share);
    }

    public Money through(int run) {
        return sumThrough(tranches, run);
    }

    /**
     * What the tranches through a run can pay by a day, the corporation paying {@code paid} in dividends that day in
     * all: the CDA's as the account stands immediately before the day's dividends (s. 83(2)(a), {@link
     * Tranche#amountOn(LocalDate, Money)}), the others' the year's.
     */
    public Money through(int run, LocalDate day, Money paid) {
        Money total = Money.ZERO;
        for (var tranche : tranches) {
            if (tranche.run() <= run) {
                total = total.plus(
                        tranche.type() == DividendType.CAPITAL ? tranche.amountOn(day, paid) : tranche.yearAmount());
            }
        }
        return total;
    }

    public boolean has(int run) {
        for (var tranche : tranches) {
            if (tranche.run() == run) {
                return true;
            }
        }
        return false;
    }

    /** Whether any tranche through {@code run} reads a live day-by-day CDA quote that depends on the day's dividend total. */
    public boolean hasLiveCda(int run) {
        for (int i = 0; i < tranches.size(); i++) {
            var tranche = tranches.get(i);
            if (tranche.run() <= run && tranche.type() == DividendType.CAPITAL && tranche.room() != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * A loop, not a stream: every offer and draw from a corporation asks.
     */
    private static Money sumThrough(List<Tranche> tranches, int run) {
        Money total = Money.ZERO;
        for (var tranche : tranches) {
            if (tranche.run() <= run) {
                total = total.plus(tranche.yearAmount());
            }
        }
        return total;
    }

    /**
     * What a pool can pay in the year, by type, and through each day.
     *
     * @param below how far the CDA immediately before each day's capital dividends stands below its opening (negative:
     *     above it), from that day on (the corporate tax calculator's, as the last run of the plan left the year: the
     *     year's gains and capital dividends received raise it from their day, a loss realized in it lowers it, s.
     *     83(2)(a), s. 89(1) (a)(ii))
     * @param run  the run of the corporation's entries it's from (DividendRun): in the funding order, or a top-up's in
     *     an income target
     * @param room the CDA's on each day as the corporation's year runs to it, in place of {@code below} where it knows
     *     the day ({@link #amountOn(LocalDate, Money)}); none: {@code below} alone
     */
    @Builder(toBuilder = true)
    public record Tranche(
            DividendType type,
            Money amount,
            SortedMap<LocalDate, Money> below,
            int run,
            @Nullable CdaRoom room) {

        public Tranche {
            requireNonNull(type);
            requireNonNull(amount);
            below = Collections.unmodifiableSortedMap(new TreeMap<>(below));
        }

        public static TrancheBuilder builder() {
            return new TrancheBuilder().below(Collections.emptySortedMap());
        }

        /** What it can pay this year: its amount, no more than the account leaves by the year's last day given. */
        public Money yearAmount() {
            return below.isEmpty()
                    ? amount
                    : amount.minus(getRequired(below, below.lastKey())).atLeastZero();
        }

        /** What it can have paid through a day: what the account leaves immediately before the day's dividends. */
        public Money amountOn(LocalDate day) {
            var through = below.headMap(day.plusDays(1));
            return through.isEmpty()
                    ? amount.atLeastZero()
                    : amount.minus(getRequired(through, through.lastKey())).atLeastZero();
        }

        /**
         * What it can have paid through a day, the corporation paying {@code paid} in dividends that day in all: what
         * the account leaves immediately before the day's dividends, as its {@code room} works it on the day where it
         * can, else as {@link #amountOn(LocalDate)}.
         */
        public Money amountOn(LocalDate day, Money paid) {
            var live = room == null ? null : room.below(day, paid);
            return live == null ? amountOn(day) : amount.minus(live).atLeastZero();
        }

        public Tranche withRoom(CdaRoom room) {
            return toBuilder().room(room).build();
        }

        public Tranche withBelow(SortedMap<LocalDate, Money> below) {
            return toBuilder().below(below).build();
        }

        public static Tranche of(DividendType type, Money amount) {
            return Tranche.builder().type(type).amount(amount).build();
        }
    }
}
