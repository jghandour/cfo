package com.jagsits.financial.planning.shareholder;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.planning.account.AccountNormalizer;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.CorporationNormalizer;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporatePlan;
import com.jagsits.financial.planning.corporation.projector.CorporatePolicies;
import com.jagsits.financial.planning.corporation.projector.CorporateProjector;
import com.jagsits.financial.planning.corporation.projector.CorporateRound;
import com.jagsits.financial.planning.corporation.projector.CorporateSimulation;
import com.jagsits.financial.planning.corporation.projector.CorporateWindUps;
import com.jagsits.financial.planning.corporation.projector.FundingDividendPools;
import com.jagsits.financial.planning.corporation.projector.LastRunPools;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * V2b and V2c on {@link ShareValues}: winding up an associated June 30 corporation from its December 31 valuation
 * ({@code openYearWoundUp}), valuing it as it stood immediately before a death on December 31 when an associate closes
 * that day ({@code ShareValues.atTheDeaths}), and winding up from {@code runTo} on April 1, July 1, and September 15.
 */
class ShareValuesFiscalYearsTest implements WithAssertions {

    private static final LocalDate JANUARY_1_2026 = LocalDate.parse("2026-01-01");
    private static final PersonId ALEX = PersonId.of("alex");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final Assumptions ASSUMPTIONS = Assumptions.builder()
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

    private static final String HOLDCO_JSON = """
            {
              "id": "holdco",
              "name": "HoldCo",
              "businessIncome": { "amount": { "_type": "FIXED", "value": 100000 } },
              "accounts": [
                { "_type": "CHEQUING", "id": "holdco-cash", "balance": 200000, "cashFlowAccount": true }
              ]
            }
            """;

    private static final String OPCO_JSON = """
            {
              "id": "opco",
              "name": "OpCo",
              "businessIncome": { "amount": { "_type": "FIXED", "value": 100000 } },
              "accounts": [
                { "_type": "CHEQUING", "id": "opco-cash", "balance": 150000, "cashFlowAccount": true }
              ]
            }
            """;

    private final CorporateProjector projector = PlanningTestUtils.corporateProjector();
    private final CorporateTaxCalculator corporateTax = PlanningTestUtils.corporateTaxCalculator();
    private final AssociationCalculator associationCalculator = PlanningTestUtils.associationCalculator();
    private final CapitalPropertyCalculator capitalPropertyCalculator = PlanningTestUtils.capitalPropertyCalculator();
    private final CorporationNormalizer corporationNormalizer = PlanningTestUtils.corporationNormalizer();
    private final AccountNormalizer accountNormalizer = PlanningTestUtils.accountNormalizer();

    /**
     * V2b: HoldCo (June 30) and OpCo (December 31) are associated; Alex dies December 31, 2028. Winding up HoldCo on
     * January 1, 2029 from its December 31 valuation ({@code openYearWoundUp}) resolves its post-death wind-up group
     * without throwing V2b, and produces positive wind-up funds distributed.
     */
    @Test
    void associatedValuedCorporationWindsUpTheDayAfterDeaths() {
        var holdco = corporation(HOLDCO_JSON, ALEX).withTaxYearEnd(MonthDay.parse("--06-30"));
        var opco = corporation(OPCO_JSON, ALEX);
        var sim = run(List.of(holdco, opco), List.of());
        var lastYear = sim.years().getLast();

        var values = new ShareValues(
                corporateTax,
                List.of(holdco, opco),
                lastYear.atYearEnd(),
                Year.of(2029),
                Map.of(),
                LawChanges.NONE,
                sim,
                null);

        var holdcoWindUp = values.windUp(holdco);
        var opcoWindUp = values.windUp(opco);
        assertThat(holdcoWindUp.fundsDistributed().isPositive()).isTrue();
        assertThat(opcoWindUp.fundsDistributed().isPositive()).isTrue();
        var holdcoRow = requireNonNull(values.routeFreeGroup(holdco).get(HOLDCO));
        assertThat(holdcoRow.findTaxYearEnd()).contains(LocalDate.parse("2029-01-01"));
        assertThat(holdcoRow.getAssociatedGroup()).isNotNull();
        assertThat(holdcoRow.getOpening().findPrecedingCalendarYear()).isEmpty();
        assertThat(holdcoRow.findFirstYearBusinessLimit()).isEmpty();
    }

