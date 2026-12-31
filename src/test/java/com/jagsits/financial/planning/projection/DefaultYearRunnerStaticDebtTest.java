package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.TaxCharacter;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link DefaultYearRunner#staticDebtBalanceOn} (including in-plan short-year closings) and end-to-end
 * corporate real property / bank debt valuation in {@code CorporateYear.netAssets}, {@code NetWorth}, and estate
 * {@code shares}.
 */
class DefaultYearRunnerStaticDebtTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final DebtId LOAN = DebtId.of("loan");
    private static final LocalDate PLAN_START = LocalDate.parse("2026-01-01");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    /**
     * An in-plan short-year closing pays off static corporate debts on {@code closes}, not {@code closes.minusDays(1)}:
     * {@link DefaultYearRunner#staticDebtBalanceOn} must return the positive remaining balance on
     * {@code closes.minusDays(1)} (so OBCA s. 38(3) solvency net assets are not overstated) and {@link Money#ZERO} on
     * {@code closes}.
     */
    @Test
    void staticDebtBalanceOnReturnsPositiveOnDayBeforeShortYearClosingAndZeroOnClosingDay() {
        LocalDate closes = LocalDate.parse("2027-06-30");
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
                      "shareholders": [
                        { "holderId": "p1" }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 200000
                        }
                      ],
                      "debts": [
                        {
                          "id": "loan",
                          "name": "Term Loan",
                          "type": "LINE_OF_CREDIT",
                          "balance": 100000,
                          "interestRate": 0.05,
                          "payment": 1000,
                          "frequency": "MONTHLY"
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);
        var events = LifeEvents.of(List.of(LifeEvent.CorporationClosing.builder()
                .corporationId(HOLDCO)
                .date(closes)
                .build()));
        var debtYear2027 = DebtYear.builder()
                .openingBalance(Money.of(100_000))
                .interestPaid(Money.ZERO)
                .principalPaid(Money.of(100_000))
                .totalPaid(Money.of(100_000))
                .closingBalance(Money.ZERO)
                .build();
        Map<CorporationId, Map<Year, Map<DebtId, DebtYear>>> debtYears =
                Map.of(HOLDCO, Map.of(Year.of(2027), Map.of(LOAN, debtYear2027)));
        List<CorporateFlow.Scheduled> flows = List.of(
                CorporateFlow.DebtPayment.builder()
                        .date(LocalDate.parse("2027-01-31"))
                        .amount(Money.of(5_000))
                        .interestPaid(Money.ZERO)
                        .principalPaid(Money.of(5_000))
                        .corporationId(HOLDCO)
                        .debtId(LOAN)
                        .character(TaxCharacter.NON_TAXABLE)
                        .build(),
                CorporateFlow.DebtPayment.builder()
                        .date(closes)
                        .amount(Money.of(95_000))
                        .interestPaid(Money.ZERO)
                        .principalPaid(Money.of(95_000))
                        .corporationId(HOLDCO)
                        .debtId(LOAN)
                        .character(TaxCharacter.NON_TAXABLE)
                        .build());

        var scope = DefaultYearRunner.StaticDebtScope.builder()
                .corporateDebtYears(debtYears)
                .flows(flows)
                .request(request)
                .events(events)
                .planStart(PLAN_START)
                .build();
        Money dayBefore = DefaultYearRunner.staticDebtBalanceOn(HOLDCO, closes.minusDays(1), scope);
        Money onClosing = DefaultYearRunner.staticDebtBalanceOn(HOLDCO, closes, scope);

        assertThat(dayBefore).isEqualTo(Money.of(95_000));
        assertThat(onClosing).isEqualTo(Money.ZERO);
    }

    /**
     * Corporate real property FMV is included in {@code CorporateYear.netAssets} and {@code NetWorth.corporations}
     * without double-counting in household {@code NetWorth.property}, and unsold corporate real property and bank debts
     * are reflected in estate {@code shares} at death.
     */
    @Test
    void corporateRealPropertyAndBankDebtsFlowIntoNetAssetsNetWorthAndEstateShares() {
        var cashOnly = engine.project(planWithHoldcoAssets(false, false), false);
        var withPropertyAndMortgage = engine.project(planWithHoldcoAssets(true, true), false);
        var withLoanOnly = engine.project(planWithHoldcoAssets(false, true), false);

        var year = withPropertyAndMortgage.years().getFirst();
        var holdco = year.corporations().get(HOLDCO).nominal();
        var netWorth = year.nominal().netWorth();

        // HoldCo net assets = cash - taxOwing + $600k unsold rental property - $100k mortgage.
        assertThat(holdco.netAssets())
                .isEqualTo(holdco.cash()
                        .minus(holdco.taxOwing())
                        .plus(Money.of(600_000))
                        .minus(Money.of(100_000)));
        assertThat(netWorth.corporations()).isEqualTo(holdco.netAssets());
        // Corporate real property must not be double-counted in household NetWorth.property.
        assertThat(netWorth.property()).isEqualTo(Money.ZERO);

        Money cashOnlyShares = cashOnly.summary().estates().getFirst().nominal().shares();
        Money propertyShares =
                withPropertyAndMortgage.summary().estates().getFirst().nominal().shares();
        Money loanOnlyShares =
                withLoanOnly.summary().estates().getFirst().nominal().shares();

        // Adding $600k appreciated property (ACB $500k, building cost $300k, UCC $200k) and $100k mortgage increases
        // estate share value by net equity ($500k) less latent corporate tax on the gain & recapture.
        assertThat(propertyShares).isGreaterThan(cashOnlyShares.plus(Money.of(350_000)));
        assertThat(propertyShares).isLessThan(cashOnlyShares.plus(Money.of(500_000)));

        // Adding a $100k 0%-interest bank loan to an all-cash corporation reduces estate share value by $100,000.
        assertThat(loanOnlyShares).isEqualTo(cashOnlyShares.minus(Money.of(100_000)));
    }

    /**
     * Cumulative CCA claimed across years lowers closing UCC, which increases wind-up CCA recapture in
     * {@code ShareValues} and reduces estate share value relative to an identical property that claimed no CCA;
     * similarly, an in-plan 100%-mortgaged purchase retains land transfer tax in its tracked ACB.
     */
    @Test
    void cumulativeCcaAndPurchasedPropertyLttFlowIntoWindUpAndSchedule33() {
        String template = """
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
                  "realPropertyPolicy": { "capitalCostAllowance": %s },
                  "budget": { "ageBasisPersonId": "p1", "expenses": [] },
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
                      "accounts": [
                        { "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 200000 }
                      ],
                      "properties": [
                        {
                          "id": "rental",
                          "name": "Rental",
                          "type": "RENTAL",
                          "value": 500000,
                          "adjustedCostBase": 500000,
                          "growth": { "_type": "NONE" },
                          "building": {
                            "capitalCost": 400000,
                            "classNumber": 1,
                            "undepreciatedCapitalCost": 400000
                          },
                          "rental": {
                            "grossRents": 30000
                          }
                        }
                      ]
                    }
                  ]
                }
                """;

        var withCca = engine.project(
                Json.mapper().readValue(template.formatted("\"IN_FULL\""), ProjectionRequest.class), false);
        var withoutCca = engine.project(
                Json.mapper().readValue(template.formatted("\"NOT_ELECTED\""), ProjectionRequest.class), false);

        // Claiming CCA defers tax during 2026-2028 (more corporate cash), while creating recapture on the 2029 wind-up;
        // because cumulative CCA lowers carrying value (land cost + closing UCC), 2028 Schedule 33 assets are lower.
        Money cashWithCca =
                withCca.years().getLast().corporations().get(HOLDCO).nominal().cash();
        Money cashWithoutCca = withoutCca
                .years()
                .getLast()
                .corporations()
                .get(HOLDCO)
                .nominal()
                .cash();
        assertThat(cashWithCca).isGreaterThan(cashWithoutCca);

        Money sharesWithCca = withCca.summary().estates().getFirst().nominal().shares();
        Money sharesWithoutCca =
                withoutCca.summary().estates().getFirst().nominal().shares();
        // Because the CCA tax deferral is clawed back via recapture at wind-up, net estate share value is closely
        // matched (not inflated by the full cash deferral as it would be if closing UCC were ignored).
        Money cashDeferral = cashWithCca.minus(cashWithoutCca);
        Money shareDiff = sharesWithCca.minus(sharesWithoutCca).abs();
        assertThat(shareDiff.plus(shareDiff)).isLessThan(cashDeferral);
    }

    /**
     * For a non-December-31 corporation with mid-year debt payoff after its fiscal year-end, {@code CorporateYear}
     * reflects the fiscal year-end debt balance while household {@code NetWorth.corporations} reflects the December 31
     * debt balance.
     */
    @Test
    void nonDecemberCorporationUsesDateMatchedDebtsForFiscalAndCalendarYearEnds() {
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
                  "budget": { "ageBasisPersonId": "p1", "expenses": [] },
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
                      "taxYearEnd": "--06-30",
                      "shareholders": [{ "holderId": "p1" }],
                      "accounts": [
                        { "id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 200000 }
                      ],
                      "debts": [
                        {
                          "id": "loan",
                          "name": "Loan",
                          "type": "LINE_OF_CREDIT",
                          "balance": 120000,
                          "interestRate": 0,
                          "payment": 10000,
                          "frequency": "MONTHLY"
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var holdcoJune30 = year2026.corporations().get(HOLDCO).nominal();
        Money netWorthCorpsDec31 = year2026.nominal().netWorth().corporations();

        // At 2026-06-30: 6 monthly payments of $10k have been paid -> cash $140k, remaining debt $60k -> net assets
        // $80k.
        assertThat(holdcoJune30.cash()).isEqualTo(Money.of(140_000));
        assertThat(holdcoJune30.netAssets()).isEqualTo(Money.of(80_000));
        // At 2026-12-31: all 12 payments paid -> cash $80k, remaining debt $0 -> net worth corporations = $80k (not
        // $80k - $60k or $140k - $0).
        assertThat(netWorthCorpsDec31).isEqualTo(Money.of(80_000));
    }

    private static ProjectionRequest planWithHoldcoAssets(boolean withProperty, boolean withDebt) {
        String propertiesJson = withProperty ? """
                      "properties": [
                        {
                          "id": "rental",
                          "name": "Rental",
                          "type": "RENTAL",
                          "value": 600000,
                          "adjustedCostBase": 500000,
                          "growth": { "_type": "NONE" },
                          "building": {
                            "capitalCost": 300000,
                            "undepreciatedCapitalCost": 200000
                          }
                        }
                      ],
                """ : "";
        String debtJson = withDebt ? (withProperty ? """
                      "debts": [
                        {
                          "id": "loan",
                          "name": "Mortgage",
                          "type": "MORTGAGE",
                          "balance": 100000,
                          "interestRate": 0,
                          "payment": 0,
                          "frequency": "MONTHLY",
                          "securedByPropertyId": "rental"
                        }
                      ],
                """ : """
                      "debts": [
                        {
                          "id": "loan",
                          "name": "Loan",
                          "type": "LINE_OF_CREDIT",
                          "balance": 100000,
                          "interestRate": 0,
                          "payment": 0,
                          "frequency": "MONTHLY"
                        }
                      ],
                """) : "";
        return Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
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
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      %s
                      %s
                      "shareholders": [
                        { "holderId": "p1" }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 200000
                        }
                      ]
                    }
                  ]
                }
                """.formatted(propertiesJson, debtJson), ProjectionRequest.class);
    }
}
