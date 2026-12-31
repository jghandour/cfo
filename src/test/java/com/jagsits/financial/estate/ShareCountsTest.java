package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Exact share counts ({@code shares} / {@code issuedShares}) on {@code Holding}, {@code OtherHolding}, and
 * {@code FixedClaimShare}: ratios survive JSON without six-decimal rounding (101/103 + 1/103 + 1/103 on $27M), and
 * invalid combinations (half-given, mixed with a rate, exceeding issued shares, or summing past 100%) are refused.
 */
class ShareCountsTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();

    @Test
    void exactShareCountsSurviveJsonWithoutSixDecimalDrift() {
        var request = JSON.readValue("""
                        {
                          "year": 2026,
                          "finalReturns": {
                            "people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]
                          },
                          "corporations": [
                            {"id": "holdco", "name": "HoldCo", "windUp": {"cash": 27000000, "paidUpCapital": 103}}
                          ],
                          "holdings": [
                            {"holderId": "p1", "corporationId": "holdco", "shares": 101, "issuedShares": 103, "sharesAdjustedCostBase": 101}
                          ],
                          "otherHoldings": [
                            {"corporationId": "holdco", "family": true, "shares": 1, "issuedShares": 103},
                            {"corporationId": "holdco", "family": true, "shares": 1, "issuedShares": 103}
                          ]
                        }
                        """, SharesAtDeathRequest.class);
        var sixDecimalRequest = JSON.readValue("""
                        {
                          "year": 2026,
                          "finalReturns": {
                            "people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]
                          },
                          "corporations": [
                            {"id": "holdco", "name": "HoldCo", "windUp": {"cash": 27000000, "paidUpCapital": 103}}
                          ],
                          "holdings": [
                            {"holderId": "p1", "corporationId": "holdco", "payoutShare": 0.980583, "sharesAdjustedCostBase": 101}
                          ],
                          "otherHoldings": [
                            {"corporationId": "holdco", "family": true, "payoutShare": 0.009709},
                            {"corporationId": "holdco", "family": true, "payoutShare": 0.009709}
                          ]
                        }
                        """, SharesAtDeathRequest.class);

        var direct = SharesAtDeathTestUtils.calculate(request);
        var roundTripped = JSON.readValue(JSON.writeValueAsString(request), SharesAtDeathRequest.class);
        var sent = SharesAtDeathTestUtils.calculate(roundTripped);
        var sixDecimal = SharesAtDeathTestUtils.calculate(sixDecimalRequest);

        var p1 = PersonId.of("p1");
        var holdco = CorporationId.of("holdco");
        assertThat(requireNonNull(sent.deceased().get(p1)).holdings().get(holdco))
                .isEqualTo(requireNonNull(direct.deceased().get(p1)).holdings().get(holdco));
        assertThat(sent.otherHoldings()).isEqualTo(direct.otherHoldings());
        // Six-decimal rounding shifts $27M * 101/103 by ~$12.84 between holders; exact share counts eliminate it.
        assertThat(requireNonNull(direct.deceased().get(p1))
                        .holdings()
                        .get(holdco)
                        .distributions()
                        .windUp()
                        .paidOut())
                .isNotEqualTo(requireNonNull(sixDecimal.deceased().get(p1))
                        .holdings()
                        .get(holdco)
                        .distributions()
                        .windUp()
                        .paidOut());
    }

    @Test
    void fixedClaimShareCountsSurviveJsonExactly() {
        var request = JSON.readValue("""
                        {
                          "year": 2026,
                          "finalReturns": {
                            "people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]
                          },
                          "corporations": [
                            {"id": "holdco", "name": "HoldCo", "windUp": {"cash": 1000000, "paidUpCapital": 300}}
                          ],
                          "fixedClaims": [
                            {"id": "pref", "corporationId": "holdco", "redemptionValue": 600000}
                          ],
                          "holdings": [
                            {
                              "holderId": "p1",
                              "corporationId": "holdco",
                              "shares": 1,
                              "issuedShares": 3,
                              "fixedClaimShares": [{"claimId": "pref", "shares": 2, "issuedShares": 3}],
                              "sharesAdjustedCostBase": 100
                            }
                          ],
                          "otherHoldings": [
                            {
                              "corporationId": "holdco",
                              "shares": 2,
                              "issuedShares": 3,
                              "fixedClaimShares": [{"claimId": "pref", "shares": 1, "issuedShares": 3}]
                            }
                          ]
                        }
                        """, SharesAtDeathRequest.class);

        var direct = SharesAtDeathTestUtils.calculate(request);
        var roundTripped = JSON.readValue(JSON.writeValueAsString(request), SharesAtDeathRequest.class);
        var sent = SharesAtDeathTestUtils.calculate(roundTripped);

        var p1 = PersonId.of("p1");
        var holdco = CorporationId.of("holdco");
        assertThat(requireNonNull(sent.deceased().get(p1)).holdings().get(holdco))
                .isEqualTo(requireNonNull(direct.deceased().get(p1)).holdings().get(holdco));
    }

    @Test
    void refusesInvalidShareCountCombinations() {
        // shares without issuedShares
        assertRefused("""
                        {
                          "year": 2026,
                          "finalReturns": {"people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]},
                          "corporations": [{"id": "holdco", "name": "HoldCo", "windUp": {"cash": 1000, "paidUpCapital": 1}}],
                          "holdings": [{"holderId": "p1", "corporationId": "holdco", "shares": 10}]
                        }
                        """, "holdings[0].shares");

        // payoutShare mixed with shares and issuedShares
        assertRefused("""
                        {
                          "year": 2026,
                          "finalReturns": {"people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]},
                          "corporations": [{"id": "holdco", "name": "HoldCo", "windUp": {"cash": 1000, "paidUpCapital": 1}}],
                          "holdings": [{"holderId": "p1", "corporationId": "holdco", "payoutShare": 0.5, "shares": 1, "issuedShares": 2}]
                        }
                        """, "holdings[0].payoutShare");

        // shares > issuedShares
        assertRefused("""
                        {
                          "year": 2026,
                          "finalReturns": {"people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]},
                          "corporations": [{"id": "holdco", "name": "HoldCo", "windUp": {"cash": 1000, "paidUpCapital": 1}}],
                          "holdings": [{"holderId": "p1", "corporationId": "holdco", "shares": 11, "issuedShares": 10}]
                        }
                        """, "holdings[0].shares");

        // issuedShares <= 0
        assertRefused("""
                        {
                          "year": 2026,
                          "finalReturns": {"people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]},
                          "corporations": [{"id": "holdco", "name": "HoldCo", "windUp": {"cash": 1000, "paidUpCapital": 1}}],
                          "holdings": [{"holderId": "p1", "corporationId": "holdco", "shares": 0, "issuedShares": 0}]
                        }
                        """, "holdings[0].issuedShares");

        // OtherHolding with neither payoutShare nor shares/issuedShares
        assertRefused("""
                        {
                          "year": 2026,
                          "finalReturns": {"people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]},
                          "corporations": [{"id": "holdco", "name": "HoldCo", "windUp": {"cash": 1000, "paidUpCapital": 1}}],
                          "holdings": [{"holderId": "p1", "corporationId": "holdco", "shares": 1, "issuedShares": 2}],
                          "otherHoldings": [{"corporationId": "holdco"}]
                        }
                        """, "otherHoldings[0].payoutShare");

        // Defaulted Holding (omitting payoutShare = exact 1) plus exact OtherHolding past 100% (no 6-decimal slack)
        assertRefused("""
                        {
                          "year": 2026,
                          "finalReturns": {"people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]},
                          "corporations": [{"id": "holdco", "name": "HoldCo", "windUp": {"cash": 1000, "paidUpCapital": 1}}],
                          "holdings": [{"holderId": "p1", "corporationId": "holdco"}],
                          "otherHoldings": [{"corporationId": "holdco", "shares": 1, "issuedShares": 1000001}]
                        }
                        """, "otherHoldings[0].shares");

        // Exact share counts summing past 100% by even a tiny fraction (no millionth slack)
        assertRefused("""
                        {
                          "year": 2026,
                          "finalReturns": {"people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]},
                          "corporations": [{"id": "holdco", "name": "HoldCo", "windUp": {"cash": 1000, "paidUpCapital": 1}}],
                          "holdings": [{"holderId": "p1", "corporationId": "holdco", "shares": 1000000, "issuedShares": 1000001}],
                          "otherHoldings": [{"corporationId": "holdco", "shares": 2, "issuedShares": 1000001}]
                        }
                        """, "otherHoldings[0].shares");

        // FixedClaimShare summing past 100% across holdings and otherHoldings
        assertRefused("""
                        {
                          "year": 2026,
                          "finalReturns": {"people": [{"dateOfDeath": "2026-12-31", "id": "p1", "name": "Alex", "age": 80}]},
                          "corporations": [{"id": "holdco", "name": "HoldCo", "windUp": {"cash": 1000, "paidUpCapital": 1}}],
                          "fixedClaims": [{"id": "pref", "corporationId": "holdco", "redemptionValue": 500}],
                          "holdings": [{
                            "holderId": "p1",
                            "corporationId": "holdco",
                            "shares": 1,
                            "issuedShares": 2,
                            "fixedClaimShares": [{"claimId": "pref", "shares": 2, "issuedShares": 3}]
                          }],
                          "otherHoldings": [{
                            "corporationId": "holdco",
                            "shares": 1,
                            "issuedShares": 2,
                            "fixedClaimShares": [{"claimId": "pref", "shares": 2, "issuedShares": 3}]
                          }]
                        }
                        """, "otherHoldings[0].fixedClaimShares");
    }

    private void assertRefused(String json, String expectedField) {
        var request = JSON.readValue(json, SharesAtDeathRequest.class);
        assertThatThrownBy(() -> SharesAtDeathTestUtils.normalizer().normalize(request))
                .isInstanceOf(InvalidRequestException.class)
                .extracting(e -> ((InvalidRequestException) e)
                        .getErrors().stream().map(err -> err.field()).toList())
                .asList()
                .contains(expectedField);
    }
}
