package com.jagsits.financial.personal.tax;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CarryBackFilings;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.TreeMap;
import lombok.Builder;

/**
 * What a reworked year changes of what it carries on, as its notice of reassessment gives the next year: the
 * household's gifts not yet claimed (s. 118.1(1) "total charitable gifts" (c): those not deducted for a preceding
 * year), and each person's own changes. The losses aren't among them: the earlier years' a year deducts are
 * deducted before the loss carried back (s. 111(3)(b)), so a carry-back leaves them as they were, and what a year
 * leaves of the loss carried back is the loss year's (T1A).
 *
 * @param donations by the year made, none at nil
 * @param people    by person, none where nothing changes
 */
@Builder
record CarriedOn(Map<Year, Money> donations, Map<PersonId, Own> people) {

    static final CarriedOn NONE =
            CarriedOn.builder().donations(Map.of()).people(Map.of()).build();

    CarriedOn {
        donations = unmodifiableMap(new LinkedHashMap<>(donations));
        people = unmodifiableMap(new LinkedHashMap<>(people));
    }

    /**
     * One person's: their own gifts not yet claimed (s. 118.1(1) "total charitable gifts" (c)(i)(A)) and minimum
     * tax not yet recovered (s. 120.2(1)(a): what wasn't deducted for a preceding year), by the year each arose,
     * none at nil, and their unused tuition, federal (s. 118.61(1)) and the province's.
     */
    @Builder(toBuilder = true)
    record Own(Map<Year, Money> donations, Map<Year, Money> minimumTax, Money tuition, Money provincialTuition) {

        Own {
            donations = unmodifiableMap(new LinkedHashMap<>(donations));
            minimumTax = unmodifiableMap(new LinkedHashMap<>(minimumTax));
            requireNonNull(tuition);
            requireNonNull(provincialTuition);
        }

        boolean isNone() {
            return donations.isEmpty() && minimumTax.isEmpty() && tuition.isZero() && provincialTuition.isZero();
        }

        /** What {@code year} can reach of them ({@link CarriedOn#into}); the tuition has no limit. */
        Own reaching(Year year, int giftYears, int minimumTaxYears) {
            return toBuilder()
                    .donations(within(donations, year, giftYears))
                    .minimumTax(within(minimumTax, year, minimumTaxYears))
                    .build();
        }
    }

    boolean isNone() {
        return donations.isEmpty() && people.isEmpty();
    }

    /**
     * With the gifts' changes {@code household} and each person's {@code own} in place of these: the rest (the
     * minimum tax, the tuition) as they are.
     */
    CarriedOn withGifts(Map<Year, Money> household, Map<PersonId, Map<Year, Money>> own, Collection<PersonId> ids) {
        var changed = new LinkedHashMap<PersonId, Own>();
        for (var id : ids) {
            var was = people.get(id);
            var mine = own.getOrDefault(id, Map.of());
            var now = was == null
                    ? Own.builder()
                            .donations(mine)
                            .minimumTax(Map.of())
                            .tuition(Money.ZERO)
                            .provincialTuition(Money.ZERO)
                            .build()
                    : was.toBuilder().donations(mine).build();
            if (!now.isNone()) {
                changed.put(id, now);
            }
        }
        people.forEach((id, was) -> {
            if (!ids.contains(id)) {
                changed.put(id, was);
            }
        });
        return CarriedOn.builder().donations(household).people(changed).build();
    }

