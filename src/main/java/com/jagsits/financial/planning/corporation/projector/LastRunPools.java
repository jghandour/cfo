package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.ReceivedOnWindingUp;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanId;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What the last run of the plan found of a payer's pools that the next run's dividends are decided by. A {@code Year}
 * is the calendar year the payer's taxation year ends in (s. 249(1.1)); its days come from the payer's taxation year,
 * never from the {@code Year}.
 */
@FunctionalInterface
public interface LastRunPools {
    LastRunPools NONE = (_, _) -> Collections.emptySortedMap();

    /**
     * Its CDA immediately before each day's capital dividends, none of the year's paid (the corporate tax calculator's,
     * s. 83(2)(a)), from the first day the year's events moved it from its opening on: the projector's CDA tranche
     * follows it, so a capital dividend it decides draws on the year's additions from their day and is never past the
     * account (a loss realized in the year lowers it, s. 89(1) (a)(ii)).
     */
    SortedMap<LocalDate, Money> cdaBeforeDividends(CorporationId payer, Year year);

    /**
     * Day → the share of its eligible dividends of the year paid that day it elects a separate taxable dividend (s.
     * 185.1(2)): their excessive designation as the last run's calculator worked it for each (s. 89(1) "excessive
     * eligible dividend designation" (a)); a day not listed, none.
     */
    default SortedMap<LocalDate, Ratio> eligibleElected(CorporationId payer, Year year) {
        return Collections.emptySortedMap();
    }

    /**
     * The year's return as the last run worked it: the year's own dividend refund and tax the instalments a day's CDA
     * is quoted with read (s. 157(2.1), (3)(b)); none before a run of the plan has worked the year.
     */
    default @Nullable CorporateTax tax(CorporationId payer, Year year) {
        return null;
    }

    /**
     * The return of {@code payer}'s specific {@code taxYear} as the last run worked it: disambiguates when two
     * taxation years of {@code payer} end in the same calendar year (s. 125(5)(a)); delegates to
     * {@link #tax(CorporationId, Year)} otherwise.
     */
    default @Nullable CorporateTax tax(CorporationId payer, TaxYear taxYear) {
        return tax(payer, Year.from(taxYear.end()));
    }

    /**
     * The payer's dividends of the year are sized by its GRIP or an RDTOH at the year's end, as the last run's return
     * ({@link #tax}) added to them ({@link PoolAdditions}): the pools of its funding's and its class dividends' whose
     * room types a dividend.
     */
    default void sizedByYearEnd(CorporationId payer, Year year, YearEndSizing sizing) {}

    /**
     * As {@link #sizedByYearEnd(CorporationId, Year, YearEndSizing)}, keyed by the payer's specific {@code taxYear}
     * so two taxation years ending in one calendar year don't overwrite each other.
     */
    default void sizedByYearEnd(CorporationId payer, TaxYear taxYear, YearEndSizing sizing) {
        sizedByYearEnd(payer, Year.from(taxYear.end()), sizing);
    }

    /**
     * A capital dividend typed on the day against its CDA as the corporation's year runs to it (CdaRoom), quoted with
     * {@code taxPayments}: the last run's ({@code lastRunsKey}) or, none settled yet, the first round's. What the
     * agreement check names a day's excess by.
     */
    default void quoted(CorporationId payer, LocalDate day, List<CorporateFlow> taxPayments, boolean lastRunsKey) {}

    /**
     * The payer's year runs day by day as the household's does, so a capital dividend typed in it is typed against its
     * day's CDA quoted (CdaRoom) unless it says otherwise ({@link #unquoted}).
     */
    default void quotable(CorporationId payer, Year year) {}

    /** A capital dividend of the year typed against the last run's CDA, no quote of its day to be had. */
    default void unquoted(CorporationId payer, Year year) {}

    /**
     * What of a payer's CDA through a day of the year only the year's end finds, as the last run's return found it: a
     * quote on the day reads it (the owner's decision 5 for a wound-up subsidiary's parts); none before a run has filed
     * the year.
     */
    default FoundLater foundLater(CorporationId payer, Year year) {
        return FoundLater.NONE;
    }

