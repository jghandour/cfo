package com.jagsits.financial.planning.corporation.projector;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.corporate.tax.InstalmentSchedule;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.corporate.tax.T2Schedule53Lines;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.payroll.PayrollCalculator.PayrollResponse;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.payroll.PayrollTax;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A parent's row of net capital losses as the next January's reworks move them (F52): where a subsidiary wound up into
 * it passed losses it deducts in its year of receipt (s. 88(1.2), the winding-up commenced before that year began), its
 * own reworked return carries the change forward (its net capital losses and its rows', at the law's rate), so the
 * subsidiary's rework of its last year adds nothing to it again. No projection expresses it: the plan gives no
 * `windingUpCommenced`.
 */
class CorporationStateTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    /** The subsidiary's closing, before the parent's year open now began (January 1, 2026). */
    private static final LocalDate WOUND_UP = LocalDate.parse("2025-12-31");
    /** A June 30 parent's plan starts on its year's first day. */
    private static final LocalDate JULY_1_2026 = LocalDate.parse("2026-07-01");

    @Test
    void aSubsidiarysReworkMovesTheParentsRowOnceWhileItsOpeningCarriesTheRows() {
        var parent = state("""
                {"id": "holdco", "name": "HoldCo",
                 "opening": {"netCapitalLosses": {"2025-12-31": 5000}, "woundUpSubsidiaries": [{"taxableIncome": 0, "businessLimit": 0,
                   "distributionDate": "2026-12-31", "netCapitalLosses": {"2025-12-31": 1500}}]}}""");
        var subsidiary = state("""
                {"id": "opco", "name": "OpCo"}""");
        subsidiary.passLosses(parent, WOUND_UP);

        // The parent's 2026 return reworked: its net capital losses carried forward $1,000 less, its own and those
        // passed it as the subsidiary's reworked last year now leaves them.
        parent.reworked(YEAR, tax("5000", "6500"), tax("4000", "5500"));
        // The subsidiary's last year reworked: its own net capital losses $1,000 less too, the same change.
        subsidiary.reworked(YEAR, tax("2000", "2000"), tax("1000", "1000"));

        assertThat(parent.balances().opening().getNetCapitalLosses())
                .isEqualTo(Map.of(LocalDate.parse("2025-12-31"), Money.of("4000")));
    }

    @Test
    void onceThePassedLossesAreItsOwnTheSubsidiarysReworkMovesThem() {
        var parent = state("""
                {"id": "holdco", "name": "HoldCo", "opening": {"netCapitalLosses": {"2025-12-31": 3000}}}""");
        var subsidiary = state("""
                {"id": "opco", "name": "OpCo"}""");
        subsidiary.passLosses(parent, WOUND_UP);

        subsidiary.reworked(YEAR, tax("2000", "2000"), tax("1000", "1000"));

        assertThat(parent.balances().opening().getNetCapitalLosses())
                .isEqualTo(Map.of(LocalDate.parse("2025-12-31"), Money.of("2000")));
    }

    /**
     * A June 30 parent whose year July 1, 2026 to June 30, 2027 is open when its subsidiary winds up into it on
     * September 30, 2026: the losses are its own only for its years beginning after that (s. 88(1.1)), so the
     * subsidiary's last year reworked ($1,000 less of 2025's net capital losses) leaves its open year's opening alone
     * ($3,000 of 2025's, as the plan gave it) and moves its next: its return gives $3,000 of 2025's (stubbed), less the
     * $1,000, $2,000.
     */
    @Test
    void aReworkWhileTheParentsYearBeganBeforeTheWindingUpWaitsForItsNextOpening() {
        var parent = juneParent("""
                {"id": "holdco", "name": "HoldCo", "opening": {"netCapitalLosses": {"2025-06-30": 3000}}}""");
        var subsidiary = state("""
                {"id": "opco", "name": "OpCo"}""");
        subsidiary.passLosses(parent, LocalDate.parse("2026-09-30"));

        subsidiary.reworked(YEAR, tax("2000", "2000"), tax("1000", "1000"));

        assertThat(parent.balances().opening().getNetCapitalLosses())
                .isEqualTo(Map.of(LocalDate.parse("2025-06-30"), Money.of("3000")));

        closeJuneYear(parent, Map.of(LocalDate.parse("2025-06-30"), Money.of("3000")));

        assertThat(parent.balances().opening().getNetCapitalLosses())
                .isEqualTo(Map.of(LocalDate.parse("2025-06-30"), Money.of("2000")));
    }

    /**
     * The same parent, its subsidiary wound up on June 15, 2026, before its open year began July 1, 2026: the losses
     * are its own in that year, so the rework moves its opening at once, $3,000 less $1,000.
     */
    @Test
    void aReworkAfterTheParentsYearBeganMovesItsOpeningAtOnce() {
        var parent = juneParent("""
                {"id": "holdco", "name": "HoldCo", "opening": {"netCapitalLosses": {"2025-06-30": 3000}}}""");
        var subsidiary = state("""
                {"id": "opco", "name": "OpCo"}""");
        subsidiary.passLosses(parent, LocalDate.parse("2026-06-15"));

        subsidiary.reworked(YEAR, tax("2000", "2000"), tax("1000", "1000"));

        assertThat(parent.balances().opening().getNetCapitalLosses())
                .isEqualTo(Map.of(LocalDate.parse("2025-06-30"), Money.of("2000")));
    }

    /**
     * Its losses passed, the subsidiary's opening keeps no rate of a loss year it no longer carries: its June 30, 2027
     * return gave $3,000 of 2025's at a blended 60% (stubbed), and both go.
     */
    @Test
    void passingItsLossesClearsTheirInclusionRates() {
        var parent = state("""
                {"id": "holdco", "name": "HoldCo"}""");
        var subsidiary = juneParent("""
                {"id": "opco", "name": "OpCo"}""");
        closeJuneYear(
                subsidiary,
                Map.of(LocalDate.parse("2025-06-30"), Money.of("3000")),
                Map.of(LocalDate.parse("2025-06-30"), Rate.of("0.6")));
        assertThat(subsidiary.balances().opening().getNetCapitalLossInclusionRates())
                .isEqualTo(Map.of(LocalDate.parse("2025-06-30"), Rate.of("0.6")));

        subsidiary.passLosses(parent, LocalDate.parse("2027-06-30"));

        assertThat(subsidiary.balances().opening().getNetCapitalLosses()).isEmpty();
        assertThat(subsidiary.balances().opening().getNetCapitalLossInclusionRates())
                .isEmpty();
    }

    /**
     * A June 30 year still open as the household's 2027 starts learns 2027's payroll then (Prepared.paid): its payroll
     * tax flows become what they are given both calendar years at once, as PayrollTaxFlowsTest's June 30 case has them.
     * The year July 1, 2026 to June 30, 2027, the plan starting on its first day: 2026's EHT ($8,580) booked December
     * 31, 2026, its August 15 instalment ($9,000) and its return's refund on March 15, 2027 (-$9,420) paid in it; 2027's
     * February 15 instalment ($3,000) too, once 2027's payroll is given, and not before; its July 15 one is the next
     * year's.
     */
    @Test
    void aYearOpenAcrossCalendarYearsTakesTheNextYearsPayrollTaxByDate() {
        var taxYear = TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30"));
        var march15 = LocalDate.parse("2027-03-15");
        var tax2026 = payrollTax(
                Money.of(8_580),
                Map.of(LocalDate.parse("2026-06-15"), Money.of(9_000), LocalDate.parse("2026-08-15"), Money.of(9_000)),
                Money.of(-9_420),
                march15);
        var tax2027 = payrollTax(
                Money.of(6_000),
                Map.of(LocalDate.parse("2027-02-15"), Money.of(3_000), LocalDate.parse("2027-07-15"), Money.of(3_000)),
                Money.ZERO,
                LocalDate.parse("2028-03-15"));
        var paid2026 = paid(Year.of(2026), tax2026);
        var paid2027 = paid(Year.of(2027), tax2027);

        var learning = prepare(juneParent(JUNE_CORPORATION), taxYear, Map.of(Year.of(2026), paid2026));
        var before = payrollTaxFlows(learning.inputs(List.of()));
        learning.paid(paid2027);
        var learnt = payrollTaxFlows(learning.inputs(List.of()));
        var both = payrollTaxFlows(
                prepare(juneParent(JUNE_CORPORATION), taxYear, Map.of(Year.of(2026), paid2026, Year.of(2027), paid2027))
                        .inputs(List.of()));

        var february = remittance(LocalDate.parse("2027-02-15"), Money.of(3_000));
        assertThat(before).doesNotContain(february);
        assertThat(learnt)
                .contains(
                        february,
                        remittance(LocalDate.parse("2026-08-15"), Money.of(9_000)),
                        remittance(march15, Money.of(-9_420)))
                .doesNotContain(remittance(LocalDate.parse("2027-07-15"), Money.of(3_000)))
                .containsExactlyInAnyOrderElementsOf(both);
        assertThat(learnt)
                .filteredOn(f -> f instanceof CorporateFlow.PayrollTax)
                .extracting(CorporateFlow::date, CorporateFlow::amount)
                .containsExactly(tuple(LocalDate.parse("2026-12-31"), Money.of(8_580)));
    }

    private static final String JUNE_CORPORATION = """
            {"id": "opco", "name": "OpCo"}""";

    private static CorporationState.Prepared prepare(
            CorporationState state, TaxYear taxYear, Map<Year, CorporatePayrolls.Paid> paid) {
        return state.prepare(CorporationState.PrepareInputs.builder()
                .taxYear(taxYear)
                .timeline(Timeline.of(JULY_1_2026, List.of()))
                .market(CorporateYearRuns.market())
                .corporateHst(new CorporateHst(mock(HstCalculator.class)))
                .hstAssociates(_ -> List.of())
                .paid(paid)
                .instalmentsCache(CorporateTaxPayments.instalmentsCache(mock(CorporateTaxRules.class)))
                .build());
    }

    private static List<CorporateFlow> payrollTaxFlows(CorporateYearInputs inputs) {
        return inputs.planned().stream()
                .filter(f -> f instanceof CorporateFlow.PayrollTax || f instanceof CorporateFlow.PayrollRemittance)
                .toList();
    }

    private static CorporateFlow remittance(LocalDate date, Money amount) {
        return CorporateFlow.PayrollRemittance.builder()
                .date(date)
                .amount(amount)
                .corporationId(CorporationId.of("opco"))
                .build();
    }

    /** A calendar year's EHT return: its tax, its instalments by day, its balance and the day it's due. */
    private static PayrollTax payrollTax(Money tax, Map<LocalDate, Money> instalments, Money balance, LocalDate due) {
        var payrollTax = mock(PayrollTax.class);
        when(payrollTax.tax()).thenReturn(tax);
        when(payrollTax.remuneration()).thenReturn(Money.of(1_440_000));
        when(payrollTax.balanceDue()).thenReturn(balance);
        when(payrollTax.due())
                .thenReturn(DueDay.builder().dueDate(due).paymentDate(due).build());
        when(payrollTax.tables()).thenReturn(TablesUsed.NONE);
        var each = new TreeMap<>(instalments)
                .entrySet().stream()
                        .map(e -> {
                            var instalment = mock(PayrollTax.Instalment.class);
                            when(instalment.dueDate()).thenReturn(e.getKey());
                            when(instalment.paymentDate()).thenReturn(e.getKey());
                            when(instalment.amount()).thenReturn(e.getValue());
                            return instalment;
                        })
                        .toList();
        doReturn(each).when(payrollTax).instalments();
        return payrollTax;
    }

    private static CorporatePayrolls.Paid paid(Year year, PayrollTax tax) {
        var response = mock(PayrollResponse.class);
        when(response.payrollTax()).thenReturn(tax);
        return CorporatePayrolls.Paid.builder()
                .year(year)
                .request(mock(PayrollRequest.class))
                .response(response)
                .build();
    }

    /** A corporation whose years end June 30, its plan starting July 1, 2026, its year's first day. */
    private static CorporationState juneParent(String json) {
        var tree = Json.mapper().readTree(json);
        var corporation = withChequing(tree).withTaxYearEnd(MonthDay.parse("--06-30"));
        return CorporateYearRuns.state(corporation, JULY_1_2026);
    }

    private static void closeJuneYear(CorporationState state, Map<LocalDate, Money> netCapitalLosses) {
        closeJuneYear(state, netCapitalLosses, Map.of());
    }

    /**
     * Its year July 1, 2026 to June 30, 2027 opened with no flows and closed with a stubbed return whose next opening
     * carries these net capital losses at these rates, nothing else.
     */
    private static void closeJuneYear(
            CorporationState state, Map<LocalDate, Money> netCapitalLosses, Map<LocalDate, Rate> rates) {
        var taxYear = TaxYear.builder()
                .start(JULY_1_2026)
                .end(LocalDate.parse("2027-06-30"))
                .build();
        var year = state.prepare(CorporationState.PrepareInputs.builder()
                        .taxYear(taxYear)
                        .timeline(Timeline.of(JULY_1_2026, List.of()))
                        .market(CorporateYearRuns.market())
                        .corporateHst(new CorporateHst(mock(HstCalculator.class)))
                        .hstAssociates(_ -> List.of())
                        .paid(Map.of())
                        .instalmentsCache(CorporateTaxPayments.instalmentsCache(mock(CorporateTaxRules.class)))
                        .build())
                .open(List.of(), null);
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
        when(tax.netCapitalLosses()).thenReturn(netCapitalLosses);
        when(tax.netCapitalLossesCarriedForward()).thenReturn(netCapitalLosses);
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
                        .netCapitalLosses(netCapitalLosses)
                        .netCapitalLossInclusionRates(rates)
                        .taxYearStart(JULY_1_2026)
                        .build());
        state.close(
                Year.of(2027),
                year,
                tax,
                CorporationState.CarriedBack.builder()
                        .lossCarryBack(LossCarryBack.builder()
                                .netCapitalLosses(Map.of())
                                .nonCapitalLosses(Map.of())
                                .refund(Money.ZERO)
                                .build())
                        .notional(ReassessmentChange.NONE)
                        .build(),
                CorporationState.ByPayers.NONE);
    }

    private static CorporateTax tax(String netCapitalLosses, String carriedForward) {
        var tax = mock(CorporateTax.class);
        when(tax.netTax()).thenReturn(Money.ZERO);
        when(tax.netCapitalLosses()).thenReturn(Map.of(LocalDate.parse("2025-12-31"), Money.of(netCapitalLosses)));
        when(tax.netCapitalLossesCarriedForward())
                .thenReturn(Map.of(LocalDate.parse("2025-12-31"), Money.of(carriedForward)));
        when(tax.nonCapitalLosses()).thenReturn(Money.ZERO);
        when(tax.nonCapitalLossesByYear()).thenReturn(Map.of());
        return tax;
    }

    /** The corporation of this JSON with a chequing account, its cash-flow account. */
    private static Corporation withChequing(JsonNode tree) {
        ((ObjectNode) tree)
                .putArray("accounts")
                .addObject()
                .put("id", tree.get("id").asString() + "-chequing")
                .put("name", "Chequing")
                .put("_type", "CHEQUING")
                .put("cashFlowAccount", true)
                .put("balance", 0)
                .put("minimumBalance", 0)
                .put("annualReturnRate", 0);
        return Json.mapper().treeToValue(tree, Corporation.class);
    }

    private static CorporationState state(String json) {
        var corporation = withChequing(Json.mapper().readTree(json));
        return new CorporationState(
                CorporateYearRuns.facts(corporation, LocalDate.parse("2026-01-01")),
                CorporateYearRuns.policies(LossHarvesting.ON),
                Market.constant(
                        Assumptions.builder()
                                .inflationRate(Rate.ZERO)
                                .wageGrowthRate(Rate.ZERO)
                                .shelterRate(Rate.ZERO)
                                .indexationRate(Rate.ZERO)
                                .build(),
                        YEAR),
                mock(TradeRecord.class),
                new InterCorporateLoanBook(
                        List.of(),
                        Timeline.of(YEAR.atDay(1), List.of()),
                        mock(LifeEvents.class),
                        mock(Associations.class),
                        List.of(corporation)));
    }
}
