package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.IndexedByYear;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Line 34000 short of the gifts allowable: the least cent whose credit, as Schedule 9's lines write it, takes the room.
 */
class Schedule9Test implements WithAssertions {

    private static final Money NET_INCOME = Money.of(1_000_000);
    private static final Money ALLOWABLE = Money.of(10_000);

    private final IndexedByYear<TaxTables.Federal> federalTaxTables = PersonalTaxEngineTestUtils.federalTables();

    /**
     * On 2025's tables, taxable income $1,000 past the top bracket's threshold: a room the cent below the exact
     * claim's ceiling already takes.
     */
    @ParameterizedTest(name = "room {0}")
    @CsvSource({"400.00, 1341.37"})
    void leastCentWhoseWrittenCreditTakesTheRoom(String room, String expected) {
        var federal = federalTaxTables.published().forYear(Year.of(2025));
        Money taxableIncome = federal.getBrackets().getLast().getFrom().plus(Money.of(1_000));
        Money claim = Schedule9.claimed(federal, ALLOWABLE, Money.of(room), taxableIncome);

        assertThat(claim).isEqualByComparingTo(Money.of(expected));
        assertThat(written(federal, claim, taxableIncome)).isGreaterThanOrEqualTo(Money.of(room));
        assertThat(written(federal, claim.minus(Money.CENT), taxableIncome)).isLessThan(Money.of(room));
    }

    private static Money written(TaxTables.Federal federal, Money claim, Money taxableIncome) {
        return Schedule9.lines(federal, claim, taxableIncome, NET_INCOME, false).credit();
    }
}
