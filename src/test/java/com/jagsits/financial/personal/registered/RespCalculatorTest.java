package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.personal.registered.RespTestUtils.monthEnds;
import static com.jagsits.financial.personal.registered.RespTestUtils.paid;
import static com.jagsits.financial.personal.registered.RespTestUtils.taken;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Contribution;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.EducationalProgram;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.OtherContribution;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.OtherEap;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.OtherRefundOfPayments;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Withdrawal;
import com.jagsits.financial.personal.registered.RespCalculator.RespResponse;
import com.jagsits.financial.personal.tax.PersonalTaxRulesTestUtils;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The RESP calculator's year, each case worked from the law before the engine ran (Canada Education Savings Act s. 5,
 * 6; Canada Education Savings Regulations s. 4, 10, 11; ITA s. 146.1, 204.9 to 204.94), without Spring
 * ({@link RespTestUtils}). Sam, the beneficiary, born March 10, 2015, in 2026 unless a case says otherwise. The basic
 * grant is 20% of a contribution within the year's room ($500 a year, at most $1,000 with room carried in) and $7,200
 * in all; the additional amount 20% or 10% of the year's first $500 by the family's income ($58,523 and $117,045 for
 * 2026); the lifetime limit on contributions $50,000.
 */
class RespCalculatorTest implements WithAssertions {

    private static RespRequest.RespRequestBuilder sam() {
        return RespRequest.builder().year(Year.of(2026)).birthDate(LocalDate.parse("2015-03-10"));
    }

    private static RespResponse calculate(RespRequest.RespRequestBuilder request) {
        return RespTestUtils.calculate(request.build());
    }