    /**
     * As {@link #foundLater(CorporationId, Year)}, keyed by {@code taxYear} when two taxation years end in one
     * calendar year.
     */
    default FoundLater foundLater(CorporationId payer, TaxYear taxYear) {
        return foundLater(payer, Year.from(taxYear.end()));
    }

    /** The payer's return for the year as filed, what only its end finds of the CDA through its days among it. */
    default void filed(CorporationId payer, Year year, FoundLater found) {}

    /**
     * As {@link #filed(CorporationId, Year, FoundLater)}, keyed by {@code taxYear} so a second taxation year ending
     * in the same calendar year keeps its own {@link FoundLater}.
     */
    default void filed(CorporationId payer, TaxYear taxYear, FoundLater found) {
        filed(payer, Year.from(taxYear.end()), found);
    }

    /**
     * The payer's year reassessed for more losses deemed nil, by day, found since it was filed (in the 30 days after
     * its year end).
     */
    default void reassessed(CorporationId payer, Year year, SortedMap<LocalDate, Money> moreDenied) {}

    /**
     * What of a year's CDA through a day only its end finds.
     *
     * @param lossesDenied its losses deemed nil (s. 40(3.4)(a)), net of those realized ((b)), by day: an acquisition
     *     within 30 days after a sale, by it or an affiliate, denies a loss from the sale's day
     * @param woundUp      the subsidiaries wound up into it in the year, their account's parts (the return's
     *     {@code receivedOnWindingUp}), its own from the day it receives their assets
     */
    @Builder(toBuilder = true)
    record FoundLater(SortedMap<LocalDate, Money> lossesDenied, List<ReceivedOnWindingUp> woundUp) {
        public static final FoundLater NONE = FoundLater.builder()
                .lossesDenied(Collections.emptySortedMap())
                .woundUp(List.of())
                .build();

        public FoundLater {
            lossesDenied = Collections.unmodifiableSortedMap(new TreeMap<>(lossesDenied));
            woundUp = List.copyOf(woundUp);
        }
    }

    /**
     * The opening balances of {@code payer}'s taxation year as the last run's close of the year before left them: used
     * by year-start decisions (scheduled loan repayments, death calls, pool dividends) for a taxation year beginning
     * after a mid-calendar-year close that hasn't run yet; none before a run has closed the year before.
     */
    default @Nullable OpeningOf openingOf(CorporationId payer, TaxYear taxYear) {
        return null;
    }

    /**
     * Records the opening balances assumed ahead of {@code taxYear}'s start for a year-start decision: if the real
     * close ({@link #openedWith}) differs, the plan runs again with the settled opening.
     */
    default void assumedOpening(CorporationId payer, TaxYear taxYear, OpeningOf assumed) {}

    /**
     * Records the opening balances that {@code taxYear} actually opened with once the year before closed (or was
     * reopened on group reassessment).
     */
    default void openedWith(CorporationId payer, TaxYear taxYear, OpeningOf opened) {}

    /**
     * A corporation's opening balances read by year-start decisions for a taxation year starting within the household's
     * calendar year (M8): its notional accounts, net assets and each shareholder loan's balance owed at the year's
     * start.
     */
    @Builder(toBuilder = true)
    record OpeningOf(NotionalAccounts notional, Money netAssets, Map<AccountId, Money> loanOwed) {
        public OpeningOf {
            requireNonNull(notional);
            requireNonNull(netAssets);
            loanOwed = unmodifiableMap(new LinkedHashMap<>(loanOwed));
        }
    }

    /**
     * What {@code payer}'s closed {@code payerYear} paid {@code holder} in the last run (and its full-year safe income
     * attribution by day, where the payer keeps an account), where the payer's year ends after the holder's: used when
     * the payer's close paid a different cash or capital dividend than its open run did (P3) or when safe income is
     * shared across the payer's full year (s. 55(2)); none before a run has recorded one.
     */
    default @Nullable SettledPaidAcross paidAcross(CorporationId payer, CorporationId holder, TaxYear payerYear) {
        return null;
    }

