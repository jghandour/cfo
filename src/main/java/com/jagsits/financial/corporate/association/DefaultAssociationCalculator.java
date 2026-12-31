package com.jagsits.financial.corporate.association;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.affiliation.AffiliatedPersons;
import com.jagsits.financial.common.affiliation.ShareControllers;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * A corporation is associated with another in a taxation year if it is at any time in the year (s. 256(1)), so each
 * period's start is such a time: what's associated, related and controlled then, added up over the year; then each
 * corporation's Schedule 9 and the year's groups, and the persons affiliated with each as the last period has them (s.
 * 251.1(1): a test at a time, which the year's last period stands for), and those associated at its end.
 */
@RequiredArgsConstructor
class DefaultAssociationCalculator implements AssociationCalculator {

    private final String engineVersion;

    @Override
    public TablesUsed tablesUsed(Year year) {
        return TablesUsed.NONE;
    }

    @Override
    public AssociationResponse calculate(AssociationRequest request) {
        var ids = request.getCorporations().stream()
                .map(AssociationRequest.Corporation::getId)
                .toList();
        var electing = request.getCorporations().stream()
                .filter(AssociationRequest.Corporation::isSchedule28Election)
                .map(AssociationRequest.Corporation::getId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        var year = new InTheYear(ids, !electing.isEmpty());
        var individuals = new LinkedHashMap<PersonId, Set<PersonId>>();
        request.getIndividuals().forEach(i -> individuals.put(i.getId(), new LinkedHashSet<>()));
        Map<CorporationId, Set<CorporationId>> last = Map.of();
        for (var period : request.getPeriods()) {
            var shares = new Shares(request, period);
            var related = new RelatedPersons(shares, period);
            var atATime = new AssociatedAtATime(request, shares, related, period.getStartDate());
            var direct = atATime.direct();
            last = AssociatedAtATime.associated(direct);
            var s125 =
                    electing.isEmpty() ? last : AssociatedAtATime.associatedForSmallBusinessDeduction(direct, electing);
            var triggered = electing.isEmpty()
                    ? Set.<CorporationId>of()
                    : AssociatedAtATime.triggeredThirdCorporations(direct, electing);
            year.add(shares, related, atATime, last, s125, triggered);
            shares.persons()
                    .forEach(p -> p.findPerson().ifPresent(id -> individuals.putIfAbsent(id, new LinkedHashSet<>())));
            individuals.forEach((a, others) -> individuals.keySet().stream()
                    .filter(b -> !a.equals(b) && related.related(a, b))
                    .forEach(others::add));
        }
        var yearEnd = new Shares(request, request.getPeriods().getLast());
        var affiliated =
                affiliatedPersons(request, yearEnd, request.getPeriods().getLast());
        var atYearEnd = atYearEnd(request, yearEnd, last);
        var corporations = new LinkedHashMap<CorporationId, AssociationResponse.RelatedAndAssociated>();
        for (var x : ids) {
            corporations.put(
                    x,
                    AssociationResponse.RelatedAndAssociated.builder()
                            .associated(!year.associated(x).isEmpty())
                            .businessLimitNil(year.businessLimitNil(x))
                            .associatedAtYearEnd(ids.stream()
                                    .filter(atYearEnd.getOrDefault(x, Set.of())::contains)
                                    .toList())
                            .schedule9(schedule9(x, ids, year, yearEnd))
                            .relatedIndividuals(List.copyOf(year.relatedIndividuals(x)))
                            .relatedCorporations(List.copyOf(year.relatedCorporations(x)))
                            .relatedTrusts(List.copyOf(year.relatedTrusts(x)))
                            .notAtArmsLengthPersons(notAtArmsLengthPersons(x, year, request.getTrusts()))
                            .controlledBy(affiliated.controlledBy(x))
                            .affiliatedPersons(affiliated.of(x, yearEnd.persons()))
                            .build());
        }
        return AssociationResponse.builder()
                .engine(Engine.of(engineVersion, TablesUsed.NONE))
                .year(request.getYear())
                .taxYearStart(request.taxYear().start())
                .taxYearEnd(request.taxYear().end())
                .corporations(corporations)
                .associatedGroups(year.groups())
                .relatedIndividuals(individuals.entrySet().stream()
                        .collect(
                                LinkedHashMap::new,
                                (m, e) -> m.put(e.getKey(), List.copyOf(e.getValue())),
                                Map::putAll))
                .build();
    }

    /**
     * Associated at the end of the taxation year (as the HST quick method's associates are counted, Streamlined
     * Accounting (GST/HST) Regulations s. 2(3)(b)): the last period's, unless an individual turns 18 after its start
     * (s. 256(1.3)'s "under 18 years of age", the only fact read at a time).
     *
     * @param last the last period's associates
     */
    private static Map<CorporationId, Set<CorporationId>> atYearEnd(
            AssociationRequest request, Shares yearEnd, Map<CorporationId, Set<CorporationId>> last) {
        var period = request.getPeriods().getLast();
        var end = request.taxYear().end();
        boolean turns18 = request.getIndividuals().stream()
                .flatMap(i -> i.findBirthDate().stream())
                .map(born -> born.plusYears(18))
                .anyMatch(adult -> adult.isAfter(period.getStartDate()) && !adult.isAfter(end));
        return turns18
                ? new AssociatedAtATime(request, yearEnd, new RelatedPersons(yearEnd, period), end).associated()
                : last;
    }

    /**
     * The persons it doesn't deal with at arm's length in the year: those related to it (s. 251(1)(a), (2)), and each
     * trust that it or one of them is beneficially interested in, directly or through other trusts (s. 251(1)(b),
     * 248(25)(a)); every trust of the request a personal trust.
     */
    private static List<PartyId> notAtArmsLengthPersons(
            CorporationId x, InTheYear year, List<AssociationRequest.Trust> trusts) {
        var persons = new ArrayList<PartyId>();
        persons.addAll(year.relatedIndividuals(x));
        persons.addAll(year.relatedCorporations(x));
        persons.addAll(year.relatedTrusts(x));
        var notAtArmsLength = new HashSet<String>();
        notAtArmsLength.add(x.value());
        persons.forEach(p -> notAtArmsLength.add(p.value()));
        // A trust reached adds its own to those beneficially interested in the trusts it's a beneficiary of.
        boolean grew = true;
        while (grew) {
            grew = false;
            for (var trust : trusts) {
                if (!notAtArmsLength.contains(trust.getId().value())
                        && trust.getBeneficiaries().stream()
                                .anyMatch(
                                        b -> notAtArmsLength.contains(b.getId().value()))) {
                    notAtArmsLength.add(trust.getId().value());
                    persons.add(trust.getId());
                    grew = true;
                }
            }
        }
        return persons;
    }

    private static AffiliatedPersons affiliatedPersons(
            AssociationRequest request, Shares shares, AssociationRequest.Period period) {
        var pairs = period.getSpouses().stream()
                .map(pair -> AffiliatedPersons.Spouses.builder()
                        .first(pair.getPersonIds().getFirst())
                        .second(pair.getPersonIds().getLast())
                        .build())
                .toList();
        var controllers = new ShareControllers(period.getCorporations(), shares.persons());
        if (request.getTrusts().isEmpty()) {
            return new AffiliatedPersons(pairs, controllers);
        }
        var connected = period.getRelatedIndividuals().stream()
                .map(pair -> AffiliatedPersons.Spouses.builder()
                        .first(pair.getPersonIds().getFirst())
                        .second(pair.getPersonIds().getLast())
                        .build())
                .toList();
        var affiliated = new AffiliatedPersons(pairs, controllers);
        List<AffiliatedPersons.TrustFacts> previous = List.of();
        while (true) {
            var facts = trustFacts(request.getTrusts(), shares.persons(), affiliated);
            if (facts.equals(previous)) {
                return affiliated;
            }
            previous = facts;
            affiliated = new AffiliatedPersons(pairs, controllers, facts, connected);
        }
    }

    private static List<AffiliatedPersons.TrustFacts> trustFacts(
            List<AssociationRequest.Trust> trusts, List<PartyId> persons, AffiliatedPersons affiliated) {
        var facts = new ArrayList<AffiliatedPersons.TrustFacts>(trusts.size());
        for (var trust : trusts) {
            var discretionary = new LinkedHashSet<PartyId>();
            var fixed = new LinkedHashMap<PartyId, Ratio>();
            for (var b : trust.getBeneficiaries()) {
                if (b.isDiscretionary()) {
                    discretionary.add(b.getId());
                } else {
                    Ratio share = trust.deemedShare(b);
                    if (share.isPositive()) {
                        fixed.merge(b.getId(), share, Ratio::plus);
                    }
                }
            }
            facts.add(AffiliatedPersons.TrustFacts.builder()
                    .trust(trust.getId())
                    .beneficiaries(majorityInterestBeneficiaries(discretionary, fixed, persons, affiliated))
                    .groups(majorityInterestGroups(discretionary, fixed))
                    .contributors(List.<PartyId>copyOf(trust.getContributorIds()))
                    .build());
        }
        return facts;
    }

    /**
     * s. 251.1(3) "majority-interest beneficiary" and (4)(d)(i), (iii): each discretionary beneficiary (deemed 100%),
     * plus each person whose interest, if any, together with the interests of all persons affiliated with them exceeds
     * 50% (a trust with no interest of its own excluded by (4)(d)(iii)).
     */
    private static List<PartyId> majorityInterestBeneficiaries(
            Set<PartyId> discretionary,
            Map<PartyId, Ratio> fixed,
            List<PartyId> persons,
            AffiliatedPersons affiliated) {
        var beneficiaries = new LinkedHashSet<PartyId>(discretionary);
        for (var party : persons) {
            if (beneficiaries.contains(party)) {
                continue;
            }
            if (party.findTrust().isPresent() && !fixed.containsKey(party)) {
                continue;
            }
            if (discretionary.stream().anyMatch(b -> affiliated.isAffiliated(party, b))) {
                beneficiaries.add(party);
                continue;
            }
            Ratio held = Ratio.ZERO;
            for (var entry : fixed.entrySet()) {
                if (affiliated.isAffiliated(party, entry.getKey())) {
                    held = held.plus(entry.getValue());
                }
            }
            if (held.times(2).compareTo(Ratio.ONE) > 0) {
                beneficiaries.add(party);
            }
        }
        return List.copyOf(beneficiaries);
    }

    /** s. 251.1(3) "majority-interest group of beneficiaries": each discretionary singleton and minimal fixed group. */
    private static List<Set<PartyId>> majorityInterestGroups(Set<PartyId> discretionary, Map<PartyId, Ratio> fixed) {
        var groups = new LinkedHashSet<Set<PartyId>>();
        discretionary.forEach(b -> groups.add(Set.of(b)));
        var nonDiscretionary = fixed.keySet().stream()
                .filter(id -> !discretionary.contains(id))
                .toList();
        Groups.checkSubsetSize(nonDiscretionary.size(), "non-discretionary beneficiaries");
        for (int mask = 1; mask < 1 << nonDiscretionary.size(); mask++) {
            Ratio held = Ratio.ZERO;
            Ratio least = null;
            var group = new LinkedHashSet<PartyId>();
            for (int i = 0; i < nonDiscretionary.size(); i++) {
                if ((mask & 1 << i) != 0) {
                    Ratio share = getRequired(fixed, nonDiscretionary.get(i));
                    held = held.plus(share);
                    least = least == null || share.compareTo(least) < 0 ? share : least;
                    group.add(nonDiscretionary.get(i));
                }
            }
            if (least != null
                    && held.times(2).compareTo(Ratio.ONE) > 0
                    && held.minus(least).times(2).compareTo(Ratio.ONE) <= 0) {
                groups.add(Set.copyOf(group));
            }
        }
        return List.copyOf(groups);
    }

    private static List<AssociationResponse.Schedule9Line> schedule9(
            CorporationId x, List<CorporationId> ids, InTheYear year, Shares yearEnd) {
        var lines = new ArrayList<AssociationResponse.Schedule9Line>();
        for (var y : ids) {
            relationship(x, y, year).ifPresent(relationship -> lines.add(line(x, y, relationship, yearEnd)));
        }
        return lines;
    }

    /** Schedule 9 line 400: "from the following order", the first that applies. */
    private static Optional<AssociationResponse.Relationship> relationship(
            CorporationId x, CorporationId y, InTheYear year) {
        if (x.equals(y)) {
            return Optional.empty();
        }
        if (year.controls(y, x)) {
            return Optional.of(AssociationResponse.Relationship.PARENT);
        }
        if (year.controls(x, y)) {
            return Optional.of(AssociationResponse.Relationship.SUBSIDIARY);
        }
        if (year.associated(x).contains(y)) {
            return Optional.of(AssociationResponse.Relationship.ASSOCIATED);
        }
        if (year.relatedCorporations(x).contains(y)) {
            return Optional.of(AssociationResponse.Relationship.RELATED);
        }
        return Optional.empty();
    }

    /** The filer's shares of the other at the year end, nil if it no longer exists. */
    private static AssociationResponse.Schedule9Line line(
            CorporationId x, CorporationId y, AssociationResponse.Relationship relationship, Shares yearEnd) {
        var line = AssociationResponse.Schedule9Line.builder()
                .corporationId(y)
                .relationship(relationship)
                .commonShares(BigDecimal.ZERO)
                .commonSharesShare(Rate.ZERO)
                .preferredShares(BigDecimal.ZERO)
                .preferredSharesShare(Rate.ZERO);
        if (!yearEnd.exists(y)) {
            return line.build();
        }
        var common = yearEnd.held(x, y, true);
        var preferred = yearEnd.held(x, y, false);
        return line.commonShares(common.shares())
                .commonSharesShare(share(common))
                .preferredShares(preferred.shares())
                .preferredSharesShare(share(preferred))
                .build();
    }

    private static Rate share(Shares.Held held) {
        return held.issued().signum() == 0
                ? Rate.ZERO
                : Rate.of(Ratio.of(held.shares(), held.issued()).decimal(MathContext.DECIMAL64));
    }

    /** What the periods give the year: at any time in it. */
    private static final class InTheYear {
        private final boolean hasElections;
        private final Map<CorporationId, Set<CorporationId>> associated = new LinkedHashMap<>();
        private final Map<CorporationId, Set<CorporationId>> associatedForSbd;
        private final Set<CorporationId> businessLimitNil;
        private final Map<CorporationId, Set<CorporationId>> relatedCorporations = new LinkedHashMap<>();
        private final Map<CorporationId, Set<PersonId>> relatedIndividuals = new LinkedHashMap<>();
        private final Map<CorporationId, Set<TrustId>> relatedTrusts = new LinkedHashMap<>();
        private final Map<CorporationId, Set<CorporationId>> controlled = new LinkedHashMap<>();
        private final List<CorporationId> ids;

        InTheYear(List<CorporationId> ids, boolean hasElections) {
            this.hasElections = hasElections;
            this.ids = ids;
            this.associatedForSbd = hasElections ? new LinkedHashMap<>() : this.associated;
            this.businessLimitNil = hasElections ? new HashSet<>() : Set.of();
            for (var id : ids) {
                associated.put(id, new LinkedHashSet<>());
                if (hasElections) {
                    associatedForSbd.put(id, new LinkedHashSet<>());
                }
                relatedCorporations.put(id, new LinkedHashSet<>());
                relatedIndividuals.put(id, new LinkedHashSet<>());
                relatedTrusts.put(id, new LinkedHashSet<>());
                controlled.put(id, new LinkedHashSet<>());
            }
        }

        /** @param associatedAtTheTime the Act-wide associates at the time, as {@code atATime} gives them */
        void add(
                Shares shares,
                RelatedPersons related,
                AssociatedAtATime atATime,
                Map<CorporationId, Set<CorporationId>> associatedAtTheTime,
                Map<CorporationId, Set<CorporationId>> smallBusinessAssociatedAtTheTime,
                Set<CorporationId> triggered) {
            associatedAtTheTime.forEach((x, ys) -> getRequired(associated, x).addAll(ys));
            if (hasElections) {
                smallBusinessAssociatedAtTheTime.forEach(
                        (x, ys) -> getRequired(associatedForSbd, x).addAll(ys));
                businessLimitNil.addAll(triggered);
            }
            for (var x : shares.corporations()) {
                for (var p : shares.persons()) {
                    if (p.equals(x) || !related.related(x, p)) {
                        continue;
                    }
                    p.findPerson().ifPresent(getRequired(relatedIndividuals, x)::add);
                    p.findCorporation().ifPresent(getRequired(relatedCorporations, x)::add);
                    p.findTrust().ifPresent(getRequired(relatedTrusts, x)::add);
                }
                for (var y : shares.corporations()) {
                    if (!x.equals(y) && atATime.controls(x, y)) {
                        getRequired(controlled, x).add(y);
                    }
                }
            }
        }

        Set<CorporationId> associated(CorporationId id) {
            return getRequired(associated, id);
        }

        boolean businessLimitNil(CorporationId id) {
            return businessLimitNil.contains(id);
        }

        Set<CorporationId> relatedCorporations(CorporationId id) {
            return getRequired(relatedCorporations, id);
        }

        Set<PersonId> relatedIndividuals(CorporationId id) {
            return getRequired(relatedIndividuals, id);
        }

        Set<TrustId> relatedTrusts(CorporationId id) {
            return getRequired(relatedTrusts, id);
        }

        boolean controls(CorporationId controller, CorporationId controlledId) {
            return getRequired(controlled, controller).contains(controlledId);
        }

        /** The largest sets of corporations each associated with every other for s. 125, in the request's order. */
        List<AssociationResponse.AssociatedGroup> groups() {
            var groups = new ArrayList<Set<CorporationId>>();
            cliques(new ArrayList<>(), new ArrayList<>(ids), new ArrayList<>(), groups);
            return groups.stream()
                    .filter(g -> g.size() >= 2)
                    .map(g -> AssociationResponse.AssociatedGroup.builder()
                            .corporationIds(ids.stream().filter(g::contains).toList())
                            .build())
                    .toList();
        }

        /** Bron-Kerbosch: every clique none of whose supersets is one. */
        private void cliques(
                List<CorporationId> clique,
                List<CorporationId> candidates,
                List<CorporationId> excluded,
                List<Set<CorporationId>> found) {
            if (candidates.isEmpty() && excluded.isEmpty()) {
                found.add(new LinkedHashSet<>(clique));
                return;
            }
            for (var v : List.copyOf(candidates)) {
                var with = new ArrayList<>(clique);
                with.add(v);
                var neighbors = getRequired(associatedForSbd, v);
                cliques(
                        with,
                        new ArrayList<>(
                                candidates.stream().filter(neighbors::contains).toList()),
                        new ArrayList<>(
                                excluded.stream().filter(neighbors::contains).toList()),
                        found);
                candidates.remove(v);
                excluded.add(v);
            }
        }
    }
}
