package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.corporate.association.AssociationBeanConfig;
import com.jagsits.financial.corporate.tax.CorporateTaxBeanConfig;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.hst.HstBeanConfig;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.payroll.PayrollBeanConfig;
import com.jagsits.financial.payroll.PayrollCalculator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({
    AssociationBeanConfig.class,
    CapitalPropertyBeanConfig.class,
    CorporateTaxBeanConfig.class,
    HstBeanConfig.class,
    PayrollBeanConfig.class
})
public class CorporateProjectorBeanConfig {

    @Bean
    CorporateProjector corporateProjector(
            CorporateTaxCalculator corporateTaxCalculator,
            CorporateTaxRules corporateTaxRules,
            CapitalPropertyRules capitalPropertyRules,
            HstCalculator hstCalculator,
            PayrollCalculator payrollCalculator) {
        return new DefaultCorporateProjector(
                corporateTaxCalculator, corporateTaxRules, capitalPropertyRules, hstCalculator, payrollCalculator);
    }
}
