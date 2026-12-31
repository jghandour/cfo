package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.calculate;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.deceased;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.holdingOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.opening;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.shareClass;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.sharesAtDeath;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.sharesOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.windingUp;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaim;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import java.math.BigDecimal;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * 50% solution (ITA ss. 83(2), 112(3.2), 164(6)), share classes, fixed claims, paid-up capital, share ratios, and
 * exchanged frozen shares (s. 112(7)) worked from the law.
 */
class SharesAtDeathFiftyPercentAndClassesWorkedExamplesTest implements WithAssertions {

    private static final PersonId P1 = PersonId.of("p1");
    private static final PersonId P2 = PersonId.of("p2");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");

    private static SharesAtDeath.Deceased deceasedOf(SharesAtDeath response, PersonId person) {
        return requireNonNull(response.deceased().get(person));
    }

    private static SharesAtDeath.Holding holding(SharesAtDeath response, PersonId person, CorporationId corp) {
        return requireNonNull(deceasedOf(response, person).holdings().get(corp));
    }

    /**
     * Classic 50% solution: HoldCo ($100,000 cash, $100 PUC, $100,000 life insurance CDA), Alex ($300,000 RRIF, ACB
     * $100). Double tax / carry-back has $49,950 stop-loss reduction (leaving $49,950 loss carried back); 50% solution
     * caps the capital dividend at $49,950 (nil stop-loss reduction) so all $99,900 loss carries back and wins.
     */
    @Test
    void fiftyPercentSolutionCapsCapitalDividendToPreserveFullLossCarryBack() {
        var response = calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15")
                        .rrifPayments(money("300000"))
                        .build())
                .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "100")
                        .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                .date(day("2026-12-31"))
                                .proceeds(money("100000"))
                                .build()))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .build())));

        var d = deceasedOf(response, P1);
        assertThat(d.way()).isEqualTo(Way.FIFTY_PERCENT_SOLUTION);
        assertThat(d.cheapest()).isEqualTo(Way.FIFTY_PERCENT_SOLUTION);
        assertThat(d.doubleTax().estateDisposition().stopLossReduction()).isEqualTo(money("49950"));
        assertThat(d.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("49950"));
        var fps = requireNonNull(d.fiftyPercentSolution());
        assertThat(fps.capitalDividend()).isEqualTo(money("49950"));
        assertThat(fps.estateDisposition().stopLossReduction()).isEqualTo(money("0"));
        assertThat(fps.capitalLossesTransferred()).isEqualTo(money("99900"));
    }

    /**
     * Co-holders Alex (50%, ACB $50, {@code FIFTY_PERCENT_SOLUTION}) and Sam (50%, ACB $20,000, {@code LOSS_CARRY_BACK})
     * in HoldCo ($100,000 cash, $100 PUC, $100,000 CDA): Alex's 50% solution caps HoldCo's capital dividend at $49,950
     * ($24,975 to Alex, nil stop-loss, $49,950 carried back), while Sam's carry-back uses the plain wind-up ($9,975
     * stop-loss, $39,975 carried back).
     */
    @Test
    void fiftyPercentSolutionWithCoHolderOnLossCarryBack() {
        var response = calculate(sharesAtDeath(
                        deceased("p1", "Alex", 80, "2026-06-15")
                                .rrifPayments(money("300000"))
                                .build(),
                        deceased("p2", "Sam", 78, "2026-09-15")
                                .rrifPayments(money("300000"))
                                .build())
                .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "100")
                        .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                .date(day("2026-12-31"))
                                .proceeds(money("100000"))
                                .build()))
                        .build()))
                .holdings(List.of(
                        holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .way(Way.FIFTY_PERCENT_SOLUTION)
                                .build(),
                        holdingOf("p2", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("20000"))
                                .way(Way.LOSS_CARRY_BACK)
                                .build())));

        var p1 = deceasedOf(response, P1);
        var fps1 = requireNonNull(p1.fiftyPercentSolution());
        assertThat(fps1.capitalDividend()).isEqualTo(money("24975"));
        assertThat(fps1.estateDisposition().stopLossReduction()).isEqualTo(money("0"));
        assertThat(fps1.capitalLossesTransferred()).isEqualTo(money("49950"));
        var p2 = deceasedOf(response, P2);
        assertThat(p2.way()).isEqualTo(Way.LOSS_CARRY_BACK);
        assertThat(p2.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("39975"));
        assertThat(requireNonNull(p2.fiftyPercentSolution()).capitalDividend()).isEqualTo(money("15000"));
    }

    /**
     * Best capital dividend on 50% solution: HoldCo ($2,000,000 cash, $1,000,000 CDA, ACB $1,000,000): the full
     * $1,000,000 capital dividend incurs $500,000 stop-loss reduction (still leaving $1,500,000 loss carried back,
     * wiping out the $1,000,000 death gain) and maximizes {@code toHeirs}.
     */
    @Test
    void fiftyPercentSolutionTakesFullCdaWhenRemainingLossStillCoversDeathGain() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(windingUp("holdco", "HoldCo", "2000000", "0")
                                .opening(opening("1000000", "0"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("1000000"))
                                .way(Way.FIFTY_PERCENT_SOLUTION)
                                .build())));

        var fps = requireNonNull(deceasedOf(response, P1).fiftyPercentSolution());
        assertThat(fps.capitalDividend()).isEqualTo(money("1000000"));
        assertThat(fps.estateDisposition().stopLossReduction()).isEqualTo(money("500000"));
        assertThat(fps.capitalLossesTransferred()).isEqualTo(money("1500000"));
    }

    /**
     * Preferred held by another ($10 redemption value, $10 PUC) with $80,000 CDA and Alex holding common ($30 PUC/ACB):
     * Alex's death value is $99,990 ($99,960 gain); plain wind-up gives $80,000 capital dividend, $30,020 stop-loss,
     * $69,940 loss carried back ({@code LOSS_CARRY_BACK} ties/wins over 50% solution).
     */
    @Test
    void fiftyPercentSolutionWithPreferredHeldByAnother() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "40")
                                .opening(opening("80000", "0"))
                                .build()))
                        .fixedClaims(List.of(FixedClaim.builder()
                                .id("preferred")
                                .corporationId(HOLDCO)
                                .redemptionValue(money("10"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("30"))
                                .sharesPaidUpCapital(money("30"))
                                .build())));

        var d = deceasedOf(response, P1);
        assertThat(holding(response, P1, HOLDCO).proceedsOfDisposition()).isEqualTo(money("99990"));
        assertThat(d.capitalGain()).isEqualTo(money("99960"));
        assertThat(d.doubleTax().estateDisposition().stopLossReduction()).isEqualTo(money("30020"));
        assertThat(d.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("69940"));
        assertThat(d.way()).isEqualTo(Way.LOSS_CARRY_BACK);
    }

    /**
     * Share-by-share stop-loss across two classes (preferred $100,000 claim, ACB $100,000, PUC $0; common ACB $0, PUC
     * $50,000; $200,000 cash, $150,000 CDA): double tax has $125,000 stop-loss ($25,000 loss carried back); 50%
     * solution chooses $126,320.16 capital dividend ($101,320.16 stop-loss, $48,679.84 carried back, regression on
     * 2027 T3 tables).
     */
    @Test
    void twoClassesComputeStopLossShareByShare() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(windingUp("holdco", "HoldCo", "200000", "50000")
                                .opening(opening("150000", "0"))
                                .build()))
                        .fixedClaims(List.of(FixedClaim.builder()
                                .id("preferred")
                                .corporationId(HOLDCO)
                                .redemptionValue(money("100000"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .fixedClaimShares(List.of(FixedClaimShare.builder()
                                        .claimId("preferred")
                                        .share(Rate.of("1"))
                                        .sharesAdjustedCostBase(money("100000"))
                                        .sharesPaidUpCapital(money("0"))
                                        .build()))
                                .sharesAdjustedCostBase(money("100000"))
                                .sharesPaidUpCapital(money("50000"))
                                .build())));

        var d = deceasedOf(response, P1);
        assertThat(d.capitalGain()).isEqualTo(money("100000"));
        assertThat(d.doubleTax().estateDisposition().stopLossReduction()).isEqualTo(money("125000"));
        assertThat(d.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("25000"));
        assertThat(d.way()).isEqualTo(Way.FIFTY_PERCENT_SOLUTION);
        var fps = requireNonNull(d.fiftyPercentSolution());
        assertThat(fps.capitalDividend()).isEqualTo(money("126320.16"));
        assertThat(fps.estateDisposition().stopLossReduction()).isEqualTo(money("101320.16"));
    }

    /**
     * Fixed claim valued below PUC at death ($60,000 FMV given vs $100,000 ACB and $100,000 PUC): $40,000 capital loss
     * on the final return and $40,000 capital gain in the estate on wind-up (s. 54(j)), so nil loss carried back.
     */
    @Test
    void fixedClaimValuedBelowPaidUpCapitalGivesEstateGainAndFinalReturnLoss() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "100000")
                                .build()))
                        .fixedClaims(List.of(FixedClaim.builder()
                                .id("preferred")
                                .corporationId(HOLDCO)
                                .redemptionValue(money("100000"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .fixedClaimShares(List.of(FixedClaimShare.builder()
                                        .claimId("preferred")
                                        .share(Rate.of("1"))
                                        .sharesAdjustedCostBase(money("100000"))
                                        .sharesPaidUpCapital(money("100000"))
                                        .build()))
                                .sharesAdjustedCostBase(money("100000"))
                                .sharesPaidUpCapital(money("100000"))
                                .sharesFairMarketValue(money("60000"))
                                .build())));

        var d = deceasedOf(response, P1);
        assertThat(d.capitalGain()).isEqualTo(money("-40000"));
        assertThat(d.doubleTax().estateDisposition().capitalGain()).isEqualTo(money("40000"));
        assertThat(d.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("0"));
        assertThat(d.way()).isEqualTo(Way.DOUBLE_TAX);
    }

    /**
     * Pro-rata fixed claims when cash ($100,000) is short of total claims ($80,000 class A + $40,000 class B =
     * $120,000): Alex's class B receives 40/120 × $100,000 = $33,333.33 ($33,233.33 gain over $100 ACB, carried back).
     */
    @Test
    void fixedClaimsProRateWhenCorporationCannotMeetAllClaims() {
        var response = calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15")
                        .rrifPayments(money("300000"))
                        .build())
                .corporations(
                        List.of(windingUp("holdco", "HoldCo", "100000", "100").build()))
                .fixedClaims(List.of(
                        FixedClaim.builder()
                                .id("class-a")
                                .corporationId(HOLDCO)
                                .redemptionValue(money("80000"))
                                .build(),
                        FixedClaim.builder()
                                .id("class-b")
                                .corporationId(HOLDCO)
                                .redemptionValue(money("40000"))
                                .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .fixedClaimShares(List.of(FixedClaimShare.builder()
                                .claimId("class-b")
                                .share(Rate.of("1"))
                                .build()))
                        .sharesAdjustedCostBase(money("100"))
                        .sharesPaidUpCapital(money("100"))
                        .build())));

        var h = holding(response, P1, HOLDCO);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("33333.33"));
        assertThat(h.capitalGain()).isEqualTo(money("33233.33"));
        assertThat(deceasedOf(response, P1).lossCarryBack().capitalLossesTransferred())
                .isEqualTo(money("33233.33"));
    }

    /**
     * Exchanged frozen shares under s. 112(7): OpCo ($12,000 cash/PUC), frozen shares cost $50,000, $1,000 capital
     * dividends on frozen shares + $30,000 on old shares whose pre-exchange ACB was $20,000. Loss before s. 112(3) is
     * $38,000; s. 112(7) caps the old-share dividends at $20,000 old ACB, so {@code lessDividendsReceived = $1,000 +
     * $20,000 = $21,000} and {@code capitalGain = -$17,000}.
     */
    @Test
    void frozenSharesOldShareDividendsCappedAtOldShareAdjustedCostBaseUnderSection112_7() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(
                                windingUp("opco", "OpCo", "12000", "12000").build()))
                        .fixedClaims(List.of(FixedClaim.builder()
                                .id("frozen")
                                .corporationId(OPCO)
                                .redemptionValue(money("100000"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "opco")
                                .fixedClaimShares(List.of(FixedClaimShare.builder()
                                        .claimId("frozen")
                                        .share(Rate.of("1"))
                                        .sharesAdjustedCostBase(money("50000"))
                                        .sharesPaidUpCapital(money("12000"))
                                        .capitalDividendsReceived(money("1000"))
                                        .oldShareCapitalDividendsReceived(money("30000"))
                                        .oldShareAdjustedCostBase(money("20000"))
                                        .build()))
                                .sharesAdjustedCostBase(money("50000"))
                                .sharesPaidUpCapital(money("12000"))
                                .capitalDividendsReceived(money("31000"))
                                .build())));

        var h = holding(response, P1, OPCO);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("12000"));
        assertThat(h.lessDividendsReceived()).isEqualTo(money("21000"));
        assertThat(h.capitalGain()).isEqualTo(money("-17000"));
    }

    /**
     * Exact share ratio 1/12 of $1,000,000.02 = $83,333.335 -> rounds half-up to $83,333.34 (not $83,333.33).
     */
    @Test
    void oneOfTwelveSharesRoundsHalfCentUp() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(
                                windingUp("holdco", "HoldCo", "1000000.02", "0").build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .shares(new BigDecimal("1"))
                                .issuedShares(new BigDecimal("12"))
                                .sharesAdjustedCostBase(money("0"))
                                .build())));

        assertThat(holding(response, P1, HOLDCO).proceedsOfDisposition()).isEqualTo(money("83333.34"));
    }

    /**
     * Class paid-up capital by shares: OpCo ($200 cash, $100 GRIP, common class $0.02 PUC on 100 issued shares, Alex
     * holds 25): wind-up rounds PUC to $0 and pays Alex $50 ($25 eligible, $25 non-eligible).
     */
    @Test
    void classPaidUpCapitalBySharesSplitsWindUpByShareCount() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 60, "2026-06-15").build())
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(OPCO)
                                .name("OpCo")
                                .opening(opening("0", "100"))
                                .windUp(WindUpYear.builder()
                                        .cash(money("200"))
                                        .shareClasses(List.of(shareClass("common", "100", "0.02")
                                                .build()))
                                        .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                                .holderId(PartyId.of("p1"))
                                                .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                .holdings(List.of(sharesOf("common", "25")))
                                                .build()))
                                        .build())
                                .build()))
                        .holdings(List.of(holdingOf("p1", "opco")
                                .payoutShare(Rate.of("0.25"))
                                .sharesAdjustedCostBase(money("0"))
                                .build())));

        var wu = requireNonNull(holding(response, P1, OPCO).distributions().windUp());
        assertThat(wu.paidUpCapital()).isEqualTo(money("0"));
        assertThat(wu.eligible()).isEqualTo(money("25"));
        assertThat(wu.nonEligible()).isEqualTo(money("25"));
    }

    /**
     * Own paid-up capital ($100) overrides proportional share of corporation's $1,000 PUC on a 50% holding: wind-up
     * returns $100 PUC and $49,900 non-eligible dividend (vs $500 PUC if proportional).
     */
    @Test
    void ownPaidUpCapitalOverridesProportionalShare() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(
                                windingUp("holdco", "HoldCo", "100000", "1000").build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("100"))
                                .sharesPaidUpCapital(money("100"))
                                .build())));

        var wu = requireNonNull(holding(response, P1, HOLDCO).distributions().windUp());
        assertThat(wu.paidUpCapital()).isEqualTo(money("100"));
        assertThat(wu.nonEligible()).isEqualTo(money("49900"));
    }

    /**
     * Part of the shares (50% of $100,000 cash, $100 PUC, ACB $50): value $50,000, gain $49,950, wind-up returns $50
     * PUC and $49,950 non-eligible dividend, full $49,950 loss carried back.
     */
    @Test
    void partOfTheSharesProRatesValueAndPaidUpCapital() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(
                                windingUp("holdco", "HoldCo", "100000", "100").build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build())));

        var h = holding(response, P1, HOLDCO);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("50000"));
        var wu = requireNonNull(h.distributions().windUp());
        assertThat(wu.paidUpCapital()).isEqualTo(money("50"));
        assertThat(wu.nonEligible()).isEqualTo(money("49950"));
    }

    /**
     * Preferred ($10 claim) and common both held by Alex ($40 PUC/ACB, $40,000 CDA) vs preferred held by another ($30
     * PUC/ACB): holding both gives $100,000 proceeds ($40 PUC, $40,000 capital, $59,960 non-eligible); holding common
     * alone gives $99,990 proceeds ($30 PUC, $40,000 capital, $59,960 non-eligible).
     */
    @Test
    void preferredAndCommonBothHeldVersusPreferredHeldByAnother() {
        var both =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "40")
                                .opening(opening("40000", "0"))
                                .build()))
                        .fixedClaims(List.of(FixedClaim.builder()
                                .id("preferred")
                                .corporationId(HOLDCO)
                                .redemptionValue(money("10"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .fixedClaimShares(List.of(FixedClaimShare.builder()
                                        .claimId("preferred")
                                        .share(Rate.of("1"))
                                        .build()))
                                .sharesAdjustedCostBase(money("40"))
                                .sharesPaidUpCapital(money("40"))
                                .build())));
        var commonOnly =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "40")
                                .opening(opening("40000", "0"))
                                .build()))
                        .fixedClaims(List.of(FixedClaim.builder()
                                .id("preferred")
                                .corporationId(HOLDCO)
                                .redemptionValue(money("10"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("30"))
                                .sharesPaidUpCapital(money("30"))
                                .build())));

        assertThat(holding(both, P1, HOLDCO).proceedsOfDisposition()).isEqualTo(money("100000"));
        assertThat(requireNonNull(holding(both, P1, HOLDCO).distributions().windUp())
                        .paidUpCapital())
                .isEqualTo(money("40"));
        assertThat(holding(commonOnly, P1, HOLDCO).proceedsOfDisposition()).isEqualTo(money("99990"));
        assertThat(requireNonNull(
                                holding(commonOnly, P1, HOLDCO).distributions().windUp())
                        .paidUpCapital())
                .isEqualTo(money("30"));
    }
}
