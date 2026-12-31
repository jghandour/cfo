package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.NextYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.OutsideAssociates;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The wind-ups' outside associates, worked from s. 125(3) and (5.1) (read in src/test/resources/law/) before the engine
 * ran (2026-11-15). HoldCo winds up at Alex's death; SibCo, Alex's too and in HoldCo's group (s. 256(1)(b)), isn't in
 * the wind-up's request.
 */
class WindUpAssociatesTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId SIBCO = CorporationId.of("sibco");
    private static final String GROUP = "alex";

    /**
     * Alex dies in 2026; HoldCo winds up January 1, 2027. s. 125(5.1)(a)(iii), (b) ask SibCo's taxable capital and AAII
     * for its last taxation year ending in 2026 (2026's: $12,000,000 and $80,000), not 2025's, which its 2026 request
     * opened with ($11,000,000 and $30,000); no agreement is filed for 2027 (s. 125(3)), so 2026's 40% isn't its part.
     */
    @Test
    void theDayAfterReadsTheYearJustClosed() {
        var associates = WindUpAssociates.dayAfter(
                List.of(sibCo(opening(30_000, 11_000_000))), Map.of(SIBCO, opening(80_000, 12_000_000)));

        assertThat(outsideOf(associates))
                .isEqualTo(OutsideAssociates.builder()
                        .adjustedAggregateInvestmentIncome(Money.of(80_000))
                        .taxableCapital(Money.of(12_000_000))
                        .build());
    }

    /**
     * Alex dies in 2026; HoldCo runs to its wind-up on June 30, 2027 with SibCo's 2027 request, which opens with 2026's
     * figures ($80,000 and $12,000,000), the year's agreement giving SibCo 40%.
     */
    @Test
    void ranToTheWindUpReadsTheRunsOwnYear() {
        var ran = CorporateTaxRequest.builder()
                .year(Year.of(2027))
                .corporations(List.of(sibCo(opening(80_000, 12_000_000))))
                .build();

        var associates = WindUpAssociates.ranTo(ran, Map.of(SIBCO, Rate.of("0.4")));

        assertThat(outsideOf(associates))
                .isEqualTo(OutsideAssociates.builder()
                        .businessLimitShare(Rate.of("0.4"))
                        .adjustedAggregateInvestmentIncome(Money.of(80_000))
                        .taxableCapital(Money.of(12_000_000))
                        .build());
    }

    /**
     * HoldCo's year ends June 30, 2027 and SibCo's December 31, 2027, one group (V2c): the calendar year's agreement
     * shares the limit across year ends, and each member's preceding-calendar-year figures (2026) feed s. 125(5.1).
     * When SibCo is in its second taxation year ending in 2027 (July 1 to September 15, 2027), its
     * {@code opening.precedingCalendarYear} supplies its 2026 figures rather than its first 2027 return's opening.
     */
    @Test
    void ranToAGroupAcrossYearEndsReadsPrecedingCalendarYearFigures() {
        var holdco = CorporateTaxYear.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .associatedGroup(GROUP)
                .taxYearEnd(LocalDate.parse("2027-06-30"))
                .opening(opening(0, 0))
                .build();
        var sibcoSecondYear = CorporateTaxYear.builder()
                .id(SIBCO)
                .name("SibCo")
                .associatedGroup(GROUP)
                .taxYearStart(LocalDate.parse("2027-07-01"))
                .taxYearEnd(LocalDate.parse("2027-09-15"))
                .opening(opening(10_000, 1_000_000)
                        .withPrecedingCalendarYear(Opening.PrecedingCalendarYear.builder()
                                .adjustedAggregateInvestmentIncome(Money.of(80_000))
                                .taxableCapital(Money.of(12_000_000))
                                .build()))
                .build();
        var ran = CorporateTaxRequest.builder()
                .year(Year.of(2027))
                .corporations(List.of(holdco, sibcoSecondYear))
                .build();

        var associates = WindUpAssociates.ranTo(ran, Map.of(HOLDCO, Rate.of("0.6"), SIBCO, Rate.of("0.4")));

        assertThat(outsideOf(associates))
                .isEqualTo(OutsideAssociates.builder()
                        .businessLimitShare(Rate.of("0.4"))
                        .adjustedAggregateInvestmentIncome(Money.of(80_000))
                        .taxableCapital(Money.of(12_000_000))
                        .build());
    }

    /**
     * SibCo closes June 30, 2026, Alex's last death in 2026; HoldCo winds up January 1, 2027. SibCo has no taxation year
     * in 2027, so isn't associated with HoldCo at any time in the wind-up's year (s. 125(5.1)(a)(iii), (b)): none
     * outside, though 2026's request names it in the group.
     */
    @Test
    void theDayAfterLeavesOutOneClosedInTheYear() {
        var closed = sibCo(opening(30_000, 11_000_000))
                .withNextYear(NextYear.builder().closes(true).build());

        var associates = WindUpAssociates.dayAfter(List.of(closed), Map.of(SIBCO, opening(80_000, 12_000_000)));

        assertThat(holdCo(associates).findOutsideAssociates()).isEmpty();
    }

    /**
     * SibCo closes June 30, 2027; HoldCo runs to its wind-up on December 31, 2027. SibCo was associated with it at
     * some time in the year (s. 125(5.1)(b)): its 2026 figures count.
     */
    @Test
    void ranToTheWindUpCountsOneClosedInTheYear() {
        var ran = CorporateTaxRequest.builder()
                .year(Year.of(2027))
                .corporations(List.of(sibCo(opening(80_000, 12_000_000))
                        .withNextYear(NextYear.builder().closes(true).build())))
                .build();

        var associates = WindUpAssociates.ranTo(ran, Map.of());

        assertThat(outsideOf(associates).getAdjustedAggregateInvestmentIncome()).isEqualTo(Money.of(80_000));
    }

    private static OutsideAssociates outsideOf(WindUpAssociates associates) {
        return holdCo(associates).findOutsideAssociates().orElseThrow();
    }

    private static CorporateTaxYear holdCo(WindUpAssociates associates) {
        var holdCo = CorporateTaxYear.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .associatedGroup(GROUP)
                .build();
        return associates.given(List.of(holdCo)).getFirst();
    }

    private static CorporateTaxYear sibCo(Opening opening) {
        return CorporateTaxYear.builder()
                .id(SIBCO)
                .name("SibCo")
                .associatedGroup(GROUP)
                .opening(opening)
                .build();
    }

    private static Opening opening(long adjustedAggregateInvestmentIncome, long taxableCapital) {
        return Opening.builder()
                .adjustedAggregateInvestmentIncome(Money.of(adjustedAggregateInvestmentIncome))
                .taxableCapital(Money.of(taxableCapital))
                .build();
    }
}
