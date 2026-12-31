package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * Whether a life insurance policy in the plan is held: a quote entered as a policy, or one in force, against its
 * premiums (the death benefit tax-free, to a corporation also a capital dividend account credit).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class LifeInsurance implements DecisionVariable {

    @NotNull
    @NotBlank
    PolicyId policyId;

    /**
     * false: without it (the plan's own is with it).
     */
    @NotEmpty
    List<@NotNull Boolean> held;

    @Override
    public int size() {
        return held.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0 || held.get(choice - 1)) {
            return variant;
        }
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withLifeInsurance(plan.getLifeInsurance().stream()
                        .filter(p -> !p.getId().equals(policyId))
                        .toList()))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withHeld(choice == 0 ? List.of() : List.of(held.get(choice - 1)));
    }

    static Offer open(LifeInsurancePolicy policy) {
        return Offer.builder()
                .values(LifeInsurance.builder()
                        .policyId(policy.getId())
                        .held(List.of(false))
                        .build())
                .own(LifeInsurance.builder()
                        .policyId(policy.getId())
                        .held(List.of(true))
                        .build())
                .build();
    }
}
