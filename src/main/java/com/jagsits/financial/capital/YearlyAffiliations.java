package com.jagsits.financial.capital;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest.YearAffiliations;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.affiliation.AffiliatedPersons;
import com.jagsits.financial.common.affiliation.ShareControllers;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PartyId;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Who is affiliated each year (s. 251.1), from the request's spouses, shareholdings, and trusts' beneficiaries and
 * contributors, by {@link AffiliatedPersons}. A registered plan's trust, its owner its majority-interest beneficiary and
 * contributor, is affiliated with whoever is so with its owner read without (g), and by (h) with a personal trust. A
 * year not given takes the nearest earlier year's, or the first. From a person's death no one is affiliated with them,
 * themselves included (they own nothing, s. 70(5)): the year's facts are read without their spouses (a marriage ends
 * with the death, a common-law partner is one who "cohabits at that time", s. 248(1)) and their interests as a trust's
 * beneficiary; the shares the year gives them stand for whoever took them at the death.
 */
public final class YearlyAffiliations {

    private final NavigableMap<Year, YearAffiliations> facts = new TreeMap<>();
    private final Map<When, Affiliated> cache = new HashMap<>();
    private final Map<PartyId, LocalDate> deaths = new HashMap<>();
    private final @Nullable LocalDate earliestDeath;
    /** Each year's time where no one dies: the same for every day of it. */
    private final Map<Year, When> living = new HashMap<>();

    YearlyAffiliations(List<YearAffiliations> affiliations, List<CapitalPropertyRequest.Person> people) {
        affiliations.forEach(a -> facts.put(a.getYear(), a));
        LocalDate earliest = null;
        for (var p : people) {
            var death = p.findDateOfDeath();
            if (death.isPresent()) {
                var d = death.get();
                deaths.put(p.getId(), d);
                if (earliest == null || d.isBefore(earliest)) {
                    earliest = d;
                }
            }
        }
        earliestDeath = earliest;
    }

    /**
     * The facts at a time: a year's, and who has died by then.
     *
     * @param year the year whose facts are read (a year not given, the nearest earlier one's)
     * @param dead the people dead by then
     */
    @Builder(toBuilder = true)
    record When(Year year, Set<PartyId> dead) {
        When {
            requireNonNull(year);
            dead = Set.copyOf(dead);
        }
    }

    /**
     * On a day, before its end (a trade's time, a day's first instant) or at it: a death is read at its day's end,
     * after the day's trades.
     */
    When at(LocalDate date, boolean atEnd) {
        var floor = facts.floorKey(Year.from(date));
        Year year = floor != null ? floor : facts.isEmpty() ? Year.from(date) : facts.firstKey();
        if (earliestDeath == null || date.isBefore(earliestDeath)) {
            return living.computeIfAbsent(
                    year, y -> When.builder().year(y).dead(Set.of()).build());
        }
        var dead = new HashSet<PartyId>();
        for (var entry : deaths.entrySet()) {
            var death = entry.getValue();
            if (death.isBefore(date) || (atEnd && death.equals(date))) {
                dead.add(entry.getKey());
            }
        }
        return When.builder().year(year).dead(dead).build();
    }

    /** Each death's day: a period beginning the next may find their holdings no affiliate's. */
    Set<LocalDate> deaths() {
        return Set.copyOf(deaths.values());
    }

