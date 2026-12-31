package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.planning.household.drawdown.Drawdown;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class DrawdownSplit implements DecisionVariable {

    @NotEmpty
    @Builder.Default
    List<Drawdown.@NotNull Split> splits = List.of();

    @Override
    public int size() {
        return splits.size();
    }

    @Override
    public boolean changesPlan() {
        return false;
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var chosen = splits.get(choice - 1);
        if (chosen.equals(variant.plan().getDrawdown().getSplit())) {
            return variant;
        }
        return variant.toBuilder()
                .decisions(variant.decisions().toBuilder().drawdownSplit(chosen).build())
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withSplits(choice == 0 ? List.of() : List.of(splits.get(choice - 1)));
    }

    /** A plan with two taxpayers or more: each split but its own. */
    static Optional<Offer> open(ProjectionRequest plan) {
        if (plan.getTaxpayers().size() < 2) {
            return Optional.empty();
        }
        var own = plan.getDrawdown().getSplit();
        return Optional.of(Offer.builder()
                .values(DrawdownSplit.builder()
                        .splits(Arrays.stream(Drawdown.Split.values())
                                .filter(s -> s != own)
                                .toList())
                        .build())
                .own(DrawdownSplit.builder().splits(List.of(own)).build())
                .build());
    }
}
