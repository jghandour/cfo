package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import lombok.Builder;

/**
 * Schedule 23: the business limit before its reductions (ITA s. 125(2), (3), (5); T2 line 410), the agreement's
 * columns for this corporation (nil when it is associated with no other Canadian-controlled private corporation).
 */
public final class Schedule23 {

    private Schedule23() {}

    /**
     * Schedule 23's lines.
     *
     * @param limit         the limit under s. 125(2) or (3) (column 6, or $500,000 unassociated), of which s. 125(3.2)
     *                      assigns
     * @param businessLimit T2 line 410: {@code limit} for the year as the form has it ({@link #onLine410}), in dollars
     */
    @Form("SCHEDULE_23")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("4") BigDecimal limitBeforeAllocation,
            @Line("5") BigDecimal percentage,
            @Line("6") BigDecimal allocated,
            BigDecimal limit,
            BigDecimal businessLimit) {

        public Lines {
            requireNonNull(limitBeforeAllocation);
            requireNonNull(percentage);
            requireNonNull(allocated);
            requireNonNull(limit);
            requireNonNull(businessLimit);
        }
    }

    /** Column 5 is the form's percentage; with no agreement filed, s. 125(2)'s nil. */
    public static Lines of(CorporateTaxCase c) {
        var a = c.association();
        BigDecimal share = a.agreementShare();
        BigDecimal limit;
        Lines.LinesBuilder lines = Lines.builder();
        if (!a.associated()) {
            limit = CorporateTaxLaw.BUSINESS_LIMIT;
            lines.limitBeforeAllocation(BigDecimal.ZERO).percentage(BigDecimal.ZERO);
        } else {
            limit = share == null || a.agreementTotal().compareTo(BigDecimal.ONE) > 0
                    ? BigDecimal.ZERO
                    : Amounts.times(CorporateTaxLaw.BUSINESS_LIMIT, share);
            lines.limitBeforeAllocation(CorporateTaxLaw.BUSINESS_LIMIT)
                    .percentage(share == null ? BigDecimal.ZERO : share.movePointRight(2));
        }
        BigDecimal allocated = Amounts.line(limit);
        BigDecimal underTwoOrThree = a.associated() ? allocated : limit;
        return lines.allocated(a.associated() ? allocated : BigDecimal.ZERO)
                .limit(underTwoOrThree)
                .businessLimit(Amounts.line(onLine410(c, underTwoOrThree)))
                .build();
    }

    /**
     * s. 125(5.1)'s A for the year: the limit under s. 125(2) or (3) for a later year ending in the calendar year the
     * lesser of it and the first such year's ((5)(a)), less what this year assigns ((3.1)), then (b)'s days, unrounded.
     * Reading: (5)(a)'s (i) and (ii), "its business limit determined under subsection 125(3)", are each year's limit
     * before (3.1) reduces it ((3.1) and (3.2) take the limit "under subsection (2), (3) or (4)" as their input, and (5)
     * stands "notwithstanding" (2) to (4) only), so the first year's assignment doesn't reach this one. "Reduced by" has
     * no floor; a limit below nil leaves (5.1) nothing ("the amount, if any"), its formulas nil (s. 257), so nil here.
     */
    public static BigDecimal ofTheYear(CorporateTaxCase c, BigDecimal limit, BigDecimal assigned) {
        BigDecimal lesser = c.association().associated() ? laterYear(c, limit) : limit;
        return shortYear(c, Amounts.excess(lesser, assigned));
    }

    /**
     * Line 410 as the form has it: the limit before any assignment (Schedule 23's note: column 6, the lesser with the
     * first year's column 6 for a later year in the calendar year, by the days).
     */
    static BigDecimal onLine410(CorporateTaxCase c, BigDecimal limit) {
        return shortYear(c, c.association().associated() ? laterYear(c, limit) : limit);
    }

    /**
     * s. 125(5)(a): a later year ending in the calendar year, associated in it and in the first with another
     * corporation, has "the lesser of" its limit under s. 125(3) for the first such year and for this one, "subject
     * to" (b)'s days after it.
     */
    private static BigDecimal laterYear(CorporateTaxCase c, BigDecimal allocated) {
        BigDecimal first = c.association().firstYearBusinessLimit();
        return !c.secondYearInTheCalendarYear() || first == null ? allocated : allocated.min(first);
    }

    /** s. 125(5)(b). */
    private static BigDecimal shortYear(CorporateTaxCase c, BigDecimal limit) {
        long days = CorporateTaxLaw.days(c.taxYearStart(), c.taxYearEnd());
        return days < CorporateTaxLaw.FULL_YEAR_DAYS
                ? Amounts.ratio(limit.multiply(BigDecimal.valueOf(days)), CorporateTaxLaw.DAYS_IN_YEAR)
                : limit;
    }
}
