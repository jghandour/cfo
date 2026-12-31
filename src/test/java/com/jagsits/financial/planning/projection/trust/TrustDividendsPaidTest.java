package com.jagsits.financial.planning.projection.trust;

import static org.mockito.Mockito.mock;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.projector.AccountSimulation;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.projection.PlanRun;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The plan rounds' change measure of what the trusts received. A corporate beneficiary's payouts are decided on the
 * receipts its payers' runs booked (RoundTrustPaying.paid), so a receipt that moves between plan rounds moves them,
 * and the measure that runs the plan again for it covers them.
 */
class TrustDividendsPaidTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final LocalDate JUNE_30 = LocalDate.parse("2026-06-30");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final TrustId TRUST = TrustId.of("family-trust");

    @Test
    void aDeclaredDividendPaidShortIsAChangeAndItsPayoutsAreDecidedOnWhatWasPaid() {
        var paid = new TrustDividendsPaid(List.of(trust()));
        var declared = List.of(toTrust(90_000, FlowOrigin.SCHEDULED));

        assertThat(paid.asPaid(declared)).containsExactly(receipt(90_000));
        var change = paid.recap(run(toTrust(60_000, FlowOrigin.SCHEDULED)));

        assertThat(change.largest()).isEqualByComparingTo(Money.of(30_000));
        assertThat(change.years()).containsExactly(YEAR);
        assertThat(paid.asPaid(declared)).containsExactly(receipt(60_000));
        assertThat(paid.recap(run(toTrust(60_000, FlowOrigin.SCHEDULED))).largest())
                .isEqualByComparingTo(Money.ZERO);
    }

    @Test
    void aFundingDrawToTheTrustIsAChangeUntilTwoRoundsDrawTheSame() {
        var paid = new TrustDividendsPaid(List.of(trust()));
        paid.asPaid(List.of());

        var first = paid.recap(run(toTrust(25_000, FlowOrigin.STRATEGY)));

        assertThat(first.largest()).isEqualByComparingTo(Money.of(25_000));
        assertThat(paid.funding(YEAR)).containsExactly(receipt(25_000));
        assertThat(paid.recap(run(toTrust(20_000, FlowOrigin.STRATEGY))).largest())
                .isEqualByComparingTo(Money.of(5_000));
        assertThat(paid.recap(run(toTrust(20_000, FlowOrigin.STRATEGY))).largest())
                .isEqualByComparingTo(Money.ZERO);
    }

    private static Trust trust() {
        return Trust.builder().id(TRUST).name("Family trust").build();
    }

    private static CorporateFlow.Dividend toTrust(long amount, FlowOrigin origin) {
        return CorporateFlow.Dividend.builder()
                .date(JUNE_30)
                .amount(Money.of(amount))
                .corporationId(OPCO)
                .type(DividendType.NON_ELIGIBLE)
                .recipientId(TRUST)
                .holderId(TRUST)
                .origin(origin)
                .build();
    }

    private static TrustReceipt receipt(long amount) {
        return TrustReceipt.builder()
                .trustId(TRUST)
                .payerId(OPCO)
                .date(JUNE_30)
                .type(DividendType.NON_ELIGIBLE)
                .amount(Money.of(amount))
                .build();
    }

    private static PlanRun run(CorporateFlow.Dividend paid) {
        var year = CorporationsYear.builder()
                .year(YEAR)
                .corporations(Map.of())
                .booked(Map.of(OPCO, List.of(paid)))
                .warnings(List.of())
                .netTaxAsFiled(Money.ZERO)
                .capitalDividendsPastCda(Map.of())
                .notAtArmsLength(Map.of())
                .nextYearNotAtArmsLength(Map.of())
                .taxPayments(Map.of())
                .retyped(Map.of())
                .dividendsOnShares(Map.of())
                .beforeClosing(Map.of())
                .build();
        return PlanRun.builder()
                .accounts(List.of())
                .corporations(List.of(year))
                .afterPlan(AccountSimulation.AfterPlan.NONE)
                .reworkedForEstatesLeft(Map.of())
                .windUpLosses(mock(WindUpLosses.class))
                .toTrusts(Map.of())
                .trades(mock(TradeRecord.class))
                .build();
    }
}
