package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.funding.DividendCapacity;
import com.jagsits.financial.planning.funding.DividendReceived;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public interface CorporateSimulation extends WindUpLosses {

    /**
     * The household's year ended: the corporations run it (its flows {@code flows}) and file its returns, each of their
     * years ending in it, those closed in it already among them ({@link #closeBefore}); a year open past its end keeps
     * the flows dated in it for its close. Years must come in order. loansNotRepaid: what the shareholder loans were
     * due to repay, or were asked to, beyond what their corporations could, by day: each close takes its taxation
     * year's.
     */
    CorporationsYear yearEnded(Year year, List<CorporateFlow.Scheduled> flows, LoansNotRepaid loansNotRepaid);

    /**
     * The year's taxpayers' parts of the corporations' funding draws, as the household's books typed them when paid:
     * what each person received on a closing corporation's shares counts against their loss on them (s. 112(3)(a)).
     * Given before the year's {@link #yearEnded}, where every taxation year drawn on is the calendar year: filed under
     * each corporation's year ending on the year's last day, none for one whose years end on another day (given by
     * taxation year instead).
     */
    default void receivedByPeople(Year year, List<DividendReceived> received) {}

    /**
     * The taxpayers' parts of one corporation's funding draws in its taxation year, as {@link #receivedByPeople} gives
     * them: for a year closing within the household's ({@link #closeBefore}), given before its close, and for one
     * whose days span two household years, both years' parts.
     */
    default void receivedByPeople(CorporationId corporationId, TaxYear taxYear, List<DividendReceived> received) {}

    /**
     * What each person received on a corporation's shares in the plan's years stepped so far, as its books keep them
     * for s. 112(3)(a) (each kind as the year left it).
     */
    default List<DividendReceived> receivedOnShares(CorporationId corporationId) {
        return List.of();
    }

    /**
     * Of {@link #receivedOnShares}, those a person who dies in the plan received on or before their death, which s.
     * 112(3)(a) counts against their loss on the shares it deems disposed of (s. 70(5)): a capital dividend s.
     * 112(3.01) leaves out at the death with none of its capital.
     */
    default List<DividendReceived> receivedOnSharesThroughDeaths(CorporationId corporationId) {
        return List.of();
    }

    /**
     * The household's year starts, with the flows known then ({@code known}: the year's own and those decided as it
     * starts): each corporation's year not already open (one ending on another day than December 31 opened in the
     * household's year before stays open, the year's payroll given it) is opened, its first round begun so it can go
     * day by day ({@link #advance}); {@link #closeBefore} or {@link #yearEnded} then runs it from there. A year not
     * opened runs at its end from its start.
     */
    default void startHouseholdYear(Year year, List<CorporateFlow.Scheduled> known) {}

    /**
     * Runs the first rounds of each corporation's open year holding {@code day} through the days before it, with the
     * year's flows of those days as the household's draws so far give them ({@code before}); the corporations whose
     * flows of those days aren't known before the year ends ({@code unknown}) aren't run on, their years run at their
     * end from their start.
     */
    default void advance(LocalDate day, List<CorporateFlow.Scheduled> before, Set<CorporationId> unknown) {}

    /**
     * The last day of the corporations' open year that ends first, in step with the household: a year ending on it
     * closes before the household's next day ({@link #closeBefore}). None (the far future) while no year is open in
     * step but at the household's year end, every year ending December 31.
     */
    default LocalDate nextLastDay() {
        return LocalDate.MAX;
    }

    /**
     * The last day {@code id}'s open {@code taxYear} is active before closing: its closing day when it closes inside
     * {@code taxYear}, else {@code taxYear.end()}. A closing before {@code day} joins a cohort ending before
     * {@code day} and must have its household segment frozen beforehand.
     */
    default LocalDate lastDayOf(CorporationId id, TaxYear taxYear) {
        return taxYear.end();
    }

    /**
     * Closes, in the order of their last days, each cohort of the corporations' open years whose last day is before
     * {@code day} (after that day's draws, before the household's next): the other open years run first through the
     * day after it, the cohort's rounds run over its members with the year's flows before {@code day} ({@code before},
     * as {@link #advance} takes them, and what earlier household years carried to them), its returns filed and its
     * states closed; each member's next year opens at once, begun so its quotes go on from the close. The
     * household's segment of each member's year closing is frozen first, its flows among {@code before}, the member
     * never among {@code unknown}. Each member is warned of what its loans couldn't repay on its year's days
     * ({@code loansNotRepaid}, as known by the day). Returns each corporation's year closed.
     */
    default Map<CorporationId, TaxYear> closeBefore(
            LocalDate day,
            List<CorporateFlow.Scheduled> before,
            Set<CorporationId> unknown,
            LoansNotRepaid loansNotRepaid) {
        return Map.of();
    }

    /**
     * How far a corporation's CDA immediately before {@code day}'s dividends stands below its opening (s. 83(2)(a)),
     * its open year holding the day run through it with {@code before} (the year's flows before the day, as
     * {@link #advance} takes them) and {@code paid} in dividends that day, the sale raising it among the day's events;
     * none where the day's isn't worked out as the year goes (a year run at its end): the last run's stands in.
     */
    default @Nullable Money cdaBelowOpening(
            CorporationId corporationId, LocalDate day, List<CorporateFlow.Scheduled> before, Money paid) {
        return null;
    }

    /**
     * A capital dividend on {@code day} typed against the last run's CDA for its year ({@link #cdaBelowOpening} gave
     * none).
     */
    default void unquoted(CorporationId corporationId, LocalDate day) {}

    /**
     * Net asset value of {@code corporationId} on {@code day} during its open year holding the day (through flows
     * already applied before {@code day} plus accrued earnings and growth through {@code day}), or {@code null} when no
     * year holding it is open.
     */
    default @Nullable Money netAssetsOn(
            CorporationId corporationId, LocalDate day, List<CorporateFlow.Scheduled> before) {
        return null;
    }

    /**
     * Realizable corporate real property value less static corporate bank debt balances on {@code day} (used alongside
     * {@link CorporateYear#netAssets()} and revolving {@link CorporateYear#debts()} for the corporations statute's
     * dividend solvency test).
     */
    default Money realPropertyLessStaticDebt(CorporationId corporationId, LocalDate day) {
        return Money.ZERO;
    }

    /**
     * A year a later one reworked (a loss carried back to it, a superficial loss found once the next year's trades were
     * in) is reassessed, so each pool opens at the last year's close.
     */
    List<CorporationsYear> years();

    /**
     * From its state at the end of the taxation year before {@code taxYear} (or its opening balances) less the year's
     * declared dividends ({@code flows}): its net assets, and its pools then in its entries' order (DividendTranches);
     * the CDA's by day as the last run found it (LastRunPools.cdaBeforeDividends).
     */
    DividendCapacity dividendCapacity(
            CorporationId corporationId, TaxYear taxYear, List<CorporateFlow.Scheduled> flows);

    /** The corporation's taxation year that holds {@code day} (Corporation.taxYearContaining). */
    TaxYear taxYearOf(CorporationId corporationId, LocalDate day);

    /**
     * Each payment a holder's share, worked out as it starts: the run pays it to the holder, or after their death to
     * their heir.
     */
    List<DividendToPerson> dividendsToPeople(Year year);

    /** Each payment out of a pool to a trust, worked out as it starts. */
    List<CorporateFlow.Scheduled> dividendsToTrusts(Year year);

    /**
     * A dividend a corporation pays a person.
     *
     * @param elected designated eligible and paid as non-eligible, the payer electing its excess so (s. 185.1(2))
     */
    @Builder(toBuilder = true)
    record DividendToPerson(
            LocalDate date,
            Money amount,
            CorporationId corporationId,
            PersonId holderId,
            DividendType type,
            boolean elected) {

        public DividendToPerson {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(holderId);
            requireNonNull(type);
        }
    }

    /**
     * What its dividend capacity reads (its net assets) plus what the loans owe at the start of the year, so repayments
     * and dividends together never exceed what it has, in its taxation year {@code taxYear}. None when that is
     * negative.
     */
    Money loanRepaymentCapacity(CorporationId corporationId, TaxYear taxYear);

    Money loanOwed(AccountId loanAccountId, Year year);

    /**
     * What the loan owed as its corporation's taxation year {@code taxYear} began: its ledger as its last close left
     * it, which the year's own credits and repayments aren't in (they're posted at its close). Asked for a
     * corporation whose years end on another day than December 31, by the day; the year must be the one its last
     * close opened (or its first), else it throws: a later year's opening isn't known before the close between.
     */
    Money loanOwed(AccountId loanAccountId, TaxYear taxYear);

    /**
     * The stated-capital floor for the corporation's dividend solvency test under its {@link CorporationsStatute}
     * (nil if the statute does not include stated capital in its balance-sheet solvency test).
     */
    default Money dividendSolvencyStatedCapitalFloor(CorporationId corporationId, Year year) {
        return statedCapitalLeft(corporationId, year);
    }

    /**
     * Stated capital left at the end of {@code year} for solvency checks, after the share redemptions' PUC removals:
     * none once it has closed, its winding-up having distributed all it had (what its shares had a claim to among it).
     */
    default Money statedCapitalLeft(CorporationId corporationId, Year year) {
        return Money.ZERO;
    }

    /** Opaque year-end state snapshot for {@link #restore(Snapshot)}. */
    interface Snapshot {}

    /**
     * Captures this simulation's state at a calendar year-end boundary when no taxation year is open across December
     * 31; returns {@code null} when snapshotting isn't supported at the current boundary.
     */
    default @Nullable Snapshot snapshot() {
        return null;
    }

    /** Restores this simulation in place to {@code snapshot}; the same snapshot may be restored more than once. */
    default void restore(Snapshot snapshot) {
        throw new UnsupportedOperationException();
    }
}
