package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.ReadsTheAmount;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRates;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The marginal rates endpoint's bands: the tax on the next $100 of each kind of income, scanned across incomes for a
 * year, province and age, each turn found by the tax's fitted lines either side, worked out once by key.
 */
@RequiredArgsConstructor
final class MarginalRateScan {

    private final DefaultPersonalTaxEngine taxEngine;
    private final PersonalTaxRules rules;
    private final String engineVersion;

    private static final int SCAN_STEP = 100;
    /** A step's dollars, so the search for a change in it always settles. */
    private static final int SCAN_SEARCH_LIMIT = 64;

    /**
     * A rate is the tax on the next $100 of the kind: the return's lines are written at the cent, so the tax on a
     * dollar moves by their cents as much as by its rate.
     */
    private static final int RATE_SPAN = 100;

    /**
     * Where the ordinary rate turns, the tax's line either side is fitted through this many returns this far apart, the
     * gap halved while they aren't on a line within {@link #ON_THE_LINE} (another turn within its reach).
     */
    private static final int FIT_POINTS = 10;

    private static final int FIT_GAP = 20;

    /** The returns' cents: a fitted line's returns are on it within these. */
    private static final BigDecimal ON_THE_LINE = new BigDecimal("0.03");

    /**
     * How far past a whole dollar a turn found is still taken as at it: the fitted lines put a turn at a dollar (an Act's
     * threshold) within a third of a dollar; one between dollars is the dollar it falls within, as the rate on the
     * next dollar first moves there.
     */
    private static final BigDecimal WITHIN_A_DOLLAR = new BigDecimal("0.3");

    /** The rate on the next $100 moving by more than the returns' cents move it (a cent or two on the $100). */
    private static final BigDecimal TURNING = new BigDecimal("0.0005");

    private static final int SCAN_TOP = 300_000;
    private static final int NARROWEST_BAND = 1_000;
    private static final BigDecimal SAME_RATE = new BigDecimal("0.001");

    /**
     * Bands by year, province and age: they depend only on the reference data, so each is worked out once, when first
     * asked for (a scan of incomes to SCAN_TOP by SCAN_STEP). Bounded at many times what a page and a plan ask for.
     */
    private final Cache<MarginalRatesKey, MarginalRates> marginalRatesCache =
            Caffeine.newBuilder().maximumSize(1_000).build();

    @Builder(toBuilder = true)
    private record MarginalRatesKey(Year year, Province province, int age) {

        MarginalRatesKey {
            requireNonNull(year);
            requireNonNull(province);
        }

        static MarginalRatesKey of(Year year, Province province, int age) {
            return MarginalRatesKey.builder()
                    .year(year)
                    .province(province)
                    .age(age)
                    .build();
        }
    }

    /** The year's marginal rates for the province and age, each worked out once. */
    MarginalRates marginalRates(Year year, Province province, int age) {
        validate(year, age);
        return marginalRatesCache.get(MarginalRatesKey.of(year, province, age), _ -> scan(year, province, age));
    }

