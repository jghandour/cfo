package com.jagsits.financial.personal.tax;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.Builder;

/**
 * What the year before may take of gifts where a final return's are carried back to it (ITA s. 118.1(1) "total
 * charitable gifts" (c)(i)(B), s. 152(6)(c)), and how its claim takes them, each gift deducted once (s. 118.1(1):
 * "to the extent it is not otherwise included in determining an amount that is deducted ... for any taxation year").
 * The year before's raise takes, oldest first (s. 118.1(2.1)), its own and the household's earlier gifts no return
 * claims: those it leaves, less, for the years the year of death reaches, what the year of death's claims took of them
 * (they are "so considered" there and stay with it); then the person's own gifts of the year of death its returns leave,
 * then the pooled ones they made, then their estate's ((c)(i)(C)); then those its returns claimed, in the same order, those claims cut by them (each
 * person whose gifts went back first, the final return before the separate return). Past all that, a claim is refused.
 */
final class YearBeforeGifts {

    private YearBeforeGifts() {}

    /**
     * The carry-back worked out.
     *
     * @param claims        each person's year before line 34000 as reassessed, where it rises
     * @param ownBack       of each person's own gifts of the year of death, what went back
     * @param madeBack      of the household's gifts of the year of death each made, what went back
     * @param estateBack    of each person's estate's gifts (s. 118.1(1) "total charitable gifts" (c)(i)(C)), what
     *     went back
     * @param ownTaken      of each person's own earlier gifts the year of death carries in and leaves, what the year
     *     before took: what its carry-in loses (gifts the year before leaves that the year of death's request doesn't
     *     carry in take nothing from it)
     * @param poolTaken     the same of the household's
     * @param finalClaims   each year of death's final return's line 34000 as cut, where cut
     * @param separateClaims each separate return's line 34000 as cut, where cut
     * @param heldFinal     each final return's line 34000 not cut, what it deducted: a claim given past line 9's limit
     *     deducts the limit, the gifts past it are no deduction's (s. 118.1(1)) and the year before may take them, so
     *     it is held there
     * @param heldSeparate  each separate return's the same
     * @param cut           each dying person's gifts of the year of death its returns had claimed that went back
     * @param mayTake       each dying person's most the year before may claim
     * @param shortfall     each dying person's claim past it, none at nil
     * @param earlier       each dying person's earlier gifts a rise takes before any of the year of death's (s.
     *     118.1(2.1)), past its claim as last assessed
     * @param expiredOwn    each person's own gifts of the year before's fifth preceding year left unclaimed after the
     *     carry-back (s. 118.1(1): within the year before's five years and no later return's)
     * @param expiredPool   the household's gifts of that year left unclaimed after the carry-back
     */
    @Builder
    record Plan(
            Map<PersonId, Money> claims,
            Map<PersonId, Money> ownBack,
            Map<PersonId, Money> madeBack,
            Map<PersonId, Money> estateBack,
            Map<PersonId, Map<Year, Money>> ownTaken,
            Map<Year, Money> poolTaken,
            Map<PersonId, Money> finalClaims,
            Map<PersonId, Money> separateClaims,
            Map<PersonId, Money> heldFinal,
            Map<PersonId, Money> heldSeparate,
            Map<PersonId, Money> cut,
            Map<PersonId, Money> mayTake,
            Map<PersonId, Money> shortfall,
            Map<PersonId, Money> earlier,
            Map<PersonId, Money> expiredOwn,
            Money expiredPool) {

        Plan {
            claims = unmodifiableMap(new LinkedHashMap<>(claims));
            ownBack = unmodifiableMap(new LinkedHashMap<>(ownBack));
            madeBack = unmodifiableMap(new LinkedHashMap<>(madeBack));
            estateBack = unmodifiableMap(new LinkedHashMap<>(estateBack));
            var own = new LinkedHashMap<PersonId, Map<Year, Money>>();
            ownTaken.forEach((id, taken) -> own.put(id, unmodifiableMap(new TreeMap<>(taken))));
            ownTaken = unmodifiableMap(own);
            poolTaken = unmodifiableMap(new TreeMap<>(poolTaken));
            finalClaims = unmodifiableMap(new LinkedHashMap<>(finalClaims));
            separateClaims = unmodifiableMap(new LinkedHashMap<>(separateClaims));
            heldFinal = unmodifiableMap(new LinkedHashMap<>(heldFinal));
            heldSeparate = unmodifiableMap(new LinkedHashMap<>(heldSeparate));
            cut = unmodifiableMap(new LinkedHashMap<>(cut));
            mayTake = unmodifiableMap(new LinkedHashMap<>(mayTake));
            shortfall = unmodifiableMap(new LinkedHashMap<>(shortfall));
            earlier = unmodifiableMap(new LinkedHashMap<>(earlier));
            expiredOwn = unmodifiableMap(new LinkedHashMap<>(expiredOwn));
            requireNonNull(expiredPool);
        }

        boolean rises() {
            return !claims.isEmpty();
        }

        /**
         * Whether the person's claim carries back any of the year of death's gifts: a rise of earlier gifts alone
         * carries none (s. 118.1(2.1)), so isn't a carry-back (s. 152(6)(c)).
         */
        boolean carriesBack(PersonId id) {
            return ownBack.getOrDefault(id, Money.ZERO)
                    .plus(madeBack.getOrDefault(id, Money.ZERO))
                    .plus(estateBack.getOrDefault(id, Money.ZERO))
                    .isPositive();
        }
    }

