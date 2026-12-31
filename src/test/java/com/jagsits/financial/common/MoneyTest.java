package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Money is whole cents on a long: rounding to an increment as BigDecimal does in every mode, either sign; an amount
 * finer than a cent refused; multiplying and dividing giving working figures, made money only at a precision.
 */
class MoneyTest implements WithAssertions {

    private static final List<String> AMOUNTS =
            List.of("0", "0.01", "-0.01", "0.05", "-0.05", "1234.56", "-1234.57", "1234.50", "999999.99", "-12.34");

    @ParameterizedTest
    @EnumSource(value = RoundingMode.class, mode = EnumSource.Mode.EXCLUDE, names = "UNNECESSARY")
    void roundsToAnIncrementAsBigDecimalDoes(RoundingMode mode) {
        for (var increment : List.of("0.05", "1", "0.10", "1000")) {
            for (var amount : AMOUNTS) {
                var exact = new BigDecimal(amount)
                        .divide(new BigDecimal(increment), 0, mode)
                        .multiply(new BigDecimal(increment));
                assertThat(Money.of(amount).roundedTo(Money.of(increment), mode))
                        .as("%s to %s %s", amount, increment, mode)
                        .isEqualTo(Money.of(exact));
            }
        }
    }

    @Test
    void anAmountFinerThanACentIsRefused() {
        assertThatThrownBy(() -> Money.of("0.005")).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> Money.of("-1234.565")).isInstanceOf(ArithmeticException.class);
        assertThat(Money.of("1.5000")).isEqualTo(Money.of("1.50"));
    }

    @Test
    void aLargeAmountStaysExact() {
        var large = Money.of(900_000_000_000L).plus(Money.of(900_000_000_000L));
        assertThat(large.amount()).isEqualByComparingTo("1800000000000");
        assertThat(large.minus(Money.of(900_000_000_000L))).isEqualTo(Money.of(900_000_000_000L));
        assertThat(large.negate().plus(large)).isEqualTo(Money.ZERO);
        assertThat(large.times(2L).amount()).isEqualByComparingTo("3600000000000");
        assertThat(large.isGreaterThan(Money.of(900_000_000_000L))).isTrue();
        assertThat(large.isPositive()).isTrue();
        assertThat(large.isZero()).isFalse();
    }

    @Test
    void aWorkingFigureIsMadeMoneyHalfUpOrAsItsModeSays() {
        var amount = Money.of("10.05");
        assertThat(amount.times(Rate.of("0.5")).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .isEqualTo(Money.of("5.03"));
        assertThat(amount.times(Rate.of("0.5")).toMoney(Precision.CENTS, RoundingMode.FLOOR))
                .isEqualTo(Money.of("5.02"));
        assertThat(amount.times(Rate.of("0.5")).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP))
                .isEqualTo(Money.of(5));
        assertThat(Money.of(10).dividedBy(3L).toMoney(Precision.CENTS, RoundingMode.CEILING))
                .isEqualTo(Money.of("3.34"));
        assertThat(Money.of(10).proRata(Money.of(1), Money.of(3)).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .isEqualTo(Money.of("3.33"));
    }

    @Test
    void timesAWholeNumberIsMoney() {
        assertThat(Money.of("10.05").times(3L)).isEqualTo(Money.of("30.15"));
        assertThat(Money.of("-0.01").times(7L)).isEqualTo(Money.of("-0.07"));
    }

    @Test
    void aCentIsTheEdgeOfNothing() {
        assertThat(Money.ZERO.isZero()).isTrue();
        assertThat(Money.CENT.isPositive()).isTrue();
        assertThat(Money.CENT.negate().isNegative()).isTrue();
    }

    /** A working figure's product is the exact one rounded once, half-even, to its scale, as BigDecimal's would be. */
    @Test
    void multipliesAsTheExactProductRoundedOnce() {
        var random = new Random(1);
        for (int i = 0; i < 20_000; i++) {
            var amount = BigDecimal.valueOf(random.nextLong() % 10_000_000_000_000L, 2);
            var rate = BigDecimal.valueOf(random.nextLong() % 100_000_000_000_000_000L, Rate.SCALE);
            var exact = amount.multiply(rate).setScale(WorkingMoney.SCALE, RoundingMode.HALF_EVEN);
            assertThat(Money.of(amount).times(Rate.of(rate)).amount())
                    .as("%s × %s", amount, rate)
                    .isEqualTo(exact);
        }
    }

    /** Rounded once, as the exact product divided. */
    @Test
    void proRataRoundsOnce() {
        var amount = new BigDecimal("123456789.12");
        var part = new BigDecimal("98765432.98");
        var whole = new BigDecimal("333333333.33");
        assertThat(Money.of(amount).proRata(Money.of(part), Money.of(whole)).amount())
                .isEqualTo(amount.multiply(part).divide(whole, WorkingMoney.SCALE, RoundingMode.HALF_EVEN));
    }

    @Test
    void writesItsCentsWithoutTrailingZeros() {
        var mapper = Json.mapper();
        assertThat(mapper.writeValueAsString(List.of(Money.ZERO, Money.of("0.10"), Money.of("1.01"), Money.of(5))))
                .isEqualTo("[0,0.1,1.01,5]");
    }

    @Test
    void sharedAtTheCentRoundsAsThePartsAddUp() {
        // Cumulative: 0.005, 0.01, 0.015, 0.02 at the cent, half up, are 0.01, 0.01, 0.02, 0.02.
        assertThat(Money.of("0.02")
                        .sharedAtTheCent(List.of(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)))
                .containsExactly(Money.of("0.01"), Money.ZERO, Money.of("0.01"), Money.ZERO);
        // No part carries the others' cents: each within a cent of 33.333...
        assertThat(Money.of("100").sharedAtTheCent(List.of(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)))
                .containsExactly(Money.of("33.33"), Money.of("33.34"), Money.of("33.33"));
        assertThat(Money.of("10").sharedAtTheCent(List.of(BigDecimal.ZERO, BigDecimal.ZERO)))
                .containsExactly(Money.ZERO, Money.of("10"));
    }

    @Test
    void atTheCentAddsUpToTheSumAtTheCent() {
        var third = Money.of(1).dividedBy(3L);
        assertThat(Money.atTheCent(List.of(third, third, third)))
                .containsExactly(Money.of("0.33"), Money.of("0.34"), Money.of("0.33"));
    }

    @Test
    void sharedAmongGivesTheCentsLeftToTheLargestRemainders() {
        // Exact shares 0.0143, 0.0286, 0.0571: floors 0.01, 0.02, 0.05 leave two cents, to Sam's 0.0086 and Alex's
        // 0.0071 cut, not Kit's 0.0043.
        var weights = new LinkedHashMap<String, BigDecimal>();
        weights.put("Kit", BigDecimal.ONE);
        weights.put("Sam", BigDecimal.TWO);
        weights.put("Alex", new BigDecimal("4"));
        assertThat(Money.of("0.10").sharedAmong(weights))
                .containsExactly(
                        Map.entry("Kit", Money.of("0.01")),
                        Map.entry("Sam", Money.of("0.03")),
                        Map.entry("Alex", Money.of("0.06")));
    }

    @Test
    void sharedAmongBreaksAnExactTieByTheLargerWeightThenTheOrderListed() {
        var forward = new LinkedHashMap<String, BigDecimal>();
        forward.put("Alex", BigDecimal.ONE);
        forward.put("Kit", BigDecimal.ONE);
        forward.put("Sam", BigDecimal.ONE);
        var backward = new LinkedHashMap<String, BigDecimal>();
        backward.put("Sam", BigDecimal.ONE);
        backward.put("Kit", BigDecimal.ONE);
        backward.put("Alex", BigDecimal.ONE);
        assertThat(Money.of("100").sharedAmong(forward))
                .containsEntry("Alex", Money.of("33.34"))
                .containsEntry("Kit", Money.of("33.33"))
                .containsEntry("Sam", Money.of("33.33"));
        assertThat(Money.of("100").sharedAmong(backward))
                .containsEntry("Sam", Money.of("33.34"))
                .containsEntry("Kit", Money.of("33.33"))
                .containsEntry("Alex", Money.of("33.33"));
        var unequal = new LinkedHashMap<String, BigDecimal>();
        unequal.put("Kit", new BigDecimal("1"));
        unequal.put("Sam", new BigDecimal("2"));
        unequal.put("Alex", new BigDecimal("3"));
        // 3 cents by 1:2:3 are 0.5, 1 and 1.5 cents: Kit's and Alex's halves tie, the cent to the larger weight.
        assertThat(Money.of("0.03").sharedAmong(unequal))
                .containsExactly(
                        Map.entry("Kit", Money.ZERO),
                        Map.entry("Sam", Money.of("0.01")),
                        Map.entry("Alex", Money.of("0.02")));
    }

    @Test
    void sharedAmongSharesANegativeAmountAsItsOpposite() {
        var weights = new LinkedHashMap<String, BigDecimal>();
        weights.put("Alex", BigDecimal.ONE);
        weights.put("Sam", BigDecimal.TWO);
        assertThat(Money.of("-0.10").sharedAmong(weights))
                .containsExactly(Map.entry("Alex", Money.of("-0.03")), Map.entry("Sam", Money.of("-0.07")));
    }

    @Test
    void sharedAmongGivesANilWeightNothing() {
        var weights = new LinkedHashMap<String, BigDecimal>();
        weights.put("Alex", BigDecimal.ZERO);
        weights.put("Sam", new BigDecimal("3"));
        weights.put("Kit", new BigDecimal("3"));
        assertThat(Money.of("0.03").sharedAmong(weights))
                .containsExactly(
                        Map.entry("Alex", Money.ZERO),
                        Map.entry("Sam", Money.of("0.02")),
                        Map.entry("Kit", Money.of("0.01")));
        var none = new LinkedHashMap<String, BigDecimal>();
        none.put("Alex", BigDecimal.ZERO);
        assertThat(Money.ZERO.sharedAmong(none)).containsExactly(Map.entry("Alex", Money.ZERO));
        assertThatThrownBy(() -> Money.CENT.sharedAmong(none)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sharedByTheirSharesLeavesTheRestUnsharedLosingATie() {
        var shares = new LinkedHashMap<String, Rate>();
        shares.put("Sam", Rate.of(new BigDecimal("0.5")));
        // Half of 0.05 is 0.025 for Sam and for the unshared rest: an exact tie, the cent to Sam.
        assertThat(Money.of("0.05").sharedByShares(shares)).containsExactly(Map.entry("Sam", Money.of("0.03")));
        shares.put("Alex", Rate.of(new BigDecimal("0.25")));
        // Sam 0.035, Alex 0.0175, the rest 0.0175: floors 0.03, 0.01, 0.01 leave two cents, to the largest cuts, Alex's
        // and the rest's (tied, Alex first), not Sam's.
        assertThat(Money.of("0.07").sharedByShares(shares))
                .containsExactly(Map.entry("Sam", Money.of("0.03")), Map.entry("Alex", Money.of("0.02")));
    }

    @Test
    void sharedByExactSharesGivesTheHolderAnExactTieOverTheUnsharedPart() {
        var shares = new LinkedHashMap<String, Ratio>();
        shares.put("Sam", Ratio.of(BigDecimal.ONE, BigDecimal.valueOf(12)));
        // 1 of 12 shares of $1,000,000.02 is $83,333.335 exactly, the unshared rest $916,666.685: an exact tie on the
        // half cent, which the holder takes (a 16-digit rate, 0.0833333333333333, would put Sam's under it,
        // $83,333.33).
        assertThat(Money.of("1000000.02").sharedByExactShares(shares))
                .containsExactly(Map.entry("Sam", Money.of("83333.34")));
        shares.put("Alex", Ratio.of(BigDecimal.valueOf(5), BigDecimal.valueOf(12)));
        // Of $0.13: Sam $0.010833…, Alex $0.054166…, the rest $0.065: floors 0.01, 0.05, 0.06 leave one cent, to the
        // largest cut, the rest's half cent (no tie: Alex's is $0.0041666…), which no one is paid.
        assertThat(Money.of("0.13").sharedByExactShares(shares))
                .containsExactly(Map.entry("Sam", Money.of("0.01")), Map.entry("Alex", Money.of("0.05")));
    }

    @Test
    void sharedByExactSharesPastOneLeavesNothingUnshared() {
        var shares = new LinkedHashMap<String, Ratio>();
        shares.put("Sam", Ratio.of(BigDecimal.valueOf(2), BigDecimal.valueOf(3)));
        shares.put("Alex", Ratio.of(BigDecimal.valueOf(2), BigDecimal.valueOf(3)));
        // Four thirds: nothing unshared, the whole by the two equal weights, the odd cent to the first.
        assertThat(Money.of("1.01").sharedByExactShares(shares))
                .containsExactly(Map.entry("Sam", Money.of("0.51")), Map.entry("Alex", Money.of("0.50")));
    }

    @Test
    void signedPartsAtTheCentKeepTheirSigns() {
        var parts = new LinkedHashMap<String, WorkingMoney>();
        parts.put("Sam", WorkingMoney.of(new BigDecimal("10.004")));
        parts.put("Alex", WorkingMoney.of(new BigDecimal("-3.336")));
        parts.put("Kit", WorkingMoney.of(new BigDecimal("0.007")));
        // Sum 6.675, at the cent 6.68; floors 10.00, -3.34, 0.00 (6.66) leave two cents, to Kit's 0.007 and one of
        // Sam's and Alex's equal 0.004 cuts: the larger part (10.004 to -3.336) takes it, Sam.
        assertThat(Money.atTheCent(parts))
                .containsExactly(
                        Map.entry("Sam", Money.of("10.01")),
                        Map.entry("Alex", Money.of("-3.34")),
                        Map.entry("Kit", Money.of("0.01")));
    }

    @Test
    void signedPartsAtTheCentAddUpWithEachWithinACentOfItself() {
        var random = new Random(2);
        for (int n = 0; n < 5_000; n++) {
            var parts = new LinkedHashMap<Integer, WorkingMoney>();
            int count = 1 + random.nextInt(6);
            for (int i = 0; i < count; i++) {
                parts.put(i, WorkingMoney.of(BigDecimal.valueOf(random.nextLong() % 10_000_000_000L, 6)));
            }
            var rounded = Money.atTheCent(parts);
            WorkingMoney sum = parts.values().stream().reduce(WorkingMoney.ZERO, WorkingMoney::plus);
            assertThat(Money.sum(rounded.values()))
                    .as("%s", parts)
                    .isEqualTo(sum.toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            rounded.forEach((i, part) -> assertThat(
                            part.amount().subtract(parts.get(i).amount()).abs())
                    .as("%s", parts)
                    .isLessThan(new BigDecimal("0.01")));
        }
    }

    @Test
    void sharedAmongAddsUpWithEachPartWithinACentOfItsShare() {
        var random = new Random(1);
        for (int n = 0; n < 5_000; n++) {
            var amount = Money.of(BigDecimal.valueOf(random.nextLong() % 100_000_000_00L, 2));
            var weights = new LinkedHashMap<Integer, BigDecimal>();
            int holders = 1 + random.nextInt(6);
            for (int i = 0; i < holders; i++) {
                weights.put(i, BigDecimal.valueOf(random.nextInt(1000), random.nextInt(4)));
            }
            weights.merge(0, BigDecimal.ONE, BigDecimal::add);
            var parts = amount.sharedAmong(weights);
            assertThat(Money.sum(parts.values()))
                    .as("%s by %s", amount, weights)
                    .isEqualTo(amount);
            BigDecimal total = weights.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            parts.forEach((i, part) -> {
                BigDecimal exact = amount.amount().multiply(weights.get(i)).divide(total, 20, RoundingMode.HALF_EVEN);
                assertThat(part.amount().subtract(exact).abs())
                        .as("%s by %s", amount, weights)
                        .isLessThan(new BigDecimal("0.01"));
            });
        }
    }

    @Test
    void sharedAtTheCentKeyedKeepsTheWeightsOrder() {
        var weights = new LinkedHashMap<String, BigDecimal>();
        weights.put("Sam", BigDecimal.ONE);
        weights.put("Alex", BigDecimal.TWO);
        assertThat(Money.of("0.10").sharedAtTheCent(weights))
                .containsExactly(Map.entry("Sam", Money.of("0.03")), Map.entry("Alex", Money.of("0.07")));
    }

    /**
     * Two cents by exact weights: Sam paid two thirds of a dollar of the type, Alex two dollars; their shares are half
     * a cent and a cent and a half, an exact tie, so the odd cent goes to Alex, paid more. Sam's weight as a working
     * figure (0.6666666667) put Sam's share above the half and gave Sam the cent. Between equal weights, the first.
     */
    @Test
    void sharedByExactWeightsATieToTheOnePaidMoreThenTheFirst() {
        var weights = new LinkedHashMap<String, Ratio>();
        weights.put("Sam", Ratio.inDollars(Money.of(1)).times(Ratio.of(BigDecimal.TWO, new BigDecimal(3))));
        weights.put("Alex", Ratio.inDollars(Money.of(2)));
        assertThat(Money.of("0.02").sharedAmongByRatios(weights))
                .containsExactly(Map.entry("Sam", Money.ZERO), Map.entry("Alex", Money.of("0.02")));

        var equal = new LinkedHashMap<String, Ratio>();
        equal.put("Sam", Ratio.of(BigDecimal.ONE, new BigDecimal(3)));
        equal.put("Alex", Ratio.of(BigDecimal.ONE, new BigDecimal(3)));
        assertThat(Money.of("-0.01").sharedAmongByRatios(equal))
                .containsExactly(Map.entry("Sam", Money.of("-0.01")), Map.entry("Alex", Money.ZERO));
    }

    @Test
    void sharedAtTheCentTakesNoWeightBelowNil() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Money.of(1).sharedAtTheCent(List.of(BigDecimal.ONE, BigDecimal.ONE.negate())));
    }

    /**
     * $100.00 and $999,900.01 each at 999,950.01 / 1,000,000.01 cut $0.005000000005 and $0.004999999995 past their
     * floors: the cent their sum leaves goes to the first, whose cut is larger by a hair no ten-place figure holds.
     */
    @Test
    void partsAtTheCentAreFlooredAndRemaindersComparedExactly() {
        var share = Ratio.of(Money.of("999950.01"), Money.of("1000000.01"));
        var amounts = new LinkedHashMap<String, Money>();
        amounts.put("first", Money.of("100.00"));
        amounts.put("second", Money.of("999900.01"));

        var parts = Money.atTheCent(amounts, Map.of("first", share, "second", share));

        assertThat(parts).containsEntry("first", Money.of("100.00")).containsEntry("second", Money.of("999850.01"));
    }
}
