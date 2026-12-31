package com.jagsits.financial.planning.person;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import org.jspecify.annotations.Nullable;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = EstimateCppPension.class, name = "ESTIMATE"),
    @JsonSubTypes.Type(value = EarningsCppPension.class, name = "EARNINGS")
})
public abstract sealed class CppPension permits EstimateCppPension, EarningsCppPension {

    /**
     * The month after this date or event, held between the months after the person turns 60 and 70 (reference/cpp).
     * Empty: the standard age.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate starts;

    /** Elected (form CPT30) to stop contributing once 65 and receiving the pension. */
    boolean stopsContributing;

    /**
     * A year's (12 × the monthly amounts Service Canada pays), in startDate dollars. Indexed each January as the
     * pension is (CPP Act s. 59.1, 45(2)); not shared and not in a survivor's pension.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money postRetirementBenefitsInPay = Money.ZERO;

    public Optional<PlanDate> findStarts() {
        return Optional.ofNullable(starts);
    }

    @JsonIgnore
    public PlanDate getStarts() {
        return findStarts().orElseThrow(() -> new IllegalStateException("CPP start isn't normalized"));
    }

    @JsonIgnore
    public abstract Type getType();

    public enum Type {
        ESTIMATE,
        EARNINGS
    }

    public abstract CppPensionBuilder<?, ?> toBuilder();
}