    /**
     * A year's returns' claims of gifts as filed, by person: the final return's line 34000 and an elected separate
     * return's.
     */
    @Builder
    record Claims(Map<PersonId, Money> finalReturn, Map<PersonId, Money> separate) {

        Claims {
            finalReturn = unmodifiableMap(new LinkedHashMap<>(finalReturn));
            separate = unmodifiableMap(new LinkedHashMap<>(separate));
        }

        /** A year's claims as its returns filed them. */
        static Claims of(PersonalTaxResponse filed) {
            var finalReturn = new LinkedHashMap<PersonId, Money>();
            var separate = new LinkedHashMap<PersonId, Money>();
            filed.people().forEach((id, person) -> {
                finalReturn.put(id, person.tax().findAllowableDonations().orElse(Money.ZERO));
                separate.put(id, person.tax().findRightsOrThingsDonations().orElse(Money.ZERO));
            });
            return Claims.builder().finalReturn(finalReturn).separate(separate).build();
        }

        Money total(PersonId id) {
            return finalReturn.getOrDefault(id, Money.ZERO).plus(separate.getOrDefault(id, Money.ZERO));
        }

        Money onFinal(PersonId id) {
            return finalReturn.getOrDefault(id, Money.ZERO);
        }

        Money onSeparate(PersonId id) {
            return separate.getOrDefault(id, Money.ZERO);
        }
    }

    /** A year's request and its returns' gift claims as filed. */
    @Builder(toBuilder = true)
    record FiledYear(PersonalTaxRequest request, Claims claims) {

        FiledYear {
            requireNonNull(request);
            requireNonNull(claims);
        }
    }

