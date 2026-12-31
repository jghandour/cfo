package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.solver.FixedPoint;
import com.jagsits.financial.common.solver.Root;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.common.solver.Threshold;
import java.math.RoundingMode;
import java.time.Year;
import java.util.HashMap;
import java.util.Optional;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * The electing engine's s. 20(12) foreign non-business-income tax deduction fixed-point solver: credits the tax first
 * and deducts what the credits' room leaves, to the cent.
 */
@RequiredArgsConstructor
final class T1ForeignTaxDeduction {

    /** A bound the rounds don't reach: each closes at least about half the gap. */
    private static final int FOREIGN_TAX_ROUNDS = 200;

    /** The deduction is in cents: two a cent apart have nothing between them. */
    private static final Money FOREIGN_TAX_CONVERGED = Money.CENT;

    private static final int EQUAL_INCOME_ROUNDS = 100;

    private final T1Return returns;

    /**
     * {@link PersonalTaxPolicy.ForeignTaxDeduction#CREDIT_FIRST}, the electing engine's rule: the return's claim where
     * it gives one; else the owner's rule (2026-11-07, set for corporate tax; s. 20(12) lets the person deduct any
     * amount up to the non-business-income tax): that tax is credited up to what the year's tax leaves, federally (s.
     * 126(1)) and then in the province, and the rest deducted from the income (s. 20(12)), only the rest being
     * non-business-income tax to credit (s. 126(7)). The deduction lowers the credits' limits, so it is found as a
     * fixed point, to its limit, to the cent (FOREIGN_TAX_CONVERGED): each round deducts what the credits' room on the
     * last round's income leaves, the federal credit taken against all the creditable tax, the province's as the return
     * filed at that round's deduction takes it (its D what s. 126(1) allows of the tax the deduction leaves), the
     * federal part is the special foreign tax credit where the minimum tax applies (the owner's convention, 2026-11-29,
     * {@link PersonalTax#foreignTaxRelief}), each round's return reading the minimum tax as it applies at that round's
     * deduction. Where the room moves with the income smoothly, the rounds from nil settle on the least such point;
     * where it rises with the deduction (the gifts' claim falling with the income), they alternate about it. Where it
     * jumps, the province counting other dependants on the return as its income passes the spouse's
     * (ProvincialDependants) or the minimum tax starting or ceasing to apply, a round can land past the jump on a
     * deduction the credits' room covers: the rule is then the least deduction the room covers below the jump, with the
     * low round's dependants, where there is one; else read as the least deduction that leaves none of the tax neither
     * credited nor deducted, the one at the boundary of the order, where the province's answer at equality applies,
     * where the room covers it there; else found by halving between the last two rounds.
     */
    PersonalTax creditFirst(
            Year year, TaxpayerIncome income, Money extra, InflationIndex inflation, TaxTables.Federal federal) {
        var given = income.elections().foreignTaxDeduction();
        if (given != null) {
            return returns.tax(year, income, extra, inflation, federal, given);
        }
        var tax = returns.tax(year, income, extra, inflation, federal, Money.ZERO);
        var lines = income.lines();
        if (!lines.foreignNonBusinessTaxPaid().isPositive()) {
            return tax;
        }
        Money creditable = T1NetIncome.creditableForeignTax(federal, income);
        if (!uncovered(creditable, tax).isPositive()) {
            return tax;
        }
        var search = new Search(returns, year, income, extra, inflation, creditable);
        var found = search.foreignTaxDeducted(tax);
        var rounds = found.convergence();
        Money deducted = found.value();
        if (!deducted.isPositive()) {
            return rounds.settled() ? tax : tax.withForeignTaxSearch(rounds);
        }
        Money claimed = search.atTheCent(deducted);
        var filed = returns.tax(year, income, extra, inflation, federal, claimed);
        return rounds.settled() ? filed : filed.withForeignTaxSearch(rounds);
    }

    @RequiredArgsConstructor
    private static final class Search {

        private final T1Return returns;
        private final Year year;
        private final TaxpayerIncome income;
        private final Money extra;
        private final InflationIndex inflation;
        private final Money creditable;

        private PersonalTax atDeduction(Money deducted) {
            return returns.withRoom(year, income, extra, inflation, deducted, creditable);
        }

