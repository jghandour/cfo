package com.jagsits.financial.planning.shareholder;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableSet;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.association.AssociationResponse;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.investment.Affiliation;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.*;
import lombok.Builder;

/**
 * Who is affiliated with whom (ITA s. 251.1(1)) in a year, read from the association calculator's response (which
 * works (b) and (c) out, with the controllers' spouses) and a person's spouse from the plan's unions ((a)); the rule
 * is the calculator's. Each party's affiliates in a year are looked up once.
 */
public final class Affiliations implements Affiliation {

    /** As MajorityInterest's groups: past it, the groups (2^16 sets) aren't listed. */
    private static final int MOST_HEIRS_GROUPED = 16;

    private final Associations associations;
    private final List<Corporation> corporations;
    private final LifeEvents events;
    /** Each plan corporation's year end where not December 31 ({@link Corporation#findTaxYearEnd}). */
    private final Map<CorporationId, MonthDay> taxYearEnds = new HashMap<>();

    private final Map<Year, Map<PartyId, Set<PartyId>>> byYear = new HashMap<>();
    private final Map<Year, Map<CorporationId, Found>> yearsCache = new HashMap<>();

    private Affiliations(Associations associations, List<Corporation> corporations, LifeEvents events) {
        this.associations = associations;
        this.corporations = List.copyOf(corporations);
        this.events = events;
        corporations.forEach(c -> c.findTaxYearEnd().ifPresent(end -> taxYearEnds.put(c.getId(), end)));
    }

    public static Affiliation of(Associations associations, List<Corporation> corporations, LifeEvents events) {
        return new Affiliations(associations, corporations, events);
    }

    @Override
    public Set<PartyId> of(PartyId party, Year year) {
        return byYear.computeIfAbsent(year, _ -> new HashMap<>()).computeIfAbsent(party, p -> affiliated(p, year));
    }

    @Override
    public boolean isNotAtArmsLengthOn(PersonId person, CorporationId corporation, LocalDate day) {
        return associations.notAtArmsLengthOn(person, corporation, day);
    }

    /** The plan corporation's own ({@link Corporation#findTaxYearEnd}); none for one outside the plan. */
    @Override
    public Optional<MonthDay> findTaxYearEnd(CorporationId corporation) {
        return Optional.ofNullable(taxYearEnds.get(corporation));
    }

    /** The plan's deaths, each on its year's last day (Timeline.peopleEvents). */
    @Override
    public Optional<LocalDate> findDateOfDeath(PersonId person) {
        return events.findDeath(person);
    }

