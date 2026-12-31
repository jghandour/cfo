package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.personal.CoupleCase;
import com.jagsits.financial.common.specification.personal.FederalTaxModel;
import com.jagsits.financial.common.specification.personal.MedicalExpenseSupplementModel;
import com.jagsits.financial.common.specification.personal.MinimumTaxModel;
import com.jagsits.financial.common.specification.personal.OntarioTaxModel;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import com.jagsits.financial.common.specification.personal.RightsOrThingsModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The attendant care limit (s. 118.2(2)(b.1); Taxation Act, 2007 s. 23(1) para. 3), union and professional dues (s.
 * 8(1)(i)) and the refundable medical expense supplement (s. 122.51), each case worked by hand from the Act before the
 * model ran.
 */
class CreditsHandWorkedTest implements WithAssertions {

    /**
     * 2025: Jamie, 8, a person for whom a s. 118.3 amount may be deducted ((b.1)(i)), gets attendant care; Alex and Sam
     * each pay $8,000. (b.1)'s "the individual" is the one whose medical expense it is, the payer (s. 118.2(1) B(d),
     * "paid by the individual"; (b.1)(iii)'s "the individual's spouse"), and "amounts so paid" those for the patient:
     * each under their own $10,000, so line 33099 $8,000 each (one limit shared would leave Sam $2,000). Ontario's
     * limit ($17,627 for 2025) the same, line 58689 $8,000 each.
     */
    @Test
    void eachPayerOfOnePatientHasTheirOwnLimit() {
        var c = couple(
                child(PersonalTaxCase.nothing())
                        .firstChildMedicalExpenses(List.of(
                                attendantCare(PersonalTaxCase.Claimant.FIRST, "8000"),
                                attendantCare(PersonalTaxCase.Claimant.SECOND, "8000"))),
                PersonalTaxCase.nothing(),
                null);
        assertThat(c.refusals()).isEmpty();
        assertThat(FederalTaxModel.line33099(c.firstReturn())).isEqualByComparingTo("8000");
        assertThat(FederalTaxModel.line33099(c.secondReturn())).isEqualByComparingTo("8000");
        assertThat(OntarioTaxModel.line58689(c.firstReturn())).isEqualByComparingTo("8000");
        assertThat(OntarioTaxModel.line58689(c.secondReturn())).isEqualByComparingTo("8000");
    }

    /**
     * Alex pays $12,000 for Jamie in two entries of $6,000: "the total of amounts so paid" $12,000, held to $10,000;
     * Ontario's $17,627 holds the whole $12,000.
     */
    @Test
    void onePayersEntriesForOnePatientShareTheLimit() {
        var c = couple(
                child(PersonalTaxCase.nothing())
                        .firstChildMedicalExpenses(List.of(
                                attendantCare(PersonalTaxCase.Claimant.FIRST, "6000"),
                                attendantCare(PersonalTaxCase.Claimant.FIRST, "6000"))),
                PersonalTaxCase.nothing(),
                null);
        assertThat(c.refusals()).isEmpty();
        assertThat(FederalTaxModel.line33099(c.firstReturn())).isEqualByComparingTo("10000");
        assertThat(OntarioTaxModel.line58689(c.firstReturn())).isEqualByComparingTo("12000");
    }

    /**
     * Alex dies June 30, 2025, having paid $15,000 for Jamie: "$20,000 if the individual dies in the year", the
     * individual the payer, so $15,000. Sam, alive, paying the same $15,000: $10,000; Ontario's $17,627 the whole of
     * it.
     */
    @Test
    void aPayerWhoDiesInTheYearHasTheLargerLimit() {
        var alexDies = couple(
                child(PersonalTaxCase.nothing())
                        .firstChildMedicalExpenses(List.of(attendantCare(PersonalTaxCase.Claimant.FIRST, "15000"))),
                PersonalTaxCase.nothing(),
                LocalDate.parse("2025-06-30"));
        assertThat(alexDies.refusals()).isEmpty();
        assertThat(FederalTaxModel.line33099(alexDies.firstReturn())).isEqualByComparingTo("15000");
        var samPays = couple(
                child(PersonalTaxCase.nothing())
                        .firstChildMedicalExpenses(List.of(attendantCare(PersonalTaxCase.Claimant.SECOND, "15000"))),
                PersonalTaxCase.nothing(),
                LocalDate.parse("2025-06-30"));
        assertThat(samPays.refusals()).isEmpty();
        assertThat(FederalTaxModel.line33099(samPays.secondReturn())).isEqualByComparingTo("10000");
        assertThat(OntarioTaxModel.line58689(samPays.secondReturn())).isEqualByComparingTo("15000");
    }

    /**
     * Alex pays $8,000 for Jamie and $8,000 for Sam, Sam also a person for whom a s. 118.3 amount may be deducted: the
     * amounts "so paid" are those for one patient ((b.1)(i) is tested patient by patient), so each is under its own
     * $10,000, line 33099 $16,000.
     */
    @Test
    void onePayersLimitIsPerPatient() {
        var c = couple(
                child(PersonalTaxCase.nothing())
                        .firstChildMedicalExpenses(List.of(attendantCare(PersonalTaxCase.Claimant.FIRST, "8000"))),
                PersonalTaxCase.nothing()
                        .disability(true)
                        .ownMedicalExpenses(List.of(attendantCare(PersonalTaxCase.Claimant.FIRST, "8000"))),
                null);
        assertThat(c.refusals()).isEmpty();
        assertThat(FederalTaxModel.line33099(c.firstReturn())).isEqualByComparingTo("16000");
        assertThat(OntarioTaxModel.line58689(c.firstReturn())).isEqualByComparingTo("16000");
    }

    /**
     * 2025, Alex: $40,000 of employment income, $900 of union dues (s. 8(1)(i), line 21200), no enhanced contribution.
     * The employment income s. 5 and s. 8 leave is $39,100: net income 39,100.00. T691: s. 127.52(1)(j)(i) adds back
     * half of what s. 8(1)(i) deducted, 450.00, so the adjusted taxable income is the one without the dues less 450.00.
     */
    @Test
    void unionDuesComeOffTheEmploymentIncome() {
        var without = PersonalTaxCase.nothing()
                .year(2025)
                .employmentIncome(dollars(40_000))
                .build();
        var with = without.toBuilder().unionDues(dollars(900)).build();
        assertThat(PersonalTaxModel.compare(with)).containsEntry(PersonalTaxModel.NET_INCOME, "39100.00");
        assertThat(MinimumTaxModel.adjustedTaxableIncome(with))
                .isEqualByComparingTo(
                        MinimumTaxModel.adjustedTaxableIncome(without).subtract(new BigDecimal("450")));
    }

    /**
     * 2025: $1,000 of employment income and $1,500 of dues: a loss of $500 from the employment (s. 5(2)), net income
     * nil, and the year's non-capital loss (s. 111(8) E(a) 500, F nil) $500.00 carried forward.
     */
    @Test
    void duesPastTheEmploymentIncomeAreALoss() {
        var c = PersonalTaxCase.nothing()
                .year(2025)
                .employmentIncome(dollars(1_000))
                .unionDues(dollars(1_500))
                .build();
        assertThat(PersonalTaxModel.compare(c))
                .containsEntry(PersonalTaxModel.NET_INCOME, "0.00")
                .containsEntry(PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD, "500.00");
    }

