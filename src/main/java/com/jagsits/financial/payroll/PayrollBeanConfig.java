package com.jagsits.financial.payroll;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.*;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.reference.*;
import com.jagsits.financial.common.tool.CalculatorTool;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class})
public class PayrollBeanConfig {

    @Bean
    ContributionTables contributionTables(ReferenceData reference) {
        return ContributionTables.builder()
                .cpp(IndexedByYear.of(reference.byYear(
                        ReferenceTable.of(CPP, FEDERAL), "cpp/{year}.json", ContributionTables.Cpp.class)))
                .ei(IndexedByYear.of(reference.byYear(
                        ReferenceTable.of(EI, FEDERAL), "ei/{year}.json", ContributionTables.Ei.class)))
                .build();
    }

    @Bean
    PayrollDeductionCalculator payrollDeductionCalculator(ContributionTables contributionTables) {
        return new DefaultPayrollDeductionCalculator(contributionTables);
    }

    @Bean
    Undated<PayrollTables> payrollRemittances(ReferenceData reference) {
        return reference.read(
                ReferenceTable.of(PAYROLL_REMITTANCES, FEDERAL), "payroll/remittances.json", PayrollTables.class);
    }

    @Bean
    ByProvince<ProvincialPayrollTax> provincialPayrollTaxes(List<ProvincialPayrollTax> provinces) {
        return ByProvince.of(provinces, ProvincialPayrollTax::province);
    }

    /** ReturnTax comes from personal tax (TaxBeanConfig), wired by the application's imports. */
    @Bean
    PayrollCalculator payrollCalculator(
            ContributionTables contributionTables,
            PayrollDeductionCalculator payrollDeductionCalculator,
            ReturnTax returnTax,
            PayPeriodCalculator payPeriodCalculator,
            EmployerPayroll employerPayroll,
            ByProvince<ProvincialPayrollTax> provincialPayrollTaxes,
            Undated<PayrollTables> payrollRemittances,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultPayrollCalculator(
                contributionTables,
                payrollDeductionCalculator,
                returnTax,
                payPeriodCalculator,
                employerPayroll,
                provincialPayrollTaxes,
                payrollRemittances,
                engineVersion);
    }

    @Bean
    EmployerPayroll employerPayroll(Undated<PayrollTables> payrollRemittances, TimeLimits timeLimits) {
        return new DefaultEmployerPayroll(payrollRemittances, timeLimits);
    }

    @Bean
    PayPeriodCalculator payPeriodCalculator(
            ContributionTables contributionTables, IncomeTaxWithholding incomeTaxWithholding) {
        return new DefaultPayPeriodCalculator(contributionTables, incomeTaxWithholding);
    }

    @Bean
    PayrollNormalizer payrollNormalizer(Validator validator, Clock clock) {
        return new DefaultPayrollNormalizer(validator, clock);
    }

    @Bean
    CalculatorTool<PayrollRequest, PayrollCalculator.PayrollResponse> payrollTool(
            PayrollCalculator payrollCalculator, PayrollNormalizer payrollNormalizer) {
        return CalculatorTool.<PayrollRequest, PayrollCalculator.PayrollResponse>builder()
                .name("payroll")
                .requestType(PayrollRequest.class)
                .responseType(PayrollCalculator.PayrollResponse.class)
                .run(request -> payrollCalculator.calculate(payrollNormalizer.normalize(request)))
                .calculator(payrollCalculator)
                .build();
    }

    @Bean
    PayrollController payrollController(
            PayrollCalculator payrollCalculator, PayrollNormalizer payrollNormalizer, PublishedYears publishedYears) {
        return new PayrollController(payrollCalculator, payrollNormalizer, publishedYears);
    }
}
