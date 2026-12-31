package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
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
public class SpousalAttributionBeanConfig {

    @Bean
    SpousalAttributionCalculator spousalAttributionCalculator(
            @Value("${financial.engine-version}") String engineVersion, PersonalTaxRules personalTaxRules) {
        return new DefaultSpousalAttributionCalculator(engineVersion, personalTaxRules);
    }

    @Bean
    SpousalAttributionNormalizer spousalAttributionNormalizer(Validator validator) {
        return new DefaultSpousalAttributionNormalizer(validator);
    }

    @Bean
    CalculatorTool<SpousalAttributionRequest, SpousalAttributionResponse> spousalAttributionTool(
            SpousalAttributionCalculator spousalAttributionCalculator,
            SpousalAttributionNormalizer spousalAttributionNormalizer) {
        return CalculatorTool.<SpousalAttributionRequest, SpousalAttributionResponse>builder()
                .name("personal-spousal-attribution")
                .requestType(SpousalAttributionRequest.class)
                .responseType(SpousalAttributionResponse.class)
                .run(request -> spousalAttributionCalculator.calculate(spousalAttributionNormalizer.normalize(request)))
                .calculator(spousalAttributionCalculator)
                .build();
    }

    @Bean
    SpousalAttributionController spousalAttributionController(
            SpousalAttributionCalculator spousalAttributionCalculator,
            SpousalAttributionNormalizer spousalAttributionNormalizer,
            PublishedYears publishedYears) {
        return new SpousalAttributionController(
                spousalAttributionCalculator, spousalAttributionNormalizer, publishedYears);
    }
}
