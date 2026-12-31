package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.registered.RespTestUtils.calculate;
import static com.jagsits.financial.personal.registered.RespTestUtils.monthEnds;
import static com.jagsits.financial.personal.registered.RespTestUtils.paid;
import static com.jagsits.financial.personal.registered.RespTestUtils.taken;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.testing.TestUtils;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Contribution;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.OtherContribution;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.OtherRefundOfPayments;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Withdrawal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The RESP calculator at whole cases worked by hand from the law before the engine ran, each with its working: the
 * grants where another plan's grants, a refund on the contribution's day or the lifetime limits meet them (Canada
 * Education Savings Act s. 5, 6; Canada Education Savings Regulations s. 1, 2, 4, 10, 11), the excess and the
 * subscriber's share of it (ITA s. 204.9, 204.91) and an EAP's parts on each payment's balances (CESR s. 10; ITA s.
 * 146.1(2)(g.1)). Alex is the subscriber, Sam the beneficiary; each asserts the figures its working gives.
 */
class RespWorkedExamplesTest implements WithAssertions {

    /** Sam, born on the day given, in the year given. */
    private static RespRequest.RespRequestBuilder sam(int year, String born) {
        return RespRequest.builder().year(Year.of(year)).birthDate(day(born));
    }

    /** A contribution to another plan for Sam, with the grants paid on it there. */
    private static OtherContribution other(String date, String amount, String basic, String additional) {
        return OtherContribution.builder()
                .date(day(date))
                .amount(money(amount))
                .basicCesg(money(basic))
                .additionalCesg(money(additional))
                .build();
    }

    private static List<Money> months(String... ends) {
        return Stream.of(ends).map(TestUtils::money).toList();
    }

