package com.jagsits.financial.planning.simulation;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.PublishedTable;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.PathMarket;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.simulation.StressEngine.CaseRun;
import com.jagsits.financial.planning.stress.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * What each kind of case changes in a run: the scenarios run presets through the engine; these are the paths and
 * deaths they don't reach.
 */
class StressCaseTest implements WithAssertions {

    private static final Year START = Year.of(2026);
    private static final TablesUsed PRESETS_FILE = TablesUsed.of(List.of(PublishedTable.builder()
            .type(ReferenceTable.Type.STRESS_CASES)
            .jurisdiction(Jurisdiction.FEDERAL)
            .status(ReferenceTable.Status.VERIFIED)
            .build()));
    private static final TablesUsed HISTORY_FILE = TablesUsed.of(List.of(PublishedTable.builder()
            .type(ReferenceTable.Type.MARKET_HISTORY)
            .jurisdiction(Jurisdiction.FEDERAL)
            .status(ReferenceTable.Status.PARTIAL)
            .build()));
    private static final CaseRuns.References NO_PRESETS = references(Map.of());
    private static final Assumptions ASSUMPTIONS = Assumptions.builder()
            .inflationRate(Rate.of("0.02"))
            .wageGrowthRate(Rate.of("0.03"))
            .shelterRate(Rate.of("0.02"))
            .indexationRate(Rate.of("0.02"))
            .build();

    /** Retires in 2030 at 60, planned to 90. */
    private final Taxpayer alex = taxpayer("alex", 1970, 2030, 90);
    /** Retired before the start, planned to 102. */
    private final Taxpayer sam = taxpayer("sam", 1960, 2020, 102);

    @Test
    void aPathRunsFromTheStartOrTheRetirementItsStretchesOneAfterTheOther() {
        var crash = List.of(
                MarketCase.Stretch.builder().excessReturnRate(Rate.of("-0.30")).build(),
                MarketCase.Stretch.builder().excessReturnRate(Rate.of("-0.15")).build());
        assertThat(market(MarketCase.builder()
                                .from(MarketCase.From.START)
                                .path(crash)
                                .build())
                        .excessReturns())
                .containsExactly(entry(START, Rate.of("-0.30")), entry(Year.of(2027), Rate.of("-0.15")));
        assertThat(market(MarketCase.builder()
                                .from(MarketCase.From.RETIREMENT)
                                .path(crash)
                                .build())
                        .excessReturns())
                .containsExactly(entry(Year.of(2030), Rate.of("-0.30")), entry(Year.of(2031), Rate.of("-0.15")));
    }

    @Test
    void aStretchLastsItsYearsAndLeavesOutWhatItDoesntGive() {
        var market = market(MarketCase.builder()
                .from(MarketCase.From.RETIREMENT)
                .path(List.of(
                        MarketCase.Stretch.builder()
                                .years(3)
                                .inflationRate(Rate.of("0.06"))
                                .excessReturnRate(Rate.of("-0.04"))
                                .build(),
                        MarketCase.Stretch.builder()
                                .years(2)
                                .excessReturnRate(Rate.of("0.01"))
                                .build()))
                .build());
        assertThat(market.excessReturns())
                .containsExactly(
                        entry(Year.of(2030), Rate.of("-0.04")),
                        entry(Year.of(2031), Rate.of("-0.04")),
                        entry(Year.of(2032), Rate.of("-0.04")),
                        entry(Year.of(2033), Rate.of("0.01")),
                        entry(Year.of(2034), Rate.of("0.01")));
        // 2% for 2026 to 2029, 6% for 2030 to 2032, then the assumed 2% for 2033 and 2034.
        assertThat(market.prices().between(START, Year.of(2035)).value())
                .isCloseTo(
                        new BigDecimal("1.02").pow(6).multiply(new BigDecimal("1.06").pow(3)),
                        within(new BigDecimal("1e-12")));
    }

    @Test
    void aLongerLifeMovesOnlyThoseDueToDieYoungerInOneRun() {
        var runs = CaseRuns.of(LongerLifeCase.builder().age(100).build(), NO_PRESETS, List.of(alex, sam), START);
        assertThat(runs).singleElement().satisfies(run -> {
            assertThat(run.run().personId()).isNull();
            assertThat(run.inputs().lifeExpectancies()).containsExactly(entry(alex.getId(), 100));
            assertThat(run.run().applies()).isTrue();
        });
        assertThat(CaseRuns.of(
                        LongerLifeCase.builder().age(100).personId(sam.getId()).build(),
                        NO_PRESETS,
                        List.of(alex, sam),
                        START))
                .singleElement()
                .satisfies(run -> {
                    assertThat(run.inputs().lifeExpectancies()).isEmpty();
                    assertThat(run.run().applies()).isFalse();
                });
    }