    /**
     * 2025, Alex alone: $30,000 of employment income, net income $30,000 (no enhanced contribution), $5,000 of medical
     * expenses. Line 33200 = 5,000 − lesser of 2,834 and 900.00 = 4,100.00; (c) 30,000 ≥ 4,390; line 6 30,000.00 under
     * 33,294, line 8 nil; line 13 25% of 4,100.00, 1,025.00; line 14 1,025.00 under 1,504; line 16 1,025.00. With the
     * enhanced contribution of the pay, 1% × (30,000 − 3,500) = 265.00 (s. 60(e)): net income 29,735.00, 3% 892.05,
     * line 33200 4,107.95, line 13 1,026.9875 written 1,026.99, line 16 1,026.99.
     */
    @Test
    void aWorkersMedicalExpensesUnderTheThreshold() {
        var c = PersonalTaxCase.nothing()
                .year(2025)
                .employmentIncome(dollars(30_000))
                .medicalExpenses(dollars(5_000))
                .build();
        var w = worksheet(c);
        assertThat(w.incomeFromSources()).isEqualByComparingTo("30000.00");
        assertThat(w.you().line5()).isEqualByComparingTo("30000.00");
        assertThat(w.spouse()).isNull();
        assertThat(w.line6()).isEqualByComparingTo("30000.00");
        assertThat(w.line7()).isEqualByComparingTo("33294");
        assertThat(w.line8()).isEqualByComparingTo("0");
        assertThat(w.line10()).isEqualByComparingTo("4100.00");
        assertThat(w.line13()).isEqualByComparingTo("1025.00");
        assertThat(w.line14()).isEqualByComparingTo("1025.00");
        assertThat(w.line16()).isEqualByComparingTo("1025.00");
        var withPay = worksheet(
                c.toBuilder().enhancedCppContributions(new BigDecimal("265.00")).build());
        assertThat(withPay.line6()).isEqualByComparingTo("29735.00");
        assertThat(withPay.line10()).isEqualByComparingTo("4107.95");
        assertThat(withPay.line13()).isEqualByComparingTo("1026.99");
        assertThat(withPay.line16()).isEqualByComparingTo("1026.99");
    }

    /**
     * 2025: Alex $25,000 of employment income, $4,000 of medical expenses paid by Alex; Sam, the spouse at the end of
     * the year, $20,000 of pension. Alex: line 33200 4,000 − 750.00 = 3,250.00, line 13 812.50; line 6 25,000.00 +
     * 20,000.00 = 45,000.00, line 8 11,706.00, line 15 585.30; line 16 227.20. Sam: no employment income, so not an
     * eligible individual ((c)): no worksheet.
     */
    @Test
    void aCouplesIncomeReducesTheSupplement() {
        var c = coupleOf(
                PersonalTaxCase.nothing().employmentIncome(dollars(25_000)).medicalExpenses(dollars(4_000)),
                PersonalTaxCase.nothing().age(66).pensionIncome(dollars(20_000)),
                2025,
                null);
        var w = worksheet(c.firstReturn());
        assertThat(w.line10()).isEqualByComparingTo("3250.00");
        assertThat(w.line13()).isEqualByComparingTo("812.50");
        assertThat(Objects.requireNonNull(w.spouse()).line5()).isEqualByComparingTo("20000.00");
        assertThat(w.line6()).isEqualByComparingTo("45000.00");
        assertThat(w.line8()).isEqualByComparingTo("11706.00");
        assertThat(w.line15()).isEqualByComparingTo("585.30");
        assertThat(w.line16()).isEqualByComparingTo("227.20");
        assertThat(MedicalExpenseSupplementModel.worksheet(c.secondReturn())).isNull();
    }

    /**
     * 2026, Alex alone: $20,000 of employment income, $10,000 of medical expenses: line 33200 10,000 − 600.00 =
     * 9,400.00, line 13 2,350.00, line 14 the maximum, 1,534; line 16 1,534.00.
     */
    @Test
    void theSupplementIsHeldToItsMaximum() {
        var w = worksheet(PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(dollars(20_000))
                .medicalExpenses(dollars(10_000))
                .build());
        assertThat(w.line10()).isEqualByComparingTo("9400.00");
        assertThat(w.line13()).isEqualByComparingTo("2350.00");
        assertThat(w.line14()).isEqualByComparingTo("1534");
        assertThat(w.line16()).isEqualByComparingTo("1534");
    }

    /**
     * 2025: $5,000 of employment income less $700 of union dues (s. 8(1)(i)) is $4,300, under the $4,390 (c) asks: not
     * an eligible individual. Without the dues, $5,000: eligible, line 33200 1,000 − 150.00 = 850.00, line 16 212.50.
     */
    @Test
    void unionDuesComeOffTheEmploymentIncomeTheFloorReads() {
        var c = PersonalTaxCase.nothing()
                .year(2025)
                .employmentIncome(dollars(5_000))
                .unionDues(dollars(700))
                .medicalExpenses(dollars(1_000))
                .build();
        assertThat(MedicalExpenseSupplementModel.worksheet(c)).isNull();
        var w = worksheet(c.toBuilder().unionDues(BigDecimal.ZERO).build());
        assertThat(w.incomeFromSources()).isEqualByComparingTo("5000.00");
        assertThat(w.line16()).isEqualByComparingTo("212.50");
    }

    /**
     * 2025: $10,000 of employment income, $2,000 deducted under s. 64 (line 21500), no medical expenses: net income
     * 8,000.00; line 11 2,000.00, line 13 500.00, line 16 500.00 ((ii), 25% of the s. 64 deduction).
     */
    @Test
    void theDisabilitySupportsDeductionAlone() {
        var w = worksheet(PersonalTaxCase.nothing()
                .year(2025)
                .employmentIncome(dollars(10_000))
                .disabilitySupportsDeduction(dollars(2_000))
                .build());
        assertThat(w.line6()).isEqualByComparingTo("8000.00");
        assertThat(w.line9()).isEqualByComparingTo("2000.00");
        assertThat(w.line10()).isEqualByComparingTo("0");
        assertThat(w.line11()).isEqualByComparingTo("2000.00");
        assertThat(w.line16()).isEqualByComparingTo("500.00");
    }

    /**
     * 2025: Alex dies June 30 with $12,000 of employment income on the final return and $3,000 of medical expenses;
     * Sam, the survivor, $50,000 of employment income and $3,000 of medical expenses. Neither has a cohabiting spouse
     * at the end of the year (s. 122.6): Alex's line 6 is Alex's 12,000.00, line 33200 3,000 − 360.00 = 2,640.00, line
     * 16 660.00; Sam's line 6 Sam's own 50,000.00, line 33200 1,500.00, line 13 375.00, line 15 5% of 16,706.00 =
     * 835.30: nil.
     */
    @Test
    void aDeathLeavesEachTheirOwnIncome() {
        var c = coupleOf(
                PersonalTaxCase.nothing().employmentIncome(dollars(12_000)).medicalExpenses(dollars(3_000)),
                PersonalTaxCase.nothing().employmentIncome(dollars(50_000)).medicalExpenses(dollars(3_000)),
                2025,
                LocalDate.parse("2025-06-30"));
        var alex = worksheet(c.firstReturn());
        assertThat(alex.spouse()).isNull();
        assertThat(alex.line6()).isEqualByComparingTo("12000.00");
        assertThat(alex.line10()).isEqualByComparingTo("2640.00");
        assertThat(alex.line16()).isEqualByComparingTo("660.00");
        var sam = worksheet(c.secondReturn());
        assertThat(sam.spouse()).isNull();
        assertThat(sam.line6()).isEqualByComparingTo("50000.00");
        assertThat(sam.line15()).isEqualByComparingTo("835.30");
        assertThat(sam.line16()).isEqualByComparingTo("0");
    }

