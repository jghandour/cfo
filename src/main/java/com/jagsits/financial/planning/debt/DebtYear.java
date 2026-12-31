package com.jagsits.financial.planning.debt;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Planner;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A debt's year: opening and closing balances, new draws, interest paid or capitalized, principal and margin-call
 * repayments, and (for revolving facilities) closing LTV and available credit.
 */
@Builder(toBuilder = true)
public record DebtYear(
        @Planner Money openingBalance,
        @Planner Money borrowed,
        @Planner Money interestPaid,
        @Planner Money interestCapitalized,
        @Planner Money principalPaid,
        @Planner Money marginCallPaid,
        @Planner Money totalPaid,
        @Planner Money closingBalance,
        @Planner @Nullable Rate closingLtvRate,
        @Planner @Nullable Money availableCredit)
        implements Deflatable<DebtYear> {

    public DebtYear {
        requireNonNull(openingBalance);
        borrowed = borrowed == null ? Money.ZERO : borrowed;
        requireNonNull(interestPaid);
        interestCapitalized = interestCapitalized == null ? Money.ZERO : interestCapitalized;
        requireNonNull(principalPaid);
        marginCallPaid = marginCallPaid == null ? Money.ZERO : marginCallPaid;
        requireNonNull(totalPaid);
        requireNonNull(closingBalance);
    }

    public static DebtYearBuilder builder() {
        return new DebtYearBuilder()
                .borrowed(Money.ZERO)
                .interestCapitalized(Money.ZERO)
                .marginCallPaid(Money.ZERO);
    }

    @Override
    public DebtYear deflate(Factor inflationFactor) {
        return DebtYear.builder()
                .openingBalance(openingBalance.deflate(inflationFactor))
                .borrowed(borrowed.deflate(inflationFactor))
                .interestPaid(interestPaid.deflate(inflationFactor))
                .interestCapitalized(interestCapitalized.deflate(inflationFactor))
                .principalPaid(principalPaid.deflate(inflationFactor))
                .marginCallPaid(marginCallPaid.deflate(inflationFactor))
                .totalPaid(totalPaid.deflate(inflationFactor))
                .closingBalance(closingBalance.deflate(inflationFactor))
                .closingLtvRate(closingLtvRate)
                .availableCredit(availableCredit == null ? null : availableCredit.deflate(inflationFactor))
                .build();
    }
}
