package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.projection.FromPlan;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The projection's Schedule 6 requests for a corporation's suspended losses (s. 40(3.3), (3.4)), and a trust's T3
 * Schedule 1, on projection scenarios worked by hand (their checked.md), one changed for its case: the year's request,
 * its opening and the day its trades are known to, and what the T2 or the T3 files of the calculator's answer, checked
 * as CapitalPropertyRequestsChecks checks every plan's.
 */
@SpringBootTest(classes = {CfoApplication.class, CapitalPropertyRequestsChecks.Recording.class})
class CapitalPropertyRequestsTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId SUBCO = CorporationId.of("subco");
    private static final TrustId TRUST_OF_ALEX = TrustId.of("alter-ego-trust");

    @Autowired
    ProjectionEngine engine;

    @Autowired
    FromPlan fromPlan;

    @Autowired
    AutowireCapableBeanFactory beans;

    final JsonMapper json = Json.mapper();

    private CapitalPropertyRequestsChecks checks;

    @BeforeEach
    void checks() {
        checks = beans.createBean(CapitalPropertyRequestsChecks.class);
    }

    /** A Schedule 6 the projection asked for (no states asked, the trades known to a day) and its request. */
    private record Filed(
            CapitalPropertyRequestsChecks.Asked asked, LocalDate knownTo, CapitalPropertyResponse.Schedule6 row) {

        Money total() {
            return row.sharesGainOrLoss().plus(row.bondsGainOrLoss()).plus(row.otherGainOrLoss());
        }
    }

    /**
     * Hand-worked (corporations/corporate-suspended-loss-realized, s. 40(3.4)(a), (b)(i)): HoldCo's $5,000 XEQT loss of
     * March 1, 2026, Alex (affiliated) buying XEQT on March 10, is suspended and realized on June 1 as Alex sells his:
     * its 2026 Schedule 6 realizes the $5,000 beside the fund's $10,000 gain, $5,000 filed on line 890.
     */
    @Test
    void aLossRealizedInTheYearItWasSuspended() {
        var projected = project(scenario("corporate-suspended-loss-realized"));
        var filed = filed(HOLDCO, Year.of(2026));
        assertThat(filed).anySatisfy(f -> {
            assertThat(f.asked().request().getSuspendedLosses()).isEmpty();
            assertThat(f.row().suspendedLossesRealized()).isEqualTo(Money.of("5000"));
            assertThat(f.total()).isEqualTo(Money.of("5000"));
        });
        assertThat(line890(projected, "holdco", 2026)).isEqualTo(Money.of("5000"));
        checks.eachT2FilesTheCalculatorsSchedule6(requireNonNull(projection), eachYear);
    }

    /**
     * Hand-worked (corporations/corporate-suspended-loss-realized-december, its second XEQT sale moved to June 15,
     * 2027): HoldCo's $4,000 loss of March 1, 2026, bought back March 15 and held, is still suspended at the end of
     * 2026 (its 2026 line 890 nil); its 2027 request opens with it, and selling all its XEQT on June 15, 2027, none
     * held through July 14, begins a 30-day period ((3.4)(b)(i)): realized on June 15, its 2027 Schedule 6 the fund's
     * $10,000 gain less it, $6,000.
     */
    @Test
    void aLossSuspendedInAnEarlierYearIsRealizedFromTheOpening() {
        var tree = scenario("corporate-suspended-loss-realized-december");
        for (var transfer : tree.path("budget").withArray("transfers")) {
            if (transfer.path("id").asString().equals("sell-xeqt-again")) {
                ((ObjectNode) transfer.path("starts")).put("date", "2027-06-15");
            }
        }
        var projected = project(tree);
        var filed = filed(HOLDCO, Year.of(2027));
        assertThat(filed).anySatisfy(f -> {
            assertThat(f.asked().request().getSuspendedLosses()).singleElement().satisfies(loss -> {
                assertThat(loss.getDisposedOn()).isEqualTo(LocalDate.parse("2026-03-01"));
                assertThat(loss.getLoss()).isEqualTo(Money.of("4000"));
            });
            assertThat(f.row().suspendedLossesRealized()).isEqualTo(Money.of("4000"));
            assertThat(f.total()).isEqualTo(Money.of("6000"));
        });
        assertThat(line890(projected, "holdco", 2026)).isEqualTo(Money.ZERO);
        assertThat(line890(projected, "holdco", 2027)).isEqualTo(Money.of("6000"));
        checks.eachT2FilesTheCalculatorsSchedule6(requireNonNull(projection), eachYear);
    }

    /**
     * Hand-worked (corporations/corporate-suspended-loss-realized-december): HoldCo sells all its XEQT on December 15,
     * 2027, its $4,000 loss suspended since 2026. Filed with the trades known to December 31, the 30-day period it
     * begins ends in January, so it isn't tested: the 2027 Schedule 6 is the fund's $10,000 gain alone. Once 2028's
     * trades are known (none in January), the rework's realizes the $4,000 on December 15: $6,000, the line 890 the
     * year's row shows as reassessed.
     */
    @Test
    void aLateDecemberLossIsDeferredThenRealizedOnTheRework() {
        var projected = project(scenario("corporate-suspended-loss-realized-december"));
        var filed = filed(HOLDCO, Year.of(2027));
        assertThat(filed)
                .filteredOn(f -> f.knownTo().equals(LocalDate.parse("2027-12-31")))
                .anySatisfy(f -> {
                    assertThat(f.row().suspendedLossesRealized()).isEqualTo(Money.ZERO);
                    assertThat(f.total()).isEqualTo(Money.of("10000"));
                });
        assertThat(filed)
                .filteredOn(f -> f.knownTo().equals(LocalDate.parse("2028-12-31")))
                .anySatisfy(f -> {
                    assertThat(f.row().suspendedLossesRealized()).isEqualTo(Money.of("4000"));
                    assertThat(f.total()).isEqualTo(Money.of("6000"));
                });
        assertThat(line890(projected, "holdco", 2027)).isEqualTo(Money.of("6000"));
        checks.eachT2FilesTheCalculatorsSchedule6(requireNonNull(projection), eachYear);
    }

    /**
     * Hand-worked (corporations/corporate-suspended-loss-subsidiary-closes, s. 88(1), (1)(e.2), 87(2)(g.3)): SubCo's
     * $10,000 XEQT loss of March 1, 2026, HoldCo buying XEQT on March 10, is suspended; SubCo's winding-up into HoldCo
     * on December 31 is s. 88(1)'s, so it passes to HoldCo (SubCo's 2026 Schedule 6 nil). HoldCo's 2027 request names
     * the winding-up and opens with the loss; HoldCo selling its XEQT on June 1, 2027, none affiliated holding any,
     * realizes it: its Schedule 6 the VFV's $40,000 gain less it, $30,000.
     */
    @Test
    void aParentRealizesItsSubsidiarysLoss() {
        var projected = project(scenario("corporate-suspended-loss-subsidiary-closes"));
        assertThat(filed(SUBCO, Year.of(2026)))
                .allSatisfy(f -> assertThat(f.total()).isEqualTo(Money.ZERO));
        var filed = filed(HOLDCO, Year.of(2027));
        assertThat(filed).anySatisfy(f -> {
            assertThat(f.asked().request().getWindingUps()).anySatisfy(w -> {
                assertThat(w.getCorporationId()).isEqualTo(SUBCO);
                assertThat(w.getShareClasses()).isNotEmpty();
                assertThat(w.getShareholders()).isNotEmpty();
                assertThat(w.parent()).contains(HOLDCO);
            });
            assertThat(f.asked().request().getSuspendedLosses()).singleElement().satisfies(loss -> {
                assertThat(loss.getDisposedOn()).isEqualTo(LocalDate.parse("2026-03-01"));
                assertThat(loss.getLoss()).isEqualTo(Money.of("10000"));
            });
            assertThat(f.row().suspendedLossesRealized()).isEqualTo(Money.of("10000"));
            assertThat(f.total()).isEqualTo(Money.of("30000"));
        });
        assertThat(line890(projected, "holdco", 2027)).isEqualTo(Money.of("30000"));
        checks.eachT2FilesTheCalculatorsSchedule6(requireNonNull(projection), eachYear);
    }

    /**
     * The check fails a T2 request whose Schedule 6 isn't capital property's (corporations/corporate-suspended-loss-
     * realized, HoldCo's 2026 part A a dollar more than the calculator's).
     */
    @Test
    void aT2FilingAnotherSchedule6Fails() {
        project(scenario("corporate-suspended-loss-realized"));
        var year = Year.of(2026);
        var requests = requireNonNull(eachYear.get(year));
        var t2 = requireNonNull(requests.corporateTax());
        var mutated = t2.withCorporations(t2.getCorporations().stream()
                .map(c -> c.getId().equals(HOLDCO)
                        ? c.withInvestmentIncome(c.getInvestmentIncome()
                                .withSchedule6(c.getInvestmentIncome()
                                        .findSchedule6()
                                        .orElseThrow()
                                        .withShares(c.getInvestmentIncome()
                                                .findSchedule6()
                                                .orElseThrow()
                                                .getShares()
                                                .plus(Money.of(1)))))
                        : c)
                .toList());
        var changed = new HashMap<>(eachYear);
        changed.put(year, requests.toBuilder().corporateTax(mutated).build());
        assertThatThrownBy(() -> checks.eachT2FilesTheCalculatorsSchedule6(requireNonNull(projection), changed))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("holdco 2026: its T2's Schedule 6");
    }

    /**
     * Hand-worked (corporations/alter-ego-trust-funded-from-account-reversionary, s. 104(4)(a)): the trust's payout
     * sale on December 31, 2026, $5,000 for a $3,095.24 cost, is on its T3 Schedule 1, $1,904.76 (line 21); the day's
     * s. 104(4) deemed disposition, a $38,095.24 gain, is Form T1055's, not the schedule's.
     */
    @Test
    void aTrustsSaleOnItsDeemedDispositionDay() {
        var projected = project(scenario("alter-ego-trust-funded-from-account-reversionary"));
        assertThat(schedule1s(TRUST_OF_ALEX, Year.of(2026))).allSatisfy(s -> {
            assertThat(s.sharesProceeds()).isEqualTo(Money.of("5000"));
            assertThat(s.sharesGainOrLoss()).isEqualTo(Money.of("1904.76"));
        });
        assertThat(trustLine(projected, "alter-ego-trust", 2026, "capitalGainsOrLosses"))
                .isEqualTo(Money.of("1904.76"));
        checks.eachT3FilesTheCalculatorsSchedule1(asked(), projected);
    }

    /**
     * Hand-worked (corporations/family-trust-loss-suspended-then-realized, s. 40(3.4)): the trust's $1,219.51 XEQT loss
     * on its 2026 payouts' sale, suspended by Alex's purchase of January 10, 2027 (its 2026 Schedule 1 nil), is
     * realized as he sells on June 30, 2027: its 2027 Schedule 1 that loss and the year's own $1,218.06, -$2,437.57.
     */
    @Test
    void aTrustsLossSuspendedThenRealized() {
        var projected = project(scenario("family-trust-loss-suspended-then-realized"));
        var trust = TrustId.of("family-trust");
        assertThat(schedule1s(trust, Year.of(2026)))
                .anySatisfy(s -> assertThat(s.sharesGainOrLoss()).isEqualTo(Money.ZERO));
        assertThat(trustLine(projected, "family-trust", 2026, "capitalGainsOrLosses"))
                .isEqualTo(Money.ZERO);
        assertThat(schedule1s(trust, Year.of(2027))).anySatisfy(s -> {
            assertThat(s.suspendedLossesRealized()).isEqualTo(Money.of("1219.51"));
            assertThat(s.sharesGainOrLoss()).isEqualTo(Money.of("-2437.57"));
        });
        assertThat(trustLine(projected, "family-trust", 2027, "capitalGainsOrLosses"))
                .isEqualTo(Money.of("-2437.57"));
        checks.eachT3FilesTheCalculatorsSchedule1(asked(), projected);
    }

    private static List<CapitalPropertyResponse.T3Schedule1> schedule1s(TrustId trust, Year year) {
        return asked().stream()
                .flatMap(a -> a.response().t3Schedule1().stream())
                .filter(s -> s.trustId().equals(trust) && s.year().equals(year))
                .toList();
    }

    private static Money trustLine(JsonNode projected, String trust, int year, String line) {
        for (var row : projected.path("years")) {
            if (row.path("year").asInt() == year) {
                var t = row.path("trusts").path(trust).path("nominal").path("schedule1");
                if (!t.isMissingNode()) {
                    return Money.of(t.path(line).decimalValue());
                }
            }
        }
        throw new AssertionError("no " + trust + " " + year);
    }

    private ObjectNode scenario(String name) {
        return (ObjectNode) json.readTree(ProjectionScenarios.ROOT
                .resolve("corporations")
                .resolve(name)
                .resolve("request.json")
                .toFile());
    }

    /** The last plan projected's requests of each year, from a run of its own before the projection's. */
    private Map<Year, ProjectionEngine.CalculatorRequests> eachYear = Map.of();

    /** The last plan projected. */
    private @Nullable ProjectionResponse projection;

    private JsonNode project(ObjectNode tree) {
        var request = json.treeToValue(tree, ProjectionRequest.class);
        eachYear = fromPlan.calculatorRequestsOfEachYear(request, RunInputs.PLAN);
        RecordedCalls.clear();
        projection = engine.project(request, false);
        return json.valueToTree(projection);
    }

    private static List<CapitalPropertyRequestsChecks.Asked> asked() {
        return RecordedCalls.of(CapitalPropertyRequestsChecks.Asked.class);
    }

    private static List<Filed> filed(CorporationId corporation, Year year) {
        return asked().stream()
                .filter(a -> a.request().getStatesOn().isEmpty())
                .flatMap(a -> a.request().findThirtyDayPeriodsEndingBy().stream()
                        .flatMap(day -> a.response().schedule6().stream()
                                .filter(s -> s.corporationId().equals(corporation)
                                        && s.year().equals(year))
                                .map(row -> new Filed(a, day, row))))
                .toList();
    }

    private static Money line890(JsonNode projected, String corporation, int year) {
        for (var row : projected.path("years")) {
            if (row.path("year").asInt() == year) {
                return Money.of(row.path("corporations")
                        .path(corporation)
                        .path("nominal")
                        .path("tax")
                        .path("schedule6")
                        .path("capitalGainsOrLosses")
                        .decimalValue());
            }
        }
        throw new AssertionError("no " + year);
    }
}
