package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import lombok.Builder;
import lombok.With;

/**
 * Schedule 89: the year's own, as if no subsidiary had been wound up into it (theirs on Part 2A, {@link
 * T2Schedule89Lines#woundUpSubsidiaries}).
 *
 * @param capitalGains  the non-taxable half of capital gains (net of losses)
 * @param lifeInsurance life insurance proceeds less the policy's adjusted cost basis
 */
@With
@Builder(toBuilder = true)
public record T2Schedule89Additions(
        @Statute(act = Act.INCOME_TAX_ACT, section = "89(1)", name = "Capital dividend account")
        Money capitalGains,

        @Statute(act = Act.INCOME_TAX_ACT, section = "89(1)", name = "Capital dividend account")
        Money capitalDividendsReceived,

        @Statute(act = Act.INCOME_TAX_ACT, section = "89(1)", name = "Capital dividend account")
        Money lifeInsurance)
        implements Deflatable<T2Schedule89Additions> {

    public T2Schedule89Additions {
        requireNonNull(capitalGains);
        requireNonNull(capitalDividendsReceived);
        requireNonNull(lifeInsurance);
    }

    @Override
    public T2Schedule89Additions deflate(Factor inflationFactor) {
        return T2Schedule89Additions.builder()
                .capitalGains(capitalGains.deflate(inflationFactor))
                .capitalDividendsReceived(capitalDividendsReceived.deflate(inflationFactor))
                .lifeInsurance(lifeInsurance.deflate(inflationFactor))
                .build();
    }
}
