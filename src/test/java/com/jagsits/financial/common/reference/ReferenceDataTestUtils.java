package com.jagsits.financial.common.reference;

import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

public final class ReferenceDataTestUtils {

    private ReferenceDataTestUtils() {}

    public static ReferenceData of() {
        return new DefaultReferenceData(new PathMatchingResourcePatternResolver());
    }
}
