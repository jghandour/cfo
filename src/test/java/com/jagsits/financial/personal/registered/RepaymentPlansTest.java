package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.registered.RrspRequest.DesignatedPerson;
import com.jagsits.financial.personal.registered.RrspRequest.HomeBuyersPlanWithdrawal;
import com.jagsits.financial.personal.registered.RrspRequest.LifelongLearningPlanWithdrawal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The HBP's and the LLP's year, each case worked from s. 146.01 and s. 146.02 before the engine ran (Alex, born 1985).
 */
class RepaymentPlansTest implements WithAssertions {

    private static RrspRequest.RrspRequestBuilder alex(int year) {
        return RrspRequest.builder().year(Year.of(year)).birthDate(LocalDate.parse("1985-04-02"));
    }

    private static RepaymentPlans.PlansYear plans(RrspRequest request) {
        return RepaymentPlans.of(request, request.getWithdrawals(), RrspTestUtils.RULES);
    }

    /** A contribution with the part of it designated as the year's HBP repayment. */
    private static RrspRequest.Contribution hbpRepayment(String date, long amount, long designated) {
        return RrspRequest.Contribution.builder()
                .date(LocalDate.parse(date))
                .amount(Money.of(amount))
                .homeBuyersPlanRepayment(Money.of(designated))
                .build();
    }

