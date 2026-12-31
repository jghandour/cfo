package com.jagsits.financial.app;

import com.jagsits.financial.accounting.compliance.OntarioComplianceBeanConfig;
import com.jagsits.financial.common.OntarioHolidaysBeanConfig;
import com.jagsits.financial.common.OntarioInsuranceBeanConfig;
import com.jagsits.financial.corporate.tax.OntarioCorporateTaxBeanConfig;
import com.jagsits.financial.estate.OntarioEstateBeanConfig;
import com.jagsits.financial.hst.OntarioHstBeanConfig;
import com.jagsits.financial.payroll.OntarioPayrollBeanConfig;
import com.jagsits.financial.personal.benefit.child.OntarioChildBenefitBeanConfig;
import com.jagsits.financial.personal.benefit.credit.OntarioSalesTaxCreditBeanConfig;
import com.jagsits.financial.personal.benefit.oas.OntarioGainsBeanConfig;
import com.jagsits.financial.personal.registered.OntarioRegisteredBeanConfig;
import com.jagsits.financial.personal.tax.OntarioTaxBeanConfig;
import com.jagsits.financial.planning.household.projector.OntarioHouseholdBeanConfig;
import com.jagsits.financial.realty.OntarioRealtyBeanConfig;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({
    OntarioTaxBeanConfig.class,
    OntarioGainsBeanConfig.class,
    OntarioChildBenefitBeanConfig.class,
    OntarioSalesTaxCreditBeanConfig.class,
    OntarioPayrollBeanConfig.class,
    OntarioCorporateTaxBeanConfig.class,
    OntarioHstBeanConfig.class,
    OntarioHolidaysBeanConfig.class,
    OntarioEstateBeanConfig.class,
    OntarioRegisteredBeanConfig.class,
    OntarioHouseholdBeanConfig.class,
    OntarioInsuranceBeanConfig.class,
    OntarioRealtyBeanConfig.class,
    OntarioComplianceBeanConfig.class
})
public class OntarioBeanConfig {}
