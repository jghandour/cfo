package com.jagsits.financial.planning.business;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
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
 * A business's yearly income before the running costs and expenses the plan lists apart (a corporation's, its yearly
 * profit), whoever carries it on, earned evenly over the days between its dates: an accrual by days, not a payment at a
 * {@link com.jagsits.financial.planning.event.Scheduled} frequency. Its HST's sales are their own figure.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class BusinessIncome {
    /**
     * A year, in startDate dollars; its growth empty: none, the same nominal amount (the owner's normalizer:
     * CorporationNormalizer). Its HST sales and costs grow the same.
     */
    @NotNull
    @Valid
    @AllowedAmountTypes(PlanAmount.Fixed.class)
    @Getter(AccessLevel.NONE)
    @JsonProperty
    PlanAmount amount;
    /**
     * Empty: carried on before the plan, each fiscal year whole; the plan books what it earns from its start.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate starts;
    /** Last day earned; empty, for the whole plan. */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate ends;

    @Valid
    @Nullable
    Hst hst;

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

    /** Empty: carried on before the plan. */
    public Optional<LocalDate> findStartDate() {
        return findStarts()
                .map(s -> s.findDate().orElseThrow(() -> new IllegalStateException("A business income isn't dated")));
    }

    public Optional<LocalDate> findEndDate() {
        return findEnds().map(PlanDate::getDate);
    }
}
