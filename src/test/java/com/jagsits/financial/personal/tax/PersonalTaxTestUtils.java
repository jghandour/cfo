package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.TimeLimitsTestUtils;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.payroll.IncomeTaxWithholding;
import com.jagsits.financial.payroll.ReturnTax;
import java.util.List;

/**
 * Test factory for what the payroll calculators take of the personal tax, without Spring, as {@link TaxBeanConfig} and
 * {@link OntarioTaxBeanConfig} wire them: the withholding at source and a return's tax, with Ontario's.
 */
public final class PersonalTaxTestUtils {

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final TaxBeanConfig CONFIG = new TaxBeanConfig();
    private static final OntarioTaxBeanConfig ONTARIO = new OntarioTaxBeanConfig();

    private static final IndexedByYear<TaxTables.Federal> FEDERAL = CONFIG.federalTaxTables(REFERENCE);
    private static final IndexedByYear<OntarioTaxTables> ONTARIO_TABLES = ONTARIO.ontarioTaxTables(REFERENCE, FEDERAL);

    private PersonalTaxTestUtils() {}

    public static IncomeTaxWithholding incomeTaxWithholding() {
        return CONFIG.incomeTaxWithholding(
                ReferenceDataTestUtils.of(),
                FEDERAL,
                CONFIG.provincialWithholdings(
                        List.of(ONTARIO.ontarioWithholding(ReferenceDataTestUtils.of(), ONTARIO_TABLES))));
    }

    public static ReturnTax returnTax() {
        return CONFIG.returnTax(CONFIG.taxEngine(
                FEDERAL,
                ByProvince.of(List.of(ONTARIO.ontarioTax(ONTARIO_TABLES)), ProvincialTax::province),
                ByProvince.of(List.of(ONTARIO.ontarioTrustTax(ONTARIO_TABLES)), ProvincialTrustTax::province),
                CONFIG.pensionSplitSearch(),
                CONFIG.taxPayments(ReferenceDataTestUtils.of(), TimeLimitsTestUtils.of())));
    }
}
