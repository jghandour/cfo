package com.jagsits.financial.planning.household.projector;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.DividendCapacity;
import com.jagsits.financial.planning.household.funding.CorporateFunding;
import com.jagsits.financial.planning.household.funding.ShareholderLoan;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A shareholder loan of a corporation whose taxation year ends June 30, in the household's 2027 (not run, the figures
 * by hand). HoldCo's ledger owed Alex $40,000 as its year from July 1, 2026 began and $32,000 as its year from July 1,
 * 2027 began (the funding's, each known once its close has run); it can repay $25,000 on its loans in the first, the
 * household's 2026 repayments and every SCHEDULED one already off it, and $50,000 in the second. The household's 2026
 * repaid $1,000 on March 1 (the taxation year before, in the ledger since June 30, 2026), lent $2,000 on September 15
 * and repaid $6,000 on October 1; its 2027 draws $4,000 on February 1.
 */
class LoanRoomTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final AccountId LOAN = AccountId.of("holdco-loan-alex");
    private static final PersonId ALEX = PersonId.of("alex");
    private static final MonthDay JUNE_30 = MonthDay.parse("--06-30");
    private static final LocalDate YEAR_END = LocalDate.parse("2027-06-30");
    private static final LocalDate FEBRUARY_1 = LocalDate.parse("2027-02-01");

    private final ShareholderLoan loan = ShareholderLoan.builder()
            .corporationId(HOLDCO)
            .loanAccountId(LOAN)
            .shareholderId(ALEX)
            .drawn(true)
            .build();

    private final CorporateFunding funding = new CorporateFunding() {
        @Override
        public TaxYear taxYearOf(CorporationId corporationId, LocalDate day) {
            return TaxYear.containing(day, JUNE_30);
        }

        @Override
        public DividendCapacity capacity(CorporationId corporationId, LocalDate day) {
            return DividendCapacity.NONE;
        }

        @Override
        public Money loanOwedIn(CorporationId corporationId, AccountId loanAccountId, LocalDate day) {
            return day.isAfter(YEAR_END) ? Money.of(32_000) : Money.of(40_000);
        }

        @Override
        public Money loanRepayable(CorporationId corporationId, LocalDate day) {
            return day.isAfter(YEAR_END) ? Money.of(50_000) : Money.of(25_000);
        }
    };

    private final EarlierDraws earlier = EarlierDraws.NONE.toBuilder()
            .loans(Map.of(
                    LOAN,
                    EarlierDraws.LoanMoves.builder()
                            .lent(new TreeMap<>(Map.of(LocalDate.parse("2026-09-15"), Money.of(2_000))))
                            .repaid(new TreeMap<>(Map.of(
                                    LocalDate.parse("2026-03-01"),
                                    Money.of(1_000),
                                    LocalDate.parse("2026-10-01"),
                                    Money.of(6_000))))
                            .notRepaid(new TreeMap<>(Map.of(LocalDate.parse("2026-11-20"), Money.of(3_000))))
                            .build()))
            .build();

    /**
     * As 2027 starts the loan owes $40,000 + $2,000 lent - $6,000 repaid = $36,000 (March 2026's $1,000 is in the
     * ledger). On March 1, 2027, in the taxation year ending June 30, 2027: $40,000 - $6,000 - $4,000 = $30,000 left of
     * its opening ledger (September's $2,000 is posted at the close), and HoldCo can still repay $25,000 - $4,000 =
     * $21,000. On August 1, 2027, in the next taxation year: the new ledger's $32,000, nothing of February's off it
     * again, and the new year's $50,000.
     */
    @Test
    void aLoanOwesAndCanBeRepaidByItsCorporationsTaxationYear() {
        var room = LoanRoom.byTaxationYear(loan, funding, books(), earlier, LocalDate.parse("2027-01-01"));

        assertThat(room.owedAtYearStart()).isEqualTo(Money.of(36_000));
        var march1 = LocalDate.parse("2027-03-01");
        assertThat(room.owedLeft(march1)).isEqualTo(Money.of(30_000));
        assertThat(room.repayableLeft(march1)).isEqualTo(Money.of(21_000));
        var august1 = LocalDate.parse("2027-08-01");
        assertThat(room.owedLeft(august1)).isEqualTo(Money.of(32_000));
        assertThat(room.repayableLeft(august1)).isEqualTo(Money.of(50_000));
    }

    /**
     * The household's 2026 asked $3,000 of the loan on November 20 that HoldCo couldn't repay, in its year ending June
     * 30, 2027: what that year couldn't repay is counted from July 1, 2026, that $3,000 before 2027's own; the year
     * from July 1, 2027 starts from none.
     */
    @Test
    void whatALoanCouldNotRepayIsCountedByItsCorporationsTaxationYear() {
        var room = LoanRoom.byTaxationYear(loan, funding, books(), earlier, LocalDate.parse("2027-01-01"));

        var march1 = LocalDate.parse("2027-03-01");
        assertThat(room.began(march1)).isEqualTo(LocalDate.parse("2026-07-01"));
        assertThat(room.notRepaidBefore(march1)).isEqualTo(Money.of(3_000));
        var august1 = LocalDate.parse("2027-08-01");
        assertThat(room.began(august1)).isEqualTo(LocalDate.parse("2027-07-01"));
        assertThat(room.notRepaidBefore(august1)).isEqualTo(Money.ZERO);
    }

    /** The household's 2027 books: $4,000 drawn on the loan on February 1. */
    private static AccountMoves books() {
        var booked = mock(BookedFlows.class);
        when(booked.loanRepaidByDate(LOAN)).thenReturn(new TreeMap<>(Map.of(FEBRUARY_1, Money.of(4_000))));
        when(booked.loanRepayments())
                .thenReturn(List.of(HouseholdFlow.LoanRepayment.builder()
                        .date(FEBRUARY_1)
                        .amount(Money.of(4_000))
                        .payerId(HOLDCO)
                        .loanAccountId(LOAN)
                        .shareholderId(ALEX)
                        .origin(FlowOrigin.STRATEGY)
                        .build()));
        var books = mock(AccountMoves.class);
        when(books.booked()).thenReturn(booked);
        return books;
    }
}
