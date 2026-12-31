package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.personal.registered.RrspTestUtils.employment;
import static com.jagsits.financial.personal.registered.RrspTestUtils.excesses;
import static com.jagsits.financial.personal.registered.RrspTestUtils.groupPlan;
import static com.jagsits.financial.personal.registered.RrspTestUtils.paid;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.registered.RrspCalculator.RrspResponse;
import com.jagsits.financial.personal.registered.RrspRequest.Contribution;
import com.jagsits.financial.personal.registered.RrspRequest.EarnedIncome;
import com.jagsits.financial.personal.registered.RrspRequest.HomeBuyersPlan;
import com.jagsits.financial.personal.registered.RrspRequest.HomeBuyersPlanWithdrawal;
import com.jagsits.financial.personal.registered.RrspRequest.LifelongLearningPlan;
import com.jagsits.financial.personal.registered.RrspRequest.LifelongLearningPlanWithdrawal;
import com.jagsits.financial.personal.registered.RrspRequest.OrdinaryWithdrawal;
import com.jagsits.financial.personal.registered.RrspRequest.Payment;
import com.jagsits.financial.personal.registered.RrspRequest.ReportedContribution;
import com.jagsits.financial.personal.registered.RrspRequest.Rrif;
import com.jagsits.financial.personal.registered.RrspRequest.RrifPayment;
import com.jagsits.financial.personal.registered.RrspRequest.SpousalPlans;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The RRSP calculator's year, each case worked from the Act before the engine ran (s. 146(1), (5), (8.3) to (8.7),
 * 146.3(5.1), 204.1(2.1), 204.2; Reg. 103(4), (6)(d.1)), without Spring ({@link RrspTestUtils}). Alex, born April 2,
 * 1985, in 2026 unless a case says otherwise: 18 well before the year, so C of s. 204.2(1.1) is $2,000. The RRSP dollar
 * limit is $33,810 for 2026 and $35,390 for 2027; a lump sum is withheld on at 10% to $5,000, 20% to $15,000 and 30%
 * past it, federal and Ontario's together.
 */
class RrspCalculatorTest implements WithAssertions {

    private static RrspRequest.RrspRequestBuilder alex() {
        return RrspRequest.builder().year(Year.of(2026)).birthDate(LocalDate.parse("1985-04-02"));
    }

    private static OrdinaryWithdrawal withdrawn(String date, String amount, boolean spousal) {
        return OrdinaryWithdrawal.builder()
                .date(LocalDate.parse(date))
                .amount(Money.of(amount))
                .spousal(spousal)
                .build();
    }

    private static Payment received(String date, String amount) {
        return Payment.builder()
                .date(LocalDate.parse(date))
                .amount(Money.of(amount))
                .build();
    }

    private static RrifPayment fundPaid(String date, String amount, boolean spousal) {
        return RrifPayment.builder()
                .date(LocalDate.parse(date))
                .amount(Money.of(amount))
                .spousal(spousal)
                .build();
    }

    private static DatePeriod period(String from, String to) {
        return DatePeriod.builder()
                .from(LocalDate.parse(from))
                .to(LocalDate.parse(to))
                .build();
    }

    private static RrspResponse calculate(RrspRequest.RrspRequestBuilder request) {
        return RrspTestUtils.calculate(request.build());
    }

    /**
     * B = min($33,810, 18% × $100,000) − $5,000 = $13,000; the limit A + B + R − C = $4,000 + $13,000 + $1,000 − $500 =
     * $17,500. Available: $10,000 paid in the year, $3,000 in the 60 days after and $2,000 carried in, $15,000, all
     * within the limit, so all deducted. The unused room is A + B + R − (C + D) = $18,000 − ($500 + $15,000) = $2,500.
     * Next year: B = min($35,390, 18% × $250,000) − $10,000 = $25,390, the limit $2,500 + $25,390 = $27,890.
     */
    @Test
    void theDeductionLimitTheDeductionAndNextYearsLimit() {
        var response = calculate(alex().unusedRoom(Money.of(4_000))
                .lastYearEarnedIncome(employment(100_000))
                .lastYearPensionAdjustment(Money.of(5_000))
                .pensionAdjustmentReversal(Money.of(1_000))
                .netPastServicePensionAdjustment(Money.of(500))
                .unusedContributions(Money.of(2_000))
                .contributions(List.of(paid("2026-03-15", "10000")))
                .contributionsAfterYear(List.of(paid("2027-02-10", "3000")))
                .earnedIncome(employment(250_000))
                .pensionAdjustment(Money.of(10_000)));

        var limit = response.deductionLimit();
        assertThat(limit.lastYearEarnedIncome()).isEqualTo(Money.of(100_000));
        assertThat(limit.dollarLimit()).isEqualTo(Money.of(33_810));
        assertThat(limit.newRoom()).isEqualTo(Money.of(13_000));
        assertThat(limit.limit()).isEqualTo(Money.of(17_500));
        assertThat(limit.availableContributionRoom()).isEqualTo(Money.of(15_500));
        // A + R − C less the contributions carried in: $4,000 + $1,000 − $500 − $2,000.
        assertThat(limit.openingRoom()).isEqualTo(Money.of(2_500));
        var deduction = response.deduction();
        assertThat(deduction.withdrawnWithin90Days()).isEqualTo(Money.ZERO);
        assertThat(deduction.repayments()).isEqualTo(Money.ZERO);
        assertThat(deduction.contributionsAvailable()).isEqualTo(Money.of(15_000));
        assertThat(deduction.deductible()).isEqualTo(Money.of(15_000));
        assertThat(deduction.deduction()).isEqualTo(Money.of(15_000));
        assertThat(deduction.carriedForward()).isEqualTo(Money.ZERO);
        assertThat(deduction.unusedRoom()).isEqualTo(Money.of(2_500));
        var next = response.nextYearDeductionLimit();
        assertThat(next.lastYearEarnedIncome()).isEqualTo(Money.of(250_000));
        assertThat(next.dollarLimit()).isEqualTo(Money.of(35_390));
        assertThat(next.newRoom()).isEqualTo(Money.of(25_390));
        assertThat(next.limit()).isEqualTo(Money.of(27_890));
        assertThat(next.availableContributionRoom()).isEqualTo(Money.of(27_890));
        assertThat(next.openingRoom()).isEqualTo(Money.of(2_500));
        // H + I: $2,000 carried in and March's $10,000, within A + B + R + C = $4,000 + $13,000 + $1,000 + $2,000.
        assertThat(response.excess().months().get(2).undeductedPremiums()).isEqualTo(Money.of(12_000));
        assertThat(response.excess().months().get(2).allowed()).isEqualTo(Money.of(20_000));
        assertThat(response.excess().tax()).isEqualTo(Money.ZERO);
        // The $15,000 deducted is more than the year's end's $12,000 (the rest was paid after it): nil, not below.
        assertThat(response.excess().undeductedPremiumsCarriedForward()).isEqualTo(Money.ZERO);
        assertThat(response.year()).isEqualTo(Year.of(2026));
        assertThat(response.withdrawals()).isEmpty();
        assertThat(response.rrifs()).isEmpty();
        assertThat(response.homeBuyersPlan()).isNull();
        assertThat(response.lifelongLearningPlan()).isNull();
    }

    /** 18% × $300,000 = $54,000 is past the $33,810 dollar limit; a pension adjustment past it leaves no new room. */
    @Test
    void theDollarLimitCapsTheNewRoomAndAPensionAdjustmentPastItLeavesNone() {
        var capped = calculate(alex().lastYearEarnedIncome(employment(300_000)));
        assertThat(capped.deductionLimit().newRoom()).isEqualTo(Money.of(33_810));
        assertThat(capped.deductionLimit().limit()).isEqualTo(Money.of(33_810));

        var none =
                calculate(alex().lastYearEarnedIncome(employment(300_000)).lastYearPensionAdjustment(Money.of(40_000)));
        assertThat(none.deductionLimit().newRoom()).isEqualTo(Money.ZERO);
        assertThat(none.deductionLimit().limit()).isEqualTo(Money.ZERO);
    }

    /** 18% × $25.25 = $4.545, written $4.55 (half up; half even would write $4.54). */
    @Test
    void theNewRoomIsWrittenAtTheCentHalfUp() {
        var response = calculate(alex().lastYearEarnedIncome(
                        EarnedIncome.builder().employment(Money.of("25.25")).build()));

        assertThat(response.deductionLimit().newRoom()).isEqualTo(Money.of("4.55"));
    }

    /**
     * s. 146(1) "earned income": $50,000 + $10,000 + $5,000 + $2,000 + $3,000 less the losses and support paid,
     * $4,000 + $1,000 + $6,000, is $59,000; 18% is $10,620. Losses past the income leave nil, not a negative.
     */
    @Test
    void earnedIncomeAddsItsParagraphsAndTakesOffItsLosses() {
        var response = calculate(alex().lastYearEarnedIncome(EarnedIncome.builder()
                .employment(Money.of(50_000))
                .business(Money.of(10_000))
                .rentalAndRoyalties(Money.of(5_000))
                .supportAndOther(Money.of(2_000))
                .cppDisability(Money.of(3_000))
                .businessLoss(Money.of(4_000))
                .rentalLoss(Money.of(1_000))
                .supportPaid(Money.of(6_000))
                .build()));
        assertThat(response.deductionLimit().lastYearEarnedIncome()).isEqualTo(Money.of(59_000));
        assertThat(response.deductionLimit().newRoom()).isEqualTo(Money.of(10_620));

        var lost = calculate(alex().lastYearEarnedIncome(EarnedIncome.builder()
                .employment(Money.of(1_000))
                .businessLoss(Money.of(5_000))
                .build()));
        assertThat(lost.deductionLimit().lastYearEarnedIncome()).isEqualTo(Money.ZERO);
        assertThat(lost.deductionLimit().newRoom()).isEqualTo(Money.ZERO);
    }

    /**
     * Unused room of −$10,000 with B = 18% × $20,000 = $3,600: the limit's formula gives −$6,400, nil by s. 257, so
     * nothing of the $1,000 paid is deductible; the unused room keeps its sign, −$6,400 ("which can be positive or
     * negative"). For the 1% tax (b) is A + B + R + C = −$10,000 + $3,600 + $2,000 = −$4,400, nil by s. 257, so the
     * $1,000 is all excess from March: ten months, $10,000, $100.
     */
    @Test
    void aLimitBelowNilIsNilWhileTheUnusedRoomKeepsItsSign() {
        var response = calculate(alex().unusedRoom(Money.of(-10_000))
                .lastYearEarnedIncome(employment(20_000))
                .contributions(List.of(paid("2026-03-10", "1000"))));

        var limit = response.deductionLimit();
        assertThat(limit.newRoom()).isEqualTo(Money.of(3_600));
        assertThat(limit.limit()).isEqualTo(Money.ZERO);
        assertThat(limit.availableContributionRoom()).isEqualTo(Money.ZERO);
        assertThat(limit.openingRoom()).isEqualTo(Money.of(-10_000));
        assertThat(response.deduction().deductible()).isEqualTo(Money.ZERO);
        assertThat(response.deduction().deduction()).isEqualTo(Money.ZERO);
        assertThat(response.deduction().carriedForward()).isEqualTo(Money.of(1_000));
        assertThat(response.deduction().unusedRoom()).isEqualTo(Money.of(-6_400));
        var march = response.excess().months().get(2);
        assertThat(march.allowed()).isEqualTo(Money.of(-4_400));
        assertThat(march.excess()).isEqualTo(Money.of(1_000));
        assertThat(march.tax()).isEqualTo(Money.of(10));
        assertThat(response.excess().subjectToTax()).isEqualTo(Money.of(10_000));
        assertThat(response.excess().tax()).isEqualTo(Money.of(100));
        var next = response.nextYearDeductionLimit();
        assertThat(next.limit()).isEqualTo(Money.ZERO);
        assertThat(next.availableContributionRoom()).isEqualTo(Money.of(-1_000));
        assertThat(next.openingRoom()).isEqualTo(Money.of(-7_400));
    }

