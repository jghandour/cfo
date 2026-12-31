package com.jagsits.financial.app;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/** End-to-end projection tests for Real estate Slice 1b: dated property sales, PRE, s. 40(4), and validation. */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class RealPropertySalesTest implements WithAssertions {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    PlanNormalizer normalizer;

    @Autowired
    JsonMapper json;

    @Test
    void homeSoldMidPlanDepositsNetProceedsExemptsGainAndRemovesFromEstate() {
        var projection = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 60
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {
                      "id": "cash",
                      "_type": "CHEQUING",
                      "name": "Cash",
                      "ownerId": "alex",
                      "balance": 100000,
                      "annualReturnRate": 0
                    }
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "alex",
                      "value": 800000,
                      "adjustedCostBase": 400000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2015-01-01"},
                      "sold": {"_type": "DATE", "date": "2028-06-01"},
                      "sale": {
                        "commissionRate": 0.05,
                        "otherSellingCosts": 5000,
                        "proceedsToAccountId": "cash"
                      }
                    }
                  ]
                }
                """);

        var y2027 = projection.years().stream()
                .filter(y -> y.year().equals(Year.of(2027)))
                .findFirst()
                .orElseThrow();
        var y2028 = projection.years().stream()
                .filter(y -> y.year().equals(Year.of(2028)))
                .findFirst()
                .orElseThrow();
        assertThat(y2027.nominal().netWorth().property()).isEqualTo(Money.of(800_000));
        assertThat(y2028.nominal().netWorth().property()).isEqualTo(Money.ZERO);

        // Net proceeds = $800,000 - 5% ($40,000) - $5,000 = $755,000 added to cash; PRE eliminates gain -> 0 tax
        assertThat(y2028.nominal().taxOwing()).isEqualTo(Money.ZERO);
        assertThat(y2028.nominal().cashBalance().minus(y2027.nominal().cashBalance()))
                .isGreaterThanOrEqualTo(Money.of(755_000));
    }

    @Test
    void inheritedHomeSoldAfterSpousalRolloverUsesSection40Sub4DeemedYears() {
        var projection = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 67
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1962-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 68
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "supporterIds": [],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {
                      "id": "cash",
                      "_type": "CHEQUING",
                      "name": "Cash",
                      "ownerId": "sam",
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "alex",
                      "value": 900000,
                      "adjustedCostBase": 300000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2010-01-01"},
                      "sold": {"_type": "DATE", "date": "2029-06-01"}
                    }
                  ]
                }
                """);

        var y2028 = projection.years().stream()
                .filter(y -> y.year().equals(Year.of(2028)))
                .findFirst()
                .orElseThrow();
        var y2029 = projection.years().stream()
                .filter(y -> y.year().equals(Year.of(2029)))
                .findFirst()
                .orElseThrow();
        // Sam inherits home in 2027 via s. 70(6), sells in 2029 with s. 40(4) deemed years 2010..2029 -> fully exempt
        assertThat(y2029.nominal().taxOwing()).isEqualTo(Money.ZERO);
        assertThat(y2029.nominal().netWorth().property()).isEqualTo(Money.ZERO);
        assertThat(y2029.nominal().cashBalance().minus(y2028.nominal().cashBalance()))
                .isGreaterThanOrEqualTo(Money.of(900_000));
    }

    @Test
    void landSoldMidPlanTaxesCapitalGainAndDepositsProceeds() {
        var projection = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 60
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {
                      "id": "cash",
                      "_type": "CHEQUING",
                      "name": "Cash",
                      "ownerId": "alex",
                      "balance": 100000,
                      "annualReturnRate": 0
                    }
                  ],
                  "properties": [
                    {
                      "id": "land",
                      "name": "Vacant Land",
                      "type": "LAND",
                      "ownerId": "alex",
                      "value": 300000,
                      "adjustedCostBase": 100000,
                      "growth": {"_type": "NONE"},
                      "sold": {"_type": "DATE", "date": "2028-06-01"},
                      "sale": {
                        "commissionRate": 0.05,
                        "proceedsToAccountId": "cash"
                      }
                    }
                  ]
                }
                """);

        var y2027 = projection.years().stream()
                .filter(y -> y.year().equals(Year.of(2027)))
                .findFirst()
                .orElseThrow();
        var y2028 = projection.years().stream()
                .filter(y -> y.year().equals(Year.of(2028)))
                .findFirst()
                .orElseThrow();
        // Gain = $300,000 - $100,000 - $15,000 = $185,000 -> taxable capital gain = $92,500 -> tax > 0
        assertThat(y2028.nominal().netWorth().property()).isEqualTo(Money.ZERO);
        assertThat(y2028.nominal().taxOwing()).isGreaterThan(Money.ZERO);
        assertThat(y2028.nominal().cashBalance().minus(y2027.nominal().cashBalance()))
                .isGreaterThanOrEqualTo(Money.of(285_000));
    }

    @Test
    void validationRefusesPre1982Residence() {
        assertThatThrownBy(() -> project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"id": "alex", "_type": "TAXPAYER", "name": "Alex", "birthDate": "1960-01-01", "retirementDate": "2025-01-01", "lifeExpectancy": 70}
                  ],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "properties": [
                    {
                      "id": "old-home",
                      "name": "Old Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "value": 500000,
                      "acquired": {"_type": "DATE", "date": "1981-06-01"}
                    }
                  ]
                }
                """))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("before 1982");
    }

    @Test
    void individualFlippedPropertyReportsT2125BusinessIncomeAndSelfEmployedCpp() {
        var response = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "shelterRate": 0.10},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "properties": [
                    {
                      "id": "flip",
                      "name": "Flip Condo",
                      "type": "HOME",
                      "ownerId": "alex",
                      "value": 600000,
                      "adjustedCostBase": 500000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2025-11-01"},
                      "sold": {"_type": "DATE", "date": "2026-09-01"},
                      "sale": {"otherSellingCosts": 10000}
                    }
                  ]
                }
                """);

        var y2026 = response.years().getFirst();
        var tax = y2026.household().taxes().get(PersonId.of("alex")).nominal();
        // Proceeds = 600,000, ACB = 500,000, selling costs = 10,000 -> business income = 90,000 (T1 lines 13499/13500)
        assertThat(tax.income().grossBusinessIncome()).isEqualTo(Money.of(600_000));
        assertThat(tax.income().businessIncome()).isEqualTo(Money.of(90_000));
        assertThat(tax.findTaxableCapitalGains().orElse(Money.ZERO)).isEqualTo(Money.ZERO);
        // Self-employed CPP payable on the deemed business income (CPP Act s. 14(a), Schedule 8 Part 4)
        assertThat(tax.selfEmployedCppPayable()).isGreaterThan(Money.ZERO);
        // Net proceeds (600,000 - 10,000 = 590,000) credited once to cash (opening 50,000 -> 640,000 before tax).
        assertThat(y2026.nominal().cashBalance()).isEqualTo(Money.of(640_000));
        // Flipped business income generates RRSP earned income room (18% of 90,000 = 16,200) for 2027.
        var y2027 = response.years().get(1);
        assertThat(y2027.household()
                        .contributionRoom()
                        .get(PersonId.of("alex"))
                        .nominal()
                        .rrsp()
                        .newRoom())
                .isEqualTo(Money.of(16_200));
    }

    @Test
    void corporateFlippedPropertyReportsActiveBusinessIncomeWithNoCda() {
        var response = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "supporterIds": [],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 100000}
                      ],
                      "properties": [
                        {
                          "id": "corp-flip",
                          "name": "Corp Flip",
                          "type": "RENTAL",
                          "value": 600000,
                          "adjustedCostBase": 500000,
                          "growth": {"_type": "NONE"},
                          "acquired": {"_type": "DATE", "date": "2025-11-01"},
                          "sold": {"_type": "DATE", "date": "2026-09-01"},
                          "sale": {"otherSellingCosts": 10000}
                        }
                      ]
                    }
                  ]
                }
                """);

        var y2026 = response.years().getFirst();
        var corp = y2026.corporations().get(CorporationId.of("holdco")).nominal();
        // Flipped property gain (90,000) is active business income (ITA s. 12(12), s. 125(7)), not capital gain / CDA.
        assertThat(corp.activeBusinessIncome()).isEqualTo(Money.of(90_000));
        assertThat(corp.realizedGain()).isEqualTo(Money.ZERO);
        assertThat(corp.tax().aggregateInvestmentIncome()).isEqualTo(Money.ZERO);
        assertThat(corp.tax().cda().closing()).isEqualTo(Money.ZERO);
        assertThat(corp.tax().nonEligibleRdtoh().closing()).isEqualTo(Money.ZERO);
        assertThat(corp.tax().eligibleRdtoh().closing()).isEqualTo(Money.ZERO);
    }

    @Test
    void coOwnedFlippedPropertySplitsT2125BusinessIncomeBetweenHolders() {
        var response = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 50
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "supporterIds": [],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "coOwnerId": "sam", "balance": 50000}
                  ],
                  "properties": [
                    {
                      "id": "joint-flip",
                      "name": "Joint Flip",
                      "type": "HOME",
                      "ownerId": "alex",
                      "coOwnerId": "sam",
                      "value": 600000,
                      "adjustedCostBase": 500000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2025-11-01"},
                      "sold": {"_type": "DATE", "date": "2026-09-01"}
                    }
                  ]
                }
                """);

        var taxes = response.years().getFirst().household().taxes();
        assertThat(taxes.get(PersonId.of("alex")).nominal().income().businessIncome())
                .isEqualTo(Money.of(50_000));
        assertThat(taxes.get(PersonId.of("sam")).nominal().income().businessIncome())
                .isEqualTo(Money.of(50_000));
        assertThat(taxes.get(PersonId.of("alex"))
                        .nominal()
                        .findTaxableCapitalGains()
                        .orElse(Money.ZERO))
                .isEqualTo(Money.ZERO);
        assertThat(taxes.get(PersonId.of("sam"))
                        .nominal()
                        .findTaxableCapitalGains()
                        .orElse(Money.ZERO))
                .isEqualTo(Money.ZERO);
    }

    private ProjectionEngine.ProjectionResponse project(String body) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(body, ProjectionRequest.class))
                        .value(),
                false);
    }
}
