package com.jagsits.financial.personal.benefit.cpp;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Given;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidFirstPayment
@DeathAfterBirth
@WithinModelledYears
@ElectedBetween65And70
@EarnedOnce
@DivisionsTookPlace
public class CppEstimateRequest {

    @NotNull
    LocalDate birthDate;

    @NotNull
    @Valid
    CppPensionSource source;

    /**
     * Prices' and wages' growth each year from asOfYear where prices or wages are empty: the YMPE (and future
     * earnings, if indexed) beyond the published years, the pension in pay, and the deflator of real amounts.
     */
    @NotNull
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @Given
    Rate inflationRate;

    /**
     * The year whose dollars the real amounts are in. Defaults to the current year.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Year asOfYear;

    @NotNull
    @Valid
    CppCalculator.Starts starts;

    /**
     * The prices real amounts are deflated by, and that the pension in pay follows after the Pension Index's published
     * ratios (s. 43, reference/cpp/retirement-pension.json), standing in for it; empty: inflationRate's from asOfYear.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    InflationIndexRequest prices;

    /**
     * The wages the YMPE follows beyond the published years (s. 18); empty: inflationRate's from asOfYear.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    InflationIndexRequest wages;

    public Optional<Year> findAsOfYear() {
        return Optional.ofNullable(asOfYear);
    }

    @JsonIgnore
    public Year getAsOfYear() {
        return findAsOfYear()
                .orElseThrow(() -> new IllegalStateException("No as-of year until the normalizer fills it in"));
    }

    public Optional<InflationIndexRequest> findPrices() {
        return Optional.ofNullable(prices);
    }

    public Optional<InflationIndexRequest> findWages() {
        return Optional.ofNullable(wages);
    }
}
