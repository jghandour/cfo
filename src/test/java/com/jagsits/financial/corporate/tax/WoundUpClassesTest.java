package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class WoundUpClassesTest implements WithAssertions {

    private final CorporateTaxCalculator calculator = CorporateTaxTestUtils.calculator();
    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();

    /**
     * A payout of $1,000.01 to two equal holders: the odd cent goes to the one first in the request, never by an id
     * (docs/model/conventions.md, Splitting an amount at the cent).
     */
    @Test
    void anExactTieGoesToTheFirstHolderListed() {
        var windUp = windUp("1000.01", "samco", "alexco");

        var paid = new java.util.LinkedHashMap<CorporationId, Money>();
        for (var holder : windUp.shareholders()) {
            paid.put(
                    holder.corporationId(),
                    holder.paidUpCapitalReturned()
                            .plus(holder.capitalDividend())
                            .plus(holder.eligibleDividend())
                            .plus(holder.nonEligibleDividend()));
        }
        assertThat(paid.get(CorporationId.of("samco"))).isEqualTo(Money.of("500.01"));
        assertThat(paid.get(CorporationId.of("alexco"))).isEqualTo(Money.of("500.00"));
    }

    private WindUpPaidOut windUp(String cash, String first, String second) {
        var request = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "windUp": {
                        "cash": %s,
                        "shareClasses": [{"id": "common", "paidUpCapital": 100}],
                        "shareholders": [
                          {"corporationId": "%s", "holdings": [{"shareClassId": "common", "shares": 1}]},
                          {"corporationId": "%s", "holdings": [{"shareClassId": "common", "shares": 1}]}
                        ]
                      }
                    }
                  ]
                }
                """.formatted(cash, first, second), CorporateTaxRequest.class);
        return calculator
                .calculate(normalizer.normalize(request))
                .corporations()
                .get(CorporationId.of("opco"))
                .findWindUp()
                .orElseThrow();
    }

    /**
     * Every holder's part is at the cent, as the T5 writes it, and the parts add up to the payout.
     */
    @Test
    void everyHoldersPartAtTheCent() {
        var request = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "windUp": {
                        "cash": 100000.004,
                        "shareClasses": [{"id": "common", "paidUpCapital": 100}],
                        "shareholders": [
                          {"corporationId": "alexco", "holdings": [{"shareClassId": "common", "shares": 1}]},
                          {"corporationId": "samco", "holdings": [{"shareClassId": "common", "shares": 2}]}
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var windUp = calculator
                .calculate(normalizer.normalize(request))
                .corporations()
                .get(CorporationId.of("opco"))
                .findWindUp()
                .orElseThrow();

        Money parts = Money.ZERO;
        for (var holder : windUp.shareholders()) {
            for (var part : List.of(
                    holder.paidUpCapitalReturned(),
                    holder.capitalDividend(),
                    holder.eligibleDividend(),
                    holder.nonEligibleDividend())) {
                assertThat(part).isEqualTo(part);
                parts = parts.plus(part);
            }
        }
        assertThat(parts).isEqualTo(windUp.fundsDistributed());
    }

    /**
     * s. 84(2), class by class, three holders of 43, 43 and 14 of 100 common shares: a $1,000.11 payout returning
     * $1,000.10 of paid-up capital. Each is paid its shares' part ($430.05, $430.05, $140.01: $430.0473, $430.0473 and
     * $140.0154, the two cents to the parts the floor cut most); the $0.01 excess is the class's dividend, each holder's
     * "that proportion of the amount of the excess that the number of the shares of that class held by the person ... is
     * of the number of the issued shares" ($0.0043, $0.0043, $0.0014: the cent to the first of the two cut most), so
     * $0.01, nil, nil; each one's paid-up capital returned what it's paid less that: $430.04, $430.05, $140.01. None is
     * returned more than it's paid, and the lines add up to the payout's (taking the capital by shares first gave the
     * third $140.02 against its $140.01, the lines $1,000.12).
     */
    @Test
    void eachHoldersCapitalIsWhatItsPaidLessItsDividend() {
        var request = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "windUp": {
                        "cash": 1000.11,
                        "shareClasses": [{"id": "common", "paidUpCapital": 1000.10}],
                        "shareholders": [
                          {"corporationId": "alexco", "holdings": [{"shareClassId": "common", "shares": 43}]},
                          {"corporationId": "samco", "holdings": [{"shareClassId": "common", "shares": 43}]},
                          {"corporationId": "jordanco", "holdings": [{"shareClassId": "common", "shares": 14}]}
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var windUp = calculator
                .calculate(normalizer.normalize(request))
                .corporations()
                .get(CorporationId.of("opco"))
                .findWindUp()
                .orElseThrow();
        assertThat(windUp.fundsDistributed()).isEqualTo(Money.of("1000.11"));
        var returned = new java.util.LinkedHashMap<CorporationId, Money>();
        var dividends = new java.util.LinkedHashMap<CorporationId, Money>();
        for (var holder : windUp.shareholders()) {
            returned.put(holder.corporationId(), holder.paidUpCapitalReturned());
            dividends.put(
                    holder.corporationId(),
                    holder.capitalDividend().plus(holder.eligibleDividend()).plus(holder.nonEligibleDividend()));
        }
        assertThat(returned)
                .containsExactly(
                        java.util.Map.entry(CorporationId.of("alexco"), Money.of("430.04")),
                        java.util.Map.entry(CorporationId.of("samco"), Money.of("430.05")),
                        java.util.Map.entry(CorporationId.of("jordanco"), Money.of("140.01")));
        assertThat(dividends)
                .containsExactly(
                        java.util.Map.entry(CorporationId.of("alexco"), Money.of("0.01")),
                        java.util.Map.entry(CorporationId.of("samco"), Money.ZERO),
                        java.util.Map.entry(CorporationId.of("jordanco"), Money.ZERO));
    }

    /**
     * A parent's part of a subsidiary's wind-up with two classes, taken class by class (s. 84(2)): the subsidiary pays
     * $2,101: its preferred (one share, $100 of paid-up capital, redeemable for $100, all the parent's) $100, returning
     * its paid-up capital; its 100 common ($1 of paid-up capital), 50 the parent's and 50 Sam's, the $2,001 rest, its
     * $2,000 excess the class's dividend. The parent is paid $100 + $1,000.50, its dividend $1,000.00 (its 50 of the 100
     * shares' part of the excess), its paid-up capital returned $100.50; so it receives $1,000.00 of taxable dividends
     * from the subsidiary (none of them capital or eligible: no account, no pool), not its payout share's ratio.
     */
    @Test
    void aParentsPartIsTakenClassByClass() {
        var request = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "parentco",
                      "name": "ParentCo",
                      "windUp": {
                        "subsidiaries": [{"corporationId": "subco"}]
                      }
                    },
                    {
                      "id": "subco",
                      "name": "SubCo",
                      "windUp": {
                        "cash": 2101,
                        "shareClasses": [
                          {"id": "preferred", "paidUpCapital": 100, "redemptionValue": 100},
                          {"id": "common", "paidUpCapital": 1}
                        ],
                        "shareholders": [
                          {
                            "corporationId": "parentco",
                            "holdings": [
                              {"shareClassId": "preferred", "shares": 1},
                              {"shareClassId": "common", "shares": 50}
                            ]
                          }
                        ],
                        "otherShareholders": [
                          {
                            "holderId": "sam",
                            "kind": "INDIVIDUAL",
                            "holdings": [{"shareClassId": "common", "shares": 50}]
                          }
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var response = calculator.calculate(normalizer.normalize(request));
        var subsidiary = response.corporations()
                .get(CorporationId.of("subco"))
                .findWindUp()
                .orElseThrow();
        var parentsPart = subsidiary.shareholders().stream()
                .filter(h -> h.corporationId().equals(CorporationId.of("parentco")))
                .findFirst()
                .orElseThrow();
        assertThat(parentsPart.paidUpCapitalReturned()).isEqualTo(Money.of("100.50"));
        assertThat(parentsPart.nonEligibleDividend()).isEqualTo(Money.of("1000.00"));
        var parent = response.corporations().get(CorporationId.of("parentco"));
        assertThat(parent.taxableDividendsDeductible()).isEqualTo(Money.of("1000.00"));
    }

    /**
     * Under s. 88(1), the parent's money is what's distributed on its shares of each class (the model writer's
     * WindUpHoldersHandWorkedTest.aParentUnderSection88HoldingPartOfEachClass; seed 5747439772173908953's cent): the
     * subsidiary, only cash, pays out $2,100.64; the preferred, redeemable for $100.32, takes that, the parent's 95%
     * $95.304, $95.30; the common the $2,000.32 left, its 95% $1,900.304, $1,900.30. The parent receives $1,995.60, where
     * 95% of the whole at once would be $1,995.608, $1,995.61.
     */
    @Test
    void aParentsMoneyIsWhatsDistributedOnItsSharesOfEachClass() {
        var request = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {"id": "parentco", "name": "ParentCo", "windUp": {}},
                    {
                      "id": "subco",
                      "name": "SubCo",
                      "windUp": {
                        "cash": 2100.64,
                        "shareClasses": [
                          {"id": "preferred", "paidUpCapital": 0, "redemptionValue": 100.32, "issuedShares": 100},
                          {"id": "common", "paidUpCapital": 0, "issuedShares": 100}
                        ],
                        "shareholders": [
                          {
                            "corporationId": "parentco",
                            "holdings": [
                              {"shareClassId": "preferred", "shares": 95},
                              {"shareClassId": "common", "shares": 95}
                            ]
                          }
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var windUp = request.getCorporations().get(1).getWindUp();
        var paid = windUp.paidTo(Money.of("2100.64"));
        assertThat(paid.entrySet()).singleElement().satisfies(e -> {
            assertThat(e.getKey().value()).isEqualTo("parentco");
            assertThat(e.getValue()).isEqualTo(Money.of("1995.60"));
        });
    }

    /**
     * s. 84(2) by class with only individuals holding (the model writer's classed-fixed-claim-case.txt): a preferred
     * class redeemable for nil with $4.81 of paid-up capital and a common class with $477.12, the wind-up paying
     * $60,403.99. The preferred is paid nothing, so reduces no paid-up capital against its payout; the whole returns
     * the common's $477.12, not every class's $481.93 (the engine took the stated capital where no corporation holds).
     */
    @Test
    void aClassPaidNothingReturnsNoPaidUpCapital() {
        var request = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "windUp": {
                        "cash": 60403.99,
                        "shareClasses": [
                          {"id": "preferred", "paidUpCapital": 4.81, "redemptionValue": 0, "issuedShares": 100},
                          {"id": "common", "paidUpCapital": 477.12, "issuedShares": 100}
                        ],
                        "otherShareholders": [
                          {
                            "holderId": "alex",
                            "kind": "INDIVIDUAL",
                            "holdings": [
                              {"shareClassId": "preferred", "shares": 100},
                              {"shareClassId": "common", "shares": 100}
                            ]
                          }
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var windUp = request.getCorporations().getFirst().getWindUp();
        assertThat(WoundUpClasses.paidUpCapitalReturned(windUp, Money.of("60403.99")))
                .isEqualTo(Money.of("477.12"));
    }

    /**
     * Review SHOULD 3: with a parent, the shares distributed in kind beside the money are split with it as one, on the
     * winding-up as before it, wherever the classes' parts are read. Preferred shares redeemable for $100 (ParentCo
     * 90 of 100), common the rest (ParentCo 95 of 100), $100 of money and $1,000 of shares in kind distributed on the
     * winding-up: the whole $1,100 by the classes' rights, ParentCo's $90 of the preferred's $100 and $950 of the
     * common's $1,000, less its shares in kind ($1,000 by those parts, $945.45), leaves it $94.55 of the money. What
     * the wind-up pays it (paidTo, s. 88(1)'s money) is that, as the classes' lines have it; it was $90, the money by
     * the classes' rights alone.
     */
    @Test
    void sharesInKindBesideTheMoneyAreSplitAsOneOnTheWindingUp() {
        var windUp = Json.mapper().readValue("""
                {
                  "cash": 100,
                  "distributedOnWindingUp": true,
                  "shareClasses": [
                    {"id": "preferred", "paidUpCapital": 10, "redemptionValue": 100},
                    {"id": "common", "paidUpCapital": 10}
                  ],
                  "shareholders": [
                    {
                      "corporationId": "parentco",
                      "holdings": [
                        {"shareClassId": "preferred", "shares": 90},
                        {"shareClassId": "common", "shares": 95}
                      ]
                    }
                  ],
                  "otherShareholders": [
                    {
                      "holderId": "sam",
                      "kind": "INDIVIDUAL",
                      "holdings": [
                        {"shareClassId": "preferred", "shares": 10},
                        {"shareClassId": "common", "shares": 5}
                      ]
                    }
                  ],
                  "sharesDistributed": [
                    {"corporationId": "otherco", "shares": 10, "adjustedCostBase": 1000, "fairMarketValue": 1000}
                  ]
                }
                """, WindUpYear.class);
        var parent = CorporationId.of("parentco");
        var classes = WoundUpClasses.of(windUp);
        Money lines = classes.shareClasses(Money.of("100.00")).stream()
                .flatMap(k -> k.shareholders().stream())
                .filter(h -> h.holderId().equals(parent))
                .map(WindUpPaidOut.ShareClass.Holder::fundsDistributed)
                .collect(Money.summing());
        assertThat(lines).isEqualTo(Money.of("94.55"));
        assertThat(classes.paidToListed(Money.of("100.00")).get(parent)).isEqualTo(lines);
    }

    /**
     * Ten and a fraction shares in kind (10.123456789) beside $100 of money, ParentCo holding 1 of 3 common: its part
     * of the whole $1,100 is $366.67 (the odd cent its, by the largest remainder), so it receives 10.123456789 ×
     * 366.67 / 1,100 of the shares, worked exactly and written to 16 digits: 3.374516273475118. Cutting the money
     * times the shares to ten places first gave 3.374516273475091.
     */
    @Test
    void sharesReceivedInKindAreWorkedExactly() {
        var windUp = Json.mapper().readValue("""
                {
                  "cash": 100,
                  "distributedOnWindingUp": true,
                  "shareClasses": [{"id": "common", "paidUpCapital": 3}],
                  "shareholders": [
                    {"corporationId": "parentco", "holdings": [{"shareClassId": "common", "shares": 1}]}
                  ],
                  "otherShareholders": [
                    {"holderId": "sam", "kind": "INDIVIDUAL", "holdings": [{"shareClassId": "common", "shares": 2}]}
                  ],
                  "sharesDistributed": [
                    {"corporationId": "otherco", "shares": 10.123456789, "adjustedCostBase": 1000,
                     "fairMarketValue": 1000}
                  ]
                }
                """, WindUpYear.class);
        var received =
                WoundUpClasses.of(windUp).inKind(Money.of(100)).received().get(CorporationId.of("parentco"));

        assertThat(received)
                .singleElement()
                .satisfies(r -> assertThat(r.shares()).isEqualByComparingTo("3.374516273475118"));
    }

    /**
     * Exact 10% fair market value boundary (s. 186(4)(b)): OpCo distributes $20.00 across 3 common shares ($2.00 total,
     * all held by HoldCo) and 10 preferred shares ($18.00 redemption value, held by SamCo). HoldCo has 3/13 of the
     * votes (more than 10%, not control) and 10% of the fair market value, not more than 10%, so it is not connected;
     * a 34-digit unit price ($2/3 = 0.666...67) rounded up and put 3 × unit × 10 above 3 × unit + 18.
     */
    @Test
    void anExactTenPercentValueIsNotConnected() {
        var windUp = Json.mapper().readValue("""
                {
                  "cash": 20,
                  "shareClasses": [
                    {"id": "common", "paidUpCapital": 2},
                    {"id": "preferred", "paidUpCapital": 18, "redemptionValue": 18}
                  ],
                  "shareholders": [
                    {"corporationId": "holdco", "holdings": [{"shareClassId": "common", "shares": 3}]},
                    {"corporationId": "samco", "holdings": [{"shareClassId": "preferred", "shares": 10}]}
                  ]
                }
                """, WindUpYear.class);
        var holdCo = CorporateTaxYear.builder()
                .id(CorporationId.of("holdco"))
                .name("HoldCo")
                .build();
        var shares = WoundUpClasses.of(windUp).forConnection(Money.of("20.00"));

        assertThat(Connection.connected(holdCo, shares)).isFalse();
    }
}
