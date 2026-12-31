package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.common.Money.MC;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.AbstractMoney;
import com.jagsits.financial.common.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.function.Function;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * When a pension started later has paid as much in total as one started earlier: month by month, both totals, until
 * the later one catches up. Amounts are before tax; a stream pays nothing before it starts.
 *
 * @param real    the pensions grow with inflation, so their real amounts stay level
 * @param nominal in each year's dollars
 */
@With
@Builder(toBuilder = true)
public record BreakEven(@Nullable Point real, @Nullable Point nominal) {
    @With
    @Builder(toBuilder = true)
    public record Point(BigDecimal age, YearMonth date) {

        public Point {
            requireNonNull(age);
            requireNonNull(date);
        }
    }

    /**
     * The first month in which the later stream's total reaches the earlier one's, scanning to the month of `lastAge`;
     * null if it never does.
     *
     * @param earlier the monthly payment of the earlier start in a month (zero before it starts)
     * @param later   the same for the later start
     */
    public static @Nullable Point find(
            LocalDate birthDate,
            YearMonth from,
            int lastAge,
            Function<YearMonth, Money> earlier,
            Function<YearMonth, Money> later) {
        return find(birthDate, from, lastAge, Money.ZERO, earlier, later);
    }

    /** The same over working figures: streams a planner compares unrounded (a pension's real amount). */
    public static <T extends AbstractMoney<T>> @Nullable Point find(
            LocalDate birthDate,
            YearMonth from,
            int lastAge,
            T zero,
            Function<YearMonth, T> earlier,
            Function<YearMonth, T> later) {
        YearMonth birth = YearMonth.from(birthDate);
        YearMonth until = birth.plusYears(lastAge);
        T earlierTotal = zero;
        T laterTotal = zero;
        for (YearMonth month = from; !month.isAfter(until); month = month.plusMonths(1)) {
            earlierTotal = earlierTotal.plus(earlier.apply(month));
            laterTotal = laterTotal.plus(later.apply(month));
            if (laterTotal.isPositive() && !laterTotal.isLessThan(earlierTotal)) {
                long months = ChronoUnit.MONTHS.between(birth, month) + 1;
                return Point.builder()
                        .age(BigDecimal.valueOf(months).divide(BigDecimal.valueOf(12), MC))
                        .date(month)
                        .build();
            }
        }
        return null;
    }
}