    /** Records what {@code holder}'s close assumed {@code payer}'s still-open {@code payerYear} paid it. */
    default void assumedPaidAcross(
            CorporationId payer, CorporationId holder, TaxYear payerYear, List<CorporateFlow> flows) {}

    /**
     * Records what {@code payer}'s close actually paid {@code holder} in {@code payerYear}, with its full-year safe
     * income attribution by day where the payer keeps a safe income account.
     */
    default void settledPaidAcross(
            CorporationId payer, CorporationId holder, TaxYear payerYear, SettledPaidAcross settled) {}

    /**
     * What a payer's closed taxation year actually paid a holder that closed earlier, and the full-year safe income
     * attributed to those days (s. 55(2.1)(c)).
     */
    @Builder(toBuilder = true)
    record SettledPaidAcross(
            List<CorporateFlow> flows, @Nullable Map<LocalDate, Money> safeIncomeByDay) {
        public SettledPaidAcross {
            flows = List.copyOf(flows);
            safeIncomeByDay = safeIncomeByDay == null ? null : unmodifiableMap(new LinkedHashMap<>(safeIncomeByDay));
        }
    }

    /** A dated inter-corporate loan cash flow reconciled across year ends (M6d). */
    @Builder(toBuilder = true)
    record LoanPaymentKey(LocalDate date, CorporateFlow.InterCorporateLoanFlow.Type kind) {
        public LoanPaymentKey {
            requireNonNull(date);
            requireNonNull(kind);
        }
    }

    /**
     * What a loan's payers actually paid in {@code calendarYear} in the last run, where a shortfall was reconciled
     * across a closed taxation year or committed calendar year (M6d); empty before any shortfall moved.
     */
    default Map<LoanPaymentKey, Money> loanPayments(InterCorporateLoanId loanId, Year calendarYear) {
        return Map.of();
    }

    /** Records what {@code loanId}'s payers actually paid in {@code calendarYear} for the next run (M6d). */
    default void settledLoanPayments(
            InterCorporateLoanId loanId, Year calendarYear, Map<LoanPaymentKey, Money> settled) {}

    /** Flags that a shortfall reconciled across a closed or committed year moved {@code loanId} in {@code calendarYear}. */
    default void loanShortfallMoved(InterCorporateLoanId loanId, Year calendarYear, Money moved) {}

    /**
     * All dividend receipts of trusts in calendar year {@code trustYear} as the last run settled them, so earlier
     * cohorts in a fiscal-year plan decide trust payouts on the full calendar year's receipts (M7b).
     */
    default List<TrustReceipt> trustReceipts(Year trustYear) {
        return List.of();
    }

    /** Records the full calendar year's trust receipts settled in {@code trustYear} for the next run (M7b). */
    default void settledTrustReceipts(Year trustYear, List<TrustReceipt> receipts) {}

    /** Flags that trust payouts for {@code trustYear} changed once later receipts were known (M7b). */
    default void trustPayoutsMoved(Year trustYear, Money moved) {}

    /** Opaque snapshot of per-run tracking recorded before a calendar year starts, for in-year replay restore. */
    interface Snapshot {}

    default @Nullable Snapshot snapshot() {
        return null;
    }

    /** Captures both per-run tracking and settled {@link #tax} returns for cross-run prefix sharing. */
    default @Nullable Snapshot prefixSnapshot() {
        return null;
    }

    /** Restores per-run tracking and settled {@link #tax} returns from a {@link #prefixSnapshot()}. */
    default void restorePrefix(Snapshot snapshot) {
        throw new UnsupportedOperationException();
    }

    /**
     * Checks whether {@code year}'s year-end pool additions moved from what the year sized its dividends by (with no
     * other payment-round changes in {@code year}); when so, restores per-run tracking to {@code beforeYear} and
     * updates the year's cached returns so the caller can restore the year's opening snapshot and replay {@code year}
     * in place.
     */
    default boolean settleInYear(CorporationsYear year, Snapshot beforeYear) {
        return false;
    }
}
