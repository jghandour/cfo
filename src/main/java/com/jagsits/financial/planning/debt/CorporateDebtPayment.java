package com.jagsits.financial.planning.debt;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import java.time.LocalDate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** One scheduled payment on a corporate debt, split into interest and principal. */
@Builder(toBuilder = true)
public record CorporateDebtPayment(
        LocalDate date,
        CorporationId corporationId,
        DebtId debtId,
        Money amount,
        Money interestPaid,
        Money principalPaid,
        boolean interestDeductible,
        @Nullable DeductibleFrom deductibleFrom) {

    public CorporateDebtPayment {
        requireNonNull(date);
        requireNonNull(corporationId);
        requireNonNull(debtId);
        requireNonNull(amount);
        requireNonNull(interestPaid);
        requireNonNull(principalPaid);
    }
}