    private static Set<ValidationError> refusals(RespRequest.RespRequestBuilder request) {
        try {
            RespTestUtils.calculate(request.build());
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    private static ValidationError refused(String field, String message) {
        return ValidationError.of(field, message);
    }

    /**
     * CESA s. 5(2): 20% of the contribution, at most the year's room. $2,500 on March 1 with $500 of room: $500, the
     * room used. The plan's limits: $2,500 of the $50,000, and an EAP's $8,000 and $4,000 (ITA s. 146.1(2)(g.1)(ii)).
     */
    @Test
    void theBasicGrantIsTwentyPercentWithinTheYearsRoom() {
        var response = calculate(sam().contributions(List.of(paid("2026-03-01", "2500"))));

        var grants = response.grants();
        assertThat(grants.basicCesgRoomAvailable()).isEqualTo(Money.of(500));
        assertThat(grants.basicCesg()).isEqualTo(Money.of(500));
        assertThat(grants.additionalCesg()).isEqualTo(Money.ZERO);
        assertThat(grants.totalCesg()).isEqualTo(Money.of(500));
        assertThat(grants.clb()).isEqualTo(Money.ZERO);
        assertThat(grants.clbAdminFee()).isEqualTo(Money.ZERO);
        assertThat(grants.provincialGrant()).isEqualTo(Money.ZERO);
        assertThat(grants.totalGrants()).isEqualTo(Money.of(500));
        assertThat(grants.assistedContributions()).isEqualTo(Money.of(2_500));
        assertThat(grants.contributionForFullBasicCesg()).isEqualTo(Money.ZERO);
        assertThat(grants.unusedBasicCesgRoomEnd()).isEqualTo(Money.ZERO);
        assertThat(grants.lifetimeCesgEnd()).isEqualTo(Money.of(500));
        assertThat(grants.lifetimeClbEnd()).isEqualTo(Money.ZERO);
        assertThat(grants.yearsWithMin100BeforeAge16End()).isEqualTo(1);
        var limits = response.planLimits();
        assertThat(limits.contributionsInYear()).isEqualTo(Money.of(2_500));
        assertThat(limits.lifetimeContributionsEnd()).isEqualTo(Money.of(2_500));
        assertThat(limits.remainingLifetimeRoom()).isEqualTo(Money.of(47_500));
        assertThat(limits.contributionPeriodEnd()).isNull();
        assertThat(limits.terminationYear()).isNull();
        assertThat(limits.withinContributionPeriod()).isTrue();
        assertThat(limits.eapTwelveMonthLimit()).isEqualTo(Money.of(8_000));
        assertThat(limits.eapThirteenWeekLimit()).isEqualTo(Money.of(4_000));
        assertThat(response.year()).isEqualTo(Year.of(2026));
        assertThat(response.engine().version()).isEqualTo("test");
        assertThat(response.engine().tablesUsed()).isEqualTo(RespTestUtils.CALCULATOR.tablesUsed(Year.of(2026)));
        assertThat(response.overContributionTax().tax()).isEqualTo(Money.ZERO);
    }

    /**
     * Room carried in (s. 5(3)): $500 of it with the year's $500 is $1,000, the most a year pays (s. 5(2)(b)(ii)), and
     * $1,500 carried in still $1,000. $2,000 then $1,000 are $400 and $200 of grant, $400 of room left, which $2,000
     * more would earn. A grant is written at the cent, half up ($33.33 earns $6.67); a contribution too small to earn a
     * cent is not an assisted one.
     */
    @Test
    void theYearsRoomWithWhatWasCarriedIn() {
        var carried = calculate(sam().priorUnusedCesgRoom(Money.of(500))
                .contributions(List.of(paid("2026-03-01", "2000"), paid("2026-09-01", "1000"))));
        assertThat(carried.grants().basicCesgRoomAvailable()).isEqualTo(Money.of(1_000));
        assertThat(carried.grants().basicCesg()).isEqualTo(Money.of(600));
        assertThat(carried.grants().unusedBasicCesgRoomEnd()).isEqualTo(Money.of(400));
        assertThat(carried.grants().contributionForFullBasicCesg()).isEqualTo(Money.of(2_000));

        var most = calculate(
                sam().priorUnusedCesgRoom(Money.of(1_500)).contributions(List.of(paid("2026-03-01", "10000"))));
        assertThat(most.grants().basicCesgRoomAvailable()).isEqualTo(Money.of(2_000));
        assertThat(most.grants().basicCesg()).isEqualTo(Money.of(1_000));
        assertThat(most.grants().unusedBasicCesgRoomEnd()).isEqualTo(Money.of(1_000));
        assertThat(most.grants().contributionForFullBasicCesg()).isEqualTo(Money.ZERO);

        var cents = calculate(sam().contributions(List.of(paid("2026-03-01", "33.33"), paid("2026-04-01", "0.02"))));
        assertThat(cents.grants().basicCesg()).isEqualTo(Money.of("6.67"));
        assertThat(cents.grants().assistedContributions()).isEqualTo(Money.of("33.33"));
        // $493.33 of room left: $2,466.65 more earns it, to the cent above.
        assertThat(cents.grants().contributionForFullBasicCesg()).isEqualTo(Money.of("2466.65"));
    }

    /**
     * CESA s. 5(4): on the year's first $500, 20% more where the family's income is at most the first threshold
     * ($58,523), 10% more to the second ($117,045), none past it; for a plan of siblings or one beneficiary alone, and
     * only on an income given. $300 then $300 at 20%: $60, then the $40 left of the $100.
     */
    @Test
    void theAdditionalAmountByTheFamilysIncome() {
        assertThat(additional("58523", true)).isEqualTo(Money.of(100));
        assertThat(additional("58523.01", true)).isEqualTo(Money.of(50));
        assertThat(additional("117045", true)).isEqualTo(Money.of(50));
        assertThat(additional("117045.01", true)).isEqualTo(Money.ZERO);
        assertThat(additional("40000", false)).isEqualTo(Money.ZERO);
        assertThat(calculate(sam().contributions(List.of(paid("2026-03-01", "2500"))))
                        .grants()
                        .additionalCesg())
                .isEqualTo(Money.ZERO);

        var twice = calculate(sam().adjustedFamilyIncome(Money.of(40_000))
                .clbDesignatedPlan(false)
                .contributions(List.of(paid("2026-03-01", "300"), paid("2026-04-01", "300"))));
        assertThat(twice.grants().basicCesg()).isEqualTo(Money.of(120));
        assertThat(twice.grants().additionalCesg()).isEqualTo(Money.of(100));
        assertThat(twice.grants().totalCesg()).isEqualTo(Money.of(220));
        assertThat(twice.grants().totalGrants()).isEqualTo(Money.of(220));
    }

    private static Money additional(String income, boolean siblingsOnly) {
        return calculate(sam().adjustedFamilyIncome(Money.of(income))
                        .siblingsOnly(siblingsOnly)
                        .clbDesignatedPlan(false)
                        .contributions(List.of(paid("2026-03-01", "2500"))))
                .grants()
                .additionalCesg();
    }

    /**
     * CESA s. 5(10): $7,200 in all. With $7,000 paid before, a $2,500 contribution earns the $200 left, basic, and no
     * additional amount; with $6,650 before, the basic $500 whole and $50 of the additional $100 (a convention: the
     * additional amount is what the limit cuts first). Nothing more can be earned.
     */
    @Test
    void theGrantsStopAtTheLifetimeMost() {
        var low = sam().adjustedFamilyIncome(Money.of(40_000)).clbDesignatedPlan(false);

        var nearly =
                calculate(low.priorLifetimeCesg(Money.of(7_000)).contributions(List.of(paid("2026-03-01", "2500"))));
        assertThat(nearly.grants().basicCesg()).isEqualTo(Money.of(200));
        assertThat(nearly.grants().additionalCesg()).isEqualTo(Money.ZERO);
        assertThat(nearly.grants().lifetimeCesgEnd()).isEqualTo(Money.of(7_200));
        assertThat(nearly.grants().contributionForFullBasicCesg()).isEqualTo(Money.ZERO);

        var cut = calculate(low.priorLifetimeCesg(Money.of(6_650)));
        assertThat(cut.grants().basicCesg()).isEqualTo(Money.of(500));
        assertThat(cut.grants().additionalCesg()).isEqualTo(Money.of(50));
        assertThat(cut.grants().lifetimeCesgEnd()).isEqualTo(Money.of(7_200));

        // $6,900 before and $100 earned: $200 of the $7,200 is left, less than the year's room, so $1,000 more.
        var room =
                calculate(sam().priorLifetimeCesg(Money.of(6_900)).contributions(List.of(paid("2026-03-01", "500"))));
        assertThat(room.grants().basicCesg()).isEqualTo(Money.of(100));
        assertThat(room.grants().contributionForFullBasicCesg()).isEqualTo(Money.of(1_000));
    }

    /**
     * CESA s. 5(1): for a beneficiary "less than 17 years of age at the end of the preceding year". Born in 2009, 16
     * at the end of 2025: a grant in 2026, where CESR s. 4(1)(c) asks $2,000 contributed and not withdrawn before the
     * year of 16, or $100 a year in four years before it. Born in 2008, 17 at the end of 2025: none, and no room.
     */
    @Test
    void theGrantIsForABeneficiaryUnder17AtTheEndOfTheYearBefore() {
        var seventeen = RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2009-06-01"))
                .priorLifetimeContributions(Money.of(2_000))
                .contributions(List.of(paid("2026-03-01", "2500")));

        assertThat(calculate(seventeen
                                .contributionsBeforeYearOf16NotWithdrawn(Money.of(2_000))
                                .yearsWithMin100BeforeAge16(0))
                        .grants()
                        .basicCesg())
                .isEqualTo(Money.of(500));
        var neither = calculate(seventeen
                .contributionsBeforeYearOf16NotWithdrawn(Money.of("1999.99"))
                .yearsWithMin100BeforeAge16(3));
        assertThat(neither.grants().basicCesg()).isEqualTo(Money.ZERO);
        assertThat(neither.grants().assistedContributions()).isEqualTo(Money.ZERO);
        assertThat(neither.grants().basicCesgRoomAvailable()).isEqualTo(Money.of(500));
        assertThat(neither.grants().contributionForFullBasicCesg()).isEqualTo(Money.ZERO);
        // The years of $100 are counted before the year of 16: none is added at 17.
        assertThat(neither.grants().yearsWithMin100BeforeAge16End()).isEqualTo(3);
        assertThat(calculate(seventeen.yearsWithMin100BeforeAge16(4)).grants().basicCesg())
                .isEqualTo(Money.of(500));

        var eighteen = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2008-12-31"))
                .priorUnusedCesgRoom(Money.of(500))
                .contributions(List.of(paid("2026-03-01", "2500"))));
        assertThat(eighteen.grants().basicCesgRoomAvailable()).isEqualTo(Money.ZERO);
        assertThat(eighteen.grants().basicCesg()).isEqualTo(Money.ZERO);
        assertThat(eighteen.grants().unusedBasicCesgRoomEnd()).isEqualTo(Money.ZERO);
    }

    /**
     * CESR s. 4(1)(c) counts what was contributed before the year of 16 "and not withdrawn": $2,500 of it less a $600
     * refund of those contributions on February 1 leaves $1,900, so March's contribution earns nothing; refunded in
     * April, after it, the grant stands.
     */
    @Test
    void aRefundOfTheEarlyContributionsCanCostTheGrantAt16() {
        var sixteen = RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2010-06-01"))
                .beneficiaryEligibleForEap(true)
                .contributionsBeforeYearOf16NotWithdrawn(Money.of(2_500))
                .priorLifetimeContributions(Money.of(2_500))
                .yearsWithMin100BeforeAge16(1)
                .contributions(List.of(paid("2026-03-01", "2500")));

        var before = calculate(sixteen.withdrawals(List.of(taken("2026-02-01", "600", Withdrawal.Type.PSE)
                .contributionsBeforeYearOf16(Money.of(600))
                .build())));
        assertThat(before.grants().basicCesg()).isEqualTo(Money.ZERO);

        var after = calculate(sixteen.withdrawals(List.of(taken("2026-04-01", "600", Withdrawal.Type.PSE)
                .contributionsBeforeYearOf16(Money.of(600))
                .build())));
        assertThat(after.grants().basicCesg()).isEqualTo(Money.of(500));

        // Another plan's refund of them counts the same (they are withdrawn from RESPs).
        var other = calculate(sixteen.withdrawals(List.of())
                .otherRefundsOfPayments(List.of(OtherRefundOfPayments.builder()
                        .date(LocalDate.parse("2026-02-01"))
                        .amount(Money.of(600))
                        .contributionsBeforeYearOf16(Money.of(600))
                        .build())));
        assertThat(other.grants().basicCesg()).isEqualTo(Money.ZERO);
    }

    /**
     * A beneficiary not resident in Canada earns no grant (CESA s. 7(c)) and no new room (s. 5(3) B), though the room
     * carried in stays.
     */
    @Test
    void aNonResidentBeneficiaryEarnsNoGrantAndNoNewRoom() {
        var response = calculate(sam().residentInCanada(false)
                .priorUnusedCesgRoom(Money.of(300))
                .contributions(List.of(paid("2026-03-01", "2500"))));

        assertThat(response.grants().basicCesgRoomAvailable()).isEqualTo(Money.of(300));
        assertThat(response.grants().basicCesg()).isEqualTo(Money.ZERO);
        assertThat(response.grants().unusedBasicCesgRoomEnd()).isEqualTo(Money.of(300));
        assertThat(response.grants().contributionForFullBasicCesg()).isEqualTo(Money.ZERO);
        assertThat(response.grants().totalGrants()).isEqualTo(Money.ZERO);
    }

    /**
     * ITA s. 146.1(2)(h), (i): contributions through the 31st year after the plan was entered into and the plan ended
     * by the 35th (the 35th and the 40th for a specified plan). Opened in 1995, 2026 is the last year to contribute,
     * 2030 the plan's last; opened in 1994 the year is past the period and a contribution in it is refused.
     */
    @Test
    void theContributionPeriodAndThePlansLastYear() {
        var within = calculate(sam().planOpenedYear(Year.of(1995)).contributions(List.of(paid("2026-03-01", "2500"))));
        assertThat(within.planLimits().contributionPeriodEnd()).isEqualTo(Year.of(2026));
        assertThat(within.planLimits().terminationYear()).isEqualTo(Year.of(2030));
        assertThat(within.planLimits().withinContributionPeriod()).isTrue();
        assertThat(within.grants().basicCesg()).isEqualTo(Money.of(500));

        var past = calculate(sam().planOpenedYear(Year.of(1994)));
        assertThat(past.planLimits().contributionPeriodEnd()).isEqualTo(Year.of(2025));
        assertThat(past.planLimits().withinContributionPeriod()).isFalse();
        assertThat(past.grants().contributionForFullBasicCesg()).isEqualTo(Money.ZERO);
        assertThat(refusals(sam().planOpenedYear(Year.of(1994))
                        .contributions(List.of(paid("2026-01-15", "1"), paid("2026-03-01", "1")))))
                .extracting(ValidationError::field)
                .containsExactlyInAnyOrder("contributions[0]", "contributions[1]");

        var specified = calculate(sam().planOpenedYear(Year.of(1991)).specifiedPlan(true));
        assertThat(specified.planLimits().contributionPeriodEnd()).isEqualTo(Year.of(2026));
        assertThat(specified.planLimits().terminationYear()).isEqualTo(Year.of(2031));
        assertThat(refusals(sam().planOpenedYear(Year.of(1990))
                        .specifiedPlan(true)
                        .contributions(List.of(paid("2026-03-01", "1")))))
                .extracting(ValidationError::field)
                .containsExactly("contributions[0]");
    }

    /**
     * ITA s. 204.9(1), 204.91(1): the year's contributions past what the $50,000 left are the excess, taxed 1% a month
     * on what of the subscriber's share is still in the plans at each month's end. $49,000 before the year and $2,000
     * on July 10: $1,000 over for six months, $6,000, $60. CESR s. 4(1)(d): no grant on a contribution that takes the
     * total past the limit. $1,000 withdrawn as the excess on September 5 leaves July's and August's, $20.
     */
    @Test
    void contributionsPastTheLifetimeLimitAreTaxedAMonthAndEarnNoGrant() {
        var year =
                sam().priorLifetimeContributions(Money.of(49_000)).contributions(List.of(paid("2026-07-10", "2000")));

        var response = calculate(year);
        assertThat(response.grants().basicCesg()).isEqualTo(Money.ZERO);
        assertThat(response.grants().assistedContributions()).isEqualTo(Money.ZERO);
        assertThat(response.planLimits().lifetimeContributionsEnd()).isEqualTo(Money.of(51_000));
        assertThat(response.planLimits().remainingLifetimeRoom()).isEqualTo(Money.ZERO);
        assertThat(monthEnds(response).subList(0, 6)).containsOnly(Money.ZERO);
        assertThat(monthEnds(response).subList(6, 12)).containsOnly(Money.of(1_000));
        assertThat(response.overContributionTax().totalExcess()).isEqualTo(Money.of(6_000));
        assertThat(response.overContributionTax().tax()).isEqualTo(Money.of(60));
        assertThat(response.overContributionTax().yearEndExcess()).isEqualTo(Money.of(1_000));

        var withdrawn = calculate(year.withdrawals(List.of(
                taken("2026-09-05", "1000", Withdrawal.Type.EXCESS_WITHDRAWAL).build())));
        assertThat(monthEnds(withdrawn).subList(6, 8)).containsOnly(Money.of(1_000));
        assertThat(monthEnds(withdrawn).subList(8, 12)).containsOnly(Money.ZERO);
        assertThat(withdrawn.overContributionTax().tax()).isEqualTo(Money.of(20));
        assertThat(withdrawn.overContributionTax().yearEndExcess()).isEqualTo(Money.ZERO);
        // The withdrawal restores none of the limit (s. 204.9(1): every contribution made counts).
        assertThat(withdrawn.planLimits().remainingLifetimeRoom()).isEqualTo(Money.ZERO);

        // A contribution that reaches the limit exactly is within it.
        var exact = calculate(
                sam().priorLifetimeContributions(Money.of(49_000)).contributions(List.of(paid("2026-07-10", "1000"))));
        assertThat(exact.grants().basicCesg()).isEqualTo(Money.of(200));
        assertThat(exact.overContributionTax().tax()).isEqualTo(Money.ZERO);
    }

    /**
     * An excess carried in from last year's end stays taxed until withdrawn: $500 all year, $6,000, $60. The
     * subscriber's share of a year's excess is (A/B) × C (s. 204.9(1)): of $2,000 over ($48,000 before, $1,000 here
     * and $3,000 by another subscriber into another plan), a quarter, $500; where the other plan's contribution is the
     * subscriber's own, all $2,000.
     */
    @Test
    void theExcessCarriedInAndTheSubscribersShare() {
        var carried =
                calculate(sam().priorLifetimeContributions(Money.of(50_500)).priorYearEndExcess(Money.of(500)));
        assertThat(monthEnds(carried)).containsOnly(Money.of(500));
        assertThat(carried.overContributionTax().tax()).isEqualTo(Money.of(60));

        var other = OtherContribution.builder()
                .date(LocalDate.parse("2026-01-20"))
                .amount(Money.of(3_000))
                .build();
        var shared = calculate(sam().priorLifetimeContributions(Money.of(48_000))
                .contributions(List.of(paid("2026-01-10", "1000")))
                .otherContributions(List.of(other)));
        assertThat(monthEnds(shared)).containsOnly(Money.of(500));
        assertThat(shared.planLimits().lifetimeContributionsEnd()).isEqualTo(Money.of(52_000));
        // January 10's $1,000 is within the limit when made; the other plan's later contribution takes none of it.
        assertThat(shared.grants().basicCesg()).isEqualTo(Money.of(200));

        var own = calculate(sam().priorLifetimeContributions(Money.of(48_000))
                .contributions(List.of(paid("2026-01-10", "1000")))
                .otherContributions(List.of(other.toBuilder().bySubscriber(true).build())));
        assertThat(monthEnds(own)).containsOnly(Money.of(2_000));
        assertThat(own.overContributionTax().tax()).isEqualTo(Money.of(240));

        // The subscriber's refund from the other plan withdraws the excess there is (s. 204.91(1)(b)); another's not.
        var refund = OtherRefundOfPayments.builder()
                .date(LocalDate.parse("2026-03-05"))
                .amount(Money.of(300));
        var refunded = calculate(sam().priorLifetimeContributions(Money.of(50_500))
                .priorYearEndExcess(Money.of(500))
                .otherRefundsOfPayments(List.of(refund.bySubscriber(true).build())));
        assertThat(monthEnds(refunded).subList(0, 2)).containsOnly(Money.of(500));
        assertThat(monthEnds(refunded).subList(2, 12)).containsOnly(Money.of(200));
        var notTheirs = calculate(sam().priorLifetimeContributions(Money.of(50_500))
                .priorYearEndExcess(Money.of(500))
                .otherRefundsOfPayments(List.of(refund.bySubscriber(false).build())));
        assertThat(monthEnds(notTheirs)).containsOnly(Money.of(500));
    }

    /**
     * A grant paid in another plan in respect of the beneficiary is among those "paid before that time" (CESA s.
     * 5(2)(b)(iii), (4)(b)(iii), (10)): $300 of basic grant and $60 of additional paid there on February 1 leave $200
     * of the year's $500 and $40 of the $100 for this plan's contribution of March 1, and count in the $7,200. One
     * given past what the Act can pay on its contribution is refused.
     */
    @Test
    void anotherPlansGrantsUseTheYearsRoom() {
        var response = calculate(sam().adjustedFamilyIncome(Money.of(40_000))
                .clbDesignatedPlan(false)
                .otherContributions(List.of(OtherContribution.builder()
                        .date(LocalDate.parse("2026-02-01"))
                        .amount(Money.of(1_500))
                        .basicCesg(Money.of(300))
                        .additionalCesg(Money.of(60))
                        .build()))
                .contributions(List.of(paid("2026-03-01", "2500"))));

        assertThat(response.grants().basicCesg()).isEqualTo(Money.of(200));
        assertThat(response.grants().additionalCesg()).isEqualTo(Money.of(40));
        assertThat(response.grants().lifetimeCesgEnd()).isEqualTo(Money.of(600));
        assertThat(response.grants().unusedBasicCesgRoomEnd()).isEqualTo(Money.ZERO);
        assertThat(response.planLimits().contributionsInYear()).isEqualTo(Money.of(2_500));
        assertThat(response.planLimits().lifetimeContributionsEnd()).isEqualTo(Money.of(4_000));

        assertThat(refusals(sam().otherContributions(List.of(OtherContribution.builder()
                        .date(LocalDate.parse("2026-02-01"))
                        .amount(Money.of(1_000))
                        .basicCesg(Money.of("200.01"))
                        .additionalCesg(Money.of("100.01"))
                        .build()))))
                .containsExactlyInAnyOrder(
                        refused(
                                "otherContributions[0].basicCesg",
                                "is more than the $200 CESA s. 5(2) can pay on the contribution"),
                        refused(
                                "otherContributions[0].additionalCesg",
                                "is more than the $100 CESA s. 5(4) can pay on the contribution"));
        assertThat(refusals(sam().otherContributions(List.of(
                        OtherContribution.builder()
                                .date(LocalDate.parse("2026-03-01"))
                                .amount(Money.of(400))
                                .basicCesg(Money.of(80))
                                .additionalCesg(Money.of("80.01"))
                                .build(),
                        OtherContribution.builder()
                                .date(LocalDate.parse("2026-04-01"))
                                .amount(Money.of(6_000))
                                .basicCesg(Money.of("1000.01"))
                                .build()))))
                .containsExactlyInAnyOrder(
                        refused(
                                "otherContributions[0].additionalCesg",
                                "is more than the $80 CESA s. 5(4) can pay on the contribution"),
                        refused(
                                "otherContributions[1].basicCesg",
                                "is more than the $1000 CESA s. 5(2) can pay on the contribution"));
        assertThat(refusals(sam().otherContributions(List.of(OtherContribution.builder()
                        .date(LocalDate.parse("2026-02-01"))
                        .amount(Money.of(1_000))
                        .basicCesg(Money.of(200))
                        .additionalCesg(Money.of(100))
                        .build()))))
                .isEmpty();
    }

    /**
     * The years of $100 (CESR s. 4(1)(c)(ii)) count a year before that of 16 in which at least $100 was contributed
     * and not withdrawn: $100 counts, $99.99 doesn't, nor $100 of which $1 is refunded in the year.
     */
    @Test
    void aYearOfOneHundredDollarsBeforeTheYearOf16() {
        assertThat(calculate(sam().yearsWithMin100BeforeAge16(2).contributions(List.of(paid("2026-03-01", "100"))))
                        .grants()
                        .yearsWithMin100BeforeAge16End())
                .isEqualTo(3);
        assertThat(calculate(sam().contributions(List.of(paid("2026-03-01", "99.99"))))
                        .grants()
                        .yearsWithMin100BeforeAge16End())
                .isZero();
        assertThat(calculate(sam().beneficiaryEligibleForEap(true)
                                .contributions(List.of(paid("2026-03-01", "100")))
                                .withdrawals(List.of(taken("2026-06-01", "1", Withdrawal.Type.PSE)
                                        .contributionsOfTheYear(Money.of(1))
                                        .build())))
                        .grants()
                        .yearsWithMin100BeforeAge16End())
                .isZero();
    }

    /** An empty year is the clock's (2026); the Ontario beneficiary has no provincial grant. */
    @Test
    void anEmptyYearIsTheCurrentOne() {
        var response = RespTestUtils.calculate(
                RespRequest.builder().birthDate(LocalDate.parse("2015-03-10")).build());

        assertThat(response.year()).isEqualTo(Year.of(2026));
        assertThat(response.grants().provincialGrant()).isEqualTo(Money.ZERO);
        assertThat(RespTestUtils.PROVINCES.all()).hasSize(1);
    }

    /** A plan with $2,000 in its grant account, $500 of bonds and $1,500 of income: $4,000 for an EAP. */
    private static RespRequest.RespRequestBuilder samsPlan() {
        return sam().beneficiaryEligibleForEap(true)
                .clbDesignatedPlan(false)
                .grantAccountBalance(Money.of(2_000))
                .clbAccountBalance(Money.of(500))
                .accumulatedIncomeBalance(Money.of(1_500));
    }

    private static Withdrawal eap(String date, String amount) {
        return taken(date, amount, Withdrawal.Type.EAP).build();
    }

    /**
     * CESR s. 10: each account's part of an EAP is the payment times the account over the total available. $1,000 of
     * $4,000: $125 of the bonds, $500 of the grants, $375 of the income. The rest the same day, $3,000, takes all that
     * is left; a cent more than the total available (s. 10(2.2)) would pay out contributions, which an EAP
     * never is (ITA s. 146.1(1): "other than a refund of payments"), so it is refused.
     */
    @Test
    void anEapTakesEachAccountsShare() {
        var first = calculate(samsPlan().withdrawals(List.of(eap("2026-09-01", "1000"))));
        var parts = first.eapApportionment();
        assertThat(parts.totalEap()).isEqualTo(Money.of(1_000));
        assertThat(parts.clbPortion()).isEqualTo(Money.of(125));
        assertThat(parts.cesgPortion()).isEqualTo(Money.of(500));
        assertThat(parts.incomePortion()).isEqualTo(Money.of(375));
        assertThat(parts.provincialGrantPortion()).isEqualTo(Money.ZERO);
        assertThat(parts.grantRepayment()).isEqualTo(Money.ZERO);
        assertThat(parts.clbRepayment()).isEqualTo(Money.ZERO);

        var all = calculate(samsPlan().withdrawals(List.of(eap("2026-09-01", "1000"), eap("2026-09-01", "3000"))));
        assertThat(all.eapApportionment().totalEap()).isEqualTo(Money.of(4_000));
        assertThat(all.eapApportionment().clbPortion()).isEqualTo(Money.of(500));
        assertThat(all.eapApportionment().cesgPortion()).isEqualTo(Money.of(2_000));
        assertThat(all.eapApportionment().incomePortion()).isEqualTo(Money.of(1_500));

        assertThat(refusals(samsPlan().withdrawals(List.of(eap("2026-09-01", "1000"), eap("2026-09-01", "3000.01")))))
                .containsExactly(refused(
                        "withdrawals[1].amount", "is more than the $3000 available for an EAP (CESR s. 10(2.2))"));

        // A province's grants are an account too: $1,000 of them makes $5,000, a fifth each of a $1,000 payment's.
        var provincial = calculate(
                samsPlan().provincialGrantBalance(Money.of(1_000)).withdrawals(List.of(eap("2026-09-01", "1000"))));
        assertThat(provincial.eapApportionment().provincialGrantPortion()).isEqualTo(Money.of(200));
        assertThat(provincial.eapApportionment().cesgPortion()).isEqualTo(Money.of(400));
        assertThat(provincial.eapApportionment().clbPortion()).isEqualTo(Money.of(100));
        assertThat(provincial.eapApportionment().incomePortion()).isEqualTo(Money.of(300));
    }

    /**
     * CESR s. 10(3): no grant or bond in an EAP to a beneficiary not resident in Canada, so $1,500 of income is all
     * there is; and no grant once $7,200 of it has been paid out in EAPs (s. 10(2)(b)), the last of it cut at the
     * $7,200: with $7,000 paid out before, a $4,000 payment's $2,000 of grant is $200.
     */
    @Test
    void anEapsGrantsAreForAResidentAndStopAtTheLifetimeMost() {
        var away = calculate(samsPlan().residentInCanada(false).withdrawals(List.of(eap("2026-09-01", "1000"))));
        assertThat(away.eapApportionment().incomePortion()).isEqualTo(Money.of(1_000));
        assertThat(away.eapApportionment().cesgPortion()).isEqualTo(Money.ZERO);
        assertThat(away.eapApportionment().clbPortion()).isEqualTo(Money.ZERO);
        assertThat(refusals(samsPlan().residentInCanada(false).withdrawals(List.of(eap("2026-09-01", "1500.01")))))
                .containsExactly(refused(
                        "withdrawals[0].amount", "is more than the $1500 available for an EAP (CESR s. 10(2.2))"));

        var nearly =
                calculate(samsPlan().priorEapCesg(Money.of(7_000)).withdrawals(List.of(eap("2026-09-01", "4000"))));
        assertThat(nearly.eapApportionment().cesgPortion()).isEqualTo(Money.of(200));
        assertThat(nearly.eapApportionment().clbPortion()).isEqualTo(Money.of(500));
        assertThat(nearly.eapApportionment().incomePortion()).isEqualTo(Money.of(1_500));

        var paidOut =
                calculate(samsPlan().priorEapCesg(Money.of(7_200)).withdrawals(List.of(eap("2026-09-01", "2000"))));
        assertThat(paidOut.eapApportionment().cesgPortion()).isEqualTo(Money.ZERO);
        assertThat(paidOut.eapApportionment().clbPortion()).isEqualTo(Money.of(500));
        assertThat(paidOut.eapApportionment().incomePortion()).isEqualTo(Money.of(1_500));
        // An EAP from a plan with nothing in it is no payment of any account.
        var empty = calculate(sam().beneficiaryEligibleForEap(true).withdrawals(List.of(eap("2026-09-01", "0"))));
        assertThat(empty.eapApportionment().incomePortion()).isEqualTo(Money.ZERO);
    }

    /** A plan with $20,000 of income, so only s. 146.1(2)(g.1)'s limits bind. */
    private static RespRequest.RespRequestBuilder richPlan(String born) {
        return RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse(born))
                .beneficiaryEligibleForEap(true)
                .clbDesignatedPlan(false)
                .accumulatedIncomeBalance(Money.of(20_000));
    }

