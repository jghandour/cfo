package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import org.junit.jupiter.api.Test;

class FreezePaidUpCapitalTest {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final PersonId ALEX = PersonId.of("p1");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    /**
     * HoldCo starts with $600,000 cash, common shares with $200,000 PUC and $200,000 ACB, and freezes on 2026-01-01 at
     * $500,000 (an adult child taking the new common shares). Spending draws from HoldCo with a $100,000 wasting-freeze
     * limit per year return 40% ($200k / $500k) as tax-free paid-up capital, preserving HoldCo's GRIP and reducing
     * Schedule 33 stated capital.
     */
    @Test
    void returnsProratedPaidUpCapitalTaxFreeAndPreservesPools() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 62
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "1995-01-01"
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
                        "id": "living",
                        "name": "Living",
                        "amount": {"_type": "FIXED", "value": 100000},
                        "frequency": "YEARLY",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "ends": {"_type": "DATE", "date": "2027-06-01"}
                      }
                    ]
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
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON", "paidUpCapital": 200000}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "tosiExcluded": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 200000}
                          ]
                        }
                      ],
                      "opening": {
                        "balanceSheet": {"capitalStock": 200000, "retainedEarnings": 400000},
                        "notional": {"grip": 100000}
                      },
                      "freeze": {
                        "freezes": {"_type": "DATE", "date": "2026-01-01"},
                        "shareholders": [
                          {"holderId": "kid", "shares": 10, "adjustedCostBase": 100}
                        ],
                        "value": 500000
                      },
                      "freezePayouts": {"_type": "WASTING", "redeemUpTo": 100000},
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 600000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "GENERAL_RATE_INCOME_POOL"}
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var year2027 = response.years().get(1);
        var holdco2026 = year2026.corporations().get(HOLDCO).nominal();
        var holdco2027 = year2027.corporations().get(HOLDCO).nominal();
        var alexDivs2026 = year2026.household().dividends().get(ALEX).nominal().byType();

        // First $100,000 living draw redeems 20% of the $500,000 freeze: $40,000 PUC returned + $60,000 eligible div.
        assertThat(holdco2026.paidUpCapitalReturned()).isEqualTo(Money.of(40_000));
        assertThat(holdco2026.dividendsPaid().toPeople().eligible()).isEqualTo(Money.of(60_000));
        assertThat(alexDivs2026.eligible()).isEqualTo(Money.of(60_000));
        // Only $60,000 GRIP is consumed from 2027's Schedule 53 (s. 89(1): $100,000 opening - $60,000 eligible div
        // paid last year = $40,000 closing), while 2026 Schedule 33 capital falls from $600,000 ($200k capital stock +
        // $400k retained earnings) by both the $40,000 PUC returned and $60,000 dividend, and rises by the $100 Kid
        // paid for the freeze's new shares (capital stock), to $500,100.
        assertThat(holdco2027.tax().grip().opening()).isEqualTo(Money.of(100_000));
        assertThat(holdco2027.tax().grip().reductions()).isEqualTo(Money.of(60_000));
        assertThat(holdco2027.tax().grip().closing()).isEqualTo(Money.of(40_000));
        assertThat(holdco2026.tax().schedule33().capital()).isEqualTo(Money.of(500_100));
        assertThat(holdco2026.netAssets()).isEqualTo(Money.of(500_100));
    }

    /**
     * When PUC exceeds ACB ($200,000 PUC vs $50,000 ACB on $500,000 frozen shares), redeeming $100,000 yields $40,000
     * proceeds under s. 54(j) against $10,000 prorated ACB, taxing a $30,000 capital gain on Alex's T1 return.
     */
    @Test
    void realizesCapitalGainOnRedemptionWhenPaidUpCapitalExceedsAdjustedCostBase() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 61
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "1995-01-01"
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
                        "id": "living",
                        "name": "Living",
                        "amount": {"_type": "FIXED", "value": 100000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"}
                      }
                    ]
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
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON", "paidUpCapital": 200000}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "tosiExcluded": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 50000}
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {"_type": "DATE", "date": "2026-01-01"},
                        "shareholders": [
                          {"holderId": "kid", "shares": 10, "adjustedCostBase": 100}
                        ],
                        "value": 500000
                      },
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 600000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"}
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var holdco2026 = year2026.corporations().get(HOLDCO).nominal();
        var alexTax = year2026.household().taxes().get(ALEX).nominal();

        assertThat(holdco2026.paidUpCapitalReturned()).isEqualTo(Money.of(40_000));
        assertThat(alexTax.income().sharesGainOrLoss()).isEqualTo(Money.of(30_000));
        assertThat(alexTax.taxableCapitalGains()).isEqualTo(Money.of(15_000));
    }

    /**
     * When ACB exceeds PUC ($250,000 ACB vs $100,000 PUC on $500,000 frozen shares):
     * - A partial $100,000 redemption in 2026 yields $20,000 PUC against $50,000 ACB (-$30,000 loss); because Alex stays
     *   affiliated through remaining frozen shares, s. 40(3.6)(a) denies the loss ($0 capital loss on T1) and
     *   s. 40(3.6)(b) adds $30,000 back to remaining frozen shares' ACB ($200k + $30k = $230k).
     * - At death in 2027, the remaining $400,000 frozen shares carry that $230,000 ACB, giving a $170,000 gain.
     */
    @Test
    void deniesAffiliatedLossUnderSection40Sub36AndPreservesBumpedAcbAtDeath() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 61
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "1995-01-01"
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
                        "id": "living",
                        "name": "Living",
                        "amount": {"_type": "FIXED", "value": 100000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"}
                      }
                    ]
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
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON", "paidUpCapital": 100000}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "tosiExcluded": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 250000}
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {"_type": "DATE", "date": "2026-01-01"},
                        "shareholders": [
                          {"holderId": "kid", "shares": 10, "adjustedCostBase": 100}
                        ],
                        "value": 500000
                      },
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 600000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"}
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var alexTax = year2026.household().taxes().get(ALEX).nominal();
        var estate = response.summary().estates().getFirst().nominal();

        assertThat(alexTax.income().sharesGainOrLoss()).isEqualTo(Money.ZERO);
        assertThat(alexTax.netCapitalLosses()).isEmpty();
        // In 2027, settling Alex's 2026 tax bill draws $16,000.35 from HoldCo ($3,200.07 PUC + $12,800.28 deemed div);
        // the second affiliated redemption loss (-$6,000.13) is also denied and stays in remaining ACB
        // ($230,000 - $3,200.07 = $226,799.93), giving $383,999.65 - $226,799.93 = $157,199.72 gain at death.
        assertThat(estate.shares()).isEqualTo(Money.of("383999.65"));
        assertThat(estate.sharesGain()).isEqualTo(Money.of("157199.72"));
    }

    /**
     * Full redemption of all frozen shares with high ACB ($250k ACB vs $100k PUC on $200k frozen shares) where an adult
     * child holds all new common shares leaves Alex unaffiliated with HoldCo immediately after redemption, so the
     * $150,000 capital loss ($100k PUC proceeds - $250k ACB) is recognized rather than denied.
     */
    @Test
    void recognizesCapitalLossOnFullRedemptionWhenUnaffiliatedAfter() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 60
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "1995-01-01"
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
                        "id": "living",
                        "name": "Living",
                        "amount": {"_type": "FIXED", "value": 200000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"}
                      }
                    ]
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
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON", "paidUpCapital": 100000}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "tosiExcluded": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 250000}
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {"_type": "DATE", "date": "2026-01-01"},
                        "shareholders": [
                          {"holderId": "kid", "shares": 100, "adjustedCostBase": 100}
                        ],
                        "value": 200000
                      },
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 500000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"}
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var holdco2026 = year2026.corporations().get(HOLDCO).nominal();
        var alexTax = year2026.household().taxes().get(ALEX).nominal();
        var estate = response.summary().estates().getFirst().nominal();

        assertThat(holdco2026.paidUpCapitalReturned()).isEqualTo(Money.of(100_000));
        // $100,000 s. 84(3) deemed dividend from the full redemption + $450.00 ordinary dividend drawn at death
        // (2026-12-31) to settle Ontario Health Premium ($450.00 total tax after the $75,000 allowable capital loss).
        assertThat(holdco2026.dividendsPaid().toPeople().nonEligible()).isEqualTo(Money.of(100_450));
        assertThat(alexTax.totalTax()).isEqualTo(Money.of(450));
        assertThat(alexTax.income().sharesGainOrLoss()).isEqualTo(Money.of(-150_000));
        // Because 2026 is Alex's year of death, s. 111(2) lets the $75,000 allowable capital loss deduct directly on
        // T1 line 25300 against the taxable dividends, leaving nil net capital loss unused and only $450.00 OHP tax.
        assertThat(alexTax.findNetCapitalLossDeduction()).contains(Money.of(75_000));
        assertThat(alexTax.netCapitalLosses()).isEmpty();
        assertThat(estate.shares()).isEqualTo(Money.ZERO);
        assertThat(estate.sharesGain()).isEqualTo(Money.ZERO);
    }

    /**
     * In a mixed freeze with non-nominal PUC ($200,000 PUC on $2,000,000 freeze, $50,000 annual redemption limit, minor
     * child holding new common shares), an $80,000 cash draw returns $5,000 PUC tax-free ($200k × $50k / $2M), pays a
     * $45,000 s. 84(3) deemed dividend, and pays $30,000 ordinary dividends; only the ordinary dividends grossed up
     * ($34,500) offset s. 74.4(2) deemed interest ($2,000,000 × 3% × 364/365 = $59,835.62 → $25,335.62 deemed interest).
     */
    @Test
    void excludesDeemedDividendAndReturnedPucFromSection74Sub4OffsetInMixedFreeze() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 62
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2018-01-01"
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
                        "id": "living",
                        "name": "Living",
                        "amount": {"_type": "FIXED", "value": 80000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"}
                      }
                    ]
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
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON", "paidUpCapital": 200000}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "tosiExcluded": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 200000}
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {"_type": "DATE", "date": "2026-01-01"},
                        "shareholders": [
                          {"holderId": "kid", "shares": 100, "adjustedCostBase": 100}
                        ],
                        "value": 2000000
                      },
                      "freezePayouts": {"_type": "WASTING", "redeemUpTo": 50000, "keepFrozen": 1800000},
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 2000000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"}
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var holdco2026 = year2026.corporations().get(HOLDCO).nominal();
        Money deemedInterest = year2026.household().deemedInterest().nominal().get(ALEX);

        assertThat(holdco2026.paidUpCapitalReturned()).isEqualTo(Money.of(5_000));
        assertThat(holdco2026.dividendsPaid().toPeople().nonEligible()).isEqualTo(Money.of(75_000));
        assertThat(deemedInterest).isEqualTo(Money.of("25335.62"));
    }

    /**
     * With $200,000 PUC and $200,000 ACB on $500,000 frozen shares (40% tax-free PUC per dollar redeemed), an income
     * top-up targeting $46,000 taxable income draws ~$66,666.67 cash from HoldCo ($26,666.67 tax-free PUC +
     * $40,000.00 non-eligible deemed dividend grossed up at 1.15x = $46,000.00 taxable income), rather than stopping
     * at $40,000 cash.
     */
    @Test
    void fillsIncomeFloorAccountingForTaxFreePaidUpCapitalOnRedemption() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 61
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "1995-01-01"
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
                    "expenses": []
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
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON", "paidUpCapital": 200000}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "tosiExcluded": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 200000}
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {"_type": "DATE", "date": "2026-01-01"},
                        "shareholders": [
                          {"holderId": "kid", "shares": 100, "adjustedCostBase": 100}
                        ],
                        "value": 500000
                      },
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 600000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"}
                    ],
                    "incomeTargets": [
                      {
                        "id": "fill",
                        "personId": "p1",
                        "floor": {"_type": "FIXED", "value": 46000},
                        "sources": [
                          {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"}
                        ]
                      }
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var holdco2026 = year2026.corporations().get(HOLDCO).nominal();
        var alexTax = year2026.household().taxes().get(ALEX).nominal();

        assertThat(alexTax.taxableIncome()).isEqualTo(Money.of(46_000));
        assertThat(holdco2026.dividendsPaid().toPeople().nonEligible()).isEqualTo(Money.of(40_000));
        assertThat(holdco2026.paidUpCapitalReturned()).isEqualTo(Money.of("26666.67"));
    }

    /**
     * Dividends paid on a separate non-frozen class ({@code preferred}) of a corporation with an active wasting freeze
     * stay ordinary dividends and do not redeem {@code FROZEN} shares or consume freeze room / paid-up capital. When
     * {@code Alex} later draws on {@code FROZEN}, the full room and PUC remain intact.
     */
    @Test
    void nonFrozenClassDividendsOnFrozenCorporationDoNotConsumeFreezeRoomOrPuc() {
        var sam = PersonId.of("p2");
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 68
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 68
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "1995-01-01"
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["p1", "p2"]}
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "incomes": [
                    {
                      "id": "alex-pension",
                      "name": "Pension",
                      "_type": "OTHER",
                      "personId": "p1",
                      "amount": {"_type": "FIXED", "value": 200000},
                      "frequency": "YEARLY",
                      "starts": {"_type": "DATE", "date": "2026-01-01"}
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": []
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
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON", "paidUpCapital": 200000},
                        {"id": "preferred", "_type": "PREFERRED", "paidUpCapital": 200000, "redemptionValue": 200000}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "tosiExcluded": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 200000}
                          ]
                        },
                        {
                          "holderId": "p2",
                          "tosiExcluded": true,
                          "holdings": [
                            {"shareClassId": "preferred", "shares": 100, "adjustedCostBase": 200000}
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {"_type": "DATE", "date": "2026-01-01"},
                        "shareholders": [
                          {"holderId": "kid", "shares": 100, "adjustedCostBase": 100}
                        ],
                        "value": 500000
                      },
                      "freezePayouts": {"_type": "WASTING", "redeemUpTo": 100000},
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 800000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"}
                    ],
                    "incomeTargets": [
                      {
                        "id": "sam-fill",
                        "personId": "p2",
                        "floor": {"_type": "FIXED", "value": 46000},
                        "sources": [
                          {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"}
                        ]
                      }
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var holdco2026 = year2026.corporations().get(HOLDCO).nominal();
        var samDivs2026 = year2026.household().dividends().get(sam).nominal().byType();

        // Sam's fill pays $40,000 ordinary non-eligible dividend on the non-frozen preferred class ($46,000 gross-up);
        // no PUC is returned and Alex's $500,000 frozen value stays completely unredeemed.
        assertThat(samDivs2026.nonEligible()).isEqualTo(Money.of(40_000));
        assertThat(holdco2026.paidUpCapitalReturned()).isEqualTo(Money.ZERO);
        assertThat(holdco2026.freeze().redeemed()).isEqualTo(Money.ZERO);
        assertThat(holdco2026.freeze().remaining()).isEqualTo(Money.of(500_000));
    }

    /**
     * When opening corporate assets ($100,000) equal the partial redemption ($100,000) so {@code year - 1} net assets
     * minus {@code redeemedCashThisYear} would be zero, current-year business earnings ($500,000/yr accrued before
     * June 15) keep live post-redemption net assets positive on redemption day so the s. 40(3.6)(b) denied-loss ACB bump
     * ($30,000) still applies to remaining frozen shares.
     */
    @Test
    void appliesSection40Sub36BumpWhenCurrentYearEarningsFundRedemption() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 61
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "1995-01-01"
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
                        "id": "living",
                        "name": "Living",
                        "amount": {"_type": "FIXED", "value": 100000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-15"}
                      }
                    ]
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
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON", "paidUpCapital": 100000}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "tosiExcluded": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 250000}
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {"_type": "DATE", "date": "2026-01-01"},
                        "shareholders": [
                          {"holderId": "kid", "shares": 10, "adjustedCostBase": 100}
                        ],
                        "value": 500000
                      },
                      "businessIncome": {
                        "amount": {"_type": "FIXED", "value": 500000},
                        "starts": {"_type": "DATE", "date": "2026-01-01"},
                        "ends": {"_type": "DATE", "date": "2026-12-31"}
                      },
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 100000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"}
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var holdco2026 = year2026.corporations().get(HOLDCO).nominal();
        var alexTax = year2026.household().taxes().get(ALEX).nominal();
        var estate = response.summary().estates().getFirst().nominal();

        // $100,000 redemption yields $20,000 PUC against $50,000 prorated ACB (-$30,000 loss). Current-year earnings
        // keep live post-redemption assets positive on June 15 even though opening cash ($100,000) equals the payout,
        // so s. 40(3.6)(a) denies the loss and s. 40(3.6)(b) bumps remaining ACB from $200,000 to $230,000. After 2027
        // tax settlement ($16,000.35 redemption with $3,200.07 PUC and -$6,000.13 also denied/bumped), death leaves
        // $383,999.65 shares with $226,799.93 ACB = $157,199.72 gain.
        assertThat(holdco2026.freeze().redeemed()).isEqualTo(Money.of(100_000));
        assertThat(holdco2026.paidUpCapitalReturned()).isEqualTo(Money.of(20_000));
        assertThat(alexTax.income().sharesGainOrLoss()).isEqualTo(Money.ZERO);
        assertThat(estate.shares()).isEqualTo(Money.of("383999.65"));
        assertThat(estate.sharesGain()).isEqualTo(Money.of("157199.72"));
    }
}
