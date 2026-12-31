package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;

/**
 * The gifts the run books into each year, and with what the carry-back and carry-forward books hold of them, each
 * year's as its returns claim them ({@link YearGifts}).
 */
@RequiredArgsConstructor
final class HouseholdGifts {

    private final HouseholdTaxFacts facts;
    private final CarryForwardBooks carryForward;
    private final CarryBackBook carryBack;

    private final Map<Year, Money> donations = new HashMap<>();
    private final Map<Year, Map<PersonId, Money>> own = new HashMap<>();
    private final Map<Year, Map<PersonId, Money>> madeByThem = new HashMap<>();

    void paid(
            Year year,
            Money donated,
            Map<PersonId, Map<LocalDate, Money>> donorGifts,
            Map<LocalDate, Money> unnamedGifts) {
        donations.put(year, donated);
        own.put(year, facts.ownGifts(year, donorGifts));
        madeByThem.put(year, facts.madeByThem(year, donorGifts, unnamedGifts));
    }

    YearGifts in(Year year) {
        return YearGifts.builder()
                .donations(donations.getOrDefault(year, Money.ZERO))
                .own(own.getOrDefault(year, Map.of()))
                .madeByThem(madeByThem.getOrDefault(year, Map.of()))
                .sentBack(sentBack(year))
                .raisedWillGifts(carryBack.raisedWillGifts(year))
                .decidedAfterRun(carryBack.decidedAfterRun(year))
                .build();
    }

    private Map<PersonId, GiftsSentBack> sentBack(Year year) {
        var sent = carryBack.sentBack(year);
        var leftBack = carryForward.carriedIn(year).giftsLeftBack();
        if (leftBack.isEmpty()) {
            return sent;
        }
        var net = new HashMap<>(sent);
        leftBack.forEach((id, left) -> net.computeIfPresent(id, (_, s) -> {
            Money pooled = left.min(s.pooledGifts());
            return s.toBuilder()
                    .pooledGifts(s.pooledGifts().minus(pooled))
                    .ownGifts(s.ownGifts().minus(left.minus(pooled)).atLeastZero())
                    .build();
        }));
        return net;
    }

    /** Each one dying in the year, their will's gifts their final return has ({@link YearGifts#ofEstates}). */
    Map<PersonId, Money> ofEstates(Year year) {
        return in(year).ofEstates(facts.willGiftsOfThoseDyingIn(year));
    }

    /**
     * Of the will's gifts of one who died in {@code year}, those the year before, as last assessed, deducted (s.
     * 118.1(1) "total charitable gifts" (c)(i)(C)): what their final return carried back to it, less what its response
     * carries forward of them (a rework since lowered its claim); none where none went back.
     */
    Money estateGiftsClaimedInYearBefore(PersonId personId, Year year) {
        var sent = carryBack.sentBack(year).get(personId);
        return sent == null
                ? Money.ZERO
                : sent.estateGifts()
                        .minus(carryForward.estateGiftsLeft(year.minusYears(1)).getOrDefault(personId, Money.ZERO));
    }

    /**
     * Of the will's gifts their final return, as last assessed, has, those it deducted: what its response doesn't carry
     * forward to the estate's T3s (s. 118.1(1) "total charitable gifts" (c)(ii)).
     */
    Money estateGiftsDeducted(PersonId personId, Year year) {
        return ofEstates(year)
                .getOrDefault(personId, Money.ZERO)
                .minus(carryForward.estateGiftsLeft(year).getOrDefault(personId, Money.ZERO));
    }

    Snapshot snapshot() {
        return new Snapshot(new HashMap<>(donations), copyByYear(own), copyByYear(madeByThem));
    }

    void restore(Snapshot snapshot) {
        donations.clear();
        donations.putAll(snapshot.donations);
        own.clear();
        own.putAll(copyByYear(snapshot.own));
        madeByThem.clear();
        madeByThem.putAll(copyByYear(snapshot.madeByThem));
    }

    private static Map<Year, Map<PersonId, Money>> copyByYear(Map<Year, Map<PersonId, Money>> source) {
        var copy = new HashMap<Year, Map<PersonId, Money>>(source.size());
        source.forEach((y, inner) -> copy.put(y, new LinkedHashMap<>(inner)));
        return copy;
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final Map<Year, Money> donations;
        private final Map<Year, Map<PersonId, Money>> own;
        private final Map<Year, Map<PersonId, Money>> madeByThem;
    }
}
