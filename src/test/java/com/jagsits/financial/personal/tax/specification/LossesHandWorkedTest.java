package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.personal.LossCarryBackModel;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The year's losses and the balances carried in, each case worked by hand from s. 3 and s. 111 before the model ran.
 */
class LossesHandWorkedTest implements WithAssertions {

    /**
     * s. 5(2), s. 8(1): employment 1,000 less its expenses 3,000, a loss of 2,000 from the source; interest 500. s. 3(a)
     * 500 (the employment's income nil), (c) 500, (d) nil: net income nil (the T1's 1,500 less line 22900's 3,000, the
     * same). s. 111(8) "non-capital loss": E(a) 2,000 less F 500, 1,500 (T1A Part 2: B 2,000, A 500, C 2,000, D 500,
     * F 500, G 1,500, L 1,500), carried forward whole.
     */
    @Test
    void anEmploymentLossPastTheOtherIncome() {
        var c = PersonalTaxCase.nothing()
                .employmentIncome(dollars(1_000))
                .employmentExpenses(dollars(3_000))
                .interest(dollars(500))
                .build();
        assertThat(PersonalTaxModel.compare(c))
                .containsEntry(PersonalTaxModel.TOTAL_INCOME, "1500.00")
                .containsEntry(PersonalTaxModel.NET_INCOME, "0.00")
                .containsEntry(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD, "1500.00");
        assertThat(PersonalTaxModel.nonCapitalLoss(c)).isEqualByComparingTo("1500");
    }

    /**
     * Employment 2,000 less expenses 5,000 (a loss of 3,000), a rental loss of 4,000, interest 1,000 and a 10,000 gain
     * (5,000 taxable, s. 38(a)). s. 3(a) 1,000, (b) 5,000, (c) 6,000, (d) nil past the losses' 7,000. E(a) 7,000 less F
     * 6,000: a non-capital loss of 1,000. Total income 2,000 + 1,000 − 4,000 + 5,000 = 4,000; net income nil.
     */
    @Test
    void anEmploymentLossBesideARentalLossAndTaxableGains() {
        var c = PersonalTaxCase.nothing()
                .employmentIncome(dollars(2_000))
                .employmentExpenses(dollars(5_000))
                .rentalIncome(dollars(-4_000))
                .interest(dollars(1_000))
                .capitalGains(dollars(10_000))
                .build();
        assertThat(PersonalTaxModel.compare(c))
                .containsEntry(PersonalTaxModel.TOTAL_INCOME, "4000.00")
                .containsEntry(PersonalTaxModel.NET_INCOME, "0.00")
                .containsEntry(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD, "1000.00");
    }

    /**
     * Expenses 2,500 with no employment income, a pension 30,000 at 70: s. 3(a) 30,000 from the pension, the
     * employment's loss 2,500 subtracted at (d). Net income 27,500; E(a) 2,500 less F 30,000, no loss.
     */
    @Test
    void anEmploymentLossWithinTheOtherIncome() {
        var c = PersonalTaxCase.nothing()
                .age(70)
                .employmentExpenses(new BigDecimal("2500"))
                .pensionIncome(dollars(30_000))
                .build();
        assertThat(PersonalTaxModel.compare(c))
                .containsEntry(PersonalTaxModel.NET_INCOME, "27500.00")
                .containsEntry(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD, "0.00");
    }

    /**
     * 2026, balances {2005: 1,000, 2006: 4,000, 2010: 3,000}, interest 2,000 the room (net income, nothing on lines
     * 25000 and 25300), the claim left out. 2005's ten years (S.C. 2005, c. 19, s. 20(3)) ended with 2015: expired
     * before the year. 2006 is twenty years before (s. 111(1)(a); S.C. 2006, c. 4, s. 57(4)): deductible, its last
     * year. The most: 2,000 of the 7,000 deductible, oldest first (s. 111(3)(b)(i)), so off 2006; its 2,000 left
     * expires at the year's end. Carried forward {2010: 3,000}; expired 1,000 + 2,000 = 3,000.
     */
    @Test
    void aBalanceTwentyYearsOldIsClaimedFirstAndExpiresAtTheYearsEnd() {
        var c = PersonalTaxCase.nothing()
                .interest(dollars(2_000))
                .nonCapitalLosses(Map.of(2005, dollars(1_000), 2006, dollars(4_000), 2010, dollars(3_000)))
                .build();
        assertThat(PersonalTaxModel.compare(c))
                .containsEntry("T1.25200", "2000.00")
                .containsEntry(PersonalTaxModel.TAXABLE_INCOME, "0.00")
                .containsEntry(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD, "3000.00");
        var carried = PersonalTaxModel.nonCapitalLossesCarriedForward(c);
        assertThat(carried).containsOnlyKeys(2010);
        assertThat(carried.get(2010)).isEqualByComparingTo("3000");
        assertThat(PersonalTaxModel.nonCapitalLossesExpired(c)).isEqualByComparingTo("3000");
    }