    /**
     * s. 146(5): "such amount as the taxpayer claims not exceeding the lesser of" the premiums and the limit. With
     * $20,000 of room and $15,000 paid: all of it unclaimed or claimed past it, $4,000 where $4,000 is claimed (the
     * unused room $16,000, $11,000 carried forward), none where none is. With $25,000 paid the limit's $20,000.
     */
    @Test
    void theDeductionIsTheClaimWithinThePremiumsAndTheLimit() {
        var year = alex().unusedRoom(Money.of(20_000)).contributions(List.of(paid("2026-06-01", "15000")));

        assertThat(calculate(year).deduction().deduction()).isEqualTo(Money.of(15_000));
        assertThat(calculate(year.deduction(Money.of(99_999))).deduction().deduction())
                .isEqualTo(Money.of(15_000));
        var claimed = calculate(year.deduction(Money.of(4_000))).deduction();
        assertThat(claimed.deductible()).isEqualTo(Money.of(15_000));
        assertThat(claimed.deduction()).isEqualTo(Money.of(4_000));
        assertThat(claimed.carriedForward()).isEqualTo(Money.of(11_000));
        assertThat(claimed.unusedRoom()).isEqualTo(Money.of(16_000));
        var none = calculate(year.deduction(Money.ZERO)).deduction();
        assertThat(none.deduction()).isEqualTo(Money.ZERO);
        assertThat(none.carriedForward()).isEqualTo(Money.of(15_000));
        assertThat(none.unusedRoom()).isEqualTo(Money.of(20_000));

        var past = calculate(alex().unusedRoom(Money.of(20_000)).contributions(List.of(paid("2026-06-01", "25000"))))
                .deduction();
        assertThat(past.deductible()).isEqualTo(Money.of(20_000));
        assertThat(past.deduction()).isEqualTo(Money.of(20_000));
        assertThat(past.carriedForward()).isEqualTo(Money.of(5_000));
        assertThat(past.unusedRoom()).isEqualTo(Money.ZERO);
    }

    /**
     * s. 146(5)(b): the limit less the employer's PRPP contributions, $17,500 − $5,000 = $12,500 of the $15,000 paid;
     * the unused room $17,500 − ($12,500 + $5,000) = nil (D(i), (iii)). The employer's contribution is in the
     * undeducted premiums from May (s. 204.2(1.2) I(c)): $20,000 against $17,500 + $2,000, $500 over for eight
     * months, $40; and out of them at the year's end with the deduction (H(b)): $20,000 − $12,500 − $5,000.
     */
    @Test
    void anEmployersPrppContributionsUseTheLimitAndCountAsPremiums() {
        var response = calculate(alex().unusedRoom(Money.of(17_500))
                .contributions(List.of(paid("2026-03-15", "15000")))
                .prppEmployerContributions(List.of(paid("2026-05-01", "5000"))));

        assertThat(response.deduction().deductible()).isEqualTo(Money.of(12_500));
        assertThat(response.deduction().carriedForward()).isEqualTo(Money.of(2_500));
        assertThat(response.deduction().unusedRoom()).isEqualTo(Money.ZERO);
        assertThat(response.excess().months().get(3).undeductedPremiums()).isEqualTo(Money.of(15_000));
        assertThat(response.excess().months().get(4).undeductedPremiums()).isEqualTo(Money.of(20_000));
        assertThat(response.excess().months().get(4).excess()).isEqualTo(Money.of(500));
        assertThat(response.excess().subjectToTax()).isEqualTo(Money.of(4_000));
        assertThat(response.excess().tax()).isEqualTo(Money.of(40));
        assertThat(response.excess().undeductedPremiumsCarriedForward()).isEqualTo(Money.of(2_500));

        // Past the limit they leave none of it: nil, not a negative.
        var past = calculate(alex().unusedRoom(Money.of(17_500))
                .contributions(List.of(paid("2026-03-15", "15000")))
                .prppEmployerContributions(List.of(paid("2026-05-01", "20000"))));
        assertThat(past.deduction().deductible()).isEqualTo(Money.ZERO);
        assertThat(past.deduction().unusedRoom()).isEqualTo(Money.of(-2_500));
    }

    /**
     * No room and $10,000 paid March 10: the undeducted premiums are past C's $2,000 by $8,000 at the end of each
     * month from March, ten months: $80,000 at 1% (s. 204.1(2.1)), $800. A withdrawal of $8,000 on June 20, income,
     * takes them down from June (J): three months, $24,000, $240; it is withheld on at 20%, $1,600.
     */
    @Test
    void theTaxOfOnePercentAMonthOnTheCumulativeExcess() {
        var year = alex().contributions(List.of(paid("2026-03-10", "10000")));

        var response = calculate(year);
        assertThat(response.excess().buffer()).isEqualTo(Money.of(2_000));
        assertThat(excesses(response).subList(0, 2)).containsOnly(Money.ZERO);
        assertThat(excesses(response).subList(2, 12)).containsOnly(Money.of(8_000));
        var march = response.excess().months().get(2);
        assertThat(march.month()).isEqualTo(Year.of(2026).atMonth(3));
        assertThat(march.undeductedPremiums()).isEqualTo(Money.of(10_000));
        assertThat(march.allowed()).isEqualTo(Money.of(2_000));
        assertThat(march.groupPlanAmount()).isEqualTo(Money.ZERO);
        assertThat(march.transitionalAmount()).isEqualTo(Money.ZERO);
        assertThat(march.tax()).isEqualTo(Money.of(80));
        assertThat(response.excess().subjectToTax()).isEqualTo(Money.of(80_000));
        assertThat(response.excess().tax()).isEqualTo(Money.of(800));
        assertThat(response.excess().undeductedPremiumsCarriedForward()).isEqualTo(Money.of(10_000));
        assertThat(response.excess().groupPlanAmountCarriedForward()).isEqualTo(Money.ZERO);

        var withdrawn = calculate(year.withdrawals(List.of(withdrawn("2026-06-20", "8000", false))));
        assertThat(excesses(withdrawn).subList(2, 5)).containsOnly(Money.of(8_000));
        assertThat(excesses(withdrawn).subList(5, 12)).containsOnly(Money.ZERO);
        assertThat(withdrawn.excess().tax()).isEqualTo(Money.of(240));
        assertThat(withdrawn.excess().undeductedPremiumsCarriedForward()).isEqualTo(Money.of(2_000));
        var withdrawal = withdrawn.withdrawals().getFirst();
        assertThat(withdrawal.date()).isEqualTo(LocalDate.parse("2026-06-20"));
        assertThat(withdrawal.amount()).isEqualTo(Money.of(8_000));
        assertThat(withdrawal.income()).isEqualTo(Money.of(8_000));
        assertThat(withdrawal.withheld()).isEqualTo(Money.of(1_600));
        assertThat(withdrawal.attributedToSpouse()).isEqualTo(Money.ZERO);
        assertThat(withdrawal.homeBuyersPlanAmount()).isEqualTo(Money.ZERO);
        assertThat(withdrawal.lifelongLearningPlanAmount()).isEqualTo(Money.ZERO);
    }

    /**
     * J of s. 204.2(1.2) counts every amount received out of the plans and included in income: a RRIF's payment
     * (April, $3,000) and one included otherwise (August, $4,000) take the $10,000 carried in to $7,000 and $3,000.
     * Past C's $2,000: $8,000 for three months, $5,000 for four, $1,000 for five, $49,000, $490.
     */
    @Test
    void whatIsReceivedOutOfThePlansAsIncomeTakesTheUndeductedPremiumsDown() {
        var response = calculate(alex().unusedContributions(Money.of(10_000))
                .rrifs(List.of(Rrif.builder()
                        .minimumAmount(Money.of(3_000))
                        .payments(List.of(fundPaid("2026-04-15", "3000", false)))
                        .build()))
                .otherIncomeReceived(List.of(received("2026-08-01", "4000"))));

        assertThat(excesses(response).subList(0, 3)).containsOnly(Money.of(8_000));
        assertThat(excesses(response).subList(3, 7)).containsOnly(Money.of(5_000));
        assertThat(excesses(response).subList(7, 12)).containsOnly(Money.of(1_000));
        assertThat(response.excess().subjectToTax()).isEqualTo(Money.of(49_000));
        assertThat(response.excess().tax()).isEqualTo(Money.of(490));
    }

    /**
     * The undeducted premiums as H has them, where given, not the unused contributions: $3,000 of the $5,000 still to
     * deduct (the rest was received back as income), $1,000 past C.
     */
    @Test
    void theUndeductedPremiumsGivenStandForTheUnusedContributions() {
        var response = calculate(alex().unusedContributions(Money.of(5_000)).undeductedPremiums(Money.of(3_000)));

        assertThat(excesses(response)).containsOnly(Money.of(1_000));
        assertThat(response.excess().tax()).isEqualTo(Money.of(120));
    }

    /**
     * C of s. 204.2(1.1): $2,000 "where the individual attained 18 years of age in a preceding taxation year". Born
     * December 31, 2007, 18 in 2025: $2,000 for 2026. Born January 1, 2008, 18 in 2026 itself: nil, so $500 paid in
     * January is all excess, twelve months, $60.
     */
    @Test
    void theTwoThousandDollarsIsForOneEighteenInAnEarlierYear() {
        var eighteenLastYear = calculate(RrspRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2007-12-31"))
                .contributions(List.of(paid("2026-01-05", "500"))));
        assertThat(eighteenLastYear.excess().buffer()).isEqualTo(Money.of(2_000));
        assertThat(eighteenLastYear.excess().tax()).isEqualTo(Money.ZERO);

        var eighteenThisYear = calculate(RrspRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2008-01-01"))
                .contributions(List.of(paid("2026-01-05", "500"))));
        assertThat(eighteenThisYear.excess().buffer()).isEqualTo(Money.ZERO);
        assertThat(excesses(eighteenThisYear)).containsOnly(Money.of(500));
        assertThat(eighteenThisYear.excess().tax()).isEqualTo(Money.of(60));
    }

    /**
     * T1-OVP line 6 is 1% of line 4, the twelve months' excesses added: $150.50 a month is $1,806.00, $18.06, where
     * each month's own tax is written $1.51 ($1.505, half up) and the twelve would add to $18.12.
     */
    @Test
    void theYearsTaxIsOnePercentOfTheMonthsExcessesAdded() {
        var response = calculate(alex().unusedContributions(Money.of("2150.50")));

        assertThat(excesses(response)).containsOnly(Money.of("150.50"));
        assertThat(response.excess().months())
                .allSatisfy(month -> assertThat(month.tax()).isEqualTo(Money.of("1.51")));
        assertThat(response.excess().subjectToTax()).isEqualTo(Money.of("1806.00"));
        assertThat(response.excess().tax()).isEqualTo(Money.of("18.06"));
    }

