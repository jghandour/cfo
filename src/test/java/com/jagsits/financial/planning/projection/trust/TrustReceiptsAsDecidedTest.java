package com.jagsits.financial.planning.projection.trust;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.funding.Retyped;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A trust's part of a drawn class dividend its payer's year retyped past the CDA: its payouts were decided on the day
 * it received it, a capital dividend no income to pay out (s. 83(2)), so they're decided on it as paid; what's taxable
 * of it was neither paid nor payable in the year (s. 104(24)), the trust's income kept.
 */
class TrustReceiptsAsDecidedTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final LocalDate MAY = LocalDate.parse("2026-05-01");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final TrustId TRUST = TrustId.of("family-trust");

    @Test
    void aRetypedPartIsTheCapitalDividendItWasPaidAs() {
        // $1,000 paid the trust as a capital dividend; the payer's year made $300 of it non-eligible.
        var booked = List.of(receipt(DividendType.CAPITAL, 700), receipt(DividendType.NON_ELIGIBLE, 300));
        var retyped = Retyped.builder()
                .date(MAY)
                .holderId(TRUST)
                .moved(Dividends.NONE.toBuilder().nonEligible(Money.of(300)).build())
                .build();

        assertThat(TrustPayouts.asDecided(booked, List.of(year(Map.of(HOLDCO, List.of(retyped))))))
                .containsExactly(receipt(DividendType.CAPITAL, 1000));
    }

    @Test
    void noneRetypedIsAsBooked() {
        var booked = List.of(receipt(DividendType.ELIGIBLE, 500));
        // A taxpayers' part retyped moves nothing of the trust's.
        var theirs = Retyped.builder()
                .date(MAY)
                .moved(Dividends.NONE.toBuilder().nonEligible(Money.of(300)).build())
                .build();

        assertThat(TrustPayouts.asDecided(booked, List.of(year(Map.of(HOLDCO, List.of(theirs))))))
                .isSameAs(booked);
    }

    private static TrustReceipt receipt(DividendType type, long amount) {
        return TrustReceipt.builder()
                .trustId(TRUST)
                .payerId(HOLDCO)
                .date(MAY)
                .type(type)
                .amount(Money.of(amount))
                .build();
    }

    private static CorporationsYear year(Map<CorporationId, List<Retyped>> retyped) {
        return CorporationsYear.builder()
                .year(YEAR)
                .corporations(Map.of())
                .booked(Map.of())
                .warnings(List.of())
                .netTaxAsFiled(Money.ZERO)
                .capitalDividendsPastCda(Map.of())
                .notAtArmsLength(Map.of())
                .nextYearNotAtArmsLength(Map.of())
                .taxPayments(Map.of())
                .retyped(retyped)
                .dividendsOnShares(Map.of())
                .beforeClosing(Map.of())
                .build();
    }
}