    /**
     * The same with interest 5,000: 4,000 off 2006, 1,000 off 2010. Carried {2010: 2,000}; expired 2005's 1,000 alone.
     * A claim of 7,000.01 is past the 7,000 not expired: refused.
     */
    @Test
    void aClaimPastTheTwentyYearOldBalanceTakesTheNextYear() {
        var c = PersonalTaxCase.nothing()
                .interest(dollars(5_000))
                .nonCapitalLosses(Map.of(2005, dollars(1_000), 2006, dollars(4_000), 2010, dollars(3_000)))
                .build();
        assertThat(PersonalTaxModel.compare(c)).containsEntry("T1.25200", "5000.00");
        var carried = PersonalTaxModel.nonCapitalLossesCarriedForward(c);
        assertThat(carried).containsOnlyKeys(2010);
        assertThat(carried.get(2010)).isEqualByComparingTo("2000");
        assertThat(PersonalTaxModel.nonCapitalLossesExpired(c)).isEqualByComparingTo("1000");
        assertThat(PersonalTaxModel.refusals(c.toBuilder()
                        .nonCapitalLossesClaim(new BigDecimal("7000.01"))
                        .build()))
                .containsExactly(PersonalTaxModel.NON_CAPITAL_LOSSES_CLAIM);
    }

    /**
     * 2027, {2006: 4,000, 2007: 3,000}, interest 10,000: 2006 is twenty-one years before, expired before the year
     * (s. 111(1)(a)'s "20 taxation years immediately preceding" are 2007 to 2026); 2007 is twenty before, all 3,000
     * claimed. Nothing carried; expired 4,000. A claim of 3,000.01 is refused.
     */
    @Test
    void aBalanceTwentyOneYearsOldHasExpired() {
        var c = PersonalTaxCase.nothing()
                .year(2027)
                .interest(dollars(10_000))
                .nonCapitalLosses(Map.of(2006, dollars(4_000), 2007, dollars(3_000)))
                .build();
        assertThat(PersonalTaxModel.compare(c))
                .containsEntry("T1.25200", "3000.00")
                .containsEntry(PersonalTaxModel.TAXABLE_INCOME, "7000.00")
                .containsEntry(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD, "0.00");
        assertThat(PersonalTaxModel.nonCapitalLossesExpired(c)).isEqualByComparingTo("4000");
        assertThat(PersonalTaxModel.refusals(c.toBuilder()
                        .nonCapitalLossesClaim(new BigDecimal("3000.01"))
                        .build()))
                .containsExactly(PersonalTaxModel.NON_CAPITAL_LOSSES_CLAIM);
    }

    /**
     * A 2005 loss in 2025, twenty years before but with ten (S.C. 2005, c. 19, s. 20(1), (3); not S.C. 2006, c. 4,
     * s. 57(4)'s twenty, which reach 2006 on): expired since 2015. A 2003 loss in 2024, before either Act's losses:
     * expired (the period s. 20(1) extended to ten years was shorter). Neither claimable: nothing deducted from the
     * interest of 6,000, the whole expired.
     */
    @Test
    void lossesBefore2006HaveExpired() {
        var in2025 = PersonalTaxCase.nothing()
                .year(2025)
                .interest(dollars(6_000))
                .nonCapitalLosses(Map.of(2005, dollars(2_500)))
                .build();
        assertThat(PersonalTaxModel.compare(in2025)).containsEntry("T1.25200", "0.00");
        assertThat(PersonalTaxModel.nonCapitalLossesExpired(in2025)).isEqualByComparingTo("2500");
        var in2024 = in2025.toBuilder()
                .year(2024)
                .nonCapitalLosses(Map.of(2003, dollars(1_500)))
                .build();
        assertThat(PersonalTaxModel.compare(in2024)).containsEntry("T1.25200", "0.00");
        assertThat(PersonalTaxModel.nonCapitalLossesExpired(in2024)).isEqualByComparingTo("1500");
    }

    /**
     * s. 111(1)(a) reaches the three years after the year (a loss carried back), not the year itself (its own loss) nor
     * the fourth after it: refused.
     */
    @Test
    void aBalanceOfTheYearOrFourYearsAfterIsRefused() {
        var c = PersonalTaxCase.nothing().interest(dollars(6_000));
        assertThat(PersonalTaxModel.refusals(
                        c.nonCapitalLosses(Map.of(2029, dollars(1_000))).build()))
                .isEmpty();
        assertThat(PersonalTaxModel.refusals(
                        c.nonCapitalLosses(Map.of(2026, dollars(1_000))).build()))
                .containsExactly(PersonalTaxModel.NON_CAPITAL_LOSSES);
        assertThat(PersonalTaxModel.refusals(
                        c.nonCapitalLosses(Map.of(2030, dollars(1_000))).build()))
                .containsExactly(PersonalTaxModel.NON_CAPITAL_LOSSES);
    }

