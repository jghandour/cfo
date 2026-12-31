package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/** The plan's cppSharing (CPP Act s. 65.1). */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CppSharing implements DecisionVariable {

    @NotEmpty
    List<@NotNull Boolean> shared;

    @Override
    public int size() {
        return shared.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        return variant.toBuilder()
                .plan(variant.plan().withCppSharing(shared.get(choice - 1)))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withShared(choice == 0 ? List.of() : List.of(shared.get(choice - 1)));
    }

    static Offer open(ProjectionRequest plan) {
        var own = plan.isCppSharing();
        return Offer.builder()
                .values(CppSharing.builder().shared(List.of(!own)).build())
                .own(CppSharing.builder().shared(List.of(own)).build())
                .build();
    }
}