    /** Born March 1, 2010: 16 in 2026, where CESR s. 4(1)(c)'s two figures are asked. */
    private static RespRequest.RespRequestBuilder sixteenIn2026() {
        return richPlan("2010-03-01")
                .contributionsBeforeYearOf16NotWithdrawn(Money.ZERO)
                .yearsWithMin100BeforeAge16(0);
    }

    private static final String PAST_THE_LIMIT =
            "with the other EAPs in the period ending at it, $8,000, more than $8,000 (s. 146.1(2)(g.1)(ii))";

    /**
     * ITA s. 146.1(2)(g.1)(ii)(A): until enrolled 13 consecutive weeks in a qualifying program, the EAPs of the 12
     * months ending at the payment are at most $8,000, another plan's among them: one a year before to the day counts,
     * one the day before that doesn't. Enrolled 13 weeks, no limit; with the Minister's greater amount, that amount.
     */
    @Test
    void theEapsOfTwelveMonthsBeforeThirteenWeeksEnrolled() {
        assertThat(refusals(richPlan("2008-01-01").withdrawals(List.of(eap("2026-03-01", "8000")))))
                .isEmpty();
        assertThat(refusals(richPlan("2008-01-01").withdrawals(List.of(eap("2026-03-01", "8000.01")))))
                .containsExactly(refused("withdrawals[0].amount", PAST_THE_LIMIT));
        assertThat(refusals(richPlan("2008-01-01")
                        .withdrawals(List.of(eap("2026-03-01", "5000"), eap("2026-04-01", "3000.01")))))
                .containsExactly(refused("withdrawals[1].amount", PAST_THE_LIMIT));
        assertThat(refusals(richPlan("2008-01-01")
                        .withdrawals(List.of(eap("2026-03-02", "5000"), eap("2026-03-02", "4000")))))
                .containsExactly(refused(
                        "withdrawals[1].amount",
                        "with the other EAPs in the period ending at it, $9,000, more than $8,000 (s."
                                + " 146.1(2)(g.1)(ii))"));
        var other = OtherEap.builder().amount(Money.CENT);
        assertThat(refusals(richPlan("2008-01-01")
                        .otherEaps(List.of(
                                other.date(LocalDate.parse("2025-03-01")).build()))
                        .withdrawals(List.of(eap("2026-03-01", "8000")))))
                .containsExactly(refused("withdrawals[0].amount", PAST_THE_LIMIT));
        assertThat(refusals(richPlan("2008-01-01")
                        .otherEaps(List.of(
                                other.date(LocalDate.parse("2025-02-28")).build(),
                                other.date(LocalDate.parse("2026-03-02")).build()))
                        .withdrawals(List.of(eap("2026-03-01", "8000")))))
                .isEmpty();

        // Past the limit and past what the plan holds ($20,000): refused once, for the limit.
        assertThat(refusals(richPlan("2008-01-01").withdrawals(List.of(eap("2026-03-01", "20000.01")))))
                .containsExactly(refused(
                        "withdrawals[0].amount",
                        "with the other EAPs in the period ending at it, $20,000, more than $8,000 (s."
                                + " 146.1(2)(g.1)(ii))"));

        var enrolled = taken("2026-03-01", "15000", Withdrawal.Type.EAP)
                .enrolledThirteenConsecutiveWeeks(true)
                .build();
        assertThat(calculate(richPlan("2008-01-01").withdrawals(List.of(enrolled)))
                        .eapApportionment()
                        .incomePortion())
                .isEqualTo(Money.of(15_000));

        var approved = calculate(richPlan("2008-01-01")
                .approvedEapLimit(Money.of(10_000))
                .withdrawals(List.of(eap("2026-03-01", "10000"))));
        assertThat(approved.eapApportionment().incomePortion()).isEqualTo(Money.of(10_000));
        assertThat(approved.planLimits().eapTwelveMonthLimit()).isEqualTo(Money.of(10_000));
        assertThat(approved.planLimits().eapThirteenWeekLimit()).isEqualTo(Money.of(10_000));
        // One the Minister approved below the Act's own changes nothing.
        assertThat(calculate(richPlan("2008-01-01").approvedEapLimit(Money.of(3_000)))
                        .planLimits()
                        .eapThirteenWeekLimit())
                .isEqualTo(Money.of(4_000));
    }

