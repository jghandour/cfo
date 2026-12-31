package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.account.AccountLedger;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class CorporateTaxYearProjectionTest implements WithAssertions {

    private static final String HOLDCO = """
            {
              "id": "holdco",
              "name": "HoldCo",
              "accounts": [
                {
                  "id": "cash",
                  "name": "Cash",
                  "_type": "CHEQUING",
                  "cashFlowAccount": true,
                  "balance": 10000,
                  "minimumBalance": 0,
                  "annualReturnRate": 0
                }
              ]
            }
            """;

    @Test
    void runRejectsFlowDatedBeforeOpening() {
        var state = CorporateYearRuns.state(HOLDCO);
        var closedYearFlow = CorporateFlow.BusinessIncome.builder()
                .date(LocalDate.parse("2025-12-31"))
                .amount(Money.of("100"))
                .corporationId(CorporationId.of("holdco"))
                .build();
        var inputs = CorporateYearRuns.inputs(List.of(closedYearFlow));

        assertThatThrownBy(() -> CorporateYearRuns.begin(state, inputs, CorporationId.of("holdco")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("A year's run holds only its own days");
    }

    /**
     * A year ending June 30 runs July 1 to June 30: a flow on each of those days is its own, the run finishing at the end
     * of June 30 (its next day July 1, the next year's first), and one on the day before or after is another year's.
     */
    @Test
    void aJune30YearRunsJuly1ToJune30() {
        var state = CorporateYearRuns.state(HOLDCO);
        var id = CorporationId.of("holdco");
        var taxYear = TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30"));
        var first = income(LocalDate.parse("2026-07-01"), "100");
        var last = income(LocalDate.parse("2027-06-30"), "200");
        var inputs = CorporateYearRuns.inputs(List.of(first, last)).toBuilder()
                .taxYear(taxYear)
                .opened(taxYear.start())
                .build();

        assertThat(inputs.filedTaxYear().start()).isEqualTo(LocalDate.parse("2026-07-01"));
        assertThat(inputs.filedTaxYear().end()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(inputs.runEnds()).isEqualTo(LocalDate.parse("2027-07-01"));
        var run = CorporateYearRuns.begin(state, inputs, id);
        run.finish();
        assertThat(run.booked().flows()).contains(first, last);
        assertThat(run.cashLedgers()).extracting(AccountLedger::balance).containsExactly(Money.of("10300"));

        for (var other : List.of(LocalDate.parse("2026-06-30"), LocalDate.parse("2027-07-01"))) {
            var outside =
                    inputs.toBuilder().planned(List.of(income(other, "100"))).build();
            assertThatThrownBy(() -> CorporateYearRuns.begin(state, outside, id))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("A year's run holds only its own days");
        }
    }

    private static CorporateFlow income(LocalDate day, String amount) {
        return CorporateFlow.BusinessIncome.builder()
                .date(day)
                .amount(Money.of(amount))
                .corporationId(CorporationId.of("holdco"))
                .build();
    }

    @Test
    void inputsFiledTaxYearReturnsLines060And061() {
        var calendar = CorporateYearRuns.inputs(List.of());
        assertThat(calendar.filedTaxYear()).isEqualTo(TaxYear.calendar(CorporateYearRuns.YEAR));

        var shortYear =
                calendar.toBuilder().endsOn(LocalDate.parse("2026-06-30")).build();
        assertThat(shortYear.filedTaxYear().start()).isEqualTo(LocalDate.parse("2026-01-01"));
        assertThat(shortYear.filedTaxYear().end()).isEqualTo(LocalDate.parse("2026-06-30"));
        assertThat(shortYear.runEnds()).isEqualTo(LocalDate.parse("2026-06-30"));
    }

    /**
     * A first year opened mid-year is the part of its taxation year left, over the year's days: for a calendar year, in
     * a common and a leap year, the calendar year's fraction as before (and a wind-up's short year too); for a year
     * ending June 30, 2028, opened October 1, 2027, its 274 days over the 366 it holds with February 29, 2028, where the
     * opening day's calendar year would give 365.
     */
    @Test
    void aFirstYearIsItsDaysOverTheTaxationYears() {
        for (var opened : List.of(LocalDate.parse("2026-07-15"), LocalDate.parse("2028-03-10"))) {
            var calendar = TaxYear.calendar(Year.from(opened));
            assertThat(CorporationState.yearFactor(calendar, opened, null))
                    .isEqualTo(Factor.of(
                            Years.fractionBetween(opened, calendar.end().plusDays(1))));
            var windUp = LocalDate.parse(Year.from(opened) + "-11-01");
            assertThat(CorporationState.yearFactor(calendar, opened, windUp))
                    .isEqualTo(Factor.of(Years.fractionBetween(opened, windUp)));
            assertThat(CorporationState.yearFactor(calendar, calendar.start(), null))
                    .isEqualTo(Factor.ONE);
        }

        var june30 = TaxYear.endingIn(Year.of(2028), MonthDay.parse("--06-30"));
        var opened = LocalDate.parse("2027-10-01");
        assertThat(june30.days()).isEqualTo(366);
        assertThat(CorporationState.yearFactor(june30, opened, null))
                .isEqualTo(Factor.of(BigDecimal.valueOf(274).divide(BigDecimal.valueOf(366), Money.MC)));
        assertThat(CorporationState.yearFactor(june30, opened, null))
                .isNotEqualTo(
                        Factor.of(Years.fractionBetween(opened, june30.end().plusDays(1))));
    }

    /**
     * Its closing is in its year as filed, the one the return's "closes" reads: a wind-up's short year holds a closing
     * on or before the wind-up's day, not one after it in the same calendar year, which a full year would.
     */
    @Test
    void closingReadsTheYearAsFiled() {
        var calendar = CorporateYearRuns.inputs(List.of());
        var shortYear =
                calendar.toBuilder().endsOn(LocalDate.parse("2026-06-30")).build();

        for (var day : List.of("2026-03-01", "2026-06-30")) {
            var closes = LocalDate.parse(day);
            assertThat(shortYear.toBuilder().closes(closes).build().closing()).isTrue();
            assertThat(shortYear.filedTaxYear().contains(closes)).isTrue();
        }
        var after = LocalDate.parse("2026-09-01");
        assertThat(shortYear.toBuilder().closes(after).build().closing()).isFalse();
        assertThat(shortYear.filedTaxYear().contains(after)).isFalse();
        assertThat(calendar.toBuilder().closes(after).build().closing()).isTrue();
        assertThat(calendar.closing()).isFalse();
        assertThat(calendar.toBuilder()
                        .closes(LocalDate.parse("2025-12-31"))
                        .build()
                        .closed())
                .isTrue();
    }
}