    /**
     * The year before as the year of death's claims leave it.
     *
     * @param yearBeforeFiled the year before's request and claims, as the losses carried back leave it
     * @param lossYearFiled   the year of death's request and claims, as the losses carried back leave it, nothing carried back
     * @param given      each dying person's year before claim given, in the year of death's order
     * @param limits     each one's year before line 9 limit (all of net income)
     * @param giftYears  the years a gift carries forward (s. 118.1(1), "the 5 preceding taxation years")
     */
    static Plan plan(
            FiledYear yearBeforeFiled,
            FiledYear lossYearFiled,
            Map<PersonId, Money> given,
            Map<PersonId, Money> limits,
            int giftYears) {
        PersonalTaxRequest yearBefore = yearBeforeFiled.request();
        Claims yearBeforeClaims = yearBeforeFiled.claims();
        PersonalTaxRequest lossYear = lossYearFiled.request();
        Claims lossYearClaims = lossYearFiled.claims();
        Year y = yearBefore.getYear();
        Year death = lossYear.getYear();
        var before = Left.of(yearBefore, yearBeforeClaims, giftYears, true);
        var left = Left.of(lossYear, lossYearClaims, giftYears, true);
        var gross = Left.of(lossYear, lossYearClaims, giftYears, false);
        var current = Current.of(lossYear, left);
        var claims = new LinkedHashMap<PersonId, Money>();
        var ownBack = new LinkedHashMap<PersonId, Money>();
        var madeBack = new LinkedHashMap<PersonId, Money>();
        var estateBack = new LinkedHashMap<PersonId, Money>();
        var ownTaken = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var poolTaken = new TreeMap<Year, Money>();
        var cut = new LinkedHashMap<PersonId, Money>();
        var ownCuts = new LinkedHashMap<PersonId, Money>();
        var first = new LinkedHashSet<PersonId>();
        Money poolCut = Money.ZERO;
        var mayTake = new LinkedHashMap<PersonId, Money>();
        var shortfall = new LinkedHashMap<PersonId, Money>();
        var earlier = new LinkedHashMap<PersonId, Money>();
        for (var p : lossYear.getPeople()) {
            var id = p.getId();
            Money claim = given.get(id);
            if (claim == null || p.findDateOfDeath().isEmpty()) {
                continue;
            }
            Money base = yearBeforeClaims.onFinal(id);
            Money rise =
                    claim.min(limits.getOrDefault(id, Money.ZERO)).minus(base).atLeastZero();
            Money takeable = Money.ZERO;
            Money taken = Money.ZERO;
            for (Year k = y.minusYears(giftYears); !k.isAfter(y); k = k.plusYears(1)) {
                boolean reached = !k.isBefore(death.minusYears(giftYears));
                Money own = before.own(id, k);
                if (reached) {
                    own = own.minus(gross.own(id, k).minus(left.own(id, k))).atLeastZero();
                }
                takeable = takeable.plus(own);
                Money t = rise.min(own);
                before.takeOwn(id, k, t);
                if (reached) {
                    Money carried = t.min(left.own(id, k));
                    left.takeOwn(id, k, carried);
                    gross.takeOwn(id, k, carried);
                    if (carried.isPositive()) {
                        ownTaken.computeIfAbsent(id, _ -> new TreeMap<>()).merge(k, carried, Money::plus);
                    }
                }
                rise = rise.minus(t);
                taken = taken.plus(t);
                Money pool = before.pool(k);
                if (reached) {
                    pool = pool.minus(gross.pool(k).minus(left.pool(k))).atLeastZero();
                }
                takeable = takeable.plus(pool);
                t = rise.min(pool);
                before.takePool(k, t);
                if (reached) {
                    Money carried = t.min(left.pool(k));
                    left.takePool(k, carried);
                    gross.takePool(k, carried);
                    if (carried.isPositive()) {
                        poolTaken.merge(k, carried, Money::plus);
                    }
                }
                rise = rise.minus(t);
                taken = taken.plus(t);
            }
            earlier.put(id, takeable);
            // Reading 7: of the year of death's, the person's own its returns left first, then the pooled ones they
            // made, then their estate's, made after them (s. 118.1(2.1)); then, in the same order, those its returns
            // claimed, those claims cut.
            Money ownLeft = current.take(current.ownLeft, id, rise);
            rise = rise.minus(ownLeft);
            Money madeLeft = current.take(current.madeLeft, id, rise);
            rise = rise.minus(madeLeft);
            Money estateLeft = current.take(current.estateLeft, id, rise);
            rise = rise.minus(estateLeft);
            Money ownClaimed = current.take(current.ownClaimed, id, rise);
            rise = rise.minus(ownClaimed);
            Money madeClaimed = current.take(current.madeClaimed, id, rise);
            rise = rise.minus(madeClaimed);
            Money estateClaimed = current.take(current.estateClaimed, id, rise);
            rise = rise.minus(estateClaimed);
            takeable = takeable.plus(ownLeft)
                    .plus(current.ownLeft.getOrDefault(id, Money.ZERO))
                    .plus(madeLeft)
                    .plus(current.madeLeft.getOrDefault(id, Money.ZERO))
                    .plus(estateLeft)
                    .plus(current.estateLeft.getOrDefault(id, Money.ZERO))
                    .plus(ownClaimed)
                    .plus(current.ownClaimed.getOrDefault(id, Money.ZERO))
                    .plus(madeClaimed)
                    .plus(current.madeClaimed.getOrDefault(id, Money.ZERO))
                    .plus(estateClaimed)
                    .plus(current.estateClaimed.getOrDefault(id, Money.ZERO));
            taken = taken.plus(ownLeft)
                    .plus(madeLeft)
                    .plus(estateLeft)
                    .plus(ownClaimed)
                    .plus(madeClaimed)
                    .plus(estateClaimed);
            ownBack.put(id, ownLeft.plus(ownClaimed));
            madeBack.put(id, madeLeft.plus(madeClaimed));
            estateBack.put(id, estateLeft.plus(estateClaimed));
            ownCuts.put(id, ownClaimed.plus(estateClaimed));
            first.add(id);
            poolCut = poolCut.plus(madeClaimed);
            cut.put(id, ownClaimed.plus(madeClaimed).plus(estateClaimed));
            mayTake.put(id, base.plus(takeable));
            if (rise.isPositive()) {
                shortfall.put(id, rise);
            }
            if (taken.isPositive()) {
                claims.put(id, base.plus(taken));
            }
        }
        var finalClaims = new LinkedHashMap<PersonId, Money>();
        var separateClaims = new LinkedHashMap<PersonId, Money>();
        var heldFinal = new LinkedHashMap<PersonId, Money>();
        var heldSeparate = new LinkedHashMap<PersonId, Money>();
        var order = new ArrayList<PersonId>(first);
        lossYear.getPeople().stream()
                .map(PersonalTaxRequest.Taxpayer::getId)
                .filter(id -> !order.contains(id))
                .forEach(order::add);
        Money pool = poolCut;
        for (var id : order) {
            Money onFinal = lossYearClaims.onFinal(id);
            Money onSeparate = lossYearClaims.onSeparate(id);
            Money personCut = ownCuts.getOrDefault(id, Money.ZERO);
            // Of the year's pooled gifts that went back, only the claims that took them are cut by them.
            Money room = onFinal.plus(onSeparate)
                    .minus(personCut)
                    .atLeastZero()
                    .min(current.poolClaimed.getOrDefault(id, Money.ZERO));
            Money fromPool = pool.min(room);
            pool = pool.minus(fromPool);
            personCut = personCut.plus(fromPool);
            if (!personCut.isPositive()) {
                heldFinal.put(id, onFinal);
                heldSeparate.put(id, onSeparate);
                continue;
            }
            Money fromFinal = personCut.min(onFinal);
            finalClaims.put(id, onFinal.minus(fromFinal));
            separateClaims.put(id, onSeparate.minus(personCut.minus(fromFinal)).atLeastZero());
        }
        Year expired = y.minusYears(giftYears);
        var expiredOwn = new LinkedHashMap<PersonId, Money>();
        yearBefore.getPeople().forEach(p -> expiredOwn.put(p.getId(), before.own(p.getId(), expired)));
        return Plan.builder()
                .claims(claims)
                .ownBack(ownBack)
                .madeBack(madeBack)
                .estateBack(estateBack)
                .ownTaken(ownTaken)
                .poolTaken(poolTaken)
                .finalClaims(finalClaims)
                .separateClaims(separateClaims)
                .heldFinal(heldFinal)
                .heldSeparate(heldSeparate)
                .cut(cut)
                .mayTake(mayTake)
                .shortfall(shortfall)
                .earlier(earlier)
                .expiredOwn(expiredOwn)
                .expiredPool(before.pool(expired))
                .build();
    }

