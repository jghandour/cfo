package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** A balance sheet worked back from line 690 gives line 690 again (s. 181.2(2), (3)(a), (c), (4)). */
class T2Schedule33BalanceSheetTest implements WithAssertions {

    /** Capital $100,000 less the allowance $30,000 ($20,000 of shares, $10,000 of bonds), loans and advances $15,000. */
    @Test
    void theSheetForATaxableCapitalGivesItBack() {
        var sheet = T2Schedule33.balanceSheetFor(
                Money.of(70_000), Money.of(15_000), Money.of(20_000), Money.of(10_000), Money.ZERO);

        assertThat(sheet.getRetainedEarnings()).isEqualTo(Money.of(85_000));
        assertThat(sheet.getDeficit()).isEqualTo(Money.ZERO);
        assertThat(T2Schedule33.of(sheet).taxableCapitalEmployedInCanada()).isEqualTo(Money.of(70_000));
    }

    /** A capital below what the loans and the allowance's assets make is a deficit (line 122), not negative earnings. */
    @Test
    void aSmallerCapitalIsADeficit() {
        var sheet = T2Schedule33.balanceSheetFor(Money.of(1_000), Money.of(5_000), Money.ZERO, Money.ZERO, Money.ZERO);

        assertThat(sheet.getRetainedEarnings()).isEqualTo(Money.ZERO);
        assertThat(sheet.getDeficit()).isEqualTo(Money.of(4_000));
    }
}
