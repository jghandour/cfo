package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.calculate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Canada workers benefit full-time student exclusion (ITA s. 122.7(1) "ineligible individual" (b), Schedule 6), worked
 * by hand from the Act before the engine ran for 2026: basic single max $1,665 (threshold $27,392), family max $2,869
 * (threshold $31,251), phase-in 27% over $3,000, disability supplement max $860 (27% over $1,150).
 */
class WorkersBenefitStudentTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId CHILD = PersonId.of("child");

    @Test
    void singleStudentWithoutEligibleDependantGetsNoCwbOrSupplementAndZeroAcwb() {
        // Age 22, $15,000 employment, DTC-eligible, fullTimeStudentOver13Weeks = true, RC210 $300 basic + $200 supp.
        // Without student flag: $1,665 basic + $860 supplement = $2,525 line 45300, and $500 line 41500. With student
        // flag (no eligible dependant): ineligible individual under s. 122.7(1)(b), $0 basic, $0 supplement,
        // s. 117(2.1)(b)(ii) limit capped at $0 benefit -> $0 line 41500.
        var studentTax = calculate(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(student(ALEX, 22, 15_000)
                                .disability(true)
                                .basicAdvancedWorkersBenefit(Money.of(300))
                                .advancedWorkersBenefitDisabilitySupplement(Money.of(200))
                                .build()))
                        .build())
                .people()
                .get(ALEX);
        var nonStudentTax = calculate(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(nonStudent(ALEX, 22, 15_000)
                                .disability(true)
                                .basicAdvancedWorkersBenefit(Money.of(300))
                                .advancedWorkersBenefitDisabilitySupplement(Money.of(200))
                                .build()))
                        .build())
                .people()
                .get(ALEX);

        assertThat(Objects.requireNonNull(studentTax).tax().workersBenefitDeemedPaid())
                .isEqualTo(Money.ZERO);
        assertThat(studentTax.tax().workersBenefitDisabilitySupplement()).isEqualTo(Money.ZERO);
        assertThat(studentTax.tax().advancedWorkersBenefit()).isNull();

        assertThat(Objects.requireNonNull(nonStudentTax).tax().workersBenefitDeemedPaid())
                .isEqualTo(Money.of(2_525));
        assertThat(nonStudentTax.tax().workersBenefitDisabilitySupplement()).isEqualTo(Money.of(860));
        assertThat(nonStudentTax.tax().advancedWorkersBenefit()).isEqualTo(Money.of(500));
    }

    @Test
    void singleStudentWithEligibleDependantReceivesFamilyCwb() {
        // s. 122.7(1) "ineligible individual" (b) "except where the individual has an eligible dependant": child under
        // 19 keeps the student eligible and gives family max $2,869 (27% * ($15,000 - $3,000) = $3,240 -> capped at
        // $2,869, $15,000 < $31,251).
        var response = calculate(PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(student(ALEX, 22, 15_000).build()))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .id(CHILD)
                        .type(PersonalTaxRequest.Dependant.Type.CHILD)
                        .age(5)
                        .claimantIds(List.of(ALEX))
                        .build()))
                .build());
        var tax = Objects.requireNonNull(response.people().get(ALEX)).tax();

        assertThat(tax.workersBenefitDeemedPaid()).isEqualTo(Money.of(2_869));
    }

    @Test
    void coupleWithOneIneligibleStudentAssessesOtherAsSingleAndGivesClaimantBothBox10Advances() {
        // Alex (age 18, eligible via s. 122.7(1) "eligible individual" (b) cohabiting spouse of another individual,
        // $10,000 employment, RC210 box 10 = $200) + Sam (age 25, student >13w, $20,000 employment, $80,000 interest,
        // RC210 box 10 = $300, box 11 = $150; no child):
        // Sam is an ineligible individual ($0 CWB) and not Alex's "eligible spouse".
        // Alex receives SINGLE CWB on Alex's own $10,000 alone: min($1,665, 27% * $7,000 = $1,890) = $1,665.00!
        // Under s. 117(2.1)(b)(i), Alex (the sole eligible spouse for s. 122.7(2), despite lower working income) takes
        // Alex's box 10 ($200) + cohabiting spouse Sam's box 10 ($300) = $500.00; Sam gets (b)(ii) capped at $0 = $0.
        var response = calculate(PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(
                        nonStudent(ALEX, 18, 10_000)
                                .basicAdvancedWorkersBenefit(Money.of(200))
                                .supportsSpouse(false)
                                .build(),
                        student(SAM, 25, 20_000)
                                .t5Slips(List.of(T5Slip.builder()
                                        .payerId(PayerId.of("bank"))
                                        .interest(Money.of(80_000))
                                        .build()))
                                .basicAdvancedWorkersBenefit(Money.of(300))
                                .advancedWorkersBenefitDisabilitySupplement(Money.of(150))
                                .supportsSpouse(false)
                                .build()))
                .build());
        var alex = Objects.requireNonNull(response.people().get(ALEX)).tax();
        var sam = Objects.requireNonNull(response.people().get(SAM)).tax();

        assertThat(alex.workersBenefitDeemedPaid()).isEqualTo(Money.of(1_665));
        assertThat(alex.advancedWorkersBenefit()).isEqualTo(Money.of(500));
        assertThat(sam.workersBenefitDeemedPaid()).isEqualTo(Money.ZERO);
        assertThat(sam.advancedWorkersBenefit()).isNull();
    }

    @Test
    void coupleWhereBothAreStudentsWithOwnOrSharedEligibleChild() {
        // Without a child: both ineligible -> $0.
        var noChild = calculate(PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(
                        student(ALEX, 24, 15_000).supportsSpouse(false).build(),
                        student(SAM, 23, 5_000).supportsSpouse(false).build()))
                .build());
        assertThat(Objects.requireNonNull(noChild.people().get(ALEX)).tax().workersBenefitDeemedPaid())
                .isEqualTo(Money.ZERO);
        assertThat(Objects.requireNonNull(noChild.people().get(SAM)).tax().workersBenefitDeemedPaid())
                .isEqualTo(Money.ZERO);

        // Shared child under 19: neither is ineligible -> couple family CWB $2,869 claimed by greater working income
        // (Alex).
        var sharedChild = calculate(PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(
                        student(ALEX, 24, 15_000).supportsSpouse(false).build(),
                        student(SAM, 23, 5_000).supportsSpouse(false).build()))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .id(CHILD)
                        .type(PersonalTaxRequest.Dependant.Type.CHILD)
                        .age(4)
                        .claimantIds(List.of(ALEX, SAM))
                        .build()))
                .build());
        assertThat(Objects.requireNonNull(sharedChild.people().get(ALEX)).tax().workersBenefitDeemedPaid())
                .isEqualTo(Money.of(2_869));
        assertThat(Objects.requireNonNull(sharedChild.people().get(SAM)).tax().workersBenefitDeemedPaid())
                .isEqualTo(Money.ZERO);

        // Only Alex can claim CHILD (e.g. Alex's child, not Sam's) while Sam is a student with $100,000 interest
        // income: Sam is ineligible, Alex has an eligible dependant -> Alex gets $2,869 family CWB on Alex's income
        // alone.
        var ownChildHighIncomeSpouse = calculate(PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(
                        student(ALEX, 24, 15_000).supportsSpouse(false).build(),
                        student(SAM, 23, 0)
                                .t5Slips(List.of(T5Slip.builder()
                                        .payerId(PayerId.of("bank"))
                                        .interest(Money.of(100_000))
                                        .build()))
                                .supportsSpouse(false)
                                .build()))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .id(CHILD)
                        .type(PersonalTaxRequest.Dependant.Type.CHILD)
                        .age(4)
                        .claimantIds(List.of(ALEX))
                        .build()))
                .build());
        assertThat(Objects.requireNonNull(ownChildHighIncomeSpouse.people().get(ALEX))
                        .tax()
                        .workersBenefitDeemedPaid())
                .isEqualTo(Money.of(2_869));
        assertThat(Objects.requireNonNull(ownChildHighIncomeSpouse.people().get(SAM))
                        .tax()
                        .workersBenefitDeemedPaid())
                .isEqualTo(Money.ZERO);
    }

    @Test
    void electingPensionSplitWithStudentSpouseKeepsSingleCwbForNonStudent() {
        // Alex (age 66, non-student, $12,000 employment + $18,000 pensionIncome = $30,000) + Sam (age 64,
        // fullTimeStudentOver13Weeks = true, $0 income). Electing LEAST_TAX shifts up to $9,000 of pension income to
        // Sam, lowering Alex's net income to $21,000 (below single CWB threshold $27,392 -> full $1,665.00 single CWB)
        // while Sam stays ineligible ($0 CWB).
        var response = calculate(PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(
                        nonStudent(ALEX, 66, 12_000)
                                .pensionPlanIncome(Money.of(18_000))
                                .supportsSpouse(false)
                                .build(),
                        student(SAM, 64, 0).supportsSpouse(false).build()))
                .build());
        var alex = Objects.requireNonNull(response.people().get(ALEX)).tax();
        var sam = Objects.requireNonNull(response.people().get(SAM)).tax();

        assertThat(alex.splitPensionDeduction()).isGreaterThan(Money.ZERO);
        assertThat(alex.workersBenefitDeemedPaid()).isEqualTo(Money.of(1_665));
        assertThat(sam.workersBenefitDeemedPaid()).isEqualTo(Money.ZERO);
    }

    private static PersonalTaxRequest.Taxpayer.TaxpayerBuilder student(PersonId id, int age, int employmentIncome) {
        return nonStudent(id, age, employmentIncome).fullTimeStudentOver13Weeks(true);
    }

    private static PersonalTaxRequest.Taxpayer.TaxpayerBuilder nonStudent(PersonId id, int age, int employmentIncome) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(id)
                .province(Province.ON)
                .age(age)
                .employmentIncome(Money.of(employmentIncome))
                .payDeductions(PersonalTaxRequest.PayDeductions.builder().build());
    }
}