    /**
     * Dies in 2026: a pension of 15,000 at 70 and a capital loss of 80,000, so an allowable capital loss of 40,000 (s.
     * 38(b)), no gains: the year's net capital loss 40,000 (s. 111(8), A 40,000, B nil). Nothing carried in. s. 111(2)
     * reads (1)(b) as "net capital losses for all taxation years", the year's own among them, "such portion as the
     * taxpayer may claim". Claimed 5,000: line 25300 5,000, taxable income 10,000; R 35,000 (T1A Part 5); E(b) 5,000
     * within F 15,000, no non-capital loss. Claimed 40,000: line 25300 40,000 (s. 111(1.1)(b) as s. 111(2)(b) reads
     * it: the claim past (a)'s nil), taxable income nil; R nil; E(b) 40,000 less F 15,000, a non-capital loss of
     * 25,000. Left out: the room, 15,000, R 25,000. Past the loss (40,000.01), refused.
     */
    @Test
    void theYearOfDeathsOwnNetCapitalLossClaimed() {
        var c = diesIn2026().pensionIncome(dollars(15_000)).capitalGains(dollars(-80_000));
        var part = c.netCapitalLossForYearClaimed(dollars(5_000)).build();
        assertThat(PersonalTaxModel.compare(part))
                .containsEntry("T1.25300", "5000.00")
                .containsEntry(PersonalTaxModel.TAXABLE_INCOME, "10000.00");
        assertThat(LossCarryBackModel.netCapitalLoss(part)).isEqualByComparingTo("35000");
        assertThat(PersonalTaxModel.nonCapitalLoss(part)).isEqualByComparingTo("0");
        var whole = c.netCapitalLossForYearClaimed(dollars(40_000)).build();
        assertThat(PersonalTaxModel.compare(whole))
                .containsEntry("T1.25300", "40000.00")
                .containsEntry(PersonalTaxModel.TAXABLE_INCOME, "0.00");
        assertThat(LossCarryBackModel.netCapitalLoss(whole)).isEqualByComparingTo("0");
        assertThat(PersonalTaxModel.nonCapitalLoss(whole)).isEqualByComparingTo("25000");
        var leftOut = c.netCapitalLossForYearClaimed(null).build();
        assertThat(PersonalTaxModel.compare(leftOut)).containsEntry("T1.25300", "15000.00");
        assertThat(LossCarryBackModel.netCapitalLoss(leftOut)).isEqualByComparingTo("25000");
        assertThat(PersonalTaxModel.refusals(c.netCapitalLossForYearClaimed(new BigDecimal("40000.01"))
                        .build()))
                .containsExactly(PersonalTaxModel.NET_CAPITAL_LOSS_FOR_YEAR_CLAIM);
    }

    /**
     * Not dying in 2026 nor in 2027: s. 111(2) doesn't apply, so (1)(b) reaches only other years' losses; a claim of 1
     * refused. The year before a death ({@code diesNextYear}) it applies "for ... the immediately preceding taxation
     * year": 2026's own 40,000 claimed 20,000 against the pension, taxable income nil, the 5,000 past the room a
     * non-capital loss (E(b) 20,000 less F 15,000).
     */
    @Test
    void theOwnClaimOnlyInTheYearOfDeathAndTheYearBefore() {
        var c = PersonalTaxCase.nothing()
                .age(70)
                .pensionIncome(dollars(15_000))
                .capitalGains(dollars(-80_000))
                .netCapitalLossForYearClaimed(dollars(20_000));
        assertThat(PersonalTaxModel.refusals(
                        c.netCapitalLossForYearClaimed(BigDecimal.ONE).build()))
                .containsExactly(PersonalTaxModel.NET_CAPITAL_LOSS_FOR_YEAR_CLAIM);
        var yearBefore = c.netCapitalLossForYearClaimed(dollars(20_000))
                .diesNextYear(true)
                .build();
        assertThat(PersonalTaxModel.refusals(yearBefore)).isEmpty();
        assertThat(PersonalTaxModel.compare(yearBefore))
                .containsEntry("T1.25300", "20000.00")
                .containsEntry(PersonalTaxModel.TAXABLE_INCOME, "0.00");
        assertThat(PersonalTaxModel.nonCapitalLoss(yearBefore)).isEqualByComparingTo("5000");
        assertThat(LossCarryBackModel.netCapitalLoss(yearBefore)).isEqualByComparingTo("20000");
    }

