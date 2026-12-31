package com.jagsits.financial.planning.optimization;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.household.drawdown.RrspDeduction;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * The taxable income (startDate dollars) a person's RRSP deduction is held down to in every year, the rest carried
 * forward; 0: none, the plan deducting what saves tax.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
// Written for the page, ignored when a request sends it back.
@JsonIgnoreProperties(value = "none", allowGetters = true)
public class RrspDeductionFloor implements DecisionVariable {

    @NotNull
    @NotBlank
    PersonId personId;

    @NotEmpty
    @Given
    List<@NotNull @PositiveOrZero Money> floors;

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
        var floor = floors.get(choice - 1);
        var drawdown = variant.plan().getDrawdown();
        var deductions = drawdown.getRrspDeductions();
        var others = deductions.stream().filter(d -> !personId.equals(d.getPersonId()));
        // Their own fixed floor keeps its growth.
        PlanAmount amount = deductions.stream()
                .filter(d -> personId.equals(d.getPersonId()))
                .flatMap(d -> d.getFloor().findFixed().stream())
                .findFirst()
                .map(fixed -> fixed.withValue(floor))
                .orElseGet(() -> PlanAmount.Fixed.builder().value(floor).build());
        var held = floor.isPositive()
                ? Stream.of(
                        RrspDeduction.builder().personId(personId).floor(amount).build())
                : Stream.<RrspDeduction>empty();
        return variant.toBuilder()
                .plan(variant.plan()
                        .withDrawdown(drawdown.withRrspDeductions(
                                Stream.concat(others, held).toList())))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withFloors(choice == 0 ? List.of() : List.of(floors.get(choice - 1)));
    }

    /**
     * A person's floor: none, and each income worth filling to (a band's top, the OAS recovery threshold), but their
     * own; offered while the plan holds their deduction to nothing else (none, or a fixed floor of theirs for life).
     */
    static Optional<Offer> open(ProjectionRequest plan, PersonId personId, List<Money> fillTo) {
        var deductions = plan.getDrawdown().getRrspDeductions();
        var theirs = deductions.stream()
                .filter(d -> personId.equals(d.getPersonId()))
                .toList();
        if (deductions.stream().anyMatch(d -> d.getPersonId() == null) || theirs.size() > 1) {
            return Optional.empty();
        }
        var own = theirs.isEmpty()
                ? Optional.of(Money.ZERO)
                : theirs.stream()
                        .filter(d -> d.getStarts() == null && d.getEnds() == null)
                        .findFirst()
                        .flatMap(d -> d.getFloor().findValue());
        return own.map(o -> {
            var floors = Stream.concat(Stream.of(Money.ZERO), fillTo.stream())
                    .filter(m -> !m.equals(o))
                    .distinct()
                    .toList();
            return Offer.builder()
                    .values(RrspDeductionFloor.builder()
                            .personId(personId)
                            .floors(floors)
                            .build())
                    .own(RrspDeductionFloor.builder()
                            .personId(personId)
                            .floors(List.of(o))
                            .build())
                    .ownAt(Offer.place(floors, o))
                    .build();
        });
    }
}
