package com.jagsits.financial.corporate.association;

import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.tool.CalculatorTool;
import jakarta.validation.Validator;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class})
public class AssociationBeanConfig {

    @Bean
    AssociationCalculator associationCalculator(@Value("${financial.engine-version}") String engineVersion) {
        return new DefaultAssociationCalculator(engineVersion);
    }

    @Bean
    AssociationNormalizer associationNormalizer(Validator validator, Clock clock) {
        return new DefaultAssociationNormalizer(validator, clock);
    }

    @Bean
    CalculatorTool<AssociationRequest, AssociationResponse> associationTool(
            AssociationCalculator associationCalculator, AssociationNormalizer associationNormalizer) {
        return CalculatorTool.<AssociationRequest, AssociationResponse>builder()
                .name("corporate-association")
                .requestType(AssociationRequest.class)
                .responseType(AssociationResponse.class)
                .run(request -> associationCalculator.calculate(associationNormalizer.normalize(request)))
                .calculator(associationCalculator)
                .build();
    }

    @Bean
    AssociationController associationController(
            AssociationCalculator associationCalculator,
            AssociationNormalizer associationNormalizer,
            PublishedYears publishedYears) {
        return new AssociationController(associationCalculator, associationNormalizer, publishedYears);
    }
}