    /**
     * 2025: Alex dies June 30, $3,000 of medical expenses. With $11,000 of the salary owed at death elected onto a s.
     * 70(2) return and $1,000 on the final return, (c) reads the final return's $1,000 (what is elected is not the
     * individual's income for the year): not eligible. With $5,000 elected and $7,000 on the final return: (c) and line
     * 6 are $7,000. The medical expenses all claimed on the final return: its line 33200 3,000 − 210.00 = 2,790.00, the
     * separate return's nil, line 10 2,790.00, line 16 697.50. All on the separate return: the taxpayer's own s.
     * 118.2(1) amount, worked on the final return's income (s. 70(2)(c)), 3,000 − 210.00 = 2,790.00 (s. 118.93's total,
     * no other credit claimed, within the 2,640.00 + 1,471 the one return would have), the final return's nil; D the
     * formula's amount on the final return, line 10 2,790.00, line 16 697.50. The separate return's own C, 3% of
     * $5,000, would have let it claim 2,850.00: refused.
     */
    @Test
    void aSeparateReturnsMedicalClaimIsInD() {
        var died = PersonalTaxCase.nothing()
                .year(2025)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2025-06-30"))
                .medicalExpenses(dollars(3_000))
                .electsRightsOrThings(true);
        var mostlyElected = died.employmentIncome(dollars(1_000))
                .employmentOwedAtDeath(dollars(11_000))
                .finalReturnClaims(claims("0", "0"))
                .rightsOrThingsClaims(claims("2670", "0"))
                .build();
        assertThat(PersonalTaxModel.refusals(mostlyElected)).isEmpty();
        assertThat(MedicalExpenseSupplementModel.worksheet(mostlyElected)).isNull();
        var onFinal = died.employmentIncome(dollars(7_000))
                .employmentOwedAtDeath(dollars(5_000))
                .finalReturnClaims(claims("2790", "0"))
                .rightsOrThingsClaims(claims("0", "0"))
                .build();
        assertThat(PersonalTaxModel.refusals(onFinal)).isEmpty();
        var w = worksheet(onFinal);
        assertThat(w.incomeFromSources()).isEqualByComparingTo("7000.00");
        assertThat(w.line6()).isEqualByComparingTo("7000.00");
        assertThat(w.line10()).isEqualByComparingTo("2790.00");
        assertThat(w.line16()).isEqualByComparingTo("697.50");
        var onSeparate = onFinal.toBuilder()
                .finalReturnClaims(claims("0", "0"))
                .rightsOrThingsClaims(claims("2790", "0"))
                .build();
        assertThat(PersonalTaxModel.refusals(onSeparate)).isEmpty();
        var apart = worksheet(onSeparate);
        assertThat(apart.line10()).isEqualByComparingTo("2790.00");
        assertThat(apart.line16()).isEqualByComparingTo("697.50");
        assertThat(PersonalTaxModel.refusals(onFinal.toBuilder()
                        .finalReturnClaims(claims("0", "0"))
                        .rightsOrThingsClaims(claims("2850", "0"))
                        .build()))
                .containsExactly("rightsOrThingsReturn.claims.allowableMedicalExpenses");
    }

