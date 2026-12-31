package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.emptySortedMap;
import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.planning.corporation.model.Associations;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;

/**
 * The share classes and non-corporate shareholders of a closing corporation whose estate freeze is in effect on its
 * closing day: its frozen preferred class (at the frozen value less redemptions through the closing day) and its new
 * growth class, beside any other classes it has; and what s. 112(3)(a) reads of each holder's shares of each.
 *
 * @param frozenClass the frozen shares' class, as {@code shareClasses} names it
 * @param growthClass the new shares' class, as {@code shareClasses} names it
 * @param frozenOn    the freeze's day, when s. 86 exchanged the freezors' shares
 * @param redeems     whether its payouts redeem the frozen shares: the household's dividends declared on the frozen
 *     shares apart from the classes they were frozen from (Associations.FROZEN), those classes' then on their shares
 *     not frozen alone
 * @param costs       each holder's adjusted cost base of its shares of each class
 * @param exchanged   each freezor holding frozen shares on the closing day: what they were exchanged for
 * @param frozenHeld  each holder of frozen shares on the closing day, a freezor's or a dead freezor's heir's: what
 *     redemptions left of them; none given, each freezor's own ({@link Exchanged#held})
 * @param redemptionDividends by recipient and day, the dividends s. 84(3) deemed received on the frozen shares the
 *     redemptions redeemed: received on those shares, none on the shares the closing cancels
 */
