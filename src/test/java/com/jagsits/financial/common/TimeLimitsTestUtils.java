package com.jagsits.financial.common;

import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import java.util.List;

/** Test factory for {@link TimeLimits} without Spring. */
public final class TimeLimitsTestUtils {

    private TimeLimitsTestUtils() {}

    public static TimeLimits of() {
        var reference = ReferenceDataTestUtils.of();
        return new CommonBeanConfig()
                .timeLimits(reference, List.of(new OntarioHolidaysBeanConfig().ontarioHolidays(reference)));
    }
}
