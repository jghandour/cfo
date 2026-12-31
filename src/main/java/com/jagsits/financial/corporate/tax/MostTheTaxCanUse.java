package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.ReadsTheAmount;
import com.jagsits.financial.common.solver.Choice;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.LongStream;
import org.jspecify.annotations.Nullable;

/**
 * Line 632's {@code MOST_THE_TAX_CAN_USE} (docs/model/corporate-tax.md, Conventions): the largest whole-dollar claim c
 * up to column 1I that its own filing writes as claimed and whose room covers it, room(c) ≥ c, the room being page 8's
 * amount K less every deduction of M but line 632 ({@link ElectingCorporateTaxCalculator#roomFor}). A claim below the
 * credit worked without line 604 lowers line 405 (s. 125(1)(b)(i)), which moves lines 430, 604 and 638, so g(c) =
 * room(c) − c is piecewise linear in c but for the dollar lines' rounding; where it rises with c (line 405
 * binding with line 604's I, about 6 cents a dollar), the claims that fit are scattered and no bisection finds the
 * largest.
 *
 * <p>The search, from the filing claiming 1I (which didn't fit): g's legs break where line 405 reaches the figure at
 * which one of the least or the floor it drives switches (line 430's least, line 604's I, line 638's H at nil), each a
 * claim worked in closed form from that filing's figures; in each leg from the top, the chord through g's two ends
 * gives where the claims can fit, and a {@link Choice} over those whole dollars, the tie to the larger, keeps the
 * largest that does. The first leg from the top with a fit gives the claim; a claim of nil always fits (the room is nil
 * at least).
 */
final class MostTheTaxCanUse {

    /**
     * What writing to the dollar moves g by, at most, from its leg's exact line, but for line 405's own rounding: on a
     * leg taxable income is fixed, so lines 550, 553 and 608 are, and two of page 8's dollar lines move with line 405
     * (430 and 604 where line 604's I binds, 430 and 638 where the aggregate investment income does), each written half
     * up, within 50 cents of its exact figure.
     */
    private static final BigDecimal DOLLAR_LINES = BigDecimal.ONE;

    private static final BigDecimal HALF = new BigDecimal("0.5");

    private static final MathContext PRECISION = MathContext.DECIMAL64;

    private final Function<Money, CorporateTax> filing;

    private final Map<Long, CorporateTax> filed = new HashMap<>();

    private final long top;

    /** The claim at each break of g's legs, below the top, from the top down. */
    private final List<Long> breaks;

    /**
     * How far a filing's g can be from the chord through the leg's two ends, worked from the lines' own rounding: each
     * filing's g is within e = {@link #DOLLAR_LINES} + 50 cents × the steepest the two lines move with line 405 (line
     * 405 written half up, within 50 cents of its exact figure; lines 430 and 604 together, s, the most either leg's
     * pair moves) of the leg's exact line, the chord through two such filings within e of it too, so any filing within
     * 2e of the chord. A bound on which claims are filed, never on the claim: a claim further below the chord can't fit.
     */
    private final BigDecimal margin;

    /**
     * @param most   the filing claiming column 1I, whose room doesn't cover it
     * @param rates  the year's federal Part I rates
     * @param filing the year filed with the corporation's line 632 claiming the amount given, the rest held
     */
    MostTheTaxCanUse(CorporateTax most, CorporateTaxTables.PartI rates, Function<Money, CorporateTax> filing) {
        this.filing = filing;
        this.top = dollars(most.federal().nonBusinessForeignTaxCredit());
        filed.put(top, most);
        BigDecimal steepest = rates.getSmallBusinessDeductionRate()
                .value()
                .add(BigDecimal.valueOf(rates.getAdditionalRefundableTaxRate().numerator())
                        .divide(
                                BigDecimal.valueOf(
                                        rates.getAdditionalRefundableTaxRate().denominator()),
                                PRECISION));
        this.margin = DOLLAR_LINES.add(steepest.multiply(HALF)).multiply(BigDecimal.TWO);
        this.breaks = breaks(
                most, rates.getRate().value().subtract(rates.getAbatementRate().value()));
    }

    /** Whether the filing writes line 632 as the claim and its room covers it. */
    static boolean fits(CorporateTax tax, Money claim) {
        var federal = tax.federal();
        return federal.nonBusinessForeignTaxCredit().equals(claim)
                && !ElectingCorporateTaxCalculator.roomFor(federal).isLessThan(claim);
    }

    /** The largest claim that fits, from the top leg down; nil, which always fits, where none above it does. */
    Money claim() {
        long hi = top;
        for (long lowerTop : breaks) {
            var fit = largestFitIn(lowerTop + 1, hi);
            if (fit != null) {
                return Money.of(fit);
            }
            hi = lowerTop;
        }
        var fit = largestFitIn(0, hi);
        return Money.of(fit == null ? 0 : fit);
    }

