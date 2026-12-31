package com.jagsits.financial.planning.investment;

import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.InvestmentId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Map;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/**
 * Holdings kept to target shares of their value: a purchase buys those under their target (against the value after
 * it), in proportion to how far under; a sale takes from those over, in proportion to how far over; once on target,
 * both by the shares. An investment without a weight is weighted 0: sold first, never bought. With a yearly
 * {@link Rebalance}, December 31 also trades them back to their targets.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
@WeightsAddUpToOne
public final class TargetWeightsTrading extends Trading {

    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid Weight> weights = List.of();

    @NotNull
    @Builder.Default
    Rebalance rebalance = Rebalance.NONE;

    @Override
    public Type getType() {
        return Type.TARGET_WEIGHTS;
    }

    @Override
    TradingRule rule(List<Investment> investments) {
        Map<InvestmentId, Rate> byInvestment =
                weights.stream().collect(toMap(Weight::getInvestmentId, Weight::getShare));
        return new TargetWeightsRule(
                investments.stream()
                        .map(i -> byInvestment.getOrDefault(i.getId(), Rate.ZERO))
                        .toArray(Rate[]::new),
                rebalance);
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Weight {

        @NotNull
        @NotBlank
        InvestmentId investmentId;

        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        @Given
        Rate share;
    }
}
