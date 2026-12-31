package com.jagsits.financial.personal.benefit.oas;

import lombok.Builder;

/**
 * What a pension is worked out on (s. 7.1(3)): the years of residence counted, and the months of delay that earn
 * the deferral increase.
 *
 * @param payable whether any is (s. 3(2)(b)); when not, the residence given and no deferral
 */
@Builder(toBuilder = true)
record OasEntitlement(int residencyYears, int deferredMonths, boolean payable) {

    static OasEntitlement payable(int residencyYears, int deferredMonths) {
        return OasEntitlement.builder()
                .residencyYears(residencyYears)
                .deferredMonths(deferredMonths)
                .payable(true)
                .build();
    }

    static OasEntitlement notPayable(int residencyYears) {
        return OasEntitlement.builder()
                .residencyYears(residencyYears)
                .deferredMonths(0)
                .payable(false)
                .build();
    }
}