    /**
     * Each claim at which line 405, written {@code round(TI − c ÷ (rate − abatement))} below the credit worked without
     * line 604, first reaches a figure past the 1I filing's where a least or floor it drives switches: the line's own
     * first step (the credit without line 604 binding no more), line 430's least (lines 400 and 428), line 604's I
     * (taxable income less the aggregate investment income) and line 638's H at nil (that, less the personal services
     * business income). At claims up to it, line 405 is at least that figure.
     */
    private List<Long> breaks(CorporateTax most, BigDecimal rate) {
        long taxable = dollars(most.taxableIncome());
        long line405 = dollars(most.smallBusinessDeduction().taxableIncomeLimit());
        long investment = dollars(most.aggregateInvestmentIncome());
        var figures = List.of(
                line405 + 1,
                dollars(most.smallBusinessDeduction()
                        .incomeEligible()
                        .min(most.smallBusinessDeduction().businessLimit().businessLimitAfterAssignment())),
                taxable - investment,
                taxable - investment - dollars(most.federal().personalServicesBusinessIncome()));
        var claims = new TreeSet<Long>(Comparator.reverseOrder());
        for (long figure : figures) {
            if (figure > line405 && figure <= taxable) {
                long claim = BigDecimal.valueOf(taxable - figure)
                        .add(HALF)
                        .multiply(rate)
                        .setScale(0, RoundingMode.FLOOR)
                        .longValueExact();
                if (claim >= 0 && claim < top) {
                    claims.add(claim);
                }
            }
        }
        return new ArrayList<>(claims);
    }

    /**
     * The largest claim in [lo, hi] that fits, or null: the chord through g at the leg's two ends, where it's within the
     * margin of nil or above, the claims that can fit; a {@link Choice} over them down to the first the chord shows
     * must fit.
     */
    private @Nullable Long largestFitIn(long lo, long hi) {
        BigDecimal atHi = g(hi);
        BigDecimal slope =
                lo == hi ? BigDecimal.ZERO : atHi.subtract(g(lo)).divide(BigDecimal.valueOf(hi - lo), PRECISION);
        long from;
        long to;
        if (slope.signum() == 0) {
            if (atHi.compareTo(margin.negate()) < 0) {
                return null;
            }
            from = hi;
            to = atHi.compareTo(margin) >= 0 ? hi : lo;
        } else {
            // The chord's claims at which it's the margin below nil and above it.
            long mayFit = crossing(hi, atHi, slope, margin.negate());
            long mustFit = crossing(hi, atHi, slope, margin);
            if (slope.signum() > 0) {
                // Rising with the claim: from the top down to where it's the margin below nil.
                if (mayFit > hi) {
                    return null;
                }
                from = hi;
                to = Math.max(lo, mustFit <= hi ? hi : mayFit);
            } else {
                // Falling with the claim: from where it's the margin below nil down to where it's the margin above.
                if (mayFit < lo) {
                    return null;
                }
                from = Math.min(hi, mayFit);
                to = Math.max(lo, mustFit);
            }
        }
        var tried = LongStream.rangeClosed(Math.min(to, from), from).boxed().toList();
        long best = Choice.best(tried, c -> !fits(file(c), Money.of(c)), Comparator.<Long>reverseOrder())
                .value();
        return fits(file(best), Money.of(best)) ? best : null;
    }

    /**
     * The whole claim at which the chord reaches {@code level}: for a chord rising with the claim the least at or past
     * it, else the largest at or before it.
     */
    private static long crossing(long hi, BigDecimal atHi, BigDecimal slope, BigDecimal level) {
        BigDecimal at = BigDecimal.valueOf(hi).add(level.subtract(atHi).divide(slope, PRECISION));
        return at.setScale(0, slope.signum() > 0 ? RoundingMode.CEILING : RoundingMode.FLOOR)
                .longValueExact();
    }

    /** The room claim c's own filing leaves less c. */
    @ReadsTheAmount("a search variable: the room left at c, a plain BigDecimal for the root search")
    private BigDecimal g(long c) {
        return ElectingCorporateTaxCalculator.roomFor(file(c).federal())
                .amount()
                .subtract(BigDecimal.valueOf(c));
    }

    private CorporateTax file(long c) {
        return filed.computeIfAbsent(c, claim -> filing.apply(Money.of(claim)));
    }

    private static long dollars(Money amount) {
        return amount.wholeSteps(Money.DOLLAR, RoundingMode.FLOOR);
    }
}
