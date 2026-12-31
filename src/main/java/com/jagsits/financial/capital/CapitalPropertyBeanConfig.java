package com.jagsits.financial.capital;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CAPITAL_PROPERTY_RULES;

import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.tool.CalculatorTool;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class})
public class CapitalPropertyBeanConfig {

    @Bean
    CapitalPropertyCalculator capitalPropertyCalculator(
            ReferenceData reference, @Value("${financial.engine-version}") String engineVersion) {
        var rules = capitalPropertyRules(reference);
        return new DefaultCapitalPropertyCalculator(rules.file(), rules.used(), engineVersion);
    }

    /** reference/tax/capital/federal.json: the estate's calculators read it too (capital.TrustShareLoss). */
    public static Undated<CapitalPropertyRules> capitalPropertyRules(ReferenceData reference) {
        return reference.read(
                ReferenceTable.of(CAPITAL_PROPERTY_RULES, FEDERAL),
                "tax/capital/federal.json",
                CapitalPropertyRules.class);
    }

    @Bean
    CapitalPropertyRules capitalPropertyRulesBean(ReferenceData reference) {
        return capitalPropertyRules(reference).file();
    }

    @Bean
    CapitalPropertyNormalizer capitalPropertyNormalizer(Validator validator) {
        return new DefaultCapitalPropertyNormalizer(validator);
    }

    @Bean
    CalculatorTool<CapitalPropertyRequest, CapitalPropertyResponse> capitalPropertyTool(
            CapitalPropertyCalculator capitalPropertyCalculator, CapitalPropertyNormalizer capitalPropertyNormalizer) {
        return CalculatorTool.<CapitalPropertyRequest, CapitalPropertyResponse>builder()
                .name("capital-property")
                .requestType(CapitalPropertyRequest.class)
                .responseType(CapitalPropertyResponse.class)
                .run(request -> capitalPropertyCalculator.calculate(capitalPropertyNormalizer.normalize(request)))
                .calculator(capitalPropertyCalculator)
                .build();
    }

    @Bean
    CapitalPropertyController capitalPropertyController(
            CapitalPropertyCalculator capitalPropertyCalculator,
            CapitalPropertyNormalizer capitalPropertyNormalizer,
            PublishedYears publishedYears) {
        return new CapitalPropertyController(capitalPropertyCalculator, capitalPropertyNormalizer, publishedYears);
    }
}
