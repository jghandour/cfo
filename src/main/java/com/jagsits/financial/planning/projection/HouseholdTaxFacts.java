package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.ClaimedDependant;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.business.BusinessYears;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.shareholder.InheritedShares;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What the household's tax reads of the plan and the run's decisions, the same in every round of a run: built once
 * where the run starts, each round's {@link HouseholdTax} its returns, their settlement and the carry-forward and
 * carry-back books on top of it. What the run books into a year (medical expenses, gifts, child care, a separation's
 * income, split income) is the round's, kept by {@link HouseholdTax}.
 *
 * @param pensionSplitting      each year's pension income splitting (T1032): the run's decision, else the plan's
 * @param dependantIncomes      the plan's dependants' own incomes, for their returns
 * @param supporters            who of a couple supports their spouse for the spouse amount (ITA s. 118(1)(a)), as the plan names them
 * @param charitableGiftsByWill by each who dies in the plan's years, their will's gifts to charities at the death
 *                              (DatedPlan)
 * @param decidedAfterRun       the death years whose carry-backs are decided after the run ({@link #decidedAfterRun})
 */
@Builder(toBuilder = true)
record HouseholdTaxFacts(
        Timeline timeline,
        LifeEvents events,
        Market market,
        LawChanges lawChanges,
        Function<Year, PensionSplitting> pensionSplitting,
        List<Dependant> dependants,
        DependantIncomes dependantIncomes,
        Set<PersonId> supporters,
        Map<PersonId, Money> charitableGiftsByWill,
        Set<Year> decidedAfterRun,
        Map<Year, Map<PersonId, Money>> homeBuyersAmounts,
        Map<CorporationId, TosiFree> tosiFree,
        BusinessYears businessYears) {

    HouseholdTaxFacts {
        requireNonNull(timeline);
        requireNonNull(events);
        requireNonNull(market);
        requireNonNull(lawChanges);
        requireNonNull(pensionSplitting);
        dependants = List.copyOf(dependants);
        requireNonNull(dependantIncomes);
        supporters = Set.copyOf(supporters);
        charitableGiftsByWill = Map.copyOf(charitableGiftsByWill);
        decidedAfterRun = Set.copyOf(decidedAfterRun);
        homeBuyersAmounts = homeBuyersAmounts == null ? Map.of() : Maps.copyOf(homeBuyersAmounts);
        tosiFree = tosiFree == null ? Map.of() : Map.copyOf(tosiFree);
        businessYears = businessYears == null ? BusinessYears.NONE : businessYears;
    }

    /** Home buyers' amount (ITA s. 118.05, T1 line 31270) claimed in the year of a qualifying home purchase. */
    Money homeBuyersAmount(Year year, PersonId personId) {
        return homeBuyersAmounts.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }

    /** The year's pension income splitting (T1032). */
    PensionSplitting splitting(Year year) {
        return pensionSplitting.apply(year);
    }

    /**
     * The death years whose carry-backs are decided after the run ({@link CarryBackBook#decideAfterRun}): the last,
     * its final returns filed with its real estate's and shares' gains (s. 70(5)); and, where the plan has
     * corporations, an earlier one in which someone dies whose shares no one in the plan inherits (PlanEstates: taxed
     * at that death). One whose shares come to nothing is decided after the run all the same, its figures the same.
     */
    static Set<Year> decidedAfterRun(Timeline timeline, LifeEvents events, boolean corporations) {
        var years = new TreeSet<Year>();
        Year last = timeline.getLastYear();
        for (var person : timeline.people()) {
            var id = person.getId();
            timeline.years()
                    .filter(y -> events.diesIn(id, y))
                    .filter(y -> y.equals(last)
                            || (corporations && InheritedShares.heir(events, id).isEmpty()))
                    .forEach(years::add);
        }
        return Set.copyOf(years);
    }

    /**
     * Of the household's gifts of the year, each person dying in it made (s. 118.1(1) "total charitable gifts"
     * (c)(i)(B): those their final return may carry back to the year before): on or before the day of death, those
     * naming them the donor, but their own (made after a separation in the year, {@link #ownGifts}), and those naming no
     * one given on a day they had no spouse, the household being theirs alone. A couple's gift naming no donor stays the
     * pool, the survivor's to claim (docs/model/projection.md, Gifts carried back at a death).
     */
    Map<PersonId, Money> madeByThem(
            Year year, Map<PersonId, Map<LocalDate, Money>> donorGifts, Map<LocalDate, Money> unnamedGifts) {
        var made = new HashMap<PersonId, Money>();
        for (var person : timeline.people()) {
            var id = person.getId();
            var death = events.deathIn(id, year);
            if (death == null) {
                continue;
            }
            Money gifts = Money.ZERO;
            for (var gift : donorGifts.getOrDefault(id, Map.of()).entrySet()) {
                if (!gift.getKey().isAfter(death) && !isOwnGift(id, gift.getKey(), year)) {
                    gifts = gifts.plus(gift.getValue());
                }
            }
            for (var gift : unnamedGifts.entrySet()) {
                if (!gift.getKey().isAfter(death)
                        && events.affiliatedSpousesOn(id, gift.getKey()).isEmpty()) {
                    gifts = gifts.plus(gift.getValue());
                }
            }
            if (gifts.isPositive()) {
                made.put(id, gifts);
            }
        }
        return Map.copyOf(made);
    }

    /** Each donor's gifts of the year that are theirs alone ({@link #isOwnGift}): the rest are the household's pool. */
    Map<PersonId, Money> ownGifts(Year year, Map<PersonId, Map<LocalDate, Money>> donorGifts) {
        var own = new HashMap<PersonId, Money>();
        donorGifts.forEach((donor, gifts) -> gifts.forEach((date, amount) -> {
            if (isOwnGift(donor, date, year)) {
                own.merge(donor, amount, Money::plus);
            }
        }));
        return Map.copyOf(own);
    }

    /**
     * Whether a donor's gift is theirs alone (s. 118.1(1) "total charitable gifts" (c)(i)(A): a gift made by the
     * individual, or their spouse or common-law partner, read at the gift's date), not the household's pool, which
     * only spouses share: given on a day the donor had no spouse or common-law partner (before a union, after a
     * common-law separation under s. 248(1), after a divorce, or after a spouse's death), where another of the plan's
     * people files a return in the year, who may not claim it.
     */
    private boolean isOwnGift(PersonId donor, LocalDate date, Year year) {
        return events.affiliatedSpousesOn(donor, date).isEmpty()
                && timeline.people().stream()
                        .anyMatch(p -> !p.getId().equals(donor) && events.isAlive(p.getId(), year));
    }

    /** The province a dependant's return is filed in: their claimant parent's, else a living descendant's, else any. */
    Province dependantProvince(Dependant dependant, @Nullable PersonId claimantParent, Year year) {
        if (claimantParent != null) {
            return timeline.getPerson(claimantParent).provinceIn(year);
        }
        for (var descendant : dependant.getDescendantIds()) {
            if (events.isAlive(descendant, year)) {
                return timeline.getPerson(descendant).provinceIn(year);
            }
        }
        for (var person : timeline.people()) {
            if (events.isAlive(person.getId(), year)) {
                return person.provinceIn(year);
            }
        }
        return timeline.people().getFirst().provinceIn(year);
    }

    /** Who claims a child in the year: a living parent, else the first of the plan's people alive; none, null. */
    @Nullable
    PersonId claimantParent(PersonId dependantId, Year year) {
        for (var parent : events.parentsOf(dependantId)) {
            if (events.isAlive(parent, year)) {
                return parent;
            }
        }
        for (var person : timeline.people()) {
            if (events.isAlive(person.getId(), year)) {
                return person.getId();
            }
        }
        return null;
    }

    /**
     * Whether what a year decided after the run changed of one's tax is their estate's: they die in it, and it is the
     * plan's last year or their estate leaves the household.
     */
    boolean estatesOwn(Year year, PersonId personId) {
        return events.diesIn(personId, year)
                && (year.equals(timeline.getLastYear()) || events.estateLeavesHousehold(personId));
    }

    /**
     * The year's amounts in the plan's order of people, whatever the map's: the returns' claims settle a tie on it
     * (HouseholdClaims), so the same plan always gives the same returns.
     */
    <V> Map<PersonId, V> inPlanOrder(Map<PersonId, V> byPerson) {
        var ordered = new LinkedHashMap<PersonId, V>();
        for (var person : timeline.people()) {
            var value = byPerson.get(person.getId());
            if (value != null) {
                ordered.put(person.getId(), value);
            }
        }
        byPerson.forEach(ordered::putIfAbsent);
        return ordered;
    }

    /** Of those dying in the year, in the plan's order, their will's gifts to charities at the death. */
    Map<PersonId, Money> willGiftsOfThoseDyingIn(Year year) {
        var gifts = new LinkedHashMap<PersonId, Money>();
        for (var person : timeline.people()) {
            var id = person.getId();
            var given = charitableGiftsByWill.get(id);
            if (given != null && events.diesIn(id, year)) {
                gifts.put(id, given);
            }
        }
        return gifts;
    }

    /** The dependants who may be claimed in the year, as the plan has them (ClaimedDependants). */
    List<ClaimedDependant> claimable(Year year) {
        return ClaimedDependants.in(year, dependants, timeline.people(), events);
    }
}