    /**
     * The gifts of the year before's fifth preceding year (s. 118.1(1) "total charitable gifts": within its five years
     * and no later return's) that the year before's own filing leaves unclaimed for {@code id}: their own and the
     * household's.
     */
    static Money unclaimedExpired(PersonalTaxRequest yearBefore, Claims yearBeforeClaims, PersonId id, int giftYears) {
        Year expired = yearBefore.getYear().minusYears(giftYears);
        var left = Left.of(yearBefore, yearBeforeClaims, giftYears, true);
        return left.own(id, expired).plus(left.pool(expired));
    }

    /**
     * A year's gifts left after its returns' claims (or all of them), by the year made, the year and the {@code
     * giftYears} before: each person's own and the household's pool, consumed oldest first, each year's own before its
     * pool (s. 118.1(2.1)), a couple's first person's draw on the pool held to what the second's claim past their own
     * leaves (as the year's carry-forward has it); and each one's claim left for the year's own gifts ({@code atYear}).
     */
    private static final class Left {

        private final Map<PersonId, TreeMap<Year, Money>> own = new LinkedHashMap<>();
        private final TreeMap<Year, Money> pool = new TreeMap<>();
        private final Map<PersonId, Money> atYear = new LinkedHashMap<>();

        static Left of(PersonalTaxRequest request, Claims claims, int giftYears, boolean claimed) {
            var left = new Left();
            var people = request.getPeople();
            Year year = request.getYear();
            var remaining = new ArrayList<Money>();
            for (var p : people) {
                remaining.add(claimed ? claims.total(p.getId()) : Money.ZERO);
            }
            Money totalPool = Money.ZERO;
            var ownAvailable = new ArrayList<Money>(Collections.nCopies(people.size(), Money.ZERO));
            for (Year k = year.minusYears(giftYears); !k.isAfter(year); k = k.plusYears(1)) {
                totalPool = totalPool.plus(poolAt(request, k));
                for (int i = 0; i < people.size(); i++) {
                    ownAvailable.set(i, ownAvailable.get(i).plus(ownAt(request, people.get(i), k)));
                }
            }
            Money firstPoolLeft = people.size() < 2
                    ? totalPool
                    : totalPool
                            .minus(remaining
                                    .get(1)
                                    .minus(ownAvailable.get(1))
                                    .minus(people.get(1).getEstateGiftsItMayClaim())
                                    .atLeastZero())
                            .atLeastZero();
            for (Year k = year.minusYears(giftYears); !k.isAfter(year); k = k.plusYears(1)) {
                if (k.equals(year)) {
                    for (int i = 0; i < people.size(); i++) {
                        left.atYear.put(people.get(i).getId(), remaining.get(i));
                    }
                }
                for (int i = 0; i < people.size(); i++) {
                    var p = people.get(i);
                    Money mine = ownAt(request, p, k);
                    Money used = remaining.get(i).min(mine);
                    remaining.set(i, remaining.get(i).minus(used));
                    left.own.computeIfAbsent(p.getId(), _ -> new TreeMap<>()).put(k, mine.minus(used));
                }
                Money ofYear = poolAt(request, k);
                Money used = people.isEmpty()
                        ? Money.ZERO
                        : remaining.getFirst().min(ofYear).min(firstPoolLeft);
                if (!people.isEmpty()) {
                    remaining.set(0, remaining.getFirst().minus(used));
                }
                firstPoolLeft = firstPoolLeft.minus(used);
                Money rest = ofYear.minus(used);
                if (people.size() > 1) {
                    Money second = remaining.get(1).min(rest);
                    remaining.set(1, remaining.get(1).minus(second));
                    rest = rest.minus(second);
                }
                left.pool.put(k, rest);
            }
            return left;
        }

