package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CdaDay;
import com.jagsits.financial.planning.flow.FlowOrigin;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A quote of a day's CDA (OpenCorporateYear.cdaDaysThrough, a replay from the year's start) books what the year's run,
 * gone through the days before it, books once it applies the day with the same payment: the funding sale the payment
 * makes and its gain on that day. The run it was asked beside goes on as though it hadn't been.
 */
class CdaQuoteTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final LocalDate MARCH = LocalDate.parse("2026-03-01");
    private static final LocalDate APRIL = LocalDate.parse("2026-04-01");

    /**
     * $1,000 of cash and $50,000 of stocks at a $10,000 cost: March's $500 dividend is paid from the cash, April's
     * $20,000 sells $19,500 of stocks.
     */
    private static final String HOLDCO_JSON = """
            {"id": "holdco", "name": "HoldCo", "accounts": [
              {"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 1000,
               "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true},
              {"id": "holdco-investments", "name": "Investments", "_type": "NON_REGISTERED", "holdings": {
                "_type": "LISTED", "trading": {"_type": "MOST_GAIN_FIRST"}, "investments": [
                  {"id": "stocks", "name": "Stocks", "balance": 50000, "adjustedCostBase": 10000,
                   "annualReturnRate": 0}]}}]}""";

    @Test
    void aQuoteOfTheDayIsWhatTheRunBooksOnceItAppliesTheDay() {
        var state = CorporateYearRuns.state(HOLDCO_JSON);
        var before = List.<CorporateFlow>of(dividend(MARCH, "500"));
        var run = CorporateYearRuns.begin(state, CorporateYearRuns.inputs(before), HOLDCO);
        run.advanceTo(APRIL);

        var withApril = new ArrayList<>(before);
        withApril.add(dividend(APRIL, "20000"));
        var inputs = CorporateYearRuns.inputs(withApril);
        var key = OpenCorporateYear.firstKey(List.of());
        var quoted = OpenCorporateYear.cdaDaysThrough(state, inputs, HOLDCO, key, APRIL, List.of());

        assertThat(run.replan(OpenCorporateYear.flows(inputs, HOLDCO, key))).isTrue();
        run.advanceTo(APRIL.plusDays(1));
        var applied = CapitalDividendAccountDays.of(
                        HOLDCO, run.booked().flows(), List.of(), run.superficialLossesByDay(), run.gainsBeforeStart())
                .days();

        assertThat(quoted).isEqualTo(applied);
        // The sale funding April's dividend: $19,500 of stocks at a fifth of their value in cost, a $15,600 gain.
        assertThat(quoted)
                .extracting(CdaDay::getDate, CdaDay::getCapitalGains)
                .containsExactly(tuple(APRIL, Money.of("15600.00")));
    }

    @Test
    void aQuoteOffACopyOfARunPartWayIsTheReplays() {
        var state = CorporateYearRuns.state(HOLDCO_JSON);
        var before = List.<CorporateFlow>of(dividend(MARCH, "500"));
        var run = CorporateYearRuns.begin(state, CorporateYearRuns.inputs(before), HOLDCO);
        run.advanceTo(MARCH.plusDays(14));
        int booked = run.booked().flows().size();

        var withApril = new ArrayList<>(before);
        withApril.add(dividend(APRIL, "20000"));
        var inputs = CorporateYearRuns.inputs(withApril);
        var key = OpenCorporateYear.firstKey(List.of());
        var copy = run.copy();
        assertThat(copy.replan(OpenCorporateYear.flows(inputs, HOLDCO, key))).isTrue();
        copy.advanceTo(APRIL.plusDays(1));
        var copied = CapitalDividendAccountDays.of(
                        HOLDCO,
                        copy.booked().flows(),
                        List.of(),
                        copy.superficialLossesByDay(),
                        copy.gainsBeforeStart())
                .days();

        assertThat(copied).isEqualTo(OpenCorporateYear.cdaDaysThrough(state, inputs, HOLDCO, key, APRIL, List.of()));
        assertThat(copied).isNotEmpty();
        // The run copied is as it was: nothing the copy applied is its.
        assertThat(run.booked().flows()).hasSize(booked);
    }

    private static CorporateFlow.Dividend dividend(LocalDate date, String amount) {
        return CorporateFlow.Dividend.builder()
                .date(date)
                .amount(Money.of(amount))
                .corporationId(HOLDCO)
                .type(DividendType.NON_ELIGIBLE)
                .origin(FlowOrigin.STRATEGY)
                .build();
    }
}
