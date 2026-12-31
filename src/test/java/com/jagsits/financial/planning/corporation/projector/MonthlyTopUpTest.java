package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A corporation topping its cash up MONTHLY sells on the month's first payment day for what the month pays that's
 * known then, and on a dividend's own day for one the household draws (the owner's decision 3): the household's year
 * books it in step, so the month's first day can't know it.
 */
class MonthlyTopUpTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final AccountId INVESTMENTS = AccountId.of("holdco-investments");
    private static final LocalDate MARCH_1 = LocalDate.parse("2026-03-01");
    private static final LocalDate MARCH_20 = LocalDate.parse("2026-03-20");

    private static final String HOLDCO_JSON = """
            {"id": "holdco", "name": "HoldCo", "topUp": "MONTHLY", "accounts": [
              {"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0,
               "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true},
              {"id": "holdco-investments", "name": "Investments", "_type": "NON_REGISTERED", "holdings": {
                "_type": "LISTED", "trading": {"_type": "MOST_GAIN_FIRST"}, "investments": [
                  {"id": "stocks", "name": "Stocks", "balance": 50000, "adjustedCostBase": 50000,
                   "annualReturnRate": 0}]}}]}""";

    @Test
    void aDrawnDividendIsDrawnForOnItsOwnDayAndADeclaredOneOnTheMonthsFirst() {
        var state = CorporateYearRuns.state(HOLDCO_JSON);
        var run = CorporateYearRuns.begin(
                state,
                CorporateYearRuns.inputs(List.of(
                        dividend(MARCH_1, "1000", FlowOrigin.SCHEDULED),
                        dividend(MARCH_20, "3000", FlowOrigin.STRATEGY))),
                HOLDCO);
        run.finish();

        // March 1 sells for its own $1,000 alone; the household's $3,000 is sold for on March 20.
        assertThat(run.booked().flows())
                .filteredOn(f ->
                        f instanceof CorporateFlow.Withdrawal w && w.accountId().equals(INVESTMENTS))
                .extracting(CorporateFlow::date, CorporateFlow::amount)
                .containsExactly(tuple(MARCH_1, Money.of(1000)), tuple(MARCH_20, Money.of(3000)));
    }

    private static CorporateFlow.Dividend dividend(LocalDate date, String amount, FlowOrigin origin) {
        return CorporateFlow.Dividend.builder()
                .date(date)
                .amount(Money.of(amount))
                .corporationId(HOLDCO)
                .type(DividendType.NON_ELIGIBLE)
                .origin(origin)
                .build();
    }
}
