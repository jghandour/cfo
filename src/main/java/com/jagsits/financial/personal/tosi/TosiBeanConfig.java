package com.jagsits.financial.personal.tosi;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.TOSI_RULES;

import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.personal.shareholder.ShareholderDebtBeanConfig;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class, ShareholderDebtBeanConfig.class})
public class TosiBeanConfig {

    @Bean
    TosiCalculator tosiCalculator(
            Undated<PrescribedRates> prescribedRates,
            ReferenceData reference,
            @Value("${financial.engine-version}") String engineVersion) {
        var rules = reference.read(ReferenceTable.of(TOSI_RULES, FEDERAL), TosiRules.FILE, TosiRules.class);
        return new DefaultTosiCalculator(prescribedRates, rules.file(), rules.used(), engineVersion);
    }

    @Bean
    TosiNormalizer tosiNormalizer(Validator validator) {
        return new DefaultTosiNormalizer(validator);
    }

    @Bean
    CalculatorTool<TosiRequest, TosiResponse> tosiTool(TosiCalculator tosiCalculator, TosiNormalizer tosiNormalizer) {
        return CalculatorTool.<TosiRequest, TosiResponse>builder()
                .name("personal-tosi")
                .requestType(TosiRequest.class)
                .responseType(TosiResponse.class)
                .run(request -> tosiCalculator.calculate(tosiNormalizer.normalize(request)))
                .calculator(tosiCalculator)
                .build();
    }

    @Bean
    TosiController tosiController(
            TosiCalculator tosiCalculator, TosiNormalizer tosiNormalizer, PublishedYears publishedYears) {
        return new TosiController(tosiCalculator, tosiNormalizer, publishedYears);
    }
}
