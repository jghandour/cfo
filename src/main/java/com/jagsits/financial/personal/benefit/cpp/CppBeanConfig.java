package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CPP_PENSION;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.YMPE_HISTORY;

import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.*;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.payroll.ContributionTables;
import com.jagsits.financial.payroll.PayrollBeanConfig;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import jakarta.validation.Validator;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class, PayrollBeanConfig.class})
public class CppBeanConfig {

    @Bean
    Undated<CppPensionTables> cppPension(ReferenceData reference) {
        return reference.read(
                ReferenceTable.of(CPP_PENSION, FEDERAL), "cpp/retirement-pension.json", CppPensionTables.class);
    }

    @Bean
    Undated<CppTables.History> ympeHistory(ReferenceData reference) {
        return reference.read(
                ReferenceTable.of(YMPE_HISTORY, FEDERAL), "cpp/ympe-history.json", CppTables.History.class);
    }

    @Bean
    CppRules cppRules(Undated<CppPensionTables> cppPension) {
        return new DefaultCppRules(cppPension.file());
    }

    @Bean
    CppCalculator cppCalculator(
            Undated<CppTables.History> ympeHistory,
            Undated<CppPensionTables> cppPension,
            ContributionTables contributionTables,
            PayrollDeductionCalculator deductions,
            @Value("${financial.engine-version}") String engineVersion) {
        var tables = CppTables.of(ympeHistory, cppPension, contributionTables.cpp());
        var steps = new CppPensionSteps(tables, deductions);
        return new DefaultCppCalculator(steps, new PensionAssignment(tables, steps), cppPension.file(), engineVersion);
    }

    @Bean
    CppEstimateNormalizer cppEstimateNormalizer(Validator validator, Clock clock) {
        return new DefaultCppEstimateNormalizer(validator, clock);
    }

    @Bean
    CppInputs cppInputs(Validator validator) {
        return new DefaultCppInputs(validator);
    }

    @Bean
    CalculatorTool<CppEstimateRequest, CppCalculator.CppEstimateResponse> cppEstimateTool(
            CppCalculator cppCalculator, CppEstimateNormalizer cppEstimateNormalizer) {
        return CalculatorTool.<CppEstimateRequest, CppCalculator.CppEstimateResponse>builder()
                .name("personal-benefit-cpp-estimate")
                .requestType(CppEstimateRequest.class)
                .responseType(CppCalculator.CppEstimateResponse.class)
                .run(request -> cppCalculator.calculate(cppEstimateNormalizer.normalize(request)))
                .calculator(cppCalculator)
                .build();
    }

    @Bean
    CalculatorTool<CppInputs.CppStatementRequest, CppInputs.CppStatement> cppStatementTool(
            CppCalculator cppCalculator, CppInputs cppInputs) {
        return CalculatorTool.<CppInputs.CppStatementRequest, CppInputs.CppStatement>builder()
                .name("personal-benefit-cpp-statement")
                .requestType(CppInputs.CppStatementRequest.class)
                .responseType(CppInputs.CppStatement.class)
                .run(cppInputs::statement)
                .calculator(cppCalculator)
                .build();
    }

    @Bean
    CppController cppController(
            CppCalculator cppCalculator,
            CppEstimateNormalizer cppEstimateNormalizer,
            CppInputs cppInputs,
            PublishedYears publishedYears) {
        return new CppController(cppCalculator, cppEstimateNormalizer, cppInputs, publishedYears);
    }
}
