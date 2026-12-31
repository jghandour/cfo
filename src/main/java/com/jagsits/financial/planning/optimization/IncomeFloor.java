package com.jagsits.financial.planning.optimization;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * An income target's floor (startDate dollars), what the person's taxable income is topped up to each year; 0: none.
 * Held at the target's ceiling, so a floor and a ceiling searched together never cross.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
// Written for the page, ignored when a request sends it back.
@JsonIgnoreProperties(value = "none", allowGetters = true)
public class IncomeFloor implements SteppedVariable {

    /** What a page's search finds a floor or ceiling between the listed ones to: the owner's convention. */
    static final Money OFFERED_STEP = Money.of(1000);

    @NotNull
    @NotBlank
    IncomeTargetId targetId;

    @NotEmpty
    @Given
    List<@NotNull @PositiveOrZero Money> floors;

    /** The floors between the listed ones a search also tries are its multiples; none: the listed ones alone. */
    @Positive
    @Given
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money step;

    @JsonProperty("none")
    public List<Boolean> none() {
        return floors.stream().map(Money::isZero).toList();
    }

    @Override
    public int size() {
        return floors.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var floor = floor(choice);
        return variant.withIncomeTarget(
                targetId,
                t -> t.withFloorValue(t.findCeilingValue().map(floor::min).orElse(floor)));
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withFloors(choice == 0 ? List.of() : List.of(floor(choice))).withStep(null);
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
                    .flatMap(IncomeTarget::findFloorValue)
                    .map(Money::amount);
        }
        return Optional.of(floor(choice).amount());
    }

    private Money floor(int choice) {
        return isStepped(choice) ? requireNonNull(step).times(multiple(choice)) : floors.get(choice - 1);
    }

    /**
     * A target with a floor: none, and each income worth filling to (a band's top, the OAS recovery threshold) up to
     * its ceiling, but its own.
     */
    static Optional<Offer> open(IncomeTarget target, List<Money> fillTo) {
        return target.findFloorValue().flatMap(own -> {
            var floors = Stream.concat(Stream.of(Money.ZERO), fillTo.stream())
                    .filter(m -> !m.equals(own)
                            && target.findCeilingValue()
                                    .map(c -> !m.isGreaterThan(c))
                                    .orElse(true))
                    .distinct()
                    .toList();
            if (floors.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(Offer.builder()
                    .values(IncomeFloor.builder()
                            .targetId(target.getId())
                            .floors(floors)
                            .step(OFFERED_STEP)
                            .build())
                    .own(IncomeFloor.builder()
                            .targetId(target.getId())
                            .floors(List.of(own))
                            .build())
                    .ownAt(Offer.place(floors, own))
                    .build());
        });
    }
}
