package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.common.Money;
import java.util.function.Supplier;

/** A shareholder's disposition of its shares of a corporation winding up and paying it out (s. 84(2)). */
public final class WoundUpShares {

    private WoundUpShares() {}

    /**
     * Its capital gain on the shares (negative: its loss): the paid-up capital returned is their proceeds, the s. 84(2)
     * dividend left out (s. 54 "proceeds of disposition" (j)), less their adjusted cost base. A loss is less the taxable
     * and capital dividends received on them that s. 112(3.01) doesn't leave out ({@code dividendsOnShares}, the
     * wind-up's own included where they count; s. 112(3)(b)), nil at least. Wound up into it under s. 88(1), the
     * capital returned comes off the cost base (s. 53(2)(a)(ii)), what's past it a gain (s. 40(3)), and the winding-up
     * disposes of the shares at the cost base left (s. 88(1)(b)(ii)): no loss.
     */
    public static Money gainOrLoss(
            Money capitalReturned, Money adjustedCostBase, boolean intoParent, Supplier<Money> dividendsOnShares) {
        Money gain = capitalReturned.minus(adjustedCostBase);
        if (intoParent) {
            return gain.atLeastZero();
        }
        // Any loss, however small.
        if (gain.compareTo(Money.ZERO) >= 0) {
            return gain;
        }
        return ShareLoss.ofACorporation(gain, dividendsOnShares.get());
    }
}
