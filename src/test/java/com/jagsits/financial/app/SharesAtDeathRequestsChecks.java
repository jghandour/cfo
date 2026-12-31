package com.jagsits.financial.app;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.estate.PassesTo;
import com.jagsits.financial.estate.SharesAtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.shareholder.InheritedShares;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The shares at death request a year with shares taxed at a death opens the calculator on (what the page fills from the
 * plan, a corporation's the first holding its shares) is the one the projection asks: through the calculator each
 * deceased's final returns' tax on the shares and their estate's tax the way taken are the projection's estate's, to
 * the cent, both directly and round-tripped through JSON (holdings carry exact share counts rather than six-decimal
 * rates), the way taken the strategy's; and what the shares leave the estate, the refund the corporations keep (the
 * calculator's, every holder's dividends in the request) taken off.
 */
class SharesAtDeathRequestsChecks implements WithAssertions {

    @Autowired
    SharesAtDeathCalculator calculator;

    @Autowired
    PersonalTaxCalculator personalTaxCalculator;

    final JsonMapper json = Json.mapper();

    void theRequestGivesTheProjectionsTaxOnTheShares(PlanCase plan) {
        JsonNode projected = plan.projectionTree();
        var years = new LinkedHashSet<Year>();
        projected.path("summary").path("estates").forEach(e -> {
            if (e.path("nominal").path("shares").asDouble() > 0) {
                years.add(
                        Year.from(LocalDate.parse(e.path("nominal").path("date").asString())));
            }
        });
        var differences = new ArrayList<String>();
        var firstYears = new HashMap<CorporationId, Year>();
        for (var year : years) {
            var asked = plan.calculatorRequests(
                            FromPlanRequest.Subject.OfYear.builder().year(year).build())
                    .sharesAtDeath();
            assertThat(asked).as("%s's request", year).isNotNull();
            var direct = calculator.calculate(requireNonNull(asked));
            var sent = calculator.calculate(json.readValue(json.writeValueAsString(asked), SharesAtDeathRequest.class));
            projected.path("summary").path("estates").forEach(e -> {
                var estate = e.path("nominal");
                var person = PersonId.of(estate.path("personId").asString());
                if (!direct.deceased().containsKey(person)) {
                    return;
                }
                var way = getRequired(direct.deceased(), person).way();
                compare(
                        year,
                        person,
                        "finalReturnTax",
                        estate.path("sharesFinalReturnTax"),
                        direct,
                        sent,
                        null,
                        differences);
                compare(year, person, "estateTax", estate.path("sharesEstateTax"), direct, sent, way, differences);
                compare(year, person, "shares", estate.path("shares"), direct, sent, way, differences);
            });
            withoutShares(projected, year, asked, differences);
            for (var holding : asked.getHoldings()) {
                // A corporation's request is the first year's with its shares.
                if (!firstYears.containsKey(holding.getCorporationId())) {
                    firstYears.put(holding.getCorporationId(), year);
                    var forCorporation = corporationsRequest(plan, holding.getCorporationId());
                    assertThat(forCorporation)
                            .as("%s's request", holding.getCorporationId())
                            .isNotNull();
                    assertThat(json.writeValueAsString(forCorporation))
                            .as("%s's request", holding.getCorporationId())
                            .isEqualTo(json.writeValueAsString(asked));
                }
            }
        }
        assertThat(differences).isEmpty();
    }

