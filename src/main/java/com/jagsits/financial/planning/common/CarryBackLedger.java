package com.jagsits.financial.planning.common;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.PartyId;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.IntStream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The losses carried back (ITA s. 111(1)(a), (b)) of a side's taxpayers, a person's or a corporation's alike: where
 * each loss year's went (T1A; T2 Schedule 4, lines 901 to 903 and 951 to 953), what each earlier year now has carried
 * into it, the refund committed and what a later cut took back. Which carries a cut takes back is each side's (a
 * person's what T1A no longer grants, a corporation's the latest year first): {@link #takeBack} books it.
 *
 * @param <I> whose losses
 * @param <Y> a taxation year of theirs ({@link TaxYear})
 */
@RequiredArgsConstructor
public final class CarryBackLedger<I extends PartyId, Y extends Comparable<Y>> {

    /** The last day of a taxation year, which names it as a loss or carried-to year ({@link CarriedBack}). */
    private final Function<Y, LocalDate> endsOn;

    /** Loss year → each one's losses of it by kind → the earlier year each went to and how much. */
    private final Map<Y, Map<I, Map<Losses.Type, Map<Y, Money>>>> carriedTo = new HashMap<>();
    /** Year → each one's losses of later years carried into it so far (and a final return's gifts, a person's). */
    private final Map<Y, Map<I, CarriedBack>> carriedIn = new HashMap<>();
    /** Loss year → the refund each one's losses of it gave as committed, before any rework cut them. */
    private final Map<Y, Map<I, Money>> committedRefunds = new HashMap<>();
    /** Loss year → of the refund each one's losses of it gave, what a later cut took back. */
    private final Map<Y, Map<I, Money>> refundRepaid = new HashMap<>();

    /** Each one's losses of the year by kind, by the earlier year each went to. */
    public Map<I, Map<Losses.Type, Map<Y, Money>>> carriedTo(Y lossYear) {
        return carriedTo.getOrDefault(lossYear, Map.of());
    }

    public Map<Losses.Type, Map<Y, Money>> carriedTo(Y lossYear, I id) {
        return carriedTo(lossYear).getOrDefault(id, Map.of());
    }

    /** {@code to} is kept, not copied: {@link #leave} replaces a kind's in it. */
    public void carried(Y lossYear, I id, Map<Losses.Type, Map<Y, Money>> to) {
        carriedTo.computeIfAbsent(lossYear, _ -> new HashMap<>()).put(id, to);
    }

    /** What's left of the kind's carries of the loss year, once some were taken back ({@link #takeBack}). */
    public void leave(Y lossYear, I id, Losses.Type type, Map<Y, Money> left) {
        getRequired(getRequired(carriedTo, lossYear), id).put(type, left);
    }

    /** Whether any of its losses of the year went back. */
    public boolean carriedAny(Y lossYear, I id) {
        return carriedTo(lossYear, id).values().stream()
                .anyMatch(byYear -> byYear.values().stream().anyMatch(Money::isPositive));
    }

    /** Each one's losses of later years carried into the year: the map kept, not a copy. */
    public Map<I, CarriedBack> carriedIn(Y year) {
        return carriedIn.getOrDefault(year, Map.of());
    }

    public CarriedBack carriedIn(Y year, I id) {
        return carriedIn(year).getOrDefault(id, CarriedBack.NONE);
    }

    /** Adds {@code carried} to what's carried into the earlier year ({@link CarriedBack#plus}). */
    public void carryIn(Y earlier, I id, CarriedBack carried) {
        carriedIn.computeIfAbsent(earlier, _ -> new HashMap<>()).merge(id, carried, CarriedBack::plus);
    }

    /** Of its loss of the kind carried to the earlier year, {@code taken} taken back out of it (a negative carry). */
    public void takeBack(Y lossYear, I id, Losses.Type type, Y earlier, Money taken) {
        takeBack(lossYear, id, type, earlier, taken, null);
    }

    /**
     * As {@link #takeBack(Comparable, PartyId, Losses.Type, Comparable, Money)}, updating (or clearing when null) the
     * carried-back net capital loss inclusion rate to match the reworked loss year.
     */
    public void takeBack(Y lossYear, I id, Losses.Type type, Y earlier, Money taken, @Nullable Rate netCapitalRate) {
        LocalDate end = endsOn.apply(lossYear);
        var now = carriedIn(earlier, id).plus(CarriedBack.of(end, type.losses(taken.negate())));
        if (type == Losses.Type.NET_CAPITAL) {
            now = now.withNetCapitalRate(end, netCapitalRate);
        }
        carriedIn.computeIfAbsent(earlier, _ -> new HashMap<>()).put(id, now);
    }

    /** Replaces what's carried into {@code earlier} for {@code id}. */
    public void setCarriedIn(Y earlier, I id, CarriedBack carried) {
        carriedIn.computeIfAbsent(earlier, _ -> new HashMap<>()).put(id, carried);
    }

    /** The refund each one's losses of the year gave as committed: the map kept, not a copy. */
    public void commitRefunds(Y lossYear, Map<I, Money> refunds) {
        committedRefunds.put(lossYear, refunds);
    }

    public Map<I, Money> committedRefunds(Y lossYear) {
        return committedRefunds.getOrDefault(lossYear, Map.of());
    }

    /** Adds {@code repaid} to what a later cut took back of the refund its losses of the year gave. */
    public void repay(Y lossYear, I id, Money repaid) {
        refundRepaid.computeIfAbsent(lossYear, _ -> new HashMap<>()).merge(id, repaid, Money::plus);
    }

    public Money refundRepaid(Y lossYear, I id) {
        return refundRepaid.getOrDefault(lossYear, Map.of()).getOrDefault(id, Money.ZERO);
    }

    /** Its losses of the year as they now stand (those still carried), with {@code refund}. */
    public LossCarryBack lossCarryBack(Y lossYear, I id, Money refund) {
        var to = carriedTo(lossYear, id);
        return LossCarryBack.builder()
                .netCapitalLosses(positiveByEnd(to.getOrDefault(Losses.Type.NET_CAPITAL, Map.of())))
                .nonCapitalLosses(positiveByEnd(to.getOrDefault(Losses.Type.NON_CAPITAL, Map.of())))
                .refund(refund)
                .build();
    }

    /** Positive carried amounts keyed by each target taxation year's last day. */
    public Map<LocalDate, Money> positiveByEnd(Map<Y, Money> byYear) {
        var kept = new TreeMap<LocalDate, Money>();
        byYear.forEach((year, amount) -> {
            if (amount.isPositive()) {
                kept.put(endsOn.apply(year), amount);
            }
        });
        return kept;
    }

    /** The calendar years a calendar loss year's losses may go back to, the first previous year's first. */
    public static List<Year> previousYears(Year lossYear) {
        return IntStream.rangeClosed(1, CarryBackWindow.YEARS)
                .mapToObj(lossYear::minusYears)
                .toList();
    }

    /** The form's lines, the first previous year's first, as the preceding taxation years they go to. */
    public static <Y extends Comparable<Y>> Map<Y, Money> byYear(
            List<? extends @Nullable Y> preceding, List<Money> lines) {
        var to = new TreeMap<Y, Money>();
        for (int i = 0; i < Math.min(preceding.size(), lines.size()); i++) {
            var target = preceding.get(i);
            if (target != null && lines.get(i).isPositive()) {
                to.put(target, lines.get(i));
            }
        }
        return to;
    }

    /** The form's lines for a calendar-year taxpayer, the first previous year's first, keyed by {@link TaxYear}. */
    public static Map<TaxYear, Money> byCalendarTaxYear(Year lossYear, List<Money> lines) {
        return byYear(previousYears(lossYear).stream().map(TaxYear::calendar).toList(), lines);
    }

    /** What goes to each earlier taxation year as the form's lines, first previous year first, nil where none does. */
    public static <Y> List<Money> lines(List<? extends @Nullable Y> preceding, Map<Y, Money> to) {
        return preceding.stream()
                .map(y -> y == null ? Money.ZERO : to.getOrDefault(y, Money.ZERO))
                .toList();
    }

    /** What goes to each earlier calendar year as the form's lines, first previous year first. */
    public static List<Money> calendarLines(Year lossYear, Map<TaxYear, Money> to) {
        return lines(previousYears(lossYear).stream().map(TaxYear::calendar).toList(), to);
    }

    /**
     * What's carried into each year as it now stands, to {@link #restoreCarriedIn} later (a trial undone, the years as
     * they stood): each year's map copied. Only what's carried in: the rest isn't taken back by a restore.
     */
    public Map<Y, Map<I, CarriedBack>> carriedInCopy() {
        var copy = new HashMap<Y, Map<I, CarriedBack>>();
        carriedIn.forEach((year, values) -> copy.put(year, new HashMap<>(values)));
        return copy;
    }

    /** What's carried into each year back to {@code copy} ({@link #carriedInCopy}), each year's map copied. */
    public void restoreCarriedIn(Map<Y, Map<I, CarriedBack>> copy) {
        carriedIn.clear();
        copy.forEach((year, values) -> carriedIn.put(year, new HashMap<>(values)));
    }

    /** Full year-end snapshot of this ledger, to {@link #restore} in-place. */
    public Snapshot<I, Y> snapshot() {
        var toCopy = new HashMap<Y, Map<I, Map<Losses.Type, Map<Y, Money>>>>(carriedTo.size());
        carriedTo.forEach((y, byId) -> {
            var idCopy = new HashMap<I, Map<Losses.Type, Map<Y, Money>>>(byId.size());
            byId.forEach((id, byType) -> {
                var typeCopy = new HashMap<Losses.Type, Map<Y, Money>>(byType.size());
                byType.forEach((type, byTarget) -> typeCopy.put(type, new TreeMap<>(byTarget)));
                idCopy.put(id, typeCopy);
            });
            toCopy.put(y, idCopy);
        });
        var refunded = new HashMap<Y, Map<I, Money>>(committedRefunds.size());
        committedRefunds.forEach((y, byId) -> refunded.put(y, new HashMap<>(byId)));
        var repaid = new HashMap<Y, Map<I, Money>>(refundRepaid.size());
        refundRepaid.forEach((y, byId) -> repaid.put(y, new HashMap<>(byId)));
        return new Snapshot<>(toCopy, carriedInCopy(), refunded, repaid);
    }

    /** Restores this ledger in-place to {@code snapshot}. */
    public void restore(Snapshot<I, Y> snapshot) {
        carriedTo.clear();
        snapshot.carriedTo.forEach((y, byId) -> {
            var idCopy = new HashMap<I, Map<Losses.Type, Map<Y, Money>>>(byId.size());
            byId.forEach((id, byType) -> {
                var typeCopy = new HashMap<Losses.Type, Map<Y, Money>>(byType.size());
                byType.forEach((type, byTarget) -> typeCopy.put(type, new TreeMap<>(byTarget)));
                idCopy.put(id, typeCopy);
            });
            carriedTo.put(y, idCopy);
        });
        restoreCarriedIn(snapshot.carriedIn);
        committedRefunds.clear();
        snapshot.committedRefunds.forEach((y, byId) -> committedRefunds.put(y, new HashMap<>(byId)));
        refundRepaid.clear();
        snapshot.refundRepaid.forEach((y, byId) -> refundRepaid.put(y, new HashMap<>(byId)));
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Snapshot<I extends PartyId, Y extends Comparable<Y>> {
        private final Map<Y, Map<I, Map<Losses.Type, Map<Y, Money>>>> carriedTo;
        private final Map<Y, Map<I, CarriedBack>> carriedIn;
        private final Map<Y, Map<I, Money>> committedRefunds;
        private final Map<Y, Map<I, Money>> refundRepaid;
    }
}
