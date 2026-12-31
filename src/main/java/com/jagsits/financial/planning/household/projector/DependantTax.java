package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.tax.PaymentsDeemed;
import lombok.Builder;

/** A filing dependant's total tax payable and deemed payments for a year, for settlement at year end. */
@Builder(toBuilder = true)
public record DependantTax(Money totalPayable, PaymentsDeemed paymentsDeemed) {

    public DependantTax {
        requireNonNull(totalPayable);
        requireNonNull(paymentsDeemed);
    }
}
