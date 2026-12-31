package com.jagsits.financial.planning.account;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** What of a shareholder's interest the lending corporation has included by one of its year ends (ITA s. 12(3)). */
class DueFromShareholderAccountTest implements WithAssertions {

    // Interest for 2026 on $100,000 at 5%, paid January 15, 2027.
    private static final DueFromShareholderAccount.InterestPaid FOR_2026 =
            DueFromShareholderAccount.InterestPaid.builder()
                    .year(Year.of(2026))
                    .date(LocalDate.parse("2027-01-15"))
                    .amount(Money.of(5_000))
                    .build();

    @Test
    void aJune30LenderIncludesWhatAccruedToItsYearEnd() {
        // January 1 to June 30, 2026: 31 + 28 + 31 + 30 + 31 + 30 = 181 days of 365; $5,000 x 181 / 365 = $2,479.452...
        assertThat(FOR_2026.includedBy(LocalDate.parse("2026-06-30"))).isEqualTo(Money.of("2479.45"));
        // By June 30, 2027 it's paid (January 15): all of it.
        assertThat(FOR_2026.includedBy(LocalDate.parse("2027-06-30"))).isEqualTo(Money.of(5_000));
        // A year ending before 2026 includes none of it.
        assertThat(FOR_2026.includedBy(LocalDate.parse("2025-06-30"))).isEqualTo(Money.ZERO);
    }

    @Test
    void aDecember31LenderIncludesTheYearsInterestAtItsEnd() {
        assertThat(FOR_2026.includedBy(LocalDate.parse("2026-12-31"))).isEqualTo(Money.of(5_000));
        assertThat(FOR_2026.includedBy(LocalDate.parse("2025-12-31"))).isEqualTo(Money.ZERO);
    }

    @Test
    void theOpeningHoldsWhatTheLastReturnIncludedOfInterestPaidLater() {
        var account = DueFromShareholderAccount.builder()
                .id(AccountId.of("debt"))
                .name("Due from Alex")
                .shareholderId(PersonId.of("p1"))
                .advances(List.of(DueFromShareholderAccount.Advance.builder()
                        .year(Year.of(2025))
                        .amount(Money.of(100_000))
                        .build()))
                .interestPaid(List.of(DueFromShareholderAccount.InterestPaid.builder()
                        .year(Year.of(2025))
                        .date(LocalDate.parse("2026-01-15"))
                        .amount(Money.of(5_000))
                        .build()))
                .build();

        // A June 30 lender's last return (the year ending June 30, 2025) included January to June 2025's: $2,479.45.
        assertThat(account.startingOn(LocalDate.parse("2026-01-01"), LocalDate.parse("2025-06-30"))
                        .openingValue())
                .isEqualTo(Money.of("102479.45"));
        // A December 31 lender's included all of 2025's.
        assertThat(account.startingOn(LocalDate.parse("2026-01-01"), LocalDate.parse("2025-12-31"))
                        .openingValue())
                .isEqualTo(Money.of(105_000));
    }
}