        private static Money ownAt(PersonalTaxRequest request, PersonalTaxRequest.Taxpayer p, Year k) {
            return k.equals(request.getYear())
                    ? p.getOwnGifts()
                    : p.getOwnGiftsCarriedForward().getOrDefault(k, Money.ZERO);
        }

        private static Money poolAt(PersonalTaxRequest request, Year k) {
            return k.equals(request.getYear())
                    ? request.getDonations()
                    : request.getDonationsCarriedForward().getOrDefault(k, Money.ZERO);
        }

        Money own(PersonId id, Year k) {
            return own.getOrDefault(id, new TreeMap<>()).getOrDefault(k, Money.ZERO);
        }

        Money pool(Year k) {
            return pool.getOrDefault(k, Money.ZERO);
        }

        void takeOwn(PersonId id, Year k, Money amount) {
            var mine = own.get(id);
            if (mine != null && mine.containsKey(k)) {
                mine.put(k, mine.get(k).minus(amount));
            }
        }

        void takePool(Year k, Money amount) {
            if (pool.containsKey(k)) {
                pool.put(k, pool.get(k).minus(amount));
            }
        }
    }

    /**
     * The year of death's own gifts as its returns' claims leave them (Reading 7: which receipts the returns claim is
     * the claimants' choice): past the earlier years' gifts each claim takes first, a survivor's claim takes their own
     * gifts of the year, then the year's pool; a dying person's the pool first, then their own; of the pool, the gifts
     * no dying person made first, then those they made. By person: the own gifts left and claimed, and the pooled ones
     * each made, left and claimed.
     */
    private static final class Current {

