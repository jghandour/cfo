package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.RdtohRecovery;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.DividendCapacity.Tranche;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** What the year's declared dividends leave of the GRIP for its pool's tranche, worked from the Act. */
class DividendTranchesTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final LocalDate MARCH_1 = LocalDate.parse("2027-03-01");

    /**
     * HoldCo opens the year with an $80,000 GRIP and declares $72,000 eligible on March 1, half of it past the year-end
     * GRIP and elected (s. 185.1(2)), so paid $36,000 eligible and $36,000 non-eligible, and a $10,000 non-eligible
     * dividend. The designation was of the whole $72,000 (s. 89(1) "excessive eligible dividend designation" (a)), the
     * election deeming its excess a separate dividend (s. 185.1(2)(b)): the GRIP left to draw eligible is $80,000 less
     * $72,000, $8,000. Counting only what's paid eligible would leave $44,000; the $10,000 non-eligible takes none.
     */
    @Test
    void anElectedPartTakesTheGripAsTheDesignationDid() {
        var balances = DividendTranches.Balances.builder()
                .assets(Money.of(500_000))
                .capital(Tranche.of(DividendType.CAPITAL, Money.ZERO))
                .grip(Money.of(80_000))
                .recovery(RdtohRecovery.builder()
                        .eligible(Money.ZERO)
                        .nonEligible(Money.ZERO)
                        .build())
                .build();
        List<CorporateFlow.Scheduled> declared = List.of(
                dividend(36_000, DividendType.ELIGIBLE, false),
                dividend(36_000, DividendType.NON_ELIGIBLE, true),
                dividend(10_000, DividendType.NON_ELIGIBLE, false));

        var left = balances.lessDeclared(declared);

        assertThat(left.grip()).isEqualTo(Money.of(8_000));
        assertThat(left.assets()).isEqualTo(Money.of(418_000));
        assertThat(new DividendTranches(left)
                        .next(DividendPool.GENERAL_RATE_INCOME_POOL, 0)
                        .amount())
                .isEqualTo(Money.of(8_000));
    }

    private static CorporateFlow.Dividend dividend(long amount, DividendType type, boolean elected) {
        return CorporateFlow.Dividend.builder()
                .date(MARCH_1)
                .amount(Money.of(amount))
                .corporationId(HOLDCO)
                .type(type)
                .elected(elected)
                .origin(FlowOrigin.SCHEDULED)
                .build();
    }
}
