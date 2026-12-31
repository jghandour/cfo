package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.ReadsTheAmount;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.solver.Root;
import com.jagsits.financial.personal.tax.T3Return.Lines;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * The part of a trust's payouts its income reaches (s. 104(6)(b) A, s. 104(13)(a)): each payout at the exact rational
 * supremum of the share that leaves the income before s. 104(6) no less than nil, the cents left placed by largest
 * remainder, and the bisection where s. 20(11) makes the income left non-monotone.
 */
final class PayoutWithinIncome {

    private PayoutWithinIncome() {}

    /** The whole share in units of a rate's last place. */
    private static final long WHOLE_SHARE =
            BigDecimal.ONE.movePointRight(Rate.SCALE).longValueExact();

    /**
     * The lines the search for a share near the supremum works, its two ends (known) among them: the income left falls
     * with the share in a line but for the cents the parts are written down to, so its first secant lands within those
     * cents and the rest narrow them; the exact walk takes it from there.
     */
    private static final int SHARE_EVALUATIONS = 6;

    /** Non-monotone fallback halvings (when foreignTaxPaid > foreignIncome). */
    private static final int FALLBACK_HALVINGS = 100;

    private static Rate shareAt(long units) {
        return Rate.of(BigDecimal.valueOf(units, Rate.SCALE));
    }

    /**
     * s. 104(6)(b) A and s. 104(13)(a) reach only "the part of its income" that became payable, the trust's income
     * before s. 104(6) (after s. 20(1)(c)'s interest, with s. 82(1)(b)'s gross-up on the dividends it keeps; T4013 line
     * 928: no more than the income before allocations): a payout past it is a payment of capital, neither deducted nor
     * any beneficiary's income. Each of the trust's payouts (s. 75(2)'s are the person's, whole) is taken at the exact
     * rational supremum {@code s* = p / q = sup { s in [0, 1] : incomeLeft(s) >= 0 }}, evaluated at the plateau
     * immediately before {@code s*} (traversing any {@code incomeLeft == 0} plateau), then any remaining cents are
     * placed by exact integer largest remainder ({@link #remainderPlaced}). Where {@code foreignTaxPaid >
     * foreignIncome}, s. 20(11) can make {@code incomeLeft} non-monotone and the search falls back to 100-step
     * bisection.
     */
    static Lines withinIncome(TaxTables.Federal federal, Year year, EstateIncome asked) {
        var whole = T3Return.lines(federal, year, asked, Rate.ONE);
        if (!whole.incomeLeft().isLessThan(Money.ZERO)) {
            return whole;
        }
        var none = T3Return.lines(federal, year, asked, Rate.ZERO);
        if (none.incomeLeft().isNegative()) {
            return none.toBuilder().cut(true).build();
        }
        if (asked.foreignTaxPaid().isGreaterThan(asked.foreignIncome())) {
            return withinIncomeBisected(federal, year, asked, none);
        }
        var within = none;
        int steps = 0;
        if (none.incomeLeft().isPositive()) {
            // A share near the supremum, the income left at it not negative: Root's Illinois over the share's places,
            // the two ends known. The walk below finds the supremum exactly from any such share, so how near this
            // lands moves only the lines worked.
            var seen = new HashMap<Long, Lines>();
            seen.put(0L, none);
            seen.put(WHOLE_SHARE, whole);
            var near = Root.reaching(
                    x -> seen.computeIfAbsent(x, k -> T3Return.lines(federal, year, asked, shareAt(k)))
                            .incomeLeft()
                            .toWorking(),
                    WorkingMoney.ZERO,
                    0L,
                    WHOLE_SHARE,
                    Root.Side.AT_OR_ABOVE,
                    SHARE_EVALUATIONS);
            // Root returns a share it evaluated, so one seen.
            within = requireNonNull(seen.get(near.value()));
            steps = seen.size() - 2;
        }
        // Walk exact rational box crossings (f_j + 1) / b_j until the first crossing where incomeLeft < 0: that exact
        // rational p / q is the supremum s*, and within holds the exact floored boxes on [s_last, s*). within is below
        // the whole share, each box floored below its payout, so a crossing is at most the whole share, past the
        // income.
        Rational sup;
        while (true) {
            var best = Rational.builder().p(BigInteger.ONE).q(BigInteger.ONE).build();
            var wholeAllocs = asked.allocations();
            var cutAllocs = within.income().allocations();
            for (int i = 0; i < wholeAllocs.size(); i++) {
                var wa = wholeAllocs.get(i);
                if (wa.deemedIncomeOfThePerson()) {
                    continue;
                }
                var ca = cutAllocs.get(i);
                for (var kind : Kind.values()) {
                    long b = centsOf(kind.of(wa));
                    long f = centsOf(kind.of(ca));
                    if (b > 0) {
                        var cand = Rational.builder()
                                .p(BigInteger.valueOf(f + 1))
                                .q(BigInteger.valueOf(b))
                                .build();
                        if (cand.isLessThan(best)) {
                            best = cand;
                        }
                    }
                }
            }
            var at = T3Return.lines(federal, year, paidOutRational(asked, best.p(), best.q()), Rate.ONE);
            steps++;
            if (at.incomeLeft().isNegative()) {
                sup = best;
                break;
            }
            within = at;
        }
        Rate share = Rate.of(new BigDecimal(sup.p()).divide(new BigDecimal(sup.q()), Rate.SCALE, RoundingMode.HALF_UP));
        return remainderPlaced(
                federal, year, asked, within.toBuilder().share(share).build(), sup, steps);
    }