    /**
     * s. 204.1(2.1): tax applies "Where, at the end of any month ... an individual has a cumulative excess amount",
     * with no estate continuation rule. With $10,000 carried in ($8,000 past C's $2,000): dying June 15 (mid-month) or
     * June 30 (month-end) leaves no living individual at June's end, so only January through May are taxed (5 months,
     * $40,000, $400); dying July 1 leaves June taxed too (6 months, $48,000, $480).
     */
    @Test
    void noExcessTaxAtTheEndOfAMonthOnOrAfterDeath() {
        var midMonth =
                calculate(alex().unusedContributions(Money.of(10_000)).dateOfDeath(LocalDate.parse("2026-06-15")));
        assertThat(excesses(midMonth).subList(0, 5)).containsOnly(Money.of(8_000));
        assertThat(excesses(midMonth).subList(5, 12)).containsOnly(Money.ZERO);
        assertThat(midMonth.excess().subjectToTax()).isEqualTo(Money.of(40_000));
        assertThat(midMonth.excess().tax()).isEqualTo(Money.of(400));

        var monthEnd =
                calculate(alex().unusedContributions(Money.of(10_000)).dateOfDeath(LocalDate.parse("2026-06-30")));
        assertThat(excesses(monthEnd).subList(0, 5)).containsOnly(Money.of(8_000));
        assertThat(excesses(monthEnd).subList(5, 12)).containsOnly(Money.ZERO);
        assertThat(monthEnd.excess().subjectToTax()).isEqualTo(Money.of(40_000));
        assertThat(monthEnd.excess().tax()).isEqualTo(Money.of(400));

        var firstOfNextMonth =
                calculate(alex().unusedContributions(Money.of(10_000)).dateOfDeath(LocalDate.parse("2026-07-01")));
        assertThat(excesses(firstOfNextMonth).subList(0, 6)).containsOnly(Money.of(8_000));
        assertThat(excesses(firstOfNextMonth).subList(6, 12)).containsOnly(Money.ZERO);
        assertThat(firstOfNextMonth.excess().subjectToTax()).isEqualTo(Money.of(48_000));
        assertThat(firstOfNextMonth.excess().tax()).isEqualTo(Money.of(480));
    }

    /**
     * s. 204.2(1.3): B = 18% × $50,000 − $4,000 = $5,000, so G = $5,000 and (b) without D is $7,000. $1,000 a month
     * to a group plan: from August the premiums pass $7,000, and D, the least of F ($1,000 a month), F − (G − K)
     * (F − $5,000) and the excess without it (F − $7,000), is that excess, so none is taxed. At the year's end D is
     * $5,000, carried forward as next year's K; $5,000 is deducted and $7,000 stays undeducted.
     */
    @Test
    void aGroupPlansAmountsAreKeptOutOfTheExcess() {
        var year = alex().lastYearEarnedIncome(employment(50_000)).lastYearPensionAdjustment(Money.of(4_000));
        var contributions = new ArrayList<Contribution>(12);
        for (int month = 1; month <= 12; month++) {
            contributions.add(groupPlan(Year.of(2026).atMonth(month).atDay(15).toString(), "1000"));
        }
        year.contributions(contributions);

        var response = calculate(year);

        assertThat(excesses(response)).containsOnly(Money.ZERO);
        assertThat(response.excess().months().get(6).groupPlanAmount()).isEqualTo(Money.ZERO);
        assertThat(response.excess().months().get(7).groupPlanAmount()).isEqualTo(Money.of(1_000));
        assertThat(response.excess().months().get(11).groupPlanAmount()).isEqualTo(Money.of(5_000));
        assertThat(response.excess().groupPlanAmountCarriedForward()).isEqualTo(Money.of(5_000));
        assertThat(response.excess().tax()).isEqualTo(Money.ZERO);
        assertThat(response.deduction().deduction()).isEqualTo(Money.of(5_000));
        assertThat(response.excess().undeductedPremiumsCarriedForward()).isEqualTo(Money.of(7_000));
    }

    /**
     * With G = $5,000 and (b) without D $7,000: $10,000 of the person's own in January is $3,000 over. February's
     * $1,000 to a group plan makes it $4,000 over, and D is the least of F = $1,000, F − (G − K) and that $4,000: with
     * K nil, $1,000 − $5,000, nil, so $4,000 is taxed for eleven months ($47,000 in all, $470); with last year's
     * group plan amount K = $4,500, $1,000 − $500 = $500, so $3,500 ($41,500, $415).
     */
    @Test
    void theGroupPlanAmountIsWhatTheRoomAndLastYearsLeaveOfIt() {
        var year = alex().lastYearEarnedIncome(employment(50_000))
                .lastYearPensionAdjustment(Money.of(4_000))
                .contributions(List.of(paid("2026-01-10", "10000"), groupPlan("2026-02-15", "1000")));

        var none = calculate(year);
        assertThat(excesses(none).getFirst()).isEqualTo(Money.of(3_000));
        assertThat(excesses(none).subList(1, 12)).containsOnly(Money.of(4_000));
        assertThat(none.excess().months().get(1).groupPlanAmount()).isEqualTo(Money.ZERO);
        assertThat(none.excess().tax()).isEqualTo(Money.of(470));

        var carried = calculate(year.groupPlanAmountLastYear(Money.of(4_500)));
        assertThat(carried.excess().months().getFirst().groupPlanAmount()).isEqualTo(Money.ZERO);
        assertThat(carried.excess().months().get(1).groupPlanAmount()).isEqualTo(Money.of(500));
        assertThat(excesses(carried).subList(1, 12)).containsOnly(Money.of(3_500));
        assertThat(carried.excess().subjectToTax()).isEqualTo(Money.of(41_500));
        assertThat(carried.excess().tax()).isEqualTo(Money.of(415));
        assertThat(carried.excess().groupPlanAmountCarriedForward()).isEqualTo(Money.of(500));
    }

    /**
     * F is at most "the RRSP dollar limit for the following taxation year", $35,390: of $40,000 to a group plan in
     * January with no room, D is $35,390, and $40,000 − ($2,000 + $35,390) = $2,610 is taxed each month: $31,320,
     * $313.20. An employer's PRPP contribution is a qualifying group plan amount too (s. 204.2(1.31)).
     */
    @Test
    void theGroupPlanAmountStopsAtNextYearsDollarLimit() {
        var response = calculate(alex().contributions(List.of(groupPlan("2026-01-10", "40000"))));

        assertThat(response.excess().months().getFirst().groupPlanAmount()).isEqualTo(Money.of(35_390));
        assertThat(excesses(response)).containsOnly(Money.of(2_610));
        assertThat(response.excess().tax()).isEqualTo(Money.of("313.20"));

        var prpp = calculate(alex().prppEmployerContributions(List.of(groupPlan("2026-01-10", "3000"))));
        assertThat(prpp.excess().months().getFirst().groupPlanAmount()).isEqualTo(Money.of(1_000));
        assertThat(excesses(prpp)).containsOnly(Money.ZERO);
    }

    /**
     * Room of −$3,000: (b) is −$3,000 + $2,000 + D, and s. 257 makes a negative total nil. $1,000 to a group plan in
     * January: D is $1,000, the total −$1,000 + $1,000 = nil, so the $1,000 is all excess; the group plan amount is
     * lost where the rest of the formula is below nil by as much.
     */
    @Test
    void aGroupPlanAmountIsLostWhereTheRestOfTheFormulaIsBelowNil() {
        var response =
                calculate(alex().unusedRoom(Money.of(-3_000)).contributions(List.of(groupPlan("2026-01-10", "1000"))));

        assertThat(response.excess().months().getFirst().allowed()).isEqualTo(Money.of(-1_000));
        assertThat(response.excess().months().getFirst().groupPlanAmount()).isEqualTo(Money.of(1_000));
        assertThat(excesses(response)).containsOnly(Money.of(1_000));
        assertThat(response.excess().tax()).isEqualTo(Money.of(120));
    }

    /**
     * s. 204.2(1.5), for one 18 before 1995 (born May 5, 1960): E is the lesser of $6,000 and L − M. $9,000 of
     * premiums paid before February 27, 1995 still undeducted, no room: M = $2,000, L − M = $7,000, E = $6,000, so
     * $9,000 − $8,000 = $1,000 is taxed each month, $120. $4,000 of them received in July, income, takes both the
     * undeducted premiums (J) and L (L(i)(C)) to $5,000: E = min($6,000, $5,000 − $2,000) = $3,000, (b) is $5,000 and
     * nothing is over from July: six months of $1,000, $60.
     */
    @Test
    void theTransitionalAmountOfPremiumsPaidBeforeFebruary271995() {
        var year = RrspRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1960-05-05"))
                .unusedContributions(Money.of(9_000))
                .transitionalPremiums(Money.of(9_000));

        var response = calculate(year);
        assertThat(response.excess().months())
                .allSatisfy(month -> assertThat(month.transitionalAmount()).isEqualTo(Money.of(6_000)));
        assertThat(excesses(response)).containsOnly(Money.of(1_000));
        assertThat(response.excess().tax()).isEqualTo(Money.of(120));

        var received = calculate(year.otherIncomeReceived(List.of(received("2026-07-05", "4000")))
                .transitionalPremiumsReceived(List.of(received("2026-07-05", "4000"))));
        assertThat(received.excess().months().get(5).transitionalAmount()).isEqualTo(Money.of(6_000));
        assertThat(received.excess().months().get(6).undeductedPremiums()).isEqualTo(Money.of(5_000));
        assertThat(received.excess().months().get(6).transitionalAmount()).isEqualTo(Money.of(3_000));
        assertThat(excesses(received).subList(0, 6)).containsOnly(Money.of(1_000));
        assertThat(excesses(received).subList(6, 12)).containsOnly(Money.ZERO);
        assertThat(received.excess().tax()).isEqualTo(Money.of(60));

        // L of $3,000 among $9,000 undeducted: E = min($6,000, $3,000 − $2,000) = $1,000, $6,000 over. $4,000 received
        // in July, more than L holds, leaves L nil and E with it: $5,000 against $2,000, $3,000 over; $54,000, $540.
        var past = calculate(RrspRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1960-05-05"))
                .unusedContributions(Money.of(9_000))
                .transitionalPremiums(Money.of(3_000))
                .otherIncomeReceived(List.of(received("2026-07-05", "4000")))
                .transitionalPremiumsReceived(List.of(received("2026-07-05", "4000"))));
        assertThat(past.excess().months().get(5).transitionalAmount()).isEqualTo(Money.of(1_000));
        assertThat(past.excess().months().get(6).transitionalAmount()).isEqualTo(Money.ZERO);
        assertThat(excesses(past).subList(0, 6)).containsOnly(Money.of(6_000));
        assertThat(excesses(past).subList(6, 12)).containsOnly(Money.of(3_000));
        assertThat(past.excess().tax()).isEqualTo(Money.of(540));
    }

