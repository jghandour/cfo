package com.jagsits.financial.planning.common;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A yearly figure shared over the year's pays by the running total (docs/model/conventions.md, Splitting an amount at
 * the cent): each pay the figure's share through it at the cent, half up, less the pays before, so the year pays it
 * exactly and no pay is negative. The cases are worked by hand.
 */
class YearlyAmountRuleTest implements WithAssertions {

    private static final Year YEAR = Year.of(2027);

    private static AmountRule.Yearly yearly(String figure) {
        return AmountRule.Yearly.builder()
                .yearly(_ -> Money.of(figure))
                .read(_ -> TablesUsed.NONE)
                .build();
    }

    private void pays(String figure, String... each) {
        var rule = yearly(figure);
        int count = each.length;
        var sum = Money.ZERO;
        for (int k = 1; k <= count; k++) {
            assertThat(rule.payment(YEAR, k, count)).as("pay %s", k).isEqualTo(Money.of(each[k - 1]));
            sum = sum.plus(rule.payment(YEAR, k, count));
        }
        assertThat(sum).isEqualTo(Money.of(figure));
    }

    /**
     * $74,600 / 12 = $6,216.6667 a pay: through the first $6,216.67, the second $12,433.33, the third $18,650.00, so
     * the pays run $6,216.67, $6,216.66, $6,216.67, each three pays $18,650.00.
     */
    @Test
    void aSalaryOverTwelvePays() {
        pays(
                "74600", "6216.67", "6216.66", "6216.67", "6216.67", "6216.66", "6216.67", "6216.67", "6216.66",
                "6216.67", "6216.67", "6216.66", "6216.67");
    }

    /**
     * $74,600 / 6 = $12,433.3333: through each pay $12,433.33, $24,866.67, $37,300.00, $49,733.33, $62,166.67 and
     * $74,600.00.
     */
    @Test
    void aSalaryOverSixPays() {
        pays("74600", "12433.33", "12433.34", "12433.33", "12433.33", "12433.34", "12433.33");
    }

    /** One pay is the figure. */
    @Test
    void aSinglePay() {
        pays("1234.57", "1234.57");
    }

    /**
     * $0.10 over 12: through each pay $0.0083, $0.0167, $0.025 (half up $0.03), $0.0333, ... at the cent $0.01, $0.02,
     * $0.03, $0.03, $0.04, $0.05, $0.06, $0.07, $0.08, $0.08, $0.09, $0.10: no pay negative.
     */
    @Test
    void aTinyFigureNeverPaysNegative() {
        pays("0.10", "0.01", "0.01", "0.01", "0.00", "0.01", "0.01", "0.01", "0.01", "0.01", "0.00", "0.01", "0.01");
    }
}
