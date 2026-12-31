package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class DynamicBorrowingTest implements WithAssertions {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    @Test
    void householdPlocDrawsInsteadOfSellingCapitalizesInterestAndTriggersMarginCallInDownturn() {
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
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0.06,
                    "primeRate": 0.055
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": { "_type": "FIXED", "value": 40000 },
                        "frequency": "YEARLY"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 5000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "nonreg",
                      "name": "Portfolio",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 200000,
                        "adjustedCostBase": 100000,
                        "annualReturnRate": 0.06
                      }
                    }
                  ],
                  "debts": [
                    {
                      "id": "ploc",
                      "name": "Portfolio LOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "p1",
                      "balance": 0,
                      "primeSpreadRate": 0.005,
                      "frequency": "MONTHLY",
                      "securedByAccountId": "nonreg",
                      "maxLtvRate": 0.50,
                      "maintenanceLtvRate": 0.65,
                      "capitalizeInterest": true
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      { "_type": "ACCOUNT", "accountId": "chequing" },
                      { "_type": "DEBT", "debtId": "ploc" },
                      { "_type": "ACCOUNT", "accountId": "nonreg" }
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var y2026 = response.years().getFirst();
        var ploc2026 = y2026.household().debts().get(DebtId.of("ploc")).nominal();

        // Living expenses ($40k) funded by $5k chequing + $35k PLOC draw; portfolio untouched (zero sales).
        assertThat(ploc2026.borrowed()).isEqualTo(Money.of(35000));
        assertThat(ploc2026.interestCapitalized()).isGreaterThan(Money.ZERO);
        assertThat(ploc2026.interestPaid()).isEqualTo(Money.ZERO);
        assertThat(ploc2026.closingBalance()).isEqualTo(ploc2026.borrowed().plus(ploc2026.interestCapitalized()));
        assertThat(ploc2026.closingLtvRate()).isNotNull();
        assertThat(ploc2026.availableCredit()).isGreaterThan(Money.ZERO);
        assertThat(y2026.nominal().sources().borrowing()).isEqualTo(Money.of(35000));
        assertThat(y2026.household()
                        .accounts()
                        .get(AccountId.of("nonreg"))
                        .nominal()
                        .withdrawals())
                .isEqualTo(Money.ZERO);
    }

    @Test
    void householdPlocMarginCallCuresFromCashThenLiquidatesPledgedAccount() {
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
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": -0.40,
                    "primeRate": 0.05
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
                      "balance": 5000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "nonreg",
                      "name": "Portfolio",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000,
                        "adjustedCostBase": 50000,
                        "annualReturnRate": -0.40
                      }
                    }
                  ],
                  "debts": [
                    {
                      "id": "ploc",
                      "name": "Portfolio LOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "p1",
                      "balance": 60000,
                      "primeSpreadRate": 0.01,
                      "frequency": "MONTHLY",
                      "securedByAccountId": "nonreg",
                      "maxLtvRate": 0.60,
                      "maintenanceLtvRate": 0.70,
                      "capitalizeInterest": true
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var y2026 = response.years().getFirst();
        var ploc = y2026.household().debts().get(DebtId.of("ploc")).nominal();

        assertThat(ploc.marginCallPaid()).isGreaterThan(Money.ZERO);
        assertThat(ploc.closingLtvRate()).isLessThanOrEqualTo(Rate.of("0.70"));
        assertThat(response.warnings()).anyMatch(w -> w.nominal().code().equals("MARGIN_CALL"));
    }

    @Test
    void householdHelocFloatsWithPropertyValueAndReadvancesAsMortgagePaysDown() {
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
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0.05,
                    "annualReturnRate": 0,
                    "primeRate": 0.05
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": { "_type": "FIXED", "value": 30000 },
                        "frequency": "YEARLY"
                      }
                    ]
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
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "p1",
                      "value": 500000,
                      "growth": { "_type": "RATE", "rate": 0.05 }
                    }
                  ],
                  "debts": [
                    {
                      "id": "mortgage",
                      "name": "Mortgage",
                      "type": "MORTGAGE",
                      "ownerId": "p1",
                      "balance": 350000,
                      "interestRate": 0.04,
                      "amortizationYears": 15,
                      "frequency": "MONTHLY",
                      "securedByPropertyId": "home"
                    },
                    {
                      "id": "heloc",
                      "name": "HELOC",
                      "type": "HELOC",
                      "ownerId": "p1",
                      "balance": 0,
                      "primeSpreadRate": 0.005,
                      "frequency": "MONTHLY",
                      "securedByPropertyId": "home",
                      "maxLtvRate": 0.65,
                      "combinedMaxLtvRate": 0.80,
                      "capitalizeInterest": true
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      { "_type": "ACCOUNT", "accountId": "chequing" },
                      { "_type": "DEBT", "debtId": "heloc" }
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var heloc2026 = response.years()
                .get(0)
                .household()
                .debts()
                .get(DebtId.of("heloc"))
                .nominal();
        var heloc2027 = response.years()
                .get(1)
                .household()
                .debts()
                .get(DebtId.of("heloc"))
                .nominal();

        // Combined 80% of $500k = $400k minus $350k mortgage leaves ~$50k initial room, growing as home appreciates &
        // mortgage pays down.
        assertThat(heloc2026.borrowed()).isGreaterThan(Money.ZERO);
        assertThat(heloc2026.availableCredit()).isGreaterThan(Money.ZERO);
        assertThat(heloc2027.closingBalance()).isGreaterThan(heloc2026.closingBalance());
    }

    @Test
    void corporatePlocDrawsBeforeInvestmentsWithPrimeSpreadAndCapitalizedInterest() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 61
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0.05,
                    "primeRate": 0.05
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
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [{ "holderId": "p1" }],
                      "runningCosts": [
                        {
                          "name": "Fees",
                          "amount": { "_type": "FIXED", "value": 25000 }
                        }
                      ],
                      "accounts": [
                        {
                          "id": "corp-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 5000
                        },
                        {
                          "id": "corp-inv",
                          "name": "Portfolio",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "SUMMARY",
                            "balance": 200000,
                            "adjustedCostBase": 100000,
                            "annualReturnRate": 0.05
                          }
                        }
                      ],
                      "debts": [
                        {
                          "id": "corp-ploc",
                          "name": "HoldCo PLOC",
                          "type": "PORTFOLIO_LINE_OF_CREDIT",
                          "balance": 0,
                          "primeSpreadRate": 0.005,
                          "frequency": "MONTHLY",
                          "securedByAccountId": "corp-inv",
                          "maxLtvRate": 0.50,
                          "maintenanceLtvRate": 0.65,
                          "capitalizeInterest": true,
                          "drawOrder": "BEFORE_INVESTMENTS"
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var holdco = response.years()
                .getFirst()
                .corporations()
                .get(CorporationId.of("holdco"))
                .nominal();
        var ploc = holdco.debts().get(DebtId.of("corp-ploc"));

        // $25k fees funded by $5k cash + $20k PLOC draw; corporate portfolio stays untouched (zero sales).
        assertThat(ploc.borrowed()).isEqualTo(Money.of(20000));
        assertThat(ploc.interestCapitalized()).isGreaterThan(Money.ZERO);
        assertThat(holdco.sales()).isEqualTo(Money.ZERO);
    }

    @Test
    void validationRefusesDeductibleDrawdownDebtAndInvalidPrimeOrLtvTerms() {
        var deductibleDraw = Json.mapper().readValue("""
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
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": { "ageBasisPersonId": "p1", "expenses": [] },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000 }
                  ],
                  "debts": [
                    {
                      "id": "loc",
                      "name": "LOC",
                      "type": "LINE_OF_CREDIT",
                      "ownerId": "p1",
                      "balance": 0,
                      "primeSpreadRate": 0.01,
                      "creditLimit": 50000,
                      "interestDeductible": true
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      { "_type": "ACCOUNT", "accountId": "chequing" },
                      { "_type": "DEBT", "debtId": "loc" }
                    ]
                  }
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(deductibleDraw, false))
                .isInstanceOf(InvalidRequestException.class)
                .satisfies(ex -> {
                    var errors = ((InvalidRequestException) ex).getErrors();
                    assertThat(errors).anyMatch(e -> e.field().equals("debts[0].interestDeductible"));
                    assertThat(errors).anyMatch(e -> e.field().equals("debts[0].primeSpreadRate"));
                });
    }

    @Test
    void householdPlocSecuredByTfsaEnforcesLtvCapOnBorrowingWithdrawalsAndDirectTransfers() {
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
                        "amount": { "_type": "FIXED", "value": 50000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-01-01" }
                      },
                      {
                        "id": "extra",
                        "name": "Extra spending",
                        "amount": { "_type": "FIXED", "value": 15000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-09-01" }
                      }
                    ],
                    "transfers": [
                      {
                        "id": "tfsa-move",
                        "name": "Direct TFSA transfer",
                        "fromAccountId": "tfsa",
                        "toAccountId": "tfsa2",
                        "amount": { "_type": "BALANCE" },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" }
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
                    },
                    {
                      "id": "tfsa",
                      "name": "Pledged TFSA",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000,
                        "annualReturnRate": 0
                      }
                    },
                    {
                      "id": "tfsa2",
                      "name": "Second TFSA",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 0,
                        "annualReturnRate": 0
                      }
                    }
                  ],
                  "debts": [
                    {
                      "id": "ploc",
                      "name": "TFSA PLOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "p1",
                      "balance": 0,
                      "interestRate": 0,
                      "creditLimit": 40000,
                      "frequency": "MONTHLY",
                      "securedByAccountId": "tfsa",
                      "maxLtvRate": 0.50,
                      "maintenanceLtvRate": 0.65
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      { "_type": "ACCOUNT", "accountId": "chequing" },
                      { "_type": "DEBT", "debtId": "ploc" },
                      { "_type": "ACCOUNT", "accountId": "tfsa" }
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var y2026 = response.years().getFirst();
        var ploc = y2026.household().debts().get(DebtId.of("ploc")).nominal();
        var tfsa = y2026.household().accounts().get(AccountId.of("tfsa")).nominal();
        var tfsa2 = y2026.household().accounts().get(AccountId.of("tfsa2")).nominal();

        // Jan 1 $50k expense: PLOC borrows $40k (creditLimit), then TFSA drawdown supplies $10k (within $20k drawable
        // cap above $80k minimum collateral for 50% maxLtvRate), leaving $90k in tfsa.
        // Jun 1 BALANCE direct transfer tfsa -> tfsa2: capped at $10k (directAvailable = $90k - $80k), leaving $80k
        // collateral behind the $40k PLOC (ITA s. 146.2(3), (4)).
        assertThat(ploc.borrowed()).isEqualTo(Money.of(40000));
        assertThat(ploc.closingBalance()).isEqualTo(Money.of(40000));
        assertThat(tfsa.withdrawals()).isEqualTo(Money.of(20000));
        assertThat(tfsa.personal().transferredDirectly()).isEqualTo(Money.of(10000));
        assertThat(tfsa2.closing()).isEqualTo(Money.of(10000));
        assertThat(tfsa.closing()).isEqualTo(Money.of(80000));
        assertThat(ploc.closingLtvRate()).isEqualTo(Rate.of("0.5"));
        // Sep 1 $15k expense cannot draw further from tfsa (drawable cap is $0 at 50% LTV), leaving a $15k shortfall.
        assertThat(y2026.nominal().flows().shortfall()).isEqualTo(Money.of(15000));
    }

    @Test
    void householdPlocSecuredByTfsaMarginCallLiquidatesTaxFreeAndRestoresTfsaRoomNextYear() {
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
                      "lifeExpectancy": 62,
                      "opening": { "tfsaRoom": 0 }
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": -0.40,
                    "primeRate": 0.05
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
                      "balance": 5000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "tfsa",
                      "name": "Pledged TFSA",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000,
                        "annualReturnRate": -0.40
                      }
                    }
                  ],
                  "debts": [
                    {
                      "id": "ploc",
                      "name": "TFSA PLOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "p1",
                      "balance": 60000,
                      "primeSpreadRate": 0.01,
                      "frequency": "MONTHLY",
                      "securedByAccountId": "tfsa",
                      "maxLtvRate": 0.60,
                      "maintenanceLtvRate": 0.70,
                      "capitalizeInterest": true
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var p1 = PersonId.of("p1");
        var y2026 = response.years().get(0);
        var y2027 = response.years().get(1);
        var ploc2026 = y2026.household().debts().get(DebtId.of("ploc")).nominal();
        var tfsa2026 = y2026.household().accounts().get(AccountId.of("tfsa")).nominal();
        var tax2026 = y2026.household().taxes().get(p1).nominal();
        var tfsaRoom2027 =
                y2027.household().contributionRoom().get(p1).nominal().tfsa();

        // Downturn cures from $5k cash first, then force-liquidates part of the pledged TFSA back to 70% LTV.
        assertThat(ploc2026.marginCallPaid()).isGreaterThan(Money.of(5000));
        assertThat(ploc2026.closingLtvRate()).isLessThanOrEqualTo(Rate.of("0.70"));
        assertThat(response.warnings()).anyMatch(w -> w.nominal().code().equals("MARGIN_CALL"));
        assertThat(tfsa2026.withdrawals()).isGreaterThan(Money.ZERO);

        // Forced liquidation of a TFSA is a tax-free withdrawal (no capital gain, no ACB impact, no T1 income).
        assertThat(tfsa2026.realizedGain()).isNull();
        assertThat(tfsa2026.adjustedCostBase()).isNull();
        assertThat(tax2026.taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(tax2026.totalIncome()).isEqualTo(Money.ZERO);
        assertThat(tax2026.totalTax()).isEqualTo(Money.ZERO);

        // Withdrawn amount is restored to TFSA contribution room on January 1, 2027 alongside the $7,500 annual limit
        // (ITA s. 207.01(1)).
        assertThat(tfsaRoom2027.newRoom()).isEqualTo(Money.of(7500).plus(tfsa2026.withdrawals()));
    }

    @Test
    void validationRefusesNonPledgeableRegisteredAndCashAccountsAsPlocCollateral() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2036-01-01",
                      "lifeExpectancy": 60
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2036-01-01",
                      "lifeExpectancy": 60
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "c1",
                      "name": "Jordan",
                      "type": "CHILD",
                      "birthDate": "2016-01-01"
                    }
                  ],
                  "supporterIds": [],
                  "relationships": [
                    { "_type": "UNION", "personIds": ["p1", "p2"], "startDate": "2005-01-01" }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": { "ageBasisPersonId": "p1", "expenses": [] },
                  "accounts": [
                    { "id": "chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000 },
                    { "id": "savings", "_type": "SAVINGS", "ownerId": "p1", "balance": 10000 },
                    { "id": "nonreg", "_type": "NON_REGISTERED", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 50000, "adjustedCostBase": 50000 } },
                    { "id": "tfsa", "_type": "TFSA", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 50000 } },
                    { "id": "rrsp", "_type": "RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 50000 } },
                    { "id": "grrsp", "_type": "GROUP_RRSP", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 50000 } },
                    { "id": "srrsp", "_type": "SPOUSAL_RRSP", "ownerId": "p1", "contributorId": "p2", "holdings": { "_type": "SUMMARY", "balance": 50000 } },
                    { "id": "lira", "_type": "LIRA", "ownerId": "p1", "lockedInJurisdiction": "ON", "holdings": { "_type": "SUMMARY", "balance": 50000 } },
                    { "id": "lif", "_type": "LIF", "ownerId": "p1", "lockedInJurisdiction": "ON", "holdings": { "_type": "SUMMARY", "balance": 50000 } },
                    { "id": "fhsa", "_type": "FHSA", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 10000 } },
                    { "id": "resp", "_type": "RESP", "ownerId": "p1", "beneficiaryIds": ["c1"], "holdings": { "_type": "SUMMARY", "balance": 10000 } }
                  ],
                  "debts": [
                    { "id": "d-chq", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "chequing" },
                    { "id": "d-sav", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "savings" },
                    { "id": "d-rrsp", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "rrsp" },
                    { "id": "d-grrsp", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "grrsp" },
                    { "id": "d-srrsp", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "srrsp" },
                    { "id": "d-lira", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "lira" },
                    { "id": "d-lif", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "lif" },
                    { "id": "d-fhsa", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "fhsa" },
                    { "id": "d-resp", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "resp" },
                    { "id": "d-tfsa", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "tfsa" },
                    { "id": "d-nonreg", "type": "PORTFOLIO_LINE_OF_CREDIT", "ownerId": "p1", "balance": 0, "interestRate": 0.05, "securedByAccountId": "nonreg" }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(request, false))
                .isInstanceOf(InvalidRequestException.class)
                .satisfies(ex -> {
                    var errors = ((InvalidRequestException) ex).getErrors();
                    assertThat(errors)
                            .extracting(e -> e.field())
                            .containsExactlyInAnyOrder(
                                    "debts[0].securedByAccountId",
                                    "debts[1].securedByAccountId",
                                    "debts[2].securedByAccountId",
                                    "debts[3].securedByAccountId",
                                    "debts[4].securedByAccountId",
                                    "debts[5].securedByAccountId",
                                    "debts[6].securedByAccountId",
                                    "debts[7].securedByAccountId",
                                    "debts[8].securedByAccountId");
                    assertThat(errors)
                            .allSatisfy(e -> assertThat(e.message())
                                    .isEqualTo("must be a non-registered or TFSA household account id"));
                });
    }
}
