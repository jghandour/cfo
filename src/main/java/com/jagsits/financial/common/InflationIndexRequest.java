package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Given;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.time.Year;
import java.util.Map;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import tools.jackson.databind.annotation.JsonSerialize;

/**
 * An {@link InflationIndex} as a request carries it. Read as a request, Bean Validation reports each part on its own
 * field ({@code prices.rate}, {@code prices.rates[2027]}), which an index read directly couldn't: it's only built from
 * valid values. {@code index()} is {@code InflationIndex.of}, so a request made from the projection's index gets that
 * index back, with what it has worked out.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class InflationIndexRequest {

    @NotNull
    Year base;

    @Given
    @NotNull
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @JsonSerialize(using = Rate.Exact.class)
    Rate rate;

    /**
     * The years with a growth of their own over the year before: a path's, which may go past rate's range (1931's
     * -9.9%, less a spread below inflation), so each only keeps the index above nothing.
     */
    @Given
    @Builder.Default
    @JsonSerialize(contentUsing = Rate.Exact.class)
    Map<Year, @NotNull @DecimalMin(value = "-1", inclusive = false) Rate> rates = Map.of();

    public static InflationIndexRequest of(InflationIndex index) {
        return InflationIndexRequest.builder()
                .base(index.base())
                .rate(index.rate())
                .rates(index.rates())
                .build();
    }

    public InflationIndex index() {
        return InflationIndex.of(base, rate, rates);
    }
}
