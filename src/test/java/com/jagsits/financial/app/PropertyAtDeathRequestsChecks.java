package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.estate.PassesTo;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.ListedHoldings;
import com.jagsits.financial.planning.investment.SummaryHoldings;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each person's property at death request from a plan (PropertyAtDeathRequests, what the page fills from the plan) is
 * one the calculator takes, for the death the projection has: its date the projection's estate's, and each thing the
 * person holds today in it as the plan has it (the registered plans, TFSAs and non-registered accounts, at today's value
 * and the person's share; each property, a home or cottage a residence, the plan's principal residence designated for
 * every year owned and any other for none, a rental or land capital property), passing to the spouse only where the
 * projection's estate has a survivor.
 */
final class PropertyAtDeathRequestsChecks implements WithAssertions {

    @Autowired
    PropertyAtDeathCalculator calculator;

    final JsonMapper json = Json.mapper();

    void theMappedRequestIsThePlansAtTheProjectionsDeath(PlanCase plan) {
        var request = plan.request();
        var given = new HashMap<String, JsonNode>();
        plan.raw().path("properties").forEach(p -> given.put(p.path("id").asString(), p));
        var projected = plan.projectionTree();
        var estates = projected.path("summary").path("estates");
        var rows = new HashMap<Integer, tools.jackson.databind.JsonNode>();
        projected.path("years").forEach(row -> rows.put(row.path("year").asInt(), row));
        var deaths = new HashMap<String, String>();
        estates.forEach(e -> deaths.put(
                e.path("nominal").path("personId").asString(),
                e.path("nominal").path("date").asString()));
        var differences = new ArrayList<String>();
        for (var person : request.getTaxpayers()) {
            // Through the JSON, as the page gets it.
            var mapped = json.readValue(
                    json.writeValueAsString(
                            Objects.requireNonNull(plan.calculatorRequests(FromPlanRequest.Subject.OfPerson.builder()
                                            .personId(person.getId())
                                            .build())
                                    .propertyAtDeath())),
                    PropertyAtDeathCalculator.PropertyAtDeathRequest.class);
            calculator.calculate(mapped);
            String id = person.getId().value();
            var date = deaths.get(id);
            if (date != null && !date.equals(mapped.getDateOfDeath().toString())) {
                differences.add(id + ": died " + mapped.getDateOfDeath() + ", the projection's estate " + date);
            }
            var byId = new HashMap<String, PropertyAtDeathCalculator.Property>();
            mapped.getProperties().forEach(p -> byId.put(p.getId(), p));
            int expected = 0;
            for (var account : request.getAccounts()) {
                var share = account.holderShares().get(person.getId());
                // Cash, or an RESP: its subscriber's rights pass to whoever acquires them (ITA s. 146.1(1)
                // "subscriber" (c), the estate going on as the subscriber, s. 204.91(4)) and s. 146.1 includes nothing
                // in the subscriber's income at death, so the calculator has no RESP type and the plan sends none.
                boolean notSent = switch (account.getType()) {
                    case RESP, SAVINGS, CHEQUING, SHAREHOLDER_LOAN, DUE_FROM_SHAREHOLDER -> true;
                    case NON_REGISTERED -> isCashOnlyNonRegistered(account);
                    default -> false;
                };
                // Wrong: an account sent the person holds no share of gives null.
                //noinspection ConditionCoveredByFurtherCondition
                if (share == null || notSent) {
                    continue;
                }
                expected++;
                var property = byId.get(account.getId().value());
                if (property == null) {
                    differences.add(id + ": " + account.getId() + " missing");
                    continue;
                }
                // The type the projection reports the account as in the year of death.
                var reported = Optional.ofNullable(
                                rows.get(mapped.getDateOfDeath().getYear()))
                        .map(row -> row.path("household")
                                .path("accounts")
                                .path(account.getId().value())
                                .path("nominal")
                                .path("type")
                                .asString())
                        .orElse(account.getType().name());
                PropertyAtDeathCalculator.Type type = switch (reported) {
                    case "TFSA" -> PropertyAtDeathCalculator.Type.TFSA;
                    case "FHSA" -> PropertyAtDeathCalculator.Type.FHSA;
                    case "NON_REGISTERED" -> PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY;
                    case "RRIF", "SPOUSAL_RRIF", "LIF" -> PropertyAtDeathCalculator.Type.RRIF;
                    default -> PropertyAtDeathCalculator.Type.RRSP;
                };
                if (property.getType() != type) {
                    differences.add(id + ": " + account.getId() + " a " + property.getType() + ", not " + type);
                }
                // Units elected out in part (s. 70(6.2)): the rest is the account's property, those elected another.
                var electedPart = Optional.ofNullable(byId.get(account.getId().value() + "/elected"));
                if (electedPart.isPresent()) {
                    expected++;
                }
                Money value = property.getFairMarketValue()
                        .plus(electedPart
                                .map(PropertyAtDeathCalculator.Property::getFairMarketValue)
                                .orElse(Money.ZERO));
                Money expectedValue = type == PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY
                        ? account.openingValue()
                                .minus(account.findHoldings()
                                        .map(h -> h.openingValue(Investment.Type.CASH))
                                        .orElse(Money.ZERO))
                                .atLeastZero()
                        : account.openingValue().atLeastZero();
                if (value.compareTo(expectedValue) != 0) {
                    differences.add(id + ": " + account.getId() + " at " + value);
                }
                if (type == PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY) {
                    if (!property.getDeceasedShare().equals(share)) {
                        differences.add(id + ": " + account.getId() + " share " + property.getDeceasedShare());
                    }
                    var shares = account.getInvestments().isEmpty()
                            ? account
                                    .findHoldings()
                                    .filter(SummaryHoldings.class::isInstance)
                                    .map(SummaryHoldings.class::cast)
                                    .flatMap(SummaryHoldings::findElectedOutOfSpousalRolloverShare)
                                    .stream()
                                    .toList()
                            : account.getInvestments().stream()
                                    .filter(i -> !i.isCash())
                                    .map(i -> i.findElectedOutOfSpousalRolloverShare()
                                            .orElse(Rate.ZERO))
                                    .toList();
                    boolean toSpouse = property.getPassesTo() == PassesTo.SPOUSE;
                    boolean all = !shares.isEmpty() && shares.stream().allMatch(Rate.ONE::equals);
                    boolean some = shares.stream().anyMatch(Rate::isPositive);
                    boolean elected = toSpouse && all;
                    if (property.isSubsection70_5Elected() != elected) {
                        differences.add(id + ": " + account.getId() + " elected " + property.isSubsection70_5Elected());
                    }
                    if (electedPart.isPresent() != (toSpouse && some && !all)
                            || electedPart
                                    .filter(p -> !p.isSubsection70_5Elected())
                                    .isPresent()) {
                        differences.add(id + ": " + account.getId() + " elected in part " + electedPart.isPresent());
                    }
                }
            }
            for (var property : request.getProperties()) {
                boolean holds = property.getOwnerId().equals(person.getId())
                        || person.getId().equals(property.getCoOwnerId());
                if (!holds) {
                    continue;
                }
                expected++;
                var asked = byId.get(property.getId().value());
                if (asked == null) {
                    differences.add(id + ": " + property.getId() + " missing");
                    continue;
                }
                boolean residence = property.getType().isPersonalUse();
                if (asked.getType()
                        != (residence
                                ? PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE
                                : PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)) {
                    differences.add(id + ": " + property.getId() + " a " + asked.getType());
                }
                var designated = asked.findDesignatedYears();
                // The principal residence every year owned while resident in Canada at any time in it (s.
                // 40(2)(b)'s B), any other none (left out).
                var residentIn = ResidenceInCanada.of(person);
                var years = designated.orElse(List.of());
                int deathYear = mapped.getDateOfDeath().getYear();
                long residentYearsOwned = asked.findYearsOwned()
                        .map(owned -> IntStream.rangeClosed(deathYear - owned + 1, deathYear)
                                .mapToObj(Year::of)
                                .filter(residentIn::residentAtAnyTimeIn)
                                .count())
                        .orElse(0L);
                boolean right = property.isPrincipalResidence()
                        ? years.size() == residentYearsOwned && years.stream().allMatch(residentIn::residentAtAnyTimeIn)
                        : years.isEmpty();
                if (residence && !right) {
                    differences.add(id + ": " + property.getId() + " designated " + designated);
                }
                if (asked.getFairMarketValue().compareTo(property.getValue()) != 0) {
                    differences.add(id + ": " + property.getId() + " at " + asked.getFairMarketValue());
                }
                var cost = Optional.ofNullable(given.get(property.getId().value()))
                        .map(p -> p.path("adjustedCostBase"))
                        .filter(c -> !c.isMissingNode())
                        .map(JsonNode::decimalValue)
                        .orElse(property.getValue().amount());
                if (asked.getAdjustedCostBase().amount().compareTo(cost) != 0) {
                    differences.add(id + ": " + property.getId() + " cost " + asked.getAdjustedCostBase());
                }
                int holders = property.getCoOwnerId() == null ? 1 : 2;
                if (asked.getDeceasedShare()
                                .value()
                                .multiply(BigDecimal.valueOf(holders))
                                .compareTo(BigDecimal.ONE)
                        != 0) {
                    differences.add(id + ": " + property.getId() + " share " + asked.getDeceasedShare());
                }
                int start = rows.keySet().stream().min(Integer::compare).orElseThrow();
                int owned = mapped.getDateOfDeath().getYear() - start + 1;
                if (residence && asked.findYearsOwned().filter(y -> y == owned).isEmpty()) {
                    differences.add(id + ": " + property.getId() + " owned " + asked.findYearsOwned());
                }
                boolean elected = asked.getPassesTo() == PassesTo.SPOUSE && property.isElectOutOfSpousalRollover();
                if (asked.isSubsection70_5Elected() != elected) {
                    differences.add(id + ": " + property.getId() + " elected " + asked.isSubsection70_5Elected());
                }
            }
            if (mapped.getProperties().size() != expected) {
                differences.add(id + ": " + mapped.getProperties().size() + " properties, the plan " + expected);
            }
            if (mapped.findSpouse().isEmpty()
                    && mapped.getProperties().stream().anyMatch(p -> p.getPassesTo() != PassesTo.ESTATE)) {
                differences.add(id + ": passes to a spouse the request doesn't have");
            }
            // A spouse only where the projection has someone outlive the year of death.
            int year = mapped.getDateOfDeath().getYear();
            boolean survivor = request.getTaxpayers().stream()
                    .filter(t -> !t.getId().equals(person.getId()))
                    .anyMatch(t -> Optional.ofNullable(deaths.get(t.getId().value()))
                            .map(d -> Integer.parseInt(d.substring(0, 4)) > year)
                            .orElse(false));
            if (mapped.findSpouse().isPresent() && !survivor) {
                differences.add(id + ": a spouse, but no one outlives " + year);
            }
            mapped.getProperties().stream()
                    .filter(p -> p.findSpouseTransfersTo().isPresent()
                            && (p.getPassesTo() != PassesTo.SPOUSE
                                    || (p.getType() != PropertyAtDeathCalculator.Type.RRSP
                                            && p.getType() != PropertyAtDeathCalculator.Type.RRIF)))
                    .forEach(p -> differences.add(id + ": " + p.getId() + " transferred by a spouse it isn't paid to"));
        }
        assertThat(differences).isEmpty();
    }

    private static boolean isCashOnlyNonRegistered(Account account) {
        return account.findHoldings()
                .map(holdings -> switch (holdings) {
                    case SummaryHoldings s ->
                        s.findInvestmentType()
                                .filter(Investment.Type.CASH::equals)
                                .isPresent();
                    case ListedHoldings l ->
                        !l.getInvestments().isEmpty()
                                && l.getInvestments().stream().allMatch(Investment::isCash);
                })
                .orElse(false);
    }
}
