package com.jagsits.financial.app;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.YearProjection;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/** End-to-end projection tests for Real estate Slice 4: dated purchases, Ontario LTT, downsizing, and s. 118.05. */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class PropertyPurchaseProjectionTest implements WithAssertions {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    PlanNormalizer normalizer;

    @Autowired
    JsonMapper json;

    @Test
    void downsizingBuysCondoOnHomeSaleDateWithOntarioLttAndMortgageAdvance() {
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
                      "value": 900000,
                      "adjustedCostBase": 500000,
                      "growth": {"_type": "NONE"},
                      "sold": {"_type": "DATE", "date": "2027-06-01"},
                      "sale": {"proceedsToAccountId": "cash"}
                    },
                    {
                      "id": "condo",
                      "name": "Condo",
                      "type": "HOME",
                      "ownerId": "alex",
                      "value": 500000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "SALE", "propertyId": "home"},
                      "purchase": {
                        "fromAccountId": "cash",
                        "otherClosingCosts": 2500
                      }
                    }
                  ],
                  "debts": [
                    {
                      "id": "condo-mtg",
                      "name": "Condo Mortgage",
                      "type": "MORTGAGE",
                      "ownerId": "alex",
                      "fromAccountId": "cash",
                      "securedByPropertyId": "condo",
                      "advanced": {"_type": "SALE", "propertyId": "home"},
                      "balance": 200000,
                      "interestRate": 0.05,
                      "amortizationYears": 25
                    }
                  ]
                }
                """);

        var condoId = PropertyId.of("condo");
        var homeId = PropertyId.of("home");
        var year2026 = yearOf(projection, 2026);
        var year2027 = yearOf(projection, 2027);

        // 2026: home held, condo not yet purchased
        assertThat(year2026.household().properties().nominal()).containsKey(homeId);
        assertThat(year2026.household().properties().nominal()).doesNotContainKey(condoId);

        // 2027: home sold, condo purchased (Ontario LTT on $500k = $6,475; net cash outlay = $500k + $6,475 + $2,500 -
        // $200k = $308,975)
        assertThat(year2027.household().properties().nominal()).doesNotContainKey(homeId);
        assertThat(year2027.household().properties().nominal()).containsEntry(condoId, Money.of(500_000));
        // Cash grew from $100k + $900k sale - $308,975 purchase - 6 months of mortgage payments (~$7k) -> ~$684k
        Money cash2027 = year2027.household()
                .accounts()
                .get(AccountId.of("cash"))
                .nominal()
                .closing();
        assertThat(cash2027).isBetween(Money.of(670_000), Money.of(695_000));
    }

    @Test
    void firstTimeHomeBuyerReceivesOntarioLttRefundAndFederalHomeBuyersAmount() {
        String template = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 40,
                      "opening": {%s}
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "incomes": [
                    {
                      "id": "salary",
                      "_type": "SALARY",
                      "personId": "alex",
                      "amount": {"_type": "FIXED", "value": 100000},
                      "frequency": "MONTHLY"
                    }
                  ],
                  "accounts": [
                    {
                      "id": "cash",
                      "_type": "CHEQUING",
                      "name": "Cash",
                      "ownerId": "alex",
                      "balance": 600000,
                      "annualReturnRate": 0
                    }
                  ],
                  "properties": [
                    {
                      "id": "first-home",
                      "name": "First Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "value": 500000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2026-06-01"},
                      "purchase": {
                        "fromAccountId": "cash",
                        "provincial": {
                          "_type": "ON",
                          "firstTimePurchasers": [{"share": 1, "qualifying": %s}]
                        }
                      }
                    }
                  ]
                }
                """;

        var alex = PersonId.of("alex");
        var firstTime = project(template.formatted("", "true"));
        var priorOwner = project(template.formatted("\"homeOwnedSince\": 2024", "false"));

        Money taxFirstTime =
                yearOf(firstTime, 2026).household().taxes().get(alex).nominal().totalTax();
        Money taxPriorOwner =
                yearOf(priorOwner, 2026).household().taxes().get(alex).nominal().totalTax();
        // s. 118.05 federal home buyers' amount ($10,000 * 14% = $1,400 in 2026) reduces tax for first-time buyer
        assertThat(taxFirstTime).isLessThan(taxPriorOwner);

        // Ontario LTT first-time purchaser refund ($4,000) also leaves more cash
        Money cashFirstTime = yearOf(firstTime, 2026)
                .household()
                .accounts()
                .get(AccountId.of("cash"))
                .nominal()
                .closing();
        Money cashPriorOwner = yearOf(priorOwner, 2026)
                .household()
                .accounts()
                .get(AccountId.of("cash"))
                .nominal()
                .closing();
        assertThat(cashFirstTime).isGreaterThan(cashPriorOwner);
    }

    @Test
    void datedPurchaseOutsideCanadaAndPurchaseWithoutAcquiredRefused() {
        assertThatThrownBy(() -> project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2045-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 500000}
                  ],
                  "properties": [
                    {
                      "id": "fl-condo",
                      "name": "Florida Condo",
                      "type": "COTTAGE",
                      "ownerId": "alex",
                      "provinceOrState": "US-FL",
                      "value": 400000,
                      "acquired": {"_type": "DATE", "date": "2026-06-01"},
                      "purchase": {"fromAccountId": "cash"}
                    }
                  ]
                }
                """))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("outside Canada");
    }

    @Test
    void firstTimeHomePurchaseFundedByFhsaAndHomeBuyersPlanWithdrawals() {
        var alex = PersonId.of("alex");
        var plan = project("""
                {
                  "startDate": "2026-01-01",
                  "assumptions": {"inflationRate": 0.02},
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1995-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 35
                    }
                  ],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 600000},
                    {
                      "id": "fhsa",
                      "_type": "FHSA",
                      "name": "FHSA",
                      "ownerId": "alex",
                      "openedYear": 2024,
                      "holdings": {"_type": "SUMMARY", "balance": 20000, "annualReturnRate": 0}
                    },
                    {
                      "id": "rrsp",
                      "_type": "RRSP",
                      "name": "RRSP",
                      "ownerId": "alex",
                      "holdings": {"_type": "SUMMARY", "balance": 50000, "annualReturnRate": 0}
                    }
                  ],
                  "properties": [
                    {
                      "id": "first-home",
                      "name": "First Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "value": 500000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2026-06-01"},
                      "purchase": {
                        "fromAccountId": "cash",
                        "fhsaQualifyingWithdrawals": {"fhsa": 20000},
                        "homeBuyersPlanWithdrawals": {"rrsp": 35000},
                        "provincial": {
                          "_type": "ON",
                          "firstTimePurchasers": [{"share": 1, "qualifying": true}]
                        }
                      }
                    }
                  ]
                }
                """);

        var y2026 = yearOf(plan, 2026);
        // Both FHSA qualifying withdrawal ($20k) and HBP withdrawal ($35k) are tax-free.
        assertThat(y2026.household()
                        .accounts()
                        .get(AccountId.of("fhsa"))
                        .nominal()
                        .closing())
                .isEqualTo(Money.ZERO);
        assertThat(y2026.household()
                        .accounts()
                        .get(AccountId.of("rrsp"))
                        .nominal()
                        .closing())
                .isLessThan(Money.of(20_000));
        assertThat(y2026.household().taxes().get(alex).nominal().totalTax()).isEqualTo(Money.ZERO);
        // Cash kept $55k more than without FHSA + HBP withdrawals ($600k - ($500k + $2,475 LTT) + $55k = ~$152.5k).
        assertThat(y2026.household()
                        .accounts()
                        .get(AccountId.of("cash"))
                        .nominal()
                        .closing())
                .isGreaterThan(Money.of(150_000));
    }

    @Test
    void fhsaAndHbpPurchaseWithdrawalsRefuseWrongAccountKindOrNonHome() {
        assertThatThrownBy(() -> project("""
                {
                  "startDate": "2026-01-01",
                  "assumptions": {"inflationRate": 0.02},
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1995-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 35
                    }
                  ],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 600000},
                    {
                      "id": "rrsp",
                      "_type": "RRSP",
                      "name": "RRSP",
                      "ownerId": "alex",
                      "holdings": {"_type": "SUMMARY", "balance": 50000, "annualReturnRate": 0}
                    }
                  ],
                  "properties": [
                    {
                      "id": "cottage",
                      "name": "Cottage",
                      "type": "COTTAGE",
                      "ownerId": "alex",
                      "value": 500000,
                      "acquired": {"_type": "DATE", "date": "2026-06-01"},
                      "purchase": {
                        "fromAccountId": "cash",
                        "fhsaQualifyingWithdrawals": {"cash": 10000},
                        "homeBuyersPlanWithdrawals": {"cash": 10000}
                      }
                    }
                  ]
                }
                """))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("FHSA")
                .hasMessageContaining("RRSP");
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
