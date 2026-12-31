package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.planning.flow.TaxCharacter;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

@NullMarked
class CorporateGiftInKindCashTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final AccountId CHEQUING = AccountId.of("holdco-chequing");
    private static final AccountId INVESTMENTS = AccountId.of("holdco-investments");
    private static final LocalDate JUNE_1 = LocalDate.parse("2026-06-01");

    @Test
    void summaryHoldingsGiftInKindExcludesCashBalanceAndFundsRemainderInCash() {
        var json = """
                {"id": "holdco", "name": "HoldCo", "accounts": [
                  {"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 10000,
                   "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true},
                  {"id": "holdco-investments", "name": "Investments", "_type": "NON_REGISTERED", "holdings": {
                    "_type": "SUMMARY", "balance": 6000, "adjustedCostBase": 2000, "annualReturnRate": 0,
                    "cashBalance": 5000}}]}""";

        var state = CorporateYearRuns.state(json);
        var run = CorporateYearRuns.begin(state, CorporateYearRuns.inputs(List.of(inKindGift("10000"))), HOLDCO);
        run.finish();

        // Only the $6,000 securities leave in-kind ($4,000 gifted gain); $5,000 cashBalance stays untouched and
        // $4,000 cash remainder is paid from chequing ($10,000 -> $6,000).
        assertThat(run.investmentLedgers().getFirst().balance()).isEqualTo(Money.of(5_000));
        assertThat(run.cashLedgers().getFirst().balance()).isEqualTo(Money.of(6_000));
        assertThat(run.booked().flows())
                .filteredOn(
                        f -> f instanceof CorporateFlow.Withdrawal w && w.reason() == CorporateFlow.Reason.GIFT_IN_KIND)
                .extracting(CorporateFlow::amount)
                .containsExactly(Money.of(6_000));
        assertThat(run.booked().flows())
                .filteredOn(CorporateFlow.GiftedSecuritiesGain.class::isInstance)
                .extracting(CorporateFlow::amount)
                .containsExactly(Money.of(4_000));
        assertThat(run.booked().flows())
                .filteredOn(f -> f instanceof CorporateFlow.Withdrawal w
                        && w.accountId().equals(CHEQUING)
                        && w.reason() == CorporateFlow.Reason.PAYMENT)
                .extracting(CorporateFlow::amount)
                .containsExactly(Money.of(4_000));
    }

    @Test
    void listedHoldingsGiftInKindExcludesCashHoldingAndFundsRemainderInCash() {
        var json = """
                {"id": "holdco", "name": "HoldCo", "accounts": [
                  {"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 10000,
                   "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true},
                  {"id": "holdco-investments", "name": "Investments", "_type": "NON_REGISTERED", "holdings": {
                    "_type": "LISTED", "trading": {"_type": "MOST_GAIN_FIRST"}, "investments": [
                      {"id": "cash", "name": "Cash", "type": "CASH", "balance": 5000,
                       "adjustedCostBase": 5000, "annualReturnRate": 0},
                      {"id": "etf", "name": "ETF", "balance": 6000, "adjustedCostBase": 2000,
                       "annualReturnRate": 0}]}}]}""";

        var state = CorporateYearRuns.state(json);
        var run = CorporateYearRuns.begin(state, CorporateYearRuns.inputs(List.of(inKindGift("10000"))), HOLDCO);
        run.finish();

        // Even under MOST_GAIN_FIRST (which sells CASH first on ordinary sales), giftInKind donates $6,000 of ETF
        // ($4,000 gifted gain), leaves $5,000 CASH untouched, and pays the $4,000 remainder from chequing.
        var invLedger = run.investmentLedgers().getFirst();
        assertThat(invLedger.balance()).isEqualTo(Money.of(5_000));
        assertThat(invLedger.portfolio().valueAt(0)).isEqualTo(Money.of(5_000));
        assertThat(invLedger.portfolio().valueAt(1)).isEqualTo(Money.ZERO);
        assertThat(run.cashLedgers().getFirst().balance()).isEqualTo(Money.of(6_000));
        assertThat(run.booked().flows())
                .filteredOn(
                        f -> f instanceof CorporateFlow.Withdrawal w && w.reason() == CorporateFlow.Reason.GIFT_IN_KIND)
                .extracting(CorporateFlow::amount)
                .containsExactly(Money.of(6_000));
        assertThat(run.booked().flows())
                .filteredOn(CorporateFlow.GiftedSecuritiesGain.class::isInstance)
                .extracting(CorporateFlow::amount)
                .containsExactly(Money.of(4_000));
    }

    private static CorporateFlow.Expense inKindGift(String amount) {
        return CorporateFlow.Expense.builder()
                .date(JUNE_1)
                .amount(Money.of(amount))
                .corporationId(HOLDCO)
                .expenseId(ExpenseId.of("charity"))
                .character(TaxCharacter.DONATION)
                .fromAccountId(INVESTMENTS)
                .inKind(true)
                .build();
    }
}
