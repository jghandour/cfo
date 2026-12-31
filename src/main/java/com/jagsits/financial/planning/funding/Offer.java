package com.jagsits.financial.planning.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.util.Optional;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * Asked of every source the same way: the funding chain, the funding policies and the fills read it, and only the
 * source's own withdrawal books anything.
 *
 * @param open         whether it can be drawn on the date for a payment (not a locked-in account before it's a
 *                     LIF, not a spousal RRSP in its attribution wait); its minimum is paid regardless
 * @param maximum      the most it can give now: above any minimum balance, and a LIF within its yearly maximum
 * @param fundable     what a funding policy may take of it for a short payment: zero for a source it may not draw
 *                     on for one
 * @param minimum      what the law has it pay out by December 31 whatever else is drawn: the rest of a RRIF's or
 *                     LIF's minimum (not withheld on)
 * @param blocked      what it owes but its payer can't pay now (a shareholder loan past what its corporation can
 *                     repay this year)
 * @param taxableOwner the living person whose taxable income a withdrawal adds to (RRSPs, RRIFs, LIFs); null for
 *                     other sources
 */
@With
@Builder(toBuilder = true)
public record Offer(
        boolean open,
        Money maximum,
        Money fundable,
        Money minimum,
        Money blocked,
        @Nullable PersonId taxableOwner,
        Withholding withholding) {

    public Offer {
        requireNonNull(maximum);
        requireNonNull(fundable);
        requireNonNull(minimum);
        requireNonNull(blocked);
        requireNonNull(withholding);
    }

    public static final Offer NONE =
            Offer.builder().maximum(Money.ZERO).fundable(Money.ZERO).build();

    public static OfferBuilder builder() {
        return new OfferBuilder()
                .open(true)
                .minimum(Money.ZERO)
                .blocked(Money.ZERO)
                .withholding(Withholding.NONE);
    }

    public Optional<PersonId> findTaxableOwner() {
        return Optional.ofNullable(taxableOwner);
    }

    /**
     * What a source that can give {@code drawable} offers a short payment: nothing under a cent, which no withdrawal of
     * it could deliver (the owner's rule, 2026-11-17).
     */
    public static Money fundableOf(Money drawable) {
        return drawable.isLessThan(Money.CENT) ? Money.ZERO : drawable;
    }

    public Money netOfAll() {
        return withholding.netOf(grossOfAll());
    }

    public Money grossOfAll() {
        return open ? maximum : Money.ZERO;
    }
}