@Builder(toBuilder = true)
public record ClosingFreezeClasses(
        List<WindUpYear.ClassOfShares> shareClasses,
        List<WindUpYear.OtherShareholder> otherShareholders,
        ShareClassId frozenClass,
        ShareClassId growthClass,
        LocalDate frozenOn,
        boolean redeems,
        Map<PartyId, Map<ShareClassId, Money>> costs,
        Map<PartyId, Exchanged> exchanged,
        Map<PartyId, FrozenHeld> frozenHeld,
        Map<PartyId, Map<LocalDate, Money>> redemptionDividends) {

    public ClosingFreezeClasses {
        shareClasses = List.copyOf(shareClasses);
        otherShareholders = List.copyOf(otherShareholders);
        requireNonNull(frozenClass);
        requireNonNull(growthClass);
        requireNonNull(frozenOn);
        var copied = new LinkedHashMap<PartyId, Map<ShareClassId, Money>>();
        costs.forEach((holder, byClass) -> copied.put(holder, unmodifiableMap(new LinkedHashMap<>(byClass))));
        costs = unmodifiableMap(copied);
        exchanged = unmodifiableMap(new LinkedHashMap<>(exchanged));
        if (frozenHeld == null) {
            var held = new LinkedHashMap<PartyId, FrozenHeld>();
            exchanged.forEach((holder, exchange) -> held.put(holder, exchange.held()));
            frozenHeld = unmodifiableMap(held);
        } else {
            frozenHeld = unmodifiableMap(new LinkedHashMap<>(frozenHeld));
        }
        var byDay = new LinkedHashMap<PartyId, Map<LocalDate, Money>>();
        if (redemptionDividends != null) {
            redemptionDividends.forEach(
                    (holder, days) -> byDay.put(holder, unmodifiableMap(new LinkedHashMap<>(days))));
        }
        redemptionDividends = unmodifiableMap(byDay);
    }

    /**
     * A freezor's frozen shares as s. 112(7) reads them: the same shares as those they were exchanged for (s. 86), the
     * frozen shares the only new shares given for them, so all of the old shares' dividends are received on them
     * ((7)(a)), and what those take off a loss is no more than the old shares' cost ((7)(b)); share by share, those
     * left at the closing take their part.
     *
     * @param frozenParts each class of their shares on the closing day the freeze froze some of: the part frozen
     * @param left        the part of their frozen shares left on the closing day, the rest redeemed
     * @param oldCost     the adjusted cost base immediately before the exchange of the shares the frozen ones left were
     *     exchanged for
     * @param leftOn      by redemption day, the part of their frozen shares left after the day's redemptions
     */
    @Builder
    public record Exchanged(
            Map<ShareClassId, Ratio> frozenParts, Ratio left, Money oldCost, SortedMap<LocalDate, Ratio> leftOn) {

        public Exchanged {
            frozenParts = unmodifiableMap(new LinkedHashMap<>(frozenParts));
            requireNonNull(left);
            requireNonNull(oldCost);
            leftOn = leftOn == null ? emptySortedMap() : unmodifiableSortedMap(new TreeMap<>(leftOn));
        }

        /** Their frozen shares as redemptions left them. */
        public FrozenHeld held() {
            return FrozenHeld.builder().left(left).leftOn(leftOn).build();
        }

        /**
         * Of a class's shares as the plan enters them ({@code frozenPart} of them frozen), the part held at the end of
         * {@code day}, the frozen ones redeemed by then gone.
         */
        Ratio classHeldOn(Ratio frozenPart, LocalDate day) {
            return Ratio.ONE.minus(frozenPart.times(Ratio.ONE.minus(held().heldOn(day))));
        }
    }

    /**
     * A holder's frozen shares as redemptions left them.
     *
     * @param left   the part of them left on the closing day, the rest redeemed
     * @param leftOn by redemption day, the part of them left after the day's redemptions
     */
    @Builder
    public record FrozenHeld(Ratio left, SortedMap<LocalDate, Ratio> leftOn) {

        public FrozenHeld {
            requireNonNull(left);
            leftOn = leftOn == null ? emptySortedMap() : unmodifiableSortedMap(new TreeMap<>(leftOn));
        }

        /**
         * The part of their frozen shares held at the end of {@code day} that the closing cancels, the rest redeemed
         * after it: share by share, a dividend received on them that day is on those alone. Before any redemption,
         * every frozen share was held; after the last, every one held then is left.
         */
        Ratio leftOf(LocalDate day) {
            var through = leftOn.headMap(day.plusDays(1));
            if (through.isEmpty()) {
                return left;
            }
            if (through.lastKey().equals(leftOn.lastKey())) {
                return Ratio.ONE;
            }
            return left.dividedBy(getRequired(through, through.lastKey()));
        }

        /** The part of their frozen shares held at the end of {@code day}: all of them before the first redemption. */
        Ratio heldOn(LocalDate day) {
            var through = leftOn.headMap(day.plusDays(1));
            return through.isEmpty() ? Ratio.ONE : getRequired(through, through.lastKey());
        }
    }

    /**
     * A part of a dividend a holder received on a class, on a class it holds on the closing day.
     *
     * @param part    of the dividend
     * @param carried received on the shares the frozen ones were exchanged for (s. 112(7))
     */
    @Builder
    record OnClass(ShareClassId shareClassId, Ratio part, boolean carried) {}

    /**
     * Where a dividend the holder received on {@code declared} on {@code day} was received, of the classes the
     * closing cancels: one on the frozen shares, or before the freeze on shares it froze, on the frozen shares left
     * (share by share, by their part of those held that day, all of them before the freeze), a freezor's or their
     * heir's alike (s. 112(3)(a): every dividend the holder received on the share); one on the new shares on the
     * growth class; one since the freeze on a class part frozen, on the frozen shares and the others by their parts of it, but where the payouts redeem
     * the frozen shares and it was declared on the class, on the others alone; another on its class.
     *
     * @param declaredOnIt whether it was declared on the class; not: the class its part of a dividend on no class was
     *     shared to by the holder's shares of it held that day, the frozen ones as redemptions left them
     *     (PersonsDividendsOnShares.sharesOn)
     */
    List<OnClass> on(PartyId holder, ShareClassId declared, LocalDate day, boolean declaredOnIt) {
        var exchange = exchanged.get(holder);
        if (declared.equals(Associations.NEW_SHARES)) {
            return List.of(onClass(growthClass, Ratio.ONE, false));
        }
        if (declared.equals(Associations.FROZEN)) {
            var held = frozenHeld.get(holder);
            return held == null ? List.of() : List.of(onClass(frozenClass, held.leftOf(day), false));
        }
        var frozen = exchange == null ? Ratio.ZERO : exchange.frozenParts().getOrDefault(declared, Ratio.ZERO);
        if (exchange == null || frozen.signum() == 0 || (redeems && declaredOnIt && !day.isBefore(frozenOn))) {
            return List.of(onClass(declared, Ratio.ONE, false));
        }
        if (day.isBefore(frozenOn)) {
            return List.of(onClass(frozenClass, exchange.left(), true));
        }
        // Of the class's shares they held that day, the frozen ones as redemptions left them.
        Ratio frozenThatDay = declaredOnIt
                ? frozen
                : frozen.times(exchange.held().heldOn(day)).dividedBy(exchange.classHeldOn(frozen, day));
        return List.of(
                onClass(frozenClass, frozenThatDay.times(exchange.held().leftOf(day)), false),
                onClass(declared, Ratio.ONE.minus(frozenThatDay), false));
    }

    /**
     * A dividend the holder received, of these kinds, on the classes the closing cancels as {@link #on} places it,
     * each kind's part at the cent by the largest remainder worked exactly (docs/model/conventions.md), what goes on
     * none left out.
     */
    public List<Received> received(
            PartyId holder, ShareClassId declared, LocalDate day, boolean declaredOnIt, Dividends dividends) {
        var on = on(holder, declared, day, declaredOnIt);
        var shares = new LinkedHashMap<Integer, Ratio>();
        for (int i = 0; i < on.size(); i++) {
            shares.put(i, on.get(i).part());
        }
        var capital = dividends.capital().sharedByExactShares(shares);
        var eligible = dividends.eligible().sharedByExactShares(shares);
        var nonEligible = dividends.nonEligible().sharedByExactShares(shares);
        var received = new ArrayList<Received>();
        for (int i = 0; i < on.size(); i++) {
            received.add(Received.builder()
                    .shareClassId(on.get(i).shareClassId())
                    .carried(on.get(i).carried())
                    .dividends(Dividends.builder()
                            .capital(getRequired(capital, i))
                            .eligible(getRequired(eligible, i))
                            .nonEligible(getRequired(nonEligible, i))
                            .build())
                    .build());
        }
        return received;
    }

    /** A dividend's part received on a class the closing cancels ({@link OnClass}). */
    @Builder
    public record Received(ShareClassId shareClassId, boolean carried, Dividends dividends) {}

    private static OnClass onClass(ShareClassId shareClassId, Ratio part, boolean carried) {
        return OnClass.builder()
                .shareClassId(shareClassId)
                .part(part)
                .carried(carried)
                .build();
    }
}
