package com.jagsits.financial.personal.attribution;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CORPORATE_ATTRIBUTION_RULES;

import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.TaxBeanConfig;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class, TaxBeanConfig.class})
public class CorporateAttributionBeanConfig {

    public static Undated<CorporateAttributionRules> corporateAttributionRules(ReferenceData reference) {
        return reference.read(
                ReferenceTable.of(CORPORATE_ATTRIBUTION_RULES, FEDERAL),
                CorporateAttributionRules.FILE,
                CorporateAttributionRules.class);
    }

    @Bean
    CorporateAttributionRules corporateAttributionRulesBean(ReferenceData reference) {
        return corporateAttributionRules(reference).file();
    }

    @Bean
    CorporateAttributionCalculator corporateAttributionCalculator(
            @Value("${financial.engine-version}") String engineVersion,
            PersonalTaxRules personalTaxRules,
            ReferenceData reference) {
        var rules = corporateAttributionRules(reference);
        return new DefaultCorporateAttributionCalculator(engineVersion, personalTaxRules, rules.file(), rules.used());
    }

    @Bean
    CorporateAttributionNormalizer corporateAttributionNormalizer(Validator validator) {
        return new DefaultCorporateAttributionNormalizer(validator);
    }

    @Bean
    CalculatorTool<CorporateAttributionRequest, CorporateAttributionResponse> corporateAttributionTool(
            CorporateAttributionCalculator corporateAttributionCalculator,
            CorporateAttributionNormalizer corporateAttributionNormalizer) {
        return CalculatorTool.<CorporateAttributionRequest, CorporateAttributionResponse>builder()
                .name("personal-corporate-attribution")
                .requestType(CorporateAttributionRequest.class)
                .responseType(CorporateAttributionResponse.class)
                .run(request ->
                        corporateAttributionCalculator.calculate(corporateAttributionNormalizer.normalize(request)))
                .calculator(corporateAttributionCalculator)
                .build();
    }

    @Bean
    CorporateAttributionController corporateAttributionController(
            CorporateAttributionCalculator corporateAttributionCalculator,
            CorporateAttributionNormalizer corporateAttributionNormalizer,
            PublishedYears publishedYears) {
        return new CorporateAttributionController(
                corporateAttributionCalculator, corporateAttributionNormalizer, publishedYears);
    }
}
