package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

/** The FHSA calculator and its normalizer as the application wires them, without Spring; the clock is in 2026. */
final class FhsaTestUtils {

    static final FhsaRules RULES = new RegisteredBeanConfig().fhsaRules(ReferenceDataTestUtils.of());
    static final ByProvince<ProvincialLumpSumWithholding> PROVINCES = ByProvince.of(
            List.of(new OntarioRegisteredBeanConfig().ontarioLumpSumWithholding(ReferenceDataTestUtils.of())),
            ProvincialLumpSumWithholding::province);
    static final LumpSumWithholding WITHHOLDING =
            new DefaultLumpSumWithholding(new RegisteredBeanConfig().rrspRules(ReferenceDataTestUtils.of()), PROVINCES);
    static final FhsaCalculator CALCULATOR = new DefaultFhsaCalculator(RULES, WITHHOLDING, "test");
    static final FhsaNormalizer NORMALIZER = new DefaultFhsaNormalizer(
            ValidatorTestUtils.of(
                    Map.of(CarryforwardWithinCap.Validator.class, () -> new CarryforwardWithinCap.Validator(RULES)),
                    CALCULATOR),
            Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC),
            CALCULATOR);

    private FhsaTestUtils() {}

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static FhsaResponse calculate(FhsaRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }
}
