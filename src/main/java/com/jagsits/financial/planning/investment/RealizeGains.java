package com.jagsits.financial.planning.investment;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.event.Span;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * The gain is taxed like any other (half taxable; for a corporation, half to the CDA) and the cost base rises by it; no
 * cash moves.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class RealizeGains {
    @NotNull
    @Valid
    @AllowedAmountTypes({PlanAmount.Fixed.class, PlanAmount.UnrealizedGains.class})
    @Getter(AccessLevel.NONE)
    @JsonProperty
    PlanAmount amount;
    /** In each year whose year end falls from starts to ends; empty bounds are open. */
    @Valid
    @Nullable
    PlanDate starts;

    @Valid
    @Nullable
    PlanDate ends;

    public RealizeGains normalized() {
        return withAmount(amount.normalized(Growth.inflation()));
    }

    /**
     * Realizes this year's gain in the portfolio (yearFactor: the fraction of the year, for a FIXED amount), once the
     * projection has dated its starts and ends (its EventDates).
     */
    public Money applyTo(Portfolio portfolio, Year year, Market market, Factor yearFactor) {
        return applyTo(portfolio, Years.lastDay(year), market, yearFactor);
    }

    public Money applyTo(Portfolio portfolio, LocalDate yearEnd, Market market, Factor yearFactor) {
        if (!getSpan().covers(yearEnd)) {
            return Money.ZERO;
        }
        return switch (getAmount()) {
            case PlanAmount.Fixed fixed ->
                portfolio.realize(fixed.rule(market)
                        .payment(Year.from(yearEnd), 1, 1)
                        .times(yearFactor)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            case PlanAmount.UnrealizedGains _ -> portfolio.realizeAll();
        };
    }

    @JsonIgnore
    public Span getSpan() {
        return Span.builder().starts(starts).ends(ends).build();
    }

    public RealizeGains withSpan(Span span) {
        return toBuilder().starts(span.starts()).ends(span.ends()).build();
    }

    @JsonIgnore
    public PlanAmount.Gain getAmount() {
        return amount.as(PlanAmount.Gain.class);
    }
}
