package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import org.junit.jupiter.api.Test;

class DistributedOnWindingUpTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    @Test
    void windsUpSubsidiaryInKindIntoParentUnderSection88_1() {
        var request = Json.mapper().readValue("""
                        {
                          "startDate": "2026-01-01",
                          "people": [
                            {
                              "_type": "TAXPAYER",
                              "id": "p1",
                              "name": "Alex",
                              "birthDate": "1976-01-01",
                              "retirementDate": "2026-01-01",
                              "lifeExpectancy": 52
                            }
                          ],
                          "assumptions": {
                            "inflationRate": 0,
                            "wageGrowthRate": 0,
                            "shelterRate": 0,
                            "annualReturnRate": 0
                          },
                          "budget": {
                            "ageBasisPersonId": "p1"
                          },
                          "accounts": [
                            {
                              "id": "chequing",
                              "name": "Chequing",
                              "_type": "CHEQUING",
                              "ownerId": "p1",
                              "balance": 0,
                              "annualReturnRate": 0
                            }
                          ],
                          "corporations": [
                            {
                              "id": "opco",
                              "name": "OpCo",
                              "associatedGroup": "family",
                              "shareholders": [
                                {
                                  "holderId": "holdco"
                                }
                              ],
                              "closes": {
                                "_type": "DATE",
                                "date": "2026-12-31"
                              },
                              "distributedOnWindingUp": true,
                              "opening": {
                                "notional": {
                                  "cda": 15000,
                                  "grip": 25000,
                                  "eligibleRdtoh": 5000,
                                  "nonEligibleRdtoh": 8000
                                }
                              },
                              "accounts": [
                                {
                                  "id": "opco-chequing",
                                  "name": "Chequing",
                                  "_type": "CHEQUING",
                                  "balance": 100000
                                }
                              ]
                            },
                            {
                              "id": "holdco",
                              "name": "HoldCo",
                              "associatedGroup": "family",
                              "shareholders": [
                                {
                                  "holderId": "p1",
                                  "activeInBusiness": true
                                }
                              ],
                              "accounts": [
                                {
                                  "id": "holdco-chequing",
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
        var holdco = year2026.corporations().get(CorporationId.of("holdco")).nominal();

        // s. 88(1)(d.1): no paid-up capital returned and no wind-up dividend; all cash passes to HoldCo tax-free.
        assertThat(opco.cash()).isEqualTo(Money.ZERO);
        assertThat(opco.netAssets()).isEqualTo(Money.ZERO);
        assertThat(opco.paidUpCapitalReturned()).isEqualTo(Money.ZERO);
        assertThat(opco.dividendsPaid().toCorporations().total()).isEqualTo(Money.ZERO);
        assertThat(holdco.cash()).isEqualTo(Money.of(120000));
        assertThat(holdco.dividendsReceived().total()).isEqualTo(Money.ZERO);

        // OpCo's CDA and RDTOH transfer to HoldCo in 2026; GRIP transfers in HoldCo's following taxation year
        // (T2 Schedule 53 line 240, ITA s. 89(5)).
        var pools2026 = holdco.nextOpening().getNotional();
        assertThat(pools2026.cda()).isEqualTo(Money.of(15000));
        assertThat(pools2026.eligibleRdtoh()).isEqualTo(Money.of(5000));
        assertThat(pools2026.nonEligibleRdtoh()).isEqualTo(Money.of(8000));

        var holdco2027 = response.years()
                .get(1)
                .corporations()
                .get(CorporationId.of("holdco"))
                .nominal();
        assertThat(holdco2027.nextOpening().getNotional().grip()).isEqualTo(Money.of(25000));
    }

    @Test
    void refusesDistributedOnWindingUpWithoutParentCorporation() {
        var request = Json.mapper().readValue("""
                        {
                          "startDate": "2026-01-01",
                          "people": [
                            {
                              "_type": "TAXPAYER",
                              "id": "p1",
                              "name": "Alex",
                              "birthDate": "1976-01-01",
                              "retirementDate": "2026-01-01",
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
                            "ageBasisPersonId": "p1"
                          },
                          "accounts": [
                            {
                              "id": "chequing",
                              "name": "Chequing",
                              "_type": "CHEQUING",
                              "ownerId": "p1",
                              "balance": 0,
                              "annualReturnRate": 0
                            }
                          ],
                          "corporations": [
                            {
                              "id": "holdco",
                              "name": "HoldCo",
                              "shareholders": [
                                {
                                  "holderId": "p1"
                                }
                              ],
                              "closes": {
                                "_type": "DATE",
                                "date": "2026-12-31"
                              },
                              "distributedOnWindingUp": true,
                              "accounts": [
                                {
                                  "id": "holdco-chequing",
                                  "name": "Chequing",
                                  "_type": "CHEQUING",
                                  "balance": 10000
                                }
                              ]
                            }
                          ]
                        }
                        """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(request, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("distributedOnWindingUp");
    }

    @Test
    void refusesDistributedOnWindingUpWhenIndirectSaleDateFallsAfterClosing() {
        var request = Json.mapper().readValue("""
                        {
                          "startDate": "2026-01-01",
                          "people": [
                            {
                              "_type": "TAXPAYER",
                              "id": "p1",
                              "name": "Alex",
                              "birthDate": "1976-01-01",
                              "retirementDate": "2026-01-01",
                              "lifeExpectancy": 55,
                              "cpp": { "_type": "ESTIMATE", "annualAt65": 12000 }
                            }
                          ],
                          "assumptions": {
                            "inflationRate": 0,
                            "wageGrowthRate": 0,
                            "shelterRate": 0,
                            "annualReturnRate": 0
                          },
                          "budget": {
                            "ageBasisPersonId": "p1"
                          },
                          "accounts": [
                            {
                              "id": "chequing",
                              "name": "Chequing",
                              "_type": "CHEQUING",
                              "ownerId": "p1",
                              "balance": 10000,
                              "annualReturnRate": 0
                            }
                          ],
                          "corporations": [
                            {
                              "id": "opco",
                              "name": "OpCo",
                              "shareholders": [{ "holderId": "holdco" }],
                              "closes": { "_type": "DATE", "date": "2027-12-31" },
                              "distributedOnWindingUp": true,
                              "accounts": [
                                { "id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 50000 }
                              ],
                              "properties": [
                                {
                                  "id": "opco-rental",
                                  "name": "OpCo Rental",
                                  "type": "RENTAL",
                                  "value": 500000,
                                  "adjustedCostBase": 400000,
                                  "sold": { "_type": "PENSION_START", "personId": "p1", "pension": "CPP" }
                                }
                              ]
                            },
                            {
                              "id": "holdco",
                              "name": "HoldCo",
                              "shareholders": [{ "holderId": "p1" }],
                              "accounts": [
                                { "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 20000 }
                              ]
                            }
                          ]
                        }
                        """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(request, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].properties[0]")
                .hasMessageContaining("distributedOnWindingUp");
    }
}
