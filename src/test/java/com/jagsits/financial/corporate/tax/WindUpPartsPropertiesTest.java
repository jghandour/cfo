package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import org.assertj.core.api.WithAssertions;

/**
 * {@link WindUpPaidOut#parts} by shares (s. 84(2)): over three or more holders and the shares no holder here
 * holds, no holder is returned more paid-up capital than it's paid, and each line adds up to the whole's.
 */
class WindUpPartsPropertiesTest implements WithAssertions {

    @Property(tries = Tries.NORMAL)
    void capitalWithinWhatsPaidAndLinesAddUp(
            @ForAll("payoutCents") long payoutCents,
            @ForAll("percents") int capitalPercent,
            @ForAll("percents") int capitalDividendPercent,
            @ForAll("percents") int eligiblePercent,
            @ForAll("holdersShares") List<Integer> shares,
            @ForAll("outsideShares") int outsideShares) {
        long capitalCents = payoutCents * capitalPercent / 100;
        long excess = payoutCents - capitalCents;
        long capitalDividendCents = excess * capitalDividendPercent / 100;
        long eligibleCents = (excess - capitalDividendCents) * eligiblePercent / 100;
        Money payout = cents(payoutCents);
        Money capital = cents(capitalCents);
        Money capitalDividend = cents(capitalDividendCents);
        Money eligible = cents(eligibleCents);
        Money nonEligible = cents(excess - capitalDividendCents - eligibleCents);
        var whole = WindUpPaidOut.builder()
                .capitalGain(Money.ZERO)
                .fundsDistributed(payout)
                .paidUpCapitalReturned(capital)
                .capitalDividend(capitalDividend)
                .eligibleDividend(eligible)
                .nonEligibleDividend(nonEligible)
                .dividendRefund(Money.ZERO)
                .build();
        int issued = shares.stream().mapToInt(Integer::intValue).sum() + outsideShares;
        var rates = new LinkedHashMap<Integer, Rate>();
        for (int i = 0; i < shares.size(); i++) {
            rates.put(
                    i,
                    Rate.of(BigDecimal.valueOf(shares.get(i))
                            .divide(BigDecimal.valueOf(issued), 10, java.math.RoundingMode.DOWN)));
        }
        var values = payout.sharedByShares(rates);
        var holders = new LinkedHashMap<Integer, WindUpPaidOut.Holder>();
        rates.forEach((i, share) -> holders.put(
                i,
                WindUpPaidOut.Holder.builder()
                        .value(values.get(i))
                        .split(WindUpPaidOut.Split.OneClass.builder()
                                .share(Ratio.of(share))
                                .build())
                        .build()));
        var parts = whole.parts(holders, -1);
        Money returned = Money.ZERO;
        Money capitals = Money.ZERO;
        Money eligibles = Money.ZERO;
        Money nonEligibles = Money.ZERO;
        Money paid = Money.ZERO;
        for (var entry : parts.entrySet()) {
            var part = entry.getValue();
            assertThat(part.paidUpCapitalReturned()).isGreaterThanOrEqualTo(Money.ZERO);
            assertThat(part.paidUpCapitalReturned()).isLessThanOrEqualTo(part.fundsDistributed());
            assertThat(part.capitalDividend()).isGreaterThanOrEqualTo(Money.ZERO);
            assertThat(part.eligibleDividend()).isGreaterThanOrEqualTo(Money.ZERO);
            assertThat(part.nonEligibleDividend()).isGreaterThanOrEqualTo(Money.ZERO);
            if (entry.getKey() >= 0) {
                assertThat(part.fundsDistributed()).isEqualTo(values.get(entry.getKey()));
            }
            returned = returned.plus(part.paidUpCapitalReturned());
            capitals = capitals.plus(part.capitalDividend());
            eligibles = eligibles.plus(part.eligibleDividend());
            nonEligibles = nonEligibles.plus(part.nonEligibleDividend());
            paid = paid.plus(part.fundsDistributed());
        }
        assertThat(paid).isEqualTo(payout);
        assertThat(returned).isEqualTo(capital);
        assertThat(capitals).isEqualTo(capitalDividend);
        assertThat(eligibles).isEqualTo(eligible);
        assertThat(nonEligibles).isEqualTo(nonEligible);
    }

    private static Money cents(long cents) {
        return Money.of(BigDecimal.valueOf(cents, 2));
    }

    /**
     * Review SHOULD 6: by value with a holder's own paid-up capital given past its value's share of the whole's (a
     * fixed claim on a wind-up without classes). $1,000 paid out, $100 of paid-up capital, the $900 dividend all capital:
     * Alex's half returned its own $500, so its dividend is nil; the outside half's capital returned is the rest of the
     * whole's (−$400), its dividend $900, so the dividends add up to the whole's and the capital dividend fits within
     * them. Each holder's lines add up to what it's paid. Before, the outside's was its value's share ($50), the
     * dividends $450 against a $900 capital dividend, and the split threw.
     */
    @SuppressWarnings("unused")
    @Provide
    Arbitrary<Long> payoutCents() {
        return Arbitraries.longs().between(1, 100_000_000);
    }

    @SuppressWarnings("unused")
    @Provide
    Arbitrary<Integer> percents() {
        return Arbitraries.integers().between(0, 100);
    }

    /** Three to six holders' shares. */
    @SuppressWarnings("unused")
    @Provide
    Arbitrary<List<Integer>> holdersShares() {
        return Arbitraries.integers().between(1, 1000).list().ofMinSize(3).ofMaxSize(6);
    }

    @SuppressWarnings("unused")
    @Provide
    Arbitrary<Integer> outsideShares() {
        return Arbitraries.integers().between(0, 1000);
    }

    @org.junit.jupiter.api.Test
    void anOwnPaidUpCapitalPastItsShareLeavesTheOutsideTheRest() {
        var whole = WindUpPaidOut.builder()
                .capitalGain(Money.ZERO)
                .fundsDistributed(Money.of("1000.00"))
                .paidUpCapitalReturned(Money.of("100.00"))
                .capitalDividend(Money.of("900.00"))
                .eligibleDividend(Money.ZERO)
                .nonEligibleDividend(Money.ZERO)
                .dividendRefund(Money.ZERO)
                .build();
        var holders = new LinkedHashMap<Integer, WindUpPaidOut.Holder>();
        holders.put(
                0,
                WindUpPaidOut.Holder.builder()
                        .value(Money.of("500.00"))
                        .split(WindUpPaidOut.Split.OwnPaidUpCapital.builder()
                                .paidUpCapital(Money.of("500.00"))
                                .build())
                        .build());
        var alex = whole.parts(holders, -1).get(0);
        assertThat(alex.paidUpCapitalReturned()).isEqualTo(Money.of("500.00"));
        assertThat(alex.capitalDividend()).isEqualTo(Money.ZERO);
        assertThat(alex.paidUpCapitalReturned()
                        .plus(alex.capitalDividend())
                        .plus(alex.eligibleDividend())
                        .plus(alex.nonEligibleDividend()))
                .isEqualTo(Money.of("500.00"));
    }
}
