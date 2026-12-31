package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.capital.CapitalPropertyTestUtils;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.association.AssociationTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxTestUtils;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import com.jagsits.financial.hst.HstTestUtils;
import com.jagsits.financial.payroll.PayrollTestUtils;
import com.jagsits.financial.planning.account.AccountNormalizer;
import com.jagsits.financial.planning.account.SharedAccountTestUtils;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.CorporationModelTestUtils;
import com.jagsits.financial.planning.corporation.model.CorporationNormalizer;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class CorporateYearRunFixesTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId SUBCO = CorporationId.of("subco");
    private static final PropertyId BUILDING = PropertyId.of("building");
    private static final TrustId TRUST = TrustId.of("family-trust");
    private static final AccountId TRUST_ACCOUNT = AccountId.of("trust-investments");
    private static final LocalDate JANUARY_1 = LocalDate.parse("2026-01-01");
    private static final LocalDate MARCH_1 = LocalDate.parse("2026-03-01");
    private static final LocalDate MARCH_20 = LocalDate.parse("2026-03-20");
    private static final LocalDate JUNE_15 = LocalDate.parse("2026-06-15");

    private static final Assumptions FLAT_ASSUMPTIONS = Assumptions.builder()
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

    private final CorporateTaxCalculator corporateTaxCalculator = CorporateTaxTestUtils.calculator();
    private final AssociationCalculator associationCalculator = AssociationTestUtils.calculator();
    private final CapitalPropertyCalculator capitalProperty = CapitalPropertyTestUtils.calculator();
    private final CorporationNormalizer corporationNormalizer = CorporationModelTestUtils.normalizer();
    private final AccountNormalizer accountNormalizer = SharedAccountTestUtils.normalizer();
    private final CorporateProjector projector = new CorporateProjectorBeanConfig()
            .corporateProjector(
                    corporateTaxCalculator,
                    CorporateTaxTestUtils.rules(),
                    CapitalPropertyTestUtils.rules(),
                    HstTestUtils.calculator(),
                    PayrollTestUtils.calculator());

    /**
     * Before applying return-of-capital distributions, {@link CorporateYearRun} pools identical securities across the
     * corporation's investment accounts (ITA s. 47(1)) so a low-ACB account does not trigger a spurious s. 40(3)
     * capital gain while pooled ACB is positive.
     */
    @Test
    void growPoolsIdenticalSecuritiesAcrossAccountsBeforeRoc() {
        var json = """
                {"id": "holdco", "name": "HoldCo", "accounts": [
                  {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 0,
                   "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true},
                  {"id": "holdco-low", "name": "Low ACB", "_type": "NON_REGISTERED", "distributions": "PAY_OUT",
                   "holdings": {"_type": "LISTED", "trading": {"_type": "MOST_GAIN_FIRST"}, "investments": [
                     {"id": "etf-low", "name": "ROC ETF", "security": "ROC-ETF", "balance": 10000,
                      "adjustedCostBase": 100, "annualReturnRate": 0,
                      "yields": {"returnOfCapitalRate": 0.05}}]}},
                  {"id": "holdco-high", "name": "High ACB", "_type": "NON_REGISTERED", "distributions": "PAY_OUT",
                   "holdings": {"_type": "LISTED", "trading": {"_type": "MOST_GAIN_FIRST"}, "investments": [
                     {"id": "etf-high", "name": "ROC ETF", "security": "ROC-ETF", "balance": 10000,
                      "adjustedCostBase": 10000, "annualReturnRate": 0,
                      "yields": {"returnOfCapitalRate": 0.05}}]}}]}""";

        var state = CorporateYearRuns.state(json);
        var run = CorporateYearRuns.begin(state, CorporateYearRuns.inputs(List.of()), HOLDCO);
        run.finish();

        // Pooled ACB was ($100 + $10,000) / 2 = $5,050 per account; $500 ROC per account leaves $4,550 ACB and zero
        // s. 40(3) capital gain.
        var rocGains = run.booked().flows().stream()
                .filter(f -> f instanceof CorporateFlow.RealizedGain g && g.source() == GainSource.RETURN_OF_CAPITAL)
                .toList();
        assertThat(rocGains).isEmpty();
        assertThat(run.investmentLedgers())
                .extracting(ledger -> ledger.portfolio().costBase())
                .containsExactly(Money.of(4_550), Money.of(4_550));
    }

    /**
     * Under {@code TopUp.MONTHLY}, {@link CorporateYearRun#hasSimpleDayForCda(LocalDate)} returns {@code false} so
     * {@link InStepRun#cdaBelowOpening} never takes the {@code zeroSurplus} shortcut on {@code next == 0}: adding a
     * strategy dividend on March 1 triggers a monthly draw-ahead for March 20's scheduled outflow, selling underwater
     * investments and dropping CDA below opening (ITA s. 83(2)(a)).
     */
    @Test
    void monthlyTopUpCdaQuoteDoesNotShortcutOnFirstDayOfMonth() {
        var json = """
                {"id": "holdco", "name": "HoldCo", "topUp": "MONTHLY",
                 "opening": {"notional": {"cda": 10000}},
                 "accounts": [
                   {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 10000,
                    "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true},
                   {"id": "holdco-investments", "name": "Investments", "_type": "NON_REGISTERED",
                    "holdings": {"_type": "LISTED", "trading": {"_type": "MOST_GAIN_FIRST"}, "investments": [
                      {"id": "stocks", "name": "Stocks", "balance": 50000, "adjustedCostBase": 100000,
                       "annualReturnRate": 0}]}}]}""";

        var march20Scheduled = CorporateFlow.Dividend.builder()
                .date(MARCH_20)
                .amount(Money.of(20_000))
                .corporationId(HOLDCO)
                .type(DividendType.NON_ELIGIBLE)
                .origin(FlowOrigin.SCHEDULED)
                .build();

        // Direct unit check on CorporateYearRun.hasSimpleDayForCda.
        var state = CorporateYearRuns.state(json);
        var run = CorporateYearRuns.begin(state, CorporateYearRuns.inputs(List.of(march20Scheduled)), HOLDCO);
        assertThat(run.canAddOnDay(MARCH_1)).isTrue();
        assertThat(run.hasSimpleDayForCda(MARCH_1)).isFalse();

        // InStepRun.cdaBelowOpening with paid == 0 first (populating dayZeroQuote), then paid == $5,000 <= $10,000
        // cash surplus: must sell $10,000 of underwater investments ($20,000 ACB -> -$10,000 capital loss -> -$5,000
        // CDA drop).
        var simAfterZero = inStep(normalizedCorporation(json));
        simAfterZero.startHouseholdYear(Year.of(2026), List.of(march20Scheduled));
        simAfterZero.advance(MARCH_1, List.of(march20Scheduled), Set.of());
        assertThat(requireNonNull(simAfterZero.cdaBelowOpening(HOLDCO, MARCH_1, List.of(march20Scheduled), Money.ZERO)))
                .isEqualTo(Money.ZERO);
        assertThat(requireNonNull(
                        simAfterZero.cdaBelowOpening(HOLDCO, MARCH_1, List.of(march20Scheduled), Money.of(5_000))))
                .isEqualTo(Money.of(5_000));

        // InStepRun.cdaBelowOpening called directly with paid == $5,000 (zeroBelow == null branch): must also report
        // the $5,000 CDA drop.
        var simDirect = inStep(normalizedCorporation(json));
        simDirect.startHouseholdYear(Year.of(2026), List.of(march20Scheduled));
        simDirect.advance(MARCH_1, List.of(march20Scheduled), Set.of());
        assertThat(requireNonNull(
                        simDirect.cdaBelowOpening(HOLDCO, MARCH_1, List.of(march20Scheduled), Money.of(5_000))))
                .isEqualTo(Money.of(5_000));
    }

    /**
     * Corporate real estate capital gains are recorded on T2 Schedule 6 Part 2 ({@link FiledSchedule6.Part#REAL_ESTATE},
     * line B) rather than Part 4 (line D).
     */
    @Test
    void corporateRealEstateCapitalGainsReportOnSchedule6Part2() {
        var json = """
                {"id": "holdco", "name": "HoldCo", "accounts": [
                  {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 1000,
                   "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true}]}""";

        var saleGain = CorporateFlow.RealEstateSaleGain.builder()
                .date(JUNE_15)
                .amount(Money.of("45000.60"))
                .corporationId(HOLDCO)
                .propertyId(BUILDING)
                .build();
        var state = CorporateYearRuns.state(json);
        var run = CorporateYearRuns.begin(state, CorporateYearRuns.inputs(List.of(saleGain)), HOLDCO);
        run.finish();

        var filed = run.filedSchedule6();
        assertThat(filed.rows())
                .containsExactly(FiledSchedule6.Row.builder()
                        .part(FiledSchedule6.Part.REAL_ESTATE)
                        .amount(Money.of("45000.60"))
                        .build());
        assertThat(run.schedule6())
                .isEqualTo(
                        T2Schedule6Parts.builder().realEstate(Money.of(45_001)).build());
    }

    /**
     * Year-end loss harvesting inside a corporation harvests unrealized investment losses against corporate real estate
     * capital gains, closing subsidiary share gains, and trust capital gain distributions ({@code TRUST_CAPITAL_GAIN}),
     * while ignoring non-capital-gain trust investment income.
     */
    @Test
    void lossHarvestingCoversRealEstateSharesAndTrustCapitalGains() {
        var json = """
                {"id": "holdco", "name": "HoldCo", "accounts": [
                  {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 0,
                   "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true},
                  {"id": "holdco-investments", "name": "Investments", "_type": "NON_REGISTERED",
                   "holdings": {"_type": "LISTED", "trading": {"_type": "MOST_GAIN_FIRST"}, "investments": [
                     {"id": "stocks", "name": "Stocks", "balance": 20000, "adjustedCostBase": 40000,
                      "annualReturnRate": 0}]}}]}""";

        var realEstateGain = CorporateFlow.RealEstateSaleGain.builder()
                .date(JUNE_15)
                .amount(Money.of(6_000))
                .corporationId(HOLDCO)
                .propertyId(BUILDING)
                .build();
        var sharesGain = CorporateFlow.SharesDisposed.builder()
                .date(JUNE_15)
                .amount(Money.of(4_000))
                .lessDividendsReceived(Money.ZERO)
                .corporationId(SUBCO)
                .recipientId(HOLDCO)
                .build();
        var trustCapitalGain = CorporateFlow.FromTrustInvestments.builder()
                .date(JUNE_15)
                .amount(Money.of(3_000))
                .corporationId(HOLDCO)
                .trustId(TRUST)
                .accountId(TRUST_ACCOUNT)
                .character(TaxCharacter.TRUST_CAPITAL_GAIN)
                .build();
        var trustInterest = CorporateFlow.FromTrustInvestments.builder()
                .date(JUNE_15)
                .amount(Money.of(5_000))
                .corporationId(HOLDCO)
                .trustId(TRUST)
                .accountId(TRUST_ACCOUNT)
                .character(TaxCharacter.INTEREST)
                .build();

        // Each gain source creates matching harvest room; trust interest creates none.
        assertThat(harvestedLoss(json, List.of(realEstateGain))).isEqualTo(Money.of(-6_000));
        assertThat(harvestedLoss(json, List.of(sharesGain))).isEqualTo(Money.of(-4_000));
        assertThat(harvestedLoss(json, List.of(trustCapitalGain))).isEqualTo(Money.of(-3_000));
        assertThat(harvestedLoss(json, List.of(trustInterest))).isEqualTo(Money.ZERO);
        assertThat(harvestedLoss(json, List.of(realEstateGain, sharesGain, trustCapitalGain, trustInterest)))
                .isEqualTo(Money.of(-13_000));
    }

    private static Money harvestedLoss(String corporationJson, List<CorporateFlow> flows) {
        var state = CorporateYearRuns.state(corporationJson);
        var run = CorporateYearRuns.begin(state, CorporateYearRuns.inputs(flows), HOLDCO);
        run.finish();
        run.realizeGains(Factor.ONE, LossHarvesting.ON);
        return run.booked().earnings().realized(GainSource.LOSS_HARVESTED);
    }

    private Corporation normalizedCorporation(String json) {
        var given = Json.mapper().readValue(json, Corporation.class);
        var normalized = corporationNormalizer
                .normalize(given, new HashSet<>(), JANUARY_1, Province.ON, List.of())
                .value();
        return normalized
                .withAccounts(normalized.getAccounts().stream()
                        .map(a -> accountNormalizer.normalize(a, FLAT_ASSUMPTIONS))
                        .toList())
                .withShareholders(List.of(Corporation.Shareholder.builder()
                        .holderId(ALEX)
                        .activeInBusiness(true)
                        .build()));
    }

    private CorporateSimulation inStep(Corporation corporation) {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1960-01-01"))
                .retirementDate(LocalDate.parse("2030-01-01"))
                .lifeExpectancy(68)
                .residences(List.of(Residence.builder()
                        .from(LocalDate.MIN)
                        .province(Province.ON)
                        .build()))
                .opening(Taxpayer.Opening.builder()
                        .undeductedRrspPremiums(Money.ZERO)
                        .build())
                .build();
        var timeline = Timeline.of(JANUARY_1, List.of(alex));
        var events = LifeEvents.of(timeline.peopleEvents());
        var corporations = List.of(corporation);
        var plan = CorporatePlan.builder()
                .corporations(corporations)
                .market(Market.constant(FLAT_ASSUMPTIONS, Year.of(2026)))
                .timeline(timeline)
                .events(events)
                .associations(Associations.of(associationCalculator, corporations, events, List.of(ALEX)))
                .shareholders(Shareholders.AS_ENTERED)
                .interCorporateLoans(List.of())
                .lawChanges(LawChanges.NONE)
                .build();
        var policies = CorporatePolicies.builder()
                .funding(Map.of())
                .dividendPools(NO_POOLS)
                .lossHarvesting(LossHarvesting.OFF)
                .build();
        var windUps =
                CorporateWindUps.builder().policies(Map.of()).freezes(Map.of()).build();
        var affiliation = new Affiliation() {
            @Override
            public Set<PartyId> of(PartyId party, Year year) {
                return Set.of(party);
            }

            @Override
            public Optional<MonthDay> findTaxYearEnd(CorporationId id) {
                return corporations.stream()
                        .filter(c -> c.getId().equals(id))
                        .findFirst()
                        .flatMap(Corporation::findTaxYearEnd);
            }
        };
        var round = CorporateRound.builder()
                .trades(new TradeRecord(
                        affiliation,
                        Map.of(),
                        new RequestCache<>(capitalProperty::calculate, 16),
                        CapitalPropertyTestUtils.rules().getSuperficialLossPeriodDays()))
                .elections(LastRunPools.NONE)
                .payrolls(Map.of())
                .yearEndValues((_, _) -> Associations.Worth.builder()
                        .paidOut(Map.of())
                        .frozen(Map.of())
                        .build())
                .trustPayouts(TrustPayoutsToCorporations.NONE)
                .build();
        return projector.start(plan, policies, windUps, round, projector.caches());
    }
}
