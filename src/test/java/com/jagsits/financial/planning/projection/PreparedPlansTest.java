package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Markets;
import com.jagsits.financial.planning.stress.MarketCase;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * A projection on its own keeps nothing: once its caller lets go of the plan, nothing the engine holds keeps it alive.
 * Only a search keeps what its runs share, for as long as it runs (PreparedPlans).
 */
class PreparedPlansTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final String PLAN_JSON = """
            {
              "name": "Alex & Sam",
              "startDate": "2026-01-01",
              "people": [
                {
                  "_type": "TAXPAYER",
                  "id": "p1",
                  "name": "Alex",
                  "birthDate": "1962-01-01",
                  "retirementDate": "2027-01-01",
                  "lifeExpectancy": 68,
                  "cpp": {
                    "_type": "ESTIMATE",
                    "annualAt65": 15000,
                    "starts": {"_type": "AGE", "personId": "p1", "age": 65}
                  }
                },
                {
                  "_type": "TAXPAYER",
                  "id": "p2",
                  "name": "Sam",
                  "birthDate": "1964-01-01",
                  "retirementDate": "2029-01-01",
                  "lifeExpectancy": 68
                }
              ],
              "supporterIds": ["p1", "p2"],
              "assumptions": {
                "inflationRate": 0.02,
                "wageGrowthRate": 0.02,
                "shelterRate": 0.02,
                "annualReturnRate": 0.05
              },
              "budget": {
                "ageBasisPersonId": "p1",
                "survivorFactor": 0.7,
                "expenses": [
                  {
                    "id": "living",
                    "name": "Living",
                    "amount": {"_type": "FIXED", "value": 10000, "growth": {"_type": "INFLATION"}},
                    "starts": {"_type": "DATE", "date": "2027-01-01"}
                  }
                ]
              },
              "accounts": [
                {
                  "id": "tfsa-p1",
                  "name": "TFSA",
                  "_type": "TFSA",
                  "ownerId": "p1",
                  "holdings": {"_type": "SUMMARY", "balance": 30000}
                },
                {
                  "id": "chequing",
                  "name": "Chequing",
                  "_type": "CHEQUING",
                  "ownerId": "p1",
                  "balance": 0,
                  "annualReturnRate": 0
                }
              ]
            }
            """;

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final JsonMapper json = Json.mapper();

    @Test
    @SuppressWarnings(
            "BusyWait") // Collection has no callback to wait on: the reference is polled after each request for it.
    void aOneOffProjectionLeavesNothingBehind() throws InterruptedException {
        var plan = projected();
        for (int i = 0; i < 50 && plan.get() != null; i++) {
            System.gc();
            Thread.sleep(20);
        }
        assertThat(plan.get()).isNull();
    }

    /**
     * The stale-key guard: a search's plans are kept by the plan instance, the life expectancies, the market and the
     * calendar's answers, so each run changing one of them, made after the others filled the cache, projects as it
     * does with nothing kept, and differently from the plan's own run.
     */
    @Test
    void eachRunProjectsAsItDoesWithNothingKept() {
        var plan = basePlan();
        var otherPlan = plan.withAssumptions(plan.getAssumptions().withInflationRate(Rate.of("0.035")));
        var runs = List.of(
                Run.of(plan, RunInputs.PLAN),
                Run.of(otherPlan, RunInputs.PLAN),
                Run.of(
                        plan,
                        RunInputs.builder().lifeExpectancies(Map.of(ALEX, 65)).build()),
                Run.of(
                        plan,
                        RunInputs.builder()
                                .market(Markets.path(Map.of(Year.of(2027), Rate.of("0.08")), Map.of()))
                                .build()),
                Run.of(
                        plan,
                        RunInputs.builder()
                                .market(com.jagsits.financial.planning.stress.MarketCase.builder()
                                        .from(com.jagsits.financial.planning.stress.MarketCase.From.START)
                                        .path(List.of(com.jagsits.financial.planning.stress.MarketCase.Stretch.builder()
                                                .excessReturnRate(Rate.of("-0.30"))
                                                .build()))
                                        .build())
                                .build()),
                Run.of(
                        plan,
                        RunInputs.of(Decisions.PLAN.toBuilder()
                                .calendar(Decisions.Calendar.builder()
                                        .retirementDates(Map.of(ALEX, LocalDate.parse("2028-01-01")))
                                        .cppStartAges(Map.of(ALEX, 66))
                                        .build())
                                .build())));
        var alone = runs.parallelStream()
                .map(run -> project(run.plan(), run.inputs()))
                .toList();
        for (int i = 1; i < runs.size(); i++) {
            assertThat(alone.get(i)).as("run %s against the plan's", i).isNotEqualTo(alone.getFirst());
        }
        var kept = PreparedPlans.shared();
        var shared = runs.parallelStream()
                .map(run ->
                        project(run.plan(), run.inputs().toBuilder().plans(kept).build()))
                .toList();
        for (int i = 0; i < runs.size(); i++) {
            assertThat(shared.get(i)).as("run %s", i).isEqualTo(alone.get(i));
        }
        var first = runs.getFirst();
        assertThat(project(first.plan(), first.inputs().toBuilder().plans(kept).build()))
                .isEqualTo(alone.getFirst());
    }

    /**
     * Retirement-diverging stress runs on a December 31 corporate plan share the pre-retirement prefix snapshot across
     * parallel runs and match unshared projections identically.
     */
    @Test
    void sharedPrefixSnapshotMatchesUnsharedCorporateRuns() {
        var plan = json.readValue("""
                {
                  "name": "Alex Corp",
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1964-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 70
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0.02,
                    "wageGrowthRate": 0.02,
                    "shelterRate": 0.02,
                    "annualReturnRate": 0.05
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": {"_type": "FIXED", "value": 40000, "growth": {"_type": "INFLATION"}},
                        "starts": {"_type": "DATE", "date": "2028-01-01"}
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 20000,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "corp1",
                      "name": "OpCo",
                      "province": "ON",
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [
                        {
                          "id": "corp-inv",
                          "name": "Corp Inv",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "SUMMARY",
                            "balance": 400000,
                            "adjustedCostBase": 300000
                          }
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);
        var crashes = List.of(
                MarketCase.builder()
                        .from(MarketCase.From.RETIREMENT)
                        .path(List.of(MarketCase.Stretch.builder()
                                .excessReturnRate(Rate.of("-0.35"))
                                .build()))
                        .build(),
                MarketCase.builder()
                        .from(MarketCase.From.RETIREMENT)
                        .path(List.of(MarketCase.Stretch.builder()
                                .excessReturnRate(Rate.of("-0.20"))
                                .years(3)
                                .build()))
                        .build(),
                MarketCase.builder()
                        .from(MarketCase.From.RETIREMENT)
                        .path(List.of(MarketCase.Stretch.builder()
                                .excessReturnRate(Rate.of("0.04"))
                                .inflationRate(Rate.of("0.05"))
                                .years(4)
                                .build()))
                        .build());
        var alone = crashes.parallelStream()
                .map(m -> project(plan, RunInputs.builder().market(m).build()))
                .toList();
        var kept = PreparedPlans.shared();
        var shared = crashes.parallelStream()
                .map(m ->
                        project(plan, RunInputs.builder().market(m).plans(kept).build()))
                .toList();
        for (int i = 0; i < crashes.size(); i++) {
            assertThat(shared.get(i)).as("retirement-diverging run %s", i).isEqualTo(alone.get(i));
        }
    }

    /**
     * Parallel {@code HIGHEST_SPENDING} guesses (varying {@link Decisions#addedExpenses()} starting after the plan's
     * start year) share the settled pre-divergence prefix snapshot and match unshared runs byte for byte, including
     * when an expense starts on the plan's start date ({@code starts == null}).
     */
    @Test
    void addedExpensesStartingAfterPlanStartSharePrefixAndMatchUnshared() {
        var plan = json.readValue(PLAN_JSON.replace("""
                              "accounts": [""", """
                              "corporations": [
                                {
                                  "id": "holdco",
                                  "name": "HoldCo",
                                  "province": "ON",
                                  "shareholders": [{"holderId": "p1"}],
                                  "accounts": [
                                    {
                                      "id": "holdco-cash",
                                      "name": "HoldCo Cash",
                                      "_type": "CHEQUING",
                                      "balance": 50000,
                                      "annualReturnRate": 0.02
                                    }
                                  ]
                                }
                              ],
                              "accounts": ["""), ProjectionRequest.class);
        var decisions = List.of(
                Decisions.PLAN.toBuilder()
                        .addedExpenses(List.of(Expense.builder()
                                .id(ExpenseId.of("extra"))
                                .name("Extra")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(5_000))
                                        .build())
                                .starts(PlanDate.of(LocalDate.parse("2028-01-01")))
                                .build()))
                        .build(),
                Decisions.PLAN.toBuilder()
                        .addedExpenses(List.of(Expense.builder()
                                .id(ExpenseId.of("extra"))
                                .name("Extra")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(15_000))
                                        .build())
                                .starts(PlanDate.of(LocalDate.parse("2028-01-01")))
                                .build()))
                        .build(),
                Decisions.PLAN.toBuilder()
                        .addedExpenses(List.of(Expense.builder()
                                .id(ExpenseId.of("extra"))
                                .name("Extra")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(3_000))
                                        .build())
                                .build()))
                        .build());
        var cases = List.of(
                RunInputs.builder().decisions(decisions.get(0)).build(),
                RunInputs.builder().decisions(decisions.get(1)).build(),
                RunInputs.builder().decisions(decisions.get(2)).build(),
                // From.START market crash + post-start added expense must not use the Markets.ASSUMED prefix.
                RunInputs.builder()
                        .decisions(decisions.get(0))
                        .market(MarketCase.builder()
                                .from(MarketCase.From.START)
                                .path(List.of(MarketCase.Stretch.builder()
                                        .excessReturnRate(Rate.of("-0.30"))
                                        .build()))
                                .build())
                        .build(),
                // marketCut (2027) < expenseCut (2028)
                RunInputs.builder()
                        .decisions(decisions.get(0))
                        .market(MarketCase.builder()
                                .from(MarketCase.From.RETIREMENT)
                                .path(List.of(MarketCase.Stretch.builder()
                                        .excessReturnRate(Rate.of("-0.25"))
                                        .build()))
                                .build())
                        .build(),
                // expenseCut (2028) < marketCut (2029)
                RunInputs.builder()
                        .decisions(decisions.get(0))
                        .market(Markets.path(Map.of(Year.of(2029), Rate.of("-0.25")), Map.of()))
                        .build());
        var alone = cases.parallelStream().map(in -> project(plan, in)).toList();
        var kept = PreparedPlans.shared();
        var shared = cases.parallelStream()
                .map(in -> project(plan, in.toBuilder().plans(kept).build()))
                .toList();
        for (int i = 0; i < cases.size(); i++) {
            assertThat(shared.get(i)).as("added-expenses run %s", i).isEqualTo(alone.get(i));
        }
    }

    /**
     * Differential prefix-snapshot equivalence on staggered non-December-31 corporate year-ends (OpCo June 30 owned by
     * HoldCo March 31): {@code OpenYear} and {@code CorporationState.Prepared} stay open across {@code cutYear},
     * inter-corporate dividends ({@code paidAcross}) and corporate {@code openings} cross {@code cutYear}, and
     * retirement-year market shocks with loss harvesting and pool draws trigger Round 2+ prefix resume and
     * {@code foundLater}. Every shared-prefix run must match its cold unshared run identically.
     */
    @Test
    void nonDec31PrefixSnapshotMatchesColdRunAcrossRoundsAndCrossYearState() {
        var plan = json.readValue("""
                {
                  "name": "Alex Staggered Corp",
                  "startDate": "2026-01-01",
                  "harvestLosses": true,
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1964-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 70
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0.02,
                    "wageGrowthRate": 0.02,
                    "shelterRate": 0.02,
                    "annualReturnRate": 0.05
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": {"_type": "FIXED", "value": 80000, "growth": {"_type": "INFLATION"}},
                        "starts": {"_type": "DATE", "date": "2028-01-01"}
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 20000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "nonreg-p1",
                      "name": "Personal Inv",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "fund",
                            "name": "Equity fund",
                            "balance": 100000,
                            "adjustedCostBase": 90000,
                            "yields": {
                              "eligibleDividendRate": 0.01,
                              "capitalGainsRate": 0.005
                            }
                          }
                        ]
                      }
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "province": "ON",
                      "taxYearEnd": "--06-30",
                      "associatedGroup": "family",
                      "shareClasses": [
                        {"id": "common", "name": "Common", "_type": "COMMON"}
                      ],
                      "shareholders": [
                        {
                          "holderId": "holdco",
                          "holdings": [{"shareClassId": "common", "shares": 100}]
                        }
                      ],
                      "businessIncome": {
                        "amount": {"_type": "FIXED", "value": 200000},
                        "ends": {"_type": "DATE", "date": "2029-12-31"}
                      },
                      "closes": {"_type": "DATE", "date": "2030-06-30"},
                      "dividends": [
                        {
                          "id": "opco-to-holdco",
                          "name": "OpCo to HoldCo",
                          "shareClassId": "common",
                          "amount": {"_type": "FIXED", "value": 80000},
                          "type": "NON_ELIGIBLE",
                          "frequency": "YEARLY",
                          "starts": {"_type": "DATE", "date": "2026-10-15"},
                          "ends": {"_type": "DATE", "date": "2029-12-31"}
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "OpCo Chequing",
                          "_type": "CHEQUING",
                          "balance": 100000,
                          "annualReturnRate": 0
                        }
                      ]
                    },
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "taxYearEnd": "--03-31",
                      "associatedGroup": "family",
                      "shareholders": [{"holderId": "p1"}],
                      "opening": {
                        "taxableIncome": 25000,
                        "notional": {
                          "grip": 40000,
                          "nonEligibleRdtoh": 20000,
                          "cda": 35000
                        }
                      },
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "HoldCo Chequing",
                          "_type": "CHEQUING",
                          "balance": 10000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "holdco-inv",
                          "name": "HoldCo Inv",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "LISTED",
                            "investments": [
                              {
                                "id": "fund",
                                "name": "Equity fund",
                                "balance": 500000,
                                "adjustedCostBase": 400000,
                                "yields": {
                                  "eligibleDividendRate": 0.01,
                                  "capitalGainsRate": 0.005
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "CAPITAL_DIVIDEND_ACCOUNT"},
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "ERDTOH"},
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NERDTOH"},
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "GENERAL_RATE_INCOME_POOL"},
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"},
                      {"_type": "ACCOUNT", "accountId": "nonreg-p1"}
                    ]
                  }
                }
                """, ProjectionRequest.class);
        var extraIn2028 = Decisions.PLAN.toBuilder()
                .addedExpenses(List.of(Expense.builder()
                        .id(ExpenseId.of("extra"))
                        .name("Extra")
                        .amount(PlanAmount.Fixed.builder()
                                .value(Money.of(20_000))
                                .build())
                        .starts(PlanDate.of(LocalDate.parse("2028-01-01")))
                        .build()))
                .build();
        var cases = List.of(
                RunInputs.builder()
                        .market(MarketCase.builder()
                                .from(MarketCase.From.RETIREMENT)
                                .path(List.of(MarketCase.Stretch.builder()
                                        .excessReturnRate(Rate.of("-0.35"))
                                        .build()))
                                .build())
                        .build(),
                RunInputs.builder()
                        .market(MarketCase.builder()
                                .from(MarketCase.From.RETIREMENT)
                                .path(List.of(MarketCase.Stretch.builder()
                                        .excessReturnRate(Rate.of("-0.20"))
                                        .years(3)
                                        .build()))
                                .build())
                        .build(),
                RunInputs.builder()
                        .market(MarketCase.builder()
                                .from(MarketCase.From.RETIREMENT)
                                .path(List.of(MarketCase.Stretch.builder()
                                        .excessReturnRate(Rate.of("0.04"))
                                        .inflationRate(Rate.of("0.05"))
                                        .years(3)
                                        .build()))
                                .build())
                        .build(),
                RunInputs.builder().decisions(extraIn2028).build(),
                RunInputs.builder()
                        .decisions(extraIn2028)
                        .market(Markets.path(Map.of(Year.of(2029), Rate.of("-0.25")), Map.of()))
                        .build());
        var alone = cases.parallelStream().map(in -> project(plan, in)).toList();
        var kept = PreparedPlans.shared();
        // Warm the prefix snapshot deterministically, then verify both parallel and sequential reuse match cold runs.
        assertThat(project(plan, cases.getFirst().toBuilder().plans(kept).build()))
                .as("first shared-prefix run matches cold run")
                .isEqualTo(alone.getFirst());
        assertThat(kept.prefixSnapshotCount())
                .as("prefix snapshot was captured for reuse")
                .isGreaterThan(0);
        var shared = cases.parallelStream()
                .map(in -> project(plan, in.toBuilder().plans(kept).build()))
                .toList();
        for (int i = 0; i < cases.size(); i++) {
            assertThat(shared.get(i))
                    .as("non-Dec-31 prefix run %s against cold run", i)
                    .isEqualTo(alone.get(i));
        }
    }

    @Test
    void calendarDecisionPrefixSnapshotsMatchColdRuns() {
        var plan = json.readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1975-06-15",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 80,
                      "cpp": {
                        "_type": "ESTIMATE",
                        "annualAt65": 15000,
                        "starts": { "_type": "AGE", "personId": "p1", "age": 65 }
                      },
                      "oas": {
                        "starts": { "_type": "AGE", "personId": "p1", "age": 65 }
                      }
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0.02,
                    "annualReturnRate": 0.05
                  },
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "salary",
                      "name": "Salary",
                      "personId": "p1",
                      "amount": { "_type": "FIXED", "value": 120000 },
                      "ends": { "_type": "RETIREMENT", "personId": "p1" }
                    }
                  ],
                  "accounts": [
                    { "_type": "CHEQUING", "id": "cash", "ownerId": "p1", "balance": 30000 },
                    {
                      "_type": "RRSP",
                      "id": "rrsp",
                      "ownerId": "p1",
                      "holdings": { "_type": "SUMMARY", "balance": 250000 }
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 50000 } }
                    ]
                  }
                }
                """, ProjectionRequest.class);
        var p1 = PersonId.of("p1");
        var cases = List.of(
                RunInputs.PLAN,
                RunInputs.builder()
                        .decisions(Decisions.PLAN.toBuilder()
                                .calendar(Decisions.Calendar.PLAN.toBuilder()
                                        .cppStartAges(Map.of(p1, 60))
                                        .build())
                                .build())
                        .build(),
                RunInputs.builder()
                        .decisions(Decisions.PLAN.toBuilder()
                                .calendar(Decisions.Calendar.PLAN.toBuilder()
                                        .cppStartAges(Map.of(p1, 70))
                                        .oasStartAges(Map.of(p1, 70))
                                        .build())
                                .build())
                        .build(),
                RunInputs.builder()
                        .decisions(Decisions.PLAN.toBuilder()
                                .calendar(Decisions.Calendar.PLAN.toBuilder()
                                        .retirementDates(Map.of(p1, LocalDate.parse("2032-01-01")))
                                        .build())
                                .build())
                        .build());
        var alone = cases.parallelStream().map(in -> project(plan, in)).toList();
        var kept = PreparedPlans.shared();
        kept.markPensionCalendarCut(Year.of(2035));
        var shared = cases.parallelStream()
                .map(in -> project(plan, in.toBuilder().plans(kept).build()))
                .toList();
        assertThat(kept.prefixSnapshotCount())
                .as("calendar prefix snapshot was captured for reuse")
                .isGreaterThan(0);
        for (int i = 0; i < cases.size(); i++) {
            assertThat(shared.get(i))
                    .as("calendar prefix run %s against cold run", i)
                    .isEqualTo(alone.get(i));
        }
    }

    @Test
    void corporateCalendarDecisionPrefixSnapshotsMatchColdRuns() {
        var plan = json.readValue(
                Path.of("src/test/resources/benchmark/large-family.json").toFile(), ProjectionRequest.class);
        var p1 = PersonId.of("p1");
        var cases = List.of(
                RunInputs.builder()
                        .decisions(Decisions.PLAN.toBuilder()
                                .calendar(Decisions.Calendar.PLAN.toBuilder()
                                        .cppStartAges(Map.of(p1, 60))
                                        .build())
                                .build())
                        .build(),
                RunInputs.builder()
                        .decisions(Decisions.PLAN.toBuilder()
                                .calendar(Decisions.Calendar.PLAN.toBuilder()
                                        .oasStartAges(Map.of(p1, 65))
                                        .build())
                                .build())
                        .build(),
                RunInputs.builder()
                        .decisions(Decisions.PLAN.toBuilder()
                                .calendar(Decisions.Calendar.PLAN.toBuilder()
                                        .retirementDates(Map.of(p1, LocalDate.parse("2038-01-01")))
                                        .build())
                                .build())
                        .build());
        var alone = cases.parallelStream().map(in -> project(plan, in)).toList();
        var kept = PreparedPlans.shared();
        kept.markPensionCalendarCut(Year.of(2046));
        var shared = cases.parallelStream()
                .map(in -> project(plan, in.toBuilder().plans(kept).build()))
                .toList();
        assertThat(kept.prefixSnapshotCount())
                .as("corporate calendar prefix snapshot was captured for reuse")
                .isGreaterThan(0);
        for (int i = 0; i < cases.size(); i++) {
            assertThat(shared.get(i))
                    .as("corporate calendar prefix run %s against cold run", i)
                    .isEqualTo(alone.get(i));
        }
    }

    /**
     * The plan projected, its calendar worked out and its outcome, each on its own; the only reference to it left is
     * the one returned.
     */
    private WeakReference<ProjectionRequest> projected() {
        var plan = basePlan();
        engine.project(plan, false);
        engine.outcome(plan, RunInputs.PLAN);
        engine.calendar(plan);
        return new WeakReference<>(plan);
    }

    private ProjectionRequest basePlan() {
        return json.readValue(PLAN_JSON, ProjectionRequest.class);
    }

    private String project(ProjectionRequest plan, RunInputs inputs) {
        return json.writeValueAsString(engine.project(plan, inputs, false));
    }

    @Builder(toBuilder = true)
    private record Run(ProjectionRequest plan, RunInputs inputs) {

        static Run of(ProjectionRequest plan, RunInputs inputs) {
            return Run.builder().plan(plan).inputs(inputs).build();
        }
    }
}
