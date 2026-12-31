package com.jagsits.financial.planning.shareholder;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Years;
import com.jagsits.financial.personal.shareholder.ShareholderDebtRequest;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * When a shareholder's debt is called, at the borrower's death or the corporation's last day before it, and what of
 * the account that call refuses: a series' repayment not replaced in full by it (s. 15(2.6)), interest paid after it
 * but the estate's (s. 80.4(2)(e)(i)). The projection alone uses it, on the dated plan (ShareholderDebts).
 *
 * @param closing the corporation's last day (its closing, or the day before an earlier estate's wind-up of it), none
 *                where it runs on (or isn't dated yet)
 * @param lenderTaxYearEnd the month and day the corporation's taxation years end, none for December 31: an advance's
 *                window closes a year after the end of the one it was lent in (s. 15(2.6))
 */
@Builder
public record DebtCall(
        LocalDate start,
        LocalDate last,
        LocalDate death,
        @Nullable LocalDate closing,
        @Nullable MonthDay lenderTaxYearEnd) {

    public static final String UNREPLACED_BORROWING = "must be no more than the series' repayments within the plan that"
            + " it replaced (ITA s. 15(2.6)): lend the rest as an ordinary advance";

    public static final String INTEREST_AFTER_CALL = "must be paid by the debt's call, or, the call being the"
            + " borrower's death, be for its year and paid by 30 days after that year's end, the corporation not closed"
            + " or wound up by an earlier estate by then (ITA s. 80.4(2)(e)(i))";

    public DebtCall {
        requireNonNull(start);
        requireNonNull(last);
        requireNonNull(death);
    }

    /** What a series repayment not replaced in full is told, naming the day the debt runs to. */
    public static String unreplacedRepayment(LocalDate runsTo) {
        return "must be replaced in full by the debt's call or the plan's end (" + runsTo + ") by the series'"
                + " borrowings (ITA s. 15(2.6)): a repayment is part of a series only with the loans that make it;"
                + " split what isn't replaced as an ordinary repayment";
    }

    public Optional<LocalDate> findClosing() {
        return Optional.ofNullable(closing);
    }

    public Optional<MonthDay> findLenderTaxYearEnd() {
        return Optional.ofNullable(lenderTaxYearEnd);
    }

    /** The day the debt is called: the death, or the closing before it. */
    public LocalDate called() {
        return findClosing().filter(death::isAfter).orElse(death);
    }

    public boolean calledInPlan() {
        LocalDate called = called();
        return !called.isBefore(start) && !called.isAfter(last);
    }

    /** The day the debt runs to: its call where that's in the plan, else the plan's last day. */
    public LocalDate runsTo() {
        return calledInPlan() ? called() : last;
    }

    /** The series' borrowings and repayments on or after the start that don't replace each other in full by the call. */
    public ShareholderDebtRequest.Unreplaced unreplaced(DueFromShareholderAccount account) {
        return ShareholderDebtRequests.forUnreplaced(this, account).unreplacedInSeries();
    }

    /**
     * Whether interest is paid while the debt runs, or after a death that calls it within the plan, by the estate, for
     * the death's year by the 30th day after its end (s. 80.4(2)(e)(i) counts it whoever pays), the corporation still
     * there to receive it. A closing's call leaves no corporation to pay. A death is at the end of its year (Timeline),
     * so interest for the year before it is due before it, while the borrower lives.
     */
    public boolean allows(DueFromShareholderAccount.InterestPaid paid) {
        LocalDate called = called();
        LocalDate date = paid.getDate();
        if (!calledInPlan() || !date.isAfter(called)) {
            return true;
        }
        Year year = Year.from(death);
        return called.equals(death)
                && paid.getYear().equals(year)
                && !date.isAfter(Years.lastDay(year).plusDays(30))
                && findClosing().filter(date::isAfter).isEmpty();
    }

    /** Whether the calculator counts it: allowed, and paid by the plan's end where the debt isn't called in it. */
    public boolean counts(DueFromShareholderAccount.InterestPaid paid) {
        return allows(paid) && (calledInPlan() || !paid.getDate().isAfter(last));
    }
}
