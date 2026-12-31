package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.corporate.tax.BalanceSheet;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.T2Schedule33;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.PersonsExcludedDividends;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class CorporateBalancesTest implements WithAssertions {

    private static final LocalDate START = LocalDate.parse("2026-01-01");
    private static final PersonId ALEX = PersonId.of("alex");
    private static final Assumptions ZERO_ASSUMPTIONS = Assumptions.builder()
            .inflationRate(Rate.ZERO)
            .wageGrowthRate(Rate.ZERO)
            .shelterRate(Rate.ZERO)
            .indexationRate(Rate.ZERO)
            .build();
    private static final FundingDividendPools NO_POOLS = new FundingDividendPools() {
        @Override
        public List<List<DividendPool>> of(CorporationId corporationId, Year year) {
            return List.of();
        }

        @Override
        public List<List<DividendPool>> topUps(CorporationId corporationId) {
            return List.of();
        }
    };

    /**
     * A bank debt's principal repaid comes off loans and advances (Schedule 33 line 108, s. 181.2(3)(c)), not the
     * retained earnings: the $20,000 repaid out of cash lowers the net assets the retained earnings move by, which leave
     * the debt out, so it's added back. A $100,000 debt on line 108 and $50,000 of retained earnings at the start; the
     * year repays $20,000 and earns nothing: line 108 $80,000, retained earnings still $50,000, capital $130,000 either
     * way (both lines add to it, s. 181.2(3)(a), (c)).
     */
    @Test
    void aBankDebtsRepaymentComesOffLoansAndAdvances() {
        var start = BalanceSheet.builder()
                .loansAndAdvances(Money.of(100_000))
                .build()
                .retaining(Money.of(50_000));
        var balances = CorporateBalances.builder()
                .cash(Money.of(30_000))
                .value(Money.ZERO)
                .costBase(Money.ZERO)
                .opening(Opening.builder().build())
                .precedingYear(true)
                .remittancesDue(new TreeMap<>())
                .taxInstalmentsDue(new TreeMap<>())
                .payrollTaxOwing(Money.ZERO)
                .salariesOwing(Money.ZERO)
                .shareholderLoans(Money.ZERO)
                .dueFromShareholders(Money.ZERO)
                .startBalanceSheet(start)
                .startNetAssets(Money.of(50_000))
                .startShareholderLoans(Money.ZERO)
                .held(AllowanceAssets.NONE)
                .startHeld(AllowanceAssets.NONE)
                .debtRepaid(Money.of(20_000))
                .build();

        var sheet = balances.balanceSheet();

        assertThat(sheet.getLoansAndAdvances()).isEqualTo(Money.of(80_000));
        assertThat(sheet.getRetainedEarnings()).isEqualTo(Money.of(50_000));
        assertThat(T2Schedule33.of(sheet).capital()).isEqualTo(Money.of(130_000));
    }

    /**
     * Buying a $500,000 corporate property with $100,000 cash and a $400,000 mortgage keeps retained earnings
     * unchanged (Assets - Liabilities = +$500k property - $100k cash - $400k mortgage = $0) and increases Schedule 33
     * line 108 (loans and advances, s. 181.2(3)(c)) by $400,000.
     */
    @Test
    void buyingRealPropertyWithCashAndMortgageKeepsRetainedEarningsAndAddsMortgageToLine108() {
        var start = BalanceSheet.builder().build().retaining(Money.of(200_000));
        var balances = CorporateBalances.builder()
                .cash(Money.of(100_000))
                .value(Money.ZERO)
                .costBase(Money.ZERO)
                .opening(Opening.builder().build())
                .precedingYear(true)
                .remittancesDue(new TreeMap<>())
                .taxInstalmentsDue(new TreeMap<>())
                .payrollTaxOwing(Money.ZERO)
                .salariesOwing(Money.ZERO)
                .shareholderLoans(Money.ZERO)
                .dueFromShareholders(Money.ZERO)
                .startBalanceSheet(start)
                .startNetAssets(Money.of(200_000))
                .startShareholderLoans(Money.ZERO)
                .held(AllowanceAssets.NONE)
                .startHeld(AllowanceAssets.NONE)
                .debtRepaid(Money.of(-400_000))
                .realPropertyCarryingValue(Money.of(500_000))
                .startRealPropertyCarryingValue(Money.ZERO)
                .build();

        var sheet = balances.balanceSheet();

        assertThat(sheet.getLoansAndAdvances()).isEqualTo(Money.of(400_000));
        assertThat(sheet.getRetainedEarnings()).isEqualTo(Money.of(200_000));
        assertThat(T2Schedule33.of(sheet).capital()).isEqualTo(Money.of(600_000));
    }

    /**
     * Selling a corporate property (carrying value $300,000: land $100,000 + building UCC $200,000) for $450,000 net
     * proceeds and paying off its $150,000 mortgage moves retained earnings by only the $150,000 book gain ($450,000 -
     * $300,000) rather than full proceeds, and clears line 108.
     */
    @Test
    void sellingRealPropertyMovesRetainedEarningsByBookGainAndClearsMortgageFromLine108() {
        var start = BalanceSheet.builder()
                .loansAndAdvances(Money.of(150_000))
                .build()
                .retaining(Money.of(200_000));
        // Opening: $50k cash + $300k property - $150k mortgage = $200k retained earnings.
        // After sale: $50k + $450k proceeds - $150k mortgage payoff = $350k cash, $0 property, $0 mortgage.
        var balances = CorporateBalances.builder()
                .cash(Money.of(350_000))
                .value(Money.ZERO)
                .costBase(Money.ZERO)
                .opening(Opening.builder().build())
                .precedingYear(true)
                .remittancesDue(new TreeMap<>())
                .taxInstalmentsDue(new TreeMap<>())
                .payrollTaxOwing(Money.ZERO)
                .salariesOwing(Money.ZERO)
                .shareholderLoans(Money.ZERO)
                .dueFromShareholders(Money.ZERO)
                .startBalanceSheet(start)
                .startNetAssets(Money.of(50_000))
                .startShareholderLoans(Money.ZERO)
                .held(AllowanceAssets.NONE)
                .startHeld(AllowanceAssets.NONE)
                .debtRepaid(Money.of(150_000))
                .realPropertyCarryingValue(Money.ZERO)
                .startRealPropertyCarryingValue(Money.of(300_000))
                .build();

        var sheet = balances.balanceSheet();

        assertThat(sheet.getLoansAndAdvances()).isEqualTo(Money.ZERO);
        assertThat(sheet.getRetainedEarnings()).isEqualTo(Money.of(350_000));
        assertThat(T2Schedule33.of(sheet).capital()).isEqualTo(Money.of(350_000));
    }

    /**
     * Opening Schedule 33 line 108 in {@link CorporationState} excludes future-dated debts ({@code advanced} on or
     * after plan start) and includes already-advanced debts; opening real property carrying value includes land ACB
     * plus building UCC for already-held properties and excludes future-acquired properties. Also verifies
     * {@link CorporationState#realPropertySummaryOn} across appreciated, mid-depreciated (denied building capital
     * loss, s. 39(1)(b)(i)), and deeply-depreciated (terminal loss, s. 20(16)) buildings.
     */
    @Test
    void openingSchedule33ExcludesFutureDebtsAndIncludesRealPropertyCarryingValue() {
        var given = Json.mapper().readValue("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "opening": {
                    "taxableCapital": 1000000
                  },
                  "accounts": [
                    { "_type": "CHEQUING", "id": "holdco-cash", "balance": 100000, "cashFlowAccount": true }
                  ],
                  "properties": [
                    {
                      "id": "held-rental",
                      "name": "Held Rental",
                      "type": "RENTAL",
                      "value": 600000,
                      "adjustedCostBase": 500000,
                      "building": {
                        "capitalCost": 300000,
                        "undepreciatedCapitalCost": 200000
                      }
                    },
                    {
                      "id": "future-rental",
                      "name": "Future Rental",
                      "type": "RENTAL",
                      "value": 400000,
                      "adjustedCostBase": 400000,
                      "acquired": { "_type": "DATE", "date": "2027-06-01" }
                    }
                  ],
                  "debts": [
                    {
                      "id": "existing-mortgage",
                      "name": "Existing Mortgage",
                      "type": "MORTGAGE",
                      "balance": 200000,
                      "interestRate": 0.05,
                      "securedByPropertyId": "held-rental"
                    },
                    {
                      "id": "future-mortgage",
                      "name": "Future Mortgage",
                      "type": "MORTGAGE",
                      "balance": 320000,
                      "interestRate": 0.05,
                      "securedByPropertyId": "future-rental",
                      "advanced": { "_type": "DATE", "date": "2027-06-01" }
                    },
                    {
                      "id": "start-day-loan",
                      "name": "Start-Day Loan",
                      "type": "LINE_OF_CREDIT",
                      "balance": 50000,
                      "interestRate": 0.06,
                      "advanced": { "_type": "DATE", "date": "2026-01-01" }
                    }
                  ]
                }
                """, Corporation.class);
        var normalized = PlanningTestUtils.corporationNormalizer()
                .normalize(given, new HashSet<>(), START, Province.ON, List.of())
                .value();
        var corp = normalized
                .withAccounts(normalized.getAccounts().stream()
                        .map(a -> PlanningTestUtils.accountNormalizer().normalize(a, ZERO_ASSUMPTIONS))
                        .toList())
                .withShareholders(
                        List.of(Corporation.Shareholder.builder().holderId(ALEX).build()));
        var alex = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1970-01-01"))
                .retirementDate(LocalDate.parse("2035-01-01"))
                .lifeExpectancy(70)
                .residences(List.of(Residence.builder()
                        .from(LocalDate.MIN)
                        .province(Province.ON)
                        .build()))
                .opening(Taxpayer.Opening.builder()
                        .undeductedRrspPremiums(Money.ZERO)
                        .build())
                .build();
        var timeline = Timeline.of(START, List.of(alex));
        var events = LifeEvents.of(timeline.peopleEvents());
        var associations =
                Associations.of(PlanningTestUtils.associationCalculator(), List.of(corp), events, List.of(ALEX));
        var marketValue = new AtomicReference<>(Money.of(750_000));
        var state = new CorporationState(
                CorporationState.Facts.builder()
                        .holders(CorporateHolders.Facts.builder()
                                .corporation(corp)
                                .holders(List.of())
                                .notAtArmsLength(Map.of())
                                .atTheDistribution(Map.of())
                                .dividendFacts(new DividendFacts(corp, associations, Shareholders.AS_ENTERED))
                                .planStart(START)
                                .passedTo(Map.of())
                                .acquiredOn(Map.of())
                                .shareholdersOnDay(Shareholders.AS_ENTERED)
                                .events(events)
                                .build())
                        .excluded(new PersonsExcludedDividends(
                                corp, associations, Shareholders.AS_ENTERED, events, START, Rate.of("0.05")))
                        .deliveries(Map.of())
                        .distributed(List.of())
                        .closingPolicies(List.of())
                        .build(),
                CorporatePolicies.builder()
                        .funding(Map.of())
                        .dividendPools(NO_POOLS)
                        .lossHarvesting(LossHarvesting.OFF)
                        .build(),
                Market.constant(ZERO_ASSUMPTIONS, Year.of(2026)),
                new TradeRecord(
                        new Affiliation() {
                            @Override
                            public Set<PartyId> of(PartyId party, Year year) {
                                return Set.of(party);
                            }

                            @Override
                            public CapitalPropertyRequest.YearAffiliations facts(
                                    Year year, Collection<PartyId> parties) {
                                return CapitalPropertyRequest.YearAffiliations.builder()
                                        .year(year)
                                        .build();
                            }

                            @Override
                            public Optional<MonthDay> findTaxYearEnd(CorporationId corporation) {
                                return Optional.empty();
                            }
                        },
                        Map.of(),
                        new RequestCache<>(PlanningTestUtils.capitalPropertyCalculator()::calculate, 100),
                        CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                                .file()
                                .getSuperficialLossPeriodDays()),
                new InterCorporateLoanBook(List.of(), timeline, events, associations, List.of(corp)),
                new CorporateDebtBook(
                        corp,
                        null,
                        CorporatePlan.NO_PROPERTY_VALUE,
                        CorporatePlan.NO_PROPERTY_ENCUMBRANCE,
                        START,
                        LocalDate.MAX,
                        events),
                (propId, _) -> propId.equals(PropertyId.of("held-rental")) ? marketValue.get() : null,
                CorporatePlan.NO_PROPERTY_BASIS,
                CorporatePlan.NO_STATIC_DEBT_BALANCE);

        // Only existing-mortgage ($200k) is on opening Schedule 33 line 108; future-mortgage ($320k) and
        // start-day-loan ($50k, advanced on startDate) are excluded.
        var openingSheet = state.balances().balanceSheet();
        assertThat(openingSheet.getLoansAndAdvances()).isEqualTo(Money.of(200_000));
        assertThat(openingSheet.getRetainedEarnings()).isEqualTo(Money.of(800_000));
        // Opening carrying value = land ACB ($500k - $300k = $200k) + building UCC ($200k) = $400k (future-rental
        // excluded).
        assertThat(state.balances().realPropertyCarryingValue()).isEqualTo(Money.of(400_000));
        assertThat(state.balances().startRealPropertyCarryingValue()).isEqualTo(Money.of(400_000));

        // Appreciated FMV = $750k: building proceeds = $450k, land proceeds = $300k -> recapture $100k ($300k - $200k),
        // capital gain $250k ($750k - $500k).
        var appreciated = state.realPropertySummaryOn(LocalDate.parse("2026-12-31"));
        assertThat(appreciated.fairMarketValue()).isEqualTo(Money.of(750_000));
        assertThat(appreciated.windUpCostBase()).isEqualTo(Money.of(500_000));
        assertThat(appreciated.windUpRecapture()).isEqualTo(Money.of(100_000));
        assertThat(appreciated.carryingValue()).isEqualTo(Money.of(400_000));

        // Mid-depreciated FMV = $400k: building proceeds = $240k (< $300k cost, > $200k UCC), land proceeds = $160k.
        // Recapture = $40k ($240k - $200k); building loss denied (s. 39(1)(b)(i)); land capital loss = -$40k
        // ($400k - $440k).
        marketValue.set(Money.of(400_000));
        var midDepreciated = state.realPropertySummaryOn(LocalDate.parse("2026-12-31"));
        assertThat(midDepreciated.fairMarketValue()).isEqualTo(Money.of(400_000));
        assertThat(midDepreciated.windUpCostBase()).isEqualTo(Money.of(440_000));
        assertThat(midDepreciated.windUpRecapture()).isEqualTo(Money.of(40_000));

        // Deeply-depreciated FMV = $250k: building proceeds = $150k (< $200k UCC), land proceeds = $100k.
        // Terminal loss = -$50k (s. 20(16)); land capital loss = -$100k ($250k - $350k).
        marketValue.set(Money.of(250_000));
        var terminalLoss = state.realPropertySummaryOn(LocalDate.parse("2026-12-31"));
        assertThat(terminalLoss.fairMarketValue()).isEqualTo(Money.of(250_000));
        assertThat(terminalLoss.windUpCostBase()).isEqualTo(Money.of(350_000));
        assertThat(terminalLoss.windUpRecapture()).isEqualTo(Money.of(-50_000));
    }
}
