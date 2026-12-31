package com.jagsits.financial.common;

import java.math.RoundingMode;

/**
 * Exact 64- and 128-bit integer arithmetic for {@link Money}, {@link WorkingMoney} and {@link Ratio}. Methods that may
 * overflow return {@link #OVERFLOW} ({@code Long.MIN_VALUE}) so callers fall back to {@code BigDecimal}/{@code BigInteger}
 * without boxing.
 */
final class LongMath {

    static final long OVERFLOW = Long.MIN_VALUE;

    /** 5^16, the odd part of 10^16 (10^16 = 2^16 * 5^16). */
    private static final long FIVE_16 = 152_587_890_625L;

    /** 10^16 / 2. */
    private static final long HALF_10_16 = 5_000_000_000_000_000L;

    /** 5^8, the odd part of 10^8 (10^8 = 2^8 * 5^8). */
    private static final long FIVE_8 = 390_625L;

    /** 10^8 / 2. */
    private static final long HALF_10_8 = 50_000_000L;

    static final long[] POW10 = {
        1L,
        10L,
        100L,
        1_000L,
        10_000L,
        100_000L,
        1_000_000L,
        10_000_000L,
        100_000_000L,
        1_000_000_000L,
        10_000_000_000L,
        100_000_000_000L,
        1_000_000_000_000L,
        10_000_000_000_000L,
        100_000_000_000_000L,
        1_000_000_000_000_000L,
        10_000_000_000_000_000L,
        100_000_000_000_000_000L,
        1_000_000_000_000_000_000L
    };

    private LongMath() {}

    /**
     * Exact {@code (a * b) / 10^16} rounded {@link RoundingMode#HALF_EVEN}, or {@link #OVERFLOW} if the rounded result
     * exceeds {@code [-Long.MAX_VALUE, Long.MAX_VALUE]}.
     */
    static long multiplyScale16HalfEven(long a, long b) {
        if (a == 0 || b == 0) {
            return 0L;
        }
        if (a == Long.MIN_VALUE || b == Long.MIN_VALUE) {
            return OVERFLOW;
        }
        boolean negative = (a < 0) ^ (b < 0);
        long ua = a < 0 ? -a : a;
        long ub = b < 0 ? -b : b;
        long lo = ua * ub;
        long hi = Math.multiplyHigh(ua, ub);
        // Divide (hi, lo) by 2^16, then by 5^16 in three signed steps (5^16 * 2^25 < Long.MAX_VALUE).
        long hi1 = hi >>> 16;
        if (hi1 >= FIVE_16) {
            return OVERFLOW;
        }
        long lo1 = (lo >>> 16) | (hi << 48);
        long remLow16 = lo & 0xFFFFL;
        long a0 = (hi1 << 25) | (lo1 >>> 39);
        long q0 = a0 / FIVE_16;
        if (q0 >= (1L << 24)) {
            return OVERFLOW;
        }
        long r0 = a0 % FIVE_16;
        long a1 = (r0 << 25) | ((lo1 >>> 14) & 0x1FF_FFFFL);
        long q1 = a1 / FIVE_16;
        long r1 = a1 % FIVE_16;
        long a2 = (r1 << 14) | (lo1 & 0x3FFFL);
        long q2 = a2 / FIVE_16;
        long r2 = a2 % FIVE_16;
        long q = (q0 << 39) | (q1 << 14) | q2;
        long rem = (r2 << 16) | remLow16;
        if (rem > HALF_10_16 || (rem == HALF_10_16 && (q & 1L) != 0)) {
            if (q == Long.MAX_VALUE) {
                return OVERFLOW;
            }
            q++;
        }
        return negative ? -q : q;
    }

    /**
     * Exact {@code (a * b) / 10^8} rounded {@link RoundingMode#HALF_EVEN}, or {@link #OVERFLOW} if the rounded result
     * exceeds {@code [-Long.MAX_VALUE, Long.MAX_VALUE]}.
     */
    static long multiplyScale8HalfEven(long a, long b) {
        if (a == 0 || b == 0) {
            return 0L;
        }
        if (a == Long.MIN_VALUE || b == Long.MIN_VALUE) {
            return OVERFLOW;
        }
        boolean negative = (a < 0) ^ (b < 0);
        long ua = a < 0 ? -a : a;
        long ub = b < 0 ? -b : b;
        long lo = ua * ub;
        long hi = Math.multiplyHigh(ua, ub);
        // Divide (hi, lo) by 2^8, then by 5^8 in two signed steps (5^8 * 2^32 < Long.MAX_VALUE).
        long hi1 = hi >>> 8;
        if (hi1 >= FIVE_8) {
            return OVERFLOW;
        }
        long lo1 = (lo >>> 8) | (hi << 56);
        long remLow8 = lo & 0xFFL;
        long a0 = (hi1 << 32) | (lo1 >>> 32);
        long q0 = a0 / FIVE_8;
        if (q0 >= (1L << 31)) {
            return OVERFLOW;
        }
        long r0 = a0 % FIVE_8;
        long a1 = (r0 << 32) | (lo1 & 0xFFFF_FFFFL);
        long q1 = a1 / FIVE_8;
        long r1 = a1 % FIVE_8;
        long q = (q0 << 32) | q1;
        long rem = (r1 << 8) | remLow8;
        if (rem > HALF_10_8 || (rem == HALF_10_8 && (q & 1L) != 0)) {
            if (q == Long.MAX_VALUE) {
                return OVERFLOW;
            }
            q++;
        }
        return negative ? -q : q;
    }

