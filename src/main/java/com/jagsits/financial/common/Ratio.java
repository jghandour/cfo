package com.jagsits.financial.common;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import org.jspecify.annotations.Nullable;

/**
 * A share figured from amounts, exact: a quotient of money or working figures (a part over its whole, a share of a share)
 * kept as a numerator and denominator of whole numbers, so the amount a line writes from it is rounded once, there
 * ({@link Money#times(Ratio)}), and an amount exactly half a cent from the line's cent is written up, as the law's
 * unrounded figure would be. Unlike a {@link WorkingMoney}, it is no amount and is never cut at ten decimals; unlike a
 * {@link Rate}, no decimal the law or a table gives; unlike a {@link Fraction}, not the Act's own fraction of small
 * whole numbers but whatever quotient the amounts make, which no decimal holds.
 */
public final class Ratio implements Comparable<Ratio> {

    private static final long TEN_16 = 10_000_000_000_000_000L;

    public static final Ratio ZERO = new Ratio(0L, 1L);
    public static final Ratio ONE = new Ratio(1L, 1L);

    /** Reduced numerator in {@code [-Long.MAX_VALUE, Long.MAX_VALUE]} when {@link #bigNum} is null. */
    private final long num;

    /** Reduced denominator {@code > 0} when {@link #bigNum} is null. */
    private final long den;

    /** Disjoint from the {@code long} fields: non-null only when reduced numerator or denominator exceeds signed long. */
    private final @Nullable BigInteger bigNum;

    private final @Nullable BigInteger bigDen;

    boolean fitsLong() {
        return bigNum == null;
    }

    long num() {
        return num;
    }

    long den() {
        return den;
    }

    private Ratio(long num, long den) {
        this.num = num;
        this.den = den;
        this.bigNum = null;
        this.bigDen = null;
    }

    private Ratio(BigInteger bigNum, BigInteger bigDen) {
        this.num = 0L;
        this.den = 0L;
        this.bigNum = bigNum;
        this.bigDen = bigDen;
    }

    private static Ratio ofReduced(long num, long den) {
        assert den > 0 && num != Long.MIN_VALUE;
        if (num == 0) {
            return ZERO;
        }
        if (num == 1 && den == 1) {
            return ONE;
        }
        return new Ratio(num, den);
    }

    private static Ratio ofBig(BigInteger numerator, BigInteger denominator) {
        if (denominator.signum() <= 0) {
            throw new IllegalArgumentException("a ratio's denominator is above nil: " + denominator);
        }
        if (numerator.signum() == 0) {
            return ZERO;
        }
        BigInteger n;
        BigInteger d;
        if (denominator.equals(BigInteger.ONE)) {
            n = numerator;
            d = BigInteger.ONE;
        } else {
            BigInteger gcd = numerator.gcd(denominator);
            n = gcd.equals(BigInteger.ONE) ? numerator : numerator.divide(gcd);
            d = gcd.equals(BigInteger.ONE) ? denominator : denominator.divide(gcd);
        }
        if (n.bitLength() < 64 && d.bitLength() < 64) {
            long nl = n.longValue();
            long dl = d.longValue();
            if (nl != Long.MIN_VALUE && dl > 0) {
                return ofReduced(nl, dl);
            }
        }
        return new Ratio(n, d);
    }

