package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationRequest;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse.Result;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import java.time.LocalDate;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract, search invariants, and hand-checked search behaviour for {@code POST /api/v1/optimizations}.
 */
class OptimizationsContractTest implements WithAssertions {

    private final OptimizationEngine optimizer = PlanningTestUtils.optimizationEngine();
    private final JsonMapper json = Json.mapper();

    @Test
    void multiGoalComparesSelectedGoalsAndSharesEstateObjectiveRuns() {
        var response = optimize("""
                {
                  "plan": %s,
                  "variables": [
                    {
                      "_type": "SOURCE_ORDER",
                      "orders": [{ "rule": "REGISTERED_FIRST", "sources": [{ "_type": "ACCOUNT", "accountId": "chequing" }, { "_type": "ACCOUNT", "accountId": "rrsp" }, { "_type": "ACCOUNT", "accountId": "tfsa" }] }]
                    }
                  ],
                  "goals": ["MOST_TO_ESTATE", "MOST_TO_HEIRS", "LEAST_TAX"]
                }
                """.formatted(sourceOrderPlanJson()));

        assertSearchInvariants(response, true);
        assertThat(response.goalComparison()).isNotNull();
        var comparison = response.goalComparison();
        var goalNames = json.valueToTree(comparison.goals());
        assertThat(goalNames).hasSize(3);
        assertThat(goalNames.get(0).asString()).isEqualTo("MOST_TO_ESTATE");
        assertThat(goalNames.get(1).asString()).isEqualTo("MOST_TO_HEIRS");
        assertThat(goalNames.get(2).asString()).isEqualTo("LEAST_TAX");
        assertThat(comparison.byGoal()).hasSize(3);
        assertThat(comparison.candidates()).isNotEmpty();
        assertThat(comparison.candidates())
                .allSatisfy(row -> assertThat(row.scores()).hasSize(3));
        // Distinct (choices, estateObjective) runs: 2 choices x 3 estate objectives = 6 (never duplicating shared
        // objectives).
        assertThat(response.runs()).isLessThanOrEqualTo(6);
    }