    /**
     * "Where the value of L is nil, nil": with room of −$5,000, M is −$3,000 and L − M would be $3,000, but L is nil,
     * so E is nil and $1,000 of premiums is all excess. With L = $1,000, M is taken without s. 257 ("if ... section
     * 257 did not apply"): L − M = $4,000, so (b) is −$3,000 + $4,000 = $1,000 and $3,000 of premiums is $2,000 over.
     */
    @Test
    void theTransitionalAmountIsNilWithoutSuchPremiumsAndReadsTheFormulaBelowNil() {
        var year = RrspRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1960-05-05"))
                .unusedRoom(Money.of(-5_000));

        var none = calculate(year.unusedContributions(Money.of(1_000)));
        assertThat(none.excess().months().getFirst().transitionalAmount()).isEqualTo(Money.ZERO);
        assertThat(excesses(none)).containsOnly(Money.of(1_000));

        var some = calculate(year.unusedContributions(Money.of(3_000)).transitionalPremiums(Money.of(1_000)));
        assertThat(some.excess().months().getFirst().transitionalAmount()).isEqualTo(Money.of(4_000));
        assertThat(excesses(some)).containsOnly(Money.of(2_000));
    }

    /**
     * E is for one who "attained 18 years of age before 1995": born December 31, 1976, 18 in 1994, it applies; born
     * January 1, 1977, 18 on January 1, 1995, it does not, and the whole $7,000 past C is taxed.
     */
    @Test
    void theTransitionalAmountIsForOneEighteenBefore1995() {
        var before = calculate(RrspRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1976-12-31"))
                .unusedContributions(Money.of(9_000))
                .transitionalPremiums(Money.of(9_000)));
        assertThat(excesses(before)).containsOnly(Money.of(1_000));

        var after = calculate(RrspRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1977-01-01"))
                .unusedContributions(Money.of(9_000))
                .transitionalPremiums(Money.of(9_000)));
        assertThat(after.excess().months().getFirst().transitionalAmount()).isEqualTo(Money.ZERO);
        assertThat(excesses(after)).containsOnly(Money.of(7_000));
    }

    /**
     * s. 146(5)(a)(iv.1): the part of a premium withdrawn as an eligible amount within 90 days isn't deductible, nor in
     * I (s. 204.2(1.2) I(a)(vi)): of $10,000 paid, $4,000 so withdrawn, $6,000 is available and in the premiums. A
     * part repaying an excluded withdrawal is no premium at all (s. 146(1) "premium"): $1,000 more off, $5,000.
     */
    @Test
    void aPremiumWithdrawnWithin90DaysOrRepayingAnExcludedWithdrawalIsNotDeducted() {
        var within90 = calculate(alex().unusedRoom(Money.of(20_000))
                .contributions(List.of(paid("2026-03-15", "10000").withWithdrawnWithin90Days(Money.of(4_000)))));
        assertThat(within90.deduction().withdrawnWithin90Days()).isEqualTo(Money.of(4_000));
        assertThat(within90.deduction().contributionsAvailable()).isEqualTo(Money.of(6_000));
        assertThat(within90.deduction().deduction()).isEqualTo(Money.of(6_000));
        assertThat(within90.excess().months().get(2).undeductedPremiums()).isEqualTo(Money.of(6_000));

        var repaying = calculate(alex().unusedRoom(Money.of(20_000))
                .contributions(List.of(paid("2026-03-15", "10000")
                        .withWithdrawnWithin90Days(Money.of(4_000))
                        .withExcludedWithdrawalRepayment(Money.of(1_000)))));
        assertThat(repaying.deduction().withdrawnWithin90Days()).isEqualTo(Money.of(4_000));
        assertThat(repaying.deduction().contributionsAvailable()).isEqualTo(Money.of(5_000));
        assertThat(repaying.excess().months().get(2).undeductedPremiums()).isEqualTo(Money.of(5_000));

        // What is left of the payment after the repayment is all that can have been withdrawn within 90 days.
        var overlapping = calculate(alex().unusedRoom(Money.of(20_000))
                .contributions(List.of(paid("2026-03-15", "10000")
                        .withWithdrawnWithin90Days(Money.of(4_000))
                        .withExcludedWithdrawalRepayment(Money.of(8_000)))));
        assertThat(overlapping.deduction().withdrawnWithin90Days()).isEqualTo(Money.of(2_000));
        assertThat(overlapping.deduction().contributionsAvailable()).isEqualTo(Money.ZERO);
        assertThat(overlapping.excess().months().get(2).undeductedPremiums()).isEqualTo(Money.ZERO);
    }

    /**
     * A premium of the year's first 60 days given on last year's return ($5,000 on February 10, $2,000 deducted there,
     * $500 designated there as a repayment): its $2,500 neither deducted nor designated is in the unused contributions
     * carried in, deductible now, and in I from February (s. 204.2(1.2) I(a)(i)); the December figure H had none.
     * A part repaying an excluded withdrawal comes off I as well: $2,000.
     */
    @Test
    void aPremiumOfTheFirst60DaysGivenOnLastYearsReturn() {
        var reported = ReportedContribution.builder()
                .date(LocalDate.parse("2026-02-10"))
                .amount(Money.of(5_000))
                .deductedLastYear(Money.of(2_000))
                .designatedLastYear(Money.of(500))
                .build();
        var year = alex().unusedRoom(Money.of(1_000))
                .unusedContributions(Money.of(2_500))
                .undeductedPremiums(Money.ZERO);

        var response = calculate(year.contributionsReportedLastYear(List.of(reported)));
        assertThat(response.deduction().contributionsAvailable()).isEqualTo(Money.of(2_500));
        assertThat(response.deduction().deduction()).isEqualTo(Money.of(1_000));
        assertThat(response.excess().months().getFirst().undeductedPremiums()).isEqualTo(Money.ZERO);
        assertThat(response.excess().months().get(1).undeductedPremiums()).isEqualTo(Money.of(2_500));
        assertThat(response.excess().months().get(1).excess()).isEqualTo(Money.ZERO);
        assertThat(response.excess().undeductedPremiumsCarriedForward()).isEqualTo(Money.of(1_500));

        var repaying = calculate(
                year.contributionsReportedLastYear(List.of(reported.withExcludedWithdrawalRepayment(Money.of(500)))));
        assertThat(repaying.excess().months().get(1).undeductedPremiums()).isEqualTo(Money.of(2_000));

        // One to a group plan is a qualifying group plan amount in F: $3,000 past the room and C, all of it D.
        var group = calculate(alex().unusedContributions(Money.of(6_000))
                .undeductedPremiums(Money.ZERO)
                .contributionsReportedLastYear(List.of(ReportedContribution.builder()
                        .date(LocalDate.parse("2026-01-20"))
                        .amount(Money.of(6_000))
                        .qualifyingGroupPlan(true)
                        .build())));
        assertThat(group.excess().months().getFirst().groupPlanAmount()).isEqualTo(Money.of(4_000));
        assertThat(excesses(group)).containsOnly(Money.ZERO);
    }

    /**
     * s. 146(8.3): of a spousal plan's payments, the lesser of the spouse's premiums of the year and the two before
     * ($3,000, $2,000, $1,000) and the amount is the spouse's income, the earliest premiums first (s. 146(8.5)). $4,000
     * on May 10 takes 2024's $3,000 and $1,000 of 2025's; $5,000 on September 1 the $2,000 left; a withdrawal from the
     * person's own plan between them takes none. Each is the annuitant's income first (s. 146(8)).
     */
    @Test
    void aSpousalPlansWithdrawalsAreAttributedFromTheEarliestPremiums() {
        var response = calculate(alex().spousalPlans(SpousalPlans.builder()
                        .premiums(Map.of(
                                Year.of(2024), Money.of(3_000),
                                Year.of(2025), Money.of(2_000),
                                Year.of(2026), Money.of(1_000)))
                        .build())
                // Given out of date order: answered in it.
                .withdrawals(List.of(
                        withdrawn("2026-09-01", "5000", true),
                        withdrawn("2026-05-10", "4000", true),
                        withdrawn("2026-07-01", "700", false))));

        assertThat(response.withdrawals())
                .extracting(w -> w.date().toString())
                .containsExactly("2026-05-10", "2026-07-01", "2026-09-01");
        assertThat(response.withdrawals())
                .extracting(RrspCalculator.WithdrawalResult::attributedToSpouse)
                .containsExactly(Money.of(4_000), Money.ZERO, Money.of(2_000));
        assertThat(response.withdrawals())
                .extracting(RrspCalculator.WithdrawalResult::income)
                .containsExactly(Money.of(4_000), Money.of(700), Money.of(5_000));
        assertThat(response.withdrawals())
                .extracting(RrspCalculator.WithdrawalResult::withheld)
                .containsExactly(Money.of(400), Money.of(70), Money.of(500));
        assertThat(response.attributedToSpouse()).isEqualTo(Money.of(6_000));
        assertThat(response.spousalPremiumsLeft())
                .containsExactly(
                        Map.entry(Year.of(2024), Money.ZERO),
                        Map.entry(Year.of(2025), Money.ZERO),
                        Map.entry(Year.of(2026), Money.ZERO));
        assertThat(response.spousalAttributionPeriods()).containsExactly(period("2026-01-01", "2027-01-01"));
    }

    /** Less withdrawn than the premiums: the amount, and the later premiums are left ($3,000 − $2,500, $2,000). */
    @Test
    void aSpousalWithdrawalBelowThePremiumsLeavesTheRest() {
        var response = calculate(alex().spousalPlans(SpousalPlans.builder()
                        .premiums(Map.of(Year.of(2024), Money.of(3_000), Year.of(2025), Money.of(2_000)))
                        .build())
                .withdrawals(List.of(withdrawn("2026-05-10", "2500", true))));

        assertThat(response.withdrawals().getFirst().attributedToSpouse()).isEqualTo(Money.of(2_500));
        assertThat(response.spousalPremiumsLeft())
                .containsExactly(Map.entry(Year.of(2024), Money.of(500)), Map.entry(Year.of(2025), Money.of(2_000)));
        // With no spousal plans given nothing is attributed and no periods are stated.
        var without = calculate(alex().withdrawals(List.of(withdrawn("2026-05-10", "2500", true))));
        assertThat(without.attributedToSpouse()).isEqualTo(Money.ZERO);
        assertThat(without.spousalPremiumsLeft()).isEmpty();
        assertThat(without.spousalAttributionPeriods()).isEmpty();
    }

    /**
     * s. 146(8.3) reaches a payment while they are spouses not living separate and apart "at that time", and s.
     * 146(8.7)(b) not while either is a non-resident: apart from March 1 to June 1 and a non-resident from September
     * 1, a payment is attributed from January 1 to March 1 and from June 1 to September 1, each period's first day in
     * and its last out. Of six $100 payments, those of February 28, June 1 and August 31 are attributed.
     */
    @Test
    void nothingIsAttributedWhileApartOrWhileEitherIsANonResident() {
        var response = calculate(alex().spousalPlans(SpousalPlans.builder()
                        .premiums(Map.of(Year.of(2026), Money.of(10_000)))
                        .separateAndApartPeriods(List.of(period("2026-03-01", "2026-06-01")))
                        .nonResidentPeriods(List.of(period("2026-09-01", "2027-03-01")))
                        .build())
                .withdrawals(List.of(
                        withdrawn("2026-02-28", "100", true),
                        withdrawn("2026-03-01", "100", true),
                        withdrawn("2026-05-31", "100", true),
                        withdrawn("2026-06-01", "100", true),
                        withdrawn("2026-08-31", "100", true),
                        withdrawn("2026-09-01", "100", true))));

        assertThat(response.spousalAttributionPeriods())
                .containsExactly(period("2026-01-01", "2026-03-01"), period("2026-06-01", "2026-09-01"));
        assertThat(response.withdrawals())
                .extracting(RrspCalculator.WithdrawalResult::attributedToSpouse)
                .containsExactly(Money.of(100), Money.ZERO, Money.ZERO, Money.of(100), Money.of(100), Money.ZERO);
        assertThat(response.attributedToSpouse()).isEqualTo(Money.of(300));
    }

