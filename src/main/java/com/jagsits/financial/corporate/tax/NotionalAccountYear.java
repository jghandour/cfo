package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import lombok.Builder;
import lombok.With;

/**
 * A notional account's year; the field that holds it says which account, and cites its own statute. {@link
 * NotionalAccounts} holds a corporation's accounts' balances; this is one account's opening, additions, reductions and
 * closing over a year, as the response writes them.
 */
@With
@Builder(toBuilder = true)
public record NotionalAccountYear(Money opening, Money additions, Money reductions, Money closing)
        implements Deflatable<NotionalAccountYear> {

    public NotionalAccountYear {
        requireNonNull(opening);
        requireNonNull(additions);
        requireNonNull(reductions);
        requireNonNull(closing);
    }

    static NotionalAccountYear of(Money opening, Money additions, Money reductions) {
        return builder()
                .opening(opening)
                .additions(additions)
                .reductions(reductions)
                .closing(opening.plus(additions).minus(reductions))
                .build();
    }

    @Override
    public NotionalAccountYear deflate(Factor inflationFactor) {
        return NotionalAccountYear.builder()
                .opening(opening.deflate(inflationFactor))
                .additions(additions.deflate(inflationFactor))
                .reductions(reductions.deflate(inflationFactor))
                .closing(closing.deflate(inflationFactor))
                .build();
    }
}
