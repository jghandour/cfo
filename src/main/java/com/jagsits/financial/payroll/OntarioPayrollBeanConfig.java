package com.jagsits.financial.payroll;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PAYROLL_TAX;

import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(PayrollBeanConfig.class)
public class OntarioPayrollBeanConfig {

    @Bean
    ProvincialPayrollTax ontarioEmployerHealthTax(ReferenceData reference, TimeLimits timeLimits) {
        return new OntarioEmployerHealthTax(
                reference.read(
                        ReferenceTable.of(PAYROLL_TAX, ON),
                        "payroll/payroll-tax/on.json",
                        OntarioEmployerHealthTaxTables.class),
                timeLimits);
    }
}