    /**
     * s. 111(3)(b)(ii): none of the year's own loss until the balances of earlier years are deducted. Dies in 2026,
     * a pension of 3,000, a balance {2020: 6,000} and the year's own 40,000. A carried-in claim of 5,000 beside an own
     * claim of 1,000: refused. Left out beside it, the carried-in claim is every balance, 6,000 (s. 3(b) nil, so all
     * through (1.1)(b) as read); line 25300 7,000, taxable income nil, E(b) 7,000 less F 3,000: a non-capital loss of
     * 4,000. Given at 6,000: no refusal. The own claim left out beside the carried-in 5,000: nil, the only claim
     * (3)(b)(ii) allows beside it; line 25300 5,000, R 40,000.
     */
    @Test
    void theOwnClaimOnlyOnceTheEarlierBalancesAreClaimed() {
        var c = diesIn2026()
                .pensionIncome(dollars(3_000))
                .capitalGains(dollars(-80_000))
                .netCapitalLosses(Map.of(2020, dollars(6_000)))
                .netCapitalLossForYearClaimed(dollars(1_000));
        assertThat(PersonalTaxModel.refusals(
                        c.netCapitalLossesClaim(dollars(5_000)).build()))
                .containsExactly(PersonalTaxModel.NET_CAPITAL_LOSS_FOR_YEAR_CLAIM);
        assertThat(PersonalTaxModel.refusals(
                        c.netCapitalLossesClaim(dollars(6_000)).build()))
                .isEmpty();
        var leftOut = c.netCapitalLossesClaim(null).build();
        assertThat(PersonalTaxModel.refusals(leftOut)).isEmpty();
        assertThat(PersonalTaxModel.compare(leftOut))
                .containsEntry("T1.25300", "7000.00")
                .containsEntry(PersonalTaxModel.TAXABLE_INCOME, "0.00");
        assertThat(PersonalTaxModel.nonCapitalLoss(leftOut)).isEqualByComparingTo("4000");
        var ownLeftOut = c.netCapitalLossesClaim(dollars(5_000))
                .netCapitalLossForYearClaimed(null)
                .build();
        assertThat(PersonalTaxModel.refusals(ownLeftOut)).isEmpty();
        assertThat(PersonalTaxModel.compare(ownLeftOut)).containsEntry("T1.25300", "5000.00");
        assertThat(LossCarryBackModel.netCapitalLoss(ownLeftOut)).isEqualByComparingTo("40000");
    }

    /**
     * s. 111(3)(b)(ii): nothing of a net capital loss "until the deductible net capital losses ... for preceding taxation
     * years have been deducted"; in the year before a death the year's own is deductible (s. 111(2)) and precedes a
     * later year's. 2026, dying in 2027: a pension of 50,000, a capital loss of 20,000 (the year's own net capital loss
     * 10,000, s. 38(b)), balances {2020: 3,000, 2027: 8,000} (2027's carried back). A carried-in claim of 5,000 takes
     * 3,000 of 2020 and 2,000 of 2027 (oldest first): beside an own claim of 4,000, refused, and R1, reading it nil
     * (docs/testing.md: a claim not given is nil), refuses the own 4,000 beside it (s. 111(3)(b)(ii) again); beside an
     * own claim of nil, refused alone. Beside the whole 10,000: line 25300 15,000,
     * taxable income 35,000, R nil. Beside the own claim left out: chosen as the whole 10,000, the same. A carried-in
     * claim of 3,000 (2020's alone) beside an own 4,000: line 25300 7,000, R 6,000.
     */
    @Test
    void aLaterYearsBalanceOnlyOnceTheYearsOwnIsClaimed() {
        var c = PersonalTaxCase.nothing()
                .age(70)
                .diesNextYear(true)
                .pensionIncome(dollars(50_000))
                .capitalGains(dollars(-20_000))
                .netCapitalLosses(Map.of(2020, dollars(3_000), 2027, dollars(8_000)))
                .netCapitalLossesClaim(dollars(5_000));
        assertThat(PersonalTaxModel.refusals(
                        c.netCapitalLossForYearClaimed(dollars(4_000)).build()))
                .containsExactly(
                        PersonalTaxModel.NET_CAPITAL_LOSSES_CLAIM, PersonalTaxModel.NET_CAPITAL_LOSS_FOR_YEAR_CLAIM);
        assertThat(PersonalTaxModel.refusals(
                        c.netCapitalLossForYearClaimed(BigDecimal.ZERO).build()))
                .containsExactly(PersonalTaxModel.NET_CAPITAL_LOSSES_CLAIM);
        for (var own : java.util.Arrays.asList(dollars(10_000), null)) {
            var whole = c.netCapitalLossForYearClaimed(own).build();
            assertThat(PersonalTaxModel.refusals(whole)).isEmpty();
            assertThat(PersonalTaxModel.compare(whole))
                    .as("own claim %s", own)
                    .containsEntry("T1.25300", "15000.00")
                    .containsEntry(PersonalTaxModel.TAXABLE_INCOME, "35000.00");
            assertThat(LossCarryBackModel.netCapitalLoss(whole)).isEqualByComparingTo("0");
        }
        var earlierOnly = c.netCapitalLossesClaim(dollars(3_000))
                .netCapitalLossForYearClaimed(dollars(4_000))
                .build();
        assertThat(PersonalTaxModel.refusals(earlierOnly)).isEmpty();
        assertThat(PersonalTaxModel.compare(earlierOnly)).containsEntry("T1.25300", "7000.00");
        assertThat(LossCarryBackModel.netCapitalLoss(earlierOnly)).isEqualByComparingTo("6000");
    }

