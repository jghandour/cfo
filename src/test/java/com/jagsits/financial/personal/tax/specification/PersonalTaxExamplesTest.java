package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.personal.CareCreditModel;
import com.jagsits.financial.common.specification.personal.MinimumTaxModel;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxEngine;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Single years a comparison found, each fixed where the model and the engine once differed. */
class PersonalTaxExamplesTest implements WithAssertions {

    /**
     * Foreign interest whose tax the year's credits don't take, Ontario's credit bound by its share of a small tax: the
     * s. 20(12) deduction by the owner's rule closes about half its gap a round
     * (FOREIGN_TAX_DEDUCTION_STOPS_SHORT_OF_ITS_LIMIT).
     * Worked by hand on the Act's exact figures, the written lines asserted as the form rounds them.
     */
    @Test
    void foreignTaxDeductionAtItsLimit() {
        var c = PersonalTaxCase.nothing()
                .age(41)
                .interest(new BigDecimal("20044.87"))
                .eligibleDividends(new BigDecimal("89718.12"))
                .nonEligibleDividends(new BigDecimal("37809.58"))
                .rrspDeduction(new BigDecimal("26522.27"))
                .disability(true)
                .secondChildAge(2)
                .secondChildClaims(eligibleDependant())
                .claimsProvincialSpouseAmount(false)
                .foreignIncome(new BigDecimal("12828.71"))
                .foreignTaxPaid(new BigDecimal("3078.89"))
                .inflation(new BigDecimal("0.028"))
                .build();
        var model = PersonalTaxModel.compare(PersonalTaxEngine.asChosen(c));
        // The limit: 1,924.31 of non-business-income tax, the deduction the least cent the credits as written cover
        // (s. 20(12) "any amount that the taxpayer claims", the return as filed). At 72.83 deducted, 1,831.71
        // federally and Ontario's 19.76 (19.77 only unrounded) leave a cent; from 72.84 they are 1,831.70 and 19.72,
        // 1,851.42, so 1,924.31 - d is covered from 72.89: line 23600 159,587.16.
        assertThat(model.get("T1.23600")).isEqualTo("159587.16");
        assertThat(model.get("T1.40500")).isEqualTo("1831.70");
        assertThat(model.get("ON428.82")).isEqualTo("19.72");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * s. 120.4(3)'s B in s. 126(7)'s base: a specified individual (any adult resident, s. 120.4(1)) with $9,000 of pay,
     * $16,000 of foreign interest with $1,000 of tax withheld (none deducted under s. 20(12)), $1,000 of split eligible
     * dividends ($1,380 grossed up) and $1,200 of Canada workers benefit advances (RC210 box 10). Worked by hand: the
     * benefit is $1,620 (27% of the $6,000 of working income past $3,000, under the 2026 maximum), so s. 117(2.1) adds
     * $1,200, its (b), and B is the same. s. 126(7)'s A, without that addition (Subdivision C): the regular tax
     * $3,500.00 less $2,513.42 of credits, $986.58, and the tax on split income $455.40 (33% of $1,380), $1,441.98; s.
     * 120.4(3)'s floor in it, D nil before ss. 121 and 126, (A + B) − C is $455.40 + $1,200 = $1,655.40, which binds.
     * s. 126(1)(b): $1,655.40 × $16,000 / $26,380 = $1,004.03 (without B, $1,441.98's $874.59), so line 40500 is the
     * tax left, $986.58, line 41700 $248.13, line 42000 with line 41500's $1,200.00 $1,448.13, and Ontario's credit (s.
     * 21(2)), the $1,000 less the federal $1,000 deductible, nil (without B, $125.41).
     */
    @Test
    void workersBenefitAdvancesInTheForeignTaxBase() {
        var c = PersonalTaxCase.nothing()
                .employmentIncome(new BigDecimal("9000"))
                .interest(new BigDecimal("16000"))
                .foreignIncome(new BigDecimal("16000"))
                .foreignTaxPaid(new BigDecimal("1000"))
                .foreignTaxDeducted(BigDecimal.ZERO)
                .splitEligibleDividends(new BigDecimal("1000"))
                .basicAdvancedWorkersBenefit(new BigDecimal("1200"))
                .build();
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get("T1.45300")).isEqualTo("1620.00");
        assertThat(engine.get("T1.41500")).isEqualTo("1200.00");
        assertThat(engine.get("T1.35000")).isEqualTo("2513.42");
        assertThat(engine.get("T1.40424")).isEqualTo("455.40");
        assertThat(engine.get("T1.40500")).isEqualTo("986.58");
        assertThat(engine.get("T1.41700")).isEqualTo("248.13");
        assertThat(engine.get("T1.42000")).isEqualTo("1448.13");
        assertThat(engine.get("ON428.82")).isEqualTo("0.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * s. 120.4(3)'s B where the s. 20(12) deduction is the electing engine's (CREDIT_FIRST, no claim given) and the
     * benefit is in its phase-out, below the advances: $14,000 of pay, $14,000 of foreign interest with $2,100 of tax
     * withheld (15%), $1,000 of split eligible dividends ($1,380) and $1,650 of advances (RC210 box 10). A larger B
     * covers more foreign tax, so less is deducted, net income rises and the benefit, so B, falls: the year is filed
     * until B is the benefit its own return gives. Worked by hand at that point: the deduction $740.11, net income
     * $27,259.89, the benefit's adjusted net income $28,639.89 (the split income in it), the benefit $1,665 − 15% of
     * $1,247.89 = $1,477.82, under the advances, so B. s. 126(7)'s A: $3,816.38 − $2,513.42 + $455.40 = $1,758.36,
     * the floor (A + B) − C $455.40 + $1,477.82 = $1,933.22 binding; s. 126(1)(b): $1,933.22 × $13,259.89 / $28,639.89
     * = $895.06, line 40500 (the tax left $1,302.96); Ontario's credit the $1,359.89 left less it, $464.83; the
     * credits together $1,359.89, so the deduction $2,100 − $1,359.89 = $740.11, the round's own. Without the advances
     * the deduction is $834.22, the benefit $1,491.93 and line 40500 $804.91.
     */
    @Test
    void workersBenefitAdvancesInTheForeignTaxBaseWithTheDeductionChosen() {
        var c = PersonalTaxCase.nothing()
                .employmentIncome(new BigDecimal("14000"))
                .interest(new BigDecimal("14000"))
                .foreignIncome(new BigDecimal("14000"))
                .foreignTaxPaid(new BigDecimal("2100"))
                .splitEligibleDividends(new BigDecimal("1000"))
                .basicAdvancedWorkersBenefit(new BigDecimal("1650"))
                .build();
        assertThat(PersonalTaxEngine.asChosen(c).foreignTaxDeducted()).isEqualByComparingTo("740.11");
        var engine = PersonalTaxEngine.compareChosen(c);
        assertThat(engine.get("T1.23600")).isEqualTo("27259.89");
        assertThat(engine.get("T1.45300")).isEqualTo("1477.82");
        assertThat(engine.get("T1.41500")).isEqualTo("1477.82");
        assertThat(engine.get("T1.40500")).isEqualTo("895.06");
        assertThat(engine.get("ON428.82")).isEqualTo("464.83");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * The s. 20(12) deduction where Ontario's credit, as the return filed takes it, covers none of the foreign tax the
     * deduction leaves. $41,980 of foreign interest with $6,297 withheld (15%), $30,031 of eligible dividends and
     * $65,494 of federal tuition carried forward: the federal tax is nil after the $6,224.61 dividend tax credit at
     * every deduction, so line 40500 is nil, while s. 126(1)(b) on the tax otherwise payable (before that credit) is
     * positive. Ontario's credit is A = C − D (Taxation Act, 2007 s. 21(2)), C the $6,297 less the deduction and D the
     * federal deductible amount, the lesser of that C and (b): what it leaves the province is C − (b) at most, short
     * of C, at every deduction short of the whole $6,297, so all of it is deducted and Ontario's credit is nil. The
     * engine, measuring Ontario's credit with D on the whole $6,297, stopped at $4,812.70, where its credit was $75.06
     * and $1,409.24 of the foreign tax was neither credited nor deducted.
     */
    @Test
    void foreignTaxDeductionWhereOntariosCreditAsFiledCoversNone() {
        var c = PersonalTaxCase.nothing()
                .age(41)
                .interest(new BigDecimal("56201"))
                .eligibleDividends(new BigDecimal("30031"))
                .tuitionCarriedForward(new BigDecimal("65494"))
                .claimsProvincialSpouseAmount(false)
                .foreignIncome(new BigDecimal("41980"))
                .foreignTaxPaid(new BigDecimal("6297.00"))
                .build();
        var chosen = PersonalTaxEngine.asChosen(c);
        assertThat(chosen.foreignTaxDeducted()).isEqualByComparingTo("6297.00");
        var model = PersonalTaxModel.compare(chosen);
        assertThat(model.get("T1.40425")).isEqualTo("6224.61");
        assertThat(model.get("T1.40500")).isEqualTo("0.00");
        assertThat(model.get("ON428.82")).isEqualTo("0.00");
        // A cent less leaves the cent uncovered: Ontario's credit is still nil.
        var short1 = PersonalTaxModel.compare(
                chosen.toBuilder().foreignTaxDeducted(new BigDecimal("6296.99")).build());
        assertThat(short1.get("T1.40500")).isEqualTo("0.00");
        assertThat(short1.get("ON428.82")).isEqualTo("0.00");
        assertThat(PersonalTaxComparisonTest.differences(chosen)).isEmpty();
    }

    /**
     * ITA s. 126(1)(b)(i) nets a foreign property qualifying loss against state-taxed U.S. social security (s.
     * 126(6)(c)) before flooring at zero, while s. 127.54(1)'s special foreign tax credit excludes U.S. social security
     * state tax. Here $1,000 foreign interest minus $3,000 foreign carrying charges leaves a -$2,000 foreign property
     * loss; $10,000 U.S. social security taxed by a state ($8,500 after 15% treaty exemption) nets with -$2,000 to
     * $6,500 qualifying foreign income (not $8,500).
     */
    @Test
    void foreignPropertyLossNetsAgainstUsSocialSecurityQualifyingIncome() {
        var c = PersonalTaxCase.nothing()
                .age(65)
                .interest(new BigDecimal("1000"))
                .foreignIncome(new BigDecimal("1000"))
                .foreignTaxPaid(new BigDecimal("150"))
                .foreignTaxDeducted(BigDecimal.ZERO)
                .carryingCharges(new BigDecimal("3000"))
                .foreignCarryingCharges(new BigDecimal("3000"))
                .usSocialSecurityBenefits(new BigDecimal("10000"))
                .usSocialSecurityBenefitsStateTaxed(new BigDecimal("10000"))
                .usSocialSecurityStateTaxPaid(new BigDecimal("1000"))
                .employmentIncome(new BigDecimal("40000"))
                .build();
        assertThat(PersonalTaxModel.qualifyingIncome(c)).isEqualByComparingTo("6500.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * ITA s. 111(8) "non-capital loss" subtracts s. 3(c) (income less Subdivision e deductions, including s. 60(w) OAS
     * recovery tax). With $120,000 split eligible dividends ($165,600 grossed up — stays in s. 180.2(1) adjusted income
     * for OAS recovery, deducted under s. 20(1)(ww) outside s. 3(a)), $10,000 OAS pension, and a $20,000 rental loss:
     * OAS recovery is 15% of ($155,600 − $95,323) capped at $10,000 = $9,041.55; s. 3(c) = max(0, $10,000 − $9,041.55)
     * = $958.45; non-capital loss = $20,000 − $958.45 = $19,041.55 (without s. 60(w), only $10,000).
     */
    @Test
    void oasRecoveryDeductionEntersSubdivisionEForNonCapitalLoss() {
        var c = PersonalTaxCase.nothing()
                .age(65)
                .oasPension(new BigDecimal("10000"))
                .splitEligibleDividends(new BigDecimal("120000"))
                .rentalIncome(new BigDecimal("-20000"))
                .build();
        var model = PersonalTaxModel.compare(c);
        assertThat(model.get("T1.23500")).isEqualTo("9041.55");
        assertThat(model.get(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD))
                .isEqualTo("19041.55");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Worked by hand from the Taxation Act, 2007: s. 9(6.1)'s A × ($21,195 − E.1), E.1 the greater of the dependant's
     * income and $16,401, each amount indexed on its own (s. 23(1) para. 2.1) from 2027's before rounding ($27,634.80
     * and $21,384.21, s. 23(2) A). In 2028 at 1.2%: $27,966.42 and $21,640.82, $27,966 and $21,641, so an infirm adult
     * dependant with no income gives $6,325 (line 58185; the spouse's income over the spouse amount), where indexing
     * the maximum, $6,250.59, instead gives $6,325.60, $6,326. The model's; the engine's is held to it by
     * PersonalTaxComparisonTest, whose couples carry the infirm parent this one-person case can't give the engine.
     */
    @Test
    void ontarioCaregiverBaseAndFloorIndexedEachOnItsOwn() {
        var c = PersonalTaxCase.nothing()
                .year(2028)
                .age(50)
                .employmentIncome(new BigDecimal("80000"))
                .spouseNetIncome(new BigDecimal("50000"))
                .adultDependantIncome(BigDecimal.ZERO)
                .adultDependantDisabled(true)
                .firstAdultClaims(PersonalTaxCase.DependantClaims.builder()
                        .caregiverClaimant(PersonalTaxCase.Claimant.FIRST)
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .claimsProvincialSpouseAmount(false)
                .inflation(new BigDecimal("0.012"))
                .build();
        assertThat(PersonalTaxModel.compare(c).get("ON428.58185")).isEqualTo("6325.00");
    }

    /**
     * The disability amount for a person under 18 at the end of the year (s. 118.3(1) C(a); Taxation Act, 2007 s.
     * 9(12) M), found at seed 2445 of the carry-back survey, where the model had taken C nil. Worked by hand from
     * the 2025 Federal Worksheet's line 31600 and Worksheet ON428's line 58440 (forms/t1-federal-worksheet-2025.txt,
     * forms/on428-worksheet-2025.txt), a 17-year-old with $5,000 of their own medical expenses paid for their care or
     * supervision:
     *
     * <ul>
     *   <li>federally, base $10,138 (line 1), maximum supplement $5,914 (line 2), the care $5,000 (line 3) less the
     *       threshold $3,464 (line 4, CRA's indexation page) $1,536 (line 5), $4,378 (line 6), line 31600 $14,516;
     *   <li>Ontario's, base $10,298, maximum $6,007 (the worksheet's $16,305 less the base), the threshold $2,451 indexed
     *       as the $4,185 is (s. 23(2), 6,007 / 4,185 of it), $3,518, so $1,482 over it, $4,525, line 58440 $14,823.
     * </ul>
     *
     * With no care the lines are the worksheets' maxima, $16,052 and $16,305.
     */
    @Test
    void disabilityAmountUnder18() {
        var c = PersonalTaxCase.nothing()
                .year(2025)
                .age(17)
                .employmentIncome(new BigDecimal("12000"))
                .disability(true)
                .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("6000"),
                        PersonalTaxCase.MedicalExpenseKind.OTHER,
                        new BigDecimal("5000"))))
                .build();
        var model = PersonalTaxModel.compare(c);
        assertThat(model.get("T1.31600")).isEqualTo("14516.00");
        assertThat(model.get("ON428.58440")).isEqualTo("14823.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
        var noCare = c.toBuilder().ownMedicalExpenses(List.of()).build();
        var maxima = PersonalTaxModel.compare(noCare);
        assertThat(maxima.get("T1.31600")).isEqualTo("16052.00");
        assertThat(maxima.get("ON428.58440")).isEqualTo("16305.00");
        assertThat(PersonalTaxComparisonTest.differences(noCare)).isEmpty();
    }

    /**
     * ITA s. 127.52(1)(d.1): 30% inclusion on capital gains from gifts of publicly listed securities applies to 2024
     * and later taxation years (0% before 2024), netted against current-year regular capital losses under s. 3(b) and
     * rounded once to the cent half-up at T691 line 93.
     */
    @Test
    void giftedSecuritiesPre2024Vs2024PlusAndHalfCentLossNetting() {
        var pre2024 = PersonalTaxCase.nothing()
                .year(2023)
                .age(50)
                .interest(new BigDecimal("100000"))
                .giftedSecuritiesCapitalGains(new BigDecimal("500000"))
                .build();
        var from2024 = pre2024.toBuilder().year(2024).build();
        assertThat(MinimumTaxModel.adjustedTaxableIncome(pre2024)).isEqualByComparingTo(new BigDecimal("100000.00"));
        assertThat(MinimumTaxModel.adjustedTaxableIncome(from2024)).isEqualByComparingTo(new BigDecimal("250000.00"));

        var nettedHalfCent = PersonalTaxCase.nothing()
                .year(2026)
                .age(50)
                .interest(new BigDecimal("260000"))
                .capitalGains(new BigDecimal("-10000"))
                .giftedSecuritiesCapitalGains(new BigDecimal("50000.05"))
                .ownGifts(new BigDecimal("200000"))
                .giftsClaim(new BigDecimal("195000"))
                .build();
        assertThat(PersonalTaxModel.taxableCapitalGains(nettedHalfCent)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(MinimumTaxModel.adjustedTaxableIncome(nettedHalfCent))
                .isEqualByComparingTo(new BigDecimal("265000.02"));
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(nettedHalfCent)))
                .isEmpty();
    }

    /**
     * A written line at exactly half a cent: the credits' amounts are whole dollars but the CPP contributions'
     * $2,000.25, so line 33800 (14% of them) is exactly half a cent past the cent below, and the model and the engine
     * both write it half up (docs/model/conventions.md).
     */
    @Test
    void aLineAtHalfACentRoundsUp() {
        var c = PersonalTaxCase.nothing()
                .age(41)
                .employmentIncome(new BigDecimal("60000"))
                .baseCppContributions(new BigDecimal("2000.25"))
                .build();
        // 14% of whole dollars is whole cents, of $0.25 $0.035: the line is exactly half a cent past a cent.
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Gifts claimed down to s. 120.4(3)'s floor in a year of the top-up credit: the gifts' own top-up (on their credit
     * up to $200 of gifts) takes part of the room, so a credit of 160.05 brings the tax to the floor, $6,673.82 (T1206
     * line 22); the engine once claimed more (on 2026's amounts, 93.46 against 91.47, when projected years started
     * from the rounded amounts), which saved nothing federally and only spent the carry-forward.
     * The claim is given: $655.33, whose credit ($28 and 29% of $455.33) is that 160.05; Ontario's (s. 9(21)), 5.05%
     * of $200 and 11.16% of $455.33, $60.91.
     */
    @Test
    void giftsClaimedWithTheirTopUp() {
        var c = PersonalTaxCase.nothing()
                .year(2028)
                .age(71)
                .disability(true)
                .pensionIncome(new BigDecimal("60953.00"))
                .oasPension(new BigDecimal("6154.01"))
                .otherIncome(new BigDecimal("8244.00"))
                .nonCapitalLosses(Map.of(2020, new BigDecimal("49114.55")))
                .netCapitalLosses(Map.of(2024, new BigDecimal("8124.00")))
                .interest(new BigDecimal("34459.81"))
                .nonEligibleDividends(new BigDecimal("58699.24"))
                .splitNonEligibleDividends(new BigDecimal("29782.34"))
                .rrspDeduction(new BigDecimal("31749.13"))
                .childAge(15)
                .firstChildClaims(eligibleDependant())
                .claimsProvincialSpouseAmount(false)
                .donations(new BigDecimal("16879.00"))
                .giftsClaim(new BigDecimal("655.33"))
                .tuitionCarriedForward(new BigDecimal("21286.00"))
                .adoptionReimbursements(new BigDecimal("5321.00"))
                .inflation(new BigDecimal("0.034"))
                .build();
        var model = PersonalTaxModel.compare(c);
        assertThat(model.get("T1.34900")).isEqualTo("160.05");
        assertThat(model.get("T1.42000")).isEqualTo("6673.82");
        assertThat(model.get("T1206.22")).isEqualTo("6673.82");
        assertThat(model.get("ON428.58969")).isEqualTo("60.91");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Taxation Act, 2007 s. 9(20)'s dollar amount indexed from 2009's $2,010 before rounding (s. 23(2) A), not from
     * a published year's rounded amount (found at seed 3823951936897395152, then from 2026's $2,940; since 2027's was
     * published, from its $3,001): a 2030 return at 4.2% a year, 3% of its income past the dollar amount, so line
     * 58769 is $6,128.43 less $3,396. Federally, ITA s. 118.2(1) C's $1,813 likewise (s. 117.1(1)(a)): 2027's
     * $2,965.64 three years at 1.042 is $3,355.22, $3,355, so line 33200 is $6,128.43 less $3,355; from the rounded
     * $2,966, $3,355.63, $3,356.
     */
    @Test
    void ontarioMedicalThresholdIndexedUnrounded() {
        var c = PersonalTaxCase.nothing()
                .year(2030)
                .age(72)
                .employmentIncome(new BigDecimal("200348.17"))
                .medicalExpenses(new BigDecimal("6128.43"))
                .inflation(new BigDecimal("0.042"))
                .build();
        // 2027's $3,001.41 (unrounded) three years at 1.042 is $3,395.70, so $3,396; from $3,001, $3,395.23, $3,395.
        assertThat(PersonalTaxModel.compare(c).get("ON428.58769")).isEqualTo("2732.43");
        assertThat(PersonalTaxModel.compare(c).get("T1.33200")).isEqualTo("2773.43");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Found at seed 8003323150291097596 at 20,000 cases: a 2027 final return (84, disabled, died October 7, $4,196
     * owed, elected onto the separate return of rights or things) with $8,719.56 of foreign tax on $41,521.72. The s.
     * 118.3 split is the legal representative's (s. 118.3 "may be deducted", s. 118.93), by the least tax, and the s.
     * 20(12) deduction is what the s. 126(1) credits leave (the owner's rule), so the claim and the deduction move
     * together. Worked by hand, Ontario's s. 21(2) D read as the amount deductible under s. 126(1), positive on the tax
     * otherwise payable before the dividend tax credit, so D takes what the deduction leaves wherever (b) reaches it
     * and Ontario's credit leaves some of it uncovered at every deduction short of the whole $6,228.26 s. 20(11)
     * leaves: with the disability amount on the separate return, $4,727.47 is deducted under s. 20(12) (the federal
     * credit $1,500.79), Ontario's credit nil, Ontario's tax and premium $3,977.53. All of the disability amount on the
     * final return costs $678.38 less: the whole $6,228.26 is deducted, net income $124,485.49 (the lines to the cent),
     * Ontario's credit nil and its tax and premium $3,299.15, the model agreeing on the deduction (2027's published
     * amounts, $10,610 and Ontario's $10,714, 2026-12-16; first worked on 2026's indexed). The separate return's tax on $4,196 is nil either way (its basic
     * personal amount). The model takes the s. 20(12) deduction as given, so its agreement doesn't check the placement.
     * Given so: the separate return elected, all the disability amount on the final return.
     */
    @Test
    void disabilityAmountAndTheForeignTaxDeductionOnTheFinalReturn() {
        var c = PersonalTaxCase.nothing()
                .year(2027)
                .age(84)
                .pensionIncome(new BigDecimal("9173.00"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("12549.94")))
                .interest(new BigDecimal("49430.63"))
                .nonEligibleDividends(new BigDecimal("84753.76"))
                .capitalGains(new BigDecimal("-35606.33"))
                .rrspDeduction(new BigDecimal("22865.40"))
                .disability(true)
                .childAge(15)
                .childInfirm(true)
                .firstChildClaims(onBothReturns().toBuilder()
                        .caregiverClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .claimsProvincialSpouseAmount(false)
                .rightsOrThingsClaimsSpouseAmount(false)
                .rightsOrThingsClaimsProvincialSpouseAmount(false)
                .secondChildNetIncome(new BigDecimal("11193.21"))
                .foreignIncome(new BigDecimal("41521.72"))
                .foreignTaxPaid(new BigDecimal("8719.56"))
                .finalReturn(true)
                .employmentOwedAtDeath(new BigDecimal("4196.00"))
                .dateOfDeath(LocalDate.parse("2027-10-07"))
                .inflation(new BigDecimal("0.031"))
                .electsRightsOrThings(true)
                .finalReturnClaims(finalReturnClaims("10610", "0", "10714", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0"))
                .build();
        var engine = PersonalTaxEngine.compareChosen(c);
        assertThat(engine.get("T1.31600")).isEqualTo("10610.00");
        assertThat(engine.get("T1.23600")).isEqualTo("124485.49");
        assertThat(engine.get("ON428.82")).isEqualTo("0.00");
        assertThat(engine.get("ON428.90")).isEqualTo("3299.15");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * Found at seed 2325968961738556353 at 20,000 cases, shrunk: a 2027 return with $20,000 of split eligible dividends
     * (their tax on ON428 line 61510 the floor, s. 12.1(4)), $13,000 of gifts claimed to bring the federal tax to nil
     * (s. 118.1(1), the owner's rule), and $900 of foreign tax on $13,000 of the $30,000 of interest. Line 40500 is nil
     * at every deduction, the dividend tax credit taking what the gifts leave, while s. 126(1)(b) on the tax otherwise
     * payable (before that credit) is positive: Ontario's D (Taxation Act, 2007 s. 21(2)), the federal deductible
     * amount, is the lesser of what the deduction leaves and (b), so C − D falls short of what's left at every
     * deduction short of the whole $900, all of it deducted: net income $29,100, Ontario's credit nil. Once found with
     * D read as the federal credit deducted, nil, where $763.22 left Ontario's credit the $136.78 to take; then with D
     * read on the whole $900 while the deduction leaves less, where the same $763.22 stood by chance.
     * The claim is given: $6,003.23 (on 2027's published amounts, 2026-12-16; $6,124.78 on 2026's indexed).
     */
    @Test
    void foreignTaxDeductionWhereTheRoomRisesWithIt() {
        var c = PersonalTaxCase.nothing()
                .year(2027)
                .age(63)
                .interest(new BigDecimal("30000"))
                .donations(new BigDecimal("13000"))
                .giftsClaim(new BigDecimal("6003.23"))
                .foreignIncome(new BigDecimal("13000"))
                .foreignTaxPaid(new BigDecimal("900"))
                .splitEligibleDividends(new BigDecimal("20000"))
                .inflation(new BigDecimal("0.019"))
                .build();
        var engine = PersonalTaxEngine.compareChosen(c);
        assertThat(engine.get("T1.23600")).isEqualTo("29100.00");
        assertThat(engine.get("T1.40500")).isEqualTo("0.00");
        assertThat(engine.get("ON428.82")).isEqualTo("0.00");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * Found at seed -6735809439081852527 at 20,000 cases (older than the batch): a 2028
     * return with $416.91 of gifts, claimed to bring the tax to nil (s. 118.1(1), the owner's rule), the rest carried
     * forward. Worked by hand on 2027's published amounts indexed a year (2026-12-16, the interest $300 less than the
     * seed's so the claim stays within the first $200; first worked on 2026's indexed two years): the tax ($8,936.09,
     * line 40400) less the other credits ($8,893.09, line 33800) leaves $43.00, and the top-up
     * (s. 118(11): D, 1/14, on the credits past B x C, here already all of them, F the gifts' credit up to $200's)
     * $14.95 without the gifts; a gifts' credit g within the first $200 at 14% adds D x g to it, so g x 15/14 =
     * $28.05, g $26.18 (line 34900, $187.00 of gifts) and the top-up $16.82, the tax nil, the engine's. The model took
     * the top-up on the whole $28 of the first $200, so claimed less and left tax; the minimum tax's T691 line 99
     * (the credit's 80%) and Ontario's s. 9(21) credit (line 58969) follow the claim.
     * The engine's default on its own (no claim given: what the federal tax can use), as a fixed figure; then the
     * claim given, $186.97 (the least cent whose written credit is $26.18), compared with the model.
     */
    @Test
    void giftsCreditUnderTheFirst200AndTheTopUp() {
        var c = PersonalTaxCase.nothing()
                .year(2028)
                .age(91)
                .cppBenefits(new BigDecimal("8413.00"))
                .otherIncome(new BigDecimal("4189.33"))
                .rentalIncome(new BigDecimal("21084.45"))
                .interest(new BigDecimal("37366.00"))
                .capitalGains(new BigDecimal("-12653.16"))
                .rrspDeduction(new BigDecimal("7795.30"))
                .childAge(0)
                .childNetIncome(new BigDecimal("9754.37"))
                .childRelationship(PersonalTaxCase.Relationship.GRANDCHILD)
                .firstChildClaims(eligibleDependant())
                .claimsProvincialSpouseAmount(false)
                .secondChildNetIncome(new BigDecimal("5170.00"))
                .donations(new BigDecimal("416.91"))
                .tuitionFees(new BigDecimal("11755.55"))
                .tuitionCarriedForward(new BigDecimal("15830.74"))
                .ontarioTuitionCarriedForward(new BigDecimal("23511.11"))
                .tuitionDesignated(new BigDecimal("4702.22"))
                .tuitionFromChild(new BigDecimal("3166.14"))
                .inflation(new BigDecimal("0.033"))
                .build();
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get("T1.34900")).isEqualTo("26.18");
        assertThat(engine.get("T1.42000")).isEqualTo("0.00");
        var given = c.toBuilder().giftsClaim(new BigDecimal("186.97")).build();
        assertThat(PersonalTaxEngine.compare(given).get("T1.34900")).isEqualTo("26.18");
        assertThat(PersonalTaxComparisonTest.differences(given)).isEmpty();
    }

    /**
     * s. 127.52(1): the adjusted taxable income is taxable income worked again on its assumptions, the losses of
     * para. (i) taken off the income so worked, not the regular taxable income adjusted. Worked by hand before the
     * engine ran: interest $30,000 and gains $20,000, a net capital loss of $15,000 and non-capital losses of $50,000
     * carried in. Net income $40,000 ($10,000 of taxable gains); claimed under s. 111(1)(b) $10,000 (the year's taxable
     * gains) and under s. 111(1)(a) the $30,000 left, taxable income nil. Again: the gains whole (para. (d)), income
     * $50,000; less the net capital losses claimed, $10,000 (para. (i)(ii)(A), the lesser), and half the non-capital
     * losses claimed, $15,000 (para. (i)(i)(A)): $25,000.
     */
    @Test
    void minimumTaxLossesPastNetIncome() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .age(50)
                .interest(new BigDecimal("30000.00"))
                .capitalGains(new BigDecimal("20000.00"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("15000.00")))
                .nonCapitalLosses(Map.of(2020, new BigDecimal("50000.00")))
                .build();
        assertThat(PersonalTaxModel.taxableIncome(c)).isEqualByComparingTo("0");
        assertThat(MinimumTaxModel.adjustedTaxableIncome(c)).isEqualByComparingTo("25000");
        assertThat(PersonalTaxEngine.compare(c).get("T691.Part 1 line 93")).isEqualTo("25000.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * s. 127.52(1)(d) with s. 3(d): a loss from property past the gains' taxable half leaves net income nil, and on the
     * gains whole it takes off only what they then are. Worked by hand: gains $20,000 and a rental loss of $15,000
     * (none of it the capital cost allowance or carrying charges para. (b) limits). Net income: $10,000 of taxable
     * gains less the loss, nil. Again: $20,000 less $15,000, $5,000.
     */
    @Test
    void minimumTaxPropertyLossPastTheTaxableGains() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .age(50)
                .capitalGains(new BigDecimal("20000.00"))
                .rentalIncome(new BigDecimal("-15000.00"))
                .build();
        assertThat(PersonalTaxModel.netIncome(c)).isEqualByComparingTo("0");
        assertThat(MinimumTaxModel.adjustedTaxableIncome(c)).isEqualByComparingTo("5000");
        assertThat(PersonalTaxEngine.compare(c).get("T691.Part 1 line 93")).isEqualTo("5000.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Both at once: interest $8,000, gains $30,000, a rental loss of $25,000, net capital losses of $20,000 and
     * non-capital losses of $10,000 carried in. Net income $8,000 + $15,000 - $25,000, nil; nothing claimed. Again:
     * $8,000 + $30,000 - $25,000 = $13,000; s. 111(1)(b) and (a) claimed nothing (para. (i)'s (A), nil), so $13,000.
     */
    @Test
    void minimumTaxPropertyLossAndLossesUnclaimed() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .age(50)
                .interest(new BigDecimal("8000.00"))
                .capitalGains(new BigDecimal("30000.00"))
                .rentalIncome(new BigDecimal("-25000.00"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("20000.00")))
                .nonCapitalLosses(Map.of(2020, new BigDecimal("10000.00")))
                .build();
        assertThat(MinimumTaxModel.adjustedTaxableIncome(c)).isEqualByComparingTo("13000");
        assertThat(PersonalTaxEngine.compare(c).get("T691.Part 1 line 93")).isEqualTo("13000.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The gifts a final return leaves, claimed on the separate return of rights or things (s. 70(2)(c), s. 118.93): a
     * final return whose tax the dividend tax credit and $9,096.47 of the gifts take to nil, the $903.53 left claimed
     * there, their federal credit $232.02 (14% of $200, 29% of $703.53) within s. 118.93's $262.02.
     * Given so: the separate return elected, the final return claiming $9,096.47 and the separate return the rest, with
     * its Canada employment amount's $1,501.
     */
    @Test
    void separateReturnClaimsTheGiftsLeft() {
        var c = PersonalTaxCase.nothing()
                .age(50)
                .eligibleDividends(new BigDecimal("100000"))
                .donations(new BigDecimal("10000"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("30000"))
                .giftsClaim(new BigDecimal("9096.47"))
                .electsRightsOrThings(true)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "0", "1501", "903.53", "0", "0"))
                .build();
        assertThat(PersonalTaxModel.compare(c).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("1454.56");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * Taxation Act, 2007 s. 103.0.2(3): the rate falls by 0.02 for each step "or part thereof" over each band's start,
     * a cent over a step's end already the next step's; never more income and a higher rate.
     */
    @Test
    void careRateStepsAtEachPartOfAStep() {
        assertThat(CareCreditModel.credit(BigDecimal.ONE, new BigDecimal("20000")))
                .isEqualByComparingTo("0.75");
        assertThat(CareCreditModel.credit(BigDecimal.ONE, new BigDecimal("20000.01")))
                .isEqualByComparingTo("0.73");
        assertThat(CareCreditModel.credit(BigDecimal.ONE, new BigDecimal("22500")))
                .isEqualByComparingTo("0.73");
        assertThat(CareCreditModel.credit(BigDecimal.ONE, new BigDecimal("40000")))
                .isEqualByComparingTo("0.59");
        assertThat(CareCreditModel.credit(BigDecimal.ONE, new BigDecimal("40000.01")))
                .isEqualByComparingTo("0.57");
        assertThat(CareCreditModel.credit(BigDecimal.ONE, new BigDecimal("60000")))
                .isEqualByComparingTo("0.51");
        assertThat(CareCreditModel.credit(BigDecimal.ONE, new BigDecimal("60000.01")))
                .isEqualByComparingTo("0.49");
        assertThat(CareCreditModel.credit(BigDecimal.ONE, new BigDecimal("150000")))
                .isEqualByComparingTo("0.01");
        assertThat(CareCreditModel.credit(BigDecimal.ONE, new BigDecimal("150000.01")))
                .isEqualByComparingTo("0");
    }

    /**
     * The eligible dependant amount on the separate return of rights or things too (s. 70(2)(c), s. 118(1)(b); Taxation
     * Act, 2007 s. 9(4)): a 2026 final return (51, died August 11) with $40,000 of pension and a brother of 17 with no
     * income, $40,000 owed at death. Federally $5,600 less 14% of $34,405 ($16,452, (b)'s $16,452 and the Canada
     * employment amount's $1,501), $783.30; Ontario's $2,020 less 5.05% of $24,018 ($12,989 and s. 9(4)'s $11,029),
     * $807.09, less LIFT's $500 ($875 less 5% of $7,500): $1,090.39.
     */
    @Test
    void separateReturnClaimsTheEligibleDependant() {
        var c = PersonalTaxCase.nothing()
                .age(51)
                .pensionIncome(new BigDecimal("40000"))
                .childAge(17)
                .childRelationship(PersonalTaxCase.Relationship.BROTHER_OR_SISTER)
                .firstChildClaims(onBothReturns())
                .claimsProvincialSpouseAmount(false)
                .rightsOrThingsClaimsSpouseAmount(false)
                .rightsOrThingsClaimsProvincialSpouseAmount(false)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-08-11"))
                .employmentOwedAtDeath(new BigDecimal("40000"))
                .electsRightsOrThings(true)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "0", "1501", "0", "0", "0"))
                .build();
        assertThat(PersonalTaxModel.compare(c).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("1090.39");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * s. 118(1)(b) on the separate return of rights or things where the final return's (iv) comes to nil: a 2026 final
     * return (40, died June 30) with $300,000 of interest, its basic personal amount ground down to $14,829 (s.
     * 118(1.1)), under its child's $15,000 of income, $30,000 owed at death. s. 70(2)(c) carries over the deductions
     * "to which the taxpayer was entitled ... in computing the taxpayer's ... tax payable", worked on the final
     * return's income: the separate return's basic personal amount is the same $14,829 (s. 118(1) is in neither s.
     * 118.93's list nor s. 114.2's, so in full), and (iv) on it nil (s. 257); no Canada employment amount, the final
     * return having no employment income. Federally $4,200 less 14% of $14,829, $2,123.94; Ontario's $1,515 less 5.05%
     * of $12,989 (s. 9(4) nil at the child's income), $859.06, taken to nil by LIFT's $875 (on the separate return's
     * own income, which (b) settles).
     */
    @Test
    void separateReturnClaimsTheEligibleDependantTheFinalReturnGrindsToNil() {
        var c = PersonalTaxCase.nothing()
                .age(40)
                .interest(new BigDecimal("300000"))
                .childAge(5)
                .childNetIncome(new BigDecimal("15000"))
                .firstChildClaims(onBothReturns())
                .claimsProvincialSpouseAmount(false)
                .rightsOrThingsClaimsSpouseAmount(false)
                .rightsOrThingsClaimsProvincialSpouseAmount(false)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("30000"))
                .electsRightsOrThings(true)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0"))
                .build();
        assertThat(PersonalTaxModel.compare(c).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("2123.94");
        assertThat(PersonalTaxEngine.compare(c).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("2123.94");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The disability amount the final return can't use, claimed on the separate return of rights or things (s.
     * 118.3(1), s. 118.93): a 2026 final return (50, died June 30, disability) with $10,000 of interest, its tax nil
     * with no disability amount; the separate return's federal tax $4,200 less 14% of $26,793 ($16,452 and the
     * disability amount's $10,341; no Canada employment amount, s. 70(2)(c) carrying over the taxpayer's, nil without
     * employment income on the final return), $448.98, Ontario's nil either way.
     * The engine's defaults on their own (the election and both returns' claims left open: the separate return
     * elected where it leaves less tax, the final return's least s. 118.3 claim that leaves its tax as all would, the
     * separate return the rest), as a fixed figure; then the same claims given, compared with the model.
     */
    @Test
    void separateReturnClaimsTheDisabilityAmountLeft() {
        var c = PersonalTaxCase.nothing()
                .age(50)
                .disability(true)
                .interest(new BigDecimal("10000"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("30000"))
                .build();
        assertThat(PersonalTaxEngine.compare(c).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("448.98");
        var given = c.toBuilder()
                .electsRightsOrThings(true)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("10341", "0", "0", "0", "10494", "0"))
                .build();
        assertThat(PersonalTaxModel.compare(given).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("448.98");
        assertThat(PersonalTaxEngine.compare(given).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("448.98");
        assertThat(PersonalTaxComparisonTest.differences(given)).isEmpty();
    }

    /**
     * The medical expenses shared with the separate return of rights or things (s. 118.2(1), s. 118.93): a 2026 final
     * return (50, died June 30) with $10,000 of interest and $5,000 of expenses, the one-return amount $3,800 ($5,000
     * less 3% of $40,000), the final return's tax nil with none of it; the separate return's federal tax $4,200 less
     * 14% of $21,753 ($16,452, $1,501, $3,800), $1,154.58, Ontario's nil either way.
     * Given so: the separate return elected, all $3,800 on it, federally and in Ontario.
     */
    @Test
    void separateReturnClaimsTheMedicalExpensesLeft() {
        var c = PersonalTaxCase.nothing()
                .age(50)
                .interest(new BigDecimal("10000"))
                .medicalExpenses(new BigDecimal("5000"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("30000"))
                .electsRightsOrThings(true)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "3800", "1501", "0", "0", "3800"))
                .build();
        assertThat(PersonalTaxModel.compare(c).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("1154.58");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * A final return sharing its disability and medical amounts with the separate return, with a foreign tax deduction
     * (a generated case, 2026-11-13; worked again on 2027's published amounts, 2026-12-16): a 2030 final return (80,
     * died December 8, disability, 1.8% inflation) with $23,284.34 owed at death. The split is the one s. 118.92's order gives (the s. 118.3 amounts, then s.
     * 118.2's, each on the final return while its tax needs it, the last reached cut to the least cent), worked by hand
     * at the lines.
     * <ul>
     *   <li>The final return: line 15000 $106,512.00 (non-eligible dividends grossed up to $31,067.33); line 23600
     *       $76,847.84 after the RRSP's $28,528, the enhanced CPP's $674.95 and s. 20(11)'s $461.21 (the foreign tax
     *       past 15% of $9,224.15); s. 111(2) takes the year's $21,926.71 net capital loss off it, line 26000
     *       $54,921.13.
     *   <li>Federally, 14% of it, $7,688.96, less 14% of $35,605.06 (the amounts ahead of s. 118.3 in s. 118.92's
     *       order, $17,807, $5,978.52, $2,820.08, $590, $1,625 and $274.65, and s. 118.5's $6,509.81), $4,984.71, leaves
     *       $2,704.25, which s. 121's $2,805.41 (9/13 of the $4,052.26 gross-up, last in the order) takes to nil: the
     *       tax needs none of the s. 118.3 or s. 118.2 amounts, so the final return claims none of them.
     *   <li>Ontario's, 5.05% of $54,921.13, $2,773.52. With its disability amount whole (s. 9(12), $11,303) and no
     *       medical amount: 5.05% of $31,635.70, $1,597.60, s. 19.1's $617.09 (15.2283% of the gross-up), s. 21's
     *       reduction ($646 less $558.83, $87.17) and s. 21(2)'s foreign credit (15.955% of the $1,175.92 before the
     *       dividend credit, $187.62, the $8,762.94 of foreign income over the $54,921.13; s. 21(4) para. 2 reads the
     *       Division without s. 19.1, the reduction too, nil past $646) leave $284.04, so the disability amount is all
     *       needed and the medical amount follows. At $3,055.89 of it the credits are 5.05% of $34,691.59, $1,751.93
     *       ($1,751.9253), the tax $1,021.59, $404.50 after the dividend credit, $163.00 after the reduction ($646 less
     *       $404.50, $241.50), and the foreign credit the least of $1,383.62, 15.955% of $1,021.59 ($162.9998, written
     *       $163.00) and the $163.00 left, $163.00: nil. At $3,055.88 the credits are $1,751.92 ($1,751.9248), the tax
     *       after the reduction $163.02 and the foreign credit $163.00: two cents left on the lines as written, so
     *       $3,055.89 is the least, which the engine finds with the claims left out.
     *   <li>s. 118.93's cap, one return with the rights or things: its net income $100,132.18, so the medical amount is
     *       $9,627 less 3% of it ($3,003.97, under both D's indexed figures), $6,623.03, federally and in Ontario; the
     *       separate return claims the rest: federally the disability amount's $11,193 and the $6,623.03, in Ontario
     *       none of s. 9(12)'s and $3,567.14.
     *   <li>The separate return's tax nil: federally 14% of $23,284.34, $3,259.81, under 14% of the basic personal and
     *       disability amounts alone ($29,000, $4,060.00); Ontario's 5.05% of it, $1,175.86, less 5.05% of $17,558.14
     *       ($13,991 and $3,567.14), $886.69, leaves $289.17, under the reduction's $646.
     * </ul>
     */
    @Test
    void separateReturnSharesWithForeignTaxAndRepayment() {
        var c = PersonalTaxCase.nothing()
                .year(2030)
                .inflation(new BigDecimal("0.018"))
                .age(80)
                .employmentIncome(new BigDecimal("12480.00"))
                .baseCppContributions(new BigDecimal("2820.08"))
                .enhancedCppContributions(new BigDecimal("674.95"))
                .eiPremiums(new BigDecimal("590.00"))
                .oasPension(new BigDecimal("9726.67"))
                .rentalIncome(new BigDecimal("39047.00"))
                .interest(new BigDecimal("14191.00"))
                .nonEligibleDividends(new BigDecimal("27015.07"))
                .capitalGains(new BigDecimal("-43853.41"))
                .rrspDeduction(new BigDecimal("28528.00"))
                .disability(true)
                .foreignIncome(new BigDecimal("9224.15"))
                .foreignTaxPaid(new BigDecimal("1844.83"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2030-12-08"))
                .employmentOwedAtDeath(new BigDecimal("23284.34"))
                .homeBuyersAmount(new BigDecimal("274.65"))
                .tuitionFees(new BigDecimal("6509.81"))
                .medicalExpenses(new BigDecimal("9627.00"))
                .electsRightsOrThings(true)
                .finalReturnClaims(finalReturnClaims("0", "0", "11303", "3055.89"))
                .rightsOrThingsClaims(separateReturnClaims("11193", "6623.03", "0", "0", "0", "3567.14"))
                .build();
        var model = PersonalTaxModel.compare(c);
        assertThat(model.get("T1.23600")).isEqualTo("76847.84");
        assertThat(model.get("T1.26000")).isEqualTo("54921.13");
        assertThat(model.get("T1.35000")).isEqualTo("4984.71");
        assertThat(model.get("T1.40425")).isEqualTo("2805.41");
        assertThat(model.get("T1.42000")).isEqualTo("0.00");
        assertThat(model.get("ON428.58840")).isEqualTo("1751.93");
        assertThat(model.get("ON428.61520")).isEqualTo("617.09");
        assertThat(model.get("ON428.80")).isEqualTo("241.50");
        assertThat(model.get("ON428.82")).isEqualTo("163.00");
        assertThat(model.get("ON428.88")).isEqualTo("0.00");
        assertThat(model.get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX)).isEqualTo("0.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
        var aCentLess = c.toBuilder()
                .finalReturnClaims(finalReturnClaims("0", "0", "11303", "3055.88"))
                .rightsOrThingsClaims(separateReturnClaims("11193", "6623.03", "0", "0", "0", "3567.15"))
                .build();
        assertThat(PersonalTaxModel.compare(aCentLess).get("ON428.88")).isEqualTo("0.02");
        var leftOut = PersonalTaxEngine.compare(
                c.toBuilder().finalReturnClaims(null).rightsOrThingsClaims(null).build());
        assertThat(leftOut.get("ON428.58769")).isEqualTo("3055.89");
        assertThat(leftOut.get("ON428.88")).isEqualTo("0.00");
        // Gifts beside the search: the shared lines' least is found on the return before its gifts, so $500 of
        // gifts moves no shared line; the returns with them claimed on the final return agree with the model.
        var withGifts = c.toBuilder().donations(new BigDecimal("500.00")).build();
        var giftsLeftOut = PersonalTaxEngine.compare(withGifts.toBuilder()
                .finalReturnClaims(null)
                .rightsOrThingsClaims(null)
                .build());
        assertThat(giftsLeftOut.get("ON428.58769")).isEqualTo("3055.89");
        assertThat(PersonalTaxComparisonTest.differences(withGifts.toBuilder()
                        .giftsClaim(new BigDecimal("500.00"))
                        .build()))
                .isEmpty();
    }

    /**
     * The gifts claimed to the tax left (s. 118.1(3): "such amount as the individual claims"), the claim the least cent
     * that brings it there: found at seed 2730190022487775902 at 20,000 cases, a 2028 final return (68, died July 11)
     * with $109,498.51 of eligible dividends, $461.24 of them split income, $1,205 of gifts and $1,318.99 owed at
     * death. Worked by hand at the lines: the gross-ups each written, $151,107.94 ($151,107.9438) and $636.51
     * ($636.5112), so line 15000 is $282.00 + $6,660.85 − $16,089.18 + $151,107.94 + $636.51 + $1,318.99, $143,917.11
     * (the Act's exact figure $143,917.115, which rounded once is $143,917.12). Federal tax is s. 120.4(3)'s floor
     * either way: T1206's 33% of $636.51, $210.05 ($210.0483), less the dividend credit on its $175.27 gross-up, 6/11
     * of it, $95.60 ($95.6018), $114.45; the gifts claimed down to it, rounded up to the cent so the tax reaches the
     * floor. Ontario's $67.03 and the $750 health premium either way, the separate return's tax nil, so the two ways
     * tie and the salary stays on the final return (s. 70(2): "unless ... elected"). Given so: no separate return, and
     * the $748.88 of gifts that bring the tax to the floor, their credit $187.18 ($28 and 29% of $548.88, $159.1752;
     * a cent less of gifts gives $187.17), on 2027's published amounts indexed a year (2026-12-16; $32.97 on 2026's
     * indexed two).
     */
    @Test
    void giftsClaimedExactlyToTheSplitIncomeFloor() {
        var c = PersonalTaxCase.nothing()
                .year(2028)
                .inflation(new BigDecimal("0.040"))
                .age(68)
                .cppBenefits(new BigDecimal("282.00"))
                .otherIncome(new BigDecimal("6660.85"))
                .rentalIncome(new BigDecimal("-16089.18"))
                .eligibleDividends(new BigDecimal("109498.51"))
                .rrspDeduction(new BigDecimal("382.00"))
                .secondChildInfirm(true)
                .donations(new BigDecimal("1205.00"))
                .splitEligibleDividends(new BigDecimal("461.24"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2028-07-11"))
                .employmentOwedAtDeath(new BigDecimal("1318.99"))
                .tuitionFromChild(new BigDecimal("6931.00"))
                .giftsClaim(new BigDecimal("748.88"))
                .electsRightsOrThings(false)
                .build();
        var model = PersonalTaxModel.compare(c);
        assertThat(model.get("T1.15000")).isEqualTo("143917.11");
        assertThat(model.get("T1.34900")).isEqualTo("187.18");
        assertThat(model.get("T1206.22")).isEqualTo("114.45");
        assertThat(model.get("T1.42000")).isEqualTo("114.45");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * The gifts the separate return of rights or things claims are what the final return leaves after its s. 20(12)
     * deduction (found at seed -4647466224317685120 at 20,000 cases): a 2026 final return (64, died March 3) with
     * $51,416.69 of income, $459.18 of foreign tax deducted, $18,183.68 of gifts and $21,337.52 owed at death. The
     * final return's federal tax, 14% of $50,957.51 less $2,303.28, $4,830.77, takes $16,761.26 of the gifts, leaving
     * $1,422.42, whose credit ($28 + 29% of $1,222.42, $382.50) is within s. 118.93's cap ($5,243.27 for all the gifts
     * on one return, less $4,830.77). Worked by hand at the lines: the final return's line 74, 14% of $50,957.51,
     * $7,134.05, less $2,303.28, $4,830.77; the gifts claimed $200 and the least cent whose line 21 is $4,802.77,
     * $16,561.26 (29% of it $4,802.7654, written $4,802.77; F44a), so the tax is nil and $1,422.42 is left. The
     * separate return: line 74, 14% of $21,337.52, $2,987.25 ($2,987.2528), less 14% of $16,452, $2,303.28 (no Canada
     * employment amount: s. 70(2)(c) carries over the taxpayer's, nil with no employment income on the final return),
     * $683.97; Schedule 9's lines $28.00 and 29% of $1,222.42, $354.50 ($354.5018), $382.50; so $301.47 (the Act's
     * exact figures $301.4710). Ontario's line 6, 5.05% of $21,337.52, $1,077.54, less $655.94 and s. 9(21)'s $10.10 +
     * $136.42 (11.16% of $1,222.42, $136.4221) on the same gifts, $275.08, taken to nil by the tax reduction.
     */
    @Test
    void separateReturnClaimsTheGiftsLeftAfterTheForeignTaxDeduction() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .inflation(new BigDecimal("0.005"))
                .age(64)
                .oasPension(new BigDecimal("7689.36"))
                .rentalIncome(new BigDecimal("17416.35"))
                .interest(new BigDecimal("10412.48"))
                .capitalGains(new BigDecimal("31797.00"))
                .secondChildInfirm(true)
                .donations(new BigDecimal("18183.68"))
                .foreignIncome(new BigDecimal("5102.11"))
                .foreignTaxPaid(new BigDecimal("459.18"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-03-03"))
                .employmentOwedAtDeath(new BigDecimal("21337.52"))
                .giftsClaim(new BigDecimal("16761.26"))
                .electsRightsOrThings(true)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "1422.42", "0", "0"))
                .build();
        assertThat(PersonalTaxModel.compare(PersonalTaxEngine.asChosen(c)).get(PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualTo("301.47");
        assertThat(PersonalTaxComparisonTest.differences(PersonalTaxEngine.asChosen(c)))
                .isEmpty();
    }

    /**
     * T1A within and past the year's losses, worked by hand: a 2026 year with $5,000 of interest, a $2,000 RRSP
     * deduction, a $30,000 rental loss and a $10,000 capital loss, $1,000 of non-capital and $3,000 of net capital
     * losses carried in. s. 3(c) is $3,000, so the year's non-capital loss (s. 111(8), T1A amount L) is $27,000 and its
     * net capital loss (amount R) $5,000; none carried in is claimed, net income nil. Asking $35,000 of the first
     * against $27,000 and a cent past the second, T1A grants $27,000 and $5,000, and the balances close at what came
     * in.
     */
    @Test
    void lossesCarriedBackPastTheYearsLoss() {
        var c = lossYear()
                .nonCapitalLossCarriedBack(
                        List.of(new BigDecimal("20000"), new BigDecimal("10000"), new BigDecimal("5000")))
                .netCapitalLossCarriedBack(List.of(BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("5000.01")))
                .build();
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get(PersonalTaxModel.NON_CAPITAL_LOSS_CARRIED_BACK)).isEqualTo("27000.00");
        assertThat(engine.get(PersonalTaxModel.NET_CAPITAL_LOSS_CARRIED_BACK)).isEqualTo("5000.00");
        assertThat(engine.get(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD))
                .isEqualTo("1000.00");
        assertThat(engine.get(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".2024"))
                .isEqualTo("3000.00");
        assertThat(engine).doesNotContainKey(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".2026");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /** The same year asking $10,000 to the second previous year: $18,000 of the non-capital loss carried forward. */
    @Test
    void lossCarriedBackWithinTheYearsLoss() {
        var c = lossYear()
                .nonCapitalLossCarriedBack(List.of(BigDecimal.ZERO, new BigDecimal("10000"), BigDecimal.ZERO))
                .build();
        var engine = PersonalTaxEngine.compare(c);
        assertThat(engine.get("T1A.66260")).isEqualTo("10000.00");
        assertThat(engine.get(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD))
                .isEqualTo("18000.00");
        assertThat(engine.get(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".2024"))
                .isEqualTo("3000.00");
        assertThat(engine.get(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".2026"))
                .isEqualTo("5000.00");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * A final return claiming a cent of gifts it doesn't have (s. 118.1(3), refused on line 34000), its separate return
     * of rights or things claiming nothing (the engine agent's survey, seed 883): the two returns' claims together past
     * the gifts, both gifts claims are refused; s. 118.93 caps the credits the returns claim at one return's, and the
     * claim refused is read as not given, nil (s. 118.93 caps the deductions claimed), so no cap is passed. The model
     * had read the cent, past the one return's nil gifts, and refused the separate return's claims too.
     */
    @Test
    void giftsClaimRefusedLeavesTheSeparateReturnWithinItsCap() {
        var c = PersonalTaxCase.nothing()
                .age(60)
                .interest(new BigDecimal("20000"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-05-31"))
                .employmentOwedAtDeath(new BigDecimal("10000"))
                .giftsClaim(new BigDecimal("0.01"))
                .electsRightsOrThings(true)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0"))
                .build();
        assertThat(PersonalTaxModel.refusals(c))
                .containsExactlyInAnyOrder(
                        PersonalTaxModel.GIFTS_CLAIM, "rightsOrThingsReturn.claims." + PersonalTaxModel.GIFTS_CLAIM);
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * A final return's claims beside a separate return of the amounts s. 118.93 caps across both: its own disability
     * amount and medical expenses, federal and Ontario's, none of a dependant's; the rest claimed in full.
     */
    static PersonalTaxCase.SeparateReturnClaims finalReturnClaims(
            String disability, String medical, String ontarioDisability, String ontarioMedical) {
        return PersonalTaxCase.SeparateReturnClaims.builder()
                .disabilityAmount(new BigDecimal(disability))
                .disabilityAmountTransferredFromDependant(BigDecimal.ZERO)
                .allowableMedicalExpenses(new BigDecimal(medical))
                .ontarioDisabilityAmount(new BigDecimal(ontarioDisability))
                .ontarioDependantDisabilityAmount(BigDecimal.ZERO)
                .ontarioMedicalExpenses(new BigDecimal(ontarioMedical))
                .build();
    }

    /**
     * A separate return's claims, every line given: the disability amount, medical expenses, the Canada employment
     * amount and the gifts, federal and Ontario's; nil on the rest.
     */
    static PersonalTaxCase.SeparateReturnClaims separateReturnClaims(
            String disability,
            String medical,
            String employment,
            String gifts,
            String ontarioDisability,
            String ontarioMedical) {
        return PersonalTaxCase.SeparateReturnClaims.builder()
                .disabilityAmount(new BigDecimal(disability))
                .disabilityAmountTransferredFromDependant(BigDecimal.ZERO)
                .allowableMedicalExpenses(new BigDecimal(medical))
                .canadaEmploymentAmount(new BigDecimal(employment))
                .tuitionAmount(BigDecimal.ZERO)
                .tuitionTransferredFromChild(BigDecimal.ZERO)
                .homeBuyersAmount(BigDecimal.ZERO)
                .adoptionExpenses(BigDecimal.ZERO)
                .pensionAmount(BigDecimal.ZERO)
                .cppEiAmounts(BigDecimal.ZERO)
                .giftsClaimed(new BigDecimal(gifts))
                .ontarioDisabilityAmount(new BigDecimal(ontarioDisability))
                .ontarioDependantDisabilityAmount(BigDecimal.ZERO)
                .ontarioMedicalExpenses(new BigDecimal(ontarioMedical))
                .ontarioTuitionAmount(BigDecimal.ZERO)
                .ontarioAdoptionExpenses(BigDecimal.ZERO)
                .ontarioPensionAmount(BigDecimal.ZERO)
                .ontarioCppEiAmounts(BigDecimal.ZERO)
                .build();
    }

    private static PersonalTaxCase.PersonalTaxCaseBuilder lossYear() {
        return PersonalTaxCase.nothing()
                .interest(new BigDecimal("5000"))
                .rrspDeduction(new BigDecimal("2000"))
                .rentalIncome(new BigDecimal("-30000"))
                .capitalGains(new BigDecimal("-10000"))
                .nonCapitalLosses(Map.of(2020, new BigDecimal("1000")))
                .netCapitalLosses(Map.of(2024, new BigDecimal("3000")));
    }

    /** The child's amount for an eligible dependant claimed, s. 118(1)(b) and Ontario's s. 9(4), by the person. */
    private static PersonalTaxCase.DependantClaims eligibleDependant() {
        return PersonalTaxCase.DependantClaims.builder()
                .eligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                .provincialEligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                .build();
    }

    /** The same on the separate return of rights or things too (s. 70(2)(c)). */
    private static PersonalTaxCase.DependantClaims onBothReturns() {
        return eligibleDependant().toBuilder()
                .rightsOrThingsEligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                .rightsOrThingsProvincialEligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                .build();
    }
}
