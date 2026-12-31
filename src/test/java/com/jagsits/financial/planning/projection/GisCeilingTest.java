package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.optimization.Strategy;
import com.jagsits.financial.planning.optimization.StrategyPlanner;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GisCeilingTest {

    private static final PersonId P1 = PersonId.of("p1");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();
    private final StrategyPlanner strategyPlanner = PlanningTestUtils.strategyPlanner();
    private final JsonMapper json = Json.mapper();

    @Test
    void singleRetireeHoldsRrspDrawsUnderGisThresholdAndPreservesNextYearGis() {
        var uncapped = project(singleRetireeJson(false));
        var capped = project(singleRetireeJson(true));

        var uncapped2026 = uncapped.years().get(0);
        var capped2026 = capped.years().get(0);
        var uncapped2027 = uncapped.years().get(1);
        var capped2027 = capped.years().get(1);

        // 2026 single GIS threshold is $23,112; OAS is excluded from GIS income, so RRSP draw stays near/under $23,112
        // and TFSA covers the rest of spending, preserving GIS in 2027.
        Money uncappedRrsp = withdrawn(uncapped2026, "rrsp");
        Money cappedRrsp = withdrawn(capped2026, "rrsp");
        assertThat(uncappedRrsp).isGreaterThan(Money.of(30_000));
        assertThat(cappedRrsp).isLessThanOrEqualTo(Money.of(23_112));
        assertThat(cappedRrsp).isGreaterThan(Money.ZERO);
        assertThat(withdrawn(capped2026, "tfsa")).isGreaterThan(Money.ZERO);

        Money uncappedGis2027 =
                uncapped2027.nominal().flows().governmentPensions().gis().total();
        Money cappedGis2027 =
                capped2027.nominal().flows().governmentPensions().gis().total();
        assertThat(uncappedGis2027).isEqualTo(Money.ZERO);
        assertThat(cappedGis2027).isGreaterThan(Money.ZERO);
    }

    @Test
    void coupleBothOnOasUsesCombinedCoupleGisThreshold() {
        var result = project(coupleJson("1960-01-01", "1960-01-01"));
        var year2026 = result.years().get(0);

        // 2026 couple-both-on-OAS GIS threshold is $30,528 combined.
        Money combinedRrsp = withdrawn(year2026, "rrsp-1").plus(withdrawn(year2026, "rrsp-2"));
        assertThat(combinedRrsp).isLessThanOrEqualTo(Money.of(30_528));
        assertThat(combinedRrsp).isGreaterThan(Money.of(23_112));
        assertThat(withdrawn(year2026, "tfsa")).isGreaterThan(Money.ZERO);
    }

    @Test
    void coupleWithOneOnOasUsesHigherOneOnOasThreshold() {
        // P1 is 66 (on OAS in 2026); P2 is 62 (not on OAS yet).
        var result = project(coupleJson("1960-01-01", "1964-01-01"));
        var year2026 = result.years().get(0);

        // 2026 couple-one-on-OAS GIS threshold is $55,392 combined (higher than $30,528 both-on-OAS).
        Money combinedRrsp = withdrawn(year2026, "rrsp-1").plus(withdrawn(year2026, "rrsp-2"));
        assertThat(combinedRrsp).isGreaterThan(Money.of(30_528));
        assertThat(combinedRrsp).isLessThanOrEqualTo(Money.of(55_392));
    }

    @Test
    void underTheGisThresholdStrategyOrdersRegisteredAfterTfsaAndSetsCeilingFromEarliestOas() {
        var plan = normalizer
                .normalize(json.readValue(coupleJson("1960-01-01", "1964-01-01"), ProjectionRequest.class))
                .value();
        var preset = strategyPlanner.preset(plan, Strategy.UNDER_THE_GIS_THRESHOLD);

        assertThat(preset.getStrategy()).isEqualTo(Strategy.UNDER_THE_GIS_THRESHOLD);
        assertThat(preset.findSources().orElseThrow())
                .extracting(e -> ((FundingEntry.Account) e).getAccountId())
                .containsExactly(AccountId.of("tfsa"), AccountId.of("rrsp-1"), AccountId.of("rrsp-2"));
        assertThat(preset.findGisCeiling()).isPresent();
        var ceiling = preset.findGisCeiling().orElseThrow();
        assertThat(ceiling.getStarts())
                .isEqualTo(PlanDate.PensionStart.builder()
                        .personId(P1)
                        .pension(LifeEvent.Pension.OAS)
                        .build());
        assertThat(ceiling.getCeiling())
                .isEqualTo(PlanAmount.GisThreshold.builder().build());
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(requestJson, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static Money withdrawn(YearProjection year, String accountId) {
        return year.household()
                .accounts()
                .get(AccountId.of(accountId))
                .nominal()
                .withdrawals();
    }

    private static String singleRetireeJson(boolean withGisCeiling) {
        String ceiling = withGisCeiling ? """
                ,
                "gisCeiling": {}
                """ : "";
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 68,
                      "oas": {
                        "starts": {"_type": "AGE", "personId": "p1", "age": 65},
                        "residencyYears": 40
                      }
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": {"_type": "FIXED", "value": 45000},
                        "frequency": "YEARLY",
                        "starts": {"_type": "DATE", "date": "2026-01-01"}
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0},
                    {"id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": {"_type": "SUMMARY", "balance": 200000}},
                    {"id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1", "holdings": {"_type": "SUMMARY", "balance": 200000}}
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "ACCOUNT", "accountId": "rrsp"},
                      {"_type": "ACCOUNT", "accountId": "tfsa"}
                    ]%s
                  }
                }
                """.formatted(ceiling);
    }

    private static String coupleJson(String birth1, String birth2) {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "%s",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 68,
                      "oas": {
                        "starts": {"_type": "AGE", "personId": "p1", "age": 65},
                        "residencyYears": 40
                      }
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "%s",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 68,
                      "oas": {
                        "starts": {"_type": "AGE", "personId": "p2", "age": 65},
                        "residencyYears": 40
                      }
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["p1", "p2"], "type": "MARRIED", "startDate": "1990-01-01"}
                  ],
                  "supporterIds": [],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": {"_type": "FIXED", "value": 70000},
                        "frequency": "YEARLY",
                        "starts": {"_type": "DATE", "date": "2026-01-01"}
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0},
                    {"id": "rrsp-1", "name": "Alex RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": {"_type": "SUMMARY", "balance": 200000}},
                    {"id": "rrsp-2", "name": "Sam RRSP", "_type": "RRSP", "ownerId": "p2", "holdings": {"_type": "SUMMARY", "balance": 200000}},
                    {"id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1", "holdings": {"_type": "SUMMARY", "balance": 200000}}
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "ACCOUNT", "accountId": "rrsp-1"},
                      {"_type": "ACCOUNT", "accountId": "rrsp-2"},
                      {"_type": "ACCOUNT", "accountId": "tfsa"}
                    ],
                    "gisCeiling": {}
                  }
                }
                """.formatted(birth1, birth2);
    }
}
