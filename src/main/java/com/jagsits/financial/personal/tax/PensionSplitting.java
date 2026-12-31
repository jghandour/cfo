package com.jagsits.financial.personal.tax;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.PersonId;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * How much of a couple's eligible pension income moves from one spouse to the other (ITA s. 60.03), by "_type": none
 * (NOT_ELECTED), the giver and amount that leave the couple the least tax each year (LEAST_TAX), or a fixed share of what one
 * spouse may move (SHARE_OF_THE_MAXIMUM: what the couple elects on form T1032). A split needs a couple alive in the year and a giver
 * old enough for the pension amount with eligible pension income.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = PensionSplitting.NotElected.class, name = "NOT_ELECTED"),
    @JsonSubTypes.Type(value = PensionSplitting.LeastTax.class, name = "LEAST_TAX"),
    @JsonSubTypes.Type(value = PensionSplitting.ShareOfTheMaximum.class, name = "SHARE_OF_THE_MAXIMUM")
})
public sealed interface PensionSplitting {

    PensionSplitting NOT_ELECTED = NotElected.builder().build();
    PensionSplitting LEAST_TAX = LeastTax.builder().build();

    /**
     * The spouse a split named in the request moves pension income from (SHARE_OF_THE_MAXIMUM); none when the engine finds or skips
     * it.
     */
    Optional<PersonId> findPensionerId();

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class NotElected implements PensionSplitting {

        @Override
        public Optional<PersonId> findPensionerId() {
            return Optional.empty();
        }
    }

    /**
     * The split that leaves the couple the least tax; of those within {@link #NEAR_THE_LEAST} of it, the one nearest
     * last year's (each taxpayer's {@code splitPensionDeductionLastYear}, the owner's rule, 2026-11-17: a cent
     * shouldn't turn the split around from one year to the next).
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class LeastTax implements PensionSplitting {

        /** How far above the least a couple's tax may be and still count as the least. */
        public static final Money NEAR_THE_LEAST = Money.of("0.05");

        @Override
        public Optional<PersonId> findPensionerId() {
            return Optional.empty();
        }
    }

    /**
     * A share of what {@code pensionerId} may move each year (the year's maximum share of their eligible pension income).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class ShareOfTheMaximum implements PensionSplitting {

        @NotNull
        @NotBlank
        PersonId pensionerId;

        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        @Given
        Rate share;

        @Override
        // Validation reads it before a missing giver is reported.
        @SuppressWarnings("OptionalOfNullableMisuse")
        public Optional<PersonId> findPensionerId() {
            return Optional.ofNullable(pensionerId);
        }
    }
}
