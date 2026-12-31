package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * A life insurance policy's death benefit and premium: the policy's quotes, or without them its own at half, one and a
 * half and twice the benefit, the premium in proportion (an insurer prices close to a rate per $1,000 of coverage;
 * a guess until quoted). Its cost base, and a permanent policy's values by year, follow the benefit.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class PolicyAmount implements DecisionVariable {

    private static final List<BigDecimal> SCALES =
            List.of(new BigDecimal("0.5"), new BigDecimal("1.5"), BigDecimal.TWO);

    @NotNull
    @NotBlank
    PolicyId policyId;

    @NotEmpty
    List<@NotNull @Valid Coverage> coverages;

    /**
     * A death benefit and its premium (per payment, at the policy's frequency); scaled: the premium in proportion to
     * the policy's own, not quoted.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Coverage {
        @NotNull
        @Positive
        @Given
        Money deathBenefit;

        @NotNull
        @PositiveOrZero
        @Given
        Money premium;

        boolean scaled;
    }

    @Override
    public int size() {
        return coverages.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var coverage = coverages.get(choice - 1);
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withLifeInsurance(plan.getLifeInsurance().stream()
                        .map(p -> p.getId().equals(policyId)
                                ? p.withCoverage(coverage.getDeathBenefit(), coverage.getPremium())
                                : p)
                        .toList()))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withCoverages(choice == 0 ? List.of() : List.of(coverages.get(choice - 1)));
    }

    static Optional<Offer> open(LifeInsurancePolicy policy) {
        if (!policy.getDeathBenefit().isPositive()) {
            return Optional.empty();
        }
        var offered = !policy.getQuotes().isEmpty()
                ? policy.getQuotes().stream()
                        .map(q -> Coverage.builder()
                                .deathBenefit(q.getDeathBenefit())
                                .premium(q.getPremium())
                                .build())
                        .toList()
                : SCALES.stream()
                        .map(scale -> Coverage.builder()
                                .deathBenefit(policy.getDeathBenefit()
                                        .times(scale)
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                                .premium(
                                        policy.getPremium().times(scale).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                                .scaled(true)
                                .build())
                        .toList();
        var own = Coverage.builder()
                .deathBenefit(policy.getDeathBenefit())
                .premium(policy.getPremium())
                .build();
        return Optional.of(Offer.builder()
                .values(PolicyAmount.builder()
                        .policyId(policy.getId())
                        .coverages(offered)
                        .build())
                .own(PolicyAmount.builder()
                        .policyId(policy.getId())
                        .coverages(List.of(own))
                        .build())
                .build());
    }
}
