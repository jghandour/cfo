package com.jagsits.financial.personal.shareholder;

import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.tool.CalculatorTool;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class})
public class ShareholderDebtBeanConfig {

    @Bean
    ShareholderDebtCalculator shareholderDebtCalculator(
            Undated<PrescribedRates> prescribedRates, @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultShareholderDebtCalculator(prescribedRates, engineVersion);
    }

    @Bean
    ShareholderDebtNormalizer shareholderDebtNormalizer(Validator validator) {
        return new DefaultShareholderDebtNormalizer(validator);
    }

    @Bean
    CalculatorTool<ShareholderDebtRequest, ShareholderDebtResponse> shareholderDebtTool(
            ShareholderDebtCalculator shareholderDebtCalculator, ShareholderDebtNormalizer shareholderDebtNormalizer) {
        return CalculatorTool.<ShareholderDebtRequest, ShareholderDebtResponse>builder()
                .name("personal-shareholder-debts")
                .requestType(ShareholderDebtRequest.class)
                .responseType(ShareholderDebtResponse.class)
                .run(request -> shareholderDebtCalculator.calculate(shareholderDebtNormalizer.normalize(request)))
                .calculator(shareholderDebtCalculator)
                .build();
    }

    @Bean
    ShareholderDebtController shareholderDebtController(
            ShareholderDebtCalculator shareholderDebtCalculator,
            ShareholderDebtNormalizer shareholderDebtNormalizer,
            PublishedYears publishedYears) {
        return new ShareholderDebtController(shareholderDebtCalculator, shareholderDebtNormalizer, publishedYears);
    }
}
