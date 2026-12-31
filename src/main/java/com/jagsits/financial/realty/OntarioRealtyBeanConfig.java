package com.jagsits.financial.realty;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.LAND_TRANSFER_TAX;

import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(RealtyBeanConfig.class)
public class OntarioRealtyBeanConfig {

    @Bean
    ProvincialLandTransferTax ontarioLandTransferTax(ReferenceData reference) {
        var tables = reference.read(
                ReferenceTable.of(LAND_TRANSFER_TAX, ON), "tax/realty/ltt-on.json", OntarioLandTransferTaxTables.class);
        return new OntarioLandTransferTax(tables.file(), tables.used());
    }
}
