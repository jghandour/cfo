package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * ITA s. 74.1(1), 74.2(1) and 74.5(3), worked from the Act before the engine ran. Alex gave Sam the property; Sam
 * earns on it.
 */
class SpousalAttributionCalculatorTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private final SpousalAttributionCalculator calculator = SpousalAttributionTestUtils.CALCULATOR;
    private final SpousalAttributionNormalizer normalizer = SpousalAttributionTestUtils.NORMALIZER;

    /**
     * Spouses all year, Alex resident: 1,000 of interest and 500 of eligible dividends are Alex's (s. 74.1(1)); a 4,000
     * gain on shares and a 1,000 loss on bonds are too, (a)'s gains over losses 3,000 (s. 74.2(1)). Sam keeps none.
     */
    @Test
    void allTheYearsIncomeAndGainsAreTheTransferors() {
        var response = calculator.calculate(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(
                        earned(
                                6,
                                30,
                                PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(1_000))
                                        .eligibleDividends(Money.of(500))
                                        .build()),
                        earned(
                                9,
                                1,
                                PropertyIncome.builder()
                                        .sharesGainOrLoss(Money.of(4_000))
                                        .bondsGainOrLoss(Money.of(-1_000))
                                        .build())))
                .build());

        assertThat(response.transferor().getInterestAndInvestmentIncome()).isEqualTo(Money.of(1_000));
        assertThat(response.transferor().getEligibleDividends()).isEqualTo(Money.of(500));
        assertThat(response.transferor().getSharesGainOrLoss()).isEqualTo(Money.of(4_000));
        assertThat(response.transferor().getBondsGainOrLoss()).isEqualTo(Money.of(-1_000));
        assertThat(response.gainOverLosses()).isEqualTo(Money.of(3_000));
        assertThat(response.lossesOverGains()).isEqualTo(Money.ZERO);
        assertThat(response.recipient()).isEqualTo(PropertyIncome.NONE);
    }

    /**
     * Alex dies June 30, so the attribution period ends then: March's 600 of interest is Alex's, December's 400 Sam's;
     * an August loss of 2,000 Sam's, a May loss of 1,500 Alex's ((b): 1,500 losses over gains).
     */
    @Test
    void onlyWhatRelatesToTheAttributionPeriod() {
        var response = calculator.calculate(request()
                .attributionPeriods(List.of(period(1, 1, 6, 30)))
                .earnings(List.of(
                        earned(3, 31, interest(600)),
                        earned(12, 31, interest(400)),
                        earned(5, 15, shares(-1_500)),
                        earned(8, 15, shares(-2_000))))
                .build());

        assertThat(response.transferor().getInterestAndInvestmentIncome()).isEqualTo(Money.of(600));
        assertThat(response.recipient().getInterestAndInvestmentIncome()).isEqualTo(Money.of(400));
        assertThat(response.transferor().getSharesGainOrLoss()).isEqualTo(Money.of(-1_500));
        assertThat(response.recipient().getSharesGainOrLoss()).isEqualTo(Money.of(-2_000));
        assertThat(response.lossesOverGains()).isEqualTo(Money.of(1_500));
        assertThat(response.gainOverLosses()).isEqualTo(Money.ZERO);
    }

    /**
     * Living apart from September 1, still spouses: November's 300 of interest is Sam's (s. 74.5(3)(a)); November's
     * 2,000 gain is Alex's unless they've elected (s. 74.5(3)(b)), then Sam's.
     */
    @Test
    void livingApartEndsIncomeAttributionAndGainsOnlyByElection() {
        var request = request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .livingApartPeriods(List.of(period(9, 1, 12, 31)))
                .earnings(List.of(earned(11, 30, interest(300)), earned(11, 30, shares(2_000))))
                .build();

        var notElected = calculator.calculate(request);
        var elected = calculator.calculate(request.withLivingApartElection(true));

        assertThat(notElected.recipient().getInterestAndInvestmentIncome()).isEqualTo(Money.of(300));
        assertThat(notElected.transferor().getSharesGainOrLoss()).isEqualTo(Money.of(2_000));
        assertThat(notElected.gainOverLosses()).isEqualTo(Money.of(2_000));
        assertThat(elected.recipient().getInterestAndInvestmentIncome()).isEqualTo(Money.of(300));
        assertThat(elected.recipient().getSharesGainOrLoss()).isEqualTo(Money.of(2_000));
        assertThat(elected.gainOverLosses()).isEqualTo(Money.ZERO);
    }

    /**
     * A fund's 700 of designated gains (s. 104(21)) is income from the units (s. 104(13)), so s. 74.1(1)'s: Alex's in
     * June; Sam's in November while they live apart, election or not (s. 74.5(3)(a)), and outside (a)'s net.
     */
    @Test
    void aTrustsDesignatedGainsAreIncomeFromTheProperty() {
        var response = calculator.calculate(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .livingApartPeriods(List.of(period(9, 1, 12, 31)))
                .earnings(List.of(earned(6, 30, trust()), earned(11, 30, trust())))
                .build());

        assertThat(response.transferor().getTrustCapitalGains()).isEqualTo(Money.of(700));
        assertThat(response.recipient().getTrustCapitalGains()).isEqualTo(Money.of(700));
        assertThat(response.gainOverLosses()).isEqualTo(Money.ZERO);
    }

    /**
     * Alex gave a trust for Sam shares bought partly with a loan, on none of s. 75(2)'s conditions (s. 74.3(1)). The
     * shares pay the trust 1,000 of other than eligible dividends; it designates 600 to Sam (s. 104(19)), keeps 400,
     * and pays 500 of interest on the loan (s. 20(1)(c)). (a)(i): 600. (a)(ii): 1,000 less 500, with the kept 400's
     * gross-up of 15% (s. 82(1)(b)(i), the 600 designated deemed not received by the trust for it): 560, all of it Sam's
     * share (no other designated person). The lesser, 560, is Alex's; Sam keeps 40.
     */
    @Test
    void aTrustsKeptDividendsAreInItsIncomeGrossedUp() {
        var response = calculator.calculate(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(earned(
                        12,
                        31,
                        PropertyIncome.builder()
                                .nonEligibleDividends(Money.of(600))
                                .build())))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("lot")
                                .incomeFromProperty(PropertyIncome.builder()
                                        .nonEligibleDividends(Money.of(1_000))
                                        .carryingCharges(Money.of(500))
                                        .build())
                                .nonEligibleDividendsNotDesignated(Money.of(400))
                                .build()))
                        .build())
                .build());

        assertThat(response.transferor().getNonEligibleDividends()).isEqualTo(Money.of(560));
        assertThat(response.recipient().getNonEligibleDividends()).isEqualTo(Money.of(40));
    }

    /**
     * Alex gives the trust two lots of shares, each paying it $100.10 of other than eligible dividends it keeps; Sam, the
     * only designated person, is paid $1,000 of interest. (a)(ii) is one amount, the trust's income from the property:
     * $100.10 x 2 with s. 82(1)(b)(i)'s 15% of it, $230.23 (each lot's gross-up $15.015, no line writing it). The lesser
     * of (i) $1,000 and (ii) $230.23 is Alex's; Sam keeps $769.77.
     */
    @Test
    void theTrustsIncomeFromThePropertyIsMoneyOnlyAsTheAmountDeemed() {
        var lot = SpousalAttributionRequest.Contributed.builder()
                .property("lot")
                .incomeFromProperty(PropertyIncome.builder()
                        .nonEligibleDividends(Money.of(new BigDecimal("100.10")))
                        .build())
                .nonEligibleDividendsNotDesignated(Money.of(new BigDecimal("100.10")))
                .build();
        var response = calculator.calculate(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(earned(12, 31, interest(1_000))))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(lot, lot.withProperty("another")))
                        .build())
                .build());

        assertThat(response.transferor().getInterestAndInvestmentIncome())
                .isEqualTo(Money.of(new BigDecimal("230.23")));
        assertThat(response.recipient().getInterestAndInvestmentIncome()).isEqualTo(Money.of(new BigDecimal("769.77")));
    }

    /**
     * A trust holds a corporation's shares bought by Alex's gift on s. 75(2)'s terms ($1, it may revert) and another's
     * ($3), and gets a dividend of 2 cents, all its income from it. The shares each bought earn 0.5 and 1.5 cents, each
     * floored to the cent (none and one), the cent left a tie between them, taken by the larger contribution: the gift's
     * part of the dividend is nil, so none of the income is Alex's; asked of the other's, both cents.
     */
    @Test
    void aDividendsPartsAtTheCentGiveATieToTheLargerContribution() {
        assertThat(deemedOfAGift(0)).isEqualTo(Money.ZERO);
        assertThat(deemedOfAGift(1)).isEqualTo(Money.of(new BigDecimal("0.02")));
    }

    private Money deemedOfAGift(int contribution) {
        Money twoCents = Money.of(new BigDecimal("0.02"));
        return calculator
                .calculate(normalizer.normalize(request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                        .property("lot")
                                        .mayRevert(true)
                                        .incomesOrLosses(List.of(SpousalAttributionRequest.IncomeOrLoss.builder()
                                                .name("dividend")
                                                .amount(twoCents)
                                                .actualAmountOfDividend(twoCents)
                                                .incomeFromTheDividend(twoCents)
                                                .holding(SpousalAttributionRequest.Holding.builder()
                                                        .parts(Map.of(
                                                                "c0", new BigDecimal("1"), "c1", new BigDecimal("3")))
                                                        .propertysParts(List.of("c" + contribution))
                                                        .build())
                                                .personExistsAndResident(true)
                                                .build()))
                                        .build()))
                                .build())
                        .build()))
                .lentOrTransferredProperty()
                .get("lot")
                .deemedIncomeOfThePerson()
                .get("dividend");
    }

    /**
     * Alex's gift ($3,000) and another's ($1,000) bought the shares on which the trust gets $1,000 of eligible
     * dividends: the gift's part, its income from the property, is $750. The trust designated $800 of the dividend to
     * its beneficiaries, so $200 of it is received by the trust for s. 82(1)(b) (s. 104(19)), of the gift's part $150,
     * grossed up 38% (s. 82(1)(b)(ii)): $57, its income $807 ((a)(ii), all Sam's share). Sam's $1,000 of eligible
     * dividends from the trust ((a)(i)) is more: $807 is Alex's.
     */
    @Test
    void aGiftsPartOfTheDividendsReceivedIsTheTrustsIncomeFromIt() {
        var response = calculator.calculate(normalizer.normalize(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(earned(
                        12,
                        31,
                        PropertyIncome.builder()
                                .eligibleDividends(Money.of(1_000))
                                .build())))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("lot")
                                .eligibleDividendsReceived(List.of(SpousalAttributionRequest.DividendReceived.builder()
                                        .actualAmount(Money.of(1_000))
                                        .holding(SpousalAttributionRequest.Holding.builder()
                                                .parts(Map.of(
                                                        "c0", new BigDecimal("3000"), "c1", new BigDecimal("1000")))
                                                .propertysParts(List.of("c0"))
                                                .build())
                                        .designated(Money.of(800))
                                        .build()))
                                .build()))
                        .build())
                .build()));

        assertThat(response.transferor().getEligibleDividends()).isEqualTo(Money.of(807));
        assertThat(response.recipient().getEligibleDividends()).isEqualTo(Money.of(193));
    }

    /**
     * The same, the portion designated left out: all of the trust's own is designated, as an incomeFromProperty
     * dividend's is with its portion not designated left out, so nothing is grossed up: the gift's part, $750, is its
     * income ((a)(ii)), and Alex's.
     */
    @Test
    void aDividendsDesignatedPortionLeftOutIsAllOfTheTrustsOwn() {
        var response = calculator.calculate(normalizer.normalize(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(earned(
                        12,
                        31,
                        PropertyIncome.builder()
                                .eligibleDividends(Money.of(1_000))
                                .build())))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("lot")
                                .eligibleDividendsReceived(List.of(SpousalAttributionRequest.DividendReceived.builder()
                                        .actualAmount(Money.of(1_000))
                                        .holding(SpousalAttributionRequest.Holding.builder()
                                                .parts(Map.of(
                                                        "c0", new BigDecimal("3000"), "c1", new BigDecimal("1000")))
                                                .propertysParts(List.of("c0"))
                                                .build())
                                        .build()))
                                .build()))
                        .build())
                .build()));

        assertThat(response.transferor().getEligibleDividends()).isEqualTo(Money.of(750));
    }

    /**
     * Alex's transfer alone bought the shares paying the trust a $100 eligible dividend; the trust pays $20 of interest
     * out of it on money it borrowed for them (s. 20(1)(c)), designates $40 to Sam (s. 104(19)) and keeps the rest.
     * s. 104(19) deems the designated $40 not received by the trust for s. 82(1)(b), so it is grossed up on $100 − $40
     * = $60 (not on the $40 it kept net of the interest): $22.80 at 38%, and (a)(ii) is $100 + $22.80 − $20 = $102.80.
     * Sam's income from the trust ((a)(i)) is that $40 and $500 of interest from its other property, $540, more: Alex's
     * $102.80, on Sam's lines pro rata, $95.19 of the interest and $7.61 of the dividends.
     */
    @Test
    void theDividendNotDesignatedIsGrossedUpNotWhatWasKeptNetOfInterest() {
        var response = calculator.calculate(normalizer.normalize(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(earned(
                        12,
                        31,
                        PropertyIncome.builder()
                                .interestAndInvestmentIncome(Money.of(500))
                                .eligibleDividends(Money.of(40))
                                .build())))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("lot")
                                .incomeFromProperty(PropertyIncome.builder()
                                        .carryingCharges(Money.of(20))
                                        .build())
                                .eligibleDividendsReceived(List.of(SpousalAttributionRequest.DividendReceived.builder()
                                        .actualAmount(Money.of(100))
                                        .holding(SpousalAttributionRequest.Holding.builder()
                                                .parts(Map.of("c0", new BigDecimal("1000")))
                                                .propertysParts(List.of("c0"))
                                                .build())
                                        .designated(Money.of(40))
                                        .build()))
                                .build()))
                        .build())
                .build()));

        assertThat(response.transferor().getInterestAndInvestmentIncome()).isEqualTo(Money.of(new BigDecimal("95.19")));
        assertThat(response.transferor().getEligibleDividends()).isEqualTo(Money.of(new BigDecimal("7.61")));
    }

    /**
     * Alex lent the trust $1,000 at no interest to split income (s. 56(4.1)(b)); with another's $1,000 it bought
     * shares paying the trust $1,000 of dividends, the loan's part $500, less the $100 of interest on what it borrowed
     * to lend ($400). The trust's income from that payer's dividends its payouts divide is $800, so a beneficiary's
     * $600 is half from the loan's property: $300 is Alex's ((c)(i)).
     */
    @Test
    void aBeneficiarysPartFromTheLoansPropertyIsWorkedFromTheTrustsIncomeFromTheHolding() {
        var response = calculator.calculate(normalizer.normalize(request()
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(List.of(opCo(800)))
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("lot")
                                .payer(OPCO)
                                .incomeFromProperty(PropertyIncome.builder()
                                        .carryingCharges(Money.of(100))
                                        .build())
                                .nonEligibleDividendsReceived(List.of(
                                        SpousalAttributionRequest.DividendReceived.builder()
                                                .actualAmount(Money.of(1_000))
                                                .holding(SpousalAttributionRequest.Holding.builder()
                                                        .parts(Map.of(
                                                                "c0",
                                                                new BigDecimal("1000"),
                                                                "c1",
                                                                new BigDecimal("1000")))
                                                        .propertysParts(List.of("c0"))
                                                        .build())
                                                .build()))
                                .loan(SpousalAttributionRequest.Loan.builder()
                                        .interestRate(Rate.ZERO)
                                        .prescribedRate(Rate.of(new BigDecimal("0.03")))
                                        .mainReasons(true)
                                        .beneficiariesIncome(List.of(beneficiary(
                                                Money.ZERO, paid(600).payer(OPCO))))
                                        .build())
                                .build()))
                        .build())
                .build()));

        assertThat(samsParts(response)).containsExactly(Money.of(300));
    }

    /**
     * The same loan, and the other $1,000 Alex's transfer, so s. 74.3 reaches both; the trust designates all the
     * dividend to its beneficiaries (s. 104(19)). Sam's $600, all from the property s. 74.3 reaches, is half from the
     * loan's property, $300 (the trust can pay $400 of its $800 out of it). s. 74.3 deemed $450 of it Sam's income from
     * that property for s. 74.1, falling on each property at Sam's income from it: s. 74.1 applies to $450 × 300 / 600 =
     * $225 of Sam's income from the loan's property ((c)(i)(A)), and s. 56(4.1) makes Alex's $300 − $225 = $75.
     */
    @Test
    void section74Point1sPartIsWhatSection74Point3DeemedAtTheBeneficiarysIncomeFromTheLoansProperty() {
        var dividend = SpousalAttributionRequest.DividendReceived.builder()
                .actualAmount(Money.of(1_000))
                .holding(SpousalAttributionRequest.Holding.builder()
                        .parts(Map.of("c0", new BigDecimal("1000"), "c1", new BigDecimal("1000")))
                        .propertysParts(List.of("c0"))
                        .build())
                .designated(Money.of(1_000))
                .build();
        var response = calculator.calculate(normalizer.normalize(request()
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(List.of(opCo(800)))
                        .lentOrTransferredProperty(List.of(
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("lot")
                                        .payer(OPCO)
                                        .incomeFromProperty(PropertyIncome.builder()
                                                .carryingCharges(Money.of(100))
                                                .build())
                                        .nonEligibleDividendsReceived(List.of(dividend))
                                        .loan(SpousalAttributionRequest.Loan.builder()
                                                .interestRate(Rate.ZERO)
                                                .prescribedRate(Rate.of(new BigDecimal("0.03")))
                                                .mainReasons(true)
                                                .beneficiariesIncome(List.of(beneficiary(
                                                        Money.of(450), paid(600).payer(OPCO))))
                                                .build())
                                        .build(),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("lot2")
                                        .payer(OPCO)
                                        .nonEligibleDividendsReceived(List.of(dividend.withHolding(
                                                dividend.getHolding().withPropertysParts(List.of("c1")))))
                                        .build()))
                        .build())
                .build()));

        assertThat(samsParts(response)).containsExactly(Money.of(75));
    }

    /**
     * Alex lent the trust money at no interest to split income (s. 56(4.1)(b)); the shares it alone bought pay a $100
     * eligible dividend, all designated to Sam (s. 104(19)). Alex also gave the trust bonds paying $900 of interest,
     * and the trust pays Sam all $1,000, a tenth of it from the loan's property. Of the $500 s. 74.3 deemed Sam's
     * income from Alex's property for s. 74.1, the loan's property's part is $500 × 100 / 1,000 = $50; Sam's $100 from
     * the loan's property less it, $50, is Alex's ((c)(i)).
     */
    @Test
    void section74Point1sPartIsOfAllTheBeneficiarysIncomeFromTheProperty() {
        var response = calculator.calculate(normalizer.normalize(request()
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("lot")
                                        .eligibleDividendsReceived(List.of(
                                                SpousalAttributionRequest.DividendReceived.builder()
                                                        .actualAmount(Money.of(100))
                                                        .holding(SpousalAttributionRequest.Holding.builder()
                                                                .parts(Map.of("c0", new BigDecimal("1000")))
                                                                .propertysParts(List.of("c0"))
                                                                .build())
                                                        .designated(Money.of(100))
                                                        .build()))
                                        .loan(splittingLoan(beneficiary(
                                                Money.of(500),
                                                paid(1_000)
                                                        .fromPropertyShare(Rate.of(new BigDecimal("0.1")))
                                                        .fromTheLentOrTransferredPropertyShare(Rate.ONE))))
                                        .build(),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("lot2")
                                        .incomeFromProperty(interest(900))
                                        .build()))
                        .build())
                .build()));

        assertThat(samsParts(response)).containsExactly(Money.of(50));
    }

    /**
     * Alex lends the trust money at 1% (prescribed 4%) to split income (s. 56(4.1)(b)), the property it bought earning
     * $1,000 of interest, and gives it bonds earning $1,000 and shares with $1,500 of carrying charges and no income.
     * (a)(ii) nets them: $500, which s. 74.3 deemed Jordan's income from the property for s. 74.1; Jordan's $1,000 from
     * the trust is all from the loan's property. s. 74.1 applies to that $500 of it ((c)(i)(A)), so s. 56(4.1) makes
     * the other $500 Alex's: the two take Jordan's $1,000, no more.
     */
    @Test
    void section74Point1AndSubsection56Point4Point1TakeNoMoreThanTheBeneficiarysIncome() {
        assertThat(creditorsIncome(Rate.ONE, Money.of(500), null, Money.of(1_500)))
                .isEqualTo(Money.of(500));
    }

    /**
     * The same loan and bonds, no shares in loss: (a)(ii) $2,000, and s. 74.3 deemed all of Jordan's $1,000, from the
     * loan's property, their income from the property for s. 74.1, so s. 56(4.1) has none of it left.
     */
    @Test
    void whatSection74Point1AppliesToAllOfSubsection56Point4Point1HasNone() {
        assertThat(creditorsIncome(Rate.ONE, Money.of(1_000), null, Money.ZERO)).isEqualTo(Money.ZERO);
    }

    /**
     * The same, Jordan's $1,000 half from the loan's property and half from the bonds, $400 of it deemed: s. 74.1
     * applies to $400 × 500 / 1,000 = $200 of the half from the loan's property, and s. 56(4.1) makes $500 − $200 =
     * $300 Alex's.
     */
    @Test
    void section74Point1sPartIsAtTheShareOfTheBeneficiarysIncomeFromTheLoansProperty() {
        assertThat(creditorsIncome(Rate.of(new BigDecimal("0.5")), Money.of(400), null, Money.ZERO))
                .isEqualTo(Money.of(300));
    }

    /**
     * The same, the other half of Jordan's $1,000 from a gift of someone else's that s. 74.3 doesn't reach: the $400
     * deemed is Jordan's income from Alex's property, all $500 of it the loan's, so s. 74.1 applies to $400 × 500 / 500
     * = $400 of it and s. 56(4.1) makes $100 Alex's. Deemed $600 (the trust's income measuring (ii)), s. 74.1 applies to
     * no more than the $500 there is: none is s. 56(4.1)'s.
     */
    @Test
    void incomeFromPropertySection74Point3DoesntReachTakesNoPartOfWhatItDeemed() {
        assertThat(creditorsIncome(Rate.of(new BigDecimal("0.5")), Money.of(400), Money.of(500), Money.ZERO))
                .isEqualTo(Money.of(100));
        assertThat(creditorsIncome(Rate.of(new BigDecimal("0.5")), Money.of(600), Money.of(500), Money.ZERO))
                .isEqualTo(Money.ZERO);
    }

    /** With D, a payout's part from the loan's property is of its part from all the property: more, refused. */
    @Test
    void moreFromTheLoansPropertyThanFromAllTheLentOrTransferredPropertyIsRefused() {
        assertThatThrownBy(() -> normalizer.normalize(loanToSplit(Rate.ONE, Money.of(500), Money.of(999), Money.ZERO)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(
                        "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[0].payouts[0].fromPropertyShare");
    }

    private Money creditorsIncome(
            Rate fromPropertyShare, Money deemed, @Nullable Money fromTheLentOrTransferred, Money carryingCharges) {
        return samsParts(calculator.calculate(normalizer.normalize(
                        loanToSplit(fromPropertyShare, deemed, fromTheLentOrTransferred, carryingCharges))))
                .getFirst();
    }

    /** Sam's payouts' parts deemed Alex's, of the first property. */
    private static List<Money> samsParts(SpousalAttributionResponse response) {
        var payouts = response.lentOrTransferredProperty()
                .values()
                .iterator()
                .next()
                .creditorsIncome()
                .get(SAM)
                .payouts();
        return IntStream.range(0, payouts.size())
                .mapToObj(k -> payouts.get(payout(k)).creditorsIncome())
                .toList();
    }

    /** The test's name for a beneficiary's k-th payout. */
    private static String payout(int k) {
        return "payout " + k;
    }

    /**
     * Jordan's $1,000 from a trust Alex lent money to at 1% (prescribed 4%) to split income, the property it bought
     * earning $1,000 of interest, beside bonds Alex gave it earning $1,000 and shares with these carrying charges.
     */
    private static SpousalAttributionRequest loanToSplit(
            Rate fromPropertyShare, Money deemed, @Nullable Money fromTheLentOrTransferred, Money carryingCharges) {
        return request()
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("lot")
                                        .incomeFromProperty(interest(1_000))
                                        .loan(SpousalAttributionRequest.Loan.builder()
                                                .interestRate(Rate.of(new BigDecimal("0.01")))
                                                .prescribedRate(Rate.of(new BigDecimal("0.04")))
                                                .interestPaid(true)
                                                .mainReasons(true)
                                                .beneficiariesIncome(List.of(beneficiary(
                                                        deemed,
                                                        paid(1_000)
                                                                .fromPropertyShare(fromPropertyShare)
                                                                .fromTheLentOrTransferredPropertyShare(
                                                                        fromTheLentOrTransferred == null
                                                                                ? Rate.ONE
                                                                                : fromTheLentOrTransferred.shareOf(
                                                                                        Money.of(1_000))))))
                                                .build())
                                        .build(),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("lot2")
                                        .incomeFromProperty(interest(1_000))
                                        .build(),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("charges")
                                        .incomeFromProperty(PropertyIncome.builder()
                                                .carryingCharges(carryingCharges)
                                                .build())
                                        .build()))
                        .build())
                .build();
    }

    /**
     * The same loan, its property's dividends given as one figure: $400 of non-eligible dividends, of which the trust
     * keeps $100, and $80 of interest on what it borrowed. Sam's $300 from the trust is all from the payer's
     * dividends, the trust's income from its holding $320; what the trust can pay out of the loan's property is $400 -
     * $80 = $320, so all $300 is from it. s. 74.3 deemed $150 of it Sam's income from the property for s. 74.1, and the
     * loan's property is all s. 74.3 reaches: $150 is s. 74.1's, $150 Alex's under s. 56(4.1).
     */
    @Test
    void aLoansDividendsGivenAsOneFigureAreItsIncome() {
        var response = calculator.calculate(normalizer.normalize(request()
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(List.of(opCo(320)))
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("lot")
                                .payer(OPCO)
                                .incomeFromProperty(PropertyIncome.builder()
                                        .nonEligibleDividends(Money.of(400))
                                        .carryingCharges(Money.of(80))
                                        .build())
                                .nonEligibleDividendsNotDesignated(Money.of(100))
                                .loan(splittingLoan(
                                        beneficiary(Money.of(150), paid(300).payer(OPCO))))
                                .build()))
                        .build())
                .build()));

        assertThat(samsParts(response)).containsExactly(Money.of(150));
    }

    /**
     * A part's share and its holding, a kind's dividends twice, an index past the holding's, a dividend's figures
     * without a holding bought by some contribution, its income past it, or a dividend received on none of the
     * property's contributions, a part without a name or named as another of its list, refused.
     */
    @Test
    void aShareOrDividendGivenTwiceIsRefused() {
        var part = SpousalAttributionRequest.IncomeOrLoss.builder()
                .name("dividend")
                .amount(Money.of(10))
                .actualAmountOfDividend(Money.of(10))
                .incomeFromTheDividend(Money.of(10))
                .holding(SpousalAttributionRequest.Holding.builder()
                        .parts(Map.of("c0", new BigDecimal("1")))
                        .propertysParts(List.of("c0"))
                        .build())
                .build();
        var received = SpousalAttributionRequest.DividendReceived.builder()
                .actualAmount(Money.of(10))
                .holding(SpousalAttributionRequest.Holding.builder()
                        .parts(Map.of("c0", new BigDecimal("1")))
                        .propertysParts(List.of("c0"))
                        .build())
                .build();
        for (var property : List.of(
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot")
                        .incomesOrLosses(List.of(part.withFromPropertyShare(Rate.ONE)))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot2")
                        .incomesOrLosses(List.of(part.withHolding(
                                part.findHolding().orElseThrow().withPropertysParts(List.of("c1")))))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot3")
                        .incomeFromProperty(PropertyIncome.builder()
                                .eligibleDividends(Money.of(10))
                                .build())
                        .eligibleDividendsReceived(List.of(received))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot4")
                        .nonEligibleDividendsReceived(List.of(received.withDesignated(Money.of(11))))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot5")
                        .incomesOrLosses(List.of(part.withHolding(null)))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot6")
                        .incomesOrLosses(List.of(part.withHolding(
                                part.findHolding().orElseThrow().withParts(Map.of("c0", BigDecimal.ZERO)))))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot7")
                        .incomesOrLosses(List.of(part.withIncomeFromTheDividend(Money.of(11))))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot8")
                        .eligibleDividendsReceived(List.of(
                                received.withHolding(received.getHolding().withPropertysParts(List.of()))))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot9")
                        .eligibleDividendsReceived(List.of(
                                received.withHolding(received.getHolding().withParts(Map.of("c0", BigDecimal.ZERO)))))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot10")
                        .incomesOrLosses(List.of(part.withName(" ")))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot11")
                        .incomesOrLosses(List.of(part, part))
                        .build(),
                SpousalAttributionRequest.Contributed.builder()
                        .property("lot12")
                        .capitalGainsOrLosses(List.of(part, part))
                        .build())) {
            assertThatThrownBy(() -> normalizer.normalize(request()
                            .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                    .lentOrTransferredProperty(List.of(property))
                                    .build())
                            .build()))
                    .as("%s", property)
                    .isInstanceOf(InvalidRequestException.class);
        }
    }

    /**
     * s. 75(2) reaches the income from the property held on its conditions while its person exists and is resident in
     * Canada: of the $3 that bought the trust's OpCo shares, Alex's two gifts ($1 each, may revert) gave $2, Pat's ($1,
     * may revert) went to a person not resident on the dividend's day. At the OpCo part, one figure for both
     * properties: what they gave of the one holding, $2 over $3, one division to a Rate's sixteen places (not two
     * thirds each rounded, then added); at a part Pat's alone has, nil.
     */
    @Test
    void theHoldingsShareReachedIsOneFigureAPartOfWhatItsPropertiesHeldGave() {
        Function<String, SpousalAttributionRequest.Holding> holding = own -> SpousalAttributionRequest.Holding.builder()
                .parts(Map.of(
                        "Alex's first", BigDecimal.ONE,
                        "Alex's second", BigDecimal.ONE,
                        "Pat's", BigDecimal.ONE))
                .propertysParts(List.of(own))
                .build();
        var gift =
                SpousalAttributionRequest.Contributed.builder().mayRevert(true).build();
        var opCo = SpousalAttributionRequest.IncomeOrLoss.builder()
                .name("OpCo")
                .amount(Money.ZERO)
                .personExistsAndResident(true)
                .build();
        var reached = calculator
                .calculate(normalizer.normalize(request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .lentOrTransferredProperty(List.of(
                                        gift.withProperty("Alex's first")
                                                .withIncomesOrLosses(List.of(opCo))
                                                .withHoldingOfIncomesAndGains(holding.apply("Alex's first")),
                                        gift.withProperty("Alex's second")
                                                .withIncomesOrLosses(List.of(opCo))
                                                .withHoldingOfIncomesAndGains(holding.apply("Alex's second")),
                                        gift.withProperty("Pat's")
                                                .withHoldingOfIncomesAndGains(holding.apply("Pat's"))
                                                .withIncomesOrLosses(List.of(
                                                        opCo.withPersonExistsAndResident(false),
                                                        opCo.withName("HoldCo").withPersonExistsAndResident(false)))))
                                .build())
                        .build()))
                .holdingShareReached();
        assertThat(reached)
                .containsOnlyKeys("OpCo", "HoldCo")
                .containsEntry("OpCo", Ratio.of(new BigDecimal("2"), new BigDecimal("3")))
                .containsEntry("HoldCo", Ratio.ZERO);
    }

    /**
     * s. 74.1(1) deems Sam's income "from the property" Alex's "and not of that person": of $1,000 of interest on a
     * holding Alex's gift bought two fifths of, the property's part is $400.00, and of it another individual's
     * attribution already made $300.00 theirs, so $100.00 moves and Sam keeps $300.00 of the gift's part. What was
     * another's is of the property's part: past it, $400.01, refused.
     */
    @Test
    void whatAnothersAttributionDeemedIsOfThePropertysPart() {
        var holding = SpousalAttributionRequest.Holding.builder()
                .parts(Map.of("Sam's own", new BigDecimal("3"), "Alex's gift", new BigDecimal("2")))
                .propertysParts(List.of("Alex's gift"))
                .build();
        var earning = earned(12, 31, interest(1_000)).withHolding(holding);
        var response = calculator.calculate(normalizer.normalize(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(earning.withDeemedAnothersIncome(interest(300))))
                .build()));

        assertThat(response.transferor().getInterestAndInvestmentIncome()).isEqualTo(Money.of(100));
        assertThat(response.recipient().getInterestAndInvestmentIncome()).isEqualTo(Money.of(300));
        assertThatThrownBy(() -> normalizer.normalize(request()
                        .attributionPeriods(List.of(period(1, 1, 12, 31)))
                        .earnings(List.of(earning.withDeemedAnothersIncome(PropertyIncome.builder()
                                .interestAndInvestmentIncome(Money.of("400.01"))
                                .build())))
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("earnings[0].deemedAnothersIncome");
    }

    /**
     * The properties' holdingOfIncomesAndGains are the trust's one holding: one whose parts differ from the first's (a
     * weight, or the order), or that claims a part another property already has as its own, is refused on its field.
     */
    @Test
    void propertiesOfDifferentHoldingsAreRefused() {
        var holding = SpousalAttributionRequest.Holding.builder()
                .parts(Map.of("first", BigDecimal.ONE, "second", BigDecimal.ONE))
                .propertysParts(List.of("first"))
                .build();
        var gift =
                SpousalAttributionRequest.Contributed.builder().mayRevert(true).build();
        var cases = Map.of(
                "trust.lentOrTransferredProperty[1].holdingOfIncomesAndGains.parts",
                holding.withParts(Map.of("first", BigDecimal.ONE, "second", BigDecimal.TWO))
                        .withPropertysParts(List.of("second")),
                "trust.lentOrTransferredProperty[1].holdingOfIncomesAndGains.propertysParts",
                holding);
        cases.forEach((path, second) -> assertThatThrownBy(() -> normalizer.normalize(request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .lentOrTransferredProperty(List.of(
                                        gift.withProperty("first").withHoldingOfIncomesAndGains(holding),
                                        gift.withProperty("second").withHoldingOfIncomesAndGains(second)))
                                .build())
                        .build()))
                .as(path)
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(path));
    }

    /**
     * Once a property gives the trust's one holding, every property held on s. 75(2)'s conditions gives it: Alex's
     * second gift, which may revert, without it would give nothing of the holding to holdingShareReached though it
     * bought half of it, so it is refused on its field. A gift on no such condition (s. 74.3's) and a loan (never
     * held on them) need none.
     */
    @Test
    void aHeldPropertyWithoutTheTrustsHoldingIsRefusedWhereAnotherGivesIt() {
        var holding = SpousalAttributionRequest.Holding.builder()
                .parts(Map.of("first", BigDecimal.ONE, "second", BigDecimal.ONE))
                .propertysParts(List.of("first"))
                .build();
        var gift =
                SpousalAttributionRequest.Contributed.builder().mayRevert(true).build();
        var first = gift.withProperty("first").withHoldingOfIncomesAndGains(holding);
        assertThatThrownBy(() -> normalizer.normalize(request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .lentOrTransferredProperty(List.of(first, gift.withProperty("second")))
                                .build())
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("trust.lentOrTransferredProperty[1].holdingOfIncomesAndGains");
        assertThat(normalizer.normalize(request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .lentOrTransferredProperty(List.of(
                                        first,
                                        gift.withProperty("second").withMayRevert(false),
                                        gift.withProperty("loan").withLoan(splittingLoan(beneficiary(Money.ZERO)))))
                                .build())
                        .build()))
                .isNotNull();
    }

    /** A holding's part is named: a blank name, which the response would key it by, is refused on its parts. */
    @Test
    void aHoldingsBlankPartIsRefused() {
        var holding = SpousalAttributionRequest.Holding.builder()
                .parts(Map.of(" ", BigDecimal.ONE, "Alex's gift", BigDecimal.ONE))
                .propertysParts(List.of("Alex's gift"))
                .build();
        assertThatThrownBy(() -> normalizer.normalize(request()
                        .attributionPeriods(List.of(period(1, 1, 12, 31)))
                        .earnings(List.of(earned(12, 31, interest(100)).withHolding(holding)))
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("earnings[0].holding.parts");
    }

    /**
     * Property or a part named twice, or not at all, is refused, each on the name given again: the response keys each
     * by its name.
     */
    @Test
    void propertyOrPartNamedTwiceOrNotAtAllIsRefused() {
        var lot =
                SpousalAttributionRequest.Contributed.builder().property("lot").build();
        var dividend = SpousalAttributionRequest.IncomeOrLoss.builder()
                .name("dividend")
                .amount(Money.ZERO)
                .fromPropertyShare(Rate.ONE)
                .build();
        var twice = List.of(dividend, dividend);
        var cases = Map.of(
                "trust.lentOrTransferredProperty[1].property",
                List.of(lot, lot),
                "trust.lentOrTransferredProperty[0].property",
                List.of(lot.withProperty(" ")),
                "trust.lentOrTransferredProperty[0].incomesOrLosses[1].name",
                List.of(lot.withIncomesOrLosses(twice)),
                "trust.lentOrTransferredProperty[0].capitalGainsOrLosses[1].name",
                List.of(lot.withCapitalGainsOrLosses(twice)));
        cases.forEach((path, property) -> assertThatThrownBy(() -> normalizer.normalize(request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .lentOrTransferredProperty(property)
                                .build())
                        .build()))
                .as(path)
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(path));
    }

    /**
     * A dividend received whose property's part is more than the trust's own (its $10, $6 of it s. 75(2)'s other
     * property's, the property's part $5), and more deemed by s. 74.3 than the beneficiary's income from the trust:
     * each refused on its own path.
     */
    @Test
    void moreThanTheTrustOrTheBeneficiaryHasIsRefused() {
        var received = SpousalAttributionRequest.DividendReceived.builder()
                .actualAmount(Money.of(10))
                .holding(SpousalAttributionRequest.Holding.builder()
                        .parts(Map.of("c0", new BigDecimal("1"), "c1", new BigDecimal("1")))
                        .propertysParts(List.of("c0"))
                        .build())
                .attributedBySubsection75Point2(Money.of(6))
                .build();
        assertThatThrownBy(() -> normalizer.normalize(request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                        .property("lot")
                                        .eligibleDividendsReceived(List.of(received))
                                        .build()))
                                .build())
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("propertysPartOfTheTrustsOwn");
        assertThat(normalizer.normalize(request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                        .property("lot2")
                                        .eligibleDividendsReceived(
                                                List.of(received.withAttributedBySubsection75Point2(Money.of(5))))
                                        .build()))
                                .build())
                        .build()))
                .isNotNull();
        var income = beneficiary(
                Money.of(601), paid(600).fromPropertyShare(Rate.ONE).fromTheLentOrTransferredPropertyShare(Rate.ONE));
        assertThatThrownBy(() -> normalizer.normalize(request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                        .property("lot3")
                                        .loan(splittingLoan(income))
                                        .build()))
                                .build())
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(
                        "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[0].deemedIncomeFromTheProperty");
    }

    /**
     * The beneficiary-income design's hand cases 1 to 9, worked from the Act before the engine ran: Alex's loan
     * interest-free (prescribed 4%) to split income (s. 56(4.1)(b)) on OpCo's shares, Alex resident unless said, the
     * trust's income from each payer all paid out unless said, Sam's payouts not split income unless said. D is given,
     * each case's (i), T (the trust's income from Alex's property, netted) and O (the other designated persons') stated
     * so that it follows from s. 74.3(1)(a): D = min((i), T x (i) / ((i) + O)).
     */
    @Test
    void aBeneficiarysIncomeIsTakenWholeOverItsPayouts() {
        // 1. Two payers: OpCo's $50,000 the loan's, HoldCo's $150,000 an outsider's gift's ($100,000 of it O's). Sam
        // $50,000 from each, all year in the period: (i) $100,000, T $50,000, D $25,000. I_L = I_R = $50,000 (none of
        // HoldCo's payout is Alex's property's), s. 74.1 $25,000.
        assertThat(samsCreditorsIncome(
                        List.of(lentOn(
                                OPCO,
                                50_000,
                                sam(
                                        ALL_YEAR,
                                        25_000,
                                        paid("2026-03-31", 50_000, OPCO),
                                        paid("2026-10-31", 50_000, HOLDCO)))),
                        payer(OPCO, 50_000),
                        payer(HOLDCO, 150_000)))
                .containsExactly(Money.of(25_000), Money.ZERO);

        // 2. The investments a payer: Alex's transferred holdings earn $50,000 of interest, Sam paid $50,000 out of
        // them and $50,000 out of OpCo; O $100,000: T $100,000, D $50,000. I_L $50,000, I_R $100,000: s. 74.1
        // $50,000 x $50,000 / $100,000 = $25,000.
        assertThat(samsCreditorsIncome(
                        List.of(
                                lentOn(
                                        OPCO,
                                        50_000,
                                        sam(
                                                ALL_YEAR,
                                                50_000,
                                                paid("2026-06-30", 50_000, OPCO),
                                                paid("2026-12-31", 50_000, INVESTMENTS))),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("lot")
                                        .payer(INVESTMENTS)
                                        .incomeFromProperty(interest(50_000))
                                        .build()),
                        payer(OPCO, 50_000),
                        payer(INVESTMENTS, 50_000)))
                .containsExactly(Money.of(25_000), Money.ZERO);

        // 3. Alex leaves Canada on July 1, Sam's period to June 30: P1 March 31, P2 September 30, $100 each from OpCo
        // (its $200 the loan's); O $200: T $200, (ii) $100 on the two alike, P1's $50 in the period, D $50. Only P1
        // in it: s. 74.1 $50, P1 $100 - $50; P2 none, Alex not resident.
        assertThat(samsCreditorsIncome(
                        List.of(lentOn(
                                OPCO,
                                200,
                                sam(
                                        until(6, 30),
                                        50,
                                        paid("2026-03-31", 100, OPCO),
                                        paid("2026-09-30", 100, OPCO).lenderResident(false)))),
                        payer(OPCO, 200)))
                .containsExactly(Money.of(50), Money.ZERO);

        // 4. Separated on April 1, still married: s. 74.1 would apply but for s. 74.5(3) all year, D $100; I_L = I_R =
        // $200, s. 74.1 $100, $50 a payout.
        assertThat(samsCreditorsIncome(
                        List.of(lentOn(
                                OPCO,
                                200,
                                sam(ALL_YEAR, 100, paid("2026-03-31", 100, OPCO), paid("2026-10-31", 100, OPCO)))),
                        payer(OPCO, 200)))
                .containsExactly(Money.of(50), Money.of(50));

        // 5. Divorced on September 1 (the period to August 31): D $50, P1's; s. 74.1 $50 of P1. P2, after it: not
        // dealing at arm's length (a question of fact, s. 251(1)(c)), all its $100; at arm's length, none.
        for (boolean related : List.of(true, false)) {
            assertThat(samsCreditorsIncome(
                            List.of(lentOn(
                                    OPCO,
                                    200,
                                    sam(
                                            until(8, 31),
                                            50,
                                            paid("2026-03-31", 100, OPCO),
                                            paid("2026-10-31", 100, OPCO).notDealingAtArmsLength(related)))),
                            payer(OPCO, 200)))
                    .containsExactly(Money.of(50), related ? Money.of(100) : Money.ZERO);
        }

        // 6. P1 $100 split income (TOSI), P2 $100: (i) $100 (s. 74.5(13)), O $300, T $200: D $50; I_L = I_R = $100.
        assertThat(samsCreditorsIncome(
                        List.of(lentOn(
                                OPCO,
                                200,
                                sam(
                                        ALL_YEAR,
                                        50,
                                        paid("2026-03-31", 100, OPCO).splitIncome(true),
                                        paid("2026-10-31", 100, OPCO)))),
                        payer(OPCO, 200)))
                .containsExactly(Money.ZERO, Money.of(50));

        // 7. A loss on the payer: the loan's $200; Alex's other loan at 1% (prescribed 4%, not to split) with $300 of
        // interest on its shares' $200 of dividends (-$100); an outsider's gift's $200; OpCo's $300 all Sam's, O nil.
        // T nets the loss, $100, D $100. Each property floored for the payout: I_L $300 x $200 / $300 = $200, I_R the
        // same; s. 74.1 $100, so Alex's $100 (unfloored, I_R $100 and none).
        assertThat(samsCreditorsIncome(
                        List.of(
                                lentOn(OPCO, 200, sam(ALL_YEAR, 100, paid("2026-12-31", 300, OPCO))),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("lot2")
                                        .payer(OPCO)
                                        .incomeFromProperty(PropertyIncome.builder()
                                                .eligibleDividends(Money.of(200))
                                                .carryingCharges(Money.of(300))
                                                .build())
                                        .loan(SpousalAttributionRequest.Loan.builder()
                                                .interestRate(Rate.of(new BigDecimal("0.01")))
                                                .prescribedRate(Rate.of(new BigDecimal("0.04")))
                                                .interestPaid(true)
                                                .build())
                                        .build()),
                        payer(OPCO, 300)))
                .containsExactly(Money.of(100));

        // 8. D past I_R: Sam's $100 out of OpCo, half the loan's ($50), half an outsider's gift's; Alex's gift on
        // HoldCo earns $1,000 an adult child is paid; O nil: T $1,050, D $100. I_L = I_R = $50: s. 74.1 at most $50,
        // none Alex's.
        assertThat(samsCreditorsIncome(
                        List.of(
                                lentOn(OPCO, 50, sam(ALL_YEAR, 100, paid("2026-12-31", 100, OPCO))),
                                SpousalAttributionRequest.Contributed.builder()
                                        .property("lot3")
                                        .payer(HOLDCO)
                                        .incomeFromProperty(interest(1_000))
                                        .build()),
                        payer(OPCO, 100),
                        payer(HOLDCO, 1_000)))
                .containsExactly(Money.ZERO);

        // 9. A tie at the cent: $1, $4 and $4 out of OpCo, all the loan's; O $4.50: T $9, D $6. s. 74.1 $6, the parts
        // $0.333..., $1.333... and $1.333..., $3.00 in all: floored $0.33, $1.33, $1.33, the cent left to the larger
        // weight, then the first listed.
        assertThat(samsCreditorsIncome(
                        List.of(lentOn(
                                OPCO,
                                9,
                                sam(
                                        ALL_YEAR,
                                        6,
                                        paid("2026-03-31", 1, OPCO),
                                        paid("2026-06-30", 4, OPCO),
                                        paid("2026-09-30", 4, OPCO)))),
                        payer(OPCO, 9)))
                .containsExactly(Money.of("0.33"), Money.of("1.34"), Money.of("1.33"));
    }

    /**
     * The design's hand cases 10 and 11: s. 74.3(1)(a)'s D is the recipient's income from Alex's property, so it falls
     * on their earnings by their income from it, each at most its amount.
     *
     * <p>10. Sam paid $50,000 out of OpCo on March 31 (the loan's shares, its whole $50,000) and $50,000 out of HoldCo
     * on October 31 (an outsider's gift's, its whole $150,000), divorced on September 1; O $100,000. (i) $100,000,
     * (ii) $50,000 x $100,000 / $200,000: D $25,000, all on March's, in the period: Alex's $25,000 (by amounts,
     * $12,500).
     *
     * <p>11. Sam paid $10 out of OpCo (all the loan's) and $990 out of HoldCo; O $1,000. (i) $1,000, (ii) $1,010 x
     * $1,000 / $2,000 = $505: $10 on OpCo's payout, the $495 past it on HoldCo's (its part nil, by amounts). Alex's
     * $505, Sam's $495, none negative.
     */
    @Test
    void section74Point3sIncomeFallsOnTheEarningsByTheirIncomeFromTheProperty() {
        var weighted = calculator.calculate(normalizer.normalize(request()
                .attributionPeriods(List.of(period(1, 1, 8, 31)))
                .earnings(List.of(
                        earned(3, 31, eligible(50_000)).withPayer(OPCO),
                        earned(10, 31, eligible(50_000)).withPayer(HOLDCO)))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(List.of(payer(OPCO, 50_000), payer(HOLDCO, 150_000)))
                        .lentOrTransferredProperty(List.of(lentFor(OPCO, 50_000)))
                        .otherDesignatedPersonsIncome(Money.of(100_000))
                        .build())
                .build()));
        assertThat(weighted.transferor().getEligibleDividends()).isEqualTo(Money.of(25_000));
        assertThat(weighted.recipient().getEligibleDividends()).isEqualTo(Money.of(75_000));

        var capped = calculator.calculate(normalizer.normalize(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(
                        earned(12, 31, eligible(10)).withPayer(OPCO),
                        earned(12, 31, eligible(990)).withPayer(HOLDCO)))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(List.of(payer(OPCO, 1_010), payer(HOLDCO, 990)))
                        .lentOrTransferredProperty(List.of(lentFor(OPCO, 1_010)))
                        .otherDesignatedPersonsIncome(Money.of(1_000))
                        .build())
                .build()));
        assertThat(capped.transferor().getEligibleDividends()).isEqualTo(Money.of(505));
        assertThat(capped.recipient().getEligibleDividends()).isEqualTo(Money.of(495));
    }

    /**
     * The recipient's carrying charges follow the income from the trust they're deducted from, out of their payer (s.
     * 74.1(1)'s income "from the property" is net of them). Sam paid $100 out of OpCo (all of it from Alex's property)
     * and $100 out of HoldCo (an outsider's gift's), $20 of charges on OpCo's and $50 on HoldCo's, each an earning of
     * its own; O nil. (i) $200, (ii) $100 x $200 / $200: D $100, all on OpCo's payout. OpCo's charges are Alex's at
     * $100 / $100, all $20; HoldCo's at nil, none (at D over (i), $35 would be).
     */
    @Test
    void chargesAloneFollowTheIncomeOutOfTheirPayer() {
        var response = calculator.calculate(normalizer.normalize(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(
                        earned(12, 31, eligible(100)).withPayer(OPCO),
                        earned(12, 31, eligible(100)).withPayer(HOLDCO),
                        earned(12, 31, charges(20)).withPayer(OPCO),
                        earned(12, 31, charges(50)).withPayer(HOLDCO)))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(List.of(payer(OPCO, 100), payer(HOLDCO, 100)))
                        .lentOrTransferredProperty(List.of(lentFor(OPCO, 100)))
                        .build())
                .build()));
        assertThat(response.transferor().getEligibleDividends()).isEqualTo(Money.of(100));
        assertThat(response.transferor().getCarryingCharges()).isEqualTo(Money.of(20));
        assertThat(response.recipient().getCarryingCharges()).isEqualTo(Money.of(50));
    }

    private static PropertyIncome charges(int amount) {
        return PropertyIncome.builder().carryingCharges(Money.of(amount)).build();
    }

    private static final String HOLDCO = "HoldCo";
    private static final String SAM = "Sam";
    private static final String INVESTMENTS = "Investments";
    private static final List<SpousalAttributionRequest.Period> ALL_YEAR = List.of(period(1, 1, 12, 31));

    private static List<SpousalAttributionRequest.Period> until(int month, int day) {
        return List.of(period(1, 1, month, day));
    }

    private static SpousalAttributionRequest.Payer payer(String name, int trustsIncomeFromTheHolding) {
        return SpousalAttributionRequest.Payer.builder()
                .payer(name)
                .trustsIncomeFromTheHolding(Money.of(trustsIncomeFromTheHolding))
                .build();
    }

    private static PropertyIncome eligible(int amount) {
        return PropertyIncome.builder().eligibleDividends(Money.of(amount)).build();
    }

    /** Alex's interest-free loan, not to split income: s. 74.3's alone. */
    private static SpousalAttributionRequest.Contributed lentFor(String payer, int dividends) {
        return SpousalAttributionRequest.Contributed.builder()
                .property("lot")
                .payer(payer)
                .incomeFromProperty(eligible(dividends))
                .loan(SpousalAttributionRequest.Loan.builder()
                        .interestRate(Rate.ZERO)
                        .prescribedRate(Rate.of(new BigDecimal("0.04")))
                        .build())
                .build();
    }

    /** Alex's interest-free loan to split income on the payer's shares, which pay the trust these dividends. */
    private static SpousalAttributionRequest.Contributed lentOn(
            String payer, int dividends, SpousalAttributionRequest.BeneficiaryIncome... beneficiaries) {
        return SpousalAttributionRequest.Contributed.builder()
                .property("lot")
                .payer(payer)
                .incomeFromProperty(eligible(dividends))
                .loan(SpousalAttributionRequest.Loan.builder()
                        .interestRate(Rate.ZERO)
                        .prescribedRate(Rate.of(new BigDecimal("0.04")))
                        .mainReasons(true)
                        .beneficiariesIncome(List.of(beneficiaries))
                        .build())
                .build();
    }

    private static SpousalAttributionRequest.BeneficiaryIncome sam(
            List<SpousalAttributionRequest.Period> periods,
            int deemed,
            SpousalAttributionRequest.Payout.PayoutBuilder... payouts) {
        var builtPayouts = new ArrayList<SpousalAttributionRequest.Payout>(payouts.length);
        for (int k = 0; k < payouts.length; k++) {
            builtPayouts.add(payouts[k].payout(payout(k)).build());
        }
        return SpousalAttributionRequest.BeneficiaryIncome.builder()
                .beneficiary(SAM)
                .attributionPeriods(periods)
                .deemedIncomeFromTheProperty(Money.of(deemed))
                .payouts(builtPayouts)
                .build();
    }

    private static SpousalAttributionRequest.Payout.PayoutBuilder paid(String date, int amount, String payer) {
        return SpousalAttributionRequest.Payout.builder()
                .date(LocalDate.parse(date))
                .amount(Money.of(amount))
                .payer(payer)
                .lenderResident(true);
    }

    /** Sam's parts, the first property's first beneficiary's, the trust keyed to these payers. */
    private List<Money> samsCreditorsIncome(
            List<SpousalAttributionRequest.Contributed> property, SpousalAttributionRequest.Payer... payers) {
        var named = new java.util.ArrayList<SpousalAttributionRequest.Contributed>();
        for (int i = 0; i < property.size(); i++) {
            named.add(property.get(i).withProperty("lot" + i));
        }
        return samsParts(calculator.calculate(normalizer.normalize(request()
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .payers(List.of(payers))
                        .lentOrTransferredProperty(named)
                        .build())
                .build())));
    }

    /**
     * The design's hand case 13: a trust keys every source or none. Refused, each on its path: a payer named twice; with
     * payers, a property, an earning or a payout naming none, or one not among them; without them, a payout giving no
     * shares, or anything naming a payer; a dividend received of another payer than its property's; one share of the
     * two; D past the payouts outside split income in the periods; a payout in the periods with Alex not resident or
     * at arm's length; D given with the part s. 74.1 applies to; a beneficiary named twice; a payout named twice.
     */
    @Test
    void aTrustKeysEverySourceOrNone() {
        var onOpCo =
                SpousalAttributionRequest.Contributed.builder().property("lot").payer(OPCO);
        var cases = new ArrayList<Map.Entry<String, SpousalAttributionRequest>>();
        BiConsumer<String, SpousalAttributionRequest> refused = (path, request) -> cases.add(Map.entry(path, request));
        refused.accept(
                "trust.payers[1].payer",
                request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .payers(List.of(opCo(100), opCo(50)))
                                .build())
                        .build());
        refused.accept(
                "trust.lentOrTransferredProperty[0].payer",
                request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .payers(List.of(opCo(100)))
                                .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                        .property("lot2")
                                        .build()))
                                .build())
                        .build());
        refused.accept(
                "earnings[0].payer",
                request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .payers(List.of(opCo(100)))
                                .build())
                        .earnings(List.of(earned(3, 31, interest(100)).withPayer("HoldCo")))
                        .build());
        refused.accept(
                "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[0].payouts[0].payer",
                lent(true, onOpCo, beneficiary(Money.ZERO, paid(100))));
        refused.accept(
                "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[0].payouts[0].fromPropertyShare",
                lent(
                        false,
                        SpousalAttributionRequest.Contributed.builder().property("lot3"),
                        beneficiary(Money.ZERO, paid(100))));
        refused.accept(
                "trust.lentOrTransferredProperty[0].payer",
                lent(
                        false,
                        onOpCo,
                        beneficiary(
                                Money.ZERO,
                                paid(100)
                                        .fromPropertyShare(Rate.ONE)
                                        .fromTheLentOrTransferredPropertyShare(Rate.ONE))));
        refused.accept(
                "trust.lentOrTransferredProperty[0].eligibleDividendsReceived[0].payer",
                lent(
                        true,
                        SpousalAttributionRequest.Contributed.builder()
                                .property("lot4")
                                .payer(OPCO)
                                .eligibleDividendsReceived(List.of(SpousalAttributionRequest.DividendReceived.builder()
                                        .actualAmount(Money.of(10))
                                        .holding(SpousalAttributionRequest.Holding.builder()
                                                .parts(Map.of("c0", new BigDecimal("1")))
                                                .propertysParts(List.of("c0"))
                                                .build())
                                        .payer("HoldCo")
                                        .build())),
                        beneficiary(Money.ZERO, paid(100).payer(OPCO))));
        refused.accept(
                "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[0].payouts[0].fromPropertyShare",
                lent(true, onOpCo, beneficiary(Money.ZERO, paid(100).payer(OPCO).fromPropertyShare(Rate.ONE))));
        refused.accept(
                "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[0].deemedIncomeFromTheProperty",
                lent(true, onOpCo, beneficiary(Money.of(101), paid(100).payer(OPCO))));
        refused.accept(
                "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[0].payouts[0].lenderResident",
                lent(
                        true,
                        onOpCo,
                        beneficiary(Money.of(50), paid(100).payer(OPCO).lenderResident(false))));
        refused.accept(
                "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[0].payouts[0].notDealingAtArmsLength",
                lent(
                        true,
                        onOpCo,
                        beneficiary(Money.of(50), paid(100).payer(OPCO).notDealingAtArmsLength(false))));
        refused.accept(
                "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[0].deemedIncomeFromTheProperty",
                lent(
                        true,
                        onOpCo,
                        beneficiary(Money.of(50), paid(100).payer(OPCO))
                                .withAttributedBySection74Point1(Money.of(10))));
        refused.accept(
                "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[1].beneficiary",
                request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .payers(List.of(opCo(100)))
                                .lentOrTransferredProperty(List.of(lentOn(
                                        OPCO,
                                        100,
                                        beneficiary(Money.ZERO, paid(50).payer(OPCO)),
                                        beneficiary(Money.ZERO, paid(50).payer(OPCO)))))
                                .build())
                        .build());
        var twice = beneficiary(Money.ZERO, paid(50).payer(OPCO), paid(50).payer(OPCO));
        refused.accept(
                "trust.lentOrTransferredProperty[0].loan.beneficiariesIncome[0].payouts[1].payout",
                request()
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .payers(List.of(opCo(100)))
                                .lentOrTransferredProperty(List.of(lentOn(
                                        OPCO,
                                        100,
                                        twice.withPayouts(twice.getPayouts().stream()
                                                .map(k -> k.withPayout("OpCo's"))
                                                .toList()))))
                                .build())
                        .build());
        cases.forEach(c -> assertThatThrownBy(() -> normalizer.normalize(c.getValue()))
                .as(c.getKey())
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(c.getKey()));
        assertThat(normalizer.normalize(
                        lent(true, onOpCo, beneficiary(Money.of(100), paid(100).payer(OPCO)))))
                .isNotNull();
    }

    /** A trust keyed to OpCo (or not) with a loan to split income on this property and this beneficiary. */
    private static SpousalAttributionRequest lent(
            boolean keyed,
            SpousalAttributionRequest.Contributed.ContributedBuilder property,
            SpousalAttributionRequest.BeneficiaryIncome beneficiary) {
        var trust = SpousalAttributionRequest.ThroughTrust.builder()
                .lentOrTransferredProperty(
                        List.of(property.loan(splittingLoan(beneficiary)).build()));
        if (keyed) {
            trust.payers(List.of(opCo(100)));
        }
        return request().trust(trust.build()).build();
    }

    private static PropertyIncome trust() {
        return PropertyIncome.builder().trustCapitalGains(Money.of(700)).build();
    }

    /**
     * Alex abroad from March 1 to June 30, back from July 1: attribution resumes. s. 74.2(1)(a)(i)'s "the period ...
     * throughout which the individual is resident in Canada and the recipient is the individual's spouse" is again one
     * from the return, and s. 74.1(1)'s "the period in the year throughout which" is the year's own. February's 1,000
     * gain and September's 3,000 are Alex's, May's 2,000 Sam's; May's 600 of interest Sam's, October's 400 Alex's.
     */
    @Test
    void attributionResumesWhenTheTransferorReturns() {
        var response = calculator.calculate(request()
                .attributionPeriods(List.of(period(1, 1, 2, 28), period(7, 1, 12, 31)))
                .earnings(List.of(
                        earned(2, 1, shares(1_000)),
                        earned(5, 1, shares(2_000)),
                        earned(9, 1, shares(3_000)),
                        earned(5, 31, interest(600)),
                        earned(10, 31, interest(400))))
                .build());

        assertThat(response.transferor().getSharesGainOrLoss()).isEqualTo(Money.of(4_000));
        assertThat(response.recipient().getSharesGainOrLoss()).isEqualTo(Money.of(2_000));
        assertThat(response.gainOverLosses()).isEqualTo(Money.of(4_000));
        assertThat(response.transferor().getInterestAndInvestmentIncome()).isEqualTo(Money.of(400));
        assertThat(response.recipient().getInterestAndInvestmentIncome()).isEqualTo(Money.of(600));
    }

    @Test
    void datesOutsideTheYearOrPeriodsOverlappingAreRefused() {
        assertThatThrownBy(() -> normalizer.normalize(request()
                        .attributionPeriods(List.of(period(1, 1, 6, 30), period(6, 15, 12, 31)))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> normalizer.normalize(request()
                        .earnings(List.of(SpousalAttributionRequest.Earned.builder()
                                .date(LocalDate.parse("2027-01-01"))
                                .amounts(interest(1))
                                .build()))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
    }

    /** A year before the first stored tables is refused where the trust's income reads them (the kept's gross-up). */
    @Test
    void aYearBeforeTheTablesIsRefusedWhereTheyAreRead() {
        var kept = SpousalAttributionRequest.ThroughTrust.builder()
                .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                        .property("lot")
                        .incomeFromProperty(PropertyIncome.builder()
                                .nonEligibleDividends(Money.of(1_000))
                                .build())
                        .nonEligibleDividendsNotDesignated(Money.of(400))
                        .build()))
                .build();
        assertThatThrownBy(() -> normalizer.normalize(SpousalAttributionRequest.builder()
                        .year(Year.of(2024))
                        .trust(kept)
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("year");
        assertThat(normalizer.normalize(
                        SpousalAttributionRequest.builder().year(Year.of(2024)).build()))
                .isNotNull();
        assertThatThrownBy(() -> normalizer.normalize(request()
                        .trust(kept.withLentOrTransferredProperty(List.of(kept.getLentOrTransferredProperty()
                                .getFirst()
                                .withNonEligibleDividendsNotDesignated(Money.of(1_001)))))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
    }

    /**
     * Direct prescribed-rate loan to a spouse (ITA s. 74.5(2)): neither s. 74.1(1) income/deductions nor s. 74.2(1)
     * capital gains/losses attribute when charged at least the lesser of the prescribed rate and arm's-length rate and
     * all years' interest is paid within 30 days after each year-end; failing the rate or missing interest triggers full
     * attribution. Through a trust, a direct loan on an earning is rejected by validation.
     */
    @Test
    void directPrescribedRateLoanExemptsBothIncomeAndGainsWhenPaidAndAtRate() {
        var qualifying = SpousalAttributionRequest.DirectLoan.builder()
                .interestRate(Rate.of(new BigDecimal("0.03")))
                .prescribedRate(Rate.of(new BigDecimal("0.03")))
                .interestPaid(true)
                .build();
        var atArmsLength = SpousalAttributionRequest.DirectLoan.builder()
                .interestRate(Rate.of(new BigDecimal("0.02")))
                .prescribedRate(Rate.of(new BigDecimal("0.05")))
                .armsLengthRate(Rate.of(new BigDecimal("0.02")))
                .interestPaid(true)
                .build();
        var belowPrescribed = qualifying.withInterestRate(Rate.of(new BigDecimal("0.02")));
        var missedInterest = qualifying.withInterestPaid(false);

        var earnedIncomeAndGains = PropertyIncome.builder()
                .interestAndInvestmentIncome(Money.of(1_200))
                .carryingCharges(Money.of(300))
                .sharesGainOrLoss(Money.of(4_000))
                .build();

        var exempt = calculator.calculate(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(earned(12, 31, earnedIncomeAndGains).withLoan(qualifying)))
                .build());
        assertThat(exempt.transferor()).isEqualTo(PropertyIncome.NONE);
        assertThat(exempt.gainOverLosses()).isEqualTo(Money.ZERO);
        assertThat(exempt.recipient()).isEqualTo(earnedIncomeAndGains);

        var armsLengthExempt = calculator.calculate(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(earned(12, 31, earnedIncomeAndGains).withLoan(atArmsLength)))
                .build());
        assertThat(armsLengthExempt.transferor()).isEqualTo(PropertyIncome.NONE);
        assertThat(armsLengthExempt.recipient()).isEqualTo(earnedIncomeAndGains);

        var lowRateAttributed = calculator.calculate(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(earned(12, 31, earnedIncomeAndGains).withLoan(belowPrescribed)))
                .build());
        assertThat(lowRateAttributed.transferor()).isEqualTo(earnedIncomeAndGains);
        assertThat(lowRateAttributed.gainOverLosses()).isEqualTo(Money.of(4_000));
        assertThat(lowRateAttributed.recipient()).isEqualTo(PropertyIncome.NONE);

        var missedAttributed = calculator.calculate(request()
                .attributionPeriods(List.of(period(1, 1, 12, 31)))
                .earnings(List.of(earned(12, 31, earnedIncomeAndGains).withLoan(missedInterest)))
                .build());
        assertThat(missedAttributed.transferor()).isEqualTo(earnedIncomeAndGains);
        assertThat(missedAttributed.gainOverLosses()).isEqualTo(Money.of(4_000));
        assertThat(missedAttributed.recipient()).isEqualTo(PropertyIncome.NONE);

        assertThatThrownBy(() -> normalizer.normalize(request()
                        .earnings(List.of(earned(12, 31, interest(100)).withLoan(qualifying)))
                        .trust(SpousalAttributionRequest.ThroughTrust.builder()
                                .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                        .property("gift")
                                        .build()))
                                .build())
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("loan");
    }

    private static SpousalAttributionRequest.Loan splittingLoan(SpousalAttributionRequest.BeneficiaryIncome income) {
        return SpousalAttributionRequest.Loan.builder()
                .interestRate(Rate.ZERO)
                .prescribedRate(Rate.of(new BigDecimal("0.03")))
                .mainReasons(true)
                .beneficiariesIncome(List.of(income))
                .build();
    }

    private static final String OPCO = "OpCo";

    private static SpousalAttributionRequest.Payer opCo(int trustsIncomeFromTheHolding) {
        return SpousalAttributionRequest.Payer.builder()
                .payer(OPCO)
                .trustsIncomeFromTheHolding(Money.of(trustsIncomeFromTheHolding))
                .build();
    }

    /** A beneficiary s. 74.1 reaches all year (none where D is nil), D given. */
    private static SpousalAttributionRequest.BeneficiaryIncome beneficiary(
            Money deemed, SpousalAttributionRequest.Payout.PayoutBuilder... payouts) {
        var builtPayouts = new ArrayList<SpousalAttributionRequest.Payout>(payouts.length);
        for (int k = 0; k < payouts.length; k++) {
            builtPayouts.add(payouts[k].payout(payout(k)).build());
        }
        var income = SpousalAttributionRequest.BeneficiaryIncome.builder()
                .beneficiary(SAM)
                .deemedIncomeFromTheProperty(deemed)
                .payouts(builtPayouts);
        if (deemed.isPositive()) {
            income.attributionPeriods(List.of(period(1, 1, 12, 31)));
        }
        return income.build();
    }

    /** Paid at the year's end, Alex resident. */
    private static SpousalAttributionRequest.Payout.PayoutBuilder paid(int amount) {
        return SpousalAttributionRequest.Payout.builder()
                .date(YEAR.atDay(YEAR.length()))
                .amount(Money.of(amount))
                .lenderResident(true);
    }

    private static SpousalAttributionRequest.SpousalAttributionRequestBuilder request() {
        return SpousalAttributionRequest.builder().year(YEAR);
    }

    private static SpousalAttributionRequest.Period period(int fromMonth, int fromDay, int toMonth, int toDay) {
        return SpousalAttributionRequest.Period.builder()
                .startDate(LocalDate.of(2026, fromMonth, fromDay))
                .endDate(LocalDate.of(2026, toMonth, toDay))
                .build();
    }

    private static SpousalAttributionRequest.Earned earned(int month, int day, PropertyIncome amounts) {
        return SpousalAttributionRequest.Earned.builder()
                .date(LocalDate.of(2026, month, day))
                .amounts(amounts)
                .build();
    }

    private static PropertyIncome interest(int amount) {
        return PropertyIncome.builder()
                .interestAndInvestmentIncome(Money.of(amount))
                .build();
    }

    private static PropertyIncome shares(int amount) {
        return PropertyIncome.builder().sharesGainOrLoss(Money.of(amount)).build();
    }

    /**
     * s. 74.5(2): Sam borrows from Alex at 3%, the prescribed rate 5% when it was made: excepted only where parties at
     * arm's length would have agreed 3% or less, and every year's interest paid in time.
     */
    @Test
    void aLoanIsExceptedAtTheLesserRateWithItsInterestPaid() {
        var loan = SpousalAttributionRequest.DirectLoan.builder()
                .interestRate(Rate.of(new BigDecimal("0.03")))
                .prescribedRate(Rate.of(new BigDecimal("0.05")))
                .interestPaid(true);
        assertThat(calculator.excepted(loan.build())).isFalse();
        assertThat(calculator.excepted(
                        loan.armsLengthRate(Rate.of(new BigDecimal("0.03"))).build()))
                .isTrue();
        assertThat(calculator.excepted(loan.armsLengthRate(Rate.of(new BigDecimal("0.03")))
                        .interestPaid(false)
                        .build()))
                .isFalse();
    }

    /**
     * s. 20(1)(c)(i): the year's interest 1,000, 600 of it on the money invested. Paid in full, 600 is deductible; 500
     * paid, half the year's, deducts half the 600: 300; nothing paid, nothing.
     */
    @Test
    void theInterestDeductibleIsOnTheMoneyUsedToEarnIncome() {
        assertThat(calculator.deductibleInterest(Money.of(1_000), Money.of(1_000), Money.of(600)))
                .isEqualTo(Money.of(600));
        assertThat(calculator.deductibleInterest(Money.of(500), Money.of(1_000), Money.of(600)))
                .isEqualTo(Money.of(300));
        assertThat(calculator.deductibleInterest(Money.ZERO, Money.of(1_000), Money.of(600)))
                .isEqualTo(Money.ZERO);
    }

    @Test
    void propertyIncomeSharedAmongHandlesZeroSingleMultiAndInvalidWeights() {
        var zeroWeights = Map.of("a", BigDecimal.ZERO, "b", BigDecimal.ZERO);
        var equalWeights = Map.of("a", BigDecimal.ONE, "b", BigDecimal.ONE);
        var singleWeight = Map.of("a", BigDecimal.TEN);
        var negativeWeights = Map.of("a", BigDecimal.ONE, "b", BigDecimal.valueOf(-1));

        assertThat(PropertyIncome.NONE.sharedAmong(zeroWeights))
                .containsExactlyInAnyOrderEntriesOf(Map.of("a", PropertyIncome.NONE, "b", PropertyIncome.NONE));
        assertThat(PropertyIncome.NONE.sharedAmong(equalWeights))
                .containsExactlyInAnyOrderEntriesOf(Map.of("a", PropertyIncome.NONE, "b", PropertyIncome.NONE));

        var partial = PropertyIncome.builder()
                .interestAndInvestmentIncome(Money.of(100))
                .sharesGainOrLoss(Money.of(50))
                .build();
        assertThat(partial.sharedAmong(singleWeight)).containsExactlyInAnyOrderEntriesOf(Map.of("a", partial));
        assertThat(partial.sharedAmong(equalWeights))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "a",
                        PropertyIncome.builder()
                                .interestAndInvestmentIncome(Money.of(50))
                                .sharesGainOrLoss(Money.of(25))
                                .build(),
                        "b",
                        PropertyIncome.builder()
                                .interestAndInvestmentIncome(Money.of(50))
                                .sharesGainOrLoss(Money.of(25))
                                .build()));

        var allLines = PropertyIncome.builder()
                .interestAndInvestmentIncome(Money.of(10))
                .eligibleDividends(Money.of(20))
                .nonEligibleDividends(Money.of(30))
                .foreignNonBusinessIncome(Money.of(40))
                .foreignNonBusinessTaxPaid(Money.of(6))
                .carryingCharges(Money.of(8))
                .sharesGainOrLoss(Money.of(100))
                .bondsGainOrLoss(Money.of(-20))
                .trustCapitalGains(Money.of(12))
                .build();
        var splitAll = allLines.sharedAmong(equalWeights);
        assertThat(splitAll.get("a").plus(splitAll.get("b"))).isEqualTo(allLines);

        assertThatThrownBy(() -> partial.sharedAmong(negativeWeights)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PropertyIncome.NONE.sharedAmong(negativeWeights))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> partial.sharedAmong(zeroWeights)).isInstanceOf(IllegalArgumentException.class);
    }
}