    /**
     * Sam, 10 at the end of 2026: the year's room $500. Alex contributes $1,000 on April 1, with no grant yet paid in
     * the year for Sam: 20% is $200, within the $500 (CESA s. 5(2)); the January income of $50,000 is within 2026's
     * first threshold ($58,523), so the additional amount is 20% of it within $100: $100 (s. 5(4)). Another subscriber
     * contributes $2,000 to their own plan for Sam on April 2, $400 of grant and $60 of additional amount paid on it:
     * paid after Alex's, they take nothing from it. The plan's CESG $300 on $1,000 assisted; the year's grants, $600,
     * leave no room; the lifetime CESG $760 ($200 + $100 + $400 + $60). Sam's contributions to the year's end $4,500,
     * $45,500 of the limit left; the year's $3,000 is a year of $100 before 16 (CESR s. 4(1)(c)(ii)).
     */
    @Test
    void anotherPlansGrantPaidTheDayAfterTakesNothingFromThisPlans() {
        var response = calculate(sam(2026, "2016-06-20")
                .planOpenedYear(Year.of(2016))
                .adjustedFamilyIncome(money("50000"))
                .benefitYearAdjustedFamilyIncome(money("90000"))
                .priorLifetimeContributions(money("1500"))
                .contributions(List.of(paid("2026-04-01", "1000")))
                .otherContributions(List.of(other("2026-04-02", "2000", "400", "60")))
                .build());

        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("200"));
        assertThat(grants.additionalCesg()).isEqualTo(money("100"));
        assertThat(grants.totalCesg()).isEqualTo(money("300"));
        assertThat(grants.assistedContributions()).isEqualTo(money("1000"));
        assertThat(grants.unusedBasicCesgRoomEnd()).isEqualTo(money("0"));
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(money("760"));
        assertThat(grants.yearsWithMin100BeforeAge16End()).isEqualTo(1);
        assertThat(response.planLimits().contributionsInYear()).isEqualTo(money("1000"));
        assertThat(response.planLimits().lifetimeContributionsEnd()).isEqualTo(money("4500"));
        assertThat(response.planLimits().remainingLifetimeRoom()).isEqualTo(money("45500"));
    }

    /**
     * The same, the other plan's contribution and its grants on April 1, Alex's day. Given as paid in full, the other
     * plan's grant could only have been paid before this plan's of the day, so it is among the grants "paid before that
     * time" (CESA s. 5(2)(b)(iii), (4)(b)(iii)): Alex's 20%, $200, is held to the $500 room less the $400 paid, $100;
     * the additional amount to $100 less the $60 paid, $40. The plan's CESG $140 on $1,000 assisted; no room left; the
     * lifetime CESG $600 ($100 + $40 + $400 + $60); Sam's contributions $4,500, $45,500 left; a year of $100.
     */
    @Test
    void anotherPlansGrantPaidTheSameDayTakesFromThisPlans() {
        var response = calculate(sam(2026, "2016-06-20")
                .planOpenedYear(Year.of(2016))
                .adjustedFamilyIncome(money("50000"))
                .benefitYearAdjustedFamilyIncome(money("90000"))
                .priorLifetimeContributions(money("1500"))
                .contributions(List.of(paid("2026-04-01", "1000")))
                .otherContributions(List.of(other("2026-04-01", "2000", "400", "60")))
                .build());

        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("100"));
        assertThat(grants.additionalCesg()).isEqualTo(money("40"));
        assertThat(grants.totalCesg()).isEqualTo(money("140"));
        assertThat(grants.assistedContributions()).isEqualTo(money("1000"));
        assertThat(grants.unusedBasicCesgRoomEnd()).isEqualTo(money("0"));
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(money("600"));
        assertThat(grants.yearsWithMin100BeforeAge16End()).isEqualTo(1);
        assertThat(response.planLimits().contributionsInYear()).isEqualTo(money("1000"));
        assertThat(response.planLimits().lifetimeContributionsEnd()).isEqualTo(money("4500"));
        assertThat(response.planLimits().remainingLifetimeRoom()).isEqualTo(money("45500"));
    }

    /**
     * Sam, 11, $7,000 of grants paid before 2026, $2,500 of room, a January income of $70,000: between 2026's
     * thresholds, so the additional amount is 10% to $50. January 1, $100: basic $20, additional $10, both within the
     * $200 left of the $7,200 (CESA s. 5(10)), $7,030 paid. January 1, $5,023.41: basic 20% is $1,004.68 (to the cent,
     * half up), within $1,000 less $20, $980; additional $502.34 within $50 less $10, $40. $170 of the $7,200 is left:
     * the additional amount is cut first (s. 5(4) "is increased by"), so basic $170, additional nil. Basic $190,
     * additional $10, $200 in all, the lifetime $7,200; $2,310 of room left; no further contribution earns a basic
     * grant; both contributions assisted, $5,123.41.
     */
    @Test
    void theLifetimeMostCutsEachContributionsGrantAdditionalFirst() {
        var response = calculate(sam(2026, "2015-06-01")
                .planOpenedYear(Year.of(2015))
                .priorLifetimeContributions(money("20000"))
                .priorLifetimeCesg(money("7000"))
                .priorUnusedCesgRoom(money("2000"))
                .adjustedFamilyIncome(money("70000"))
                .contributions(List.of(paid("2026-01-01", "100"), paid("2026-01-01", "5023.41")))
                .build());

        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("190"));
        assertThat(grants.additionalCesg()).isEqualTo(money("10"));
        assertThat(grants.totalCesg()).isEqualTo(money("200"));
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(money("7200"));
        assertThat(grants.unusedBasicCesgRoomEnd()).isEqualTo(money("2310"));
        assertThat(grants.contributionForFullBasicCesg()).isEqualTo(money("0"));
        assertThat(grants.assistedContributions()).isEqualTo(money("5123.41"));
    }

    /**
     * Sam, $6,981.16 of grants paid before 2026, $500 of room, a January income of $70,000 (10%). $100 on February 1:
     * $20 basic and $10 additional, $7,011.16 paid. A further contribution's basic grant can be the year's $500 less
     * $20, $480, within the $188.84 left of the $7,200 (CESA s. 5(10)): $188.84 ÷ 20% = $944.20.
     */
    @Test
    void theContributionForTheFullBasicGrantNearTheLifetimeMost() {
        var response = calculate(sam(2026, "2015-06-01")
                .planOpenedYear(Year.of(2015))
                .priorLifetimeContributions(money("20000"))
                .priorLifetimeCesg(money("6981.16"))
                .adjustedFamilyIncome(money("70000"))
                .contributions(List.of(paid("2026-02-01", "100")))
                .build());

        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("20"));
        assertThat(grants.additionalCesg()).isEqualTo(money("10"));
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(money("7011.16"));
        assertThat(grants.contributionForFullBasicCesg()).isEqualTo(money("944.20"));
    }

    /**
     * Sam, 10, $47,500 contributed before 2026, $5,000 of grants paid, no room carried: the year's room $500. March 1,
     * $2,000: with all the others made by then $49,500, within $50,000: 20%, $400, all of it assisted. June 1, $400 and
     * $200: the day's contributions together make $50,100, past $50,000, so neither earns a grant, though $400 alone
     * would have landed at $49,900 (CESR s. 4(1)(d)'s "all other contributions ... made", taken to the end of the day).
     * Basic grant $400, $100 of room left, the lifetime grants $5,400, no further contribution for the full basic grant
     * (no lifetime room left); a year of $100 before 16. Part X.4: $2,500 of the limit left, the year's $2,600, $100
     * over from June (ITA s. 204.9(1)): seven month-ends, $700, $7.00 (s. 204.91(1)).
     */
    @Test
    void theDaysContributionsTogetherCrossTheLifetimeLimit() {
        var response = calculate(sam(2026, "2016-04-15")
                .planOpenedYear(Year.of(2016))
                .priorLifetimeContributions(money("47500"))
                .priorLifetimeCesg(money("5000"))
                .contributions(
                        List.of(paid("2026-03-01", "2000"), paid("2026-06-01", "400"), paid("2026-06-01", "200")))
                .build());

        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("400"));
        assertThat(grants.assistedContributions()).isEqualTo(money("2000"));
        assertThat(grants.unusedBasicCesgRoomEnd()).isEqualTo(money("100"));
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(money("5400"));
        assertThat(grants.contributionForFullBasicCesg()).isEqualTo(money("0"));
        assertThat(grants.yearsWithMin100BeforeAge16End()).isEqualTo(1);
        assertThat(monthEnds(response))
                .containsExactlyElementsOf(
                        months("0", "0", "0", "0", "0", "100", "100", "100", "100", "100", "100", "100"));
        assertThat(response.overContributionTax().totalExcess()).isEqualTo(money("700"));
        assertThat(response.overContributionTax().tax()).isEqualTo(money("7.00"));
    }

    /**
     * Sam, born March 10, 2026. The benefit year begun July 2025 is the first Sam is born during, and Sam is a
     * qualified dependant throughout April, a whole month in it: $500, with the $25 fee (CESR s. 15), on the income of
     * January to June 2026, $57,000, within 2025's first threshold ($57,375, the year that benefit year begins). The
     * one beginning July 2026: $100, on its own income, $58,000, within 2026's $58,523 (CESA s. 6(2)(a), (b);
     * Interpretation Act s. 35). The year carries both: $600 and the $25.
     */
    @Test
    void twoBondsInTheYearOfBirthEachOnItsOwnIncomeAndThreshold() {
        var response = calculate(sam(2026, "2026-03-10")
                .planOpenedYear(Year.of(2026))
                .adjustedFamilyIncome(money("57000"))
                .benefitYearAdjustedFamilyIncome(money("58000"))
                .includeClbAdminFee(true)
                .build());

        assertThat(response.grants().clb()).isEqualTo(money("600"));
        assertThat(response.grants().clbAdminFee()).isEqualTo(money("25"));
    }

    /**
     * Sam, born February 15, 2023, one of four qualified dependants. The benefit year begun July 2022 is the first Sam
     * is born during (a qualified dependant throughout March). With more than three dependants the income must be less
     * than A + [(B + C + (D × E))/Y] of the year the benefit year begins, 2022 (CESA s. 6(2.1) to (2.3)): F, 2022's
     * first threshold, $50,197; B, C and D, $2,308.27, $2,041.94 and $1,942.55 adjusted for each of 2017 to 2022 at
     * 1.4, 1.5, 2.2, 1.9, 1.0 and 2.4%, from the year before's before rounding, then to the dollar (ITA s. 117.1):
     * $2,559, $2,264, $2,153. A = 50,197 − 2,559/0.122 = 29,221.5902; E = 2; (2,559 + 2,264 + 2,153 × 2)/0.333 =
     * 27,414.4144: the threshold $56,636.0046, unrounded as the Act leaves it. The income of January to June 2023,
     * $56,636, is less: $500, with the $25 fee (CESR s. 15). The one beginning July 2023, on its own income, $60,205:
     * 2023's F $53,359, B, C and D $2,720, $2,406, $2,289; A = 53,359 − 2,720/0.122 = 31,063.9180; (2,720 + 2,406 +
     * 2,289 × 2)/0.333 = 29,141.1411; the threshold $60,205.0592: $100. $600 and the $25, $625 of grants. No
     * contributions: no grant; the year of birth's $500 of room, $2,500 of contributions for the full basic grant.
     */
    @Test
    void theFirstBondOfABenefitYearBegunIn2022ForAFamilyOfFour() {
        var response = calculate(sam(2023, "2023-02-15")
                .planOpenedYear(Year.of(2023))
                .qualifiedDependants(4)
                .adjustedFamilyIncome(money("56636"))
                .benefitYearAdjustedFamilyIncome(money("60205"))
                .includeClbAdminFee(true)
                .build());

        var grants = response.grants();
        assertThat(grants.clb()).isEqualTo(money("600"));
        assertThat(grants.clbAdminFee()).isEqualTo(money("25"));
        assertThat(grants.totalGrants()).isEqualTo(money("625"));
        assertThat(grants.basicCesg()).isEqualTo(money("0"));
        assertThat(grants.unusedBasicCesgRoomEnd()).isEqualTo(money("500"));
        assertThat(grants.contributionForFullBasicCesg()).isEqualTo(money("2500"));
    }

    /**
     * Alex's plan for Sam, 11, holds $4,000 of assisted contributions and a $1,000 grant account; no beneficiary is
     * eligible for an EAP. The January income, $80,000, is between 2026's thresholds: the additional amount is 10% to
     * $50. On May 1 Alex contributes $300 and withdraws $1,000 as a refund of contributions; on August 1, $200. A grant
     * is paid on application (CESA s. 5(1)), after its contribution's day (the calculator's convention), so immediately
     * before the refund the grant account is $1,000 and the assisted contributions $4,000, the day's $300 not yet
     * assisted (CESR s. 1). The refund withdraws $1,000 of them (s. 2(a)) while no one is eligible: $1,000 × 1,000 /
     * 4,000 = $250 repaid (s. 11(1)), and s. 4(3) bars the additional amount from May 1, that day included. The day's
     * $300, not withdrawn: basic $60; August's $200: basic $40. Basic $100, additional none; $500 assisted; the
     * lifetime CESG $1,100.
     */
    @Test
    void aRefundBarsTheAdditionalAmountFromItsOwnDay() {
        var response = calculate(sam(2026, "2015-05-01")
                .adjustedFamilyIncome(money("80000"))
                .priorLifetimeContributions(money("4000"))
                .priorLifetimeCesg(money("1000"))
                .grantAccountBalance(money("1000"))
                .assistedContributionsBalance(money("4000"))
                .contributions(List.of(paid("2026-05-01", "300"), paid("2026-08-01", "200")))
                .withdrawals(List.of(taken("2026-05-01", "1000", Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                        .build()))
                .build());

        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("100"));
        assertThat(grants.additionalCesg()).isEqualTo(money("0"));
        assertThat(grants.totalCesg()).isEqualTo(money("100"));
        assertThat(grants.assistedContributions()).isEqualTo(money("500"));
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(money("1100"));
        assertThat(response.eapApportionment().grantRepayment()).isEqualTo(money("250"));
    }

    /**
     * Sam, 10, no room carried. On February 1 another subscriber contributes $2,500 to a plan whose beneficiaries
     * aren't all siblings: a $500 grant, no additional amount (CESR s. 4(2)), so Sam's year's basic room is used.
     * Alex's plan holds $2,000 of earlier years' contributions on which no grant was paid. The January income, $50,000,
     * is within the first threshold: the additional amount is 20% to $100. Sam's bond is paid into another plan. On May
     * 1 Alex contributes $500 and withdraws $500 as a refund of contributions, none of it the year's. Immediately
     * before the refund the plan holds no assisted contribution (CESR s. 1; the day's grant is paid after it): nothing
     * is repaid (s. 11(1)) or barred (s. 4(3)). It withdraws $500 of the earlier years' unassisted contributions (s. 2
     * leaves their order open; the request says none of the year's, and the calculator takes the day's own last), so
     * the day's $500 is not withdrawn: basic 20% within the $500 room less the $500 paid, none; additional 20%, $100.
     * Basic none, additional $100, $100 in all; $500 assisted; the lifetime CESG $600. The plan's $500 of the year;
     * Sam's to the year's end $5,000, $45,000 of the limit left; no room left; a year of $100 before 16.
     */
    @Test
    void aSameDayRefundOfEarlierYearsContributionsLeavesTheDaysAlone() {
        var response = calculate(sam(2026, "2016-06-20")
                .adjustedFamilyIncome(money("50000"))
                .clbDesignatedPlan(false)
                .priorLifetimeContributions(money("2000"))
                .contributions(List.of(paid("2026-05-01", "500")))
                .otherContributions(List.of(other("2026-02-01", "2500", "500", "0")))
                .withdrawals(List.of(taken("2026-05-01", "500", Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                        .build()))
                .build());

        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("0"));
        assertThat(grants.additionalCesg()).isEqualTo(money("100"));
        assertThat(grants.totalCesg()).isEqualTo(money("100"));
        assertThat(grants.assistedContributions()).isEqualTo(money("500"));
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(money("600"));
        assertThat(grants.unusedBasicCesgRoomEnd()).isEqualTo(money("0"));
        assertThat(grants.yearsWithMin100BeforeAge16End()).isEqualTo(1);
        assertThat(response.eapApportionment().grantRepayment()).isEqualTo(money("0"));
        assertThat(response.planLimits().contributionsInYear()).isEqualTo(money("500"));
        assertThat(response.planLimits().lifetimeContributionsEnd()).isEqualTo(money("5000"));
        assertThat(response.planLimits().remainingLifetimeRoom()).isEqualTo(money("45000"));
    }

    /**
     * Alex's plan for Sam, 10, no room carried (the year's $500), holds $1,000 of earlier years' assisted contributions
     * and a $200 grant account; no beneficiary is eligible for an EAP. The January income, $50,000: the additional
     * amount 20% to $100. Sam's bond is paid into another plan. On May 1 Alex contributes $600 and withdraws $1,300 as
     * a refund of contributions, $300 of it the year's. Immediately before the refund the assisted contributions are
     * the earlier years' $1,000 and the grant account $200 (the day's grant is paid after it). Assisted contributions
     * go first (CESR s. 2(a)): all $1,000, so $200 × 1,000 / 1,000 = $200 is repaid (s. 11(1)), and the additional
     * amount is barred from May 1 (s. 4(3)). The rest, $300, is the year's: $300 of the day's $600. No grant on that
     * part (s. 4(1): "has not been withdrawn"); the $300 left: basic $60, the additional amount barred. Basic $60, $60
     * in all; $300 assisted; the lifetime CESG $260. The plan's $600 of the year; Sam's to the year's end $1,600,
     * $48,400 of the limit left; $440 of room left; a year of $100 before 16.
     */
    @Test
    void aSameDayRefundOfPartOfTheDaysContribution() {
        var response = calculate(sam(2026, "2016-06-20")
                .adjustedFamilyIncome(money("50000"))
                .clbDesignatedPlan(false)
                .priorLifetimeContributions(money("1000"))
                .priorLifetimeCesg(money("200"))
                .grantAccountBalance(money("200"))
                .assistedContributionsBalance(money("1000"))
                .contributions(List.of(paid("2026-05-01", "600")))
                .withdrawals(List.of(taken("2026-05-01", "1300", Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                        .contributionsOfTheYear(money("300"))
                        .build()))
                .build());

        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("60"));
        assertThat(grants.additionalCesg()).isEqualTo(money("0"));
        assertThat(grants.totalCesg()).isEqualTo(money("60"));
        assertThat(grants.assistedContributions()).isEqualTo(money("300"));
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(money("260"));
        assertThat(grants.unusedBasicCesgRoomEnd()).isEqualTo(money("440"));
        assertThat(grants.yearsWithMin100BeforeAge16End()).isEqualTo(1);
        assertThat(response.eapApportionment().grantRepayment()).isEqualTo(money("200"));
        assertThat(response.planLimits().contributionsInYear()).isEqualTo(money("600"));
        assertThat(response.planLimits().lifetimeContributionsEnd()).isEqualTo(money("1600"));
        assertThat(response.planLimits().remainingLifetimeRoom()).isEqualTo(money("48400"));
    }

    /**
     * Sam, 10, no room carried. On February 1 another subscriber contributes $2,500 to a plan whose beneficiaries
     * aren't all siblings: a $500 grant, no additional amount, so Sam's year's basic room is used. Alex's plan holds
     * nothing. The January income, $50,000: the additional amount 20% to $100. Sam's bond is paid into another plan. On
     * May 1 Alex contributes $500 and withdraws $500 as a refund of contributions, all of it the year's; on June 1 Alex
     * contributes $500. Before the refund the plan holds no assisted contribution: nothing repaid (CESR s. 11(1)) or
     * barred (s. 4(3): only "if assisted contributions are withdrawn"). The plan holds no contribution but the day's
     * $500, so the $500 withdrawn is it: no grant on it, basic or additional (s. 4(1)). June 1's $500: basic 20% within
     * the $500 room less the $500 paid, none; additional $100, within $100 less none paid (CESA s. 5(4)(b)(iii) counts
     * only amounts paid). Basic none, additional $100, $100 in all; $500 assisted; the lifetime CESG $600 ($500 +
     * $100). The plan's $1,000 of the year; Sam's to the year's end $3,500, $46,500 of the limit left; no room left; a
     * year of $100 before 16.
     */
    @Test
    void aSameDayRefundOfTheDaysContributionTakesItsGrant() {
        var response = calculate(sam(2026, "2016-06-20")
                .adjustedFamilyIncome(money("50000"))
                .clbDesignatedPlan(false)
                .contributions(List.of(paid("2026-05-01", "500"), paid("2026-06-01", "500")))
                .otherContributions(List.of(other("2026-02-01", "2500", "500", "0")))
                .withdrawals(List.of(taken("2026-05-01", "500", Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                        .contributionsOfTheYear(money("500"))
                        .build()))
                .build());

        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("0"));
        assertThat(grants.additionalCesg()).isEqualTo(money("100"));
        assertThat(grants.totalCesg()).isEqualTo(money("100"));
        assertThat(grants.assistedContributions()).isEqualTo(money("500"));
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(money("600"));
        assertThat(grants.unusedBasicCesgRoomEnd()).isEqualTo(money("0"));
        assertThat(grants.yearsWithMin100BeforeAge16End()).isEqualTo(1);
        assertThat(response.eapApportionment().grantRepayment()).isEqualTo(money("0"));
        assertThat(response.planLimits().contributionsInYear()).isEqualTo(money("1000"));
        assertThat(response.planLimits().lifetimeContributionsEnd()).isEqualTo(money("3500"));
        assertThat(response.planLimits().remainingLifetimeRoom()).isEqualTo(money("46500"));
    }

    /**
     * Sam, 12; no beneficiary eligible for an EAP; a $2,000 grant account, $10,000 assisted. March 15, $2,500: basic
     * grant $500, the whole contribution assisted: the grant account $2,500, assisted $12,500 (CESR s. 1 "assisted
     * contribution"). October 1, $500 refunded, typed for post-secondary education: no one is eligible, so the grant is
     * repaid on it. Assisted first (s. 2(a)): C $500; A/B × C = 2,500/12,500 × 500 = $100 (s. 11(1)). A year of $100
     * before 16 (the refund taken as earlier years' contributions, the request saying none of the year's).
     */
    @Test
    void aRefundRepaysOnTheYearsGrantAndAssistedContribution() {
        var response = calculate(sam(2026, "2014-05-01")
                .planOpenedYear(Year.of(2014))
                .priorLifetimeContributions(money("10000"))
                .priorLifetimeCesg(money("2000"))
                .grantAccountBalance(money("2000"))
                .assistedContributionsBalance(money("10000"))
                .contributions(List.of(paid("2026-03-15", "2500")))
                .withdrawals(
                        List.of(taken("2026-10-01", "500", Withdrawal.Type.PSE).build()))
                .build());

        assertThat(response.grants().basicCesg()).isEqualTo(money("500"));
        assertThat(response.grants().assistedContributions()).isEqualTo(money("2500"));
        assertThat(response.grants().yearsWithMin100BeforeAge16End()).isEqualTo(1);
        assertThat(response.eapApportionment().grantRepayment()).isEqualTo(money("100"));
    }

    /**
     * Alex's plan for Sam, who has $45,000 of contributions from all subscribers in earlier years. On March 10, 2026
     * Alex contributes $4,000 to it, and another subscriber $2,000 to their own plan for Sam. Alex's contribution, with
     * every other made by the end of its day, is $51,000, past the $50,000 (CESR s. 4(1)(d)): no grant; the year's $500
     * of room is left, and no further contribution earns the full basic grant. The excess amount at each month's end is
     * all subscribers' contributions of the year past the $5,000 the limit left (ITA s. 204.9(1)): from March, $6,000,
     * $1,000 over; Alex's share (A/B) × C = 4,000/6,000 × 1,000 = $666.67. On June 15 Alex contributes $600 to another
     * plan for Sam: from June, B $6,600, C $1,600, A $4,600, the share 4,600/6,600 × 1,600 = $1,115.15. T1E-OVP line 3:
     * 3 × 666.67 + 7 × 1,115.15 = $9,806.06; the tax at 1%, $98.06 (s. 204.91(1)); $1,115.15 at the year's end. The
     * plan's own contributions of the year $4,000; all of Sam's to the year's end $51,600. The year's $6,600, none
     * withdrawn, is a year of $100 before 16 (CESR s. 4(1)(c)(ii)).
     */
    @Test
    void theSubscribersShareOfAnExcessAllSubscribersMade() {
        var response = calculate(sam(2026, "2015-05-01")
                .planOpenedYear(Year.of(2015))
                .priorLifetimeContributions(money("45000"))
                .contributions(List.of(paid("2026-03-10", "4000")))
                .otherContributions(List.of(
                        OtherContribution.builder()
                                .date(day("2026-03-10"))
                                .amount(money("2000"))
                                .build(),
                        OtherContribution.builder()
                                .date(day("2026-06-15"))
                                .amount(money("600"))
                                .bySubscriber(true)
                                .build()))
                .build());

        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("0"));
        assertThat(grants.unusedBasicCesgRoomEnd()).isEqualTo(money("500"));
        assertThat(grants.contributionForFullBasicCesg()).isEqualTo(money("0"));
        assertThat(grants.yearsWithMin100BeforeAge16End()).isEqualTo(1);
        assertThat(monthEnds(response))
                .containsExactlyElementsOf(months(
                        "0", "0", "666.67", "666.67", "666.67", "1115.15", "1115.15", "1115.15", "1115.15", "1115.15",
                        "1115.15", "1115.15"));
        var tax = response.overContributionTax();
        assertThat(tax.totalExcess()).isEqualTo(money("9806.06"));
        assertThat(tax.tax()).isEqualTo(money("98.06"));
        assertThat(tax.yearEndExcess()).isEqualTo(money("1115.15"));
        assertThat(response.planLimits().contributionsInYear()).isEqualTo(money("4000"));
        assertThat(response.planLimits().lifetimeContributionsEnd()).isEqualTo(money("51600"));
    }

    /**
     * Sam, 14, $50,000 contributed before 2026; no one eligible for an EAP; a $3,000 grant account, $30,000 assisted.
     * May 1, $300 typed as an excess withdrawn: there is no excess, so it withdraws none (ITA s. 204.91(1)(b)) and
     * isn't "all or part of an excess amount": the grant repaid, 3,000/30,000 × 300 = $30 (CESR s. 11(1)). May 10,
     * $500: the total $50,500, no grant; the year's excess $500. November 2, $500: all of it, the year's excess not
     * over $4,000, so nothing is repaid (s. 11(2)). Month-ends: May to October $500, six, $3,000; November and December
     * nil. Tax $30.00; nil at the year's end.
     */
    @Test
    void aWithdrawalOfAnExcessBeforeThereIsOneRepaysTheGrant() {
        var response = calculate(sam(2026, "2012-06-01")
                .planOpenedYear(Year.of(2012))
                .priorLifetimeContributions(money("50000"))
                .priorLifetimeCesg(money("3000"))
                .grantAccountBalance(money("3000"))
                .assistedContributionsBalance(money("30000"))
                .contributions(List.of(paid("2026-05-10", "500")))
                .withdrawals(List.of(
                        taken("2026-05-01", "300", Withdrawal.Type.EXCESS_WITHDRAWAL)
                                .build(),
                        taken("2026-11-02", "500", Withdrawal.Type.EXCESS_WITHDRAWAL)
                                .build()))
                .build());

        assertThat(response.grants().basicCesg()).isEqualTo(money("0"));
        assertThat(response.eapApportionment().grantRepayment()).isEqualTo(money("30"));
        assertThat(monthEnds(response))
                .containsExactlyElementsOf(
                        months("0", "0", "0", "0", "500", "500", "500", "500", "500", "500", "0", "0"));
        var tax = response.overContributionTax();
        assertThat(tax.totalExcess()).isEqualTo(money("3000"));
        assertThat(tax.tax()).isEqualTo(money("30.00"));
        assertThat(tax.yearEndExcess()).isEqualTo(money("0"));
    }

    /**
     * Sam, 10 in 2026; $49,950 contributed before 2026, and three years before the year of 16 each with $100 of its
     * own. This plan has no transaction in 2026. Alex contributes $100 to another plan of Sam's on March 1 (no grant:
     * with the $49,950 it passes the $50,000, CESR s. 4(1)(d)) and withdraws it on June 1, all of it the year's own.
     * The year's $100 (s. 4(1)(c)(ii)): none left "made to, and not withdrawn from, RESPs": the count stays 3. The
     * excess amount (ITA s. 204.9(1)): from March 1, $100 past the $50 left, $50, all Alex's (A = B). The withdrawal is
     * the subscriber's from an RESP for Sam, so it withdraws the $50 there is on June 1 (s. 204.91(1)(b)): $50 at the
     * ends of March, April and May, none from June. It reduces no contribution made: $50,050 at the year's end. The
     * tax: 1% × $50 × 3 = $1.50.
     */
    @Test
    void anotherPlansRefundUndoesTheYearOf100AndWithdrawsTheExcess() {
        var response = calculate(sam(2026, "2016-01-01")
                .priorLifetimeContributions(money("49950"))
                .yearsWithMin100BeforeAge16(3)
                .otherContributions(List.of(OtherContribution.builder()
                        .date(day("2026-03-01"))
                        .amount(money("100"))
                        .bySubscriber(true)
                        .build()))
                .otherRefundsOfPayments(List.of(OtherRefundOfPayments.builder()
                        .date(day("2026-06-01"))
                        .amount(money("100"))
                        .contributionsOfTheYear(money("100"))
                        .bySubscriber(true)
                        .build()))
                .build());

        assertThat(response.grants().yearsWithMin100BeforeAge16End()).isEqualTo(3);
        assertThat(monthEnds(response))
                .containsExactlyElementsOf(months("0", "0", "50", "50", "50", "0", "0", "0", "0", "0", "0", "0"));
        assertThat(response.overContributionTax().tax()).isEqualTo(money("1.50"));
        assertThat(response.planLimits().lifetimeContributionsEnd()).isEqualTo(money("50050"));
    }

    /**
     * Sam, 19, full time at university, not yet enrolled 13 consecutive weeks; a $4,000 grant account, $8,000 of
     * income. March 27, 2023, $5,000: ITA s. 146.1(2)(g.1)(ii)(A)(II) as it read that day (S.C. 2007, c. 29, s. 18(4)),
     * $5,000; the 12 months ending at it hold only it: not past. C = $12,000 (CESR s. 10(2.2)); grant $5,000 ×
     * 4,000/12,000 = $1,666.67, income $3,333.33; after, $2,333.33 and $4,666.67. March 28, 2023, $3,000: the paragraph
     * as replaced (S.C. 2023, c. 26, s. 39(2), in force that day), $8,000; the 12 months hold March 27's $5,000:
     * $8,000, not past. C = $7,000; grant $3,000 × 2,333.33/7,000 = $1,000.00, income $2,000.00. EAPs $8,000: grant
     * parts $2,666.67, income $5,333.33. The year-end limits: $8,000 and $4,000.
     */
    @Test
    void theEapLimitEitherSideOfItsRiseOnMarch28_2023() {
        var response = calculate(sam(2023, "2004-03-01")
                .beneficiaryEligibleForEap(true)
                .grantAccountBalance(money("4000"))
                .accumulatedIncomeBalance(money("8000"))
                .assistedContributionsBalance(money("20000"))
                .withdrawals(List.of(
                        taken("2023-03-27", "5000", Withdrawal.Type.EAP).build(),
                        taken("2023-03-28", "3000", Withdrawal.Type.EAP).build()))
                .build());

        var parts = response.eapApportionment();
        assertThat(parts.totalEap()).isEqualTo(money("8000"));
        assertThat(parts.cesgPortion()).isEqualTo(money("2666.67"));
        assertThat(parts.incomePortion()).isEqualTo(money("5333.33"));
        assertThat(response.planLimits().eapTwelveMonthLimit()).isEqualTo(money("8000"));
        assertThat(response.planLimits().eapThirteenWeekLimit()).isEqualTo(money("4000"));
    }

    /**
     * Sam, 17 at the end of 2026, at university, enrolled 13 weeks; a $6,000 grant account, $4,000 of income, $5,000 of
     * grant parts in earlier EAPs. CESR s. 4(1)(c)(i) is met ($25,000 of the $30,000 contributed before the year of 16
     * and not withdrawn, in ten years of $100). March 12, $2,000: C = $10,000; grant $2,000 × 6,000/10,000 = $1,200
     * (within the $2,200 left of $7,200, s. 10(2)(b)), income $800; after, $4,800, $3,200, parts $6,200. March 12,
     * $1,000, on the balances after the first: C = $8,000; grant $600 (within $1,000), income $400; after, $4,200,
     * $2,800, $6,800. July 24, $2,500: basic 20%, $500: the grant account $4,700. September 1, $1,000: C = $7,500;
     * grant 1,000 × 4,700/7,500 = $626.67, cut to the $400 left; income 1,000 × 2,800/7,500 = $373.33, nothing
     * refilling the cut. EAPs $4,000: grant parts $2,200, income $1,573.33. Basic grant $500, assisted $2,500, the
     * lifetime grants $6,500; the count of years of $100 the ten given.
     */
    @Test
    void eachEapIsOnTheBalancesTheOnesBeforeItLeft() {
        var response = calculate(sam(2026, "2009-03-01")
                .planOpenedYear(Year.of(2009))
                .priorLifetimeContributions(money("30000"))
                .contributionsBeforeYearOf16NotWithdrawn(money("25000"))
                .yearsWithMin100BeforeAge16(10)
                .priorLifetimeCesg(money("6000"))
                .grantAccountBalance(money("6000"))
                .accumulatedIncomeBalance(money("4000"))
                .assistedContributionsBalance(money("30000"))
                .priorEapCesg(money("5000"))
                .beneficiaryEligibleForEap(true)
                .contributions(List.of(paid("2026-07-24", "2500")))
                .withdrawals(List.of(
                        enrolled("2026-03-12", "2000"), enrolled("2026-03-12", "1000"), enrolled("2026-09-01", "1000")))
                .build());

        var parts = response.eapApportionment();
        assertThat(parts.totalEap()).isEqualTo(money("4000"));
        assertThat(parts.cesgPortion()).isEqualTo(money("2200"));
        assertThat(parts.incomePortion()).isEqualTo(money("1573.33"));
        var grants = response.grants();
        assertThat(grants.basicCesg()).isEqualTo(money("500"));
        assertThat(grants.assistedContributions()).isEqualTo(money("2500"));
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(money("6500"));
        assertThat(grants.yearsWithMin100BeforeAge16End()).isEqualTo(10);
    }

    private static Withdrawal enrolled(String date, String amount) {
        return taken(date, amount, Withdrawal.Type.EAP)
                .enrolledThirteenConsecutiveWeeks(true)
                .build();
    }

    /**
     * 2026 thresholds: $58,523 and $117,045. Adjusted family income $50,000 (&lt;= $58,523): +20% on first $500 = $100
     * Additional CESG + $500 first-year CLB (+ $25 admin fee). Income $80,000 (between $58,523 and $117,045): +10%
     * on first $500 = $50 Additional CESG, $0 CLB.
     */
    @Test
    void additionalCesgTier1AndTier2AndClb() {
        var tier1 = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2022-04-15"))
                .adjustedFamilyIncome(Money.of(50_000))
                .includeClbAdminFee(true)
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-02-01"))
                        .amount(Money.of(2_500))
                        .build()))
                .build());

        assertThat(tier1.grants().basicCesg()).isEqualTo(Money.of(500));
        assertThat(tier1.grants().additionalCesg()).isEqualTo(Money.of(100));
        assertThat(tier1.grants().totalCesg()).isEqualTo(Money.of(600));
        assertThat(tier1.grants().clb()).isEqualTo(Money.of(500));
        assertThat(tier1.grants().clbAdminFee()).isEqualTo(Money.of(25));

        var tier2 = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2022-04-15"))
                .adjustedFamilyIncome(Money.of(80_000))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-02-01"))
                        .amount(Money.of(2_500))
                        .build()))
                .build());

        assertThat(tier2.grants().basicCesg()).isEqualTo(Money.of(500));
        assertThat(tier2.grants().additionalCesg()).isEqualTo(Money.of(50));
        assertThat(tier2.grants().clb()).isEqualTo(Money.ZERO);
    }

    /**
     * ESDC, July 2025 to June 2026: four qualified dependants, adjusted income less than $64,733; five, less than
     * $72,123. CESA s. 6(2.1) with 2025's B, C and D ($2,925, $2,587, $2,461: s. 6(2.2), ITA s. 117.1) and F $57,375:
     * A = $57,375 − $2,925/0.122 = $33,399.590...; four, A + ($2,925 + $2,587 + 2 × $2,461)/0.333 = $64,732.923...;
     * five, + $2,461/0.333 = $72,123.313.... The Act rounds neither, so $64,732.92 qualifies and $64,732.93 doesn't.
     */
    @Test
    void clbThresholdForMoreThanThreeDependantsIndexed() {
        assertThat(clb(4, "64732.92")).isEqualTo(Money.of(500));
        assertThat(clb(4, "64732.93")).isEqualTo(Money.ZERO);
        assertThat(clb(5, "72123.31")).isEqualTo(Money.of(500));
        assertThat(clb(5, "72123.32")).isEqualTo(Money.ZERO);
    }

    private static Money clb(int qualifiedDependants, String adjustedFamilyIncome) {
        return calculate(RespRequest.builder()
                        .year(Year.of(2025))
                        .birthDate(LocalDate.parse("2022-04-15"))
                        .adjustedFamilyIncome(Money.of(adjustedFamilyIncome))
                        .qualifiedDependants(qualifiedDependants)
                        .build())
                .grants()
                .clb();
    }

    /**
     * Turning 16 in 2026 with $1,000 prior contributions, none withdrawn, and 2 years fails CESR s. 4(1)(c); with
     * $2,000 prior contributions, none withdrawn, passes CESR s. 4(1)(c)(i).
     */
    @Test
    void age16And17RuleBlocksCesgWithoutPriorContributions() {
        var blocked = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2010-03-10"))
                .priorLifetimeContributions(Money.of(1_000))
                .contributionsBeforeYearOf16NotWithdrawn(Money.of(1_000))
                .yearsWithMin100BeforeAge16(2)
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-03-01"))
                        .amount(Money.of(2_500))
                        .build()))
                .build());
        assertThat(blocked.grants().basicCesg()).isEqualTo(Money.ZERO);

        var allowed = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2010-03-10"))
                .priorLifetimeContributions(Money.of(2_000))
                .contributionsBeforeYearOf16NotWithdrawn(Money.of(2_000))
                .yearsWithMin100BeforeAge16(0)
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-03-01"))
                        .amount(Money.of(2_500))
                        .build()))
                .build());
        assertThat(allowed.grants().basicCesg()).isEqualTo(Money.of(500));
    }

    /**
     * Pool: $7,200 CESG + $800 CLB + $12,000 accumulated income = $20,000; $5,000 EAP -&gt; 36% CESG ($1,800), 4% CLB
     * ($200), 60% income ($3,000). Non-educational refund of $2,500 out of $10,000 assisted contributions with $2,000
     * grant -&gt; $500 repayment (CESR s. 11(1)).
     */
    @Test
    void eapApportionmentAndNonEducationalGrantRepayment() {
        var eap = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2007-06-01"))
                .grantAccountBalance(Money.of(7_200))
                .clbAccountBalance(Money.of(800))
                .accumulatedIncomeBalance(Money.of(12_000))
                .beneficiaryEligibleForEap(true)
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-09-01"))
                        .amount(Money.of(5_000))
                        .type(Withdrawal.Type.EAP)
                        .build()))
                .build());

        assertThat(eap.eapApportionment().totalEap()).isEqualTo(Money.of(5_000));
        assertThat(eap.eapApportionment().cesgPortion()).isEqualTo(Money.of(1_800));
        assertThat(eap.eapApportionment().clbPortion()).isEqualTo(Money.of(200));
        assertThat(eap.eapApportionment().incomePortion()).isEqualTo(Money.of(3_000));
        assertThat(eap.eapApportionment().grantRepayment()).isEqualTo(Money.ZERO);

        var refund = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2015-06-01"))
                .grantAccountBalance(Money.of(2_000))
                .assistedContributionsBalance(Money.of(10_000))
                .beneficiaryEligibleForEap(false)
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-05-01"))
                        .amount(Money.of(2_500))
                        .type(Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                        .build()))
                .build());

        assertThat(refund.eapApportionment().grantRepayment()).isEqualTo(Money.of(500));
    }

    /**
     * $48,000 prior + $5,000 in March = $3,000 excess for March, April, May (3 months); $3,000 withdrawn in June
     * leaves $0 excess June..Dec. Total excess = $9,000 -&gt; 1% tax = $90.00; lifetime contributions end = $53,000.
     */
    @Test
    void overContributionTaxT1eOvpAndWithdrawalDoesNotRestoreLifetimeLimit() {
        var response = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2015-01-01"))
                .priorLifetimeContributions(Money.of(48_000))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-03-10"))
                        .amount(Money.of(5_000))
                        .build()))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-06-10"))
                        .amount(Money.of(3_000))
                        .type(Withdrawal.Type.EXCESS_WITHDRAWAL)
                        .build()))
                .build());

        assertThat(response.overContributionTax().totalExcess()).isEqualTo(Money.of(9_000));
        assertThat(response.overContributionTax().tax()).isEqualTo(Money.of(90));
        assertThat(response.overContributionTax().yearEndExcess()).isEqualTo(Money.ZERO);
        assertThat(response.planLimits().lifetimeContributionsEnd()).isEqualTo(Money.of(53_000));
    }

    /**
     * $30,000 AIP with $20,000 RRSP deduction and $40,000 prior reductions used: lifetime cap left = $10,000, so
     * reduction = $10,000, taxable AIP = $20,000, 20% additional tax = $4,000 (Form T1172, T1 line 41800).
     */
    @Test
    void aipAdditionalTaxT1172WithRrspRolloverReduction() {
        var response = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("2000-01-01"))
                .aipRrspRolloverDeducted(Money.of(20_000))
                .priorAipRrspReductionsUsed(Money.of(40_000))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-10-01"))
                        .amount(Money.of(30_000))
                        .type(Withdrawal.Type.AIP)
                        .build()))
                .build());

        assertThat(response.aipTax().totalAip()).isEqualTo(Money.of(30_000));
        assertThat(response.aipTax().rrspRolloverReduction()).isEqualTo(Money.of(10_000));
        assertThat(response.aipTax().taxableAip()).isEqualTo(Money.of(20_000));
        assertThat(response.aipTax().additionalTax()).isEqualTo(Money.of(4_000));
    }
}
