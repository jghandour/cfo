package com.jagsits.financial.planning.corporation.projector;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.corporate.tax.InstalmentSchedule;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.corporate.tax.T2Schedule53Lines;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A corporation whose taxation years end June 30 (s. 249(1)(a)) closes its year July 1, 2026 to June 30, 2027, reported
 * in 2027 (s. 249(1.1)), and opens the next on July 1, 2027 with what the close carried: its cash, its return's pools
 * and balance, and its opening's line 060 for the year before.
 */
class CorporateFiscalYearCloseTest implements WithAssertions {

    private static final String HOLDCO = """
            {
              "id": "holdco",
              "name": "HoldCo",
              "accounts": [
                {"id": "cash", "name": "Cash", "_type": "CHEQUING", "cashFlowAccount": true, "balance": 10000,
                 "minimumBalance": 0, "annualReturnRate": 0}
              ]
            }
            """;

    private static final LocalDate JULY_1_2026 = LocalDate.parse("2026-07-01");

    /**
     * Its plan starts July 1, 2026, its first day: $10,000 of cash earning nothing, no business, no flows. Its return
     * is stubbed (the calculator isn't what's tested), its next opening a GRIP of $1,000, a CDA of $2,500, $300 owing
     * and line 060 July 1, 2026, which the close carries as the return gives them (nothing it adds moves them here). What
     * is asserted is the dates and the cash: the year's row's lines 060 and 061 July 1, 2026 and June 30, 2027, its cash
     * $10,000 carried to the next opening with those pools; the next year July 1, 2027 to June 30, 2028
     * (Corporation.taxYearAfter), opened on its first day with the $10,000, its year factor one.
     */
    @Test
    void aJune30YearClosedOpensTheNextOnJuly1WithWhatItCarried() {
        var corporation = CorporateYearRuns.endingJune30(HOLDCO);
        var state = CorporateYearRuns.state(corporation, JULY_1_2026);
        var timeline = Timeline.of(JULY_1_2026, List.of());
        var hst = new CorporateHst(mock(HstCalculator.class));
        var instalments = CorporateTaxPayments.instalmentsCache(mock(CorporateTaxRules.class));
        var taxYear = corporation.taxYearEndingIn(Year.of(2027));
        assertThat(taxYear.start()).isEqualTo(JULY_1_2026);
        assertThat(taxYear.end()).isEqualTo(LocalDate.parse("2027-06-30"));

        var year = state.prepare(CorporationState.PrepareInputs.builder()
                        .taxYear(taxYear)
                        .timeline(timeline)
                        .market(CorporateYearRuns.market())
                        .corporateHst(hst)
                        .hstAssociates(_ -> List.of())
                        .paid(Map.of())
                        .instalmentsCache(instalments)
                        .build())
                .open(List.of(), null);
        var row = state.close(
                Year.of(2027),
                year,
                tax(),
                CorporationState.CarriedBack.builder()
                        .lossCarryBack(LossCarryBack.builder()
                                .netCapitalLosses(Map.of())
                                .nonCapitalLosses(Map.of())
                                .refund(Money.ZERO)
                                .build())
                        .notional(ReassessmentChange.NONE)
                        .build(),
                CorporationState.ByPayers.NONE);

        assertThat(row.taxYearStart()).isEqualTo(JULY_1_2026);
        assertThat(row.taxYearEnd()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(row.cash()).isEqualTo(Money.of(10_000));
        var carried = state.balances();
        assertThat(carried.cash()).isEqualTo(Money.of(10_000));
        assertThat(carried.opening().getNotional().grip()).isEqualTo(Money.of(1_000));
        assertThat(carried.opening().getNotional().cda()).isEqualTo(Money.of(2_500));
        assertThat(carried.opening().getTaxOwing()).isEqualTo(Money.of(300));
        assertThat(carried.opening().findTaxYearStart()).contains(JULY_1_2026);

        var next = corporation.taxYearAfter(taxYear);
        assertThat(next)
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2027-07-01"))
                        .end(LocalDate.parse("2028-06-30"))
                        .build());
        var opened = state.prepare(CorporationState.PrepareInputs.builder()
                        .taxYear(next)
                        .timeline(timeline)
                        .market(CorporateYearRuns.market())
                        .corporateHst(hst)
                        .hstAssociates(_ -> List.of())
                        .paid(Map.of())
                        .instalmentsCache(instalments)
                        .build())
                .inputs(List.of());
        assertThat(opened.taxYear()).isEqualTo(next);
        assertThat(opened.opened()).isEqualTo(LocalDate.parse("2027-07-01"));
        assertThat(opened.openingCash()).isEqualTo(Money.of(10_000));
        assertThat(opened.yearFactor()).isEqualTo(Factor.ONE);
    }

    /**
     * The smallest return the close reads: its next opening (the pools, the balance and line 060), no instalments, no
     * balance, no tables, no losses, Schedule 53's B nil.
     */
    private static CorporateTax tax() {
        var payments = mock(InstalmentSchedule.class);
        when(payments.instalments()).thenReturn(List.of());
        when(payments.balance()).thenReturn(Money.ZERO);
        when(payments.lastYearBalance()).thenReturn(Money.ZERO);
        var schedule53 = mock(T2Schedule53Lines.class);
        when(schedule53.futureTaxConsequences()).thenReturn(Money.ZERO);
        var tax = mock(CorporateTax.class);
        when(tax.payments()).thenReturn(payments);
        when(tax.schedule53()).thenReturn(schedule53);
        when(tax.tables()).thenReturn(TablesUsed.NONE);
        when(tax.partIIITax()).thenReturn(Money.ZERO);
        when(tax.partIIITaxByDay()).thenReturn(Map.of());
        when(tax.netCapitalLosses()).thenReturn(Map.of());
        when(tax.netCapitalLossesCarriedForward()).thenReturn(Map.of());
        when(tax.nextOpening())
                .thenReturn(Opening.builder()
                        .notional(NotionalAccounts.builder()
                                .grip(Money.of(1_000))
                                .eligibleRdtoh(Money.ZERO)
                                .nonEligibleRdtoh(Money.ZERO)
                                .cda(Money.of(2_500))
                                .cdaNetGains(Money.ZERO)
                                .cdaLifeInsurance(Money.ZERO)
                                .cdaCapitalDividendsReceived(Money.ZERO)
                                .cdaCapitalDividendsPaid(Money.ZERO)
                                .build())
                        .taxOwing(Money.of(300))
                        .taxYearStart(JULY_1_2026)
                        .build());
        return tax;
    }
}