    /**
     * A 2020 withdrawal of $35,000, completion date October 1, 2021, before the deferral: repaid from 2022 (s.
     * 146.01(4) D(b), "first calendar year beginning after the completion date"). For 2026, D = 4 (2022 to 2025), A =
     * $35,000, B = $8,000, C = $1,000: ($35,000 − $8,000 − $1,000) / (15 − 4) = $2,363.64; $2,000 designated (E), so
     * $363.64 is income (line 12900) and the balance left $35,000 − $10,000 − $1,363.64 = $23,636.36.
     */
    @Test
    void anHbpInstalmentLessItsDesignation() {
        var request = alex(2026)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(35_000))
                        .repaymentsDesignated(Money.of(8_000))
                        .amountsIncluded(Money.of(1_000))
                        .completionDate(LocalDate.parse("2021-10-01"))
                        .build())
                .contributions(List.of(hbpRepayment("2026-03-01", 2_000, 2_000)))
                .build();

        var hbp = plans(request).homeBuyersPlan();

        assertThat(hbp.repaymentYears()).isEqualTo(4);
        assertThat(hbp.minimumRepayment()).isEqualTo(Money.of("2363.64"));
        assertThat(hbp.designatedRepayment()).isEqualTo(Money.of(2_000));
        assertThat(hbp.shortfall()).isEqualTo(Money.of("363.64"));
        assertThat(hbp.balanceAtYearEnd()).isEqualTo(Money.of("23636.36"));
    }

    /**
     * A 2024 withdrawal of $30,000, completion date October 1, 2025: deferred (s. 146.01(4.1), (4.2)(e) for 2028), so
     * A is nil through 2028 and nothing is income though nothing is designated. 2029 is the first repayment year: B nil
     * ((4.1)(b): A was nil in 2028), D = 0 (from January 1, 2029, the fourth calendar year after), E every designation
     * of the period ((4.1)(d): 2028 is the third year after the completion date's): $30,000 / 15 = $2,000, less the
     * $5,000 designated early, so no minimum and no income.
     */
    @Test
    void aDeferredHbpCountsItsEarlyRepayments() {
        var plan = RrspRequest.HomeBuyersPlan.builder()
                .eligibleAmountsReceived(Money.of(30_000))
                .repaymentsDesignated(Money.of(5_000))
                .completionDate(LocalDate.parse("2025-10-01"))
                .build();

        var in2028 = plans(alex(2028).homeBuyersPlan(plan).build()).homeBuyersPlan();
        var in2029 = plans(alex(2029).homeBuyersPlan(plan).build()).homeBuyersPlan();

        assertThat(in2028.minimumRepayment()).isEqualTo(Money.ZERO);
        assertThat(in2028.shortfall()).isEqualTo(Money.ZERO);
        assertThat(in2029.repaymentYears()).isZero();
        assertThat(in2029.minimumRepayment()).isEqualTo(Money.ZERO);
        assertThat(in2029.shortfall()).isEqualTo(Money.ZERO);
        // The owner's convention: nothing designated unless the request says so; the balance keeps the $5,000.
        assertThat(in2029.designatedRepayment()).isEqualTo(Money.ZERO);
        assertThat(in2029.balanceAtYearEnd()).isEqualTo(Money.of(25_000));
    }

    /**
     * Without the early repayment, 2029's instalment is all income: $30,000 / 15 = $2,000 (line 12900), the owner's
     * empty designation nil.
     */
    @Test
    void anUndesignatedInstalmentIsIncome() {
        var plan = RrspRequest.HomeBuyersPlan.builder()
                .eligibleAmountsReceived(Money.of(30_000))
                .completionDate(LocalDate.parse("2025-10-01"))
                .build();

        var hbp = plans(alex(2029).homeBuyersPlan(plan).build()).homeBuyersPlan();

        assertThat(hbp.minimumRepayment()).isEqualTo(Money.of(2_000));
        assertThat(hbp.shortfall()).isEqualTo(Money.of(2_000));
        assertThat(hbp.balanceAtYearEnd()).isEqualTo(Money.of(28_000));
    }

    /**
     * Two withdrawals in 2026, $60,000 in March and $1 in May: the first is an eligible amount ("regular eligible
     * amount" (h): at most $60,000 in the year), not income and not withheld on (Reg. 104(3)); the second takes the
     * year past $60,000, so it is income, and withheld on ((e)). Completion date October 1, 2027.
     */
    @Test
    void anHbpWithdrawalPastTheYearsLimitIsIncome() {
        var request = alex(2026)
                .withdrawals(List.of(
                        hbp("2026-03-15", 60_000).build(), hbp("2026-05-15", 1).build()))
                .build();

        var year = plans(request);

        assertThat(year.withdrawals().get(0).homeBuyersPlanAmount()).isEqualTo(Money.of(60_000));
        assertThat(year.withdrawals().get(0).income()).isFalse();
        assertThat(year.withdrawals().get(0).withheldOn()).isFalse();
        assertThat(year.withdrawals().get(1).income()).isTrue();
        assertThat(year.withdrawals().get(1).withheldOn()).isTrue();
        assertThat(year.homeBuyersPlan().eligibleAmounts()).isEqualTo(Money.of(60_000));
        assertThat(year.homeBuyersPlan().completionDate()).isEqualTo(LocalDate.parse("2027-10-01"));
        assertThat(year.homeBuyersPlan().balanceAtYearEnd()).isEqualTo(Money.of(60_000));
    }

    /**
     * An owner-occupied home in the four years before ("regular eligible amount" (e)): not an eligible amount, so
     * income; and the T1036 can't certify a qualifying homebuyer (Reg. 104(3)(f)), so withheld on. Asked for a
     * specified disabled person (a supplemental eligible amount, which has no such condition), it is eligible.
     */
    @Test
    void aHomeOwnerIsNoFirstTimeBuyer() {
        var owner = plans(alex(2026)
                .withdrawals(List.of(
                        hbp("2026-03-15", 20_000).ownerOccupiedHome(true).build()))
                .build());
        var disabled = plans(alex(2026)
                .withdrawals(List.of(hbp("2026-03-15", 20_000)
                        .ownerOccupiedHome(true)
                        .specifiedDisabledPerson(true)
                        .build()))
                .build());

        assertThat(owner.withdrawals().getFirst().income()).isTrue();
        assertThat(owner.withdrawals().getFirst().withheldOn()).isTrue();
        assertThat(owner.homeBuyersPlan()).isNull();
        assertThat(disabled.withdrawals().getFirst().income()).isFalse();
    }

    /**
     * No home acquired before the completion date and none deemed: not an eligible amount ((c)); repaid and designated
     * in time it is an excluded withdrawal ("excluded withdrawal" (b): eligible but for (c) and (g)), no income.
     */
    @Test
    void anHbpNotUsedButRepaidIsExcluded() {
        var notRepaid = plans(alex(2026)
                .withdrawals(List.of(hbp("2026-03-15", 20_000)
                        .qualifyingHomeNotAcquired(true)
                        .build()))
                .build());
        var repaid = plans(alex(2026)
                .withdrawals(List.of(hbp("2026-03-15", 20_000)
                        .qualifyingHomeNotAcquired(true)
                        .repaidAsExcludedWithdrawal(true)
                        .build()))
                .build());

        assertThat(notRepaid.withdrawals().getFirst().income()).isTrue();
        assertThat(repaid.withdrawals().getFirst().income()).isFalse();
        assertThat(repaid.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.ZERO);
    }

    /**
     * A January 2027 withdrawal while 2026's balance is open: refused by (i) alone, so deemed received at the end of
     * 2026 (s. 146.01(2)(d)): not income, and A for later years. The completion date stays 2027's October 1.
     */
    @Test
    void aJanuaryWithdrawalBelongsToTheYearBefore() {
        var request = alex(2027)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(40_000))
                        .completionDate(LocalDate.parse("2027-10-01"))
                        .build())
                .withdrawals(List.of(hbp("2027-01-20", 15_000).build()))
                .build();

        var year = plans(request);

        assertThat(year.withdrawals().getFirst().income()).isFalse();
        assertThat(year.withdrawals().getFirst().withheldOn()).isFalse();
        assertThat(year.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(15_000));
        // Line 24700: box 27 of the year's T4RSP slips, the January one's among them.
        assertThat(year.homeBuyersPlan().eligibleAmounts()).isEqualTo(Money.of(15_000));
        assertThat(year.homeBuyersPlan().balanceAtYearEnd()).isEqualTo(Money.of(55_000));
    }

    /**
     * Dying June 30, 2026 with $20,000 left (A $30,000, B $10,000) and $1,000 designated for the year: s. 146.01(6)
     * includes $19,000, no instalment (A(a)(i)). Where the spouse elects ((7)), none is income and the spouse is deemed
     * to receive the $19,000. Ceasing to be resident instead: s. 146.01(5) includes the same $19,000.
     */
    @Test
    void anHbpBalanceAtDeathOrDeparture() {
        var plan = RrspRequest.HomeBuyersPlan.builder()
                .eligibleAmountsReceived(Money.of(30_000))
                .repaymentsDesignated(Money.of(10_000))
                .completionDate(LocalDate.parse("2019-10-01"))
                .build();
        var died = alex(2026)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .contributions(List.of(hbpRepayment("2026-03-01", 1_000, 1_000)));

        var dies = plans(died.homeBuyersPlan(plan).build()).homeBuyersPlan();
        var elects =
                plans(died.homeBuyersPlan(plan.withSpouseElects(true)).build()).homeBuyersPlan();
        var leaves = plans(alex(2026)
                        .departureFromCanada(LocalDate.parse("2026-06-30"))
                        .contributions(List.of(hbpRepayment("2026-03-01", 1_000, 1_000)))
                        .homeBuyersPlan(plan)
                        .build())
                .homeBuyersPlan();

        assertThat(dies.shortfall()).isEqualTo(Money.ZERO);
        assertThat(dies.deathIncome()).isEqualTo(Money.of(19_000));
        assertThat(elects.deathIncome()).isEqualTo(Money.ZERO);
        assertThat(elects.deemedReceivedBySpouse()).isEqualTo(Money.of(19_000));
        assertThat(leaves.departureIncome()).isEqualTo(Money.of(19_000));
        assertThat(leaves.shortfall()).isEqualTo(Money.ZERO);
    }

    /**
     * The designation is at most the balance (s. 146.01(3)(b)): $1,000 left, $1,500 designated on two payments, so
     * the later payment's part is cut to $500 and only $1,000 of the two is no premium. Each payment's part is the
     * request's: the earlier payment's $1,000, not the later's, stays out of the premiums.
     */
    @Test
    void aDesignationIsAtMostTheBalance() {
        var request = alex(2026)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(30_000))
                        .repaymentsDesignated(Money.of(29_000))
                        .completionDate(LocalDate.parse("2019-10-01"))
                        .build())
                .contributions(
                        List.of(hbpRepayment("2026-02-01", 2_000, 1_000), hbpRepayment("2026-05-01", 2_000, 500)))
                .build();

        var year = plans(request);

        assertThat(year.homeBuyersPlan().designatedRepayment()).isEqualTo(Money.of(1_000));
        assertThat(year.designatedParts()).containsExactly(Money.of(1_000), Money.ZERO);
    }

    /**
     * "regular eligible amount" (g)(ii): resident from the withdrawal to the home's acquisition. Withdrawn April 10,
     * 2029, leaving Canada July 19: acquired July 1, before the departure, it is eligible; acquired September 7, after
     * it, it isn't (income, and s. 146.01(5) has nothing to include).
     */
    @Test
    void anHbpHomeAcquiredBeforeTheDeparture() {
        var before = plans(alex(2029)
                .departureFromCanada(LocalDate.parse("2029-07-19"))
                .withdrawals(List.of(hbp("2029-04-10", 1_000)
                        .qualifyingHomeAcquired(LocalDate.parse("2029-07-01"))
                        .build()))
                .build());
        var after = plans(alex(2029)
                .departureFromCanada(LocalDate.parse("2029-07-19"))
                .withdrawals(List.of(hbp("2029-04-10", 1_000)
                        .qualifyingHomeAcquired(LocalDate.parse("2029-09-07"))
                        .build()))
                .build());

        assertThat(before.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(1_000));
        assertThat(before.homeBuyersPlan().departureIncome()).isEqualTo(Money.of(1_000));
        assertThat(after.withdrawals().getFirst().income()).isTrue();
        assertThat(after.homeBuyersPlan()).isNull();
    }

    /**
     * An LLP period from 2020 ($18,000 received), the designated person a qualifying student in 2020 to 2022: the
     * repayment period begins in 2024, the fifth calendar year, the first of the third to fifth that neither it nor the
     * year before is a student year ("repayment period" (a)(iii)). In 2024, B nil and D = 0: $18,000 / 10 = $1,800, all
     * of it the minimum, $1,000 designated, $800 income. In 2026 (D = 2, B $3,000, C $800): ($18,000 − $3,000 − $800) /
     * 8 = $1,775, all income with nothing designated.
     */
    @Test
    void anLlpRepaymentPeriodAfterTheStudentYears() {
        var plan = RrspRequest.LifelongLearningPlan.builder()
                .eligibleAmountsReceived(Money.of(18_000))
                .participationPeriodStart(Year.of(2020))
                .qualifyingStudentYears(Set.of(Year.of(2020), Year.of(2021), Year.of(2022)))
                .build();

        var in2023 = plans(alex(2023).lifelongLearningPlan(plan).build()).lifelongLearningPlan();
        var in2024 = plans(alex(2024)
                        .lifelongLearningPlan(plan)
                        .contributions(List.of(RrspRequest.Contribution.builder()
                                .date(LocalDate.parse("2024-03-01"))
                                .amount(Money.of(1_000))
                                .lifelongLearningPlanRepayment(Money.of(1_000))
                                .build()))
                        .build())
                .lifelongLearningPlan();
        var in2026 = plans(alex(2026)
                        .lifelongLearningPlan(
                                plan.withRepaymentsDesignated(Money.of(3_000)).withAmountsIncluded(Money.of(800)))
                        .build())
                .lifelongLearningPlan();

        assertThat(in2023.repaymentPeriodStart()).isNull();
        assertThat(in2023.shortfall()).isEqualTo(Money.ZERO);
        assertThat(in2024.repaymentPeriodStart()).isEqualTo(Year.of(2024));
        assertThat(in2024.minimumRepayment()).isEqualTo(Money.of(1_800));
        assertThat(in2024.shortfall()).isEqualTo(Money.of(800));
        assertThat(in2026.repaymentYears()).isEqualTo(2);
        assertThat(in2026.shortfall()).isEqualTo(Money.of(1_775));
    }

    /**
     * LLP limits: $10,000 a year ("eligible amount" (c)) and $20,000 a period ((d)). With $15,000 received in 2025,
     * 2026's $6,000 takes the period past $20,000: income, and withheld on (Reg. 104.1(1)(d)); $4,000 is eligible. A
     * withdrawal for the spouse while the period's student is the individual fails (e).
     */
    @Test
    void anLlpWithdrawalWithinItsLimits() {
        var plan = RrspRequest.LifelongLearningPlan.builder()
                .eligibleAmountsReceived(Money.of(15_000))
                .participationPeriodStart(Year.of(2025))
                .build();

        var tooMuch = plans(alex(2026)
                .lifelongLearningPlan(plan)
                .withdrawals(List.of(llp("2026-02-01", 6_000).build()))
                .build());
        var enough = plans(alex(2026)
                .lifelongLearningPlan(plan)
                .withdrawals(List.of(llp("2026-02-01", 4_000).build()))
                .build());
        var spouse = plans(alex(2026)
                .lifelongLearningPlan(plan)
                .withdrawals(List.of(llp("2026-02-01", 4_000)
                        .designatedPerson(DesignatedPerson.SPOUSE)
                        .build()))
                .build());

        assertThat(tooMuch.withdrawals().getFirst().income()).isTrue();
        assertThat(tooMuch.withdrawals().getFirst().withheldOn()).isTrue();
        assertThat(enough.withdrawals().getFirst().lifelongLearningPlanAmount()).isEqualTo(Money.of(4_000));
        assertThat(enough.withdrawals().getFirst().withheldOn()).isFalse();
        assertThat(enough.lifelongLearningPlan().balanceAtYearEnd()).isEqualTo(Money.of(19_000));
        assertThat(spouse.withdrawals().getFirst().income()).isTrue();
    }

    /**
     * s. 146.01(2)(d) deems a January amount received at the end of the year before only where it is an eligible amount
     * then. (a) 2025, $5,000 left of a period completed October 1, 2009, $5,000 withdrawn January 1: at December 31,
     * 2024, (i) asks the balance at January 1, 2024 to be nil; it wasn't, so the $5,000 is no eligible amount: income,
     * withheld on (Reg. 104(3)(g)). The 2009 schedule's instalment, A $5,000, D 14: $5,000 / (15 − 14) = $5,000, all
     * shortfall with nothing designated. (b) A period begun 2024 with $60,000 (completion October 1, 2025), $10,000
     * withdrawn January 10, 2025: (h) at December 31, 2024 gives $70,000, past the $60,000: income.
     */
    @Test
    void aJanuaryWithdrawalIsTheYearBeforesOnlyWhereEligibleThen() {
        var old = plans(alex(2025)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(5_000))
                        .completionDate(LocalDate.parse("2009-10-01"))
                        .build())
                .withdrawals(List.of(hbp("2025-01-01", 5_000).build()))
                .build());
        var past = plans(alex(2025)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(60_000))
                        .completionDate(LocalDate.parse("2025-10-01"))
                        .build())
                .withdrawals(List.of(hbp("2025-01-10", 10_000).build()))
                .build());

        assertThat(old.withdrawals().getFirst().income()).isTrue();
        assertThat(old.withdrawals().getFirst().withheldOn()).isTrue();
        assertThat(old.homeBuyersPlan().eligibleAmounts()).isEqualTo(Money.ZERO);
        assertThat(old.homeBuyersPlan().completionDate()).isEqualTo(LocalDate.parse("2009-10-01"));
        assertThat(old.homeBuyersPlan().minimumRepayment()).isEqualTo(Money.of(5_000));
        assertThat(old.homeBuyersPlan().shortfall()).isEqualTo(Money.of(5_000));
        assertThat(past.withdrawals().getFirst().income()).isTrue();
    }

    /**
     * The spouse dies January 4, 2027 and the person, electing, is deemed to receive the $15,000 left, its completion
     * date the spouse's last, October 1, 2026 (s. 146.01(7)(b), (c)(ii)); the person's own $1,000 HBP withdrawal of
     * January 8 takes that completion date too ((7)(d)), not October 1, 2028. The balance is $16,000.
     */
    @Test
    void anOwnWithdrawalAfterTheSpousesDeathTakesItsCompletionDate() {
        var request = alex(2027)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .completionDate(LocalDate.parse("2026-10-01"))
                        .eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                                .date(LocalDate.parse("2027-01-04"))
                                .amount(Money.of(15_000))
                                .build())
                        .build())
                .withdrawals(List.of(hbp("2027-01-08", 1_000).build()))
                .build();

        var hbp = plans(request).homeBuyersPlan();

        assertThat(hbp.eligibleAmounts()).isEqualTo(Money.of(1_000));
        assertThat(hbp.completionDate()).isEqualTo(LocalDate.parse("2026-10-01"));
        assertThat(hbp.balanceAtYearEnd()).isEqualTo(Money.of(16_000));
    }

    /**
     * The amount deemed received at the spouse's death is one of the year's eligible amounts ("regular eligible amount"
     * (h): "the total of the amount and all other eligible amounts received by the individual in the calendar year"):
     * 2029, the spouse dies January 5 and $15,000 is deemed received (s. 146.01(7)(b)); the person's own $50,000 of
     * March 26 takes the year to $65,000, past the $60,000, so it is income. $45,000 would have been eligible.
     */
    @Test
    void theAmountDeemedAtTheSpousesDeathCountsTowardTheYearsMaximum() {
        var plan = RrspRequest.HomeBuyersPlan.builder()
                .completionDate(LocalDate.parse("2028-10-01"))
                .eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                        .date(LocalDate.parse("2029-01-05"))
                        .amount(Money.of(15_000))
                        .build())
                .build();

        var over = plans(alex(2029)
                .homeBuyersPlan(plan)
                .withdrawals(List.of(hbp("2029-03-26", 50_000).build()))
                .build());
        var within = plans(alex(2029)
                .homeBuyersPlan(plan)
                .withdrawals(List.of(hbp("2029-03-26", 45_000).build()))
                .build());

        assertThat(over.withdrawals().getFirst().income()).isTrue();
        assertThat(over.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.ZERO);
        assertThat(within.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(45_000));
    }

    /**
     * s. 146.01(5)(b) takes off only the designations of payments made not later than 60 days after the departure:
     * 2027, A $20,000 (completion October 1, 2021), leaving Canada March 1; a $5,000 contribution of June 1 is past
     * April 30, so though it is designated (line 24600), (5) includes the whole $20,000. Paid April 15, it would leave
     * $15,000.
     */
    @Test
    void aDepartureCountsOnlyTheRepaymentsOfTheSixtyDaysAfter() {
        var plan = RrspRequest.HomeBuyersPlan.builder()
                .eligibleAmountsReceived(Money.of(20_000))
                .completionDate(LocalDate.parse("2021-10-01"))
                .build();
        var leaving =
                alex(2027).departureFromCanada(LocalDate.parse("2027-03-01")).homeBuyersPlan(plan);

        var late = plans(leaving.contributions(List.of(hbpRepayment("2027-06-01", 5_000, 5_000)))
                .build());
        var inTime = plans(alex(2027)
                .departureFromCanada(LocalDate.parse("2027-03-01"))
                .homeBuyersPlan(plan)
                .contributions(List.of(hbpRepayment("2027-04-15", 5_000, 5_000)))
                .build());

        assertThat(late.homeBuyersPlan().departureIncome()).isEqualTo(Money.of(20_000));
        assertThat(inTime.homeBuyersPlan().departureIncome()).isEqualTo(Money.of(15_000));
    }

    /**
     * The LLP's limits count an amount deemed received at the spouse's death from its date (s. 146.02(7)(b), "eligible
     * amount" (c), (d)): 2027, no LLP of one's own, the spouse dies February 1 and $15,000 is deemed received; the
     * person's own $8,000 of March 1 takes the year to $23,000, past the $10,000: income.
     */
    @Test
    void anLlpAmountDeemedAtTheSpousesDeathCountsTowardTheLimits() {
        var year = plans(alex(2027)
                .lifelongLearningPlan(RrspRequest.LifelongLearningPlan.builder()
                        .participationPeriodStart(Year.of(2027))
                        .eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                                .date(LocalDate.parse("2027-02-01"))
                                .amount(Money.of(15_000))
                                .build())
                        .build())
                .withdrawals(List.of(llp("2027-03-01", 8_000).build()))
                .build());

        assertThat(year.withdrawals().getFirst().income()).isTrue();
        assertThat(year.lifelongLearningPlan().eligibleAmounts()).isEqualTo(Money.ZERO);
        assertThat(year.lifelongLearningPlan().balanceAtYearEnd()).isEqualTo(Money.of(15_000));
    }

    /**
     * s. 146.01(7)(c)(i): the amount deemed received at the spouse's death takes the completion date of the person's
     * own eligible amount received before the death in a period not ended before the year's start, one begun this year
     * too: 2029, no balance at the start, the person's own $1,000 on January 6, the spouse dies November 1 and $15,000
     * is deemed received: completion date October 1, 2030 (the own amount's), not the spouse's last (2024-10-01, as
     * given).
     */
    @Test
    void theAmountDeemedAtTheSpousesDeathTakesTheOwnEarlierCompletionDate() {
        var year = plans(alex(2029)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .completionDate(LocalDate.parse("2024-10-01"))
                        .eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                                .date(LocalDate.parse("2029-11-01"))
                                .amount(Money.of(15_000))
                                .build())
                        .build())
                .withdrawals(List.of(hbp("2029-01-06", 1_000).build()))
                .build());

        assertThat(year.homeBuyersPlan().completionDate()).isEqualTo(LocalDate.parse("2030-10-01"));
        assertThat(year.homeBuyersPlan().balanceAtYearEnd()).isEqualTo(Money.of(16_000));
    }

    /**
     * The year's limit is the one for the amount's day ("regular eligible amount" (h) as amended): $25,000 for
     * withdrawals after January 27, 2009 (S.C. 2009, c. 2, s. 52(3)), $35,000 for amounts received after March 19, 2019
     * (S.C. 2019, c. 29, s. 27(7)): $30,000 withdrawn February 1, 2019 is past its $25,000, income and withheld on
     * (Reg. 104(3)(e)); withdrawn April 1, 2019, within the $35,000, an eligible amount.
     */
    @Test
    void theLimitIsTheOneForTheAmountsDay() {
        var february = plans(alex(2019)
                .withdrawals(List.of(hbp("2019-02-01", 30_000).build()))
                .build());
        var april = plans(alex(2019)
                .withdrawals(List.of(hbp("2019-04-01", 30_000).build()))
                .build());

        assertThat(february.withdrawals().getFirst().income()).isTrue();
        assertThat(february.withdrawals().getFirst().withheldOn()).isTrue();
        assertThat(april.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(30_000));
        assertThat(april.withdrawals().getFirst().withheldOn()).isFalse();
    }

    /**
     * Departing and dying in one year, (5) and (6) both include in full: 2027, A $20,000 (completion 2021-10-01),
     * departure March 1, death June 30. (5): $20,000. (6)(a)'s balance immediately before the death subtracts only
     * inclusions "for a taxation year that ended before that time", so the year's $20,000 under (5) doesn't count: (6)
     * includes $20,000 too.
     */
    @Test
    void aDepartureAndADeathInOneYearEachIncludeTheBalance() {
        var year = plans(alex(2027)
                .departureFromCanada(LocalDate.parse("2027-03-01"))
                .dateOfDeath(LocalDate.parse("2027-06-30"))
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(20_000))
                        .completionDate(LocalDate.parse("2021-10-01"))
                        .build())
                .build());

        assertThat(year.homeBuyersPlan().departureIncome()).isEqualTo(Money.of(20_000));
        assertThat(year.homeBuyersPlan().deathIncome()).isEqualTo(Money.of(20_000));
    }

    /**
     * s. 146.02(7)(c): with no LLP period of their own and none of their own amounts before the death, the person who
     * elects is the designated person for the amount deemed received at the spouse's death, whatever the request's
     * designatedPerson says; (7)(d) keeps another only for an own amount before the death.
     */
    @Test
    void theSurvivorIsTheStudentOfAnLlpAmountDeemedAtTheDeath() {
        var year = plans(alex(2027)
                .lifelongLearningPlan(RrspRequest.LifelongLearningPlan.builder()
                        .participationPeriodStart(Year.of(2027))
                        .designatedPerson(DesignatedPerson.SPOUSE)
                        .eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                                .date(LocalDate.parse("2027-02-01"))
                                .amount(Money.of(6_000))
                                .build())
                        .build())
                .build());

        assertThat(year.lifelongLearningPlan().designatedPerson()).isEqualTo(DesignatedPerson.INDIVIDUAL);
    }

    /**
     * "regular eligible amount" (h) counts "all other eligible amounts received by the individual in the calendar year
     * that includes the particular time", not only those at or before it (the LLP's (c) says "at or before"), and the
     * amount deemed received at the spouse's death is one whatever its day (s. 146.01(7)(b)): 2029, no balance, the
     * spouse dies January 25 and $15,000 is deemed received; the person's own $60,000 that day takes the year to
     * $75,000 with it, past the $60,000, so it is income; their $35,000 of July 27 makes $50,000 with the deemed
     * amount, an eligible amount. The balance is $15,000 + $35,000 = $50,000.
     */
    @Test
    void theYearsLimitCountsTheDeemedAmountWhateverItsDay() {
        var year = plans(alex(2029)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .completionDate(LocalDate.parse("2028-10-01"))
                        .eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                                .date(LocalDate.parse("2029-01-25"))
                                .amount(Money.of(15_000))
                                .build())
                        .build())
                .withdrawals(List.of(
                        hbp("2029-01-25", 60_000).build(),
                        hbp("2029-07-27", 35_000).build()))
                .build());

        assertThat(year.withdrawals().get(0).income()).isTrue();
        assertThat(year.withdrawals().get(1).homeBuyersPlanAmount()).isEqualTo(Money.of(35_000));
        assertThat(year.homeBuyersPlan().balanceAtYearEnd()).isEqualTo(Money.of(50_000));
    }

    /**
     * An amount deemed received at a death later in the year counts against an earlier withdrawal too (h): 2029, no
     * balance, $40,000 withdrawn March 2; the spouse dies October 14 and $30,000 is deemed received. $40,000 + $30,000
     * is past the $60,000, so March's is income; the balance is the deemed $30,000.
     */
    @Test
    void aLaterDeemedAmountCountsAgainstAnEarlierWithdrawal() {
        var year = plans(alex(2029)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .completionDate(LocalDate.parse("2028-10-01"))
                        .eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                                .date(LocalDate.parse("2029-10-14"))
                                .amount(Money.of(30_000))
                                .build())
                        .build())
                .withdrawals(List.of(hbp("2029-03-02", 40_000).build()))
                .build());

        assertThat(year.withdrawals().getFirst().income()).isTrue();
        assertThat(year.homeBuyersPlan().balanceAtYearEnd()).isEqualTo(Money.of(30_000));
    }

    /**
     * Each amount's limit is its own day's, the others counted whatever theirs (h; S.C. 2024, c. 17, s. 49(5): $60,000
     * for amounts received after April 16, 2024, $35,000 before): 2024, $35,000 on March 4 and $25,000 on May 6. May's
     * is eligible either way ($25,000 + $35,000 = $60,000), and so March's total is $60,000, past its $35,000: income.
     * March's eligible would make May's eligible too, so it can't be; the only consistent answer is May's alone.
     */
    @Test
    void aLaterHigherLimitsAmountCountsAgainstAnEarlierLowerOne() {
        var year = plans(alex(2024)
                .withdrawals(List.of(
                        hbp("2024-03-04", 35_000).build(),
                        hbp("2024-05-06", 25_000).build()))
                .build());

        assertThat(year.withdrawals().get(0).income()).isTrue();
        assertThat(year.withdrawals().get(1).homeBuyersPlanAmount()).isEqualTo(Money.of(25_000));
        assertThat(year.homeBuyersPlan().balanceAtYearEnd()).isEqualTo(Money.of(25_000));
    }

    /**
     * s. 146.02(1) "eligible amount" (e) with (7)(c): the amount deemed received at the spouse's death is one the
     * person received, its designated person the person; a later amount of their own designating the spouse isn't
     * eligible. 2029, no LLP balance, the spouse dies January 1 and $6,000 is deemed received; $1,000 on March 11 for
     * the spouse is income. For the person it is an eligible amount.
     */
    @Test
    void anLlpAmountForTheSpouseAfterTheDeemedAmountIsIncome() {
        var plan = RrspRequest.LifelongLearningPlan.builder()
                .participationPeriodStart(Year.of(2029))
                .eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                        .date(LocalDate.parse("2029-01-01"))
                        .amount(Money.of(6_000))
                        .build())
                .build();

        var forSpouse = plans(alex(2029)
                .lifelongLearningPlan(plan)
                .withdrawals(List.of(llp("2029-03-11", 1_000)
                        .designatedPerson(DesignatedPerson.SPOUSE)
                        .build()))
                .build());
        var forSelf = plans(alex(2029)
                .lifelongLearningPlan(plan)
                .withdrawals(List.of(llp("2029-03-11", 1_000).build()))
                .build());

        assertThat(forSpouse.withdrawals().getFirst().income()).isTrue();
        assertThat(forSpouse.withdrawals().getFirst().lifelongLearningPlanAmount())
                .isEqualTo(Money.ZERO);
        assertThat(forSpouse.lifelongLearningPlan().designatedPerson()).isEqualTo(DesignatedPerson.INDIVIDUAL);
        assertThat(forSelf.withdrawals().getFirst().lifelongLearningPlanAmount())
                .isEqualTo(Money.of(1_000));
    }

    /**
     * No eligible amount after January of the period's fifth year ("eligible amount" (i)(ii)): 2024 for a 2020 start.
     */
    @Test
    void noLlpWithdrawalAfterJanuaryOfTheFifthYear() {
        var plan = RrspRequest.LifelongLearningPlan.builder()
                .eligibleAmountsReceived(Money.of(5_000))
                .participationPeriodStart(Year.of(2020))
                .qualifyingStudentYears(
                        Set.of(Year.of(2020), Year.of(2021), Year.of(2022), Year.of(2023), Year.of(2024)))
                .build();

        var january = plans(alex(2024)
                .lifelongLearningPlan(plan)
                .withdrawals(List.of(llp("2024-01-31", 1_000).build()))
                .build());
        var february = plans(alex(2024)
                .lifelongLearningPlan(plan)
                .withdrawals(List.of(llp("2024-02-01", 1_000).build()))
                .build());

        assertThat(january.withdrawals().getFirst().income()).isFalse();
        assertThat(february.withdrawals().getFirst().income()).isTrue();
    }

    /**
     * "regular eligible amount" (c) is met by an acquisition before the completion date or by a death "before the end
     * of the calendar year that includes the completion date", either way: 2027, a period begun 2026 with $20,000
     * (completion date October 1, 2027); $10,000 withdrawn January 20, 2027, the home acquired November 15, 2027, after
     * the completion date, and Alex dies December 20, 2027. The death meets (c)(ii); refused only by (i), the January
     * amount is deemed received at the end of 2026 (s. 146.01(2)(d)), within 2026's $60,000 with the $20,000. No
     * designation: (6) includes the balance immediately before the death, $30,000.
     */
    @Test
    void aDeathInTheCompletionDatesYearMeetsTheAcquisitionCondition() {
        var year = plans(alex(2027)
                .dateOfDeath(LocalDate.parse("2027-12-20"))
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(20_000))
                        .completionDate(LocalDate.parse("2027-10-01"))
                        .build())
                .withdrawals(List.of(hbp("2027-01-20", 10_000)
                        .qualifyingHomeAcquired(LocalDate.parse("2027-11-15"))
                        .build()))
                .build());

        assertThat(year.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(10_000));
        assertThat(year.withdrawals().getFirst().income()).isFalse();
        assertThat(year.homeBuyersPlan().deathIncome()).isEqualTo(Money.of(30_000));
    }

    /**
     * s. 146.01(2)(d)(iii) reads (i) at the end of the year before, so a January amount joins a period that began then,
     * whatever its completion date: 2027, a survivor's period opened by $10,000 deemed received at the spouse's death
     * in March 2026 (s. 146.01(7)(b)), its completion date the spouse's, October 1, 2019 ((7)(c)(ii)), first year 2026.
     * $20,000 withdrawn January 10, 2027 is refused by (i) alone (a $10,000 balance at 2027's start); at December 31,
     * 2026, (i) holds (nil at 2026's start) and (h) has $10,000 + $20,000 within $60,000: deemed received then, an
     * eligible amount, its completion date the deemed amount's ((7)(d)). 2027's instalment: A = $30,000, D = 7 (2020 to
     * 2026), $30,000 / 8 = $3,750.
     */
    @Test
    void aJanuaryWithdrawalJoinsThePeriodBegunTheYearBefore() {
        var year = plans(alex(2027)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(10_000))
                        .completionDate(LocalDate.parse("2019-10-01"))
                        .participationPeriodStart(Year.of(2026))
                        .build())
                .withdrawals(List.of(hbp("2027-01-10", 20_000).build()))
                .build());

        assertThat(year.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(20_000));
        assertThat(year.withdrawals().getFirst().income()).isFalse();
        assertThat(year.homeBuyersPlan().completionDate()).isEqualTo(LocalDate.parse("2019-10-01"));
        assertThat(year.homeBuyersPlan().minimumRepayment()).isEqualTo(Money.of(3_750));
    }

    /**
     * A departure and a death on the same day: the request takes a departure on the day of the death, none after it, so
     * the departure comes first (a convention): 2026, $10,000 withdrawn March 2, the home acquired later, Alex leaves
     * Canada and dies on August 3. (g)(ii) asks residence from the withdrawal to the death: left that day, not
     * throughout, so the withdrawal is no eligible amount, income.
     */
    @Test
    void aDepartureOnTheDayOfTheDeathComesFirst() {
        var year = plans(alex(2026)
                .departureFromCanada(LocalDate.parse("2026-08-03"))
                .dateOfDeath(LocalDate.parse("2026-08-03"))
                .withdrawals(List.of(hbp("2026-03-02", 10_000)
                        .qualifyingHomeAcquired(LocalDate.parse("2026-09-15"))
                        .build()))
                .build());

        assertThat(year.withdrawals().getFirst().income()).isTrue();
    }

    private static RepaymentPlans.Treatment only(RrspRequest.RrspRequestBuilder request) {
        return plans(request.build()).withdrawals().getFirst();
    }

    private void isIncome(RepaymentPlans.Treatment treatment, boolean withheldOn) {
        assertThat(treatment.income()).isTrue();
        assertThat(treatment.homeBuyersPlanAmount()).isEqualTo(Money.ZERO);
        assertThat(treatment.lifelongLearningPlanAmount()).isEqualTo(Money.ZERO);
        assertThat(treatment.withheldOn()).isEqualTo(withheldOn);
    }

    private void isExcluded(RepaymentPlans.Treatment treatment) {
        assertThat(treatment.income()).isFalse();
        assertThat(treatment.homeBuyersPlanAmount()).isEqualTo(Money.ZERO);
        assertThat(treatment.lifelongLearningPlanAmount()).isEqualTo(Money.ZERO);
        assertThat(treatment.withheldOn()).isFalse();
    }

    /**
     * "regular eligible amount" (a), (b), (d), (e), (f), each failing alone on $20,000 withdrawn June 1, 2026: a
     * rental, no written agreement, a home owned 31 days before (May 1; "not more than 30 days before"), an
     * owner-occupied home in the four years before. Each is income, and withheld on: Reg. 104(3)'s certificate fails at
     * (b), (a), (c) (T1036's question 5: owned more than 30 days before) and (f). Owned 30 days before (May 2), or by a
     * specified disabled person's buyer who had a home, it is an eligible amount, with no tax withheld.
     */
    @Test
    void anHbpWithdrawalFailingACertifiedConditionIsIncomeAndWithheldOn() {
        for (var failing : List.of(
                hbp("2026-06-01", 20_000).principalPlaceOfResidence(false).build(),
                hbp("2026-06-01", 20_000).writtenAgreement(false).build(),
                hbp("2026-06-01", 20_000)
                        .qualifyingHomeAcquired(LocalDate.parse("2026-05-01"))
                        .build(),
                hbp("2026-06-01", 20_000).ownerOccupiedHome(true).build())) {
            var year = plans(alex(2026).withdrawals(List.of(failing)).build());
            isIncome(year.withdrawals().getFirst(), true);
            assertThat(year.homeBuyersPlan()).isNull();
        }
        for (var eligible : List.of(
                hbp("2026-06-01", 20_000).build(),
                hbp("2026-06-01", 20_000)
                        .qualifyingHomeAcquired(LocalDate.parse("2026-05-02"))
                        .build(),
                hbp("2026-06-01", 20_000)
                        .specifiedDisabledPerson(true)
                        .ownerOccupiedHome(true)
                        .build())) {
            var year = plans(alex(2026).withdrawals(List.of(eligible)).build());
            var treatment = year.withdrawals().getFirst();
            assertThat(treatment.homeBuyersPlanAmount()).isEqualTo(Money.of(20_000));
            assertThat(treatment.income()).isFalse();
            assertThat(treatment.withheldOn()).isFalse();
            assertThat(year.homeBuyersPlan().eligibleAmounts()).isEqualTo(Money.of(20_000));
            assertThat(year.homeBuyersPlan().completionDate()).isEqualTo(LocalDate.parse("2027-10-01"));
        }
    }

    /**
     * (c): the home acquired before the completion date, October 1, 2027 for an amount of 2026. Acquired September 30,
     * 2027 it is an eligible amount; on October 1, or never, it is income, though nothing was withheld (the certificate
     * stood when it was paid). Repaid in time as an excluded withdrawal it is neither ("excluded withdrawal" (b): an
     * eligible amount but for (c) and (g)).
     */
    @Test
    void theHomeIsAcquiredBeforeTheCompletionDate() {
        var inTime = hbp("2026-06-01", 20_000).qualifyingHomeAcquired(LocalDate.parse("2027-09-30"));
        var late = hbp("2026-06-01", 20_000).qualifyingHomeAcquired(LocalDate.parse("2027-10-01"));
        var never = hbp("2026-06-01", 20_000).qualifyingHomeNotAcquired(true);

        assertThat(only(alex(2026).withdrawals(List.of(inTime.build()))).homeBuyersPlanAmount())
                .isEqualTo(Money.of(20_000));
        isIncome(only(alex(2026).withdrawals(List.of(late.build()))), false);
        isIncome(only(alex(2026).withdrawals(List.of(never.build()))), false);
        isExcluded(only(alex(2026)
                .withdrawals(List.of(late.repaidAsExcludedWithdrawal(true).build()))));
        isExcluded(only(alex(2026)
                .withdrawals(List.of(never.repaidAsExcludedWithdrawal(true).build()))));
        // Failing another condition as well ((e), (f)), it is income though repaid.
        isIncome(
                only(alex(2026)
                        .withdrawals(List.of(never.ownerOccupiedHome(true).build()))),
                true);
        // Marked as repaid, an eligible amount stays one.
        assertThat(only(alex(2026)
                                .withdrawals(List.of(
                                        inTime.repaidAsExcludedWithdrawal(true).build())))
                        .homeBuyersPlanAmount())
                .isEqualTo(Money.of(20_000));
    }

    /**
     * (g): resident at the withdrawal where the home came first, else from it to the acquisition. Leaving Canada
     * September 1, 2026: $20,000 withdrawn March 1 for a home acquired February 15 is an eligible amount (and s.
     * 146.01(5) then includes the balance), as is one whose home's day isn't given (taken as before any departure); one
     * whose home is acquired October 1, after the departure, is income, or excluded where repaid. Withdrawn after a
     * departure on February 1 it is income, withheld on (Reg. 104(3)(d)), and no excluded withdrawal though repaid
     * ("received while the individual was resident in Canada").
     */
    @Test
    void residenceAtAnHbpWithdrawalAndToTheAcquisition() {
        var leaving = LocalDate.parse("2026-09-01");
        var homeFirst = plans(alex(2026)
                .departureFromCanada(leaving)
                .withdrawals(List.of(hbp("2026-03-01", 20_000)
                        .qualifyingHomeAcquired(LocalDate.parse("2026-02-15"))
                        .build()))
                .build());
        assertThat(homeFirst.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(20_000));
        assertThat(homeFirst.homeBuyersPlan().departureIncome()).isEqualTo(Money.of(20_000));
        assertThat(only(alex(2026)
                                .departureFromCanada(leaving)
                                .withdrawals(List.of(hbp("2026-03-01", 20_000).build())))
                        .homeBuyersPlanAmount())
                .isEqualTo(Money.of(20_000));

        var homeAfter = hbp("2026-03-01", 20_000).qualifyingHomeAcquired(LocalDate.parse("2026-10-01"));
        isIncome(only(alex(2026).departureFromCanada(leaving).withdrawals(List.of(homeAfter.build()))), false);
        isExcluded(only(alex(2026)
                .departureFromCanada(leaving)
                .withdrawals(List.of(homeAfter.repaidAsExcludedWithdrawal(true).build()))));

        var gone = alex(2026).departureFromCanada(LocalDate.parse("2026-02-01"));
        isIncome(only(gone.withdrawals(List.of(hbp("2026-03-01", 20_000).build()))), true);
        isIncome(
                only(gone.withdrawals(List.of(hbp("2026-03-01", 20_000)
                        .repaidAsExcludedWithdrawal(true)
                        .build()))),
                true);
    }

    /**
     * (i): no eligible amount while an earlier year's balance is open. With $20,000 of 2025 still to repay, $10,000
     * withdrawn in March 2026 is income, withheld on (Reg. 104(3)(g)), repaid or not (an excluded withdrawal is one
     * eligible but for (c) and (g) alone). A January amount is deemed received in 2025 only where it meets the other
     * conditions (s. 146.01(2)(d)): from one who owned a home it is income; and not where the period began in 2024.
     */
    @Test
    void noHbpAmountWhileAnEarlierYearsBalanceIsOpen() {
        var openedLastYear = RrspRequest.HomeBuyersPlan.builder()
                .eligibleAmountsReceived(Money.of(20_000))
                .completionDate(LocalDate.parse("2026-10-01"))
                .build();

        isIncome(
                only(alex(2026)
                        .homeBuyersPlan(openedLastYear)
                        .withdrawals(List.of(hbp("2026-03-01", 10_000).build()))),
                true);
        isIncome(
                only(alex(2026)
                        .homeBuyersPlan(openedLastYear)
                        .withdrawals(List.of(hbp("2026-03-01", 10_000)
                                .qualifyingHomeNotAcquired(true)
                                .repaidAsExcludedWithdrawal(true)
                                .build()))),
                true);
        isIncome(
                only(alex(2026)
                        .homeBuyersPlan(openedLastYear)
                        .withdrawals(List.of(hbp("2026-01-20", 10_000)
                                .ownerOccupiedHome(true)
                                .build()))),
                true);
        var january = plans(alex(2026)
                .homeBuyersPlan(openedLastYear)
                .withdrawals(List.of(hbp("2026-01-20", 10_000).build()))
                .build());
        assertThat(january.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(10_000));
        assertThat(january.withdrawals().getFirst().withheldOn()).isFalse();
        assertThat(january.homeBuyersPlan().completionDate()).isEqualTo(LocalDate.parse("2026-10-01"));
        isIncome(
                only(alex(2026)
                        .homeBuyersPlan(openedLastYear.withCompletionDate(LocalDate.parse("2025-10-01")))
                        .withdrawals(List.of(hbp("2026-01-20", 10_000).build()))),
                true);
    }

    /**
     * "excluded withdrawal" (b)(i) keeps (h): with $50,000 an eligible amount on March 1, 2026, a second withdrawal on
     * April 1 whose home is never acquired, repaid in time, is excluded at $10,000 ($60,000 in all) and income a cent
     * past it, where the certificate's limit is passed too (Reg. 104(3)(e)).
     */
    @Test
    void anExcludedHbpWithdrawalIsWithinTheYearsLimit() {
        var first = hbp("2026-03-01", 50_000).build();
        var second = hbp("2026-04-01", 10_000).qualifyingHomeNotAcquired(true).repaidAsExcludedWithdrawal(true);

        var within =
                plans(alex(2026).withdrawals(List.of(first, second.build())).build());
        assertThat(within.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(50_000));
        isExcluded(within.withdrawals().get(1));
        var past = plans(alex(2026)
                .withdrawals(List.of(first, second.amount(Money.of("10000.01")).build()))
                .build());
        isIncome(past.withdrawals().get(1), true);
    }

    /**
     * s. 146.02(1) "eligible amount" (f), (g), (h) on $5,000 withdrawn March 1, 2026. Not enrolled nor entitled to
     * enrol ((f)): income, withheld on (Reg. 104.1(1)(a)). Not staying enrolled ((h)): income, or excluded where
     * repaid, unless the person dies in the year ("except where the individual dies after the particular time and
     * before April of the following year"), the day of the withdrawal too. Leaving Canada September 1 ((g)): income or
     * excluded the same way. Withdrawn after leaving February 1: income, withheld on ((b)), repaid or not.
     */
    @Test
    void anLlpWithdrawalFailingACondition() {
        isIncome(
                only(alex(2026)
                        .withdrawals(List.of(llp("2026-03-01", 5_000)
                                .enrolledOrEntitledToEnrol(false)
                                .build()))),
                true);
        isIncome(
                only(alex(2026)
                        .withdrawals(List.of(llp("2026-03-01", 5_000)
                                .enrolledOrEntitledToEnrol(false)
                                .repaidAsExcludedWithdrawal(true)
                                .build()))),
                true);

        var leftTheProgram = llp("2026-03-01", 5_000).staysEnrolled(false);
        isIncome(only(alex(2026).withdrawals(List.of(leftTheProgram.build()))), false);
        for (String death : List.of("2026-09-01", "2026-03-01")) {
            var died = plans(alex(2026)
                    .dateOfDeath(LocalDate.parse(death))
                    .withdrawals(List.of(leftTheProgram.build()))
                    .build());
            assertThat(died.withdrawals().getFirst().lifelongLearningPlanAmount())
                    .isEqualTo(Money.of(5_000));
            assertThat(died.lifelongLearningPlan().deathIncome()).isEqualTo(Money.of(5_000));
        }
        isExcluded(only(alex(2026)
                .withdrawals(
                        List.of(leftTheProgram.repaidAsExcludedWithdrawal(true).build()))));

        var leaving = alex(2026).departureFromCanada(LocalDate.parse("2026-09-01"));
        isIncome(only(leaving.withdrawals(List.of(llp("2026-03-01", 5_000).build()))), false);
        isExcluded(only(leaving.withdrawals(List.of(
                llp("2026-03-01", 5_000).repaidAsExcludedWithdrawal(true).build()))));

        var gone = alex(2026).departureFromCanada(LocalDate.parse("2026-02-01"));
        isIncome(only(gone.withdrawals(List.of(llp("2026-03-01", 5_000).build()))), true);
        isIncome(
                only(gone.withdrawals(List.of(llp("2026-03-01", 5_000)
                        .repaidAsExcludedWithdrawal(true)
                        .build()))),
                true);
    }

    /**
     * (c), (d) and Reg. 104.1(1)(c), (d): $6,000 on March 1, 2026 and $5,000 on April 1 pass $10,000 in the year, so
     * April's is income and withheld on. With $15,000 received in 2024 and 2025 in a period still open (2026 its third
     * year, the student a qualifying student in 2025, so no repayment period yet), $5,000 more reaches the $20,000 and
     * is an eligible amount; a cent more is income, withheld on.
     */
    @Test
    void anLlpWithdrawalPastTheYearsOrThePeriodsLimit() {
        var year = plans(alex(2026)
                .withdrawals(List.of(
                        llp("2026-03-01", 6_000).build(),
                        llp("2026-04-01", 5_000).build()))
                .build());
        assertThat(year.withdrawals().getFirst().lifelongLearningPlanAmount()).isEqualTo(Money.of(6_000));
        assertThat(year.withdrawals().getFirst().withheldOn()).isFalse();
        isIncome(year.withdrawals().get(1), true);
        assertThat(year.lifelongLearningPlan().eligibleAmounts()).isEqualTo(Money.of(6_000));

        var open = RrspRequest.LifelongLearningPlan.builder()
                .eligibleAmountsReceived(Money.of(15_000))
                .participationPeriodStart(Year.of(2024))
                .qualifyingStudentYears(Set.of(Year.of(2025)))
                .build();
        var reaches = only(alex(2026)
                .lifelongLearningPlan(open)
                .withdrawals(List.of(llp("2026-03-01", 5_000).build())));
        assertThat(reaches.lifelongLearningPlanAmount()).isEqualTo(Money.of(5_000));
        assertThat(reaches.withheldOn()).isFalse();
        isIncome(
                only(alex(2026)
                        .lifelongLearningPlan(open)
                        .withdrawals(List.of(llp("2026-03-01", 5_000)
                                .amount(Money.of("5000.01"))
                                .build()))),
                true);
    }

    /**
     * s. 146.02(7)(c), (d): the amount deemed received at the spouse's death makes the person its designated person
     * unless an eligible amount received before the death designated another. $5,000 withdrawn for the spouse on the
     * day of the death (June 1, 2026) comes before it: an eligible amount, the spouse the period's designated person,
     * and the $6,000 deemed received no part of the year's limit at that time ($5,000 + $6,000 would pass $10,000); the
     * balance is $11,000.
     */
    @Test
    void anLlpAmountForTheSpouseOnTheDayOfTheDeathComesBeforeTheDeemedAmount() {
        var year = plans(alex(2026)
                .lifelongLearningPlan(RrspRequest.LifelongLearningPlan.builder()
                        .participationPeriodStart(Year.of(2026))
                        .eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .amount(Money.of(6_000))
                                .build())
                        .build())
                .withdrawals(List.of(llp("2026-06-01", 5_000)
                        .designatedPerson(DesignatedPerson.SPOUSE)
                        .build()))
                .build());

        assertThat(year.withdrawals().getFirst().lifelongLearningPlanAmount()).isEqualTo(Money.of(5_000));
        assertThat(year.lifelongLearningPlan().designatedPerson()).isEqualTo(DesignatedPerson.SPOUSE);
        assertThat(year.lifelongLearningPlan().eligibleAmounts()).isEqualTo(Money.of(5_000));
        assertThat(year.lifelongLearningPlan().balanceAtYearEnd()).isEqualTo(Money.of(11_000));
    }

    /**
     * s. 146.02(4) D: "the lesser of 9 and the number of calendar years" of the repayment period before the year. A
     * period begun in 2010 with no student years repays from 2012, its third year; in 2026, fourteen years on, D is 9,
     * so the $10,000 less the $4,000 repaid is all due: $6,000 / (10 − 9).
     */
    @Test
    void anLlpsLastRepaymentYearTakesTheWholeBalance() {
        var llp = plans(alex(2026)
                        .lifelongLearningPlan(RrspRequest.LifelongLearningPlan.builder()
                                .eligibleAmountsReceived(Money.of(10_000))
                                .repaymentsDesignated(Money.of(4_000))
                                .participationPeriodStart(Year.of(2010))
                                .build())
                        .build())
                .lifelongLearningPlan();

        assertThat(llp.repaymentPeriodStart()).isEqualTo(Year.of(2012));
        assertThat(llp.repaymentYears()).isEqualTo(9);
        assertThat(llp.minimumRepayment()).isEqualTo(Money.of(6_000));
        assertThat(llp.shortfall()).isEqualTo(Money.of(6_000));
        assertThat(llp.balanceAtYearEnd()).isEqualTo(Money.ZERO);
    }

    /**
     * "regular eligible amount" (g)(ii): resident from the withdrawal to the earlier of death and acquisition. When no
     * home is acquired ({@code qualifyingHomeNotAcquired = true}) and Alex departs before dying, Alex is not resident
     * throughout the period to death: income (and excluded if repaid). Without a departure, dying satisfies both (c)
     * and (g). An undated acquisition ({@code qualifyingHomeNotAcquired = false}) is taken as before departure.
     */
    @Test
    void anHbpWithNonAcquisitionAndDepartureBeforeDeathFailsResidence() {
        var departedAndDied = plans(alex(2026)
                .departureFromCanada(LocalDate.parse("2026-07-01"))
                .dateOfDeath(LocalDate.parse("2026-09-01"))
                .withdrawals(List.of(hbp("2026-03-01", 20_000)
                        .qualifyingHomeNotAcquired(true)
                        .build()))
                .build());
        isIncome(departedAndDied.withdrawals().getFirst(), false);
        assertThat(departedAndDied.homeBuyersPlan()).isNull();

        var repaid = only(alex(2026)
                .departureFromCanada(LocalDate.parse("2026-07-01"))
                .dateOfDeath(LocalDate.parse("2026-09-01"))
                .withdrawals(List.of(hbp("2026-03-01", 20_000)
                        .qualifyingHomeNotAcquired(true)
                        .repaidAsExcludedWithdrawal(true)
                        .build())));
        isExcluded(repaid);

        var diedResident = plans(alex(2026)
                .dateOfDeath(LocalDate.parse("2026-09-01"))
                .withdrawals(List.of(hbp("2026-03-01", 20_000)
                        .qualifyingHomeNotAcquired(true)
                        .build()))
                .build());
        assertThat(diedResident.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(20_000));
        assertThat(diedResident.homeBuyersPlan().deathIncome()).isEqualTo(Money.of(20_000));

        var undated = plans(alex(2026)
                .departureFromCanada(LocalDate.parse("2026-07-01"))
                .dateOfDeath(LocalDate.parse("2026-09-01"))
                .withdrawals(List.of(hbp("2026-03-01", 20_000).build()))
                .build());
        assertThat(undated.withdrawals().getFirst().homeBuyersPlanAmount()).isEqualTo(Money.of(20_000));
    }

    /**
     * Reg. 104(3)(e) and T1036 Part A Q3b: January HBP continuations of last year's participation period avoid
     * withholding while the prior year's eligible amounts plus certified January withdrawals stay within the prior
     * year's limit; uncertified withdrawals (failing a condition or exceeding the limit) do not count toward "such
     * payments" for later lawful withdrawals.
     */
    @Test
    void hbpWithholdingTracksOnlyCertifiedPaymentsIncludingJanuaryContinuations() {
        var january = plans(alex(2027)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(40_000))
                        .completionDate(LocalDate.parse("2027-10-01"))
                        .build())
                .withdrawals(List.of(
                        hbp("2027-01-10", 15_000).build(),
                        hbp("2027-01-20", 10_000).build(),
                        hbp("2027-01-25", 5_000).build(),
                        hbp("2027-02-01", 1_000).build()))
                .build());
        assertThat(january.withdrawals().get(0).homeBuyersPlanAmount()).isEqualTo(Money.of(15_000));
        assertThat(january.withdrawals().get(0).withheldOn()).isFalse();
        isIncome(january.withdrawals().get(1), true);
        assertThat(january.withdrawals().get(2).homeBuyersPlanAmount()).isEqualTo(Money.of(5_000));
        assertThat(january.withdrawals().get(2).withheldOn()).isFalse();
        isIncome(january.withdrawals().get(3), true);

        var sameYear = plans(alex(2026)
                .withdrawals(List.of(
                        hbp("2026-03-01", 50_000).writtenAgreement(false).build(),
                        hbp("2026-04-01", 40_000).build(),
                        hbp("2026-05-01", 25_000).build(),
                        hbp("2026-06-01", 20_000).build()))
                .build());
        isIncome(sameYear.withdrawals().get(0), true);
        assertThat(sameYear.withdrawals().get(1).homeBuyersPlanAmount()).isEqualTo(Money.of(40_000));
        assertThat(sameYear.withdrawals().get(1).withheldOn()).isFalse();
        isIncome(sameYear.withdrawals().get(2), true);
        assertThat(sameYear.withdrawals().get(3).homeBuyersPlanAmount()).isEqualTo(Money.of(20_000));
        assertThat(sameYear.withdrawals().get(3).withheldOn()).isFalse();
    }

    /**
     * Reg. 104.1(1)(c): LLP withholding sums only certified ("such") payments, so an earlier uncertified withdrawal
     * (failing enrolment or exceeding the $10,000 annual limit) does not trigger withholding on a later lawful one.
     */
    @Test
    void llpWithholdingTracksOnlyCertifiedPayments() {
        var year = plans(alex(2026)
                .withdrawals(List.of(
                        llp("2026-03-01", 6_000)
                                .enrolledOrEntitledToEnrol(false)
                                .build(),
                        llp("2026-04-01", 8_000).build(),
                        llp("2026-05-01", 5_000).build(),
                        llp("2026-06-01", 2_000).build()))
                .build());

        isIncome(year.withdrawals().get(0), true);
        assertThat(year.withdrawals().get(1).lifelongLearningPlanAmount()).isEqualTo(Money.of(8_000));
        assertThat(year.withdrawals().get(1).withheldOn()).isFalse();
        isIncome(year.withdrawals().get(2), true);
        assertThat(year.withdrawals().get(3).lifelongLearningPlanAmount()).isEqualTo(Money.of(2_000));
        assertThat(year.withdrawals().get(3).withheldOn()).isFalse();
    }

    /**
     * "excluded withdrawal" (b)(i) and s. 146.01(2)(d): multiple same-year excluded withdrawals respect the $60,000
     * annual cap cumulatively, and repaid January continuations of last year's participation period are excluded while
     * cumulatively within the prior year's limit.
     */
    @Test
    void excludedHbpWithdrawalsRespectCumulativeCapAndJanuaryContinuations() {
        var sameYear = plans(alex(2026)
                .withdrawals(List.of(
                        hbp("2026-03-01", 40_000)
                                .qualifyingHomeNotAcquired(true)
                                .repaidAsExcludedWithdrawal(true)
                                .build(),
                        hbp("2026-04-01", 20_000)
                                .qualifyingHomeNotAcquired(true)
                                .repaidAsExcludedWithdrawal(true)
                                .build(),
                        hbp("2026-05-01", 1)
                                .qualifyingHomeNotAcquired(true)
                                .repaidAsExcludedWithdrawal(true)
                                .build()))
                .build());
        isExcluded(sameYear.withdrawals().get(0));
        isExcluded(sameYear.withdrawals().get(1));
        isIncome(sameYear.withdrawals().get(2), true);

        var january = plans(alex(2027)
                .homeBuyersPlan(RrspRequest.HomeBuyersPlan.builder()
                        .eligibleAmountsReceived(Money.of(40_000))
                        .completionDate(LocalDate.parse("2027-10-01"))
                        .build())
                .withdrawals(List.of(
                        hbp("2027-01-10", 15_000)
                                .qualifyingHomeNotAcquired(true)
                                .repaidAsExcludedWithdrawal(true)
                                .build(),
                        hbp("2027-01-20", 10_000)
                                .qualifyingHomeNotAcquired(true)
                                .repaidAsExcludedWithdrawal(true)
                                .build(),
                        hbp("2027-01-25", 5_000)
                                .qualifyingHomeNotAcquired(true)
                                .repaidAsExcludedWithdrawal(true)
                                .build()))
                .build());
        isExcluded(january.withdrawals().get(0));
        isIncome(january.withdrawals().get(1), true);
        isExcluded(january.withdrawals().get(2));
    }

    private static HomeBuyersPlanWithdrawal.HomeBuyersPlanWithdrawalBuilder<?, ?> hbp(String date, long amount) {
        return HomeBuyersPlanWithdrawal.builder().date(LocalDate.parse(date)).amount(Money.of(amount));
    }

    private static LifelongLearningPlanWithdrawal.LifelongLearningPlanWithdrawalBuilder<?, ?> llp(
            String date, long amount) {
        return LifelongLearningPlanWithdrawal.builder()
                .date(LocalDate.parse(date))
                .amount(Money.of(amount));
    }
}