    /** {@code numerator} over {@code denominator}, which is above nil. */
    public static Ratio of(long numerator, long denominator) {
        if (denominator <= 0) {
            throw new IllegalArgumentException("a ratio's denominator is above nil: " + denominator);
        }
        if (numerator == 0) {
            return ZERO;
        }
        if (numerator == Long.MIN_VALUE) {
            return ofBig(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator));
        }
        if (denominator == 1L) {
            return ofReduced(numerator, 1L);
        }
        long absNum = numerator < 0 ? -numerator : numerator;
        if (absNum == 1L) {
            return ofReduced(numerator, denominator);
        }
        long g = LongMath.gcd(absNum, denominator);
        return ofReduced(numerator / g, denominator / g);
    }

    /** {@code part} over {@code whole}, which is above nil. */
    public static Ratio of(AbstractMoney<?> part, AbstractMoney<?> whole) {
        if (!whole.isPositive()) {
            throw new IllegalArgumentException("a ratio's whole is above nil: " + whole);
        }
        if (part instanceof Money p && whole instanceof Money w) {
            return of(p.cents(), w.cents());
        }
        if (part instanceof WorkingMoney p
                && whole instanceof WorkingMoney w
                && p.overflow == null
                && w.overflow == null) {
            return of(p.unscaled, w.unscaled);
        }
        return exact(part.amount()).dividedBy(exact(whole.amount()));
    }

    /** {@code value}, exact. */
    public static Ratio of(BigDecimal value) {
        return exact(value);
    }

    /** {@code part} over {@code whole} of a count (shares, units), {@code whole} above nil. */
    public static Ratio of(BigDecimal part, BigDecimal whole) {
        if (whole.signum() <= 0) {
            throw new IllegalArgumentException("a ratio's whole is above nil: " + whole);
        }
        return exact(part).dividedBy(exact(whole));
    }

    /** An amount in dollars, exact: worked with others before a line writes it ({@link Money#ofDollars}). */
    public static Ratio inDollars(AbstractMoney<?> amount) {
        if (amount instanceof Money m) {
            return of(m.cents(), 100L);
        }
        if (amount instanceof WorkingMoney w && w.overflow == null) {
            return of(w.unscaled, 10_000_000_000L);
        }
        return exact(amount.amount());
    }

    /** A count (shares, units) times this, to {@code context}'s digits. */
    public BigDecimal timesCount(BigDecimal count, MathContext context) {
        return count.multiply(new BigDecimal(numerator())).divide(new BigDecimal(denominator()), context);
    }

    /** This to {@code context}'s digits: where a decimal works with it (a weight, a factor in a chain of them). */
    public BigDecimal decimal(MathContext context) {
        if (bigNum == null) {
            if (num == 0) {
                return BigDecimal.ZERO;
            }
            if (den == 1) {
                return num == 1 ? BigDecimal.ONE : BigDecimal.valueOf(num).round(context);
            }
            return BigDecimal.valueOf(num).divide(BigDecimal.valueOf(den), context);
        }
        return new BigDecimal(bigNum).divide(new BigDecimal(denominator()), context);
    }

    /** A rate given as a decimal (a share a request gives), exactly. */
    public static Ratio of(Rate rate) {
        if (rate.overflow == null) {
            return of(rate.unscaled, TEN_16);
        }
        return exact(rate.value());
    }

    /** A factor given as a decimal, exactly. */
    public static Ratio of(Factor factor) {
        if (factor.overflow == null) {
            return of(factor.unscaled, TEN_16);
        }
        return exact(factor.value());
    }

    private static Ratio exact(BigDecimal amount) {
        int scale = amount.scale();
        if (scale == 0) {
            if (amount.precision() <= 18) {
                return ofReduced(amount.longValueExact(), 1L);
            }
            return ofBig(amount.unscaledValue(), BigInteger.ONE);
        }
        if (scale < 0) {
            if (amount.precision() - scale <= 18) {
                return ofReduced(amount.longValueExact(), 1L);
            }
            return ofBig(amount.toBigIntegerExact(), BigInteger.ONE);
        }
        if (scale <= 18 && amount.precision() <= 18) {
            var u = amount.unscaledValue();
            if (u.bitLength() < 64) {
                long raw = u.longValue();
                if (raw != Long.MIN_VALUE) {
                    return of(raw, LongMath.POW10[scale]);
                }
            }
        }
        return ofBig(amount.unscaledValue(), BigInteger.TEN.pow(scale));
    }

    private boolean isZero() {
        return bigNum == null && num == 0;
    }

    private boolean isOne() {
        return bigNum == null && num == 1 && den == 1;
    }

    public Ratio plus(Ratio other) {
        if (other.isZero()) {
            return this;
        }
        if (isZero()) {
            return other;
        }
        if (bigNum == null && other.bigNum == null) {
            if (den == other.den) {
                long sum = num + other.num;
                if (((num ^ sum) & (other.num ^ sum)) >= 0 && sum != Long.MIN_VALUE) {
                    return of(sum, den);
                }
            } else {
                long g = LongMath.gcd(den, other.den);
                long d1 = den / g;
                long d2 = other.den / g;
                long p1 = safeMultiply(num, d2);
                long p2 = safeMultiply(other.num, d1);
                long newDen = safeMultiply(d1, other.den);
                if (p1 != LongMath.OVERFLOW && p2 != LongMath.OVERFLOW && newDen != LongMath.OVERFLOW) {
                    long sum = p1 + p2;
                    if (((p1 ^ sum) & (p2 ^ sum)) >= 0 && sum != LongMath.OVERFLOW) {
                        return of(sum, newDen);
                    }
                }
            }
        }
        BigInteger n1 = numerator();
        BigInteger d1 = denominator();
        BigInteger n2 = other.numerator();
        BigInteger d2 = other.denominator();
        if (d1.equals(d2)) {
            return ofBig(n1.add(n2), d1);
        }
        return ofBig(n1.multiply(d2).add(n2.multiply(d1)), d1.multiply(d2));
    }

    public Ratio minus(Ratio other) {
        return other.isZero() ? this : plus(other.negate());
    }

    public Ratio negate() {
        if (isZero()) {
            return ZERO;
        }
        return bigNum == null ? ofReduced(-num, den) : new Ratio(bigNum.negate(), denominator());
    }

    public Ratio times(Ratio other) {
        if (isZero() || other.isZero()) {
            return ZERO;
        }
        if (isOne()) {
            return other;
        }
        if (other.isOne()) {
            return this;
        }
        if (bigNum == null && other.bigNum == null) {
            long g1 = other.den == 1L ? 1L : LongMath.gcd(num < 0 ? -num : num, other.den);
            long g2 = den == 1L ? 1L : LongMath.gcd(other.num < 0 ? -other.num : other.num, den);
            long newNum = safeMultiply(num / g1, other.num / g2);
            long newDen = safeMultiply(den / g2, other.den / g1);
            if (newNum != LongMath.OVERFLOW && newDen != LongMath.OVERFLOW) {
                return ofReduced(newNum, newDen);
            }
        }
        return ofBig(numerator().multiply(other.numerator()), denominator().multiply(other.denominator()));
    }

    /** This times a whole number, exact. */
    public Ratio times(long value) {
        if (value == 0 || isZero()) {
            return ZERO;
        }
        if (value == 1) {
            return this;
        }
        if (bigNum == null && value != Long.MIN_VALUE) {
            long g = den == 1L ? 1L : LongMath.gcd(value < 0 ? -value : value, den);
            long newNum = safeMultiply(num, value / g);
            if (newNum != LongMath.OVERFLOW) {
                return ofReduced(newNum, den / g);
            }
        }
        return ofBig(numerator().multiply(BigInteger.valueOf(value)), denominator());
    }

    /** Over {@code other}, which is above nil. */
    public Ratio dividedBy(Ratio other) {
        if (other.signum() <= 0) {
            throw new IllegalArgumentException("a ratio is divided only by one above nil: " + other);
        }
        if (isZero()) {
            return ZERO;
        }
        if (other.isOne()) {
            return this;
        }
        if (bigNum == null && other.bigNum == null) {
            long g1 = other.num == 1L ? 1L : LongMath.gcd(num < 0 ? -num : num, other.num);
            long g2 = (den == 1L || other.den == 1L) ? 1L : LongMath.gcd(den, other.den);
            long newNum = safeMultiply(num / g1, other.den / g2);
            long newDen = safeMultiply(den / g2, other.num / g1);
            if (newNum != LongMath.OVERFLOW && newDen != LongMath.OVERFLOW) {
                return ofReduced(newNum, newDen);
            }
        }
        return ofBig(numerator().multiply(other.denominator()), denominator().multiply(other.numerator()));
    }

    /** Over {@code divisor}, which is above nil. */
    public Ratio dividedBy(long divisor) {
        if (divisor <= 0) {
            throw new IllegalArgumentException("a ratio is divided only by one above nil: " + divisor);
        }
        if (isZero()) {
            return ZERO;
        }
        if (bigNum == null) {
            long g = LongMath.gcd(num < 0 ? -num : num, divisor);
            long newDen = safeMultiply(den, divisor / g);
            if (newDen != LongMath.OVERFLOW) {
                return ofReduced(num / g, newDen);
            }
        }
        return ofBig(numerator(), denominator().multiply(BigInteger.valueOf(divisor)));
    }

    public Ratio min(Ratio other) {
        return compareTo(other) <= 0 ? this : other;
    }

    public Ratio max(Ratio other) {
        return compareTo(other) >= 0 ? this : other;
    }

    public Ratio atLeastZero() {
        return signum() < 0 ? ZERO : this;
    }

    /** Greatest whole number not exceeding this. */
    public long floor() {
        return rounded(RoundingMode.FLOOR);
    }

    public BigInteger numerator() {
        return bigNum != null ? bigNum : BigInteger.valueOf(num);
    }

    public BigInteger denominator() {
        return bigDen != null ? bigDen : BigInteger.valueOf(den);
    }

    public int signum() {
        return bigNum != null ? bigNum.signum() : Long.signum(num);
    }

    public boolean isPositive() {
        return signum() > 0;
    }

    /** A whole number as a ratio. */
    static Ratio whole(long value) {
        return of(value, 1L);
    }

    /** This times a whole number, exact. */
    Ratio timesWhole(long value) {
        return times(value);
    }

    /** {@code cents} times this, rounded once to whole cents in {@code mode}. */
    long timesCents(long cents, RoundingMode mode) {
        if (cents == 0 || isZero()) {
            return 0L;
        }
        if (bigNum == null && cents != Long.MIN_VALUE) {
            long g = den == 1L ? 1L : LongMath.gcd(cents < 0 ? -cents : cents, den);
            long reducedDen = den / g;
            long prod = safeMultiply(num, cents / g);
            if (prod != LongMath.OVERFLOW) {
                return reducedDen == 1 ? prod : LongMath.dividePositive(prod, reducedDen, mode);
            }
        }
        return new BigDecimal(numerator().multiply(BigInteger.valueOf(cents)))
                .divide(new BigDecimal(denominator()), 0, mode)
                .longValueExact();
    }

    /** {@code cents} times this, exactly, in cents. */
    Ratio ofCents(long cents) {
        return times(cents);
    }

    /** This rounded to a whole number in {@code mode}. */
    long rounded(RoundingMode mode) {
        if (bigNum == null) {
            return den == 1 ? num : LongMath.dividePositive(num, den, mode);
        }
        return new BigDecimal(numerator())
                .divide(new BigDecimal(denominator()), 0, mode)
                .longValueExact();
    }

    Ratio abs() {
        return signum() < 0 ? negate() : this;
    }

    /** {@code amount} times this, rounded once to {@code scale} places in {@code mode}. */
    BigDecimal times(BigDecimal amount, int scale, RoundingMode mode) {
        return amount.multiply(new BigDecimal(numerator())).divide(new BigDecimal(denominator()), scale, mode);
    }

    private static long safeMultiply(long a, long b) {
        if (a == 0 || b == 0) {
            return 0L;
        }
        if (a == Long.MIN_VALUE || b == Long.MIN_VALUE) {
            return LongMath.OVERFLOW;
        }
        long ua = a < 0 ? -a : a;
        long ub = b < 0 ? -b : b;
        if (ua > Long.MAX_VALUE / ub) {
            return LongMath.OVERFLOW;
        }
        return a * b;
    }

    @Override
    public int compareTo(Ratio other) {
        if (bigNum == null && other.bigNum == null) {
            if (den == other.den) {
                return Long.compare(num, other.num);
            }
            long lhs = safeMultiply(num, other.den);
            long rhs = safeMultiply(other.num, den);
            if (lhs != LongMath.OVERFLOW && rhs != LongMath.OVERFLOW) {
                return Long.compare(lhs, rhs);
            }
        }
        return numerator()
                .multiply(other.denominator())
                .compareTo(other.numerator().multiply(denominator()));
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (!(o instanceof Ratio r)) {
            return false;
        }
        if (bigNum == null) {
            return r.bigNum == null && num == r.num && den == r.den;
        }
        return r.bigNum != null && bigNum.equals(r.bigNum) && denominator().equals(r.denominator());
    }

    @Override
    public int hashCode() {
        if (bigNum == null) {
            return 31 * Long.hashCode(num) + Long.hashCode(den);
        }
        return 31 * bigNum.hashCode() + denominator().hashCode();
    }

    @Override
    public String toString() {
        return bigNum == null ? num + "/" + den : bigNum + "/" + bigDen;
    }
}
