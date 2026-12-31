package com.jagsits.financial.planning.investment;

import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.planning.investment.PropertyTrades.DividendsTaken;
import com.jagsits.financial.planning.investment.PropertyTrades.Lot;
import com.jagsits.financial.planning.investment.PropertyTrades.OnShares;
import com.jagsits.financial.planning.investment.PropertyTrades.Position;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * s. 112(3): a property's lots replayed day by day in time order ({@link PropertyTrades#dividendsTaken}), a pure
 * function of its days and of the lots it opens with: each day's dividends on the shares held then, each lot by its
 * part of the units; a sale taking its part of every lot alike, the units of a property being identical and none
 * identified as the ones sold; a purchase a lot of its own; a disposition deemed at a death or a trust's s. 104(4) day
 * all of them, the day's reacquisition a lot carrying the day's gain on them (nil where a loss), so (3.3) takes a later
 * loss on them. What's held when the trades open is the lots carried in, else a lot from that day with nothing
 * received; what's held after a disposition of all of it (a taker's at a death), a lot from that day.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class DividendsReplay {

    /**
     * All a day of a property's trades gives the replay.
     *
     * @param heldBefore the last day before it the property was held, where its value then was positive
     * @param designated the day's dividends a trust designated to a corporation, partnership or trust
     * @param deemed its disposition deemed that day; null, none
     * @param heldAfter its value after the day
     */
    @Builder(toBuilder = true)
    record Day(
            LocalDate day,
            @Nullable LocalDate heldBefore,
            Money dividends,
            Money designated,
            Money sold,
            Money givenAtCost,
            Money bought,
            @Nullable Position deemed,
            Money heldAfter) {
        Day {
            requireNonNull(day);
            requireNonNull(dividends);
            requireNonNull(designated);
            requireNonNull(sold);
            requireNonNull(givenAtCost);
            requireNonNull(bought);
            requireNonNull(heldAfter);
        }
    }

    /**
     * The replays' states at the end of each year they went through, and of each month of their last year, by the days
     * that led there, so a replay of the same days resumes from the latest one rather than from its first day. Kept by
     * the trades' record of one run (TradeRecord), whose replays share every year before the one it's running, and its
     * months before a CDA quote's day: a state is the same for the same days and, where it read them, the same lots
     * carried in.
     */
    static final class Checkpoints {
        private final Map<Prefix, Checkpoint> byDaysCache = new HashMap<>();
    }

    /** The first {@code length} of {@code days}, hashed as a list of them. */
    @Builder(toBuilder = true)
    private record Prefix(List<Day> days, int length, int hash) {
        Prefix {
            days = List.copyOf(days);
        }

        @Override
        public boolean equals(@Nullable Object o) {
            return o instanceof Prefix other
                    && length == other.length
                    && hash == other.hash
                    && days.subList(0, length).equals(other.days.subList(0, length));
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    /**
     * A replay's state after a prefix of its days.
     *
     * @param carriedInRead whether the replay read the lots carried in; if not, any carried in give the same state
     * @param carriedIn the lots it read
     */
    @Builder(toBuilder = true)
    private record Checkpoint(
            SortedMap<LocalDate, Lot> lots,
            Map<LocalDate, List<OnShares>> taken,
            Map<LocalDate, List<OnShares>> deemedTaken,
            boolean opened,
            @Nullable LocalDate reacquiredOn,
            @Nullable WorkingMoney reacquiredGain,
            boolean carriedInRead,

            @SharedMutable("already an unmodifiable SortedMap from TradeRecord.lotsLeft or ReceivedBefore") @Nullable
            SortedMap<LocalDate, Lot> carriedIn) {
        Checkpoint {
            lots = unmodifiableSortedMap(new TreeMap<>(lots));
            taken = Map.copyOf(taken);
            deemedTaken = Map.copyOf(deemedTaken);
        }
    }

    /** Mutable lot state during replay so per-day updates avoid allocating intermediate Lot/LotBuilder instances. */
    private static final class MutableLot {
        BigDecimal part;
        WorkingMoney taxable;
        WorkingMoney capital;
        WorkingMoney designated;

        @Nullable
        WorkingMoney deemedGain;

        MutableLot(
                BigDecimal part,
                WorkingMoney taxable,
                WorkingMoney capital,
                WorkingMoney designated,
                @Nullable WorkingMoney deemedGain) {
            this.part = part;
            this.taxable = taxable;
            this.capital = capital;
            this.designated = designated;
            this.deemedGain = deemedGain;
        }

        static MutableLot of(Lot lot) {
            return new MutableLot(lot.part(), lot.taxable(), lot.capital(), lot.designated(), lot.deemedGain());
        }

        Lot freeze() {
            return Lot.builder()
                    .part(part)
                    .taxable(taxable)
                    .capital(capital)
                    .designated(designated)
                    .deemedGain(deemedGain)
                    .build();
        }

        boolean received() {
            return taxable.isPositive() || capital.isPositive() || designated.isPositive();
        }
    }

    /** The lots carried in, found once a replay and only if read (finding them replays earlier years). */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class CarriedIn {
        private final Supplier<@Nullable SortedMap<LocalDate, Lot>> source;
        private boolean found;
        private @Nullable SortedMap<LocalDate, Lot> lots;

        @Nullable
        SortedMap<LocalDate, Lot> lots() {
            if (!found) {
                lots = source.get();
                found = true;
            }
            return lots;
        }
    }

    private final CarriedIn carriedIn;
    private final TreeMap<LocalDate, MutableLot> lots = new TreeMap<>();
    private final Map<LocalDate, List<OnShares>> taken = new HashMap<>();
    private final Map<LocalDate, List<OnShares>> deemedTaken = new HashMap<>();
    private boolean opened;
    // A trust's s. 104(4) day ends with nothing held, reacquired the next day: its gain on the shares that day, which
    // the reacquired lot carries (s. 112(3.3)(a)(iii)(B)).
    private @Nullable LocalDate reacquiredOn;
    private @Nullable WorkingMoney reacquiredGain;
    private boolean carriedInRead;

    /**
     * What each disposition in {@code days} took of the dividends received on the property, the lots opening with
     * those {@code carriedIn} gives (none: a lot from the first day held), resumed from the latest month's end
     * {@code checkpoints} has for the same days, and keeping those it goes through.
     */
    static DividendsTaken replayed(
            List<Day> days,
            Supplier<@Nullable SortedMap<LocalDate, Lot>> carriedIn,
            @Nullable Checkpoints checkpoints) {
        days = List.copyOf(days);
        var lotsIn = new CarriedIn(carriedIn);
        var replay = new DividendsReplay(lotsIn);
        int[] hashes = checkpoints == null ? new int[0] : prefixHashes(days);
        int from = 0;
        if (checkpoints != null) {
            for (int length = days.size() - 1; length > 0; length--) {
                if (!monthEnds(days, length)) {
                    continue;
                }
                var checkpoint = checkpoints.byDaysCache.get(prefix(days, length, hashes));
                if (checkpoint != null
                        && (!checkpoint.carriedInRead() || Objects.equals(checkpoint.carriedIn(), lotsIn.lots()))) {
                    replay.resume(checkpoint);
                    from = length;
                    break;
                }
            }
        }
        for (int i = from; i < days.size(); i++) {
            replay.step(days.get(i));
            if (checkpoints != null && kept(days, i + 1)) {
                checkpoints.byDaysCache.put(prefix(days, i + 1, hashes), replay.checkpoint());
            }
        }
        return DividendsTaken.builder()
                .sold(replay.taken)
                .deemed(replay.deemedTaken)
                .held(replay.frozenLots())
                .build();
    }

    private SortedMap<LocalDate, Lot> frozenLots() {
        var frozen = new TreeMap<LocalDate, Lot>();
        lots.forEach((day, lot) -> frozen.put(day, lot.freeze()));
        return frozen;
    }

    /** Whether the first {@code length} days end a month, more of them following. */
    private static boolean monthEnds(List<Day> days, int length) {
        return length > 0
                && length < days.size()
                && !YearMonth.from(days.get(length - 1).day())
                        .equals(YearMonth.from(days.get(length).day()));
    }

    /** Whether the state after the first {@code length} days is kept: at a year's end, or a month's in the last year. */
    private static boolean kept(List<Day> days, int length) {
        if (!monthEnds(days, length)) {
            return false;
        }
        Year year = Year.from(days.get(length - 1).day());
        return !year.equals(Year.from(days.get(length).day()))
                || year.equals(Year.from(days.getLast().day()));
    }

    private static int[] prefixHashes(List<Day> days) {
        int[] hashes = new int[days.size() + 1];
        hashes[0] = 1;
        for (int i = 0; i < days.size(); i++) {
            hashes[i + 1] = 31 * hashes[i] + days.get(i).hashCode();
        }
        return hashes;
    }

    private static Prefix prefix(List<Day> days, int length, int[] hashes) {
        return Prefix.builder().days(days).length(length).hash(hashes[length]).build();
    }

    private Checkpoint checkpoint() {
        return Checkpoint.builder()
                .lots(frozenLots())
                .taken(taken)
                .deemedTaken(deemedTaken)
                .opened(opened)
                .reacquiredOn(reacquiredOn)
                .reacquiredGain(reacquiredGain)
                .carriedInRead(carriedInRead)
                .carriedIn(carriedInRead ? carriedIn.lots() : null)
                .build();
    }

    private void resume(Checkpoint checkpoint) {
        checkpoint.lots().forEach((day, lot) -> lots.put(day, MutableLot.of(lot)));
        taken.putAll(checkpoint.taken());
        deemedTaken.putAll(checkpoint.deemedTaken());
        opened = checkpoint.opened();
        reacquiredOn = checkpoint.reacquiredOn();
        reacquiredGain = checkpoint.reacquiredGain();
        carriedInRead = checkpoint.carriedInRead();
    }

    private void step(Day d) {
        LocalDate day = d.day();
        if (lots.isEmpty() && d.heldBefore() != null) {
            putOpening(d.heldBefore());
            opened = true;
        }
        Money paid = d.dividends();
        if (paid.isPositive()) {
            Money designated = d.designated().min(paid);
            Money rest = paid.minus(designated);
            if (designated.isZero()) {
                WorkingMoney restW = rest.toWorking();
                for (var lot : lots.values()) {
                    lot.taxable = lot.taxable.plus(restW.times(lot.part));
                }
            } else if (rest.isZero()) {
                WorkingMoney designatedW = designated.toWorking();
                for (var lot : lots.values()) {
                    lot.designated = lot.designated.plus(designatedW.times(lot.part));
                }
            } else {
                WorkingMoney restW = rest.toWorking();
                WorkingMoney designatedW = designated.toWorking();
                for (var lot : lots.values()) {
                    lot.taxable = lot.taxable.plus(restW.times(lot.part));
                    lot.designated = lot.designated.plus(designatedW.times(lot.part));
                }
            }
        }
        Money sales = d.sold();
        Money out = sales.plus(d.givenAtCost());
        Money boughtToday = d.bought();
        var deemed = d.deemed();
        Money after = d.heldAfter();
        if (out.isPositive()) {
            Money left =
                    deemed != null ? deemed.value() : after.minus(boughtToday).atLeastZero();
            BigDecimal share = out.toWorking().ratioTo(out.plus(left)).min(BigDecimal.ONE);
            var onSales = new ArrayList<OnShares>();
            boolean hasSales = sales.isPositive();
            for (var entry : lots.entrySet()) {
                var lot = entry.getValue();
                WorkingMoney tookTaxable = lot.taxable.times(share);
                WorkingMoney tookCapital = lot.capital.times(share);
                WorkingMoney tookDesignated = lot.designated.times(share);
                WorkingMoney tookDeemedGain = lot.deemedGain == null ? null : lot.deemedGain.times(share);
                if (hasSales && (tookTaxable.isPositive() || tookCapital.isPositive() || tookDesignated.isPositive())) {
                    onSales.add(OnShares.builder()
                            .ownedSince(entry.getKey())
                            .taxable(tookTaxable.proRata(sales, out))
                            .capital(tookCapital.proRata(sales, out))
                            .designated(tookDesignated.proRata(sales, out))
                            .deemedGain(tookDeemedGain == null ? null : tookDeemedGain.proRata(sales, out))
                            .build());
                }
                lot.taxable = lot.taxable.minus(tookTaxable);
                lot.capital = lot.capital.minus(tookCapital);
                lot.designated = lot.designated.minus(tookDesignated);
                if (lot.deemedGain != null && tookDeemedGain != null) {
                    lot.deemedGain = lot.deemedGain.minus(tookDeemedGain);
                }
            }
            if (!onSales.isEmpty()) {
                taken.put(day, onSales);
            }
            if (share.compareTo(BigDecimal.ONE) >= 0) {
                lots.clear();
            }
        }
        if (deemed != null) {
            var onDeemed = new ArrayList<OnShares>();
            for (var entry : lots.entrySet()) {
                var lot = entry.getValue();
                if (lot.received()) {
                    onDeemed.add(OnShares.builder()
                            .ownedSince(entry.getKey())
                            .taxable(lot.taxable)
                            .capital(lot.capital)
                            .designated(lot.designated)
                            .deemedGain(lot.deemedGain)
                            .build());
                }
            }
            if (!onDeemed.isEmpty()) {
                deemedTaken.put(day, onDeemed);
            }
            lots.clear();
            if (!after.isPositive()) {
                reacquiredOn = day.plusDays(1);
                reacquiredGain =
                        deemed.value().minus(deemed.costBase()).atLeastZero().toWorking();
            }
        }
        if (boughtToday.isPositive() && after.isPositive()) {
            BigDecimal kept =
                    after.minus(boughtToday).toWorking().ratioTo(after).max(BigDecimal.ZERO);
            for (var lot : lots.values()) {
                lot.part = lot.part.multiply(kept, MathContext.DECIMAL64);
            }
            BigDecimal added = boughtToday.toWorking().ratioTo(after).min(BigDecimal.ONE);
            WorkingMoney gain = day.equals(reacquiredOn) ? reacquiredGain : null;
            var existing = lots.get(day);
            if (existing == null) {
                lots.put(day, new MutableLot(added, WorkingMoney.ZERO, WorkingMoney.ZERO, WorkingMoney.ZERO, gain));
            } else {
                existing.part = existing.part.add(added);
                if (gain != null) {
                    existing.deemedGain = existing.deemedGain == null ? gain : existing.deemedGain.plus(gain);
                }
            }
        }
        if (lots.isEmpty() && after.isPositive()) {
            putOpening(day);
        }
        opened |= !lots.isEmpty();
    }

    /**
     * The lots the property is first held with as from {@code day}: those carried in, else one with nothing received;
     * once the replay has held it, one with nothing received (shares acquired then).
     */
    private void putOpening(LocalDate day) {
        if (!opened) {
            carriedInRead = true;
            var in = carriedIn.lots();
            if (in != null) {
                in.forEach((d, lot) -> lots.put(d, MutableLot.of(lot)));
                return;
            }
        }
        lots.put(day, MutableLot.of(Lot.WHOLE));
    }
}
