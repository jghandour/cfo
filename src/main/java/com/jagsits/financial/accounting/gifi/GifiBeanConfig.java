package com.jagsits.financial.accounting.gifi;

import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.tool.CalculatorTool;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(ReferenceBeanConfig.class)
public class GifiBeanConfig {

    @Bean
    GifiCalculator gifiCalculator(@Value("${financial.engine-version}") String engineVersion) {
        return new DefaultGifiCalculator(engineVersion);
    }

    @Bean
    GifiNormalizer gifiNormalizer(Validator validator) {
        return new DefaultGifiNormalizer(validator);
    }

    @Bean
    CalculatorTool<GifiRequest, GifiResponse> gifiTool(GifiCalculator gifiCalculator, GifiNormalizer gifiNormalizer) {
        return CalculatorTool.<GifiRequest, GifiResponse>builder()
                .name("accounting-gifi")
                .requestType(GifiRequest.class)
                .responseType(GifiResponse.class)
                .run(request -> gifiCalculator.generate(gifiNormalizer.normalize(request)))
                .calculator(gifiCalculator)
                .build();
    }

    @Bean
    GifiController gifiController(
            GifiCalculator gifiCalculator, GifiNormalizer gifiNormalizer, PublishedYears publishedYears) {
        return new GifiController(gifiCalculator, gifiNormalizer, publishedYears);
    }
}
