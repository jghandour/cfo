package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.calculate;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.deceased;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.holdingOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.lossCarriedBack;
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
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaim;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.LifeInsurancePolicy;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Redemption;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.math.BigDecimal;
import java.util.List;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Shares redeemed from the estate at whole cases worked by hand from the law before the engine ran: the price (the
 * holding's part of the corporation's route-free winding-up as its year closed, a fixed claim paid first), the deemed
 * dividend (ITA s. 84(3)) and its capital, eligible and non-eligible parts (s. 83(2), 89(14), 184(3)(c)), the estate's
 * proceeds and cost (s. 54 "proceeds of disposition" (j), s. 70(5)(b)), the stop-loss rule (s. 112(3.2)), the loss
 * denied an estate affiliated with the corporation (s. 40(3.6), (3.61)), each class on its own (s. 47(1)), and whether
 * the corporations statute lets the corporation pay (OBCA s. 30(2), 32(2), 35(1)). Alex dies on December 31, 2026; the
 * shares are redeemed on January 1, 2027, in the estate's first taxation year (a graduated rate estate, the shares
 * acquired on the death: (iii) of s. 112(3.2)(a) is half the lesser of the loss and the gain at death). The tax on the
 * figures is personal tax's and the estate T3's, which their own tests check; the workings' estate returns, of 2027,
 * were re-recorded when 2027's tables were stored and aren't asserted here.
 */
