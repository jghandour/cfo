package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.household.funding.CorporateFunding;
import com.jagsits.financial.planning.household.funding.ShareholderLoan;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;

/**
 * What a shareholder loan still owes and its corporation can still repay on its loans, on a day of the household's
 * year: a loan's ledger is posted at its corporation's year end, and what the corporation pays out in a taxation year
 * is limited to what it had as that year began, so both are the corporation's taxation year's holding the day.
 */
interface LoanRoom {

    /**
     * What the loan owed as the household's year started: its ledger then, with what was lent on it and repaid of it
     * since the ledger was last posted (CorporateAttributionRequest.Loan: an expense paid is lent that day).
     */
    Money owedAtYearStart();

    /** What it still owes on the day of what its ledger held as the taxation year began; never negative. */
    Money owedLeft(LocalDate day);

    /** What the corporation can still repay on its loans in the taxation year holding the day; may be negative. */
    Money repayableLeft(LocalDate day);

    /** The first day of the taxation year holding the day: what the loan couldn't repay is counted from it. */
    LocalDate began(LocalDate day);

    /** What the household's year before asked of it on that taxation year's days that it couldn't repay. */
    Money notRepaidBefore(LocalDate day);

    /**
     * A corporation whose taxation year is the household's: one opening ledger and one repayable amount for the year,
     * less what the year's books repaid.
     *
     * @param owed      what it owed as the year started
     * @param repayable what the corporation can repay on its loans in the year, its SCHEDULED repayments off it
     */
    static LoanRoom ofTheYear(ShareholderLoan loan, Money owed, Money repayable, AccountMoves books) {
        return new OfTheYear(loan, owed, repayable, books);
    }

    /**
     * A corporation whose taxation year ends on another day than the household's: each day's figures are its taxation
     * year's holding the day, asked of the funding on the day (the year's opening ledger and repayable amount are its
     * last close's, which a day after a year end within the household's year has only once that close has run), less
     * the repayments dated in that taxation year in the household's year before ({@code earlier}) and in this one.
     *
     * @param firstDay the household's first day in the year: January 1, or the plan's start
     */
    static LoanRoom byTaxationYear(
            ShareholderLoan loan,
            CorporateFunding funding,
            AccountMoves books,
            EarlierDraws earlier,
            LocalDate firstDay) {
        var loanAccountId = loan.loanAccountId();
        var taxYear = funding.taxYearOf(loan.corporationId(), firstDay);
        Money owedAtYearStart = funding.loanOwedIn(loan.corporationId(), loanAccountId, firstDay)
                .plus(earlier.loanLentIn(loanAccountId, taxYear))
                .minus(earlier.loanRepaidIn(loanAccountId, taxYear));
        return new ByTaxationYear(loan, funding, books, earlier, owedAtYearStart);
    }

    @RequiredArgsConstructor
    final class OfTheYear implements LoanRoom {
        private final ShareholderLoan loan;
        private final Money owed;
        private final Money repayable;
        private final AccountMoves books;

        @Override
        public Money owedAtYearStart() {
            return owed;
        }

        @Override
        public Money owedLeft(LocalDate day) {
            return owed.minus(books.booked().loanRepaid(loan.loanAccountId())).atLeastZero();
        }

        @Override
        public Money repayableLeft(LocalDate day) {
            return repayable.minus(books.booked().loansRepaidBy(loan.corporationId()));
        }

        /** The household's year is the taxation year: every day asked is in it. */
        @Override
        public LocalDate began(LocalDate day) {
            return LocalDate.MIN;
        }

        @Override
        public Money notRepaidBefore(LocalDate day) {
            return Money.ZERO;
        }
    }

    @RequiredArgsConstructor
    final class ByTaxationYear implements LoanRoom {
        private final ShareholderLoan loan;
        private final CorporateFunding funding;
        private final AccountMoves books;
        private final EarlierDraws earlier;
        private final Money owedAtYearStart;

        @Override
        public Money owedAtYearStart() {
            return owedAtYearStart;
        }

        @Override
        public Money owedLeft(LocalDate day) {
            AccountId loanAccountId = loan.loanAccountId();
            CorporationId corporationId = loan.corporationId();
            TaxYear taxYear = funding.taxYearOf(corporationId, day);
            return funding.loanOwedIn(corporationId, loanAccountId, day)
                    .minus(earlier.loanRepaidIn(loanAccountId, taxYear))
                    .minus(EarlierDraws.in(books.booked().loanRepaidByDate(loanAccountId), taxYear))
                    .atLeastZero();
        }

        @Override
        public Money repayableLeft(LocalDate day) {
            CorporationId corporationId = loan.corporationId();
            TaxYear taxYear = funding.taxYearOf(corporationId, day);
            // The funding's is less the year before's repayments in the taxation year and every SCHEDULED one's; the
            // books' are the funding order's draws and the deaths' calls.
            Money repaid = Money.ZERO;
            for (var r : books.booked().loanRepayments()) {
                if (r.payerId().equals(corporationId) && taxYear.contains(r.date())) {
                    repaid = repaid.plus(r.amount());
                }
            }
            return funding.loanRepayable(corporationId, day).minus(repaid);
        }

        @Override
        public LocalDate began(LocalDate day) {
            return funding.taxYearOf(loan.corporationId(), day).start();
        }

        @Override
        public Money notRepaidBefore(LocalDate day) {
            return earlier.loanNotRepaidIn(loan.loanAccountId(), funding.taxYearOf(loan.corporationId(), day));
        }
    }
}
