package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The amounts of a projected year: ITA s. 117.1(1) and (3), and the Taxation Act, 2007 s. 23(2) and (3), each year's
 * amount the last year's before its rounding times one plus the year's factor, the factor to the thousandth and the
 * amount to the dollar, a half to the higher of each. The plan's inflation for each projected year is its factor
 * (docs/testing.md, Reference models: years).
 *
 * <p>Published years' amounts are read directly from the stored JSON reference data ({@link PersonalReferenceData}); a
 * projected year starts from the latest stored year's {@code unrounded} amount before rounding.
 */
public final class Indexation {

    /** Half a thousandth, so that a half rounds to the higher thousandth, a negative factor's too. */
    private static final BigDecimal HALF_THOUSANDTH = new BigDecimal("0.0005");

    /**
     * What the last published year's amount is worth in a projected year, by the year, the last published year, the
     * plan's inflation and the amount: worked once.
     */
    private static final Map<Projection, BigDecimal> PROJECTED = new ConcurrentHashMap<>();

    private static final int MOST_REMEMBERED = 50_000;

    private record Projection(
            int year,
            int lastPublished,
            BigDecimal inflation,
            Map<Integer, BigDecimal> byYear,
            BigDecimal lastPublishedUnrounded) {}

    private Indexation() {}

    /**
     * Projects {@code lastPublishedUnrounded} (the amount before rounding in {@code lastPublished}) to {@code
     * c.year()}, rounded to the nearest dollar half-up.
     */
    public static BigDecimal projected(PersonalTaxCase c, BigDecimal lastPublishedUnrounded, int lastPublished) {
        if (PROJECTED.size() > MOST_REMEMBERED) {
            PROJECTED.clear();
        }
        var key = new Projection(c.year(), lastPublished, c.inflation(), c.inflationByYear(), lastPublishedUnrounded);
        var known = PROJECTED.get(key);
        if (known == null) {
            known = worked(c, lastPublishedUnrounded, lastPublished);
            PROJECTED.put(key, known);
        }
        return known;
    }

    private static BigDecimal worked(PersonalTaxCase c, BigDecimal lastPublishedUnrounded, int lastPublished) {
        BigDecimal amount = lastPublishedUnrounded;
        for (int year = lastPublished + 1; year <= c.year(); year++) {
            amount = amount.add(amount.multiply(factor(c.inflationIn(year))));
        }
        return amount.setScale(0, RoundingMode.HALF_UP);
    }

    /**
     * s. 117.1(1)(b)(ii)'s (A/B) - 1 for the year, and s. 23(2)'s B/C - 1: the CPI to the September 30 before the
     * year over the twelve months before; the plan's rate for the year stands for it.
     */
    private static BigDecimal factor(BigDecimal rate) {
        return rate.add(HALF_THOUSANDTH).setScale(3, RoundingMode.FLOOR);
    }
}