        /**
         * Line 23200's claim, written in cents ("any amount that the taxpayer claims", s. 20(12)): the least whole cent
         * the credits' room covers, from the cent at or below the rule's deduction up, via {@link Threshold#least}.
         */
        private Money atTheCent(Money deducted) {
            Money low = deducted.roundedTo(Money.CENT, RoundingMode.FLOOR).min(creditable);
            return Threshold.least(
                            low,
                            creditable,
                            claim -> !uncovered(creditable, atDeduction(claim)).isGreaterThan(claim),
                            low,
                            FOREIGN_TAX_ROUNDS)
                    .value();
        }

        /** The rule's deduction, and how its rounds ended: out of them, the last round's deduction stands. */
        private Solved<Money> foreignTaxDeducted(PersonalTax atNil) {
            var start = Rounds.builder()
                    .last(Bracket.builder()
                            .creditable(creditable)
                            .low(Money.ZERO)
                            .atLow(atNil)
                            .high(Money.ZERO)
                            .atHigh(atNil)
                            .build())
                    .jumped(false)
                    .build();
            var solved = FixedPoint.exactly(start, FOREIGN_TAX_ROUNDS, last -> round(last.last()));
            var rounds = solved.value();
            var bracket = rounds.last();
            if (!rounds.jumped()) {
                return Solved.of(bracket.high(), solved.convergence());
            }
            return Solved.of(
                    leastBeforeTheJump(bracket)
                            .or(() -> atEqualIncomes(bracket))
                            .orElseGet(() -> leastCovered(bracket.low(), bracket.high())),
                    solved.convergence());
        }

        /**
         * The next round: the deduction the last round's relief leaves uncovered, and the return at it. It changes
         * nothing where that is the last round's deduction, or where the room jumps between the last two rounds, a
         * lower deduction coming back ({@code jumped}).
         */
        private FixedPoint.Round<Rounds> round(Bracket last) {
            Money next = uncovered(last.creditable(), last.atHigh());
            if (!next.isGreaterThan(last.high()) && jumps(income, last.atLow(), last.atHigh())) {
                return FixedPoint.Round.of(
                        Rounds.builder().last(last).jumped(true).build(), Money.ZERO);
            }
            Money changed = next.minus(last.high());
            if (changed.abs().isLessThan(FOREIGN_TAX_CONVERGED)) {
                return FixedPoint.Round.of(
                        Rounds.builder().last(last).jumped(false).build(), Money.ZERO);
            }
            var bracket = last.toBuilder()
                    .low(last.high())
                    .atLow(last.atHigh())
                    .high(next)
                    .atHigh(atDeduction(next))
                    .build();
            return FixedPoint.Round.of(
                    Rounds.builder().last(bracket).jumped(false).build(), changed);
        }

        /**
         * The deduction between the bracket's at which the return's income equals the spouse's as filed, where it is
         * covered: the boundary of the order, where the province's answer at equality applies, so the least the room
         * covers past the change of order. Found by bracketed Illinois over whole cents ({@link Root#reaching}). None
         * where the bracket doesn't straddle it, or where line rounding leaves no cent at exact equality.
         */
        private Optional<Money> atEqualIncomes(Bracket bracket) {
            Money spouse = income.claims().provincialDependants().spouseIncome();
            if (spouse == null) {
                return Optional.empty();
            }
            Money low = bracket.low();
            Money high = bracket.high();
            Money overAtLow = bracket.atLow().netIncome().minus(spouse);
            Money overAtHigh = bracket.atHigh().netIncome().minus(spouse);
            if (overAtHigh.compareTo(Money.ZERO) == 0) {
                return covered(bracket, high, bracket.atHigh());
            }
            if (!overAtLow.isPositive() || overAtHigh.isPositive()) {
                return Optional.empty();
            }
            var evaluated = new HashMap<Money, PersonalTax>();
            evaluated.put(low, bracket.atLow());
            evaluated.put(high, bracket.atHigh());
            var solved = Root.reaching(
                    d -> evaluated
                            .computeIfAbsent(d, this::atDeduction)
                            .netIncome()
                            .toWorking(),
                    spouse.toWorking(),
                    low,
                    high,
                    Root.Side.NEAREST,
                    EQUAL_INCOME_ROUNDS);
            var found = evaluated.get(solved.value());
            if (found != null && found.netIncome().compareTo(spouse) == 0) {
                return covered(bracket, solved.value(), found);
            }
            // The lines written to the cent (the OAS recovery's among them) can leave no deduction at which the
            // incomes are equal: the least deduction the room covers between the rounds stands.
            return Optional.empty();
        }

