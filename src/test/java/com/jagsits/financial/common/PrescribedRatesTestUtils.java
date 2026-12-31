package com.jagsits.financial.common;

import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.Undated;

/** Test factory for {@link PrescribedRates} without Spring. */
public final class PrescribedRatesTestUtils {

    private PrescribedRatesTestUtils() {}

    public static Undated<PrescribedRates> of() {
        return new CommonBeanConfig().prescribedRates(ReferenceDataTestUtils.of());
    }
}
