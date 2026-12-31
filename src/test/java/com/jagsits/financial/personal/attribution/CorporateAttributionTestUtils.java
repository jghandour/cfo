package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.PersonalTaxRulesTestUtils;
import java.util.Map;

/** Wires the corporate attribution calculator and normalizer without Spring. */
final class CorporateAttributionTestUtils {

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final PersonalTaxRules TAX_RULES = PersonalTaxRulesTestUtils.of();
    private static final CorporateAttributionBeanConfig CONFIG = new CorporateAttributionBeanConfig();

    static final CorporateAttributionRules RULES =
            CorporateAttributionBeanConfig.corporateAttributionRules(REFERENCE).file();
    static final DefaultCorporateAttributionCalculator CALCULATOR =
            (DefaultCorporateAttributionCalculator) CONFIG.corporateAttributionCalculator("test", TAX_RULES, REFERENCE);
    static final CorporateAttributionNormalizer NORMALIZER =
            new DefaultCorporateAttributionNormalizer(ValidatorTestUtils.of(Map.of(), CALCULATOR));

    private CorporateAttributionTestUtils() {}

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static CorporateAttributionResponse calculate(CorporateAttributionRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }
}
