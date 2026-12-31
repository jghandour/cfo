package com.jagsits.financial.personal.benefit.credit;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.SALES_TAX_CREDITS;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.*;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.personal.benefit.payment.PaymentBeanConfig;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class, PaymentBeanConfig.class})
public class SalesTaxCreditBeanConfig {

    @Bean
    ByYear<GroceriesBenefitTables> groceriesBenefitTables(ReferenceData reference) {
        return IndexedByYear.requireRoundsToPublished(
                "benefits/credit",
                reference.byYear(
                        ReferenceTable.of(SALES_TAX_CREDITS, FEDERAL),
                        "benefits/credit/{year}/federal.json",
                        GroceriesBenefitTables.class));
    }

    @Bean
    SalesTaxCreditCalculator salesTaxCreditCalculator(
            ByYear<GroceriesBenefitTables> groceriesBenefitTables,
            List<ProvincialSalesTaxCredit> provinces,
            BenefitPaymentDates benefitPaymentDates,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultSalesTaxCreditCalculator(
                IndexedByYear.of(groceriesBenefitTables),
                ByProvince.of(provinces, ProvincialSalesTaxCredit::province),
                benefitPaymentDates,
                engineVersion);
    }

    @Bean
    SalesTaxCreditNormalizer salesTaxCreditNormalizer(Clock clock, Validator validator) {
        return new DefaultSalesTaxCreditNormalizer(validator, clock);
    }

    @Bean
    CalculatorTool<SalesTaxCreditsRequest, SalesTaxCreditsResponse> salesTaxCreditsTool(
            SalesTaxCreditCalculator salesTaxCreditCalculator, SalesTaxCreditNormalizer salesTaxCreditNormalizer) {
        return CalculatorTool.<SalesTaxCreditsRequest, SalesTaxCreditsResponse>builder()
                .name("personal-benefit-sales-tax-credits")
                .requestType(SalesTaxCreditsRequest.class)
                .responseType(SalesTaxCreditsResponse.class)
                .run(request -> salesTaxCreditCalculator.calculate(salesTaxCreditNormalizer.normalize(request)))
                .calculator(salesTaxCreditCalculator)
                .build();
    }

    @Bean
    SalesTaxCreditController salesTaxCreditController(
            SalesTaxCreditCalculator salesTaxCreditCalculator,
            SalesTaxCreditNormalizer salesTaxCreditNormalizer,
            PublishedYears publishedYears) {
        return new SalesTaxCreditController(salesTaxCreditCalculator, salesTaxCreditNormalizer, publishedYears);
    }
}