    /**
     * The year's own loss claimed in full, the claim of the balances carried in left to the calculator (the engine's
     * convention: the most the year can use, to the net income). s. 111(3)(b)(ii) lets a later year's balance be
     * claimed once the earlier balances and the year's own (a preceding year's to it) are deducted; s. 111(1)(b), "such
     * portion as the taxpayer may claim", then lets any part of it: the convention takes what the net income leaves.
     * 2026, dying in 2027: a pension of 20,000, a capital loss of 20,000 (the year's own 10,000), balances {2020:
     * 3,000, 2027: 8,000}, the own claim 10,000. The earlier 3,000 whole (the own claim needs them deducted), the own
     * 10,000, of 2027's the 7,000 the net income leaves: line 25300 20,000, taxable income nil. With a pension of
     * 12,000 the earlier and own claims pass the net income already: none of 2027's, line 25300 13,000.
     */
    @Test
    void aLaterYearsBalanceBesideTheWholeOwnClaimTakesTheRoomLeft() {
        var c = PersonalTaxCase.nothing()
                .age(70)
                .diesNextYear(true)
                .pensionIncome(dollars(20_000))
                .capitalGains(dollars(-20_000))
                .netCapitalLosses(Map.of(2020, dollars(3_000), 2027, dollars(8_000)))
                .netCapitalLossForYearClaimed(dollars(10_000));
        var room = c.build();
        assertThat(PersonalTaxModel.refusals(room)).isEmpty();
        assertThat(PersonalTaxModel.compare(room))
                .containsEntry("T1.25300", "20000.00")
                .containsEntry(PersonalTaxModel.TAXABLE_INCOME, "0.00");
        var none = c.pensionIncome(dollars(12_000)).build();
        assertThat(PersonalTaxModel.refusals(none)).isEmpty();
        assertThat(PersonalTaxModel.compare(none)).containsEntry("T1.25300", "13000.00");
    }

    /**
     * A stress case: 2026's inclusion rate three-quarters from 2026 (s. 38's fraction, a loss year's its own: s.
     * 111(1.1)(a)'s C), a balance {2024: 6,000} at one-half. Dies in 2026, a pension of 30,000, a capital loss of
     * 40,000: the year's own net capital loss 30,000. The s. 3(b) amount nil, so (1.1)(a) deducts nothing and the
     * balance is deducted as it is, 6,000, through (1.1)(b) as s. 111(2)(b) reads it; with an own claim of 10,000,
     * line 25300 16,000, taxable income 14,000, R 20,000. The same year with a 40,000 gain instead (30,000 taxable):
     * the balance against the gains at B/C, 6,000 × 0.75 / 0.5 = 9,000; no own loss, so a claim of 1 refused.
     */
    @Test
    void aLossYearAtAnotherRateBesideTheOwnClaim() {
        var c = diesIn2026()
                .capitalGainsInclusion(new BigDecimal("0.75"))
                .inclusionChange(new LossCarryBackModel.InclusionChange(2026, new BigDecimal("0.75")))
                .pensionIncome(dollars(30_000))
                .netCapitalLosses(Map.of(2024, dollars(6_000)));
        var loss = c.capitalGains(dollars(-40_000))
                .netCapitalLossForYearClaimed(dollars(10_000))
                .build();
        assertThat(PersonalTaxModel.refusals(loss)).isEmpty();
        assertThat(PersonalTaxModel.compare(loss))
                .containsEntry("T1.25300", "16000.00")
                .containsEntry(PersonalTaxModel.TAXABLE_INCOME, "14000.00");
        assertThat(LossCarryBackModel.netCapitalLoss(loss)).isEqualByComparingTo("20000");
        var gain = c.capitalGains(dollars(40_000))
                .netCapitalLossForYearClaimed(null)
                .build();
        assertThat(PersonalTaxModel.compare(gain)).containsEntry("T1.25300", "9000.00");
        assertThat(PersonalTaxModel.refusals(gain.toBuilder()
                        .netCapitalLossForYearClaimed(BigDecimal.ONE)
                        .build()))
                .containsExactly(PersonalTaxModel.NET_CAPITAL_LOSS_FOR_YEAR_CLAIM);
    }

