package com.jagsits.financial.personal.benefit.credit;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.BENEFIT_PAYMENT_DATES;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.SALES_TAX_CREDITS;

import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.benefit.oas.OntarioGainsBeanConfig;
import com.jagsits.financial.personal.benefit.payment.PaymentCalendar;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({SalesTaxCreditBeanConfig.class, OntarioGainsBeanConfig.class})
public class OntarioSalesTaxCreditBeanConfig {

    /**
     * Paid with the Ontario trillium benefit, on its own dates; its seniors' income threshold is the OAS pension's, the
     * GIS's and GAINS's maximums.
     */
    @Bean
    ProvincialSalesTaxCredit ontarioSalesTaxCredit(
            ReferenceData reference,
            ByYear<GroceriesBenefitTables> groceriesBenefitTables,
            OasRules oasRules,
            GisCalculator gisCalculator) {
        var ontario = IndexedByYear.requireRoundsToPublished(
                "benefits/credit",
                reference.byYear(
                        ReferenceTable.of(SALES_TAX_CREDITS, ON),
                        "benefits/credit/{year}/on.json",
                        OntarioSalesTaxCreditTables.class));
        ByYear.requireSameYears("benefits/credit", groceriesBenefitTables, ontario);
        var trilliumFile = "benefits/payment-dates/on.json";
        var trilliumDates = reference.read(
                ReferenceTable.of(BENEFIT_PAYMENT_DATES, ON), trilliumFile, PaymentCalendar.Reference.class);
        var trilliumBenefit =
                new PaymentCalendar(trilliumFile, trilliumDates.file().getDates(), trilliumDates.used());
        return new OntarioSalesTaxCredit(IndexedByYear.of(ontario), trilliumBenefit, oasRules, gisCalculator);
    }
}