    /**
     * A registered plan's trust by (g)(ii), read without (g): no personal trust's links reach it through its owner; and
     * by (h) with a personal trust (its owner its only beneficiary, a group of one, and its contributor).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(1)", name = "Affiliated persons")
    @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(1)(g)", name = "Affiliated persons")
    boolean affiliated(Holder a, Holder b, When when) {
        if (when.dead().contains(a.party()) || when.dead().contains(b.party())) {
            return false;
        }
        if (a.party().equals(b.party())) {
            return true;
        }
        var in = in(when);
        var persons = in.persons();
        if (!(a instanceof Holder.Plan || b instanceof Holder.Plan)) {
            return persons.isAffiliated(a.party(), b.party());
        }
        if (persons.isAffiliatedWithoutTrusts(a.party(), b.party())) {
            return true;
        }
        boolean aIsPlan = a instanceof Holder.Plan;
        var plan = aIsPlan ? a : b;
        var other = aIsPlan ? b : a;
        var trust = in.trusts().get(other.party());
        return other instanceof Holder.Taxpayer && trust != null && persons.trustsAffiliated(planFacts(plan), trust);
    }

    private static AffiliatedPersons.TrustFacts planFacts(Holder plan) {
        var owner = plan.party();
        return AffiliatedPersons.TrustFacts.builder()
                .trust(owner)
                .beneficiaries(List.of(owner))
                .groups(List.of(Set.of(owner)))
                .contributors(List.of(owner))
                .build();
    }

    @Builder(toBuilder = true)
    private record Affiliated(AffiliatedPersons persons, Map<PartyId, AffiliatedPersons.TrustFacts> trusts) {

        Affiliated {
            trusts = Maps.copyOf(trusts);
        }
    }

    private Affiliated in(When when) {
        var given = facts.get(when.year());
        if (given == null) {
            return Affiliated.builder()
                    .persons(new AffiliatedPersons(List.of(), _ -> Map.of()))
                    .trusts(Map.of())
                    .build();
        }
        return cache.computeIfAbsent(when, _ -> {
            var year = without(given, when.dead());
            var trusts = trusts(year);
            var byTrust = new HashMap<PartyId, AffiliatedPersons.TrustFacts>();
            trusts.forEach(t -> byTrust.put(t.trust(), t));
            return Affiliated.builder()
                    .persons(of(year, trusts))
                    .trusts(byTrust)
                    .build();
        });
    }

    /** The year's facts without the dead's spouses and their interests as a trust's beneficiary. */
    private static YearAffiliations without(YearAffiliations year, Set<PartyId> dead) {
        if (dead.isEmpty()) {
            return year;
        }
        return year.toBuilder()
                .spouses(year.getSpouses().stream()
                        .filter(s -> !dead.contains(s.getFirst()) && !dead.contains(s.getSecond()))
                        .toList())
                .trusts(year.getTrusts().stream()
                        .map(t -> t.toBuilder()
                                .majorityInterestBeneficiaryIds(t.getMajorityInterestBeneficiaryIds().stream()
                                        .filter(b -> !dead.contains(b))
                                        .toList())
                                .majorityInterestGroups(t.getMajorityInterestGroups().stream()
                                        .filter(g ->
                                                g.getBeneficiaryIds().stream().noneMatch(dead::contains))
                                        .toList())
                                .build())
                        .toList())
                .build();
    }

    /** The year's affiliated persons as the calculator works them out from its facts. */
    public static AffiliatedPersons of(YearAffiliations year) {
        return of(year, trusts(year));
    }

    private static AffiliatedPersons of(YearAffiliations year, List<AffiliatedPersons.TrustFacts> trusts) {
        var spouses = year.getSpouses().stream()
                .map(s -> AffiliatedPersons.Spouses.builder()
                        .first(s.getFirst())
                        .second(s.getSecond())
                        .build())
                .toList();
        var connected = year.getConnectedIndividuals().stream()
                .map(c -> AffiliatedPersons.Spouses.builder()
                        .first(c.getFirst())
                        .second(c.getSecond())
                        .build())
                .toList();
        var parties = new LinkedHashSet<PartyId>();
        year.getCorporations().forEach(held -> {
            parties.add(held.getCorporationId());
            held.getShareholders().forEach(h -> parties.add(h.getHolderId()));
        });
        return new AffiliatedPersons(
                spouses, new ShareControllers(year.getCorporations(), List.copyOf(parties)), trusts, connected);
    }

    private static List<AffiliatedPersons.TrustFacts> trusts(YearAffiliations year) {
        return year.getTrusts().stream()
                .map(t -> AffiliatedPersons.TrustFacts.builder()
                        .trust(t.getTrustId())
                        .beneficiaries(t.getMajorityInterestBeneficiaryIds())
                        .groups(t.getMajorityInterestGroups().stream()
                                .map(g -> Set.copyOf(g.getBeneficiaryIds()))
                                .toList())
                        .contributors(t.getContributorIds())
                        .build())
                .toList();
    }
}
