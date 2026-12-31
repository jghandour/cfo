package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.solver.Optimum;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The gift claim's search (T3Return.leastTaxClaim) on a tax V-shaped in the claim, as the province's foreign tax
 * credit's room makes it: $5,000 less the federal (29%) and provincial (11.16%) gift credits, each written at the cent,
 * down to a kink, past it the provincial room shrinking at 11.16%, written at the cent. Each tax's least claim is worked
 * from every cent near the kink (the tax falls 40 cents a dollar of claim to it and rises past it, so none further
 * off is as low). The level is the credits taken off, the claim's own cents where no credit is capped.
 */
class T3GiftClaimSearchTest implements WithAssertions {

    private static final long MOST = 1_000_000;
    private static final BigDecimal FEDERAL = new BigDecimal("0.29");
    private static final BigDecimal PROVINCIAL = new BigDecimal("0.1116");

    /** A kink 112 cents from the limit: the pieces' test sees the whole limit as two pieces, the kink's cent not. */
    @Test
    void findsTheLeastAtAKinkNearTheLimit() {
        var tax = vee(999_888);

        assertThat(search(tax, MOST)).isEqualTo(999_888);
        assertThat(tax.apply(999_888L)).isEqualTo(Money.of("984.44"));
    }

    @Test
    void findsTheLeastWhereverTheKinkIsNearTheLimit() {
        for (long kink = MOST - 300; kink < MOST; kink++) {
            var tax = vee(kink);

            assertThat(search(tax, MOST)).as("kink at %d", kink).isEqualTo(everyCentNear(tax, kink));
        }
    }

    /**
     * Multiple interior kinks including a narrow dip right above the $200 donation threshold and a second deeper dip
     * later in the range: the search's bound finds the global minimum.
     */
    @Test
    void findsGlobalMinimumAcrossMultipleKinks() {
        long most = 100_000;
        Function<Long, Money> tax = cents -> {
            // Flat at $500 except two narrow dips: -$1.20 at 20_400 and -$2.00 at 61_234.
            long d1 = Math.abs(cents - 20_400);
            long d2 = Math.abs(cents - 61_234);
            Money dip1 = d1 < 300 ? cents((300 - d1) * 4 / 10) : Money.ZERO;
            Money dip2 = d2 < 500 ? cents((500 - d2) * 4 / 10) : Money.ZERO;
            return Money.of("500.00").minus(dip1).minus(dip2);
        };

        assertThat(search(tax, most)).isEqualTo(61_234);
    }

    /**
     * The credits capped at the tax they come off past a claim: the tax flat at its least from there to the limit, the
     * least claim the plateau's first cent, the plateau closed whole on its one level.
     */
    @Test
    void findsTheFirstClaimOfThePlateau() {
        Function<Long, Money> credits = cents -> cents(cents)
                .times(FEDERAL.add(PROVINCIAL))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .min(Money.of("3210.98"));
        var solved = T3Return.leastTaxClaim(
                claim ->
                        levelled(Money.of("5000.00").minus(credits.apply(claim.cents())), credits.apply(claim.cents())),
                cents(MOST));

        long expected = 0;
        while (credits.apply(expected).isLessThan(Money.of("3210.98"))) {
            expected++;
        }
        assertThat(solved.value()).isEqualTo(cents(expected));
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
    }

    private long search(Function<Long, Money> tax, long most) {
        var solved = T3Return.leastTaxClaim(
                claim -> Optimum.Levelled.builder()
                        .value(tax.apply(claim.cents()).toWorking())
                        .level(List.of(claim))
                        .tooth(Money.ZERO)
                        .build(),
                cents(most));
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
        return solved.value().cents();
    }

    private static Optimum.Levelled levelled(Money tax, Money level) {
        return Optimum.Levelled.builder()
                .value(tax.toWorking())
                .level(List.of(level))
                .tooth(Money.ZERO)
                .build();
    }

    private static long everyCentNear(Function<Long, Money> tax, long kink) {
        long best = Math.max(0, kink - 1_000);
        for (long claim = best + 1; claim <= Math.min(MOST, kink + 1_000); claim++) {
            if (tax.apply(claim).isLessThan(tax.apply(best))) {
                best = claim;
            }
        }
        return best;
    }

    private static Function<Long, Money> vee(long kink) {
        return cents -> {
            Money claim = cents(cents);
            Money toKink = claim.min(cents(kink));
            Money pastKink = claim.minus(cents(kink)).atLeastZero();
            return Money.of("5000.00")
                    .minus(toKink.times(FEDERAL).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .minus(toKink.times(PROVINCIAL).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .plus(pastKink.times(PROVINCIAL).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        };
    }

    private static Money cents(long cents) {
        return Money.of(BigDecimal.valueOf(cents, 2));
    }
}
