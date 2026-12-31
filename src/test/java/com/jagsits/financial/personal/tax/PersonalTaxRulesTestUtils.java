package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import java.util.List;

/** Test factory for {@link PersonalTaxRules} without Spring. */
public final class PersonalTaxRulesTestUtils {

    private PersonalTaxRulesTestUtils() {}

    public static PersonalTaxRules of() {
        var config = new TaxBeanConfig();
        return config.personalTaxRules(
                config.federalTaxTables(ReferenceDataTestUtils.of()),
                ByProvince.of(List.of(), ProvincialTax::province));
    }
}