    /**
     * The periods as they fall against the year: one begun before it and ended February 1 leaves the year from then;
     * one inside another adds nothing; one that begins after the year leaves the whole year; one over the whole year
     * leaves none; and none in the year the contributing spouse dies (s. 146(8.7)(a)).
     */
    @Test
    void theAttributionPeriodsOfAYear() {
        assertThat(periods(SpousalPlans.builder().separateAndApartPeriods(List.of(period("2025-11-01", "2026-02-01")))))
                .containsExactly(period("2026-02-01", "2027-01-01"));
        assertThat(periods(SpousalPlans.builder()
                        .separateAndApartPeriods(List.of(period("2026-03-01", "2026-06-01")))
                        .nonResidentPeriods(List.of(period("2026-04-01", "2026-05-01")))))
                .containsExactly(period("2026-01-01", "2026-03-01"), period("2026-06-01", "2027-01-01"));
        assertThat(periods(SpousalPlans.builder()
                        .separateAndApartPeriods(List.of(period("2026-03-01", "2026-06-01")))
                        .nonResidentPeriods(List.of(period("2026-06-01", "2026-07-01")))))
                .containsExactly(period("2026-01-01", "2026-03-01"), period("2026-07-01", "2027-01-01"));
        assertThat(periods(SpousalPlans.builder().nonResidentPeriods(List.of(period("2027-01-05", "2027-06-01")))))
                .containsExactly(period("2026-01-01", "2027-01-01"));
        assertThat(periods(SpousalPlans.builder().nonResidentPeriods(List.of(period("2026-10-01", "2027-06-01")))))
                .containsExactly(period("2026-01-01", "2026-10-01"));
        assertThat(periods(SpousalPlans.builder().separateAndApartPeriods(List.of(period("2025-06-01", "2027-06-01")))))
                .isEmpty();
        assertThat(periods(SpousalPlans.builder()
                        .separateAndApartPeriods(List.of(period("2026-06-01", "2027-03-01")))
                        .nonResidentPeriods(List.of(period("2027-04-01", "2027-05-01")))))
                .containsExactly(period("2026-01-01", "2026-06-01"));
        assertThat(periods(SpousalPlans.builder().separateAndApartPeriods(List.of(period("2026-01-01", "2027-01-01")))))
                .isEmpty();
        assertThat(periods(SpousalPlans.builder()
                        .separateAndApartPeriods(List.of(period("2026-01-01", "2026-12-31")))
                        .nonResidentPeriods(List.of(period("2027-01-01", "2027-02-01")))))
                .containsExactly(period("2026-12-31", "2027-01-01"));

        var dies = calculate(alex().spousalPlans(SpousalPlans.builder()
                        .premiums(Map.of(Year.of(2026), Money.of(10_000)))
                        .contributorDiesInYear(true)
                        .build())
                .withdrawals(List.of(withdrawn("2026-05-10", "4000", true))));
        assertThat(dies.spousalAttributionPeriods()).isEmpty();
        assertThat(dies.attributedToSpouse()).isEqualTo(Money.ZERO);
        assertThat(dies.spousalPremiumsLeft()).containsExactly(Map.entry(Year.of(2026), Money.of(10_000)));
    }

    private static List<DatePeriod> periods(SpousalPlans.SpousalPlansBuilder spousal) {
        return calculate(alex().spousalPlans(spousal.build())).spousalAttributionPeriods();
    }

    /**
     * s. 146.3(5.1): of a spousal fund's payments, only what is past the fund's minimum amount is attributed, and Reg.
     * 103(6)(d.1) withholds only on that part. Minimum $6,000; $4,000 on February 1 is within it, $5,000 on August 1
     * is $3,000 past it: $3,000 attributed (of $10,000 of premiums) and $300 withheld. Each payment is income whole.
     */
    @Test
    void aFundsPaymentsPastItsMinimumAreWithheldOnAndAttributed() {
        var response = calculate(alex().spousalPlans(SpousalPlans.builder()
                        .premiums(Map.of(Year.of(2025), Money.of(10_000)))
                        .build())
                .rrifs(List.of(Rrif.builder()
                        .minimumAmount(Money.of(6_000))
                        // Given out of date order: worked in it, answered as given.
                        .payments(List.of(fundPaid("2026-08-01", "5000", true), fundPaid("2026-02-01", "4000", true)))
                        .build())));

        var fund = response.rrifs().getFirst();
        assertThat(fund.minimumAmount()).isEqualTo(Money.of(6_000));
        var august = fund.payments().getFirst();
        assertThat(august.date()).isEqualTo(LocalDate.parse("2026-08-01"));
        assertThat(august.amount()).isEqualTo(Money.of(5_000));
        assertThat(august.excessAmount()).isEqualTo(Money.of(3_000));
        assertThat(august.withheld()).isEqualTo(Money.of(300));
        assertThat(august.attributedToSpouse()).isEqualTo(Money.of(3_000));
        assertThat(august.income()).isEqualTo(Money.of(5_000));
        var february = fund.payments().get(1);
        assertThat(february.excessAmount()).isEqualTo(Money.ZERO);
        assertThat(february.withheld()).isEqualTo(Money.ZERO);
        assertThat(february.attributedToSpouse()).isEqualTo(Money.ZERO);
        assertThat(february.income()).isEqualTo(Money.of(4_000));
        assertThat(response.attributedToSpouse()).isEqualTo(Money.of(3_000));
        assertThat(response.spousalPremiumsLeft()).containsExactly(Map.entry(Year.of(2025), Money.of(7_000)));
    }

    /**
     * A successor annuitant's fund: the $2,000 it paid the earlier annuitant in the year counts toward the $6,000
     * minimum for what is withheld on (Reg. 103(6)(d.1)): $4,000 then $5,000 is $5,000 past it, $500 withheld. What is
     * attributed counts the person's own payments alone (s. 146.3(5.1)(c)(i)): $3,000 past the minimum. A payment that
     * isn't spousal, and one of a fund with no minimum, is withheld on whole and never attributed.
     */
    @Test
    void whatAnEarlierAnnuitantWasPaidCountsTowardTheMinimumForWithholdingAlone() {
        var response = calculate(alex().spousalPlans(SpousalPlans.builder()
                        .premiums(Map.of(Year.of(2025), Money.of(10_000)))
                        .build())
                .rrifs(List.of(
                        Rrif.builder()
                                .minimumAmount(Money.of(6_000))
                                .paidToEarlierAnnuitant(Money.of(2_000))
                                .payments(List.of(
                                        fundPaid("2026-02-01", "4000", true), fundPaid("2026-08-01", "5000", true)))
                                .build(),
                        Rrif.builder()
                                .payments(List.of(fundPaid("2026-03-01", "20000", false)))
                                .build())));

        var successor = response.rrifs().getFirst().payments();
        assertThat(successor.getFirst().excessAmount()).isEqualTo(Money.ZERO);
        assertThat(successor.get(1).excessAmount()).isEqualTo(Money.of(5_000));
        assertThat(successor.get(1).withheld()).isEqualTo(Money.of(500));
        assertThat(successor.get(1).attributedToSpouse()).isEqualTo(Money.of(3_000));
        var other = response.rrifs().get(1).payments().getFirst();
        assertThat(other.excessAmount()).isEqualTo(Money.of(20_000));
        assertThat(other.withheld()).isEqualTo(Money.of(6_000));
        assertThat(other.attributedToSpouse()).isEqualTo(Money.ZERO);
        assertThat(response.attributedToSpouse()).isEqualTo(Money.of(3_000));
    }

    /**
     * On one day an RRSP's withdrawal comes before a fund's payment: of $1,000 of premiums, the $800 withdrawal takes
     * $800 and the fund's $800 past its minimum the $200 left.
     */
    @Test
    void aWithdrawalComesBeforeAFundsPaymentOfTheSameDay() {
        var response = calculate(alex().spousalPlans(SpousalPlans.builder()
                        .premiums(Map.of(Year.of(2026), Money.of(1_000)))
                        .build())
                .rrifs(List.of(Rrif.builder()
                        .payments(List.of(fundPaid("2026-05-05", "800", true)))
                        .build()))
                .withdrawals(List.of(withdrawn("2026-05-05", "800", true))));

        assertThat(response.withdrawals().getFirst().attributedToSpouse()).isEqualTo(Money.of(800));
        assertThat(response.rrifs().getFirst().payments().getFirst().attributedToSpouse())
                .isEqualTo(Money.of(200));
    }

    /**
     * A fund's payment of February 1 comes before a withdrawal of May 5: of $1,000 of premiums the fund's $800 takes
     * $800 and the withdrawal's $800 the $200 left.
     */
    @Test
    void theYearsPaymentsAreAttributedInDateOrder() {
        var response = calculate(alex().spousalPlans(SpousalPlans.builder()
                        .premiums(Map.of(Year.of(2026), Money.of(1_000)))
                        .build())
                .rrifs(List.of(Rrif.builder()
                        .payments(List.of(fundPaid("2026-02-01", "800", true)))
                        .build()))
                .withdrawals(List.of(withdrawn("2026-05-05", "800", true))));

        assertThat(response.rrifs().getFirst().payments().getFirst().attributedToSpouse())
                .isEqualTo(Money.of(800));
        assertThat(response.withdrawals().getFirst().attributedToSpouse()).isEqualTo(Money.of(200));
    }

    /**
     * s. 146.01(3)(a): a premium of the first 60 days given on last year's return may be designated this year as far as
     * it was neither deducted nor designated there. An HBP of $30,000 with $8,000 repaid, completion date October 1,
     * 2021: 2026 is its fifth repayment year (D = 4), ($30,000 − $8,000) / 11 = $2,000. Designated: $300 of June's
     * $1,000 and $1,000 of February 10's $5,000 ($2,000 deducted and $500 designated last year), $1,300, so $700 is
     * income. Available to deduct: June's $700 and the $3,500 carried in less the $1,000 now designated, $3,200. The
     * undeducted premiums: less the $700 included from January (J(a)(ii)), plus February's $1,000 and $5,000 − $2,000
     * − $500 − $1,000 = $1,500, plus June's $700.
     */
    @Test
    void aReportedPremiumsPartDesignatedThisYearIsNoPremium() {
        var response = calculate(alex().unusedRoom(Money.of(10_000))
                .unusedContributions(Money.of(3_500))
                .undeductedPremiums(Money.ZERO)
                .homeBuyersPlan(HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(30_000))
                        .repaymentsDesignated(Money.of(8_000))
                        .completionDate(LocalDate.parse("2021-10-01"))
                        .build())
                .contributions(List.of(paid("2026-06-01", "1000").withHomeBuyersPlanRepayment(Money.of(300))))
                .contributionsReportedLastYear(List.of(
                        reported("2026-02-05"),
                        ReportedContribution.builder()
                                .date(LocalDate.parse("2026-02-10"))
                                .amount(Money.of(5_000))
                                .deductedLastYear(Money.of(2_000))
                                .designatedLastYear(Money.of(500))
                                .homeBuyersPlanRepayment(Money.of(1_000))
                                .build())));

