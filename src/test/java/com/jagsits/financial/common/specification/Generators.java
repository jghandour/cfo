package com.jagsits.financial.common.specification;

import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.Combinators;
import com.jagsits.financial.common.specification.property.Tuple;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

/**
 * The specifications' shared draws: amounts, signed amounts and days, each valid input a request can hold and nothing
 * of the law (no threshold, rate or limit), so a model drawing from them stays its own (docs/testing.md, A calculator,
 * complete, (13)). A calculator's generator weighs its own regions with them.
 */
public final class Generators {

    private Generators() {}

    /**
     * Any whole number from {@code min} to {@code max}, each as often: a wide range's own draws lean to small values,
     * which would move a generator's regions.
     */
    public static Arbitrary<Integer> between(int min, int max) {
        return Arbitraries.integers().between(min, max).uniform();
    }

    /** {@link #between(int, int)}'s, for longs. */
    public static Arbitrary<Long> longsBetween(long min, long max) {
        return Arbitraries.longs().between(min, max).uniform();
    }

    /**
     * Amounts at the cent: nil a fifth of the time, any cent up to {@code most} most of the time, a whole number of
     * {@code step}s up to {@code most} (the round figures people enter), and now and then any cent up to {@code tail}.
     */
    public static Arbitrary<BigDecimal> amounts(BigDecimal most, BigDecimal step, BigDecimal tail) {
        long stepWhole = step.longValueExact();
        int steps = most.divide(step, 0, RoundingMode.UNNECESSARY).intValueExact();
        return Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(4, centsUpTo(most)),
                Tuple.of(2, between(0, steps).map(k -> BigDecimal.valueOf(k * stepWhole))),
                Tuple.of(1, centsUpTo(tail)));
    }

    /** Any cent from nil to {@code most}, uniformly. */
    public static Arbitrary<BigDecimal> centsUpTo(BigDecimal most) {
        return longsBetween(0, most.movePointRight(2).longValueExact()).map(c -> BigDecimal.valueOf(c, 2));
    }

    /**
     * An amount around {@code at}: half the time a cent either side or on it, else within {@code spread} of it; never
     * below nil. For a figure the law turns on, which the calculator's generator names.
     */
    public static Arbitrary<BigDecimal> near(BigDecimal at, BigDecimal spread) {
        long cents = spread.movePointRight(2).longValueExact();
        return Arbitraries.frequencyOf(Tuple.of(1, longsBetween(-1, 1)), Tuple.of(1, longsBetween(-cents, cents)))
                .map(c -> at.add(BigDecimal.valueOf(c, 2)).max(BigDecimal.ZERO));
    }

    /** A part of {@code whole}, at the cent (down), up to {@code percent}% of it. */
    public static Arbitrary<BigDecimal> partOf(BigDecimal whole, int percent) {
        return Combinators.combine(between(0, percent), between(0, 10_000))
                .as((p, f) -> whole.multiply(BigDecimal.valueOf((long) p * f))
                        .divide(BigDecimal.valueOf(1_000_000), 2, RoundingMode.DOWN));
    }

    /** {@code amount} one time in {@code oneIn}, else nil. */
    public static Arbitrary<BigDecimal> sometimes(int oneIn, Arbitrary<BigDecimal> amount) {
        return Arbitraries.frequencyOf(Tuple.of(oneIn - 1, Arbitraries.just(BigDecimal.ZERO)), Tuple.of(1, amount));
    }

    /**
     * {@code amount} split into {@code parts} at the cent, adding up to it: by weights from 1 to 10, a quarter of them
     * nil (the last never).
     */
    public static Arbitrary<List<BigDecimal>> split(BigDecimal amount, int parts) {
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(0)), Tuple.of(3, between(1, 10)))
                .list()
                .ofSize(parts)
                .map(weights -> {
                    var w = new ArrayList<>(weights);
                    w.set(parts - 1, Math.max(w.get(parts - 1), 1));
                    int total = w.stream().mapToInt(Integer::intValue).sum();
                    var split = new ArrayList<BigDecimal>();
                    BigDecimal left = amount;
                    for (int i = 0; i < parts - 1; i++) {
                        BigDecimal part = amount.multiply(BigDecimal.valueOf(w.get(i)))
                                .divide(BigDecimal.valueOf(total), 2, RoundingMode.DOWN);
                        split.add(part);
                        left = left.subtract(part);
                    }
                    split.add(left);
                    return List.copyOf(split);
                });
    }

    /** {@code amounts}, negative a quarter of the time. */
    public static Arbitrary<BigDecimal> signed(Arbitrary<BigDecimal> amounts) {
        return Arbitraries.frequencyOf(Tuple.of(3, amounts), Tuple.of(1, amounts.map(BigDecimal::negate)));
    }

    /**
     * A day of {@code year} up to its {@code last} day of the year, a third of the time one of a few (January 1, February
     * 1, and the 100th, 200th and 300th days, each at most the last), so that a day often has more than one event.
     */
    public static Arbitrary<LocalDate> days(Year year, int last) {
        return Arbitraries.frequencyOf(
                        Tuple.of(2, between(1, last)),
                        Tuple.of(1, Arbitraries.of(1, 32, 100, 200, 300).map(d -> Math.min(d, last))))
                .map(year::atDay);
    }

    /** The {@code day}th day of {@code year}, its last where the year is shorter. */
    public static LocalDate atDay(Year year, int day) {
        return year.atDay(Math.min(day, year.length()));
    }

    /** True with weight {@code present} against {@code absent} for false: a thing that happens one time in so many. */
    public static Arbitrary<Boolean> chance(int absent, int present) {
        return Arbitraries.frequencyOf(
                Tuple.of(absent, Arbitraries.just(false)), Tuple.of(present, Arbitraries.just(true)));
    }

    /** {@code value} with weight {@code present} against {@code absent} for nothing. */
    public static <T> Arbitrary<Optional<T>> optional(int absent, int present, Arbitrary<T> value) {
        return Arbitraries.frequencyOf(
                Tuple.of(absent, Arbitraries.just(Optional.empty())), Tuple.of(present, value.map(Optional::of)));
    }

    /** {@code n} draws, the {@code i}th from {@code draw(i)} (0 to n - 1), in order. */
    public static <T> Arbitrary<List<T>> all(int n, IntFunction<Arbitrary<T>> draw) {
        return all(IntStream.range(0, n).mapToObj(draw).toList());
    }

    /** One draw from each of {@code draws}, in order (none for no draws). */
    public static <T> Arbitrary<List<T>> all(List<Arbitrary<T>> draws) {
        return draws.isEmpty()
                ? Arbitraries.just(List.of())
                : Combinators.combine(draws).as(List::copyOf);
    }
}
