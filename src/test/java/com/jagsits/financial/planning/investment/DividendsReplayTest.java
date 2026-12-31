package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** A replay resumed from a year's end it kept gives what one from the first day does. */
class DividendsReplayTest implements WithAssertions {

    @Test
    void theSameDaysResumedGiveTheSame() {
        var checkpoints = new DividendsReplay.Checkpoints();
        var days = days(Money.ZERO);

        var first = DividendsReplay.replayed(days, () -> null, checkpoints);
        var again = DividendsReplay.replayed(days, () -> null, checkpoints);

        assertThat(first).isEqualTo(DividendsReplay.replayed(days, () -> null, null));
        assertThat(again).isEqualTo(first);
    }

    @Test
    void aLastYearChangedResumesFromTheYearBefore() {
        var checkpoints = new DividendsReplay.Checkpoints();
        DividendsReplay.replayed(days(Money.ZERO), () -> null, checkpoints);
        var changed = days(Money.of(700));

        assertThat(DividendsReplay.replayed(changed, () -> null, checkpoints))
                .isEqualTo(DividendsReplay.replayed(changed, () -> null, null));
    }

    @Test
    void otherLotsCarriedInAreReplayedAgain() {
        var checkpoints = new DividendsReplay.Checkpoints();
        var days = days(Money.ZERO);
        DividendsReplay.replayed(days, () -> null, checkpoints);
        var carried = carried();

        assertThat(DividendsReplay.replayed(days, () -> carried, checkpoints))
                .isEqualTo(DividendsReplay.replayed(days, () -> carried, null))
                .isNotEqualTo(DividendsReplay.replayed(days, () -> null, null));
    }

    /**
     * Three years of a fund held from before them, bought each month, its dividends each quarter and a sale each fourth month; {@code lastSale}
     * more sold in the last year's last month.
     */
    private static List<DividendsReplay.Day> days(Money lastSale) {
        var days = new ArrayList<DividendsReplay.Day>();
        Money held = Money.of(5_000);
        LocalDate heldOn = LocalDate.parse("2029-12-31");
        for (int year = 2030; year <= 2032; year++) {
            for (int month = 1; month <= 12; month++) {
                var day = LocalDate.of(year, month, 15);
                Money bought = Money.of(1_000);
                Money sold = month % 4 == 0 ? Money.of(1_500) : Money.ZERO;
                if (year == 2032 && month == 12) {
                    sold = sold.plus(lastSale);
                }
                Money after = held.plus(bought).minus(sold);
                days.add(DividendsReplay.Day.builder()
                        .day(day)
                        .heldBefore(held.isPositive() ? heldOn : null)
                        .dividends(month % 3 == 0 ? Money.of(40) : Money.ZERO)
                        .designated(Money.ZERO)
                        .sold(sold)
                        .givenAtCost(Money.ZERO)
                        .bought(bought)
                        .heldAfter(after)
                        .build());
                held = after;
                heldOn = day;
            }
        }
        return List.copyOf(days);
    }

    private static SortedMap<LocalDate, PropertyTrades.Lot> carried() {
        var lots = new TreeMap<LocalDate, PropertyTrades.Lot>();
        lots.put(
                LocalDate.parse("2029-03-01"),
                PropertyTrades.Lot.builder()
                        .part(BigDecimal.ONE)
                        .taxable(WorkingMoney.of(new BigDecimal("250")))
                        .capital(WorkingMoney.ZERO)
                        .build());
        return lots;
    }
}
