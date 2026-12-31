package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.calculate;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.deceased;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.holdingOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.notional;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.sharesAtDeath;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.windingUp;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.AtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Estate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FinalReturnElections;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OutsideAssociate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Core shares-at-death worked examples from ITA ss. 70(5), 84(2), 112(3), 112(3.2), 118.1, 164(6), and 256(1):
 * birthDate normalization, per-death valuations and closed subsidiaries, estate dividends before wind-up, estate gifts
 * and other income, given final-return elections, s. 164(6)(f) preceding-year loss carry-back holdback, s. 112(3)(a)
 * loss reduction, multi-corporation and two-death coordination, tie-breaking, outside associates, wind-up capital
 * gains, and three-year wind-up timing.
 */
class SharesAtDeathWorkedExamplesTest implements WithAssertions {

    private static final PersonId P1 = PersonId.of("p1");
    private static final PersonId P2 = PersonId.of("p2");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");

    private static SharesAtDeath.Deceased deceasedResult(SharesAtDeath response, PersonId person) {
        return requireNonNull(response.deceased().get(person));
    }

    private static SharesAtDeath.Holding holding(SharesAtDeath response, PersonId person, CorporationId corp) {
        return requireNonNull(deceasedResult(response, person).holdings().get(corp));
    }

    private static CorporateTaxYear holdcoWithInsuranceAndRdtoh() {
        return windingUp("holdco", "HoldCo", "200000", "100")
                .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                        .date(day("2026-06-15"))
                        .proceeds(money("100000"))
                        .build()))
                .opening(Opening.builder()
                        .notional(notional(money("0"), money("0"), money("30000"), money("0")))
                        .build())
                .build();
    }

    /**
     * Alex born 1946-05-20 (age 80 derived from {@code birthDate}) dies June 15, 2026 holding all of HoldCo ($100,000
     * cash, $600,000 investments ACB $400,000, $100 PUC): death value $680,500, gain $680,400, {@code LOSS_CARRY_BACK}
     * transfers all $680,400 leaving nil final return tax.
     */
    @Test
    void birthDateDerivesAgeForFinalReturnAndWindUp() {
        var response = calculate(sharesAtDeath(PersonalTaxRequest.Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .birthDate(day("1946-05-20"))
                        .dateOfDeath(day("2026-06-15"))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .cash(money("100000"))
                                .investments(money("600000"))
                                .investmentsCostBase(money("400000"))
                                .paidUpCapital(money("100"))
                                .build())
                        .build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .build())));

        var d = deceasedResult(response, P1);
        assertThat(holding(response, P1, HOLDCO).proceedsOfDisposition()).isEqualTo(money("680500"));
        assertThat(d.capitalGain()).isEqualTo(money("680400"));
        assertThat(d.way()).isEqualTo(Way.LOSS_CARRY_BACK);
        assertThat(d.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("680400"));
        assertThat(d.finalReturnTax()).isEqualTo(money("0"));
    }

    /**
     * Two deaths in the year with different {@code atDeaths} snapshots (HoldCo $90,000 cash before Alex's death ->
     * $45,000; $96,000 before Sam's death -> $48,000; $100,000 at wind-up): each death is valued at its own date.
     */
    @Test
    void corporationsPerDeathValuesEachDeceasedAtTheirOwnSnapshot() {
        var response = calculate(sharesAtDeath(
                        deceased("p1", "Alex", 80, "2026-06-15")
                                .supportsSpouse(true)
                                .build(),
                        deceased("p2", "Sam", 78, "2026-09-15")
                                .supportsSpouse(true)
                                .build())
                .corporations(
                        List.of(windingUp("holdco", "HoldCo", "100000", "100").build()))
                .holdings(List.of(
                        holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build(),
                        holdingOf("p2", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build()))
                .atDeaths(List.of(
                        AtDeath.builder()
                                .deceasedId(P1)
                                .windUpYear(Year.of(2026))
                                .corporations(List.of(windingUp("holdco", "HoldCo", "90000", "100")
                                        .build()))
                                .build(),
                        AtDeath.builder()
                                .deceasedId(P2)
                                .windUpYear(Year.of(2026))
                                .corporations(List.of(windingUp("holdco", "HoldCo", "96000", "100")
                                        .build()))
                                .build())));

        assertThat(holding(response, P1, HOLDCO).proceedsOfDisposition()).isEqualTo(money("45000"));
        assertThat(holding(response, P1, HOLDCO).capitalGain()).isEqualTo(money("44950"));
        assertThat(holding(response, P2, HOLDCO).proceedsOfDisposition()).isEqualTo(money("48000"));
        assertThat(holding(response, P2, HOLDCO).capitalGain()).isEqualTo(money("47950"));
    }

    /**
     * OpCo ($30,000 cash) wound up into HoldCo ($60,000 cash) between Alex's Feb 1 death and Sam's Oct 1 death: Alex's
     * {@code atDeaths} includes OpCo ($90,000 combined -> $45,000 half), while Sam's reads HoldCo alone ($100,000 ->
     * $50,000 half).
     */
    @Test
    void corporationClosedBetweenDeathsValuesOnlyTheEarlierDeathWithSubsidiary() {
        var response = calculate(sharesAtDeath(
                        deceased("p1", "Alex", 80, "2026-02-01")
                                .supportsSpouse(true)
                                .build(),
                        deceased("p2", "Sam", 78, "2026-10-01")
                                .supportsSpouse(true)
                                .build())
                .corporations(
                        List.of(windingUp("holdco", "HoldCo", "100000", "100").build()))
                .holdings(List.of(
                        holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build(),
                        holdingOf("p2", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build()))
                .atDeaths(List.of(AtDeath.builder()
                        .deceasedId(P1)
                        .windUpYear(Year.of(2026))
                        .corporations(List.of(
                                CorporateTaxYear.builder()
                                        .id(OPCO)
                                        .name("OpCo")
                                        .windUp(WindUpYear.builder()
                                                .cash(money("30000"))
                                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                        .id(ShareClassId.of("common"))
                                                        .paidUpCapital(money("100"))
                                                        .build()))
                                                .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                        .corporationId(HOLDCO)
                                                        .holdings(List.of(WindUpYear.Holding.builder()
                                                                .shareClassId(ShareClassId.of("common"))
                                                                .shares(new BigDecimal("100"))
                                                                .adjustedCostBase(money("100"))
                                                                .build()))
                                                        .build()))
                                                .build())
                                        .build(),
                                CorporateTaxYear.builder()
                                        .id(HOLDCO)
                                        .name("HoldCo")
                                        .windUp(WindUpYear.builder()
                                                .cash(money("60000"))
                                                .paidUpCapital(money("100"))
                                                .subsidiaries(List.of(Subsidiary.builder()
                                                        .corporationId(OPCO)
                                                        .build()))
                                                .build())
                                        .build()))
                        .build())));

        assertThat(holding(response, P1, HOLDCO).proceedsOfDisposition()).isEqualTo(money("45000"));
        assertThat(holding(response, P2, HOLDCO).proceedsOfDisposition()).isEqualTo(money("50000"));
    }

    /**
     * Estate receives $20,000 capital and $5,000 taxable dividends after death and before wind-up (s. 112(3.2)):
     * estate loss $129,900 ($130,000 cost − $100 PUC) is reduced by $20,000 − 1/2 × $1,000 death gain = $19,500
     * ({@code stopLossReduction}), leaving −$110,400 estate loss.
     */
    @Test
    void estateDividendsReceivedBeforeWindUpFeedStopLossRule() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-12-31").build())
                        .windUpYear(Year.of(2027))
                        .corporations(List.of(
                                windingUp("holdco", "HoldCo", "100000", "100").build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("129000"))
                                .sharesFairMarketValue(money("130000"))
                                .capitalDividendsReceivedByTheEstate(money("20000"))
                                .taxableDividendsReceivedByTheEstate(money("5000"))
                                .build()))
                        .estates(List.of(Estate.builder()
                                .deceasedId(P1)
                                .nonEligibleDividends(money("5000"))
                                .build())));

        var d = deceasedResult(response, P1);
        assertThat(d.doubleTax().estateDisposition().stopLossReduction()).isEqualTo(money("19500"));
        assertThat(d.doubleTax().estateDisposition().capitalGain()).isEqualTo(money("-110400"));
        assertThat(d.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("110400"));
    }

    /**
     * s. 164(6)(f) holds the estate's carried-back loss from carrying back to preceding years: Alex has −$20,000 own
     * capital loss plus +$1,000 shares gain (−$19,000 net capital loss carried back to 2025 -> {@code taxChange =
     * -$2,306.43}), and the estate's $110,400 loss is not carried back to 2025.
     */
    @Test
    void estateLossCarriedBackDoesNotCarryBackToPrecedingYearsUnderSection164_6_f() {
        var response = calculate(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2027))
                .finalReturns(PersonalTaxRequest.builder()
                        .people(List.of(deceased("p1", "Alex", 50, "2026-12-31")
                                .sharesGainOrLoss(money("-20000"))
                                .build()))
                        .precedingYears(List.of(PersonalTaxRequest.builder()
                                .year(Year.of(2025))
                                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                        .id(P1)
                                        .name("Alex")
                                        .age(49)
                                        .otherIncome(money("60000"))
                                        .build()))
                                .build()))
                        .build())
                .corporations(
                        List.of(windingUp("holdco", "HoldCo", "100000", "100").build()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("129000"))
                        .sharesFairMarketValue(money("130000"))
                        .capitalDividendsReceivedByTheEstate(money("20000"))
                        .taxableDividendsReceivedByTheEstate(money("5000"))
                        .build()))
                .estates(List.of(Estate.builder()
                        .deceasedId(P1)
                        .nonEligibleDividends(money("5000"))
                        .build())));

        assertThat(response.finalReturns().precedingYears()).singleElement().satisfies(py -> {
            assertThat(py.year()).isEqualTo(Year.of(2025));
            assertThat(requireNonNull(py.people().get(P1)).taxChange()).isEqualTo(money("-2306.43"));
        });
    }

    /**
     * s. 112(3)(a) reduces a death capital loss by capital dividends received by the deceased: $60,000 proceeds −
     * $100,000 ACB = −$40,000 loss less $30,000 capital dividends received = −$10,000 capital loss.
     */
    @Test
    void deathLossReducedByCapitalDividendsReceivedUnderSection112_3_a() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(
                                windingUp("opco", "OpCo", "60000", "60000").build()))
                        .holdings(List.of(holdingOf("p1", "opco")
                                .sharesAdjustedCostBase(money("100000"))
                                .capitalDividendsReceived(money("30000"))
                                .sharesFairMarketValue(money("60000"))
                                .build())));

        var h = holding(response, P1, OPCO);
        assertThat(h.lessDividendsReceived()).isEqualTo(money("30000"));
        assertThat(h.capitalGain()).isEqualTo(money("-10000"));
    }

    /**
     * Estate other income ($2,500) vs estate gifts ($50,000 donations, $20,000 claimed year before, $30,000 claimed on
     * T3): {@code estateTax} is incremental over the T3 with other income alone (regression on 2027 T3 tables:
     * $27,626.23 vs $28,102.48 total T3 tax without gifts; $14,228.66 with $30,000 gifts claimed).
     */
    @Test
    void estateOtherIncomeAndEstateGiftsAffectIncrementalEstateTax() {
        var base = sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15")
                        .rrifPayments(money("300000"))
                        .build())
                .corporations(List.of(holdcoWithInsuranceAndRdtoh()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .sharesFairMarketValue(money("60000"))
                        .way(Way.DOUBLE_TAX)
                        .build()));

        var otherIncomeOnly = calculate(base.estates(List.of(
                Estate.builder().deceasedId(P1).otherIncome(money("2500")).build())));
        var withGifts = calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15")
                        .rrifPayments(money("300000"))
                        .build())
                .corporations(List.of(holdcoWithInsuranceAndRdtoh()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .sharesFairMarketValue(money("60000"))
                        .way(Way.DOUBLE_TAX)
                        .build()))
                .estates(List.of(Estate.builder()
                        .deceasedId(P1)
                        .otherIncome(money("2500"))
                        .donations(money("50000"))
                        .donationsClaimedInYearBefore(money("20000"))
                        .donationsClaimed(money("30000"))
                        .build())));

        var dOther = deceasedResult(otherIncomeOnly, P1);
        assertThat(dOther.estateReturn().tax().totalTax()).isEqualTo(money("28102.48"));
        assertThat(dOther.doubleTax().estateTax()).isEqualTo(money("27626.23"));
        var dGifts = deceasedResult(withGifts, P1);
        assertThat(dGifts.doubleTax().estate().donationsClaimed()).isEqualTo(money("30000"));
        assertThat(dGifts.doubleTax().estateTax()).isEqualTo(money("14228.66"));
    }

    /**
     * Given {@code finalReturnElections} pinning {@code giftsClaimed = 0} on {@code LOSS_CARRY_BACK} and
     * {@code FIFTY_PERCENT_SOLUTION} while leaving {@code DOUBLE_TAX} free (with $40,000 donations): {@code DOUBLE_TAX}
     * claims the donations on the final return and beats {@code LOSS_CARRY_BACK} ({@code way = DOUBLE_TAX}).
     */
    @Test
    void givenFinalReturnElectionsCanShiftWhichWayWins() {
        var zeroGifts = PersonalTaxElections.builder()
                .people(List.of(PersonalTaxElections.Person.builder()
                        .id(P1)
                        .giftsClaimed(money("0"))
                        .build()))
                .build();
        var response = calculate(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .people(List.of(deceased("p1", "Alex", 80, "2026-06-15")
                                .rrifPayments(money("300000"))
                                .build()))
                        .donations(money("40000"))
                        .build())
                .corporations(List.of(holdcoWithInsuranceAndRdtoh()))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("100"))
                        .sharesFairMarketValue(money("60000"))
                        .build()))
                .estates(List.of(Estate.builder()
                        .deceasedId(P1)
                        .otherIncome(money("2500"))
                        .build()))
                .finalReturnElections(List.of(
                        FinalReturnElections.builder()
                                .deceasedId(P1)
                                .way(Way.LOSS_CARRY_BACK)
                                .elections(zeroGifts)
                                .build(),
                        FinalReturnElections.builder()
                                .deceasedId(P1)
                                .way(Way.FIFTY_PERCENT_SOLUTION)
                                .elections(zeroGifts)
                                .build())));

        var d = deceasedResult(response, P1);
        assertThat(d.way()).isEqualTo(Way.DOUBLE_TAX);
        assertThat(d.cheapest()).isEqualTo(Way.DOUBLE_TAX);
    }

    /**
     * Two corporations (HoldCo and OpCo, $50,000 cash and $50,000 life insurance CDA each) held by one deceased:
     * combined gain $99,900, combined stop-loss $49,950 under double tax, {@code FIFTY_PERCENT_SOLUTION} wins.
     */
    @Test
    void twoCorporationsCombineOnOneDeceasedsReturnAndEstate() {
        var response = calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15")
                        .rrifPayments(money("300000"))
                        .build())
                .corporations(List.of(
                        windingUp("holdco", "HoldCo", "50000", "50")
                                .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                        .date(day("2026-12-31"))
                                        .proceeds(money("50000"))
                                        .build()))
                                .build(),
                        windingUp("opco", "OpCo", "50000", "50")
                                .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                        .date(day("2026-12-31"))
                                        .proceeds(money("50000"))
                                        .build()))
                                .build()))
                .holdings(List.of(
                        holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("50"))
                                .build(),
                        holdingOf("p1", "opco")
                                .sharesAdjustedCostBase(money("50"))
                                .build())));

        var d = deceasedResult(response, P1);
        assertThat(d.capitalGain()).isEqualTo(money("99900"));
        assertThat(d.doubleTax().estateDisposition().stopLossReduction()).isEqualTo(money("49950"));
        assertThat(d.way()).isEqualTo(Way.FIFTY_PERCENT_SOLUTION);
    }

    /**
     * Two deaths in the year sharing HoldCo 50/50 (both omitting {@code way}, or one naming {@code LOSS_CARRY_BACK}):
     * both have $49,950 gain and take {@code LOSS_CARRY_BACK} with nil final return tax.
     */
    @Test
    void twoDeathsShareHoldCoAndTakeLossCarryBack() {
        var response = calculate(sharesAtDeath(
                        deceased("p1", "Alex", 80, "2026-06-15")
                                .supportsSpouse(true)
                                .build(),
                        deceased("p2", "Sam", 78, "2026-09-15")
                                .supportsSpouse(true)
                                .build())
                .corporations(
                        List.of(windingUp("holdco", "HoldCo", "100000", "100").build()))
                .holdings(List.of(
                        holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .way(Way.LOSS_CARRY_BACK)
                                .build(),
                        holdingOf("p2", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build())));

        assertThat(deceasedResult(response, P1).way()).isEqualTo(Way.LOSS_CARRY_BACK);
        assertThat(deceasedResult(response, P1).capitalGain()).isEqualTo(money("49950"));
        assertThat(deceasedResult(response, P2).way()).isEqualTo(Way.LOSS_CARRY_BACK);
        assertThat(deceasedResult(response, P2).capitalGain()).isEqualTo(money("49950"));
    }

    /**
     * Tie-breaking by fewest elections (2033 deaths, 2035 wind-up): {@code p1} ties across ways and takes
     * {@code DOUBLE_TAX}, while {@code p2}'s 50% solution strictly beats carry-back and takes
     * {@code FIFTY_PERCENT_SOLUTION}.
     */
    @Test
    void waysOutTieBreaksByFewestElections() {
        var response = calculate(SharesAtDeathRequest.builder()
                .year(Year.of(2033))
                .windUpYear(Year.of(2035))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2033))
                        .couple(true)
                        .people(List.of(
                                deceased("p1", "Alex", 80, "2033-05-21")
                                        .sharesGainOrLoss(money("10.49"))
                                        .supportsSpouse(true)
                                        .build(),
                                deceased("p2", "Sam", 21, "2033-05-31")
                                        .otherIncome(money("3.62"))
                                        .build()))
                        .build())
                .corporations(List.of(windingUp("holdco", "HoldCo", "1.13", "0")
                        .taxYearStart(day("2035-01-01"))
                        .taxYearEnd(day("2035-11-23"))
                        .opening(Opening.builder()
                                .notional(notional(money("2"), money("0"), money("0"), money("0.58")))
                                .build())
                        .build()))
                .holdings(List.of(
                        holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.47"))
                                .sharesAdjustedCostBase(money("1.73"))
                                .build(),
                        holdingOf("p2", "holdco")
                                .payoutShare(Rate.of("0.53"))
                                .sharesAdjustedCostBase(money("46.92"))
                                .build()))
                .estates(List.of(
                        Estate.builder()
                                .deceasedId(P1)
                                .otherIncome(money("25.13"))
                                .taxYearEnd(day("2036-05-20"))
                                .build(),
                        Estate.builder()
                                .deceasedId(P2)
                                .otherIncome(money("17.52"))
                                .taxYearEnd(day("2036-05-30"))
                                .build())));

        assertThat(deceasedResult(response, P1).way()).isEqualTo(Way.DOUBLE_TAX);
        assertThat(deceasedResult(response, P2).way()).isEqualTo(Way.FIFTY_PERCENT_SOLUTION);
    }

    /**
     * Associated corporation outside the request: OpCo ($300,000 ABI, 40% business limit share) associated with
     * {@code sibling} ($60,000 AAII, 60% share) grinds OpCo's SBD limit, leaving {@code toHeirs = $48,908}.
     */
    @Test
    void windUpAssociatedOutsideTheRequestGrindsBusinessLimit() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-12-31").build())
                        .corporations(List.of(windingUp("opco", "OpCo", "100000", "100")
                                .associatedGroup("alex-family")
                                .businessLimitShare(Rate.of("0.4"))
                                .activeBusinessIncome(money("300000"))
                                .build()))
                        .outsideAssociates(List.of(OutsideAssociate.builder()
                                .corporationId(CorporationId.of("sibling"))
                                .associatedGroup("alex-family")
                                .businessLimitShare(Rate.of("0.6"))
                                .adjustedAggregateInvestmentIncome(money("60000"))
                                .taxableCapital(money("0"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "opco")
                                .sharesAdjustedCostBase(money("100"))
                                .sharesFairMarketValue(money("100000"))
                                .build())));

        var d = deceasedResult(response, P1);
        assertThat(d.way()).isEqualTo(Way.LOSS_CARRY_BACK);
        assertThat(d.lossCarryBack().toHeirs()).isEqualTo(money("48908"));
    }

    /**
     * Wind-up capital gain (PUC $200,000 > death FMV $100,000): estate realizes a $100,000 capital gain (s. 54(j)), so
     * nil loss carries back and {@code DOUBLE_TAX} wins ({@code finalReturnTax = $5,641.50}, {@code estateTax =
     * $9,525}).
     */
    @Test
    void windUpPaidUpCapitalAboveDeathValueRealizesEstateCapitalGain() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(windingUp("holdco", "HoldCo", "200000", "200000")
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("100"))
                                .sharesFairMarketValue(money("100000"))
                                .build())));

        var d = deceasedResult(response, P1);
        assertThat(d.way()).isEqualTo(Way.DOUBLE_TAX);
        assertThat(d.doubleTax().estateDisposition().capitalGain()).isEqualTo(money("100000"));
        assertThat(d.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("0"));
        assertThat(d.finalReturnTax()).isEqualTo(money("5641.50"));
        assertThat(d.doubleTax().estateTax()).isEqualTo(money("9525"));
    }

    /**
     * Wind-up gain on HoldCo (+$30,000: $200,000 PUC − $170,000 death FMV) nets against wind-up loss on OpCo (−$50,000:
     * $100,000 PUC − $150,000 death FMV) -> net −$20,000 estate capital loss carried back under s. 164(6).
     */
    @Test
    void windUpGainAndLossNetInEstateBeforeCarryBack() {
        var response = calculate(sharesAtDeath(
                        deceased("p1", "Alex", 80, "2026-06-15").build())
                .corporations(List.of(
                        windingUp("holdco", "HoldCo", "200000", "200000").build(),
                        windingUp("opco", "OpCo", "100000", "100000").build()))
                .holdings(List.of(
                        holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("100"))
                                .sharesFairMarketValue(money("170000"))
                                .build(),
                        holdingOf("p1", "opco")
                                .sharesAdjustedCostBase(money("100"))
                                .sharesFairMarketValue(money("150000"))
                                .build())));

        var d = deceasedResult(response, P1);
        assertThat(d.way()).isEqualTo(Way.LOSS_CARRY_BACK);
        assertThat(d.doubleTax().estateDisposition().capitalGain()).isEqualTo(money("-20000"));
        assertThat(d.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("20000"));
    }

    /**
     * Wind-ups in years 1 (2027), 2 (anniversary 2028-12-30 with 2% inflation), and 3 (2029-06-30) after a 2026-12-31
     * death all qualify for s. 164(6) carry-back ($49,950 transferred).
     */
    @Test
    void windUpWithinFirstThreeEstateTaxationYearsQualifiesForCarryBack() {
        var nextYear =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-12-31").build())
                        .windUpYear(Year.of(2027))
                        .corporations(List.of(
                                windingUp("holdco", "HoldCo", "100000", "100").build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build())));
        var onAnniversary =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-12-31").build())
                        .windUpYear(Year.of(2027))
                        .inflationRate(Rate.of("0.02"))
                        .corporations(List.of(
                                windingUp("holdco", "HoldCo", "100000", "100").build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build()))
                        .estates(List.of(Estate.builder()
                                .deceasedId(P1)
                                .taxYearEnd(day("2028-12-30"))
                                .build())));
        var thirdYear =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-12-31").build())
                        .windUpYear(Year.of(2029))
                        .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "100")
                                .taxYearEnd(day("2029-06-30"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build())));

        assertThat(deceasedResult(nextYear, P1).lossCarryBack().capitalLossesTransferred())
                .isEqualTo(money("49950"));
        assertThat(deceasedResult(onAnniversary, P1).lossCarryBack().capitalLossesTransferred())
                .isEqualTo(money("49950"));
        assertThat(deceasedResult(thirdYear, P1).lossCarryBack().capitalLossesTransferred())
                .isEqualTo(money("49950"));
    }
}
