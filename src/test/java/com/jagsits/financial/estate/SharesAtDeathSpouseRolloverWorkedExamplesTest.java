package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.calculate;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.deceased;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.holdingOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.shareClass;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.sharesAtDeath;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.sharesOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.windingUp;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeath.RolledOver;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.AtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.LifeInsurancePolicy;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Shares passing to the spouse or a spouse trust at whole cases worked by hand from the law before the engine ran: the
 * rollover at cost (ITA s. 70(6)), the partial or full election out of it (s. 70(6.2)), pooled cost (s. 47(1)),
 * stop-loss on a loss with dividends received (s. 112(3)(a), both pro rata and named on the elected shares), cent
 * rounding, valuation from {@code atDeaths} with classes and life insurance (s. 70(5.3)), non-resident spouse
 * disqualification, default {@code NOT_ELECTED} policy, and combination with an estate wind-up on the final return.
 */
class SharesAtDeathSpouseRolloverWorkedExamplesTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");

    private static SharesAtDeathRequest.SharesAtDeathRequestBuilder couple(String alexPension) {
        return sharesAtDeath(
                deceased("alex", "Alex", 80, "2026-06-15")
                        .pensionPlanIncome(money(alexPension))
                        .build(),
                PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .name("Sam")
                        .age(78)
                        .pensionPlanIncome(money("20000"))
                        .build());
    }

    private static Holding.HoldingBuilder holdcoToSpouse() {
        return holdingOf("alex", "holdco")
                .passesTo(PassesTo.SPOUSE)
                .shares(new BigDecimal("1000"))
                .issuedShares(new BigDecimal("2000"));
    }

    private static List<RolledOver> rolledOver(SharesAtDeath response) {
        return requireNonNull(response.rolledOver().get(ALEX));
    }

    private static PersonalTax alexFinalReturn(SharesAtDeath response) {
        return requireNonNull(response.finalReturns().people().get(ALEX)).tax();
    }

    /**
     * Alex's 1,000 common shares of HoldCo (of 2,000 issued, cost $50,000, worth $400,000 given) pass to Sam (s.
     * 70(6)); 300 are elected out (s. 70(6.2)). Each share costs $50 (s. 47(1)) and is worth $400: proceeds 300 × $400
     * = $120,000, cost 300 × $50 = $15,000, gain $105,000; 700 roll over at $35,000, so Sam's cost is $155,000. Alex's
     * final return has $52,500 taxable capital gains beside $30,000 pension ($82,500 total income).
     */
    @Test
    void partialElectionOutOfSpouseRollover() {
        var response = calculate(couple("30000")
                .holdings(List.of(holdcoToSpouse()
                        .sharesAdjustedCostBase(money("50000"))
                        .sharesFairMarketValue(money("400000"))
                        .subsection70_5ElectedShares(new BigDecimal("300"))
                        .build()))
                .otherHoldings(List.of(OtherHolding.builder()
                        .corporationId(HOLDCO)
                        .holderId(SAM)
                        .shares(new BigDecimal("1000"))
                        .issuedShares(new BigDecimal("2000"))
                        .build())));

        assertThat(rolledOver(response)).singleElement().satisfies(row -> {
            assertThat(row.rollsOver()).isTrue();
            assertThat(row.proceedsOfDisposition()).isEqualTo(money("120000"));
            assertThat(row.adjustedCostBase()).isEqualTo(money("15000"));
            assertThat(row.capitalGain()).isEqualTo(money("105000"));
            assertThat(row.recipientCost()).isEqualTo(money("155000"));
        });
        assertThat(alexFinalReturn(response).taxableCapitalGains()).isEqualTo(money("52500"));
        assertThat(alexFinalReturn(response).totalIncome()).isEqualTo(money("82500"));
    }

    /**
     * HoldCo to Sam (1,000 common, cost $50,000, worth $400,000, 200 elected -> gain $70,000, Sam's cost $120,000),
     * ThirdCo to a spouse trust (500 shares, cost $20,000, 0 elected -> trust's cost $20,000, not pooled with Sam's
     * 500), and OpCo to the estate (wound up {@code DOUBLE_TAX}: gain at death $680,400). Final return carries both
     * gains: taxable capital gain ($680,400 + $70,000) / 2 = $375,200.
     */
    @Test
    void spouseRolloverAndSpouseTrustBesideEstateWindUp() {
        var response = calculate(couple("30000")
                .holdings(List.of(
                        holdingOf("alex", "holdco")
                                .passesTo(PassesTo.SPOUSE)
                                .shares(new BigDecimal("1000"))
                                .issuedShares(new BigDecimal("1000"))
                                .sharesAdjustedCostBase(money("50000"))
                                .sharesFairMarketValue(money("400000"))
                                .subsection70_5ElectedShares(new BigDecimal("200"))
                                .build(),
                        holdingOf("alex", "opco")
                                .sharesAdjustedCostBase(money("100"))
                                .way(Way.DOUBLE_TAX)
                                .build(),
                        holdingOf("alex", "thirdco")
                                .passesTo(PassesTo.SPOUSE_TRUST)
                                .shares(new BigDecimal("500"))
                                .issuedShares(new BigDecimal("1000"))
                                .sharesAdjustedCostBase(money("20000"))
                                .subsection70_5ElectedShares(BigDecimal.ZERO)
                                .build()))
                .otherHoldings(List.of(OtherHolding.builder()
                        .corporationId(CorporationId.of("thirdco"))
                        .holderId(SAM)
                        .shares(new BigDecimal("500"))
                        .issuedShares(new BigDecimal("1000"))
                        .build()))
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(CorporationId.of("opco"))
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .cash(money("100000"))
                                .investments(money("600000"))
                                .investmentsCostBase(money("400000"))
                                .paidUpCapital(money("100"))
                                .build())
                        .build())));

        assertThat(rolledOver(response)).hasSize(2);
        var holdco = rolledOver(response).get(0);
        assertThat(holdco.proceedsOfDisposition()).isEqualTo(money("80000"));
        assertThat(holdco.adjustedCostBase()).isEqualTo(money("10000"));
        assertThat(holdco.capitalGain()).isEqualTo(money("70000"));
        assertThat(holdco.recipientCost()).isEqualTo(money("120000"));
        var thirdco = rolledOver(response).get(1);
        assertThat(thirdco.proceedsOfDisposition()).isNull();
        assertThat(thirdco.recipientCost()).isEqualTo(money("20000"));
        assertThat(requireNonNull(response.deceased().get(ALEX)).capitalGain()).isEqualTo(money("680400"));
        assertThat(alexFinalReturn(response).taxableCapitalGains()).isEqualTo(money("375200"));
    }

    /**
     * Two classes of HoldCo passing to Sam, valued from {@code atDeaths} ($600,000 cash: preferred claim $100,000
     * first, common $500,000 left -> $250/share, Alex's 1,000 common worth $250,000). Common: 400 elected -> proceeds
     * $100,000, cost $40,000, gain $60,000, Sam's cost $160,000. Preferred: 0 elected -> rolls over at $100,000, no
     * value worked. Final return taxable capital gain $30,000.
     */
    @Test
    void twoClassesValuedFromAtDeathsOnlyElectedClassValued() {
        var response = calculate(couple("30000")
                .holdings(List.of(
                        holdingOf("alex", "holdco")
                                .passesTo(PassesTo.SPOUSE)
                                .shareClassId(ShareClassId.of("common"))
                                .shares(new BigDecimal("1000"))
                                .issuedShares(new BigDecimal("2000"))
                                .sharesAdjustedCostBase(money("100000"))
                                .subsection70_5ElectedShares(new BigDecimal("400"))
                                .build(),
                        holdingOf("alex", "holdco")
                                .passesTo(PassesTo.SPOUSE)
                                .shareClassId(ShareClassId.of("preferred"))
                                .shares(new BigDecimal("1000"))
                                .issuedShares(new BigDecimal("1000"))
                                .sharesAdjustedCostBase(money("100000"))
                                .subsection70_5ElectedShares(BigDecimal.ZERO)
                                .build()))
                .otherHoldings(List.of(OtherHolding.builder()
                        .corporationId(HOLDCO)
                        .holderId(SAM)
                        .shares(new BigDecimal("1000"))
                        .issuedShares(new BigDecimal("2000"))
                        .build()))
                .atDeaths(List.of(AtDeath.builder()
                        .deceasedId(ALEX)
                        .windUpYear(Year.of(2026))
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .name("HoldCo")
                                .windUp(WindUpYear.builder()
                                        .cash(money("600000"))
                                        .shareClasses(List.of(
                                                shareClass("preferred", "1000", "1000")
                                                        .redemptionValue(money("100000"))
                                                        .build(),
                                                shareClass("common", "2000", "200")
                                                        .build()))
                                        .otherShareholders(List.of(
                                                WindUpYear.OtherShareholder.builder()
                                                        .holderId(PartyId.of("alex"))
                                                        .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                        .holdings(List.of(
                                                                sharesOf("preferred", "1000"),
                                                                sharesOf("common", "1000")))
                                                        .build(),
                                                WindUpYear.OtherShareholder.builder()
                                                        .holderId(PartyId.of("sam"))
                                                        .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                        .holdings(List.of(sharesOf("common", "1000")))
                                                        .build()))
                                        .build())
                                .build()))
                        .build())));

        assertThat(rolledOver(response)).hasSize(2);
        var common = rolledOver(response).get(0);
        assertThat(common.fairMarketValue()).isEqualTo(money("250000"));
        assertThat(common.proceedsOfDisposition()).isEqualTo(money("100000"));
        assertThat(common.adjustedCostBase()).isEqualTo(money("40000"));
        assertThat(common.capitalGain()).isEqualTo(money("60000"));
        assertThat(common.recipientCost()).isEqualTo(money("160000"));
        var preferred = rolledOver(response).get(1);
        assertThat(preferred.fairMarketValue()).isNull();
        assertThat(preferred.proceedsOfDisposition()).isNull();
        assertThat(preferred.recipientCost()).isEqualTo(money("100000"));
        assertThat(alexFinalReturn(response).taxableCapitalGains()).isEqualTo(money("30000"));
    }

    /**
     * HoldCo's 1,000 shares (cost $50,000) pass to Sam with 500 elected, valued from {@code atDeaths} ($100,000 cash
     * plus a policy on Alex's child's life, not at arm's length, CSV $10,000 = ACB $10,000 under s. 70(5.3)): HoldCo
     * pays out $110,000 ($110/share). 500 elected: proceeds $55,000, cost $25,000, gain $30,000, Sam's cost $80,000.
     */
    @Test
    void valuationFromAtDeathsIncludesLifeInsuranceAtCashSurrenderValue() {
        var response = calculate(couple("30000")
                .holdings(List.of(holdingOf("alex", "holdco")
                        .passesTo(PassesTo.SPOUSE)
                        .shares(new BigDecimal("1000"))
                        .issuedShares(new BigDecimal("1000"))
                        .sharesAdjustedCostBase(money("50000"))
                        .subsection70_5ElectedShares(new BigDecimal("500"))
                        .build()))
                .atDeaths(List.of(AtDeath.builder()
                        .deceasedId(ALEX)
                        .windUpYear(Year.of(2026))
                        .corporations(List.of(
                                windingUp("holdco", "HoldCo", "100000", "100").build()))
                        .build()))
                .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                        .corporationId(HOLDCO)
                        .insuredId(PersonId.of("c1"))
                        .cashSurrenderValue(money("10000"))
                        .adjustedCostBasis(money("10000"))
                        .notAtArmsLengthWith(List.of(ALEX))
                        .build())));

        assertThat(rolledOver(response)).singleElement().satisfies(row -> {
            assertThat(row.fairMarketValue()).isEqualTo(money("110000"));
            assertThat(row.proceedsOfDisposition()).isEqualTo(money("55000"));
            assertThat(row.adjustedCostBase()).isEqualTo(money("25000"));
            assertThat(row.capitalGain()).isEqualTo(money("30000"));
            assertThat(row.recipientCost()).isEqualTo(money("80000"));
        });
    }

    /**
     * All 1,000 shares elected at a loss (cost $500,000, worth $300,000): $200,000 loss on Schedule 3 (not superficial,
     * s. 54(c)), Sam's cost $300,000; $100,000 allowable capital loss offsets Alex's $60,000 pension under s. 111(2),
     * leaving taxable income nil.
     */
    @Test
    void fullElectionRealizesCapitalLossDeductibleUnderSection111_2() {
        var response = calculate(couple("60000")
                .holdings(List.of(holdcoToSpouse()
                        .sharesAdjustedCostBase(money("500000"))
                        .sharesFairMarketValue(money("300000"))
                        .subsection70_5ElectedShares(new BigDecimal("1000"))
                        .build())));

        assertThat(rolledOver(response)).singleElement().satisfies(row -> {
            assertThat(row.proceedsOfDisposition()).isEqualTo(money("300000"));
            assertThat(row.adjustedCostBase()).isEqualTo(money("500000"));
            assertThat(row.capitalGain()).isEqualTo(money("-200000"));
            assertThat(row.recipientCost()).isEqualTo(money("300000"));
        });
        assertThat(alexFinalReturn(response).taxableIncome()).isEqualTo(money("0"));
    }

    /**
     * 400 of 1,000 shares elected at a loss (cost $500,000, worth $300,000 -> $80,000 loss before s. 112(3)(a)), with
     * $50,000 capital and $175,000 taxable dividends received on the 1,000 shares: pro rata 400/1,000 gives $20,000
     * capital and $70,000 taxable; s. 112(3)(a) takes min($20,000, $80,000 − $70,000) = $10,000 off, leaving a $70,000
     * loss; Sam's cost $120,000 + $300,000 = $420,000.
     */
    @Test
    void electedLossReducedProRataByDividendsReceived() {
        var response = calculate(couple("60000")
                .holdings(List.of(holdcoToSpouse()
                        .sharesAdjustedCostBase(money("500000"))
                        .sharesFairMarketValue(money("300000"))
                        .capitalDividendsReceived(money("50000"))
                        .taxableDividendsReceived(money("175000"))
                        .subsection70_5ElectedShares(new BigDecimal("400"))
                        .build())));

        assertThat(rolledOver(response)).singleElement().satisfies(row -> {
            assertThat(row.proceedsOfDisposition()).isEqualTo(money("120000"));
            assertThat(row.adjustedCostBase()).isEqualTo(money("200000"));
            assertThat(row.lessDividendsReceived()).isEqualTo(money("10000"));
            assertThat(row.capitalGain()).isEqualTo(money("-70000"));
            assertThat(row.recipientCost()).isEqualTo(money("420000"));
        });
    }

    /**
     * 500 of 1,000 shares elected at a loss (cost $500,000, worth $300,000 -> $100,000 loss), with $50,000 capital
     * dividends received on the earlier 500 shares and {@code electedSharesCapitalDividendsReceived = 0} on the 500
     * elected: s. 112(3)(a) counts only dividends received on the elected shares, so {@code lessDividendsReceived} is
     * nil and the full $100,000 loss stands; Sam's cost $400,000.
     */
    @Test
    void electedSharesNamedZeroCapitalDividendsAvoidsStopLoss() {
        var response = calculate(couple("60000")
                .holdings(List.of(holdcoToSpouse()
                        .sharesAdjustedCostBase(money("500000"))
                        .sharesFairMarketValue(money("300000"))
                        .capitalDividendsReceived(money("50000"))
                        .electedSharesCapitalDividendsReceived(money("0"))
                        .subsection70_5ElectedShares(new BigDecimal("500"))
                        .build())));

        assertThat(rolledOver(response)).singleElement().satisfies(row -> {
            assertThat(row.proceedsOfDisposition()).isEqualTo(money("150000"));
            assertThat(row.adjustedCostBase()).isEqualTo(money("250000"));
            assertThat(row.lessDividendsReceived()).isEqualTo(money("0"));
            assertThat(row.capitalGain()).isEqualTo(money("-100000"));
            assertThat(row.recipientCost()).isEqualTo(money("400000"));
        });
    }

    /**
     * Cent rounding (reference model F8): 4 of 8 shares elected (cost $9,564.48, worth $6,295.35, capital dividends
     * $2,964.98, taxable $765.15). Proceeds $6,295.35 × 4/8 = $3,147.675 -> $3,147.68; cost $4,782.24; loss $1,634.56.
     * Exact dividend parts: capital $1,482.49, taxable $382.575 -> min($1,482.49, $1,634.56 − $382.575) = $1,251.985 ->
     * $1,251.99; capital loss −$382.57; Sam's cost $3,147.68 + $4,782.24 = $7,929.92.
     */
    @Test
    void electedLossStopLossKeepsExactDividendPartsBeforeRounding() {
        var response = calculate(couple("30000")
                .holdings(List.of(holdingOf("alex", "holdco")
                        .passesTo(PassesTo.SPOUSE)
                        .shares(new BigDecimal("8"))
                        .issuedShares(new BigDecimal("15"))
                        .sharesAdjustedCostBase(money("9564.48"))
                        .sharesFairMarketValue(money("6295.35"))
                        .capitalDividendsReceived(money("2964.98"))
                        .taxableDividendsReceived(money("765.15"))
                        .subsection70_5ElectedShares(new BigDecimal("4"))
                        .build())));

        assertThat(rolledOver(response)).singleElement().satisfies(row -> {
            assertThat(row.proceedsOfDisposition()).isEqualTo(money("3147.68"));
            assertThat(row.adjustedCostBase()).isEqualTo(money("4782.24"));
            assertThat(row.lessDividendsReceived()).isEqualTo(money("1251.99"));
            assertThat(row.capitalGain()).isEqualTo(money("-382.57"));
            assertThat(row.recipientCost()).isEqualTo(money("7929.92"));
        });
    }

    /**
     * Non-resident spouse: s. 70(6)(a) does not apply ({@code rollsOver} false), so s. 70(5) deems all 1,000 shares
     * sold at $400,000 (cost $50,000, gain $350,000, Sam's cost $400,000) despite 300 elected; final return has $175,000
     * taxable capital gain and $205,000 total income.
     */
    @Test
    void nonResidentSpouseDisqualifiesRollover() {
        var response = calculate(couple("30000")
                .holdings(List.of(holdcoToSpouse()
                        .sharesAdjustedCostBase(money("50000"))
                        .sharesFairMarketValue(money("400000"))
                        .subsection70_5ElectedShares(new BigDecimal("300"))
                        .spouseResidentInCanadaImmediatelyBeforeDeath(false)
                        .build())));

        assertThat(rolledOver(response)).singleElement().satisfies(row -> {
            assertThat(row.rollsOver()).isFalse();
            assertThat(row.proceedsOfDisposition()).isEqualTo(money("400000"));
            assertThat(row.adjustedCostBase()).isEqualTo(money("50000"));
            assertThat(row.capitalGain()).isEqualTo(money("350000"));
            assertThat(row.recipientCost()).isEqualTo(money("400000"));
        });
        assertThat(alexFinalReturn(response).taxableCapitalGains()).isEqualTo(money("175000"));
        assertThat(alexFinalReturn(response).totalIncome()).isEqualTo(money("205000"));
    }

    /**
     * Election count and value omitted: default policy {@code NOT_ELECTED} elects 0 ({@code ITA s. 70(6.2)}), every
     * share rolls over at $50,000 cost with no value worked and no gain on the final return.
     */
    @Test
    void omittedElectionDefaultsToNotElected() {
        var response = calculate(couple("30000")
                .holdings(List.of(
                        holdcoToSpouse().sharesAdjustedCostBase(money("50000")).build())));

        assertThat(rolledOver(response)).singleElement().satisfies(row -> {
            assertThat(row.rollsOver()).isTrue();
            assertThat(row.subsection70_5ElectedShares()).isEqualByComparingTo("0");
            assertThat(row.fairMarketValue()).isNull();
            assertThat(row.proceedsOfDisposition()).isNull();
            assertThat(row.recipientCost()).isEqualTo(money("50000"));
            assertThat(row.elections()).singleElement().satisfies(e -> {
                assertThat(e.election()).isEqualTo("ITA s. 70(6.2)");
                assertThat(e.option()).isEqualTo("0");
                assertThat(e.policy()).isEqualTo("NOT_ELECTED");
            });
        });
        assertThat(alexFinalReturn(response).taxableCapitalGains()).isEqualTo(money("0"));
    }

    /**
     * Exchanged shares (e.g. s. 86 estate freeze preferred shares) with partial s. 70(6.2) election where ITA s.
     * 112(7)(b)'s cap binds: 400 of 1,000 frozen shares elected (cost $250,000, worth $100,000 -> proceeds $40,000,
     * cost $100,000, loss $60,000). Own capital dividends $10,000 -> $4,000 on 400 shares (reduces loss to -$56,000).
     * Old-share capital dividends $100,000 -> $40,000 on 400 shares (s. 112(7)(a)), which alone would reduce loss by
     * $40,000 more (to -$16,000), but s. 112(7)(b) caps that extra reduction at 400/1,000 × oldShareAdjustedCostBase
     * ($50,000) = $20,000 -> total lessDividendsReceived $24,000, capitalGain -$36,000, Sam's cost $40,000 + $150,000
     * = $190,000.
     */
    @Test
    void partialElectionOnExchangedSharesCapsCarriedDividendsAtOldAdjustedCostBase() {
        var response = calculate(couple("60000")
                .holdings(List.of(holdcoToSpouse()
                        .sharesAdjustedCostBase(money("250000"))
                        .sharesFairMarketValue(money("100000"))
                        .capitalDividendsReceived(money("10000"))
                        .oldShareCapitalDividendsReceived(money("100000"))
                        .oldShareAdjustedCostBase(money("50000"))
                        .subsection70_5ElectedShares(new BigDecimal("400"))
                        .build())));

        assertThat(rolledOver(response)).singleElement().satisfies(row -> {
            assertThat(row.proceedsOfDisposition()).isEqualTo(money("40000"));
            assertThat(row.adjustedCostBase()).isEqualTo(money("100000"));
            assertThat(row.lessDividendsReceived()).isEqualTo(money("24000"));
            assertThat(row.capitalGain()).isEqualTo(money("-36000"));
            assertThat(row.recipientCost()).isEqualTo(money("190000"));
        });
    }

    /**
     * Non-resident spouse (s. 70(5), all 1,000 exchanged shares deemed sold at $40,000, cost $100,000 -> $60,000 loss)
     * with $80,000 old-share capital dividends, $10,000 old-share taxable dividends, and $20,000 old-share ACB: without
     * the s. 112(7)(b) cap, s. 112(3)(a) would reduce the loss by min($80,000, $60,000 − $10,000) = $50,000; s.
     * 112(7)(b) caps that reduction at $20,000, leaving -$40,000 capital loss and $40,000 recipient cost. When
     * oldShareAdjustedCostBase ($100,000) exceeds the $15,000 carried capital dividend, the cap does not bind and the
     * full $15,000 reduces the loss to -$45,000.
     */
    @Test
    void nonResidentExchangedSharesApplyAndRespectSection112_7_bCap() {
        var capped = calculate(couple("60000")
                .holdings(List.of(holdcoToSpouse()
                        .sharesAdjustedCostBase(money("100000"))
                        .sharesFairMarketValue(money("40000"))
                        .oldShareCapitalDividendsReceived(money("80000"))
                        .oldShareTaxableDividendsReceived(money("10000"))
                        .oldShareAdjustedCostBase(money("20000"))
                        .spouseResidentInCanadaImmediatelyBeforeDeath(false)
                        .build())));

        assertThat(rolledOver(capped)).singleElement().satisfies(row -> {
            assertThat(row.rollsOver()).isFalse();
            assertThat(row.lessDividendsReceived()).isEqualTo(money("20000"));
            assertThat(row.capitalGain()).isEqualTo(money("-40000"));
            assertThat(row.recipientCost()).isEqualTo(money("40000"));
        });

        var uncapped = calculate(couple("60000")
                .holdings(List.of(holdcoToSpouse()
                        .sharesAdjustedCostBase(money("100000"))
                        .sharesFairMarketValue(money("40000"))
                        .oldShareCapitalDividendsReceived(money("15000"))
                        .oldShareAdjustedCostBase(money("100000"))
                        .spouseResidentInCanadaImmediatelyBeforeDeath(false)
                        .build())));

        assertThat(rolledOver(uncapped)).singleElement().satisfies(row -> {
            assertThat(row.lessDividendsReceived()).isEqualTo(money("15000"));
            assertThat(row.capitalGain()).isEqualTo(money("-45000"));
        });
    }
}
