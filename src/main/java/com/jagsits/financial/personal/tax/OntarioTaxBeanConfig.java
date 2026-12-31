package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PAYROLL_NON_PERIODIC;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PERSONAL_TAX;

import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(TaxBeanConfig.class)
public class OntarioTaxBeanConfig {

    @Bean
    IndexedByYear<OntarioTaxTables> ontarioTaxTables(
            ReferenceData reference, IndexedByYear<TaxTables.Federal> federalTaxTables) {
        var ontario = reference.byYear(
                ReferenceTable.of(PERSONAL_TAX, ON), "tax/personal/{year}/on.json", OntarioTaxTables.class);
        ByYear.requireSameYears("tax/personal", federalTaxTables.published(), ontario);
        return IndexedByYear.of(IndexedByYear.requireRoundsToPublished("tax/personal", ontario));
    }

    @Bean
    ProvincialTax ontarioTax(IndexedByYear<OntarioTaxTables> ontarioTaxTables) {
        return new OntarioTax(ontarioTaxTables);
    }

    @Bean
    ProvincialTrustTax ontarioTrustTax(IndexedByYear<OntarioTaxTables> ontarioTaxTables) {
        return new OntarioTrustTax(ontarioTaxTables);
    }

    @Bean
    ProvincialWithholding ontarioWithholding(
            ReferenceData reference, IndexedByYear<OntarioTaxTables> ontarioTaxTables) {
        return new OntarioWithholding(
                ontarioTaxTables,
                reference.read(
                        ReferenceTable.of(PAYROLL_NON_PERIODIC, ON),
                        "payroll/non-periodic/on.json",
                        OntarioNonPeriodicTables.class));
    }
}
