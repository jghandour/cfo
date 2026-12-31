package com.jagsits.financial.common;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.jagsits.financial.common.form.FormMoneyDeserializer;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collector;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * An amount in whole cents, what a line writes and the books hold: closed under adding, subtracting and comparing, on a
 * long of cents. Multiplying, dividing and pro-rating give a {@link WorkingMoney}, unrounded, made money again only
 * where a line is written ({@link WorkingMoney#toMoney}).
 */
@JsonDeserialize(using = FormMoneyDeserializer.class)
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Money extends AbstractMoney<Money> implements Deflatable<Money> {

    private static final int CENTS_SCALE = 2;

    /** For ratios and search variables. */
    public static final MathContext MC = MathContext.DECIMAL64;

    public static final Money ZERO = new Money(0);

    public static final Money CENT = new Money(1);

    public static final Money DOLLAR = new Money(100);

    private final long cents;

    /** The amount, which is in whole cents: a finer one is a working figure, made money where its line is written. */
    @JsonCreator
    public static Money of(BigDecimal amount) {
        try {
            return ofCents(amount.setScale(CENTS_SCALE, RoundingMode.UNNECESSARY)
                    .unscaledValue()
                    .longValueExact());
        } catch (ArithmeticException e) {
            throw new ArithmeticException(
                    amount.toPlainString() + " isn't in whole cents: a working figure is made money at its line");
        }
    }

    static Money ofCents(long cents) {
        return cents == 0 ? ZERO : new Money(cents);
    }

    /** A null passes, for @NotNull to report; a field's plain @NotNull checks the Money, the others its amount. */
    public static final class PositiveOrZeroValidator implements ConstraintValidator<PositiveOrZero, Money> {
        @Override
        public boolean isValid(@Nullable Money value, ConstraintValidatorContext context) {
            return value == null || value.signum() >= 0;
        }
    }

    public static final class PositiveValidator implements ConstraintValidator<Positive, Money> {
        @Override
        public boolean isValid(@Nullable Money value, ConstraintValidatorContext context) {
            return value == null || value.signum() > 0;
        }
    }

    public static Money of(long amount) {
        return ofCents(Math.multiplyExact(amount, 100L));
    }

    public static Money of(String amount) {
        return of(new BigDecimal(amount));
    }

    @Override
    protected Money create(BigDecimal amount) {
        return of(amount);
    }

    /** The same amount as a working figure, for a formula to carry unrounded. */
    public WorkingMoney toWorking() {
        return WorkingMoney.ofCents(cents);
    }

    @Override
    public BigDecimal amount() {
        return BigDecimal.valueOf(cents, CENTS_SCALE);
    }

    /** Trailing zeros stripped, so one value writes one way. */
    @JsonValue
    BigDecimal written() {
        return amount().stripTrailingZeros();
    }

    /** As a message writes it: in whole dollars with thousands separators, half up ("$12,346"'s figure). */
    public String inWholeDollars() {
        return String.format("%,.0f", amount());
    }

    /** As a message writes it: the amount with no trailing zeros ("12000", "12000.5"). */
    public String asWritten() {
        return amount().stripTrailingZeros().toPlainString();
    }

    /** The amount's whole cents: a count (a search over cents), never amount arithmetic. */
    public long cents() {
        return cents;
    }

    /** Whether this amount is an exact whole number of dollars (zero remainder cents). */
    public boolean isWholeDollars() {
        return cents % 100L == 0L;
    }

    /** How many whole {@code step}s (above nil) this is, rounded in {@code mode}: a count of steps or dollars. */
    public long wholeSteps(Money step, RoundingMode mode) {
        if (!step.isPositive()) {
            throw new IllegalArgumentException("a step is above nil: " + step);
        }
        if (cents != Long.MIN_VALUE) {
            return LongMath.dividePositive(cents, step.cents, mode);
        }
        return BigDecimal.valueOf(cents)
                .divide(BigDecimal.valueOf(step.cents), 0, mode)
                .longValueExact();
    }

    @Override
    public int signum() {
        return Long.signum(cents);
    }

    @Override
    public Money plus(Money other) {
        // Adding nothing makes no new amount: most of a return's lines add or take off a zero.
        if (other.cents == 0) {
            return this;
        }
        if (cents == 0) {
            return other;
        }
        return ofCents(Math.addExact(cents, other.cents));
    }

    @Override
    public Money minus(Money other) {
        if (other.cents == 0) {
            return this;
        }
        return ofCents(Math.subtractExact(cents, other.cents));
    }

    @Override
    public Money abs() {
        return cents < 0 ? negate() : this;
    }

    @Override
    public Money negate() {
        return ofCents(Math.negateExact(cents));
    }

    public WorkingMoney times(Rate rate) {
        if (rate.overflow == null) {
            long product = LongMath.multiplyScale8HalfEven(cents, rate.unscaled);
            if (product != LongMath.OVERFLOW) {
                return WorkingMoney.ofUnscaled(product);
            }
        }
        return toWorking().times(rate);
    }

    public WorkingMoney times(Fraction fraction) {
        return toWorking().times(fraction);
    }

    public WorkingMoney times(Factor factor) {
        if (factor.overflow == null) {
            long product = LongMath.multiplyScale8HalfEven(cents, factor.unscaled);
            if (product != LongMath.OVERFLOW) {
                return WorkingMoney.ofUnscaled(product);
            }
        }
        return toWorking().times(factor);
    }

    /** {@code dollars}, exact, written at the cent, half up. */
    public static Money ofDollars(Ratio dollars) {
        return DOLLAR.times(dollars);
    }

    /** Times an exact share, rounded once at the cent, half up: the share is held exactly until the line writes it. */
    public Money times(Ratio ratio) {
        return times(ratio, RoundingMode.HALF_UP);
    }

    /** Times an exact share, rounded once at the cent in {@code mode}. */
    public Money times(Ratio ratio, RoundingMode mode) {
        return ofCents(ratio.timesCents(cents, mode));
    }

    /** For search variables and shares being solved for. */
    public WorkingMoney times(BigDecimal factor) {
        return toWorking().times(factor);
    }

    /** Exact: cents times a whole number are whole cents. */
    public Money times(long factor) {
        return ofCents(Math.multiplyExact(cents, factor));
    }

    public WorkingMoney dividedBy(BigDecimal divisor) {
        return toWorking().dividedBy(divisor);
    }

    public WorkingMoney dividedBy(long divisor) {
        return toWorking().dividedBy(divisor);
    }

    public WorkingMoney dividedBy(Factor divisor) {
        return toWorking().dividedBy(divisor);
    }

    public WorkingMoney dividedBy(Fraction fraction) {
        return toWorking().dividedBy(fraction);
    }

    public WorkingMoney dividedBy(Rate rate) {
        return toWorking().dividedBy(rate);
    }

    /** At the cent, half up: a real amount is shown, never worked from. */
    @Override
    public Money deflate(Factor inflationFactor) {
        return dividedBy(inflationFactor).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** Rounded once: the product is exact. */
    public WorkingMoney proRata(AbstractMoney<?> part, AbstractMoney<?> whole) {
        return toWorking().proRata(part, whole);
    }

    public WorkingMoney proRata(BigDecimal part, BigDecimal whole) {
        return toWorking().proRata(part, whole);
    }

    public BigDecimal ratioTo(AbstractMoney<?> other) {
        return amount().divide(other.amount(), MC);
    }

    public Rate shareOf(AbstractMoney<?> whole) {
        return Rate.of(amount().divide(whole.amount(), Rate.SCALE, WorkingMoney.ROUNDING));
    }

    /**
     * This shared by the weights, rounded half up as the parts add up (each part what the weights so far take of it at
     * the cent, less the parts before): they add up to it, none is negative with no weight negative, and each is within
     * a cent of its exact share; a payment declared to the cent and paid to its holders (with no weight, the last takes
     * it all). Each weight is nil or more.
     */
    public List<Money> sharedAtTheCent(List<BigDecimal> weights) {
        if (weights.stream().anyMatch(w -> w.signum() < 0)) {
            throw new IllegalArgumentException("a weight is nil or more: " + weights);
        }
        BigDecimal total = weights.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        var parts = new ArrayList<Money>(weights.size());
        BigDecimal sum = BigDecimal.ZERO;
        Money sharedSoFar = ZERO;
        for (int i = 0; i < weights.size(); i++) {
            sum = sum.add(weights.get(i));
            Money upTo = i == weights.size() - 1
                    ? this
                    : total.signum() > 0 ? proRata(sum, total).toMoney(Precision.CENTS, RoundingMode.HALF_UP) : ZERO;
            parts.add(upTo.minus(sharedSoFar));
            sharedSoFar = upTo;
        }
        return parts;
    }

    /**
     * The parts each at the cent as they add up (each what the parts so far add up to at the cent, less the parts
     * before): they add up to their sum at the cent, each within a cent of itself, whatever their signs.
     */
    public static List<Money> atTheCent(List<WorkingMoney> parts) {
        var rounded = new ArrayList<Money>(parts.size());
        WorkingMoney sum = WorkingMoney.ZERO;
        Money roundedSoFar = ZERO;
        for (WorkingMoney part : parts) {
            sum = sum.plus(part);
            Money upTo = sum.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            rounded.add(upTo.minus(roundedSoFar));
            roundedSoFar = upTo;
        }
        return rounded;
    }

    /**
     * Exact parts, each signed, at the cent by the largest remainder (docs/model/conventions.md): each floored to the
     * cent (toward minus infinity), then the cents their sum at the cent (half up) leaves one each to the parts the
     * floor cut most, a tie to the part of the larger magnitude, between equal magnitudes to the first in the map's
     * order. They add up to their sum at the cent, each within a cent
     * of itself, a loss staying a loss, whatever the parts' order.
     */
    public static <K> Map<K, Money> atTheCent(Map<K, WorkingMoney> parts) {
        return atTheCent(parts, null);
    }

    /** The same with {@code rest}, a part that's no holder's here: a tie goes to every other part before it. */
    public static <K> Map<K, Money> atTheCent(Map<K, WorkingMoney> parts, @Nullable K rest) {
        var keys = List.copyOf(parts.keySet());
        long[] floors = new long[keys.size()];
        var cuts = new BigDecimal[keys.size()];
        var sizes = new BigDecimal[keys.size()];
        WorkingMoney sum = WorkingMoney.ZERO;
        long floored = 0;
        for (int i = 0; i < keys.size(); i++) {
            WorkingMoney part = Maps.getRequired(parts, keys.get(i));
            sum = sum.plus(part);
            sizes[i] = part.amount().abs();
            Money floor = part.toMoney(Precision.CENTS, RoundingMode.FLOOR);
            floors[i] = floor.cents;
            cuts[i] = part.minus(floor.toWorking()).amount();
            floored += floor.cents;
        }
        long left = sum.toMoney(Precision.CENTS, RoundingMode.HALF_UP).cents - floored;
        return byLargestRemainder(keys, floors, cuts, sizes, left, rest);
    }

    /**
     * Each amount's exact share ({@code amount x share}), at the cent as {@link #atTheCent(Map)} takes its parts: each
     * floored to the cent, then the cents their sum at the cent (half up) leaves one each to the parts the floor cut
     * most, a tie to the part of the larger magnitude, then the first in the map's order. Worked exactly, so no part
     * a hair from a cent is floored the wrong way, nor the sum a hair from a half cent rounded so.
     */
    public static <K> Map<K, Money> atTheCent(Map<K, Money> amounts, Map<K, Ratio> shares) {
        var keys = List.copyOf(amounts.keySet());
        long[] floors = new long[keys.size()];
        var cuts = new Ratio[keys.size()];
        var sizes = new Ratio[keys.size()];
        Ratio sum = Ratio.ZERO;
        long floored = 0;
        for (int i = 0; i < keys.size(); i++) {
            K key = keys.get(i);
            Ratio part = Maps.getRequired(shares, key).ofCents(Maps.getRequired(amounts, key).cents);
            sum = sum.plus(part);
            sizes[i] = part.abs();
            floors[i] = part.rounded(RoundingMode.FLOOR);
            cuts[i] = part.minus(Ratio.ONE.ofCents(floors[i]));
            floored += floors[i];
        }
        long left = sum.rounded(RoundingMode.HALF_UP) - floored;
        return byLargestRemainder(keys, floors, cuts, sizes, left, null);
    }

    /**
     * The largest remainder's last step, for the parts floored to {@code floors} cents: the {@code left} cents one each
     * to the parts the floor cut most ({@code cuts}), {@code rest} after every other part, then the larger {@code
     * sizes}, then the first.
     */
    private static <K, C extends Comparable<? super C>> Map<K, Money> byLargestRemainder(
            List<K> keys, long[] floors, C[] cuts, C[] sizes, long left, @Nullable K rest) {
        var byCut = new ArrayList<Integer>(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            byCut.add(i);
        }
        byCut.sort(Comparator.<Integer, C>comparing(i -> cuts[i])
                .reversed()
                .thenComparing(i -> keys.get(i).equals(rest))
                .thenComparing(i -> sizes[i], Comparator.reverseOrder())
                .thenComparingInt(i -> i));
        for (int i = 0; i < left; i++) {
            floors[byCut.get(i)]++;
        }
        var rounded = new LinkedHashMap<K, Money>();
        for (int i = 0; i < keys.size(); i++) {
            rounded.put(keys.get(i), ofCents(floors[i]));
        }
        return rounded;
    }

    /**
     * Exact parts, each nil or more, at the cent as {@link #atTheCent(Map, Object)} takes them, none past its cap
     * ({@code caps}, at the cent): each floored to the cent and held to its cap, then the cents their sum at the cent
     * leaves one each, in that method's order (the floor's cut most first, {@code rest} after every other part, then
     * the larger part, then the first), to the parts below their caps, from the first again while cents are left. Where
     * two splits must agree (what each is paid and the dividend in it, s. 84(2)), the caps keep one within the other.
     *
     * @throws IllegalArgumentException where the caps add up to less than the sum at the cent
     */
    public static <K> Map<K, Money> atTheCentWithin(Map<K, WorkingMoney> parts, Map<K, Money> caps, @Nullable K rest) {
        var keys = List.copyOf(parts.keySet());
        long[] assigned = new long[keys.size()];
        long[] most = new long[keys.size()];
        var cuts = new BigDecimal[keys.size()];
        var sizes = new BigDecimal[keys.size()];
        WorkingMoney sum = WorkingMoney.ZERO;
        long floored = 0;
        for (int i = 0; i < keys.size(); i++) {
            WorkingMoney part = Maps.getRequired(parts, keys.get(i));
            if (part.amount().signum() < 0) {
                throw new IllegalArgumentException("a part is nil or more: " + parts);
            }
            sum = sum.plus(part);
            sizes[i] = part.amount();
            most[i] = Maps.getRequired(caps, keys.get(i)).cents;
            assigned[i] = Math.min(part.toMoney(Precision.CENTS, RoundingMode.FLOOR).cents, most[i]);
            cuts[i] = part.minus(ofCents(assigned[i]).toWorking()).amount();
            floored += assigned[i];
        }
        long left = sum.toMoney(Precision.CENTS, RoundingMode.HALF_UP).cents - floored;
        var order = new ArrayList<Integer>(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.<Integer, BigDecimal>comparing(i -> cuts[i])
                .reversed()
                .thenComparing(i -> keys.get(i).equals(rest))
                .thenComparing(i -> sizes[i], Comparator.reverseOrder())
                .thenComparingInt(i -> i));
        while (left > 0) {
            long before = left;
            for (int i : order) {
                if (left > 0 && assigned[i] < most[i]) {
                    assigned[i]++;
                    left--;
                }
            }
            if (left == before) {
                throw new IllegalArgumentException("the caps " + caps + " leave no room for " + parts);
            }
        }
        var rounded = new LinkedHashMap<K, Money>();
        for (int i = 0; i < keys.size(); i++) {
            rounded.put(keys.get(i), ofCents(assigned[i]));
        }
        return rounded;
    }

    /** The same keyed: each key's part, in the weights' order. */
    public <K> Map<K, Money> sharedAtTheCent(Map<K, BigDecimal> weights) {
        var parts = sharedAtTheCent(List.copyOf(weights.values()));
        var shared = new LinkedHashMap<K, Money>();
        int i = 0;
        for (var key : weights.keySet()) {
            shared.put(key, parts.get(i++));
        }
        return shared;
    }

    /**
     * This shared among holders by their weights at the cent, by the largest remainder (docs/model/conventions.md): each
     * part its share (a working figure) floored to the cent, then the cents left one each to the parts whose shares the floor cut
     * most, an exact tie to the holder of the larger weight, between equal weights to the first in the map's order. The
     * parts add up to it and each is within a cent of its share; a negative amount is shared as its opposite, negated.
     */
    public <K> Map<K, Money> sharedAmong(Map<K, BigDecimal> weights) {
        return sharedAmong(weights, BigDecimal.ZERO);
    }

    /**
     * The same with an {@code unshared} weight beside the holders', a part that's no one's here (what shares adding up
     * to less than one leave): it takes its cents as a holder would, an exact tie after every holder.
     */
    public <K> Map<K, Money> sharedAmong(Map<K, BigDecimal> weights, BigDecimal unshared) {
        if (unshared.signum() < 0) {
            throw new IllegalArgumentException("a weight is nil or more: " + weights + ", unshared " + unshared);
        }
        if (cents == 0) {
            var shared = LinkedHashMap.<K, Money>newLinkedHashMap(weights.size());
            for (var entry : weights.entrySet()) {
                if (entry.getValue().signum() < 0) {
                    throw new IllegalArgumentException(
                            "a weight is nil or more: " + weights + ", unshared " + unshared);
                }
                shared.put(entry.getKey(), ZERO);
            }
            return shared;
        }
        if (weights.size() == 1 && unshared.signum() == 0) {
            var entry = weights.entrySet().iterator().next();
            int sign = entry.getValue().signum();
            if (sign < 0) {
                throw new IllegalArgumentException("a weight is nil or more: " + weights + ", unshared " + unshared);
            }
            if (sign == 0) {
                throw new IllegalArgumentException("an amount is shared by some weight: " + this + " by " + weights);
            }
            var shared = LinkedHashMap.<K, Money>newLinkedHashMap(1);
            shared.put(entry.getKey(), this);
            return shared;
        }
        if (weights.size() == 2 && unshared.signum() == 0) {
            var it = weights.entrySet().iterator();
            var e0 = it.next();
            var e1 = it.next();
            BigDecimal w0 = e0.getValue();
            BigDecimal w1 = e1.getValue();
            int s0 = w0.signum();
            int s1 = w1.signum();
            if (s0 < 0 || s1 < 0) {
                throw new IllegalArgumentException("a weight is nil or more: " + weights + ", unshared " + unshared);
            }
            if (s0 == 0 && s1 == 0) {
                throw new IllegalArgumentException("an amount is shared by some weight: " + this + " by " + weights);
            }
            long abs = Math.abs(cents);
            long p0;
            long p1;
            if (s1 == 0) {
                p0 = abs;
                p1 = 0;
            } else if (s0 == 0) {
                p0 = 0;
                p1 = abs;
            } else if (w0.compareTo(w1) == 0) {
                p0 = (abs + 1) / 2;
                p1 = abs / 2;
            } else {
                BigDecimal total = w0.add(w1);
                BigDecimal whole = BigDecimal.valueOf(abs);
                boolean unitTotal = total.compareTo(BigDecimal.ONE) == 0;
                BigDecimal share0 = unitTotal
                        ? scaleShare(whole.multiply(w0))
                        : whole.multiply(w0).divide(total, WorkingMoney.SCALE, WorkingMoney.ROUNDING);
                BigDecimal share1 = unitTotal
                        ? scaleShare(whole.multiply(w1))
                        : whole.multiply(w1).divide(total, WorkingMoney.SCALE, WorkingMoney.ROUNDING);
                BigDecimal floor0 = share0.setScale(0, RoundingMode.FLOOR);
                BigDecimal floor1 = share1.setScale(0, RoundingMode.FLOOR);
                p0 = floor0.longValueExact();
                p1 = floor1.longValueExact();
                long left = abs - p0 - p1;
                if (left > 0) {
                    int remCmp = share0.subtract(floor0).compareTo(share1.subtract(floor1));
                    boolean firstWins = remCmp > 0 || (remCmp == 0 && w0.compareTo(w1) >= 0);
                    if (firstWins) {
                        p0++;
                        if (left > 1) {
                            p1++;
                        }
                    } else {
                        p1++;
                        if (left > 1) {
                            p0++;
                        }
                    }
                }
            }
            var shared = LinkedHashMap.<K, Money>newLinkedHashMap(2);
            shared.put(e0.getKey(), ofCents(cents < 0 ? -p0 : p0));
            shared.put(e1.getKey(), ofCents(cents < 0 ? -p1 : p1));
            return shared;
        }
        int n = weights.size();
        boolean hasUnshared = unshared.signum() > 0;
        int slots = hasUnshared ? n + 1 : n;
        var keys = new ArrayList<K>(n);
        var all = new BigDecimal[slots];
        BigDecimal total = unshared;
        int idx = 0;
        for (var entry : weights.entrySet()) {
            BigDecimal w = entry.getValue();
            if (w.signum() < 0) {
                throw new IllegalArgumentException("a weight is nil or more: " + weights + ", unshared " + unshared);
            }
            keys.add(entry.getKey());
            all[idx++] = w;
            total = total.add(w);
        }
        if (hasUnshared) {
            all[n] = unshared;
        }
        if (total.signum() == 0) {
            throw new IllegalArgumentException("an amount is shared by some weight: " + this + " by " + weights);
        }
        BigDecimal whole = BigDecimal.valueOf(Math.abs(cents));
        boolean unitTotal = total.compareTo(BigDecimal.ONE) == 0;
        long[] parts = new long[slots];
        var remainders = new BigDecimal[slots];
        long left = Math.abs(cents);
        for (int i = 0; i < slots; i++) {
            // Each share a working figure (WorkingMoney.SCALE), as a pro rata is: a share's weight rounded at its own
            // scale (a Rate's) moves no cent across a tie.
            BigDecimal share = unitTotal
                    ? scaleShare(whole.multiply(all[i]))
                    : whole.multiply(all[i]).divide(total, WorkingMoney.SCALE, WorkingMoney.ROUNDING);
            BigDecimal floor = share.setScale(0, RoundingMode.FLOOR);
            parts[i] = floor.longValueExact();
            remainders[i] = share.subtract(floor);
            left -= parts[i];
        }
        if (left > 0) {
            int[] byRemainder = new int[slots];
            for (int i = 0; i < slots; i++) {
                byRemainder[i] = i;
            }
            // Insertion sort on tiny holder counts (typically 2-6): zero boxing or Comparator allocation.
            for (int i = 1; i < slots; i++) {
                int cur = byRemainder[i];
                int j = i - 1;
                while (j >= 0 && comesBefore(cur, byRemainder[j], n, remainders, all)) {
                    byRemainder[j + 1] = byRemainder[j];
                    j--;
                }
                byRemainder[j + 1] = cur;
            }
            for (int i = 0; i < left; i++) {
                parts[byRemainder[i]]++;
            }
        }
        var shared = LinkedHashMap.<K, Money>newLinkedHashMap(n);
        for (int i = 0; i < n; i++) {
            shared.put(keys.get(i), ofCents(cents < 0 ? -parts[i] : parts[i]));
        }
        return shared;
    }

    private static BigDecimal scaleShare(BigDecimal product) {
        return product.scale() <= WorkingMoney.SCALE
                ? product
                : product.setScale(WorkingMoney.SCALE, WorkingMoney.ROUNDING);
    }

    private static boolean comesBefore(int a, int b, int unsharedIndex, BigDecimal[] remainders, BigDecimal[] weights) {
        int remCmp = remainders[a].compareTo(remainders[b]);
        if (remCmp != 0) {
            return remCmp > 0;
        }
        boolean aUnshared = a == unsharedIndex;
        boolean bUnshared = b == unsharedIndex;
        if (aUnshared != bUnshared) {
            return !aUnshared;
        }
        int weightCmp = weights[a].compareTo(weights[b]);
        if (weightCmp != 0) {
            return weightCmp > 0;
        }
        return a < b;
    }

    /**
     * This shared by the largest remainder ({@link #sharedAmong(Map)}) weighed by exact shares, each nil or more: each
     * part's share exact, so an exact tie is one however the shares were figured, to the larger weight, then the first
     * in the map's order.
     */
    public <K> Map<K, Money> sharedAmongByRatios(Map<K, Ratio> weights) {
        return sharedAmongByRatios(weights, null);
    }

    /**
     * The same by exact {@code shares} of it, as {@link #sharedByShares} by rates: what they leave of one (none below
     * nil) is unshared, no one's part here, taking its cents as a holder would, an exact tie after every holder.
     */
    public <K> Map<K, Money> sharedByExactShares(Map<K, Ratio> shares) {
        Ratio unshared = Ratio.ONE.minus(shares.values().stream().reduce(Ratio.ZERO, Ratio::plus));
        return sharedAmongByRatios(shares, unshared.signum() < 0 ? Ratio.ZERO : unshared);
    }

    private <K> Map<K, Money> sharedAmongByRatios(Map<K, Ratio> weights, @Nullable Ratio unshared) {
        if (unshared != null && unshared.signum() < 0) {
            throw new IllegalArgumentException("a weight is nil or more: " + weights);
        }
        int n = weights.size();
        if (cents == 0) {
            var shared = LinkedHashMap.<K, Money>newLinkedHashMap(n);
            for (var entry : weights.entrySet()) {
                if (entry.getValue().signum() < 0) {
                    throw new IllegalArgumentException("a weight is nil or more: " + weights);
                }
                shared.put(entry.getKey(), ZERO);
            }
            return shared;
        }
        if (n == 1 && (unshared == null || unshared.signum() == 0)) {
            var entry = weights.entrySet().iterator().next();
            int sign = entry.getValue().signum();
            if (sign < 0) {
                throw new IllegalArgumentException("a weight is nil or more: " + weights);
            }
            if (sign == 0) {
                throw new IllegalArgumentException("an amount is shared by some weight: " + this + " by " + weights);
            }
            var shared = LinkedHashMap.<K, Money>newLinkedHashMap(1);
            shared.put(entry.getKey(), this);
            return shared;
        }
        int slots = unshared == null ? n : n + 1;
        int rest = unshared == null ? -1 : n;
        var keys = new ArrayList<K>(n);
        var all = new Ratio[slots];
        Ratio total = unshared == null ? Ratio.ZERO : unshared;
        int idx = 0;
        for (var entry : weights.entrySet()) {
            Ratio w = entry.getValue();
            if (w.signum() < 0) {
                throw new IllegalArgumentException("a weight is nil or more: " + weights);
            }
            keys.add(entry.getKey());
            all[idx++] = w;
            total = total.plus(w);
        }
        if (unshared != null) {
            all[n] = unshared;
        }
        if (!total.isPositive()) {
            throw new IllegalArgumentException("an amount is shared by some weight: " + this + " by " + weights);
        }
        long whole = Math.abs(cents);
        long[] parts = new long[slots];
        var remainders = new Ratio[slots];
        long left = whole;
        boolean unitTotal = total.equals(Ratio.ONE);
        for (int i = 0; i < slots; i++) {
            Ratio w = all[i];
            if (!w.isPositive()) {
                remainders[i] = Ratio.ZERO;
                continue;
            }
            Ratio share = (unitTotal ? w : w.dividedBy(total)).timesWhole(whole);
            long floored = share.rounded(RoundingMode.FLOOR);
            parts[i] = floored;
            remainders[i] = floored == 0L ? share : share.minus(Ratio.whole(floored));
            left -= floored;
        }
        if (left > 0) {
            int[] byRemainder = new int[slots];
            for (int i = 0; i < slots; i++) {
                byRemainder[i] = i;
            }
            for (int i = 1; i < slots; i++) {
                int cur = byRemainder[i];
                int j = i - 1;
                while (j >= 0 && comesBeforeRatio(cur, byRemainder[j], rest, remainders, all)) {
                    byRemainder[j + 1] = byRemainder[j];
                    j--;
                }
                byRemainder[j + 1] = cur;
            }
            for (int i = 0; i < left; i++) {
                parts[byRemainder[i]]++;
            }
        }
        var shared = LinkedHashMap.<K, Money>newLinkedHashMap(n);
        for (int i = 0; i < n; i++) {
            shared.put(keys.get(i), ofCents(cents < 0 ? -parts[i] : parts[i]));
        }
        return shared;
    }

    private static boolean comesBeforeRatio(int a, int b, int rest, Ratio[] remainders, Ratio[] weights) {
        int remCmp = remainders[a].compareTo(remainders[b]);
        if (remCmp != 0) {
            return remCmp > 0;
        }
        boolean aRest = a == rest;
        boolean bRest = b == rest;
        if (aRest != bRest) {
            return !aRest;
        }
        int weightCmp = weights[a].compareTo(weights[b]);
        if (weightCmp != 0) {
            return weightCmp > 0;
        }
        return a < b;
    }

    /**
     * The same by the largest remainder ({@link #sharedAmong(Map)}) weighed by working figures, each nil or more (a
     * separate dividend and the rest of what was paid).
     */
    public <K> Map<K, Money> sharedAmongByFigures(Map<K, WorkingMoney> figures) {
        var weights = new LinkedHashMap<K, BigDecimal>();
        figures.forEach((key, figure) -> weights.put(key, figure.amount()));
        return sharedAmong(weights);
    }

    /**
     * The same by the largest remainder weighed by working figures with an {@code unshared} figure beside them, no one's here (what the listed
     * holders' parts leave of a whole).
     */
    public <K> Map<K, Money> sharedAmongByFigures(Map<K, WorkingMoney> figures, WorkingMoney unshared) {
        var weights = new LinkedHashMap<K, BigDecimal>();
        figures.forEach((key, figure) -> weights.put(key, figure.amount()));
        return sharedAmong(weights, unshared.amount());
    }

    /**
     * This shared half up as the parts add up ({@link #sharedAtTheCent(Map)}), not by the largest remainder, weighed by
     * working figures, each nil
     * or more (what each was paid).
     */
    public <K> Map<K, Money> sharedAtTheCentByFigures(Map<K, WorkingMoney> figures) {
        var weights = new LinkedHashMap<K, BigDecimal>();
        figures.forEach((key, figure) -> weights.put(key, figure.amount()));
        return sharedAtTheCent(weights);
    }

    /** The same by {@code shares} of it: what they leave of one (none below nil) is unshared, no one's part here. */
    public <K> Map<K, Money> sharedByShares(Map<K, Rate> shares) {
        var weights = new LinkedHashMap<K, BigDecimal>();
        shares.forEach((key, share) -> weights.put(key, share.value()));
        BigDecimal unshared = BigDecimal.ONE
                .subtract(weights.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add))
                .max(BigDecimal.ZERO);
        return sharedAmong(weights, unshared);
    }

    /** To the nearest dollar, half up: a line of a form filed in whole dollars ({@code Precision.DOLLARS}). */
    public Money roundedToDollar() {
        return roundedTo(DOLLAR, RoundingMode.HALF_UP);
    }

    public Money roundedTo(Money increment, RoundingMode mode) {
        if (increment.cents <= 0) {
            throw new IllegalArgumentException("an increment is more than nothing: " + increment);
        }
        if (cents % increment.cents == 0) {
            return this;
        }
        if (cents != Long.MIN_VALUE) {
            return ofCents(Math.multiplyExact(LongMath.dividePositive(cents, increment.cents, mode), increment.cents));
        }
        return ofCents(BigDecimal.valueOf(cents)
                        .divide(BigDecimal.valueOf(increment.cents), 0, mode)
                        .longValueExact()
                * increment.cents);
    }

    @Override
    public Money max(Money other) {
        return cents >= other.cents ? this : other;
    }

    @Override
    public Money min(Money other) {
        return cents <= other.cents ? this : other;
    }

    @Override
    public Money atLeastZero() {
        return cents < 0 ? ZERO : this;
    }

    @Override
    public boolean isPositive() {
        return cents > 0;
    }

    @Override
    public boolean isNegative() {
        return cents < 0;
    }

    public boolean isZero() {
        return cents == 0;
    }

    @Override
    public boolean isGreaterThan(Money other) {
        return cents > other.cents;
    }

    @Override
    public boolean isLessThan(Money other) {
        return cents < other.cents;
    }

    @Override
    public int compareTo(Money other) {
        return Long.compare(cents, other.cents);
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o instanceof Money other && cents == other.cents;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(cents);
    }

    @Override
    public String toString() {
        return amount().toPlainString();
    }

    public static Money sum(Collection<Money> amounts) {
        var total = ZERO;
        for (var amount : amounts) {
            total = total.plus(amount);
        }
        return total;
    }

    public static Collector<Money, ?, Money> summing() {
        return Collector.of(
                () -> new Money[] {ZERO},
                (total, m) -> total[0] = total[0].plus(m),
                (a, b) -> new Money[] {a[0].plus(b[0])},
                total -> total[0]);
    }
}