    /**
     * Exact {@code (a * b) / divisor} rounded {@link RoundingMode#HALF_EVEN} for {@code divisor > 0}, or
     * {@link #OVERFLOW} if the rounded result exceeds {@code [-Long.MAX_VALUE, Long.MAX_VALUE]}.
     */
    static long multiplyDivideHalfEven(long a, long b, long divisor) {
        if (divisor <= 0) {
            return OVERFLOW;
        }
        if (a == 0 || b == 0) {
            return 0L;
        }
        if (a == Long.MIN_VALUE || b == Long.MIN_VALUE) {
            return OVERFLOW;
        }
        boolean negative = (a < 0) ^ (b < 0);
        long ua = a < 0 ? -a : a;
        long ub = b < 0 ? -b : b;
        long lo = ua * ub;
        long hi = Math.multiplyHigh(ua, ub);
        long q;
        long rem;
        if (hi == 0) {
            q = Long.divideUnsigned(lo, divisor);
            rem = Long.remainderUnsigned(lo, divisor);
        } else {
            if (Long.compareUnsigned(hi, divisor) >= 0) {
                return OVERFLOW;
            }
            // Exact 128-by-64 unsigned division (Knuth Algorithm D, base 2^32).
            int shift = Long.numberOfLeadingZeros(divisor);
            long d = divisor << shift;
            long dh = d >>> 32;
            long dl = d & 0xFFFF_FFFFL;
            long u2 = shift == 0 ? hi : (hi << shift) | (lo >>> (64 - shift));
            long u10 = lo << shift;
            long u1 = u10 >>> 32;
            long u0 = u10 & 0xFFFF_FFFFL;

            long q1 = Long.divideUnsigned(u2, dh);
            long rhat = u2 - q1 * dh;
            while (q1 >= (1L << 32) || Long.compareUnsigned(q1 * dl, (rhat << 32) | u1) > 0) {
                q1--;
                rhat += dh;
                if (rhat >= (1L << 32)) {
                    break;
                }
            }
            long un21 = ((u2 << 32) | u1) - q1 * d;

            long q0 = Long.divideUnsigned(un21, dh);
            rhat = un21 - q0 * dh;
            while (q0 >= (1L << 32) || Long.compareUnsigned(q0 * dl, (rhat << 32) | u0) > 0) {
                q0--;
                rhat += dh;
                if (rhat >= (1L << 32)) {
                    break;
                }
            }
            q = (q1 << 32) | q0;
            rem = (((un21 << 32) | u0) - q0 * d) >>> shift;
        }
        if (q < 0) {
            return OVERFLOW;
        }
        int cmp = compareHalf(rem, divisor);
        if (cmp > 0 || (cmp == 0 && (q & 1L) != 0)) {
            if (q == Long.MAX_VALUE) {
                return OVERFLOW;
            }
            q++;
        }
        return negative ? -q : q;
    }

    /**
     * {@code dividend / divisor} rounded in {@code mode}, for {@code divisor > 0} and {@code dividend != Long.MIN_VALUE}.
     */
    static long dividePositive(long dividend, long divisor, RoundingMode mode) {
        long q = dividend / divisor;
        long r = dividend % divisor;
        if (r == 0) {
            return q;
        }
        if (mode == RoundingMode.UNNECESSARY) {
            throw new ArithmeticException("Rounding necessary");
        }
        boolean positive = dividend > 0;
        boolean increment = switch (mode) {
            case UP -> true;
            case DOWN -> false;
            case CEILING -> positive;
            case FLOOR -> !positive;
            case HALF_UP -> compareHalf(r, divisor) >= 0;
            case HALF_DOWN -> compareHalf(r, divisor) > 0;
            case HALF_EVEN -> {
                int cmp = compareHalf(r, divisor);
                yield cmp > 0 || (cmp == 0 && (q & 1L) != 0);
            }
            case UNNECESSARY -> throw new AssertionError();
        };
        if (!increment) {
            return q;
        }
        return positive ? q + 1 : q - 1;
    }

    /** Sign of {@code 2 * |r| - divisor} for {@code divisor > 0} and {@code |r| < divisor}, without overflow. */
    private static int compareHalf(long r, long divisor) {
        long absR = r < 0 ? -r : r;
        long half = divisor >>> 1;
        if (absR > half) {
            return 1;
        }
        if (absR < half) {
            return -1;
        }
        return (divisor & 1L) == 0 ? 0 : -1;
    }

    /** Greatest common divisor of non-negative {@code a} and {@code b}. */
    static long gcd(long a, long b) {
        while (b != 0) {
            long t = a % b;
            a = b;
            b = t;
        }
        return a;
    }
}
