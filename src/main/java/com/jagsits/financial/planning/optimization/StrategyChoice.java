package com.jagsits.financial.planning.optimization;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.id.IncomeTargetId;
import com.jagsits.financial.planning.household.drawdown.Drawdown;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.household.drawdown.GisCeiling;
import com.jagsits.financial.planning.household.drawdown.IncomeTarget;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A named strategy in place of the plan's order of sources, split and income targets. Each offered is the strategy and
 * what it makes of the plan, so a page applies it as it is.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class StrategyChoice implements DecisionVariable {

    @NotEmpty
    List<@NotNull @Valid Preset> presets;

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Preset {

        @NotNull
        Strategy strategy;

        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        List<@NotNull @Valid FundingEntry> sources;

        @NotNull
        Drawdown.Split split;

        @Builder.Default
        List<@Valid IncomeTarget> incomeTargets = List.of();

        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        GisCeiling gisCeiling;

        public Optional<List<FundingEntry>> findSources() {
            return Optional.ofNullable(sources);
        }

        public Optional<GisCeiling> findGisCeiling() {
            return Optional.ofNullable(gisCeiling);
        }

        private List<Object> makes() {
            return List.of(
                    findSources(),
                    split,
                    incomeTargets.stream().map(t -> t.withId(NO_ID)).toList(),
                    findGisCeiling());
        }
    }

    private static final IncomeTargetId NO_ID = IncomeTargetId.of("");

    @Override
    public int size() {
        return presets.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var preset = presets.get(choice - 1);
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withDrawdown(plan.getDrawdown()
                        .withSources(preset.findSources().orElse(null))
                        .withSplit(preset.getSplit())
                        .withIncomeTargets(preset.getIncomeTargets())
                        .withGisCeiling(preset.findGisCeiling().orElse(null))))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withPresets(choice == 0 ? List.of() : List.of(presets.get(choice - 1)));
    }

    @Override
    public boolean startsSearches() {
        return true;
    }

    /**
     * Each preset that makes a plan of its own: not the plan's, nor an earlier preset's. The plan's own is the first
     * preset that makes the plan as it is, none when none does (its settings are custom).
     */
    static Optional<Offer> open(List<Preset> presets, Drawdown own) {
        var plan = Preset.builder()
                .strategy(Strategy.BALANCED)
                .sources(own.findSources().orElse(null))
                .split(own.getSplit())
                .incomeTargets(own.getIncomeTargets())
                .gisCeiling(own.findGisCeiling().orElse(null))
                .build()
                .makes();
        var matched = presets.stream().filter(p -> p.makes().equals(plan)).findFirst();
        var seen = new HashSet<List<Object>>();
        seen.add(plan);
        var offered = presets.stream().filter(p -> seen.add(p.makes())).toList();
        return offered.isEmpty()
                ? Optional.empty()
                : Optional.of(Offer.builder()
                        .values(StrategyChoice.builder().presets(offered).build())
                        .own(StrategyChoice.builder()
                                .presets(matched.stream().toList())
                                .build())
                        .build());
    }
}