    /**
     * s. 122.51(2) for one with a s. 70(2) return: Alex dies June 30, 2025 with $7,000 of employment income on the
     * final return, $5,000 owed on a separate return, and $3,000 of medical expenses. (2) deems the payment only where
     * a return "(other than a return of income filed under subsection 70(2) ...)" is filed, so the separate return's s.
     * 118.2 amount is never added; D is "the amount determined by the formula in subsection 118.2(1)", on the final
     * return's facts: $3,000 − 3% × $7,000 = $2,790, whatever s. 118.93 lets either return claim (it limits the
     * deductions claimed, not what the formula determines). Line 10 $2,790, line 16 25% of it, $697.50 (line 6 $7,000
     * under the threshold, the $1,504 maximum not reached), with the final return claiming none of it and the separate
     * return none ($0 on both: not nil), $1,000 and $2,790 ($3,790 claimed: not $947.50), or $2,640 and none.
     */
    @Test
    void theSupplementsDIsTheFinalReturnsFormulaAmountWhateverTheReturnsClaim() {
        var died = PersonalTaxCase.nothing()
                .year(2025)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2025-06-30"))
                .medicalExpenses(dollars(3_000))
                .employmentIncome(dollars(7_000))
                .employmentOwedAtDeath(dollars(5_000))
                .electsRightsOrThings(true);
        for (var split : List.of(List.of("0", "0"), List.of("1000", "2790"), List.of("2640", "0"))) {
            var c = died.finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                            .allowableMedicalExpenses(new BigDecimal(split.get(0)))
                            .canadaEmploymentAmount(BigDecimal.ZERO)
                            .build())
                    .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                            .allowableMedicalExpenses(new BigDecimal(split.get(1)))
                            .canadaEmploymentAmount(BigDecimal.ZERO)
                            .build())
                    .build();
            assertThat(PersonalTaxModel.refusals(c)).as(split.toString()).isEmpty();
            var w = worksheet(c);
            assertThat(w.line10()).as(split.toString()).isEqualByComparingTo("2790.00");
            assertThat(w.line16()).as(split.toString()).isEqualByComparingTo("697.50");
        }
    }

    /**
     * The amounts, chained by s. 117.1 from each one's enacted year (the $1,000 for 2006, the $21,663 for 2005, the
     * $2,500 from 1999), rounded to the dollar: CRA's 2024 to 2026 ($1,464, $1,504, $1,534; $4,275, $4,390, $4,478;
     * $32,419, $33,294, $33,960), and 2027's at the 2.6% CRA indexes it by ($1,574, $4,595, $34,843).
     */
    @Test
    void theAmountsChainedFromTheirEnactedYears() {
        record Year(int year, String maximum, String floor, String threshold) {}
        for (var y : List.of(
                new Year(2025, "1504", "4390", "33294"),
                new Year(2026, "1534", "4478", "33960"),
                new Year(2027, "1574", "4595", "34843"))) {
            var c = PersonalTaxCase.nothing()
                    .year(y.year())
                    .inflation(new BigDecimal("0.026"))
                    .build();
            assertThat(MedicalExpenseSupplementModel.maximum(c))
                    .as("maximum, %d", y.year())
                    .isEqualByComparingTo(y.maximum());
            assertThat(MedicalExpenseSupplementModel.earningsFloor(c))
                    .as("floor, %d", y.year())
                    .isEqualByComparingTo(y.floor());
            assertThat(MedicalExpenseSupplementModel.threshold(c))
                    .as("threshold, %d", y.year())
                    .isEqualByComparingTo(y.threshold());
        }
    }
    /**
     * 2026: $30,000 of net income, $500 of her own medical expenses and $5,000 for an infirm parent with no income. s.
     * 118.2(1): (B − C) + D, C the lesser of $2,890 and 900.00; D the parent's E − F, 5,000 − nil. B − C is −400.00,
     * not floored (only the whole is, s. 257): line 33200 4,600.00 (Schedule 1's floor would give 5,000.00). With none
     * of her own, −900.00 + 5,000 = 4,100.00. Ontario's s. 9(20) the same: FF the lesser of $2,940 and 900.00, line
     * 58689 less FF plus GG, 4,600.00 and 4,100.00.
     */
    @Test
    void theThresholdPastOnesOwnExpensesComesOffADependants() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(dollars(30_000))
                .medicalExpenses(dollars(500))
                .adultDependantIncome(BigDecimal.ZERO)
                .firstAdultClaims(PersonalTaxCase.DependantClaims.builder().build())
                .claimsProvincialSpouseAmount(false)
                .firstAdultMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST, dollars(5_000), PersonalTaxCase.MedicalExpenseKind.OTHER)))
                .build();
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();
        assertThat(PersonalTaxModel.compare(c))
                .containsEntry("T1.33200", "4600.00")
                .containsEntry("ON428.58769", "4600.00");
        var noneOwn = c.toBuilder().medicalExpenses(BigDecimal.ZERO).build();
        assertThat(PersonalTaxModel.compare(noneOwn))
                .containsEntry("T1.33200", "4100.00")
                .containsEntry("ON428.58769", "4100.00");
    }

    /**
     * The households drawn reach each edge the rules above have (docs/model/personal-tax.md, Credits, dependants, and
     * spouse transfers): counted over 3,000 draws, each kind at least once.
     */
    @Test
    void theDrawsReachEachEdge() {
        var seen = new TreeMap<String, Integer>();
        PersonalTaxGenerators.households().sampleStream().limit(3_000).forEach(h -> {
            List<PersonalTaxCase> returns = switch (h) {
                case PersonalTaxGenerators.Household.Single(var person) -> List.of(person);
                case PersonalTaxGenerators.Household.Couple(var couple) ->
                    List.of(couple.firstReturn(), couple.secondReturn());
                case PersonalTaxGenerators.Household.Pair(var first, var second) -> List.of(first, second);
            };
            if (h instanceof PersonalTaxGenerators.Household.Couple(var couple)) {
                countAttendantCare(couple, seen);
            }
            int eligible = 0;
            for (var r : returns) {
                countDues(r, seen);
                countOneTotal(r, seen);
                try {
                    BigDecimal c = PersonalTaxModel.federalMedicalThreshold(r)
                            .min(PersonalTaxModel.netIncome(r)
                                    .max(BigDecimal.ZERO)
                                    .multiply(new BigDecimal("0.03")));
                    count(
                            seen,
                            "own expenses under the threshold beside a dependant's",
                            FederalTaxModel.line33099(r).compareTo(c) < 0
                                    && FederalTaxModel.line33199(r).signum() > 0);
                } catch (IllegalStateException e) {
                    // an election the case leaves open
                }
                MedicalExpenseSupplementModel.Worksheet w;
                try {
                    w = MedicalExpenseSupplementModel.worksheet(r);
                } catch (IllegalStateException e) {
                    continue;
                }
                BigDecimal floor = MedicalExpenseSupplementModel.earningsFloor(r);
                BigDecimal employment = r.employmentIncome()
                        .subtract(r.unionDues())
                        .subtract(r.employmentExpenses())
                        .max(BigDecimal.ZERO);
                boolean claims = r.medicalExpenses().signum() > 0
                        || r.disabilitySupportsDeduction().signum() > 0;
                if (claims && employment.subtract(floor).abs().compareTo(new BigDecimal("3")) <= 0) {
                    seen.merge(
                            employment.compareTo(floor) < 0
                                    ? "employment under the floor"
                                    : "employment at the floor or past",
                            1,
                            Integer::sum);
                }
                if (claims && (r.age() == 17 || r.age() == 18) && employment.compareTo(floor) >= 0) {
                    seen.merge("age " + r.age() + " employed", 1, Integer::sum);
                }
                if (w == null) {
                    continue;
                }
                eligible++;
                count(seen, "a worksheet", true);
                count(
                        seen,
                        "line 33200 within $3 of nil",
                        w.line10().signum() > 0 && w.line10().compareTo(new BigDecimal("3")) <= 0);
                count(seen, "line 6 under the threshold", w.line8().signum() == 0);
                count(
                        seen,
                        "line 6 past the threshold",
                        w.line8().signum() > 0 && w.line16().signum() > 0);
                count(seen, "past the supplement's end", w.line16().signum() == 0);
                count(seen, "line 13 past the maximum", w.line13().compareTo(w.line14()) > 0);
                count(seen, "line 21500", w.line9().signum() > 0);
                count(seen, "split income added back", w.you().line2().signum() > 0);
                count(seen, "a spouse at the year's end", w.spouse() != null);
                count(seen, "a death with a spouse", r.finalReturn() && r.spouseNetIncome() != null);
                if (r.employmentOwedAtDeath().signum() > 0 && Boolean.TRUE.equals(r.electsRightsOrThings())) {
                    var rc = r.rightsOrThingsClaims();
                    count(
                            seen,
                            "a separate return's medical claim",
                            rc != null
                                    && rc.allowableMedicalExpenses() != null
                                    && rc.allowableMedicalExpenses().signum() > 0);
                    count(seen, "salary elected, eligible", true);
                }
            }
            if (returns.size() == 2 && eligible == 2) {
                seen.merge("a couple both eligible", 1, Integer::sum);
            }
        });
        assertThat(seen)
                .as("draws: %s", seen)
                .containsKeys(
                        "dues within the employment income",
                        "dues past the employment income",
                        "dues with no employment income",
                        "attendant care from two payers past one limit",
                        "attendant care paid by one dying in the year",
                        "employment under the floor",
                        "employment at the floor or past",
                        "age 17 employed",
                        "age 18 employed",
                        "a worksheet",
                        "line 33200 within $3 of nil",
                        "line 6 under the threshold",
                        "line 6 past the threshold",
                        "past the supplement's end",
                        "line 13 past the maximum",
                        "line 21500",
                        "split income added back",
                        "a spouse at the year's end",
                        "a death with a spouse",
                        "a separate return's medical claim",
                        "salary elected, eligible",
                        "a couple both eligible",
                        "own expenses under the threshold beside a dependant's",
                        "a final return's gifts claim past its net income",
                        "final return's claims absent beside separate return's given",
                        "separate return's claims absent beside final return's given",
                        "a final return's listed line left out beside claims given",
                        "a separate return's listed line left out beside claims given",
                        "a separate return's gifts left out beside claims given");
    }

    /**
     * A deceased's two returns' claims under s. 118.93's one total: a listed line or the separate return's gifts left
     * out beside claims given, a return's claims absent beside the other's given, and, beside the separate return's
     * claims, a final return's gifts claim past its net income. Refused households are left out.
     */
    private static void countOneTotal(PersonalTaxCase r, Map<String, Integer> seen) {
        var rc = r.rightsOrThingsClaims();
        var fc = r.finalReturnClaims();
        if (r.employmentOwedAtDeath().signum() == 0
                || !Boolean.TRUE.equals(r.electsRightsOrThings())
                || (rc == null && fc == null)) {
            return;
        }
        if (!PersonalTaxModel.refusals(r).isEmpty()) {
            return;
        }
        count(seen, "final return's claims absent beside separate return's given", fc == null);
        count(seen, "separate return's claims absent beside final return's given", rc == null);
        count(seen, "a final return's listed line left out beside claims given", fc != null && leavesALineOut(fc));
        count(seen, "a separate return's listed line left out beside claims given", rc != null && leavesALineOut(rc));
        count(
                seen,
                "a separate return's gifts left out beside claims given",
                (rc == null || rc.giftsClaimed() == null)
                        && PersonalTaxModel.totalAvailableGifts(r).signum() > 0);
        if (rc == null) {
            return;
        }
        try {
            count(
                    seen,
                    "a final return's gifts claim past its net income",
                    r.giftsClaim() != null
                            && r.giftsClaim().compareTo(FederalTaxModel.giftsLimit(RightsOrThingsModel.finalReturn(r)))
                                    > 0);
        } catch (IllegalStateException e) {
            // an election the case leaves open
        }
    }

    private static boolean leavesALineOut(PersonalTaxCase.SeparateReturnClaims claims) {
        return Stream.of(
                        claims.disabilityAmount(),
                        claims.disabilityAmountTransferredFromDependant(),
                        claims.allowableMedicalExpenses(),
                        claims.canadaEmploymentAmount(),
                        claims.homeBuyersAmount(),
                        claims.adoptionExpenses(),
                        claims.pensionAmount(),
                        claims.cppEiAmounts(),
                        claims.ontarioDisabilityAmount(),
                        claims.ontarioDependantDisabilityAmount(),
                        claims.ontarioMedicalExpenses(),
                        claims.ontarioAdoptionExpenses(),
                        claims.ontarioPensionAmount(),
                        claims.ontarioCppEiAmounts())
                .anyMatch(java.util.Objects::isNull);
    }

    private static void count(java.util.Map<String, Integer> seen, String kind, boolean reached) {
        if (reached) {
            seen.merge(kind, 1, Integer::sum);
        }
    }

    private static void countDues(PersonalTaxCase r, java.util.Map<String, Integer> seen) {
        if (r.unionDues().signum() == 0) {
            return;
        }
        String kind = r.employmentIncome().signum() == 0
                ? "dues with no employment income"
                : r.unionDues().add(r.employmentExpenses()).compareTo(r.employmentIncome()) > 0
                        ? "dues past the employment income"
                        : "dues within the employment income";
        seen.merge(kind, 1, Integer::sum);
    }

    private static void countAttendantCare(CoupleCase couple, java.util.Map<String, Integer> seen) {
        var lists = List.of(
                couple.first().ownMedicalExpenses(),
                couple.second().ownMedicalExpenses(),
                couple.first().firstChildMedicalExpenses());
        for (var list : lists) {
            var cap = list.stream()
                    .filter(e -> e.kind() == PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP)
                    .toList();
            boolean first = cap.stream()
                    .anyMatch(e -> e.payer() == PersonalTaxCase.Claimant.FIRST
                            && e.amount().compareTo(new BigDecimal("5000")) > 0);
            boolean second = cap.stream()
                    .anyMatch(e -> e.payer() == PersonalTaxCase.Claimant.SECOND
                            && e.amount().compareTo(new BigDecimal("5000")) > 0);
            count(seen, "attendant care from two payers past one limit", first && second);
            if (couple.death() != null) {
                var dying = couple.firstDies() ? PersonalTaxCase.Claimant.FIRST : PersonalTaxCase.Claimant.SECOND;
                count(
                        seen,
                        "attendant care paid by one dying in the year",
                        cap.stream().anyMatch(e -> e.payer() == dying));
            }
        }
    }

    /** The worksheet, which the case's person has. */
    private static MedicalExpenseSupplementModel.Worksheet worksheet(PersonalTaxCase c) {
        return Objects.requireNonNull(MedicalExpenseSupplementModel.worksheet(c));
    }

    /** A return's s. 118.93 claims: its federal and Ontario medical expense amounts, nothing else. */
    private static PersonalTaxCase.SeparateReturnClaims claims(String federalMedical, String ontarioMedical) {
        return PersonalTaxCase.SeparateReturnClaims.builder()
                .allowableMedicalExpenses(new BigDecimal(federalMedical))
                .ontarioMedicalExpenses(new BigDecimal(ontarioMedical))
                .canadaEmploymentAmount(BigDecimal.ZERO)
                .build();
    }

    /** A couple living together, in {@code year}; the first dies on {@code death} where given. */
    private static CoupleCase coupleOf(
            PersonalTaxCase.PersonalTaxCaseBuilder first,
            PersonalTaxCase.PersonalTaxCaseBuilder second,
            int year,
            @Nullable LocalDate death) {
        return new CoupleCase(
                first.year(year).claimsProvincialSpouseAmount(false).build(),
                second.year(year).claimsProvincialSpouseAmount(false).build(),
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                death,
                death != null,
                false,
                null,
                false,
                null);
    }

    private static BigDecimal dollars(long amount) {
        return BigDecimal.valueOf(amount);
    }

    private static PersonalTaxCase.PersonalTaxCaseBuilder child(PersonalTaxCase.PersonalTaxCaseBuilder first) {
        return first.childDisabled(true)
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build());
    }

    private static PersonalTaxCase.MedicalExpense attendantCare(PersonalTaxCase.Claimant payer, String amount) {
        return PersonalTaxCase.MedicalExpense.of(
                payer, new BigDecimal(amount), PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP);
    }

    /** 2025, each $120,000 of other income, a child of 8; the first dies on {@code death} where given. */
    private static CoupleCase couple(
            PersonalTaxCase.PersonalTaxCaseBuilder first,
            PersonalTaxCase.PersonalTaxCaseBuilder second,
            @Nullable LocalDate death) {
        var income = new BigDecimal("120000");
        return new CoupleCase(
                first.year(2025)
                        .otherIncome(income)
                        .claimsProvincialSpouseAmount(false)
                        .build(),
                second.year(2025)
                        .otherIncome(income)
                        .claimsProvincialSpouseAmount(false)
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                8,
                false,
                false,
                false,
                false,
                death,
                death != null,
                false,
                null,
                false,
                null);
    }

    /**
     * Alex, born December 1, 1961, dies June 30, 2026 with a $20,000 pension, the request giving the birth date and
     * not the age: s. 118(2) asks whether the individual "has attained the age of 65 years before the end of the year",
     * and one who dies on June 30 never reaches December 1 (Interpretation Act s. 30: not attained until the
     * anniversary begins), so 64 and no line 30100. Born March 1, 1961 instead, 65 on March 1: line 30100 the 2026
     * amount, $9,028 × 1.020 to the dollar, $9,208, the income under the threshold ($45,522 × 1.020, $46,432).
     */
    @Test
    void aDeathBeforeTheSixtyFifthBirthdayHasNoAgeAmount() {
        var before = dying(LocalDate.parse("1961-12-01"), 64)
                .pensionIncome(new BigDecimal("20000"))
                .build();
        assertThat(PersonalTaxModel.compare(before).getOrDefault("T1.30100", "0.00"))
                .isEqualTo("0.00");
        assertThat(com.jagsits.financial.common.specification.personal.PersonalTaxEngine.compare(before)
                        .getOrDefault("T1.30100", "0.00"))
                .isEqualTo("0.00");
        var after = dying(LocalDate.parse("1961-03-01"), 65)
                .pensionIncome(new BigDecimal("20000"))
                .build();
        assertThat(PersonalTaxModel.compare(after).get("T1.30100")).isEqualTo("9208.00");
        assertThat(com.jagsits.financial.common.specification.personal.PersonalTaxEngine.compare(after)
                        .get("T1.30100"))
                .isEqualTo("9208.00");
    }

    /**
     * Sam, born December 1, 2008, dies June 30, 2026 with $10,000 of pay and $3,000 of medical expenses: an "eligible
     * individual" must have "attained the age of 18 years before the end of the year" (s. 122.51(1)(b)), and Sam dies
     * at 17, so no supplement (line 45200 nil) though the earnings pass the floor.
     */
    @Test
    void aDeathBeforeTheEighteenthBirthdayHasNoSupplement() {
        var c = dying(LocalDate.parse("2008-12-01"), 17)
                .employmentIncome(new BigDecimal("10000"))
                .medicalExpenses(new BigDecimal("3000"))
                .build();
        assertThat(PersonalTaxModel.compare(c).get(MedicalExpenseSupplementModel.SUPPLEMENT))
                .isEqualTo("0.00");
        assertThat(com.jagsits.financial.common.specification.personal.PersonalTaxEngine.compare(c)
                        .get(MedicalExpenseSupplementModel.SUPPLEMENT))
                .isEqualTo("0.00");
    }

    /** A single dying June 30, 2026, the birth date given and the age (the one attained) left out of the request. */
    private static PersonalTaxCase.PersonalTaxCaseBuilder dying(LocalDate birth, int age) {
        return PersonalTaxCase.nothing()
                .year(2026)
                .age(age)
                .birthDate(birth)
                .ageLeftOut(true)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"));
    }

    /**
     * Alex dies June 30, 2025 with $7,000 of pay on the final return and $5,000 of salary owed elected onto a separate
     * return (s. 70(2)), and $3,000 of medical expenses. s. 70(2)(c) gives the separate return the deductions "to which
     * the taxpayer was entitled", the taxpayer's own as the final return works them: s. 118.2(1)'s C is 3% of the final
     * return's $7,000, $210, so $2,790 on either return (not 3% of the $5,000, $150, the separate return's own). s.
     * 118.93 holds both returns' claims to one return's, the combined $12,000: medical $3,000 − $360, $2,640, and the
     * Canada employment amount $1,471 (the lesser of 2025's $1,471 and the $12,000 of pay): $4,111. The final return
     * claiming $1,000 of medical expenses and its $1,471, the separate return's line 33200 left out takes the rest,
     * $1,640 (within the deceased's $2,790), its line 31260 none; Ontario's the same ($1,000 given on the final return:
     * left out, it would claim the $2,790 in full, past one return's $2,640, and the cap refuse it). Its basic personal
     * amount is 2025's $16,129 in full (s. 118(1) is in neither list). Claimed outright: $2,790 stands as an
     * entitlement, $2,790.01 is past it. With the final return's line 33200 given as nil and the separate return's
     * $2,640.01, the claims given alone are within the $4,111 (the request's convention: refused only past it), and
     * the final return's line 31260, left out, takes the $1,470.99 the total leaves; $4,111.01 given alone, past it, no
     * line can (a line 33200 that large is past the deceased's $2,790).
     */
    @Test
    void aSeparateReturnsMedicalThresholdIsTheFinalReturns() {
        var c = separate(2025, 50)
                .employmentIncome(new BigDecimal("7000"))
                .employmentOwedAtDeath(new BigDecimal("5000"))
                .medicalExpenses(new BigDecimal("3000"))
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(new BigDecimal("1000"))
                        .ontarioMedicalExpenses(new BigDecimal("1000"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();
        var lines = PersonalTaxModel.compare(c);
        assertThat(lines.get("T1.33200")).isEqualTo("1000.00");
        assertThat(lines.get("T1.31260")).isEqualTo("1471.00");
        assertThat(lines.get(SEPARATE + "T1.33200")).isEqualTo("1640.00");
        assertThat(lines.get(SEPARATE + "T1.31260")).isEqualTo("0.00");
        assertThat(lines.get(SEPARATE + "T1.30000")).isEqualTo("16129.00");
        var given = PersonalTaxCase.SeparateReturnClaims.builder().allowableMedicalExpenses(BigDecimal.ZERO);
        assertThat(PersonalTaxModel.refusals(withSeparate(c, given, "2790.00"))).doesNotContain(SEPARATE_MEDICAL);
        assertThat(PersonalTaxModel.refusals(withSeparate(c, given, "2790.01"))).contains(SEPARATE_MEDICAL);
        var past = withSeparate(c, given, "2640.01");
        assertThat(PersonalTaxModel.refusals(past)).isEmpty();
        assertThat(PersonalTaxModel.compare(past)).containsEntry("T1.31260", "1470.99");
    }

    /**
     * Sam, 66, dies June 30, 2025 with a $30,000 pension and no pay on the final return, and $25,000 of salary owed on
     * a separate return. The pension amount is the taxpayer's ($2,000, s. 118(3)), claimable on the separate return
     * though it has no pension income; the Canada employment amount is the lesser of $1,471 and the taxpayer's pay as
     * the final return has it, none, so nil on both returns, though one return would have had $1,471. The final return
     * giving its pension amount as nil, the separate return's left out takes the rest of one return's $3,471 in the
     * convention's order: line 31260 within the deceased's nil, none; line 31400 $2,000. The age amount the final
     * return's, 2025's $9,028 (the $30,000 under the $45,522 threshold), on both. A cent of Canada employment amount on
     * the separate return is past the entitlement.
     */
    @Test
    void aSeparateReturnTakesThePensionAmountAndNoEmploymentAmountWithoutPayOnTheFinalReturn() {
        var c = separate(2025, 66)
                .pensionIncome(new BigDecimal("30000"))
                .employmentOwedAtDeath(new BigDecimal("25000"))
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .pensionAmount(BigDecimal.ZERO)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();
        var lines = PersonalTaxModel.compare(c);
        assertThat(lines.get("T1.31400")).isEqualTo("0.00");
        assertThat(lines.get(SEPARATE + "T1.31400")).isEqualTo("2000.00");
        assertThat(lines.get(SEPARATE + "T1.31260")).isEqualTo("0.00");
        assertThat(lines.get(SEPARATE + "T1.30100")).isEqualTo("9028.00");
        var cent = c.toBuilder()
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .canadaEmploymentAmount(new BigDecimal("0.01"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(cent)).contains("rightsOrThingsReturn.claims.canadaEmploymentAmount");
    }

    /**
     * Alex, 50, dies June 30, 2026 with $10,000 of interest, $10,000 of medical expenses and $40,000 of salary owed
     * elected onto a separate return, the final return's claims given with every line left out (the request's
     * convention: each listed line left out claimed in full, the deceased's own on the final return, but together never
     * past what one return's total leaves). One return (the $40,000 in its income, $50,000 net): line 33200 $10,000
     * less the lesser of 3% of $50,000 and 2026's cap, $8,500; line 31260 the lesser of $40,000 and 2026's $1,501
     * (2025's $1,471 indexed 2.0%, $1,500.42, to the dollar): $10,001 federally. Ontario has no line 31260: $8,500 (its
     * threshold 3% of $50,000 too). The final return's own line 33200: $10,000 less 3% of $10,000, $9,700, within
     * $10,001, claimed whole; its line 31260 the lesser of $1,501 and its pay, none. The separate return's line 33200
     * takes the $301 left (within the deceased's $9,700), its line 31260 nil (the deceased's on the final return's
     * figures). Ontario: the $9,700 held to $8,500, the separate return's line 58769 nil. No refusal: the default's
     * own claims are within the total.
     */
    @Test
    void theFinalReturnsLinesLeftOutAreHeldToOneReturnsTotal() {
        var c = separate(2026, 50)
                .interest(new BigDecimal("10000"))
                .medicalExpenses(new BigDecimal("10000"))
                .employmentOwedAtDeath(new BigDecimal("40000"))
                .finalReturnClaims(
                        PersonalTaxCase.SeparateReturnClaims.builder().build())
                .build();
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();
        var lines = PersonalTaxModel.compare(c);
        assertThat(lines.get("T1.33200")).isEqualTo("9700.00");
        assertThat(lines.get("T1.31260")).isEqualTo("0.00");
        assertThat(lines.get(SEPARATE + "T1.33200")).isEqualTo("301.00");
        assertThat(lines.get(SEPARATE + "T1.31260")).isEqualTo("0.00");
        assertThat(lines.get("ON428.58769")).isEqualTo("8500.00");
        assertThat(lines.get(SEPARATE + "ON428.58769")).isEqualTo("0.00");
    }

    /**
     * The bound s. 118.93 sets a split the calculator chooses: Alex, 50, dies June 30, 2026 with $10,000 of interest,
     * $10,000 of medical expenses and $60,000 of salary owed on a separate return. s. 118.93 holds "the total of all
     * amounts deducted" under the listed provisions on all the returns to what "could be deducted ... if no separate
     * returns were filed": the total, the final return's line 33200 among the claims. One return ($70,000 net): line
     * 33200 $10,000 less 3% of $70,000, $7,900; line 31260 $1,501: $9,401 federally, Ontario's $7,900 (Taxation Act,
     * 2007 s. 8 para. 11, its own total). The final return's own line 33200 is $9,700 (3% of $10,000 off): every claim
     * there at the deceased's own passes both totals and is no lawful split. Each split the comparison takes as a bound
     * is lawful: every claim on the final return (the separate return none, or the rest) cut to the totals, line 33200
     * $9,401 and Ontario's $7,900, the separate return nil; and the $9,700 given is refused.
     */
    @Test
    void aSplitOfEveryClaimOnTheFinalReturnIsCutToOneReturnsTotal() {
        var c = separate(2026, 50)
                .interest(new BigDecimal("10000"))
                .medicalExpenses(new BigDecimal("10000"))
                .employmentOwedAtDeath(new BigDecimal("60000"))
                .build();
        var every = PersonalTaxCase.SeparateReturnClaims.builder().build();
        var none = PersonalTaxCase.SeparateReturnClaims.builder()
                .allowableMedicalExpenses(BigDecimal.ZERO)
                .canadaEmploymentAmount(BigDecimal.ZERO)
                .ontarioMedicalExpenses(BigDecimal.ZERO)
                .build();
        for (var separate : java.util.Arrays.<PersonalTaxCase.@Nullable SeparateReturnClaims>asList(none, null)) {
            var split = c.toBuilder()
                    .finalReturnClaims(every)
                    .rightsOrThingsClaims(separate)
                    .build();
            assertThat(PersonalTaxModel.refusals(split)).isEmpty();
            var lines = PersonalTaxModel.compare(split);
            assertThat(lines.get("T1.33200")).isEqualTo("9401.00");
            assertThat(lines.get("ON428.58769")).isEqualTo("7900.00");
            assertThat(lines.get(SEPARATE + "T1.33200")).isEqualTo("0.00");
            assertThat(lines.get(SEPARATE + "T1.31260")).isEqualTo("0.00");
            assertThat(lines.get(SEPARATE + "ON428.58769")).isEqualTo("0.00");
        }
        var past = c.toBuilder()
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(new BigDecimal("9700"))
                        .build())
                .rightsOrThingsClaims(none)
                .build();
        assertThat(PersonalTaxModel.refusals(past)).isNotEmpty();
    }

    /**
     * Alex, 50, dies June 30, 2026 with $10,000 of interest, $20,000 of gifts made in the year (none claimed on the
     * final return) and $40,000 of salary owed on a separate return, which claims $25,000 of the gifts. Its limit is
     * the taxpayer's (s. 118.1(1) "total gifts" (a)(ii), by s. 70(2)(c) on the income the final return has): 75% of
     * $10,000, $7,500; the claim passes it, and the pool too. The request refuses it on the claim's own field alone,
     * before any total.
     */
    @Test
    void aSeparateReturnsGiftsPastTheirLimitAreRefusedOnTheirOwnField() {
        var c = separate(2026, 50)
                .interest(new BigDecimal("10000"))
                .donations(new BigDecimal("20000"))
                .giftsClaim(BigDecimal.ZERO)
                .employmentOwedAtDeath(new BigDecimal("40000"))
                .finalReturnClaims(
                        PersonalTaxCase.SeparateReturnClaims.builder().build())
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .giftsClaimed(new BigDecimal("25000"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(c)).containsExactly("rightsOrThingsReturn.claims.giftsClaimed");
    }

    /**
     * The separate return's lines left out (the request's convention, taken as given): Sam, 71, dies June 30, 2026 with
     * $40,000 of salary (no contributions), $3,000 of medical expenses, a $2,000 tuition carry-forward and $10,000 of
     * salary owed on a separate return; the final return gives its line 33200 as nil, the separate return its line
     * 33200 as $500. One return's total ($50,000 net): line 33200 $3,000 less 3% of $50,000, $1,500; line 31260 2026's
     * $1,501; line 32300 the $2,000 (its tax takes it): $5,001. The final return: line 33200 nil as given, line 31260
     * its own $1,501 (the convention fills it, within the $3,001 the total leaves after its $2,000 of tuition), line
     * 32300 $2,000: $3,501. The separate return: $5,001 less $3,501 less its $500, $1,000, to line 31260, within the
     * deceased's $1,501 (the lesser of $1,501 and the final return's pay, not reduced by the final return's claim of
     * it) and one return's $1,501; its tuition lines nil. Ontario (no line 31260 or tuition amount since 2017): its
     * total $1,500, the final return's line 58769 left out takes it (within its own $3,000 less 3% of $40,000, $1,800),
     * the separate return's nil.
     */
    @Test
    void theSeparateReturnsLinesLeftOutTakeWhatTheTotalLeaves() {
        var c = separate(2026, 71)
                .employmentIncome(new BigDecimal("40000"))
                .medicalExpenses(new BigDecimal("3000"))
                .tuitionCarriedForward(new BigDecimal("2000"))
                .employmentOwedAtDeath(new BigDecimal("10000"))
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(BigDecimal.ZERO)
                        .build())
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(new BigDecimal("500"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();
        var lines = PersonalTaxModel.compare(c);
        assertThat(lines.get("T1.33200")).isEqualTo("0.00");
        assertThat(lines.get("T1.31260")).isEqualTo("1501.00");
        assertThat(lines.get("T1.32300")).isEqualTo("2000.00");
        assertThat(lines.get(SEPARATE + "T1.33200")).isEqualTo("500.00");
        assertThat(lines.get(SEPARATE + "T1.31260")).isEqualTo("1000.00");
        assertThat(lines.get(SEPARATE + "T1.32300")).isEqualTo("0.00");
        assertThat(lines.get("ON428.58769")).isEqualTo("1500.00");
        assertThat(lines.get(SEPARATE + "ON428.58769")).isEqualTo("0.00");
    }

    /**
     * The final return's lines left out beside the separate return's claims alone (the request's convention): Alex, 50,
     * dies June 30, 2025 with $7,000 of salary ($600 of base CPP contributions and $200 of EI premiums from it), $3,000
     * of medical expenses and $5,000 of salary owed on a separate return, which gives its lines 33200 and 58769 as nil.
     * One return ($12,000 net): line 33200 $3,000 less 3% of $12,000, $2,640; line 31260 the lesser of $1,471 and the
     * $12,000 of pay; lines 30800 and 31200 the $800: $4,911. Ontario (no line 31260): $2,640 + $800, $3,440. The final
     * return's lines, in order: line 33200 its own $3,000 less 3% of $7,000, $2,790 (within $4,911); line 31260 $1,471
     * (its $7,000 of pay); the CPP and EI amounts the $650 left of their $800. Ontario: $2,790, then the $650. The
     * separate return's lines left out take nothing: the total is used.
     */
    @Test
    void theFinalReturnsLinesLeftOutBesideTheSeparateReturnsClaimsAlone() {
        var c = separate(2025, 50)
                .employmentIncome(new BigDecimal("7000"))
                .baseCppContributions(new BigDecimal("600"))
                .eiPremiums(new BigDecimal("200"))
                .medicalExpenses(new BigDecimal("3000"))
                .employmentOwedAtDeath(new BigDecimal("5000"))
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(BigDecimal.ZERO)
                        .ontarioMedicalExpenses(BigDecimal.ZERO)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();
        var lines = PersonalTaxModel.compare(c);
        assertThat(lines.get("T1.33200")).isEqualTo("2790.00");
        assertThat(lines.get("T1.31260")).isEqualTo("1471.00");
        assertThat(new BigDecimal(lines.get("T1.30800")).add(new BigDecimal(lines.get("T1.31200"))))
                .isEqualByComparingTo("650");
        assertThat(lines.get("ON428.58769")).isEqualTo("2790.00");
        assertThat(new BigDecimal(lines.get("ON428.58240")).add(new BigDecimal(lines.get("ON428.58300"))))
                .isEqualByComparingTo("650");
        assertThat(lines.get(SEPARATE + "T1.33200")).isEqualTo("0.00");
        assertThat(lines.get(SEPARATE + "T1.31260")).isEqualTo("0.00");
        assertThat(lines.get(SEPARATE + "T1.30800, 31000 and 31200")).isEqualTo("0.00");
        assertThat(lines.get(SEPARATE + "ON428.58240, 58280 and 58300")).isEqualTo("0.00");
    }

    /**
     * s. 118.93's one total, the request's convention, a separate return's line given beside the final return's left
     * out: Alex, 40, dies June 30, 2025 with $7,000 of salary ($600 of base CPP contributions and $200 of EI premiums
     * from it), $3,000 of medical expenses and $5,000 of salary owed on a separate return, which gives its lines 33200
     * and 58769 as $500. One return ($12,000 net): line 33200 $3,000 less 3% of $12,000, $2,640; line 31260 $1,471; the
     * CPP and EI amounts $800: $4,911 (Ontario, no line 31260, $3,440). The $500 given stands; the final return's lines
     * left out fill what the total leaves beside it, $4,411, in order: line 33200 its own $2,790 (3% of $7,000 off),
     * line 31260 $1,471, the CPP and EI amounts the $150 left. Ontario's $2,940: $2,790 and $150. Nothing refused.
     */
    @Test
    void theFinalReturnsLinesLeftOutFillTheTotalBesideTheSeparateReturnsGiven() {
        var c = separate(2025, 40)
                .employmentIncome(new BigDecimal("7000"))
                .baseCppContributions(new BigDecimal("600"))
                .eiPremiums(new BigDecimal("200"))
                .medicalExpenses(new BigDecimal("3000"))
                .employmentOwedAtDeath(new BigDecimal("5000"))
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(new BigDecimal("500"))
                        .ontarioMedicalExpenses(new BigDecimal("500"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();
        var lines = PersonalTaxModel.compare(c);
        assertThat(lines.get("T1.33200")).isEqualTo("2790.00");
        assertThat(lines.get("T1.31260")).isEqualTo("1471.00");
        assertThat(new BigDecimal(lines.get("T1.30800")).add(new BigDecimal(lines.get("T1.31200"))))
                .isEqualByComparingTo("150");
        assertThat(lines.get("ON428.58769")).isEqualTo("2790.00");
        assertThat(new BigDecimal(lines.get("ON428.58240")).add(new BigDecimal(lines.get("ON428.58300"))))
                .isEqualByComparingTo("150");
        assertThat(lines.get(SEPARATE + "T1.33200")).isEqualTo("500.00");
        assertThat(lines.get(SEPARATE + "T1.30800, 31000 and 31200")).isEqualTo("0.00");
    }

    /**
     * The gifts in s. 118.93's one total (the request's convention): Alex, 60, dies June 30, 2026 with $20,000 of
     * interest, $6,000 of medical expenses, $2,000 of their own gifts and $100,000 of salary owed on a separate
     * return; the final return's gifts given as nil, the separate return's claims all left out. One return ($120,000
     * net): line 33200 $6,000 less 2026's $2,890 cap, $3,110, and line 31260 $1,501: $4,611 (Ontario's line 58769
     * $6,000 less its cap, $3,060). Its gifts credit (s. 118.1(3), the $2,000 within the $120,000 limit, under the 33%
     * band): $200 at 14% and $1,800 at 29%, $550 (Ontario, s. 9(21): $10.10 + $1,800 at 11.16%, $210.98). The final
     * return's lines: its gifts nil, the separate return's left out counted at none, so the total is $4,611 and
     * $550 at 14%, $3,928.57: line 33200 its own $6,000 less 3% of $20,000, $5,400 (Ontario's total $3,060 +
     * $4,177.82, $5,400 too). The separate return's gifts left out first: what the total then leaves of credit,
     * federally $645.54 + $550 less $5,400 at 14%, $439.54, takes $200 at 14% and $1,419.10 at 29%, $1,619.10;
     * Ontario's $154.53 + $210.98 less $5,400 at 5.05%, $92.81, takes $200 at 5.05% and $741.12 at 11.16% ($82.709,
     * a cent more past it), $941.12, the lesser. Its line 33200 then the rest: federally the room $550 less $242.92
     * (its $941.12's credit: $28 + $741.12 at 29%), $307.08, at 14% $2,193.39 (rounded down), $6,804.39 less the
     * final return's $5,400, $1,404.39; Ontario's $210.98 less $92.808992, $118.171008, at 5.05% $2,340.0199,
     * $2,340.01 rounded down, $5,400.01 less $5,400, $0.01 (first worked by hand as $0.02, the division rounded; the
     * model's run corrected the arithmetic, not the method).
     */
    @Test
    void theSeparateReturnsGiftsLeftOutTakeWhatTheTotalLeavesFirst() {
        var c = separate(2026, 60)
                .interest(new BigDecimal("20000"))
                .medicalExpenses(new BigDecimal("6000"))
                .ownGifts(new BigDecimal("2000"))
                .giftsClaim(BigDecimal.ZERO)
                .employmentOwedAtDeath(new BigDecimal("100000"))
                .rightsOrThingsClaims(
                        PersonalTaxCase.SeparateReturnClaims.builder().build())
                .build();
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();
        var lines = PersonalTaxModel.compare(c);
        assertThat(lines.get("T1.33200")).isEqualTo("5400.00");
        assertThat(lines.get("ON428.58769")).isEqualTo("5400.00");
        assertThat(RightsOrThingsModel.separateGiftsClaimed(c, RightsOrThingsModel.finalReturn(c)))
                .isEqualByComparingTo("941.12");
        assertThat(lines.get(SEPARATE + "T1.33200")).isEqualTo("1404.39");
        assertThat(lines.get(SEPARATE + "ON428.58769")).isEqualTo("0.01");
    }

    /**
     * The same Alex with $22,100 of their own gifts, the final return's gifts given as $21,000 (it deducts its limit,
     * the $20,000 of net income, s. 118.1(1) "total gifts" (a)(ii)) and the separate return's as $1,000 (of the $2,100
     * the final return leaves, within the same limit). One return's gifts credit: $28 + $21,900 at 29%, $6,379; the
     * final return's $20,000: $28 + $19,800 at 29%, $5,770; the separate return's $1,000: $28 + $800 at 29%, $260: room
     * $349, at 14% $2,492.85 (Ontario: $2,454.14 less $2,219.78 less $99.38, $134.98, at 5.05% $2,672.87). The final
     * return's line 33200 its own $5,400, within $4,611 + $2,492.85; the separate return's the rest, $1,703.85 (Ontario
     * $3,060 + $2,672.87 less $5,400, $332.87). The claims given alone (the two gifts claims, $6,030 of credit) within
     * the total ($645.54 + $6,379): nothing refused.
     */
    @Test
    void bothReturnsGiftsGivenLeaveTheirRoomToTheLines() {
        var c = separate(2026, 60)
                .interest(new BigDecimal("20000"))
                .medicalExpenses(new BigDecimal("6000"))
                .ownGifts(new BigDecimal("22100"))
                .giftsClaim(new BigDecimal("21000"))
                .employmentOwedAtDeath(new BigDecimal("100000"))
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .giftsClaimed(new BigDecimal("1000"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();
        var lines = PersonalTaxModel.compare(c);
        assertThat(lines.get("T1.33200")).isEqualTo("5400.00");
        assertThat(lines.get(SEPARATE + "T1.33200")).isEqualTo("1703.85");
        assertThat(lines.get(SEPARATE + "ON428.58769")).isEqualTo("332.87");
    }

    /**
     * Ontario's low-income credit on the separate return (Taxation Act, 2007 s. 21.1(3.1)), its formula on that
     * return's own income (s. 70(2)(b)): Alex, 50, dies June 30, 2025 with nothing on the final return and $30,000 of
     * salary owed on a separate return; Sam, the spouse, has $60,000 (no spouse amount claimed). The separate return's
     * Ontario tax: $30,000 at 5.05%, $1,515, less the basic personal amount's credit, $12,747 at 5.05%, $643.72:
     * $871.28; no surtax, and s. 8(3)'s reduction nil ($294 twice is less). D: the lesser of $875 and 5.05% of $30,000.
     * E: s. 21.1(4)'s adjusted income is ITA s. 122.6's, which adds the income of the "cohabiting spouse ... at the end
     * of the year"; Alex, dead since June, has none then (nor would on a death on December 31: the marriage ends with
     * the death, and only s. 122.7(12)(c) deems one, for the workers benefit), so E is 5% of the greater of nil
     * ($30,000 under $32,500) and nil ($30,000 under $65,000): the credit $875, held to the $871.28, nothing payable,
     * Sam's income or none: the separate return's tax its federal alone, $30,000 at 2025's 14.5% less the basic
     * personal amount's credit, $16,129 at 14.5%, $4,350 less $2,338.71, $2,011.29. (Read the other way, Sam's $60,000
     * counted: E 5% of $90,000 less $65,000, $1,250, the credit nil, $871.28 payable.)
     */
    @Test
    void theSeparateReturnsLowIncomeCreditCountsNoSpousesIncome() {
        var c = separate(2025, 50)
                .employmentOwedAtDeath(new BigDecimal("30000"))
                .supportsSpouse(true)
                .claimsSpouseAmount(false)
                .claimsProvincialSpouseAmount(false)
                .rightsOrThingsClaimsSpouseAmount(false)
                .rightsOrThingsClaimsProvincialSpouseAmount(false)
                .finalReturnClaims(
                        PersonalTaxCase.SeparateReturnClaims.builder().build());
        var earning = PersonalTaxModel.compare(
                c.spouseNetIncome(new BigDecimal("60000")).build());
        var not = PersonalTaxModel.compare(c.spouseNetIncome(BigDecimal.ZERO).build());
        assertThat(earning).containsEntry(PersonalTaxModel.RIGHTS_OR_THINGS_TAX, "2011.29");
        assertThat(not).containsEntry(PersonalTaxModel.RIGHTS_OR_THINGS_TAX, "2011.29");
        assertThat(earning).containsEntry(SEPARATE + "ON428.58040", "12747.00");
    }

    /**
     * The final return's low-income credit (Taxation Act, 2007 s. 21.1(3.1)) on the deceased's income alone: Alex, 50,
     * dies June 30, 2026 with $30,000 of salary; Sam, the spouse, has $60,000 (no spouse amount claimed). s. 122.6's
     * adjusted income adds a "cohabiting spouse ... at the end of the year" and Alex, dead by then, has none. D: the
     * lesser of $875 and 5.05% of $30,000; E: nil ($30,000 under both $32,500 and $65,000): $875, which passes the
     * Ontario tax the credit comes off ($30,000 at 5.05%, $1,515, less the basic personal amount's credit, about
     * $656, s. 8(3)'s reduction nil), so it takes all of it: line 62140 the tax before it, line 88 nil. (Sam's income
     * counted, E would be $1,250 and the credit nil.)
     */
    @Test
    void theFinalReturnsLowIncomeCreditCountsNoSpousesIncome() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .age(50)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentIncome(new BigDecimal("30000"))
                .supportsSpouse(true)
                .spouseNetIncome(new BigDecimal("60000"))
                .claimsSpouseAmount(false)
                .claimsProvincialSpouseAmount(false)
                .build();
        var lines = PersonalTaxModel.compare(c);
        assertThat(new BigDecimal(lines.get("ON428.62140"))).isGreaterThan(new BigDecimal("800"));
        assertThat(lines.get("ON428.88")).isEqualTo("0.00");
    }

    private static final String SEPARATE =
            com.jagsits.financial.common.specification.personal.RightsOrThingsModel.SEPARATE;
    private static final String SEPARATE_MEDICAL = "rightsOrThingsReturn.claims.allowableMedicalExpenses";

    /** {@code c} with the final return claiming no medical expenses and the separate return {@code medical} of them. */
    private static PersonalTaxCase withSeparate(
            PersonalTaxCase c, PersonalTaxCase.SeparateReturnClaims.SeparateReturnClaimsBuilder given, String medical) {
        return c.toBuilder()
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .allowableMedicalExpenses(BigDecimal.ZERO)
                        .ontarioMedicalExpenses(BigDecimal.ZERO)
                        .build())
                .rightsOrThingsClaims(
                        given.allowableMedicalExpenses(new BigDecimal(medical)).build())
                .build();
    }

    /** A single dying June 30 of {@code year}, the salary owed at death elected onto a separate return. */
    private static PersonalTaxCase.PersonalTaxCaseBuilder separate(int year, int age) {
        return PersonalTaxCase.nothing()
                .year(year)
                .age(age)
                .finalReturn(true)
                .dateOfDeath(LocalDate.of(year, 6, 30))
                .electsRightsOrThings(true);
    }
}
