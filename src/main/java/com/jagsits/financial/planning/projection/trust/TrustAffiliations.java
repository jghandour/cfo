package com.jagsits.financial.planning.projection.trust;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.YearlyAffiliations;
import com.jagsits.financial.common.affiliation.AffiliatedPersons;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.id.UnresolvedId;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.trust.LoanContribution;
import com.jagsits.financial.planning.trust.Trust;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * Who is affiliated with whom in a year with the plan's trusts and its estates among them (ITA s. 251.1(1)(g), (h)): a
 * trust and each of its majority-interest beneficiaries (MajorityInterest), each person affiliated with one of them by
 * the rest of the subsection, and two trusts by their contributors and beneficiaries. The capital property request is given each trust's majority-interest beneficiaries, and who is affiliated
 * is read by the calculator's own rule over the same facts (YearlyAffiliations), so the two agree.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class TrustAffiliations implements Affiliation {

    private final Affiliation affiliation;
    private final DatedPlan plan;
    private final Map<Year, Map<PartyId, List<PartyId>>> byYear = new HashMap<>();
    private final Map<Year, Map<PartyId, Set<PartyId>>> affiliatedCache = new HashMap<>();
    private final Map<Year, AffiliatedPersons> personsCache = new HashMap<>();

    /**
     * {@code affiliation} itself for a plan without trusts, its own or a shareholder's estate holding shares for heirs
     * in the plan (Affiliations' facts give those estates' majority-interest beneficiaries).
     */
    public static Affiliation of(Affiliation affiliation, DatedPlan plan) {
        return plan.request().getTrusts().isEmpty() && !anEstateHasHeirs(plan)
                ? affiliation
                : new TrustAffiliations(affiliation, plan);
    }

    /** Whether a taxpayer may die with no heir to their shares (findHeir) and an estate with heirs in the plan. */
    private static boolean anEstateHasHeirs(DatedPlan plan) {
        var events = plan.events();
        return !plan.request().getCorporations().isEmpty()
                && plan.request().getTaxpayers().stream()
                        .map(Taxpayer::getId)
                        .anyMatch(p -> events.findDeath(p).isPresent()
                                && events.findHeir(p).isEmpty()
                                && !events.estateHeirs(p).isEmpty());
    }

    @Override
    public Set<PartyId> of(PartyId party, Year year) {
        return affiliatedCache
                .computeIfAbsent(year, _ -> new HashMap<>())
                .computeIfAbsent(party, p -> affiliated(p, year));
    }

    @Override
    public Optional<LocalDate> findDateOfDeath(PersonId person) {
        return affiliation.findDateOfDeath(person);
    }

    @Override
    public Optional<MonthDay> findTaxYearEnd(CorporationId corporation) {
        return affiliation.findTaxYearEnd(corporation);
    }

    @Override
    public boolean isNotAtArmsLengthOn(PersonId person, CorporationId corporation, LocalDate day) {
        return affiliation.isNotAtArmsLengthOn(person, corporation, day);
    }

    /** A plan trust's (TrustYears.lifetimeBeneficiaryDeath); an estate has none. */
    @Override
    public Optional<LocalDate> findLifetimeBeneficiaryDateOfDeath(TrustId trust) {
        return plan.request().getTrusts().stream()
                .filter(t -> t.getId().equals(trust))
                .findFirst()
                .flatMap(t -> Optional.ofNullable(TrustYears.lifetimeBeneficiaryDeath(t, plan)));
    }

    /**
     * Those the capital property calculator finds affiliated with it from the year's facts, the trusts' links among them
     * and (b) and (c) read over them, with those {@code affiliation} finds (a closed corporation's controllers' spouses).
     */
    private Set<PartyId> affiliated(PartyId party, Year year) {
        var persons = personsCache.computeIfAbsent(year, _ -> YearlyAffiliations.of(facts(year, parties())));
        var result = new LinkedHashSet<>(affiliation.of(party, year));
        result.add(party);
        parties().stream().filter(p -> persons.isAffiliated(party, p)).forEach(result::add);
        return result;
    }

    /** The plan's people, corporations and trusts. */
    private List<PartyId> parties() {
        var parties = new ArrayList<PartyId>();
        plan.request().getTaxpayers().forEach(t -> parties.add(t.getId()));
        plan.request().getDependants().forEach(d -> parties.add(d.getId()));
        plan.request().getCorporations().forEach(c -> parties.add(c.getId()));
        plan.request().getTrusts().forEach(t -> parties.add(t.getId()));
        return parties;
    }

    /**
     * Each plan trust's majority-interest beneficiaries, groups of beneficiaries and contributors, and the plan's
     * individuals connected by blood relationship, marriage, common-law partnership or adoption (s. 251(6), for
     * (4)(d)(iv)).
     */
    @Override
    public CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
        var base = affiliation.facts(year, parties);
        var trusts = new ArrayList<>(base.getTrusts());
        var majorities = majorities(year);
        for (Trust trust : plan.request().getTrusts()) {
            trusts.add(CapitalPropertyRequest.TrustBeneficiaries.builder()
                    .trustId(trust.getId())
                    .majorityInterestBeneficiaryIds(majorities.getOrDefault(trust.getId(), List.of()))
                    .majorityInterestGroups(MajorityInterest.groups(trust, year, plan).stream()
                            .map(g -> CapitalPropertyRequest.MajorityInterestGroup.builder()
                                    .beneficiaryIds(List.copyOf(g))
                                    .build())
                            .toList())
                    .contributorIds(contributors(trust, year))
                    .build());
        }
        var connectedIndividuals = new ArrayList<>(base.getConnectedIndividuals());
        var people = new ArrayList<PersonId>();
        plan.request().getTaxpayers().forEach(t -> people.add(t.getId()));
        plan.request().getDependants().forEach(d -> people.add(d.getId()));
        for (int i = 0; i < people.size(); i++) {
            for (int j = i + 1; j < people.size(); j++) {
                if (plan.events().isRelated(people.get(i), people.get(j), year)) {
                    connectedIndividuals.add(CapitalPropertyRequest.ConnectedIndividuals.builder()
                            .first(people.get(i))
                            .second(people.get(j))
                            .build());
                }
            }
        }
        return base.toBuilder()
                .trusts(trusts)
                .connectedIndividuals(connectedIndividuals)
                .build();
    }

    /**
     * Its contributors by the year's end (s. 251.1(3) "contributor": who "has at any time made a loan or transfer of
     * property ... to or for the benefit of the trust"): its settlor, each contribution's contributor and each
     * transferred account's owners; but not one who lent at a reasonable rate (an arm's length rate) while dealing at
     * arm's length with the trust "at that time" and not "immediately after that time" a majority-interest beneficiary
     * of it: the loan's day, whatever came after, so one related to a beneficiary only later stays out, and one related
     * then stays in.
     */
    private List<PartyId> contributors(Trust trust, Year year) {
        var end = year.atDay(year.length());
        if (trust.getCreated().isAfter(end)) {
            return List.of();
        }
        var found = new LinkedHashSet<PartyId>();
        trust.findSettlorId().ifPresent(found::add);
        for (var contribution : trust.getContributions()) {
            if (contribution.getDate().isAfter(end)) {
                continue;
            }
            contribution.findContributorId().ifPresent(person -> {
                if (!(contribution instanceof LoanContribution loan
                        && loan.isInterestAtArmsLength()
                        && atArmsLength(person, trust, loan.getDate())
                        && !majorityInterestBeneficiaryAfter(person, trust, loan.getDate()))) {
                    found.add(person);
                }
            });
        }
        for (var transfer : trust.getTransfers()) {
            if (trust.dateOf(transfer).isAfter(end)) {
                continue;
            }
            plan.request().getAccounts().stream()
                    .filter(a -> a.getId().equals(transfer.getFromAccountId()))
                    .forEach(a -> found.addAll(a.holderShares().keySet()));
        }
        return List.copyOf(found);
    }

    /**
     * On the day, dealing at arm's length with each of its beneficiaries (s. 251(1)(b): a personal trust and one a
     * person not dealing at arm's length with whom is beneficially interested in it), a person by being unrelated, a
     * corporation as the association calculator has it; their own interest as a beneficiary disregarded (s.
     * 251.1(4)(d)(ii)).
     */
    private boolean atArmsLength(PersonId person, Trust trust, LocalDate date) {
        return trust.getBeneficiaries().stream()
                .map(Trust.Beneficiary::getBeneficiaryId)
                .noneMatch(b -> switch (b) {
                    case PersonId other ->
                        !other.equals(person) && plan.events().isRelatedOn(person, other, date);
                    case CorporationId corporation -> isNotAtArmsLengthOn(person, corporation, date);
                    case TrustId _ -> false;
                    case UnresolvedId u -> throw new IllegalStateException("Unresolved beneficiary " + u);
                });
    }

    /** A majority-interest beneficiary immediately after the day: a beneficiary or one's spouse who is (MajorityInterest). */
    private boolean majorityInterestBeneficiaryAfter(PersonId person, Trust trust, LocalDate date) {
        var spouses = plan.events().affiliatedSpousesOn(person, date);
        return trust.getBeneficiaries().stream()
                        .flatMap(b -> b.getBeneficiaryId().findPerson().stream())
                        .anyMatch(b -> b.equals(person) || spouses.contains(b))
                && MajorityInterest.on(trust, person, date, plan);
    }

    private Map<PartyId, List<PartyId>> majorities(Year year) {
        return byYear.computeIfAbsent(year, _ -> {
            var found = new LinkedHashMap<PartyId, List<PartyId>>();
            for (Trust trust : plan.request().getTrusts()) {
                found.put(trust.getId(), MajorityInterest.in(trust, year, plan));
            }
            return found;
        });
    }
}
