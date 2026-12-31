package com.jagsits.financial.planning.optimization;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.optimization.OptimizationEngine.AssumptionSweep;
import com.jagsits.financial.planning.optimization.OptimizationEngine.LawSweep;
import com.jagsits.financial.planning.optimization.OptimizationEngine.Sweep;
import com.jagsits.financial.planning.stress.StressCase;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/** The rates a page sweeps each assumption over, and the plan's own among them; and the changes of the law. */
final class SweepOptions {

    private static final Map<Sweep.Assumption, List<Rate>> SWEEP_RATES = Map.of(
            Sweep.Assumption.ANNUAL_RETURN_RATE,
                    Stream.of("0.03", "0.04", "0.05", "0.06", "0.07", "0.08", "0.09")
                            .map(Rate::of)
                            .toList(),
            Sweep.Assumption.INFLATION_RATE,
                    Stream.of("0.01", "0.015", "0.02", "0.025", "0.03", "0.035", "0.04")
                            .map(Rate::of)
                            .toList(),
            Sweep.Assumption.WAGE_GROWTH_RATE,
                    Stream.of("0.01", "0.02", "0.025", "0.03", "0.035", "0.04", "0.05")
                            .map(Rate::of)
                            .toList(),
            Sweep.Assumption.PRIME_RATE,
                    Stream.of("0.03", "0.04", "0.05", "0.06", "0.07", "0.08")
                            .map(Rate::of)
                            .toList());

    private SweepOptions() {}

    /** Each assumption's, then the law's: {@code lawChanges}, none without one. */
    static List<Sweep> offers(Assumptions assumptions, List<StressCase> lawChanges) {
        var law = lawChanges.isEmpty()
                ? Stream.<Sweep>empty()
                : Stream.<Sweep>of(LawSweep.builder().cases(lawChanges).build());
        return Stream.concat(
                        Arrays.stream(Sweep.Assumption.values())
                                .filter(a -> a != Sweep.Assumption.PRIME_RATE
                                        || assumptions.findPrimeRate().isPresent())
                                .map(a -> AssumptionSweep.builder()
                                        .assumption(a)
                                        .rates(offered(a, assumptions))
                                        .build()),
                        law)
                .toList();
    }

    private static List<Rate> offered(Sweep.Assumption assumption, Assumptions assumptions) {
        var rates = getRequired(SWEEP_RATES, assumption);
        return Optional.ofNullable(assumption.of(assumptions))
                .filter(own -> rates.stream().noneMatch(r -> r.compareTo(own) == 0))
                .map(own ->
                        Stream.concat(rates.stream(), Stream.of(own)).sorted().toList())
                .orElse(rates);
    }
}
