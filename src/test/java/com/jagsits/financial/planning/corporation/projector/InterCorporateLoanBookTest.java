package com.jagsits.financial.planning.corporation.projector;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.IncomeFromAssociatedCorporation;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoan;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanId;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanYear;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A loan between corporations whose years end on different days: each side takes its interest by its own taxation
 * year (ITA s. 12(3), 20(1)(c)), s. 129(6) the lender's year's amount, each balance sheet at its own year end.
 *
 * <p>The loan throughout: HoldCo lends OpCo $100,000, owed at the plan's start (January 1, 2026), at 5%, interest
 * settled each December 31, OpCo deducting it from its business income; the two associated in every year. A year's
 * interest is $100,000 x 5% x 365 / 365 = $5,000 (2026 and 2027 have 365 days); January to June is 31 + 28 + 31 + 30 +
 * 31 + 30 = 181 days, $100,000 x 5% x 181 / 365 = $2,479.452..., $2,479.45; July to December the rest of the year's
 * $5,000, $2,520.55.
 */
class InterCorporateLoanBookTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final MonthDay JUNE_30 = MonthDay.parse("--06-30");

    private static final InterCorporateLoan LOAN = InterCorporateLoan.builder()
            .id(InterCorporateLoanId.of("loan"))
            .lenderId(HOLDCO)
            .borrowerId(OPCO)
            .advances(List.of(InterCorporateLoan.Advance.builder()
                    .amount(Money.of(100_000))
                    .build()))
            .interestRate(Rate.of("0.05"))
            .interestDeductible(true)
            .deductibleFrom(DeductibleFrom.BUSINESS_INCOME)
            .build();

    /**
     * A June 30 lender, a December 31 borrower. 2026: HoldCo's year ending June 30, 2026, its first, began July 1,
     * 2025: it includes July to December 2025's interest on the $100,000 owed at the start (owed then at the loan's 5%,
     * paid before the start: no interestOwingAtStart), $100,000 x 5% x 184 / 365 = $2,520.547..., $2,520.55, and
     * January to June 2026's $2,479.45, unpaid (s. 12(3): "accrues to it to the end of the year ... to the extent that
     * the interest was not included in computing its income for a preceding taxation year"): $5,000, all of it s.
     * 129(6)'s; its balance sheet at June 30, 2026 has the $100,000 and the $2,479.45 receivable (2025's paid). OpCo
     * deducts 2026's $5,000 (none of 2025's, its year beginning January 1, 2026), its balance sheet at December 31
     * owing the $100,000 alone (the interest paid that day). 2027: HoldCo's year ending June 30, 2027 includes the rest
     * of 2026's, $2,520.55, and January to June 2027's, $2,479.45: $5,000, s. 129(6)'s all of it, its balance sheet at
     * June 30, 2027 again $102,479.45. OpCo deducts 2027's $5,000.
     */
    @Test
    void aJune30LenderTakesTheInterestThatAccruedInItsYear() {
        var book = book(holdco().withTaxYearEnd(JUNE_30), LOAN);

        book.prepareYear(Year.of(2026), null);
        assertThat(book.lenderInterestIncome(HOLDCO)).isEqualTo(Money.of(5_000));
        assertThat(deductiblePortions(book, 2026)).containsExactly(Money.of(5_000));
        assertThat(book.deductibleFromBusiness(OPCO)).isEqualTo(Money.of(5_000));
        assertThat(book.deductibleFromInvestment(OPCO)).isEqualTo(Money.ZERO);
        var lender = book.balanceSheetValues(HOLDCO);
        assertThat(lender.principalReceivable()).isEqualTo(Money.of(100_000));
        assertThat(lender.receivableTotal()).isEqualTo(Money.of("102479.45"));
        var borrower = book.balanceSheetValues(OPCO);
        assertThat(borrower.principalPayable()).isEqualTo(Money.of(100_000));
        assertThat(borrower.payableTotal()).isEqualTo(Money.of(100_000));
        assertThat(borrower.otherIndebtedness()).isEqualTo(Money.ZERO);
        // The loan's own row stays the calendar year's.
        assertThat(book.commitYear(Year.of(2026), _ -> false).values())
                .extracting(InterCorporateLoanYear::interestIncluded, InterCorporateLoanYear::interestPaid)
                .containsExactly(tuple(Money.of(5_000), Money.of(5_000)));

        book.prepareYear(Year.of(2027), null);
        assertThat(book.lenderInterestIncome(HOLDCO)).isEqualTo(Money.of(5_000));
        assertThat(deductiblePortions(book, 2027)).containsExactly(Money.of(5_000));
        assertThat(book.deductibleFromBusiness(OPCO)).isEqualTo(Money.of(5_000));
        assertThat(book.balanceSheetValues(HOLDCO).receivableTotal()).isEqualTo(Money.of("102479.45"));
    }

    /**
     * A plan starting March 1, 2026, a June 30 lender. HoldCo's year ending June 30, 2026 includes its days before the
     * start, July 1, 2025 to February 28, 2026: 184 days of 2025 and 31 + 28 = 59 of 2026, each over 365, $100,000 x 5%
     * x 243 / 365 = $3,328.767..., $3,328.77; and March to June 2026's 31 + 30 + 31 + 30 = 122 days, $100,000 x 5% x
     * 122 / 365 = $1,671.232..., $1,671.23: $5,000, s. 129(6)'s all of it. OpCo's year began January 1, 2026: its days
     * before the start, 59, $808.219..., $808.22, and March to December's 306, $4,191.780..., $4,191.78: $5,000.
     */
    @Test
    void aPlanStartingMidYearGivesEachFirstYearItsDaysBeforeTheStart() {
        var book = book(LocalDate.parse("2026-03-01"), holdco().withTaxYearEnd(JUNE_30), LOAN);

        book.prepareYear(Year.of(2026), null);
        assertThat(book.lenderInterestIncome(HOLDCO)).isEqualTo(Money.of(5_000));
        assertThat(deductiblePortions(book, 2026)).containsExactly(Money.of(5_000));
        assertThat(book.deductibleFromBusiness(OPCO)).isEqualTo(Money.of(5_000));
    }

    /**
     * A plan starting March 1, 2026, both December 31: each year began January 1, 2026, its 59 days before the start
     * $808.22 and March to December's $4,191.78: $5,000 each, s. 129(6)'s all of it. The interest before the start was
     * paid before it (no interestOwingAtStart): the year's December 31 settlement pays the $4,191.78 from the start
     * (the loan's row), the balance sheets at December 31 the $100,000 alone.
     */
    @Test
    void aDecember31PairInAPlanStartingMidYearTakesTheWholeYear() {
        var book = book(LocalDate.parse("2026-03-01"), holdco(), LOAN);

        book.prepareYear(Year.of(2026), null);
        assertThat(book.lenderInterestIncome(HOLDCO)).isEqualTo(Money.of(5_000));
        assertThat(deductiblePortions(book, 2026)).containsExactly(Money.of(5_000));
        assertThat(book.deductibleFromBusiness(OPCO)).isEqualTo(Money.of(5_000));
        assertThat(book.balanceSheetValues(HOLDCO).receivableTotal()).isEqualTo(Money.of(100_000));
        assertThat(book.balanceSheetValues(OPCO).payableTotal()).isEqualTo(Money.of(100_000));
        assertThat(book.commitYear(Year.of(2026), _ -> false).values())
                .extracting(InterCorporateLoanYear::interestIncluded, InterCorporateLoanYear::interestPaid)
                .containsExactly(tuple(Money.of("4191.78"), Money.of("4191.78")));
    }

    /**
     * A plan starting September 1, 2026, a June 30 lender: its year ending June 30, 2026 is before the start and takes
     * nothing; its first, July 1, 2026 to June 30, 2027, takes its days before the start, July and August, 31 + 31 =
     * 62, $100,000 x 5% x 62 / 365 = $849.315..., $849.32, September to December 2026's 30 + 31 + 30 + 31 = 122 days,
     * $1,671.23, and January to June 2027's $2,479.45: $5,000.
     */
    @Test
    void aLendersYearEndingBeforeTheStartTakesNothing() {
        var book = book(LocalDate.parse("2026-09-01"), holdco().withTaxYearEnd(JUNE_30), LOAN);

        book.prepareYear(Year.of(2026), null);
        assertThat(book.lenderInterestIncome(HOLDCO)).isEqualTo(Money.ZERO);
        assertThat(deductiblePortions(book, 2026)).isEmpty();
        book.commitYear(Year.of(2026), _ -> false);

        book.prepareYear(Year.of(2027), null);
        assertThat(book.lenderInterestIncome(HOLDCO)).isEqualTo(Money.of(5_000));
    }

    /** Both December 31: each side's year is the calendar year, its interest the year's $5,000, as before. */
    @Test
    void aDecember31PairTakesTheCalendarYearsInterest() {
        var book = book(holdco(), LOAN);

        book.prepareYear(Year.of(2026), null);
        assertThat(book.lenderInterestIncome(HOLDCO)).isEqualTo(Money.of(5_000));
        assertThat(deductiblePortions(book, 2026)).containsExactly(Money.of(5_000));
        assertThat(book.deductibleFromBusiness(OPCO)).isEqualTo(Money.of(5_000));
        assertThat(book.balanceSheetValues(HOLDCO).receivableTotal()).isEqualTo(Money.of(100_000));
        assertThat(book.balanceSheetValues(OPCO).payableTotal()).isEqualTo(Money.of(100_000));
        assertThat(book.commitYear(Year.of(2026), _ -> false).values())
                .extracting(
                        InterCorporateLoanYear::interestIncluded,
                        InterCorporateLoanYear::interestDeductible,
                        InterCorporateLoanYear::deductiblePortion)
                .containsExactly(tuple(Money.of(5_000), Money.of(5_000), Money.of(5_000)));
    }

    /**
     * HoldCo's year ending June 30, 2026 closed (closeYears) with OpCo's $10,000 repayment of March 31 as asked (OpCo's
     * 2026 not yet run), it is final: OpCo's close on December 31 passes where its run booked the repayment and the
     * settlement as asked, and so does the calendar year's commit.
     */
    @Test
    void whatAClosedYearHoldsIsFinal() {
        var book = withHoldCosYearClosed();
        var opcoAlone = List.of(opco());

        var asBooked = mock(Counterparties.class);
        when(asBooked.booked(OPCO)).thenReturn(book.flowsFor(OPCO, TaxYear.calendar(Year.of(2026))));
        book.reconcile(Year.of(2026), opcoAlone, asBooked, null);
        book.closeYears(opcoAlone);

        assertThat(book.commitYear(Year.of(2026), _ -> false).values())
                .extracting(InterCorporateLoanYear::principalRepaid, InterCorporateLoanYear::closingBalance)
                .containsExactly(tuple(Money.of(10_000), Money.of(90_000)));
    }

    /**
     * The same, OpCo's run paying none of the March 31 repayment HoldCo's closed year received (M6d): Run 1 records
     * the shortfall in {@code LastRunPools} without throwing; Run 2 seeds from the settled payments so HoldCo's June
     * 30 close and OpCo's December 31 close agree with no further move.
     */
    @Test
    void aShortfallInAYearAlreadyClosedSettlesAcrossRuns() {
        var loan = LOAN.toBuilder()
                .repayments(List.of(InterCorporateLoan.Repayment.builder()
                        .date(LocalDate.parse("2026-03-31"))
                        .amount(Money.of(10_000))
                        .build()))
                .build();
        var lender = holdco().withTaxYearEnd(JUNE_30);
        var holdcoAlone = List.of(lender);
        var opcoAlone = List.of(opco());
        var pools = new RecordingLoanPools();

        // Run 1: HoldCo assumes $10,000 repaid March 31; OpCo pays $0 -> recorded in pools.
        var run1 = book(LocalDate.parse("2026-01-01"), List.of(lender, opco()), loan, pools);
        run1.prepareYear(Year.of(2026), null);
        var holdcoBooked1 = mock(Counterparties.class);
        when(holdcoBooked1.booked(HOLDCO)).thenReturn(run1.flowsFor(HOLDCO, TaxYear.endingIn(Year.of(2026), JUNE_30)));
        run1.reconcile(Year.of(2026), holdcoAlone, holdcoBooked1, null);
        run1.closeYears(holdcoAlone);
        var nonePaid = mock(Counterparties.class);
        when(nonePaid.booked(any())).thenReturn(List.of());
        run1.reconcile(Year.of(2026), opcoAlone, nonePaid, null);
        run1.closeYears(opcoAlone);
        assertThat(pools.movedYears).contains(Year.of(2026));

        // Run 2: seeded from Run 1's settled $0 repayment -> HoldCo sees $0 repayment and both closes agree.
        pools.nextRun();
        var run2 = book(LocalDate.parse("2026-01-01"), List.of(lender, opco()), loan, pools);
        run2.prepareYear(Year.of(2026), null);
        assertThat(run2.flowsFor(HOLDCO, TaxYear.endingIn(Year.of(2026), JUNE_30)))
                .isEmpty();
        var holdcoBooked2 = mock(Counterparties.class);
        when(holdcoBooked2.booked(HOLDCO)).thenReturn(run2.flowsFor(HOLDCO, TaxYear.endingIn(Year.of(2026), JUNE_30)));
        run2.reconcile(Year.of(2026), holdcoAlone, holdcoBooked2, null);
        run2.closeYears(holdcoAlone);
        run2.reconcile(Year.of(2026), opcoAlone, nonePaid, null);
        run2.closeYears(opcoAlone);
        assertThat(pools.movedYears).isEmpty();
        assertThat(run2.commitYear(Year.of(2026), _ -> false).values())
                .extracting(InterCorporateLoanYear::principalRepaid, InterCorporateLoanYear::closingBalance)
                .containsExactly(tuple(Money.ZERO, Money.of(100_000)));
    }

    @Test
    void balanceSheetValuesOnIncludesAccruedMidYearInterestBeforeSettlement() {
        var book = book(holdco(), LOAN);
        book.prepareYear(Year.of(2026), null);
        var june30 = LocalDate.parse("2026-06-30");
        var values =
                book.balanceSheetValuesOn(HOLDCO, Year.of(2026), june30, TaxYear.calendar(Year.of(2026)), List.of());

        assertThat(values.principalReceivable()).isEqualTo(Money.of(100_000));
        // Half-year accrued interest at 5% on $100,000 (~$2,479.45 for 181/365 days) is included before Dec 31
        // settlement.
        assertThat(values.receivableTotal()).isGreaterThan(Money.of(102_000)).isLessThan(Money.of(103_000));
    }

    /**
     * A June 30 HoldCo lending a December 31 OpCo, $10,000 repaid March 31, 2026; HoldCo's June 30, 2026 year closed.
     */
    private static InterCorporateLoanBook withHoldCosYearClosed() {
        var loan = LOAN.toBuilder()
                .repayments(List.of(InterCorporateLoan.Repayment.builder()
                        .date(LocalDate.parse("2026-03-31"))
                        .amount(Money.of(10_000))
                        .build()))
                .build();
        var lender = holdco().withTaxYearEnd(JUNE_30);
        var book = book(lender, loan);
        var holdcoAlone = List.of(lender);
        book.prepareYear(Year.of(2026), null);
        var booked = mock(Counterparties.class);
        when(booked.booked(HOLDCO)).thenReturn(book.flowsFor(HOLDCO, TaxYear.endingIn(Year.of(2026), JUNE_30)));
        book.reconcile(Year.of(2026), holdcoAlone, booked, null);
        book.closeYears(holdcoAlone);
        return book;
    }

    /**
     * Both June 30, one cohort. Each year's interest is $5,000, settled December 31, which falls in the taxation year
     * beginning the July 1 before it: the year ending June 30, 2026 takes none of the loan's cash (the plan's January
     * to June 2026 has no flow), the year ending June 30, 2027 the December 31, 2026 settlement's $5,000, as 2026's run
     * committed it. Each side's year ending June 30, 2026 has the days before the start, July to December 2025,
     * $2,520.55, and January to June 2026's $2,479.45: $5,000, income and deduction; the year ending June 30, 2027 the
     * rest of 2026's, $2,520.55, and January to June 2027's $2,479.45: $5,000. Each balance sheet at June 30 has the
     * $100,000 and the $2,479.45 accrued since January 1, unpaid: $102,479.45 receivable and payable.
     */
    @Test
    void aJune30PairTakesTheDecember31SettlementInTheYearHoldingIt() {
        var cohort = List.of(holdco().withTaxYearEnd(JUNE_30), opco().withTaxYearEnd(JUNE_30));
        var book = book(LocalDate.parse("2026-01-01"), cohort, LOAN);
        var endingJune2026 = TaxYear.endingIn(Year.of(2026), JUNE_30);
        var endingJune2027 = TaxYear.endingIn(Year.of(2027), JUNE_30);
        var settlement = LocalDate.parse("2026-12-31");

        book.prepareYear(Year.of(2026), null);
        assertThat(book.flowsFor(HOLDCO, endingJune2026)).isEmpty();
        assertThat(book.flowsFor(OPCO, endingJune2026)).isEmpty();
        book.reconcile(Year.of(2026), cohort, booked(book, endingJune2026), null);
        assertThat(book.lenderInterestIncome(HOLDCO)).isEqualTo(Money.of(5_000));
        assertThat(book.deductibleFromBusiness(OPCO)).isEqualTo(Money.of(5_000));
        assertThat(deductiblePortions(book, 2026)).containsExactly(Money.of(5_000));
        assertThat(book.balanceSheetValues(HOLDCO).receivableTotal()).isEqualTo(Money.of("102479.45"));
        assertThat(book.balanceSheetValues(OPCO).payableTotal()).isEqualTo(Money.of("102479.45"));
        book.closeYears(cohort);
        // The settlement, OpCo's year holding it not yet run, is committed as asked.
        assertThat(book.commitYear(Year.of(2026), _ -> false).values())
                .extracting(
                        InterCorporateLoanYear::interestIncluded,
                        InterCorporateLoanYear::interestPaid,
                        InterCorporateLoanYear::interestOwing)
                .containsExactly(tuple(Money.of(5_000), Money.of(5_000), Money.ZERO));

        book.prepareYear(Year.of(2027), null);
        assertThat(book.flowsFor(OPCO, endingJune2027))
                .extracting(CorporateFlow::date, CorporateFlow::amount)
                .containsExactly(tuple(settlement, Money.of(5_000)));
        assertThat(book.flowsFor(HOLDCO, endingJune2027))
                .extracting(CorporateFlow::date, CorporateFlow::amount)
                .containsExactly(tuple(settlement, Money.of(5_000)));
        book.reconcile(Year.of(2027), cohort, booked(book, endingJune2027), null);
        assertThat(book.lenderInterestIncome(HOLDCO)).isEqualTo(Money.of(5_000));
        assertThat(book.deductibleFromBusiness(OPCO)).isEqualTo(Money.of(5_000));
        assertThat(deductiblePortions(book, 2027)).containsExactly(Money.of(5_000));
        assertThat(book.balanceSheetValues(HOLDCO).receivableTotal()).isEqualTo(Money.of("102479.45"));
        assertThat(book.balanceSheetValues(OPCO).payableTotal()).isEqualTo(Money.of("102479.45"));
        book.closeYears(cohort);
    }

    /**
     * The same pair, OpCo's year ending June 30, 2027 short of cash on December 31, 2026 (M6d): Run 1 records the $0
     * payment for 2026 in {@code LastRunPools} without throwing; Run 2 commits 2026 with $0 interest paid so 2027's
     * close agrees with no further move.
     */
    @Test
    void aSettlementUnpaidInACalendarYearAlreadyCommittedSettlesAcrossRuns() {
        var cohort = List.of(holdco().withTaxYearEnd(JUNE_30), opco().withTaxYearEnd(JUNE_30));
        var pools = new RecordingLoanPools();
        var nonePaid = mock(Counterparties.class);
        when(nonePaid.booked(any())).thenReturn(List.of());

        // Run 1: 2026 commits $5,000 paid; 2027 OpCo pays $0 -> recorded for 2026 in pools.
        var run1 = book(LocalDate.parse("2026-01-01"), cohort, LOAN, pools);
        run1.prepareYear(Year.of(2026), null);
        run1.reconcile(Year.of(2026), cohort, booked(run1, TaxYear.endingIn(Year.of(2026), JUNE_30)), null);
        run1.closeYears(cohort);
        run1.commitYear(Year.of(2026), _ -> false);
        run1.prepareYear(Year.of(2027), null);
        run1.reconcile(Year.of(2027), cohort, nonePaid, null);
        run1.closeYears(cohort);
        assertThat(pools.movedYears).contains(Year.of(2026));

        // Run 2: 2026 seeds $0 paid on 2026-12-31; 2027 agrees with no move.
        pools.nextRun();
        var run2 = book(LocalDate.parse("2026-01-01"), cohort, LOAN, pools);
        run2.prepareYear(Year.of(2026), null);
        run2.reconcile(Year.of(2026), cohort, booked(run2, TaxYear.endingIn(Year.of(2026), JUNE_30)), null);
        run2.closeYears(cohort);
        assertThat(run2.commitYear(Year.of(2026), _ -> false).values())
                .extracting(InterCorporateLoanYear::interestPaid, InterCorporateLoanYear::interestOwing)
                .containsExactly(tuple(Money.ZERO, Money.of(5_000)));
        run2.prepareYear(Year.of(2027), null);
        run2.reconcile(Year.of(2027), cohort, nonePaid, null);
        run2.closeYears(cohort);
        assertThat(pools.movedYears).isEmpty();
    }

    /**
     * Two parties whose taxation years straddle December 31, 2026 closing in different cohorts of 2027 (March 31
     * lender advancing October 1, 2026; June 30 borrower owing interest on December 31, 2026), both short of cash:
     * Cohort 2's prior-year override must preserve Cohort 1's prior-year override so Run 2 settles both at once.
     */
    @Test
    void twoCohortsOverridingPriorYearShortfallsPreserveBothOverrides() {
        var march31 = MonthDay.parse("--03-31");
        var advances = new ArrayList<>(LOAN.getAdvances());
        advances.add(InterCorporateLoan.Advance.builder()
                .date(LocalDate.parse("2026-10-01"))
                .amount(Money.of(20_000))
                .build());
        var loan = LOAN.toBuilder().advances(advances).build();
        var lender = holdco().withTaxYearEnd(march31);
        var borrower = opco().withTaxYearEnd(JUNE_30);
        var both = List.of(lender, borrower);
        var pools = new RecordingLoanPools();
        var nonePaid = mock(Counterparties.class);
        when(nonePaid.booked(any())).thenReturn(List.of());

        // Run 1: 2026 commits $20,000 advance + full interest as asked.
        var run1 = book(LocalDate.parse("2026-01-01"), both, loan, pools);
        run1.prepareYear(Year.of(2026), null);
        run1.reconcile(Year.of(2026), List.of(lender), booked(run1, TaxYear.endingIn(Year.of(2026), march31)), null);
        run1.closeYears(List.of(lender));
        run1.reconcile(Year.of(2026), List.of(borrower), booked(run1, TaxYear.endingIn(Year.of(2026), JUNE_30)), null);
        run1.closeYears(List.of(borrower));
        run1.commitYear(Year.of(2026), _ -> false);

        // 2027 Cohort 1 (March 31 lender) pays $0 of the 2026-10-01 advance; Cohort 2 (June 30 borrower) pays $0 of
        // the 2026-12-31 interest. Both overrides must survive into pools for 2026.
        run1.prepareYear(Year.of(2027), null);
        run1.reconcile(Year.of(2027), List.of(lender), nonePaid, null);
        run1.closeYears(List.of(lender));
        run1.reconcile(Year.of(2027), List.of(borrower), nonePaid, null);
        run1.closeYears(List.of(borrower));

        pools.nextRun();
        var settled2026 = pools.loanPayments(LOAN.getId(), Year.of(2026));
        assertThat(settled2026)
                .containsEntry(
                        LastRunPools.LoanPaymentKey.builder()
                                .date(LocalDate.parse("2026-10-01"))
                                .kind(CorporateFlow.InterCorporateLoanFlow.Type.ADVANCE)
                                .build(),
                        Money.ZERO)
                .containsEntry(
                        LastRunPools.LoanPaymentKey.builder()
                                .date(LocalDate.parse("2026-12-31"))
                                .kind(CorporateFlow.InterCorporateLoanFlow.Type.INTEREST)
                                .build(),
                        Money.ZERO);

        // Run 2: 2026 commits $0 advance and $0 interest paid -> 2027 closes with zero moves!
        var run2 = book(LocalDate.parse("2026-01-01"), both, loan, pools);
        run2.prepareYear(Year.of(2026), null);
        run2.reconcile(Year.of(2026), List.of(lender), booked(run2, TaxYear.endingIn(Year.of(2026), march31)), null);
        run2.closeYears(List.of(lender));
        run2.reconcile(Year.of(2026), List.of(borrower), booked(run2, TaxYear.endingIn(Year.of(2026), JUNE_30)), null);
        run2.closeYears(List.of(borrower));
        assertThat(run2.commitYear(Year.of(2026), _ -> false).values())
                .extracting(InterCorporateLoanYear::principalAdvanced, InterCorporateLoanYear::interestPaid)
                .containsExactly(tuple(Money.ZERO, Money.ZERO));
        run2.prepareYear(Year.of(2027), null);
        run2.reconcile(Year.of(2027), List.of(lender), nonePaid, null);
        run2.closeYears(List.of(lender));
        run2.reconcile(Year.of(2027), List.of(borrower), nonePaid, null);
        run2.closeYears(List.of(borrower));
        assertThat(pools.movedYears).isEmpty();
    }

    /**
     * M6c: a loan between a June 30 lender and a December 31 borrower settles cleanly when the borrower closes on June
     * 30 (BORROWER_CLOSES), accruing interest through June 30 and delivering the closing payoffs to the lender.
     */
    @Test
    void loanSettledAtClosingAcrossYearEndsSettlesPrincipalAndInterest() {
        var lender = holdco().withTaxYearEnd(JUNE_30);
        var borrower = opco();
        var loan = InterCorporateLoan.builder()
                .id(InterCorporateLoanId.of("closing-loan"))
                .lenderId(HOLDCO)
                .borrowerId(OPCO)
                .advances(List.of(InterCorporateLoan.Advance.builder()
                        .amount(Money.of(100_000))
                        .build()))
                .interestRate(Rate.of("0.05"))
                .build();
        var closingDay = LocalDate.parse("2026-06-30");
        var events = mock(LifeEvents.class);
        when(events.findLastDay(OPCO)).thenReturn(Optional.of(closingDay));
        when(events.findClosing(OPCO)).thenReturn(Optional.of(closingDay));
        var associations = mock(Associations.class);
        when(associations.groupOf(any(CorporationId.class), any(TaxYear.class))).thenReturn(Optional.of("group"));
        var book = new InterCorporateLoanBook(
                List.of(loan),
                Timeline.of(LocalDate.parse("2026-01-01"), List.of()),
                events,
                associations,
                List.of(lender, borrower),
                LastRunPools.NONE);

        book.prepareYear(Year.of(2026), null);
        var owed = book.closingOwedByBorrower(OPCO);
        assertThat(owed).containsKey(loan.getId());
        var closing = owed.get(loan.getId());
        assertThat(closing.principalOwed()).isEqualTo(Money.of(100_000));
        assertThat(closing.interestOwed()).isGreaterThan(Money.ZERO);

        // Borrower settles its closing liabilities on June 30 in the shared June 30 cohort.
        var paid = mock(Counterparties.class);
        when(paid.booked(HOLDCO)).thenReturn(List.of());
        when(paid.booked(OPCO))
                .thenReturn(List.of(
                        CorporateFlow.InterCorporateLoanInterest.builder()
                                .date(closingDay)
                                .amount(closing.interestOwed())
                                .corporationId(OPCO)
                                .lenderId(HOLDCO)
                                .loanId(loan.getId())
                                .origin(FlowOrigin.MANDATORY)
                                .build(),
                        CorporateFlow.InterCorporateLoanRepayment.builder()
                                .date(closingDay)
                                .amount(Money.of(100_000))
                                .corporationId(OPCO)
                                .lenderId(HOLDCO)
                                .loanId(loan.getId())
                                .origin(FlowOrigin.MANDATORY)
                                .build()));
        book.reconcile(Year.of(2026), List.of(lender, borrower), paid, null);
        book.closeYears(List.of(lender, borrower));
        var committed = book.commitYear(Year.of(2026), _ -> false).get(loan.getId());
        assertThat(committed.closingBalance()).isEqualTo(Money.ZERO);
        assertThat(committed.principalRepaid()).isEqualTo(Money.of(100_000));
        assertThat(committed.interestPaid()).isEqualTo(closing.interestOwed());
    }

    /**
     * M6c: when a June 30 lender closes on June 30 while its December 31 borrower remains open (SETTLE_BY_FLOWS), the
     * loan settles on June 30 via mandatory flows on the borrower and closes cleanly.
     */
    @Test
    void loanSettledWhenJune30LenderClosesMidYear() {
        var lender = holdco().withTaxYearEnd(JUNE_30);
        var borrower = opco();
        var loan = InterCorporateLoan.builder()
                .id(InterCorporateLoanId.of("lender-closes"))
                .lenderId(HOLDCO)
                .borrowerId(OPCO)
                .advances(List.of(InterCorporateLoan.Advance.builder()
                        .amount(Money.of(100_000))
                        .build()))
                .interestRate(Rate.of("0.05"))
                .build();
        var closingDay = LocalDate.parse("2026-06-30");
        var events = mock(LifeEvents.class);
        when(events.findLastDay(HOLDCO)).thenReturn(Optional.of(closingDay));
        when(events.findClosing(HOLDCO)).thenReturn(Optional.of(closingDay));
        var associations = mock(Associations.class);
        when(associations.groupOf(any(CorporationId.class), any(TaxYear.class))).thenReturn(Optional.of("group"));
        var book = new InterCorporateLoanBook(
                List.of(loan),
                Timeline.of(LocalDate.parse("2026-01-01"), List.of()),
                events,
                associations,
                List.of(lender, borrower),
                LastRunPools.NONE);

        book.prepareYear(Year.of(2026), null);
        var lenderFlows = book.flowsFor(HOLDCO, TaxYear.endingIn(Year.of(2026), JUNE_30));
        assertThat(lenderFlows)
                .filteredOn(CorporateFlow.InterCorporateLoanRepayment.class::isInstance)
                .extracting(CorporateFlow::date, CorporateFlow::amount)
                .containsExactly(tuple(closingDay, Money.of(100_000)));
        book.reconcile(Year.of(2026), List.of(lender), booked(book, TaxYear.endingIn(Year.of(2026), JUNE_30)), null);
        book.closeYears(List.of(lender));
        book.reconcile(Year.of(2026), List.of(borrower), booked(book, TaxYear.calendar(Year.of(2026))), null);
        book.closeYears(List.of(borrower));
        var committed = book.commitYear(Year.of(2026), _ -> false).get(loan.getId());
        assertThat(committed.closingBalance()).isEqualTo(Money.ZERO);
        assertThat(committed.principalRepaid()).isEqualTo(Money.of(100_000));
    }

    /** Each corporation's run booking the loan's flows of its taxation year as the book gives them: paid as asked. */
    private static Counterparties booked(InterCorporateLoanBook book, TaxYear taxYear) {
        var booked = mock(Counterparties.class);
        when(booked.booked(HOLDCO)).thenReturn(book.flowsFor(HOLDCO, taxYear));
        when(booked.booked(OPCO)).thenReturn(book.flowsFor(OPCO, taxYear));
        return booked;
    }

    private static List<Money> deductiblePortions(InterCorporateLoanBook book, int year) {
        return book.fromAssociatedCorporations(HOLDCO, Year.of(year), _ -> false).stream()
                .map(IncomeFromAssociatedCorporation::getDeductiblePortion)
                .toList();
    }

    private static InterCorporateLoanBook book(Corporation lender, InterCorporateLoan loan) {
        return book(LocalDate.parse("2026-01-01"), lender, loan);
    }

    private static InterCorporateLoanBook book(LocalDate start, Corporation lender, InterCorporateLoan loan) {
        return book(start, List.of(lender, opco()), loan);
    }

    private static InterCorporateLoanBook book(
            LocalDate start, List<Corporation> corporations, InterCorporateLoan loan) {
        return book(start, corporations, loan, LastRunPools.NONE);
    }

    private static InterCorporateLoanBook book(
            LocalDate start, List<Corporation> corporations, InterCorporateLoan loan, LastRunPools pools) {
        var associations = mock(Associations.class);
        when(associations.groupOf(any(CorporationId.class), any(TaxYear.class))).thenReturn(Optional.of("group"));
        return new InterCorporateLoanBook(
                List.of(loan),
                Timeline.of(start, List.of()),
                mock(LifeEvents.class),
                associations,
                corporations,
                pools);
    }

    private static final class RecordingLoanPools implements LastRunPools {
        private final Map<Year, Map<LoanPaymentKey, Money>> active = new HashMap<>();
        private final Map<Year, Map<LoanPaymentKey, Money>> next = new HashMap<>();
        private final java.util.Set<Year> movedYears = new java.util.HashSet<>();

        @Override
        public SortedMap<LocalDate, Money> cdaBeforeDividends(CorporationId payer, Year year) {
            return Collections.emptySortedMap();
        }

        @Override
        public Map<LoanPaymentKey, Money> loanPayments(InterCorporateLoanId loanId, Year calendarYear) {
            return active.getOrDefault(calendarYear, Map.of());
        }

        @Override
        public void settledLoanPayments(
                InterCorporateLoanId loanId, Year calendarYear, Map<LoanPaymentKey, Money> settled) {
            next.put(calendarYear, Map.copyOf(settled));
        }

        @Override
        public void loanShortfallMoved(InterCorporateLoanId loanId, Year calendarYear, Money moved) {
            movedYears.add(calendarYear);
        }

        void nextRun() {
            active.putAll(next);
            next.clear();
            movedYears.clear();
        }
    }

    private static Corporation holdco() {
        return Corporation.builder().id(HOLDCO).name("HoldCo").build();
    }

    private static Corporation opco() {
        return Corporation.builder().id(OPCO).name("OpCo").build();
    }
}