    /**
     * s. 164(6)(c), (f), dies in 2026, a pension of 200,000: own capital losses past the gains by 20,000 (allowable
     * own 40,000 against taxable gains 30,000, as a net of 60,000 gains and 80,000 losses), the estate's 40,000
     * transferred (20,000 allowable, deemed the deceased's in the last year). N 30,000 (Schedule 3 line 19900), O
     * 10,000 without the election. The T1A's net capital lines at most min(N − c, O): c 5,000, min(25,000, 10,000)
     * 10,000; c 20,000, min(10,000, 10,000) 10,000; c 30,000, nil.
     */
    @Test
    void theTransferredLossesGoBackNoFurtherThanTheOwnWould() {
        var c = diesIn2026()
                .pensionIncome(dollars(200_000))
                .capitalGains(dollars(-20_000))
                .capitalLossesTransferred(dollars(40_000));
        assertThat(PersonalTaxModel.netCapitalLoss(c.build())).isEqualByComparingTo("30000");
        for (var claimAndCap :
                Map.of(5_000L, "10000", 20_000L, "10000", 30_000L, "0").entrySet()) {
            var year = c.netCapitalLossForYearClaimed(dollars(claimAndCap.getKey()))
                    .build();
            assertThat(PersonalTaxModel.refusals(year)).isEmpty();
            assertThat(LossCarryBackModel.netCapitalLoss(year))
                    .as("claimed %s", claimAndCap.getKey())
                    .isEqualByComparingTo(claimAndCap.getValue());
        }
    }

    /**
     * Own allowable 10,000 (a capital loss of 20,000), no gains, the estate's 20,000 transferred (10,000 allowable), a
     * pension of 5,000, c 20,000: N 20,000, O 10,000; the net capital lines at most min(nil, 10,000), nil. The year's
     * non-capital loss: E(b) 20,000 less F 5,000, 15,000. Without the election: s. 3(b) still nil, F 5,000; the claim
     * cut to its own part o = 20,000 − (20,000 − 10,000) = 10,000; E(b) 10,000 less F 5,000, 5,000: the non-capital
     * lines at most 5,000 (r, the room the claim meets, 5,000; o − r 5,000).
     */
    @Test
    void theTransferredLossesClaimedPastTheRoomGoBackNoFurtherThanTheOwnPart() {
        var year = diesIn2026()
                .pensionIncome(dollars(5_000))
                .capitalGains(dollars(-20_000))
                .capitalLossesTransferred(dollars(20_000))
                .netCapitalLossForYearClaimed(dollars(20_000))
                .build();
        assertThat(PersonalTaxModel.refusals(year)).isEmpty();
        assertThat(LossCarryBackModel.netCapitalLoss(year)).isEqualByComparingTo("0");
        assertThat(PersonalTaxModel.nonCapitalLoss(year)).isEqualByComparingTo("15000");
        assertThat(LossCarryBackModel.nonCapitalLoss(year)).isEqualByComparingTo("5000");
    }

    /**
     * The gains past the own losses (F's channel): own allowable 10,000 against taxable gains 30,000 (a net gain of
     * 40,000), the estate's 100,000 transferred (50,000 allowable), employment expenses of 100,000 with no employment
     * income (a loss from the source of 100,000), other income 50,000, c nil. N 30,000, O nil: no net capital line.
     * With the election s. 3(b) is nil, F 50,000, the non-capital loss E(a) 100,000 less 50,000, 50,000; without it s.
     * 3(b) 20,000, F 70,000, 30,000: the non-capital lines at most 30,000.
     */
    @Test
    void theTransferredLossesThatMeetTheGainsGoBackNoFurtherThroughTheNonCapitalLoss() {
        var year = diesIn2026()
                .otherIncome(dollars(50_000))
                .employmentExpenses(dollars(100_000))
                .capitalGains(dollars(40_000))
                .capitalLossesTransferred(dollars(100_000))
                .netCapitalLossForYearClaimed(BigDecimal.ZERO)
                .build();
        assertThat(PersonalTaxModel.netCapitalLoss(year)).isEqualByComparingTo("30000");
        assertThat(LossCarryBackModel.netCapitalLoss(year)).isEqualByComparingTo("0");
        assertThat(PersonalTaxModel.nonCapitalLoss(year)).isEqualByComparingTo("50000");
        assertThat(LossCarryBackModel.nonCapitalLoss(year)).isEqualByComparingTo("30000");
    }

