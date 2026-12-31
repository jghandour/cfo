package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.personal.attribution.CorporateAttributionBeanConfig;
import com.jagsits.financial.personal.attribution.CorporateAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionBeanConfig;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.benefit.child.ChildBenefitBeanConfig;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditBeanConfig;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.OasBeanConfig;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.personal.benefit.payment.PaymentBeanConfig;
import com.jagsits.financial.personal.registered.*;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.TaxBeanConfig;
import com.jagsits.financial.personal.tax.TaxPayments;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({
    ReferenceBeanConfig.class,
    TaxBeanConfig.class,
    OasBeanConfig.class,
    RegisteredBeanConfig.class,
    ChildBenefitBeanConfig.class,
    SalesTaxCreditBeanConfig.class,
    PaymentBeanConfig.class,
    CorporateAttributionBeanConfig.class,
    SpousalAttributionBeanConfig.class
})
public class HouseholdBeanConfig {

    @Bean
    AccountProjector accountProjector(
            TfsaLimits tfsaLimits,
            TfsaCalculator tfsaCalculator,
            FhsaCalculator fhsaCalculator,
            FhsaRules fhsaRules,
            RespCalculator respCalculator,
            RespRules respRules,
            WithdrawalLimitsCalculator withdrawalLimitsCalculator,
            RrspRules rrspRules,
            RrspCalculator rrspCalculator,
            LumpSumWithholding lumpSumWithholding,
            TaxPayments taxPayments,
            PersonalTaxEngine personalTaxEngine,
            PersonalTaxRules personalTaxRules,
            GisCalculator gisCalculator,
            OasRules oasRules,
            ChildBenefitCalculator childBenefitCalculator,
            SalesTaxCreditCalculator salesTaxCreditCalculator,
            ByProvince<ProvincialResidenceMapping> residenceMappings,
            ByProvince<ProvincialGisSupplement> gisSupplements,
            BenefitPaymentDates benefitPaymentDates,
            CorporateAttributionCalculator corporateAttributionCalculator,
            SpousalAttributionCalculator spousalAttributionCalculator) {
        return new DefaultAccountProjector(
                tfsaLimits,
                tfsaCalculator,
                fhsaCalculator,
                fhsaRules,
                respCalculator,
                respRules,
                withdrawalLimitsCalculator,
                rrspRules,
                rrspCalculator,
                lumpSumWithholding,
                taxPayments,
                personalTaxEngine,
                personalTaxRules,
                gisCalculator,
                oasRules,
                childBenefitCalculator,
                salesTaxCreditCalculator,
                residenceMappings,
                gisSupplements,
                benefitPaymentDates,
                corporateAttributionCalculator,
                spousalAttributionCalculator);
    }

    /**
     * Each province's mapping of the plan's home to the sales tax credits' residence, from the province's own config.
     */
    @Bean
    ByProvince<ProvincialResidenceMapping> residenceMappings(List<ProvincialResidenceMapping> provinces) {
        return ByProvince.of(provinces, ProvincialResidenceMapping::province);
    }
}
