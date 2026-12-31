package com.jagsits.financial.capital;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** s. 112(3)(a), (b) worked by hand, and s. 112(3.01) at each edge: 5% of a class exactly and just over, the 365 days. */
class ShareLossTest {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final PersonId ALEX = PersonId.of("alex");
    private static final ShareClassId COMMON = ShareClassId.of("common");
    private static final ShareClassId PREFERRED = ShareClassId.of("preferred");

    /** 1,000 common and 100 preferred issued; HoldCo holds {@code common} and {@code preferred}, Alex 10 common. */
    private static Shareholdings payer(String common, String preferred) {
        return Shareholdings.builder()
                .corporationId(CorporationId.of("opco"))
                .shareClasses(List.of(
                        ShareClass.builder()
                                .id(COMMON)
                                .issuedShares(new BigDecimal(1000))
                                .build(),
                        ShareClass.builder()
                                .id(PREFERRED)
                                .issuedShares(new BigDecimal(100))
                                .build()))
                .shareholders(List.of(
                        holding(HOLDCO, COMMON, common),
                        holding(HOLDCO, PREFERRED, preferred),
                        holding(ALEX, COMMON, "10")))
                .build();
    }

    private static Shareholding holding(PartyId holder, ShareClassId shareClass, String shares) {
        return Shareholding.builder()
                .holderId(holder)
                .shareClassId(shareClass)
                .shares(new BigDecimal(shares))
                .build();
    }

    @Test
    void anIndividualsLossIsLessItsCapitalDividendsPastTheTaxableOnes() {
        // (a): a $15,000 loss, a $10,000 capital dividend: less the lesser of $10,000 and $15,000 - nil, $5,000.
        assertThat(ShareLoss.ofAnIndividual(Money.of(-15_000), Money.of(10_000), Money.ZERO))
                .isEqualTo(Money.of(-5_000));
        // (ii): $15,000 - $8,000 of taxable dividends, $7,000, below the $10,000: a loss of $8,000.
        assertThat(ShareLoss.ofAnIndividual(Money.of(-15_000), Money.of(10_000), Money.of(8_000)))
                .isEqualTo(Money.of(-8_000));
    }

    @Test
    void anExchangedSharesLossIsLessTheOldSharesDividendsUpToTheOldSharesCost() {
        // (7)(a): a $15,000 loss, $10,000 of capital dividends on the old share: $10,000 off, a $5,000 loss.
        assertThat(ShareLoss.ofAnIndividualOnAnExchangedShare(
                        Money.of(-15_000), Money.ZERO, Money.ZERO, Money.of(10_000), Money.ZERO, Money.of(12_000)))
                .isEqualTo(Money.of(-5_000));
        // (7)(b): what the old share's dividends take off is no more than its $4,000 cost: an $11,000 loss.
        assertThat(ShareLoss.ofAnIndividualOnAnExchangedShare(
                        Money.of(-15_000), Money.ZERO, Money.ZERO, Money.of(10_000), Money.ZERO, Money.of(4_000)))
                .isEqualTo(Money.of(-11_000));
        // The new share's own $3,000 capital dividend isn't capped: $3,000 off, then $4,000 more of the old share's.
        assertThat(ShareLoss.ofAnIndividualOnAnExchangedShare(
                        Money.of(-15_000), Money.of(3_000), Money.ZERO, Money.of(10_000), Money.ZERO, Money.of(4_000)))
                .isEqualTo(Money.of(-8_000));
        // The old share's $12,000 of taxable dividends leave (ii) at $3,000: the loss grows back from $5,000 to
        // $12,000.
        assertThat(ShareLoss.ofAnIndividualOnAnExchangedShare(
                        Money.of(-15_000), Money.of(10_000), Money.ZERO, Money.ZERO, Money.of(12_000), Money.of(4_000)))
                .isEqualTo(Money.of(-12_000));
    }

    @Test
    void anIndividualsTaxableDividendsPastTheLossLeaveItWhole() {
        // (ii) below nil: the lesser is nil, nothing comes off.
        assertThat(ShareLoss.ofAnIndividual(Money.of(-15_000), Money.of(10_000), Money.of(20_000)))
                .isEqualTo(Money.of(-15_000));
    }