    @Test
    void bestUnderStressReportsBestPlanUnderReportedStressCasesWithoutHoldingSearchToThem() {
        var response = optimize("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1980-01-01", "retirementDate": "2020-01-01", "lifeExpectancy": 47 }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0.05 },
                    "budget": {
                      "ageBasisPersonId": "p1",
                      "expenses": [
                        { "id": "car", "name": "Car", "amount": { "_type": "FIXED", "value": 21000, "growth": { "_type": "NONE" } }, "frequency": "SINGLE", "starts": { "_type": "DATE", "date": "2027-01-01" } }
                      ]
                    },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0 },
                      { "id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 20000 } }
                    ]
                  },
                  "reportedStressCases": [
                    { "_type": "PRESET", "preset": "CRASH_AT_RETIREMENT" },
                    { "_type": "MARKET", "name": "Halved", "from": "START", "path": [{ "excessReturnRate": -0.5 }] }
                  ]
                }
                """);

        assertSearchInvariants(response, true);
        assertThat(response.runs()).isEqualTo(1);
        assertThat(response.best().feasible()).isTrue();
        assertThat(response.bestUnderStress()).isNotNull();
        assertThat(response.bestUnderStress().cases()).hasSize(2);
        assertThat(response.bestUnderStress().summary().funded()).isZero();
        assertThat(response.bestUnderStress().summary().shortRuns()).containsExactly(0, 1);
        var stressCases = json.valueToTree(response.bestUnderStress()).get("cases");
        assertThat(stressCases)
                .allSatisfy(c -> assertThat(c.get("outcome").get("funded").booleanValue())
                        .isFalse());
    }

    @Test
    void corporationClosingPrefersKeepingProfitableOpcoOpenAndClosesUnprofitableOpco() {
        // Profitable OpCo earning $100k/yr: never closing earns a second year and leaves more to heirs.
        var keepOpen = optimize("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 61 }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": { "ageBasisPersonId": "p1" },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 }
                    ],
                    "corporations": [
                      {
                        "id": "opco", "name": "OpCo", "associatedGroup": "family",
                        "shareholders": [{ "holderId": "holdco" }],
                        "closes": { "_type": "DATE", "date": "2026-12-31" },
                        "businessIncome": { "amount": { "_type": "FIXED", "value": 100000 } },
                        "accounts": [{ "id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }]
                      },
                      {
                        "id": "holdco", "name": "HoldCo", "associatedGroup": "family",
                        "shareholders": [{ "holderId": "p1", "activeInBusiness": true }],
                        "accounts": [{ "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }]
                      }
                    ]
                  },
                  "variables": [
                    { "_type": "CORPORATION_CLOSING", "corporationId": "opco", "closings": [{ "_type": "NEVER" }] }
                  ],
                  "goal": "MOST_TO_HEIRS"
                }
                """);

        assertSearchInvariants(keepOpen, true);
        assertThat(keepOpen.runs()).isEqualTo(2);
        assertThat(keepOpen.best().amount()).isGreaterThan(keepOpen.plan().amount());
        assertThat(json.valueToTree(keepOpen.best().choices())
                        .get(0)
                        .get("closings")
                        .get(0)
                        .get("_type")
                        .asString())
                .isEqualTo("NEVER");

        // OpCo taking on a $200k lease in 2027 hits CORPORATE_SHORTFALL (infeasible); closing 2026-12-31 is feasible.
        var closeEarly = optimize("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 61 }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": { "ageBasisPersonId": "p1" },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 }
                    ],
                    "corporations": [
                      {
                        "id": "opco", "name": "OpCo", "associatedGroup": "family",
                        "shareholders": [{ "holderId": "holdco" }],
                        "businessIncome": { "amount": { "_type": "FIXED", "value": 100000 } },
                        "runningCosts": [{ "name": "Lease", "amount": { "_type": "FIXED", "value": 200000 }, "starts": { "_type": "DATE", "date": "2027-01-01" }, "deductibleFrom": "INVESTMENT_INCOME" }],
                        "accounts": [{ "id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }]
                      },
                      {
                        "id": "holdco", "name": "HoldCo", "associatedGroup": "family",
                        "shareholders": [{ "holderId": "p1", "activeInBusiness": true }],
                        "accounts": [{ "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }]
                      }
                    ]
                  },
                  "variables": [
                    { "_type": "CORPORATION_CLOSING", "corporationId": "opco", "closings": [{ "_type": "ON", "closes": { "_type": "DATE", "date": "2026-12-31" } }] }
                  ],
                  "goal": "MOST_TO_HEIRS"
                }
                """);

        assertSearchInvariants(closeEarly, true);
        assertThat(closeEarly.plan().feasible()).isFalse();
        assertThat(closeEarly.best().feasible()).isTrue();
        assertThat(closeEarly.best().amount()).isEqualTo(keepOpen.plan().amount());
    }

    @Test
    void cppSharingLowersLifetimeTaxForUnequalCouple() {
        var response = optimize("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1961-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 66, "cpp": { "_type": "ESTIMATE", "annualAt65": 16000 } },
                      { "_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1961-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 66, "cpp": { "_type": "ESTIMATE", "annualAt65": 4000 } }
                    ],
                    "supporterIds": ["p1", "p2"],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "pensionIncomeSplitting": { "_type": "NOT_ELECTED" },
                    "budget": {
                      "ageBasisPersonId": "p1",
                      "expenses": [
                        { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 40000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                      ]
                    },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                      { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 100000 } }
                    ]
                  },
                  "variables": [{ "_type": "CPP_SHARING", "shared": [true] }],
                  "goal": "LEAST_TAX"
                }
                """);

        assertSearchInvariants(response, true);
        assertThat(response.best().amount()).isLessThan(response.plan().amount());
        assertThat(json.valueToTree(response.best().choices())
                        .get(0)
                        .get("shared")
                        .get(0)
                        .asBoolean())
                .isTrue();
    }

    @Test
    void gainsRealizedEachYearBeatsStackingGainWithRrspAtDeath() {
        var response = optimize("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 61 }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": { "ageBasisPersonId": "p1" },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                      { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 100000, "annualReturnRate": 0 } },
                      { "id": "investments", "name": "Investments", "_type": "NON_REGISTERED", "ownerId": "p1", "holdings": { "_type": "LISTED", "investments": [{ "id": "fund", "name": "Fund", "balance": 100000, "adjustedCostBase": 50000 }] } }
                    ]
                  },
                  "variables": [
                    { "_type": "GAINS_REALIZED", "accountId": "investments", "realizings": [{ "_type": "EACH", "gains": { "amount": { "_type": "UNREALIZED_GAINS" } } }] }
                  ],
                  "goal": "MOST_TO_HEIRS"
                }
                """);

        assertSearchInvariants(response, true);
        assertThat(response.best().amount()).isGreaterThan(response.plan().amount());
        assertThat(json.valueToTree(response.best().choices())
                        .get(0)
                        .get("realizings")
                        .get(0)
                        .get("_type")
                        .asString())
                .isEqualTo("EACH");
    }

    @Test
    void incomeFloorSmoothsRrspDrawsToLowerLifetimeTax() {
        var response = optimize("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1961-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 67 }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": {
                      "ageBasisPersonId": "p1",
                      "expenses": [
                        { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 20000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                      ]
                    },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                      { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 150000 } }
                    ],
                    "drawdown": {
                      "incomeTargets": [{ "id": "meltdown", "personId": "p1", "floor": { "_type": "FIXED", "value": 31212 } }]
                    }
                  },
                  "variables": [{ "_type": "INCOME_FLOOR", "targetId": "meltdown", "floors": [0, 58523] }],
                  "goal": "LEAST_TAX"
                }
                """);

        assertSearchInvariants(response, true);
        assertThat(response.runs()).isEqualTo(3);
        assertThat(response.best().amount()).isLessThan(response.plan().amount());
        assertThat(Money.of(json.valueToTree(response.best().choices())
                        .get(0)
                        .get("floors")
                        .get(0)
                        .asString()))
                .isEqualTo(Money.of(58_523));
    }

    @Test
    void latestShortfallPrefersEarlierCppThatDelaysFirstShortfallYear() {
        var response = optimize("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1961-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 74, "cpp": { "_type": "ESTIMATE", "annualAt65": 12000, "starts": { "_type": "AGE", "personId": "p1", "age": 70 } } }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": {
                      "ageBasisPersonId": "p1",
                      "expenses": [
                        { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 20000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                      ]
                    },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                      { "id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 50000 } }
                    ]
                  },
                  "variables": [{ "_type": "CPP_START_AGE", "personId": "p1", "ages": [65] }],
                  "goal": "LATEST_SHORTFALL"
                }
                """);

        assertSearchInvariants(response, false);
        assertThat(response.plan().feasible()).isFalse();
        assertThat(response.best().feasible()).isFalse();
        assertThat(json.valueToTree(response.best().choices())
                        .get(0)
                        .get("ages")
                        .get(0)
                        .asInt())
                .isEqualTo(65);
        assertThat(response.plan().outcome().firstShortfallYear()).isEqualTo(Year.of(2028));
        assertThat(response.best().outcome().firstShortfallYear()).isEqualTo(Year.of(2031));
    }

    @Test
    void lifUnlockMakesLockedInPlanFeasibleEvenWithSmallerEstate() {
        var response = optimize("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1971-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 57 }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": {
                      "ageBasisPersonId": "p1",
                      "expenses": [
                        { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 10000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                      ]
                    },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000, "annualReturnRate": 0 },
                      { "id": "lira", "name": "LIRA", "_type": "LIRA", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 100000 } },
                      { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 0 } }
                    ],
                    "drawdown": {
                      "conversions": [{ "_type": "LIF", "accountId": "lira", "converts": { "_type": "AGE", "personId": "p1", "age": 55 } }]
                    }
                  },
                  "variables": [{ "_type": "LIF_UNLOCK", "accountId": "lira", "unlocked": [true] }],
                  "goal": "MOST_TO_ESTATE"
                }
                """);

        assertSearchInvariants(response, true);
        assertThat(response.plan().feasible()).isFalse();
        assertThat(response.best().feasible()).isTrue();
        assertThat(response.best().amount()).isLessThan(response.plan().amount());
        assertThat(json.valueToTree(response.best().choices())
                        .get(0)
                        .get("unlocked")
                        .get(0)
                        .asBoolean())
                .isTrue();
    }

    @Test
    void minimumReserveMarksTfsaFirstInfeasibleAndSelectsRegisteredFirst() {
        var response = optimize("""
                {
                  "plan": %s,
                  "variables": [
                    {
                      "_type": "SOURCE_ORDER",
                      "orders": [{ "rule": "REGISTERED_FIRST", "sources": [{ "_type": "ACCOUNT", "accountId": "chequing" }, { "_type": "ACCOUNT", "accountId": "rrsp" }, { "_type": "ACCOUNT", "accountId": "tfsa" }] }]
                    }
                  ],
                  "goal": "MOST_TO_ESTATE",
                  "minimumReserve": 95000
                }
                """.formatted(sourceOrderPlanJson()));

        assertSearchInvariants(response, true);
        assertThat(response.plan().feasible()).isFalse();
        assertThat(response.plan().belowMinimumReserve()).isTrue();
        assertThat(response.best().feasible()).isTrue();
        assertThat(response.best().belowMinimumReserve()).isFalse();
    }

    @Test
    void policyAmountAndPolicyOwnerChooseLargestCoverageAndCorporateOwnership() {
        var amount = optimize("""
                {
                  "plan": %s,
                  "variables": [
                    {
                      "_type": "POLICY_AMOUNT", "policyId": "term",
                      "coverages": [
                        { "deathBenefit": 250000, "premium": 600, "scaled": true },
                        { "deathBenefit": 750000, "premium": 1800, "scaled": true },
                        { "deathBenefit": 1000000, "premium": 2400, "scaled": true }
                      ]
                    }
                  ],
                  "goal": "MOST_TO_HEIRS"
                }
                """.formatted(lifeInsurancePlanJson()));

        assertSearchInvariants(amount, true);
        assertThat(amount.runs()).isEqualTo(4);
        assertThat(amount.best().amount()).isGreaterThan(amount.plan().amount());
        assertThat(Money.of(json.valueToTree(amount.best().choices())
                        .get(0)
                        .get("coverages")
                        .get(0)
                        .get("deathBenefit")
                        .asString()))
                .isEqualTo(Money.of(1_000_000));

        // HoldCo ownership beats personal ownership (CDA credit + no probate on the $500k benefit).
        var owner = optimize("""
                {
                  "plan": %s,
                  "variables": [{ "_type": "POLICY_OWNER", "policyId": "term", "owners": ["p1"] }],
                  "goal": "MOST_TO_HEIRS"
                }
                """.formatted(lifeInsurancePlanJson()));

        assertSearchInvariants(owner, true);
        assertThat(owner.runs()).isEqualTo(2);
        assertThat(owner.best().amount()).isEqualTo(owner.plan().amount());
        assertThat(owner.runnersUp()).hasSize(1);
        assertThat(owner.runnersUp().getFirst().amount())
                .isLessThan(owner.best().amount());
    }

    @Test
    void rrifConversionAt65ClaimsPensionCreditAndLowersLifetimeTax() {
        var response = optimize("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1961-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 68 }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": {
                      "ageBasisPersonId": "p1",
                      "expenses": [
                        { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 40000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                      ]
                    },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                      { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 100000 } },
                      { "id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 200000 } }
                    ]
                  },
                  "variables": [
                    { "_type": "RRIF_CONVERSION", "accountId": "rrsp", "converts": [{ "_type": "AGE", "personId": "p1", "age": 65 }] }
                  ],
                  "goal": "LEAST_TAX"
                }
                """);

        assertSearchInvariants(response, true);
        assertThat(response.best().amount()).isLessThan(response.plan().amount());
        assertThat(json.valueToTree(response.best().choices())
                        .get(0)
                        .get("converts")
                        .get(0)
                        .get("age")
                        .asInt())
                .isEqualTo(65);
    }

    @Test
    void rrspDeductionFloorDefersDeductionToHigherIncomeYear() {
        var response = optimize("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1971-01-01", "retirementDate": "2028-01-01", "lifeExpectancy": 57, "opening": { "rrspRoom": 30000 } }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "incomes": [
                      { "id": "salary", "name": "Salary", "personId": "p1", "_type": "SALARY", "amount": { "_type": "FIXED", "value": 50000 }, "frequency": "SINGLE", "daysInPayPeriod": 365, "starts": { "_type": "DATE", "date": "2026-03-01" } },
                      { "id": "bonus", "name": "Bonus", "personId": "p1", "_type": "SALARY", "amount": { "_type": "FIXED", "value": 150000 }, "frequency": "SINGLE", "daysInPayPeriod": 365, "starts": { "_type": "DATE", "date": "2027-03-01" } }
                    ],
                    "budget": {
                      "ageBasisPersonId": "p1",
                      "transfers": [
                        { "id": "contribution", "name": "RRSP contribution", "amount": { "_type": "FIXED", "value": 20000 }, "frequency": "SINGLE", "starts": { "_type": "DATE", "date": "2026-02-01" }, "fromAccountId": "chequing", "toAccountId": "rrsp" }
                      ]
                    },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000, "annualReturnRate": 0 },
                      { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 0 } }
                    ]
                  },
                  "variables": [{ "_type": "RRSP_DEDUCTION_FLOOR", "personId": "p1", "floors": [58523] }],
                  "goal": "LEAST_TAX"
                }
                """);

        assertSearchInvariants(response, true);
        assertThat(response.best().amount()).isLessThan(response.plan().amount());
        assertThat(Money.of(json.valueToTree(response.best().choices())
                        .get(0)
                        .get("floors")
                        .get(0)
                        .asString()))
                .isEqualTo(Money.of(58_523));
    }

    @Test
    void sourceOrderAndBalancedStrategyMatchOnLifetimeTaxSaving() {
        var byOrder = optimize("""
                {
                  "plan": %s,
                  "variables": [
                    {
                      "_type": "SOURCE_ORDER",
                      "orders": [{ "rule": "REGISTERED_FIRST", "sources": [{ "_type": "ACCOUNT", "accountId": "chequing" }, { "_type": "ACCOUNT", "accountId": "rrsp" }, { "_type": "ACCOUNT", "accountId": "tfsa" }] }]
                    }
                  ],
                  "goal": "LEAST_TAX"
                }
                """.formatted(sourceOrderPlanJson()));

        var byStrategy = optimize("""
                {
                  "plan": %s,
                  "variables": [
                    {
                      "_type": "STRATEGY",
                      "presets": [{ "strategy": "BALANCED", "sources": [{ "_type": "ACCOUNT", "accountId": "chequing" }, { "_type": "ACCOUNT", "accountId": "rrsp" }, { "_type": "ACCOUNT", "accountId": "tfsa" }], "split": "EQUALIZE" }]
                    }
                  ],
                  "goal": "LEAST_TAX"
                }
                """.formatted(sourceOrderPlanJson()));

        assertSearchInvariants(byOrder, true);
        assertSearchInvariants(byStrategy, true);
        assertThat(byOrder.best().amount()).isLessThan(byOrder.plan().amount());
        assertThat(byStrategy.best().amount()).isEqualTo(byOrder.best().amount());
        assertThat(byStrategy.sensitivity()).hasSize(1);
        assertThat(byStrategy.sensitivity().getFirst().result().amount())
                .isEqualTo(byStrategy.plan().amount());
    }

    @Test
    void earliestRetirementAndMinimumEstateConstrainRetirementChoice() {
        // Without minimumEstate, retiring in 2027 is feasible even under LONGEVITY; with minimumEstate=$250k, 2028
        // leaves less than $250k (belowMinimumEstate) so 2029 wins.
        var earliest = optimize("""
                {
                  "plan": %s,
                  "variables": [{ "_type": "RETIREMENT_DATE", "personId": "p1", "dates": ["2027-06-30", "2028-06-30", "2029-06-30"] }],
                  "goal": "EARLIEST_RETIREMENT",
                  "stressCases": [{ "_type": "PRESET", "preset": "LONGEVITY" }]
                }
                """.formatted(retirementPlanJson()));

        assertSearchInvariants(earliest, false);
        assertThat(earliest.best().feasible()).isTrue();
        assertThat(earliest.retiredDiffers()).isTrue();
        assertThat(earliest.best().outcome().retired())
                .isBefore(earliest.plan().outcome().retired());

        var withFloor = optimize("""
                {
                  "plan": %s,
                  "variables": [{ "_type": "RETIREMENT_DATE", "personId": "p1", "dates": ["2028-06-30", "2029-06-30"] }],
                  "goal": "EARLIEST_RETIREMENT",
                  "minimumEstate": 250000
                }
                """.formatted(retirementPlanJson()));

        assertSearchInvariants(withFloor, false);
        assertThat(withFloor.best().feasible()).isTrue();
        assertThat(withFloor.best().amount()).isGreaterThanOrEqualTo(Money.of(250_000));
        assertThat(withFloor.best().outcome().retired()).isEqualTo(LocalDate.parse("2029-06-30"));
        assertThat(withFloor.runnersUp()).anySatisfy(r -> {
            assertThat(r.belowMinimumEstate()).isTrue();
            assertThat(r.feasible()).isFalse();
        });
    }

    @Test
    void refusesInvalidEstateFreezeVariables() {
        assertRefused(
                """
                {
                  "plan": %s,
                  "variables": [
                    {
                      "_type": "ESTATE_FREEZE",
                      "corporationId": "holdco",
                      "years": [2026, 2027, 2028],
                      "shareholders": [{ "holderId": "kid", "shares": 100, "adjustedCostBase": 100 }]
                    }
                  ]
                }
                """.formatted(freezePlanJson()),
                ValidationError.of(
                        "variables[0].years[0]",
                        "must be after the plan's first year (a freeze is valued on a wind-up the year before)"));

        assertRefused(
                """
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 61 },
                      { "_type": "DEPENDANT", "id": "kid", "name": "Kid", "birthDate": "2015-01-01" }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": { "ageBasisPersonId": "p1" },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 }
                    ],
                    "corporations": [
                      {
                        "id": "holdco", "name": "HoldCo",
                        "shareClasses": [{ "id": "common", "_type": "COMMON", "paidUpCapital": 100 }],
                        "shareholders": [{ "holderId": "p1", "holdings": [{ "shareClassId": "common", "shares": 100, "adjustedCostBase": 100 }] }],
                        "accounts": [{ "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }]
                      },
                      {
                        "id": "opco", "name": "OpCo",
                        "shareClasses": [{ "id": "opco-common", "_type": "COMMON", "paidUpCapital": 100 }],
                        "shareholders": [{ "holderId": "holdco", "holdings": [{ "shareClassId": "opco-common", "shares": 100 }] }],
                        "accounts": [{ "id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 100000, "annualReturnRate": 0 }]
                      }
                    ]
                  },
                  "variables": [
                    {
                      "_type": "ESTATE_FREEZE",
                      "corporationId": "opco",
                      "years": [2027],
                      "shareholders": [{ "holderId": "kid", "shares": 100, "adjustedCostBase": 100 }]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "variables[0].corporationId", "must name a corporation a taxpayer holds growth shares of"));

        assertRefused(
                """
                {
                  "plan": %s,
                  "variables": [
                    {
                      "_type": "ESTATE_FREEZE",
                      "corporationId": "holdco",
                      "years": [2028, 2029, 2030],
                      "shareholders": [{ "holderId": "nobody", "shares": 100 }]
                    },
                    {
                      "_type": "FREEZE_PAYOUT",
                      "corporationId": "holdco",
                      "payouts": [{ "_type": "CLASSIC" }]
                    }
                  ],
                  "goal": "MOST_TO_HEIRS"
                }
                """.formatted(freezePlanJson()),
                ValidationError.of("variables[0].shareholders", "must name people in the plan"));
    }

    @Test
    void refusesInvalidReferencesPoliciesStartsAndStrategyTargets() {
        assertRefused(
                """
                {
                  "plan": %s,
                  "variables": [{ "_type": "LIFE_INSURANCE", "policyId": "nope", "held": [false] }],
                  "goal": "MOST_TO_HEIRS"
                }
                """.formatted(lifeInsurancePlanJson()),
                ValidationError.of("variables[0].policyId", "must name a life insurance policy in the plan"));

        assertRefused(
                """
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1955-07-01", "retirementDate": "2020-06-30", "lifeExpectancy": 73 },
                      { "_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1956-07-01", "retirementDate": "2020-06-30", "lifeExpectancy": 73 }
                    ],
                    "supporterIds": ["p1", "p2"],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": { "ageBasisPersonId": "p1" },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000, "annualReturnRate": 0 },
                      { "id": "rrif", "name": "RRIF", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 300000 } }
                    ],
                    "drawdown": {
                      "conversions": [{ "_type": "RRIF", "accountId": "rrif", "converts": { "_type": "AGE", "personId": "p1", "age": 65 } }]
                    }
                  },
                  "variables": [
                    { "_type": "CPP_START_AGE", "personId": "p1", "ages": [70] },
                    { "_type": "PENSION_SPLIT_SHARE", "fromId": "p9", "shares": [1.5] },
                    { "_type": "ESTATE_FREEZE", "corporationId": "opco", "years": [2030], "shareholders": [{ "holderId": "p1", "shares": 1 }] },
                    { "_type": "INCOME_FLOOR", "targetId": "nope", "floors": [50000] },
                    { "_type": "RRIF_CONVERSION", "accountId": "nope", "converts": [{ "_type": "AGE", "personId": "p1", "age": 65 }] },
                    { "_type": "SOURCE_ORDER", "orders": [{ "rule": "TAX_FREE_LAST", "sources": [{ "_type": "ACCOUNT", "accountId": "chequing" }, { "_type": "ACCOUNT", "accountId": "nope" }] }] }
                  ],
                  "goal": "LEAST_TAX"
                }
                """,
                ValidationError.of("variables[0].personId", "must name a taxpayer with a CPP pension in the plan"),
                ValidationError.of("variables[1].fromId", "must name a taxpayer in the plan"),
                ValidationError.of("variables[1].shares[0]", "must be less than or equal to 1"),
                ValidationError.of("variables[2].corporationId", "must name a corporation in the plan"),
                ValidationError.of("variables[3].targetId", "must name an income target with a floor in the plan"),
                ValidationError.of("variables[4].accountId", "must name an RRSP in the plan"),
                ValidationError.of("variables[5].orders", "must list the plan's sources"));

        assertRefused(
                """
                {
                  "plan": %s,
                  "variables": [
                    {
                      "_type": "STRATEGY",
                      "presets": [
                        {
                          "strategy": "RRSP_MELTDOWN",
                          "sources": [
                            { "_type": "ACCOUNT", "accountId": "chequing" },
                            { "_type": "ACCOUNT", "accountId": "rrsp" },
                            { "_type": "ACCOUNT", "accountId": "tfsa" }
                          ],
                          "split": "IN_ORDER",
                          "incomeTargets": [
                            {
                              "floor": { "_type": "FEDERAL_BRACKET", "bracket": 1 },
                              "id": "rrsp-meltdown-p1",
                              "personId": "p9",
                              "starts": { "_type": "RETIREMENT", "personId": "p1" }
                            }
                          ]
                        }
                      ]
                    }
                  ],
                  "goal": "LEAST_TAX"
                }
                """.formatted(sourceOrderPlanJson()),
                ValidationError.of("variables[0].presets[0].incomeTargets[0].personId", "must be a person id"));

        assertRefused("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1961-07-01", "retirementDate": "2025-12-31", "lifeExpectancy": 85, "cpp": { "_type": "ESTIMATE", "annualAt65": 12000 } }
                    ],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": { "ageBasisPersonId": "p1" },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                      { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 100000 } }
                    ]
                  },
                  "variables": [{ "_type": "CPP_START_AGE", "personId": "p1", "ages": [65, 70] }],
                  "stressCases": [{ "_type": "EARLY_DEATH", "yearsAfterRetirement": 5, "personId": "nobody" }]
                }
                """, ValidationError.of("stressCases[0].personId", "must name a taxpayer in the plan"));
    }

    @Test
    void refusesInvalidPensionAgesRetirementDatesAndStarts() {
        assertRefused(
                """
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1955-07-01", "retirementDate": "2020-06-30", "lifeExpectancy": 80, "oas": {} },
                      {
                        "_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1959-07-01", "retirementDate": "2020-06-30", "lifeExpectancy": 80,
                        "oas": { "starts": { "_type": "AGE", "personId": "p2", "age": 70 } },
                        "cpp": { "_type": "ESTIMATE", "annualAt65": 12000, "starts": { "_type": "AGE", "personId": "p2", "age": 70 } }
                      }
                    ],
                    "supporterIds": ["p1", "p2"],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": { "ageBasisPersonId": "p1", "expenses": [] },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000, "annualReturnRate": 0 }
                    ]
                  },
                  "variables": [
                    { "_type": "OAS_START_AGE", "personId": "p1", "ages": [66] },
                    { "_type": "OAS_START_AGE", "personId": "p2", "ages": [66, 67, 70] },
                    { "_type": "CPP_START_AGE", "personId": "p2", "ages": [60, 70] }
                  ]
                }
                """,
                ValidationError.of(
                        "variables[0].personId", "must name a taxpayer whose OAS isn't in pay at the plan's start"),
                ValidationError.of("variables[1].ages[0]", "must not start the pension before the plan's start"),
                ValidationError.of("variables[2].ages[0]", "must not start the pension before the plan's start"));

        assertRefused(
                """
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-07-01", "retirementDate": "2030-06-30", "lifeExpectancy": 85, "cpp": { "_type": "ESTIMATE", "annualAt65": 12000 } },
                      { "_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1955-01-01", "retirementDate": "2020-06-30", "lifeExpectancy": 80 }
                    ],
                    "supporterIds": ["p1", "p2"],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": { "ageBasisPersonId": "p1" },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                      { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 100000 } }
                    ]
                  },
                  "variables": [
                    { "_type": "RETIREMENT_DATE", "personId": "p2", "dates": ["2027-06-30"] },
                    { "_type": "RETIREMENT_DATE", "personId": "p1", "dates": ["2025-06-30", "2028-06-30", "2052-06-30"] }
                  ]
                }
                """,
                ValidationError.of("variables[0].personId", "must name a taxpayer not yet retired at the plan's start"),
                ValidationError.of("variables[1].dates[0]", "must not be before the plan's start"),
                ValidationError.of("variables[1].dates[2]", "must not be after the year they die"));

        assertRefused(
                """
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1961-07-01", "retirementDate": "2020-06-30", "lifeExpectancy": 73, "oas": {}, "cpp": { "_type": "ESTIMATE", "annualAt65": 16000 } },
                      { "_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1963-07-01", "retirementDate": "2020-06-30", "lifeExpectancy": 74, "oas": {} }
                    ],
                    "supporterIds": ["p1", "p2"],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": { "ageBasisPersonId": "p1" },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000, "annualReturnRate": 0 },
                      { "id": "rrif", "name": "RRIF", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 300000 } }
                    ],
                    "drawdown": {
                      "conversions": [{ "_type": "RRIF", "accountId": "rrif", "converts": { "_type": "AGE", "personId": "p1", "age": 65 } }]
                    }
                  },
                  "variables": [
                    { "_type": "CPP_START_AGE", "personId": "p1", "ages": [59, 60, 70, 71] },
                    { "_type": "OAS_START_AGE", "personId": "p2", "ages": [64, 65, 70, 71] }
                  ],
                  "goal": "MOST_TO_ESTATE"
                }
                """,
                ValidationError.of("variables[0].ages[0]", "must be from 60 to 70"),
                ValidationError.of("variables[0].ages[3]", "must be from 60 to 70"),
                ValidationError.of("variables[1].ages[0]", "must be from 65 to 70"),
                ValidationError.of("variables[1].ages[3]", "must be from 65 to 70"));

        assertRefused("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1961-07-01", "retirementDate": "2020-06-30", "lifeExpectancy": 73, "oas": {} },
                      { "_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1963-07-01", "retirementDate": "2020-06-30", "lifeExpectancy": 74, "oas": {} }
                    ],
                    "supporterIds": ["p1", "p2"],
                    "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                    "budget": { "ageBasisPersonId": "p1" },
                    "accounts": [
                      { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000, "annualReturnRate": 0 },
                      { "id": "rrif", "name": "RRIF", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 300000 } }
                    ],
                    "drawdown": {
                      "conversions": [{ "_type": "RRIF", "accountId": "rrif", "converts": { "_type": "AGE", "personId": "p1", "age": 65 } }]
                    }
                  },
                  "variables": [
                    { "_type": "PENSION_SPLIT_SHARE", "fromId": "p1", "shares": [0.25, 0.5, 0.75, 1] },
                    { "_type": "OAS_START_AGE", "personId": "p2", "ages": [65, 66, 67, 68, 69, 70] },
                    { "_type": "OAS_START_AGE", "personId": "p1", "ages": [65, 66, 67, 68, 69, 70] },
                    { "_type": "PENSION_SPLIT_SHARE", "fromId": "p2", "shares": [0.5, 1] }
                  ],
                  "goal": "MOST_TO_ESTATE",
                  "starts": 11
                }
                """, ValidationError.of("starts", "must be less than or equal to 10"));
    }

    private void assertRefused(String requestJson, ValidationError... expected) {
        assertThatThrownBy(() -> optimize(requestJson))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }

    private OptimizationResponse optimize(String requestJson) {
        return optimizer.optimize(json.readValue(requestJson, OptimizationRequest.class));
    }

    private void assertSearchInvariants(OptimizationResponse response, boolean scoreOrder) {
        assertThat(response.runs()).isGreaterThanOrEqualTo(1);
        assertThat(response.stopped()).isFalse();
        assertThat(response.plan().change()).isEqualTo(Money.ZERO);
        assertThat(response.best().change())
                .isEqualTo(response.best().amount().minus(response.plan().amount()));

        assertThat(feasibilityRank(response.best())).isGreaterThanOrEqualTo(feasibilityRank(response.plan()));
        if (scoreOrder && feasibilityRank(response.best()) == feasibilityRank(response.plan())) {
            assertThat(response.best().score())
                    .isGreaterThanOrEqualTo(response.plan().score());
        }

        Result previous = response.best();
        for (var runnerUp : response.runnersUp()) {
            assertThat(feasibilityRank(previous)).isGreaterThanOrEqualTo(feasibilityRank(runnerUp));
            if (scoreOrder && feasibilityRank(previous) == feasibilityRank(runnerUp)) {
                assertThat(previous.score()).isGreaterThanOrEqualTo(runnerUp.score());
            }
            previous = runnerUp;
        }

        for (var s : response.sensitivity()) {
            assertThat(s.change())
                    .isEqualTo(s.result().amount().minus(response.best().amount()));
            assertThat(feasibilityRank(response.best())).isGreaterThanOrEqualTo(feasibilityRank(s.result()));
            if (scoreOrder && feasibilityRank(response.best()) == feasibilityRank(s.result())) {
                assertThat(response.best().score())
                        .isGreaterThanOrEqualTo(s.result().score());
            }
        }
    }

    private static int feasibilityRank(Result result) {
        if (result.feasible()) {
            return 2;
        }
        return result.stressSkipped() ? 1 : 0;
    }

    private static String sourceOrderPlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1961-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 67 }
                  ],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 30000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                    ]
                  },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                    { "id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 100000 } },
                    { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 100000 } }
                  ],
                  "drawdown": {
                    "sources": [
                      { "_type": "ACCOUNT", "accountId": "chequing" },
                      { "_type": "ACCOUNT", "accountId": "tfsa" },
                      { "_type": "ACCOUNT", "accountId": "rrsp" }
                    ]
                  }
                }
                """;
    }

    private static String lifeInsurancePlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 61 }
                  ],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": { "ageBasisPersonId": "p1" },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000, "annualReturnRate": 0 }
                  ],
                  "corporations": [
                    {
                      "id": "holdco", "name": "HoldCo",
                      "shareholders": [{ "holderId": "p1", "activeInBusiness": true }],
                      "accounts": [
                        { "id": "holdco-investments", "name": "Investments", "_type": "NON_REGISTERED", "holdings": { "_type": "LISTED", "investments": [{ "id": "portfolio", "name": "Portfolio", "balance": 100000 }] } },
                        { "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0, "annualReturnRate": 0 }
                      ]
                    }
                  ],
                  "lifeInsurance": [
                    { "id": "term", "name": "Term life", "_type": "TERM", "insuredId": "p1", "ownerId": "holdco", "deathBenefit": 500000, "premium": 1200, "startDate": "2020-03-01", "termYears": 20, "adjustedCostBase": 10000 }
                  ]
                }
                """;
    }

    private static String freezePlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-01-01", "retirementDate": "2026-01-01", "lifeExpectancy": 64 },
                    { "_type": "DEPENDANT", "id": "kid", "name": "Kid", "birthDate": "2009-03-01" }
                  ],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "budget": { "ageBasisPersonId": "p1" },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 }
                  ],
                  "corporations": [
                    {
                      "id": "holdco", "name": "HoldCo",
                      "shareClasses": [{ "id": "common", "_type": "COMMON", "paidUpCapital": 100 }],
                      "shareholders": [{ "holderId": "p1", "holdings": [{ "shareClassId": "common", "shares": 100, "adjustedCostBase": 100 }] }],
                      "accounts": [{ "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 100000, "annualReturnRate": 0 }]
                    }
                  ]
                }
                """;
    }

    private static String retirementPlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1966-07-01", "retirementDate": "2030-06-30", "lifeExpectancy": 85, "cpp": { "_type": "ESTIMATE", "annualAt65": 12000 }, "oas": {} }
                  ],
                  "assumptions": { "inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0 },
                  "incomes": [
                    { "id": "job", "name": "Job", "personId": "p1", "_type": "SALARY", "amount": { "_type": "FIXED", "value": 80000 }, "frequency": "YEARLY", "ends": { "_type": "RETIREMENT", "personId": "p1" } }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 35000 }, "frequency": "YEARLY", "starts": { "_type": "DATE", "date": "2026-01-01" } }
                    ]
                  },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0, "annualReturnRate": 0 },
                    { "id": "rrsp", "name": "RRSP", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 600000 } }
                  ]
                }
                """;
    }
}