    /**
     * Where a first death's spouse takes the shares, nothing is elected out of the rollover (s. 70(6.2)) and both are
     * resident in Canada immediately before it, the projection asks the calculator nothing: the spouse's cost is the
     * deceased's, carried as entered (SharesAtFirstDeath). That is the calculator's recipientCost with nothing deemed
     * sold (s. 70(6)(d)(ii)): each class of each corporation the deceased holds, as entered (no freeze in effect, no
     * trust holding it, whose costs the run works), sent passing to the spouse with nothing elected, its row rolls
     * over at that cost.
     */
    void theSpousesCostWithNothingElectedIsTheCalculators(PlanCase plan) {
        var calendar = plan.calendar();
        var events = calendar.events();
        var normalized = calendar.normalized();
        var differences = new ArrayList<String>();
        for (var person : normalized.getTaxpayers()) {
            var deceased = person.getId();
            var heir = InheritedShares.heir(events, deceased);
            if (heir.isEmpty()) {
                continue;
            }
            var death = events.getDeath(deceased);
            var spouse = normalized.getTaxpayers().stream()
                    .filter(t -> t.getId().equals(heir.get()))
                    .findFirst()
                    .orElseThrow();
            if (!ResidenceInCanada.of(person).residentImmediatelyBefore(death)
                    || !ResidenceInCanada.of(spouse).residentImmediatelyBefore(death)
                    || elects(normalized, deceased)) {
                continue;
            }
            var holdingsList = new ArrayList<SharesAtDeathCalculator.Holding>();
            var costs = new LinkedHashMap<String, Money>();
            for (var corporation : normalized.getCorporations()) {
                boolean frozen = corporation
                        .findFreeze()
                        .filter(f -> !f.getYear().isAfter(Year.from(death)))
                        .isPresent();
                boolean byTrust = corporation.getShareholders().stream()
                        .anyMatch(h -> h.getHolderId().findTrust().isPresent());
                if (frozen || byTrust) {
                    continue;
                }
                var byClass = new LinkedHashMap<ShareClassId, List<Corporation.Holding>>();
                corporation.getShareholders().stream()
                        .filter(h -> h.getHolderId().equals(deceased))
                        .flatMap(h -> h.getHoldings().stream())
                        .forEach(h -> byClass.computeIfAbsent(h.getShareClassId(), _ -> new ArrayList<>())
                                .add(h));
                byClass.forEach((k, holdings) -> {
                    BigDecimal shares = holdings.stream()
                            .map(Corporation.Holding::getShares)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    BigDecimal issued = corporation.getShareholders().stream()
                            .flatMap(h -> h.getHoldings().stream())
                            .filter(h -> h.getShareClassId().equals(k))
                            .map(Corporation.Holding::getShares)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    Money cost = holdings.stream()
                            .map(Corporation.Holding::getAdjustedCostBase)
                            .collect(Money.summing());
                    costs.put(corporation.getId().value() + "/" + k.value(), cost);
                    holdingsList.add(SharesAtDeathCalculator.Holding.builder()
                            .holderId(deceased)
                            .corporationId(corporation.getId())
                            .passesTo(PassesTo.SPOUSE)
                            .shareClassId(k)
                            .shares(shares)
                            .issuedShares(issued)
                            .sharesAdjustedCostBase(cost)
                            .subsection70_5ElectedShares(BigDecimal.ZERO)
                            .build());
                });
            }
            if (costs.isEmpty()) {
                continue;
            }
            Year year = Year.from(death);
            var returns = plan.calculatorRequests(
                            FromPlanRequest.Subject.OfYear.builder().year(year).build())
                    .personalTax();
            assertThat(returns).as("%s's returns", year).isNotNull();
            var answer = calculator.calculate(SharesAtDeathRequest.builder()
                    .holdings(holdingsList)
                    .year(year)
                    .inflationRate(normalized.getAssumptions().getInflationRate())
                    .finalReturns(requireNonNull(returns))
                    .build());
            for (var row : answer.rolledOver().getOrDefault(deceased, List.of())) {
                var key = row.corporationId().value() + "/"
                        + requireNonNull(row.shareClassId()).value();
                if (!row.rollsOver() || !row.recipientCost().equals(getRequired(costs, key))) {
                    differences.add("%s %s: rolls over %s, recipientCost %s, the deceased's cost %s"
                            .formatted(deceased, key, row.rollsOver(), row.recipientCost(), costs.get(key)));
                }
            }
        }
        assertThat(differences).isEmpty();
    }

