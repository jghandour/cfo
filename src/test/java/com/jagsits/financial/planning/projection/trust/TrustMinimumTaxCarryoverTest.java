package com.jagsits.financial.planning.projection.trust;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.projection.FromPlan;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.time.LocalDate;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Multi-year trust minimum tax carryover tracking across trust years (ITA s. 120.2(1)(a)): carries AMT by origination
 * year, consumes FIFO oldest first, warns and expires unused balances after 7 years, and refuses opening buckets on or
 * after the plan's start year.
 */
class TrustMinimumTaxCarryoverTest implements WithAssertions {

    private static final TrustId TRUST = TrustId.of("family-trust");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final FromPlan fromPlan = PlanningTestUtils.fromPlan();

    /**
     * Family trust created 2005-12-31 with OpCo ($200,000 cash, $0 share ACB) and $100,000 summary holdings (ACB
     * $100,000, 0% return). Its 21-year deemed disposition on 2026-12-31 realizes a $200,000 capital gain and generates
     * $8,000 of AMT in bucket 2026. Over 2027-2032 the $8,000 carries unchanged; in 2033 (year 7), a retained $10,000
     * non-eligible dividend ($11,500 taxable, regular tax $3,795.00 - DTC $1,038.46 = $2,756.54, minimum amount
     * $2,050.00) applies $706.54 and the unrecovered $7,293.46 expires at year end with {@code MINIMUM_TAX_EXPIRED}. In
     * 2034 (year 8), another $10,000 dividend recovers nil.
     */
    @Test
    void amtGeneratedOnTwentyOneYearDeemedDispositionRecoversAtYearSevenAndExpiresAfter() {
        var dividends = """
                {
                  "id": "div-2033",
                  "name": "Dividend 2033",
                  "shareClassId": "common",
                  "amount": { "_type": "FIXED", "value": 10000 },
                  "type": "NON_ELIGIBLE",
                  "frequency": "SINGLE",
                  "starts": { "_type": "DATE", "date": "2033-07-01" }
                },
                {
                  "id": "div-2034",
                  "name": "Dividend 2034",
                  "shareClassId": "common",
                  "amount": { "_type": "FIXED", "value": 10000 },
                  "type": "NON_ELIGIBLE",
                  "frequency": "SINGLE",
                  "starts": { "_type": "DATE", "date": "2034-07-01" }
                }
                """;
        var holdings = """
                "holdings": {
                  "_type": "SUMMARY",
                  "balance": 100000,
                  "adjustedCostBase": 100000,
                  "annualReturnRate": 0
                },
                """;
        var plan = project(planJson("2005-12-31", 200_000, 0, dividends, holdings, ""));

        var y2026 = trustYear(plan, Year.of(2026)).tax().minimumTax();
        assertThat(y2026.additionalTaxes()).isEqualTo(Money.of(8_000));
        assertThat(y2026.carryoverByYear())
                .containsExactlyEntriesOf(Map.of(LocalDate.parse("2026-12-31"), Money.of(8_000)));
        assertThat(y2026.carryoverExpired()).isEqualTo(Money.ZERO);

        for (int year = 2027; year <= 2032; year++) {
            var amt = trustYear(plan, Year.of(year)).tax().minimumTax();
            assertThat(amt.carryoverByYear())
                    .containsExactlyEntriesOf(Map.of(LocalDate.parse("2026-12-31"), Money.of(8_000)));
            assertThat(amt.carryoverExpired()).isEqualTo(Money.ZERO);
        }

        var y2033Row = trustYear(plan, Year.of(2033));
        var y2033 = y2033Row.tax().minimumTax();
        assertThat(y2033.carryoverApplied()).isEqualTo(Money.of("706.54"));
        assertThat(y2033.carryoverExpired()).isEqualTo(Money.of("7293.46"));
        assertThat(y2033.carryoverForNextYear()).isEqualTo(Money.ZERO);
        assertThat(y2033.carryoverByYear()).isEmpty();
        assertThat(y2033Row.warnings()).anySatisfy(w -> {
            assertThat(w.code()).isEqualTo("MINIMUM_TAX_EXPIRED");
            assertThat(w.year()).isEqualTo(Year.of(2033));
            assertThat(w.about()).containsExactly(TRUST);
            assertThat(w.amount()).isEqualTo(Money.of("7293.46"));
        });
        assertThat(plan.warnings().stream().map(w -> w.nominal())).anySatisfy(w -> {
            assertThat(w.code()).isEqualTo("MINIMUM_TAX_EXPIRED");
            assertThat(w.year()).isEqualTo(Year.of(2033));
            assertThat(w.amount()).isEqualTo(Money.of("7293.46"));
        });

        var y2034 = trustYear(plan, Year.of(2034)).tax().minimumTax();
        assertThat(y2034.carryoverApplied()).isEqualTo(Money.ZERO);
        assertThat(y2034.carryoverExpired()).isEqualTo(Money.ZERO);
        assertThat(y2034.carryoverForNextYear()).isEqualTo(Money.ZERO);
    }

