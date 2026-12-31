package com.jagsits.financial.planning.common;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.Years;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

public sealed interface Market permits ConstantMarket, PathMarket {

    InflationIndex prices();

    InflationIndex wages();

    InflationIndex shelter();

    /** The plan's indexed amounts follow prices. */
    InflationIndex indexation();

    Factor growth(Rate expected, LocalDate from, LocalDate to);

    /**
     * What a holding worth {@code value} at the start, expected to grow at {@code expected} a year, accrues its yields
     * on from one date to another: for each year's part of the span, (1+r)^t − 1 over r of what it's worth then at the
     * return r it earns (its time's share t at 0%), so a yield times it is what the span pays, a full year at a
     * constant return its value at the start. Never negative for a positive value: what it earns, not what's expected,
     * is r.
     */
    WorkingMoney yieldBase(Money value, Rate expected, LocalDate from, LocalDate to);

    static WorkingMoney yieldBase(WorkingMoney value, Rate rate, Factor grown, BigDecimal years) {
        return rate.isZero()
                ? value.times(Factor.of(years))
                : value.times(grown).minus(value).dividedBy(rate);
    }

    default Factor interest(Rate rate, LocalDate from, LocalDate to) {
        return compoundedAt(rate, from, to);
    }

    /**
     * Growth over a span, each calendar year's part at that year's rate over that year's own days: a span past January 1
     * is split there, so a year grows by exactly its rate, leap year or not, whichever market dates it.
     */
    static Factor compounded(LocalDate from, LocalDate to, Function<Year, Rate> rateIn) {
        return compounded(from, to, Rate.ZERO, rateIn);
    }

    /** {@link #compounded(LocalDate, LocalDate, Function)} at one rate every year. */
    static Factor compoundedAt(Rate rate, LocalDate from, LocalDate to) {
        return compounded(from, to, rate, null);
    }

    /** {@link #yieldBase(WorkingMoney, Rate, Factor, BigDecimal)} over a span, its years' parts as {@link #compounded} splits it. */
    static WorkingMoney yieldBase(Money value, LocalDate from, LocalDate to, Function<Year, Rate> rateIn) {
        return yieldBase(value, from, to, Rate.ZERO, rateIn);
    }

    /** {@link #yieldBase(Money, LocalDate, LocalDate, Function)} at one rate every year. */
    static WorkingMoney yieldBaseAt(Money value, Rate rate, LocalDate from, LocalDate to) {
        return yieldBase(value, from, to, rate, null);
    }

    /** At {@code rateIn}'s rate for each year, or {@code rate} every year without one (no function made per call). */
    private static Factor compounded(LocalDate from, LocalDate to, Rate rate, @Nullable Function<Year, Rate> rateIn) {
        if (withinItsYear(from, to)) {
            Rate inYear = rateIn == null ? rate : rateIn.apply(Year.of(from.getYear()));
            return inYear.compound(Years.fractionBetween(from, to));
        }
        Factor factor = Factor.ONE;
        for (LocalDate start = from; start.isBefore(to); ) {
            Year year = Year.from(start);
            LocalDate end = partEnd(year, to);
            Rate inYear = rateIn == null ? rate : rateIn.apply(year);
            factor = factor.times(inYear.compound(Years.fractionBetween(start, end)));
            start = end;
        }
        return factor;
    }

    private static WorkingMoney yieldBase(
            Money value, LocalDate from, LocalDate to, Rate rate, @Nullable Function<Year, Rate> rateIn) {
        if (withinItsYear(from, to)) {
            Rate inYear = rateIn == null ? rate : rateIn.apply(Year.of(from.getYear()));
            BigDecimal years = Years.fractionBetween(from, to);
            return yieldBase(value.toWorking(), inYear, inYear.compound(years), years);
        }
        WorkingMoney base = WorkingMoney.ZERO;
        WorkingMoney worth = value.toWorking();
        for (LocalDate start = from; start.isBefore(to); ) {
            Year year = Year.from(start);
            LocalDate end = partEnd(year, to);
            Rate inYear = rateIn == null ? rate : rateIn.apply(year);
            BigDecimal years = Years.fractionBetween(start, end);
            Factor grown = inYear.compound(years);
            base = base.plus(yieldBase(worth, inYear, grown, years));
            worth = worth.times(grown);
            start = end;
        }
        return base;
    }

    /** Whether the span ends in its first year, or on the next January 1: one part, worked out without a split. */
    private static boolean withinItsYear(LocalDate from, LocalDate to) {
        return to.getYear() == from.getYear() || (to.getYear() == from.getYear() + 1 && to.getDayOfYear() == 1);
    }

    /** Where a span's part in a year ends: the next January 1, or the span's end before it. */
    private static LocalDate partEnd(Year year, LocalDate to) {
        LocalDate next = year.plusYears(1).atDay(1);
        return next.isBefore(to) ? next : to;
    }

    static Market constant(Assumptions assumptions, Year base) {
        return ConstantMarket.builder()
                .prices(assumptions.inflationIndex(base))
                .wages(assumptions.wageIndex(base))
                .shelter(InflationIndex.of(base, assumptions.getShelterRate()))
                .indexation(InflationIndex.of(base, assumptions.getIndexationRate()))
                .build();
    }
}