    /**
     * The parties' spouses (s. 251.1(1)(a)), who holds what of each corporation, one closed before the year as in its
     * last year (a year's affiliations holding all year), a trust among them (s. 251.1(4)(c): the trust, not its
     * trustee), and the majority-interest beneficiaries ((g)) of each estate among the parties or the holders (one
     * taking an account at a death as much as one holding shares); a plan trust's are TrustAffiliations'.
     */
    @Override
    public CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
        var facts = CapitalPropertyRequest.YearAffiliations.builder().year(year);
        var pairs = new HashSet<Set<PersonId>>();
        var spouses = new ArrayList<CapitalPropertyRequest.Spouses>();
        for (PartyId party : parties) {
            party.findPerson()
                    .ifPresent(person -> events.affiliatedSpouses(person, year).forEach(spouse -> {
                        if (pairs.add(Set.of(person, spouse))) {
                            spouses.add(CapitalPropertyRequest.Spouses.builder()
                                    .first(person)
                                    .second(spouse)
                                    .build());
                        }
                    }));
        }
        var trusts = new LinkedHashSet<TrustId>();
        parties.forEach(party -> party.findTrust().ifPresent(trusts::add));
        var corporationList = new ArrayList<Shareholdings>();
        for (var corporation : corporations) {
            lastShareholdings(corporation.getId(), year).ifPresent(held -> {
                corporationList.add(held);
                held.getShareholders().forEach(h -> h.getHolderId().findTrust().ifPresent(trusts::add));
            });
        }
        var trustList = new ArrayList<CapitalPropertyRequest.TrustBeneficiaries>();
        for (var trust : trusts) {
            events.findDeceasedOf(trust).ifPresent(deceased -> {
                var weights = estateBeneficiaryWeights(deceased, associations, events);
                if (!weights.isEmpty()) {
                    trustList.add(CapitalPropertyRequest.TrustBeneficiaries.builder()
                            .trustId(trust)
                            .majorityInterestBeneficiaryIds(majorityInterestBeneficiaries(weights, year))
                            .majorityInterestGroups(majorityInterestGroups(weights))
                            .contributorIds(List.of(deceased))
                            .build());
                }
            });
        }
        return facts.spouses(spouses)
                .corporations(corporationList)
                .trusts(trustList)
                .build();
    }

    /**
     * Whether the deceased's estate is affiliated with the corporation immediately after the corporation redeems every
     * share it held on {@code day} (s. 40(3.6), s. 251.1(1)(g), (b), (3)): delegated to the association calculator on
     * the day's shareholdings with the estate's redeemed shares cancelled and the estate's beneficiaries read from its
     * heirs in the plan or, where the gift over takes effect, its gift-over beneficiaries.
     */
    public static boolean estateAffiliatedAfterRedemption(
            PersonId deceased,
            CorporationId corporationId,
            LocalDate day,
            Associations associations,
            LifeEvents events) {
        if (estateBeneficiaryWeights(deceased, associations, events).isEmpty()) {
            return false;
        }
        return associations
                .afterEstateRedemption(deceased, corporationId, day)
                .map(response -> response.corporations().get(corporationId))
                .map(rel -> rel.affiliatedPersons().contains(TrustId.estateOf(deceased)))
                .orElse(false);
    }

    /**
     * Each estate beneficiary's exact share of the whole estate (s. 251.1(3)): its heirs in the plan sharing alike
     * ({@link LifeEvents#estateHeirs}), or where the will's gift over takes effect
     * ({@link LifeEvents#giftOverTakesEffect}), its gift-over beneficiaries weighted by {@code interestValue}
     * (unvalued sharing equally what the given values leave of the whole).
     */
    private static Map<PersonId, Ratio> estateBeneficiaryWeights(
            PersonId deceased, Associations associations, LifeEvents events) {
        if (events.giftOverTakesEffect(deceased)) {
            var giftOver = associations.giftOverBeneficiaries(deceased);
            if (giftOver.isEmpty()) {
                return Map.of();
            }
            Ratio left = Ratio.ONE;
            int unvalued = 0;
            for (var b : giftOver) {
                var value = b.findInterestValue();
                if (value.isPresent()) {
                    left = left.minus(Ratio.of(value.get()));
                } else {
                    unvalued++;
                }
            }
            Ratio eachUnvalued = unvalued == 0 || !left.isPositive() ? Ratio.ZERO : left.dividedBy(unvalued);
            var weights = new LinkedHashMap<PersonId, Ratio>();
            for (var b : giftOver) {
                var share = b.findInterestValue().map(Ratio::of).orElse(eachUnvalued);
                if (share.isPositive()) {
                    weights.merge(b.getId().requirePerson(), share, Ratio::plus);
                }
            }
            return weights;
        }
        var heirs = events.estateHeirs(deceased);
        if (heirs.isEmpty()) {
            return Map.of();
        }
        Ratio share = Ratio.of(1, heirs.size());
        var weights = new LinkedHashMap<PersonId, Ratio>();
        for (var heir : heirs) {
            weights.put(heir, share);
        }
        return weights;
    }

    /**
     * An estate's majority-interest beneficiaries (s. 251.1(3)): each person whose interest, "if any", together with
     * those of the beneficiaries affiliated with them (a spouse, s. 251.1(1)(a)) exceeds half the whole estate.
     */
    private List<PartyId> majorityInterestBeneficiaries(Map<PersonId, Ratio> weights, Year year) {
        return majorityInterestBeneficiaries(events, weights, year).stream()
                .<PartyId>map(p -> p)
                .toList();
    }

    private static List<PersonId> majorityInterestBeneficiaries(
            LifeEvents events, Map<PersonId, Ratio> weights, Year year) {
        var candidates = new LinkedHashSet<PersonId>(weights.keySet());
        weights.keySet().forEach(b -> candidates.addAll(events.affiliatedSpouses(b, year)));
        var majority = new ArrayList<PersonId>();
        for (var candidate : candidates) {
            var spouses = events.affiliatedSpouses(candidate, year);
            Ratio held = Ratio.ZERO;
            for (var entry : weights.entrySet()) {
                if (entry.getKey().equals(candidate) || spouses.contains(entry.getKey())) {
                    held = held.plus(entry.getValue());
                }
            }
            if (held.times(2).compareTo(Ratio.ONE) > 0) {
                majority.add(candidate);
            }
        }
        return majority;
    }

    /**
     * An estate's majority-interest groups of beneficiaries (s. 251.1(3)): each minimal group whose combined interests
     * exceed half the whole estate, none of whose members could be left out, for s. 251.1(1)(h)(ii), (iii).
     */
    private static List<CapitalPropertyRequest.MajorityInterestGroup> majorityInterestGroups(
            Map<PersonId, Ratio> weights) {
        var groups = new ArrayList<CapitalPropertyRequest.MajorityInterestGroup>();
        var people = new ArrayList<>(weights.keySet());
        if (people.isEmpty() || people.size() > MOST_HEIRS_GROUPED) {
            return groups;
        }
        for (int mask = 1; mask < 1 << people.size(); mask++) {
            Ratio held = Ratio.ZERO;
            Ratio least = null;
            var members = new ArrayList<PartyId>();
            for (int i = 0; i < people.size(); i++) {
                if ((mask & 1 << i) != 0) {
                    var person = people.get(i);
                    var share = getRequired(weights, person);
                    held = held.plus(share);
                    least = least == null || share.compareTo(least) < 0 ? share : least;
                    members.add(person);
                }
            }
            if (least != null
                    && held.times(2).compareTo(Ratio.ONE) > 0
                    && held.minus(least).times(2).compareTo(Ratio.ONE) <= 0) {
                groups.add(CapitalPropertyRequest.MajorityInterestGroup.builder()
                        .beneficiaryIds(members)
                        .build());
            }
        }
        return groups;
    }

    private Optional<Shareholdings> lastShareholdings(CorporationId id, Year year) {
        return associations
                .shareholdings(id, year)
                .or(() -> events.findLastDay(id)
                        .map(Year::from)
                        .filter(closed -> closed.isBefore(year))
                        .flatMap(closed -> associations.shareholdings(id, closed)));
    }

    private Set<PartyId> affiliated(PartyId party, Year year) {
        var affiliated = new LinkedHashSet<PartyId>();
        affiliated.add(party);
        party.findPerson().ifPresent(person -> affiliated.addAll(events.affiliatedSpouses(person, year)));
        inYear(year).forEach((corporation, found) -> {
            var with = affiliatesOf(found, year);
            if (corporation.equals(party)) {
                affiliated.addAll(with);
            } else if (with.contains(party)) {
                affiliated.add(corporation);
            }
        });
        return unmodifiableSet(affiliated);
    }

    /**
     * The response's affiliates, its controllers' spouses s. 251.1(1)(b)(iii)'s of the asked year (affiliatedSpouses:
     * a married spouse separated but not divorced among them, whom the association request's spouses leave out), as the
     * capital property request has them; for a corporation closed before the year, not those of its last year.
     */
    private Set<PartyId> affiliatesOf(Found found, Year year) {
        var with = new LinkedHashSet<>(found.response().affiliatedPersons());
        var controllers = found.response().controlledBy().stream()
                .flatMap(List::stream)
                .flatMap(member -> member.findPerson().stream())
                .toList();
        if (!found.year().equals(year)) {
            controllers.forEach(
                    person -> events.findSpouse(person, found.year()).ifPresent(with::remove));
        }
        controllers.forEach(person -> with.addAll(events.affiliatedSpouses(person, year)));
        return with;
    }

    @Builder(toBuilder = true)
    private record Found(AssociationResponse.RelatedAndAssociated response, Year year) {}

    /**
     * Each corporation's control and affiliates in the year; one closed before it (or wound up by an earlier estate,
     * LifeEvents.findLastDay) as in its last year, a year's
     * affiliations holding all year (the capital property calculator's convention), so that a loss suspended in its
     * last December is tested against its affiliates' purchases in January.
     */
    private Map<CorporationId, Found> inYear(Year year) {
        return yearsCache.computeIfAbsent(year, _ -> {
            var found = new LinkedHashMap<CorporationId, Found>();
            associations
                    .in(year)
                    .ifPresent(response -> response.corporations()
                            .forEach((id, r) -> found.put(
                                    id, Found.builder().response(r).year(year).build())));
            for (var corporation : corporations) {
                events.findLastDay(corporation.getId())
                        .map(Year::from)
                        .filter(closed -> closed.isBefore(year))
                        .ifPresent(closed -> associations
                                .in(closed)
                                .map(response -> response.corporations().get(corporation.getId()))
                                .ifPresent(last -> found.putIfAbsent(
                                        corporation.getId(),
                                        Found.builder()
                                                .response(last)
                                                .year(closed)
                                                .build())));
            }
            return found;
        });
    }
}