    /**
     * Trust created before the plan with opening buckets {2018: $400, 2019: $1,000, 2024: $2,000}: 2018 (>7 years before
     * 2026) expires at start with {@code MINIMUM_TAX_EXPIRED}; in 2026 a retained $10,000 non-eligible dividend
     * consumes $706.54 FIFO from 2019 and expires the remaining $293.46 of 2019 at year end; in 2027 another $10,000
     * dividend consumes $706.54 from 2024 leaving $1,293.46. {@code calculatorRequests} carries the unexpired opening
     * buckets {@code {2019: 1000, 2024: 2000}}.
     */
    @Test
    void openingBucketsWarnOnStaleBeforeStartAndConsumeFifoAcrossYears() {
        var dividends = """
                {
                  "id": "div-2026",
                  "name": "Dividend 2026",
                  "shareClassId": "common",
                  "amount": { "_type": "FIXED", "value": 10000 },
                  "type": "NON_ELIGIBLE",
                  "frequency": "SINGLE",
                  "starts": { "_type": "DATE", "date": "2026-07-01" }
                },
                {
                  "id": "div-2027",
                  "name": "Dividend 2027",
                  "shareClassId": "common",
                  "amount": { "_type": "FIXED", "value": 10000 },
                  "type": "NON_ELIGIBLE",
                  "frequency": "SINGLE",
                  "starts": { "_type": "DATE", "date": "2027-07-01" }
                }
                """;
        var opening = """
                ,"opening": {
                  "minimumTaxCarryover": {
                    "2018": 400,
                    "2019": 1000,
                    "2024": 2000
                  }
                }
                """;
        String requestJson = planJson("2016-01-01", 50_000, 100, dividends, "", opening);
        var request = Json.mapper().readValue(requestJson, ProjectionRequest.class);
        var plan = engine.project(request, false);

        var y2026Row = trustYear(plan, Year.of(2026));
        assertThat(y2026Row.tax().minimumTax().carryoverApplied()).isEqualTo(Money.of("706.54"));
        assertThat(y2026Row.tax().minimumTax().carryoverExpired()).isEqualTo(Money.of("293.46"));
        assertThat(y2026Row.tax().minimumTax().carryoverForNextYear()).isEqualTo(Money.of(2_000));
        assertThat(y2026Row.tax().minimumTax().carryoverByYear())
                .containsExactlyEntriesOf(Map.of(LocalDate.parse("2024-12-31"), Money.of(2_000)));
        assertThat(y2026Row.warnings())
                .filteredOn(w -> w.code().equals("MINIMUM_TAX_EXPIRED"))
                .extracting(w -> w.amount())
                .containsExactlyInAnyOrder(Money.of(400), Money.of("293.46"));

        var y2027Row = trustYear(plan, Year.of(2027));
        assertThat(y2027Row.tax().minimumTax().carryoverApplied()).isEqualTo(Money.of("706.54"));
        assertThat(y2027Row.tax().minimumTax().carryoverExpired()).isEqualTo(Money.ZERO);
        assertThat(y2027Row.tax().minimumTax().carryoverForNextYear()).isEqualTo(Money.of("1293.46"));
        assertThat(y2027Row.tax().minimumTax().carryoverByYear())
                .containsExactlyEntriesOf(Map.of(LocalDate.parse("2024-12-31"), Money.of("1293.46")));

        var t3Request = fromPlan.calculatorRequests(ProjectionEngine.FromPlanRequest.builder()
                        .plan(request)
                        .subject(ProjectionEngine.FromPlanRequest.Subject.OfTrust.builder()
                                .trustId(TRUST)
                                .build())
                        .build())
                .estateIncomeTax();
        assertThat(t3Request).isNotNull();
        assertThat(t3Request.getMinimumTaxCarriedForward())
                .containsExactly(
                        Map.entry(LocalDate.parse("2019-12-31"), Money.of(1_000)),
                        Map.entry(LocalDate.parse("2024-12-31"), Money.of(2_000)));
    }

    /** Opening carryover buckets from the plan's start year or later are refused. */
    @Test
    void openingCarryoverFromStartYearOrLaterIsRefused() {
        var opening = """
                ,"opening": {
                  "minimumTaxCarryover": {
                    "2026": 500
                  }
                }
                """;
        var request =
                Json.mapper().readValue(planJson("2020-01-01", 50_000, 100, "", "", opening), ProjectionRequest.class);

        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> engine.validate(request))
                .satisfies(e -> assertThat(e.getErrors())
                        .extracting(ValidationError::field)
                        .contains("trusts[0].opening.minimumTaxCarryover"));
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        var req = Json.mapper().readValue(requestJson, ProjectionRequest.class);
        return engine.project(req, false);
    }

    private static TrustYear trustYear(ProjectionEngine.ProjectionResponse plan, Year year) {
        return plan.years().stream()
                .filter(y -> y.year().equals(year))
                .findFirst()
                .orElseThrow()
                .trusts()
                .values()
                .iterator()
                .next()
                .nominal();
    }

    private static String planJson(
            String created,
            long opcoCash,
            long shareAcb,
            String dividendsJson,
            String holdingsJson,
            String openingJson) {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1965-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 70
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
                      "shareholders": [
                        {
                          "holderId": "family-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": %d
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "dividends": [%s],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": %d,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "%s",
                      %s
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        }
                      ],
                      "allocation": {
                        "_type": "KEEP"
                      }
                      %s
                    }
                  ]
                }
                """.formatted(shareAcb, dividendsJson, opcoCash, created, holdingsJson, openingJson);
    }
}