    /**
     * V2b: OpCo (December 31) closes on Alex's death day (December 31, 2028) while HoldCo (June 30) is still open.
     * {@link ShareValues#atTheDeaths} values both as they stood immediately before the death without throwing V2b.
     */
    @Test
    void valuedCorporationStandsAtTheDeathsBesideAClosingAssociate() {
        var holdco = corporation(HOLDCO_JSON, ALEX).withTaxYearEnd(MonthDay.parse("--06-30"));
        var opco = corporation(OPCO_JSON, ALEX);
        var closing = LifeEvent.CorporationClosing.builder()
                .corporationId(OPCO)
                .date(LocalDate.parse("2028-12-31"))
                .build();
        var sim = run(List.of(holdco, opco), List.of(closing));
        var lastYear = sim.years().getLast();

        var values = ShareValues.atTheDeaths(
                corporateTax, List.of(holdco, opco), lastYear.atYearEnd(), Map.of(), LawChanges.NONE, sim);

        assertThat(values.windUp(holdco).fundsDistributed().isPositive()).isTrue();
        assertThat(values.windUp(opco).fundsDistributed().isPositive()).isTrue();
    }

    /**
     * V2b & V2c: HoldCo (June 30) and OpCo (December 31) wound up on later days via {@code runTo}: April 1 (before
     * HoldCo's year end), July 1 (exact day after HoldCo's June 30 year end), and September 15 (HoldCo's second
     * taxation year ending in 2029). Each resolves both corporations' wind-ups cleanly.
     */
    @Test
    void laterWindUpDaysResolveThroughRunToAcrossYearEnds() {
        var holdco = corporation(HOLDCO_JSON, ALEX).withTaxYearEnd(MonthDay.parse("--06-30"));
        var opco = corporation(OPCO_JSON, ALEX);

        for (var windUpDay :
                List.of(LocalDate.parse("2029-04-01"), LocalDate.parse("2029-07-01"), LocalDate.parse("2029-09-15"))) {
            var sim = run(List.of(holdco, opco), List.of());
            var lastYear = sim.years().getLast();
            var ranTo = sim.runTo(windUpDay, List.of()).getLast();

            var values = new ShareValues(
                    corporateTax,
                    List.of(holdco, opco),
                    lastYear.atYearEnd(),
                    Year.of(2029),
                    Map.of(),
                    LawChanges.NONE,
                    sim,
                    ranTo);

            assertThat(values.windUp(holdco).fundsDistributed().isPositive())
                    .as("HoldCo wind-up on %s", windUpDay)
                    .isTrue();
            assertThat(values.windUp(opco).fundsDistributed().isPositive())
                    .as("OpCo wind-up on %s", windUpDay)
                    .isTrue();
            var holdcoRow = requireNonNull(values.routeFreeGroup(holdco).get(HOLDCO));
            assertThat(holdcoRow.findTaxYearEnd()).contains(windUpDay);
        }
    }

