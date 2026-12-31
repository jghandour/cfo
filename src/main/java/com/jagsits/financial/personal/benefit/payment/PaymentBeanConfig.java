package com.jagsits.financial.personal.benefit.payment;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.BENEFIT_PAYMENT_DATES;

import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(ReferenceBeanConfig.class)
public class PaymentBeanConfig {

    @Bean
    BenefitPaymentDates benefitPaymentDates(ReferenceData reference) {
        return new DefaultBenefitPaymentDates(reference.read(
                ReferenceTable.of(BENEFIT_PAYMENT_DATES, FEDERAL),
                DefaultBenefitPaymentDates.FILE,
                DefaultBenefitPaymentDates.Reference.class));
    }
}
