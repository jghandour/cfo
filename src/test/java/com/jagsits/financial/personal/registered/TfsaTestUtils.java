package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

/** The TFSA calculator and its normalizer as the application wires them, without Spring; the clock is in 2026. */
final class TfsaTestUtils {

    static final TfsaLimits LIMITS = new RegisteredBeanConfig().tfsaLimits(ReferenceDataTestUtils.of());
    static final TfsaCalculator CALCULATOR = new DefaultTfsaCalculator(LIMITS, "test");
    static final TfsaNormalizer NORMALIZER = new DefaultTfsaNormalizer(
            ValidatorTestUtils.of(CALCULATOR), Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC));

    private TfsaTestUtils() {}

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static TfsaResponse calculate(TfsaRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }
}