    /**
     * With what {@code plan}'s carry-back took of the earlier gifts the year of death carries in given back: what the
     * year before passes on as the losses alone leave it (the preceding years' rework takes the carry-back's share from
     * it), the year of death's carry-in before its gifts go back.
     */
    CarriedOn withGiftsTakenBack(YearBeforeGifts.Plan plan) {
        var household = new TreeMap<>(donations);
        plan.poolTaken().forEach((k, t) -> household.merge(k, t, Money::plus));
        household.values().removeIf(Money::isZero);
        var ids = new LinkedHashSet<>(people.keySet());
        ids.addAll(plan.ownTaken().keySet());
        var own = new LinkedHashMap<PersonId, Map<Year, Money>>();
        for (var id : ids) {
            var was = people.get(id);
            var mine = new TreeMap<Year, Money>(was == null ? Map.of() : was.donations());
            plan.ownTaken().getOrDefault(id, Map.of()).forEach((k, t) -> mine.merge(k, t, Money::plus));
            mine.values().removeIf(Money::isZero);
            own.put(id, mine);
        }
        return withGifts(household, own, ids);
    }

    /**
     * Without the gifts of {@code year}: a final return's gifts carried back to the year before are the loss
     * year's own, what the year before took of them taken from its pool ({@link Session#lossYear}), not carried in.
     */
    CarriedOn withoutGiftsOf(Year year) {
        var kept = new LinkedHashMap<PersonId, Own>();
        people.forEach((id, own) -> {
            var donations = new TreeMap<>(own.donations());
            donations.remove(year);
            var without = own.toBuilder().donations(donations).build();
            if (!without.isNone()) {
                kept.put(id, without);
            }
        });
        var household = new TreeMap<>(donations);
        household.remove(year);
        return CarriedOn.builder().donations(household).people(kept).build();
    }

    /** What a year's carry-forwards as reworked ({@code after}) change of them as last assessed, for its people. */
    static CarriedOn change(Collection<PersonId> filers, CarriedForward before, CarriedForward after) {
        var people = new LinkedHashMap<PersonId, Own>();
        for (var id : filers) {
            var own = Own.builder()
                    .donations(changed(
                            before.ownDonations().getOrDefault(id, Map.of()),
                            after.ownDonations().getOrDefault(id, Map.of())))
                    .minimumTax(changed(
                            before.minimumTax().getOrDefault(id, Map.of()),
                            after.minimumTax().getOrDefault(id, Map.of())))
                    .tuition(after.tuition()
                            .getOrDefault(id, Money.ZERO)
                            .minus(before.tuition().getOrDefault(id, Money.ZERO)))
                    .provincialTuition(after.provincialTuition()
                            .getOrDefault(id, Money.ZERO)
                            .minus(before.provincialTuition().getOrDefault(id, Money.ZERO)))
                    .build();
            if (!own.isNone()) {
                people.put(id, own);
            }
        }
        return CarriedOn.builder()
                .donations(changed(before.donations(), after.donations()))
                .people(people)
                .build();
    }

    private static Map<Year, Money> changed(Map<Year, Money> before, Map<Year, Money> after) {
        var change = new TreeMap<Year, Money>();
        after.forEach((year, amount) -> change.put(year, amount));
        before.forEach((year, amount) -> change.merge(year, amount.negate(), Money::plus));
        change.values().removeIf(Money::isZero);
        return change;
    }

    /**
     * What the next year reworked passes on: the household's change its own, and each person's who filed in it
     * ({@code filers}) theirs, the others' passing over it.
     */
    CarriedOn passedOn(Collection<PersonId> filers, CarriedOn changes) {
        return CarriedOn.builder()
                .donations(changes.donations())
                .people(CarryBackFilings.passedOn(people, filers, changes.people()))
                .build();
    }

