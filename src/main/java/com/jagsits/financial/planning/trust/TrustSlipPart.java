package com.jagsits.financial.planning.trust;

import lombok.Builder;

/**
 * Which of a trust's T3 slips to a taxpayer a part of its income is on, and whether it is their split income: the
 * return designates the dividends on each slip, so the T1 reads them as the slip does (DividendsDesignated).
 *
 * @param deemedIncomeOfThePerson         what s. 75(2) makes a contributor's: a slip of its own, none of it designated
 *     (T4013)
 * @param individualWhoseDeathIsThatDeath paid to the individual whose death s. 104(4)(a) fixes for an alter ego or
 *     joint trust (s. 104(6)(b) B(i)(A)), anyone where it has none: a slip apart from the others'
 * @param split                           the beneficiary's split income (s. 120.4(1) "split income")
 */
@Builder(toBuilder = true)
public record TrustSlipPart(boolean deemedIncomeOfThePerson, boolean individualWhoseDeathIsThatDeath, boolean split) {

    /** The slip it's on, whether or not it's split income. */
    public TrustSlipPart slip() {
        return split ? toBuilder().split(false).build() : this;
    }
}
