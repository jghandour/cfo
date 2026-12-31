package com.jagsits.financial.accounting.compliance;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CORPORATE_TAX_PAYMENTS;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.tool.CalculatorTool;
import jakarta.validation.Validator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class})
public class ComplianceBeanConfig {

    @Bean
    ByProvince<ProvincialCompliance> provincialCompliances(List<ProvincialCompliance> provinces) {
        return ByProvince.of(provinces, ProvincialCompliance::province);
    }

    @Bean
    Undated<ComplianceTables> complianceTables(ReferenceData reference) {
        return reference.read(
                ReferenceTable.of(CORPORATE_TAX_PAYMENTS, FEDERAL),
                "tax/corporate/payments/federal.json",
                ComplianceTables.class);
    }

    @Bean
    ComplianceCalculator complianceCalculator(
            ByProvince<ProvincialCompliance> provinces,
            Undated<ComplianceTables> complianceTables,
            TimeLimits timeLimits,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultComplianceCalculator(provinces, complianceTables, timeLimits, engineVersion);
    }

    @Bean
    ComplianceNormalizer complianceNormalizer(Validator validator) {
        return new DefaultComplianceNormalizer(validator);
    }

    @Bean
    CalculatorTool<ComplianceRequest, ComplianceResponse> complianceTool(
            ComplianceCalculator complianceCalculator, ComplianceNormalizer complianceNormalizer) {
        return CalculatorTool.<ComplianceRequest, ComplianceResponse>builder()
                .name("accounting-compliance")
                .requestType(ComplianceRequest.class)
                .responseType(ComplianceResponse.class)
                .run(request -> complianceCalculator.evaluate(complianceNormalizer.normalize(request)))
                .calculator(complianceCalculator)
                .build();
    }

    @Bean
    ComplianceController complianceController(
            ComplianceCalculator complianceCalculator,
            ComplianceNormalizer complianceNormalizer,
            PublishedYears publishedYears) {
        return new ComplianceController(complianceCalculator, complianceNormalizer, publishedYears);
    }
}
