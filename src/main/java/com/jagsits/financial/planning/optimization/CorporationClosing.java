package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/** Its business income stops then and it winds up into its owners; or it never does. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CorporationClosing implements DecisionVariable {

    @NotNull
    @NotBlank
    CorporationId corporationId;

    @NotEmpty
    List<@NotNull @Valid Closing> closings;

    @Override
    public int size() {
        return closings.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var closes = closings.get(choice - 1).findCloses().orElse(null);
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withCorporations(plan.getCorporations().stream()
                        .map(c -> c.getId().equals(corporationId) ? c.withCloses(closes) : c)
                        .toList()))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withClosings(choice == 0 ? List.of() : List.of(closings.get(choice - 1)));
    }

    static Offer open(CorporationId id, List<Closing> offered, Closing own) {
        return Offer.builder()
                .values(CorporationClosing.builder()
                        .corporationId(id)
                        .closings(offered)
                        .build())
                .own(CorporationClosing.builder()
                        .corporationId(id)
                        .closings(List.of(own))
                        .build())
                .build();
    }
}
