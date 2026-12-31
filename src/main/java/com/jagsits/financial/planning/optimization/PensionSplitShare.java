package com.jagsits.financial.planning.optimization;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.*;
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
 * The share of what a spouse may split (ITA s. 60.03: half their eligible pension income) moved to the other every
 * year, in place of the couple's lowest tax each year (or none, when the plan doesn't split).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class PensionSplitShare implements SteppedVariable {

    /** None to the most the giver may move (the plan's own rule is the search's choice 0). */
    private static final List<Rate> OFFERED_SHARES =
            Stream.of("0", "0.25", "0.5", "0.75", "1").map(Rate::of).toList();

    /** What a page's search finds a share between the listed ones to: the owner's convention. */
    private static final Rate OFFERED_STEP = Rate.of("0.05");

    @NotNull
    @NotBlank
    PersonId fromId;

    @NotEmpty
    @Builder.Default
    @Given
    List<@NotNull @DecimalMin("0") @DecimalMax("1") Rate> shares = List.of();

    /** The shares between the listed ones a search also tries are its multiples; none: the listed ones alone. */
    @DecimalMin("0.0001")
    @DecimalMax("1")
    @Given
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Rate stepShare;

    @Override
    public int size() {
        return shares.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var split = PensionSplitting.ShareOfTheMaximum.builder()
                .pensionerId(fromId)
                .share(share(choice))
                .build();
        return variant.toBuilder()
                .decisions(variant.decisions().toBuilder()
                        .pensionSplits(variant.everyYear(_ -> split))
                        .build())
                .build();
    }

    @Override
    public boolean changesPlan() {
        return false;
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withShares(choice == 0 ? List.of() : List.of(share(choice))).withStepShare(null);
    }

    @Override
    public Optional<BigDecimal> findStep() {
        return Optional.ofNullable(stepShare).map(Rate::value);
    }

    /** The plan's own is its rule, on no line. */
    @Override
    public Optional<BigDecimal> position(ProjectionRequest plan, int choice) {
        return choice == 0 ? Optional.empty() : Optional.of(share(choice).value());
    }

    private Rate share(int choice) {
        return isStepped(choice)
                ? Rate.of(requireNonNull(stepShare).value().multiply(BigDecimal.valueOf(multiple(choice))))
                : shares.get(choice - 1);
    }

    /** For each person with a spouse. */
    static List<Offer> offers(PlanCalendar calendar) {
        return calendar.normalized().getTaxpayers().stream()
                .filter(t -> calendar.events().findPartner(t.getId()).isPresent())
                .map(t -> Offer.builder()
                        .values(PensionSplitShare.builder()
                                .fromId(t.getId())
                                .shares(OFFERED_SHARES)
                                .stepShare(OFFERED_STEP)
                                .build())
                        // The plan's own is its rule, not a share.
                        .own(PensionSplitShare.builder().fromId(t.getId()).build())
                        .build())
                .toList();
    }
}