    private static boolean elects(ProjectionRequest plan, PersonId deceased) {
        return plan.getCorporations().stream()
                .anyMatch(c -> c.getShareholders().stream()
                                .filter(h -> h.getHolderId().equals(deceased))
                                .flatMap(h -> h.getHoldings().stream())
                                .anyMatch(h -> h.findSharesElectedOutOfSpousalRollover()
                                        .filter(n -> n.signum() > 0)
                                        .isPresent())
                        || c.findFreeze().stream()
                                .flatMap(f -> f.getShareholders().stream())
                                .anyMatch(n -> n.getHolderId().equals(deceased)
                                        && n.findSharesElectedOutOfSpousalRollover()
                                                .filter(e -> e.signum() > 0)
                                                .isPresent()));
    }

    /**
     * The household's final returns without the shares, through the personal tax calculator, are the projection's
     * returns that year less the tax on the shares: the request's returns aren't the calculator's own figures.
     */
    private void withoutShares(JsonNode projected, Year year, SharesAtDeathRequest asked, List<String> differences) {
        var returns = personalTaxCalculator.calculate(asked.getFinalReturns());
        Money without =
                returns.people().values().stream().map(p -> p.tax().totalTax()).collect(Money.summing());
        Money sharesTax = Money.ZERO;
        for (var e : projected.path("summary").path("estates")) {
            var estate = e.path("nominal");
            if (Year.from(LocalDate.parse(estate.path("date").asString())).equals(year)) {
                sharesTax = sharesTax.plus(
                        Money.of(estate.path("sharesFinalReturnTax").decimalValue()));
            }
        }
        Money projection = Money.ZERO;
        for (var row : projected.path("years")) {
            if (row.path("year").asInt() == year.getValue()) {
                for (var tax : row.path("household").path("taxes")) {
                    projection = projection.plus(
                            Money.of(tax.path("nominal").path("totalTax").decimalValue()));
                }
            }
        }
        if (projection.minus(sharesTax).minus(without).abs().isGreaterThan(Money.CENT)) {
            differences.add("%s: the final returns without the shares %s, the projection's less the shares' %s"
                    .formatted(year, without, projection.minus(sharesTax)));
        }
    }

    private SharesAtDeathRequest corporationsRequest(PlanCase plan, CorporationId corporation) {
        return plan.calculatorRequests(FromPlanRequest.Subject.OfCorporation.builder()
                        .corporationId(corporation)
                        .build())
                .sharesAtDeath();
    }

    private static void compare(
            Year year,
            PersonId person,
            String what,
            JsonNode projection,
            SharesAtDeath direct,
            SharesAtDeath sent,
            SharesAtDeath.@Nullable Way estate,
            List<String> differences) {
        Money expected = projection.isMissingNode() ? Money.ZERO : Money.of(projection.decimalValue());
        Money exact = figure(getRequired(direct.deceased(), person), what, estate);
        Money fromJson = figure(getRequired(sent.deceased(), person), what, estate);
        if (expected.minus(exact).abs().isGreaterThan(Money.CENT)
                || expected.minus(fromJson).abs().isGreaterThan(Money.CENT)) {
            differences.add("%s %s %s: %s, the calculator %s, from JSON %s"
                    .formatted(year, person, what, expected, exact, fromJson));
        }
    }

    /**
     * The final returns' tax, or with the way taken, the estate's on it, or what the shares leave the estate: what the
     * wind-ups pay them the way taken once the refund kept and the Part III.1 tax settle (the calculator's {@code paid}).
     */
    private static Money figure(SharesAtDeath.Deceased deceased, String what, SharesAtDeath.@Nullable Way estate) {
        if (what.equals("shares")) {
            Money shares = Money.ZERO;
            for (var holding : deceased.holdings().values()) {
                shares = shares.plus(holding.paidToEstate(requireNonNull(estate)));
            }
            return shares;
        }
        if (estate == null) {
            return deceased.finalReturnTax();
        }
        return deceased.outcome(estate).estateTax();
    }
}
