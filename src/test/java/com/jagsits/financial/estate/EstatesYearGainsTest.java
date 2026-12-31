package com.jagsits.financial.estate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The estate's gains the loss carried back's search reads at a part carried back ({@link
 * LossCarriedBackChosen.EstatesYear#gains}), worked from the law: a dollar not carried back stays the estate's loss (s.
 * 164(6)(c)), but where a redemption leaves the estate affiliated with the corporation, the loss not elected is nil (s.
 * 40(3.6)(a), (3.61)), the part carried back taken from it first. The estate's excess $1,000, its gains with the whole
 * carried back $500 (another holding's gain past what the loss leaves).
 */
class EstatesYearGainsTest implements WithAssertions {

    private static final Money EXCESS = Money.of(1_000);

    @Test
    void noLossDeniedKeepsEveryDollarNotCarriedBack() {
        // $400 carried back: the other $600 stays the estate's loss, $500 - $600.
        assertThat(year(0).gains(EXCESS, Money.of(400))).isEqualTo(Money.of(-100));
    }

    @Test
    void aDeniedLossNotCarriedBackIsLost() {
        // $600 of the loss s. 40(3.6) would deny: $400 carried back saves $400 of it, the other $200 is nil, so of the
        // $600 not carried back only $400 stays the estate's: $500 - $400.
        assertThat(year(600).gains(EXCESS, Money.of(400))).isEqualTo(Money.of(100));
        // $800 carried back saves all of it: the $200 not carried back is a loss s. 40(3.6) doesn't reach.
        assertThat(year(600).gains(EXCESS, Money.of(800))).isEqualTo(Money.of(300));
        // Nothing carried back: the $600 is nil, the $400 stays.
        assertThat(year(600).gains(EXCESS, Money.ZERO)).isEqualTo(Money.of(100));
    }

    @Test
    void theWholeCarriedBackIsTheGainsWithIt() {
        assertThat(year(600).gains(EXCESS, EXCESS)).isEqualTo(Money.of(500));
        // A denied loss past the excess: what the whole doesn't save is already in the gains with it.
        assertThat(year(1_500).gains(EXCESS, EXCESS)).isEqualTo(Money.of(500));
        assertThat(year(1_500).gains(EXCESS, Money.of(400))).isEqualTo(Money.of(500));
    }

    private static LossCarriedBackChosen.EstatesYear year(long lossDenied) {
        return LossCarriedBackChosen.EstatesYear.builder()
                .province(Province.ON)
                .dividends(List.of())
                .gainsWithAllCarriedBack(Money.of(500))
                .lossDenied(Money.of(lossDenied))
                .build();
    }
}
