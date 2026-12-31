package com.jagsits.financial.planning.corporation.model;

/** Test factory for {@link CorporationNormalizer} without Spring. */
public final class CorporationModelTestUtils {

    private static final CorporationNormalizer NORMALIZER = new CorporateModelBeanConfig().corporationNormalizer();

    private CorporationModelTestUtils() {}

    public static CorporationNormalizer normalizer() {
        return NORMALIZER;
    }
}