    private static void validate(Year year, int age) {
        var errors = new ArrayList<ValidationError>();
        if (year.getValue() < 2000 || year.getValue() > 2200) {
            errors.add(ValidationError.of("year", "must be between 2000 and 2200"));
        }
        if (age < 0 || age > 120) {
            errors.add(ValidationError.of("age", "must be between 0 and 120"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    private MarginalRates scan(Year year, Province province, int age) {
        var points = new ArrayList<Point>();
        Point previous = null;
        for (int income = 0; income <= SCAN_TOP; income += SCAN_STEP) {
            var point = point(year, province, age, income);
            if (previous == null) {
                points.add(point);
                previous = point;
                continue;
            }
            if (previous.income() >= income) {
                continue;
            }
            // Find each change since the last sample: a dividend's rate can change before the ordinary rate does, and a
            // short step (a provincial health-levy tier) can start and end between two samples. The rate on the next
            // $100 starts to move up to $100 before the ordinary rate turns, so where it does, the turn is where the
            // tax's lines either side meet, to the dollar.
            var before = previous;
            while (before.income() < income && before.differs(point)) {
                var from = before;
                // The first dollar after from's that differs from it (income itself does).
                int at = Math.toIntExact(Threshold.least(
                                from.income() + 1L,
                                income,
                                mid -> point(year, province, age, Math.toIntExact(mid))
                                        .differs(from),
                                SCAN_SEARCH_LIMIT)
                        .value());
                var changed = point(year, province, age, at);
                if (changed.rate().minus(from.rate()).value().abs().compareTo(TURNING) > 0) {
                    // The rates from the turn on: those on the next $100 from the dollar after it.
                    int turn = Math.max(at, turn(year, province, age, at));
                    before = point(year, province, age, turn + 1).toBuilder()
                            .income(turn)
                            .build();
                } else {
                    before = changed;
                }
                points.add(before);
            }
            previous = before.income() > income ? before : point;
        }
        // Bands from the change points. A narrow one (a provincial health-levy step, or a credit phasing out over a
        // short span) is folded into the band after it, which then starts where the narrow one did. A rate that doesn't
        // change into the next band keeps its value there, so a band's top says which rates moved.
        var bands = new ArrayList<MarginalRates.Band>();
        Money carriedFrom = null;
        for (int i = 0; i < points.size(); i++) {
            Money from =
                    carriedFrom != null ? carriedFrom : Money.of(points.get(i).income());
            Money to = i + 1 < points.size() ? Money.of(points.get(i + 1).income()) : null;
            if (to != null && narrow(points, i)) {
                // One where only the dividend rates moved (a dividend's gross-up reaching a threshold before the
                // ordinary rate's, its rate on the next $100 moving over the gross-up's span) stays with the band
                // before it, so the ordinary rate's edges are where that rate changes.
                if (carriedFrom == null
                        && !bands.isEmpty()
                        && !differs(bands.getLast().rate(), points.get(i).rate())) {
                    bands.set(bands.size() - 1, bands.getLast().withTo(to));
                } else {
                    carriedFrom = from;
                }
                continue;
            }
            carriedFrom = null;
            var point = points.get(i);
            var band = MarginalRates.Band.builder()
                    .from(from)
                    .to(to)
                    .rate(ordinaryRate(year, province, age, points, i))
                    .eligibleDividendRate(point.eligibleDividendRate())
                    .nonEligibleDividendRate(point.nonEligibleDividendRate());
            if (!bands.isEmpty()) {
                var last = bands.getLast();
                if (!differs(last.rate(), point.rate())) {
                    band.rate(last.rate());
                }
                if (!differs(last.eligibleDividendRate(), point.eligibleDividendRate())) {
                    band.eligibleDividendRate(last.eligibleDividendRate());
                }
                if (!differs(last.nonEligibleDividendRate(), point.nonEligibleDividendRate())) {
                    band.nonEligibleDividendRate(last.nonEligibleDividendRate());
                }
            }
            var built = band.build();
            if (!bands.isEmpty()
                    && built.withFrom(bands.getLast().from())
                            .withTo(null)
                            .equals(bands.getLast().withTo(null))) {
                bands.set(bands.size() - 1, bands.getLast().withTo(to));
            } else {
                bands.add(built);
            }
        }
        return MarginalRates.builder()
                .engine(Engine.of(engineVersion, taxEngine.tablesUsed(year).plus(rules.tablesUsed(year))))
                .year(year)
                .age(age)
                .bands(bands)
                .oasRecoveryThreshold(rules.oasRecoveryThreshold(year, InflationIndex.of(year, Rate.ZERO)))
                .build();
    }

    /**
     * The ordinary rate from point {@code i} to where it next turns: the tax's rise between over the income, a written
     * line's cent spread over the whole stretch rather than over the $100 a point's rate is measured on; the point's
     * own where it doesn't turn again.
     */
    private Rate ordinaryRate(Year year, Province province, int age, List<Point> points, int i) {
        var point = points.get(i);
        int next = i + 1;
        while (next < points.size() && !differs(points.get(next).rate(), point.rate())) {
            next++;
        }
        if (next == points.size()) {
            return point.rate();
        }
        int from = point.income();
        int to = points.get(next).income();
        Money rise = total(year, province, age, to, T1Income.builder().build())
                .minus(total(year, province, age, from, T1Income.builder().build()));
        return rise.shareOf(Money.of(to - from));
    }

    /**
     * Whether the band from point {@code i} is narrow: to the next point where only the dividend rates moved there, and
     * where the ordinary rate turns there to its next turn, the dividend rates' moves between not counting.
     */
    private static boolean narrow(List<Point> points, int i) {
        var point = points.get(i);
        boolean turns = i == 0 || differs(points.get(i - 1).rate(), point.rate());
        int next = i + 1;
        while (turns && next < points.size() && !differs(points.get(next).rate(), point.rate())) {
            next++;
        }
        return next < points.size() && points.get(next).income() - point.income() < NARROWEST_BAND;
    }

    private static boolean differs(Rate a, Rate b) {
        return a.minus(b).value().abs().compareTo(SAME_RATE) > 0;
    }

    /**
     * Where the ordinary rate turns, its rate on the next $100 having started to move at {@code at}: the whole dollar
     * where the lines fitted through the tax before {@code at} and past {@code at} + $100 meet, then again through the
     * tax just either side of that, the nearer the turn the less a line's slope carries its returns' cents.
     */
    private int turn(Year year, Province province, int age, int at) {
        var x = meeting(fit(year, province, age, at - 1, -1), fit(year, province, age, at + RATE_SPAN, 1));
        if (x == null) {
            return at;
        }
        int near = x.setScale(0, RoundingMode.FLOOR).intValueExact();
        var again = meeting(
                fit(year, province, age, Math.max(at, near - 2), -1),
                fit(year, province, age, Math.min(at + RATE_SPAN, near + 3), 1));
        if (again != null) {
            x = again;
        }
        return x.add(WITHIN_A_DOLLAR).setScale(0, RoundingMode.FLOOR).intValueExact();
    }

    /** Where two fitted lines meet; none where they're parallel. */
    private static @Nullable BigDecimal meeting(FittedLine left, FittedLine right) {
        BigDecimal turning = left.slope().subtract(right.slope());
        if (turning.signum() == 0) {
            return null;
        }
        // mL + sL (x - xL) = mR + sR (x - xR)
        return right.meanTax()
                .subtract(left.meanTax())
                .add(left.slope().multiply(left.meanIncome()))
                .subtract(right.slope().multiply(right.meanIncome()))
                .divide(turning, MathContext.DECIMAL64);
    }

    /**
     * The least-squares line through the tax at {@link #FIT_POINTS} incomes from {@code start} on the side {@code
     * direction} gives (none below nil), the gap between them halved while they aren't on it.
     */
    private FittedLine fit(Year year, Province province, int age, int start, int direction) {
        FittedLine line = null;
        for (int gap = FIT_GAP; gap >= 1; gap /= 2) {
            line = fitted(year, province, age, start, direction * gap);
            if (line.furthest().compareTo(ON_THE_LINE) <= 0) {
                break;
            }
        }
        return requireNonNull(line);
    }

    /** A fitted point's tax, a plain number for the least-squares line. */
    @ReadsTheAmount("a search's fitted points: the tax at a sampled income")
    private static BigDecimal point(Money tax) {
        return tax.amount();
    }

    /** {@link #fit}'s at one gap, and the furthest of its returns from it. */
    private FittedLine fitted(Year year, Province province, int age, int start, int gap) {
        var xs = new ArrayList<BigDecimal>();
        var ys = new ArrayList<BigDecimal>();
        for (int i = 0; i < FIT_POINTS; i++) {
            int income = start + i * gap;
            if (income < 0) {
                break;
            }
            xs.add(BigDecimal.valueOf(income));
            ys.add(point(total(year, province, age, income, T1Income.builder().build())));
        }
        var n = BigDecimal.valueOf(xs.size());
        BigDecimal meanX = xs.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(n, MathContext.DECIMAL64);
        BigDecimal meanY = ys.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(n, MathContext.DECIMAL64);
        BigDecimal covariance = BigDecimal.ZERO;
        BigDecimal variance = BigDecimal.ZERO;
        for (int i = 0; i < xs.size(); i++) {
            BigDecimal dx = xs.get(i).subtract(meanX);
            covariance = covariance.add(dx.multiply(ys.get(i).subtract(meanY)));
            variance = variance.add(dx.multiply(dx));
        }
        BigDecimal slope =
                variance.signum() == 0 ? BigDecimal.ZERO : covariance.divide(variance, MathContext.DECIMAL64);
        BigDecimal furthest = BigDecimal.ZERO;
        for (int i = 0; i < xs.size(); i++) {
            BigDecimal off = ys.get(i)
                    .subtract(meanY)
                    .subtract(slope.multiply(xs.get(i).subtract(meanX)))
                    .abs();
            furthest = furthest.max(off);
        }
        return FittedLine.builder()
                .meanIncome(meanX)
                .slope(slope)
                .meanTax(meanY)
                .furthest(furthest)
                .build();
    }

    /** A line through the tax: its returns' mean income and tax, its slope, and the furthest of them from it. */
    @Builder(toBuilder = true)
    private record FittedLine(BigDecimal meanIncome, BigDecimal slope, BigDecimal meanTax, BigDecimal furthest) {}

    private Point point(Year year, Province province, int age, int income) {
        Money tax = total(year, province, age, income, T1Income.builder().build());
        return Point.builder()
                .income(income)
                .rate(rate(
                        year,
                        province,
                        age,
                        income,
                        tax,
                        T1Income.builder().otherIncome(Money.of(RATE_SPAN)).build()))
                .eligibleDividendRate(rate(
                        year,
                        province,
                        age,
                        income,
                        tax,
                        T1Income.builder()
                                .eligibleDividends(Money.of(RATE_SPAN))
                                .build()))
                .nonEligibleDividendRate(rate(
                        year,
                        province,
                        age,
                        income,
                        tax,
                        T1Income.builder()
                                .nonEligibleDividends(Money.of(RATE_SPAN))
                                .build()))
                .build();
    }

    /**
     * The tax on the next {@link #RATE_SPAN} dollars (of the kind added) at this other income (no other income or
     * credits), a share of them.
     */
    private Rate rate(Year year, Province province, int age, int income, Money tax, T1Income added) {
        return total(year, province, age, income, added).minus(tax).shareOf(Money.of(RATE_SPAN));
    }

    private Money total(Year year, Province province, int age, int income, T1Income added) {
        return taxEngine
                .tax(
                        year,
                        TaxpayerIncome.builder()
                                .province(province)
                                .age(age)
                                .lines(added.toBuilder()
                                        .otherIncome(added.otherIncome().plus(Money.of(income)))
                                        .build())
                                .build(),
                        InflationIndex.of(year, Rate.ZERO))
                .totalTax();
    }

    @Builder(toBuilder = true)
    private record Point(int income, Rate rate, Rate eligibleDividendRate, Rate nonEligibleDividendRate) {

        Point {
            requireNonNull(rate);
            requireNonNull(eligibleDividendRate);
            requireNonNull(nonEligibleDividendRate);
        }

        boolean differs(Point other) {
            return MarginalRateScan.differs(rate, other.rate)
                    || MarginalRateScan.differs(eligibleDividendRate, other.eligibleDividendRate)
                    || MarginalRateScan.differs(nonEligibleDividendRate, other.nonEligibleDividendRate);
        }
    }
}
