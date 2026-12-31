package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import lombok.Builder;

/**
 * A person's split income out of a private corporation's dividends (s. 120.4(1) "split income"): the dividends by type,
 * and what a trust paid out of them but didn't designate ((c): its box 26). The taxable pair alone: a capital dividend
 * never is split income, unlike the corporate tax result's per-pool {@code Refund} and {@code Recovery}.
 *
 * @param other the trust's income paid out of the dividends but not designated, other income (line 13000)
 */
@Builder(toBuilder = true)
public record SplitDividends(Money eligible, Money nonEligible, Money other) {

    public SplitDividends {
        requireNonNull(eligible);
        requireNonNull(nonEligible);
        requireNonNull(other);
    }

    public static SplitDividends of(Money eligible, Money nonEligible) {
        return of(eligible, nonEligible, Money.ZERO);
    }

    public static SplitDividends of(Money eligible, Money nonEligible, Money other) {
        return SplitDividends.builder()
                .eligible(eligible)
                .nonEligible(nonEligible)
                .other(other)
                .build();
    }

    public static final SplitDividends NONE = of(Money.ZERO, Money.ZERO);

    /**
     * A dividend of the type that is split income; a capital dividend is none (it isn't taxable).
     */
    public static SplitDividends of(DividendType type, Money amount) {
        return switch (type) {
            case ELIGIBLE -> of(amount, Money.ZERO);
            case NON_ELIGIBLE -> of(Money.ZERO, amount);
            case CAPITAL -> NONE;
        };
    }

    public SplitDividends plus(SplitDividends other) {
        return of(eligible.plus(other.eligible), nonEligible.plus(other.nonEligible), this.other.plus(other.other));
    }
}
