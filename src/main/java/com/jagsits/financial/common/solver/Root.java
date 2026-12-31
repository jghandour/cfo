package com.jagsits.financial.common.solver;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.solver.Convergence.Measure;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.UnaryOperator;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Where a rising or falling function reaches a target: {@link #rising} (the legacy Money secant search) and
 * {@link #reaching} (bracketed Illinois over whole units with bisection fallback and a caller-chosen {@link Side}).
 */
public final class Root {

    /** Which unit of the final bracket {@link #reaching} returns when {@code target} falls between adjacent units. */
    public enum Side {
        /** The unit with {@code f(x) <= target} closest to {@code target}. */
        AT_OR_BELOW,
        /** The unit with {@code f(x) >= target} closest to {@code target}. */
        AT_OR_ABOVE,
        /** The unit with smaller {@code |f(x) - target|}, a tie going to the smaller {@code x}. */
        NEAREST
    }

    private Root() {}

    /**
     * The x from low to high where f reaches the target; low when f is already there, high when it never gets there.
     * Run out of steps, the next step's x, {@code missed} how far the last step's f was from the target. Whether f gets
     * there at all is asked of high only after a step falls short of the target (each f can be costly: a household's
     * tax); a step past it shows it does.
     */
    public static Solved<Money> rising(UnaryOperator<Money> f, Money target, Money low, Money high, int limit) {
        Money x0 = low;
        Money f0 = f.apply(x0);
        if (f0.compareTo(target) >= 0) {
            return Solved.of(low, Convergence.settledIn(Measure.OFF_TARGET, 0, limit));
        }
        Money top = high;
        // Known once a step lands past the target, or once top is tried.
        boolean reachable = false;
        Money x1 = low.plus(target.minus(f0)).min(high);
        Money gap = target;
        for (int i = 0; i < limit; i++) {
            Money f1 = f.apply(x1);
            gap = target.minus(f1);
            if (gap.isZero()) {
                return Solved.of(x1, Convergence.settledIn(Measure.OFF_TARGET, i + 1, limit));
            }
            if (gap.isPositive()) {
                if (!reachable) {
                    Money atTop = x1.compareTo(top) == 0 ? f1 : f.apply(top);
                    if (atTop.compareTo(target) <= 0) {
                        return Solved.of(top, Convergence.settledIn(Measure.OFF_TARGET, i + 1, limit));
                    }
                    reachable = true;
                }
                low = x1;
            } else {
                reachable = true;
                high = x1;
            }
            if (x1.compareTo(x0) == 0) {
                // Narrowed to Money's last unit with f jumping over the target there: no step gets closer.
                return Solved.of(x1, Convergence.stoppedShort(Measure.OFF_TARGET, limit, gap.abs()));
            }
            BigDecimal slope = f1.minus(f0).ratioTo(x1.minus(x0));
            Money next = slope.signum() > 0
                    ? x1.plus(gap.dividedBy(slope).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    : low.plus(high).dividedBy(BigDecimal.TWO).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            if (next.compareTo(low) <= 0 || next.compareTo(high) >= 0) {
                next = low.plus(high).dividedBy(BigDecimal.TWO).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            }
            x0 = x1;
            f0 = f1;
            x1 = next;
        }
        return Solved.of(x1, Convergence.stoppedShort(Measure.OFF_TARGET, limit, gap.abs()));
    }

    /**
     * The whole unit in {@code [low, high]} where a rising or falling {@code f} reaches {@code target}: bracketed
     * Illinois bisecting whenever a step fails to halve the bracket, finishing over the final adjacent pair by
     * {@code side}. When {@code target} lies past both endpoints, returns the closer endpoint (settled if it satisfies
     * {@code AT_OR_BELOW}/{@code AT_OR_ABOVE} or equals {@code target}, else stopped short with
     * {@code |f(end) - target|}). Evaluations are cached by unit; never throws on non-monotonicity or jumps.
     */
    public static Solved<Long> reaching(
            LongFunction<WorkingMoney> f, WorkingMoney target, long low, long high, Side side, int limit) {
        requireNonNull(f);
        requireNonNull(target);
        requireNonNull(side);
        if (high < low) {
            throw new IllegalArgumentException("high (" + high + ") is less than low (" + low + ")");
        }
        if (limit <= 0) {
            return Solved.of(low, Convergence.stoppedShort(Measure.OFF_TARGET, limit, Money.DOLLAR));
        }
        return new Reaching(f, target, side, limit).solve(low, high);
    }

    /** Over whole cents. */
    public static Solved<Money> reaching(
            Function<Money, WorkingMoney> f, WorkingMoney target, Money low, Money high, Side side, int limit) {
        return Cents.toMoney(
                reaching(x -> f.apply(Cents.toMoney(x)), target, Cents.of(low), Cents.of(high), side, limit));
    }

    private enum Kept {
        NONE,
        A,
        B
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class Reaching {

        private final LongFunction<WorkingMoney> f;
        private final WorkingMoney target;
        private final Side side;
        private final int limit;
        private final Map<Long, WorkingMoney> evaluationsCache = new HashMap<>();
        private int evaluations;

        private Solved<Long> solve(long low, long high) {
            WorkingMoney gLow = evalResidual(low);
            if (gLow == null) {
                return Solved.of(low, Convergence.stoppedShort(Measure.OFF_TARGET, limit, Money.DOLLAR));
            }
            if (gLow.signum() == 0) {
                return settled(low);
            }
            if (low == high) {
                return endpointResult(low, gLow);
            }
            WorkingMoney gHigh = evalResidual(high);
            if (gHigh == null) {
                return Solved.of(low, Convergence.stoppedShort(Measure.OFF_TARGET, limit, roundedAbs(gLow)));
            }
            if (gHigh.signum() == 0) {
                return settled(high);
            }
            if (gLow.signum() == gHigh.signum()) {
                boolean lowCloser = gLow.abs().compareTo(gHigh.abs()) <= 0;
                return lowCloser ? endpointResult(low, gLow) : endpointResult(high, gHigh);
            }
            return illinois(low, gLow, high, gHigh);
        }

        private Solved<Long> illinois(long a, WorkingMoney ga, long b, WorkingMoney gb) {
            WorkingMoney wa = ga;
            WorkingMoney wb = gb;
            Kept lastKept = Kept.NONE;
            boolean forceBisect = false;

            while (Long.compareUnsigned(b - a, 1L) > 0) {
                long oldWidth = b - a;
                long mid = a + (oldWidth >>> 1);
                long x;
                boolean usedSecant;
                if (forceBisect) {
                    x = mid;
                    usedSecant = false;
                } else {
                    long candidate = secant(a, b, wa, wb);
                    if (candidate > a && candidate < b) {
                        x = candidate;
                        usedSecant = true;
                    } else {
                        x = mid;
                        usedSecant = false;
                    }
                }
                WorkingMoney gx = evalResidual(x);
                if (gx == null) {
                    long chosen = pickFromBracket(a, ga, b, gb);
                    WorkingMoney gChosen = chosen == a ? ga : gb;
                    return Solved.of(chosen, Convergence.stoppedShort(Measure.OFF_TARGET, limit, roundedAbs(gChosen)));
                }
                if (gx.signum() == 0) {
                    return settled(x);
                }
                if (gx.signum() == ga.signum()) {
                    a = x;
                    ga = gx;
                    wa = gx;
                    if (usedSecant && lastKept == Kept.B) {
                        wb = halveNonZero(wb);
                    }
                    lastKept = Kept.B;
                } else {
                    b = x;
                    gb = gx;
                    wb = gx;
                    if (usedSecant && lastKept == Kept.A) {
                        wa = halveNonZero(wa);
                    }
                    lastKept = Kept.A;
                }
                if (!usedSecant) {
                    wa = ga;
                    wb = gb;
                    lastKept = Kept.NONE;
                    forceBisect = false;
                } else {
                    long newWidth = b - a;
                    // Bisection guarantees at most ceil(oldWidth / 2); bisect next if the secant did worse.
                    long halfCeil = (oldWidth >>> 1) + (oldWidth & 1L);
                    forceBisect = Long.compareUnsigned(newWidth, halfCeil) > 0;
                }
            }
            return finishAdjacent(a, ga, b, gb);
        }

        private Solved<Long> finishAdjacent(long a, WorkingMoney ga, long b, WorkingMoney gb) {
            long chosen = pickFromBracket(a, ga, b, gb);
            if (side == Side.AT_OR_BELOW || side == Side.AT_OR_ABOVE) {
                return settled(chosen);
            }
            Money missed = roundedAbs(chosen == a ? ga : gb);
            if (missed.isZero()) {
                return settled(chosen);
            }
            return Solved.of(
                    chosen,
                    Convergence.builder()
                            .measure(Measure.OFF_TARGET)
                            .steps(evaluations)
                            .limit(limit)
                            .missed(missed)
                            .build());
        }

        private long pickFromBracket(long a, WorkingMoney ga, long b, WorkingMoney gb) {
            return switch (side) {
                case AT_OR_BELOW -> ga.signum() <= 0 ? a : b;
                case AT_OR_ABOVE -> ga.signum() >= 0 ? a : b;
                case NEAREST -> ga.abs().compareTo(gb.abs()) <= 0 ? a : b;
            };
        }

        private Solved<Long> endpointResult(long end, WorkingMoney gEnd) {
            if ((side == Side.AT_OR_BELOW && gEnd.signum() <= 0) || (side == Side.AT_OR_ABOVE && gEnd.signum() >= 0)) {
                return settled(end);
            }
            Money missed = roundedAbs(gEnd);
            if (missed.isZero()) {
                return settled(end);
            }
            return Solved.of(
                    end,
                    Convergence.builder()
                            .measure(Measure.OFF_TARGET)
                            .steps(evaluations)
                            .limit(limit)
                            .missed(missed)
                            .build());
        }

        private static long secant(long a, long b, WorkingMoney wa, WorkingMoney wb) {
            WorkingMoney denom = wb.minus(wa);
            if (denom.signum() == 0) {
                return a;
            }
            BigDecimal width = BigDecimal.valueOf(b).subtract(BigDecimal.valueOf(a));
            BigDecimal offset =
                    wa.negate().ratioTo(denom).multiply(width, Money.MC).setScale(0, RoundingMode.HALF_UP);
            BigDecimal candidate = BigDecimal.valueOf(a).add(offset);
            if (candidate.compareTo(BigDecimal.valueOf(a)) <= 0 || candidate.compareTo(BigDecimal.valueOf(b)) >= 0) {
                return a;
            }
            return candidate.longValueExact();
        }

        private static WorkingMoney halveNonZero(WorkingMoney value) {
            WorkingMoney half = value.dividedBy(2);
            return half.signum() == 0 ? value : half;
        }

        private @Nullable WorkingMoney evalResidual(long x) {
            WorkingMoney cached = evaluationsCache.get(x);
            if (cached != null) {
                return cached.minus(target);
            }
            if (evaluations >= limit) {
                return null;
            }
            evaluations++;
            WorkingMoney value = f.apply(x);
            evaluationsCache.put(x, value);
            return value.minus(target);
        }

        private Solved<Long> settled(long value) {
            return Solved.of(value, Convergence.settledIn(Measure.OFF_TARGET, evaluations, limit));
        }

        private static Money roundedAbs(WorkingMoney gap) {
            return gap.abs().toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
    }
}
