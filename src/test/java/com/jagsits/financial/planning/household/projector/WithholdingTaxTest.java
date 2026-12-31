package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.registered.LumpSumWithholding;
import com.jagsits.financial.personal.registered.WithholdingSchedule;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

/**
 * Withholding on RRSP/RRIF withdrawals: one rate by the size of the part above the RRIF minimum left. A unit test
 * because its cases are the tiers' edges to the cent ($5,000.01, a gross-up landing on $15,000), which a plan's
 * withdrawals don't hit cleanly; scenarios such as lif-conversion and lif-maximum-no-reserve cover it in a plan.
 */
@NullMarked
class WithholdingTaxTest implements WithAssertions {

    /** The published tiers, federal and provincial together; the province doesn't change them. */
    private static final LumpSumWithholding TIERS = new LumpSumWithholding() {
        private final TieredRrspRules rules = new TieredRrspRules();

        @Override
        public WithholdingSchedule schedule(Province province) {
            var limits = rules.withholdingTierLimits();
            return WithholdingSchedule.builder()
                    .limits(limits)
                    .rates(List.of(
                            rules.withholdingRate(limits.getFirst()),
                            rules.withholdingRate(limits.getLast()),
                            rules.withholdingRate(limits.getLast().plus(Money.CENT))))
                    .build();
        }

        @Override
        public TablesUsed tablesUsed(Province province) {
            return TablesUsed.NONE;
        }

        @Override
        public TablesUsed tablesUsed() {
            return TablesUsed.NONE;
        }
    };

    private final WithholdingTax tax = new WithholdingTax(TIERS, Timeline.of(LocalDate.parse("2026-01-01"), List.of()));
    private final WithholdingSchedule tiers = tax.of(Province.DEFAULT, Money.ZERO);
    private final WithholdingSchedule exempt = tax.of(Province.DEFAULT, Money.of(2_000));

    @Test
    void nothingWithheldOutsideRegisteredAccounts() {
        assertThat(WithholdingSchedule.NONE.on(Money.of(20_000))).isEqualTo(Money.ZERO);
        assertThat(WithholdingSchedule.NONE.breaks()).isEmpty();
    }

    @Test
    void oneRateForTheWholeWithdrawalBySize() {
        assertThat(tiers.on(Money.of(5_000))).isEqualTo(Money.of(500));
        // Written to the cent (T4RSP box 30): $1,000.002 and $4,500.30.
        assertThat(tiers.on(Money.of("5000.01"))).isEqualTo(Money.of(1_000));
        assertThat(tiers.on(Money.of(15_000))).isEqualTo(Money.of(3_000));
        assertThat(tiers.on(Money.of(15_001))).isEqualTo(Money.of("4500.3"));
    }

    @Test
    void theMinimumLeftIsExemptAndTheRateFollowsWhatIsAboveIt() {
        assertThat(exempt.on(Money.of(1_500))).isEqualTo(Money.ZERO);
        // 5,000 above the minimum: 10% of it, not 20% of the 7,000.
        assertThat(exempt.on(Money.of(7_000))).isEqualTo(Money.of(500));
    }

    @Test
    void grossUpDeliversTheNetAtEachTierEdge() {
        // 4,500 net is exactly 5,000 at 10%; a cent more needs the 20% tier.
        assertThat(tiers.grossUp(Money.of(4_500))).isEqualTo(Money.of(5_000));
        assertThat(tiers.grossUp(Money.of(12_000))).isEqualTo(Money.of(15_000));
        for (var net : new Money[] {
            Money.of(4_200),
            Money.of(4_500),
            Money.of("4500.01"),
            Money.of(12_000),
            Money.of("12000.01"),
            Money.of(50_000)
        }) {
            Money gross = tiers.grossUp(net);
            assertThat(gross.minus(tiers.on(gross)).minus(net).abs().isZero())
                    .as("net %s", net)
                    .isTrue();
        }
    }

    @Test
    void forNetTakesTheMinimumLeftFirstThenGrossesUpTheRest() {
        var withdrawal = exempt.forNet(Money.of(6_500), Money.of(100_000));

        // 2,000 exempt, then 4,500 net is 5,000 at 10%.
        assertThat(withdrawal.gross()).isEqualTo(Money.of(7_000));
        assertThat(withdrawal.tax()).isEqualTo(Money.of(500));
        assertThat(withdrawal.net()).isEqualTo(Money.of(6_500));
    }

    @Test
    void forNetStopsAtWhatIsAvailable() {
        var withdrawal = exempt.forNet(Money.of(6_500), Money.of(4_000));

        // 2,000 exempt and 2,000 more at 10%.
        assertThat(withdrawal.gross()).isEqualTo(Money.of(4_000));
        assertThat(withdrawal.tax()).isEqualTo(Money.of(200));
    }

    @Test
    void breaksStartAtTheMinimumLeft() {
        assertThat(exempt.breaks()).containsExactly(Money.of(2_000), Money.of(7_000), Money.of(17_000));
    }
}