    /**
     * Sole June 30 corporation winding up on July 1 (exact day after its regular year end) closes a one-day final
     * taxation year 2029-07-01..2029-07-01 (even without an associate ending later in 2029), and a post-plan death
     * benefit flow on January 1 closes cleanly in {@code runTo}.
     */
    @Test
    void soleJuneCorporationWindsUpJuly1AndJan1FlowClosesCleanly() {
        var holdco = corporation(HOLDCO_JSON, ALEX).withTaxYearEnd(MonthDay.parse("--06-30"));
        var sim = run(List.of(holdco), List.of());
        var lastYear = sim.years().getLast();
        var july1 = LocalDate.parse("2029-07-01");
        var ranTo = sim.runTo(july1, List.of()).getLast();

        var values = new ShareValues(
                corporateTax,
                List.of(holdco),
                lastYear.atYearEnd(),
                Year.of(2029),
                Map.of(),
                LawChanges.NONE,
                sim,
                ranTo);

        assertThat(values.windUp(holdco).fundsDistributed().isPositive()).isTrue();
        var holdcoRow = requireNonNull(values.routeFreeGroup(holdco).get(HOLDCO));
        assertThat(holdcoRow.findTaxYearStart()).contains(july1);
        assertThat(holdcoRow.findTaxYearEnd()).contains(july1);

        // Post-plan corporate death benefit on Jan 1 with both June 30 and Dec 31 corporations.
        var opco = corporation(OPCO_JSON, ALEX);
        var sim2 = run(List.of(holdco, opco), List.of());
        var jan1 = LocalDate.parse("2029-01-01");
        var claim = CorporateFlow.DeathBenefit.builder()
                .corporationId(OPCO)
                .policyId(PolicyId.of("pol"))
                .date(jan1)
                .amount(Money.of(100_000))
                .adjustedCostBasis(Money.ZERO)
                .build();
        var ranJan1 = sim2.runTo(jan1, List.of(claim)).getLast();
        var values2 = new ShareValues(
                corporateTax,
                List.of(holdco, opco),
                sim2.years().getLast().atYearEnd(),
                Year.of(2029),
                Map.of(),
                LawChanges.NONE,
                sim2,
                ranJan1);
        assertThat(values2.windUp(holdco).fundsDistributed().isPositive()).isTrue();
        assertThat(values2.windUp(opco).fundsDistributed().isPositive()).isTrue();
    }

    private CorporateSimulation run(List<Corporation> corporations, List<LifeEvent.CorporationClosing> closings) {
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
        var timeline = Timeline.of(JANUARY_1_2026, List.of(alex));
        var all = new ArrayList<LifeEvent>(timeline.peopleEvents());
        all.addAll(closings);
        var events = LifeEvents.of(all);
        var plan = CorporatePlan.builder()
                .corporations(corporations)
                .market(Market.constant(ASSUMPTIONS, Year.of(2026)))
                .timeline(timeline)
                .events(events)
                .associations(Associations.of(associationCalculator, corporations, events, List.of(ALEX)))
                .shareholders(Shareholders.AS_ENTERED)
                .interCorporateLoans(List.of())
                .lawChanges(LawChanges.NONE)
                .build();
        var trades = new TradeRecord(
                affiliation(corporations),
                Map.of(),
                new RequestCache<>(capitalPropertyCalculator::calculate, 1_000),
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

    private Corporation corporation(String json, PersonId holder) {
        var given = Json.mapper().readValue(json, Corporation.class);
        var normalized = corporationNormalizer
                .normalize(given, new HashSet<>(), JANUARY_1_2026, Province.ON, List.of())
                .value();
        return normalized
                .withAccounts(normalized.getAccounts().stream()
                        .map(a -> accountNormalizer.normalize(a, ASSUMPTIONS))
                        .toList())
                .withShareholders(List.of(Corporation.Shareholder.builder()
                        .holderId(holder)
                        .activeInBusiness(true)
                        .build()));
    }

    private static Affiliation affiliation(List<Corporation> corporations) {
        return new Affiliation() {
            @Override
            public java.util.Set<com.jagsits.financial.common.id.PartyId> of(
                    com.jagsits.financial.common.id.PartyId party, Year year) {
                return java.util.Set.of(party);
            }

            @Override
            public com.jagsits.financial.capital.CapitalPropertyRequest.YearAffiliations facts(
                    Year year, java.util.Collection<com.jagsits.financial.common.id.PartyId> parties) {
                return com.jagsits.financial.capital.CapitalPropertyRequest.YearAffiliations.builder()
                        .year(year)
                        .build();
            }

            @Override
            public Optional<MonthDay> findTaxYearEnd(CorporationId corporation) {
                return corporations.stream()
                        .filter(c -> c.getId().equals(corporation))
                        .findFirst()
                        .flatMap(Corporation::findTaxYearEnd);
            }
        };
    }
}