        private final Map<PersonId, Money> ownLeft = new LinkedHashMap<>();
        private final Map<PersonId, Money> ownClaimed = new LinkedHashMap<>();
        private final Map<PersonId, Money> madeLeft = new LinkedHashMap<>();
        private final Map<PersonId, Money> madeClaimed = new LinkedHashMap<>();
        private final Map<PersonId, Money> estateLeft = new LinkedHashMap<>();
        private final Map<PersonId, Money> estateClaimed = new LinkedHashMap<>();
        /** Each one's claims of the year's pool. */
        private final Map<PersonId, Money> poolClaimed = new LinkedHashMap<>();

        static Current of(PersonalTaxRequest lossYear, Left left) {
            var current = new Current();
            var people = lossYear.getPeople();
            Money pool = lossYear.getDonations();
            Money made = Money.ZERO;
            for (var p : people) {
                if (p.findDateOfDeath().isPresent()) {
                    made = made.plus(p.getGiftsMadeByThem());
                }
            }
            Money available = pool;
            var ownUsed = new LinkedHashMap<PersonId, Money>();
            var estateUsed = new LinkedHashMap<PersonId, Money>();
            for (int pass = 0; pass < 2; pass++) {
                for (var p : people) {
                    boolean dies = p.findDateOfDeath().isPresent();
                    if (dies != (pass == 1)) {
                        continue;
                    }
                    Money claim = left.atYear.getOrDefault(p.getId(), Money.ZERO);
                    Money own = p.getOwnGifts();
                    if (!dies) {
                        Money mine = claim.min(own);
                        ownUsed.put(p.getId(), mine);
                        claim = claim.minus(mine);
                    }
                    // A dying person's draw on the pool leaves what the dying after them can't take of their own:
                    // the claims are as filed, so every one is met, each gift once.
                    Money later = dies ? laterNeed(people, p, left) : Money.ZERO;
                    Money fromPool = claim.min(available.minus(later).atLeastZero());
                    available = available.minus(fromPool);
                    current.poolClaimed.put(p.getId(), fromPool);
                    if (dies) {
                        Money mine = claim.minus(fromPool).min(own);
                        ownUsed.put(p.getId(), mine);
                        estateUsed.put(
                                p.getId(), claim.minus(fromPool).minus(mine).min(p.getEstateGifts()));
                    }
                }
            }
            Money madeUsed =
                    pool.minus(available).minus(pool.minus(made).atLeastZero()).atLeastZero();
            for (var p : people) {
                var id = p.getId();
                current.ownLeft.put(id, p.getOwnGifts().minus(ownUsed.getOrDefault(id, Money.ZERO)));
                current.ownClaimed.put(id, ownUsed.getOrDefault(id, Money.ZERO));
                Money estate = p.findDateOfDeath().isPresent() ? p.getEstateGifts() : Money.ZERO;
                Money estateClaimed = estateUsed.getOrDefault(id, Money.ZERO);
                current.estateLeft.put(id, estate.minus(estateClaimed));
                current.estateClaimed.put(id, estateClaimed);
                Money theirs = p.findDateOfDeath().isPresent() ? p.getGiftsMadeByThem() : Money.ZERO;
                Money claimed = madeUsed.min(theirs);
                madeUsed = madeUsed.minus(claimed);
                current.madeLeft.put(id, theirs.minus(claimed));
                current.madeClaimed.put(id, claimed);
            }
            return current;
        }

        /** What the dying people after {@code p} claim of the year's gifts past their own. */
        private static Money laterNeed(
                List<PersonalTaxRequest.Taxpayer> people, PersonalTaxRequest.Taxpayer p, Left left) {
            Money need = Money.ZERO;
            boolean after = false;
            for (var q : people) {
                if (after && q.findDateOfDeath().isPresent()) {
                    need = need.plus(left.atYear
                            .getOrDefault(q.getId(), Money.ZERO)
                            .minus(q.getOwnGifts())
                            .minus(q.getEstateGifts())
                            .atLeastZero());
                }
                after = after || q.getId().equals(p.getId());
            }
            return need;
        }

        /** Up to {@code most} of {@code id}'s in {@code from}, taken from it. */
        Money take(Map<PersonId, Money> from, PersonId id, Money most) {
            Money there = from.getOrDefault(id, Money.ZERO);
            Money taken = most.min(there).atLeastZero();
            from.put(id, there.minus(taken));
            return taken;
        }
    }
}
