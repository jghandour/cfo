package com.jagsits.financial.planning.corporation.projector;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.BalanceSheet;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.InstalmentSchedule;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.corporation.model.Corporation;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for Stage 2D.2b-1 corporate projector statutory fixes: closed associate HST fiscal-year determination
 * (ETA s. 249(1)(b), SAR s. 2(3)(b)), provincial winding-up wage priority cap (OBCA s. 221(1)(b)), and Part III tax
 * paid on the T2054 election day rather than next year's balance-due day (ITA s. 184(2)).
 */
class CorporateProjectorDeparturesTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");

    @Test
    void lastFiscalYearPeriodEndingInShortensClosingAssociateAndSkipsPriorClosed() {
        var decCorp = Corporation.builder()
                .id(HOLDCO)
                .name("DecCo")
                .province(Province.ON)
                .build();
        var juneCorp = Corporation.builder()
                .id(CorporationId.of("june"))
                .name("JuneCo")
                .province(Province.ON)
                .taxYearEnd(MonthDay.parse("--06-30"))
                .build();
        var threshold = TaxYear.calendar(Year.of(2026));

        // Closed mid-year inside threshold -> short final fiscal year ending on closing day.
        assertThat(HstRequests.lastFiscalYearPeriodEndingIn(decCorp, threshold, LocalDate.parse("2026-04-30")))
                .contains(TaxYear.builder()
                        .start(LocalDate.parse("2026-01-01"))
                        .end(LocalDate.parse("2026-04-30"))
                        .build());

        // June 30 corp closing Sept 30 has TWO fiscal years ending in 2026; last one is the short July 1 - Sept 30.
        assertThat(HstRequests.lastFiscalYearPeriodEndingIn(juneCorp, threshold, LocalDate.parse("2026-09-30")))
                .contains(TaxYear.builder()
                        .start(LocalDate.parse("2026-07-01"))
                        .end(LocalDate.parse("2026-09-30"))
                        .build());

        // Closed before threshold began -> no fiscal year ending in threshold.
        assertThat(HstRequests.lastFiscalYearPeriodEndingIn(decCorp, threshold, LocalDate.parse("2025-12-31")))
                .isEmpty();
    }

    @Test
    void partIIITaxIsPaidOnElectionDayAndNotCarriedIntoNextOpening() {
        var electionDay = LocalDate.parse("2026-06-15");
        var partIII = Money.of(6_000);
        var payments = mock(InstalmentSchedule.class);
        when(payments.instalments()).thenReturn(List.of());
        when(payments.balance()).thenReturn(Money.of(1_200));
        when(payments.lastYearBalanceDue())
                .thenReturn(DueDay.builder()
                        .dueDate(LocalDate.parse("2026-02-28"))
                        .paymentDate(LocalDate.parse("2026-03-02"))
                        .build());

        var tax = mock(CorporateTax.class);
        when(tax.payments()).thenReturn(payments);
        when(tax.tables()).thenReturn(TablesUsed.NONE);
        when(tax.partIIITax()).thenReturn(partIII);
        when(tax.partIIITaxByDay()).thenReturn(Map.of(electionDay, partIII));
        when(tax.nextOpening())
                .thenReturn(Opening.builder()
                        .notional(NotionalAccounts.builder()
                                .grip(Money.ZERO)
                                .eligibleRdtoh(Money.ZERO)
                                .nonEligibleRdtoh(Money.ZERO)
                                .cda(Money.ZERO)
                                .cdaNetGains(Money.ZERO)
                                .cdaLifeInsurance(Money.ZERO)
                                .cdaCapitalDividendsReceived(Money.ZERO)
                                .cdaCapitalDividendsPaid(Money.ZERO)
                                .build())
                        .taxOwing(Money.of(1_200))
                        .partIIITaxOwing(partIII)
                        .build());

        var taxYear = TaxYear.calendar(Year.of(2026));
        var openInputs = CorporateYearInputs.builder()
                .taxYear(taxYear)
                .opened(taxYear.start())
                .openingCash(Money.of(50_000))
                .index(Factor.ONE)
                .yearFactor(Factor.ONE)
                .closes(LocalDate.MAX)
                .planned(List.of())
                .paidBeforeStart(List.of())
                .beforeStart(BusinessAccruals.BeforeStart.NONE)
                .slipsBeforeStart(Map.of())
                .remittancesDue(new TreeMap<>())
                .payrollTaxOwing(Money.ZERO)
                .payrollTaxInstalmentsBeforeStart(Money.ZERO)
                .build();
        var balances = CorporateBalances.builder()
                .cash(Money.of(50_000))
                .value(Money.ZERO)
                .costBase(Money.ZERO)
                .opening(Opening.builder().build())
                .precedingYear(false)
                .remittancesDue(new TreeMap<>())
                .taxInstalmentsDue(new TreeMap<>())
                .payrollTaxOwing(Money.ZERO)
                .salariesOwing(Money.ZERO)
                .shareholderLoans(Money.ZERO)
                .dueFromShareholders(Money.ZERO)
                .startBalanceSheet(BalanceSheet.builder().build())
                .startNetAssets(Money.of(50_000))
                .startShareholderLoans(Money.ZERO)
                .held(AllowanceAssets.NONE)
                .startHeld(AllowanceAssets.NONE)
                .statedCapitalRemoved(Money.ZERO)
                .debtRepaid(Money.ZERO)
                .capitalIssued(Money.ZERO)
                .build();

        var flows = CorporateTaxPayments.of(tax, HOLDCO, balances, openInputs);
        assertThat(flows)
                .filteredOn(CorporateFlow.PartIIITax.class::isInstance)
                .singleElement()
                .satisfies(f -> {
                    assertThat(f.date()).isEqualTo(electionDay);
                    assertThat(f.amount()).isEqualTo(partIII);
                });

        var nextOpening = NextOpening.of(
                tax,
                NextOpening.Changes.builder()
                        .reassessed(ReassessmentChange.NONE)
                        .closing(false)
                        .carryBackRefund(Money.ZERO)
                        .payersTax(Money.ZERO)
                        .instalmentsOverpaid(Money.ZERO)
                        .build());
        assertThat(nextOpening.getPartIIITaxOwing()).isEqualTo(Money.ZERO);
        assertThat(nextOpening.getTaxOwing()).isEqualTo(Money.of(1_200));

        // On closing, settledAtClose excludes Part III tax (already paid on election day).
        var closingInputs = openInputs.toBuilder().closes(taxYear.end()).build();
        assertThat(CorporateTaxPayments.settledAtClose(tax, closingInputs)).isEqualTo(Money.of(1_200));
    }

    @Test
    void provincialCorporationsStatuteCapsPriorityWagesAtThreeMonths() {
        assertThat(CorporationsStatute.of(Province.ON).windingUpPriorityWages(Money.of(120_000)))
                .isEqualTo(Money.of(30_000));
    }
}
