package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.ProvincialSuccession;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.account.AccountConversions;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.person.*;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class PlanEvents {

    private PlanEvents() {}

    static LifeEvents of(
            ProjectionRequest plan,
            Timeline timeline,
            DrawdownPolicy policy,
            IncomeProjector incomes,
            AccountConversions conversions,
            ByProvince<ProvincialSuccession> succession) {
        var events = new ArrayList<>(timeline.peopleEvents());
        var people = timeline.people();
        var unions = plan.getRelationships().stream()
                .flatMap(r -> Relationship.findUnion(r).stream())
                .toList();
        for (var union : unions) {
            var first = union.getPersonIds().get(0);
            var second = union.getPersonIds().get(1);
            events.add(LifeEvent.Union.builder()
                    .first(first)
                    .second(second)
                    .date(union.getStartDate())
                    .commonLaw(union.getType() == UnionRelationship.Type.COMMON_LAW)
                    .cohabitedFrom(union.findCohabitationStartDate().orElse(union.getStartDate()))
                    .survivalExpectedAtMarriage(union.isSurvivalExpectedAtMarriage())
                    .livingApartElection(union.isLivingApartElection())
                    .giftsToPartnerRevoked(giftsToPartnerRevoked(union, timeline, succession))
                    .survivingOnSimultaneousDeath(survivingOnSimultaneousDeath(union, timeline, succession))
                    .build());
            union.findDivorceDate()
                    .ifPresent(divorce -> events.add(LifeEvent.Divorce.builder()
                            .first(first)
                            .second(second)
                            .date(divorce)
                            .build()));
            // A divorce without a separation before it separates them then.
            union.findEndDate()
                    .or(union::findDivorceDate)
                    .ifPresent(end -> events.add(LifeEvent.Separation.builder()
                            .first(first)
                            .second(second)
                            .date(end)
                            .build()));
        }
        if (unions.isEmpty() && people.size() == 2) {
            events.add(LifeEvent.Union.builder()
                    .first(people.get(0).getId())
                    .second(people.get(1).getId())
                    .date(LocalDate.MIN)
                    .build());
        }
        var linealAncestors = new LinkedHashMap<PersonId, Set<PersonId>>();
        for (var dependant : plan.getDependants()) {
            if (dependant.getType() == Dependant.Type.PARENT_OR_GRANDPARENT) {
                events.add(LifeEvent.Birth.builder()
                        .personId(dependant.getId())
                        .parents(List.of())
                        .date(dependant.getBirthDate())
                        .build());
                var descendants = dependant.getDescendantIds().isEmpty()
                        ? people.stream().map(Taxpayer::getId).toList()
                        : dependant.getDescendantIds();
                for (var descendant : descendants) {
                    linealAncestors
                            .computeIfAbsent(descendant, _ -> new LinkedHashSet<>())
                            .add(dependant.getId());
                }
                continue;
            }
            var parents = plan.getRelationships().stream()
                    .flatMap(r -> Relationship.findParent(r)
                            .filter(p -> p.getChildId().equals(dependant.getId()))
                            .map(ParentRelationship::getParentId)
                            .stream())
                    .toList();
            events.add(LifeEvent.Birth.builder()
                    .personId(dependant.getId())
                    .parents(
                            parents.isEmpty()
                                    ? people.stream().map(Taxpayer::getId).toList()
                                    : parents)
                    .date(dependant.getBirthDate())
                    .build());
        }
        events.addAll(incomes.pensionStarts(timeline, LifeEvents.of(events).withLinealAncestors(linealAncestors)));
        // A conversion follows the people's events; a closing any event but another closing.
        events.addAll(conversions.of(plan.getAccounts(), policy, timeline, List.copyOf(events)));
        var others = LifeEvents.of(events).withLinealAncestors(linealAncestors);
        for (Corporation c : plan.getCorporations()) {
            c.findCloses()
                    .flatMap(closes -> closes.findLastDay(others))
                    .ifPresent(date -> events.add(LifeEvent.CorporationClosing.builder()
                            .corporationId(c.getId())
                            .date(date)
                            .build()));
        }
        var withClosings = LifeEvents.of(events).withLinealAncestors(linealAncestors);
        var allProperties = new ArrayList<>(plan.getProperties());
        for (Corporation c : plan.getCorporations()) {
            allProperties.addAll(c.getProperties());
        }
        for (var property : allProperties) {
            property.findSold()
                    .flatMap(sold -> sold.findDay(withClosings))
                    .ifPresent(date -> events.add(LifeEvent.Sale.builder()
                            .propertyId(property.getId())
                            .date(date)
                            .build()));
        }
        var withSales = LifeEvents.of(events).withLinealAncestors(linealAncestors);
        for (var property : allProperties) {
            property.findAcquired()
                    .flatMap(acquired -> acquired.findDay(withSales))
                    .filter(date -> !date.isBefore(plan.getStartDate()))
                    .ifPresent(date -> events.add(LifeEvent.Purchase.builder()
                            .propertyId(property.getId())
                            .date(date)
                            .build()));
        }
        // An earlier death's estate with no heir to the shares winds their corporations up the day after its year.
        var all = LifeEvents.of(events).withLinealAncestors(linealAncestors);
        var closedParents = new LinkedHashMap<CorporationId, CorporationId>();
        for (Corporation c : plan.getCorporations()) {
            if (all.findClosing(c.getId()).isPresent() && c.getShareholders().size() == 1) {
                c.getShareholders()
                        .getFirst()
                        .getHolderId()
                        .findCorporation()
                        .ifPresent(parent -> closedParents.put(c.getId(), parent));
            }
        }
        return all.withClosedParents(closedParents)
                .withDissolutions(EarlierEstates.dissolutions(plan, all, timeline.getLastYear()))
                .withRedemptions(
                        EarlierEstates.redemptions(plan, all, timeline.getLastYear()),
                        EarlierEstates.redeemedHolders(plan, all, timeline.getLastYear()));
    }

    /**
     * Those of the two dying on the same day whose property the succession law of the province they live in at the
     * death disposes of as if they had survived the other.
     */
    private static Set<PersonId> survivingOnSimultaneousDeath(
            UnionRelationship union, Timeline timeline, ByProvince<ProvincialSuccession> succession) {
        var calendar = timeline.calendar();
        var ids = union.getPersonIds();
        LocalDate death = calendar.getDeath(ids.get(0));
        if (!death.equals(calendar.getDeath(ids.get(1)))) {
            return Set.of();
        }
        var surviving = new HashSet<PersonId>();
        for (var id : ids) {
            if (succession.get(timeline.getPerson(id).provinceOn(death)).eachSurvivesSimultaneousDeaths()) {
                surviving.add(id);
            }
        }
        return surviving;
    }

    /**
     * Those of a separated couple, not divorced by their death, whose will's gifts to the other the succession law of
     * the province they live in at the death revokes then.
     */
    private static Set<PersonId> giftsToPartnerRevoked(
            UnionRelationship union, Timeline timeline, ByProvince<ProvincialSuccession> succession) {
        var apart = union.findEndDate();
        if (apart.isEmpty()) {
            return Set.of();
        }
        var revoked = new HashSet<PersonId>();
        var calendar = timeline.calendar();
        for (var id : union.getPersonIds()) {
            var person = timeline.getPerson(id);
            LocalDate death = calendar.getDeath(id);
            boolean divorced =
                    union.findDivorceDate().filter(d -> !d.isAfter(death)).isPresent();
            if (!divorced
                    && succession
                            .get(person.provinceOn(death))
                            .revokesGiftsToSeparatedSpouse(
                                    union.getType() == UnionRelationship.Type.MARRIED,
                                    apart.get(),
                                    union.findAffairsSettledDate().orElse(null),
                                    death,
                                    person.isContraryIntentionAppearsByWill())) {
                revoked.add(id);
            }
        }
        return revoked;
    }

    /**
     * A conversion whose rule's date the account couldn't follow: one past the deadline (or never in the plan) held to
     * it, a LIF's before its jurisdiction allows moved to the earliest year. In the conversion's year.
     */
    static List<Warning> conversionWarnings(ProjectionRequest plan, LifeEvents events) {
        var warnings = new ArrayList<Warning>();
        for (var rule : plan.getDrawdown().getConversions()) {
            var converts = rule.getConverts();
            var converted = PlanDate.Conversion.builder()
                    .accountId(rule.getAccountId())
                    .build()
                    .findDay(events)
                    .map(Year::from);
            if (converts == null || converted.isEmpty()) {
                continue;
            }
            Year year = converted.get();
            var wanted = converts.findFirstDay(events).map(Year::from);
            if (wanted.filter(year::equals).isPresent()) {
                continue;
            }
            String name = plan.getAccounts().stream()
                    .filter(a -> a.getId().equals(rule.getAccountId()))
                    .findFirst()
                    .map(Account::displayName)
                    .orElse(rule.getAccountId().value());
            boolean early = wanted.filter(year::isAfter).isPresent();
            warnings.add(Warning.of(
                    year,
                    early ? "CONVERSION_AT_EARLIEST" : "CONVERSION_AT_DEADLINE",
                    List.of(rule.getAccountId()),
                    String.format(
                            "%s becomes a %s at the end of %s, the %s: its conversion %s",
                            name,
                            rule.fundName(),
                            year,
                            early ? "earliest its jurisdiction allows" : "latest allowed",
                            wanted.map(w -> "falls in " + w).orElse("doesn't come in the plan"))));
        }
        return warnings;
    }
}