    /**
     * s. 146.1(2)(g.1)(i)(B), (ii)(B): a specified educational program's EAP is for a beneficiary 16 or older, and the
     * EAPs of the 13 weeks ending at it are at most $4,000: $3,000 on March 1 and $1,000.01 on May 31, 13 weeks later,
     * are past it; on June 1 March's is out of the period. The limits were $5,000 and $2,500 before March 28, 2023.
     */
    @Test
    void aSpecifiedProgramsEapsOfThirteenWeeks() {
        var specified = taken("2026-03-01", "3000", Withdrawal.Type.EAP).program(EducationalProgram.SPECIFIED);
        String past = "with the other EAPs in the period ending at it, $4,000, more than $4,000 (s. 146.1(2)(g.1)(ii))";

        assertThat(refusals(richPlan("2008-01-01")
                        .withdrawals(List.of(specified.amount(Money.of(4_000)).build()))))
                .isEmpty();
        assertThat(refusals(richPlan("2008-01-01")
                        .withdrawals(
                                List.of(specified.amount(Money.of("4000.01")).build()))))
                .containsExactly(refused("withdrawals[0].amount", past));
        var march = specified.amount(Money.of(3_000)).build();
        assertThat(refusals(richPlan("2008-01-01")
                        .withdrawals(List.of(
                                march,
                                specified
                                        .date(LocalDate.parse("2026-05-31"))
                                        .amount(Money.of("1000.01"))
                                        .build()))))
                .containsExactly(refused("withdrawals[1].amount", past));
        assertThat(refusals(richPlan("2008-01-01")
                        .withdrawals(List.of(
                                march,
                                specified
                                        .date(LocalDate.parse("2026-06-01"))
                                        .amount(Money.of("1000.01"))
                                        .build()))))
                .isEmpty();

        // 16 on March 1, 2026: an EAP that day, none the day before, whatever its amount.
        String under16 = "a specified educational program's EAP is for a beneficiary 16 or older";
        var onBirthday = taken("2026-03-01", "100", Withdrawal.Type.EAP).program(EducationalProgram.SPECIFIED);
        assertThat(refusals(sixteenIn2026().withdrawals(List.of(onBirthday.build()))))
                .isEmpty();
        assertThat(refusals(sixteenIn2026()
                        .withdrawals(List.of(onBirthday
                                .date(LocalDate.parse("2026-02-28"))
                                .amount(Money.of(9_000))
                                .build()))))
                .containsExactly(refused("withdrawals[0].program", under16));

        var before = RespRequest.builder()
                .year(Year.of(2023))
                .birthDate(LocalDate.parse("2005-01-01"))
                .beneficiaryEligibleForEap(true)
                .clbDesignatedPlan(false)
                .accumulatedIncomeBalance(Money.of(20_000));
        assertThat(refusals(before.withdrawals(List.of(eap("2023-03-27", "5000.01")))))
                .containsExactly(refused(
                        "withdrawals[0].amount",
                        "with the other EAPs in the period ending at it, $5,000, more than $5,000 (s."
                                + " 146.1(2)(g.1)(ii))"));
        assertThat(refusals(before.withdrawals(List.of(taken("2023-03-27", "2501", Withdrawal.Type.EAP)
                        .program(EducationalProgram.SPECIFIED)
                        .build()))))
                .containsExactly(refused(
                        "withdrawals[0].amount",
                        "with the other EAPs in the period ending at it, $2,501, more than $2,500 (s."
                                + " 146.1(2)(g.1)(ii))"));
        assertThat(refusals(before.withdrawals(List.of(eap("2023-03-28", "5000.01")))))
                .isEmpty();
        assertThat(calculate(before).planLimits().eapTwelveMonthLimit()).isEqualTo(Money.of(8_000));
    }

