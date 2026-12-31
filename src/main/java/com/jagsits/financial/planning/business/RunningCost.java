package com.jagsits.financial.planning.business;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DatedFrequency;
import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.event.Span;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A business's cost, whoever carries it on: with no {@code frequency}, a yearly amount accrued by days like
 * {@link BusinessIncome} and booked at month end; with a {@code frequency}, each payment's amount paid on its
 * {@link Frequency#paymentDates}.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidRunningCost
public class RunningCost {
    @Nullable
    String name;
    /**
     * A year (when frequency is empty) or per payment (when set), in startDate dollars; its growth empty: with
     * inflation (the owner's normalizer: CorporationNormalizer, BusinessNormalizer).
     */
    @NotNull
    @Valid
    @AllowedAmountTypes(PlanAmount.Fixed.class)
    @Getter(AccessLevel.NONE)
    @JsonProperty
    PlanAmount amount;
    /**
     * Payment frequency for a dated cost; empty: a yearly amount accrued by days and booked at month end.
     */
    @DatedFrequency
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Frequency frequency;
    /**
     * Empty: carried on before the plan, from its taxation year's first day, as an undated business income does (the
     * owner's normalizer: CorporationNormalizer, BusinessNormalizer); accrued or paid in the run from the plan's start.
     * Required when frequency is SINGLE.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate starts;
    /**
     * Last day; empty: for the whole plan. Must be empty when frequency is SINGLE.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate ends;

    @NotNull
    @Builder.Default
    ExpenseCategory category = ExpenseCategory.GENERAL;
    /**
     * Empty, each owner's default: a corporation's, on each date, its business income while its business runs, else its
     * investment income.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    DeductibleFrom deductibleFrom;

    public Optional<Frequency> findFrequency() {
        return Optional.ofNullable(frequency);
    }

    public Optional<DeductibleFrom> findDeductibleFrom() {
        return Optional.ofNullable(deductibleFrom);
    }

    @JsonIgnore
    public PlanAmount.Fixed getAmount() {
        return amount.as(PlanAmount.Fixed.class);
    }

    public Optional<PlanDate> findStarts() {
        return Optional.ofNullable(starts);
    }

    public Optional<PlanDate> findEnds() {
        return Optional.ofNullable(ends);
    }

    @JsonIgnore
    public Span getSpan() {
        return Span.builder().starts(starts).ends(ends).build();
    }

    @JsonIgnore
    public LocalDate getStartDate() {
        return findStarts()
                .flatMap(PlanDate::findDate)
                .orElseThrow(() -> new IllegalStateException("A running cost isn't dated"));
    }

    public Optional<LocalDate> findEndDate() {
        return findEnds().map(PlanDate::getDate);
    }
}