    @Test
    void anEarlyDeathIsYearsAfterEachOnesRetirementOrTheStartARunEach() {
        var runs = CaseRuns.of(
                EarlyDeathCase.builder().yearsAfterRetirement(5).build(), NO_PRESETS, List.of(alex, sam), START);
        assertThat(runs)
                .extracting(
                        run -> run.run().personId(),
                        run -> run.inputs().lifeExpectancies(),
                        run -> run.run().applies())
                .containsExactly(
                        tuple(alex.getId(), Map.of(alex.getId(), 65), true), // 2035, retiring 2030
                        tuple(sam.getId(), Map.of(sam.getId(), 71), true)); // 2031, retired before the 2026 start
        assertThat(CaseRuns.of(
                        EarlyDeathCase.builder()
                                .yearsAfterRetirement(5)
                                .personId(sam.getId())
                                .build(),
                        NO_PRESETS,
                        List.of(alex, sam),
                        START))
                .extracting(run -> run.run().personId())
                .containsExactly(sam.getId());
    }

    @Test
    void anEarlyDeathNeverComesLaterThanThePlansOwn() {
        var soon = taxpayer("lee", 1970, 2030, 62);
        assertThat(CaseRuns.of(
                        EarlyDeathCase.builder().yearsAfterRetirement(5).build(), NO_PRESETS, List.of(soon), START))
                .singleElement()
                .satisfies(run -> {
                    assertThat(run.inputs().lifeExpectancies()).containsExactly(entry(soon.getId(), 62));
                    assertThat(run.run().applies()).isFalse();
                });
    }

    @Test
    void aPresetRunsAsTheCaseStoredForIt() {
        var stored = LongerLifeCase.builder().age(100).build();
        var presets = references(Map.of(StressPreset.LONGEVITY, stored));
        assertThat(CaseRuns.of(PresetCase.of(StressPreset.LONGEVITY), presets, List.of(alex), START))
                .extracting(
                        run -> run.inputs().lifeExpectancies(), run -> run.run().tables())
                .containsExactly(tuple(Map.of(alex.getId(), 100), PRESETS_FILE));
    }

    @Test
    void aHistoryRunsFromEachStartYearAsDeparturesFromItsAverageAroundTheAssumptions() {
        // Prices rise 21% then 0% (on average 10% a year), stocks 44% then 0% (on average 20%).
        var runs = CaseRuns.of(
                HistoricalCase.builder().from(MarketCase.From.RETIREMENT).build(), NO_PRESETS, List.of(alex), START);
        assertThat(runs)
                .extracting(run -> run.run().startYear(), run -> run.run().tables())
                .containsExactly(tuple(Year.of(2001), HISTORY_FILE), tuple(Year.of(2002), HISTORY_FILE));

        var fromStart = market(runs.getFirst());
        // 1.44 / 1.2 − 1, then 1 / 1.2 − 1, from Alex's 2030 retirement.
        assertThat(fromStart.excessReturns()).containsOnlyKeys(Year.of(2030), Year.of(2031));
        assertThat(fromStart.excessReturns().get(Year.of(2030)).value()).isEqualByComparingTo("0.2");
        assertThat(fromStart.excessReturns().get(Year.of(2031)).value())
                .isCloseTo(new BigDecimal("-0.1666666666666667"), within(new BigDecimal("1e-15")));
        // The plan's 2% to 2029, then 1.02 × 1.21 / 1.1 and 1.02 × 1 / 1.1: over the two years the plan's own 2% twice.
        assertThat(fromStart.prices().between(Year.of(2029), Year.of(2030)).value())
                .isCloseTo(new BigDecimal("1.122"), within(new BigDecimal("1e-12")));
        assertThat(fromStart.prices().between(Year.of(2029), Year.of(2031)).value())
                .isCloseTo(new BigDecimal("1.0404"), within(new BigDecimal("1e-12")));

        assertThat(market(runs.getLast()).excessReturns()).containsOnlyKeys(Year.of(2030));
    }

    /** Alex's market alone: with Sam, retired before the start, the plan's retirement would be its start. */
    private PathMarket market(MarketCase stressCase) {
        return market(CaseRuns.of(stressCase, NO_PRESETS, List.of(alex), START).getFirst());
    }

    private PathMarket market(CaseRun run) {
        return (PathMarket) run.inputs().market().of(ASSUMPTIONS, Timeline.of(START.atDay(1), List.of(alex)));
    }

    private static CaseRuns.References references(Map<StressPreset, StressCase> presets) {
        return CaseRuns.References.builder()
                .presets(Undated.<StressPresets>builder()
                        .file(StressPresets.builder().presets(presets).build())
                        .used(PRESETS_FILE)
                        .build())
                .history(MarketHistory.of(Undated.<MarketHistory.Reference>builder()
                        .file(MarketHistory.Reference.builder()
                                .years(List.of(
                                        year(2000, "100", null), year(2001, "121", "0.44"), year(2002, "121", "0")))
                                .build())
                        .used(HISTORY_FILE)
                        .build()))
                .build();
    }

    private static MarketHistory.Entry year(int year, String prices, @Nullable String stockReturn) {
        return MarketHistory.Entry.builder()
                .year(Year.of(year))
                .consumerPriceIndexFactor(Factor.of(new BigDecimal(prices)))
                .stockReturnRate(stockReturn == null ? null : Rate.of(stockReturn))
                .build();
    }

    private static Taxpayer taxpayer(String id, int born, int retires, int lifeExpectancy) {
        return Taxpayer.builder()
                .id(PersonId.of(id))
                .birthDate(LocalDate.of(born, 1, 1))
                .retirementDate(LocalDate.of(retires, 1, 1))
                .lifeExpectancy(lifeExpectancy)
                .build();
    }
}
