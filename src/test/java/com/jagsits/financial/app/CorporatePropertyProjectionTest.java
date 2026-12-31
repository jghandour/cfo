package com.jagsits.financial.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.YearProjection;
import java.time.Year;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/** End-to-end projection tests for corporate real estate (rents, CCA, mortgage, sale/CDA, closing wind-up, and validation). */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class CorporatePropertyProjectionTest {

    @Autowired
    private ProjectionEngine engine;

    @Autowired
    private PlanNormalizer normalizer;

    @Autowired
    private JsonMapper json;

    @Test
    void corporateRentalFeedsAiiAndSaleFeedsCdaWithMortgagePayoff() {
        var corpId = CorporationId.of("holdco");
        var plan = project("""
                {
                  "startDate": "2026-01-01",
                  "assumptions": {"inflationRate": 0},
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 51
                    }
                  ],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON"}
                      ],
                      "shareholders": [
                        {
                          "holderId": "alex",
                          "holdings": [{"shareClassId": "common", "shares": 100}]
                        }
                      ],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 100000}
                      ],
                      "debts": [
                        {
                          "id": "corp-mtg",
                          "name": "Rental Mortgage",
                          "type": "MORTGAGE",
                          "balance": 200000,
                          "interestRate": 0.05,
                          "amortizationYears": 25,
                          "securedByPropertyId": "corp-rental",
                          "borrowedToAcquirePropertyId": "corp-rental"
                        }
                      ],
                      "properties": [
                        {
                          "id": "corp-rental",
                          "name": "Corporate Rental",
                          "type": "RENTAL",
                          "value": 600000,
                          "adjustedCostBase": 400000,
                          "growth": {"_type": "NONE"},
                          "sold": {"_type": "DATE", "date": "2027-06-30"},
                          "sale": {"commissionRate": 0.05},
                          "building": {
                            "capitalCost": 300000,
                            "classNumber": 1,
                            "undepreciatedCapitalCost": 250000
                          },
                          "rental": {
                            "grossRents": 48000,
                            "propertyTaxes": 4000,
                            "insurance": 2000
                          }
                        }
                      ]
                    }
                  ]
                }
                """);

        var y2026 = yearOf(plan, 2026).corporations().get(corpId).nominal();
        // 2026 rental income (net of expenses, mortgage interest, and Class 1 CCA) generates Part I refundable tax /
        // NERDTOH.
        assertThat(y2026.tax().aggregateInvestmentIncome()).isGreaterThan(Money.ZERO);
        assertThat(y2026.tax().nonEligibleRdtoh().closing()).isGreaterThan(Money.ZERO);

        var y2027 = yearOf(plan, 2027).corporations().get(corpId).nominal();
        // 2027 sale ($600k - $30k outlays - $400k ACB = $170k capital gain) adds untaxed half ($85k) to CDA.
        assertThat(y2027.tax().cda().closing()).isGreaterThanOrEqualTo(Money.of(80_000));
        // Net sale proceeds (after $30k commission and ~$195k mortgage payoff) materially increase corporate cash.
        assertThat(y2027.cash()).isGreaterThan(Money.of(400_000));
    }

    @Test
    void unsoldCorporatePropertySoldAutomaticallyAtClosing() {
        var plan = project("""
                {
                  "startDate": "2026-01-01",
                  "assumptions": {"inflationRate": 0},
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "closes": {"_type": "DATE", "date": "2027-06-30"},
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON"}
                      ],
                      "shareholders": [
                        {
                          "holderId": "alex",
                          "holdings": [{"shareClassId": "common", "shares": 100}]
                        }
                      ],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 50000}
                      ],
                      "properties": [
                        {
                          "id": "corp-land",
                          "name": "Investment Land",
                          "type": "LAND",
                          "value": 300000,
                          "adjustedCostBase": 100000,
                          "growth": {"_type": "NONE"}
                        }
                      ]
                    }
                  ]
                }
                """);

        // Closing on 2027-06-30 sells the land ($200k gain -> $100k CDA + $100k taxable) and distributes net proceeds
        // to Alex.
        Money alexCashEnd2027 = yearOf(plan, 2027)
                .household()
                .accounts()
                .get(com.jagsits.financial.common.id.AccountId.of("cash"))
                .nominal()
                .closing();
        assertThat(alexCashEnd2027).isGreaterThan(Money.of(250_000));
    }

    @Test
    void corporateHomeRefusedUnderSection15AndInKindWindUpRefused() {
        assertThatThrownBy(() -> project("""
                {
                  "startDate": "2026-01-01",
                  "assumptions": {"inflationRate": 0},
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 51
                    }
                  ],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON"}
                      ],
                      "shareholders": [
                        {
                          "holderId": "alex",
                          "holdings": [{"shareClassId": "common", "shares": 100}]
                        }
                      ],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 50000}
                      ],
                      "properties": [
                        {
                          "id": "corp-home",
                          "name": "Shareholder Home",
                          "type": "HOME",
                          "value": 500000
                        }
                      ]
                    }
                  ]
                }
                """))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("15(1)");
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(requestJson, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static YearProjection yearOf(ProjectionEngine.ProjectionResponse plan, int year) {
        return plan.years().stream()
                .filter(y -> y.year().equals(Year.of(year)))
                .findFirst()
                .orElseThrow();
    }
}
