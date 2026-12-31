package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.PersonalTaxRulesTestUtils;
import java.util.Map;

/** Wires the spousal attribution calculator and normalizer without Spring. */
final class SpousalAttributionTestUtils {

    private static final PersonalTaxRules TAX_RULES = PersonalTaxRulesTestUtils.of();
    private static final SpousalAttributionBeanConfig CONFIG = new SpousalAttributionBeanConfig();

    static final DefaultSpousalAttributionCalculator CALCULATOR =
            (DefaultSpousalAttributionCalculator) CONFIG.spousalAttributionCalculator("test", TAX_RULES);
    static final SpousalAttributionNormalizer NORMALIZER =
            new DefaultSpousalAttributionNormalizer(ValidatorTestUtils.of(Map.of(), CALCULATOR));

    private SpousalAttributionTestUtils() {}

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static SpousalAttributionResponse calculate(SpousalAttributionRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }
}
