package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.personal.registered.RrspTestUtils.RULES;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The money purchase limit past the published years, from s. 147.1(1) (o)(i)'s product before rounding: 2027's is
 * $22,000 × AW(2027) / AW(2009), the wage measure's means over July 2025 to June 2026 ($1,322.9325) and July 2007 to
 * June 2008 ($799.708333), so $36,393.91, which rounds to the published $36,390 (2028's RRSP dollar limit).
 */
class MoneyPurchaseLimitTest implements WithAssertions {

    @Test
    void theLastPublishedYearsProductRoundsToItsLimit() {
        var published = RULES.moneyPurchaseLimits().published().forYear(Year.of(2027));

        assertThat(published.unrounded().toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .isEqualTo(Money.of("36393.91"));
        assertThat(published.indexed(Factor.ONE).limit()).isEqualTo(Money.of(36390));
    }

    /**
     * The wage index's growth in a year grows that year's money purchase limit, the next year's dollar limit (the
     * YMPE's convention): at 3.5% wages but none in 2028, 2028's limit (2029's dollar limit) is 2027's $36,393.91
     * rounded, $36,390; 2029's (2030's) $36,393.91 × 1.035 = $37,667.70, $37,670 (the published $36,390 × 1.035,
     * $37,663.65, would round to $37,660).
     */
    @Test
    void aProjectedYearGrowsTheProductBeforeRoundingWithItsOwnYearsWages() {
        var wages = InflationIndex.of(Year.of(2028), Rate.of("0.035"), Map.of(Year.of(2028), Rate.ZERO));

        assertThat(RULES.dollarLimit(Year.of(2029), wages)).isEqualTo(Money.of(36390));
        assertThat(RULES.dollarLimit(Year.of(2030), wages)).isEqualTo(Money.of(37670));
    }

    /**
     * s. 147.1(1) "money purchase limit" (o)(ii): never less than the year before's. Wages falling 5% a year would take
     * 2028's product to $36,393.91 × 0.95 = $34,574.21 ($34,570) and 2029's lower still; each stays at 2027's $36,390.
     */
    @Test
    void aYearOfFallingWagesKeepsTheYearBeforesLimit() {
        var wages = InflationIndex.of(Year.of(2028), Rate.of("-0.05"));

        assertThat(RULES.dollarLimit(Year.of(2029), wages)).isEqualTo(Money.of(36390));
        assertThat(RULES.dollarLimit(Year.of(2030), wages)).isEqualTo(Money.of(36390));
    }
}
