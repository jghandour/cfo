package com.jagsits.financial.planning.budget;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.form.Given;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** E.g. 1.5 for 150%. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidAgeRange
public class ScheduleSegment {

    @PositiveOrZero
    int fromAge;

    /** Null: for life. */
    @Nullable
    Integer toAge;

    @NotNull
    @DecimalMin("0")
    @DecimalMax("10")
    @Given
    Factor factor;

    boolean covers(int age) {
        return age >= fromAge && (toAge == null || age <= toAge);
    }
}
