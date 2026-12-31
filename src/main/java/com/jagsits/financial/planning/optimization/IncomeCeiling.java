package com.jagsits.financial.planning.optimization;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.ReadsTheAmount;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.IncomeTargetId;
import com.jagsits.financial.planning.household.drawdown.IncomeTarget;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * An income target's ceiling (startDate dollars), what the person's RRSP and RRIF draws for a shortfall stop at. Held
 * at the target's floor, so a floor and a ceiling searched together never cross.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class IncomeCeiling implements SteppedVariable {

    @NotNull
    @NotBlank
    IncomeTargetId targetId;

    @NotEmpty
    @Given
    List<@NotNull @PositiveOrZero Money> ceilings;

    /** The ceilings between the listed ones a search also tries are its multiples; none: the listed ones alone. */
    @Positive
    @Given
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money step;

    @Override
    public int size() {
        return ceilings.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var ceiling = ceiling(choice);
        return variant.withIncomeTarget(
                targetId,
                t -> t.withCeilingValue(t.findFloorValue().map(ceiling::max).orElse(ceiling)));
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withCeilings(choice == 0 ? List.of() : List.of(ceiling(choice))).withStep(null);
    }

    @Override
    @ReadsTheAmount("a search variable: the choices' step")
    public Optional<BigDecimal> findStep() {
        return Optional.ofNullable(step).map(Money::amount);
    }

    @ReadsTheAmount("a search variable: the choice's position")
    @Override
    public Optional<BigDecimal> position(ProjectionRequest plan, int choice) {
        if (choice == 0) {
            return plan.getDrawdown().getIncomeTargets().stream()
                    .filter(t -> t.getId().equals(targetId))
                    .findFirst()
                    .flatMap(IncomeTarget::findCeilingValue)
                    .map(Money::amount);
        }
        return Optional.of(ceiling(choice).amount());
    }

    private Money ceiling(int choice) {
        return isStepped(choice) ? requireNonNull(step).times(multiple(choice)) : ceilings.get(choice - 1);
    }

    /**
     * A target with a ceiling: each income worth filling to (a band's top, the OAS recovery threshold) from its floor,
     * but its own.
     */
    static Optional<Offer> open(IncomeTarget target, List<Money> fillTo) {
        return target.findCeilingValue().flatMap(own -> {
            var ceilings = fillTo.stream()
                    .filter(m -> !m.equals(own)
                            && target.findFloorValue()
                                    .map(f -> !m.isLessThan(f))
                                    .orElse(true))
                    .distinct()
                    .toList();
            if (ceilings.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(Offer.builder()
                    .values(IncomeCeiling.builder()
                            .targetId(target.getId())
                            .ceilings(ceilings)
                            .step(IncomeFloor.OFFERED_STEP)
                            .build())
                    .own(IncomeCeiling.builder()
                            .targetId(target.getId())
                            .ceilings(List.of(own))
                            .build())
                    .ownAt(Offer.place(ceilings, own))
                    .build());
        });
    }
}
