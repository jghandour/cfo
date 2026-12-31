package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * Who owns a life insurance policy and pays its premiums: a person in the plan or one of its corporations. A
 * corporation is its own beneficiary (its CDA credit with the benefit), never paying for a policy payable to a person,
 * a benefit to its shareholder (s. 15(1)); a person keeps the plan's beneficiary when it's a person, else is their own
 * (an insured's own is their estate's, probated).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class PolicyOwner implements DecisionVariable {

    @NotNull
    @NotBlank
    PolicyId policyId;

    @NotEmpty
    List<@NotNull PartyId> owners;

    @Override
    public int size() {
        return owners.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var owner = owners.get(choice - 1);
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withLifeInsurance(plan.getLifeInsurance().stream()
                        .map(p -> p.getId().equals(policyId)
                                ? p.toBuilder()
                                        .ownerId(owner)
                                        .beneficiaryId(beneficiary(p, owner, plan))
                                        .build()
                                : p)
                        .toList()))
                .build();
    }

    /**
     * The plan's ids as sent, not yet resolved: matched by their text.
     */
    private static PartyId beneficiary(LifeInsurancePolicy policy, PartyId owner, ProjectionRequest plan) {
        boolean corporation =
                plan.getCorporations().stream().anyMatch(c -> c.getId().value().equals(owner.value()));
        var named = policy.findBeneficiaryId()
                .filter(b -> plan.getPeople().stream()
                        .anyMatch(person -> person.getId().value().equals(b.value())));
        return corporation || named.isEmpty() ? owner : named.get();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withOwners(choice == 0 ? List.of() : List.of(owners.get(choice - 1)));
    }

    static Optional<Offer> open(LifeInsurancePolicy policy, ProjectionRequest plan) {
        var others = Stream.concat(
                        plan.getTaxpayers().stream().map(Taxpayer::getId),
                        plan.getCorporations().stream().map(c -> (PartyId) c.getId()))
                .filter(id -> !id.value().equals(policy.getOwnerId().value()))
                .toList();
        if (others.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Offer.builder()
                .values(PolicyOwner.builder()
                        .policyId(policy.getId())
                        .owners(others)
                        .build())
                .own(PolicyOwner.builder()
                        .policyId(policy.getId())
                        .owners(List.of(policy.getOwnerId()))
                        .build())
                .build());
    }
}
