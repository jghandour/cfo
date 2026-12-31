package com.jagsits.financial.planning.corporation.projector;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.payroll.PayrollCalculator.PayrollResponse;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.payroll.PayrollTax;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A return's balance overpaid (line 7 negative: instalments of $9,000 against $8,580 of tax) is refunded with the
 * return, on its day: a remittance's negative, cash in.
 */
class PayrollTaxFlowsTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final Year Y2026 = Year.of(2026);
    private static final LocalDate JANUARY_1 = LocalDate.parse("2026-01-01");
    private static final LocalDate JUNE_15 = LocalDate.parse("2026-06-15");
    private static final Money TAX = Money.of(8_580);
    private static final Money INSTALMENT = Money.of(9_000);
    private static final Money OVERPAID = Money.of(-420);

    @Test
    void aReturnDueInTheYearRefundsItsOverpaymentThen() {
        var due = LocalDate.parse("2026-08-10");

        var owed = PayrollTaxFlows.of(PayrollTaxFlows.Inputs.builder()
                .taxYear(TaxYear.calendar(Y2026))
                .opened(JANUARY_1)
                .planStart(JANUARY_1)
                .id(OPCO)
                .payrolls(paid(Y2026, overpaid(due)))
                .lastYearOwing(Money.ZERO)
                .build());

        assertThat(owed.flows())
                .contains(remittance(JUNE_15, INSTALMENT), remittance(due, OVERPAID))
                .hasSize(3);
        assertThat(owed.owing()).isEqualTo(Money.ZERO);
        assertThat(owed.owingDue()).isNull();
    }

    @Test
    void aReturnDueNextYearRefundsItsOverpaymentOnItsDay() {
        var due = LocalDate.parse("2027-03-15");

        var owed = PayrollTaxFlows.of(PayrollTaxFlows.Inputs.builder()
                .taxYear(TaxYear.calendar(Y2026))
                .opened(JANUARY_1)
                .planStart(JANUARY_1)
                .id(OPCO)
                .payrolls(paid(Y2026, overpaid(due)))
                .lastYearOwing(Money.ZERO)
                .build());
        var next = PayrollTaxFlows.of(PayrollTaxFlows.Inputs.builder()
                .taxYear(TaxYear.calendar(Year.of(2027)))
                .opened(LocalDate.parse("2027-01-01"))
                .planStart(JANUARY_1)
                .id(OPCO)
                .payrolls(Map.of())
                .lastYearOwing(owed.owing())
                .lastYearOwingDue(owed.owingDue())
                .build());

        assertThat(owed.flows()).doesNotContain(remittance(due, OVERPAID));
        assertThat(owed.owing()).isEqualTo(OVERPAID);
        assertThat(owed.owingDue()).isEqualTo(due);
        assertThat(next.flows()).containsExactly(remittance(due, OVERPAID));
        assertThat(next.flows().getFirst().cashMoved()).isEqualTo(Money.of(420));
    }

    /**
     * A taxation year ending June 30, 2027 (July 1, 2026 to June 30, 2027) deducts the 2026 tax, the calendar year's
     * (EHT Act s. 2.1, s. 5(1)), booked on December 31, 2026, the day it holds, and pays what of each calendar year's
     * falls on its days, given both years' payrolls:
     *
     * <ul>
     *   <li>2026's ($8,580): its June 15, 2026 instalment ($9,000) is the year before's, ending June 30, 2026, which
     *       the plan runs; its August 15 instalment ($9,000) is paid in it, and the return's balance due March 15, 2027
     *       ($8,580 − $18,000 = −$9,420, refunded) too, so nothing is left owing;
     *   <li>2027's ($6,000): its February 15, 2027 instalment ($3,000) is paid in it; its July 15 one ($3,000) and its
     *       balance are the next taxation year's, which books 2027's tax, so none is owed at this one's end.
     * </ul>
     */
    @Test
    void aJune30YearPaysEachCalendarYearsPayrollTaxByDate() {
        var taxYear = TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30"));
        var due = LocalDate.parse("2027-03-15");
        var august = LocalDate.parse("2026-08-15");
        var february = LocalDate.parse("2027-02-15");
        var tax2026 = new Stub(
                TAX,
                List.of(new Paid(JUNE_15, INSTALMENT), new Paid(august, INSTALMENT)),
                Money.of(-9_420),
                DueDay.builder().dueDate(due).paymentDate(due).build());
        var due2027 = LocalDate.parse("2028-03-15");
        var tax2027 = new Stub(
                Money.of(6_000),
                List.of(new Paid(february, Money.of(3_000)), new Paid(LocalDate.parse("2027-07-15"), Money.of(3_000))),
                Money.ZERO,
                DueDay.builder().dueDate(due2027).paymentDate(due2027).build());
        var payrolls = new LinkedHashMap<Year, CorporatePayrolls.Paid>();
        payrolls.putAll(paid(Y2026, tax2026));
        payrolls.putAll(paid(Year.of(2027), tax2027));

        assertThat(PayrollTaxFlows.calendarYear(taxYear)).isEqualTo(Y2026);
        var owed = PayrollTaxFlows.of(PayrollTaxFlows.Inputs.builder()
                .taxYear(taxYear)
                .opened(taxYear.start())
                .planStart(JANUARY_1)
                .id(OPCO)
                .payrolls(payrolls)
                .lastYearOwing(Money.ZERO)
                .build());

        assertThat(owed.flows())
                .containsExactly(
                        remittance(february, Money.of(3_000)),
                        CorporateFlow.PayrollTax.builder()
                                .date(LocalDate.parse("2026-12-31"))
                                .amount(TAX)
                                .corporationId(OPCO)
                                .tables(TablesUsed.NONE)
                                .build(),
                        remittance(august, INSTALMENT),
                        remittance(due, Money.of(-9_420)));
        assertThat(owed.instalmentsOwing()).isEmpty();
        assertThat(owed.instalmentsBeforeStart()).isEqualTo(Money.ZERO);
        assertThat(owed.owing()).isEqualTo(Money.ZERO);
    }

    /**
     * The plan starting July 1, 2026, the taxation year's first day, 2026's June 15 instalment ($9,000) was paid before
     * the plan's start, not by a year it runs.
     */
    @Test
    void aJune30YearsBookedInstalmentBeforeThePlanIsBeforeStart() {
        var taxYear = TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30"));
        var due = LocalDate.parse("2027-03-15");

        var owed = PayrollTaxFlows.of(PayrollTaxFlows.Inputs.builder()
                .taxYear(taxYear)
                .opened(taxYear.start())
                .planStart(taxYear.start())
                .id(OPCO)
                .payrolls(paid(Y2026, overpaid(due)))
                .lastYearOwing(Money.ZERO)
                .build());

        assertThat(owed.instalmentsBeforeStart()).isEqualTo(INSTALMENT);
        assertThat(owed.flows()).doesNotContain(remittance(JUNE_15, INSTALMENT));
    }

    /**
     * A calendar year books its own; so does a year ending June 30 the calendar year it begins in, and a short year.
     */
    @Test
    void aTaxationYearBooksTheCalendarYearItBeginsIn() {
        assertThat(PayrollTaxFlows.calendarYear(TaxYear.calendar(Y2026))).isEqualTo(Y2026);
        assertThat(PayrollTaxFlows.calendarYear(TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30"))))
                .isEqualTo(Y2026);
        assertThat(PayrollTaxFlows.calendarYear(TaxYear.calendar(Y2026).toBuilder()
                        .end(LocalDate.parse("2026-09-30"))
                        .build()))
                .isEqualTo(Y2026);
    }

    /**
     * A closing taxation year spanning January 1 (July 1, 2026 to June 30, 2027, closing June 15, 2027) books both
     * 2026's EHT on December 31, 2026 and 2027's EHT on its last day (June 30, 2027), pays 2027's instalments due
     * inside the year, and leaves 2027's unpaid instalment (July 15) and balance due (July 25) to settle at close.
     */
    @Test
    void aClosingYearSpanningJanuaryOneBooksBothCalendarYearsPayrollTax() {
        var taxYear = TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30"));
        var closingDay = LocalDate.parse("2027-06-15");
        var due2026 = LocalDate.parse("2027-03-15");
        var august = LocalDate.parse("2026-08-15");
        var tax2026 = new Stub(
                TAX,
                List.of(new Paid(JUNE_15, INSTALMENT), new Paid(august, INSTALMENT)),
                Money.of(-9_420),
                DueDay.builder().dueDate(due2026).paymentDate(due2026).build());
        var february = LocalDate.parse("2027-02-15");
        var july15 = LocalDate.parse("2027-07-15");
        var due2027 = LocalDate.parse("2027-07-25");
        var tax2027 = new Stub(
                Money.of(6_000),
                List.of(new Paid(february, Money.of(3_000)), new Paid(july15, Money.of(2_000))),
                Money.of(1_000),
                DueDay.builder().dueDate(due2027).paymentDate(due2027).build());
        var payrolls = new LinkedHashMap<Year, CorporatePayrolls.Paid>();
        payrolls.putAll(paid(Y2026, tax2026));
        payrolls.putAll(paid(Year.of(2027), tax2027));

        var owed = PayrollTaxFlows.of(PayrollTaxFlows.Inputs.builder()
                .taxYear(taxYear)
                .opened(taxYear.start())
                .planStart(JANUARY_1)
                .id(OPCO)
                .payrolls(payrolls)
                .lastYearOwing(Money.ZERO)
                .closingDay(closingDay)
                .build());

        assertThat(owed.flows())
                .contains(
                        CorporateFlow.PayrollTax.builder()
                                .date(LocalDate.parse("2026-12-31"))
                                .amount(TAX)
                                .corporationId(OPCO)
                                .tables(TablesUsed.NONE)
                                .build(),
                        CorporateFlow.PayrollTax.builder()
                                .date(LocalDate.parse("2027-06-30"))
                                .amount(Money.of(6_000))
                                .corporationId(OPCO)
                                .tables(TablesUsed.NONE)
                                .build(),
                        remittance(february, Money.of(3_000)),
                        remittance(august, INSTALMENT),
                        remittance(due2026, Money.of(-9_420)));
        assertThat(owed.instalmentsOwing()).containsExactly(Map.entry(july15, Money.of(2_000)));
        assertThat(owed.owing()).isEqualTo(Money.of(1_000));
        assertThat(owed.owingDue()).isEqualTo(due2027);
    }

    /**
     * A short closing taxation year ending before December 31 (July 1 to September 30, 2026, closing September 30)
     * books its calendar year's EHT on its last day (September 30, not December 31) and leaves the return's balance due
     * November 9 in {@code owing} to settle at close.
     */
    @Test
    void aShortClosingYearEndingBeforeDecember31BooksPayrollTaxOnItsLastDay() {
        var taxYear = TaxYear.builder()
                .start(LocalDate.parse("2026-07-01"))
                .end(LocalDate.parse("2026-09-30"))
                .build();
        var closingDay = LocalDate.parse("2026-09-30");
        var august = LocalDate.parse("2026-08-15");
        var due = LocalDate.parse("2026-11-09");
        var tax2026 = new Stub(
                Money.of(4_000),
                List.of(new Paid(august, Money.of(2_500))),
                Money.of(1_500),
                DueDay.builder().dueDate(due).paymentDate(due).build());

        var owed = PayrollTaxFlows.of(PayrollTaxFlows.Inputs.builder()
                .taxYear(taxYear)
                .opened(taxYear.start())
                .planStart(JANUARY_1)
                .id(OPCO)
                .payrolls(paid(Y2026, tax2026))
                .lastYearOwing(Money.ZERO)
                .closingDay(closingDay)
                .build());

        assertThat(owed.flows())
                .containsExactly(
                        CorporateFlow.PayrollTax.builder()
                                .date(closingDay)
                                .amount(Money.of(4_000))
                                .corporationId(OPCO)
                                .tables(TablesUsed.NONE)
                                .build(),
                        remittance(august, Money.of(2_500)));
        assertThat(owed.owing()).isEqualTo(Money.of(1_500));
        assertThat(owed.owingDue()).isEqualTo(due);
    }

    private static Map<Year, CorporatePayrolls.Paid> paid(Year year, PayrollTax tax) {
        var response = mock(PayrollResponse.class);
        when(response.payrollTax()).thenReturn(tax);
        return Map.of(
                year,
                CorporatePayrolls.Paid.builder()
                        .year(year)
                        .request(mock(PayrollRequest.class))
                        .response(response)
                        .build());
    }

    private static CorporateFlow remittance(LocalDate date, Money amount) {
        return CorporateFlow.PayrollRemittance.builder()
                .date(date)
                .amount(amount)
                .corporationId(OPCO)
                .build();
    }

    private static PayrollTax overpaid(LocalDate due) {
        return overpaid(due, JUNE_15);
    }

    private static PayrollTax overpaid(LocalDate due, LocalDate instalment) {
        return new Stub(
                TAX,
                List.of(new Paid(instalment, INSTALMENT)),
                OVERPAID,
                DueDay.builder().dueDate(due).paymentDate(due).build());
    }

    private record Paid(LocalDate paymentDate, Money amount) implements PayrollTax.Instalment {
        @Override
        public LocalDate dueDate() {
            return paymentDate;
        }
    }

    private record Stub(Money tax, List<Paid> instalments, Money balanceDue, DueDay due) implements PayrollTax {
        @Override
        public Money remuneration() {
            return Money.of(1_440_000);
        }

        @Override
        public Money exemption() {
            return Money.of(1_000_000);
        }

        @Override
        public Rate rate() {
            return Rate.of("0.0195");
        }

        @Override
        public List<? extends Group> groups() {
            return List.of();
        }

        @Override
        public TablesUsed tables() {
            return TablesUsed.NONE;
        }
    }
}
