package com.jagsits.financial.common;

import java.time.LocalDate;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class NonCapitalLossPeriodTest implements WithAssertions {

    @Test
    void expiresPre2006AndPastTwentyTaxationYears() {
        assertThat(NonCapitalLossPeriod.YEARS).isEqualTo(20);
        assertThat(NonCapitalLossPeriod.TWENTY_YEARS_FROM).isEqualTo(Year.of(2006));

        // 2005 loss: pre-2006 transitional rule -> expired even if yearsBack <= 20
        assertThat(NonCapitalLossPeriod.expired(Year.of(2005), 10)).isTrue();
        assertThat(NonCapitalLossPeriod.expired(LocalDate.parse("2005-12-31"), 15))
                .isTrue();

        // 2006 loss: valid at 20 taxation years back, expired at 21
        assertThat(NonCapitalLossPeriod.expired(Year.of(2006), 20)).isFalse();
        assertThat(NonCapitalLossPeriod.expired(Year.of(2006), 21)).isTrue();
        assertThat(NonCapitalLossPeriod.expired(LocalDate.parse("2006-06-30"), 20))
                .isFalse();
        assertThat(NonCapitalLossPeriod.expired(LocalDate.parse("2006-06-30"), 21))
                .isTrue();
    }
}
