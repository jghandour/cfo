package com.jagsits.financial.planning.stress;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Given;
import jakarta.validation.constraints.*;
import java.time.Year;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * The 2024 proposal's shape (Finance's legislative proposals of August 2024, s. 38.01): a corporation's and a trust's
 * gains included at rate too, the CDA taking the rest. Losses of other years are carried at the law's rate and used
 * at the year's (s. 111(1.1)).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CapitalGainsInclusionChange implements TaxRuleChange {

    @NotNull
    @Min(0)
    Integer yearsAfterStart;

    @NotNull
    @DecimalMin("0")
    @DecimalMax("1")
    @Given
    Rate rate;

    /** None: no lower tier. */
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    @Given
    Money lowerRateUpTo;

    @DecimalMin("0")
    @DecimalMax("1")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    @Given
    Rate lowerRate;

    public Optional<Money> findLowerRateUpTo() {
        return Optional.ofNullable(lowerRateUpTo);
    }

    @Override
    public void addTo(LawChanges.LawChangesBuilder law, Year startYear) {
        law.capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                .from(startYear.plusYears(yearsAfterStart))
                .rate(rate)
                .lowerRateUpTo(findLowerRateUpTo().orElse(Money.ZERO))
                .lowerRate(lowerRate)
                .build());
    }
}
