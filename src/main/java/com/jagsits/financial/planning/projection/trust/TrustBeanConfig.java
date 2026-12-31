package com.jagsits.financial.planning.projection.trust;

import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.corporate.tax.CorporateTaxBeanConfig;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.estate.EstateBeanConfig;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator;
import com.jagsits.financial.personal.attribution.CorporateAttributionBeanConfig;
import com.jagsits.financial.personal.attribution.CorporateAttributionRules;
import com.jagsits.financial.personal.attribution.SpousalAttributionBeanConfig;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.shareholder.ShareholderDebtBeanConfig;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.TaxBeanConfig;
import com.jagsits.financial.personal.tax.TaxPayments;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({
    TaxBeanConfig.class,
    EstateBeanConfig.class,
    CorporateTaxBeanConfig.class,
    CorporateAttributionBeanConfig.class,
    SpousalAttributionBeanConfig.class,
    ShareholderDebtBeanConfig.class
})
public class TrustBeanConfig {

    /** The one TrustAttributions, shared by the trusts' years and the rounds' handles: it holds nothing of a run. */
    @Bean
    TrustProjector trustProjector(
            EstateIncomeTaxCalculator estateIncomeTaxCalculator,
            TaxPayments taxPayments,
            CorporateTaxCalculator corporateTaxCalculator,
            PersonalTaxRules personalTaxRules,
            SpousalAttributionCalculator spousalAttributionCalculator,
            CorporateAttributionRules corporateAttributionRules,
            Undated<PrescribedRates> prescribedRates) {
        var attributions = new TrustAttributions(
                spousalAttributionCalculator, prescribedRates, corporateAttributionRules.getDesignatedPersonUnderAge());
        return new DefaultTrustProjector(
                attributions,
                new TrustYears(
                        estateIncomeTaxCalculator,
                        taxPayments,
                        attributions,
                        corporateTaxCalculator,
                        personalTaxRules));
    }
}
