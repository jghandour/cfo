package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.estate.SharesAtDeath;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Projection post-mortem pipeline tests ({@link ProjectionRequest#findPipeline()}, {@link
 * com.jagsits.financial.planning.projection.validation.PipelineHeldWholly}, and {@link
 * com.jagsits.financial.planning.shareholder.SharesAtLastDeath}).
 */
class PipelineProjectionTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final FromPlan fromPlan = PlanningTestUtils.fromPlan();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();

    private ProjectedPlan projected(ProjectionRequest request) {
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        return projection.projected(request, RunInputs.PLAN);
    }

    @Test
    void lastDeathUsesPipelineWithCostsOnSameReturnAndDiffersWhenDistributedOnWindingUp() {
        var nonDist = Json.mapper().readValue("""
                        {
                          "startDate": "2026-01-01",
                          "corporationsWoundUpDaysAfterLastDeath": 180,
                          "pipeline": {
                            "distributedOnWindingUp": false,
                            "outlaysAndExpenses": 2500
                          },
                          "people": [
                            {
                              "_type": "TAXPAYER",
                              "id": "p1",
                              "name": "Alex",
                              "birthDate": "1946-01-01",
                              "retirementDate": "2011-01-01",
                              "lifeExpectancy": 80,
                              "cpp": {"_type": "ESTIMATE", "annualAt65": 12000, "starts": {"_type": "AGE", "personId": "p1", "age": 65}}
                            }
                          ],
                          "assumptions": {
                            "inflationRate": 0,
                            "wageGrowthRate": 0,
                            "shelterRate": 0,
                            "annualReturnRate": 0
                          },
                          "budget": {"ageBasisPersonId": "p1"},
                          "accounts": [
                            {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000, "annualReturnRate": 0}
                          ],
                          "corporations": [
                            {
                              "id": "opco",
                              "name": "OpCo",
                              "shareClasses": [
                                {"id": "common", "_type": "COMMON", "paidUpCapital": 100}
                              ],
                              "shareholders": [
                                {"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 100}]}
                              ],
                              "accounts": [
                                {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 400000, "annualReturnRate": 0}
                              ]
                            }
                          ]
                        }
                        """, ProjectionRequest.class);
        normalizer.validate(nonDist);
        var planNonDist = projected(nonDist);
        var alexShares = requireNonNull(planNonDist.shares().shares().get(ALEX));
        assertThat(alexShares.way()).isEqualTo(SharesAtDeath.Way.PIPELINE);
        var estateRow = planNonDist.estates().stream()
                .filter(e -> e.personId().equals(ALEX))
                .findFirst()
                .orElseThrow();
        assertThat(estateRow.estateReturnWithShares()).isTrue();
        assertThat(estateRow.estateReturn()).isEqualTo(alexShares.estateReturn());
        // After-tax shares + CPP benefit deducts the $2,500 pipeline costs via estate.shares() without double-counting
        // tax.
        assertThat(estateRow.sharesAndDeathBenefitAfterTax())
                .isEqualTo(estateRow
                        .shares()
                        .minus(estateRow.sharesFinalReturnTax())
                        .plus(requireNonNull(estateRow.cppDeathBenefit()))
                        .minus(requireNonNull(estateRow.estateReturn()).totalTax()));

        // Under distributedOnWindingUp: true, the note repayment is deemed a dividend under s. 84(2), so pipeline
        // loses to loss carry-back and leaves less to heirs than distributedOnWindingUp: false.
        var dist = nonDist.withPipeline(nonDist.findPipeline().orElseThrow().withDistributedOnWindingUp(true));
        var planDist = projected(dist);
        var distShares = requireNonNull(planDist.shares().shares().get(ALEX));
        assertThat(distShares.way()).isNotEqualTo(SharesAtDeath.Way.PIPELINE);
        var distEstate = planDist.estates().stream()
                .filter(e -> e.personId().equals(ALEX))
                .findFirst()
                .orElseThrow();
        assertThat(requireNonNull(estateRow.sharesAndDeathBenefitAfterTax()))
                .isGreaterThan(requireNonNull(distEstate.sharesAndDeathBenefitAfterTax()));
    }

    @Test
    void multipleCorporationsProrateCostsAndRecordInKindSubsidiaries() {
        var req = Json.mapper().readValue("""
                        {
                          "startDate": "2026-01-01",
                          "corporationsWoundUpDaysAfterLastDeath": 180,
                          "pipeline": {
                            "distributedOnWindingUp": false,
                            "outlaysAndExpenses": 4000
                          },
                          "people": [
                            {
                              "_type": "TAXPAYER",
                              "id": "p1",
                              "name": "Alex",
                              "birthDate": "1946-01-01",
                              "retirementDate": "2011-01-01",
                              "lifeExpectancy": 80
                            }
                          ],
                          "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                          "budget": {"ageBasisPersonId": "p1"},
                          "accounts": [
                            {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000, "annualReturnRate": 0}
                          ],
                          "corporations": [
                            {
                              "id": "holdco",
                              "name": "HoldCo",
                              "shareClasses": [
                                {"id": "common", "_type": "COMMON", "paidUpCapital": 100}
                              ],
                              "shareholders": [
                                {"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 100}]}
                              ],
                              "accounts": [
                                {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 100000, "annualReturnRate": 0}
                              ]
                            },
                            {
                              "id": "opco",
                              "name": "OpCo",
                              "shareClasses": [
                                {"id": "common", "_type": "COMMON", "paidUpCapital": 100}
                              ],
                              "shareholders": [
                                {"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 100, "adjustedCostBase": 100}]}
                              ],
                              "accounts": [
                                {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 300000, "annualReturnRate": 0}
                              ]
                            }
                          ]
                        }
                        """, ProjectionRequest.class);
        var calcReq = requireNonNull(fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                        .plan(req)
                        .subject(ProjectionEngine.FromPlanRequest.Subject.OfYear.builder()
                                .year(Year.of(2026))
                                .build())
                        .build())
                .sharesAtDeath());
        assertThat(calcReq.getHoldings()).hasSize(2);
        var byCorp = calcReq.getHoldings().stream()
                .collect(java.util.stream.Collectors.toMap(
                        com.jagsits.financial.estate.SharesAtDeathCalculator.Holding::getCorporationId,
                        h -> h.findPipeline().orElseThrow()));
        assertThat(byCorp.get(HOLDCO).getPurchaserCorporationId()).isEqualTo(CorporationId.of("holdco-pipeline"));
        assertThat(byCorp.get(OPCO).getPurchaserCorporationId()).isEqualTo(CorporationId.of("opco-pipeline"));
        assertThat(byCorp.get(HOLDCO).getOutlaysAndExpenses().amount()).isEqualByComparingTo("1000.00");
        assertThat(byCorp.get(OPCO).getOutlaysAndExpenses().amount()).isEqualByComparingTo("3000.00");

        var plan = projected(req);
        assertThat(requireNonNull(plan.shares().shares().get(ALEX)).way()).isEqualTo(SharesAtDeath.Way.PIPELINE);
    }

    @Test
    void pipelineHeldWhollyValidationEnforcesSoleLastDeathOwnership() {
        // 1. Missing required distributedOnWindingUp flag.
        assertViolation("""
                {
                  "startDate": "2026-01-01",
                  "pipeline": {"outlaysAndExpenses": 1000},
                  "people": [{"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1946-01-01", "retirementDate": "2011-01-01", "lifeExpectancy": 80}],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000, "annualReturnRate": 0}],
                  "corporations": [{"id": "opco", "name": "OpCo", "shareholders": [{"holderId": "p1"}], "accounts": [{"id": "c", "name": "C", "_type": "CHEQUING", "balance": 100000, "annualReturnRate": 0}]}]
                }
                """, "pipeline.distributedOnWindingUp");

        // 2. Dependant holding shares.
        assertViolation("""
                {
                  "startDate": "2026-01-01",
                  "pipeline": {"distributedOnWindingUp": false},
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1946-01-01", "retirementDate": "2011-01-01", "lifeExpectancy": 80},
                    {"_type": "DEPENDANT", "id": "d1", "name": "Child", "birthDate": "2010-01-01"}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000, "annualReturnRate": 0}],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareClasses": [{"id": "common", "_type": "COMMON"}],
                      "shareholders": [
                        {"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 50}]},
                        {"holderId": "d1", "holdings": [{"shareClassId": "common", "shares": 50}]}
                      ],
                      "accounts": [{"id": "c", "name": "C", "_type": "CHEQUING", "balance": 100000, "annualReturnRate": 0}]
                    }
                  ]
                }
                """, "pipeline");

        // 3. Un-rolled-out trust holding shares.
        assertViolation("""
                {
                  "startDate": "2026-01-01",
                  "pipeline": {"distributedOnWindingUp": false},
                  "people": [{"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1946-01-01", "retirementDate": "2011-01-01", "lifeExpectancy": 80}],
                  "trusts": [{"id": "t1", "name": "Trust", "created": "2020-01-01", "beneficiaries": [{"beneficiaryId": "p1"}]}],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000, "annualReturnRate": 0}],
                  "corporations": [
                    {"id": "opco", "name": "OpCo", "shareholders": [{"holderId": "t1"}], "accounts": [{"id": "c", "name": "C", "_type": "CHEQUING", "balance": 100000, "annualReturnRate": 0}]}
                  ]
                }
                """, "pipeline");

        // 4. Freeze shifting new common shares to a dependant.
        assertViolation("""
                {
                  "startDate": "2026-01-01",
                  "pipeline": {"distributedOnWindingUp": false},
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1946-01-01", "retirementDate": "2011-01-01", "lifeExpectancy": 81},
                    {"_type": "DEPENDANT", "id": "d1", "name": "Child", "birthDate": "2010-01-01"}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000, "annualReturnRate": 0}],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareClasses": [{"id": "common", "_type": "COMMON"}],
                      "shareholders": [{"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                      "freeze": {
                        "freezes": {"_type": "DATE", "date": "2026-06-01"},
                        "shareholders": [{"holderId": "d1", "shares": 100}]
                      },
                      "accounts": [{"id": "c", "name": "C", "_type": "CHEQUING", "balance": 100000, "annualReturnRate": 0}]
                    }
                  ]
                }
                """, "pipeline");

        // 5. Divorced spouse dying first with shares (no spousal rollover -> earlier estate holds them).
        assertViolation("""
                {
                  "startDate": "2026-01-01",
                  "pipeline": {"distributedOnWindingUp": false},
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1946-01-01", "retirementDate": "2011-01-01", "lifeExpectancy": 80},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1946-01-01", "retirementDate": "2011-01-01", "lifeExpectancy": 81}
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["p1", "p2"], "type": "MARRIED", "startDate": "1990-01-01", "divorceDate": "2020-01-01"}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 20000, "annualReturnRate": 0}],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareClasses": [{"id": "common", "_type": "COMMON"}],
                      "shareholders": [
                        {"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 50}]},
                        {"holderId": "p2", "holdings": [{"shareClassId": "common", "shares": 50}]}
                      ],
                      "accounts": [{"id": "c", "name": "C", "_type": "CHEQUING", "balance": 100000, "annualReturnRate": 0}]
                    }
                  ]
                }
                """, "pipeline");

        // 6. Rolled-out trust distributing 100% to p1 before last death IS accepted, as is a co-held subsidiary closed
        // before last death leaving only the wholly-owned corporation.
        var validRolledOut = Json.mapper().readValue("""
                        {
                          "startDate": "2026-01-01",
                          "pipeline": {"distributedOnWindingUp": false},
                          "people": [{"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1946-01-01", "retirementDate": "2011-01-01", "lifeExpectancy": 81}],
                          "trusts": [{
                            "id": "t1",
                            "name": "Trust",
                            "created": "2020-01-01",
                            "beneficiaries": [{"beneficiaryId": "p1"}],
                            "rollout": {"date": "2026-06-01", "distributions": [{"personId": "p1", "share": 1}]}
                          }],
                          "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                          "budget": {"ageBasisPersonId": "p1"},
                          "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000, "annualReturnRate": 0}],
                          "corporations": [
                            {"id": "opco", "name": "OpCo", "shareholders": [{"holderId": "t1"}], "accounts": [{"id": "c", "name": "C", "_type": "CHEQUING", "balance": 100000, "annualReturnRate": 0}]}
                          ]
                        }
                        """, ProjectionRequest.class);
        normalizer.validate(validRolledOut);
    }

    private void assertViolation(String json, String field) {
        var req = Json.mapper().readValue(json, ProjectionRequest.class);
        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> normalizer.validate(req))
                .satisfies(e -> assertThat(e.getErrors())
                        .extracting(ValidationError::field)
                        .contains(field));
    }
}
