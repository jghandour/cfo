package com.jagsits.financial.planning.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import java.time.LocalDate;
import lombok.Builder;

/**
 * What a trust received of a payer's dividends of a type on a day, taken together: its payouts are decided on it, so
 * the household's and the T3's agree however the payer paid it.
 */
@Builder(toBuilder = true)
public record TrustReceipt(TrustId trustId, CorporationId payerId, LocalDate date, DividendType type, Money amount) {

    public TrustReceipt {
        requireNonNull(trustId);
        requireNonNull(payerId);
        requireNonNull(date);
        requireNonNull(type);
        requireNonNull(amount);
    }

    /** The receipt's trust, payer, day and type, with no amount. */
    public TrustReceipt key() {
        return toBuilder().amount(Money.ZERO).build();
    }

    /**
     * The receipt's trust, payer and day, with no type or amount: what the trust pays out of a payer's dividends of a
     * day is one payment, its types designations of it (s. 104(19)).
     */
    public TrustReceipt paymentKey() {
        return toBuilder().type(DividendType.ELIGIBLE).amount(Money.ZERO).build();
    }
}
