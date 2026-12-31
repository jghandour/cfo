package com.jagsits.financial.personal.benefit.payment;

import com.jagsits.financial.common.reference.ReferenceDataTestUtils;

/** Spring-free wiring of {@link BenefitPaymentDates} for fast tests. */
public final class PaymentDatesTestUtils {

    public static final BenefitPaymentDates DATES =
            new PaymentBeanConfig().benefitPaymentDates(ReferenceDataTestUtils.of());

    private PaymentDatesTestUtils() {}
}