        /**
         * The least deduction the room covers with the low round's dependants, below the jump: the rounds alternate
         * about the least deduction where the room rises with it, so one can land past the jump with a consistent
         * deduction left below it. On that side the room moves smoothly, so what it covers is a range up to the jump,
         * found by halving.
         */
        private Optional<Money> leastBeforeTheJump(Bracket bracket) {
            var evaluated = new HashMap<Money, PersonalTax>();
            evaluated.put(bracket.low(), bracket.atLow());
            Money low = Threshold.greatest(
                            bracket.low(),
                            bracket.high().minus(FOREIGN_TAX_CONVERGED).max(bracket.low()),
                            middle -> {
                                var tax = atDeduction(middle);
                                evaluated.put(middle, tax);
                                return !jumps(income, bracket.atLow(), tax);
                            },
                            Threshold.EVERY_HALVING)
                    .value();
            // The greatest is the last probe that held, or the bracket's low where none did.
            var atLast = requireNonNull(evaluated.get(low));
            if (uncovered(bracket.creditable(), atLast).isGreaterThan(low)) {
                return Optional.empty();
            }
            return Optional.of(leastCovered(bracket.low(), low));
        }

        /** The least deduction between {@code low} and {@code high}, in whole cents, that the credits' room covers. */
        private Money leastCovered(Money low, Money high) {
            Money lo = low.roundedTo(Money.CENT, RoundingMode.FLOOR);
            Money hi = high.roundedTo(Money.CENT, RoundingMode.CEILING).min(creditable);
            if (hi.isLessThan(lo)) {
                return hi;
            }
            return Threshold.least(
                            lo,
                            hi,
                            claim -> !uncovered(creditable, atDeduction(claim)).isGreaterThan(claim),
                            FOREIGN_TAX_ROUNDS)
                    .value();
        }
    }

    /** The last two rounds ({@code high} the last's deduction), and whether the room jumped between them. */
    @Builder(toBuilder = true)
    private record Rounds(Bracket last, boolean jumped) {}

    /** Whether the province counts other dependants on one round's return than on the other's. */
    private static boolean countsOthers(TaxpayerIncome income, PersonalTax one, PersonalTax other) {
        var dependants = income.claims().provincialDependants();
        return !dependants.at(one.netIncome()).equals(dependants.at(other.netIncome()));
    }

    /**
     * Whether a round's return reads its room differently from the other's: the province counting other dependants on
     * it, or the minimum tax applying to one and not the other (the federal part of the room then the special foreign
     * tax credit, {@link PersonalTax#foreignTaxRelief}), either a jump in the room.
     */
    private static boolean jumps(TaxpayerIncome income, PersonalTax one, PersonalTax other) {
        return countsOthers(income, one, other) || one.minimumTaxApplies() != other.minimumTaxApplies();
    }

    /** What the relief on the return leaves of the creditable foreign tax, to deduct. */
    private static Money uncovered(Money creditable, PersonalTax tax) {
        // The credits take a U.S. state's tax on the U.S. social security benefits too (T2209 line 43100 holds both),
        // which no deduction can take: what they leave of all of it is deducted, up to the tax on the foreign income.
        var t2209 = tax.t2209();
        Money credited = t2209 == null ? creditable : t2209.nonBusinessForeignTaxPaid();
        return credited.minus(tax.foreignTaxRelief()).atLeastZero().min(creditable);
    }

    /**
     * The last two rounds' deductions and returns; where the dependants the province counts change between them,
     * {@code low} a deduction the credits' room doesn't cover (its round deducted less than the next), {@code high} one
     * it does.
     */
    @Builder(toBuilder = true)
    private record Bracket(Money creditable, Money low, PersonalTax atLow, Money high, PersonalTax atHigh) {}

    /** The deduction, where the credits' room covers the rest there. */
    private static Optional<Money> covered(Bracket bracket, Money deducted, PersonalTax tax) {
        return uncovered(bracket.creditable(), tax).isGreaterThan(deducted) ? Optional.empty() : Optional.of(deducted);
    }
}