        var hbp = response.homeBuyersPlan();
        assertThat(hbp.repaymentYears()).isEqualTo(4);
        assertThat(hbp.minimumRepayment()).isEqualTo(Money.of(2_000));
        assertThat(hbp.designatedRepayment()).isEqualTo(Money.of(1_300));
        assertThat(hbp.shortfall()).isEqualTo(Money.of(700));
        assertThat(hbp.balanceAtYearEnd()).isEqualTo(Money.of(20_000));
        assertThat(response.deduction().repayments()).isEqualTo(Money.of(1_300));
        assertThat(response.deduction().contributionsAvailable()).isEqualTo(Money.of(3_200));
        assertThat(response.deduction().deduction()).isEqualTo(Money.of(3_200));
        // T1-OVP's line 6, in brackets where negative; s. 257 makes the Act's amount nil, the excess the same.
        assertThat(response.excess().months().getFirst().undeductedPremiums()).isEqualTo(Money.of(-700));
        assertThat(response.excess().months().get(1).undeductedPremiums()).isEqualTo(Money.of(1_800));
        assertThat(response.excess().months().get(5).undeductedPremiums()).isEqualTo(Money.of(2_500));
        assertThat(response.excess().tax()).isEqualTo(Money.ZERO);
    }

    /**
     * Reg. 103(4): one rate on all of a lump sum, by its size, federal and Ontario's together: 10% to $5,000, 20% to
     * $15,000, 30% past it, each written at the cent, half up ($5,000.03 at 20% is $1,000.006, $1,000.01).
     */
    @Test
    void aLumpSumIsWithheldOnAtItsOwnSizesRate() {
        var response = calculate(alex().withdrawals(List.of(
                withdrawn("2026-01-05", "5000", false),
                withdrawn("2026-02-05", "5000.03", false),
                withdrawn("2026-03-05", "15000", false),
                withdrawn("2026-04-05", "15000.01", false),
                withdrawn("2026-05-05", "0", false))));

        assertThat(response.withdrawals())
                .extracting(RrspCalculator.WithdrawalResult::withheld)
                .containsExactly(Money.of(500), Money.of("1000.01"), Money.of(3_000), Money.of("4500.00"), Money.ZERO);
    }

    /**
     * The tables a year read: the RRSP's rules alone where nothing is withheld on, the lump-sum withholding's with
     * them where something is (a withdrawal, or a fund's payment past its minimum).
     */
    @Test
    void theTablesAYearRead() {
        var rules = RrspTestUtils.RULES.tablesUsed();
        var withWithholding = rules.plus(RrspTestUtils.WITHHOLDING.tablesUsed(Province.ON));
        assertThat(withWithholding.read()).hasSizeGreaterThan(rules.read().size());

        assertThat(calculate(alex()).engine().tablesUsed()).isEqualTo(rules);
        assertThat(calculate(alex()).engine().version()).isEqualTo("test");
        // An HBP eligible amount is a withdrawal nothing is withheld on (Reg. 104(3)).
        assertThat(calculate(alex().withdrawals(List.of(HomeBuyersPlanWithdrawal.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .amount(Money.of(20_000))
                                .build())))
                        .engine()
                        .tablesUsed())
                .isEqualTo(rules);
        assertThat(calculate(alex().rrifs(List.of(Rrif.builder()
                                .minimumAmount(Money.of(1_000))
                                .payments(List.of(fundPaid("2026-02-01", "1000", false)))
                                .build())))
                        .engine()
                        .tablesUsed())
                .isEqualTo(rules);
        assertThat(calculate(alex().rrifs(List.of(Rrif.builder()
                                .minimumAmount(Money.of(1_000))
                                .payments(List.of(fundPaid("2026-02-01", "1000.01", false)))
                                .build())))
                        .engine()
                        .tablesUsed())
                .isEqualTo(withWithholding);
        assertThat(calculate(alex().withdrawals(List.of(withdrawn("2026-02-01", "100", false))))
                        .engine()
                        .tablesUsed())
                .isEqualTo(withWithholding);
        assertThat(RrspTestUtils.CALCULATOR.tablesUsed(Year.of(2026))).isEqualTo(withWithholding);
    }

    /** An empty year is the clock's (2026); a given one stands. */
    @Test
    void anEmptyYearIsTheCurrentOne() {
        var empty = RrspTestUtils.calculate(
                RrspRequest.builder().birthDate(LocalDate.parse("1985-04-02")).build());
        assertThat(empty.year()).isEqualTo(Year.of(2026));
        assertThat(empty.deductionLimit().dollarLimit()).isEqualTo(Money.of(33_810));

        var given = RrspTestUtils.calculate(RrspRequest.builder()
                .year(Year.of(2025))
                .birthDate(LocalDate.parse("1985-04-02"))
                .build());
        assertThat(given.year()).isEqualTo(Year.of(2025));
        assertThat(given.deductionLimit().dollarLimit()).isEqualTo(Money.of(32_490));
    }

    private static final String IN_YEAR = "must be in the year";
    private static final String AFTER_DEATH = "must not be after the date of death";

    private static Set<ValidationError> refusals(RrspRequest.RrspRequestBuilder request) {
        try {
            RrspTestUtils.NORMALIZER.normalize(request.build());
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    private static ValidationError refused(String field, String message) {
        return ValidationError.of(field, message);
    }

    /** Alex with an HBP and an LLP open, so a payment's parts may be designated as their repayments. */
    private static RrspRequest.RrspRequestBuilder alexWithPlans() {
        return alex().homeBuyersPlan(HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(20_000))
                        .completionDate(LocalDate.parse("2021-10-01"))
                        .build())
                .lifelongLearningPlan(LifelongLearningPlan.builder()
                        .eligibleAmountsReceived(Money.of(10_000))
                        .participationPeriodStart(Year.of(2020))
                        .build());
    }

    /** Each dated entry is in the year: its first and last days are, the days beside them aren't. */
    @Test
    void anEntryDatedOutsideTheYearIsRefused() {
        assertThat(refusals(alex().contributions(List.of(paid("2026-01-01", "1"), paid("2026-12-31", "1")))
                        .prppEmployerContributions(List.of(paid("2026-01-01", "1"), paid("2026-12-31", "1")))
                        .withdrawals(List.of(withdrawn("2026-01-01", "1", false), withdrawn("2026-12-31", "1", false)))
                        .otherIncomeReceived(List.of(received("2026-01-01", "1"), received("2026-12-31", "1")))
                        .transitionalPremiumsReceived(List.of(received("2026-01-01", "1"), received("2026-12-31", "1")))
                        .rrifs(List.of(Rrif.builder()
                                .payments(
                                        List.of(fundPaid("2026-01-01", "1", false), fundPaid("2026-12-31", "1", false)))
                                .build()))
                        .departureFromCanada(LocalDate.parse("2026-01-01"))
                        .dateOfDeath(LocalDate.parse("2026-12-31"))))
                .isEmpty();
        assertThat(refusals(alex().departureFromCanada(LocalDate.parse("2026-12-31"))
                        .dateOfDeath(LocalDate.parse("2026-12-31"))))
                .isEmpty();
        assertThat(refusals(alex().dateOfDeath(LocalDate.parse("2026-01-01")))).isEmpty();

        assertThat(refusals(alex().contributions(
                                List.of(paid("2026-06-01", "1"), paid("2025-12-31", "1"), paid("2027-01-01", "1")))
                        .prppEmployerContributions(List.of(paid("2025-12-31", "1"), paid("2027-01-01", "1")))
                        .withdrawals(List.of(withdrawn("2025-12-31", "1", false), withdrawn("2027-01-01", "1", false)))
                        .otherIncomeReceived(List.of(received("2025-12-31", "1"), received("2027-01-01", "1")))
                        .transitionalPremiumsReceived(List.of(received("2025-12-31", "1"), received("2027-01-01", "1")))
                        .rrifs(List.of(
                                Rrif.builder()
                                        .payments(List.of(fundPaid("2026-05-01", "1", false)))
                                        .build(),
                                Rrif.builder()
                                        .payments(List.of(
                                                fundPaid("2026-05-01", "1", false),
                                                fundPaid("2027-01-01", "1", false),
                                                fundPaid("2025-12-31", "1", false)))
                                        .build()))
                        .departureFromCanada(LocalDate.parse("2025-12-31"))
                        .dateOfDeath(LocalDate.parse("2027-01-01"))))
                .containsExactlyInAnyOrder(
                        refused("contributions[1].date", IN_YEAR),
                        refused("contributions[2].date", IN_YEAR),
                        refused("prppEmployerContributions[0].date", IN_YEAR),
                        refused("prppEmployerContributions[1].date", IN_YEAR),
                        refused("withdrawals[0].date", IN_YEAR),
                        refused("withdrawals[1].date", IN_YEAR),
                        refused("otherIncomeReceived[0].date", IN_YEAR),
                        refused("otherIncomeReceived[1].date", IN_YEAR),
                        refused("transitionalPremiumsReceived[0].date", IN_YEAR),
                        refused("transitionalPremiumsReceived[1].date", IN_YEAR),
                        refused("rrifs[1].payments[1].date", IN_YEAR),
                        refused("rrifs[1].payments[2].date", IN_YEAR),
                        refused("departureFromCanada", IN_YEAR),
                        refused("dateOfDeath", IN_YEAR));
        assertThat(refusals(alex().departureFromCanada(LocalDate.parse("2027-01-01"))
                        .dateOfDeath(LocalDate.parse("2025-12-31"))))
                .containsExactlyInAnyOrder(
                        refused("departureFromCanada", IN_YEAR),
                        refused("dateOfDeath", IN_YEAR),
                        refused("departureFromCanada", AFTER_DEATH));
    }

    /**
     * s. 146(5)(a): a premium paid "on or before the day that is 60 days after the end of the year" is deductible for
     * it: to March 1, 2027 for 2026 (to February 29, 2028 for 2027). One of the year's own first 60 days given on last
     * year's return is from January 1 to March 1, 2026 (to February 29 in 2028, a leap year).
     */
    @Test
    void aPremiumOfTheSixtyDaysAfterTheYearOrOfItsFirstSixtyIsInThem() {
        assertThat(refusals(alex().contributionsAfterYear(List.of(paid("2027-01-01", "1"), paid("2027-03-01", "1")))
                        .contributionsReportedLastYear(List.of(reported("2026-01-01"), reported("2026-03-01")))))
                .isEmpty();
        assertThat(refusals(alex().contributionsAfterYear(List.of(paid("2026-12-31", "1"), paid("2027-03-02", "1")))
                        .contributionsReportedLastYear(List.of(reported("2025-12-31"), reported("2026-03-02")))))
                .containsExactlyInAnyOrder(
                        refused("contributionsAfterYear[0].date", "must be in the 60 days after the year"),
                        refused("contributionsAfterYear[1].date", "must be in the 60 days after the year"),
                        refused("contributionsReportedLastYear[0].date", "must be in the year's first 60 days"),
                        refused("contributionsReportedLastYear[1].date", "must be in the year's first 60 days"));

        var in2027 = RrspRequest.builder().year(Year.of(2027)).birthDate(LocalDate.parse("1985-04-02"));
        assertThat(refusals(in2027.contributionsAfterYear(List.of(paid("2028-02-29", "1")))))
                .isEmpty();
        assertThat(refusals(in2027.contributionsAfterYear(List.of(paid("2028-02-29", "1"), paid("2028-03-01", "1")))))
                .containsExactly(refused("contributionsAfterYear[1].date", "must be in the 60 days after the year"));
        var in2028 = RrspRequest.builder().year(Year.of(2028)).birthDate(LocalDate.parse("1985-04-02"));
        assertThat(refusals(in2028.contributionsReportedLastYear(List.of(reported("2028-02-29")))))
                .isEmpty();
        assertThat(refusals(
                        in2028.contributionsReportedLastYear(List.of(reported("2028-02-29"), reported("2028-03-01")))))
                .containsExactly(
                        refused("contributionsReportedLastYear[1].date", "must be in the year's first 60 days"));
    }

    private static ReportedContribution reported(String date) {
        return ReportedContribution.builder()
                .date(LocalDate.parse(date))
                .amount(Money.of(1_000))
                .build();
    }

    /**
     * Of a premium given on last year's return, what was deducted and designated there and what is designated now are
     * at most it: $300 + $200 + $200 + $200 + $100 of $1,000 stands; a cent more in any one of them is refused.
     */
    @Test
    void aReportedPremiumsPartsAreAtMostIt() {
        var whole = reported("2026-02-10")
                .withDeductedLastYear(Money.of(300))
                .withDesignatedLastYear(Money.of(200))
                .withHomeBuyersPlanRepayment(Money.of(200))
                .withLifelongLearningPlanRepayment(Money.of(200))
                .withExcludedWithdrawalRepayment(Money.of(100));
        assertThat(refusals(alexWithPlans().contributionsReportedLastYear(List.of(whole))))
                .isEmpty();

        var over = refused("contributionsReportedLastYear[0].deductedLastYear", "must not be more than the amount");
        for (var past : List.of(
                whole.withDeductedLastYear(Money.of("300.01")),
                whole.withDesignatedLastYear(Money.of("200.01")),
                whole.withHomeBuyersPlanRepayment(Money.of("200.01")),
                whole.withLifelongLearningPlanRepayment(Money.of("200.01")),
                whole.withExcludedWithdrawalRepayment(Money.of("100.01")))) {
            assertThat(refusals(alexWithPlans().contributionsReportedLastYear(List.of(past))))
                    .containsExactly(over);
        }
    }

    /**
     * s. 146.01(3)(a), 146.02(3)(a): a payment's parts designated as repayments, with the part repaying an excluded
     * withdrawal, are at most the payment ($400 + $300 + $300 of $1,000), and nil on one to a spouse's plan ("under
     * which the individual is the annuitant").
     */
    @Test
    void aPaymentsDesignatedPartsAreAtMostItAndNoneOnASpousesPlan() {
        var whole = paid("2026-03-15", "1000")
                .withHomeBuyersPlanRepayment(Money.of(400))
                .withLifelongLearningPlanRepayment(Money.of(300))
                .withExcludedWithdrawalRepayment(Money.of(300));
        assertThat(refusals(alexWithPlans().contributions(List.of(whole)))).isEmpty();
        assertThat(refusals(alexWithPlans()
                        .contributions(List.of(paid("2026-03-15", "1000").withSpousal(true)))))
                .isEmpty();

        String withParts = "must not be more than the amount, with the parts designated";
        String withLlp = "must not be more than the amount, with the LLP's";
        String onSpousal = "must be nil: no repayment is designated of a payment to a spouse's plan";
        assertThat(refusals(
                        alexWithPlans().contributions(List.of(whole.withHomeBuyersPlanRepayment(Money.of("400.01"))))))
                .containsExactly(refused("contributions[0].excludedWithdrawalRepayment", withParts));
        assertThat(refusals(alexWithPlans()
                        .contributions(List.of(whole.withExcludedWithdrawalRepayment(Money.ZERO)
                                .withLifelongLearningPlanRepayment(Money.of("600.01"))))))
                .containsExactly(refused("contributions[0].homeBuyersPlanRepayment", withLlp));
        assertThat(refusals(alexWithPlans()
                        .contributions(List.of(paid("2026-03-15", "1000")))
                        .contributionsAfterYear(
                                List.of(paid("2027-01-15", "1000").withHomeBuyersPlanRepayment(Money.of("1000.01"))))))
                .containsExactly(refused("contributionsAfterYear[0].homeBuyersPlanRepayment", withLlp));
        var spousal = paid("2026-03-15", "1000").withSpousal(true);
        assertThat(refusals(alexWithPlans()
                        .contributions(List.of(
                                spousal.withHomeBuyersPlanRepayment(Money.CENT),
                                spousal.withLifelongLearningPlanRepayment(Money.CENT),
                                spousal.withExcludedWithdrawalRepayment(Money.CENT)))))
                .containsExactlyInAnyOrder(
                        refused("contributions[0].homeBuyersPlanRepayment", onSpousal),
                        refused("contributions[1].homeBuyersPlanRepayment", onSpousal),
                        refused("contributions[2].excludedWithdrawalRepayment", onSpousal));
    }

    /**
     * Nothing of the person's after their death (June 30): no departure, no withdrawal, no payment to their own plans.
     * The day itself stands, as does a payment to the spouse's plan after it (s. 146(5.1): the legal representatives
     * may still pay one).
     */
    @Test
    void nothingOfThePersonsIsAfterTheirDeath() {
        var died = alex().dateOfDeath(LocalDate.parse("2026-06-30"));
        assertThat(refusals(died.departureFromCanada(LocalDate.parse("2026-06-30"))
                        .withdrawals(List.of(withdrawn("2026-06-30", "1", false)))
                        .contributions(List.of(
                                paid("2026-06-30", "1"), paid("2026-07-15", "1").withSpousal(true)))
                        .contributionsAfterYear(List.of(paid("2027-01-15", "1").withSpousal(true)))))
                .isEmpty();

        assertThat(refusals(died.departureFromCanada(LocalDate.parse("2026-07-01"))
                        .withdrawals(List.of(withdrawn("2026-06-30", "1", false), withdrawn("2026-07-01", "1", false)))
                        .contributions(List.of(
                                paid("2026-06-30", "1"),
                                paid("2026-07-15", "1").withSpousal(true),
                                paid("2026-07-01", "1")))
                        .contributionsAfterYear(
                                List.of(paid("2027-01-15", "1").withSpousal(true), paid("2027-01-15", "1")))))
                .containsExactlyInAnyOrder(
                        refused("departureFromCanada", AFTER_DEATH),
                        refused("withdrawals[1].date", AFTER_DEATH),
                        refused("contributions[2].date", AFTER_DEATH),
                        refused("contributionsAfterYear[1].date", AFTER_DEATH));
    }

    /**
     * The plans' facts against the year: a completion date an October 1 (s. 146.01(1) "completion date" (c)), an LLP's
     * period begun by the year, and an amount deemed received at the spouse's death (s. 146.01(7), 146.02(7)) in the
     * year and not after the person's own death or departure, the day of either standing.
     */
    @Test
    void theRepaymentPlansFactsAgainstTheYear() {
        var atDeath = Payment.builder().amount(Money.of(5_000));
        var hbp = HomeBuyersPlan.builder().completionDate(LocalDate.parse("2021-10-01"));
        var llp = LifelongLearningPlan.builder().participationPeriodStart(Year.of(2026));
        assertThat(refusals(alex().dateOfDeath(LocalDate.parse("2026-05-01"))
                        .departureFromCanada(LocalDate.parse("2026-05-01"))
                        .homeBuyersPlan(hbp.eligibleAmountAtSpousesDeath(atDeath.date(LocalDate.parse("2026-05-01"))
                                        .build())
                                .build())
                        .lifelongLearningPlan(
                                llp.eligibleAmountAtSpousesDeath(atDeath.date(LocalDate.parse("2026-01-01"))
                                                .build())
                                        .build())))
                .isEmpty();
        assertThat(refusals(alex().homeBuyersPlan(hbp.eligibleAmountAtSpousesDeath(
                                atDeath.date(LocalDate.parse("2026-12-31")).build())
                        .build())))
                .isEmpty();

        assertThat(refusals(alex().homeBuyersPlan(hbp.completionDate(LocalDate.parse("2021-10-02"))
                                .eligibleAmountAtSpousesDeath(atDeath.date(LocalDate.parse("2025-12-31"))
                                        .build())
                                .build())
                        .lifelongLearningPlan(llp.participationPeriodStart(Year.of(2027))
                                .eligibleAmountAtSpousesDeath(atDeath.date(LocalDate.parse("2027-01-01"))
                                        .build())
                                .build())))
                .containsExactlyInAnyOrder(
                        refused("homeBuyersPlan.completionDate", "must be the completion day, October 1"),
                        refused("homeBuyersPlan.eligibleAmountAtSpousesDeath.date", IN_YEAR),
                        refused("lifelongLearningPlan.participationPeriodStart", "must not be after the year"),
                        refused("lifelongLearningPlan.eligibleAmountAtSpousesDeath.date", IN_YEAR));

        var later = atDeath.date(LocalDate.parse("2026-05-02")).build();
        var plans = alex().homeBuyersPlan(HomeBuyersPlan.builder()
                        .completionDate(LocalDate.parse("2021-10-01"))
                        .eligibleAmountAtSpousesDeath(later)
                        .build())
                .lifelongLearningPlan(LifelongLearningPlan.builder()
                        .participationPeriodStart(Year.of(2020))
                        .eligibleAmountAtSpousesDeath(later)
                        .build());
        assertThat(refusals(plans.departureFromCanada(LocalDate.parse("2026-05-01"))))
                .containsExactlyInAnyOrder(
                        refused(
                                "homeBuyersPlan.eligibleAmountAtSpousesDeath.date",
                                "must not be after the departure from Canada"),
                        refused(
                                "lifelongLearningPlan.eligibleAmountAtSpousesDeath.date",
                                "must not be after the departure from Canada"));
        assertThat(refusals(plans.dateOfDeath(LocalDate.parse("2026-05-01"))))
                .containsExactlyInAnyOrder(
                        refused("homeBuyersPlan.eligibleAmountAtSpousesDeath.date", AFTER_DEATH),
                        refused("lifelongLearningPlan.eligibleAmountAtSpousesDeath.date", AFTER_DEATH));
    }

    /**
     * s. 146.01(3), 146.02(3): a repayment is designated of an eligible amount received, so one designated with no plan
     * open and no such withdrawal in the year is refused, whichever payment carries it.
     */
    @Test
    void aRepaymentIsDesignatedOnlyWithItsPlan() {
        String needsHbp = "needs a Home Buyers' Plan to repay";
        String needsLlp = "needs a Lifelong Learning Plan to repay";
        var hbpPart = paid("2026-03-15", "1000").withHomeBuyersPlanRepayment(Money.CENT);
        var llpPart = paid("2026-03-15", "1000").withLifelongLearningPlanRepayment(Money.CENT);

        assertThat(refusals(alex().contributions(List.of(hbpPart))))
                .containsExactly(refused("homeBuyersPlan", needsHbp));
        assertThat(refusals(alex().contributions(List.of(llpPart))))
                .containsExactly(refused("lifelongLearningPlan", needsLlp));
        assertThat(refusals(alex().contributionsAfterYear(List.of(hbpPart.withDate(LocalDate.parse("2027-01-15"))))
                        .contributionsReportedLastYear(
                                List.of(reported("2026-02-10").withLifelongLearningPlanRepayment(Money.CENT)))))
                .containsExactlyInAnyOrder(
                        refused("homeBuyersPlan", needsHbp), refused("lifelongLearningPlan", needsLlp));
        assertThat(refusals(alex().contributionsAfterYear(List.of(llpPart.withDate(LocalDate.parse("2027-01-15"))))
                        .contributionsReportedLastYear(
                                List.of(reported("2026-02-10").withHomeBuyersPlanRepayment(Money.CENT)))))
                .containsExactlyInAnyOrder(
                        refused("homeBuyersPlan", needsHbp), refused("lifelongLearningPlan", needsLlp));

        // The year's own HBP or LLP withdrawal is a plan to repay; the other's isn't.
        var hbpWithdrawal = HomeBuyersPlanWithdrawal.builder()
                .date(LocalDate.parse("2026-02-01"))
                .amount(Money.of(10_000))
                .build();
        var llpWithdrawal = LifelongLearningPlanWithdrawal.builder()
                .date(LocalDate.parse("2026-02-01"))
                .amount(Money.of(5_000))
                .build();
        assertThat(refusals(alex().withdrawals(List.of(hbpWithdrawal)).contributions(List.of(hbpPart))))
                .isEmpty();
        assertThat(refusals(alex().withdrawals(List.of(llpWithdrawal)).contributions(List.of(llpPart))))
                .isEmpty();
        assertThat(refusals(alex().withdrawals(List.of(llpWithdrawal)).contributions(List.of(hbpPart))))
                .containsExactly(refused("homeBuyersPlan", needsHbp));
        assertThat(refusals(alex().withdrawals(List.of(hbpWithdrawal)).contributions(List.of(llpPart))))
                .containsExactly(refused("lifelongLearningPlan", needsLlp));
    }

    /**
     * The person is born by the year's end, the spouse's premiums are those of the year and the two before (s.
     * 146(8.3)(a)), and a year before the first an RRSP dollar limit is stored for is refused, never worked from a
     * later year's limit.
     */
    @Test
    void theBirthThePremiumYearsAndTheYearItself() {
        assertThat(refusals(RrspRequest.builder().year(Year.of(2026)).birthDate(LocalDate.parse("2026-12-31"))))
                .isEmpty();
        assertThat(refusals(RrspRequest.builder().year(Year.of(2026)).birthDate(LocalDate.parse("2027-01-01"))))
                .containsExactly(refused("birthDate", "must not be after the year"));

        assertThat(refusals(alex().spousalPlans(SpousalPlans.builder()
                        .premiums(Map.of(Year.of(2024), Money.of(1), Year.of(2026), Money.of(1)))
                        .build())))
                .isEmpty();
        assertThat(refusals(alex().spousalPlans(SpousalPlans.builder()
                        .premiums(Map.of(Year.of(2023), Money.of(1), Year.of(2027), Money.of(1)))
                        .build())))
                .containsExactly(refused("spousalPlans.premiums", "must be the year or one of the two before"));

        // The RRSP dollar limit is stored from 2015's; 2014's ($24,270) isn't 2015's ($24,930), so 2014 is refused.
        assertThat(refusals(RrspRequest.builder().year(Year.of(2015)).birthDate(LocalDate.parse("1985-04-02"))))
                .isEmpty();
        assertThat(refusals(RrspRequest.builder().year(Year.of(2014)).birthDate(LocalDate.parse("1985-04-02"))))
                .containsExactly(refused("year", "must be 2015 or later: no earlier year's figures are stored"));
    }

    /**
     * s. 204.2(1.5) L(i)(C): what takes L down was received out of the plans and included in income, so it is among
     * what J counts. $4,000 in July stands with $4,000 received by then (a withdrawal in June and a fund's payment and
     * other income in July); a cent less received, or the receipt only in August, and it is refused.
     */
    @Test
    void whatTakesTheTransitionalPremiumsDownWasReceivedOutOfThePlans() {
        String more = "must not be more than what was received out of the plans by then";
        var year = alex().transitionalPremiums(Money.of(9_000))
                .transitionalPremiumsReceived(List.of(received("2026-07-05", "4000")));

        assertThat(refusals(year.withdrawals(List.of(withdrawn("2026-06-10", "1000", false)))
                        .rrifs(List.of(Rrif.builder()
                                .payments(List.of(fundPaid("2026-07-01", "1000", false)))
                                .build()))
                        .otherIncomeReceived(List.of(received("2026-07-31", "1999.99")))))
                .containsExactly(refused("transitionalPremiumsReceived[0].amount", more));
        assertThat(refusals(year.otherIncomeReceived(
                        List.of(received("2026-07-31", "1999.99"), received("2026-07-31", "0.01")))))
                .isEmpty();
        assertThat(refusals(alex().transitionalPremiums(Money.of(9_000))
                        .transitionalPremiumsReceived(
                                List.of(received("2026-07-05", "4000"), received("2026-09-05", "1")))
                        .otherIncomeReceived(List.of(received("2026-08-01", "4000")))))
                .containsExactlyInAnyOrder(
                        refused("transitionalPremiumsReceived[0].amount", more),
                        refused("transitionalPremiumsReceived[1].amount", more));
    }

    /**
     * The date rules run on a request not yet validated: what is missing is reported as missing by its own constraint,
     * and no date rule trips on it.
     */
    @Test
    void aMissingFieldIsReportedAsMissingAlone() {
        var noDate = Contribution.builder().amount(Money.of(1_000)).build();
        var reported = reported("2026-02-10");
        assertThat(refusals(alexWithPlans()
                                .dateOfDeath(LocalDate.parse("2026-06-30"))
                                .contributions(Arrays.asList(
                                        null,
                                        noDate,
                                        noDate.withDate(LocalDate.parse("2026-03-15"))
                                                .withAmount(null)
                                                .withHomeBuyersPlanRepayment(Money.of(5_000)),
                                        paid("2026-03-15", "1").withHomeBuyersPlanRepayment(null),
                                        paid("2026-03-15", "1").withLifelongLearningPlanRepayment(null),
                                        paid("2026-03-15", "1").withExcludedWithdrawalRepayment(null)))
                                .contributionsAfterYear(Collections.singletonList(null))
                                .contributionsReportedLastYear(Arrays.asList(
                                        null,
                                        reported.withDate(null),
                                        reported.withAmount(null),
                                        reported.withDeductedLastYear(null),
                                        reported.withDesignatedLastYear(null),
                                        reported.withHomeBuyersPlanRepayment(null),
                                        reported.withLifelongLearningPlanRepayment(null),
                                        reported.withExcludedWithdrawalRepayment(null)))
                                .withdrawals(Arrays.asList(
                                        null,
                                        OrdinaryWithdrawal.builder()
                                                .amount(Money.of(1))
                                                .build()))
                                .otherIncomeReceived(Arrays.asList(
                                        null,
                                        Payment.builder().amount(Money.of(1)).build()))
                                .transitionalPremiumsReceived(Arrays.asList(
                                        null,
                                        Payment.builder().amount(Money.of(1)).build(),
                                        Payment.builder()
                                                .date(LocalDate.parse("2026-03-15"))
                                                .build()))
                                .rrifs(Arrays.asList(
                                        null,
                                        Rrif.builder()
                                                .payments(Arrays.asList(
                                                        null,
                                                        RrifPayment.builder()
                                                                .amount(Money.of(1))
                                                                .build()))
                                                .build())))
                        .stream()
                        .map(ValidationError::message)
                        .distinct())
                .containsExactly("must not be null");

        assertThat(refusals(RrspRequest.builder()
                        .year(Year.of(2026))
                        .homeBuyersPlan(HomeBuyersPlan.builder()
                                .eligibleAmountAtSpousesDeath(
                                        Payment.builder().amount(Money.of(1)).build())
                                .build())
                        .lifelongLearningPlan(LifelongLearningPlan.builder()
                                .eligibleAmountAtSpousesDeath(
                                        Payment.builder().amount(Money.of(1)).build())
                                .build())
                        .spousalPlans(SpousalPlans.builder()
                                .premiums(Collections.singletonMap(null, Money.of(1)))
                                .build())))
                .extracting(ValidationError::field)
                .contains(
                        "birthDate",
                        "homeBuyersPlan.completionDate",
                        "homeBuyersPlan.eligibleAmountAtSpousesDeath.date",
                        "lifelongLearningPlan.participationPeriodStart",
                        "lifelongLearningPlan.eligibleAmountAtSpousesDeath.date");

        // Before the normalizer fills the year, and with no request at all, the rule has nothing to hold dates to.
        var rule = new ValidRrspDates.Validator(RrspTestUtils.RULES);
        assertThat(rule.isValid(null, null)).isTrue();
        assertThat(rule.isValid(
                        RrspRequest.builder()
                                .birthDate(LocalDate.parse("1985-04-02"))
                                .contributions(List.of(paid("1999-01-01", "1")))
                                .build(),
                        null))
                .isTrue();

        // Negative amounts and a zero HBP withdrawal are refused on their own fields.
        assertThat(refusals(alex().unusedContributions(Money.of(-1))
                        .otherIncomeReceived(List.of(received("2026-01-01", "-5")))
                        .withdrawals(List.of(HomeBuyersPlanWithdrawal.builder()
                                .date(LocalDate.parse("2026-02-01"))
                                .amount(Money.ZERO)
                                .writtenAgreement(true)
                                .build()))))
                .containsExactlyInAnyOrder(
                        refused("unusedContributions", "must be greater than or equal to 0"),
                        refused("otherIncomeReceived[0].amount", "must be greater than or equal to 0"),
                        refused("withdrawals[0].amount", "must be greater than 0"));
    }

    /**
     * Two same-day excess RRIF payments of $3,000 each from the same fund total $6,000 of excess on that day,
     * crossing the $5,000 tier from 10% to 20%: $300 on the first + $900 on the second = $1,200 total (20% of $6,000).
     */
    @Test
    void sameDayRrifExcessPaymentsWithholdAtCombinedTier() {
        var response = calculate(alex().rrifs(List.of(RrspRequest.Rrif.builder()
                .minimumAmount(Money.ZERO)
                .payments(List.of(
                        RrspRequest.RrifPayment.builder()
                                .date(LocalDate.parse("2026-06-15"))
                                .amount(Money.of(3_000))
                                .build(),
                        RrspRequest.RrifPayment.builder()
                                .date(LocalDate.parse("2026-06-15"))
                                .amount(Money.of(3_000))
                                .build()))
                .build())));

        var payments = response.rrifs().getFirst().payments();
        assertThat(payments).hasSize(2);
        assertThat(payments.get(0).withheld()).isEqualTo(Money.of(300));
        assertThat(payments.get(1).withheld()).isEqualTo(Money.of(900));
    }
}