    /**
     * s. 164(6)(d), the terminal loss transferred a loss from its own source (s. 20(1), s. 9(2)), with a Subdivision e
     * deduction past the other income. Dies in 2026: interest 10,000, an RRSP deduction (s. 60(i)) of 8,000, a terminal
     * loss of 10,000. s. 3(a) 10,000 (the interest; the class's source no income), (c) 2,000, (d) nil past the loss:
     * net income nil. E(a) 10,000 less F 2,000: a non-capital loss of 8,000. Without the election (f): E nil, F 2,000,
     * none, so nothing of it goes back. (Set against the interest instead, s. 3(a) nil, (c) nil, and no loss at all.)
     */
    @Test
    void aTerminalLossTransferredIsALossFromItsOwnSource() {
        var year = diesIn2026()
                .interest(dollars(10_000))
                .rrspDeduction(dollars(8_000))
                .terminalLossTransferred(dollars(10_000))
                .build();
        assertThat(PersonalTaxModel.refusals(year)).isEmpty();
        assertThat(PersonalTaxModel.compare(year)).containsEntry(PersonalTaxModel.NET_INCOME, "0.00");
        assertThat(PersonalTaxModel.nonCapitalLoss(year)).isEqualByComparingTo("8000");
        assertThat(LossCarryBackModel.nonCapitalLoss(year)).isEqualByComparingTo("0");
    }

    /**
     * s. 164(6)(d) on the rental property's class: the estate's s. 20(16) deduction comes off the rents (s. 20(1),
     * "wholly applicable to that source"), line 12600 as amended (s. 164(6)(e)). Dies in 2026: rents 10,000, an RRSP
     * deduction of 8,000, 10,000 elected on the rental. Line 12600 nil, s. 3(a) nil, (c) nil: net income nil, line 23200
     * nil. E(a) nil (the rents' source no loss), F nil: no non-capital loss, the RRSP deduction finding no income (on a
     * source of its own the same election leaves s. 3(c) 2,000 and a loss of 8,000).
     */
    @Test
    void aRentalPropertysTerminalLossComesOffTheRents() {
        var year = diesIn2026()
                .rentalIncome(dollars(10_000))
                .rrspDeduction(dollars(8_000))
                .rentalTerminalLossTransferred(dollars(10_000))
                .build();
        assertThat(PersonalTaxModel.refusals(year)).isEmpty();
        assertThat(PersonalTaxModel.compare(year))
                .containsEntry("T1.12600", "0.00")
                .containsEntry(PersonalTaxModel.TOTAL_INCOME, "0.00")
                .containsEntry("T1.23200", "0.00")
                .containsEntry(PersonalTaxModel.NET_INCOME, "0.00");
        assertThat(PersonalTaxModel.nonCapitalLoss(year)).isEqualByComparingTo("0");
        assertThat(PersonalTaxModel.nonCapitalLoss(year.toBuilder()
                        .rentalTerminalLossTransferred(BigDecimal.ZERO)
                        .terminalLossTransferred(dollars(10_000))
                        .build()))
                .isEqualByComparingTo("8000");
    }

    /**
     * Interest 10,000 only, 10,000 elected on a property with no income on the return: line 12600 nil, line 15000
     * 10,000, line 23200 10,000, net income nil; E(a) 10,000 less F 10,000, no non-capital loss.
     */
    @Test
    void aTerminalLossOfASourceWithNoIncomeIsOnLine23200() {
        var year = diesIn2026()
                .interest(dollars(10_000))
                .terminalLossTransferred(dollars(10_000))
                .build();
        assertThat(PersonalTaxModel.compare(year))
                .containsEntry("T1.12600", "0.00")
                .containsEntry(PersonalTaxModel.TOTAL_INCOME, "10000.00")
                .containsEntry("T1.23200", "10000.00")
                .containsEntry(PersonalTaxModel.LINE_23200 + "terminalLossTransferred", "10000.00")
                .containsEntry(PersonalTaxModel.NET_INCOME, "0.00");
        assertThat(PersonalTaxModel.nonCapitalLoss(year)).isEqualByComparingTo("0");
    }