    @Builder
    record Rational(BigInteger p, BigInteger q) {
        static final Rational ZERO =
                Rational.builder().p(BigInteger.ZERO).q(BigInteger.ONE).build();

        /** {@code q} positive: every denominator is one, a product of them, or that times a positive divisor. */
        static Rational of(BigInteger p, BigInteger q) {
            if (p.signum() == 0) {
                return ZERO;
            }
            BigInteger g = p.abs().gcd(q);
            return Rational.builder().p(p.divide(g)).q(q.divide(g)).build();
        }

        /** A money's or a rate's amount, each at its places (2 and 16). */
        static Rational of(BigDecimal d) {
            return of(d.unscaledValue(), BigInteger.TEN.pow(d.scale()));
        }

        @ReadsTheAmount("the T3's exact search: an amount as an exact rational")
        static Rational of(Money m) {
            return of(m.amount());
        }

        boolean isPositive() {
            return p.signum() > 0;
        }

        boolean isLessThan(Rational other) {
            return p.multiply(other.q).compareTo(other.p.multiply(q)) < 0;
        }

        boolean isGreaterThan(Rational other) {
            return p.multiply(other.q).compareTo(other.p.multiply(q)) > 0;
        }

        Rational plus(Rational other) {
            return of(p.multiply(other.q).add(other.p.multiply(q)), q.multiply(other.q));
        }

        Rational minus(Rational other) {
            return of(p.multiply(other.q).subtract(other.p.multiply(q)), q.multiply(other.q));
        }

        Rational times(Rational other) {
            return of(p.multiply(other.p), q.multiply(other.q));
        }

        /** By a positive rational only. */
        Rational dividedBy(Rational other) {
            return of(p.multiply(other.q), q.multiply(other.p));
        }

        Rational atLeastZero() {
            return p.signum() <= 0 ? ZERO : this;
        }

        Rational min(Rational other) {
            return isLessThan(other) ? this : other;
        }

        Money floorCents() {
            BigInteger cents = p.multiply(BigInteger.valueOf(100)).divide(q);
            return Money.of(new BigDecimal(cents, 2));
        }

        Money roundHalfUpCents() {
            BigInteger scaled = p.multiply(BigInteger.valueOf(100));
            BigInteger[] qr = scaled.divideAndRemainder(q);
            BigInteger cents = qr[0];
            if (qr[1].abs().shiftLeft(1).compareTo(q) >= 0) {
                cents = cents.add(p.signum() >= 0 ? BigInteger.ONE : BigInteger.ONE.negate());
            }
            return Money.of(new BigDecimal(cents, 2));
        }
    }

    /** Non-monotone fallback (foreignTaxPaid > foreignIncome): {@link Root#reaching} over 16-decimal shares in [0, 1]. */
    private static Lines withinIncomeBisected(TaxTables.Federal federal, Year year, EstateIncome asked, Lines none) {
        long scale = 10_000_000_000_000_000L;
        var seen = new HashMap<Long, Lines>();
        seen.put(0L, none);
        var solved = Root.reaching(
                x -> seen.computeIfAbsent(
                                x,
                                k -> T3Return.lines(
                                        federal, year, paidOutDecimal(asked, BigDecimal.valueOf(k, 16)), Rate.ONE))
                        .incomeLeft()
                        .toWorking(),
                WorkingMoney.ZERO,
                0L,
                scale,
                Root.Side.AT_OR_ABOVE,
                FALLBACK_HALVINGS);
        long found = solved.value();
        BigDecimal shareDecimal = BigDecimal.valueOf(found, 16);
        var within = requireNonNull(seen.get(found));
        Rate share = Rate.of(shareDecimal);
        var parts = partsDecimal(asked, within.income(), shareDecimal);
        return placeParts(
                federal,
                year,
                within.toBuilder().share(share).build(),
                parts,
                solved.convergence().steps());
    }

