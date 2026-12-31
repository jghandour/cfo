package com.jagsits.financial.realty;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.realty.RealPropertyCalculator.RealPropertyRequest;

/**
 * Wires the real property calculator and its normalizer without Spring, as {@link RealtyBeanConfig} does, and holds
 * what the real property tests share (a part a second test class needs moves here).
 */
public final class RealPropertyTestUtils {

    private static final RealtyBeanConfig CONFIG = new RealtyBeanConfig();
    private static final RealPropertyDispositions DISPOSITIONS = CONFIG.realPropertyDispositions();
    static final RealPropertyCalculator CALCULATOR =
            CONFIG.realPropertyCalculator(DISPOSITIONS, ReferenceDataTestUtils.of(), "test");
    static final RealPropertyNormalizer NORMALIZER = CONFIG.realPropertyNormalizer(ValidatorTestUtils.of());

    private RealPropertyTestUtils() {}

    public static RealPropertyDispositions dispositions() {
        return DISPOSITIONS;
    }

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static RealPropertyCalculator.RealProperty calculate(RealPropertyRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    static Money dollars(long amount) {
        return Money.of(amount);
    }
}
