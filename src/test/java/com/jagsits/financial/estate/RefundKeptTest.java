package com.jagsits.financial.estate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import java.math.BigDecimal;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The refund kept's next round where it pays more than the round before and no residual share has value, and what's
 * kept shared among the holders.
 */
class RefundKeptTest implements WithAssertions {

    /**
     * $100 more paid out, the residual shares worth nothing: shared by each holder's exact part of them, 1 and 11 of 12
     * shares. $8.333… and $91.666…, $8.33 and $91.67 at the cent by the largest remainder; not by each share as cents
     * of a dollar ($0.08 and $0.92 of $1, $8.00 and $92.00).
     */
    @Test
    void morePaidOutWithNoResidualValueIsSharedByTheExactShares() {
        var next = RefundKept.next(
                Money.of("-100"),
                List.of(Money.ZERO, Money.ZERO),
                List.of(Money.of("500"), Money.of("1000")),
                List.of(shares(1, 12), shares(11, 12)));

        assertThat(next).containsExactly(Money.of("-8.33"), Money.of("-91.67"));
    }

    /** Three holders of a third each: $33.333… each, the cent left to the first (a tie, equal shares). */
    @Test
    void aCentLeftOnEqualThirdsGoesToTheFirst() {
        var next = RefundKept.next(
                Money.of("-100"),
                List.of(Money.ZERO, Money.ZERO, Money.ZERO),
                List.of(Money.of("10"), Money.of("10"), Money.of("10")),
                List.of(shares(1, 3), shares(1, 3), shares(1, 3)));

        assertThat(next).containsExactly(Money.of("-33.34"), Money.of("-33.33"), Money.of("-33.33"));
    }

    /**
     * Worked by hand: $367,530 kept off two holders, 7/8 and 1/8 of it ($321,588.75 and $45,941.25), all of it the
     * $2,649 Part III.1 tax and the $364,881 past the corporation's means, no refund forgone. The tax by what's off
     * each, $2,317.875 and $331.125: a tie at the half cent, to the larger, $2,317.88 and $331.12. That leaves
     * $319,270.87 and $45,610.13 of each one's off. What's past the means by the same parts is $319,270.875 and
     * $45,610.125, a tie again; the larger has no room for its cent (each part within what the tax leaves of its off),
     * so $319,270.87 and $45,610.13: each refund forgone nil. Shared each on its own, both ties to the larger, its parts
     * came to a cent past its off, a refund forgone of −$0.01, and the other's +$0.01.
     */
    @Test
    void pastTheMeansIsWithinWhatThePartIII1TaxLeaves() {
        var off = List.of(Money.of("321588.75"), Money.of("45941.25"));
        var partIII1 = List.of(Money.of("2317.88"), Money.of("331.12"));

        var past = RefundKept.pastMeans(Money.of("364881"), Money.of("367530"), off, partIII1);

        assertThat(past).containsExactly(Money.of("319270.87"), Money.of("45610.13"));
    }

    private static Ratio shares(long shares, long issued) {
        return Ratio.of(BigDecimal.valueOf(shares), BigDecimal.valueOf(issued));
    }
}