    private static EstateIncome paidOutRational(EstateIncome income, BigInteger p, BigInteger q) {
        return income.toBuilder()
                .allocations(income.allocations().stream()
                        .map(a -> a.deemedIncomeOfThePerson()
                                ? a
                                : a.toBuilder()
                                        .capitalGains(rationalFloor(a.capitalGains(), p, q))
                                        .eligibleDividends(rationalFloor(a.eligibleDividends(), p, q))
                                        .nonEligibleDividends(rationalFloor(a.nonEligibleDividends(), p, q))
                                        .otherIncome(rationalFloor(a.otherIncome(), p, q))
                                        .foreignIncome(rationalFloor(a.foreignIncome(), p, q))
                                        .build())
                        .toList())
                .build();
    }

    private static EstateIncome paidOutDecimal(EstateIncome income, BigDecimal share) {
        return income.toBuilder()
                .allocations(income.allocations().stream()
                        .map(a -> a.deemedIncomeOfThePerson()
                                ? a
                                : a.toBuilder()
                                        .capitalGains(decimalFloor(a.capitalGains(), share))
                                        .eligibleDividends(decimalFloor(a.eligibleDividends(), share))
                                        .nonEligibleDividends(decimalFloor(a.nonEligibleDividends(), share))
                                        .otherIncome(decimalFloor(a.otherIncome(), share))
                                        .foreignIncome(decimalFloor(a.foreignIncome(), share))
                                        .build())
                        .toList())
                .build();
    }

    private static Money rationalFloor(Money amount, BigInteger p, BigInteger q) {
        long c = BigInteger.valueOf(centsOf(amount)).multiply(p).divide(q).longValueExact();
        return Money.of(BigDecimal.valueOf(c, 2));
    }

    @ReadsTheAmount("the T3's exact search: the amount times the share, exact, floored at the cent")
    private static Money decimalFloor(Money amount, BigDecimal share) {
        return Money.of(amount.amount().multiply(share).setScale(2, RoundingMode.DOWN));
    }

    private static long centsOf(Money amount) {
        return amount.cents();
    }

    /**
     * s. 104(6)(b) deducts what became payable, so line 27 is the slips' sum: any remaining cents at the supremum
     * {@code supP / supQ} go onto the parts by exact integer largest remainder ({@code b_j * supP - f_j * supQ > 0}),
     * ties to the larger payout, then the request's order (allocations, then kinds as the slip lists them), while a
     * cent more leaves {@code incomeLeft >= 0}.
     */
    private static Lines remainderPlaced(
            TaxTables.Federal federal, Year year, EstateIncome asked, Lines at, Rational sup, int steps) {
        return placeParts(federal, year, at, partsRational(asked, at.income(), sup.p(), sup.q()), steps);
    }

    private static Lines placeParts(TaxTables.Federal federal, Year year, Lines at, List<Part> parts, int steps) {
        var placed = at;
        var allocations = new ArrayList<>(at.income().allocations());
        for (var part : parts) {
            var tried = new ArrayList<>(allocations);
            tried.set(part.allocation(), part.kind().withACentMore(tried.get(part.allocation())));
            var lines = T3Return.lines(
                    federal, year, at.income().toBuilder().allocations(tried).build(), Rate.ONE);
            if (lines.incomeLeft().isNegative()) {
                continue;
            }
            allocations = tried;
            placed = lines;
        }
        return placed.toBuilder().share(at.share()).cut(true).steps(steps).build();
    }