    @Test
    void anIndividualsCapitalDividendsPastTheLossLeaveNoLossNeverAGain() {
        assertThat(ShareLoss.ofAnIndividual(Money.of(-5_000), Money.of(10_000), Money.ZERO))
                .isEqualTo(Money.ZERO);
        assertThat(ShareLoss.ofAnIndividual(Money.of(4_000), Money.of(10_000), Money.ZERO))
                .isEqualTo(Money.of(4_000));
    }

    @Test
    void aCorporationsLossIsLessAllItsDividendsNeverPastNil() {
        // (b): the total, taxable deductible and capital alike, with no cap by the taxable ones.
        assertThat(ShareLoss.ofACorporation(Money.of(-15_000), Money.of(12_000)))
                .isEqualTo(Money.of(-3_000));
        assertThat(ShareLoss.ofACorporation(Money.of(-15_000), Money.of(20_000)))
                .isEqualTo(Money.ZERO);
        assertThat(ShareLoss.ofACorporation(Money.of(1_000), Money.of(20_000))).isEqualTo(Money.of(1_000));
    }

    @Test
    void fivePercentOfEachClassExactlyIsSmall() {
        assertThat(ShareLoss.smallHolding(
                        payer("50", "5"), HOLDCO, List.of(), CapitalPropertyTestUtils.SMALL_HOLDING_THRESHOLD))
                .isTrue();
    }

    @Test
    void justOverFivePercentOfOneClassIsNot() {
        assertThat(ShareLoss.smallHolding(
                        payer("50", "5.001"), HOLDCO, List.of(), CapitalPropertyTestUtils.SMALL_HOLDING_THRESHOLD))
                .isFalse();
        assertThat(ShareLoss.smallHolding(
                        payer("50.001", "5"), HOLDCO, List.of(), CapitalPropertyTestUtils.SMALL_HOLDING_THRESHOLD))
                .isFalse();
    }

    @Test
    void personsNotAtArmsLengthCountWithIt() {
        assertThat(ShareLoss.smallHolding(
                        payer("40", "5"), HOLDCO, List.of(), CapitalPropertyTestUtils.SMALL_HOLDING_THRESHOLD))
                .isTrue();
        assertThat(ShareLoss.smallHolding(
                        payer("40", "5"), HOLDCO, List.of(ALEX), CapitalPropertyTestUtils.SMALL_HOLDING_THRESHOLD))
                .isTrue();
        assertThat(ShareLoss.smallHolding(
                        payer("41", "5"), HOLDCO, List.of(ALEX), CapitalPropertyTestUtils.SMALL_HOLDING_THRESHOLD))
                .isFalse();
    }

    @Test
    void ownedFrom365DaysBeforeTheDisposition() {
        var disposition = LocalDate.parse("2027-06-30");
        assertThat(ShareLoss.ownedThroughout(disposition.minusDays(365), disposition))
                .isTrue();
        assertThat(ShareLoss.ownedThroughout(disposition.minusDays(364), disposition))
                .isFalse();
        assertThat(ShareLoss.ownedThroughout(null, disposition)).isFalse();
    }

    @Test
    void aSection104_4DaysDispositionAtItsEndHas365DaysEndingWithIt() {
        // The 21-year day 2026-06-30: its 365 days run from the start of 2025-07-01 to the end of 2026-06-30.
        var day = LocalDate.parse("2026-06-30");
        assertThat(ShareLoss.ownedThroughoutToTheEndOf(LocalDate.parse("2025-07-01"), day))
                .isTrue();
        assertThat(ShareLoss.ownedThroughoutToTheEndOf(LocalDate.parse("2025-07-02"), day))
                .isFalse();
        assertThat(ShareLoss.ownedThroughoutToTheEndOf(null, day)).isFalse();
    }

    @Test
    void aLeapYearCounts366Days() {
        // 2028-02-29 lies in the 365 days before 2028-06-30: they start on 2027-07-01, not 2027-06-30.
        var disposition = LocalDate.parse("2028-06-30");
        assertThat(ShareLoss.ownedThroughout(LocalDate.parse("2027-07-01"), disposition))
                .isTrue();
        assertThat(ShareLoss.ownedThroughout(LocalDate.parse("2027-07-02"), disposition))
                .isFalse();
    }
}
