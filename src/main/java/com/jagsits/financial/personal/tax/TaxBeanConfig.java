package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PAYROLL_NON_PERIODIC;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PAYROLL_REMUNERATION_RANGES;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PERSONAL_TAX;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PERSONAL_TAX_PAYMENTS;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.reference.*;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.payroll.IncomeTaxWithholding;
import com.jagsits.financial.payroll.PayrollBeanConfig;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.payroll.ReturnTax;
import com.jagsits.financial.personal.benefit.cpp.CppBeanConfig;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRates;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRatesRequest;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class, PayrollBeanConfig.class, CppBeanConfig.class})
public class TaxBeanConfig {

    @Bean
    IndexedByYear<TaxTables.Federal> federalTaxTables(ReferenceData reference) {
        return IndexedByYear.of(IndexedByYear.requireRoundsToPublished(
                "tax/personal",
                reference.byYear(
                        ReferenceTable.of(PERSONAL_TAX, FEDERAL),
                        "tax/personal/{year}/federal.json",
                        TaxTables.Federal.class)));
    }

    @Bean
    ByProvince<ProvincialTax> provincialTaxes(List<ProvincialTax> provinces) {
        return ByProvince.of(provinces, ProvincialTax::province);
    }

    @Bean
    ByProvince<ProvincialTrustTax> provincialTrustTaxes(List<ProvincialTrustTax> provinces) {
        return ByProvince.of(provinces, ProvincialTrustTax::province);
    }

    @Bean
    ByProvince<ProvincialWithholding> provincialWithholdings(List<ProvincialWithholding> provinces) {
        return ByProvince.of(provinces, ProvincialWithholding::province);
    }

    @Bean
    PensionSplitSearch pensionSplitSearch() {
        return new DefaultPensionSplitSearch();
    }

    @Bean
    PersonalTaxEngine taxEngine(
            IndexedByYear<TaxTables.Federal> federalTaxTables,
            ByProvince<ProvincialTax> provincialTaxes,
            ByProvince<ProvincialTrustTax> provincialTrustTaxes,
            PensionSplitSearch pensionSplitSearch,
            TaxPayments taxPayments) {
        return new ElectingPersonalTaxEngine(
                new DefaultPersonalTaxEngine(federalTaxTables, provincialTaxes, provincialTrustTaxes, taxPayments),
                pensionSplitSearch);
    }

    @Bean
    PersonalTaxRules personalTaxRules(
            IndexedByYear<TaxTables.Federal> federalTaxTables, ByProvince<ProvincialTax> provincialTaxes) {
        return DefaultPersonalTaxRules.builder()
                .federalTables(federalTaxTables)
                .provincialTaxes(provincialTaxes)
                .build();
    }

    @Bean
    IncomeTaxWithholding incomeTaxWithholding(
            ReferenceData reference,
            IndexedByYear<TaxTables.Federal> federalTaxTables,
            ByProvince<ProvincialWithholding> provincialWithholdings) {
        return new DefaultIncomeTaxWithholding(
                federalTaxTables,
                new FederalWithholding(reference.read(
                        ReferenceTable.of(PAYROLL_REMUNERATION_RANGES, FEDERAL),
                        "payroll/remuneration-ranges/federal.json",
                        RemunerationRanges.class)),
                reference.read(
                        ReferenceTable.of(PAYROLL_NON_PERIODIC, FEDERAL),
                        "payroll/non-periodic/federal.json",
                        NonPeriodicTables.class),
                provincialWithholdings);
    }

    @Bean
    ReturnTax returnTax(PersonalTaxEngine taxEngine) {
        return new DefaultReturnTax(taxEngine);
    }

    /**
     * The calculator over its own engines, the pure one under the pure calculator and the electing one choosing for it
     * (the engine bean is the electing engine alone).
     */
    @Bean
    PersonalTaxCalculator personalTaxCalculator(
            IndexedByYear<TaxTables.Federal> federalTaxTables,
            ByProvince<ProvincialTax> provincialTaxes,
            ByProvince<ProvincialTrustTax> provincialTrustTaxes,
            PensionSplitSearch pensionSplitSearch,
            PersonalTaxRules personalTaxRules,
            PayrollDeductionCalculator payrollDeductionCalculator,
            TaxPayments taxPayments,
            @Value("${financial.engine-version}") String engineVersion) {
        var pure = new DefaultPersonalTaxEngine(federalTaxTables, provincialTaxes, provincialTrustTaxes, taxPayments);
        return new ElectingPersonalTaxCalculator(
                new DefaultPersonalTaxCalculator(
                        pure, personalTaxRules, payrollDeductionCalculator, taxPayments, engineVersion),
                new ElectingPersonalTaxEngine(pure, pensionSplitSearch),
                personalTaxRules);
    }

    @Bean
    PersonalTaxNormalizer personalTaxNormalizer(Validator validator, Clock clock) {
        return new DefaultPersonalTaxNormalizer(validator, clock);
    }

    @Bean
    CalculatorTool<MarginalRatesRequest, MarginalRates> marginalRatesTool(
            PersonalTaxCalculator personalTaxCalculator, PersonalTaxNormalizer personalTaxNormalizer) {
        return CalculatorTool.<MarginalRatesRequest, MarginalRates>builder()
                .name("personal-tax-marginal-rates")
                .requestType(MarginalRatesRequest.class)
                .responseType(MarginalRates.class)
                .run(request -> {
                    var normalized = personalTaxNormalizer.normalize(request);
                    return personalTaxCalculator.marginalRates(
                            normalized.year(), requireNonNull(normalized.province()), requireNonNull(normalized.age()));
                })
                .calculator(personalTaxCalculator)
                .build();
    }

    @Bean
    CalculatorTool<PersonalTaxRequest, PersonalTaxResponse> personalTaxTool(
            PersonalTaxCalculator personalTaxCalculator, PersonalTaxNormalizer personalTaxNormalizer) {
        return CalculatorTool.<PersonalTaxRequest, PersonalTaxResponse>builder()
                .name("personal-tax")
                .requestType(PersonalTaxRequest.class)
                .responseType(PersonalTaxResponse.class)
                .run(request -> personalTaxCalculator.calculate(personalTaxNormalizer.normalize(request)))
                .calculator(personalTaxCalculator)
                .build();
    }

    @Bean
    PersonalTaxController personalTaxController(
            PersonalTaxCalculator personalTaxCalculator,
            PersonalTaxNormalizer personalTaxNormalizer,
            PublishedYears publishedYears) {
        return new PersonalTaxController(personalTaxCalculator, personalTaxNormalizer, publishedYears);
    }

    @Bean
    TaxPayments taxPayments(ReferenceData reference, TimeLimits timeLimits) {
        return DefaultTaxPayments.of(
                reference.read(
                        ReferenceTable.of(PERSONAL_TAX_PAYMENTS, FEDERAL),
                        "tax/personal/payments.json",
                        DefaultTaxPayments.Reference.class),
                timeLimits);
    }
}