    /** Each part of the trust's payouts, with its fraction dropped at {@code supP / supQ}. */
    private static List<Part> partsRational(EstateIncome asked, EstateIncome cut, BigInteger supP, BigInteger supQ) {
        var parts = new ArrayList<Part>();
        var allocations = asked.allocations();
        var cutAllocations = cut.allocations();
        for (int i = 0; i < allocations.size(); i++) {
            var allocation = allocations.get(i);
            if (allocation.deemedIncomeOfThePerson()) {
                continue;
            }
            var cutAllocation = cutAllocations.get(i);
            for (var kind : Kind.values()) {
                Money paid = kind.of(allocation);
                long b = centsOf(paid);
                // Each box is floored at a share below the supremum, so its fraction dropped there is positive.
                if (b > 0) {
                    long f = centsOf(kind.of(cutAllocation));
                    parts.add(Part.builder()
                            .allocation(i)
                            .kind(kind)
                            .paid(paid)
                            .droppedInt(BigInteger.valueOf(b)
                                    .multiply(supP)
                                    .subtract(BigInteger.valueOf(f).multiply(supQ)))
                            .droppedDec(BigDecimal.ZERO)
                            .build());
                }
            }
        }
        parts.sort(Comparator.comparing(Part::droppedInt)
                .reversed()
                .thenComparing(Part::paid, Comparator.reverseOrder())
                .thenComparingInt(Part::allocation)
                .thenComparing(Part::kind));
        return parts;
    }

    @ReadsTheAmount("the T3's exact search: each part's cents dropped, exact, to order them")
    private static List<Part> partsDecimal(EstateIncome asked, EstateIncome cut, BigDecimal share) {
        var parts = new ArrayList<Part>();
        var allocations = asked.allocations();
        var cutAllocations = cut.allocations();
        for (int i = 0; i < allocations.size(); i++) {
            var allocation = allocations.get(i);
            if (allocation.deemedIncomeOfThePerson()) {
                continue;
            }
            var cutAllocation = cutAllocations.get(i);
            for (var kind : Kind.values()) {
                Money paid = kind.of(allocation);
                if (paid.isPositive()) {
                    BigDecimal dropped = paid.amount()
                            .multiply(share)
                            .subtract(kind.of(cutAllocation).amount());
                    parts.add(Part.builder()
                            .allocation(i)
                            .kind(kind)
                            .paid(paid)
                            .droppedInt(BigInteger.ZERO)
                            .droppedDec(dropped)
                            .build());
                }
            }
        }
        parts.sort(Comparator.comparing(Part::droppedDec)
                .reversed()
                .thenComparing(Part::paid, Comparator.reverseOrder())
                .thenComparingInt(Part::allocation)
                .thenComparing(Part::kind));
        return parts;
    }

    @Builder
    private record Part(int allocation, Kind kind, Money paid, BigInteger droppedInt, BigDecimal droppedDec) {}

    /** The kinds of a payout, in the slip's order. */
    @RequiredArgsConstructor
    private enum Kind {
        CAPITAL_GAINS(EstateAllocation::capitalGains) {
            @Override
            EstateAllocation withACentMore(EstateAllocation a) {
                return a.toBuilder()
                        .capitalGains(a.capitalGains().plus(Money.CENT))
                        .build();
            }
        },
        NON_ELIGIBLE_DIVIDENDS(EstateAllocation::nonEligibleDividends) {
            @Override
            EstateAllocation withACentMore(EstateAllocation a) {
                return a.toBuilder()
                        .nonEligibleDividends(a.nonEligibleDividends().plus(Money.CENT))
                        .build();
            }
        },
        ELIGIBLE_DIVIDENDS(EstateAllocation::eligibleDividends) {
            @Override
            EstateAllocation withACentMore(EstateAllocation a) {
                return a.toBuilder()
                        .eligibleDividends(a.eligibleDividends().plus(Money.CENT))
                        .build();
            }
        },
        FOREIGN_INCOME(EstateAllocation::foreignIncome) {
            @Override
            EstateAllocation withACentMore(EstateAllocation a) {
                return a.toBuilder()
                        .foreignIncome(a.foreignIncome().plus(Money.CENT))
                        .build();
            }
        },
        OTHER_INCOME(EstateAllocation::otherIncome) {
            @Override
            EstateAllocation withACentMore(EstateAllocation a) {
                return a.toBuilder()
                        .otherIncome(a.otherIncome().plus(Money.CENT))
                        .build();
            }
        };

        @SuppressWarnings("ImmutableEnumChecker") // a method reference, so immutable
        private final Function<EstateAllocation, Money> amount;

        Money of(EstateAllocation allocation) {
            return amount.apply(allocation);
        }

        abstract EstateAllocation withACentMore(EstateAllocation allocation);
    }

    static EstateIncome paidOut(EstateIncome income, Rate share) {
        return income.toBuilder()
                .allocations(income.allocations().stream()
                        .map(a -> a.deemedIncomeOfThePerson() ? a : a.ofIncome(share))
                        .toList())
                .build();
    }
}
