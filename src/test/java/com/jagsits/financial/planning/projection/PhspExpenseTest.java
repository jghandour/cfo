package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import org.junit.jupiter.api.Test;

class PhspExpenseTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    @Test
    void phspMedicalExpenseIsDeductibleToCorporationAndTaxFreeToEmployee() {
        var request = Json.mapper().readValue("""
                        {
                          "startDate": "2026-01-01",
                          "people": [
                            {
                              "_type": "TAXPAYER",
                              "id": "p1",
                              "name": "Alex",
                              "birthDate": "1976-01-01",
                              "retirementDate": "2027-01-01",
                              "lifeExpectancy": 51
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
                                "id": "dental",
                                "name": "Dental",
                                "amount": {
                                  "_type": "FIXED",
                                  "value": 4000
                                },
                                "frequency": "YEARLY",
                                "credit": "MEDICAL_EXPENSE",
                                "forPersonId": "p1",
                                "paidBy": {
                                  "corporationId": "opco",
                                  "share": 0.75,
                                  "category": "PRIVATE_HEALTH_SERVICES_PLAN"
                                }
                              }
                            ]
                          },
                          "accounts": [
                            {
                              "id": "chequing",
                              "name": "Chequing",
                              "_type": "CHEQUING",
                              "ownerId": "p1",
                              "balance": 50000,
                              "annualReturnRate": 0
                            }
                          ],
                          "corporations": [
                            {
                              "id": "opco",
                              "name": "OpCo",
                              "shareholders": [
                                {
                                  "holderId": "p1",
                                  "activeInBusiness": true
                                }
                              ],
                              "businessIncome": {
                                "amount": {
                                  "_type": "FIXED",
                                  "value": 100000
                                }
                              },
                              "accounts": [
                                {
                                  "id": "opco-chequing",
                                  "name": "Chequing",
                                  "_type": "CHEQUING",
                                  "balance": 20000
                                }
                              ]
                            }
                          ]
                        }
                        """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var opco = year2026.corporations().get(CorporationId.of("opco")).nominal();

        // 75% ($3,000) paid by OpCo through PHSP: deductible in full from active business income.
        assertThat(opco.householdExpenses().deductible()).isEqualTo(Money.of(3000));
        assertThat(opco.activeBusinessIncome()).isEqualTo(Money.of(97000));
        // Tax-free to the employee (ITA s. 6(1)(a)(i)): no taxable benefits.
        assertThat(year2026.household().taxableBenefits()).isNull();
    }

    @Test
    void refusesTaxableBenefitOnPhspExpense() {
        var request = Json.mapper().readValue("""
                        {
                          "startDate": "2026-01-01",
                          "people": [
                            {
                              "_type": "TAXPAYER",
                              "id": "p1",
                              "name": "Alex",
                              "birthDate": "1976-01-01",
                              "retirementDate": "2027-01-01",
                              "lifeExpectancy": 51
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
                                "id": "dental",
                                "name": "Dental",
                                "amount": {
                                  "_type": "FIXED",
                                  "value": 4000
                                },
                                "frequency": "YEARLY",
                                "paidBy": {
                                  "corporationId": "opco",
                                  "category": "PRIVATE_HEALTH_SERVICES_PLAN",
                                  "taxableBenefitToId": "p1"
                                }
                              }
                            ]
                          },
                          "accounts": [
                            {
                              "id": "chequing",
                              "name": "Chequing",
                              "_type": "CHEQUING",
                              "ownerId": "p1",
                              "balance": 50000,
                              "annualReturnRate": 0
                            }
                          ],
                          "corporations": [
                            {
                              "id": "opco",
                              "name": "OpCo",
                              "shareholders": [
                                {
                                  "holderId": "p1",
                                  "activeInBusiness": true
                                }
                              ],
                              "accounts": [
                                {
                                  "id": "opco-chequing",
                                  "name": "Chequing",
                                  "_type": "CHEQUING",
                                  "balance": 20000
                                }
                              ]
                            }
                          ]
                        }
                        """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(request, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("private health services plan");
    }
}
