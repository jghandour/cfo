package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;

/** Schedule 2's Parts 1 and 2: charitable donations (ITA s. 110.1(1)(a)). */
public final class Schedule2 {

    private Schedule2() {}

    /**
     * Schedule 2's lines.
     *
     * @param carriedForward line 280 by the year each gift was made, for the next year (1 is this one)
     */
    @Form("SCHEDULE_2")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("1A") BigDecimal openingBalance,
            @Line("239") BigDecimal expired,
            @Line("240") BigDecimal beginningBalance,
            @Line("210") BigDecimal currentYear,
            @Line("1D") BigDecimal available,
            @Line("2A") BigDecimal netIncomeLimit,
            @Line("2H") BigDecimal maximumDeduction,
            @Line("260") BigDecimal applied,
            @Line("280") BigDecimal closingBalance,
            List<CorporateTaxCase.ByYear> carriedForward) {

        public Lines {
            requireNonNull(openingBalance);
            requireNonNull(expired);
            requireNonNull(beginningBalance);
            requireNonNull(currentYear);
            requireNonNull(available);
            requireNonNull(netIncomeLimit);
            requireNonNull(maximumDeduction);
            requireNonNull(applied);
            requireNonNull(closingBalance);
            carriedForward = List.copyOf(carriedForward);
        }
    }

    /**
     * The gifts applied are taken oldest first: s. 110.1(1)(a) lets the corporation claim any of them, and the oldest
     * expire first (the model's convention, as Schedule 4 orders losses).
     */
    public static Lines of(CorporateTaxCase c, Schedule1.Lines schedule1, TaxableIncome.Lines taxableIncome) {
        var pool = c.gifts().carriedForward();
        BigDecimal beginning = beginningBalance(c);
        BigDecimal currentYear = Amounts.line(c.statements().donations());
        BigDecimal available = beginning.add(currentYear);
        BigDecimal applied = taxableIncome.charitableDonations();
        var unexpired = new ArrayList<>(Vintages.within(pool, CorporateTaxLaw.GIFT_YEARS));
        unexpired.add(CorporateTaxCase.ByYear.builder()
                .yearsBefore(0)
                .amount(currentYear)
                .build());
        return Lines.builder()
                .openingBalance(Amounts.line(Vintages.total(pool)))
                .expired(Amounts.line(Vintages.total(Vintages.after(pool, CorporateTaxLaw.GIFT_YEARS))))
                .beginningBalance(beginning)
                .currentYear(currentYear)
                .available(available)
                .netIncomeLimit(netIncomeLimit(schedule1))
                .maximumDeduction(maximumDeduction(c, schedule1))
                .applied(applied)
                .closingBalance(available.subtract(applied))
                .carriedForward(Vintages.nextYear(Vintages.take(unexpired, applied)))
                .build();
    }

    /** Line 2H: the least of the lines written above it. */
    public static BigDecimal maximumDeduction(CorporateTaxCase c, Schedule1.Lines schedule1) {
        return Amounts.least(
                beginningBalance(c).add(Amounts.line(c.statements().donations())),
                netIncomeLimit(schedule1),
                schedule1.income());
    }

    /** Line 240. */
    private static BigDecimal beginningBalance(CorporateTaxCase c) {
        return Amounts.line(Vintages.total(Vintages.within(c.gifts().carriedForward(), CorporateTaxLaw.GIFT_YEARS)));
    }

    /** Line 2A: s. 110.1(1)(a)'s 0.75A, with no gift of property for B to D. */
    private static BigDecimal netIncomeLimit(Schedule1.Lines schedule1) {
        return Amounts.line(Amounts.times(schedule1.income(), CorporateTaxLaw.GIFTS_INCOME_SHARE));
    }
}
