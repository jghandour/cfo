package com.jagsits.financial.planning.shareholder;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.projector.CorporatePlan;
import com.jagsits.financial.planning.corporation.projector.CorporatePolicies;
import com.jagsits.financial.planning.corporation.projector.CorporateProjector;
import com.jagsits.financial.planning.corporation.projector.CorporateRound;
import com.jagsits.financial.planning.corporation.projector.CorporateSimulation;
import com.jagsits.financial.planning.corporation.projector.CorporateWindUps;
import com.jagsits.financial.planning.corporation.projector.FundingDividendPools;
import com.jagsits.financial.planning.corporation.projector.LastRunPools;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ShareValuesTest implements WithAssertions {

    private static final LocalDate START = LocalDate.parse("2026-01-01");
    private static final PersonId ALEX = PersonId.of("alex");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId SUBCO = CorporationId.of("subco");
    private static final PropertyId RENTAL = PropertyId.of("rental");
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

    private final CorporateProjector projector = PlanningTestUtils.corporateProjector();
    private final CorporateTaxCalculator corporateTax = PlanningTestUtils.corporateTaxCalculator();

    /**
     * HoldCo's year: $10 of gains on shares it traded (the capital property calculator's line), and $0.80 of gains on
     * shares disposed of on two subsidiaries' windings-up, $0.40 on one closing earlier in the year and $0.40 on OpCo
     * closing on Alex's death, December 31: one row of Schedule 6 Part 1 in dollars, $1. As it stood immediately before
     * the death, OpCo's winding-up undone, the row is the earlier closing's $0.40 alone, written $0: Part 1 is $10. Taking
     * OpCo's $0.40 off in dollars of its own ($0) would leave $11.
     */
    @Test
    void aClosingsGainOnSharesComesOffTheRowItsWrittenOn() {
        var filed = T2Schedule6Parts.builder().shares(Money.of(11)).build();

        var stood = ShareValues.withoutClosingsShares(filed, Money.of("0.80"), Money.of("0.40"));

        assertThat(stood.getShares()).isEqualTo(Money.of(10));
    }

    /** No closing paid it up: its parts as filed. */
    @Test
    void noClosingsGainLeavesThePartsAsFiled() {
        var filed = T2Schedule6Parts.builder().shares(Money.of(11)).build();

        assertThat(ShareValues.withoutClosingsShares(filed, Money.of("0.80"), Money.ZERO))
                .isSameAs(filed);
    }

    /**
     * A freezor's 1.000000001 frozen shares, a cent of their $0.03 part left: a third of them, worked exactly and
     * written to 16 digits, 0.3333333336666667. Cutting the money times the shares to ten places first lost the
     * billionth: 0.3333333333333333.
     */
    @Test
    void theFrozenSharesLeftAreWorkedExactly() {
        assertThat(ShareValues.sharesLeft(new BigDecimal("1.000000001"), Money.of("0.01"), Money.of("0.03")))
                .isEqualByComparingTo("0.3333333336666667");
    }

    /**
     * Unsold corporate real property (FMV, cost base, CCA recapture) and corporate bank debts flow into
     * {@link ShareValues} wind-up and immediately-before-death valuations (ITA s. 70(5)(a)).
     */
    @Test
    void windUpValuationIncludesUnsoldRealPropertyRecaptureAndBankDebts() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "accounts": [
                    { "_type": "CHEQUING", "id": "holdco-cash", "balance": 300000, "cashFlowAccount": true }
                  ],
                  "properties": [
                    {
                      "id": "rental",
                      "name": "Rental",
                      "type": "RENTAL",
                      "value": 600000,
                      "adjustedCostBase": 500000,
                      "building": {
                        "capitalCost": 300000,
                        "undepreciatedCapitalCost": 200000
                      }
                    }
                  ],
                  "debts": [
                    {
                      "id": "mortgage",
                      "name": "Mortgage",
                      "type": "MORTGAGE",
                      "balance": 200000,
                      "interestRate": 0.05,
                      "securedByPropertyId": "rental"
                    }
                  ]
                }
                """);
        var sim = run(
                corp,
                (propId, _) -> propId.equals(RENTAL) ? Money.of(600_000) : null,
                (corpId, _) -> corpId.equals(HOLDCO) ? Money.of(200_000) : Money.ZERO);
        var year = sim.years().getLast();

        // Day-after wind-up (routeFree): $300k cash - $200k mortgage = $100k wind-up cash; $600k property FMV with
        // $500k ACB ($100k capital gain) and $100k CCA recapture ($300k cost - $200k UCC).
        var dayAfter =
                new ShareValues(corporateTax, List.of(corp), year, Year.of(2027), Map.of(), LawChanges.NONE, sim, null);
        var dayAfterRow = requireNonNull(dayAfter.routeFreeGroup(corp).get(HOLDCO));
        var dayAfterWindUp = requireNonNull(dayAfterRow.getWindUp());
        assertThat(dayAfterWindUp.getCash()).isEqualTo(Money.of(100_000));
        assertThat(dayAfterWindUp.getInvestments()).isEqualTo(Money.of(600_000));
        assertThat(dayAfterWindUp.getInvestmentsCostBase()).isEqualTo(Money.of(500_000));
        assertThat(dayAfterRow.getInvestmentIncome().getRentalIncome()).isEqualTo(Money.of(100_000));

        var paidOut = dayAfter.windUp(corp);
        // Pre-tax equity is $300k cash + $600k property - $200k mortgage = $700k; latent corporate tax on $100k
        // recapture + $100k capital gain reduces fundsDistributed below $700k, while remaining well above cash alone.
        assertThat(paidOut.fundsDistributed()).isGreaterThan(Money.of(500_000));
        assertThat(paidOut.fundsDistributed()).isLessThan(Money.of(700_000));
        // Non-taxable half of the $100k unrealized capital gain adds $50,000 to CDA.
        assertThat(paidOut.capitalDividend()).isEqualTo(Money.of(50_000));

        // Immediately before death on Dec 31 (stoodAtTheDeaths) carries the same property, recapture, and bank debt.
        var atDeath = ShareValues.atTheDeaths(corporateTax, List.of(corp), year, Map.of(), LawChanges.NONE, sim);
        assertThat(atDeath.windUp(corp).fundsDistributed()).isEqualTo(paidOut.fundsDistributed());
    }

    /**
     * Depreciated building below UCC creates a terminal loss (s. 20(16)) in {@code rentalIncome} and denies the
     * building capital loss (s. 39(1)(b)(i)) while preserving the land capital loss.
     */
    @Test
    void windUpValuationReflectsBuildingTerminalLossAndDeniedBuildingCapitalLoss() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "accounts": [
                    { "_type": "CHEQUING", "id": "holdco-cash", "balance": 400000, "cashFlowAccount": true }
                  ],
                  "properties": [
                    {
                      "id": "rental",
                      "name": "Rental",
                      "type": "RENTAL",
                      "value": 250000,
                      "adjustedCostBase": 500000,
                      "building": {
                        "capitalCost": 300000,
                        "undepreciatedCapitalCost": 200000
                      }
                    }
                  ]
                }
                """);
        var sim = run(
                corp,
                (propId, _) -> propId.equals(RENTAL) ? Money.of(250_000) : null,
                CorporatePlan.NO_STATIC_DEBT_BALANCE);
        var year = sim.years().getLast();

        var values =
                new ShareValues(corporateTax, List.of(corp), year, Year.of(2027), Map.of(), LawChanges.NONE, sim, null);
        var row = requireNonNull(values.routeFreeGroup(corp).get(HOLDCO));
        var windUp = requireNonNull(row.getWindUp());

        // Building proceeds = $250k * (300/500) = $150k -> terminal loss -$50k ($150k - $200k UCC).
        // Land proceeds = $100k vs land cost $200k -> -$100k land capital loss ($250k - $350k).
        assertThat(windUp.getInvestments()).isEqualTo(Money.of(250_000));
        assertThat(windUp.getInvestmentsCostBase()).isEqualTo(Money.of(350_000));
        assertThat(row.getInvestmentIncome().getRentalIncome()).isEqualTo(Money.of(-50_000));
        // $400k cash + $250k property FMV, zero tax (loss year): full $650k distributed.
        assertThat(values.windUp(corp).fundsDistributed()).isEqualTo(Money.of(650_000));
    }

    /** Bank debt reduces wind-up distribution dollar-for-dollar on an all-cash corporation. */
    @Test
    void bankDebtReducesWindUpDistributionDollarForDollar() {
        var corp = corporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "accounts": [
                    { "_type": "CHEQUING", "id": "holdco-cash", "balance": 300000, "cashFlowAccount": true }
                  ],
                  "debts": [
                    {
                      "id": "loan",
                      "name": "Loan",
                      "type": "LINE_OF_CREDIT",
                      "balance": 100000,
                      "interestRate": 0.05
                    }
                  ]
                }
                """);
        var sim = run(
                corp,
                CorporatePlan.NO_PROPERTY_VALUE,
                (corpId, _) -> corpId.equals(HOLDCO) ? Money.of(100_000) : Money.ZERO);
        var values = new ShareValues(
                corporateTax,
                List.of(corp),
                sim.years().getLast(),
                Year.of(2027),
                Map.of(),
                LawChanges.NONE,
                sim,
                null);

        assertThat(values.windUp(corp).fundsDistributed()).isEqualTo(Money.of(200_000));
    }

    /**
     * A wholly-owned subsidiary holding unsold real property cannot take the s. 88(1)(a)(iii) in-kind route in
     * {@link ShareValues}: {@code WindUpGroups} evaluates a taxable disposition instead of passing the property in
     * kind while taxing recapture inside the subsidiary.
     */
    @Test
    void subsidiaryWithUnsoldRealPropertyDisallowsInKindSection88Route() {
        var subco = corporationWithShareholder("""
                {
                  "id": "subco",
                  "name": "SubCo",
                  "accounts": [
                    { "_type": "CHEQUING", "id": "sub-cash", "balance": 200000, "cashFlowAccount": true }
                  ],
                  "properties": [
                    {
                      "id": "rental",
                      "name": "Rental",
                      "type": "RENTAL",
                      "value": 600000,
                      "adjustedCostBase": 400000,
                      "building": {
                        "capitalCost": 300000,
                        "undepreciatedCapitalCost": 200000
                      }
                    }
                  ]
                }
                """, HOLDCO);
        var holdco = corporationWithShareholder("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "accounts": [
                    { "_type": "CHEQUING", "id": "hold-cash", "balance": 50000, "cashFlowAccount": true }
                  ]
                }
                """, ALEX);
        var corps = List.of(subco, holdco);
        var sim = runAll(
                corps,
                (propId, _) -> propId.equals(RENTAL) ? Money.of(600_000) : null,
                CorporatePlan.NO_STATIC_DEBT_BALANCE);
        var values = new ShareValues(
                corporateTax, corps, sim.years().getLast(), Year.of(2027), Map.of(), LawChanges.NONE, sim, null);

        assertThat(values.distributable()).doesNotContain(SUBCO);
        assertThat(values.windUp(subco).fundsDistributed()).isGreaterThan(Money.ZERO);
        assertThat(values.windUp(holdco).fundsDistributed()).isGreaterThan(Money.of(50_000));
    }

    private CorporateSimulation run(
            Corporation corp,
            BiFunction<PropertyId, LocalDate, @Nullable Money> propertyValue,
            BiFunction<CorporationId, LocalDate, Money> staticDebtBalance) {
        return runAll(List.of(corp), propertyValue, staticDebtBalance);
    }

    private CorporateSimulation runAll(
            List<Corporation> corps,
            BiFunction<PropertyId, LocalDate, @Nullable Money> propertyValue,
            BiFunction<CorporationId, LocalDate, Money> staticDebtBalance) {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1960-01-01"))
                .retirementDate(LocalDate.parse("2030-01-01"))
                .lifeExpectancy(66)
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
        var plan = CorporatePlan.builder()
                .corporations(corps)
                .market(Market.constant(ZERO_ASSUMPTIONS, Year.of(2026)))
                .timeline(timeline)
                .events(events)
                .associations(Associations.of(PlanningTestUtils.associationCalculator(), corps, events, List.of(ALEX)))
                .shareholders(Shareholders.AS_ENTERED)
                .interCorporateLoans(List.of())
                .lawChanges(LawChanges.NONE)
                .propertyValue(propertyValue)
                .staticDebtBalance(staticDebtBalance)
                .build();
        var trades = new TradeRecord(
                new Affiliation() {
                    @Override
                    public Set<PartyId> of(PartyId party, Year year) {
                        return Set.of(party);
                    }

                    @Override
                    public CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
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
                        .getSuperficialLossPeriodDays());
        return projector.project(
                plan,
                CorporatePolicies.builder()
                        .funding(Map.of())
                        .dividendPools(NO_POOLS)
                        .lossHarvesting(LossHarvesting.OFF)
                        .build(),
                CorporateWindUps.builder().policies(Map.of()).freezes(Map.of()).build(),
                CorporateRound.builder()
                        .elections(LastRunPools.NONE)
                        .trades(trades)
                        .payrolls(Map.of())
                        .yearEndValues((_, _) -> Associations.Worth.builder()
                                .paidOut(Map.of())
                                .frozen(Map.of())
                                .build())
                        .trustPayouts(TrustPayoutsToCorporations.NONE)
                        .build(),
                List.of(),
                projector.caches());
    }

    private Corporation corporation(String json) {
        return corporationWithShareholder(json, ALEX);
    }

    private Corporation corporationWithShareholder(String json, PartyId holderId) {
        var given = Json.mapper().readValue(json, Corporation.class);
        var normalized = PlanningTestUtils.corporationNormalizer()
                .normalize(given, new HashSet<>(), START, Province.ON, List.of())
                .value();
        return normalized
                .withAccounts(normalized.getAccounts().stream()
                        .map(a -> PlanningTestUtils.accountNormalizer().normalize(a, ZERO_ASSUMPTIONS))
                        .toList())
                .withShareholders(List.of(
                        Corporation.Shareholder.builder().holderId(holderId).build()));
    }
}