    /**
     * What an EAP could still be on a day, as the plan's withdrawals read it: the limit less the period's payments,
     * within what the plan holds. $8,000 less March 1's $3,000 on April 1, and on March 1 itself after its payment;
     * no limit once enrolled 13 weeks, so the $17,000 left; $4,000 in a specified program, none under 16.
     */
    @Test
    void theRoomForAFurtherEap() {
        var request = richPlan("2008-01-01")
                .withdrawals(List.of(eap("2026-03-01", "3000")))
                .build();
        var calculator = RespTestUtils.CALCULATOR;

        assertThat(calculator.eapRoom(request, LocalDate.parse("2026-02-01"), EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(8_000));
        assertThat(calculator.eapRoom(request, LocalDate.parse("2026-03-01"), EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(5_000));
        assertThat(calculator.eapRoom(request, LocalDate.parse("2026-04-01"), EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(5_000));
        assertThat(calculator.eapRoom(request, LocalDate.parse("2026-04-01"), EducationalProgram.QUALIFYING, true))
                .isEqualTo(Money.of(17_000));
        assertThat(calculator.eapRoom(request, LocalDate.parse("2026-04-01"), EducationalProgram.SPECIFIED, false))
                .isEqualTo(Money.of(1_000));
        assertThat(calculator.eapRoom(
                        richPlan("2015-03-10").build(),
                        LocalDate.parse("2026-04-01"),
                        EducationalProgram.SPECIFIED,
                        false))
                .isEqualTo(Money.ZERO);
        // What is dated on or after the day asked about isn't yet in the plan: December's entries change nothing.
        var later = richPlan("2008-01-01")
                .contributions(List.of(paid("2026-12-01", "100")))
                .otherContributions(List.of(OtherContribution.builder()
                        .date(LocalDate.parse("2026-12-01"))
                        .amount(Money.of(100))
                        .build()))
                .otherRefundsOfPayments(List.of(OtherRefundOfPayments.builder()
                        .date(LocalDate.parse("2026-12-01"))
                        .amount(Money.of(100))
                        .build()))
                .withdrawals(List.of(
                        eap("2026-03-01", "3000"),
                        taken("2026-12-01", "50", Withdrawal.Type.PSE).build(),
                        eap("2026-12-02", "1000")))
                .build();
        assertThat(calculator.eapRoom(later, LocalDate.parse("2026-04-01"), EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(5_000));
        assertThat(calculator.eapRoom(later, LocalDate.parse("2026-12-01"), EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(5_000));
        // Another plan's EAP of the period counts; the plan's $1,500 binds where it is less than the limit leaves.
        var withOther = richPlan("2008-01-01")
                .otherEaps(List.of(OtherEap.builder()
                        .date(LocalDate.parse("2026-01-15"))
                        .amount(Money.of(2_000))
                        .build()))
                .build();
        assertThat(calculator.eapRoom(withOther, LocalDate.parse("2026-04-01"), EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(6_000));
        assertThat(calculator.eapRoom(
                        samsPlan().residentInCanada(false).build(),
                        LocalDate.parse("2026-04-01"),
                        EducationalProgram.QUALIFYING,
                        false))
                .isEqualTo(Money.of(1_500));
    }

    /** A plan with $10,000 of assisted contributions and $2,000 of grants on them. */
    private static RespRequest.RespRequestBuilder assistedPlan() {
        return sam().clbDesignatedPlan(false)
                .priorLifetimeContributions(Money.of(10_000))
                .assistedContributionsBalance(Money.of(10_000))
                .grantAccountBalance(Money.of(2_000));
    }

    /**
     * CESR s. 11(1): a refund of assisted contributions while no beneficiary is eligible for an EAP repays the grants
     * in their proportion: $5,000 of $10,000, half the $2,000. More refunded than was assisted repays all of it. With
     * a beneficiary eligible, nothing is repaid, whatever the refund is called.
     */
    @Test
    void aRefundOfAssistedContributionsRepaysTheirGrants() {
        var half = calculate(assistedPlan()
                .withdrawals(List.of(taken("2026-05-01", "5000", Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                        .build())));
        assertThat(half.eapApportionment().grantRepayment()).isEqualTo(Money.of(1_000));
        assertThat(half.eapApportionment().totalEap()).isEqualTo(Money.ZERO);

        var all = calculate(assistedPlan()
                .withdrawals(List.of(
                        taken("2026-05-01", "12000", Withdrawal.Type.PSE).build())));
        assertThat(all.eapApportionment().grantRepayment()).isEqualTo(Money.of(2_000));

        var eligible = calculate(assistedPlan()
                .beneficiaryEligibleForEap(true)
                .withdrawals(List.of(taken("2026-05-01", "5000", Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                        .build())));
        assertThat(eligible.eapApportionment().grantRepayment()).isEqualTo(Money.ZERO);
        // The second of two refunds repays on what the first left: $1,000 of the $2,000, then $500 of the $1,000.
        var twice = calculate(assistedPlan()
                .withdrawals(List.of(
                        taken("2026-05-01", "5000", Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                                .build(),
                        taken("2026-06-01", "2500", Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                                .build())));
        assertThat(twice.eapApportionment().grantRepayment()).isEqualTo(Money.of(1_500));
    }

    /**
     * CESR s. 4(3): no additional amount from the day assisted contributions were withdrawn where no one was eligible:
     * of $300 contributed on April 1 and on June 1 around a refund of May 1, only April's earns the additional 20%. The
     * same from the year's start where there was such a withdrawal in either of the two years before, and from the day
     * of one from another of the beneficiary's plans, that day included.
     */
    @Test
    void noAdditionalAmountAfterAssistedContributionsAreWithdrawn() {
        var low = assistedPlan().adjustedFamilyIncome(Money.of(40_000));

        var refunded = calculate(low.contributions(List.of(paid("2026-04-01", "300"), paid("2026-06-01", "300")))
                .withdrawals(List.of(taken("2026-05-01", "1000", Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                        .build())));
        assertThat(refunded.grants().basicCesg()).isEqualTo(Money.of(120));
        assertThat(refunded.grants().additionalCesg()).isEqualTo(Money.of(60));

        var earlier = calculate(assistedPlan()
                .adjustedFamilyIncome(Money.of(40_000))
                .assistedContributionsWithdrawnInTwoPrecedingYears(true)
                .contributions(List.of(paid("2026-01-01", "300"))));
        assertThat(earlier.grants().basicCesg()).isEqualTo(Money.of(60));
        assertThat(earlier.grants().additionalCesg()).isEqualTo(Money.ZERO);

        var elsewhere = calculate(assistedPlan()
                .adjustedFamilyIncome(Money.of(40_000))
                .otherAssistedContributionsWithdrawalDate(LocalDate.parse("2026-06-01"))
                .contributions(List.of(paid("2026-05-31", "100"), paid("2026-06-01", "100"))));
        assertThat(elsewhere.grants().additionalCesg()).isEqualTo(Money.of(20));
        // The earlier of this plan's withdrawal (May 1) and another's (June 1) bars: none on May 15's contribution.
        var both = calculate(assistedPlan()
                .adjustedFamilyIncome(Money.of(40_000))
                .otherAssistedContributionsWithdrawalDate(LocalDate.parse("2026-06-01"))
                .contributions(List.of(paid("2026-05-15", "100")))
                .withdrawals(List.of(taken("2026-05-01", "1000", Withdrawal.Type.NON_EDUCATIONAL_REFUND)
                        .build())));
        assertThat(both.grants().additionalCesg()).isEqualTo(Money.ZERO);
        // A refund while a beneficiary is eligible bars nothing.
        var eligible = calculate(assistedPlan()
                .adjustedFamilyIncome(Money.of(40_000))
                .beneficiaryEligibleForEap(true)
                .contributions(List.of(paid("2026-06-01", "300")))
                .withdrawals(
                        List.of(taken("2026-05-01", "1000", Withdrawal.Type.PSE).build())));
        assertThat(eligible.grants().additionalCesg()).isEqualTo(Money.of(60));
    }

    /**
     * CESR s. 11(2), 4(3)(c): a withdrawal of an excess repays nothing where the year's excess is at most $4,000:
     * $49,000 before and $3,000 on July 10 is $2,000 over, and $2,000 withdrawn as that excess repays none. A cent
     * more than the excess isn't the excess: it repays its share of the grants, $2,000 × $2,000.01 / $10,000 = $400.
     * With $6,000 contributed the year's excess is $5,000, past the $4,000, and withdrawing it repays $1,000.
     */
    @Test
    void anExcessWithdrawnWithinFourThousandDollarsRepaysNoGrant() {
        var plan = sam().clbDesignatedPlan(false)
                .priorLifetimeContributions(Money.of(49_000))
                .assistedContributionsBalance(Money.of(10_000))
                .grantAccountBalance(Money.of(2_000))
                .contributions(List.of(paid("2026-07-10", "3000")));

        var excepted = calculate(plan.withdrawals(List.of(
                taken("2026-08-01", "2000", Withdrawal.Type.EXCESS_WITHDRAWAL).build())));
        assertThat(excepted.eapApportionment().grantRepayment()).isEqualTo(Money.ZERO);
        assertThat(excepted.overContributionTax().yearEndExcess()).isEqualTo(Money.ZERO);

        var more = calculate(plan.withdrawals(List.of(taken("2026-08-01", "2000.01", Withdrawal.Type.EXCESS_WITHDRAWAL)
                .build())));
        assertThat(more.eapApportionment().grantRepayment()).isEqualTo(Money.of(400));

        var large = calculate(sam().clbDesignatedPlan(false)
                .priorLifetimeContributions(Money.of(49_000))
                .assistedContributionsBalance(Money.of(10_000))
                .grantAccountBalance(Money.of(2_000))
                .contributions(List.of(paid("2026-07-10", "6000")))
                .withdrawals(List.of(taken("2026-08-01", "5000", Withdrawal.Type.EXCESS_WITHDRAWAL)
                        .build())));
        assertThat(large.eapApportionment().grantRepayment()).isEqualTo(Money.of(1_000));
    }

    /**
     * A contribution refunded the day it is made earns no grant on what the refund took of it (CESR s. 4(1): "has not
     * been withdrawn"): of $2,500 on March 1, $1,500 returned that day leaves $1,000, $200 of grant. A refund reaches
     * the day's own contribution only past the year's earlier ones: with $1,000 of January still there, a $1,500 refund
     * of the year's takes January's first and $500 of March's, leaving $2,000, $400.
     */
    @Test
    void aContributionRefundedTheSameDayEarnsOnWhatIsLeft() {
        var eligible = sam().beneficiaryEligibleForEap(true).priorUnusedCesgRoom(Money.of(500));
        var sameDay = taken("2026-03-01", "1500", Withdrawal.Type.PSE).contributionsOfTheYear(Money.of(1_500));

        var alone = calculate(
                eligible.contributions(List.of(paid("2026-03-01", "2500"))).withdrawals(List.of(sameDay.build())));
        assertThat(alone.grants().basicCesg()).isEqualTo(Money.of(200));
        assertThat(alone.grants().assistedContributions()).isEqualTo(Money.of(1_000));

        var earlier = calculate(sam().beneficiaryEligibleForEap(true)
                .priorUnusedCesgRoom(Money.of(500))
                .contributions(List.of(paid("2026-01-10", "1000"), paid("2026-03-01", "2500")))
                .withdrawals(List.of(sameDay.build())));
        // January's $1,000 earned $200 when made; March's $2,000 left earns $400.
        assertThat(earlier.grants().basicCesg()).isEqualTo(Money.of(600));
    }

    /** A plan opened in 2010 for a beneficiary born in 2000, with grants, bonds and income to pay out. */
    private static RespRequest.RespRequestBuilder maturePlan() {
        return RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2000-01-01"))
                .planOpenedYear(Year.of(2010))
                .clbDesignatedPlan(false)
                .grantAccountBalance(Money.of(2_000))
                .clbAccountBalance(Money.of(500))
                .accumulatedIncomeBalance(Money.of(12_000));
    }

    private static Withdrawal.WithdrawalBuilder aip(String amount) {
        return taken("2026-06-01", amount, Withdrawal.Type.AIP);
    }

    /**
     * ITA s. 204.94(2): 20% of the accumulated income payments, less what was contributed to an RRSP and deducted, to
     * $50,000 in all. $10,000 with $4,000 so deducted: $6,000, $1,200. With $48,000 of the $50,000 used before, $2,000
     * reduces it; one not eligible for the reduction pays on the whole.
     */
    @Test
    void theAdditionalTaxOnAnAccumulatedIncomePayment() {
        var response = calculate(maturePlan()
                .aipRrspRolloverDeducted(Money.of(4_000))
                .withdrawals(List.of(aip("10000").build())));
        assertThat(response.aipTax().totalAip()).isEqualTo(Money.of(10_000));
        assertThat(response.aipTax().rrspRolloverReduction()).isEqualTo(Money.of(4_000));
        assertThat(response.aipTax().taxableAip()).isEqualTo(Money.of(6_000));
        assertThat(response.aipTax().additionalTax()).isEqualTo(Money.of(1_200));

        var used = calculate(maturePlan()
                .aipRrspRolloverDeducted(Money.of(4_000))
                .priorAipRrspReductionsUsed(Money.of(48_000))
                .withdrawals(List.of(aip("10000").build())));
        assertThat(used.aipTax().rrspRolloverReduction()).isEqualTo(Money.of(2_000));
        assertThat(used.aipTax().additionalTax()).isEqualTo(Money.of(1_600));

        var none = calculate(maturePlan()
                .aipRrspRolloverDeducted(Money.of(4_000))
                .eligibleForAipRrspRollover(false)
                .withdrawals(List.of(aip("10000").build())));
        assertThat(none.aipTax().rrspRolloverReduction()).isEqualTo(Money.ZERO);
        assertThat(none.aipTax().additionalTax()).isEqualTo(Money.of(2_000));
        // More deducted than was paid reduces it to nil, no further; with no payment there is no tax.
        var whole = calculate(maturePlan()
                .aipRrspRolloverDeducted(Money.of(15_000))
                .withdrawals(List.of(aip("10000").build())));
        assertThat(whole.aipTax().rrspRolloverReduction()).isEqualTo(Money.of(10_000));
        assertThat(whole.aipTax().additionalTax()).isEqualTo(Money.ZERO);
        assertThat(calculate(maturePlan()).aipTax().additionalTax()).isEqualTo(Money.ZERO);
    }

    /**
     * CESR s. 11(3)(c), (4): an accumulated income payment makes the grants and bonds repayable, the lesser of them (Y)
     * and (C × Y)/(Y + G), C the property's fair market value and G the provincial amounts. With no value given, all
     * $2,500, each account its own. With C = $1,500 and G = $500: $1,500 × $2,500 / $3,000 = $1,250, $1,000 of it the
     * grants' (four fifths) and $250 the bonds'.
     */
    @Test
    void anAccumulatedIncomePaymentRepaysTheGrantsAndBonds() {
        var all = calculate(maturePlan().withdrawals(List.of(aip("10000").build())));
        assertThat(all.eapApportionment().grantRepayment()).isEqualTo(Money.of(2_000));
        assertThat(all.eapApportionment().clbRepayment()).isEqualTo(Money.of(500));

        var part = calculate(maturePlan()
                .provincialGrantBalance(Money.of(500))
                .withdrawals(List.of(
                        aip("10000").propertyFairMarketValue(Money.of(1_500)).build())));
        assertThat(part.eapApportionment().grantRepayment()).isEqualTo(Money.of(1_000));
        assertThat(part.eapApportionment().clbRepayment()).isEqualTo(Money.of(250));

        // A value past the accounts and the province's repays the accounts whole, no more.
        var past = calculate(maturePlan()
                .provincialGrantBalance(Money.of(500))
                .withdrawals(List.of(
                        aip("10000").propertyFairMarketValue(Money.of(90_000)).build())));
        assertThat(past.eapApportionment().grantRepayment()).isEqualTo(Money.of(2_000));
        assertThat(past.eapApportionment().clbRepayment()).isEqualTo(Money.of(500));
        // A plan with no grants or bonds has nothing to repay.
        var bare = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2000-01-01"))
                .planOpenedYear(Year.of(2010))
                .accumulatedIncomeBalance(Money.of(12_000))
                .withdrawals(List.of(aip("10000").build())));
        assertThat(bare.eapApportionment().grantRepayment()).isEqualTo(Money.ZERO);
    }

    /**
     * ITA s. 146.1(2)(d.1)(iii): an accumulated income payment where each beneficiary is 21 and not eligible for an
     * EAP and the payment is after the plan's ninth year, or in the year the plan must end (its 35th). Refused: at 20;
     * while eligible; in the plan's ninth year. The year the plan ends permits it though the beneficiary is 20.
     */
    @Test
    void whenAnAccumulatedIncomePaymentIsPermitted() {
        String refusal = "is an accumulated income payment s. 146.1(2)(d.1)(iii) doesn't permit";
        var young = RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2005-06-02"))
                .accumulatedIncomeBalance(Money.of(12_000));

        assertThat(refusals(maturePlan().withdrawals(List.of(aip("100").build()))))
                .isEmpty();
        assertThat(refusals(maturePlan()
                        .planOpenedYear(null)
                        .withdrawals(List.of(aip("100").build()))))
                .isEmpty();
        assertThat(refusals(maturePlan()
                        .planOpenedYear(Year.of(2016))
                        .withdrawals(List.of(aip("100").build()))))
                .isEmpty();
        assertThat(refusals(maturePlan()
                        .planOpenedYear(Year.of(2017))
                        .withdrawals(List.of(aip("100").build()))))
                .containsExactly(refused("withdrawals[0]", refusal));
        assertThat(refusals(maturePlan()
                        .beneficiaryEligibleForEap(true)
                        .withdrawals(List.of(aip("100").build()))))
                .containsExactly(refused("withdrawals[0]", refusal));
        // 21 on June 2, 2026: June 1's payment is a day early.
        assertThat(refusals(young.withdrawals(List.of(aip("100").build()))))
                .containsExactly(refused("withdrawals[0]", refusal));
        assertThat(refusals(young.withdrawals(
                        List.of(aip("100").date(LocalDate.parse("2026-06-02")).build()))))
                .isEmpty();
        assertThat(refusals(young.planOpenedYear(Year.of(1991))
                        .beneficiaryEligibleForEap(true)
                        .withdrawals(List.of(aip("100").build()))))
                .isEmpty();
        assertThat(refusals(young.planOpenedYear(Year.of(1986))
                        .specifiedPlan(true)
                        .beneficiaryEligibleForEap(true)
                        .withdrawals(List.of(aip("100").build()))))
                .isEmpty();
    }

    /**
     * CESA s. 6(2): $500 for the first benefit year the family's income is within the first threshold, $100 for each
     * later one, in a plan of siblings, for a resident, on an income given; CESR s. 15 adds $25 with
     * the first where asked. The benefit year beginning July 2026 is judged on its own income where given.
     */
    @Test
    void theCanadaLearningBond() {
        var low = sam().adjustedFamilyIncome(Money.of(40_000));

        var first = calculate(low.includeClbAdminFee(true));
        assertThat(first.grants().clb()).isEqualTo(Money.of(500));
        assertThat(first.grants().clbAdminFee()).isEqualTo(Money.of(25));
        assertThat(first.grants().totalGrants()).isEqualTo(Money.of(525));
        assertThat(first.grants().lifetimeClbEnd()).isEqualTo(Money.of(500));
        var later = calculate(low.priorLifetimeClb(Money.of(500)));
        assertThat(later.grants().clb()).isEqualTo(Money.of(100));
        assertThat(later.grants().clbAdminFee()).isEqualTo(Money.ZERO);
        // The benefit years give $2,000 at most (the $500 and fifteen of $100): a total given near it is held to it.
        assertThat(calculate(low.priorLifetimeClb(Money.of(1_950))).grants().clb())
                .isEqualTo(Money.of(50));
        assertThat(calculate(low.priorLifetimeClb(Money.of(2_000))).grants().clb())
                .isEqualTo(Money.ZERO);

        var plain = sam().adjustedFamilyIncome(Money.of(40_000));
        assertThat(calculate(plain.clbDesignatedPlan(false)).grants().clb()).isEqualTo(Money.ZERO);
        assertThat(calculate(sam().adjustedFamilyIncome(Money.of(40_000)).siblingsOnly(false))
                        .grants()
                        .clb())
                .isEqualTo(Money.ZERO);
        assertThat(calculate(sam().adjustedFamilyIncome(Money.of(40_000)).residentInCanada(false))
                        .grants()
                        .clb())
                .isEqualTo(Money.ZERO);
        assertThat(calculate(sam()).grants().clb()).isEqualTo(Money.ZERO);
        assertThat(calculate(sam().adjustedFamilyIncome(Money.of("58523")))
                        .grants()
                        .clb())
                .isEqualTo(Money.of(500));
        assertThat(calculate(sam().adjustedFamilyIncome(Money.of("58523.01")))
                        .grants()
                        .clb())
                .isEqualTo(Money.ZERO);
        assertThat(calculate(sam().adjustedFamilyIncome(Money.of(40_000))
                                .benefitYearAdjustedFamilyIncome(Money.of(70_000)))
                        .grants()
                        .clb())
                .isEqualTo(Money.ZERO);
        assertThat(calculate(sam().adjustedFamilyIncome(Money.of(70_000))
                                .benefitYearAdjustedFamilyIncome(Money.of(40_000)))
                        .grants()
                        .clb())
                .isEqualTo(Money.of(500));
    }

    /**
     * s. 6(2)(a): for a benefit year beginning in July, a beneficiary less than 15 at the beginning of the June before
     * it: 15 on June 2, 2026 is still 14 on June 1; 15 on June 1 is not. One born from January to May has two bonds
     * in the year of birth: the benefit year begun the July before, on that year's threshold ($57,375 for 2025), their
     * first, $500, and the one beginning in July, $100. Born in June or later, the one beginning in July alone.
     */
    @Test
    void theBenefitYearsOfABond() {
        assertThat(bond("2011-06-02", 2026, "40000")).isEqualTo(Money.of(500));
        assertThat(bond("2011-06-01", 2026, "40000")).isEqualTo(Money.ZERO);

        assertThat(bond("2026-03-10", 2026, "57375")).isEqualTo(Money.of(600));
        assertThat(bond("2026-03-10", 2026, "57375.01")).isEqualTo(Money.of(500));
        assertThat(bond("2026-05-31", 2026, "40000")).isEqualTo(Money.of(600));
        assertThat(bond("2026-06-01", 2026, "40000")).isEqualTo(Money.of(500));
        assertThat(bond("2026-12-31", 2026, "40000")).isEqualTo(Money.of(500));
        // Not yet born in the year: none.
        assertThat(refusals(RespRequest.builder().year(Year.of(2026)).birthDate(LocalDate.parse("2027-01-01"))))
                .isEmpty();
        assertThat(bond("2027-01-01", 2026, "40000")).isEqualTo(Money.ZERO);
        // Born early in the first stored year, the bond of the benefit year before needs a year that isn't stored.
        assertThat(refusals(RespRequest.builder()
                        .year(Year.of(2022))
                        .birthDate(LocalDate.parse("2022-03-10"))
                        .adjustedFamilyIncome(Money.of(40_000))))
                .extracting(ValidationError::field)
                .containsExactly("birthDate");
        assertThatThrownBy(() -> RespTestUtils.CALCULATOR.calculate(RespRequest.builder()
                        .year(Year.of(2022))
                        .birthDate(LocalDate.parse("2022-03-10"))
                        .adjustedFamilyIncome(Money.of(40_000))
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("needs that year's thresholds, which aren't stored");
    }

    private static Money bond(String born, int year, String income) {
        return calculate(RespRequest.builder()
                        .year(Year.of(year))
                        .birthDate(LocalDate.parse(born))
                        .adjustedFamilyIncome(Money.of(income)))
                .grants()
                .clb();
    }

    /**
     * A bond is in the plan, for an EAP, from the first day of its benefit year (or of the first whole month after the
     * birth): July 1's $500 isn't there for an EAP of June 30 and is for one of July 1.
     */
    @Test
    void aBondIsInThePlanFromItsBenefitYearsFirstDay() {
        var plan = sam().beneficiaryEligibleForEap(true).adjustedFamilyIncome(Money.of(40_000));

        assertThat(refusals(plan.withdrawals(List.of(eap("2026-06-30", "0.01")))))
                .containsExactly(
                        refused("withdrawals[0].amount", "is more than the $0 available for an EAP (CESR s. 10(2.2))"));
        var july = calculate(plan.withdrawals(List.of(eap("2026-07-01", "500"))));
        assertThat(july.eapApportionment().clbPortion()).isEqualTo(Money.of(500));
    }

    /**
     * The refusals the law makes of a year's transactions are gathered: an accumulated income payment not permitted
     * (the constraint's) and an EAP past what is available (the calculator's, read without the refused payment), each
     * on its own entry. A request that is misshapen is refused for that alone.
     */
    @Test
    void theLawsRefusalsAreGathered() {
        String aipRefusal = "is an accumulated income payment s. 146.1(2)(d.1)(iii) doesn't permit";
        var plan = samsPlan()
                .withdrawals(List.of(aip("100").build(), eap("2026-09-01", "4000.01"), eap("2026-09-02", "4000")));
        assertThat(refusals(plan))
                .containsExactlyInAnyOrder(
                        refused("withdrawals[0]", aipRefusal),
                        refused(
                                "withdrawals[1].amount",
                                "is more than the $4000 available for an EAP (CESR s. 10(2.2))"));

        assertThat(refusals(samsPlan()
                        .planOpenedYear(Year.of(1994))
                        .contributions(List.of(paid("2026-02-01", "100"), paid("2026-03-01", "100")))
                        .withdrawals(List.of(eap("2026-09-01", "4000.01")))))
                .containsExactlyInAnyOrder(
                        refused("contributions[0]", "is after the plan's contribution period (s. 146.1(2)(h))"),
                        refused("contributions[1]", "is after the plan's contribution period (s. 146.1(2)(h))"),
                        refused(
                                "withdrawals[0].amount",
                                "is more than the $4000 available for an EAP (CESR s. 10(2.2))"));

        assertThat(refusals(samsPlan()
                        .qualifiedDependants(0)
                        .withdrawals(List.of(aip("100").build(), eap("2026-09-01", "4000.01")))))
                .extracting(ValidationError::field)
                .containsExactlyInAnyOrder("qualifiedDependants", "withdrawals[0]");
        // A refusal of the calculator's that isn't of a transaction keeps its own field.
        assertThat(refusals(RespRequest.builder()
                        .year(Year.of(2022))
                        .birthDate(LocalDate.parse("2022-03-10"))
                        .adjustedFamilyIncome(Money.of(40_000))
                        .withdrawals(List.of(
                                taken("2022-06-01", "100", Withdrawal.Type.AIP).build()))))
                .extracting(ValidationError::field)
                .containsExactlyInAnyOrder("withdrawals[0]", "birthDate");
        assertThat(RespTestUtils.CALCULATOR.refusals(
                        RespTestUtils.NORMALIZER.normalize(samsPlan().build())))
                .isEmpty();
    }

    /**
     * What the request alone refuses: a transaction dated outside the year; contributions returned that aren't within
     * a refund; a fair market value on anything but an accumulated income payment; at 16 or 17, the two figures CESR s.
     * 4(1)(c) needs, and no more contributed before the year of 16 than before the year.
     */
    @Test
    void whatTheRequestRefusesOnItsOwnFacts() {
        String dated = "contributions and withdrawals, this plan's and the other plans', must be dated in the year";
        for (var outside : List.of(
                sam().contributions(List.of(paid("2025-12-31", "1"))),
                sam().otherContributions(List.of(OtherContribution.builder()
                        .date(LocalDate.parse("2027-01-01"))
                        .amount(Money.of(1))
                        .build())),
                sam().otherRefundsOfPayments(List.of(OtherRefundOfPayments.builder()
                        .date(LocalDate.parse("2025-12-31"))
                        .amount(Money.of(1))
                        .build())),
                sam().withdrawals(List.of(
                        taken("2027-01-01", "0", Withdrawal.Type.PSE).build())),
                sam().otherAssistedContributionsWithdrawalDate(LocalDate.parse("2025-12-31")))) {
            assertThat(refusals(outside)).containsExactly(refused("datedInTheYear", dated));
        }
        assertThat(refusals(sam().contributions(List.of(paid("2026-01-01", "1"), paid("2026-12-31", "1")))
                        .otherAssistedContributionsWithdrawalDate(LocalDate.parse("2026-12-31"))))
                .isEmpty();

        String within = "the contributions a withdrawal returns must be a refund of contributions within it";
        var refund = taken("2026-05-01", "1000", Withdrawal.Type.PSE);
        assertThat(refusals(sam().priorLifetimeContributions(Money.of(1_000))
                        .withdrawals(List.of(refund.contributionsOfTheYear(Money.of(400))
                                .contributionsBeforeYearOf16(Money.of(600))
                                .build()))))
                .isEmpty();
        assertThat(refusals(sam().withdrawals(List.of(
                        refund.contributionsOfTheYear(Money.of("400.01")).build()))))
                .extracting(ValidationError::message)
                .containsExactly(within);
        assertThat(refusals(sam().withdrawals(List.of(taken("2026-05-01", "1000", Withdrawal.Type.EAP)
                        .contributionsOfTheYear(Money.CENT)
                        .build()))))
                .extracting(ValidationError::message)
                .contains(within);
        assertThat(refusals(sam().otherRefundsOfPayments(List.of(OtherRefundOfPayments.builder()
                        .date(LocalDate.parse("2026-05-01"))
                        .amount(Money.of(1_000))
                        .contributionsOfTheYear(Money.of(400))
                        .contributionsBeforeYearOf16(Money.of("600.01"))
                        .build()))))
                .extracting(ValidationError::message)
                .containsExactly("the contributions a refund returns must be within it");
        assertThat(refusals(sam().beneficiaryEligibleForEap(true)
                        .accumulatedIncomeBalance(Money.of(100))
                        .withdrawals(List.of(taken("2026-05-01", "10", Withdrawal.Type.EAP)
                                .propertyFairMarketValue(Money.of(1))
                                .build()))))
                .containsExactly(refused(
                        "withdrawals[0].fairMarketValueOfAnAip",
                        "the property's fair market value is given for an accumulated income payment only"));

        String at16 = "is required in the year the beneficiary attains 16 or 17 (CESR s. 4(1)(c))";
        var sixteen = RespRequest.builder().year(Year.of(2026)).birthDate(LocalDate.parse("2010-06-01"));
        assertThat(refusals(sixteen))
                .containsExactlyInAnyOrder(
                        refused("contributionsBeforeYearOf16NotWithdrawn", at16),
                        refused("yearsWithMin100BeforeAge16", at16));
        assertThat(refusals(sixteen.yearsWithMin100BeforeAge16(0)))
                .containsExactly(refused("contributionsBeforeYearOf16NotWithdrawn", at16));
        assertThat(refusals(sixteen.contributionsBeforeYearOf16NotWithdrawn(Money.ZERO)))
                .isEmpty();
        assertThat(refusals(sixteen.contributionsBeforeYearOf16NotWithdrawn(Money.CENT)))
                .containsExactly(refused(
                        "contributionsBeforeYearOf16NotWithdrawn",
                        "is more than priorLifetimeContributions, the contributions made before the year"));
        // Neither is asked at 15 or at 18.
        assertThat(refusals(RespRequest.builder().year(Year.of(2026)).birthDate(LocalDate.parse("2011-01-01"))))
                .isEmpty();
        assertThat(refusals(RespRequest.builder().year(Year.of(2026)).birthDate(LocalDate.parse("2008-12-31"))))
                .isEmpty();
    }

    /**
     * The rules run on a request not yet validated: what is missing is reported as missing by its own constraint, and
     * no rule trips on it; with no year yet, or no request, they have nothing to judge.
     */
    @Test
    void aMissingFieldIsReportedAsMissingAlone() {
        assertThat(refusals(RespRequest.builder()
                                .year(Year.of(2026))
                                .planOpenedYear(Year.of(1994))
                                .contributions(Arrays.asList(
                                        null,
                                        Contribution.builder()
                                                .amount(Money.of(1))
                                                .build()))
                                .withdrawals(Arrays.asList(
                                        null,
                                        Withdrawal.builder()
                                                .amount(Money.of(1))
                                                .type(Withdrawal.Type.AIP)
                                                .build(),
                                        Withdrawal.builder()
                                                .date(LocalDate.parse("2026-05-01"))
                                                .type(Withdrawal.Type.PSE)
                                                .contributionsOfTheYear(null)
                                                .contributionsBeforeYearOf16(null)
                                                .build()))
                                .otherContributions(List.of(
                                        OtherContribution.builder()
                                                .date(LocalDate.parse("2026-05-01"))
                                                .basicCesg(null)
                                                .additionalCesg(null)
                                                .build(),
                                        OtherContribution.builder()
                                                .date(LocalDate.parse("2026-05-01"))
                                                .amount(Money.of(100))
                                                .basicCesg(null)
                                                .additionalCesg(null)
                                                .build()))
                                .otherRefundsOfPayments(List.of(
                                        OtherRefundOfPayments.builder()
                                                .date(LocalDate.parse("2026-05-01"))
                                                .contributionsOfTheYear(null)
                                                .build(),
                                        OtherRefundOfPayments.builder()
                                                .date(LocalDate.parse("2026-05-01"))
                                                .amount(Money.of(1))
                                                .contributionsBeforeYearOf16(null)
                                                .build())))
                        .stream()
                        .map(ValidationError::message)
                        .distinct())
                .containsExactly("must not be null");
        assertThat(refusals(RespRequest.builder()
                        .year(Year.of(2026))
                        .birthDate(LocalDate.parse("2015-03-10"))
                        .priorLifetimeContributions(null)
                        .contributionsBeforeYearOf16NotWithdrawn(Money.of(1))))
                .extracting(ValidationError::field)
                .containsExactly("priorLifetimeContributions");

        var noYear =
                RespRequest.builder().birthDate(LocalDate.parse("2010-06-01")).build();
        assertThat(new BeforeYearOf16Given.Validator(RespTestUtils.RULES).isValid(noYear, null))
                .isTrue();
        assertThat(new BeforeYearOf16Given.Validator(RespTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new BeforeYearOf16WithinLifetime.Validator().isValid(null, null))
                .isTrue();
        assertThat(new AipsPermitted.Validator(RespTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new ContributionsInPeriod.Validator(RespTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new WithdrawalsBeforeTermination.Validator(RespTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new OtherGrantsWithinAct.Validator(RespTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(noYear.yearsRead()).isEmpty();
        assertThat(noYear.isDatedInTheYear()).isTrue();
    }

    /**
     * Each of two EAPs past what the plan holds is refused on its own entry, the second read as if the first weren't
     * made; and a refused payment is none made for the room left after it: $8,000 still, after a $9,000 payment past
     * the limit, and after a specified program's payment to one under 16.
     */
    @Test
    void aRefusedEapIsNoneMadeForTheNext() {
        assertThat(refusals(samsPlan().withdrawals(List.of(eap("2026-09-01", "4000.01"), eap("2026-09-02", "5000")))))
                .containsExactlyInAnyOrder(
                        refused(
                                "withdrawals[0].amount",
                                "is more than the $4000 available for an EAP (CESR s. 10(2.2))"),
                        refused(
                                "withdrawals[1].amount",
                                "is more than the $4000 available for an EAP (CESR s. 10(2.2))"));

        assertThat(refusals(richPlan("2008-01-01")
                        .withdrawals(List.of(eap("2026-02-02", "8001"), eap("2026-03-02", "5000")))))
                .containsExactly(refused(
                        "withdrawals[0].amount",
                        "with the other EAPs in the period ending at it, $8,001, more than $8,000 (s."
                                + " 146.1(2)(g.1)(ii))"));
        assertThat(refusals(richPlan("2011-06-01")
                        .withdrawals(List.of(
                                taken("2026-03-02", "3000", Withdrawal.Type.EAP)
                                        .program(EducationalProgram.SPECIFIED)
                                        .build(),
                                eap("2026-03-02", "6000")))))
                .containsExactly(refused(
                        "withdrawals[0].program",
                        "a specified educational program's EAP is for a beneficiary 16 or older"));

        var pastTheLimit = richPlan("2008-01-01")
                .withdrawals(List.of(eap("2026-03-01", "9000")))
                .build();
        assertThat(RespTestUtils.CALCULATOR.eapRoom(
                        pastTheLimit, LocalDate.parse("2026-04-01"), EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(8_000));
        var under16 = richPlan("2015-03-10")
                .withdrawals(List.of(taken("2026-03-01", "1000", Withdrawal.Type.EAP)
                        .program(EducationalProgram.SPECIFIED)
                        .build()))
                .build();
        assertThat(RespTestUtils.CALCULATOR.eapRoom(
                        under16, LocalDate.parse("2026-04-01"), EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(8_000));
        // Another plan's EAP before the 12 months isn't in them.
        var old = richPlan("2008-01-01")
                .otherEaps(List.of(OtherEap.builder()
                        .date(LocalDate.parse("2025-03-31"))
                        .amount(Money.of(2_000))
                        .build()))
                .build();
        assertThat(RespTestUtils.CALCULATOR.eapRoom(
                        old, LocalDate.parse("2026-04-01"), EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(8_000));
    }

    /**
     * CESR s. 4(1)(d) tests a contribution with those made by the end of its day: $1,000 on March 1 reaches the
     * $50,000 exactly and earns its $200, whatever September's $1,000 then does; September's is past it and earns none.
     * A grant is paid from the year of birth (CESA s. 5(1): less than 17 at the end of the year before).
     */
    @Test
    void aLaterContributionPastTheLimitTakesNoGrantFromAnEarlierOne() {
        var response = calculate(sam().priorLifetimeContributions(Money.of(49_000))
                .priorUnusedCesgRoom(Money.of(500))
                .contributions(List.of(paid("2026-03-01", "1000"), paid("2026-09-01", "1000"))));
        assertThat(response.grants().basicCesg()).isEqualTo(Money.of(200));
        assertThat(response.grants().assistedContributions()).isEqualTo(Money.of(1_000));

        var newborn = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2026-08-10"))
                .contributions(List.of(paid("2026-09-01", "2500"))));
        assertThat(newborn.grants().basicCesg()).isEqualTo(Money.of(500));
    }

    /**
     * At 16 with four years of $100 and less than $2,000 before, the rule is met: $1,000 earns $200 and $1,500 more
     * would earn the rest; the year itself adds no year of $100 (they are counted before the year of 16).
     */
    @Test
    void atSixteenFourYearsOfOneHundredDollarsMeetTheRule() {
        var response = calculate(RespRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2010-06-01"))
                .contributionsBeforeYearOf16NotWithdrawn(Money.ZERO)
                .yearsWithMin100BeforeAge16(4)
                .contributions(List.of(paid("2026-03-01", "1000"))));

        assertThat(response.grants().basicCesg()).isEqualTo(Money.of(200));
        assertThat(response.grants().contributionForFullBasicCesg()).isEqualTo(Money.of(1_500));
        assertThat(response.grants().yearsWithMin100BeforeAge16End()).isEqualTo(4);
    }

    /**
     * Only the accumulated income payments are taxed: a refund of contributions beside one is none of it. And with up
     * to three qualified dependants the bond's test is the first threshold itself (CESA s. 6(2)(a)(i)(A)): at $58,523
     * with three, $500.
     */
    @Test
    void onlyAccumulatedIncomePaymentsAreTaxedAndThreeDependantsUseTheThreshold() {
        var response = calculate(maturePlan()
                .withdrawals(List.of(
                        aip("10000").build(),
                        taken("2026-07-01", "500", Withdrawal.Type.PSE).build())));
        assertThat(response.aipTax().totalAip()).isEqualTo(Money.of(10_000));
        assertThat(response.aipTax().additionalTax()).isEqualTo(Money.of(2_000));

        assertThat(calculate(sam().adjustedFamilyIncome(Money.of(58_523)).qualifiedDependants(3))
                        .grants()
                        .clb())
                .isEqualTo(Money.of(500));
    }

    /**
     * A province's grant is paid on the year's eligible contributions to a resident within the contribution period;
     * here a province paying 10% of them stands in for one with a programme (Ontario has none): $250 on $2,500, none to
     * a non-resident, none past the contribution period.
     */
    @Test
    void aProvincesGrantIsForAResidentWithinTheContributionPeriod() {
        var tenPercent = new ProvincialRespGrants() {
            @Override
            public Province province() {
                return Province.ON;
            }

            @Override
            public com.jagsits.financial.common.reference.TablesUsed tablesUsed(Year year) {
                return com.jagsits.financial.common.reference.TablesUsed.NONE;
            }

            @Override
            public Money grant(
                    Year year, int beneficiaryAgeAtYearEnd, Money annualContributions, Money lifetimeProvincialGrants) {
                return annualContributions
                        .times(Rate.of("0.10"))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        .plus(lifetimeProvincialGrants)
                        .plus(Money.of(beneficiaryAgeAtYearEnd));
            }
        };
        var calculator = new DefaultRespCalculator(
                RespTestUtils.RULES, ByProvince.of(List.of(tenPercent), ProvincialRespGrants::province), "test");
        var year = sam().priorLifetimeProvincialGrants(Money.of(7)).contributions(List.of(paid("2026-03-01", "2500")));

        // $250 on the contributions, with the $7 of lifetime grants and the age of 11 the province is told.
        var paid = calculator.calculate(year.build());
        assertThat(paid.grants().provincialGrant()).isEqualTo(Money.of(268));
        assertThat(paid.grants().totalGrants()).isEqualTo(Money.of(768));
        assertThat(calculator
                        .calculate(year.residentInCanada(false).build())
                        .grants()
                        .provincialGrant())
                .isEqualTo(Money.ZERO);
        assertThat(calculator
                        .calculate(sam().planOpenedYear(Year.of(1994)).build())
                        .grants()
                        .provincialGrant())
                .isEqualTo(Money.ZERO);
        assertThat(new OntarioRegisteredBeanConfig().ontarioRespGrants().province())
                .isEqualTo(Province.ON);
    }

    /**
     * The thresholds are ITA s. 117(2)'s first two, indexed as s. 117.1 has it: past the published years, the year
     * before's amount before rounding by the price index's ratio, to the dollar. 2027's first is $60,044.085 before
     * rounding: at 2% in 2028, $61,244.97, $61,245; with no index given the published amount stands, $60,044.
     */
    @Test
    void theThresholdsOfAYearPastThePublishedOnes() {
        var rules = new RegisteredBeanConfig().respRules(ReferenceDataTestUtils.of());
        var twoPercent = InflationIndex.of(Year.of(2027), Rate.of("0.02"));
        var flat = InflationIndex.of(Year.of(2027), Rate.ZERO);

        assertThat(rules.firstStoredThresholds()).isEqualTo(Year.of(2022));
        assertThat(rules.publishedYears())
                .containsExactly(Year.of(2023), Year.of(2024), Year.of(2025), Year.of(2026), Year.of(2027));
        assertThat(rules.firstThreshold(Year.of(2025), flat)).isEqualTo(Money.of(57_375));
        assertThat(rules.secondThreshold(Year.of(2025), flat)).isEqualTo(Money.of(114_750));
        assertThat(rules.firstThreshold(Year.of(2028), flat)).isEqualTo(Money.of(60_044));
        assertThat(rules.firstThreshold(Year.of(2028), twoPercent)).isEqualTo(Money.of(61_245));
        assertThat(rules.secondThreshold(Year.of(2028), twoPercent)).isEqualTo(Money.of(122_490));
        assertThat(rules.clbFormula(Year.of(2027), flat).b()).isEqualTo(Money.of(3_061));
        assertThat(rules.clbFormula(Year.of(2027), flat).c()).isEqualTo(Money.of(2_708));
        assertThat(rules.clbFormula(Year.of(2027), flat).d()).isEqualTo(Money.of(2_576));
        // B before rounding, $3,060.7998894949, at 2%: $3,122.02.
        assertThat(rules.clbFormula(Year.of(2028), twoPercent).b()).isEqualTo(Money.of(3_122));
        assertThat(rules.tablesUsed(Year.of(2027)).read()).isNotEmpty();

        var request = RespRequest.builder()
                .year(Year.of(2028))
                .birthDate(LocalDate.parse("2015-03-10"))
                .clbDesignatedPlan(false)
                .contributions(List.of(paid("2028-03-01", "2500")));
        assertThat(calculate(request.adjustedFamilyIncome(Money.of("60044.01")))
                        .grants()
                        .additionalCesg())
                .isEqualTo(Money.of(50));
        assertThat(calculate(request.prices(InflationIndexRequest.of(twoPercent)))
                        .grants()
                        .additionalCesg())
                .isEqualTo(Money.of(100));
        assertThat(calculate(request.adjustedFamilyIncome(Money.of("61245.01")))
                        .grants()
                        .additionalCesg())
                .isEqualTo(Money.of(50));

        // CESA s. 2(1): both thresholds are ITA s. 117(2)(a) and (b)'s indexed under s. 117.1(1)(a) from the unrounded
        // 2027 figures ($60,044.085 and $120,088.17; 2.8% separates $120,088.17's $123,451 from rounded $120,088's
        // $123,450).
        var taxRules = PersonalTaxRulesTestUtils.of();
        for (var rate : List.of(twoPercent, InflationIndex.of(Year.of(2027), Rate.of("0.028")))) {
            for (int y = 2027; y <= 2030; y++) {
                Year year = Year.of(y);
                assertThat(rules.firstThreshold(year, rate)).isEqualTo(taxRules.bracketTop(year, rate, 1));
                assertThat(rules.secondThreshold(year, rate)).isEqualTo(taxRules.bracketTop(year, rate, 2));
            }
        }
    }

    /**
     * ITA s. 146.1(2)(i): the plan "must be terminated on or before the last day of" the 35th year following the year
     * it was entered into, the 40th for a specified plan. A plan of 1990 ends with 2025, so a payment out of it in 2026
     * is refused; one of 1991 may still pay in 2026, as may a specified plan of 1986, not one of 1985. With no year
     * given for the plan nothing is tested, and a year after the plan's last with no payment out of it is worked.
     */
    @Test
    void noPaymentOutOfThePlanAfterTheYearItMustBeTerminatedIn() {
        String refusal = "is after the year the plan must be terminated in (s. 146.1(2)(i))";

        assertThat(refusals(samsPlan().planOpenedYear(Year.of(1990)).withdrawals(List.of(eap("2026-09-01", "1000")))))
                .containsExactly(refused("withdrawals[0]", refusal));
        assertThat(refusals(samsPlan().planOpenedYear(Year.of(1991)).withdrawals(List.of(eap("2026-09-01", "1000")))))
                .isEmpty();
        assertThat(refusals(samsPlan()
                        .planOpenedYear(Year.of(1986))
                        .specifiedPlan(true)
                        .withdrawals(List.of(eap("2026-09-01", "1000")))))
                .isEmpty();
        assertThat(refusals(samsPlan()
                        .planOpenedYear(Year.of(1985))
                        .specifiedPlan(true)
                        .withdrawals(List.of(eap("2026-09-01", "1000")))))
                .containsExactly(refused("withdrawals[0]", refusal));
        assertThat(refusals(samsPlan().withdrawals(List.of(eap("2026-09-01", "1000")))))
                .isEmpty();
        assertThat(calculate(samsPlan().planOpenedYear(Year.of(1980)))
                        .planLimits()
                        .terminationYear())
                .isEqualTo(Year.of(2015));

        // Refused, it is none made for the payment after it: each is refused on its own entry, the refund too.
        assertThat(refusals(samsPlan()
                        .planOpenedYear(Year.of(1990))
                        .withdrawals(List.of(
                                eap("2026-09-01", "1000"),
                                taken("2026-10-01", "100", Withdrawal.Type.PSE).build()))))
                .containsExactlyInAnyOrder(refused("withdrawals[0]", refusal), refused("withdrawals[1]", refusal));
    }

    /**
     * The room for another EAP on a day counts the day's own payments already in the request, in the limit and in
     * what the plan holds: after $3,000 of the $4,000 available is paid on September 1, $1,000 is left that day,
     * within the $5,000 the 12 months' $8,000 leaves, and once 13 weeks enrolled, with no limit, the same $1,000.
     */
    @Test
    void theRoomForAnEapOnADayIsAfterTheDaysOwnPayments() {
        var paid = samsPlan().withdrawals(List.of(eap("2026-09-01", "3000"))).build();
        LocalDate day = LocalDate.parse("2026-09-01");

        assertThat(RespTestUtils.CALCULATOR.eapRoom(paid, day, EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(1_000));
        assertThat(RespTestUtils.CALCULATOR.eapRoom(paid, day, EducationalProgram.QUALIFYING, true))
                .isEqualTo(Money.of(1_000));
        assertThat(RespTestUtils.CALCULATOR.eapRoom(paid, day.minusDays(1), EducationalProgram.QUALIFYING, false))
                .isEqualTo(Money.of(4_000));
    }
}
