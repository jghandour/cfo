package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.personal.CareCreditModel;
import com.jagsits.financial.common.specification.personal.CoupleCase;
import com.jagsits.financial.common.specification.personal.FederalTaxModel;
import com.jagsits.financial.common.specification.personal.PersonalReferenceData;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxEngine;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Couples a survey found, each fixed where the model and the engine once differed. */
class CoupleExamplesTest implements WithAssertions {

    /**
     * The first, 64, with foreign interest and split dividends, splits a third of their pension to the second, 92: the
     * federal foreign tax credit (s. 126(1)(b)), the first's credits above the tax on their taxable income
     * (FOREIGN_CREDIT_OTHERWISE_PAYABLE_CREDITS_NOT_AGAINST_SPLIT_TAX).
     */
    @Test
    void foreignCreditBesideSplitIncome() {
        var first = PersonalTaxCase.nothing()
                .age(64)
                .pensionIncome(new BigDecimal("90239.27"))
                .nonCapitalLosses(Map.of(2020, new BigDecimal("20141.32")))
                .interest(new BigDecimal("28071.14"))
                .capitalGains(new BigDecimal("-10275.84"))
                .rrspDeduction(new BigDecimal("18972.19"))
                .disability(true)
                .foreignIncome(new BigDecimal("23018.33"))
                .foreignTaxPaid(new BigDecimal("5064.03"))
                .splitNonEligibleDividends(new BigDecimal("35302.51"))
                .inflation(new BigDecimal("0.007"))
                .build();
        var second = PersonalTaxCase.nothing()
                .age(92)
                .employmentIncome(new BigDecimal("156648.40"))
                .baseCppContributions(new BigDecimal("2202.93"))
                .enhancedCppContributions(new BigDecimal("662.00"))
                .eiPremiums(new BigDecimal("559.85"))
                .pensionIncome(new BigDecimal("60461.56"))
                .cppBenefits(new BigDecimal("4551.00"))
                .rentalIncome(new BigDecimal("-17238.42"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("26385.20")))
                .interest(new BigDecimal("22447.49"))
                .nonEligibleDividends(new BigDecimal("130284.35"))
                .capitalGains(new BigDecimal("45412.34"))
                .rrspDeduction(new BigDecimal("2615.61"))
                .childNetIncome(new BigDecimal("2295.00"))
                .childInfirm(true)
                .inflation(new BigDecimal("0.007"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                new BigDecimal("0.33"),
                false,
                new BigDecimal("19866.96"),
                17,
                false,
                false,
                true,
                false,
                null,
                true,
                true,
                null,
                false,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        // s. 126(7)'s A: line 76's 6,692.93 and the split tax's 13,397.30 less the credits' 6,706.98.
        assertThat(PersonalTaxModel.compare(c.firstReturn()).get("T1.40500")).isEqualTo("2639.40");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The T1032's amount is the election's (s. 60.03(1) "split-pension amount", the amount the joint election
     * specifies): Alex's only pension income is a T3 slip's $20,000 of qualifying pension income past its $1,000 of
     * other income, refused, and the T1032 splits $5,000 of it to Sam. Read with the slip's line not given, Alex has no
     * eligible pension income, so the $5,000 is past T1032 line 21's nil and refused too, as the engine refuses it.
     */
    @Test
    void aSplitLeftPastANilMaximumIsRefused() {
        var first = PersonalTaxCase.nothing()
                .year(2026)
                .age(66)
                .interest(new BigDecimal("40000.00"))
                .t3Slips(List.of(PersonalTaxCase.T3Slip.builder()
                        .otherIncome(new BigDecimal("1000.00"))
                        .qualifyingPensionIncome(new BigDecimal("20000.00"))
                        .build()))
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2026)
                .age(64)
                .interest(new BigDecimal("10000.00"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                new BigDecimal("0.25"),
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                null,
                false,
                false,
                null,
                false,
                null);
        assertThat(c.split()).isEqualByComparingTo("5000.00");
        assertThat(c.refusals())
                .containsExactlyInAnyOrder(
                        "people[0].t3Slips[0].qualifyingPensionIncome", "people[0].t1032.splitPensionAmount");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The first, 38 and disabled, with foreign interest and their parent's caregiver and disability amounts, transfers
     * their unused credits to the second, 56 (s. 118.8; Taxation Act, 2007 s. 9(17))
     * (TRANSFER_READS_SPOUSE_WITH_LESS_FOREIGN_TAX_DEDUCTED).
     */
    @Test
    void transferFromADisabledSpouseWithForeignTax() {
        var first = PersonalTaxCase.nothing()
                .age(38)
                .pensionIncome(new BigDecimal("46674.17"))
                .interest(new BigDecimal("2251.97"))
                .capitalGains(new BigDecimal("-40641.00"))
                .rrspDeduction(new BigDecimal("11712.75"))
                .disability(true)
                .childInfirm(true)
                .foreignIncome(new BigDecimal("653.07"))
                .foreignTaxPaid(new BigDecimal("91.42"))
                .inflation(new BigDecimal("0.015"))
                .build();
        var second = PersonalTaxCase.nothing()
                .age(56)
                .employmentIncome(new BigDecimal("168734.73"))
                .baseCppContributions(new BigDecimal("3471.00"))
                .enhancedCppContributions(new BigDecimal("6.05"))
                .eiPremiums(new BigDecimal("1.00"))
                .pensionIncome(new BigDecimal("22476.99"))
                .oasPension(new BigDecimal("778.10"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("39841.00")))
                .interest(new BigDecimal("42317.00"))
                .eligibleDividends(new BigDecimal("88946.00"))
                .nonEligibleDividends(new BigDecimal("107606.95"))
                .capitalGains(new BigDecimal("138851.85"))
                .childNetIncome(new BigDecimal("8629.00"))
                .childInfirm(true)
                .secondChildInfirm(true)
                .inflation(new BigDecimal("0.015"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                new BigDecimal("13759.35"),
                1,
                false,
                false,
                true,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        // C(a) on the first's taxable income after their whole 91.42 deducted under s. 20(12): line 76's 5,197.08
        // less the basic, disability and parent's disability credits leaves nothing, so all of B transfers.
        assertThat(PersonalTaxModel.compare(PersonalTaxEngine.asChosen(c).secondReturn())
                        .get("T1.32600"))
                .isEqualTo("12341.00");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * The first dies June 28, 2026; the second, unmarried from then and keeping their infirm child of 10 at home, may
     * deduct (b) for the child (s. 118(1)(b)), so has the child's caregiver amount by (b.1)(ii)(A)
     * (CHILD_CAREGIVER_NOT_TO_SECOND_SURVIVOR).
     */
    @Test
    void caregiverAmountForTheSurvivingSecond() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .age(45)
                        .pensionIncome(new BigDecimal("60000"))
                        .build(),
                PersonalTaxCase.nothing()
                        .age(43)
                        .interest(new BigDecimal("30000"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
                10,
                true,
                false,
                false,
                false,
                LocalDate.parse("2026-06-28"),
                true,
                true,
                null,
                false,
                null);
        c = given(
                c,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        assertThat(PersonalTaxModel.compare(c.secondReturn()).get("T1.30500")).isEqualTo("2740.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
        // (ii)(B)(II): the child's income, which leaves (b) nil, is set aside.
        var earning = new CoupleCase(
                c.first().toBuilder().childNetIncome(new BigDecimal("20000")).build(),
                c.second(),
                BigDecimal.ZERO,
                true,
                null,
                10,
                true,
                false,
                false,
                false,
                LocalDate.parse("2026-06-28"),
                true,
                true,
                null,
                false,
                null);
        earning = given(
                earning,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        assertThat(PersonalTaxModel.compare(earning.secondReturn()).get("T1.30500"))
                .isEqualTo("2740.00");
        assertThat(PersonalTaxComparisonTest.differences(earning)).isEmpty();
    }

    /**
     * The first, 23 and disabled, with tuition of 16,949.42 and an infirm, disabled parent they claim, transfers to the
     * second (s. 118.8): C(b)(ii)'s list takes in the parent's caregiver amount (s. 118(1)(d)), so less of the year's
     * tuition reduces C.
     */
    @Test
    void transferWithTuitionAndAParentsCaregiverAmount() {
        var first = PersonalTaxCase.nothing()
                .age(23)
                .rentalIncome(new BigDecimal("29802.71"))
                .interest(new BigDecimal("31301.13"))
                .disability(true)
                .childInfirm(true)
                .tuitionFees(new BigDecimal("16949.42"))
                .inflation(new BigDecimal("0.018"))
                .build();
        var second = PersonalTaxCase.nothing()
                .age(44)
                .pensionIncome(new BigDecimal("31388.08"))
                .cppBenefits(new BigDecimal("17276.00"))
                .eligibleDividends(new BigDecimal("127383.66"))
                .nonEligibleDividends(new BigDecimal("147275.69"))
                .capitalGains(new BigDecimal("182867.00"))
                .rrspDeduction(new BigDecimal("21910.00"))
                .childNetIncome(new BigDecimal("8733.03"))
                .secondChildInfirm(true)
                .tuitionCarriedForward(new BigDecimal("1440.80"))
                .inflation(new BigDecimal("0.018"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                new BigDecimal("0.05"),
                false,
                new BigDecimal("11744.26"),
                null,
                true,
                false,
                true,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        // B 10,341 less C 8,773: C(a)'s tax after the basic and both disability amounts, less C(b), the lesser of the
        // tuition and the tax after (ii)'s list, the parent's 8,773 among it.
        assertThat(PersonalTaxModel.compare(c.secondReturn()).get("T1.32600")).isEqualTo("1568.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * An infirm child of 11 either parent may claim (s. 118(1)(b.1)(i)), the second with foreign tax the year's credits
     * don't all take: who claims is the owner's rule, compared on the Act's exact figures, not the lines to the cent.
     */
    @Test
    void childClaimedByExactTax() {
        var first = PersonalTaxCase.nothing()
                .year(2027)
                .age(64)
                .pensionIncome(new BigDecimal("1540.96"))
                .oasPension(new BigDecimal("7258.49"))
                .eligibleDividends(new BigDecimal("149011.68"))
                .nonEligibleDividends(new BigDecimal("31280.00"))
                .childNetIncome(new BigDecimal("2560.00"))
                .inflation(new BigDecimal("0.012"))
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2027)
                .age(48)
                .interest(new BigDecimal("46477.30"))
                .nonEligibleDividends(new BigDecimal("93891.09"))
                .rrspDeduction(new BigDecimal("25871.00"))
                .foreignIncome(new BigDecimal("27421.60"))
                .foreignTaxPaid(new BigDecimal("6306.96"))
                .inflation(new BigDecimal("0.012"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                new BigDecimal("0.03"),
                true,
                new BigDecimal("15733.92"),
                11,
                true,
                false,
                false,
                true,
                null,
                true,
                true,
                null,
                true,
                null);
        c = given(
                c,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().caregiverClaimant(FIRST).build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The first, 86, dies October 13, 2026, with an infirm child of 5; the surviving second, 71, disabled, may claim
     * the spouse amount, or (b) and (b.1) for the child (s. 118(4)(a)): the deceased's unused amounts (s. 118.8 B) hold
     * no (b.1), which their final return can't deduct (TRANSFER_COUNTS_DECEASEDS_CHILD_CAREGIVER).
     */
    @Test
    void transferFromTheDeceasedWithoutTheChildsCaregiverAmount() {
        var first = PersonalTaxCase.nothing()
                .age(86)
                .employmentIncome(new BigDecimal("682.28"))
                .baseCppContributions(new BigDecimal("1049.95"))
                .enhancedCppContributions(new BigDecimal("314.94"))
                .eiPremiums(new BigDecimal("199.46"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("8626.25")))
                .interest(new BigDecimal("42715.99"))
                .capitalGains(new BigDecimal("-1473.35"))
                .rrspDeduction(new BigDecimal("29611.62"))
                .childNetIncome(new BigDecimal("13739.53"))
                .childInfirm(true)
                .secondChildNetIncome(new BigDecimal("7814.78"))
                .foreignIncome(new BigDecimal("21785.15"))
                .foreignTaxPaid(new BigDecimal("1960.66"))
                .inflation(new BigDecimal("0.039"))
                .build();
        var second = PersonalTaxCase.nothing()
                .age(71)
                .cppBenefits(new BigDecimal("11724.13"))
                .eligibleDividends(new BigDecimal("96227.38"))
                .nonEligibleDividends(new BigDecimal("55958.68"))
                .disability(true)
                .childInfirm(true)
                .secondChildInfirm(true)
                .splitEligibleDividends(new BigDecimal("7727.64"))
                .inflation(new BigDecimal("0.039"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                new BigDecimal("0.48"),
                true,
                null,
                5,
                true,
                true,
                false,
                false,
                LocalDate.parse("2026-10-13"),
                true,
                false,
                null,
                false,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        // B the age amount alone, 9,208.00, the final return deducting no (b.1).
        var finalReturn = first.toBuilder()
                .finalReturn(true)
                .noSpouseAtYearEnd(true)
                .dateOfDeath(LocalDate.parse("2026-10-13"))
                .childAge(5)
                .firstChildClaims(c.first().firstChildClaims())
                .build();
        assertThat(FederalTaxModel.unusedAmounts(finalReturn)).isEqualByComparingTo("9208.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Both die June 30, 2026, with a child of 5 either may claim: Ontario's tax reduction takes the child on one final
     * return (Taxation Act, 2007 s. 20(6)(b)(i)), the higher net income's, the second's (the convention for which
     * parent was the child's eligible individual, OntarioTaxModel's class Javadoc), $343.94; the first's none, where
     * with the child it would be $848.94.
     */
    @Test
    void ontarioReductionTakesTheChildWhereBothDieTheSameDay() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .age(50)
                        .employmentIncome(new BigDecimal("30000"))
                        .build(),
                PersonalTaxCase.nothing()
                        .age(48)
                        .employmentIncome(new BigDecimal("40000"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
                5,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                true,
                true,
                null,
                false,
                false,
                LocalDate.parse("2026-06-30"));
        c = given(
                c,
                f -> f.childEligibleIndividual(false)
                        .claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().claimantIds(List.of(SECOND)).build()),
                s -> s.childEligibleIndividual(true).claimsProvincialSpouseAmount(false));
        assertThat(PersonalTaxModel.compare(c.firstReturn()).get("ON428.80")).isEqualTo("0.00");
        assertThat(PersonalTaxModel.compare(c.secondReturn()).get("ON428.80")).isEqualTo("343.94");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The first dies December 31, 2026, with an infirm child of 5 living with both all the year; the surviving second,
     * claiming the spouse amount (s. 118(1)(a)) and named as the child's claimant, claims (b.1) for them: (i) holds,
     * the child residing throughout the calendar year with them and the other parent (s. 249(1)(c)), so (ii)'s route
     * through (b), whose opening words bar a claimant of (a), isn't needed. $2,740, CRA's 2026 amount.
     */
    @Test
    void caregiverAmountForChildBesideTheSpouseAmountOnADecember31Death() {
        var first = PersonalTaxCase.nothing()
                .age(60)
                .employmentIncome(new BigDecimal("8000.00"))
                .childInfirm(true)
                .build();
        var second = PersonalTaxCase.nothing()
                .age(58)
                .employmentIncome(new BigDecimal("90000.00"))
                .childInfirm(true)
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                5,
                true,
                false,
                false,
                false,
                LocalDate.parse("2026-12-31"),
                true,
                true,
                null,
                false,
                false);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().claimantIds(List.of(SECOND))
                                .eligibleDependantClaimant(SECOND)
                                .caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsSpouseAmount(false).claimsProvincialSpouseAmount(false));
        assertThat(FederalTaxModel.caregiverAmountForChild(c.secondReturn())).isEqualByComparingTo("2740");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The first, 69, with a parent's caregiver amount and tuition of 11,367.75 their tax doesn't all take, designates
     * 4,547.10 for the second (s. 118.81): the tuition transferred nets with B against C (s. 118.8 A + B − C), not
     * added to B − C after its floor.
     */
    @Test
    void tuitionTransferNetsAgainstTheSpousesTax() {
        var first = PersonalTaxCase.nothing()
                .year(2029)
                .age(69)
                .rentalIncome(new BigDecimal("33189.00"))
                .nonCapitalLosses(Map.of(2020, new BigDecimal("42068.66")))
                .interest(new BigDecimal("41755.00"))
                .nonEligibleDividends(new BigDecimal("4344.77"))
                .capitalGains(new BigDecimal("-4545.54"))
                .childInfirm(true)
                .secondChildInfirm(true)
                .foreignIncome(new BigDecimal("13779.15"))
                .foreignTaxPaid(new BigDecimal("1515.70"))
                .inflation(new BigDecimal("0.037"))
                .tuitionFees(new BigDecimal("11367.75"))
                .ontarioTuitionCarriedForward(new BigDecimal("22735.51"))
                .tuitionDesignated(new BigDecimal("4547.10"))
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2029)
                .age(54)
                .employmentIncome(new BigDecimal("82285.34"))
                .baseCppContributions(new BigDecimal("914.12"))
                .enhancedCppContributions(new BigDecimal("218.16"))
                .eiPremiums(new BigDecimal("28.95"))
                .pensionIncome(new BigDecimal("7129.56"))
                .otherIncome(new BigDecimal("25739.89"))
                .nonCapitalLosses(Map.of(2020, new BigDecimal("22645.00")))
                .netCapitalLosses(Map.of(2024, new BigDecimal("13927.71")))
                .eligibleDividends(new BigDecimal("121657.93"))
                .nonEligibleDividends(new BigDecimal("55284.53"))
                .secondChildNetIncome(new BigDecimal("6531.81"))
                .inflation(new BigDecimal("0.037"))
                .homeBuyersAmount(new BigDecimal("4066.82"))
                .tuitionDesignated(new BigDecimal("7789.00"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                new BigDecimal("0.00"),
                false,
                new BigDecimal("25708.86"),
                null,
                false,
                false,
                false,
                false,
                null,
                true,
                true,
                null,
                false,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        // The first's tax on 36,356.13 is 5,089.86; after ss. 118 to 118.07 (basic 18,347, age 6,271.13, their parent's
        // caregiver amount 7,047.14), 656.72 is left, which the year's fees take (line 32300, 4,690.85). s. 118.81(a):
        // the lesser of 1,591.49 and $5,000's 700, less 656.72, so 43.28 (309.15), under (b)'s 4,547.10. s. 118.8: B
        // the age amount's 877.96; C(a) the tax after the basic amount alone, 2,521.28, C(b) 656.72, so C 1,864.56
        // (the caregiver amount, in neither B nor C(a)'s list, among it). A + B − C is below nil: nothing transfers.
        assertThat(PersonalTaxModel.compare(c.secondReturn()).get("T1.32600")).isEqualTo("0.00");
        assertThat(PersonalTaxEngine.compare(c).get(1).get("T1.32600")).isEqualTo("0.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * s. 118.8 C(b)(ii) and s. 118.81 B read "any of sections 118 to 118.07", which takes in s. 118(11)'s top-up;
     * s. 118.61(2)(b)'s "subsections 118(1) to (10)" and C(a)'s list don't. The first, 40, with $75,001 of interest,
     * the disability amount, $45,000 of tuition carried in and $20,000 of the year's fees, designates $5,000 to the
     * second. Tax on 75,001: 8,193.22 + 20.5% × 16,478 = 11,571.21. s. 118.61(2)(b): the room after the basic 16,452
     * and disability 10,341 takes the 45,000 whole. C(a): 11,571.21 − 14% × 71,793 = 1,520.19. The top-up on those
     * credits, (10,051.02 − 14% × 58,523) × 0.0714 = 132.647, so (ii) is 1,387.543; C(b) the lesser of it and the
     * fees' 2,800: C 132.647. s. 118.81: 700 less 1,387.543, nil. B the disability amount's 1,447.74: A + B − C
     * 1,315.093, as an amount 9,393.52 (10,341 without the top-up).
     */
    @Test
    void theTopUpInTheTransferTests() {
        var first = PersonalTaxCase.nothing()
                .interest(new BigDecimal("75001"))
                .disability(true)
                .tuitionCarriedForward(new BigDecimal("45000"))
                .tuitionFees(new BigDecimal("20000"))
                .tuitionDesignated(new BigDecimal("5000"))
                .build();
        var second = PersonalTaxCase.nothing().interest(new BigDecimal("80000")).build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                null,
                false,
                false,
                null,
                false,
                null);
        assertThat(PersonalTaxModel.compare(c.secondReturn()).get("T1.32600")).isEqualTo("9393.52");
        assertThat(PersonalTaxEngine.compare(c).get(1).get("T1.32600")).isEqualTo("9393.52");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * s. 118.81's B is the tax after ss. 118 to 118.07, 118.3, 118.61 and 118.7, which s. 120.4(3)'s floor keeps
     * ("notwithstanding any other provision"), so a spouse whose tax is the floor transfers none of the year's fees.
     * Household survey seed 618806's request (2028): the second, 77 and disabled, with taxable income nil (their
     * non-capital losses claimed), $8,309.80 of split income, $9,322 of the year's fees and $1,241.15 designated to the
     * first. Their tax: 33% × 8,309.80 = 2,742.23 (s. 120.4(2)), the floor that less the disability credit, 14% ×
     * 10,779 = 1,509.06: 1,233.17 (their line 42000). s. 118.8 for the first: B the second's age and disability
     * amounts, 9,599 + 10,779 = 20,378 (lines 30100, 31600); C nil, (a) and (b)(ii) both the floor's 1,233.17, under
     * (b)(i)'s 14% × 9,322 = 1,305.08; A, s. 118.81 (a): the lesser of 1,305.08 and 14% × 5,000 = 700, less B's
     * 1,233.17: nil (s. 257). Line 32600 20,378.00, the first's credits at 14% on line 33500's 100,897.07 (14,125.59,
     * line 33800); reading B as the year's fees the return claims transferred more (1,159.12 on 2026's amounts
     * indexed). Line 33200 is line 33099's 32,765.69 less s. 118.2(1) C, $1,813 of 2004 chained to 2027's 2,965.64 and
     * on at 1.6% for 2028, from the amount before rounding (s. 117.1(1)(a)): 3,013.09, so 3,013 (from 2027's rounded
     * 2,966 the same; PersonalTaxExamplesTest ontarioMedicalThresholdIndexedUnrounded holds the difference). Line
     * 34990, s. 118(11): (14,125.59 − 14% × 61,005) × 7.14% = 398.76, so line 35000 14,524.35. Worked again on 2027's
     * published amounts, 2026-12-16.
     */
    @Test
    void theSplitIncomeFloorLeavesNoTuitionToTransfer() throws IOException {
        var engine = PersonalTaxEngine.compare(
                Path.of("src/test/resources/personal-tax/tuition-transfer-at-the-split-income-floor.json"));

        assertThat(engine.get(1))
                .containsEntry("T1.30100", "9599.00")
                .containsEntry("T1.31600", "10779.00")
                .containsEntry("T1.26000", "0.00")
                .containsEntry("T1.42000", "1233.17");
        assertThat(engine.get(0))
                .containsEntry("T1.32600", "20378.00")
                .containsEntry("T1.33200", "29752.69")
                .containsEntry("T1.33500", "100897.07")
                .containsEntry("T1.33800", "14125.59")
                .containsEntry("T1.35000", "14524.35")
                .containsEntry("T1.42000", "42987.46");
    }

    /**
     * The second, 26, supporting the first, dies June 8, 2026; the first, 26 and disabled, with foreign interest and
     * split dividends, claims their parent as an eligible dependant (s. 118(1)(b)). s. 118(1)(a) on the second's final
     * return: C.1 the first's income for the year, by (4)(a.2) without the s. 20(1)(ww) deduction, as their return
     * computes it. With their claims (54,915.28 of amounts) the first credits none of their 2,394.10 of foreign tax and
     * deducts it all (s. 20(12), the owner's rule): 53,209.76 − 34,045.31 (RRSP) − 458.83 (the split) − 2,394.10 =
     * 16,311.52, against the second's basic personal amount of 16,452: 140.48. The engine had read the first's return
     * with no claims, which deducts less, putting the income past 16,452.
     */
    @Test
    void spouseAmountOnTheDeceasedsReturn() {
        var first = PersonalTaxCase.nothing()
                .age(26)
                .pensionIncome(new BigDecimal("2867.66"))
                .otherIncome(new BigDecimal("13108.65"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("15174.23")))
                .interest(new BigDecimal("18587.76"))
                .capitalGains(new BigDecimal("-10366.22"))
                .rrspDeduction(new BigDecimal("34045.31"))
                .disability(true)
                .foreignIncome(new BigDecimal("17100.73"))
                .foreignTaxPaid(new BigDecimal("2394.10"))
                .splitEligibleDividends(new BigDecimal("13511.37"))
                .inflation(new BigDecimal("0.004"))
                .build();
        var second = PersonalTaxCase.nothing()
                .age(26)
                .employmentIncome(new BigDecimal("12437.96"))
                .baseCppContributions(new BigDecimal("2295.83"))
                .enhancedCppContributions(new BigDecimal("428.91"))
                .eiPremiums(new BigDecimal("422.00"))
                .oasPension(new BigDecimal("2832.68"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("32189.15")))
                .inflation(new BigDecimal("0.004"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                new BigDecimal("0.32"),
                false,
                new BigDecimal("28416.59"),
                null,
                true,
                false,
                true,
                false,
                LocalDate.parse("2026-06-08"),
                false,
                true,
                new BigDecimal("2070.37"),
                false,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build())
                        .secondAdultClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        assertThat(PersonalTaxModel.compare(PersonalTaxEngine.asChosen(c).secondReturn())
                        .get("T1.30300"))
                .isEqualTo("140.48");
        assertThat(PersonalTaxEngine.compareChosen(c).get(1).get("T1.30300")).isEqualTo("140.48");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * Ontario's LIFT credit for the second, with $30,000 of pay, reads the family's adjusted income (Taxation Act, 2007
     * s. 21.1(3.1) E(b), (4); ITA s. 122.6: each one's income for the year without s. 20(1)(ww)), the first's as their
     * return computes it. The first, with $40,000 of interest ($20,000 of it foreign, $3,000 tax paid) and their
     * parent's caregiver amount (8,773), credits 841.02 federally (1,779.02 of basic tax × 17,932.23 / 37,932.23) and
     * the rest of the tax the year leaves in Ontario, and deducts 2,067.77 (s. 20(12), the owner's rule): income
     * 37,932.23. D = 875 (the lesser of $875 and 5.05% of 30,000); E = 5% × (30,000 + 37,932.23 − 65,000) = 146.61:
     * 728.39. The engine had read the first's return with no claims, which deducts less (664.52).
     */
    @Test
    void liftReadsTheSpousesIncomeAsFiled() {
        var first = PersonalTaxCase.nothing()
                .age(50)
                .interest(new BigDecimal("40000"))
                .foreignIncome(new BigDecimal("20000"))
                .foreignTaxPaid(new BigDecimal("3000"))
                .build();
        var second = PersonalTaxCase.nothing()
                .age(50)
                .employmentIncome(new BigDecimal("30000"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                new BigDecimal("10000"),
                null,
                false,
                false,
                false,
                false,
                null,
                false,
                false,
                null,
                false,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        assertThat(PersonalTaxModel.compare(PersonalTaxEngine.asChosen(c).secondReturn())
                        .get("ON428.62140"))
                .isEqualTo("728.39");
        assertThat(PersonalTaxEngine.compareChosen(c).get(1).get("ON428.62140")).isEqualTo("728.39");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * Ontario's LIFT credit in a year one of a couple dies: s. 21.1(4)'s adjusted income is ITA s. 122.6's, which adds
     * the income of "the person who was the individual's cohabiting spouse ... at the end of the year", the calendar
     * year for an individual (s. 249(1)(c)), the deceased's too. At its end neither has one, whatever the day of the
     * death: s. 122.7(12)(c) deems a deceased the survivor's cohabiting spouse then for the workers benefit's
     * subdivision alone, and s. 21.1(4) takes s. 122.6's for subdivision A.1. The first has $30,000 of pay, the second
     * $40,000 of interest: D = 875 (5.05% × 30,000 is more); E = 5% × the greater of 30,000 − 32,500 and 30,000 −
     * 65,000, nil: 875, which the tax it is deducted from caps at 859.06 (1,515 less the basic personal amount's
     * 655.94), whether the first dies June 30 or the second December 31 (the family's 70,000 would give 625).
     */
    @Test
    void liftInTheYearOfADeath() {
        var first = PersonalTaxCase.nothing()
                .age(50)
                .employmentIncome(new BigDecimal("30000"))
                .build();
        var second = PersonalTaxCase.nothing()
                .age(50)
                .interest(new BigDecimal("40000"))
                .build();
        for (var death : List.of(LocalDate.parse("2026-06-30"), LocalDate.parse("2026-12-31"))) {
            var c = withADeath(first, second, death);
            assertThat(PersonalTaxModel.compare(c.firstReturn()).get("ON428.62140"))
                    .as(death::toString)
                    .isEqualTo("859.06");
            assertThat(PersonalTaxEngine.compare(c).getFirst().get("ON428.62140"))
                    .as(death::toString)
                    .isEqualTo("859.06");
            assertThat(PersonalTaxComparisonTest.differences(c))
                    .as(death::toString)
                    .isEmpty();
        }
    }

    /** A couple living together until a death on the day given: the first dies in June, else the second. */
    private static CoupleCase withADeath(PersonalTaxCase first, PersonalTaxCase second, LocalDate death) {
        return new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                death,
                death.getMonthValue() == 6,
                false,
                null,
                false,
                null);
    }

    /**
     * Taxation Act, 2007 s. 20(6)(b)(i): a child either may claim is in the B of the survivor who dies later in the
     * year, the eligible individual immediately before the child ceased to be a qualified dependant; not the first's
     * (found by this comparison, seed 8034670685542192814).
     */
    @Test
    void childToTheSurvivorWhoDiedLater() {
        var c = deathsWithAChild(null, LocalDate.parse("2027-09-01"));
        c = given(
                c,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("ON428.80")).isEqualTo("0.00");
        assertThat(engine.get(1).get("T1.30400")).isEqualTo("16879.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * s. 20(6)(b): a child only the first to die may claim (so the one keeping their home) is theirs to include, the
     * survivor never their eligible individual: (i) where the survivor dies later in the year, (ii)'s "at the end of
     * the year" finding no one where the survivor lives. The first's line 80 is s. 20(1)'s twice the personal amount
     * less the tax, the personal amount (s. 20(3)) A, the basic reduction, and B, the child's eligible amount, each
     * 2027's published ($306 and $566), the tax the line before it (line 88 with lines 80, 82 and 62140 added
     * back); the survivor claims nothing for the child, their line 80 worked on A alone. The reference model's cases
     * name no sole claimant with a death (CoupleCase's childToFirst is who claims an infirm child's amounts, not who
     * keeps their home), so this case is held here, not compared.
     */
    @Test
    void childOnlyTheFirstToDieClaims() {
        for (var survivorDeath : Arrays.asList(LocalDate.parse("2027-09-01"), null)) {
            var c = deathsWithAChild(true, survivorDeath);
            c = given(
                    c,
                    f -> f.claimsSpouseAmount(true)
                            .claimsProvincialSpouseAmount(true)
                            .firstChildClaims(
                                    claims().claimantIds(List.of(FIRST)).build()),
                    s -> s.claimsProvincialSpouseAmount(false));
            var engine = PersonalTaxEngine.compare(c);
            BigDecimal basic = PersonalReferenceData.ontarioAmount(
                    c.firstReturn(), PersonalReferenceData.OntarioYear::basicReduction);
            BigDecimal child = PersonalReferenceData.ontarioAmount(
                    c.firstReturn(), PersonalReferenceData.OntarioYear::dependantReduction);
            assertThat(engine.get(0).get("ON428.80"))
                    .as("%s", survivorDeath)
                    .isEqualTo(reduction(engine.get(0), basic.add(child)));
            assertThat(engine.get(0).get("ON428.80")).as("%s", survivorDeath).isEqualTo("477.43");
            assertThat(engine.get(1).get("ON428.80"))
                    .as("%s", survivorDeath)
                    .isEqualTo(reduction(
                            engine.get(1),
                            PersonalReferenceData.ontarioAmount(
                                    c.secondReturn(), PersonalReferenceData.OntarioYear::basicReduction)));
            assertThat(engine.get(1).get("T1.30400")).as("%s", survivorDeath).isEqualTo("0.00");
        }
    }

    /**
     * s. 20(1): twice the personal amount less the tax before the reduction, no less than nil and no more than the tax.
     */
    private static String reduction(Map<String, String> lines, BigDecimal b) {
        BigDecimal tax = new BigDecimal(lines.get("ON428.88"))
                .add(new BigDecimal(lines.get("ON428.80")))
                .add(new BigDecimal(lines.get("ON428.82")))
                .add(new BigDecimal(lines.getOrDefault("ON428.62140", "0.00")));
        return b.multiply(BigDecimal.TWO)
                .subtract(tax)
                .max(BigDecimal.ZERO)
                .min(tax)
                .setScale(2, RoundingMode.HALF_UP)
                .toPlainString();
    }

    /**
     * ITA s. 63(2): the lower income deducts the household's child care, the higher none (no weeks the other couldn't
     * care for the child); Ontario's CARE credit on the two adjusted incomes together (Taxation Act, 2007 s.
     * 103.0.2(1)): $69,370, rate 0.45, $2,250 (personal-tax/care-credit-sliding-band, by hand). The draw reaches it.
     */
    @Test
    void childCareOnTheLowerIncome() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .age(41)
                        .employmentIncome(new BigDecimal("45000"))
                        .enhancedCppContributions(new BigDecimal("415"))
                        .childCareExpenses(new BigDecimal("6000"))
                        .build(),
                PersonalTaxCase.nothing()
                        .age(39)
                        .employmentIncome(new BigDecimal("25000"))
                        .enhancedCppContributions(new BigDecimal("215"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
                8,
                false,
                false,
                false,
                false,
                null,
                true,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var model = List.of(PersonalTaxModel.compare(c.firstReturn()), PersonalTaxModel.compare(c.secondReturn()));
        assertThat(PersonalTaxModel.childCareDeduction(c.firstReturn())).isEqualByComparingTo("0");
        assertThat(PersonalTaxModel.childCareDeduction(c.secondReturn())).isEqualByComparingTo("5000");
        assertThat(model.get(1).get(CareCreditModel.CARE_CREDIT)).isEqualTo("2250.00");
        assertThat(PersonalTaxEngine.compare(c).get(1).get(CareCreditModel.CARE_CREDIT))
                .isEqualTo("2250.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
        assertThat(PersonalTaxGenerators.households()
                        .sampleStream()
                        .limit(400)
                        .filter(h -> h instanceof PersonalTaxGenerators.Household.Couple(var drawn)
                                && drawn.first().childCareExpenses().signum() > 0))
                .as("couples drawn with child care")
                .isNotEmpty();
    }

    /**
     * A change of s. 20(2)'s order (Taxation Act, 2007) the deduction passes (PersonalTaxExamplesTest
     * foreignTaxDeductionWhereTheRoomRisesWithIt's return, the second's net income $29,235.50, their tax nil). Once,
     * with Ontario's s. 21(2) D read as the federal credit deducted (nil), the least deduction leaving none of the tax
     * uncovered was $763.22, the first's income $29,236.78, still above the second's. With D the federal amount
     * deductible under s. 126(1), positive on the tax otherwise payable before the dividend tax credit, Ontario's
     * credit C − D leaves some of what the deduction leaves uncovered at every deduction short of the whole $900, on
     * either side of the change: all of it is deducted, the first's income $29,100, below the second's, and Ontario's
     * credit nil.
     */
    @Test
    void leastDeductionBelowTheFlip() {
        var first = PersonalTaxCase.nothing()
                .year(2027)
                .age(63)
                .interest(new BigDecimal("30000"))
                .donations(new BigDecimal("13000"))
                .foreignIncome(new BigDecimal("13000"))
                .foreignTaxPaid(new BigDecimal("900"))
                .splitEligibleDividends(new BigDecimal("20000"))
                .inflation(new BigDecimal("0.019"))
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2027)
                .age(60)
                .employmentIncome(new BigDecimal("29235.50"))
                .nonCapitalLosses(Map.of(2020, new BigDecimal("29235.50")))
                .inflation(new BigDecimal("0.019"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                7,
                false,
                false,
                false,
                false,
                null,
                true,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .giftsClaim(new BigDecimal("6124.78"))
                        .firstChildClaims(claims().build()),
                s -> s.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .giftsClaim(new BigDecimal("0")));
        var engine = PersonalTaxEngine.compareChosen(c).get(0);
        assertThat(engine.get("T1.23600")).isEqualTo("29100.00");
        assertThat(engine.get("ON428.82")).isEqualTo("0.00");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * The owner's s. 20(12) rule where no deduction is consistent (the review of da48c7560):
     * foreignTaxCreditedUpToOntariosRoom's couple with the second's salary $33,634.64, their net income $33,150.00.
     * Below a deduction of $1,999.41 the first's income exceeds the second's (Taxation Act, 2007 s. 20(2)), the child
     * is in their s. 20 amount and the reduction leaves Ontario little room, so the rule would deduct more; at it and
     * above, the first's income no longer exceeds, and the credits' room would have it deduct less. The least deduction
     * leaving none of the tax uncovered is $1,999.41: the first's net income $33,150.00 ($35,149.41 less it), equal to
     * the second's, so neither includes the child; the federal credit $1,286.66 and Ontario's $490.97 (under its
     * room, $577.39) take the rest of the $3,777.04 (2027's published amounts indexed at 1.5%, 2026-12-16). Neither's income exceeds the other's, so the second doesn't include the child either (s. 20(2);
     * line 80 nil). The engine read s. 20(2)'s order from the returns with no claims and gave the first the child on a
     * return whose income ($32,616.28) was below the second's; now each return reads it at its own income as worked.
     * Worked by hand on the Act's exact figures, the written lines asserted as the form rounds them.
     */
    @Test
    void foreignTaxDeductedPastTheFlip() {
        var first = PersonalTaxCase.nothing()
                .year(2030)
                .age(18)
                .cppBenefits(new BigDecimal("3016.66"))
                .interest(new BigDecimal("43414.30"))
                .nonEligibleDividends(new BigDecimal("5956.50"))
                .rrspDeduction(new BigDecimal("14606.29"))
                .foreignIncome(new BigDecimal("25180.29"))
                .foreignTaxPaid(new BigDecimal("7302.28"))
                .inflation(new BigDecimal("0.015"))
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2030)
                .age(50)
                .employmentIncome(new BigDecimal("33634.64"))
                .baseCppContributions(new BigDecimal("312.49"))
                .enhancedCppContributions(new BigDecimal("484.64"))
                .eiPremiums(new BigDecimal("557.46"))
                .inflation(new BigDecimal("0.015"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                7,
                false,
                false,
                false,
                false,
                null,
                true,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false).firstChildClaims(claims().build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        // The engine's rule (its policy): the least deduction past the flip is the equality itself, $1,999.4085
        // ($1,999.41 to the cent), the first's income $35,149.4085 before it: neither income "exceeds" the other's
        // (Taxation Act, 2007 s. 20(2)), so neither includes the child.
        var engine = PersonalTaxEngine.compareChosen(c);
        assertThat(engine.get(0).get("T1.23600")).isEqualTo("33150.00");
        assertThat(engine.get(0).get("ON428.80")).isEqualTo("0.00");
        assertThat(engine.get(1).get("ON428.80")).isEqualTo("0.00");
        assertThat(engine.get(0).get("T1.40500")).isEqualTo("1286.66");
        // The claims as chosen, given to both sides.
        c = PersonalTaxEngine.asChosen(c);
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The household's choices made within each s. 70(2) election, not apart (docs/model/personal-tax.md: the engine
     * elects where it leaves the household less tax across the returns). Found by the survey at 3,000 cases
     * (2026-11-14): the first dies December 31, owed $6,395.96, their infirm child's s. 118(1)(b.1) amount either
     * parent's ((b.1)(i): the child resided with both throughout the year; one, s. 118(4)(b.1)), the survivor's s.
     * 118(1)(b) amount for the child open whoever claims it ((b)(i)(A): unmarried for the rest of December 31). Two
     * ways leave the household the least tax, the survivor's $31,336.93 federally, the first's nil: the salary on the
     * separate return with the first claiming the child's amount, or on the final return with the survivor claiming it.
     * The model chose the claimant on the first way's election and the election with the second way's claimant, the
     * salary on the final return and the amount on the first's, a household paying $231.18 more (the survivor's
     * $31,568.11); worked within the election, the tie goes to the final return (fewer elections first) and its
     * claimant, the survivor, as the engine has it.
     */
    @Test
    void infirmChildsAmountWithTheElection() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .age(50)
                        .employmentIncome(new BigDecimal("34227.00"))
                        .baseCppContributions(new BigDecimal("1708.29"))
                        .enhancedCppContributions(new BigDecimal("136.61"))
                        .eiPremiums(new BigDecimal("299.00"))
                        .nonCapitalLosses(Map.of(2020, new BigDecimal("8874.78")))
                        .employmentOwedAtDeath(new BigDecimal("6395.96"))
                        .inflation(new BigDecimal("0.040"))
                        .homeBuyersAmount(new BigDecimal("10000.00"))
                        .tuitionCarriedForward(new BigDecimal("35751.00"))
                        .ontarioTuitionCarriedForward(new BigDecimal("34306.25"))
                        .tuitionDesignated(new BigDecimal("4199.00"))
                        .build(),
                PersonalTaxCase.nothing()
                        .age(67)
                        .oasPension(new BigDecimal("8974.05"))
                        .otherIncome(new BigDecimal("3212.00"))
                        .netCapitalLosses(Map.of(2024, new BigDecimal("5292.83")))
                        .interest(new BigDecimal("42188.00"))
                        .eligibleDividends(new BigDecimal("98107.71"))
                        .nonEligibleDividends(new BigDecimal("110865.63"))
                        .rrspDeduction(new BigDecimal("18851.54"))
                        .inflation(new BigDecimal("0.040"))
                        .tuitionFees(new BigDecimal("12629.47"))
                        .ontarioTuitionCarriedForward(new BigDecimal("25258.94"))
                        .tuitionDesignated(new BigDecimal("5051.78"))
                        .build(),
                new BigDecimal("0.44"),
                false,
                null,
                3,
                true,
                true,
                false,
                true,
                LocalDate.parse("2026-12-31"),
                true,
                false,
                null,
                true,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("T1.15000")).isEqualTo("40622.96");
        assertThat(engine.get(0).get("T1.30500")).isEqualTo("0.00");
        assertThat(engine.get(1).get("T1.30500")).isEqualTo("2740.00");
        assertThat(engine.get(1).get("T1.42000")).isEqualTo("31336.93");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The owner's s. 20(12) rule (docs/model/personal-tax.md: credited up to the tax the year leaves, federally then in
     * Ontario, the rest deducted), where the deduction moves who has the greater income for Ontario's tax reduction
     * (Taxation Act, 2007 s. 20(2)). Found at seed -5761349101502468103 at 2,000 cases (try 439), shrunk by hand; the
     * model's rounds stopped on a deduction of $2,177.80, Ontario's credit ($316.49) bound by the tax left to credit,
     * $255 of its room unused. Worked by hand: the non-business-income tax is 15% of the $25,180.29 (s. 20(11)
     * deducting the $3,525.24 above it), $3,777.04. Net income before s. 20(12) is $53,280.94 (the dividends grossed up
     * to $6,849.98) less $3,525.24 and the RRSP's $14,606.29, $35,149.41. Deducting $1,897.54 leaves $33,251.87, below
     * the second's $33,937.93, so the first's s. 20 amount has no child and no reduction is left; the federal tax
     * otherwise payable (s. 126(7), before s. 121) is $4,655.26 less the $2,471.00 of credits (14% of $17,650),
     * $2,184.26, and the foreign share ($25,180.29 less both deductions, $19,757.51, of $33,251.87) 0.59418, so
     * $1,297.84; Ontario's (s. 21(4) para. 2, before s. 19.1) $1,679.22 less $700.28 (5.05% of $13,867), $978.94, its
     * share $581.66, which is what's left to credit ($3,777.04 less $1,897.54 and $1,297.84): both credits at their
     * room, the rest deducted (2027's published amounts indexed at 1.5%, 2026-12-16; first worked on 2026's). A deduction below
     * $1,211.48 leaves the first's income the greater, the child in their s. 20 amount and the reduction taking most of
     * Ontario's tax, so the rule deducts more than $1,211.48 there: no lesser deduction is consistent.
     */
    @Test
    void foreignTaxCreditedUpToOntariosRoom() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2030)
                        .age(18)
                        .cppBenefits(new BigDecimal("3016.66"))
                        .interest(new BigDecimal("43414.30"))
                        .nonEligibleDividends(new BigDecimal("5956.50"))
                        .rrspDeduction(new BigDecimal("14606.29"))
                        .foreignIncome(new BigDecimal("25180.29"))
                        .foreignTaxPaid(new BigDecimal("7302.28"))
                        .inflation(new BigDecimal("0.015"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2030)
                        .age(50)
                        .employmentIncome(new BigDecimal("34422.57"))
                        .baseCppContributions(new BigDecimal("312.49"))
                        .enhancedCppContributions(new BigDecimal("484.64"))
                        .eiPremiums(new BigDecimal("557.46"))
                        .inflation(new BigDecimal("0.015"))
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                7,
                false,
                false,
                false,
                false,
                null,
                true,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false).firstChildClaims(claims().build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        var engine = PersonalTaxEngine.compareChosen(c).get(0);
        assertThat(engine.get("T1.23600")).isEqualTo("33251.87");
        assertThat(engine.get("T1.40500")).isEqualTo("1297.84");
        assertThat(engine.get("ON428.80")).isEqualTo("0.00");
        assertThat(engine.get("ON428.82")).isEqualTo("581.66");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * Found with the owed-salary switch on (seed -5761349101502468103 at 2,000 cases, try 196): both die December 31,
     * 2026, the first disabled and owed salary, so the first's disability amount may go to the survivor (s. 118.8) or
     * to the separate return of rights or things (s. 70(2)(c), s. 118.93). Worked by hand: on the separate return's
     * way the survivor's federal tax is already nil (taxable income $43,935.09 − $13,063.80 − $631.32 = $30,239.97, its
     * 14%, $4,233.60, all taken by its credits, line 35000), so transferring the $10,341 there (s. 118.8) would save
     * nothing federally, while the separate return credits it against the tax on the $29,741.26 owed; the household's
     * least tax is the separate return's way, and the survivor's line 32600 is nil.
     */
    @Test
    void disabilityAmountBetweenTheSurvivorAndTheSeparateReturn() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(37)
                        .employmentIncome(new BigDecimal("31899.70"))
                        .baseCppContributions(new BigDecimal("1505.24"))
                        .enhancedCppContributions(new BigDecimal("445.78"))
                        .eiPremiums(new BigDecimal("341.50"))
                        .rentalIncome(new BigDecimal("-16317.95"))
                        .netCapitalLosses(Map.of(2024, new BigDecimal("34254.54")))
                        .eligibleDividends(new BigDecimal("10771.00"))
                        .rrspDeduction(new BigDecimal("12553.70"))
                        .disability(true)
                        .childNetIncome(new BigDecimal("5472.03"))
                        .employmentOwedAtDeath(new BigDecimal("29741.26"))
                        .tuitionFromChild(new BigDecimal("2267.11"))
                        .inflation(new BigDecimal("0.035"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(62)
                        .employmentIncome(new BigDecimal("43935.09"))
                        .baseCppContributions(new BigDecimal("149.07"))
                        .enhancedCppContributions(new BigDecimal("631.32"))
                        .eiPremiums(new BigDecimal("34.00"))
                        .rrspDeduction(new BigDecimal("13063.80"))
                        .tuitionCarriedForward(new BigDecimal("14334.14"))
                        .inflation(new BigDecimal("0.035"))
                        .build(),
                new BigDecimal("0.46"),
                false,
                new BigDecimal("16598.46"),
                null,
                false,
                true,
                false,
                true,
                LocalDate.parse("2026-12-31"),
                true,
                true,
                null,
                false,
                null,
                LocalDate.parse("2026-12-31"));
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("10341", "0", "0", "0", "0", "10494", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * ITA s. 118.8 C(a) takes away only Division E's deductions, so the transferring spouse's income is their return's,
     * with the s. 20(12) deduction their return as filed takes (found by this comparison, seed -8419441806083610550 at
     * 20,000 cases). The first, disabled, with $596.53 of foreign tax on $4,588.73 of interest, claims an infirm
     * parent (line 30450) and, in Ontario, the child's reduction: no tax is left to credit the foreign tax against, so
     * all of it is deducted, taxable income $39,312.47. Worked by hand: C(a) is its 14%, $5,503.75, less the credits
     * C(a) names (lines 30000, 30800, 31200, 31260 and 31600, $30,735.24, $4,302.93), $1,200.81, the amount whose
     * credit it is $8,577.23; B is the $10,341 disability amount, so the second's line 32600 is $1,763.77. The
     * engine had worked C on the dependants' claims alone, without Ontario's reduction for the child, which left
     * Ontario tax to credit $13.78 of the foreign tax against and so $13.78 more income, line 32600 $1,749.99.
     */
    @Test
    void spouseTransferOnTheReturnAsFiled() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(46)
                        .employmentIncome(new BigDecimal("21249.00"))
                        .baseCppContributions(new BigDecimal("2428.99"))
                        .enhancedCppContributions(new BigDecimal("566.23"))
                        .eiPremiums(new BigDecimal("12.25"))
                        .cppBenefits(new BigDecimal("11908.00"))
                        .rentalIncome(new BigDecimal("-13539.65"))
                        .netCapitalLosses(Map.of(2024, new BigDecimal("33008.00")))
                        .interest(new BigDecimal("20857.88"))
                        .disability(true)
                        .foreignIncome(new BigDecimal("4588.73"))
                        .foreignTaxPaid(new BigDecimal("596.53"))
                        .inflation(new BigDecimal("0.037"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(91)
                        .rentalIncome(new BigDecimal("-2789.54"))
                        .interest(new BigDecimal("6029.00"))
                        .childNetIncome(new BigDecimal("6673.00"))
                        .childInfirm(true)
                        .splitEligibleDividends(new BigDecimal("5305.46"))
                        .splitNonEligibleDividends(new BigDecimal("26143.66"))
                        .inflation(new BigDecimal("0.037"))
                        .build(),
                BigDecimal.ZERO,
                false,
                new BigDecimal("18449.92"),
                6,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        assertThat(PersonalTaxEngine.compareChosen(c).get(1).get("T1.32600")).isEqualTo("1763.77");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * s. 118.3(2) and s. 118.93 with s. 118.8 (found by this comparison, seed -5171253534547193388 at 2,000 cases, try
     * 797): both die December 31, 2030, each owed salary, the first (83) claiming a disabled parent with $25,320.15 of
     * income, whose basic personal and age amounts ($17,776 and $9,949) leave them no tax, so the parent's whole
     * $11,173 disability amount may be deducted (s. 118.3(2)). On the separate return's way the final return claims
     * only the $533.54 its tax needs and the separate return, already without tax, the rest; all on the final return,
     * the amount also comes off the first's tax in s. 118.8 C(a) ("118.3"), which B doesn't name: $36,824.25 less
     * $17,776, the $1,622 Canada employment amount and $11,173 leaves $6,253.25, against B's $9,949 age amount and
     * $525.86 of split pension, so $4,221.61 transfers to the second, whose federal tax falls by its 14%, $591.03
     * (2027's published amounts indexed from 2028, 2026-12-16; first worked on 2026's indexed from 2027). The
     * household's least tax is that way, the engine's; the model had tried it without the parent (the first's own facts
     * carry no dependant), so claimed nothing on it.
     */
    @Test
    void parentsDisabilityAmountAllOnTheFinalReturn() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2030)
                        .age(83)
                        .employmentIncome(new BigDecimal("34441.80"))
                        .oasPension(new BigDecimal("1856.59"))
                        .childNetIncome(new BigDecimal("7580.42"))
                        .secondChildNetIncome(new BigDecimal("4269.00"))
                        .employmentOwedAtDeath(new BigDecimal("5657.34"))
                        .inflation(new BigDecimal("0.034"))
                        .inflationByYear(Map.of(2027, new BigDecimal("-0.0224"), 2028, new BigDecimal("-0.0152")))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2030)
                        .age(19)
                        .employmentIncome(new BigDecimal("18253.00"))
                        .employmentExpenses(new BigDecimal("2808.78"))
                        .commissionEmployeeExpenses(new BigDecimal("2808.78"))
                        .baseCppContributions(new BigDecimal("232.57"))
                        .enhancedCppContributions(new BigDecimal("426.00"))
                        .eiPremiums(new BigDecimal("324.99"))
                        .pensionIncome(new BigDecimal("1195.13"))
                        .oasPension(new BigDecimal("2923.27"))
                        .cppBenefits(new BigDecimal("15321.25"))
                        .nonCapitalLosses(Map.of(2020, new BigDecimal("20669.83")))
                        .interest(new BigDecimal("19696.64"))
                        .eligibleDividends(new BigDecimal("86551.57"))
                        .nonEligibleDividends(new BigDecimal("85009.84"))
                        .capitalGains(new BigDecimal("45859.24"))
                        .secondChildNetIncome(new BigDecimal("11970.03"))
                        .secondChildInfirm(true)
                        .foreignIncome(new BigDecimal("6105.95"))
                        .foreignTaxPaid(new BigDecimal("976.95"))
                        .employmentOwedAtDeath(new BigDecimal("11644.57"))
                        .ontarioTuitionCarriedForward(new BigDecimal("32686.59"))
                        .inflation(new BigDecimal("0.034"))
                        .inflationByYear(Map.of(2027, new BigDecimal("-0.0224"), 2028, new BigDecimal("-0.0152")))
                        .build(),
                new BigDecimal("0.44"),
                false,
                new BigDecimal("25320.15"),
                null,
                true,
                false,
                true,
                true,
                LocalDate.parse("2030-12-31"),
                false,
                false,
                null,
                true,
                null,
                LocalDate.parse("2030-12-31"));
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "11173", "0", "0", "6747.85", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("T1.31800")).isEqualTo("11173.00");
        assertThat(engine.get(1).get("T1.32600")).isEqualTo("4221.61");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * ITA s. 63(3): a spouse who dies in the year resides with no one after it, so neither is the other's supporting
     * person, and each deducts only what they paid (s. 63(1)(b)), s. 63(2) reaching neither. 2026, Alex $80,000 of
     * salary, Sam $40,000 and dying June 30, a child of 4, Alex paying $5,000 of child care and Sam $3,000: each under
     * the $8,000 annual amount and 2/3 of earned income, so Alex deducts $5,000 and Sam $3,000. Ontario's CARE credit
     * on each one's adjusted income alone (Taxation Act, 2007 s. 103.0.2(1)): Alex's $80,000, 0.51 less 0.02 for each
     * of the 6 steps of $3,600 or part over $60,000, 0.39, $1,950; Sam's $40,000, 0.75 less 0.02 for each of the 8
     * steps of $2,500 over $20,000, 0.59, $1,770.
     */
    @Test
    void childCareOfADeathEachOnWhatTheyPaid() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .age(41)
                        .employmentIncome(new BigDecimal("80000"))
                        .childCareExpenses(new BigDecimal("5000"))
                        .build(),
                PersonalTaxCase.nothing()
                        .age(38)
                        .employmentIncome(new BigDecimal("40000"))
                        .childCareExpenses(new BigDecimal("3000"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
                4,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                false,
                false,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var model = List.of(PersonalTaxModel.compare(c.firstReturn()), PersonalTaxModel.compare(c.secondReturn()));
        assertThat(PersonalTaxModel.childCareDeduction(c.firstReturn())).isEqualByComparingTo("5000");
        assertThat(PersonalTaxModel.childCareDeduction(c.secondReturn())).isEqualByComparingTo("3000");
        assertThat(model.get(0).get(CareCreditModel.CARE_CREDIT)).isEqualTo("1950.00");
        assertThat(model.get(1).get(CareCreditModel.CARE_CREDIT)).isEqualTo("1770.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
        assertThat(PersonalTaxGenerators.households()
                        .sampleStream()
                        .limit(2_000)
                        .filter(h -> h instanceof PersonalTaxGenerators.Household.Couple(var drawn)
                                && !drawn.supportingPersons()
                                && drawn.first().childCareExpenses().signum() > 0
                                && drawn.second().childCareExpenses().signum() > 0))
                .as("couples parted by a death drawn with child care each paid")
                .isNotEmpty();
    }

    /** The first dies June 11, 2027, a child of 14, the first supporting the second. */
    private static CoupleCase deathsWithAChild(@Nullable Boolean childToFirst, @Nullable LocalDate survivorDeath) {
        return new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2027)
                        .age(42)
                        .oasPension(new BigDecimal("6072.31"))
                        .netCapitalLosses(Map.of(2024, new BigDecimal("11165.77")))
                        .interest(new BigDecimal("23079.24"))
                        .eligibleDividends(new BigDecimal("17264.71"))
                        .capitalGains(new BigDecimal("60087.73"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2027)
                        .age(59)
                        .employmentIncome(new BigDecimal("30594.00"))
                        .nonCapitalLosses(Map.of(2020, new BigDecimal("43163.60")))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
                14,
                false,
                false,
                false,
                false,
                LocalDate.parse("2027-06-11"),
                true,
                true,
                null,
                false,
                childToFirst,
                survivorDeath);
    }

    /**
     * Found at seed 7538244875944886548 at 20,000 cases: the first, disabled and owed $23,988.40 of salary, dies
     * January 6, 2027, the salary elected onto the separate return (s. 70(2)), the second's net income nil. s. 118.8 B
     * is the s. 118.3(1) amount on the final return as filed (docs/model/personal-tax.md, s. 118.93): worked by hand,
     * with the spouse amount for the second (line 30300, $16,879) its credits are $39,023.79 (line 33500), their 14%
     * $5,463.33 over its $5,134.58 of tax, so it claims none of the $10,610 (line 31600 nil), and the second's line
     * 32600 is nil, the engine's; all on the final return would transfer $6,689.19 to a return with no tax, the
     * household's tax the same, so the separate return's way is kept. The model had worked the final return the second
     * reads without its spouse amount, claiming all $10,610, and transferred B − C, $10,610 − $3,920.81 (2027's
     * published amounts, 2026-12-16; first worked on 2026's indexed).
     */
    @Test
    void deceasedsUnusedAmountsOnTheReturnAsFiled() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2027)
                        .age(59)
                        .employmentIncome(new BigDecimal("40685.25"))
                        .employmentExpenses(new BigDecimal("3969.00"))
                        .baseCppContributions(new BigDecimal("3287.13"))
                        .enhancedCppContributions(new BigDecimal("40.65"))
                        .eiPremiums(new BigDecimal("438.66"))
                        .disability(true)
                        .childInfirm(true)
                        .secondChildNetIncome(new BigDecimal("2207.76"))
                        .secondChildInfirm(true)
                        .employmentOwedAtDeath(new BigDecimal("23988.40"))
                        .inflation(new BigDecimal("0.022"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2027)
                        .age(29)
                        .employmentIncome(new BigDecimal("3648.02"))
                        .oasPension(new BigDecimal("6817.00"))
                        .cppBenefits(new BigDecimal("11894.47"))
                        .nonCapitalLosses(Map.of(2020, new BigDecimal("57840.06")))
                        .rrspDeduction(new BigDecimal("23605.39"))
                        .secondChildInfirm(true)
                        .tuitionCarriedForward(new BigDecimal("1440.80"))
                        .tuitionFromChild(new BigDecimal("288.16"))
                        .inflation(new BigDecimal("0.022"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
                null,
                false,
                false,
                true,
                true,
                LocalDate.parse("2027-01-06"),
                true,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("10610", "0", "0", "0", "0", "10714", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(true)
                        .rightsOrThingsClaimsProvincialSpouseAmount(true),
                s -> s.claimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("T1.31600")).isEqualTo("0.00");
        assertThat(engine.get(1).get("T1.32600")).isEqualTo("0.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found at 20,000 cases (try 1,530): the second, owed $20,726.17 of salary elected onto the separate return, dies
     * April 1, 2026, supporting the first, who dies July 3. s. 70(2)(c) gives the separate return the deductions the
     * second was entitled to "in computing the taxpayer's ... tax payable", the spouse amount among them (s.
     * 118(1)(a)), worked on the final return's income: its basic personal amount (C.01) is ground to $14,829 by that
     * income, below the first's $15,816.88 (line 23600), so the spouse amount is nil on both returns, and the separate
     * return's basic personal amount is the same $14,829 (s. 118(1) in neither s. 118.93's list nor s. 114.2's, so in
     * full). Worked by hand: its credits $14,829 x 14% = $2,076.06 against the $2,901.66 of tax: $825.60 (Ontario's nil
     * after the reduction). On the separate return's own income ($20,726.17: $16,452 and a $635.12 spouse amount) it
     * would have been $509.46, the reading not taken.
     */
    @Test
    void spouseAmountOnTheSeparateReturnOnly() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(93)
                        .employmentIncome(new BigDecimal("16211.89"))
                        .baseCppContributions(new BigDecimal("3012.47"))
                        .enhancedCppContributions(new BigDecimal("395.01"))
                        .eiPremiums(new BigDecimal("452.15"))
                        .employmentOwedAtDeath(new BigDecimal("19572.57"))
                        .tuitionFromChild(new BigDecimal("6767.90"))
                        .inflation(new BigDecimal("0.006"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(23)
                        .employmentIncome(new BigDecimal("38994.48"))
                        .baseCppContributions(new BigDecimal("186.00"))
                        .enhancedCppContributions(new BigDecimal("488.13"))
                        .eiPremiums(new BigDecimal("383.46"))
                        .oasPension(new BigDecimal("9860.25"))
                        .eligibleDividends(new BigDecimal("116812.79"))
                        .nonEligibleDividends(new BigDecimal("1309.00"))
                        .capitalGains(new BigDecimal("180007.53"))
                        .rrspDeduction(new BigDecimal("4477.36"))
                        .employmentOwedAtDeath(new BigDecimal("20726.17"))
                        .tuitionFromChild(new BigDecimal("297.36"))
                        .inflation(new BigDecimal("0.006"))
                        .build(),
                new BigDecimal("0.43"),
                false,
                new BigDecimal("21776.86"),
                null,
                false,
                true,
                true,
                true,
                LocalDate.parse("2026-04-01"),
                false,
                true,
                null,
                false,
                null,
                LocalDate.parse("2026-07-03"));
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "10341", "0", "0", "0", "0", "8048.14", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .rightsOrThingsProvincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(true)
                        .rightsOrThingsClaimsProvincialSpouseAmount(true));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("T1.23600")).isEqualTo("15816.88");
        assertThat(engine.get(1).get("T1.30300")).isEqualTo("0.00");
        assertThat(engine.get(1).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX)).isEqualTo("825.60");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found at 20,000 cases (try 10,151): both die February 17, 2027, the second (77, disabled) owed $10,656.40 of
     * salary elected onto the separate return, the first's tax nil. s. 118.8 C(a) keeps the s. 118.61 amount
     * deductible, the lesser of the tuition carried in and s. 118.61(2)(b)'s tax after all of s. 118(1) to (10), the
     * age amount among them. Worked by hand: the second's final return claims none of its disability amount (line 31600
     * nil), its $4,583.22 of tax taken by its credits (line 35000 $5,747.51), so none of its $28,357.70 of carried
     * tuition (line 32300 nil); C(a)'s credits (lines 30000, 30800, 31200, 31260 and 31270, $31,605.64, $4,424.79)
     * leave $158.43, C $1,131.61 as an amount, so the first's line 32600 is the $9,448 age amount less it, $8,316.39,
     * the engine's (2027's published amounts, 2026-12-16; first worked on 2026's indexed). The model had counted the disability amount once by taking all of it off, where the final return
     * claimed none, so found room for the tuition and C nil.
     */
    @Test
    void spousesCarriedTuitionAfterTheAgeAmount() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2027)
                        .age(30)
                        .employmentIncome(new BigDecimal("43631.90"))
                        .baseCppContributions(new BigDecimal("994.71"))
                        .enhancedCppContributions(new BigDecimal("312.63"))
                        .eiPremiums(new BigDecimal("629.59"))
                        .oasPension(new BigDecimal("7492.00"))
                        .nonCapitalLosses(Map.of(2020, new BigDecimal("55946.00")))
                        .rrspDeduction(new BigDecimal("22070.54"))
                        .inflation(new BigDecimal("0.015"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2027)
                        .age(77)
                        .employmentIncome(new BigDecimal("30458.93"))
                        .baseCppContributions(new BigDecimal("3112.64"))
                        .enhancedCppContributions(new BigDecimal("267.90"))
                        .eiPremiums(new BigDecimal("74.00"))
                        .oasPension(new BigDecimal("2546.22"))
                        .disability(true)
                        .childNetIncome(new BigDecimal("5099.64"))
                        .childInfirm(true)
                        .secondChildNetIncome(new BigDecimal("6336.51"))
                        .employmentOwedAtDeath(new BigDecimal("10656.40"))
                        .homeBuyersAmount(new BigDecimal("10000.00"))
                        .tuitionCarriedForward(new BigDecimal("28357.70"))
                        .inflation(new BigDecimal("0.015"))
                        .build(),
                BigDecimal.ZERO,
                false,
                new BigDecimal("9857.00"),
                17,
                false,
                false,
                true,
                false,
                LocalDate.parse("2027-02-17"),
                false,
                true,
                null,
                false,
                null,
                LocalDate.parse("2027-02-17"));
        c = given(
                c,
                f -> f.childEligibleIndividual(false)
                        .claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.childEligibleIndividual(true)
                        .claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("10610", "0", "0", "0", "0", "10714", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(true)
                        .rightsOrThingsClaimsProvincialSpouseAmount(true));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(1).get("T1.32300")).isEqualTo("0.00");
        assertThat(engine.get(0).get("T1.32600")).isEqualTo("8316.39");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The spouse amount on the separate return of rights or things where the final return claimed (b) (s. 70(2)(c), s.
     * 118(1)(a), (b)'s opening words, s. 118(4)(a)): 2026, the second (50, infirm, $2,250 of interest) dies March 31,
     * the first (50, supporting them, $150,000 of interest) September 30 with $60,000 of salary owed at death elected
     * onto a separate return, their child of 5 the first's. Worked from the law (after the model's figure was seen):
     * (a) is $16,452 + $2,740 (C, indexed) - $2,250, $16,942, against (b)'s $16,452 for the child; Ontario's s. 9(3)
     * $12,132 - $2,250, $9,882, against s. 9(4)'s $11,029. The final return, in Ontario's surtax (1.56 on its
     * credits), saves $68.60 federally with (a) and loses $90.36 in Ontario, so claims (b), and Ontario s. 9(4); the
     * separate return saves $68.60 with (a), $5,746.87 with (b) and s. 9(4). Claiming (a) there, it isn't entitled to
     * (b) on it ((b)'s opening words), so not to s. 9(4) either (Taxation Act, 2007 s. 9(4): "entitled to a deduction
     * under" (b)): with (a), s. 9(3), $5,946.33, with no Canada employment amount (s. 70(2)(c): the taxpayer's, nil
     * with no employment income on the final return; it had been $5,736.19 with one). Given so: (b) and s. 9(4) on the
     * final return, (a) and s. 9(3) on the separate return.
     */
    @Test
    void spouseAmountOnTheSeparateReturnAfterB() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(50)
                        .interest(new BigDecimal("150000"))
                        .employmentOwedAtDeath(new BigDecimal("60000"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(50)
                        .interest(new BigDecimal("2250"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
                5,
                false,
                true,
                false,
                false,
                LocalDate.parse("2026-03-31"),
                false,
                true,
                null,
                false,
                true,
                LocalDate.parse("2026-09-30"));
        c = given(
                c,
                f -> f.claimsSpouseAmount(false)
                        .claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(true)
                        .rightsOrThingsClaimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c).getFirst();
        assertThat(engine.get("T1.30400")).isEqualTo("16452.00");
        assertThat(engine.get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX)).isEqualTo("5946.33");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found by the 20,000-case run (seed 8507194081383017618): both spouses' net incomes nil, the first entitled to the
     * caregiver and disability amounts for the infirm parent, so s. 20(7) puts the parent's $554 in the first's tax
     * reduction (s. 20(2) gives it to neither), which takes the tax down to s. 12.1(4)'s floor.
     */
    @Test
    void splitIncomeAndTheTaxReduction() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(34)
                        .pensionIncome(new BigDecimal("3005.98"))
                        .rrspDeduction(new BigDecimal("18244.73"))
                        .childNetIncome(new BigDecimal("10509.39"))
                        .secondChildNetIncome(new BigDecimal("12468.00"))
                        .splitEligibleDividends(new BigDecimal("5665.00"))
                        .tuitionFromChild(new BigDecimal("6793.67"))
                        .inflation(new BigDecimal("0.008"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(49)
                        .cppBenefits(new BigDecimal("17378.00"))
                        .interest(new BigDecimal("5983.92"))
                        .eligibleDividends(new BigDecimal("798.67"))
                        .capitalGains(new BigDecimal("-31362.00"))
                        .rrspDeduction(new BigDecimal("27559.88"))
                        .secondChildNetIncome(new BigDecimal("4568.43"))
                        .inflation(new BigDecimal("0.008"))
                        .build(),
                new BigDecimal("0.48"),
                false,
                new BigDecimal("16193.49"),
                null,
                false,
                true,
                true,
                true,
                null,
                true,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found at seed 8986334397324749372 at the default size, before parentsDisabilityAmountAllOnTheFinalReturn's fix:
     * the first dies September 25, 2029, owed $238.19, claiming a disabled parent ($11,387, line 31800), the survivor
     * taking the first's $2,000 pension amount (s. 118.8). Worked by hand: the first's federal tax is nil whichever
     * way; electing takes the $238.19 off the final return, so its Ontario health premium, 6% of income over $20,000,
     * falls from $210.64 (net income $23,510.64) to $196.35 ($23,272.45), and the separate return's tax on $238.19 is
     * nil (its basic personal amount). With the parent's amount all on the final return it comes off the first's tax in
     * s. 118.8 C(a), so the $2,000 still transfers; on the separate return's way the final return claims none of it
     * (its tax nil without), the transfer falls to $841.55 and the survivor's tax rises $162.18. So the household's
     * least tax is the election with all on the final return, $14.29 less than no election, the engine's (line 15000
     * $23,808.72).
     */
    @Test
    void smallSalaryOwedAtDeath() {
        var c = owedSalaryCouple(new BigDecimal("238.19"), BigDecimal.ZERO);
        c = given(
                c,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "11387", "0", "0", "6621.04", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(true)
                        .rightsOrThingsClaimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("T1.15000")).isEqualTo("23808.72");
        assertThat(engine.get(0).get("T1.31800")).isEqualTo("11387.00");
        assertThat(engine.get(1).get("T1.32600")).isEqualTo("2000.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * smallSalaryOwedAtDeath's couple with $20,000 owed and $3,000 of the first's medical expenses: the two ways for
     * the s. 118.3 amounts, the s. 118.2 amount split on both (docs/model/personal-tax.md). All on the final return,
     * the parent's $11,387 there (line 31800) lets the survivor take the $2,000 pension amount (line 32600), and the
     * final return, its tax nil without them, claims none of the s. 118.2 amount (line 33200 nil): the separate return
     * claims it, the one-return amount $3,000 less 3% of $43,272.45 ($1,298.17), so $1,701.83, with its s. 118(1)
     * amounts. The model, worked from the law, agrees.
     */
    @Test
    void medicalExpensesWithAllOnTheFinalReturn() {
        var c = owedSalaryCouple(new BigDecimal("20000.00"), new BigDecimal("3000.00"));
        c = given(
                c,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "11387", "0", "0", "6621.04", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "1701.83", "0", "0", "0", "0", "1701.83"))
                        .rightsOrThingsClaimsSpouseAmount(true)
                        .rightsOrThingsClaimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("T1.31800")).isEqualTo("11387.00");
        assertThat(engine.get(0).get("T1.33200")).isEqualTo("0.00");
        assertThat(engine.get(0).get("RIGHTS_OR_THINGS_TAX")).isEqualTo("0.00");
        assertThat(engine.get(1).get("T1.32600")).isEqualTo("2000.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    private static CoupleCase owedSalaryCouple(BigDecimal owed, BigDecimal medicalExpenses) {
        return new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2029)
                        .age(30)
                        .employmentIncome(new BigDecimal("20301.39"))
                        .baseCppContributions(new BigDecimal("1627.00"))
                        .enhancedCppContributions(new BigDecimal("536.27"))
                        .eiPremiums(new BigDecimal("717.00"))
                        .pensionIncome(new BigDecimal("6185.88"))
                        .rentalIncome(new BigDecimal("-2678.55"))
                        .childNetIncome(new BigDecimal("6915.87"))
                        .childInfirm(true)
                        .secondChildNetIncome(new BigDecimal("7521.96"))
                        .employmentOwedAtDeath(owed)
                        .medicalExpenses(medicalExpenses)
                        .tuitionFees(new BigDecimal("17828.88"))
                        .inflation(new BigDecimal("0.036"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2029)
                        .age(78)
                        .employmentIncome(new BigDecimal("173173.34"))
                        .baseCppContributions(new BigDecimal("147.98"))
                        .enhancedCppContributions(new BigDecimal("28.98"))
                        .eiPremiums(new BigDecimal("722.20"))
                        .interest(new BigDecimal("30699.12"))
                        .eligibleDividends(new BigDecimal("134264.37"))
                        .nonEligibleDividends(new BigDecimal("120130.00"))
                        .capitalGains(new BigDecimal("168253.08"))
                        .splitEligibleDividends(new BigDecimal("13742.00"))
                        .tuitionFees(new BigDecimal("15580.70"))
                        .inflation(new BigDecimal("0.036"))
                        .build(),
                new BigDecimal("0.10"),
                true,
                new BigDecimal("26059.96"),
                3,
                true,
                false,
                true,
                true,
                LocalDate.parse("2029-09-25"),
                true,
                true,
                null,
                false,
                null,
                null);
    }

    /**
     * Found at seed 487175370336721650 at the default size: both disabled, the second (92, owed $16,288.39) dying July
     * 16, 2028, each transferring unused amounts to the other (s. 118.8). The model's survivor read the deceased's
     * final return without the survivor's own transfer to it, so found it claiming all of its $10,726 disability
     * amount, where the return as filed claims $1,537.39 on the separate return's way. Worked by hand (federally; the
     * separate return's tax is nil either way; on 2027's published amounts indexed a year, 2026-12-16, first on
     * 2026's indexed two): on the separate return's way the deceased's credits, $17,065 +
     * $9,966.82 transferred + $9,552 age + $1,537.39 + $1,806.71 + $784.49 + $1,557, are its $42,269.41 taxable income,
     * its tax nil; s. 118.8's B is $9,552 + $1,537.39 = $11,089.39 and C(a)'s amount $42,269.41 less $17,065, $1,557,
     * $1,537.39 and $2,591.20 (s. 118.7), $19,518.82, so nothing transfers and the survivor pays $106.28. All on the
     * final return, B is $20,278 and C(a)'s amount $10,330.21, so $9,947.79 transfers and the survivor's federal tax is
     * nil: the household's least, the engine's.
     */
    @Test
    void disabledSurvivorAndTheSeparateReturn() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2028)
                        .age(18)
                        .employmentIncome(new BigDecimal("30643.08"))
                        .baseCppContributions(new BigDecimal("1566.00"))
                        .enhancedCppContributions(new BigDecimal("397.00"))
                        .eiPremiums(new BigDecimal("538.29"))
                        .oasPension(new BigDecimal("7466.07"))
                        .rrspDeduction(new BigDecimal("1391.00"))
                        .disability(true)
                        .childNetIncome(new BigDecimal("13596.72"))
                        .homeBuyersAmount(new BigDecimal("4109.68"))
                        .inflation(new BigDecimal("0.011"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2028)
                        .age(92)
                        .employmentIncome(new BigDecimal("34882.59"))
                        .baseCppContributions(new BigDecimal("1806.71"))
                        .enhancedCppContributions(new BigDecimal("580.00"))
                        .eiPremiums(new BigDecimal("784.49"))
                        .oasPension(new BigDecimal("7591.00"))
                        .interest(new BigDecimal("6449.95"))
                        .rrspDeduction(new BigDecimal("6074.13"))
                        .disability(true)
                        .childNetIncome(new BigDecimal("4119.76"))
                        .childInfirm(true)
                        .employmentOwedAtDeath(new BigDecimal("16288.39"))
                        .tuitionDesignated(new BigDecimal("4867.36"))
                        .inflation(new BigDecimal("0.011"))
                        .build(),
                new BigDecimal("0.33"),
                false,
                null,
                null,
                true,
                false,
                false,
                false,
                LocalDate.parse("2028-07-16"),
                false,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false),
                s -> s.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("10726", "0", "0", "10832", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(true)
                        .rightsOrThingsClaimsProvincialSpouseAmount(true));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(1).get("T1.31600")).isEqualTo("10726.00");
        assertThat(engine.get(0).get("T1.32600")).isEqualTo("9947.79");
        assertThat(engine.get(0).get("T1.42000")).isEqualTo("0.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found at seed 5889066197119210597 at 20,000 cases: the second, 61, dies March 17, 2026, owed $24,930.70 of
     * salary, kept on the final return, having paid $5,851.89 of child care for a child of 15; no other employment
     * income. The death leaves no supporting person (s. 63(3)), so s. 63(1) limits the deduction to 2/3 of the second's
     * earned income, which is nil: s. 63(3) "earned income" (a) takes the salaries "received by the taxpayer", which
     * the salary owed at death wasn't, and (b) amounts included because of s. 6, where s. 70(2) includes it. Line 21400
     * is nil and line 23600 is $300,308.16 less the $26,892 RRSP deduction and the $32,229.86 pension split,
     * $241,186.30, the engine's; the model, its year already on the final return, put the salary into it a second time
     * and lost what of it was owed at death, deducting $5,000 (the annual amount for a child of 7 to 15).
     */
    @Test
    void childCareOnTheFinalReturnWithSalaryOwed() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(87)
                        .oasPension(new BigDecimal("1757.51"))
                        .interest(new BigDecimal("11261.76"))
                        .eligibleDividends(new BigDecimal("65604.00"))
                        .nonEligibleDividends(new BigDecimal("51416.87"))
                        .capitalGains(new BigDecimal("-43379.79"))
                        .rrspDeduction(new BigDecimal("27412.22"))
                        .foreignIncome(new BigDecimal("6193.96"))
                        .splitNonEligibleDividends(new BigDecimal("34041.58"))
                        .tuitionFees(new BigDecimal("13224.21"))
                        .ontarioTuitionCarriedForward(new BigDecimal("26448.42"))
                        .tuitionDesignated(new BigDecimal("5289.68"))
                        .tuitionFromChild(new BigDecimal("6523.04"))
                        .childCareExpenses(new BigDecimal("9964.01"))
                        .inflation(new BigDecimal("0.008"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(61)
                        .pensionIncome(new BigDecimal("87107.73"))
                        .nonCapitalLosses(Map.of(2020, new BigDecimal("56097.00")))
                        .netCapitalLosses(Map.of(2024, new BigDecimal("21408.72")))
                        .eligibleDividends(new BigDecimal("136427.34"))
                        .rrspDeduction(new BigDecimal("26892.00"))
                        .employmentOwedAtDeath(new BigDecimal("24930.70"))
                        .tuitionFromChild(new BigDecimal("6793.67"))
                        .childCareExpenses(new BigDecimal("5851.89"))
                        .inflation(new BigDecimal("0.008"))
                        .build(),
                new BigDecimal("0.37"),
                true,
                null,
                15,
                false,
                false,
                false,
                true,
                LocalDate.parse("2026-03-17"),
                false,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsSpouseAmount(false)
                        .claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false).electsRightsOrThings(false));
        assertThat(PersonalTaxEngine.compare(c).get(1).get("T1.23600")).isEqualTo("241186.30");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found at seed 851847728103080659 at the default size: both die in 2026, the first July 26, the second (81,
     * disabled, owed $23,932.62, elected onto the separate return of rights or things) September 15, so neither resides
     * with a cohabiting spouse on December 31 and Taxation Act, 2007 s. 20(2) reaches neither. Worked by hand: the
     * second was the first's cohabiting spouse in the year, entitled to the s. 9(12) amount, but s. 20(7)(c) also asks
     * that they transfer "some or all of the deduction" under s. 9(17): their final return, its tax nil without it,
     * claims none of it (the separate return does, s. 118.93), so the $6,342 they transfer (line 58640) is their age
     * amount alone, and no C. The first's personal amount is A, $300; line 80 is 2 x $300 less the $454.13 of tax,
     * $145.87, and the LIFT credit (line 62140) what is left, $308.26 with the lines to the cent ($308.25 on the exact
     * figures), the model's; the engine had counted the second as a dependant for C, its line 80 $454.13.
     */
    @Test
    void spouseTransferringNoDisabilityAmountIsNoDependant() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(37)
                        .employmentIncome(new BigDecimal("39403.25"))
                        .cppBenefits(new BigDecimal("11091.14"))
                        .netCapitalLosses(Map.of(2024, new BigDecimal("7757.82")))
                        .rrspDeduction(new BigDecimal("13525.07"))
                        .childInfirm(true)
                        .employmentOwedAtDeath(new BigDecimal("16647.45"))
                        .adoptionReimbursements(new BigDecimal("4212.00"))
                        .tuitionFromChild(new BigDecimal("3370.00"))
                        .inflation(new BigDecimal("0.021"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(81)
                        .employmentIncome(new BigDecimal("11871.92"))
                        .baseCppContributions(new BigDecimal("946.37"))
                        .enhancedCppContributions(new BigDecimal("627.81"))
                        .eiPremiums(new BigDecimal("327.28"))
                        .disability(true)
                        .childNetIncome(new BigDecimal("6000.00"))
                        .childInfirm(true)
                        .employmentOwedAtDeath(new BigDecimal("23932.62"))
                        .adoptionExpenses(new BigDecimal("8633.75"))
                        .adoptionReimbursements(new BigDecimal("8596.58"))
                        .ontarioTuitionCarriedForward(new BigDecimal("12343.47"))
                        .tuitionDesignated(new BigDecimal("3798.15"))
                        .inflation(new BigDecimal("0.021"))
                        .build(),
                new BigDecimal("0.06"),
                true,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-07-26"),
                true,
                true,
                null,
                false,
                null,
                LocalDate.parse("2026-09-15"));
        c = given(
                c,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(true)
                        .rightsOrThingsClaimsProvincialSpouseAmount(true),
                s -> s.claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("10341", "0", "0", "0", "0", "10494", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("ON428.80")).isEqualTo("145.87");
        assertThat(engine.get(0).get("ON428.62140")).isEqualTo("308.26");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found at seed 5889066197119210597 at 20,000 cases: the second dies December 31, 2026, so the couple reside
     * together that day (Taxation Act, 2007 s. 20(2), as read) and the second, whose income ($133,334.45) exceeds the
     * first's ($121,211.09), includes the eligible amounts for a dependant of either. Worked by hand: A $300; B $554
     * for the child of 3; C $554 for the disabled parent (s. 20(7)(a): the first is entitled to s. 9(13) for them, line
     * 58480); no C for the infirm child (s. 20(7)(b)): the first, the survivor, unmarried after the death and not
     * claiming the spouse amount, is entitled to the amount for an eligible dependant for them (line 58160 $11,029), so
     * s. 118(4)(c) bars the caregiver amount for them to "any individual", at 18 too, and they have no disability
     * amount for s. 9(13). The personal amount is $1,408, line 80 2 x $1,408 less the tax, $992.65 with the lines to
     * the cent ($992.66 on the exact $1,823.34 of tax), and line 88 $830.70 ($830.68 on the exact figures), the
     * engine's; the model had given the child's C too, its line 80 the whole tax.
     */
    @Test
    void survivorsEligibleDependantBarsTheChildsC() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(56)
                        .pensionIncome(new BigDecimal("23540.75"))
                        .oasPension(new BigDecimal("3374.45"))
                        .netCapitalLosses(Map.of(2024, new BigDecimal("26721.66")))
                        .eligibleDividends(new BigDecimal("3137.26"))
                        .capitalGains(new BigDecimal("198792.07"))
                        .rrspDeduction(new BigDecimal("2524.00"))
                        .secondChildNetIncome(new BigDecimal("13711.77"))
                        .foreignTaxPaid(new BigDecimal("0.00"))
                        .splitEligibleDividends(new BigDecimal("6352.12"))
                        .inflation(new BigDecimal("0.016"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(33)
                        .employmentIncome(new BigDecimal("77324.93"))
                        .baseCppContributions(new BigDecimal("1208.81"))
                        .enhancedCppContributions(new BigDecimal("698.00"))
                        .eiPremiums(new BigDecimal("580.88"))
                        .cppBenefits(new BigDecimal("50.00"))
                        .otherIncome(new BigDecimal("24207.67"))
                        .rentalIncome(new BigDecimal("-8523.11"))
                        .nonCapitalLosses(Map.of(2020, new BigDecimal("45110.00")))
                        .interest(new BigDecimal("5042.40"))
                        .nonEligibleDividends(new BigDecimal("28173.43"))
                        .capitalGains(new BigDecimal("-48854.60"))
                        .childNetIncome(new BigDecimal("9844.26"))
                        .childInfirm(true)
                        .foreignTaxPaid(new BigDecimal("0.00"))
                        .inflation(new BigDecimal("0.016"))
                        .build(),
                new BigDecimal("0.15"),
                false,
                new BigDecimal("29734.74"),
                3,
                true,
                false,
                true,
                false,
                LocalDate.parse("2026-12-31"),
                false,
                false,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .caregiverClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(1).get("ON428.80")).isEqualTo("992.65");
        assertThat(engine.get(1).get("ON428.88")).isEqualTo("830.70");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found by this comparison's survey: both die
     * December 31, 2027, so their infirm child of 17 resided with both throughout the year and is either's to claim (s.
     * 118(1)(b.1)(i), s. 118(4)(b.1)); the second has $27,153.43 of salary owed at death on a separate return (s.
     * 70(2)), which takes the deceased's s. 118(1) amounts too (s. 70(2)(c)). On the final returns the $2,812 amount is
     * worth 14% of it either way, a tie; the second claiming it also takes $393.68 off the separate return's tax
     * ($829.14 against $1,222.82), the household's least tax across the returns. The separate return claims no Canada
     * employment amount (s. 70(2)(c) carries over the taxpayer's, nil with no employment income on the final return);
     * its pension amount left out, it takes the $1,540 the rest of one return's total leaves (the request's
     * convention). The engine read the final returns alone and
     * kept the first.
     */
    @Test
    void childsAmountOnTheSeparateReturnToo() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2027)
                        .age(20)
                        .employmentIncome(new BigDecimal("201338.00"))
                        .baseCppContributions(new BigDecimal("223.65"))
                        .enhancedCppContributions(new BigDecimal("704.37"))
                        .eiPremiums(new BigDecimal("35.42"))
                        .otherIncome(new BigDecimal("20727.39"))
                        .netCapitalLosses(Map.of(2024, new BigDecimal("25217.70")))
                        .interest(new BigDecimal("19426.56"))
                        .eligibleDividends(new BigDecimal("112192.31"))
                        .nonEligibleDividends(new BigDecimal("54077.89"))
                        .capitalGains(new BigDecimal("84875.00"))
                        .inflation(new BigDecimal("0.005"))
                        .tuitionFromChild(new BigDecimal("2632.00"))
                        .childEligibleIndividual(false)
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2027)
                        .age(34)
                        .pensionIncome(new BigDecimal("94568.69"))
                        .oasPension(new BigDecimal("2130.48"))
                        .rentalIncome(new BigDecimal("-7940.47"))
                        .interest(new BigDecimal("22625.13"))
                        .nonEligibleDividends(new BigDecimal("65628.14"))
                        .capitalGains(new BigDecimal("-44773.70"))
                        .rrspDeduction(new BigDecimal("28692.00"))
                        .employmentOwedAtDeath(new BigDecimal("27153.43"))
                        .inflation(new BigDecimal("0.005"))
                        .childEligibleIndividual(true)
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                17,
                true,
                false,
                false,
                false,
                LocalDate.parse("2027-12-31"),
                true,
                false,
                null,
                false,
                null,
                LocalDate.parse("2027-12-31"));
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().caregiverClaimant(SECOND).build()),
                s -> s.claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false));
        var model = PersonalTaxModel.compare(c.secondReturn());
        assertThat(model.get("T1.30500")).isEqualTo("2812.00");
        assertThat(model.get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX)).isEqualTo("829.14");
        assertThat(PersonalTaxEngine.compare(c).get(1).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("829.14");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * A couple's two children (survivorsEligibleDependantBarsTheChildsC's, with a second, infirm, of 8 with $13,711.77
     * of income on the first's case): the second dies December 31, 2026, the first surviving. The first claims the
     * eligible dependant amount for the first child, whose income is nil (s. 118(4)(a)'s choice, line 30400 $16,452),
     * and s. 118(1)(b.1) for both infirm children (line 30500 2 x $2,740: (b.1)(i) for each, the death on December 31
     * leaving them residing with both parents throughout the year).
     * The second, whose income is the greater, includes B for both children (Taxation Act, 2007 s. 20(6)), C for the
     * disabled parent (s. 20(7)(a)), and C for the second infirm child (s. 20(7)(b)): claiming (b) for the first child
     * bars (b) for the second under s. 118(4)(a) (confirmed by s. 118(1)(b.1)(ii)(B)(I), Folio S1-F4-C2 ¶2.69, and the
     * ON428 guide for line 76), so s. 118(4)(c) does not bar (d) / s. 9(6.1) for the second child at 18. A $300, B 2 x
     * $554, C 2 x $554: $2,516, twice ($5,032) less the tax of $4,568.35 = $463.65 (line 80; $4,568.34 on the exact
     * figures, so $463.66), leaving $4,104.70 ($4,104.68).
     */
    @Test
    void twoChildrenWithTheSurvivorsEligibleDependant() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(56)
                        .pensionIncome(new BigDecimal("23540.75"))
                        .oasPension(new BigDecimal("3374.45"))
                        .netCapitalLosses(Map.of(2024, new BigDecimal("26721.66")))
                        .eligibleDividends(new BigDecimal("3137.26"))
                        .capitalGains(new BigDecimal("198792.07"))
                        .rrspDeduction(new BigDecimal("2524.00"))
                        .secondChildAge(8)
                        .secondChildInfirm(true)
                        .secondChildNetIncome(new BigDecimal("13711.77"))
                        .splitEligibleDividends(new BigDecimal("6352.12"))
                        .inflation(new BigDecimal("0.016"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(33)
                        .employmentIncome(new BigDecimal("77324.93"))
                        .baseCppContributions(new BigDecimal("1208.81"))
                        .enhancedCppContributions(new BigDecimal("698.00"))
                        .eiPremiums(new BigDecimal("580.88"))
                        .cppBenefits(new BigDecimal("50.00"))
                        .otherIncome(new BigDecimal("54207.67"))
                        .rentalIncome(new BigDecimal("-8523.11"))
                        .nonCapitalLosses(Map.of(2020, new BigDecimal("45110.00")))
                        .interest(new BigDecimal("5042.40"))
                        .nonEligibleDividends(new BigDecimal("28173.43"))
                        .capitalGains(new BigDecimal("-48854.60"))
                        .inflation(new BigDecimal("0.016"))
                        .build(),
                new BigDecimal("0.15"),
                false,
                new BigDecimal("29734.74"),
                3,
                true,
                false,
                true,
                false,
                LocalDate.parse("2026-12-31"),
                false,
                false,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .caregiverClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build())
                        .secondChildClaims(claims().caregiverClaimant(FIRST).build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("T1.30400")).isEqualTo("16452.00");
        assertThat(engine.get(0).get("T1.30500")).isEqualTo("5480.00");
        assertThat(engine.get(1).get("ON428.80")).isEqualTo("463.65");
        assertThat(engine.get(1).get("ON428.88")).isEqualTo("4104.70");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Claiming s. 118(1)(b) for the parent ends entitlement to (b) for the infirm child under s. 118(4)(a) (confirmed
     * by s. 118(1)(b.1)(ii)(B)(I), Folio S1-F4-C2 ¶2.69, and the ON428 guide for line 76): the first, surviving the
     * second's December 31 death, claims (b) for the infirm parent (line 30400: $2,740 + $16,452 − $5,000, $14,192; for
     * the child it would be $2,740), so s. 118(4)(c) does not bar (d) / s. 9(6.1) for the infirm child at 18 (Taxation
     * Act, 2007 s. 20(7)(b)). The second, whose income is the greater, includes A $300, B $554 for the child, C $554
     * for the disabled parent (s. 20(7)(a)), and C $554 for the infirm child (s. 20(7)(b)): $1,962, twice ($3,924) less
     * the tax of $3,653.35 = $270.65 (line 80; $3,653.34 on the exact figures, so $270.66), leaving $3,382.70.
     */
    @Test
    void survivorsEligibleDependantForTheParentAllowsTheChildsC() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(56)
                        .pensionIncome(new BigDecimal("23540.75"))
                        .oasPension(new BigDecimal("3374.45"))
                        .netCapitalLosses(Map.of(2024, new BigDecimal("26721.66")))
                        .eligibleDividends(new BigDecimal("3137.26"))
                        .capitalGains(new BigDecimal("198792.07"))
                        .rrspDeduction(new BigDecimal("2524.00"))
                        .childNetIncome(new BigDecimal("13711.77"))
                        .splitEligibleDividends(new BigDecimal("6352.12"))
                        .inflation(new BigDecimal("0.016"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(33)
                        .employmentIncome(new BigDecimal("77324.93"))
                        .baseCppContributions(new BigDecimal("1208.81"))
                        .enhancedCppContributions(new BigDecimal("698.00"))
                        .eiPremiums(new BigDecimal("580.88"))
                        .cppBenefits(new BigDecimal("50.00"))
                        .otherIncome(new BigDecimal("44207.67"))
                        .rentalIncome(new BigDecimal("-8523.11"))
                        .nonCapitalLosses(Map.of(2020, new BigDecimal("45110.00")))
                        .interest(new BigDecimal("5042.40"))
                        .nonEligibleDividends(new BigDecimal("28173.43"))
                        .capitalGains(new BigDecimal("-48854.60"))
                        .inflation(new BigDecimal("0.016"))
                        .build(),
                new BigDecimal("0.15"),
                false,
                new BigDecimal("5000.00"),
                3,
                true,
                false,
                true,
                false,
                LocalDate.parse("2026-12-31"),
                false,
                false,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().caregiverClaimant(FIRST).build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("T1.30400")).isEqualTo("14192.00");
        assertThat(engine.get(1).get("ON428.80")).isEqualTo("270.65");
        assertThat(engine.get(1).get("ON428.88")).isEqualTo("3382.70");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found by a narrowed survey, shrunk by hand: the second dies December 31, 2026, still married, so never unmarried
     * in the year and never entitled to s. 118(1)(b) ((b)(i)); the first, the survivor, supports them and may claim (a)
     * for them instead of (b) for their infirm child of 6, whose $24,175.16 of income leaves (b) no more than the basic
     * personal amount; with (a) claimed no one is entitled to (b) for the child, so s. 118(4)(c) doesn't bar (d) for
     * them at 18 (Taxation Act, 2007 s. 20(7)(b)), and the household's least tax has the first claim it. The second,
     * whose income exceeds the first's (s. 20(2), the two residing together that day), has A $300, B $554 and C $554, a
     * personal amount of $1,408 (s. 20(3)): line 80 twice it less the $2,304.2535 of tax otherwise payable (after the
     * first's $6,342 age amount, transferred under s. 9(17)), $511.75, and line 88 $1,792.50 with the lines to the cent
     * ($1,792.51 on the exact figures). The engine's; the model had read the deceased's own (b) entitlement as a
     * survivor's, giving no C (line 80 nil, 2 x $854 short of the tax).
     */
    @Test
    void deceasedOnDecember31HasTheInfirmChildsC() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(74)
                        .childNetIncome(new BigDecimal("24175.16"))
                        .inflation(new BigDecimal("0.029"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(23)
                        .interest(new BigDecimal("60000.00"))
                        .inflation(new BigDecimal("0.029"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
                6,
                true,
                false,
                false,
                false,
                LocalDate.parse("2026-12-31"),
                false,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().caregiverClaimant(FIRST).build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(1).get("ON428.80")).isEqualTo("511.75");
        assertThat(engine.get(1).get("ON428.88")).isEqualTo("1792.50");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found by a narrowed survey, shrunk by hand: the workers benefit an
     * exact half cent on the Acts' exact figures, which the model's recurring third tipped down. The first, the lower
     * income, deducts the child care expenses to s. 63(1)(e)'s 2/3 of their $741.29 of earned income, $494.19333...,
     * written $494.19 (line 21400), their net income $2,638.57 (line 23600). s. 122.7(1.3): the family's adjusted net
     * income is the first's less the lesser of their working income and the $16,714 exemption, $1,897.28, and the
     * second's $33,810.49, $35,707.77; s. 122.7(2): A is 27% of $35,100.78 less $3,000, past the $2,869 maximum, so
     * $2,869, and B 15% of $35,707.77 less $31,251, $668.5155; the benefit $2,200.4845, on the second's return (the
     * greater working income), $2,200.48 to the cent (on the exact figures, $2,200.485 and $2,200.49).
     */
    @Test
    void workersBenefitAtAnExactHalfCent() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(74)
                        .employmentIncome(new BigDecimal("741.29"))
                        .otherIncome(new BigDecimal("2391.47"))
                        .childCareExpenses(new BigDecimal("11633.38"))
                        .inflation(new BigDecimal("0.024"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(50)
                        .employmentIncome(new BigDecimal("34359.49"))
                        .enhancedCppContributions(new BigDecimal("549.00"))
                        .inflation(new BigDecimal("0.024"))
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                15,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false).firstChildClaims(claims().build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("T1.23600")).isEqualTo("2638.57");
        assertThat(engine.get(1).get("T1.45300")).isEqualTo("2200.48");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Taxation Act, 2007 s. 20(2) at equal incomes, an infirm parent: the two have $40,000.00 of interest each, so
     * neither's income "exceeds" the other's, and (2), exclusive for each dependant it names ((b): "a dependant of the
     * individual or the cohabiting spouse ... who has a mental or physical infirmity"), lets neither include the
     * parent's C, though the first, caring for them, is entitled to s. 9(6.1) (s. 20(7)(a)). Each personal amount is A
     * alone, $300, twice it short of the tax, so each line 80 nil (with the parent's C, $854, the first's would be
     * $653.11).
     */
    @Test
    void infirmParentAtEqualIncomesInNeithersC() {
        var c = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(50)
                        .interest(new BigDecimal("40000.00"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(50)
                        .interest(new BigDecimal("40000.00"))
                        .build(),
                BigDecimal.ZERO,
                false,
                new BigDecimal("10000.00"),
                null,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(0).get("T1.23600")).isEqualTo(engine.get(1).get("T1.23600"));
        assertThat(engine.get(0).get("ON428.80")).isEqualTo("0.00");
        assertThat(engine.get(1).get("ON428.80")).isEqualTo("0.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Both spouses' s. 20(12) deductions in the band where they change the order of the incomes (the review's SHOULD
     * 3), found by a search of 3,796 couples with foreign tax on both sides (24 such). Worked by hand from the request
     * and the Acts (2030, 1.5% inflation from 2027's published amounts, worked again 2026-12-16: the federal basic
     * personal amount $17,650, Ontario's $13,867, the reduction's $320 and $592 for the child of 15), each s. 20(12) deduction the least that leaves none of the foreign tax within
     * 15% uncovered, the credits unrounded at the boundary.
     * <ul>
     *   <li>The first: $26,291.85 of total income, $25,636.91 after s. 20(11)'s $654.94 ($1,101.49 less 15% of
     *       $2,977); $446.55 within 15%. The federal credit is 14% of the income less $2,471.00, times the foreign
     *       share, $2,322.06 less the deduction over the income. Ontario's (Taxation Act, 2007 s. 21(2)) is B, 5.05%
     *       of the income less $700.28, the tax before the $165.36 dividend credit, less the reduction worked on it
     *       (s. 21(4) para. 2), times the same share, up to the tax left. Without the child the deduction is
     *       $320.897001 (federal $84.8369, Ontario $40.8161 on a test tax of $516.3503), a net income of
     *       $25,316.012999; with the credits as their lines write them, $84.84 and $40.82, $320.89 is deducted,
     *       $25,316.02. Counting the child (s. 20(2), the first's income exceeding), the reduction takes Ontario's
     *       tax to nil and the deduction is $363.859358, $25,273.050642.
     *   <li>The second: $27,134.91 after s. 20(11)'s $3,686.44 ($6,090.64 less 15% of $16,028); $2,404.20 within
     *       15%, the dividend credits $225.03 and $49.50. Without the child the deduction is $1,731.487664, a net
     *       income of $25,403.422336; counting it, $1,970.641554, $25,164.268446.
     *   <li>Neither order is borne out: counting the child on the first's return gives it $25,273.05, under the
     *       second's $25,403.42; on the second's, $25,164.27, under the first's $25,316.02; and counting it on
     *       neither leaves the second's exceeding. The least deductions past the flip the credits' room covers meet
     *       where the incomes are equal: the first's $320.89, its least without the child, and the second's
     *       $1,818.89, past its own least, both $25,316.02. Neither exceeds the other's,
     *       so neither includes the child. The order is decided for the two together, and here the incomes are at its
     *       boundary.
     * </ul>
     */
    @Test
    void bothDeductionsAtTheFlip() {
        var first = PersonalTaxCase.nothing()
                .year(2030)
                .age(43)
                .interest(new BigDecimal("17967.00"))
                .nonEligibleDividends(new BigDecimal("7239"))
                .foreignIncome(new BigDecimal("2977.00"))
                .foreignTaxPaid(new BigDecimal("1101.49"))
                .inflation(new BigDecimal("0.015"))
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2030)
                .age(55)
                .interest(new BigDecimal("28329.30"))
                .nonEligibleDividends(new BigDecimal("2167"))
                .foreignIncome(new BigDecimal("16028.00"))
                .foreignTaxPaid(new BigDecimal("6090.64"))
                .inflation(new BigDecimal("0.015"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                15,
                false,
                false,
                false,
                false,
                null,
                true,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false).firstChildClaims(claims().build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        var engine = PersonalTaxEngine.compareChosen(c);
        assertThat(engine.get(0).get("T1.23600")).isEqualTo("25316.02");
        assertThat(engine.get(1).get("T1.23600")).isEqualTo("25316.02");
        c = PersonalTaxEngine.asChosen(c);
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The s. 20(12) deduction to equal incomes where the OAS recovery moves with it (the re-review's MUST 2), found by
     * a search of 3,000 couples, a 65-or-older first with eligible dividends whose credit leaves Ontario little tax.
     * The first's net income before the deduction is $143,168.45, past the recovery's threshold ($110,140 in 2033:
     * 2027's published $97,801 six years at 2%, worked again 2026-12-16) and short of its end (line 23500 $5,797.20
     * with the deduction); the second's is $142,990.7928 ($42,897.24 of interest and $72,531.56 of eligible
     * dividends grossed up by 38%). Each dollar deducted takes a dollar off the income and 15 cents off the recovery
     * (ITA s. 180.2(1)), so the net income falls 85 cents: equality at $177.6572 ÷ 0.85 = $209.008471 deducted ($209.01), both
     * $142,990.79. There neither income exceeds the other's (Taxation Act, 2007 s. 20(2)), so neither includes the
     * child: each line 80 nil. With the lines written to the cent the recovery moves in steps, flat between them, so
     * equality is a step's own deduction, the gap taken one for one. The engine moved the deduction one for one for
     * four steps, fell short of equality, and halved to a millionth past it, where the second's income exceeded and
     * they took the child (line 80 $509.91 on 2026's amounts indexed).
     */
    @Test
    void deductionToEqualityPastTheOasRecovery() {
        var first = PersonalTaxCase.nothing()
                .year(2033)
                .age(71)
                .oasPension(new BigDecimal("8800"))
                .interest(new BigDecimal("47398"))
                .eligibleDividends(new BigDecimal("68924"))
                .disability(true)
                .foreignIncome(new BigDecimal("38602"))
                .foreignTaxPaid(new BigDecimal("8106.42"))
                .inflation(new BigDecimal("0.02"))
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2033)
                .age(50)
                .interest(new BigDecimal("42897.24"))
                .eligibleDividends(new BigDecimal("72531.56"))
                .inflation(new BigDecimal("0.02"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                5,
                false,
                false,
                false,
                false,
                null,
                true,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false).firstChildClaims(claims().build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        var engine = PersonalTaxEngine.compareChosen(c);
        assertThat(engine.get(0).get("T1.23500")).isEqualTo("5797.20");
        assertThat(engine.get(0).get("T1.23600")).isEqualTo("142990.79");
        assertThat(engine.get(1).get("T1.23600")).isEqualTo("142990.79");
        assertThat(engine.get(0).get("ON428.80")).isEqualTo("0.00");
        assertThat(engine.get(1).get("ON428.80")).isEqualTo("0.00");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * Survey seed 1460, rebuilt with the claims given: the second dies December 23, 2026; the survivor, unmarried
     * from then (s. 118(1)(b)(i)(A), "at any time in the year"), claims the amount for an eligible dependant for their
     * infirm, disabled parent and not the spouse amount ((b)'s opening words), with the parent's disability amount
     * (s. 118.3(2)). s. 118(4)(c) bars (d) for the parent and so Ontario's s. 9(6.1); s. 9(7.1) needs entitlement under
     * (b) and (e), (e)'s case met though its amount is nil ((d)'s less than (b)'s), so ON428 58185 is F.1 less G.1, s.
     * 9(4)'s credit for the parent.
     */
    @Test
    void survivorsEligibleDependantForAnInfirmParentAfterADecemberDeath() {
        var first = PersonalTaxCase.nothing()
                .year(2026)
                .age(56)
                .employmentIncome(new BigDecimal("80000.00"))
                .claimsSpouseAmount(false)
                .claimsProvincialSpouseAmount(true)
                .firstAdultClaims(PersonalTaxCase.DependantClaims.builder()
                        .claimantIds(List.of(PersonalTaxCase.Claimant.FIRST))
                        .eligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2026)
                .age(55)
                .employmentIncome(new BigDecimal("30000.00"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                true,
                new BigDecimal("7634.48"),
                null,
                false,
                false,
                true,
                false,
                LocalDate.parse("2026-12-23"),
                false,
                true,
                null,
                false,
                null,
                null);
        c = given(c, f -> f, s -> s.claimsProvincialSpouseAmount(false));
        var model = PersonalTaxModel.compare(c.firstReturn());
        // (b): $16,452 + $2,740 - $7,634.48; (d) barred; F.1 $6,122 less G.1, $11,029 + $1,103 - $7,634.48.
        assertThat(model.get("T1.30400")).isEqualTo("11557.52");
        assertThat(model.get("T1.30450")).isEqualTo("0.00");
        assertThat(model.get("T1.31800")).isEqualTo("10341.00");
        assertThat(model.get("ON428.58185")).isEqualTo("1624.48");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Survey seed 1416, rebuilt with the claims given: both die in 2027, the second June 4, the first June 11.
     * The first, unmarried from June 4, claims (b) for their child, not the spouse amount; entitled to (a) for their
     * infirm spouse ((a)'s (ii) nil on the spouse's income), they have (e)'s excess of (d) for the spouse over (a)'s
     * amount beside it (s. 118(4)(a) limits (a) and (b) only).
     */
    @Test
    void caregiverExcessForTheSpouseBesideTheChildsEligibleDependant() {
        var first = PersonalTaxCase.nothing()
                .year(2027)
                .age(26)
                .employmentIncome(new BigDecimal("40000.00"))
                .claimsSpouseAmount(false)
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .eligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2027)
                .age(33)
                .employmentIncome(new BigDecimal("18000.00"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                true,
                null,
                5,
                false,
                true,
                false,
                false,
                LocalDate.parse("2027-06-04"),
                false,
                true,
                null,
                false,
                null,
                LocalDate.parse("2027-06-11"));
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var model = PersonalTaxModel.compare(c.firstReturn());
        assertThat(model.get("T1.30300")).isEqualTo("0.00");
        assertThat(model.get("T1.30400")).isEqualTo("16879.00");
        assertThat(model.get("T1.30425")).isEqualTo("7310.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Survey seed 187, rebuilt with the claims given: married February 14, 2026, an infirm child of 3. (b.1)(i)
     * fails (the two kept separate homes before the union), and the second could deduct (b) for the child but for
     * (4)(a), "the same domestic establishment" and the child's income ((ii)(B), unmarried before the union), so claims
     * (b.1) (one, s. 118(4)(b.1)), the credit transferred to the first through s. 118.8 B.
     */
    @Test
    void childCaregiverAmountInTheUnionYear() {
        var first = PersonalTaxCase.nothing()
                .year(2026)
                .age(40)
                .employmentIncome(new BigDecimal("90000.00"))
                .unionDate(LocalDate.parse("2026-02-14"))
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .caregiverClaimant(PersonalTaxCase.Claimant.SECOND)
                        .build())
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2026)
                .age(38)
                .employmentIncome(new BigDecimal("5000.00"))
                .unionDate(LocalDate.parse("2026-02-14"))
                .claimsSpouseAmount(false)
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                3,
                true,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var m2 = PersonalTaxModel.compare(c.secondReturn());
        var m1 = PersonalTaxModel.compare(c.firstReturn());
        assertThat(m2.get("T1.30500")).isEqualTo("2740.00");
        assertThat(m1.get("T1.32600")).isEqualTo("2740.00");
        // The (b.1) claim through (ii) is the second's as the one who could deduct (b) (s. 118(4)(b)'s agreement), so
        // the second, not the first, is entitled to (b) and has Ontario's s. 9(4).
        assertThat(m1.get("ON428.58160")).isEqualTo("0.00");
        assertThat(m2.get("ON428.58160")).isEqualTo("11029.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Married February 14, 2026, a child of 3 both kept a home for before the union, the dependant's claims given with
     * (b) claimed by nobody, the first supporting the second and claiming the spouse amount. Both are entitled to (b)
     * for the child (each unmarried at some time in the year), so neither is without agreement (s. 118(4)(b)). The
     * first claiming (a), nil on the second's $60,000 ((a)(ii)), costs nothing and, by (b)'s opening words, leaves the
     * second the one entitled: Ontario's s. 9(4) on the second's ON428, line 58160 $11,029 (the 2026 amount, the child
     * without income).
     */
    @Test
    void spouseAmountAtNilLeavesTheOtherEntitledInTheUnionYear() {
        var first = PersonalTaxCase.nothing()
                .year(2026)
                .age(40)
                .employmentIncome(new BigDecimal("90000.00"))
                .unionDate(LocalDate.parse("2026-02-14"))
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder().build())
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2026)
                .age(38)
                .employmentIncome(new BigDecimal("60000.00"))
                .unionDate(LocalDate.parse("2026-02-14"))
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                true,
                null,
                3,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var m1 = PersonalTaxModel.compare(c.firstReturn());
        var m2 = PersonalTaxModel.compare(c.secondReturn());
        assertThat(m1.get("T1.30300")).isEqualTo("0.00");
        assertThat(m1.get("ON428.58160")).isEqualTo("0.00");
        assertThat(m2.get("ON428.58160")).isEqualTo("11029.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Survey seed 1345, rebuilt with the claims given: the first dies November 12, 2026. The survivor, entitled
     * from then to (b) for their child (s. 118(1)(b)(i)(A)), claims it nowhere federally, their tax nil, but Ontario's
     * s. 9(4) asks only that they be "entitled to a deduction under paragraph 118 (1) (b)": ON428 58160.
     */
    @Test
    void ontarioEligibleDependantOnTheEntitlementAlone() {
        var first = PersonalTaxCase.nothing()
                .year(2026)
                .age(60)
                .employmentIncome(new BigDecimal("70000.00"))
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder().build())
                .build();
        var second = PersonalTaxCase.nothing()
                .year(2026)
                .age(58)
                .employmentIncome(new BigDecimal("12000.00"))
                .claimsSpouseAmount(false)
                .build();
        var c = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                10,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-11-12"),
                true,
                true,
                null,
                false,
                null,
                null);
        c = given(
                c,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var m2 = PersonalTaxModel.compare(c.secondReturn());
        assertThat(m2.get("T1.30400")).isEqualTo("0.00");
        assertThat(m2.get("ON428.58160")).isEqualTo("11029.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    private static final PersonalTaxCase.Claimant FIRST = PersonalTaxCase.Claimant.FIRST;

    private static final PersonalTaxCase.Claimant SECOND = PersonalTaxCase.Claimant.SECOND;

    /** The couple with each one's elections given, as the example's text works them. */
    private static CoupleCase given(
            CoupleCase c,
            UnaryOperator<PersonalTaxCase.PersonalTaxCaseBuilder> first,
            UnaryOperator<PersonalTaxCase.PersonalTaxCaseBuilder> second) {
        return c.withPeople(
                first.apply(c.first().toBuilder()).build(),
                second.apply(c.second().toBuilder()).build());
    }

    private static PersonalTaxCase.DependantClaims.DependantClaimsBuilder claims() {
        return PersonalTaxCase.DependantClaims.builder();
    }

    /** A final return's s. 118.93 claims: s. 118.3's own and a dependant's, s. 118.2's, and Ontario's the same. */
    private static PersonalTaxCase.SeparateReturnClaims finalReturnClaims(
            String disability,
            String dependantDisability,
            String medical,
            String ontarioDisability,
            String ontarioDependantDisability,
            String ontarioMedical) {
        return PersonalTaxCase.SeparateReturnClaims.builder()
                .disabilityAmount(new BigDecimal(disability))
                .disabilityAmountTransferredFromDependant(new BigDecimal(dependantDisability))
                .allowableMedicalExpenses(new BigDecimal(medical))
                .ontarioDisabilityAmount(new BigDecimal(ontarioDisability))
                .ontarioDependantDisabilityAmount(new BigDecimal(ontarioDependantDisability))
                .ontarioMedicalExpenses(new BigDecimal(ontarioMedical))
                .build();
    }

    /** The separate return of rights or things' the same, with s. 118(10)'s amount and the gifts it claims. */
    private static PersonalTaxCase.SeparateReturnClaims separateReturnClaims(
            String disability,
            String dependantDisability,
            String medical,
            String canadaEmployment,
            String gifts,
            String ontarioDisability,
            String ontarioDependantDisability,
            String ontarioMedical) {
        return PersonalTaxCase.SeparateReturnClaims.builder()
                .disabilityAmount(new BigDecimal(disability))
                .disabilityAmountTransferredFromDependant(new BigDecimal(dependantDisability))
                .allowableMedicalExpenses(new BigDecimal(medical))
                .canadaEmploymentAmount(new BigDecimal(canadaEmployment))
                .giftsClaimed(new BigDecimal(gifts))
                .ontarioDisabilityAmount(new BigDecimal(ontarioDisability))
                .ontarioDependantDisabilityAmount(new BigDecimal(ontarioDependantDisability))
                .ontarioMedicalExpenses(new BigDecimal(ontarioMedical))
                .build();
    }
}