class SharesAtDeathRedemptionWorkedExamplesTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");

    /**
     * Each row of the holding's redemption: its class, the price, the shares' paid-up capital, the deemed dividend and
     * its capital, eligible and non-eligible parts, the estate's proceeds and cost, the stop-loss reduction and the
     * loss denied.
     */
    private ListAssert<Tuple> assertRedeemed(SharesAtDeath response, String corporation) {
        var holding = requireNonNull(
                requireNonNull(response.deceased().get(ALEX)).holdings().get(CorporationId.of(corporation)));
        return assertThat(requireNonNull(holding.redemption()).classes().stream()
                .map(c -> tuple(
                        c.shareClassId(),
                        c.price(),
                        c.paidUpCapital(),
                        c.deemedDividend(),
                        c.capitalDividend(),
                        c.eligibleDividend(),
                        c.nonEligibleDividend(),
                        c.proceedsOfDisposition(),
                        c.adjustedCostBase(),
                        c.stopLossReduction(),
                        c.lossDenied()))
                .toList());
    }

    private Tuple row(
            @Nullable String shareClass,
            String price,
            String paidUpCapital,
            String deemedDividend,
            String capital,
            String eligible,
            String nonEligible,
            String proceeds,
            String adjustedCostBase,
            String stopLossReduction,
            String lossDenied) {
        return tuple(
                shareClass == null ? null : ShareClassId.of(shareClass),
                money(price),
                money(paidUpCapital),
                money(deemedDividend),
                money(capital),
                money(eligible),
                money(nonEligible),
                money(proceeds),
                money(adjustedCostBase),
                money(stopLossReduction),
                money(lossDenied));
    }

    /** Alex's gain at death on the final return (s. 70(5)(a)) and the estate's loss the way taken carries back to it. */
    private void assertFinalReturn(SharesAtDeath response, Way way, String gainAtDeath, String carriedBack) {
        var alex = requireNonNull(response.deceased().get(ALEX));
        assertThat(alex.way()).isEqualTo(way);
        assertThat(alex.capitalGain()).isEqualTo(money(gainAtDeath));
        assertThat(alex.outcome(way).capitalLossesTransferred()).isEqualTo(money(carriedBack));
    }

    private static PersonalTaxRequest.Taxpayer alex() {
        return deceased("alex", "Alex", 80, "2026-12-31").build();
    }

    private static Redemption onNewYearsDay(boolean elected, boolean affiliated) {
        return Redemption.builder()
                .date(day("2027-01-01"))
                .subsection83_2Elected(elected)
                .affiliatedImmediatelyAfter(affiliated)
                .build();
    }

    /** OpCo: $1,000,000 of cash, $1,000 of paid-up capital, a $100,000 GRIP and {@code cda} of CDA, nothing else. */
    private static SharesAtDeathRequest.SharesAtDeathRequestBuilder opco(String cda) {
        return sharesAtDeath(alex())
                .corporations(List.of(windingUp("opco", "OpCo", "1000000", "1000")
                        .opening(opening(cda, "100000"))
                        .build()));
    }

    /** Alex's 300 of OpCo's 1,000 common shares (cost and paid-up capital $300), the way the loss carry-back. */
    private static Holding.HoldingBuilder alexs300(Redemption redemption) {
        return holdingOf("alex", "opco")
                .shares(new BigDecimal("300"))
                .issuedShares(new BigDecimal("1000"))
                .sharesAdjustedCostBase(money("300"))
                .sharesPaidUpCapital(money("300"))
                .way(Way.LOSS_CARRY_BACK)
                .redemption(redemption);
    }

    /** {@link #alexs300}, worth $300,000 immediately before the death (given). */
    private static Holding alexs300Worth300000(Redemption redemption) {
        return alexs300(redemption).sharesFairMarketValue(money("300000")).build();
    }

    /** The other 700 of the corporation's 1,000 shares, Sam's. */
    private static OtherHolding others700(String corporation) {
        return OtherHolding.builder()
                .corporationId(CorporationId.of(corporation))
                .shares(new BigDecimal("700"))
                .issuedShares(new BigDecimal("1000"))
                .sharesPaidUpCapital(money("700"))
                .build();
    }

    // One class of shares

    /**
     * OpCo redeems Alex's 300 shares from the estate, not elected under s. 83(2), its CDA $200,000. The price: 30% of
     * the route-free winding-up's $1,000,000, $300,000 (no tax, no refund). The deemed dividend $300,000 − $300 =
     * $299,700 (s. 84(3)(a)); the policy's UP_TO_THE_ROOM designates eligible the least of it and the GRIP's room,
     * $100,000 (s. 89(14)), the other $199,700 non-eligible. The estate's proceeds $300, its cost $300,000, its loss
     * $299,700; no capital dividend, so no stop-loss reduction ((a)(i) nil). The gain at death $299,700; the loss, all
     * carried back (given, s. 164(6)), leaves the final return's gain nil.
     */
    @Test
    void notElectedTheDividendIsEligibleUpToTheRoom() {
        var response = calculate(opco("200000")
                .holdings(List.of(alexs300Worth300000(onNewYearsDay(false, false))))
                .otherHoldings(List.of(others700("opco")))
                .estates(List.of(lossCarriedBack("alex", "299700"))));

        assertRedeemed(response, "opco")
                .containsExactly(
                        row(null, "300000", "300", "299700", "0", "100000", "199700", "300", "300000", "0", "0"));
        assertFinalReturn(response, Way.LOSS_CARRY_BACK, "299700", "299700");
    }

    /**
     * As {@link #notElectedTheDividendIsEligibleUpToTheRoom}, elected under s. 83(2): T2054 line 100 is $299,700, its
     * capital part the lesser of it and the $200,000 CDA (s. 83(2)(a)), the excess $99,700 a separate taxable
     * dividend (s. 184(3)(c)), non-eligible. Stop-loss: (i) $200,000; (ii) $299,700 − $99,700 = $200,000; the lesser
     * $200,000 is past (iii)'s $149,850 by $50,150. The loss $299,700 − $50,150 = $249,550, the whole of s.
     * 164(6)(a)'s excess, carried back (given): the final return's gain $299,700 − $249,550 = $50,150.
     */
    @Test
    void electedTheStopLossTakesWhatThePastHalfCapitalDividendSaved() {
        var response = calculate(opco("200000")
                .holdings(List.of(alexs300Worth300000(onNewYearsDay(true, false))))
                .otherHoldings(List.of(others700("opco")))
                .estates(List.of(lossCarriedBack("alex", "249550"))));

        assertRedeemed(response, "opco")
                .containsExactly(
                        row(null, "300000", "300", "299700", "200000", "0", "99700", "300", "300000", "50150", "0"));
        assertFinalReturn(response, Way.LOSS_CARRY_BACK, "299700", "249550");
    }

    /**
     * As {@link #notElectedTheDividendIsEligibleUpToTheRoom} ($100,000 eligible, $199,700 non-eligible), the estate
     * affiliated with OpCo immediately after (s. 251.1) and $100,000 of its loss carried back (given): that part is the
     * deceased's (s. 164(6)(c)), not denied (s. 40(3.61)); the other $199,700 is deemed nil (s. 40(3.6)(a)). The final
     * return's gain $299,700 − $100,000 = $199,700.
     */
    @Test
    void affiliatedTheLossNotCarriedBackIsDenied() {
        var response = calculate(opco("200000")
                .holdings(List.of(alexs300Worth300000(onNewYearsDay(false, true))))
                .otherHoldings(List.of(others700("opco")))
                .estates(List.of(lossCarriedBack("alex", "100000"))));

        assertRedeemed(response, "opco")
                .containsExactly(
                        row(null, "300000", "300", "299700", "0", "100000", "199700", "300", "300000", "0", "199700"));
        assertFinalReturn(response, Way.LOSS_CARRY_BACK, "299700", "100000");
    }

    /**
     * As {@link #notElectedTheDividendIsEligibleUpToTheRoom}, {@code DOUBLE_TAX} and affiliated immediately after (s.
     * 251.1): nothing is elected under s. 164(6), so s. 40(3.61) saves none of the loss and s. 40(3.6)(a) deems all of
     * it nil ({@code lossDenied} $299,700, T3 capital gains nil), while {@code estateDisposition} keeps the loss before
     * (3.6) and the carry-back outcome still transfers $299,700.
     */
    @Test
    void affiliatedDoubleTaxDeniesTheWholeLoss() {
        var response = calculate(opco("200000")
                .holdings(List.of(alexs300(onNewYearsDay(false, true))
                        .sharesFairMarketValue(money("300000"))
                        .way(Way.DOUBLE_TAX)
                        .build()))
                .otherHoldings(List.of(others700("opco"))));

        assertRedeemed(response, "opco")
                .containsExactly(
                        row(null, "300000", "300", "299700", "0", "100000", "199700", "300", "300000", "0", "299700"));
        assertFinalReturn(response, Way.DOUBLE_TAX, "299700", "0");
        var alex = requireNonNull(response.deceased().get(ALEX));
        assertThat(alex.doubleTax().estateDisposition().capitalGain()).isEqualTo(money("-299700"));
        assertThat(alex.doubleTax().estate().netCapitalLoss()).isEqualTo(money("0"));
        assertThat(alex.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("299700"));
    }

    /**
     * As {@link #electedTheStopLossTakesWhatThePastHalfCapitalDividendSaved}, with $100,000 of CDA: capital $100,000,
     * the excess $199,700 non-eligible (s. 184(3)(c); no eligible part on an elected dividend). Stop-loss: (i)
     * $100,000, (ii) $299,700 − $199,700 = $100,000, not past (iii)'s $149,850, so no reduction; the whole $299,700
     * loss carries back (given), leaving the final return's gain nil.
     */
    @Test
    void electedWithinHalfHasNoStopLoss() {
        var response = calculate(opco("100000")
                .holdings(List.of(alexs300Worth300000(onNewYearsDay(true, false))))
                .otherHoldings(List.of(others700("opco")))
                .estates(List.of(lossCarriedBack("alex", "299700"))));

        assertRedeemed(response, "opco")
                .containsExactly(
                        row(null, "300000", "300", "299700", "100000", "0", "199700", "300", "300000", "0", "0"));
        assertFinalReturn(response, Way.LOSS_CARRY_BACK, "299700", "299700");
    }

    /**
     * As {@link #electedTheStopLossTakesWhatThePastHalfCapitalDividendSaved}, with the s. 83(2) election and the loss
     * carried back omitted so {@code MOST_TO_ESTATE} chooses both: electing s. 83(2) leaves the estate more than not
     * electing, so the holding records {@code subsection83_2Elected} as chosen and carries back $249,550.
     */
    @Test
    void policyElectsSubsection83_2WhenItLeavesMore() {
        var response = calculate(opco("200000")
                .holdings(List.of(alexs300(Redemption.builder()
                                .date(day("2027-01-01"))
                                .affiliatedImmediatelyAfter(false)
                                .build())
                        .sharesFairMarketValue(money("300000"))
                        .way(Way.LOSS_CARRY_BACK)
                        .build()))
                .otherHoldings(List.of(others700("opco"))));

        assertRedeemed(response, "opco")
                .containsExactly(
                        row(null, "300000", "300", "299700", "200000", "0", "99700", "300", "300000", "50150", "0"));
        assertFinalReturn(response, Way.LOSS_CARRY_BACK, "299700", "249550");
        var holding = requireNonNull(
                requireNonNull(response.deceased().get(ALEX)).holdings().get(CorporationId.of("opco")));
        assertThat(requireNonNull(holding.redemption()).elections()).anySatisfy(e -> {
            assertThat(e.election()).isEqualTo("ITA s. 83(2)");
            assertThat(e.option()).isEqualTo("true");
        });
    }

    /**
     * As {@link #sharesOfNoClaimNorRemainingPropertyAreRedeemedForNothing}, but Alex holds only the frozen preferred
     * shares (payout share 0, cost $100, paid-up capital $100) and FreezeCo holds $500,050 of cash: redeemed at their
     * $500,000 claim (one row, non-eligible dividend $499,900, proceeds $100, loss $499,900 carried back whole). OBCA
     * s. 32(2)(b) leaves $50 against no other claim; s. 30(2)(b) does not require $50 to cover the growth shares' $100
     * stated capital because no growth share is purchased.
     */
    @Test
    void frozenClassAloneUsesSection32NotSection30() {
        var response = calculate(sharesAtDeath(alex())
                .corporations(List.of(
                        windingUp("freezeco", "FreezeCo", "500050", "200").build()))
                .fixedClaims(
                        List.of(frozenClaim().redemptionValue(money("500000")).build()))
                .holdings(List.of(holdingOf("alex", "freezeco")
                        .payoutShare(Rate.of("0"))
                        .fixedClaimShares(List.of(FixedClaimShare.builder()
                                .claimId("frozen")
                                .share(Rate.of("1"))
                                .sharesAdjustedCostBase(money("100"))
                                .sharesPaidUpCapital(money("100"))
                                .build()))
                        .sharesAdjustedCostBase(money("100"))
                        .sharesPaidUpCapital(money("100"))
                        .sharesFairMarketValue(money("500000"))
                        .way(Way.LOSS_CARRY_BACK)
                        .redemption(onNewYearsDay(false, false))
                        .build()))
                .otherHoldings(List.of(OtherHolding.builder()
                        .corporationId(CorporationId.of("freezeco"))
                        .payoutShare(Rate.of("1"))
                        .sharesPaidUpCapital(money("100"))
                        .build()))
                .estates(List.of(lossCarriedBack("alex", "499900"))));

        assertRedeemed(response, "freezeco")
                .containsExactly(row(null, "500000", "100", "499900", "0", "0", "499900", "100", "500000", "0", "0"));
        assertFinalReturn(response, Way.LOSS_CARRY_BACK, "499900", "499900");
    }

    /**
     * As {@link #electedTheStopLossTakesWhatThePastHalfCapitalDividendSaved}, beside Alex Consulting (all Alex's:
     * $100,000 of cash, $100 of paid-up capital, worth $100,000, cost $100), wound up on December 31, 2026: its $99,900
     * dividend non-eligible, the estate's loss on it $99,900. One way for both, one T3 for the estate's first taxation
     * year holding the wind-up and the redemption: the loss carried back $99,900 + $249,550 = $349,450 (the policy's),
     * the final return's gain $399,600 − $349,450 = $50,150.
     */
    @Test
    void aRedemptionBesideAWindUpCarriesBothLossesBack() {
        var response = calculate(sharesAtDeath(alex())
                .corporations(List.of(
                        windingUp("consulting", "Alex Consulting", "100000", "100")
                                .build(),
                        windingUp("opco", "OpCo", "1000000", "1000")
                                .opening(opening("200000", "100000"))
                                .build()))
                .holdings(List.of(
                        holdingOf("alex", "consulting")
                                .sharesAdjustedCostBase(money("100"))
                                .sharesFairMarketValue(money("100000"))
                                .way(Way.LOSS_CARRY_BACK)
                                .build(),
                        alexs300Worth300000(onNewYearsDay(true, false))))
                .otherHoldings(List.of(others700("opco"))));

        var consulting = requireNonNull(
                requireNonNull(response.deceased().get(ALEX)).holdings().get(CorporationId.of("consulting")));
        assertThat(consulting.paid().nonEligible()).isEqualTo(money("99900"));
        assertRedeemed(response, "opco")
                .containsExactly(
                        row(null, "300000", "300", "299700", "200000", "0", "99700", "300", "300000", "50150", "0"));
        assertFinalReturn(response, Way.LOSS_CARRY_BACK, "399600", "349450");
    }

    /**
     * As {@link #electedTheStopLossTakesWhatThePastHalfCapitalDividendSaved}, but OpCo received $200,000 on a policy on
     * Alex's life on the death day (adjusted cost basis $20,000: a CDA credit of $180,000, s. 89(1) "capital dividend
     * account" (d)), in its $1,000,000 of cash, the policy's cash surrender value $12,000, no opening CDA or GRIP, and
     * the value at death left out. The value at death (s. 70(5), (5.3)): OpCo as it stood immediately before, the
     * proceeds out of its cash and the policy in at its cash surrender value, $812,000, Alex's 30% $243,600 (a gain of
     * $243,300). The price: OpCo as its year closed, the claim in its cash, 30% of $1,000,000 = $300,000. Elected: the
     * dividend $299,700, capital $180,000, the excess $119,700 non-eligible. The estate's cost $243,600, its loss
     * $243,300; stop-loss: (i) $180,000; (ii) $243,300 − $119,700 = $123,600; the lesser $123,600 past (iii)'s $121,650
     * by $1,950. The loss $241,350, carried back whole by the policy: the final return's gain $1,950.
     */
    @Test
    void thePriceIsTheClosingsTheValueAtDeathTheMomentBefore() {
        var policy = PolicyId.of("policy-on-alex");
        var response = calculate(sharesAtDeath(alex())
                .corporations(List.of(windingUp("opco", "OpCo", "1000000", "1000")
                        .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                .id(policy)
                                .date(day("2026-12-31"))
                                .proceeds(money("200000"))
                                .adjustedCostBasis(money("20000"))
                                .build()))
                        .build()))
                .holdings(List.of(alexs300(onNewYearsDay(true, false)).build()))
                .otherHoldings(List.of(others700("opco")))
                .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                        .corporationId(CorporationId.of("opco"))
                        .insuredId(ALEX)
                        .cashSurrenderValue(money("12000"))
                        .adjustedCostBasis(money("20000"))
                        .lifeInsuranceId(policy)
                        .build())));

        var alex = requireNonNull(response.deceased().get(ALEX));
        assertThat(requireNonNull(alex.holdings().get(CorporationId.of("opco"))).proceedsOfDisposition())
                .isEqualTo(money("243600"));
        assertRedeemed(response, "opco")
                .containsExactly(
                        row(null, "300000", "300", "299700", "180000", "0", "119700", "300", "243600", "1950", "0"));
        assertFinalReturn(response, Way.LOSS_CARRY_BACK, "243300", "241350");
    }

    /**
     * BrokeCo owes $20,000 more than its assets are worth (its cash −$20,000), its paid-up capital $1,000, no pools;
     * Alex holds 300 of its 1,000 shares (cost and paid-up capital $300), the value at death left out; redeemed, not
     * elected. A winding-up pays its holders nothing, so the value at death and the price are nil: no deemed dividend,
     * no proceeds, the estate's cost nil, no gain or loss. OBCA s. 30(2) forbids a payment that leaves the assets short
     * of the liabilities and the stated capital: the redemption makes none, so it is made, though BrokeCo is short of
     * its stated capital left. The final return: a $300 capital loss.
     */
    @Test
    void aRedemptionForNothingIsMade() {
        var response = calculate(sharesAtDeath(alex())
                .corporations(List.of(
                        windingUp("brokeco", "BrokeCo", "-20000", "1000").build()))
                .holdings(List.of(holdingOf("alex", "brokeco")
                        .shares(new BigDecimal("300"))
                        .issuedShares(new BigDecimal("1000"))
                        .sharesAdjustedCostBase(money("300"))
                        .sharesPaidUpCapital(money("300"))
                        .way(Way.LOSS_CARRY_BACK)
                        .redemption(onNewYearsDay(false, false))
                        .build()))
                .otherHoldings(List.of(others700("brokeco"))));

        var redeemed = requireNonNull(requireNonNull(
                        requireNonNull(response.deceased().get(ALEX)).holdings().get(CorporationId.of("brokeco")))
                .redemption());
        assertThat(redeemed.price()).isEqualTo(money("0"));
        assertThat(redeemed.deemedDividend()).isEqualTo(money("0"));
        assertThat(redeemed.proceedsOfDisposition()).isEqualTo(money("0"));
        assertThat(redeemed.adjustedCostBase()).isEqualTo(money("0"));
        assertThat(requireNonNull(response.deceased().get(ALEX)).capitalGain()).isEqualTo(money("-300"));
    }

    // Classes and fixed claims

    /**
     * Alex holds all of FreezeCo's frozen shares (a $500,000 claim, cost and paid-up capital $100 each) and 100 of its
     * 1,000 common shares (cost and paid-up capital $100); Sam the other 900. FreezeCo ($1,400,000 of cash, $1,100 of
     * paid-up capital, CDA $520,000) redeems both, the frozen first (fixed claim classes first), each its own s. 84(3)
     * dividend, elected: the frozen class's price $500,000, dividend $499,900, all capital; the common's price 10% of
     * the $900,000 left, $90,000, dividend $89,900, capital $20,100 (what the frozen class left of the CDA), the excess
     * $69,800 non-eligible. The value at death, $590,000 given, is the classes' $500,000 and $90,000. Stop-loss, class
     * by class: frozen, the loss $499,900, (i) and (ii) $499,900, past (iii)'s $249,950 by $249,950; common, the loss
     * $89,900, (i) $20,100, (ii) $89,900 − $69,800 = $20,100, not past (iii)'s $44,950: nil. The loss $249,950 +
     * $89,900 = $339,850, carried back (given): the final return's gain $589,800 − $339,850 = $249,950.
     */
    @Test
    void twoClassesEachTheirOwnDividendTheClaimFirst() {
        var response = calculate(sharesAtDeath(alex())
                .corporations(List.of(windingUp("freezeco", "FreezeCo", "1400000", "1100")
                        .opening(opening("520000", "0"))
                        .build()))
                .fixedClaims(
                        List.of(frozenClaim().redemptionValue(money("500000")).build()))
                .holdings(List.of(holdingOf("alex", "freezeco")
                        .shares(new BigDecimal("100"))
                        .issuedShares(new BigDecimal("1000"))
                        .fixedClaimShares(List.of(FixedClaimShare.builder()
                                .claimId("frozen")
                                .share(Rate.of("1"))
                                .sharesAdjustedCostBase(money("100"))
                                .sharesPaidUpCapital(money("100"))
                                .build()))
                        .sharesAdjustedCostBase(money("200"))
                        .sharesPaidUpCapital(money("200"))
                        .sharesFairMarketValue(money("590000"))
                        .way(Way.LOSS_CARRY_BACK)
                        .redemption(onNewYearsDay(true, false))
                        .build()))
                .otherHoldings(List.of(OtherHolding.builder()
                        .corporationId(CorporationId.of("freezeco"))
                        .shares(new BigDecimal("900"))
                        .issuedShares(new BigDecimal("1000"))
                        .sharesPaidUpCapital(money("900"))
                        .build()))
                .estates(List.of(lossCarriedBack("alex", "339850"))));

        assertRedeemed(response, "freezeco")
                .containsExactly(
                        row(null, "500000", "100", "499900", "499900", "0", "0", "100", "500000", "249950", "0"),
                        row(null, "90000", "100", "89900", "20100", "0", "69800", "100", "90000", "0", "0"));
        assertFinalReturn(response, Way.LOSS_CARRY_BACK, "589800", "339850");
    }

    /**
     * Alex holds all of FreezeCo's frozen shares (a $500,000 claim, paid-up capital $100, cost $100) and its voting
     * shares (no claim and no part of the remaining property: payout share 0, no paid-up capital, cost $50); Sam the
     * growth shares (payout share 1, paid-up capital $100). FreezeCo ($500,050 of cash) redeems every share of the
     * holding, not elected: the frozen class at its claim, paid first from the route-free winding-up, $500,000 (the
     * deemed dividend $499,900 non-eligible, no GRIP; the proceeds $100, the estate's loss $499,900, carried back
     * whole); the voting shares for nothing (worth nothing at the death, the estate's cost nil: no dividend, no gain or
     * loss; no payment, so OBCA s. 30(2) doesn't reach them), their row kept. The final return: the frozen class's
     * gain $499,900 and the voting shares' loss $50 (at their value nil), $499,850 before the carry-back of $499,900.
     */
    @Test
    void sharesOfNoClaimNorRemainingPropertyAreRedeemedForNothing() {
        var response = calculate(sharesAtDeath(alex())
                .corporations(List.of(
                        windingUp("freezeco", "FreezeCo", "500050", "200").build()))
                .fixedClaims(
                        List.of(frozenClaim().redemptionValue(money("500000")).build()))
                .holdings(List.of(holdingOf("alex", "freezeco")
                        .payoutShare(Rate.of("0"))
                        .fixedClaimShares(List.of(FixedClaimShare.builder()
                                .claimId("frozen")
                                .share(Rate.of("1"))
                                .sharesAdjustedCostBase(money("100"))
                                .sharesPaidUpCapital(money("100"))
                                .build()))
                        .sharesAdjustedCostBase(money("150"))
                        .sharesPaidUpCapital(money("100"))
                        .sharesFairMarketValue(money("500000"))
                        .way(Way.LOSS_CARRY_BACK)
                        .redemption(onNewYearsDay(false, false))
                        .build()))
                .otherHoldings(List.of(OtherHolding.builder()
                        .corporationId(CorporationId.of("freezeco"))
                        .payoutShare(Rate.of("1"))
                        .sharesPaidUpCapital(money("100"))
                        .build()))
                .estates(List.of(lossCarriedBack("alex", "499900"))));

        assertRedeemed(response, "freezeco")
                .containsExactly(
                        row(null, "500000", "100", "499900", "0", "0", "499900", "100", "500000", "0", "0"),
                        row(null, "0", "0", "0", "0", "0", "0", "0", "0", "0", "0"));
        assertFinalReturn(response, Way.LOSS_CARRY_BACK, "499850", "499900");
    }

    // Classes given in the wind-up, and what the corporations statute lets the corporation pay

    /**
     * OpCo's shares given by class in its wind-up: 10 preferred shares, the fixed claim {@code pref} (redemption value
     * $1,000), their paid-up capital ground to nil under a stated capital account of $1,000, 5 of them Alex's; and
     * 1,000 common shares with the right to the remaining property, paid-up capital $1,000, 300 of them Alex's. Alex's
     * holding lists no share of the claim, so it is redeemed as one row naming no class. OpCo holds $2,500 of cash. The
     * price, class by class as the wind-up lists its holders: the preferred class the claim's $1,000 first, Alex's 5 of
     * 10 $500; the common the $1,500 left, Alex's 300 of 1,000 $450: $950. The paid-up capital (s. 89(1) "paid-up
     * capital" (a)): nil × 5/10 + $1,000 × 300/1,000 = $300; the deemed dividend $650 (s. 84(3)). OBCA s. 35(1) deducts
     * from each class's account its stated capital by the shares purchased: $500 + $300 = $800, of $2,000, leaving
     * $1,200; after the payment OpCo's realizable value is $2,500 − $950 = $1,550, at least the $1,200: s. 30(2)(b)
     * allows the payment. Written for a defect: the preferred class left out of the deduction as a claim's class would
     * leave $1,700 and refuse the redemption; and a first draft priced the common shares' part alone.
     */
    @Test
    void aHoldingOfAClaimsClassNotListedIsRedeemedClassByClass() {
        var response = calculate(sharesAtDeath(alex())
                .corporations(List.of(windingUp("opco", "OpCo", "2500", "0")
                        .windUp(WindUpYear.builder()
                                .cash(money("2500"))
                                .shareClasses(List.of(
                                        shareClass("preferred", "10", "0")
                                                .statedCapital(money("1000"))
                                                .redemptionValue(money("1000"))
                                                .build(),
                                        shareClass("common", "1000", "1000")
                                                .remainingProperty(true)
                                                .build()))
                                .otherShareholders(
                                        List.of(alexHolds(sharesOf("preferred", "5"), sharesOf("common", "300"))))
                                .build())
                        .build()))
                .fixedClaims(List.of(FixedClaim.builder()
                        .id("pref")
                        .corporationId(CorporationId.of("opco"))
                        .shareClassId(ShareClassId.of("preferred"))
                        .build()))
                .holdings(List.of(holdingOf("alex", "opco")
                        .payoutShare(Rate.of("0.3"))
                        .sharesAdjustedCostBase(money("300"))
                        .sharesFairMarketValue(money("950"))
                        .way(Way.DOUBLE_TAX)
                        .redemption(onNewYearsDay(false, false))
                        .build())));

        var redeemed = redeemedRow(response, "opco");
        assertThat(redeemed.classes().getFirst().shareClassId()).isNull();
        assertThat(redeemed.price()).isEqualTo(money("950"));
        assertThat(redeemed.paidUpCapital()).isEqualTo(money("300"));
        assertThat(redeemed.deemedDividend()).isEqualTo(money("650"));
    }

    /**
     * OpCo's shares given by class in its wind-up: 100 voting shares, all Alex's, with no right to the remaining
     * property and no redemption value, their paid-up capital ground to nil (s. 84.1(1)(a)) under a stated capital
     * account of $800,000; and 1,000 common shares with the right to the remaining property, paid-up capital $1,000,
     * 300 of them Alex's. OpCo holds $1,000,000 of cash. The price: the voting shares take nothing, the common shares
     * all $1,000,000, Alex's 300 of 1,000 $300,000. The paid-up capital nil + $1,000 × 300/1,000 = $300; the deemed
     * dividend $299,700 (s. 84(3)). OBCA s. 35(1): $800,000 × 100/100 + $1,000 × 300/1,000 = $800,300 deducted of the
     * $801,000, leaving $700; after the payment OpCo's realizable value is $700,000, at least the $700: the redemption is
     * made. Written for a defect: read by the payout share across the classes with the right to the remaining property,
     * the voting shares' $800,000 would be deducted from nothing, $800,700 left, and the redemption refused (as
     * {@code invalid-redemption-stated-capital}, whose voting shares aren't given by class, is).
     */
    @Test
    void theVotingClassesStatedCapitalIsDeductedOnTheirPurchase() {
        var response = calculate(sharesAtDeath(alex())
                .corporations(List.of(windingUp("opco", "OpCo", "1000000", "0")
                        .windUp(WindUpYear.builder()
                                .cash(money("1000000"))
                                .shareClasses(List.of(
                                        shareClass("voting", "100", "0")
                                                .statedCapital(money("800000"))
                                                .remainingProperty(false)
                                                .build(),
                                        shareClass("common", "1000", "1000")
                                                .remainingProperty(true)
                                                .build()))
                                .otherShareholders(
                                        List.of(alexHolds(sharesOf("voting", "100"), sharesOf("common", "300"))))
                                .build())
                        .opening(opening("200000", "100000"))
                        .build()))
                .holdings(List.of(holdingOf("alex", "opco")
                        .payoutShare(Rate.of("0.3"))
                        .sharesAdjustedCostBase(money("300"))
                        .sharesFairMarketValue(money("300000"))
                        .way(Way.DOUBLE_TAX)
                        .redemption(onNewYearsDay(false, false))
                        .build())));

        var redeemed = redeemedRow(response, "opco");
        assertThat(redeemed.price()).isEqualTo(money("300000"));
        assertThat(redeemed.paidUpCapital()).isEqualTo(money("300"));
        assertThat(redeemed.deemedDividend()).isEqualTo(money("299700"));
    }

    /**
     * FreezeCo's shares given by class in its wind-up: 10 frozen shares, the fixed claim {@code frozen} (redemption
     * value $500,000, paid-up capital $100); 100 voting shares with no right to the remaining property and no
     * redemption value, their paid-up capital ground to nil under a stated capital account of $50; 100 common shares
     * held by others. Alex holds every frozen and voting share (payout share 0), the frozen class's cost $100, the
     * holding's $100, so the voting shares' nil. FreezeCo holds $500,050 of cash. The frozen class: its price the claim,
     * $500,000, paid first from the winding-up; its paid-up capital $100; the deemed dividend $499,900 (s. 84(3)), the
     * proceeds $100; OBCA s. 32(2)(b) leaves $50 against no other claim. The voting shares: redeemed with the rest of the
     * holding for nothing, worth nothing at the death, every figure nil, a second row naming their class: kept so that
     * OBCA s. 35(1)'s deduction of their account on their purchase ($50 × 100/100) is booked.
     */
    @Test
    void theVotingClassIsARowOfItsOwnThoughEveryFigureIsNil() {
        var response = calculate(sharesAtDeath(alex())
                .corporations(List.of(windingUp("freezeco", "FreezeCo", "500050", "0")
                        .windUp(WindUpYear.builder()
                                .cash(money("500050"))
                                .shareClasses(List.of(
                                        shareClass("frozen", "10", "100")
                                                .redemptionValue(money("500000"))
                                                .build(),
                                        shareClass("voting", "100", "0")
                                                .statedCapital(money("50"))
                                                .remainingProperty(false)
                                                .build(),
                                        shareClass("common", "100", "100")
                                                .remainingProperty(true)
                                                .build()))
                                .otherShareholders(
                                        List.of(alexHolds(sharesOf("frozen", "10"), sharesOf("voting", "100"))))
                                .build())
                        .build()))
                .fixedClaims(List.of(
                        frozenClaim().shareClassId(ShareClassId.of("frozen")).build()))
                .holdings(List.of(holdingOf("alex", "freezeco")
                        .payoutShare(Rate.of("0"))
                        .fixedClaimShares(List.of(FixedClaimShare.builder()
                                .claimId("frozen")
                                .sharesAdjustedCostBase(money("100"))
                                .build()))
                        .sharesAdjustedCostBase(money("100"))
                        .sharesFairMarketValue(money("500000"))
                        .way(Way.DOUBLE_TAX)
                        .redemption(onNewYearsDay(false, false))
                        .build())));

        assertRedeemed(response, "freezeco")
                .containsExactly(
                        row("frozen", "500000", "100", "499900", "0", "0", "499900", "100", "500000", "0", "0"),
                        row("voting", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0"));
    }

    private SharesAtDeath.Redeemed redeemedRow(SharesAtDeath response, String corporation) {
        var holding = requireNonNull(
                requireNonNull(response.deceased().get(ALEX)).holdings().get(CorporationId.of(corporation)));
        var redeemed = requireNonNull(holding.redemption());
        assertThat(redeemed.classes()).hasSize(1);
        return redeemed;
    }

    /** FreezeCo's fixed claim {@code frozen}. */
    private static FixedClaim.FixedClaimBuilder frozenClaim() {
        return FixedClaim.builder().id("frozen").corporationId(CorporationId.of("freezeco"));
    }

    /** Alex, an individual holding these shares of the wind-up's classes. */
    private static WindUpYear.OtherShareholder alexHolds(WindUpYear.SharesOfAClass... holdings) {
        return WindUpYear.OtherShareholder.builder()
                .holderId(PartyId.of("alex"))
                .kind(WindUpYear.HolderKind.INDIVIDUAL)
                .holdings(List.of(holdings))
                .build();
    }
}