    /**
     * What {@code year}'s request, a later preceding year's or the loss year's, reads of them: the household's,
     * and its own people's, each within the years it can reach. A change passed over years not filed reaches a
     * later year only where it still could: the gifts of the {@code giftYears} before it (s. 118.1(1) "total
     * charitable gifts", "the year or in any of the 5 preceding taxation years"), the minimum tax of the {@code
     * minimumTaxYears} (s. 120.2(1)(a), "the 7 taxation years immediately preceding the particular year").
     */
    CarriedOn into(PersonalTaxRequest year, int giftYears, int minimumTaxYears) {
        var reached = new LinkedHashMap<PersonId, Own>();
        CarryBackFilings.reaching(
                        people,
                        year.getPeople().stream()
                                .map(PersonalTaxRequest.Taxpayer::getId)
                                .toList())
                .forEach((id, own) -> {
                    var reaching = own.reaching(year.getYear(), giftYears, minimumTaxYears);
                    if (!reaching.isNone()) {
                        reached.put(id, reaching);
                    }
                });
        return CarriedOn.builder()
                .donations(within(donations, year.getYear(), giftYears))
                .people(reached)
                .build();
    }

    /** Those of {@code carried} of the {@code years} before {@code year}, or of it. */
    static Map<Year, Money> within(Map<Year, Money> carried, Year year, int years) {
        var within = new TreeMap<Year, Money>();
        carried.forEach((from, amount) -> {
            if (Years.between(from, year) <= years) {
                within.put(from, amount);
            }
        });
        return within;
    }

    /**
     * The year's request with its carry-ins changed, none below nil. A claim the request gives stays the
     * taxpayer's (s. 118.1(3), s. 120.2(1): "may be deducted", "as the individual claims"), a minimum tax claim
     * within the pool as given cut to the minimum tax the year may now claim (s. 120.2(1)(a): of the {@code
     * minimumTaxYears} before it) where that falls below it; one past the pool as given is the request's own, and
     * the loss year's refusals read it against the pool as reworked.
     */
    PersonalTaxRequest appliedTo(PersonalTaxRequest year, int minimumTaxYears) {
        return year.withDonationsCarriedForward(plus(year.getDonationsCarriedForward(), donations))
                .withPeople(year.getPeople().stream()
                        .map(p -> {
                            var changed = people.get(p.getId());
                            return changed == null ? p : appliedTo(year.getYear(), p, changed, minimumTaxYears);
                        })
                        .toList());
    }

    private static PersonalTaxRequest.Taxpayer appliedTo(
            Year year, PersonalTaxRequest.Taxpayer p, Own changed, int minimumTaxYears) {
        var minimumTax = plus(p.getMinimumTaxCarriedForward(), changed.minimumTax());
        Money pool = claimable(year, p.getMinimumTaxCarriedForward(), minimumTaxYears);
        var claimed = p.findMinimumTaxCarryoverClaimed()
                .map(claim ->
                        claim.isGreaterThan(pool) ? claim : claim.min(claimable(year, minimumTax, minimumTaxYears)))
                .orElse(null);
        return p.withOwnGiftsCarriedForward(plus(p.getOwnGiftsCarriedForward(), changed.donations()))
                .withMinimumTaxCarriedForward(minimumTax)
                .withMinimumTaxCarryoverClaimed(claimed)
                .withTuitionCarriedForward(
                        p.getTuitionCarriedForward().plus(changed.tuition()).atLeastZero())
                .withProvincialTuitionCarriedForward(p.getProvincialTuitionCarriedForward()
                        .plus(changed.provincialTuition())
                        .atLeastZero());
    }

    /** What {@code year} may claim of the minimum tax {@code carried} (s. 120.2(1)(a): of the years before it). */
    private static Money claimable(Year year, Map<Year, Money> carried, int minimumTaxYears) {
        return Money.sum(within(carried, year, minimumTaxYears).values());
    }

    /** {@code given} with {@code change} added, by year, none below nil and none left at nil. */
    private static Map<Year, Money> plus(Map<Year, Money> given, Map<Year, Money> change) {
        if (change.isEmpty()) {
            return given;
        }
        var sum = new TreeMap<>(given);
        change.forEach((year, amount) -> {
            Money now = sum.getOrDefault(year, Money.ZERO).plus(amount).atLeastZero();
            if (now.isZero()) {
                sum.remove(year);
            } else {
                sum.put(year, now);
            }
        });
        return sum;
    }
}
