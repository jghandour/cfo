package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CORPORATE_TAX;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CORPORATE_TAX_PAYMENTS;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.PrescribedRates;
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
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class, CapitalPropertyBeanConfig.class})
public class CorporateTaxBeanConfig {

    @Bean
    ByYear<CorporateTaxTables> corporateTaxTables(ReferenceData reference) {
        var federal = reference.byYear(
                ReferenceTable.of(CORPORATE_TAX, FEDERAL),
                "tax/corporate/{year}/federal.json",
                CorporateTaxTables.Federal.class);
        var payments = reference.read(
                ReferenceTable.of(CORPORATE_TAX_PAYMENTS, FEDERAL),
                "tax/corporate/payments/federal.json",
                CorporateTaxTables.Payments.class);
        return federal.map(f -> CorporateTaxTables.of(f, payments.file())).alongside(payments.used());
    }

    @Bean
    ByProvince<ProvincialCorporateTax> provincialCorporateTaxes(List<ProvincialCorporateTax> provinces) {
        return ByProvince.of(provinces, ProvincialCorporateTax::province);
    }

    @Bean
    CorporateTaxCalculator corporateTaxCalculator(
            ByYear<CorporateTaxTables> corporateTaxTables,
            ByProvince<ProvincialCorporateTax> provincialCorporateTaxes,
            TimeLimits timeLimits,
            Undated<PrescribedRates> prescribedRates,
            ReferenceData reference,
            @Value("${financial.engine-version}") String engineVersion) {
        var capitalRules = CapitalPropertyBeanConfig.capitalPropertyRules(reference);
        return new ElectingCorporateTaxCalculator(new DefaultCorporateTaxCalculator(
                corporateTaxTables,
                provincialCorporateTaxes,
                timeLimits,
                prescribedRates,
                capitalRules.file().getSmallHoldingThreshold(),
                capitalRules.used(),
                engineVersion));
    }

    @Bean
    CorporateTaxRules corporateTaxRules(
            ByYear<CorporateTaxTables> corporateTaxTables,
            ByProvince<ProvincialCorporateTax> provincialCorporateTaxes,
            TimeLimits timeLimits) {
        return new DefaultCorporateTaxRules(corporateTaxTables, provincialCorporateTaxes, timeLimits);
    }

    @Bean
    CorporateTaxNormalizer corporateTaxNormalizer(Validator validator, Clock clock) {
        return new DefaultCorporateTaxNormalizer(validator, clock);
    }

    @Bean
    PassiveIncomePlanner passiveIncomePlanner(
            ByYear<CorporateTaxTables> corporateTaxTables,
            CorporateTaxCalculator corporateTaxCalculator,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultPassiveIncomePlanner(corporateTaxTables, corporateTaxCalculator, engineVersion);
    }

    @Bean
    PassiveIncomeNormalizer passiveIncomeNormalizer(Validator validator, Clock clock) {
        return new DefaultPassiveIncomeNormalizer(validator, clock);
    }

    @Bean
    CalculatorTool<CorporateTaxRequest, CorporateTaxResponse> corporateTaxTool(
            CorporateTaxCalculator corporateTaxCalculator, CorporateTaxNormalizer corporateTaxNormalizer) {
        return CalculatorTool.<CorporateTaxRequest, CorporateTaxResponse>builder()
                .name("corporate-tax")
                .requestType(CorporateTaxRequest.class)
                .responseType(CorporateTaxResponse.class)
                .run(request -> corporateTaxCalculator.calculate(corporateTaxNormalizer.normalize(request)))
                .calculator(corporateTaxCalculator)
                .build();
    }

    @Bean
    CalculatorTool<PassiveIncomePlanner.PassiveIncomeRequest, PassiveIncomePlanner.PassiveIncomePlan> passiveIncomeTool(
            PassiveIncomePlanner passiveIncomePlanner, PassiveIncomeNormalizer passiveIncomeNormalizer) {
        return CalculatorTool
                .<PassiveIncomePlanner.PassiveIncomeRequest, PassiveIncomePlanner.PassiveIncomePlan>builder()
                .name("corporate-tax-passive-income")
                .requestType(PassiveIncomePlanner.PassiveIncomeRequest.class)
                .responseType(PassiveIncomePlanner.PassiveIncomePlan.class)
                .run(request -> passiveIncomePlanner.plan(passiveIncomeNormalizer.normalize(request)))
                .calculator(passiveIncomePlanner)
                .build();
    }

    @Bean
    CorporateTaxController corporateTaxController(
            CorporateTaxCalculator corporateTaxCalculator,
            CorporateTaxNormalizer corporateTaxNormalizer,
            PassiveIncomePlanner passiveIncomePlanner,
            PassiveIncomeNormalizer passiveIncomeNormalizer,
            PublishedYears publishedYears) {
        return new CorporateTaxController(
                corporateTaxCalculator,
                corporateTaxNormalizer,
                passiveIncomePlanner,
                passiveIncomeNormalizer,
                publishedYears);
    }
}
