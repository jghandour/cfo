package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.calculate;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.deceased;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.holdingOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.notional;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.opening;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.sharesAtDeath;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.windingUp;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distribution;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distributions;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaim;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Given distributions, Part III.1 excessive eligible dividend designations (ITA ss. 89(1), 185.1), s. 129(1)(a)
 * dividend refund settlement, and holder-corporation CDA propagation (s. 89(1)(b), 186(1)(b)), worked from the law.
 */
class SharesAtDeathDistributionsWorkedExamplesTest implements WithAssertions {

    private static final PersonId P1 = PersonId.of("p1");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");

    private static SharesAtDeathRequest.SharesAtDeathRequestBuilder alex() {
        return sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build());
    }

    private static SharesAtDeathRequest.SharesAtDeathRequestBuilder alex(String rrifPayments) {
        return sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15")
                .rrifPayments(money(rrifPayments))
                .build());
    }

    private static Distribution dist(String puc, String capital, String eligible, String nonEligible) {
        return Distribution.builder()
                .paidUpCapital(money(puc))
                .capital(money(capital))
                .eligible(money(eligible))
                .nonEligible(money(nonEligible))
                .build();
    }

    private static Opening notionalOpening(String grip, String erdtoh, String nerdtoh, String cda) {
        return Opening.builder()
                .notional(notional(money(grip), money(erdtoh), money(nerdtoh), money(cda)))
                .build();
    }

    private static SharesAtDeath.Holding holding(SharesAtDeath response, CorporationId corp) {
        return requireNonNull(
                requireNonNull(response.deceased().get(P1)).holdings().get(corp));
    }

    /**
     * Artificial eligible designation (s. 89(1)(c)) with no given distributions: HoldCo ($10,000 cash, $100 PUC,
     * $1,000 GRIP, $1,000 NERDTOH) pays $300 Part III.1 tax on its own return (30% of $1,000 eligible) and receives
     * $1,000 refund -> pays $10,700 ($100 PUC, $1,000 eligible, $9,600 non-eligible); nothing more kept off the holder.
     */
    @Test
    void artificialDesignationTaxPaidOnceOnOwnReturn() {
        var response = calculate(alex("60000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "10000", "100")
                        .artificialEligibleDesignation(true)
                        .opening(notionalOpening("1000", "0", "1000", "0"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .way(Way.DOUBLE_TAX)
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("100", "0", "1000", "9600"));
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
        assertThat(h.partIII1Tax()).isEqualTo(money("0"));
    }

    /**
     * As {@link #artificialDesignationTaxPaidOnceOnOwnReturn} with given distributions ($100 PUC, $3,000 eligible,
     * $7,600 non-eligible): 30% of $3,000 = $900 Part III.1 tax, $600 past the own wind-up's $300, kept off
     * non-eligible first -> paid $100 PUC, $3,000 eligible, $7,000 non-eligible ({@code partIII1Tax = $600}).
     */
    @Test
    void givenArtificialDesignationPastOwnWindUpKeepsExcessPartIII1Tax() {
        var response = calculate(alex("60000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "10000", "100")
                        .artificialEligibleDesignation(true)
                        .opening(notionalOpening("1000", "0", "1000", "0"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("100", "0", "3000", "7600"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("100", "0", "3000", "7000"));
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
        assertThat(h.partIII1Tax()).isEqualTo(money("600"));
    }

    /**
     * Given distributions on Alex's 50% of HoldCo ($50 PUC, $40,000 non-eligible for both wind-up and 50% solution):
     * death value stays $50,000 ($49,950 gain), estate loss $49,950 carries back under {@code LOSS_CARRY_BACK}, and
     * settled {@code paid} stays as given ($40,050) with nil refund forgone.
     */
    @Test
    void givenDistributionsPayGivenAmountsWithNoRefundForgone() {
        var given = dist("50", "0", "0", "40000");
        var response = calculate(alex().corporations(
                        List.of(windingUp("holdco", "HoldCo", "100000", "100").build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .payoutShare(Rate.of("0.5"))
                        .sharesAdjustedCostBase(money("50"))
                        .distributions(Distributions.builder()
                                .windUp(given)
                                .fiftyPercentSolution(given)
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("50000"));
        assertThat(h.paid()).isEqualTo(given);
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
        assertThat(requireNonNull(response.deceased().get(P1)).way()).isEqualTo(Way.LOSS_CARRY_BACK);
    }

    /**
     * Given distributions split across classes by what each class is paid (s. 84(2), 112(3.2)): HoldCo ($100,000 cash,
     * $1,000 PUC, $30,000 CDA) has a $60,000 fixed claim (ACB $50,000, PUC $100) and residual shares (ACB $1,000, PUC
     * $900). Given $1,000 PUC, $10,000 capital, $89,000 non-eligible: class A gets $59,900/$99,000 × $10,000 =
     * $6,050.51 capital dividend, past half its $10,000 death gain ($5,000) by $1,050.51 ({@code stopLossReduction}).
     */
    @Test
    void givenDistributionsSplitAcrossClassesByWhatEachClassIsPaid() {
        var response = calculate(alex("300000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "1000")
                        .opening(opening("30000", "0"))
                        .build()))
                .fixedClaims(List.of(FixedClaim.builder()
                        .id("class-a")
                        .corporationId(HOLDCO)
                        .redemptionValue(money("60000"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .fixedClaimShares(List.of(FixedClaimShare.builder()
                                .claimId("class-a")
                                .share(Rate.of("1"))
                                .sharesAdjustedCostBase(money("50000"))
                                .sharesPaidUpCapital(money("100"))
                                .build()))
                        .sharesAdjustedCostBase(money("51000"))
                        .sharesPaidUpCapital(money("1000"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("1000", "10000", "0", "89000"))
                                .build())
                        .build())));

        var deceased = requireNonNull(response.deceased().get(P1));
        assertThat(deceased.doubleTax().estateDisposition().stopLossReduction()).isEqualTo(money("1050.51"));
        assertThat(deceased.lossCarryBack().estateDisposition().stopLossReduction())
                .isEqualTo(money("1050.51"));
    }

    /**
     * Given eligible dividend ($2,000) past HoldCo's $1,000 GRIP: 20% Part III.1 tax on $1,000 excess = $200 kept off
     * non-eligible ($7,900 -> $7,700), {@code partIII1Tax = $200}.
     */
    @Test
    void givenEligibleDividendPastGripKeepsPartIII1Tax() {
        var response = calculate(alex("60000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "10000", "100")
                        .opening(opening("0", "1000"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .sharesFairMarketValue(money("10000"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("100", "0", "2000", "7900"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("100", "0", "2000", "7700"));
        assertThat(h.partIII1Tax()).isEqualTo(money("200"));
    }

    /**
     * Part III.1 on the whole year: HoldCo ($1,000 GRIP) already paid $1,002 eligible earlier in the year (own return
     * pays 20% of $2 = $0 rounded? Wait: $1,002 + $2 given = $1,004 -> excess $4, 20% = $1 rounded; own return's $2
     * excess rounds to $0, so $1 incremental Part III.1 tax is kept off non-eligible: $9,898 -> $9,897).
     */
    @Test
    void givenPartIII1TaxComputedOnWholeYearExcess() {
        var response = calculate(alex("60000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "10000", "100")
                        .dividendsPaid(Dividends.builder()
                                .eligible(money("1002"))
                                .nonEligible(money("0"))
                                .capital(money("0"))
                                .build())
                        .opening(opening("0", "1000"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .sharesFairMarketValue(money("10000"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("100", "0", "2", "9898"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("100", "0", "2", "9897"));
        assertThat(h.partIII1Tax()).isEqualTo(money("1"));
    }

    /**
     * Another holder shares HoldCo's $1,000 cash and $1,000 GRIP (Alex 50% given $600 eligible, other holder $500):
     * settlement caps payout at HoldCo's $1,000 means after Part III.1 tax, paying Alex $550 eligible.
     */
    @Test
    void givenEligibleWithAnotherHolderSettlesWithinMeansAndGrip() {
        var response = calculate(alex().corporations(List.of(windingUp("holdco", "HoldCo", "1000", "0")
                        .opening(opening("0", "1000"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .payoutShare(Rate.of("0.5"))
                        .sharesAdjustedCostBase(money("500"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("0", "0", "600", "0"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("0", "0", "550", "0"));
        assertThat(h.partIII1Tax()).isEqualTo(money("0"));
    }

    /**
     * Holder corporation GRIP at the dollar: OpCo ($1,000 cash, $1,000 GRIP) held 50/50 by Alex and HoldCo ($2.90
     * cash), with given eligible distributions $521 on OpCo and $492 on HoldCo -> settles to $510.50 (Alex OpCo),
     * $489.50 (HoldCo from OpCo), and $492.00 (Alex HoldCo).
     */
    @Test
    void givenHolderGripRoundedAtTheDollarAcrossOpCoAndHoldCo() {
        var response = calculate(alex().corporations(List.of(
                        windingUp("opco", "OpCo", "1000", "0")
                                .opening(opening("0", "1000"))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .name("HoldCo")
                                .windUp(WindUpYear.builder()
                                        .cash(money("2.90"))
                                        .subsidiaries(List.of(Subsidiary.builder()
                                                .corporationId(OPCO)
                                                .payoutShare(Rate.of("0.5"))
                                                .build()))
                                        .build())
                                .build()))
                .holdings(List.of(
                        holdingOf("p1", "opco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("500"))
                                .way(Way.DOUBLE_TAX)
                                .distributions(Distributions.builder()
                                        .windUp(dist("0", "0", "521", "0"))
                                        .build())
                                .build(),
                        holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("510"))
                                .way(Way.DOUBLE_TAX)
                                .distributions(Distributions.builder()
                                        .windUp(dist("0", "0", "492", "0"))
                                        .build())
                                .build()))
                .otherHoldings(List.of(OtherHolding.builder()
                        .corporationId(OPCO)
                        .holderCorporationId(HOLDCO)
                        .payoutShare(Rate.of("0.5"))
                        .build())));

        assertThat(holding(response, OPCO).paid()).isEqualTo(dist("0", "0", "510.50", "0"));
        assertThat(holding(response, HOLDCO).paid()).isEqualTo(dist("0", "0", "492", "0"));
        assertThat(response.otherHoldings()).singleElement().satisfies(o -> {
            assertThat(o.paid()).isEqualTo(dist("0", "0", "489.50", "0"));
            assertThat(o.partIII1Tax()).isEqualTo(money("0"));
        });
    }

    /**
     * s. 185.1(2) election ($4,000) spread pro rata across every eligible dividend of the year ($6,000 earlier +
     * $12,000 given wind-up = $18,000 -> 12/18 × $4,000 = $2,666.67 recharacterized as non-eligible on the wind-up):
     * settled paid is $100 PUC, $100,000 capital, $9,333.33 eligible, $75,666.67 non-eligible.
     */
    @Test
    void givenExcessiveDesignationElectionAppliesProRataToEveryDividend() {
        var response = calculate(alex("300000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "200000", "100")
                        .dividendsPaid(Dividends.builder()
                                .eligible(money("6000"))
                                .nonEligible(money("0"))
                                .capital(money("0"))
                                .build())
                        .excessiveDesignationElected(money("4000"))
                        .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                .date(day("2026-06-15"))
                                .proceeds(money("100000"))
                                .build()))
                        .opening(notionalOpening("10000", "3000", "30000", "0"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .sharesFairMarketValue(money("60000"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("100", "100000", "12000", "73000"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("100", "100000", "9333.33", "75666.67"));
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
    }

    /**
     * Earlier $12,000 eligible dividend with $20,000 GRIP, $3,000 ERDTOH, $30,000 NERDTOH, and given wind-up $100 PUC,
     * $100,000 capital, $8,000 eligible, $65,000 non-eligible ($173,100 < $233,000 own wind-up): cash kept covers the
     * refund shortfall so nothing is kept off the given distribution.
     */
    @Test
    void givenDistributionsPayingLessThanOwnWindUpKeepNothingWhenCashCoversRefundShortfall() {
        var response = calculate(alex("300000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "200000", "100")
                        .dividendsPaid(Dividends.builder()
                                .eligible(money("12000"))
                                .nonEligible(money("0"))
                                .capital(money("0"))
                                .build())
                        .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                .date(day("2026-06-15"))
                                .proceeds(money("100000"))
                                .build()))
                        .opening(notionalOpening("20000", "3000", "30000", "0"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .sharesFairMarketValue(money("60000"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("100", "100000", "8000", "65000"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("100", "100000", "8000", "65000"));
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
    }

    /**
     * As {@link #givenDistributionsPayingLessThanOwnWindUpKeepNothingWhenCashCoversRefundShortfall}, with $10,000 GRIP
     * and $2,000 {@code excessiveDesignationElected} (s. 185.1(2)) reclassifying $2,000 of the earlier eligible dividend
     * to non-eligible, and given $73,000 non-eligible: nothing kept off the given distribution.
     */
    @Test
    void givenRefundWithEarlierExcessiveDesignationElected() {
        var response = calculate(alex("300000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "200000", "100")
                        .dividendsPaid(Dividends.builder()
                                .eligible(money("12000"))
                                .nonEligible(money("0"))
                                .capital(money("0"))
                                .build())
                        .excessiveDesignationElected(money("2000"))
                        .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                .date(day("2026-06-15"))
                                .proceeds(money("100000"))
                                .build()))
                        .opening(notionalOpening("10000", "3000", "30000", "0"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .sharesFairMarketValue(money("60000"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("100", "100000", "0", "73000"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("100", "100000", "0", "73000"));
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
    }

    /**
     * Given distributions on 50% solution ($131,081.08 capital dividend > $100,000 cash with $115,000 fixed claim):
     * capital dividend generates no RDTOH refund, so HoldCo's means cap the payout at its $100,000 cash.
     */
    @Test
    void givenFixedClaimOnFiftyPercentSolutionCapsPayoutAtMeans() {
        var response = calculate(alex("300000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "0")
                        .opening(notionalOpening("1000000", "100000", "0", "200000"))
                        .build()))
                .fixedClaims(List.of(FixedClaim.builder()
                        .id("freeze")
                        .corporationId(HOLDCO)
                        .redemptionValue(money("115000"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .fixedClaimShares(List.of(FixedClaimShare.builder()
                                .claimId("freeze")
                                .share(Rate.of("1"))
                                .build()))
                        .sharesAdjustedCostBase(money("0"))
                        .way(Way.FIFTY_PERCENT_SOLUTION)
                        .distributions(Distributions.builder()
                                .fiftyPercentSolution(dist("0", "131081.08", "0", "0"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("0", "100000", "0", "0"));
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
    }

    /**
     * Given distributions on 25% holding under 50% solution ($12,500 capital dividend, nothing else): refund kept is
     * settled on the limited wind-up; Alex is paid the given $12,500 capital dividend with nil refund forgone.
     */
    @Test
    void givenShareOnFiftyPercentSolutionSettlesOnLimitedWindUp() {
        var response = calculate(alex("300000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "0")
                        .opening(notionalOpening("1000000", "100000", "0", "200000"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .payoutShare(Rate.of("0.25"))
                        .sharesAdjustedCostBase(money("0"))
                        .way(Way.FIFTY_PERCENT_SOLUTION)
                        .distributions(Distributions.builder()
                                .fiftyPercentSolution(dist("0", "12500", "0", "0"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("0", "12500", "0", "0"));
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
    }

    /**
     * Given tiny non-eligible dividend ($10) on $1,000 cash + $1,000 NERDTOH: paid stays $10 (kept to what is paid),
     * with nil refund forgone.
     */
    @Test
    void givenTinyDividendStaysAtWhatIsPaid() {
        var response = calculate(alex("300000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "1000", "0")
                        .opening(notionalOpening("0", "0", "1000", "0"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("0"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("0", "0", "0", "10"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("0", "0", "0", "10"));
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
    }

    /**
     * Given non-eligible dividend ($130,918.92) generating more refund than HoldCo's own wind-up (which paid $50,000
     * capital): stays at the given $130,918.92 non-eligible + $100 PUC without paying out extra refund beyond given.
     */
    @Test
    void givenMoreRefundIsNotPaidOutBeyondGivenDistribution() {
        var response = calculate(alex("300000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "100")
                        .opening(notionalOpening("0", "0", "100000", "50000"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("100", "0", "0", "130918.92"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("100", "0", "0", "130918.92"));
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
    }

    /**
     * Own wind-up has nil refund ($400 cash = $400 CDA, $100 NERDTOH) while given distribution pays $200 non-eligible
     * (less than $400): paid stays $200 with nil refund forgone.
     */
    @Test
    void givenDistributionPayingLessWithNilOwnRefundStaysAsGiven() {
        var response = calculate(alex("300000")
                .corporations(List.of(windingUp("holdco", "HoldCo", "400", "0")
                        .opening(notionalOpening("0", "0", "100", "400"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("0"))
                        .way(Way.DOUBLE_TAX)
                        .distributions(Distributions.builder()
                                .windUp(dist("0", "0", "0", "200"))
                                .build())
                        .build())));

        var h = holding(response, HOLDCO);
        assertThat(h.paid()).isEqualTo(dist("0", "0", "0", "200"));
        assertThat(h.dividendRefundForgone()).isEqualTo(money("0"));
    }

    /**
     * OpCo ($140,000 cash, $100,000 PUC, $40,000 NERDTOH) has $100,000 preferred held by MidCo ($1,000,000 CDA) and
     * common held by Alex; TopCo holds MidCo, and an outside holder holds TopCo. OpCo's preferred return $100,000 PUC
     * (nil taxable dividend -> nil Part IV tax to MidCo, $15,082 less than corporate wind-up's estimate), so MidCo
     * pays TopCo $15,082 more as a capital dividend ($100,000.02, {@code dividendRefundForgone = -$15,082}), which
     * flows into TopCo's CDA (s. 89(1)(b)) and out to TopCo's holder as $100,000.02 capital dividend.
     */
    @Test
    void holderCorporationPaidMoreCapitalDividendsFlowsThroughToUpperTierCda() {
        var midco = CorporationId.of("midco");
        var topco = CorporationId.of("topco");
        var response = calculate(alex().corporations(List.of(
                        windingUp("opco", "OpCo", "140000", "100000")
                                .opening(notionalOpening("0", "0", "40000", "0"))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(midco)
                                .name("MidCo")
                                .windUp(WindUpYear.builder()
                                        .subsidiaries(List.of(Subsidiary.builder()
                                                .corporationId(OPCO)
                                                .payoutShare(Rate.of("0.606557"))
                                                .build()))
                                        .build())
                                .opening(opening("1000000", "0"))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(topco)
                                .name("TopCo")
                                .windUp(WindUpYear.builder()
                                        .subsidiaries(List.of(Subsidiary.builder()
                                                .corporationId(midco)
                                                .payoutShare(Rate.of("1"))
                                                .build()))
                                        .build())
                                .build()))
                .fixedClaims(List.of(FixedClaim.builder()
                        .id("preferred")
                        .corporationId(OPCO)
                        .redemptionValue(money("100000"))
                        .build()))
                .holdings(List.of(holdingOf("p1", "opco")
                        .sharesAdjustedCostBase(money("0"))
                        .sharesPaidUpCapital(money("0"))
                        .way(Way.LOSS_CARRY_BACK)
                        .build()))
                .otherHoldings(List.of(
                        OtherHolding.builder()
                                .corporationId(OPCO)
                                .holderCorporationId(midco)
                                .payoutShare(Rate.of("0"))
                                .sharesPaidUpCapital(money("100000"))
                                .fixedClaimShares(List.of(FixedClaimShare.builder()
                                        .claimId("preferred")
                                        .share(Rate.of("1"))
                                        .build()))
                                .build(),
                        OtherHolding.builder()
                                .corporationId(midco)
                                .holderCorporationId(topco)
                                .payoutShare(Rate.of("1"))
                                .build(),
                        OtherHolding.builder()
                                .corporationId(topco)
                                .payoutShare(Rate.of("1"))
                                .build())));

        assertThat(holding(response, OPCO).paid()).isEqualTo(dist("0", "0", "0", "64865"));
        assertThat(response.otherHoldings()).hasSize(3);
        assertThat(response.otherHoldings().get(0).paid()).isEqualTo(dist("100000", "0", "0", "0"));
        assertThat(response.otherHoldings().get(1).paid()).isEqualTo(dist("0", "100000.02", "0", "0"));
        assertThat(response.otherHoldings().get(1).dividendRefundForgone()).isEqualTo(money("-15082"));
        assertThat(response.otherHoldings().get(2).paid()).isEqualTo(dist("0", "100000.02", "0", "0"));
        assertThat(response.otherHoldings().get(2).dividendRefundForgone()).isEqualTo(money("-15082"));
    }
}
