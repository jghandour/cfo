package com.jagsits.financial.planning.debt;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** One scheduled payment on a household debt, split into interest and principal. */
@Builder(toBuilder = true)
public record DebtPayment(
        LocalDate date,
        DebtId debtId,
        AccountId fromAccountId,
        PersonId ownerId,
        @Nullable PersonId coOwnerId,
        Money amount,
        Money interestPaid,
        Money principalPaid,
        boolean interestDeductible) {

    public DebtPayment {
        requireNonNull(date);
        requireNonNull(debtId);
        requireNonNull(fromAccountId);
        requireNonNull(ownerId);
        requireNonNull(amount);
        requireNonNull(interestPaid);
        requireNonNull(principalPaid);
    }
}
