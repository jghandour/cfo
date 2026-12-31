package com.jagsits.financial.realty;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.realty.LandTransferTaxCalculator.LandTransferTaxRequest;
import java.util.List;
import java.util.Map;

/** Wires the land transfer tax calculator and its normalizer without Spring, as the province's bean config does. */
final class LandTransferTaxTestUtils {

    private static final ProvincialLandTransferTax ONTARIO =
            new OntarioRealtyBeanConfig().ontarioLandTransferTax(ReferenceDataTestUtils.of());
    private static final ByProvince<ProvincialLandTransferTax> PROVINCES =
            ByProvince.of(List.of(ONTARIO), ProvincialLandTransferTax::province);
    static final LandTransferTaxCalculator CALCULATOR = new DefaultLandTransferTaxCalculator(PROVINCES, "test");
    static final LandTransferTaxNormalizer NORMALIZER = new DefaultLandTransferTaxNormalizer(ValidatorTestUtils.of(
            Map.of(ValidLandTransferTax.Validator.class, () -> new ValidLandTransferTax.Validator(PROVINCES)),
            CALCULATOR));

    private LandTransferTaxTestUtils() {}

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static LandTransferTaxCalculator.LandTransferTax calculate(LandTransferTaxRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }
}
