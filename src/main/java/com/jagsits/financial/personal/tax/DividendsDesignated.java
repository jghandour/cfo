package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import java.math.RoundingMode;
import lombok.Builder;

/**
 * A beneficiary's part of a trust's dividends paid in its year, as its return designates it (s. 104(19)(a)(i): an amount
 * in the return, so at the cent, one a beneficiary and type for the year): each type's part rounded down, so no type is
 * designated past what was paid of it, nor past what the trust received of it ((d)); what the rounding leaves is paid
 * but not designated, the beneficiary's income under s. 104(13)(a) all the same, on the slip's box 26. The trust and
 * the beneficiary's return read it alike.
 *
 * @param eligible      box 49's actual amount
 * @param nonEligible   box 23's actual amount
 * @param notDesignated paid out of the dividends but not designated (s. 104(13)(a)): in box 26
 */
@Builder
public record DividendsDesignated(Money eligible, Money nonEligible, Money notDesignated) {

    public DividendsDesignated {
        requireNonNull(eligible);
        requireNonNull(nonEligible);
        requireNonNull(notDesignated);
    }

    /**
     * The year's designations of what was paid the beneficiary of each type; what s. 75(2) makes the person's isn't
     * designated, theirs whole on a slip of its own (T4013): every type its actual amount, none in box 26.
     */
    public static DividendsDesignated of(Money eligiblePaid, Money nonEligiblePaid, boolean deemedIncomeOfThePerson) {
        if (deemedIncomeOfThePerson) {
            return DividendsDesignated.builder()
                    .eligible(eligiblePaid)
                    .nonEligible(nonEligiblePaid)
                    .notDesignated(Money.ZERO)
                    .build();
        }
        Money eligible = eligiblePaid.roundedTo(Money.CENT, RoundingMode.DOWN);
        Money nonEligible = nonEligiblePaid.roundedTo(Money.CENT, RoundingMode.DOWN);
        return DividendsDesignated.builder()
                .eligible(eligible)
                .nonEligible(nonEligible)
                .notDesignated(eligiblePaid.minus(eligible).plus(nonEligiblePaid.minus(nonEligible)))
                .build();
    }
}