    /**
     * Rents 6,000 and interest 10,000, 10,000 elected on the rental: line 12600 a loss of 4,000 (s. 9(2)), line 15000
     * 6,000 (s. 3(a) the interest, (d) the rental loss), line 23200 nil, net income 6,000; E(a) 4,000 less F 10,000, no
     * non-capital loss. With an RRSP deduction of 8,000 and no interest: line 15000 −4,000, net income nil, E(a) 4,000
     * less F nil, a loss of 4,000; without the election the rents 6,000 less 8,000, F nil and no loss, so none of it goes
     * back (s. 164(6)(f)).
     */
    @Test
    void aRentalPropertysTerminalLossPastTheRentsIsARentalLoss() {
        var year = diesIn2026()
                .rentalIncome(dollars(6_000))
                .interest(dollars(10_000))
                .rentalTerminalLossTransferred(dollars(10_000))
                .build();
        assertThat(PersonalTaxModel.compare(year))
                .containsEntry("T1.12600", "-4000.00")
                .containsEntry(PersonalTaxModel.TOTAL_INCOME, "6000.00")
                .containsEntry("T1.23200", "0.00")
                .containsEntry(PersonalTaxModel.NET_INCOME, "6000.00");
        assertThat(PersonalTaxModel.nonCapitalLoss(year)).isEqualByComparingTo("0");
        var noInterest = year.toBuilder()
                .interest(BigDecimal.ZERO)
                .rrspDeduction(dollars(8_000))
                .build();
        assertThat(PersonalTaxModel.compare(noInterest))
                .containsEntry(PersonalTaxModel.TOTAL_INCOME, "-4000.00")
                .containsEntry(PersonalTaxModel.NET_INCOME, "0.00");
        assertThat(PersonalTaxModel.nonCapitalLoss(noInterest)).isEqualByComparingTo("4000");
        assertThat(LossCarryBackModel.nonCapitalLoss(noInterest)).isEqualByComparingTo("0");
        assertThat(PersonalTaxModel.refusals(PersonalTaxCase.nothing()
                        .diesNextYear(true)
                        .rentalIncome(dollars(5_000))
                        .rentalTerminalLossTransferred(dollars(1_000))
                        .build()))
                .containsExactly(PersonalTaxModel.RENTAL_TERMINAL_LOSS_TRANSFERRED);
    }

    /**
     * The design's example: dies in 2026, a pension of 15,000 at 70, a rental loss of 20,000, a terminal loss
     * transferred of 25,000. Total income −5,000 (the rental loss in it), net income nil. E(a) rental 20,000 and the
     * terminal loss 25,000, 45,000, less F 15,000 (the pension): a non-capital loss of 30,000. Without the election: E(a)
     * 20,000 less 15,000, 5,000, the most the T1A's lines may take (s. 164(6)(f)). With no rental loss: a loss of 10,000,
     * none of it back. On the year before a death, refused.
     */
    @Test
    void aTerminalLossTransferredGoesBackNoFurtherThanTheYearWithoutIt() {
        var c = diesIn2026().pensionIncome(dollars(15_000)).terminalLossTransferred(dollars(25_000));
        var withRental = c.rentalIncome(dollars(-20_000)).build();
        assertThat(PersonalTaxModel.compare(withRental)).containsEntry(PersonalTaxModel.NET_INCOME, "0.00");
        assertThat(PersonalTaxModel.nonCapitalLoss(withRental)).isEqualByComparingTo("30000");
        assertThat(LossCarryBackModel.nonCapitalLoss(withRental)).isEqualByComparingTo("5000");
        var alone = c.rentalIncome(BigDecimal.ZERO).build();
        assertThat(PersonalTaxModel.nonCapitalLoss(alone)).isEqualByComparingTo("10000");
        assertThat(LossCarryBackModel.nonCapitalLoss(alone)).isEqualByComparingTo("0");
        assertThat(PersonalTaxModel.refusals(PersonalTaxCase.nothing()
                        .diesNextYear(true)
                        .pensionIncome(dollars(20_000))
                        .terminalLossTransferred(dollars(1_000))
                        .build()))
                .containsExactly(PersonalTaxModel.TERMINAL_LOSS_TRANSFERRED);
    }

    /** s. 164(6)(c) deems them losses "in the taxpayer's last taxation year": on the year before a death, refused. */
    @Test
    void lossesTransferredToAYearNotTheLastAreRefused() {
        var c = PersonalTaxCase.nothing()
                .diesNextYear(true)
                .pensionIncome(dollars(20_000))
                .capitalLossesTransferred(dollars(1_000))
                .build();
        assertThat(PersonalTaxModel.refusals(c)).containsExactly(PersonalTaxModel.CAPITAL_LOSSES_TRANSFERRED);
    }

    private static PersonalTaxCase.PersonalTaxCaseBuilder diesIn2026() {
        return PersonalTaxCase.nothing().age(70).finalReturn(true).dateOfDeath(LocalDate.parse("2026-06-30"));
    }

    private static BigDecimal dollars(long amount) {
        return BigDecimal.valueOf(amount);
    }
}
