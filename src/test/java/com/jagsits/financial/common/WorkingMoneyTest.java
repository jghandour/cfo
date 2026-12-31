package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class WorkingMoneyTest implements WithAssertions {

    @Test
    void aWorkingFigureStaysUnroundedUntilItsLine() {
        var perPay = Money.of("67.29").toWorking();
        var annual = perPay.times(52L);
        assertThat(annual.dividedBy(3L).amount()).isEqualByComparingTo("1166.36");
        assertThat(perPay.times(Rate.of("0.505")).amount()).isEqualByComparingTo("33.98145");
        assertThat(perPay.times(Rate.of("0.505")).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .isEqualTo(Money.of("33.98"));
        assertThat(perPay.times(Rate.of("0.505")).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP))
                .isEqualTo(Money.of(34));
        assertThat(Money.of(10).toWorking().dividedBy(3L).toMoney(Precision.CENTS, RoundingMode.CEILING))
                .isEqualTo(Money.of("3.34"));
    }

    @Test
    void moneyCrossesBothWaysWithItsAmount() {
        var amount = Money.of("1234.56");
        assertThat(amount.toWorking().toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .isEqualTo(amount);
        assertThat(amount.toWorking().plus(Money.of("0.01").toWorking()).amount())
                .isEqualByComparingTo("1234.57");
    }

    @Test
    void aWorkingFigureIsNeverWritten() {
        var figure = Money.of(1).toWorking();
        assertThatThrownBy(() -> Json.mapper().writeValueAsString(figure)).hasMessageContaining("never written");
    }

    @Test
    void timesBigDecimalMatchesExactRoundingAcrossScales() {
        var amounts = new WorkingMoney[] {
            WorkingMoney.ZERO,
            Money.of("1234.56").toWorking(),
            Money.of("-1234.56").toWorking(),
            WorkingMoney.of(new BigDecimal("123.4567890123")),
            Money.of("999999999.99").toWorking(),
        };
        var factors = new BigDecimal[] {
            BigDecimal.ZERO,
            BigDecimal.ONE,
            new BigDecimal("0.5"),
            new BigDecimal("0.1234567890123456"),
            new BigDecimal("0.0001234567890123456"),
            new BigDecimal("0.000000012345678901234567"),
            new BigDecimal("-0.00005555555555555555"),
            new BigDecimal("1.5E-25"),
            new BigDecimal("12345678901234567890.123456789"),
        };
        for (var amount : amounts) {
            for (var factor : factors) {
                var expected = WorkingMoney.of(amount.amount().multiply(factor));
                assertThat(amount.times(factor))
                        .as("%s * %s", amount.amount(), factor)
                        .isEqualTo(expected);
            }
        }
    }
}
