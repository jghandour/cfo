package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CORPORATE_TAX;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CORPORATE_TAX_PAYMENTS;

import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(CorporateTaxBeanConfig.class)
public class OntarioCorporateTaxBeanConfig {

    @Bean
    ProvincialCorporateTax ontarioCorporateTax(ReferenceData reference, ByYear<CorporateTaxTables> corporateTaxTables) {
        var ontario = reference.byYear(
                ReferenceTable.of(CORPORATE_TAX, ON),
                "tax/corporate/{year}/on.json",
                CorporateTaxTables.Provincial.class);
        ByYear.requireSameYears("tax/corporate", corporateTaxTables, ontario);
        var payments = reference.read(
                ReferenceTable.of(CORPORATE_TAX_PAYMENTS, ON),
                "tax/corporate/payments/on.json",
                CorporateTaxTables.ProvincialPayments.class);
        return new OntarioCorporateTax(ontario, payments);
    }
}
