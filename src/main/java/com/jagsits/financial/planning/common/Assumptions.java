package com.jagsits.financial.planning.common;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Given;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.time.Year;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class Assumptions {

    @NotNull
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @Given
    Rate inflationRate;

    /**
     * Average wages' growth, nominal: what the YMPE, YAMPE, EI maximum and RRSP dollar limit follow beyond the
     * published years, and an amount growing with wages. Empty: filled in by the normalizer (PlanNormalizer).
     */
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Rate wageGrowthRate;

    /**
     * Shelter costs (rent, property tax, home insurance and upkeep): what an expense growing with shelter follows, and
     * a principal residence without its own growth. Empty: filled in by the normalizer (PlanNormalizer).
     */
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Rate shelterRate;

    /**
     * What the law indexes to the CPI: tax brackets and credits, benefits and their thresholds, CPP and OAS in pay, the
     * TFSA limit. Empty: inflation (PlanNormalizer), as the statutes index; below it, their real value erodes.
     */
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Rate indexationRate;

    /**
     * Nominal annual return, net of fees, for investment accounts and a corporation's investments without their own
     * annualReturnRate; empty: each investment account needs its own, and a corporation's investments earn none.
     */
    @DecimalMin("-0.5")
    @DecimalMax("0.5")
    @Nullable
    @Given
    Rate annualReturnRate;

    /**
     * Interest on chequing accounts (a corporation's too) without their own annualReturnRate; empty: none.
     */
    @Builder.Default
    @NotNull
    @DecimalMin("-0.5")
    @DecimalMax("0.5")
    @Given
    Rate chequingReturnRate = Rate.ZERO;

    /**
     * Interest on savings accounts without their own annualReturnRate; empty: none.
     */
    @Builder.Default
    @NotNull
    @DecimalMin("-0.5")
    @DecimalMax("0.5")
    @Given
    Rate savingsReturnRate = Rate.ZERO;

    /** Bank prime lending rate, used by debts configured with a primeSpreadRate; empty: none. */
    @DecimalMin("0")
    @DecimalMax("0.5")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Rate primeRate;

    public Optional<Rate> findPrimeRate() {
        return Optional.ofNullable(primeRate);
    }

    InflationIndex inflationIndex(Year base) {
        return InflationIndex.of(base, inflationRate);
    }

    public Optional<Rate> findWageGrowthRate() {
        return Optional.ofNullable(wageGrowthRate);
    }

    @JsonIgnore
    public Rate getWageGrowthRate() {
        return findWageGrowthRate()
                .orElseThrow(() -> new IllegalStateException("The wage growth rate isn't normalized"));
    }

    public Optional<Rate> findShelterRate() {
        return Optional.ofNullable(shelterRate);
    }

    @JsonIgnore
    public Rate getShelterRate() {
        return findShelterRate().orElseThrow(() -> new IllegalStateException("The shelter rate isn't normalized"));
    }

    public Optional<Rate> findIndexationRate() {
        return Optional.ofNullable(indexationRate);
    }

    @JsonIgnore
    public Rate getIndexationRate() {
        return findIndexationRate()
                .orElseThrow(() -> new IllegalStateException("The indexation rate isn't normalized"));
    }

    /**
     * The wage index, 1 in {@code base}: average weekly earnings, which the YMPE, YAMPE, EI maximum and RRSP dollar
     * limit follow (CPP Act s. 18, EI Act s. 4(2), ITA s. 147.1(1) "money purchase limit").
     */
    InflationIndex wageIndex(Year base) {
        return InflationIndex.of(base, getWageGrowthRate());
    }
}
