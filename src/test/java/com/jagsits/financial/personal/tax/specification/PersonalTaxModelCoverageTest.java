package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.personal.CareCreditModel;
import com.jagsits.financial.common.specification.personal.CoupleCase;
import com.jagsits.financial.common.specification.personal.FederalTaxModel;
import com.jagsits.financial.common.specification.personal.InstalmentsModel;
import com.jagsits.financial.common.specification.personal.LossCarryBackModel;
import com.jagsits.financial.common.specification.personal.MinimumTaxModel;
import com.jagsits.financial.common.specification.personal.OntarioTaxModel;
import com.jagsits.financial.common.specification.personal.PersonalReferenceData;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import com.jagsits.financial.common.specification.personal.Step6Model;
import com.jagsits.financial.common.specification.personal.WorkersBenefitModel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Hand-worked statutory checks for the reference model's fixes and its statutory coverage across Step 6,
 * instalments, deductions, income inclusions, gifts carry-forward, child care, union/separation years, and disabled
 * children.
 */
class PersonalTaxModelCoverageTest implements WithAssertions {

    private static BigDecimal roundCent(String value) {
        return new BigDecimal(value).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal cent(Map<String, String> lines, String key) {
        return PersonalTaxModel.line(new BigDecimal(lines.get(key)));
    }

    @Test
    void part1OntarioSpouseTransferIncludesSurtax() {
        // TA 2007 s. 9(17) AA includes Ontario surtax (s. 16) on basic tax less kept credits ((2), (9), (11), (14)).
        PersonalTaxCase midSpouse = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .otherIncome(new BigDecimal("92000"))
                .disability(true)
                .build();
        // s. 6(1) tax on $92,000 in 2026: 5.05% * 53891 + 9.15% * 38109 = 2721.4955 + 3486.9735 = 6208.469
        // surtax(6208.469) = 20% * (6208.469 - 5818) = 78.09
        BigDecimal basicTax = OntarioTaxModel.taxOn(midSpouse, new BigDecimal("92000"));
        BigDecimal surtax = OntarioTaxModel.surtax(midSpouse, basicTax);
        assertThat(surtax).isEqualByComparingTo("78.09");

        // Above surtax threshold with full kept adoption and tuition carried forward, s. 9(14) leaves transferable
        // credits in taxLeft plus surtax, so AA >= Y and transferred unused amounts remain 0.00.
        PersonalTaxCase surtaxSpouse = midSpouse.toBuilder()
                .adoptionExpenses(new BigDecimal("16000"))
                .ontarioTuitionCarriedForward(new BigDecimal("100000"))
                .build();
        assertThat(OntarioTaxModel.unusedAmounts(surtaxSpouse)).isEqualByComparingTo("0.00");

        // Below surtax threshold ($25,000 income), unused age + disability amounts transfer under s. 9(17).
        PersonalTaxCase lowIncomeSpouse = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .otherIncome(new BigDecimal("25000"))
                .disability(true)
                .build();
        // basicTax = 25000 * 0.0505 = 1262.50; kept = 12989 * 0.0505 = 655.9445; AA = 606.5555 (/ 0.0505 = 12011);
        // Y = 6342 (age) + 10494 (disability) = 16836 -> Y - Z = 4825.00
        assertThat(OntarioTaxModel.unusedAmounts(lowIncomeSpouse)).isEqualByComparingTo("4825.00");
    }

    /**
     * s. 118.2(1) C's threshold is read from the stored tables for published years ($2,834 in 2025, $2,890 in 2026,
     * $2,966 in 2027) and projected from the last stored year's unrounded amount (s. 117.1(1)(a)): at 0.8% in 2028,
     * $2,965.6351089189 × 1.008 = $2,989.36, $2,989; from the rounded $2,966 it would be $2,989.73, $2,990.
     */
    @Test
    void federalMedicalThresholdReadsStoredYearsAndProjectsFromUnrounded() {
        Map<Integer, String> published = Map.of(2025, "2834", 2026, "2890", 2027, "2966");
        published.forEach((year, amount) -> assertThat(PersonalTaxModel.federalMedicalThreshold(
                        PersonalTaxCase.nothing().year(year).build()))
                .as("%d", year)
                .isEqualByComparingTo(amount));
        assertThat(PersonalTaxModel.federalMedicalThreshold(PersonalTaxCase.nothing()
                        .year(2028)
                        .inflation(new BigDecimal("0.008"))
                        .build()))
                .isEqualByComparingTo("2989");
    }

    @Test
    void part1WorkersBenefitRoundsPhaseOutToCentBeforeSubtracting() {
        // Schedule 6 rounds both phase-in (line 20/22) and phase-out (line 27) to the cent half-up before subtracting.
        PersonalTaxCase person = PersonalTaxCase.nothing()
                .year(2026)
                .age(35)
                .employmentIncome(new BigDecimal("32365.70"))
                .enhancedCppContributions(new BigDecimal("111.20"))
                .build();
        // Adjusted net income = 32365.70 - 111.20 = 32254.50
        // Phase-in max for single in 2026 (2021 $1,395 indexed): verify single() computes line(A) - line(B)
        BigDecimal cwb = WorkersBenefitModel.single(person);
        BigDecimal threshold2026 = WorkersBenefitModel.singleThreshold(person);
        BigDecimal max2026 = WorkersBenefitModel.singleMax(person);
        BigDecimal expectedPhaseOut = PersonalTaxModel.line(new BigDecimal("32254.50")
                .subtract(threshold2026)
                .max(BigDecimal.ZERO)
                .multiply(new BigDecimal("0.15")));
        assertThat(cwb).isEqualByComparingTo(max2026.subtract(expectedPhaseOut).max(BigDecimal.ZERO));
    }

    @Test
    void part1CoupleRightsOrThingsPreservesBothSupports() {
        PersonalTaxCase first = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .otherIncome(new BigDecimal("60000"))
                .employmentOwedAtDeath(new BigDecimal("5000"))
                .build();
        PersonalTaxCase second = PersonalTaxCase.nothing()
                .year(2026)
                .age(68)
                .otherIncome(new BigDecimal("2000"))
                .build();
        CoupleCase couple = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                true,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-01"),
                true,
                true,
                null,
                false,
                null,
                null,
                null,
                true);
        couple = given(
                couple,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "1501", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(true)
                        .rightsOrThingsClaimsProvincialSpouseAmount(true),
                s -> s.claimsSpouseAmount(false).claimsProvincialSpouseAmount(false));
        assertThat(couple.bothSupports()).isTrue();
        PersonalTaxCase deceased = couple.firstReturn();
        assertThat(deceased.supportsSpouse()).isTrue();
        // Both supporting leaves spouse's return with supportsSpouse=true as well
        assertThat(couple.secondReturn().supportsSpouse()).isTrue();
    }

    @Test
    void step6AndBalanceDueDayStandardAndLateYearDeath() {
        PersonalTaxCase standard = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("40000"))
                .basicAdvancedWorkersBenefit(new BigDecimal("450"))
                .advancedWorkersBenefitDisabilitySupplement(new BigDecimal("150"))
                .incomeTaxDeducted(new BigDecimal("500"))
                .cppOverpayment(new BigDecimal("100"))
                .eiOverpayment(new BigDecimal("50"))
                .instalmentsPaid(new BigDecimal("200"))
                .build();
        Step6Model.DueDay standardDue = Step6Model.balanceDueDay(standard);
        assertThat(standardDue.dueDate()).isEqualTo(LocalDate.parse("2027-04-30"));
        assertThat(standardDue.paymentDate()).isEqualTo(LocalDate.parse("2027-04-30"));

        // ACWB capped at s. 117(2.1) lesser of CWB ($300) and ACWB ($600) -> 300 added, not 600.
        Step6Model.Step6 step6Capped = Step6Model.step6(
                standard,
                new BigDecimal("1500"),
                BigDecimal.ZERO,
                new BigDecimal("500"),
                new BigDecimal("300"),
                BigDecimal.ZERO,
                new BigDecimal("400"));
        // Line 42000 1500 + line 41500 300 = 1800; line 43500 1800 + 500 = 2300.
        assertThat(step6Capped.netFederalTax()).isEqualByComparingTo("1800.00");
        assertThat(step6Capped.totalPayable()).isEqualByComparingTo("2300.00");
        assertThat(step6Capped.advancedWorkersBenefit()).isEqualByComparingTo("300.00");
        assertThat(step6Capped.provincialCredits()).isEqualByComparingTo("400.00");
        // totalCredits = 500 + 100 + 50 + 300 + 200 + 400 = 1550
        assertThat(step6Capped.totalCredits()).isEqualByComparingTo("1550.00");
        // balance = 2300 - 1550 = 750 owing
        assertThat(step6Capped.balanceOwing()).isEqualByComparingTo("750.00");
        assertThat(step6Capped.refund()).isEqualByComparingTo("0.00");

        // Refund case: large withholding (5000 + 100 + 50 + 200 - 2000 = 3350.00)
        PersonalTaxCase refundCase =
                standard.toBuilder().incomeTaxDeducted(new BigDecimal("5000")).build();
        Step6Model.Step6 refundStep6 = Step6Model.step6(
                refundCase,
                new BigDecimal("1500"),
                BigDecimal.ZERO,
                new BigDecimal("500"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO);
        assertThat(refundStep6.refund()).isEqualByComparingTo("3350.00");
        assertThat(refundStep6.balanceOwing()).isEqualByComparingTo("0.00");

        // Death Oct 31 -> standard April 30 balance-due day (ITA s. 248(1)(c))
        PersonalTaxCase octDeath = PersonalTaxCase.nothing()
                .year(2026)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-10-31"))
                .build();
        assertThat(Step6Model.balanceDueDay(octDeath).dueDate()).isEqualTo(LocalDate.parse("2027-04-30"));

        // Death Nov 24, 2026 -> 6 months later is May 24, 2027 (Victoria Day Monday!), so payment shifts to May 25
        PersonalTaxCase novDeath = PersonalTaxCase.nothing()
                .year(2026)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-11-24"))
                .build();
        Step6Model.DueDay novDue = Step6Model.balanceDueDay(novDeath);
        assertThat(novDue.dueDate()).isEqualTo(LocalDate.parse("2027-05-24"));
        assertThat(novDue.paymentDate()).isEqualTo(LocalDate.parse("2027-05-25"));

        // Death in Jan-Apr of year+1 also triggers s. 248(1)(b) 6-month rule even with finalReturn=false on year's
        // return
        PersonalTaxCase febNextDeath = PersonalTaxCase.nothing()
                .year(2026)
                .diesNextYear(true)
                .dateOfDeath(LocalDate.parse("2027-02-15"))
                .build();
        // 2027-08-15 is a Sunday -> payment shifts to Monday 2027-08-16
        Step6Model.DueDay febNextDue = Step6Model.balanceDueDay(febNextDeath);
        assertThat(febNextDue.dueDate()).isEqualTo(LocalDate.parse("2027-08-15"));
        assertThat(febNextDue.paymentDate()).isEqualTo(LocalDate.parse("2027-08-16"));
    }

    @Test
    void instalmentsAndReminderThresholdCareCreditAndDeathCutoff() {
        // Replicate instalment-reminder-threshold: $3,000.04 vs $3,000.00, $500 withheld past a nil tax in 2026: net
        // tax owing nil, not -$500 (s. 156.1(1)'s formula, s. 257)
        PersonalTaxCase alex = PersonalTaxCase.nothing()
                .year(2026)
                .incomeTaxDeducted(new BigDecimal("500"))
                .netTaxOwingLastYear(new BigDecimal("3000.04"))
                .build();
        var alexLines = PersonalTaxModel.exactLines(alex);
        var alexInst = InstalmentsModel.instalments(alex, alexLines);
        assertThat(alexInst.precedingYearsOverThreshold()).isTrue();
        assertThat(alexInst.required()).isFalse();
        assertThat(alexInst.instalments()).hasSize(4);
        assertThat(alexInst.instalments().get(0).dueDate()).isEqualTo(LocalDate.parse("2026-03-15"));
        assertThat(alexInst.instalments().get(0).paymentDate()).isEqualTo(LocalDate.parse("2026-03-16"));
        assertThat(alexInst.instalments().get(0).reminders()).isEqualByComparingTo("0.00");
        assertThat(alexInst.instalments().get(2).reminders()).isEqualByComparingTo("1500.02");

        var alexRem = InstalmentsModel.reminder(alex, alexLines);
        assertThat(alexRem.year()).isEqualTo(2027);
        assertThat(alexRem.netTaxOwing()).isEqualByComparingTo("0.00");
        assertThat(alexRem.sent()).isTrue();
        assertThat(alexRem.instalments().get(0).reminders()).isEqualByComparingTo("750.01");
        assertThat(alexRem.instalments().get(2).reminders()).isEqualByComparingTo("0.00");

        // Sam at exact $3,000.00: does NOT exceed threshold
        PersonalTaxCase sam = PersonalTaxCase.nothing()
                .year(2026)
                .incomeTaxDeducted(new BigDecimal("250"))
                .netTaxOwingLastYear(new BigDecimal("3000.00"))
                .build();
        var samLines = PersonalTaxModel.exactLines(sam);
        assertThat(InstalmentsModel.instalments(sam, samLines).precedingYearsOverThreshold())
                .isFalse();
        assertThat(InstalmentsModel.reminder(sam, samLines).sent()).isFalse();

        // Single rounding in s. 156(1)(b)(ii) + CARE credit reducing currentYear/priorYear and netTaxOwing (deemed paid
        // on the balance-due day, not after it: s. 156.1(1.1)(b), TA 2007 s. 84(1)) + death on Sep 15 excludes Sep 15
        // and Dec 15 (s. 156.1(3))
        PersonalTaxCase sepDeath = PersonalTaxCase.nothing()
                .year(2026)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-09-15"))
                .instalmentBasesLastYear(partI("5000.01"))
                .instalmentBasesYearBefore(partI("2000.01"))
                .netTaxOwingLastYear(new BigDecimal("5000.01"))
                .netTaxOwingYearBefore(new BigDecimal("2000.01"))
                .build();
        // (5000.01 - 0.5 * 2000.01) * 0.5 = 4000.005 * 0.5 = 2000.0025 -> 2000.00 (single rounding!)
        var deathStep6 = taxes(sepDeath, "4621.49", "1000.00", "580.00");
        var deathInst = InstalmentsModel.instalments(sepDeath, deathStep6);
        assertThat(deathInst.required()).isTrue();
        assertThat(deathInst.instalments()).hasSize(2);
        // currentYear = 4621.49 / 4 + (1000 - 580) / 4 = 1155.37 + 105.00 = 1260.37, each tax's quarter rounded
        // (excludes rightsOrThingsTax, the CARE credit off Ontario's)
        assertThat(deathInst.instalments().get(0).currentYear()).isEqualByComparingTo("1260.37");
        // Death in 2026 leaves no instalments in 2027, so sent = false and reminder instalments empty;
        // s. 70(2)(a) separate rights-or-things return tax is excluded from netTaxOwing and instalmentBase.
        var deathRem = InstalmentsModel.reminder(sepDeath, deathStep6);
        assertThat(deathRem.netTaxOwing()).isEqualByComparingTo("5041.49");
        assertThat(deathRem.instalments()).isEmpty();
        assertThat(deathRem.sent()).isFalse();

        // Reminder priorYear base excludes rightsOrThings (s. 70(2)(a)) and subtracts CARE credit
        PersonalTaxCase careRemCase = PersonalTaxCase.nothing()
                .year(2026)
                .netTaxOwingLastYear(BigDecimal.ZERO)
                .build();
        var careRem = InstalmentsModel.reminder(careRemCase, taxes(careRemCase, "4621.49", "1000.00", "580.00"));
        // Part I's base 4621.49 and Ontario's 420.00, a quarter each: 1155.37 + 105.00
        assertThat(careRem.instalments().get(0).priorYear()).isEqualByComparingTo("1260.37");
    }

    @Test
    void rrifPaymentsAndNote1PensionSplitting() {
        // Under 65: RRIF in total income, NOT in pension credit (line 31400)
        PersonalTaxCase under65 = PersonalTaxCase.nothing()
                .year(2026)
                .age(60)
                .rrifPayments(new BigDecimal("10000"))
                .build();
        assertThat(PersonalTaxModel.totalIncome(under65)).isEqualByComparingTo("10000");
        assertThat(PersonalTaxModel.pensionForCredit(under65)).isEqualByComparingTo("0");

        // Age 65+: RRIF IS eligible pension income
        PersonalTaxCase age65 = under65.toBuilder().age(65).build();
        assertThat(PersonalTaxModel.pensionForCredit(age65)).isEqualByComparingTo("10000");

        // T1032 Note 1: pensioner (68) has $2,000 qualified RPP + $20,000 RRIF, splits 50% ($11,000) to transferee (60)
        PersonalTaxCase pensioner = PersonalTaxCase.nothing()
                .year(2026)
                .age(68)
                .pensionIncome(new BigDecimal("2000"))
                .rrifPayments(new BigDecimal("20000"))
                .build();
        PersonalTaxCase transferee =
                PersonalTaxCase.nothing().year(2026).age(60).build();
        CoupleCase note1Couple = new CoupleCase(
                pensioner,
                transferee,
                new BigDecimal("0.5"),
                true,
                null,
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
                null);
        note1Couple = given(
                note1Couple,
                f -> f.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true),
                s -> s.claimsProvincialSpouseAmount(false));
        assertThat(note1Couple.split()).isEqualByComparingTo("11000.00");
        // Qualified = 2000 < 4000, so eligibleSplit = 0.5 * 2000 = 1000; non-eligible = 10000
        assertThat(PersonalTaxModel.pensionForCredit(note1Couple.firstReturn())).isEqualByComparingTo("11000.00");
        assertThat(PersonalTaxModel.pensionForCredit(note1Couple.secondReturn()))
                .isEqualByComparingTo("1000.00");
        var secondLines = PersonalTaxModel.exactLines(note1Couple.secondReturn());
        assertThat(cent(secondLines, "T1.31400")).isEqualByComparingTo("1000.00");
        assertThat(cent(secondLines, "ON428.58360")).isEqualByComparingTo("1000.00");

        // When qualified >= $4,000, transferee gets full $2,000 pension credit even under 65
        CoupleCase note1Over4000 = note1Couple.withPeople(
                pensioner.toBuilder().pensionIncome(new BigDecimal("4000")).build(), transferee);
        assertThat(PersonalTaxModel.pensionForCredit(note1Over4000.secondReturn()))
                .isEqualByComparingTo("12000.00");
        assertThat(cent(PersonalTaxModel.exactLines(note1Over4000.secondReturn()), "T1.31400"))
                .isEqualByComparingTo("2000.00");

        // Under-65 pensioner: RRIF is excluded from splittable pension income; only RPP pensionIncome splits
        PersonalTaxCase youngPensioner = PersonalTaxCase.nothing()
                .year(2026)
                .age(60)
                .pensionIncome(new BigDecimal("10000"))
                .rrifPayments(new BigDecimal("20000"))
                .build();
        assertThat(note1Couple.withPeople(youngPensioner, transferee).split()).isEqualByComparingTo("5000.00");

        // monthsMarried = 3 prorates s. 60.03(1) B/C to 3/12: 60000 * 0.5 * 3/12 = 7500.00
        PersonalTaxCase threeMonths = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .pensionIncome(new BigDecimal("60000"))
                .monthsMarried(3)
                .build();
        assertThat(note1Couple
                        .withPeople(
                                threeMonths,
                                transferee.toBuilder().monthsMarried(3).build())
                        .split())
                .isEqualByComparingTo("7500.00");

        // Union on 2026-06-01 with transferee dying 2026-09-15 -> married June..Sep (4 months) of pensioner's 12-month
        // year (4/12): 90000 * 0.5 * 4 / 12 = 15000.00; with pensioner dying 2026-09-15 -> 4/9 = 20000.00
        PersonalTaxCase unionDeathP = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .pensionIncome(new BigDecimal("90000"))
                .unionDate(LocalDate.parse("2026-06-01"))
                .build();
        CoupleCase unionTransfereeDeath = new CoupleCase(
                unionDeathP,
                transferee.toBuilder().unionDate(LocalDate.parse("2026-06-01")).build(),
                new BigDecimal("0.5"),
                true,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-09-15"),
                false,
                true,
                null,
                false,
                null);
        assertThat(unionTransfereeDeath.split()).isEqualByComparingTo("15000.00");

        CoupleCase unionPensionerDeath = new CoupleCase(
                unionDeathP,
                transferee.toBuilder().unionDate(LocalDate.parse("2026-06-01")).build(),
                new BigDecimal("0.5"),
                true,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-09-15"),
                true,
                true,
                null,
                false,
                null);
        assertThat(unionPensionerDeath.split()).isEqualByComparingTo("20000.00");
    }

    @Test
    void carryingChargesShareholderLoanRepaidAndRrspIncome() {
        // Replicate carrying-charges + AMT carrying-charges + s. 20(1)(j) shareholder loan repayment
        PersonalTaxCase c = PersonalTaxCase.nothing()
                .year(2026)
                .capitalGains(new BigDecimal("1000000"))
                .carryingCharges(new BigDecimal("20000"))
                .shareholderLoanRepaid(new BigDecimal("10000"))
                .rrspIncome(new BigDecimal("15000"))
                .build();
        // taxableCapitalGains = 500000, + rrspIncome 15000 = 515000 total income; netIncome = 515000 - 30000 = 485000
        assertThat(PersonalTaxModel.totalIncome(c)).isEqualByComparingTo("515000");
        assertThat(PersonalTaxModel.netIncome(c)).isEqualByComparingTo("485000");
        // RRSP income is NOT eligible pension income
        assertThat(PersonalTaxModel.pensionForCredit(c)).isEqualByComparingTo("0");
        // AMT: full 1,000,000 capital gain + 15,000 RRSP - 50% carrying charges (10,000) - 100% shareholder loan
        // (10,000)
        // = 995,000
        assertThat(MinimumTaxModel.adjustedTaxableIncome(c)).isEqualByComparingTo("995000");
    }

    @Test
    void netFederalSupplementsOasRecoveryForeignShareAndNonCapitalLoss() {
        // Replicate oas-recovery-supplements exact figures
        PersonalTaxCase sam = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .pensionIncome(new BigDecimal("160000"))
                .oasPension(new BigDecimal("9000"))
                .netFederalSupplements(new BigDecimal("3000"))
                .build();
        var lines = PersonalTaxModel.exactLines(sam);
        assertThat(cent(lines, PersonalTaxModel.TOTAL_INCOME)).isEqualByComparingTo("172000.00");
        assertThat(cent(lines, "T1.23500")).isEqualByComparingTo("11501.55");
        assertThat(cent(lines, PersonalTaxModel.NET_INCOME)).isEqualByComparingTo("160498.45");
        assertThat(cent(lines, "T1.25000")).isEqualByComparingTo("498.45");
        assertThat(cent(lines, PersonalTaxModel.TAXABLE_INCOME)).isEqualByComparingTo("160000.00");
        assertThat(cent(lines, "T1.42000")).isEqualByComparingTo("28775.25");
        assertThat(cent(lines, "ON428.88")).isEqualByComparingTo("16175.87");
        assertThat(cent(lines, "ON428.90")).isEqualByComparingTo("16925.87");
        // AMT keeps 100% of s. 110(1)(f)(ii) deduction: 160,000 adjusted taxable income
        assertThat(MinimumTaxModel.adjustedTaxableIncome(sam)).isEqualByComparingTo("160000.00");

        // s. 111(8) E(b) preserves rental loss when netFederalSupplements matches s. 3(c), and s. 126(1) subtracts
        // line 25000 in foreignShare
        PersonalTaxCase lossWithGis = PersonalTaxCase.nothing()
                .year(2026)
                .interest(new BigDecimal("10000"))
                .rentalIncome(new BigDecimal("-5000"))
                .foreignIncome(new BigDecimal("10000"))
                .foreignTaxPaid(new BigDecimal("1500"))
                .netFederalSupplements(new BigDecimal("3000"))
                .build();
        // s. 3(c) = 10000 + 3000 - 5000 = 8000; E(b) = 0 + 3000 = 3000 -> nonCapitalLoss = 0; foreignShare base =
        // (13000 - 5000) - 3000 = 5000 -> qualifying 10000 / 5000, uncapped (s. 126(1)(b)'s proportion): 2
        assertThat(PersonalTaxModel.foreignShare(lossWithGis)).isEqualByComparingTo("2");
        PersonalTaxCase pureGisRentalLoss = PersonalTaxCase.nothing()
                .year(2026)
                .rentalIncome(new BigDecimal("-5000"))
                .interest(new BigDecimal("2000"))
                .netFederalSupplements(new BigDecimal("3000"))
                .build();
        // totalIncome = 0, rentalLoss = 5000, incomeUnderThreeC = 0, E = 5000 + 3000 = 8000? Wait:
        // s. 3(c) takes 2000 + 3000 = 5000 (without rentalLoss), E = rentalLoss(5000) + line25000(3000) = 8000 ->
        // nonCapitalLoss = 8000 - 5000 = 3000 (net loss 3000 of 5000 rental loss against 2000 interest)!
        assertThat(PersonalTaxModel.nonCapitalLoss(pureGisRentalLoss)).isEqualByComparingTo("3000");
    }

    @Test
    void cppDisabilityBenefitsInChildCareEarnedIncomeNotWorkersBenefit() {
        PersonalTaxCase c = PersonalTaxCase.nothing()
                .year(2026)
                .cppBenefits(new BigDecimal("15000"))
                .cppDisabilityBenefits(new BigDecimal("15000"))
                .childAge(4)
                .childCareExpenses(new BigDecimal("6000"))
                .build();
        assertThat(PersonalTaxModel.childCareDeduction(c)).isEqualByComparingTo("6000.00");
        assertThat(WorkersBenefitModel.single(c)).isEqualByComparingTo("0.00");
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();

        PersonalTaxCase invalid =
                c.toBuilder().cppDisabilityBenefits(new BigDecimal("16000")).build();
        assertThat(PersonalTaxModel.refusals(invalid)).contains("cppDisabilityBenefits");
    }

    @Test
    void diesNextYearGiftsAndCarriedInNetCapitalLossesAndAmt() {
        PersonalTaxCase c = PersonalTaxCase.nothing()
                .year(2026)
                .diesNextYear(true)
                .otherIncome(new BigDecimal("100000"))
                .capitalGains(new BigDecimal("-10000"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("40000")))
                .donations(new BigDecimal("100000"))
                .netCapitalLossForYearClaimed(BigDecimal.ZERO)
                .build();
        assertThat(FederalTaxModel.giftsLimit(c)).isEqualByComparingTo("100000");
        assertThat(PersonalTaxModel.netCapitalLossesClaimed(c)).isEqualByComparingTo("40000");
        assertThat(PersonalTaxModel.taxableIncome(c)).isEqualByComparingTo("60000");
        // s. 111(2)(a): the year's own net capital loss, 5,000, after the 40,000 carried in (s. 111(3)(b)(ii)); left
        // out, the room (60,000) takes it whole: 45,000, taxable income 55,000.
        PersonalTaxCase ownLeftOut =
                c.toBuilder().netCapitalLossForYearClaimed(null).build();
        assertThat(PersonalTaxModel.netCapitalLossesClaimed(ownLeftOut)).isEqualByComparingTo("45000");
        assertThat(PersonalTaxModel.taxableIncome(ownLeftOut)).isEqualByComparingTo("55000");
        // Minimum tax still applies in diesNextYear (only finalReturn is exempt under s. 127.55(c))
        PersonalTaxCase amtCase = PersonalTaxCase.nothing()
                .year(2026)
                .diesNextYear(true)
                .capitalGains(new BigDecimal("1000000"))
                .build();
        assertThat(MinimumTaxModel.minimumAmount(
                        amtCase, FederalTaxModel.regular(amtCase).credits()))
                .isGreaterThan(BigDecimal.ZERO);
    }

    /**
     * s. 118.1(3), "such amount as the individual claims": a final return's claim past what its federal tax can use is
     * line 34000 all the same, its federal credit past the tax unused (T1 line 42000 nil, not below), and the Taxation
     * Act, 2007 s. 9(21)'s credit is on "that part of the individual's total gifts ... used to determine the amount
     * deducted" (JJ): the whole claim. $80,000 of interest in 2026, a $60,000 gift, $37,336.43 claimed (the
     * final-return-gifts-past-the-federal-need scenario's): Ontario's credit $200 at 5.05% = $10.10 and $37,136.43 at
     * 11.16% = $4,144.43; $5,110.47 less $655.94 and $4,154.53 leaves $300.00, which the s. 20 reduction ($600 less it)
     * takes; the $750 health premium alone is left.
     */
    @Test
    void finalReturnGiftsPastTheFederalTaxCutTheProvincial() {
        PersonalTaxCase c = PersonalTaxCase.nothing()
                .year(2026)
                .age(60)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .interest(new BigDecimal("80000"))
                .donations(new BigDecimal("60000"))
                .giftsClaim(new BigDecimal("37336.43"))
                .build();
        assertThat(FederalTaxModel.giftsClaimed(c)).isEqualByComparingTo("37336.43");
        assertThat(new BigDecimal(FederalTaxModel.lines(c).get("T1.42000"))).isEqualByComparingTo("0");
        var ontario = OntarioTaxModel.lines(c);
        assertThat(new BigDecimal(ontario.get("ON428.58969"))).isEqualByComparingTo("4154.53");
        assertThat(new BigDecimal(ontario.get("ON428.80"))).isEqualByComparingTo("300.00");
        assertThat(new BigDecimal(ontario.get("ON428.88"))).isEqualByComparingTo("0");
        assertThat(new BigDecimal(ontario.get("ON428.90"))).isEqualByComparingTo("750");
    }

    @Test
    void donationsCarryForwardFifoOwnBeforePoolAndExpired() {
        // Replicate own-gifts-and-pool-past-provincial-floor (FIFO own before pool per year, oldest first)
        PersonalTaxCase sam = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("35000"))
                .ownGifts(new BigDecimal("3000"))
                .ownGiftsCarriedForward(Map.of(
                        2020,
                        new BigDecimal("999"),
                        2021,
                        new BigDecimal("100"),
                        2022,
                        new BigDecimal("500"),
                        2024,
                        new BigDecimal("4000")))
                .donations(new BigDecimal("1000"))
                .donationsCarriedForward(Map.of(2024, new BigDecimal("2000")))
                .build();
        // 2020 expired already (>5y before); 2021 is 5y before (consumed first or expires);
        // With 2021 $100 consumed before 2022: the claim the least cent whose written credit brings the tax to nil:
        PersonalTaxCase scenarioSam = sam.toBuilder()
                .ownGiftsCarriedForward(Map.of(2022, new BigDecimal("500"), 2024, new BigDecimal("4000")))
                .build();
        BigDecimal claimed = FederalTaxModel.giftsClaimed(scenarioSam);
        assertThat(claimed).isEqualByComparingTo("9057.64");
        var carried = PersonalTaxModel.donationsCarried(scenarioSam, new BigDecimal("9057.64"));
        assertThat(carried.expired()).isEqualByComparingTo("0");
        assertThat(carried.ownDonations()).containsExactlyEntriesOf(Map.of(2026, new BigDecimal("442.36")));
        assertThat(carried.donations()).containsKey(2026);
        assertThat(carried.donations().get(2026)).isEqualByComparingTo("1000");

        // Expiry of year - 5 (2021) when not fully claimed
        PersonalTaxCase expiring = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("35000"))
                .ownGiftsCarriedForward(Map.of(2021, new BigDecimal("500")))
                .donationsCarriedForward(Map.of(2021, new BigDecimal("300")))
                .giftsClaim(new BigDecimal("200"))
                .build();
        var expCarried = PersonalTaxModel.donationsCarried(expiring);
        assertThat(expCarried.expired()).isEqualByComparingTo("600");
        assertThat(expCarried.ownDonations()).isEmpty();
        assertThat(expCarried.donations()).isEmpty();

        // Couple gift refusals when both draw past pool, each claim within its return's limit (75% of $10,000)
        CoupleCase couple = new CoupleCase(
                PersonalTaxCase.nothing()
                        .interest(new BigDecimal("10000"))
                        .ownGifts(new BigDecimal("500"))
                        .donations(new BigDecimal("1000"))
                        .giftsClaim(new BigDecimal("1200"))
                        .build(),
                PersonalTaxCase.nothing()
                        .interest(new BigDecimal("10000"))
                        .ownGifts(new BigDecimal("300"))
                        .giftsClaim(new BigDecimal("700"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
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
                null);
        // Pool used = (1200 - 500) + (700 - 300) = 700 + 400 = 1100 > 1000 -> both refused
        assertThat(couple.giftsRefusals()).containsExactly("people[0].giftsClaimed", "people[1].giftsClaimed");

        // s. 118.1(1) "total charitable gifts", "total gifts" (a)(iii): the first, on $20,000 of income, claims the
        // $14,000 of their own and the household's $2,000, and deducts to line 9's limit, $15,000: $1,000 of the
        // household's. The $1,000 it doesn't deduct is the second's to claim; a cent past it overdraws the household's.
        CoupleCase pastTheLimit = couple.withPeople(
                PersonalTaxCase.nothing()
                        .interest(new BigDecimal("20000"))
                        .ownGifts(new BigDecimal("14000"))
                        .donations(new BigDecimal("2000"))
                        .giftsClaim(new BigDecimal("16000"))
                        .build(),
                PersonalTaxCase.nothing()
                        .interest(new BigDecimal("10000"))
                        .giftsClaim(new BigDecimal("1000"))
                        .build());
        assertThat(pastTheLimit.giftsRefusals()).isEmpty();
        assertThat(given(pastTheLimit, f -> f, s -> s.giftsClaim(new BigDecimal("1000.01")))
                        .giftsRefusals())
                .containsExactly("people[0].giftsClaimed", "people[1].giftsClaimed");

        // Household FIFO across both spouses: 2021 own + pool expires after each claims their share
        CoupleCase fifoCouple = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("100000"))
                        .ownGiftsCarriedForward(Map.of(2021, new BigDecimal("200"), 2024, new BigDecimal("500")))
                        .donationsCarriedForward(Map.of(2021, new BigDecimal("300")))
                        .giftsClaim(new BigDecimal("400"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("100000"))
                        .ownGiftsCarriedForward(Map.of(2021, new BigDecimal("100")))
                        .ownGifts(new BigDecimal("600"))
                        .donations(new BigDecimal("800"))
                        .giftsClaim(new BigDecimal("200"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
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
                null);
        fifoCouple = given(
                fifoCouple,
                f -> f.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true),
                s -> s.claimsProvincialSpouseAmount(false));
        // 2021: first own=200 used (0 left), second own=100 used (0 left), pool=300 -> first draws 200, second draws
        // 100 -> 0 left!
        // Remaining: first own 2024=500, second own 2026=600, pool 2026=800, expired=0
        var hhCarried = fifoCouple.donationsCarried();
        assertThat(hhCarried.expired()).isEqualByComparingTo("0");
        assertThat(hhCarried.firstOwnDonations()).containsExactlyEntriesOf(Map.of(2024, new BigDecimal("500")));
        assertThat(hhCarried.secondOwnDonations()).containsExactlyEntriesOf(Map.of(2026, new BigDecimal("600")));
        assertThat(hhCarried.donations()).containsExactlyEntriesOf(Map.of(2026, new BigDecimal("800")));
    }

    @Test
    void coupleDonationsCarriedPreservesPoolNeededBySecondSpouse() {
        // 2027 couple where first has $0.00 need from shared pool (later own gifts 2024/2026 exceed claim) while
        // second requires the entire $0.02 pool across 2023 and 2025: first must not consume the 2023 $0.01 pool slot.
        PersonalTaxCase first = PersonalTaxCase.nothing()
                .year(2027)
                .otherIncome(new BigDecimal("100000"))
                .ownGiftsCarriedForward(Map.of(2024, new BigDecimal("5355.26"), 2026, new BigDecimal("2048.71")))
                .donationsCarriedForward(Map.of(2023, new BigDecimal("0.01"), 2025, new BigDecimal("0.01")))
                .giftsClaim(new BigDecimal("1937.89"))
                .build();
        PersonalTaxCase second = PersonalTaxCase.nothing()
                .year(2027)
                .otherIncome(new BigDecimal("100000"))
                .ownGiftsCarriedForward(Map.of(2023, new BigDecimal("7026.61")))
                .ownGifts(new BigDecimal("5551.82"))
                .giftsClaim(new BigDecimal("12578.45"))
                .build();
        CoupleCase couple = new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                true,
                null,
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
                null);
        couple = given(
                couple,
                f -> f.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true),
                s -> s.claimsProvincialSpouseAmount(false));
        assertThat(couple.giftsRefusals()).isEmpty();
        var carried = couple.donationsCarried();
        assertThat(carried.expired()).isEqualByComparingTo("0.00");
        assertThat(carried.donations()).isEmpty();
        assertThat(carried.secondOwnDonations()).isEmpty();
        assertThat(carried.firstOwnDonations())
                .containsExactlyInAnyOrderEntriesOf(
                        Map.of(2024, new BigDecimal("3417.37"), 2026, new BigDecimal("2048.71")));
    }

    @Test
    void childCareEqualIncomesElectedAndWeeksAndDisabledChildCap() {
        // Replicate child-care-equal-incomes-elected
        PersonalTaxCase alex = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("50000"))
                .enhancedCppContributions(new BigDecimal("465"))
                .childCareExpenses(new BigDecimal("6000"))
                .weeksSupportingPersonUnavailable(10)
                .childCareElectedHigherIncomeFirst(true)
                .build();
        PersonalTaxCase sam = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("50000"))
                .enhancedCppContributions(new BigDecimal("465"))
                .build();
        CoupleCase elected = new CoupleCase(
                alex,
                sam,
                BigDecimal.ZERO,
                true,
                null,
                4,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        elected = given(
                elected,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var r1 = elected.firstReturn();
        var r2 = elected.secondReturn();
        assertThat(PersonalTaxModel.childCareDeduction(r1)).isEqualByComparingTo("2000.00");
        assertThat(PersonalTaxModel.childCareDeduction(r2)).isEqualByComparingTo("4000.00");
        assertThat(CareCreditModel.single(r1)).isEqualByComparingTo("580.00");
        assertThat(CareCreditModel.single(r2)).isEqualByComparingTo("1160.00");

        // No election -> both deduct 0 under s. 63(2.1)
        CoupleCase noElection = elected.withPeople(
                alex.toBuilder().childCareElectedHigherIncomeFirst(null).build(), sam);
        noElection = given(
                noElection,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().build()),
                s -> s.claimsProvincialSpouseAmount(false));
        assertThat(PersonalTaxModel.childCareDeduction(noElection.firstReturn()))
                .isEqualByComparingTo("0.00");
        assertThat(PersonalTaxModel.childCareDeduction(noElection.secondReturn()))
                .isEqualByComparingTo("0.00");

        // s. 63(1)(e)-(f) subtracts higherDeducted from min(2/3 earned, annual)
        PersonalTaxCase lowerLowEarned = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("9000"))
                .build();
        CoupleCase lowEarnedCouple = new CoupleCase(
                alex,
                lowerLowEarned,
                BigDecimal.ZERO,
                true,
                null,
                4,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        lowEarnedCouple = given(
                lowEarnedCouple,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().build()),
                s -> s.claimsProvincialSpouseAmount(false));
        // higherDeducted = $2,000; lower 2/3 * 9000 = 6000 -> min(6000, 8000) - 2000 = $4,000 -> expenses left $4,000
        assertThat(PersonalTaxModel.childCareDeduction(lowEarnedCouple.secondReturn()))
                .isEqualByComparingTo("4000.00");

        // Disabled child annual limit $11,000 -> periodic $275/week
        PersonalTaxCase disabledCare = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("80000"))
                .childAge(10)
                .childDisabled(true)
                .childCareExpenses(new BigDecimal("11000"))
                .build();
        assertThat(PersonalTaxModel.childCareDeduction(disabledCare)).isEqualByComparingTo("11000.00");
    }

    @Test
    void unionYearAndSeparationYearAndSeparationIncome() {
        // 1. spouse-amount-separation-year (with prorated OAS recovery check too)
        PersonalTaxCase samSep = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .interest(new BigDecimal("20000"))
                .separationIncome(PersonalTaxCase.SeparationIncome.of(new BigDecimal("5000")))
                .build();
        PersonalTaxCase alexSep = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .interest(new BigDecimal("50000"))
                .supportsSpouse(true)
                .separatedInYear(true)
                .noSpouseAtYearEnd(true)
                .spouseNetIncome(PersonalTaxModel.marriedPeriodSpouseIncome(samSep))
                .claimsSpouseAmount(true)
                .claimsProvincialSpouseAmount(true)
                .build();
        var alexSepLines = PersonalTaxModel.exactLines(alexSep);
        assertThat(cent(alexSepLines, "T1.42000")).isEqualByComparingTo("3093.44");
        assertThat(cent(alexSepLines, "ON428.88")).isEqualByComparingTo("1508.89");
        assertThat(cent(alexSepLines, "ON428.90")).isEqualByComparingTo("2108.89");

        // Verify RRSP and prorated OAS recovery in marriedPeriodSpouseIncome
        PersonalTaxCase oasSepSpouse = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .pensionIncome(new BigDecimal("100000"))
                .oasPension(new BigDecimal("9000"))
                .rrspDeduction(new BigDecimal("5000"))
                .separationIncome(new PersonalTaxCase.SeparationIncome(
                        new BigDecimal("40000"), new BigDecimal("5000"), new BigDecimal("3000")))
                .build();
        // adjustedIncome = 109000 - 5000 = 104000; recovery = 0.15 * (104000 - 95323) = 1301.55
        // prorated recovery = 1301.55 * 3000 / 9000 = 433.85; C.1 = 40000 - 5000 - 433.85 = 34566.15
        assertThat(PersonalTaxModel.marriedPeriodSpouseIncome(oasSepSpouse)).isEqualByComparingTo("34566.15");

        // 2. eligible-dependant-union-year
        PersonalTaxCase uAlex = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .interest(new BigDecimal("40000"))
                .monthsMarried(7)
                .unionDate(LocalDate.parse("2026-06-15"))
                .build();
        PersonalTaxCase uSam = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .interest(new BigDecimal("50000"))
                .monthsMarried(7)
                .unionDate(LocalDate.parse("2026-06-15"))
                .build();
        CoupleCase unionEligible = new CoupleCase(
                uAlex,
                uSam,
                BigDecimal.ZERO,
                false,
                null,
                8,
                false,
                false,
                false,
                false,
                null,
                false,
                false,
                null,
                false,
                false);
        unionEligible = given(
                unionEligible,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s);
        var uSamLines = PersonalTaxModel.exactLines(unionEligible.secondReturn());
        assertThat(cent(uSamLines, "T1.30400")).isEqualByComparingTo("16452.00");
        assertThat(cent(uSamLines, "T1.42000")).isEqualByComparingTo("2393.44");
        assertThat(cent(uSamLines, "ON428.58160")).isEqualByComparingTo("11029.00");
        assertThat(cent(uSamLines, "ON428.80")).isEqualByComparingTo("395.91");
        assertThat(cent(uSamLines, "ON428.90")).isEqualByComparingTo("1516.18");

        // 3. child-caregiver-union-year: Alex chooses (a) over (b)+(b.1) because (a) is $1,000 more
        PersonalTaxCase cgAlex = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .interest(new BigDecimal("80000"))
                .monthsMarried(7)
                .unionDate(LocalDate.parse("2026-06-01"))
                .childNetIncome(new BigDecimal("1000"))
                .build();
        PersonalTaxCase cgSam = PersonalTaxCase.nothing()
                .year(2026)
                .age(40)
                .monthsMarried(7)
                .unionDate(LocalDate.parse("2026-06-01"))
                .build();
        CoupleCase unionCg = new CoupleCase(
                cgAlex,
                cgSam,
                BigDecimal.ZERO,
                true,
                null,
                10,
                true,
                true,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                true);
        unionCg = given(
                unionCg,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().claimantIds(List.of(FIRST)).build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var cgLines = PersonalTaxModel.exactLines(unionCg.firstReturn());
        assertThat(cent(cgLines, "T1.30300")).isEqualByComparingTo("19192.00");
        assertThat(cent(cgLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(cgLines, "T1.30500")).isEqualByComparingTo("0.00");
        assertThat(roundCent(cgLines.get("T1.42000"))).isEqualByComparingTo("7605.85");
        assertThat(cent(cgLines, "ON428.90")).isEqualByComparingTo("4647.56");
    }

    @Test
    void disabledChildCreditSupplementCareClawbackAndOntarioReduction() {
        // Replicate spouse-transfer-past-first-bracket exact figures with two disabled children
        PersonalTaxCase alex = PersonalTaxCase.nothing()
                .year(2026)
                .age(50)
                .otherIncome(new BigDecimal("100000"))
                .build();
        PersonalTaxCase sam = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .otherIncome(new BigDecimal("62000"))
                .disability(true)
                .secondChildAge(12)
                .secondChildDisabled(true)
                .build();
        CoupleCase couple = new CoupleCase(
                        sam,
                        alex,
                        BigDecimal.ZERO,
                        false,
                        null,
                        10,
                        false,
                        false,
                        false,
                        false,
                        null,
                        false,
                        false,
                        null,
                        false,
                        true,
                        null,
                        true)
                .withPeople(sam.toBuilder().childDisabled(true).build(), alex);
        couple = given(
                couple,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().claimantIds(List.of(FIRST))
                                .disabilityClaimant(FIRST)
                                .build())
                        .secondChildClaims(claims().claimantIds(List.of(FIRST))
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        // Sam claims both children 10 & 12 disabled -> federal T1.31800 = 2 * (10341 + 6032) = 32746
        var samLines = PersonalTaxModel.exactLines(couple.firstReturn());
        var alexLines = PersonalTaxModel.exactLines(couple.secondReturn());
        assertThat(cent(samLines, "T1.31800")).isEqualByComparingTo("32746.00");
        assertThat(cent(alexLines, "T1.32600")).isEqualByComparingTo("13138.44");
        assertThat(cent(alexLines, "T1.42000")).isEqualByComparingTo("12553.35");
        assertThat(cent(alexLines, "ON428.90")).isEqualByComparingTo("7127.84");
        assertThat(cent(samLines, "ON428.80")).isEqualByComparingTo("208.77");
        assertThat(cent(samLines, "ON428.90")).isEqualByComparingTo("782.46");

        // Disabled child with care expenses above threshold reducing under-18 supplement (federal $3,533, Ontario
        // threshold indexed from $2,451 in 2009)
        PersonalTaxCase withCare = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("80000"))
                .childAge(10)
                .childDisabled(true)
                .childCareExpenses(new BigDecimal("5000"))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        BigDecimal fedThreshold = PersonalReferenceData.federalAmount(
                withCare, PersonalReferenceData.FederalYear::disabilityCareThreshold);
        BigDecimal fedSupp =
                PersonalReferenceData.federalAmount(withCare, PersonalReferenceData.FederalYear::disabilitySupplement);
        BigDecimal fedBase =
                PersonalReferenceData.federalAmount(withCare, PersonalReferenceData.FederalYear::disability);
        BigDecimal expectedFedChild = fedBase.add(fedSupp.subtract(new BigDecimal("5000").subtract(fedThreshold)));
        var withCareLines = PersonalTaxModel.exactLines(withCare);
        assertThat(cent(withCareLines, "T1.31800")).isEqualByComparingTo(expectedFedChild);

        // Single person with age-8 disabled child (not infirm): Ontario reduction still includes both B and C (s.
        // 20(7)(b))
        PersonalTaxCase singleDisabledChild = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("25000"))
                .childAge(8)
                .childDisabled(true)
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        BigDecimal personalAmount =
                OntarioTaxModel.personalAmount(singleDisabledChild, PersonalTaxModel.netIncome(singleDisabledChild));
        BigDecimal expectedReductionBase = PersonalReferenceData.ontarioAmount(
                        singleDisabledChild, PersonalReferenceData.OntarioYear::basicReduction)
                .add(PersonalReferenceData.ontarioAmount(
                                singleDisabledChild, PersonalReferenceData.OntarioYear::dependantReduction)
                        .multiply(BigDecimal.TWO));
        assertThat(personalAmount).isEqualByComparingTo(expectedReductionBase);

        // Deceased final return + separate rights-or-things return sharing disabled child's s. 118.3(2) amount
        PersonalTaxCase deathChild = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .interest(new BigDecimal("10000"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("30000"))
                .childAge(10)
                .childDisabled(true)
                .claimsProvincialSpouseAmount(false)
                .electsRightsOrThings(true)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "16373", "0", "1501", "0", "0", "16615", "0"))
                .rightsOrThingsClaimsSpouseAmount(false)
                .rightsOrThingsClaimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .rightsOrThingsEligibleDependantClaimant(FIRST)
                        .rightsOrThingsProvincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        var deathChildLines = PersonalTaxModel.exactLines(deathChild);
        // $10,000 interest needs $0 of child's $16,373 disability amount (s. 118.93 shifts all of it to separate
        // return),
        // reducing separate return's federal tax on $30,000 ($4,200 - 14%*(16452+1501+16373) = 0 -> $0 tax)!
        assertThat(cent(deathChildLines, "T1.31800")).isEqualByComparingTo("0.00");
        assertThat(cent(deathChildLines, PersonalTaxModel.RIGHTS_OR_THINGS_TAX)).isEqualByComparingTo("0.00");
    }

    @Test
    void nonCapitalLossIncludesInvestmentPropertyLossPastInvestmentIncome() {
        // Minimal survey case (ITA s. 111(8) "non-capital loss" E(a), s. 9(2), s. 20(1)(c), s. 3(a)-(d)):
        // Investment income = 1.00 * 1.38 = 1.38; carryingCharges = 6503.63 -> investment property loss = 6502.25.
        // Non-investment s. 3(a) = 12798.30 + 2.00 + 2.00 + 1648.54 = 14450.84; rrspDeduction = 33711.01 -> s. 3(c) =
        // 0.
        // E(a) = 6502.25, E(b) = 1648.54 (line 25000), F = 0 -> nonCapitalLoss = 8150.79.
        PersonalTaxCase minimal = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("12798.30"))
                .pensionIncome(new BigDecimal("2.00"))
                .eligibleDividends(new BigDecimal("1.00"))
                .rrspIncome(new BigDecimal("2.00"))
                .netFederalSupplements(new BigDecimal("1648.54"))
                .carryingCharges(new BigDecimal("6503.63"))
                .rrspDeduction(new BigDecimal("33711.01"))
                .childCareExpenses(new BigDecimal("542.00"))
                .build();
        assertThat(PersonalTaxModel.nonCapitalLoss(minimal)).isEqualByComparingTo("8150.79");
        var minimalLines = PersonalTaxModel.exactLines(minimal);
        assertThat(cent(minimalLines, PersonalTaxModel.NON_CAPITAL_LOSSES_CARRIED_FORWARD))
                .isEqualByComparingTo("8150.79");
        assertThat(cent(minimalLines, PersonalTaxModel.NET_INCOME)).isEqualByComparingTo("0.00");

        // Partial absorption by positive s. 3(c): rrspDeduction = 10000 -> s. 3(c) = 14450.84 - 10000 = 4450.84,
        // nonCapitalLoss = 8150.79 - 4450.84 = 3699.95 (s. 3(d) net income still 0.00).
        PersonalTaxCase partial = minimal.toBuilder()
                .rrspDeduction(new BigDecimal("10000.00"))
                .childCareExpenses(BigDecimal.ZERO)
                .build();
        assertThat(PersonalTaxModel.nonCapitalLoss(partial)).isEqualByComparingTo("3699.95");
        assertThat(PersonalTaxModel.netIncome(partial)).isEqualByComparingTo("0.00");

        // Rental profit (5000) is separate from investment loss (100 - 6500 = -6400): Subdivision E RRSP deduction
        // (10000) absorbs s. 3(a) (5000) to F = 0, so the full 6400 investment loss enters E(a).
        PersonalTaxCase separateSources = PersonalTaxCase.nothing()
                .year(2026)
                .rentalIncome(new BigDecimal("5000.00"))
                .interest(new BigDecimal("100.00"))
                .carryingCharges(new BigDecimal("6500.00"))
                .rrspDeduction(new BigDecimal("10000.00"))
                .build();
        assertThat(PersonalTaxModel.nonCapitalLoss(separateSources)).isEqualByComparingTo("6400.00");

        // Shareholder loan repayment (s. 20(1)(j)) and foreign tax deductions (s. 20(11)/(12)) create an investment
        // loss: 500 + 10 (s. 20(11): 25 - 15% of 100) + 15 (s. 20(12)) = 525 vs 100 interest -> 425 loss; RRSP 2000
        // absorbs 1000 other income so F = 0.
        PersonalTaxCase foreignAndLoan = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("1000.00"))
                .interest(new BigDecimal("100.00"))
                .foreignIncome(new BigDecimal("100.00"))
                .foreignTaxPaid(new BigDecimal("25.00"))
                .foreignTaxDeducted(new BigDecimal("15.00"))
                .shareholderLoanRepaid(new BigDecimal("500.00"))
                .rrspDeduction(new BigDecimal("2000.00"))
                .build();
        assertThat(PersonalTaxModel.nonCapitalLoss(foreignAndLoan)).isEqualByComparingTo("425.00");
    }

    @Test
    void unionYearEligibleDependantChoicesForParentSecondSpouseAndTwoChildren() {
        // Minimal case A (infirm parent, no child, union year 2030): first chooses (b)+(e) (line 30425) over (a)+(d)
        // when spouse income zeroes out (a).
        PersonalTaxCase parentFirst = PersonalTaxCase.nothing()
                .year(2030)
                .age(45)
                .otherIncome(new BigDecimal("80000"))
                .monthsMarried(6)
                .unionDate(LocalDate.parse("2030-07-18"))
                .inflation(new BigDecimal("0.02"))
                .build();
        PersonalTaxCase parentSecondHigh = PersonalTaxCase.nothing()
                .year(2030)
                .age(45)
                .otherIncome(new BigDecimal("30000"))
                .monthsMarried(6)
                .unionDate(LocalDate.parse("2030-07-18"))
                .inflation(new BigDecimal("0.02"))
                .build();
        CoupleCase parentUnion = new CoupleCase(
                parentFirst,
                parentSecondHigh,
                BigDecimal.ZERO,
                true,
                new BigDecimal("26464.53"),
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
                null);
        parentUnion = given(
                parentUnion,
                f -> f.claimsSpouseAmount(false)
                        .claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var parentFirstLines = PersonalTaxModel.exactLines(parentUnion.firstReturn());
        // (e)'s amount is (d)'s for the parent, as the caregiver amount claimed instead would give it.
        BigDecimal expectedParentD = FederalTaxModel.caregiverAmountForAdult(given(
                        parentUnion,
                        f -> f.firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .build()),
                        s -> s)
                .firstReturn());
        assertThat(expectedParentD.signum()).isPositive();
        assertThat(cent(parentFirstLines, "T1.30300")).isEqualByComparingTo("0.00");
        assertThat(cent(parentFirstLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(parentFirstLines, "T1.30425")).isEqualByComparingTo(expectedParentD);
        assertThat(cent(parentFirstLines, "T1.30450")).isEqualByComparingTo("0.00");

        // When spouse income allows (a), (a)+(d) gives strictly more credits than (b)+(e), so first keeps (a).
        CoupleCase parentUnionSpouseClaim = new CoupleCase(
                parentFirst,
                parentSecondHigh.toBuilder().otherIncome(BigDecimal.ZERO).build(),
                BigDecimal.ZERO,
                true,
                new BigDecimal("26464.53"),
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
                null);
        parentUnionSpouseClaim = given(
                parentUnionSpouseClaim,
                f -> f.claimsSpouseAmount(true)
                        .claimsProvincialSpouseAmount(true)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var spouseWinsLines = PersonalTaxModel.exactLines(parentUnionSpouseClaim.firstReturn());
        assertThat(cent(spouseWinsLines, "T1.30300")).isPositive();
        assertThat(cent(spouseWinsLines, "T1.30425")).isEqualByComparingTo("0.00");
        assertThat(cent(spouseWinsLines, "T1.30450")).isEqualByComparingTo(expectedParentD);

        // Minimal case B (non-infirm child, union year, first claims (a)): second was unmarried before unionDate and
        // does not claim (a), so second claims (b) for the child (T1.30400 = 16452.00, ON428.58160 = 11029.00).
        PersonalTaxCase bFirst = PersonalTaxCase.nothing()
                .year(2026)
                .age(40)
                .otherIncome(new BigDecimal("80000"))
                .claimsSpouseAmount(true)
                .monthsMarried(9)
                .unionDate(LocalDate.parse("2026-04-28"))
                .build();
        PersonalTaxCase bSecond = PersonalTaxCase.nothing()
                .year(2026)
                .age(40)
                .otherIncome(new BigDecimal("10000"))
                .monthsMarried(9)
                .unionDate(LocalDate.parse("2026-04-28"))
                .build();
        CoupleCase minB = new CoupleCase(
                bFirst,
                bSecond,
                BigDecimal.ZERO,
                true,
                null,
                4,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        minB = given(
                minB,
                f -> f.claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var minBFirstLines = PersonalTaxModel.exactLines(minB.firstReturn());
        var minBSecondLines = PersonalTaxModel.exactLines(minB.secondReturn());
        assertThat(cent(minBFirstLines, "T1.30300")).isEqualByComparingTo("6452.00");
        assertThat(cent(minBSecondLines, "T1.30400")).isEqualByComparingTo("16452.00");
        assertThat(cent(minBSecondLines, "ON428.58160")).isEqualByComparingTo("11029.00");

        // Two-children union year (first claims (a), secondChild infirm): second gets (b) on second child (16451.98)
        // plus (b.1) (2740.00).
        PersonalTaxCase twoFirst = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .otherIncome(new BigDecimal("80000"))
                .claimsSpouseAmount(true)
                .unionDate(LocalDate.parse("2026-11-15"))
                .childNetIncome(new BigDecimal("9089.00"))
                .secondChildAge(16)
                .secondChildNetIncome(new BigDecimal("0.02"))
                .secondChildInfirm(true)
                .build();
        PersonalTaxCase twoSecond = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .otherIncome(new BigDecimal("40000"))
                .unionDate(LocalDate.parse("2026-11-15"))
                .build();
        CoupleCase twoChildClaimA = new CoupleCase(
                twoFirst,
                twoSecond,
                BigDecimal.ZERO,
                true,
                null,
                8,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        twoChildClaimA = given(
                twoChildClaimA,
                f -> f.claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().build())
                        .secondChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s);
        var twoSecondLines = PersonalTaxModel.exactLines(twoChildClaimA.secondReturn());
        assertThat(cent(twoSecondLines, "T1.30400")).isEqualByComparingTo("16451.98");
        assertThat(cent(twoSecondLines, "T1.30500")).isEqualByComparingTo("2740.00");
        assertThat(cent(twoSecondLines, "ON428.58160")).isEqualByComparingTo("11029.00");

        // Union year: spouses maintained separate domestic establishments before the union (ITA s. 118(1)(b), (4)(b)),
        // so BOTH may claim s. 118(1)(b) in the same year for DIFFERENT dependants.
        // 1) Two children (with claimsSpouseAmount = false): first claims (b) + (b.1) for child 1 (9089 net income ->
        // 7363.00 fed, 3043.00 ON) while second simultaneously claims (b) + (b.1) for child 2 (0.02 net income ->
        // 16451.98 fed, 11029.00 ON), and because both are entitled to (b) for their child, s. 118(4)(c) excludes both
        // from C in Ontario's tax reduction (A + B1 + B2 = A + 2 * depRed).
        CoupleCase bothChildrenB = new CoupleCase(
                twoFirst.toBuilder()
                        .otherIncome(new BigDecimal("45000"))
                        .claimsSpouseAmount(false)
                        .build(),
                twoSecond.toBuilder().otherIncome(new BigDecimal("40000")).build(),
                BigDecimal.ZERO,
                true,
                null,
                8,
                true,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                true,
                null,
                false);
        bothChildrenB = given(
                bothChildrenB,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .caregiverClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build())
                        .secondChildClaims(claims().claimantIds(List.of(SECOND))
                                .eligibleDependantClaimant(SECOND)
                                .caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var bothFirstLines = PersonalTaxModel.exactLines(bothChildrenB.firstReturn());
        var bothSecondLines = PersonalTaxModel.exactLines(bothChildrenB.secondReturn());
        assertThat(cent(bothFirstLines, "T1.30400")).isEqualByComparingTo("7363.00");
        assertThat(cent(bothFirstLines, "T1.30500")).isEqualByComparingTo("2740.00");
        assertThat(cent(bothFirstLines, "ON428.58160")).isEqualByComparingTo("3043.00");
        assertThat(cent(bothSecondLines, "T1.30400")).isEqualByComparingTo("16451.98");
        assertThat(cent(bothSecondLines, "T1.30500")).isEqualByComparingTo("2740.00");
        assertThat(cent(bothSecondLines, "ON428.58160")).isEqualByComparingTo("11029.00");
        BigDecimal basicRed =
                PersonalReferenceData.ontarioAmount(twoFirst, PersonalReferenceData.OntarioYear::basicReduction);
        BigDecimal depRed =
                PersonalReferenceData.ontarioAmount(twoFirst, PersonalReferenceData.OntarioYear::dependantReduction);
        assertThat(OntarioTaxModel.personalAmount(
                        bothChildrenB.firstReturn(), PersonalTaxModel.netIncome(bothChildrenB.firstReturn())))
                .isEqualByComparingTo(basicRed.add(depRed.multiply(BigDecimal.TWO)));

        // When second has low income (17000) and claims child 2 (16451.98 + 2740 = 19191.98), Schedule 2 C(a)
        // keeps only basic (16452), so 548 of tax base remains and 2740 - 548 = 2192.00 transfers to first on line
        // 32600.
        CoupleCase bothTransfer = new CoupleCase(
                twoFirst.toBuilder()
                        .otherIncome(new BigDecimal("45000"))
                        .claimsSpouseAmount(false)
                        .build(),
                twoSecond.toBuilder().otherIncome(new BigDecimal("17000")).build(),
                BigDecimal.ZERO,
                true,
                null,
                8,
                true,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                true,
                null,
                false);
        bothTransfer = given(
                bothTransfer,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .caregiverClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build())
                        .secondChildClaims(claims().claimantIds(List.of(SECOND))
                                .eligibleDependantClaimant(SECOND)
                                .caregiverClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var transferFirstLines = PersonalTaxModel.exactLines(bothTransfer.firstReturn());
        var transferSecondLines = PersonalTaxModel.exactLines(bothTransfer.secondReturn());
        assertThat(cent(transferSecondLines, "T1.30400")).isEqualByComparingTo("16451.98");
        assertThat(cent(transferSecondLines, "T1.30500")).isEqualByComparingTo("2740.00");
        assertThat(cent(transferFirstLines, "T1.30400")).isEqualByComparingTo("7363.00");
        assertThat(cent(transferFirstLines, "T1.32600")).isEqualByComparingTo("2192.00");

        // 2) First claims (b) for an infirm parent (parentIncome = 5000 -> 16452 + 2740 - 5000 = 14192.00 fed,
        // 11029 + 1103 - 5000 = 7132.00 ON) while second claims (b) for a child (age 4 -> 16452.00 fed, 11029.00 ON)
        // in the same union year, automatically allocated by CoupleCase when childToFirst is open.
        CoupleCase parentAndChild = new CoupleCase(
                bFirst.toBuilder()
                        .otherIncome(new BigDecimal("80000"))
                        .claimsSpouseAmount(false)
                        .unionDate(LocalDate.parse("2026-06-15"))
                        .monthsMarried(7)
                        .build(),
                bSecond.toBuilder()
                        .otherIncome(new BigDecimal("50000"))
                        .unionDate(LocalDate.parse("2026-06-15"))
                        .monthsMarried(7)
                        .build(),
                BigDecimal.ZERO,
                true,
                new BigDecimal("5000"),
                4,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        parentAndChild = given(
                parentAndChild,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var pcFirstLines = PersonalTaxModel.exactLines(parentAndChild.firstReturn());
        var pcSecondLines = PersonalTaxModel.exactLines(parentAndChild.secondReturn());
        assertThat(cent(pcFirstLines, "T1.30400")).isEqualByComparingTo("14192.00");
        assertThat(cent(pcFirstLines, "T1.30450")).isEqualByComparingTo("0.00");
        assertThat(cent(pcFirstLines, "ON428.58160")).isEqualByComparingTo("7132.00");
        assertThat(cent(pcSecondLines, "T1.30400")).isEqualByComparingTo("16452.00");
        assertThat(cent(pcSecondLines, "ON428.58160")).isEqualByComparingTo("11029.00");

        // Regression: parent-only union year (childAge == null, no (b) named for the parent) must read
        // adultDependantIncome in Ontario s. 9(4) rather than falling back to dependantChildIncome (0.00):
        // ON428.58160 = 11029 + 1103 - 5326.28 = 6805.72; T1.30400 = 16452 + 2740 - 5326.28 = 13865.72.
        PersonalTaxCase parentOnlyStandalone = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .otherIncome(new BigDecimal("60000"))
                .unionDate(LocalDate.parse("2026-10-28"))
                .spouseNetIncome(new BigDecimal("50000"))
                .adultDependantIncome(new BigDecimal("5326.28"))
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        var parentOnlyLines = PersonalTaxModel.exactLines(parentOnlyStandalone);
        assertThat(cent(parentOnlyLines, "T1.30400")).isEqualByComparingTo("13865.72");
        assertThat(cent(parentOnlyLines, "ON428.58160")).isEqualByComparingTo("6805.72");

        CoupleCase parentOnlyCouple = new CoupleCase(
                parentOnlyStandalone.toBuilder().spouseNetIncome(null).build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .age(45)
                        .otherIncome(new BigDecimal("50000"))
                        .unionDate(LocalDate.parse("2026-10-28"))
                        .build(),
                BigDecimal.ZERO,
                false,
                new BigDecimal("5326.28"),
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
                null);

        parentOnlyCouple = given(
                parentOnlyCouple,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        var parentOnlyCoupleLines = PersonalTaxModel.exactLines(parentOnlyCouple.firstReturn());
        assertThat(cent(parentOnlyCoupleLines, "T1.30400")).isEqualByComparingTo("13865.72");
        assertThat(cent(parentOnlyCoupleLines, "ON428.58160")).isEqualByComparingTo("6805.72");

        // Regression: explicit claimsSpouseAmount = true in a union year bars s. 118(1)(b) and TA 2007 s. 9(4)
        // (ON428.58160 = 0.00) even when spouse's net income exceeds basic personal amount so T1.30300 = 0.00
        // (since s. 118(1)(a)(i) basic personal amount is claimed under (a)).
        PersonalTaxCase explicitSpouseFirst = PersonalTaxCase.nothing()
                .year(2029)
                .age(40)
                .otherIncome(new BigDecimal("6200"))
                .unionDate(LocalDate.parse("2029-03-10"))
                .claimsSpouseAmount(true)
                .inflation(new BigDecimal("0.02"))
                .build();
        PersonalTaxCase explicitSpouseSecond = PersonalTaxCase.nothing()
                .year(2029)
                .age(40)
                .otherIncome(new BigDecimal("20691"))
                .unionDate(LocalDate.parse("2029-03-10"))
                .claimsSpouseAmount(true)
                .inflation(new BigDecimal("0.02"))
                .build();
        CoupleCase explicitSpouseUnion = new CoupleCase(
                explicitSpouseFirst,
                explicitSpouseSecond,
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
                true,
                null,
                null,
                true);
        explicitSpouseUnion = given(
                explicitSpouseUnion,
                f -> f.claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().claimantIds(List.of(FIRST)).build()),
                s -> s.claimsProvincialSpouseAmount(true));
        var explicitFirstLines = PersonalTaxModel.exactLines(explicitSpouseUnion.firstReturn());
        assertThat(cent(explicitFirstLines, "T1.30300")).isEqualByComparingTo("0.00");
        assertThat(cent(explicitFirstLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(explicitFirstLines, "ON428.58160")).isEqualByComparingTo("0.00");

        // Regression: high-income union year with parentIncome = 10583.78, childAge = null, claimsSpouseAmount = null.
        // The return claiming (a) at $0.00 must also pass claimsA = true to
        // Ontario spouseOrDependant so s. 9(4) does not double-count $1,548.22 alongside s. 9(6.1) $6,122.00; tax ties
        // between (a)+(d) and (b)+(e); here (a)+(d) is given.
        PersonalTaxCase highFirst = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .otherIncome(new BigDecimal("340000"))
                .unionDate(LocalDate.parse("2026-02-07"))
                .build();
        PersonalTaxCase highSecond = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .otherIncome(new BigDecimal("250000"))
                .unionDate(LocalDate.parse("2026-02-07"))
                .build();
        PersonalTaxCase highKeepingA = highFirst.toBuilder()
                .supportsSpouse(true)
                .spouseNetIncome(new BigDecimal("250000"))
                .adultDependantIncome(new BigDecimal("10583.78"))
                .claimsSpouseAmount(true)
                .claimsProvincialSpouseAmount(true)
                .firstAdultClaims(claims().caregiverClaimant(FIRST).build())
                .build();
        var highKeepingALines = PersonalTaxModel.exactLines(highKeepingA);
        assertThat(cent(highKeepingALines, "T1.30450")).isEqualByComparingTo("8773.00");
        assertThat(cent(highKeepingALines, "ON428.58185")).isEqualByComparingTo("6122.00");

        CoupleCase highParentUnion = new CoupleCase(
                highFirst,
                highSecond,
                BigDecimal.ZERO,
                true,
                new BigDecimal("10583.78"),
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
                null);

        highParentUnion = given(
                highParentUnion,
                f -> f.claimsSpouseAmount(false)
                        .claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var highFirstLines = PersonalTaxModel.exactLines(highParentUnion.firstReturn());
        assertThat(cent(highFirstLines, "T1.30400")).isEqualByComparingTo("6985.22");
        assertThat(cent(highFirstLines, "T1.30425")).isEqualByComparingTo("1787.78");
        assertThat(cent(highFirstLines, "T1.30450")).isEqualByComparingTo("0.00");
        assertThat(cent(highFirstLines, "ON428.58160")).isEqualByComparingTo("1548.22");
        assertThat(cent(highFirstLines, "ON428.58185")).isEqualByComparingTo("4573.78");
    }

    @Test
    void phase31aA1TuitionAndSpouseTransferRoomsWithFirstFigureAndSplitFloor() {
        // 1) Below first bracket: line 26000 preserves cents where line 76 / rate (or ON428 line 8 / rate) would lose
        // them (Schedule 11 line 11, ON(S11) line 2).
        PersonalTaxCase belowBracket = PersonalTaxCase.nothing()
                .year(2026)
                .age(30)
                .otherIncome(new BigDecimal("20000.03"))
                .tuitionCarriedForward(new BigDecimal("5000.00"))
                .ontarioTuitionCarriedForward(new BigDecimal("8000.00"))
                .build();
        var belowLines = PersonalTaxModel.exactLines(belowBracket);
        // 20000.03 - 16452 = 3548.03 (fed), 20000.03 - 12989 = 7011.03 (ON)
        assertThat(cent(belowLines, "T1.32300")).isEqualByComparingTo("3548.03");
        assertThat(cent(belowLines, "ON428.58560")).isEqualByComparingTo("7011.03");

        // 2) Above first bracket with TOSI: Federal adds T1206 line 8A (line(line 8 / 0.14)) to line 76 / 0.14;
        // Ontario s. 9(14)(a) ignores split tax and surtax and uses ON428 line 8 / 0.0505.
        PersonalTaxCase studentWithSplit = PersonalTaxCase.nothing()
                .year(2026)
                .age(30)
                .otherIncome(new BigDecimal("92000.00"))
                .splitOtherIncome(new BigDecimal("10000.00"))
                .disability(true)
                .tuitionCarriedForward(new BigDecimal("200000.00"))
                .ontarioTuitionCarriedForward(new BigDecimal("200000.00"))
                .build();
        var splitStudentLines = PersonalTaxModel.exactLines(studentWithSplit);
        // Federal: line 76 = 8193.22 + 6862.79 = 15056.01; / 0.14 = 107542.93; line 8A = line(3300/0.14) = 23571.43;
        // gross = 131114.36; credits = 16452 + 10341 = 26793 -> room = 104321.36.
        assertThat(cent(splitStudentLines, "T1.32300")).isEqualByComparingTo("104321.36");
        // Ontario: ON428 line 8 = 2721.50 + 3486.97 = 6208.47; / 0.0505 = 122940.00; credits = 12989 + 10494 = 23483
        // -> room = 99457.00 (no surtax, no split tax).
        assertThat(cent(splitStudentLines, "ON428.58560")).isEqualByComparingTo("99457.00");

        // 3) Spouse transfer with s. 70(2) finalReturnClaims disability nil on final return + split income (s. 120.4(3)
        // A - C
        // floor must use claimed disability = 0, not raw unclaimed disability, and C(b)(ii) cannot break the floor).
        PersonalTaxCase finalWithZeroDisability = PersonalTaxCase.nothing()
                .year(2026)
                .age(40)
                .otherIncome(new BigDecimal("10000.00"))
                .splitOtherIncome(new BigDecimal("10000.00"))
                .disability(true)
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .disabilityAmount(BigDecimal.ZERO)
                        .ontarioDisabilityAmount(BigDecimal.ZERO)
                        .build())
                .tuitionFees(new BigDecimal("5000.00"))
                .tuitionDesignated(new BigDecimal("5000.00"))
                .build();
        assertThat(FederalTaxModel.unusedAmounts(finalWithZeroDisability)).isEqualByComparingTo("0.00");

        // 3b) Even with carried tuition consuming part of the floor-bound room, C(b)(ii) and s. 118.81(a) B still
        // cannot fall below s. 120.4(3)'s A - C floor ($330 = $2,357.14), so current-year fees under it cannot
        // transfer out ($0.00).
        PersonalTaxCase splitFloorWithCarry = PersonalTaxCase.nothing()
                .year(2026)
                .age(40)
                .splitOtherIncome(new BigDecimal("1000.00"))
                .tuitionCarriedForward(new BigDecimal("1000.00"))
                .tuitionFees(new BigDecimal("2000.00"))
                .tuitionDesignated(new BigDecimal("2000.00"))
                .build();
        assertThat(FederalTaxModel.unusedAmounts(splitFloorWithCarry)).isEqualByComparingTo("0.00");

        // 4) Ontario spouse transfer with split tax (20.53% = 205.30) and age + disability transferable credits:
        // basicTax = 1010.00, kept = 12989 * 0.0505 = 655.9445, AA = 1215.30 - 655.9445 = 559.3555 (/ 0.0505 =
        // 11076.3465), transferable = 6342 + 10494 = 16836 -> Y - Z = 5759.65.
        PersonalTaxCase ontarioSplitSpouse = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .otherIncome(new BigDecimal("20000.00"))
                .splitOtherIncome(new BigDecimal("1000.00"))
                .disability(true)
                .build();
        assertThat(OntarioTaxModel.unusedAmounts(ontarioSplitSpouse)).isEqualByComparingTo("5759.65");
    }

    @Test
    void phase31aA2T691NegativeLine1AndSingleLine80RoundingAnd25300() {
        // 1) Negative T691 line 1 + ONE single rounding at T691 line 80 on three odd-cent disallowed deductions
        // (100.01 + 150.01 + 50.01 = 300.03 -> 50% = 150.015 -> 150.02, NOT 50.01 + 75.01 + 25.01 = 150.03).
        PersonalTaxCase singleRounding = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("1000.00"))
                .interest(new BigDecimal("10000.00"))
                .capitalGains(new BigDecimal("30000.00"))
                .rrspDeduction(new BigDecimal("28000.00"))
                .carryingCharges(new BigDecimal("100.01"))
                .employmentExpenses(new BigDecimal("200.01"))
                .commissionEmployeeExpenses(new BigDecimal("50.00"))
                .enhancedCppContributions(new BigDecimal("50.01"))
                .build();
        // totalIncome = 26000.00; deductions = 28350.03 -> unfloored line 1 = -2350.03; line 23 = 15000.00;
        // line 78 = 300.03 -> line 80 = 150.02 -> line 93 = -2350.03 + 15000.00 + 150.02 = 12799.99.
        assertThat(PersonalTaxModel.taxableIncome(singleRounding)).isEqualByComparingTo("0.00");
        assertThat(MinimumTaxModel.adjustedTaxableIncome(singleRounding)).isEqualByComparingTo("12799.99");

        // 2) s. 127.52(1)(i)(ii) & s. 111(8) E(b): line 25300 claimed past net income (20000 vs 15000) is subtracted
        // 100% via unfloored line 1 (-5000) alongside full 40000 gain (+20000 non-taxable) -> 15000.00.
        PersonalTaxCase lossPastNet = PersonalTaxCase.nothing()
                .year(2026)
                .interest(new BigDecimal("5000.00"))
                .capitalGains(new BigDecimal("40000.00"))
                .rrspDeduction(new BigDecimal("10000.00"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("20000.00")))
                .netCapitalLossesClaim(new BigDecimal("20000.00"))
                .build();
        assertThat(PersonalTaxModel.netIncome(lossPastNet)).isEqualByComparingTo("15000.00");
        assertThat(PersonalTaxModel.nonCapitalLoss(lossPastNet)).isEqualByComparingTo("5000.00");
        assertThat(MinimumTaxModel.adjustedTaxableIncome(lossPastNet)).isEqualByComparingTo("15000.00");
    }

    @Test
    void phase31aA3GrossSplitTaxAndCombinedDividendTaxCreditLines() {
        PersonalTaxCase c = PersonalTaxCase.nothing()
                .year(2026)
                .nonEligibleDividends(new BigDecimal("100.02"))
                .splitNonEligibleDividends(new BigDecimal("100.02"))
                .splitEligibleDividends(new BigDecimal("1000.00"))
                .build();
        var lines = PersonalTaxModel.exactLines(c);
        // Split income = 115.02 + 1380.00 = 1495.02
        // T1206.8 = T1.40424 = line(1495.02 * 0.33) = 493.36 (gross)
        assertThat(cent(lines, "T1.40424")).isEqualByComparingTo("493.36");
        assertThat(cent(lines, "T1206.8")).isEqualByComparingTo("493.36");
        // T1206.19 = line(15.00 * 9/13) = 10.38; T1206.20 = line(380 * 6/11) = 207.27; T1206.21 = 217.65
        assertThat(cent(lines, "T1206.19")).isEqualByComparingTo("10.38");
        assertThat(cent(lines, "T1206.20")).isEqualByComparingTo("207.27");
        assertThat(cent(lines, "T1206.21")).isEqualByComparingTo("217.65");
        // T1206.22 (floor) = 493.36 - 217.65 = 275.71, which T1.42900 and T1.42000 read
        assertThat(cent(lines, "T1206.22")).isEqualByComparingTo("275.71");
        assertThat(cent(lines, "T1.42900")).isEqualByComparingTo("275.71");
        assertThat(cent(lines, "T1.42000")).isEqualByComparingTo("275.71");
        // T1.12010 keeps regular and split dividends on separate slips (115.02 + 115.02 = 230.04 -> grossUps 15.00 +
        // 15.00 = 30.00), so T1.40425 sums the per-slip credits: 10.38 + 10.38 + 207.27 = 228.03
        assertThat(cent(lines, "T1.12010")).isEqualByComparingTo("230.04");
        assertThat(cent(lines, "T1.40425")).isEqualByComparingTo("228.03");
        // Ontario gross 61510 = line(1495.02 * 0.2053) = 306.93; combined 61520 = line(30.00 * 0.22895) + line(380 *
        // 0.363158) = 6.87 + 138.00 = 144.87; split floor = 306.93 - (3.43 + 138.00) = 165.50
        assertThat(cent(lines, "ON428.61510")).isEqualByComparingTo("306.93");
        assertThat(cent(lines, "ON428.61520")).isEqualByComparingTo("144.87");
        assertThat(cent(lines, "ON428.90")).isEqualByComparingTo("165.50");
    }

    @Test
    void phase31aF30RightsOrThingsExcludedFromInstalmentsAndReminder() {
        PersonalTaxCase sepDeath = PersonalTaxCase.nothing()
                .year(2026)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-11-15"))
                .netTaxOwingLastYear(new BigDecimal("5000.00"))
                .netTaxOwingYearBefore(new BigDecimal("5000.00"))
                .build();
        // Regular/final return net tax owing is $2,500 <= $3,000, while elected s. 70(2) separate return has $1,200.
        // Because s. 70(2)(a) pays separate-return tax "as if (a) the taxpayer were another person", netTaxOwing and
        // instalmentBase exclude it: instalments.required stays false.
        // The separate return's tax isn't in the final return's Step 6 at all.
        var step6 = taxes(sepDeath, "2500.00", "0", "0");
        assertThat(InstalmentsModel.netTaxOwing(step6)).isEqualByComparingTo("2500.00");
        var bases = InstalmentsModel.bases(taxes(sepDeath, "2000.00", "500.00", "300.00"));
        assertThat(bases.partI()).isEqualByComparingTo("2000.00");
        assertThat(bases.provincial()).isEqualByComparingTo("200.00");
        assertThat(InstalmentsModel.instalments(sepDeath, step6).required()).isFalse();
        assertThat(InstalmentsModel.reminder(sepDeath, step6).netTaxOwing()).isEqualByComparingTo("2500.00");
    }

    @Test
    void phase31aF24CoupleAdvancedWorkersBenefitAddBack() {
        // 1) The basic CWB claimant (the higher earner, 18k >= 12k) adds their own boxes 10 and 11 and the spouse's box
        // 10 under s. 117(2.1)(b)(i); the disabled spouse, claiming only the s. 122.7(3) supplement, adds their own box
        // 11 alone under (b)(ii).
        PersonalTaxCase first = PersonalTaxCase.nothing()
                .year(2026)
                .age(35)
                .employmentIncome(new BigDecimal("18000.00"))
                .basicAdvancedWorkersBenefit(new BigDecimal("300.00"))
                .advancedWorkersBenefitDisabilitySupplement(new BigDecimal("100.00"))
                .build();
        PersonalTaxCase second = PersonalTaxCase.nothing()
                .year(2026)
                .age(35)
                .employmentIncome(new BigDecimal("12000.00"))
                .disability(true)
                .basicAdvancedWorkersBenefit(new BigDecimal("500.00"))
                .advancedWorkersBenefitDisabilitySupplement(new BigDecimal("150.00"))
                .build();
        CoupleCase living = new CoupleCase(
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
                true,
                false,
                null,
                false,
                null);
        BigDecimal[] cwb = living.workersBenefits();
        BigDecimal[] limits = living.advancedWorkersBenefitLimits();
        BigDecimal expectedBasic = WorkersBenefitModel.familyMax(first);
        BigDecimal expectedSupp = WorkersBenefitModel.disabilityMax(second);
        assertThat(cwb[0]).isEqualByComparingTo(expectedBasic);
        assertThat(cwb[1]).isEqualByComparingTo(expectedSupp);
        assertThat(limits[0]).isEqualByComparingTo("900.00");
        assertThat(limits[1]).isEqualByComparingTo("150.00");
        var s1 = Step6Model.step6(
                living.firstReturn(),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                cwb[0],
                limits[0],
                BigDecimal.ZERO,
                BigDecimal.ZERO);
        var s2 = Step6Model.step6(
                living.secondReturn(),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                cwb[1],
                limits[1],
                BigDecimal.ZERO,
                BigDecimal.ZERO);
        assertThat(s1.advancedWorkersBenefit()).isEqualByComparingTo("900.00");
        assertThat(s2.advancedWorkersBenefit()).isEqualByComparingTo("150.00");

        // 1b) Where the basic CWB phases out to $0.00 and the disabled lower earner still receives the s. 122.7(3)
        // supplement, the non-claimant's add-back is the lesser of that supplement and their own box 11 (s.
        // 117(2.1)(a), (b)(ii)); their box 10 is the claimant's.
        CoupleCase suppOnly = living.withPeople(
                first.toBuilder().otherIncome(new BigDecimal("35000.00")).build(), second);
        BigDecimal[] suppCwb = suppOnly.workersBenefits();
        BigDecimal[] suppLimits = suppOnly.advancedWorkersBenefitLimits();
        assertThat(suppCwb[0]).isEqualByComparingTo("0.00");
        assertThat(suppCwb[1]).isPositive();
        assertThat(Step6Model.step6(
                                suppOnly.secondReturn(),
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                suppCwb[1],
                                suppLimits[1],
                                BigDecimal.ZERO,
                                BigDecimal.ZERO)
                        .advancedWorkersBenefit())
                .isEqualByComparingTo(PersonalTaxModel.line(suppCwb[1]).min(new BigDecimal("150.00")));
        assertThat(suppLimits[0]).isEqualByComparingTo("900.00");

        // 2) Death before July 1 leaves the survivor with no cohabiting spouse at year end (s. 122.7(12)(c)): their own
        // boxes 10 and 11 ($650), not the couple's; the deceased's nil.
        CoupleCase earlyDeath = new CoupleCase(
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
                LocalDate.parse("2026-06-15"),
                true,
                false,
                null,
                false,
                null);
        assertThat(earlyDeath.advancedWorkersBenefitLimits()[0]).isEqualByComparingTo("0.00");
        assertThat(earlyDeath.advancedWorkersBenefitLimits()[1]).isEqualByComparingTo("650.00");

        // 3) Death after June 30 keeps cohabiting spouse status at year end (s. 122.7(12)(c)): couple aggregation
        // applies.
        CoupleCase lateDeath = new CoupleCase(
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
                LocalDate.parse("2026-08-15"),
                true,
                false,
                null,
                false,
                null);
        assertThat(lateDeath.advancedWorkersBenefitLimits()[0]).isEqualByComparingTo("900.00");
        assertThat(lateDeath.advancedWorkersBenefitLimits()[1]).isEqualByComparingTo("150.00");
    }

    @Test
    void phase31bA12SlipsBoxesToLinesAmtAndMultiSlipDividendCreditRounding() {
        PersonalTaxCase c = PersonalTaxCase.nothing()
                .year(2026)
                .age(40)
                .interest(new BigDecimal("100.00"))
                .capitalGains(new BigDecimal("200.00"))
                .eligibleDividends(new BigDecimal("50.00"))
                .nonEligibleDividends(new BigDecimal("40.00"))
                .otherIncome(new BigDecimal("300.00"))
                .t5Slips(List.of(
                        PersonalTaxCase.T5Slip.builder()
                                .interest(new BigDecimal("500.00"))
                                .capitalGainsDividends(new BigDecimal("1000.00"))
                                .eligibleDividends(new BigDecimal("100.02"))
                                .nonEligibleDividends(new BigDecimal("100.02"))
                                .build(),
                        PersonalTaxCase.T5Slip.builder()
                                .eligibleDividends(new BigDecimal("100.02"))
                                .nonEligibleDividends(new BigDecimal("100.02"))
                                .build()))
                .t3Slips(List.of(PersonalTaxCase.T3Slip.builder()
                        .capitalGains(new BigDecimal("400.00"))
                        .otherIncome(new BigDecimal("2500.00"))
                        .qualifyingPensionIncome(new BigDecimal("1500.00"))
                        .eligibleDividends(new BigDecimal("100.02"))
                        .nonEligibleDividends(new BigDecimal("100.02"))
                        .build()))
                .build();
        assertThat(PersonalTaxModel.refusals(c)).isEmpty();
        var lines = PersonalTaxModel.exactLines(c);

        assertThat(cent(lines, "T1.12100")).isEqualByComparingTo("600.00");
        assertThat(cent(lines, "T1_SCHEDULE_3.17400")).isEqualByComparingTo("1000.00");
        assertThat(cent(lines, "T1_SCHEDULE_3.17600")).isEqualByComparingTo("400.00");
        assertThat(cent(lines, "T1.12700")).isEqualByComparingTo("800.00");
        assertThat(cent(lines, "T1.11500")).isEqualByComparingTo("1500.00");
        assertThat(cent(lines, "T1.13000")).isEqualByComparingTo("1300.00");
        // Non-elig: 3 * line(100.02*1.15=115.02) + 46.00 = 391.06; elig: 3 * line(100.02*1.38=138.03) + 69.00 = 483.09
        assertThat(cent(lines, "T1.12010")).isEqualByComparingTo("391.06");
        assertThat(cent(lines, "T1.12000")).isEqualByComparingTo("874.15");
        assertThat(cent(lines, "T1.15000")).isEqualByComparingTo("5074.15");
        // Per-slip DTC sum: 3*10.38 + 4.15 + 3*20.73 + 10.36 = 107.84 (distinct from single merged slip 107.87)
        assertThat(cent(lines, "T1.40425")).isEqualByComparingTo("107.84");
        // Ontario s. 19.1 on total gross-ups: line(51.00 * 0.22895) + line(133.03 * 0.363158) = 11.68 + 48.31 = 59.99
        assertThat(cent(lines, "ON428.61520")).isEqualByComparingTo("59.99");
        // T3 box 31 qualifies under age 65 under s. 104(27)(c) and s. 118(7)
        assertThat(cent(lines, "T1.31400")).isEqualByComparingTo("1500.00");
        assertThat(cent(lines, "ON428.58360")).isEqualByComparingTo("1500.00");
        // AMT strips regular slip+non-slip dividend gross-up (184.03) and adds non-taxable half of gains (800.00)
        assertThat(MinimumTaxModel.adjustedTaxableIncome(c)).isEqualByComparingTo("5690.12");
    }

    @Test
    void phase31bA12T3Box31PensionSplittingUnder65AndBox31PastBox26Refusal() {
        // Under-65 spouses can split T3 box 31 under s. 104(27)(c) + s. 118(7) + s. 60.03(1), and transferee under 65
        // retains qualified pension income status under s. 60.03(2)(b)(ii).
        PersonalTaxCase first = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .otherIncome(new BigDecimal("50000.00"))
                .t3Slips(List.of(PersonalTaxCase.T3Slip.builder()
                        .otherIncome(new BigDecimal("4000.00"))
                        .qualifyingPensionIncome(new BigDecimal("3000.00"))
                        .build()))
                .build();
        PersonalTaxCase second = PersonalTaxCase.nothing()
                .year(2026)
                .age(42)
                .otherIncome(new BigDecimal("5000.00"))
                .build();
        CoupleCase couple = new CoupleCase(
                first,
                second,
                new BigDecimal("0.50"),
                true,
                null,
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
                null);
        couple = given(
                couple,
                f -> f.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true),
                s -> s.claimsProvincialSpouseAmount(false));
        var firstLines = PersonalTaxModel.exactLines(couple.firstReturn());
        var secondLines = PersonalTaxModel.exactLines(couple.secondReturn());
        assertThat(cent(firstLines, "T1.11500")).isEqualByComparingTo("3000.00");
        assertThat(cent(firstLines, "T1.13000")).isEqualByComparingTo("51000.00");
        assertThat(cent(firstLines, "T1.21000")).isEqualByComparingTo("1500.00");
        assertThat(cent(firstLines, "T1.31400")).isEqualByComparingTo("1500.00");
        assertThat(cent(secondLines, "T1.11600")).isEqualByComparingTo("1500.00");
        assertThat(cent(secondLines, "T1.31400")).isEqualByComparingTo("1500.00");
        assertThat(cent(secondLines, "ON428.58360")).isEqualByComparingTo("1500.00");

        // Box 31 > Box 26 refusal on indexed slip
        PersonalTaxCase overBox26 = PersonalTaxCase.nothing()
                .t3Slips(List.of(
                        PersonalTaxCase.T3Slip.builder()
                                .otherIncome(new BigDecimal("500.00"))
                                .qualifyingPensionIncome(new BigDecimal("500.00"))
                                .build(),
                        PersonalTaxCase.T3Slip.builder()
                                .otherIncome(new BigDecimal("400.00"))
                                .qualifyingPensionIncome(new BigDecimal("400.01"))
                                .build()))
                .build();
        assertThat(PersonalTaxModel.refusals(overBox26)).containsExactly("t3Slips[1].qualifyingPensionIncome");
    }

    @Test
    void partB1ExplicitSupportAndSpouseAmountRefusals() {
        // Standalone claimsSpouseAmount == true without support (single or not supporting) is refused.
        PersonalTaxCase unsupported = PersonalTaxCase.nothing()
                .year(2026)
                .spouseNetIncome(new BigDecimal("2000.00"))
                .supportsSpouse(false)
                .claimsSpouseAmount(true)
                .build();
        assertThat(PersonalTaxModel.refusals(unsupported)).containsExactly("claimsSpouseAmount");
        assertThat(PersonalTaxModel.claimsSpouseAmount(unsupported)).isFalse();

        // Couple with supporterGiven = false: neither spouse supports (stop searching over firstSupports), and explicit
        // claimsSpouseAmount = true is refused on both; explicit claimsSpouseAmount = true with bothSupport = true is
        // valid for both under s. 118(4)(a).
        PersonalTaxCase p1 = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("60000.00"))
                .claimsSpouseAmount(true)
                .build();
        PersonalTaxCase p2 = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("5000.00"))
                .claimsSpouseAmount(true)
                .build();
        CoupleCase unnamedSupporter = new CoupleCase(
                p1,
                p2,
                BigDecimal.ZERO,
                true,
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
        assertThat(unnamedSupporter.firstSupportsSpouse()).isFalse();
        assertThat(unnamedSupporter.secondSupportsSpouse()).isFalse();
        assertThat(unnamedSupporter.spouseAmountRefusals())
                .containsExactlyInAnyOrder("people[0].claimsSpouseAmount", "people[1].claimsSpouseAmount");
        assertThat(unnamedSupporter.refusals())
                .containsExactlyInAnyOrder("people[0].claimsSpouseAmount", "people[1].claimsSpouseAmount");

        CoupleCase bothValid = new CoupleCase(
                p1,
                p2,
                BigDecimal.ZERO,
                true,
                null,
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
                null,
                null,
                true);

        bothValid =
                given(bothValid, f -> f.claimsProvincialSpouseAmount(true), s -> s.claimsProvincialSpouseAmount(true));
        assertThat(bothValid.refusals()).isEmpty();
        assertThat(cent(PersonalTaxModel.exactLines(bothValid.firstReturn()), "T1.30300"))
                .isEqualByComparingTo("11452.00");
        assertThat(cent(PersonalTaxModel.exactLines(bothValid.secondReturn()), "T1.30300"))
                .isEqualByComparingTo("0.00");
    }

    @Test
    void partB2AndF3AndF10DependantClaimantsAndRefusals() {
        // One parent claims caregiver (30500) and the other claims disability transfer (31800) on the same child.
        PersonalTaxCase f10First = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .childDisabled(true)
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .caregiverClaimant(PersonalTaxCase.Claimant.FIRST)
                        .disabilityClaimant(PersonalTaxCase.Claimant.SECOND)
                        .build())
                .build();
        PersonalTaxCase f10Second = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("90000.00"))
                .build();
        CoupleCase splitCareAndDis = new CoupleCase(
                f10First,
                f10Second,
                BigDecimal.ZERO,
                false,
                null,
                8,
                true,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        splitCareAndDis = given(
                splitCareAndDis,
                f -> f.claimsProvincialSpouseAmount(false),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        assertThat(splitCareAndDis.refusals()).isEmpty();
        var f10L1 = PersonalTaxModel.exactLines(splitCareAndDis.firstReturn());
        var f10L2 = PersonalTaxModel.exactLines(splitCareAndDis.secondReturn());
        assertThat(cent(f10L1, "T1.30500")).isEqualByComparingTo("2740.00");
        assertThat(cent(f10L1, "T1.31800")).isEqualByComparingTo("0.00");
        assertThat(cent(f10L2, "T1.30500")).isEqualByComparingTo("0.00");
        assertThat(cent(f10L2, "T1.31800")).isEqualByComparingTo("16373.00");
        assertThat(cent(f10L2, "ON428.58480")).isPositive();

        // When one spouse claims (b) (30400) for a child in a union year, ONLY that spouse may claim 31800.
        CoupleCase f3Conflict = new CoupleCase(
                f10First.toBuilder()
                        .unionDate(LocalDate.parse("2026-06-01"))
                        .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                                .eligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                                .disabilityClaimant(PersonalTaxCase.Claimant.SECOND)
                                .build())
                        .build(),
                f10Second.toBuilder().unionDate(LocalDate.parse("2026-06-01")).build(),
                BigDecimal.ZERO,
                false,
                null,
                8,
                true,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        f3Conflict = given(
                f3Conflict,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .disabilityClaimant(SECOND)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(false).claimsProvincialSpouseAmount(false));
        assertThat(f3Conflict.refusals()).containsExactly("dependants[0].claims.disabilityClaimantId");

        // Dependant claimants' refusals: (b) beside (a), two (b) by one claimant, non-parent (b.1), (4)(c) barring (d),
        // 31800 without
        // DTC.
        PersonalTaxCase multiRefused = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .spouseNetIncome(new BigDecimal("1000.00"))
                .supportsSpouse(true)
                .claimsSpouseAmount(true)
                .unionDate(LocalDate.parse("2026-06-01"))
                .childAge(6)
                .childRelationship(PersonalTaxCase.Relationship.GRANDCHILD)
                .childInfirm(true)
                .childDisabled(false)
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .eligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                        .caregiverClaimant(PersonalTaxCase.Claimant.FIRST)
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .secondChildAge(8)
                .secondChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .eligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .adultDependantIncome(new BigDecimal("5000.00"))
                .firstAdultClaims(PersonalTaxCase.DependantClaims.builder()
                        .caregiverClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(multiRefused))
                .containsExactlyInAnyOrder(
                        "dependants[0].claims.eligibleDependantClaimantId",
                        "dependants[0].claims.caregiverClaimantId",
                        "dependants[0].claims.disabilityClaimantId",
                        "dependants[1].claims.eligibleDependantClaimantId");

        // s. 118(4)(c) bars (d) (30450) on an infirm parent when the unmarried taxpayer is entitled to (b) for them.
        PersonalTaxCase fourCBarsD = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .adultDependantIncome(new BigDecimal("5000.00"))
                .adultDependantInfirm(true)
                .firstAdultClaims(PersonalTaxCase.DependantClaims.builder()
                        .caregiverClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(fourCBarsD)).containsExactly("dependants[0].claims.caregiverClaimantId");
    }

    @Test
    void partB8AndF12AndF19OntarioExplicitAndDeclinedFederalB() {
        // Single parent declines federal 30400 (PersonalTaxCase.Claimant.NOBODY); default Ontario s. 9(4) still
        // reads federal (b)
        // entitlement and grants ON428.58160 = $11,029.00.
        PersonalTaxCase f19 = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("60000.00"))
                .childAge(8)
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().eligibleDependantClaimant(PersonalTaxCase.Claimant.NOBODY)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(f19)).isEmpty();
        var f19Lines = PersonalTaxModel.exactLines(f19);
        assertThat(cent(f19Lines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(f19Lines, "ON428.58160")).isEqualByComparingTo("11029.00");

        // TA 2007 s. 9(7.1) G.1: union year with infirm parent, claimsSpouseAmount=false, federal claims (b) for
        // parent while explicitly selecting Ontario s. 9(3) via claimsProvincialSpouseAmount=true -> ON428.58120 gets
        // s. 9(3) ($11,029 + $1,103 - $2,000 = $10,132), ON428.58160 = 0.00, and s. 9(7.1) on ON428.58185 is F.1 less
        // G.1, the credit s. 9(4)'s formula determines for the parent though s. 9(3) is the one deducted ($11,029 +
        // $1,103 - $5,000 = $7,132, past F.1's $4,794): nil.
        PersonalTaxCase b8ExplicitOnSpouse = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("90000.00"))
                .unionDate(LocalDate.parse("2026-06-01"))
                .spouseNetIncome(new BigDecimal("2000.00"))
                .supportsSpouse(true)
                .claimsSpouseAmount(false)
                .claimsProvincialSpouseAmount(true)
                .adultDependantIncome(new BigDecimal("5000.00"))
                .firstAdultClaims(PersonalTaxCase.DependantClaims.builder()
                        .eligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                        .provincialEligibleDependantClaimant(PersonalTaxCase.Claimant.NOBODY)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(b8ExplicitOnSpouse)).isEmpty();
        var b8Lines = PersonalTaxModel.exactLines(b8ExplicitOnSpouse);
        assertThat(cent(b8Lines, "ON428.58120")).isEqualByComparingTo("10132.00");
        assertThat(new BigDecimal(b8Lines.getOrDefault("ON428.58160", "0"))).isEqualByComparingTo("0.00");
        assertThat(cent(b8Lines, "ON428.58185")).isEqualByComparingTo("0.00");

        // Single parent claims (b) on final return, and explicitly claims NEITHER (a) nor (b) federally and
        // NEITHER s. 9(3) nor (4) in Ontario on separate s. 70(2) return -> valid, taxed with BPA + CEA alone.
        PersonalTaxCase f12Rot = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("30000.00"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("50000.00"))
                .electsRightsOrThings(true)
                .childAge(6)
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .eligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                        .provincialEligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                        .rightsOrThingsEligibleDependantClaimant(PersonalTaxCase.Claimant.NOBODY)
                        .rightsOrThingsProvincialEligibleDependantClaimant(PersonalTaxCase.Claimant.NOBODY)
                        .build())
                .claimsProvincialSpouseAmount(false)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                .rightsOrThingsClaimsSpouseAmount(false)
                .rightsOrThingsClaimsProvincialSpouseAmount(false)
                .build();
        assertThat(PersonalTaxModel.refusals(f12Rot)).isEmpty();
        var f12Lines = PersonalTaxModel.exactLines(f12Rot);
        // Separate return tax on $50,000 owed with BPA $16,452 alone (no CEA: none on the final return, s. 70(2)(c); no
        // 30400/58160, above reduction/LIFT): Fed = (50000 - 16452) * 0.14 = 4696.72; ON = (50000 - 12989) * 0.0505 =
        // 1869.0555 -> 1869.06; Total = 6565.78.
        assertThat(cent(f12Lines, PersonalTaxModel.RIGHTS_OR_THINGS_TAX)).isEqualByComparingTo("6565.78");

        // Refused Ontario choice beside federal (a)
        PersonalTaxCase invalidProvB = PersonalTaxCase.nothing()
                .year(2026)
                .spouseNetIncome(BigDecimal.ZERO)
                .supportsSpouse(true)
                .claimsSpouseAmount(true)
                .unionDate(LocalDate.parse("2026-06-01"))
                .childAge(6)
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .provincialEligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(invalidProvB))
                .containsExactly("dependants[0].claims.provincialEligibleDependantClaimantId");
    }

    @Test
    void partB5AndB6AndF11AndF16SeparateReturnClaimsAndCreditCap() {
        // The separate return's medical amount is the taxpayer's, C on the final return's $80,000 ($2,400 -> allowable
        // $600, s. 70(2)(c)), past oneReturn's ($90,000 -> C = $2,700 -> allowable $300); a cent more is past the
        // entitlement. Federally the cap doesn't bind: one return's total holds the Canada employment amount ($1,501
        // on the salary owed) that neither return may claim (the final return has no employment income). Ontario's
        // total ($300 + $10,494) binds: the disability amount $300 short of it fills it, a cent more passes it.
        BigDecimal disability2026 = PersonalReferenceData.federalAmount(
                PersonalTaxCase.nothing().year(2026).build(), PersonalReferenceData.FederalYear::disability);
        BigDecimal ontDis2026 = PersonalReferenceData.ontarioAmount(
                PersonalTaxCase.nothing().year(2026).build(), PersonalReferenceData.OntarioYear::disability);
        // Fed oneReturn: 80000 + 10000 = 90000 -> med threshold 2700 -> med 300; disability 10341; CEA 1501 -> total
        // listed = 12142.
        // ON oneReturn: med threshold 2700 -> med 300; disability 10494 -> total listed = 10794.
        PersonalTaxCase withinCap = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("10000.00"))
                .electsRightsOrThings(true)
                .disability(true)
                .medicalExpenses(new BigDecimal("3000.00"))
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .disabilityAmount(BigDecimal.ZERO)
                        .allowableMedicalExpenses(BigDecimal.ZERO)
                        .ontarioDisabilityAmount(BigDecimal.ZERO)
                        .ontarioMedicalExpenses(BigDecimal.ZERO)
                        .build())
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .disabilityAmount(disability2026)
                        .allowableMedicalExpenses(new BigDecimal("600.00"))
                        .canadaEmploymentAmount(new BigDecimal("0.00"))
                        .ontarioDisabilityAmount(ontDis2026.subtract(new BigDecimal("300.00")))
                        .ontarioMedicalExpenses(new BigDecimal("600.00"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(withinCap)).isEmpty();
        PersonalTaxCase oneCentOver = withinCap.toBuilder()
                .rightsOrThingsClaims(withinCap.rightsOrThingsClaims().toBuilder()
                        .ontarioDisabilityAmount(ontDis2026.subtract(new BigDecimal("299.99")))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(oneCentOver)).containsExactly("rightsOrThingsReturn.claims");
        PersonalTaxCase pastTheEntitlement = withinCap.toBuilder()
                .rightsOrThingsClaims(withinCap.rightsOrThingsClaims().toBuilder()
                        .allowableMedicalExpenses(new BigDecimal("600.01"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(pastTheEntitlement))
                .containsExactly("rightsOrThingsReturn.claims.allowableMedicalExpenses");

        // The separate return's gifts limit is the taxpayer's, the final return's net income after its s. 20(12)
        // deduction (s. 118.1(1) "total gifts" (a)(ii), s. 70(2)(c)): $3,750 here, and nil where the final return has a
        // loss. Note: foreignIncome is the foreign part of interest (not added on top of interest).
        PersonalTaxCase f16 = PersonalTaxCase.nothing()
                .year(2026)
                .interest(new BigDecimal("10000.00"))
                .rentalIncome(new BigDecimal("-5000.00"))
                .foreignIncome(new BigDecimal("5000.00"))
                .foreignTaxPaid(new BigDecimal("1250.00")) // s. 20(11) = 500
                .foreignTaxDeducted(new BigDecimal("750.00")) // s. 20(12) = 750 -> final net = 3750; + owed 10000 =
                // 13750 on oneReturn
                .donations(new BigDecimal("20000.00"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("10000.00"))
                .electsRightsOrThings(true)
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .giftsClaimed(new BigDecimal("3750.00"))
                        .build())
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .giftsClaimed(new BigDecimal("3750.00"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(f16)).isEmpty();
        assertThat(PersonalTaxModel.refusals(f16.toBuilder()
                        .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                                .giftsClaimed(new BigDecimal("3750.01"))
                                .build())
                        .build()))
                .containsExactly("rightsOrThingsReturn.claims.giftsClaimed");
        PersonalTaxCase f16Over = PersonalTaxCase.nothing()
                .year(2026)
                .interest(new BigDecimal("3000.00"))
                .rentalIncome(new BigDecimal("-6000.00"))
                .foreignIncome(new BigDecimal("2000.00"))
                .foreignTaxPaid(new BigDecimal("750.00")) // s. 20(11) = 450
                .foreignTaxDeducted(
                        new BigDecimal("300.00")) // s. 20(12) = 300 -> final loss -3750 -> oneReturn net with
                // owed 10000 = 6250 (giftsLimit = 6250)
                .donations(new BigDecimal("20000.00"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("10000.00"))
                .electsRightsOrThings(true)
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .giftsClaimed(BigDecimal.ZERO)
                        .build())
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .giftsClaimed(new BigDecimal("0.01"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(f16Over)).containsExactly("rightsOrThingsReturn.claims.giftsClaimed");

        // Separate return claims without death/owed -> refused on rightsOrThingsReturn & finalReturnClaims
        PersonalTaxCase notDeceased = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("50000.00"))
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .disabilityAmount(BigDecimal.ZERO)
                        .build())
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .disabilityAmount(BigDecimal.ZERO)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(notDeceased))
                .containsExactlyInAnyOrder("rightsOrThingsReturn", "finalReturnClaims");

        // Single: deceased claims child (b) on BOTH final and separate 70(2) returns (valid under s. 70(2)(a)/(c))
        PersonalTaxCase standaloneB6 = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("40000.00"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("20000.00"))
                .electsRightsOrThings(true)
                .childAge(5)
                .claimsProvincialSpouseAmount(false)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                .rightsOrThingsClaimsSpouseAmount(false)
                .rightsOrThingsClaimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .rightsOrThingsEligibleDependantClaimant(FIRST)
                        .rightsOrThingsProvincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(standaloneB6)).isEmpty();
        assertThat(cent(PersonalTaxModel.exactLines(standaloneB6), "T1.30400")).isEqualByComparingTo("16452.00");
        assertThat(cent(PersonalTaxModel.exactLines(standaloneB6), PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualByComparingTo("0.00");

        // Cross-spouse (4)(b) conflict: deceased (second dies) claims child on 70(2) while surviving first claims child
        // on final -> refused!
        CoupleCase b6Conflict = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("40000.00"))
                        .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                                .eligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                                .rightsOrThingsEligibleDependantClaimant(PersonalTaxCase.Claimant.SECOND)
                                .build())
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("40000.00"))
                        .employmentOwedAtDeath(new BigDecimal("20000.00"))
                        .electsRightsOrThings(true)
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                5,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                false,
                false,
                null,
                false,
                null);
        b6Conflict = given(
                b6Conflict,
                f -> f.claimsProvincialSpouseAmount(false),
                s -> s.claimsProvincialSpouseAmount(false)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false));
        assertThat(b6Conflict.refusals())
                .containsExactlyInAnyOrder(
                        "dependants[0].claims.eligibleDependantClaimantId",
                        "dependants[0].claims.rightsOrThingsEligibleDependantClaimantId");
    }

    @Test
    void rc4065Worked2025ExamplesAndTopUpRates() {
        // 1. Richard & Pauline (2025): Richard $2,500, Pauline $2,000, Jen (16) $1,800 -> $6,300 on 33099; Rob (19)
        // $1,300 on 33199. Pauline net $55,000 -> 3% $1,650 -> 33200 = $4,650.00; Richard net $42,000 -> 3% $1,260 ->
        // 33200 = $5,040.00.
        CoupleCase richardAndPauline = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2025)
                        .otherIncome(new BigDecimal("55000.00"))
                        .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.FIRST, new BigDecimal("2000.00"))))
                        .childRelationship(PersonalTaxCase.Relationship.CHILD)
                        .firstChildMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.FIRST, new BigDecimal("1800.00"))))
                        .adultDependantRelationship(PersonalTaxCase.Relationship.CHILD)
                        .adultDependantAgeAtYearEnd(19)
                        .adultDependantInfirm(false)
                        .firstAdultMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.SECOND, new BigDecimal("1300.00"))))
                        .firstAdultClaims(
                                PersonalTaxCase.DependantClaims.builder().build())
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2025)
                        .otherIncome(new BigDecimal("42000.00"))
                        .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.FIRST, new BigDecimal("2500.00"))))
                        .build(),
                BigDecimal.ZERO,
                false,
                new BigDecimal("10000.00"),
                16,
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
        richardAndPauline = given(
                richardAndPauline,
                f -> f.claimsProvincialSpouseAmount(false).firstChildClaims(claims().build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var paulineRet = richardAndPauline.firstReturn();
        var richardRet = richardAndPauline.secondReturn();
        assertThat(FederalTaxModel.line33099(paulineRet)).isEqualByComparingTo("6300.00");
        assertThat(FederalTaxModel.line33199(paulineRet)).isEqualByComparingTo("0.00");
        assertThat(FederalTaxModel.medicalExpenseAmount(paulineRet)).isEqualByComparingTo("4650.00");
        assertThat(FederalTaxModel.line33099(richardRet)).isEqualByComparingTo("0.00");
        assertThat(FederalTaxModel.line33199(richardRet)).isEqualByComparingTo("1000.00"); // 1300 - 3% of 10000
        // s. 118.2(1): (B − C) + D, B nil, C the lesser of $2,834 and 3% of $42,000, 1,260.00: −260.00, nil (s. 257).
        // RC4065's example floors B − C first, as Schedule 1 does, and gives 1,000.00; the Act's formula doesn't.
        assertThat(FederalTaxModel.medicalExpenseAmount(richardRet)).isEqualByComparingTo("0.00");

        // When Richard (second) pays all of Pauline + Richard + Jen: 33099 = 6300, 33200 = 5040.00.
        CoupleCase richardPayer = new CoupleCase(
                richardAndPauline.first().toBuilder()
                        .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.SECOND, new BigDecimal("2000.00"))))
                        .firstChildMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.SECOND, new BigDecimal("1800.00"))))
                        .build(),
                richardAndPauline.second().toBuilder()
                        .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.SECOND, new BigDecimal("2500.00"))))
                        .build(),
                BigDecimal.ZERO,
                false,
                BigDecimal.ZERO,
                16,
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
        assertThat(FederalTaxModel.line33099(richardPayer.secondReturn())).isEqualByComparingTo("6300.00");
        assertThat(FederalTaxModel.line33199(richardPayer.secondReturn())).isEqualByComparingTo("1300.00");
        assertThat(FederalTaxModel.medicalExpenseAmount(richardPayer.secondReturn()))
                .isEqualByComparingTo("6340.00");

        // 2. Dali (2025, 38, $35,000 pension, DTC, $16,000 attendant care):
        // Option 1: $10,000 (b.1) + $10,138 (31600) -> 37,217 * 14.5% = 5,396.47 > 5,075 -> T1.42000 = $0.00
        PersonalTaxCase daliOpt1 = PersonalTaxCase.nothing()
                .year(2025)
                .age(38)
                .pensionIncome(new BigDecimal("35000.00"))
                .disability(true)
                .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("16000.00"),
                        PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP)))
                .build();
        assertThat(PersonalTaxModel.refusals(daliOpt1)).isEmpty();
        var daliOpt1Lines = PersonalTaxModel.exactLines(daliOpt1);
        assertThat(FederalTaxModel.line33099(daliOpt1)).isEqualByComparingTo("10000.00");
        assertThat(OntarioTaxModel.line58689(daliOpt1)).isEqualByComparingTo("16000.00");
        assertThat(cent(daliOpt1Lines, "T1.30000")).isEqualByComparingTo("16129.00");
        assertThat(cent(daliOpt1Lines, "T1.31400")).isEqualByComparingTo("2000.00");
        assertThat(cent(daliOpt1Lines, "T1.31600")).isEqualByComparingTo("10138.00");
        assertThat(cent(daliOpt1Lines, "T1.33200")).isEqualByComparingTo("8950.00");
        assertThat(cent(daliOpt1Lines, "T1.33500")).isEqualByComparingTo("37217.00");
        assertThat(cent(daliOpt1Lines, "T1.33800")).isEqualByComparingTo("5396.47");
        assertThat(cent(daliOpt1Lines, "T1.42000")).isEqualByComparingTo("0.00");
        assertThat(cent(daliOpt1Lines, "ON428.58440")).isEqualByComparingTo("10298.00");

        // Option 2: $16,000 full-time attendant (b)/(c), claimsDisabilityAmount = false -> 33,079 * 14.5% = 4,796.46
        // -> T1.42000 = $278.54
        PersonalTaxCase daliOpt2 = PersonalTaxCase.nothing()
                .year(2025)
                .age(38)
                .pensionIncome(new BigDecimal("35000.00"))
                .disability(true)
                .claimsDisabilityAmount(false)
                .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("16000.00"),
                        PersonalTaxCase.MedicalExpenseKind.ATTENDANT_OR_NURSING_WITH_DTC)))
                .build();
        assertThat(PersonalTaxModel.refusals(daliOpt2)).isEmpty();
        var daliOpt2Lines = PersonalTaxModel.exactLines(daliOpt2);
        assertThat(FederalTaxModel.line33099(daliOpt2)).isEqualByComparingTo("16000.00");
        assertThat(cent(daliOpt2Lines, "T1.31600")).isEqualByComparingTo("0.00");
        assertThat(cent(daliOpt2Lines, "T1.33200")).isEqualByComparingTo("14950.00");
        assertThat(cent(daliOpt2Lines, "T1.33500")).isEqualByComparingTo("33079.00");
        assertThat(cent(daliOpt2Lines, "T1.33800")).isEqualByComparingTo("4796.46");
        assertThat(cent(daliOpt2Lines, "T1.42000")).isEqualByComparingTo("278.54");
        assertThat(cent(daliOpt2Lines, "ON428.58440")).isEqualByComparingTo("0.00");

        // 3. Judy (2025, 57, $45,000 pension, DTC, $24,000 attendant care):
        // Option 1: $10,000 (b.1) + $10,138 -> 36,917 * 14.5% = 5,352.97 -> T1.42000 = $1,172.03; ON 58689 capped at
        // 2025 $17,627
        PersonalTaxCase judyOpt1 = PersonalTaxCase.nothing()
                .year(2025)
                .age(57)
                .pensionIncome(new BigDecimal("45000.00"))
                .disability(true)
                .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("24000.00"),
                        PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP)))
                .build();
        assertThat(PersonalTaxModel.refusals(judyOpt1)).isEmpty();
        var judyOpt1Lines = PersonalTaxModel.exactLines(judyOpt1);
        assertThat(FederalTaxModel.line33099(judyOpt1)).isEqualByComparingTo("10000.00");
        assertThat(OntarioTaxModel.line58689(judyOpt1)).isEqualByComparingTo("17627.00");
        assertThat(cent(judyOpt1Lines, "T1.33200")).isEqualByComparingTo("8650.00");
        assertThat(cent(judyOpt1Lines, "T1.33500")).isEqualByComparingTo("36917.00");
        assertThat(cent(judyOpt1Lines, "T1.42000")).isEqualByComparingTo("1172.03");

        // Option 2: $24,000 (c) full-time attendant, claimsDisabilityAmount = false -> 40,779 * 14.5% = 5,912.96 ->
        // T1.42000 = $612.04
        PersonalTaxCase judyOpt2 = PersonalTaxCase.nothing()
                .year(2025)
                .age(57)
                .pensionIncome(new BigDecimal("45000.00"))
                .disability(true)
                .claimsDisabilityAmount(false)
                .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("24000.00"),
                        PersonalTaxCase.MedicalExpenseKind.FULL_TIME_ATTENDANT_AT_HOME)))
                .build();
        assertThat(PersonalTaxModel.refusals(judyOpt2)).isEmpty();
        var judyOpt2Lines = PersonalTaxModel.exactLines(judyOpt2);
        assertThat(FederalTaxModel.line33099(judyOpt2)).isEqualByComparingTo("24000.00");
        assertThat(OntarioTaxModel.line58689(judyOpt2)).isEqualByComparingTo("24000.00");
        assertThat(cent(judyOpt2Lines, "T1.33200")).isEqualByComparingTo("22650.00");
        assertThat(cent(judyOpt2Lines, "T1.33500")).isEqualByComparingTo("40779.00");
        assertThat(cent(judyOpt2Lines, "T1.42000")).isEqualByComparingTo("612.04");

        // 4. 2025 top-up (3.45%) vs post-2030 (0%): credits past 14.5% * $57,375 = $8,319.375
        PersonalTaxCase topUp2025 = PersonalTaxCase.nothing()
                .year(2025)
                .otherIncome(new BigDecimal("100000.00"))
                .medicalExpenses(new BigDecimal("60000.00"))
                .build();
        var topUp2025Lines = PersonalTaxModel.exactLines(topUp2025);
        // 33500 = 16129 + (60000 - 2834) = 73295 -> 73295 * 0.145 = 10627.775 -> 10627.78
        // topUp = (10627.78 - 0.145 * 57375) * 0.0345 = (10627.78 - 8319.375) * 0.0345 = 2308.405 * 0.0345 = 79.64
        assertThat(cent(topUp2025Lines, "T1.34990")).isEqualByComparingTo("79.64");
        PersonalTaxCase topUp2031 = topUp2025.toBuilder().year(2031).build();
        assertThat(cent(PersonalTaxModel.exactLines(topUp2031), "T1.34990")).isEqualByComparingTo("0.00");
    }

    @Test
    void partB4AndD14MedicalCapsAllocationAndRefusals() {
        // 1. (b.1) paid by FIRST ($7,000) and SECOND ($6,000) for disabled child1 in 2026: each payer's own limit for
        // the patient (s. 118.2(2)(b.1), "the individual" the payer), $10,000 federal, Ontario's $17,962 -> FIRST
        // 33099 and 58689 = $7,000, SECOND's = $6,000.
        CoupleCase multiB1 = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("120000.00"))
                        .childDisabled(true)
                        .firstChildMedicalExpenses(List.of(
                                PersonalTaxCase.MedicalExpense.of(
                                        PersonalTaxCase.Claimant.FIRST,
                                        new BigDecimal("7000.00"),
                                        PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP),
                                PersonalTaxCase.MedicalExpense.of(
                                        PersonalTaxCase.Claimant.SECOND,
                                        new BigDecimal("6000.00"),
                                        PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP)))
                        .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                                .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                                .build())
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("120000.00"))
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                8,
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
        multiB1 =
                given(multiB1, f -> f.claimsProvincialSpouseAmount(false), s -> s.claimsProvincialSpouseAmount(false));
        assertThat(multiB1.refusals()).isEmpty();
        assertThat(FederalTaxModel.line33099(multiB1.firstReturn())).isEqualByComparingTo("7000.00");
        assertThat(FederalTaxModel.line33099(multiB1.secondReturn())).isEqualByComparingTo("6000.00");
        assertThat(OntarioTaxModel.line58689(multiB1.firstReturn())).isEqualByComparingTo("7000.00");
        assertThat(OntarioTaxModel.line58689(multiB1.secondReturn())).isEqualByComparingTo("6000.00");

        // 2. Deceased payer (b.1) cap ($20,000 Fed, $35,923 ON 2026) + Option 2 across 70(2) returns + GG cap:
        PersonalTaxCase deceasedB1 = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("150000.00"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .disability(true)
                .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("40000.00"),
                        PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP)))
                .build();
        assertThat(FederalTaxModel.line33099(deceasedB1)).isEqualByComparingTo("20000.00");
        assertThat(OntarioTaxModel.line58689(deceasedB1)).isEqualByComparingTo("35923.00");

        // On 70(2) return, setting disabilityAmount = 0 on BOTH finalReturnClaims and rightsOrThingsClaims allows
        // (b)/(c)/(d) cleanly (and zeros Ontario 58440 under s. 9(12) / s. 118.3(1)(c)):
        PersonalTaxCase rotOpt2 = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("50000.00"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("30000.00"))
                .electsRightsOrThings(true)
                .disability(true)
                .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("15000.00"),
                        PersonalTaxCase.MedicalExpenseKind.NURSING_HOME)))
                .claimsProvincialSpouseAmount(false)
                .finalReturnClaims(finalReturnClaims("0", "0", "13500", "0", "0", "13500"))
                .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                .rightsOrThingsClaimsSpouseAmount(false)
                .rightsOrThingsClaimsProvincialSpouseAmount(false)
                .build();
        assertThat(PersonalTaxModel.refusals(rotOpt2)).isEmpty();
        assertThat(FederalTaxModel.line33099(rotOpt2)).isEqualByComparingTo("15000.00");
        assertThat(cent(PersonalTaxModel.exactLines(rotOpt2), "ON428.58440")).isEqualByComparingTo("0.00");

        // 3. Under-18 GRANDCHILD goes to 33199/58729 on child's net income threshold; 2026 adult parent nursing home
        // capped at Ontario GG $15,846:
        PersonalTaxCase dep33199 = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("100000.00"))
                .spouseNetIncome(new BigDecimal("80000.00"))
                .childAge(12)
                .childRelationship(PersonalTaxCase.Relationship.GRANDCHILD)
                .childNetIncome(new BigDecimal("10000.00")) // 3% = $300
                .firstChildMedicalExpenses(List.of(
                        PersonalTaxCase.MedicalExpense.of(PersonalTaxCase.Claimant.FIRST, new BigDecimal("2000.00"))))
                .adultDependantIncome(new BigDecimal("10000.00")) // 3% = $300
                .adultDependantInfirm(true)
                .firstAdultClaims(PersonalTaxCase.DependantClaims.builder()
                        .caregiverClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .firstAdultMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("20000.00"),
                        PersonalTaxCase.MedicalExpenseKind.NURSING_HOME)))
                .build();
        assertThat(PersonalTaxModel.refusals(dep33199)).isEmpty();
        assertThat(FederalTaxModel.line33099(dep33199)).isEqualByComparingTo("0.00");
        assertThat(FederalTaxModel.line33199(dep33199)).isEqualByComparingTo("21400.00"); // 1700 + 19700
        assertThat(OntarioTaxModel.line58689(dep33199)).isEqualByComparingTo("0.00");
        assertThat(OntarioTaxModel.line58729(dep33199)).isEqualByComparingTo("17546.00"); // 1700 + min(15846, 19700)

        // The parent the first's caregiver amount (given), SECOND paying medical for them -> SECOND gets 33199/58729,
        // not 30450/31800
        CoupleCase legacySecondAdultMed = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("80000.00"))
                        .firstAdultMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.SECOND, new BigDecimal("5000.00"))))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("80000.00"))
                        .build(),
                BigDecimal.ZERO,
                false,
                new BigDecimal("5000.00"),
                null,
                false,
                false,
                true,
                false,
                null,
                false,
                false,
                null,
                false,
                null);
        legacySecondAdultMed = given(
                legacySecondAdultMed,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().caregiverClaimant(FIRST).build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var legacySecondLines = PersonalTaxModel.exactLines(legacySecondAdultMed.secondReturn());
        assertThat(FederalTaxModel.line33199(legacySecondAdultMed.secondReturn()))
                .isEqualByComparingTo("4850.00");
        assertThat(cent(legacySecondLines, "T1.30450")).isEqualByComparingTo("0.00");
        assertThat(cent(legacySecondLines, "T1.31800")).isEqualByComparingTo("0.00");

        // 4. All medical expense refusals:
        PersonalTaxCase badMed = PersonalTaxCase.nothing()
                .year(2026)
                .claimsDisabilityAmount(true)
                .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.SECOND,
                        new BigDecimal("1000.00"),
                        PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP,
                        new BigDecimal("1200.00"))))
                .spouseMedicalExpenses(List.of(
                        PersonalTaxCase.MedicalExpense.of(PersonalTaxCase.Claimant.FIRST, new BigDecimal("500.00"))))
                .childAge(8)
                .childDisabled(true)
                .firstChildMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("4000.00"),
                        PersonalTaxCase.MedicalExpenseKind.FULL_TIME_ATTENDANT_AT_HOME)))
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .childCarePayments(List.of(PersonalTaxCase.ChildCarePayment.of(
                        PersonalTaxCase.ChildTarget.UNKNOWN, new BigDecimal("500.00"))))
                .build();
        assertThat(PersonalTaxModel.refusals(badMed))
                .containsExactlyInAnyOrder(
                        "claimsDisabilityAmount",
                        "medicalExpenses[0].payerId",
                        "medicalExpenses[0].careOrSupervision",
                        "medicalExpenses[0].kind",
                        "spouseMedicalExpenses[0].payerId",
                        "dependants[0].medicalExpenses[0].kind",
                        "childCarePayments[0].dependantId");
    }

    @Test
    void partA13Item7PerChildCarePaymentsAndDisabilitySupplementReduction() {
        // 1. Disabled child (age 10) with $15,000 childCarePayments (2/3 earned income $9,000 caps 21400 at $6,000),
        // PLUS $12,000 (b.1) attendant care ($10,000 fed allowed vs $12,000 ON) + $1,500 OTHER ($900
        // careOrSupervision):
        // Total federal care/supervision in C(a) = 15,000 (Part A) + 10,000 (fed b.1) + 900 (OTHER) = 25,900
        // (> thresholds -> clears federal $3,533 and Ontario indexed $2,451+$4,185 supplements, leaving base 31800 /
        // 58480).
        // Verify non-saturated C(a) exact arithmetic too:
        // Child 1 (age 10, disabled) has $2,000 Part A + $1,000 OTHER.careOrSupervision + Child 2 (age 5, not disabled)
        // has $5,000 Part A; employer income $90,000 -> 21400 = $7,000.00;
        // Child 1 C(a) total care = $3,000 (per-child Part A $2,000 + $1,000 medical, even with 2 children!).
        // 2026 Federal threshold $2,050 indexed = $3,533; supplement $3,500 indexed = $6,032; 3000 < 3533 -> wait use
        // $4,000 Part A:
        // Use $3,500 Part A + $1,000 OTHER.careOrSupervision = $4,500 -> excess over $3,533 = $967 ->
        // Federal 31800 = 10,341 + (6,032 - 967) = 15,406.00;
        // Ontario indexed 2026 (2451 -> $3,585, 4185 -> $6,120, 7175 -> $10,494): excess = 4500 - 3585 = 915 ->
        // ON428.58480 = 10,494 + (6,120 - 915) = 15,699.00!
        PersonalTaxCase twoKidsCare = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("90000.00"))
                .childAge(10)
                .childDisabled(true)
                .firstChildMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("1800.00"),
                        PersonalTaxCase.MedicalExpenseKind.OTHER,
                        new BigDecimal("1000.00"))))
                .secondChildAge(5)
                .childCarePayments(List.of(
                        PersonalTaxCase.ChildCarePayment.of(
                                PersonalTaxCase.ChildTarget.FIRST_CHILD, new BigDecimal("3500.00")),
                        PersonalTaxCase.ChildCarePayment.of(
                                PersonalTaxCase.ChildTarget.SECOND_CHILD, new BigDecimal("5000.00"))))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .secondChildClaims(claims().build())
                .build();
        assertThat(PersonalTaxModel.refusals(twoKidsCare)).isEmpty();
        var twoKidsLines = PersonalTaxModel.exactLines(twoKidsCare);
        assertThat(PersonalTaxModel.childCareDeduction(twoKidsCare)).isEqualByComparingTo("8500.00");
        BigDecimal fedBase =
                PersonalReferenceData.federalAmount(twoKidsCare, PersonalReferenceData.FederalYear::disability);
        BigDecimal fedSupp = PersonalReferenceData.federalAmount(
                twoKidsCare, PersonalReferenceData.FederalYear::disabilitySupplement);
        BigDecimal fedCareThresh = PersonalReferenceData.federalAmount(
                twoKidsCare, PersonalReferenceData.FederalYear::disabilityCareThreshold);
        BigDecimal expectedFed31800 = fedBase.add(fedSupp.subtract(new BigDecimal("4500.00").subtract(fedCareThresh)));
        assertThat(cent(twoKidsLines, "T1.31800")).isEqualByComparingTo(expectedFed31800);
        BigDecimal onBase =
                PersonalReferenceData.ontarioAmount(twoKidsCare, PersonalReferenceData.OntarioYear::disability);
        BigDecimal onSupp = PersonalReferenceData.ontarioAmount(
                twoKidsCare, PersonalReferenceData.OntarioYear::disabilitySupplement);
        BigDecimal onCareThresh = PersonalReferenceData.ontarioAmount(
                twoKidsCare, PersonalReferenceData.OntarioYear::disabilityCareThreshold);
        BigDecimal expectedOn58480 = onBase.add(onSupp.subtract(new BigDecimal("4500.00").subtract(onCareThresh)));
        assertThat(cent(twoKidsLines, "ON428.58480")).isEqualByComparingTo(expectedOn58480);

        // 2. Verify C(a) is capped at the actual s. 63 deduction (line 21400), not raw Part A payments:
        // Part A = $12,000, earned income = $6,000 -> 2/3 = $4,000 (21400 = $4,000) -> C(a) care = $4,000.
        PersonalTaxCase cappedCare = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("6000.00"))
                .otherIncome(new BigDecimal("100000.00"))
                .childAge(10)
                .childDisabled(true)
                .childCarePayments(List.of(PersonalTaxCase.ChildCarePayment.of(
                        PersonalTaxCase.ChildTarget.FIRST_CHILD, new BigDecimal("12000.00"))))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.childCareDeduction(cappedCare)).isEqualByComparingTo("4000.00");
        assertThat(cent(PersonalTaxModel.exactLines(cappedCare), "T1.31800"))
                .isEqualByComparingTo(fedBase.add(fedSupp.subtract(new BigDecimal("4000.00").subtract(fedCareThresh))));

        // With Part A = $4,500 on employmentIncome = $3,000 -> 21400 = $2,000 (< threshold), so no supplement
        // reduction applies under s. 118.3(1) C(a)(ii)(A) / TA 2007 s. 9(12) M(a).
        PersonalTaxCase partABelow21400Cap = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("3000.00"))
                .otherIncome(new BigDecimal("90000.00"))
                .childAge(10)
                .childDisabled(true)
                .childCarePayments(List.of(PersonalTaxCase.ChildCarePayment.of(
                        PersonalTaxCase.ChildTarget.FIRST_CHILD, new BigDecimal("4500.00"))))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.childCareDeduction(partABelow21400Cap)).isEqualByComparingTo("2000.00");
        assertThat(cent(PersonalTaxModel.exactLines(partABelow21400Cap), "T1.31800"))
                .isEqualByComparingTo(fedBase.add(fedSupp));
        assertThat(cent(PersonalTaxModel.exactLines(partABelow21400Cap), "ON428.58480"))
                .isEqualByComparingTo(onBase.add(onSupp));

        // 3. Attendant/nursing-home medical (s. 118.2(2)(c)) on disabled child (with 31800 declined) drops T778
        // annualChildCareAmount from $11,000 to $8,000 (age 5):
        PersonalTaxCase medicalDropsT778Cap = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("90000.00"))
                .childAge(5)
                .childDisabled(true)
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .disabilityClaimant(PersonalTaxCase.Claimant.NOBODY)
                        .build())
                .firstChildMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("12000.00"),
                        PersonalTaxCase.MedicalExpenseKind.FULL_TIME_ATTENDANT_AT_HOME)))
                .childCarePayments(List.of(PersonalTaxCase.ChildCarePayment.of(
                        PersonalTaxCase.ChildTarget.FIRST_CHILD, new BigDecimal("11000.00"))))
                .build();
        assertThat(PersonalTaxModel.refusals(medicalDropsT778Cap)).isEmpty();
        assertThat(PersonalTaxModel.childCareDeduction(medicalDropsT778Cap)).isEqualByComparingTo("8000.00");

        // 4. Verify Ontario s. 9(12) M reads the Federal s. 118.2(2)(b.1) $10,000 cap (not Ontario's indexed (b.1)):
        // In 2030 at 15% inflation, ON care threshold ($6,271) + ON supplement ($10,705) > $10,000, while ON 58689
        // allows all $14,000; ON428.58480 must subtract excess using $10,000 (Federal 118.2), not $14,000!
        PersonalTaxCase onReadsFedB1Cap = PersonalTaxCase.nothing()
                .year(2030)
                .inflation(new BigDecimal("0.15"))
                .otherIncome(new BigDecimal("120000.00"))
                .childAge(10)
                .childDisabled(true)
                .firstChildMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("14000.00"),
                        PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP)))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        assertThat(FederalTaxModel.line33099(onReadsFedB1Cap)).isEqualByComparingTo("10000.00");
        assertThat(OntarioTaxModel.line58689(onReadsFedB1Cap)).isEqualByComparingTo("14000.00");
        BigDecimal onBase2030 =
                PersonalReferenceData.ontarioAmount(onReadsFedB1Cap, PersonalReferenceData.OntarioYear::disability);
        BigDecimal onSupp2030 = PersonalReferenceData.ontarioAmount(
                onReadsFedB1Cap, PersonalReferenceData.OntarioYear::disabilitySupplement);
        BigDecimal onThresh2030 = PersonalReferenceData.ontarioAmount(
                onReadsFedB1Cap, PersonalReferenceData.OntarioYear::disabilityCareThreshold);
        BigDecimal expectedOn584802030 =
                onBase2030.add(onSupp2030.subtract(new BigDecimal("10000.00").subtract(onThresh2030)));
        assertThat(cent(PersonalTaxModel.exactLines(onReadsFedB1Cap), "ON428.58480"))
                .isEqualByComparingTo(expectedOn584802030);
    }

    @Test
    void deathYearSpouseChildCareSupplementAndSeparateSplitDividendSlip() {
        // 1. ITA s. 118.3(1) C(a)(ii)(A) reads all s. 63 deductions "by any person" in a death year
        // (!supportingPersons()):
        // first deducts $3,000, second deducts $2,000 -> total $5,000 reduces child's supplement by $5,000 - $3,533 =
        // $1,467 (leaving 31800 = 10,341 + (6,032 - 1,467) = $14,906.00 instead of only $3,000's $16,373.00).
        CoupleCase deathChildCare = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .employmentIncome(new BigDecimal("80000.00"))
                        .childCareExpenses(new BigDecimal("3000.00"))
                        .childDisabled(true)
                        .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                                .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                                .build())
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .employmentIncome(new BigDecimal("60000.00"))
                        .childCareExpenses(new BigDecimal("2000.00"))
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                10,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                false,
                false,
                null,
                false,
                true);
        deathChildCare = given(
                deathChildCare,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().disabilityClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        BigDecimal fedBase = PersonalReferenceData.federalAmount(
                deathChildCare.first(), PersonalReferenceData.FederalYear::disability);
        BigDecimal fedSupp = PersonalReferenceData.federalAmount(
                deathChildCare.first(), PersonalReferenceData.FederalYear::disabilitySupplement);
        BigDecimal fedThresh = PersonalReferenceData.federalAmount(
                deathChildCare.first(), PersonalReferenceData.FederalYear::disabilityCareThreshold);
        BigDecimal expected31800 = fedBase.add(fedSupp.subtract(new BigDecimal("5000.00").subtract(fedThresh)));
        assertThat(cent(PersonalTaxModel.exactLines(deathChildCare.firstReturn()), "T1.31800"))
                .isEqualByComparingTo(expected31800);

        // 2. allDividends keeps split dividends on a separate slip matching T1.12000 / T1.12010:
        // regular eligible $100.04 (gross-up 38.0152 -> $38.02) + split eligible $0.04 (gross-up 0.0152 -> $0.02):
        // gross-ups sum to $38.04 (not combined $100.08 * 0.38 = $38.03), so T1.40425 = floor/round(38.02*6/11) +
        // round(0.02*6/11) = 20.74 + 0.01 = 20.75 (and T1.12000 = 138.06 + 0.06 = 138.12).
        PersonalTaxCase splitAndRegular = PersonalTaxCase.nothing()
                .year(2026)
                .eligibleDividends(new BigDecimal("100.04"))
                .splitEligibleDividends(new BigDecimal("0.04"))
                .build();
        var divLines = PersonalTaxModel.exactLines(splitAndRegular);
        assertThat(cent(divLines, "T1.12000")).isEqualByComparingTo("138.12");
        assertThat(cent(divLines, "T1.40425")).isEqualByComparingTo("20.75");
        assertThat(cent(divLines, "ON428.61520"))
                .isEqualByComparingTo("13.81"); // round(38.04 * 0.363158) = 13.8145 -> 13.81
    }

    @Test
    void unrelatedNonInfirmChildDisabilityTransferGated() {
        // 1. Single taxpayer with 1-year-old NIECE_OR_NEPHEW, childInfirm = false, childDisabled = true:
        // Neither s. 118(1)(b) (not related under s. 251(6)) nor s. 118(1)(d) (not infirm) can apply, so s. 118.3(2)(a)
        // and TA 2007 s. 9(13) / s. 20(7)(b) C are nil; attendant medical on the child is not barred by s. 118.3(2)(b).
        PersonalTaxCase nieceNonInfirm = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("50000.00"))
                .childAge(1)
                .childRelationship(PersonalTaxCase.Relationship.NIECE_OR_NEPHEW)
                .childInfirm(false)
                .childDisabled(true)
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().build())
                .build();
        assertThat(PersonalTaxModel.refusals(nieceNonInfirm)).isEmpty();
        var nieceLines = PersonalTaxModel.exactLines(nieceNonInfirm);
        assertThat(cent(nieceLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(nieceLines, "T1.31800")).isEqualByComparingTo("0.00");
        assertThat(cent(nieceLines, "ON428.58480")).isEqualByComparingTo("0.00");
        BigDecimal expectedOnlyB = PersonalReferenceData.ontarioAmount(
                        nieceNonInfirm, PersonalReferenceData.OntarioYear::basicReduction)
                .add(PersonalReferenceData.ontarioAmount(
                        nieceNonInfirm, PersonalReferenceData.OntarioYear::dependantReduction));
        assertThat(OntarioTaxModel.personalAmount(nieceNonInfirm, PersonalTaxModel.netIncome(nieceNonInfirm)))
                .isEqualByComparingTo(expectedOnlyB);

        PersonalTaxCase nieceNonInfirmAttendant = nieceNonInfirm.toBuilder()
                .firstChildMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("4000.00"),
                        PersonalTaxCase.MedicalExpenseKind.FULL_TIME_ATTENDANT_AT_HOME)))
                .build();
        assertThat(PersonalTaxModel.refusals(nieceNonInfirmAttendant)).isEmpty();

        PersonalTaxCase nieceExplicitDis = nieceNonInfirm.toBuilder()
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(nieceExplicitDis))
                .containsExactly("dependants[0].claims.disabilityClaimantId");

        // 2. When infirm = true on a NIECE_OR_NEPHEW under 18, s. 118.3(2)(a)(ii)(A) + s. 118(1)(d) grants 31800/58480
        // and Ontario reduction C.
        PersonalTaxCase nieceInfirm = nieceNonInfirm.toBuilder()
                .childInfirm(true)
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().disabilityClaimant(FIRST).build())
                .build();
        var nieceInfirmLines = PersonalTaxModel.exactLines(nieceInfirm);
        assertThat(cent(nieceInfirmLines, "T1.30400")).isEqualByComparingTo("0.00");
        BigDecimal expectedFedChild = PersonalReferenceData.federalAmount(
                        nieceInfirm, PersonalReferenceData.FederalYear::disability)
                .add(PersonalReferenceData.federalAmount(
                        nieceInfirm, PersonalReferenceData.FederalYear::disabilitySupplement));
        BigDecimal expectedOnChild = PersonalReferenceData.ontarioAmount(
                        nieceInfirm, PersonalReferenceData.OntarioYear::disability)
                .add(PersonalReferenceData.ontarioAmount(
                        nieceInfirm, PersonalReferenceData.OntarioYear::disabilitySupplement));
        assertThat(cent(nieceInfirmLines, "T1.31800")).isEqualByComparingTo(expectedFedChild);
        assertThat(cent(nieceInfirmLines, "ON428.58480")).isEqualByComparingTo(expectedOnChild);
        BigDecimal expectedBPlusC = expectedOnlyB.add(PersonalReferenceData.ontarioAmount(
                nieceInfirm, PersonalReferenceData.OntarioYear::dependantReduction));
        assertThat(OntarioTaxModel.personalAmount(nieceInfirm, PersonalTaxModel.netIncome(nieceInfirm)))
                .isEqualByComparingTo(expectedBPlusC);

        // 3. Second child non-infirm NIECE_OR_NEPHEW is also gated out of 31800/58480.
        PersonalTaxCase secondNieceNonInfirm = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("50000.00"))
                .childAge(10)
                .secondChildAge(1)
                .secondChildRelationship(PersonalTaxCase.Relationship.NIECE_OR_NEPHEW)
                .secondChildInfirm(false)
                .secondChildDisabled(true)
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .secondChildClaims(claims().build())
                .build();
        var secondNieceLines = PersonalTaxModel.exactLines(secondNieceNonInfirm);
        assertThat(cent(secondNieceLines, "T1.31800")).isEqualByComparingTo("0.00");
        assertThat(cent(secondNieceLines, "ON428.58480")).isEqualByComparingTo("0.00");
    }

    @Test
    void singleTaxpayerWithQualifyingAdultDependantAndFourC() {
        // 1. Single taxpayer (spouseNetIncome == null, no explicit claims) with infirm parent ($5,000):
        // entitled to s. 118(1)(b) (30400 = 16452 + 2740 - 5000 = 14192), s. 118(4)(c) bars (d) (30450 = 0), and
        // Ontario s. 9(4) (58160 = 11029 + 1103 - 5000 = 7132) beats s. 9(6.1) (58185 = 0).
        PersonalTaxCase singleParent = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .adultDependantIncome(new BigDecimal("5000.00"))
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        assertThat(FederalTaxModel.entitledUnderBForParents(singleParent)).isTrue();
        assertThat(FederalTaxModel.eligibleDependantForParent(singleParent)).isTrue();
        var singleLines = PersonalTaxModel.exactLines(singleParent);
        assertThat(cent(singleLines, "T1.30400")).isEqualByComparingTo("14192.00");
        assertThat(cent(singleLines, "T1.30425")).isEqualByComparingTo("0.00");
        assertThat(cent(singleLines, "T1.30450")).isEqualByComparingTo("0.00");
        assertThat(cent(singleLines, "ON428.58160")).isEqualByComparingTo("7132.00");
        assertThat(cent(singleLines, "ON428.58185")).isEqualByComparingTo("0.00");
        assertThat(OntarioTaxModel.adultDependantCredits(singleParent)).isEqualTo(1);

        // 2. Single taxpayer with higher-income infirm parent ($17,000): (b) = 2192, (e) = 8773 - 2192 = 6581 on 30425;
        // Ontario s. 9(4) = 0, s. 9(7.1) = 6122 on 58185.
        PersonalTaxCase higherIncomeParent = singleParent.toBuilder()
                .adultDependantIncome(new BigDecimal("17000.00"))
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        var higherLines = PersonalTaxModel.exactLines(higherIncomeParent);
        assertThat(cent(higherLines, "T1.30400")).isEqualByComparingTo("2192.00");
        assertThat(cent(higherLines, "T1.30425")).isEqualByComparingTo("6581.00");
        assertThat(cent(higherLines, "T1.30450")).isEqualByComparingTo("0.00");
        assertThat(cent(higherLines, "ON428.58160")).isEqualByComparingTo("0.00");
        assertThat(cent(higherLines, "ON428.58185")).isEqualByComparingTo("6122.00");

        // 3. Single taxpayer with non-infirm PARENT_OR_GRANDPARENT: (b) omits D (16452 - 5000 = 11452), ON428.58160 =
        // 7132, no caregiver/30425/58185, and no Ontario reduction C.
        PersonalTaxCase nonInfirmParent = singleParent.toBuilder()
                .adultDependantRelationship(PersonalTaxCase.Relationship.PARENT_OR_GRANDPARENT)
                .adultDependantInfirm(false)
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        var nonInfirmLines = PersonalTaxModel.exactLines(nonInfirmParent);
        assertThat(cent(nonInfirmLines, "T1.30400")).isEqualByComparingTo("11452.00");
        assertThat(cent(nonInfirmLines, "T1.30425")).isEqualByComparingTo("0.00");
        assertThat(cent(nonInfirmLines, "T1.30450")).isEqualByComparingTo("0.00");
        assertThat(cent(nonInfirmLines, "ON428.58160")).isEqualByComparingTo("7132.00");
        assertThat(cent(nonInfirmLines, "ON428.58185")).isEqualByComparingTo("0.00");
        assertThat(OntarioTaxModel.adultDependantCredits(nonInfirmParent)).isZero();

        // 4. Single taxpayer with infirm NIECE_OR_NEPHEW adult: ineligible for (b), so not barred by (4)(c) -> gets (d)
        // on 30450 (8773) and ON s. 9(6.1) on 58185 (6122).
        PersonalTaxCase infirmAdultNiece = singleParent.toBuilder()
                .adultDependantRelationship(PersonalTaxCase.Relationship.NIECE_OR_NEPHEW)
                .adultDependantInfirm(true)
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().caregiverClaimant(FIRST).build())
                .build();
        var adultNieceLines = PersonalTaxModel.exactLines(infirmAdultNiece);
        assertThat(FederalTaxModel.entitledUnderBForParents(infirmAdultNiece)).isFalse();
        assertThat(cent(adultNieceLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(adultNieceLines, "T1.30450")).isEqualByComparingTo("8773.00");
        assertThat(cent(adultNieceLines, "ON428.58160")).isEqualByComparingTo("0.00");
        assertThat(cent(adultNieceLines, "ON428.58185")).isEqualByComparingTo("6122.00");

        // 5. Two infirm parents with identical income ($5,000 each): first parent gets (b) (30400 = 14192, ON428.58160
        // = 7132). Under s. 118(4)(a), deducting (b) for the first parent ends entitlement to (b) for the second
        // parent, so s. 118(4)(c) does NOT bar s. 118(1)(d) (30450 = 8773) and 30425 = 0; provincially TA 2007 s. 8
        // para. 6 bars s. 9(4) for the second parent and s. 9(6.1) grants 58185 = 6122.
        PersonalTaxCase twoSameIncomeParents = singleParent.toBuilder()
                .secondAdultDependantIncome(new BigDecimal("5000.00"))
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .secondAdultClaims(claims().caregiverClaimant(FIRST).build())
                .build();
        var twoSameLines = PersonalTaxModel.exactLines(twoSameIncomeParents);
        assertThat(cent(twoSameLines, "T1.30400")).isEqualByComparingTo("14192.00");
        assertThat(cent(twoSameLines, "T1.30425")).isEqualByComparingTo("0.00");
        assertThat(cent(twoSameLines, "T1.30450")).isEqualByComparingTo("8773.00");
        assertThat(cent(twoSameLines, "ON428.58160")).isEqualByComparingTo("7132.00");
        assertThat(cent(twoSameLines, "ON428.58185")).isEqualByComparingTo("6122.00");

        // 6. Single taxpayer with NIECE_OR_NEPHEW child (ineligible for (b)) + infirm parent -> parent gets (b).
        PersonalTaxCase nieceChildAndParent = singleParent.toBuilder()
                .childAge(5)
                .childRelationship(PersonalTaxCase.Relationship.NIECE_OR_NEPHEW)
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().build())
                .firstAdultClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        var nieceAndParentLines = PersonalTaxModel.exactLines(nieceChildAndParent);
        assertThat(cent(nieceAndParentLines, "T1.30400")).isEqualByComparingTo("14192.00");
        assertThat(cent(nieceAndParentLines, "ON428.58160")).isEqualByComparingTo("7132.00");

        // 7. Two unequal parents ($18,000 and $5,000): owner's rule selects lower-income second parent for (b), so the
        // first parent is not entitled to (b) under s. 118(4)(a) and receives full s. 118(1)(d) (30450 = 8773,
        // ON428.58185 = 6122) with 30425 = 0.
        PersonalTaxCase twoUnequalParents = singleParent.toBuilder()
                .adultDependantIncome(new BigDecimal("18000.00"))
                .secondAdultDependantIncome(new BigDecimal("5000.00"))
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().caregiverClaimant(FIRST).build())
                .secondAdultClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        var twoUnequalLines = PersonalTaxModel.exactLines(twoUnequalParents);
        assertThat(cent(twoUnequalLines, "T1.30400")).isEqualByComparingTo("14192.00");
        assertThat(cent(twoUnequalLines, "T1.30425")).isEqualByComparingTo("0.00");
        assertThat(cent(twoUnequalLines, "T1.30450")).isEqualByComparingTo("8773.00");
        assertThat(cent(twoUnequalLines, "ON428.58160")).isEqualByComparingTo("7132.00");
        assertThat(cent(twoUnequalLines, "ON428.58185")).isEqualByComparingTo("6122.00");
    }

    @Test
    void fourAStopsFourCForOtherDependantsAndGrantsInfirmChildC() {
        // 1. Single taxpayer claiming (b) on healthy Child 1 + infirm Parent 1 ($5,000): s. 118(4)(a) ends (b)
        // entitlement for Parent 1 -> s. 118(4)(c) does NOT bar (d), so Parent 1 gets T1.30450 = 8773, T1.30425 = 0,
        // ON428.58185 = 6122 alongside Child 1's T1.30400 = 16452 and ON428.58160 = 11029.
        PersonalTaxCase childOneAndParent = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .childAge(10)
                .adultDependantIncome(new BigDecimal("5000.00"))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .firstAdultClaims(claims().caregiverClaimant(FIRST).build())
                .build();
        var childParentLines = PersonalTaxModel.exactLines(childOneAndParent);
        assertThat(PersonalTaxModel.refusals(childOneAndParent)).isEmpty();
        assertThat(cent(childParentLines, "T1.30400")).isEqualByComparingTo("16452.00");
        assertThat(cent(childParentLines, "T1.30425")).isEqualByComparingTo("0.00");
        assertThat(cent(childParentLines, "T1.30450")).isEqualByComparingTo("8773.00");
        assertThat(cent(childParentLines, "ON428.58160")).isEqualByComparingTo("11029.00");
        assertThat(cent(childParentLines, "ON428.58185")).isEqualByComparingTo("6122.00");

        // Same case with explicit DependantClaims naming FIRST on child (b) and caregiver on parent: must not refuse.
        PersonalTaxCase explicitChildAndParent = childOneAndParent.toBuilder()
                .firstAdultClaims(PersonalTaxCase.DependantClaims.builder()
                        .caregiverClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(explicitChildAndParent)).isEmpty();
        var explicitLines = PersonalTaxModel.exactLines(explicitChildAndParent);
        assertThat(cent(explicitLines, "T1.30450")).isEqualByComparingTo("8773.00");
        assertThat(cent(explicitLines, "ON428.58185")).isEqualByComparingTo("6122.00");

        // 2. Infirm non-(b) child under 18 when taxpayer claims (b) on another child OR on an adult parent:
        // TA 2007 s. 20(7)(b) includes factor C ($554 in 2026) in Ontario tax reduction personalAmount (ON428.80).
        PersonalTaxCase twoChildrenSecondInfirm = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("74500.00"))
                .childAge(10)
                .secondChildAge(6)
                .secondChildInfirm(true)
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .secondChildClaims(claims().caregiverClaimant(FIRST).build())
                .build();
        var twoChildrenLines = PersonalTaxModel.exactLines(twoChildrenSecondInfirm);
        assertThat(cent(twoChildrenLines, "T1.30500")).isEqualByComparingTo("2740.00");
        assertThat(cent(twoChildrenLines, "ON428.58160")).isEqualByComparingTo("11029.00");
        assertThat(OntarioTaxModel.personalAmount(
                        twoChildrenSecondInfirm, PersonalTaxModel.netIncome(twoChildrenSecondInfirm)))
                .isEqualByComparingTo("1962.00"); // 300 + 554 + 2*554
        assertThat(cent(twoChildrenLines, "ON428.80")).isEqualByComparingTo("529.69"); // 3924 - 3394.31
        assertThat(cent(
                        PersonalTaxModel.exactLines(twoChildrenSecondInfirm.toBuilder()
                                .secondChildInfirm(false)
                                .claimsProvincialSpouseAmount(false)
                                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                        .provincialEligibleDependantClaimant(FIRST)
                                        .build())
                                .secondChildClaims(claims().build())
                                .build()),
                        "ON428.80"))
                .isEqualByComparingTo("0.00");

        PersonalTaxCase parentBAndInfirmChild = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("62000.00"))
                .childAge(6)
                .childInfirm(true)
                .adultDependantIncome(BigDecimal.ZERO)
                .adultDependantInfirm(false)
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .caregiverClaimant(PersonalTaxCase.Claimant.FIRST)
                        .eligibleDependantClaimant(PersonalTaxCase.Claimant.NOBODY)
                        .build())
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(parentBAndInfirmChild)).isEmpty();
        var parentAndChildLines = PersonalTaxModel.exactLines(parentBAndInfirmChild);
        assertThat(cent(parentAndChildLines, "T1.30400")).isEqualByComparingTo("16452.00");
        assertThat(cent(parentAndChildLines, "T1.30500")).isEqualByComparingTo("2740.00");
        assertThat(OntarioTaxModel.personalAmount(
                        parentBAndInfirmChild, PersonalTaxModel.netIncome(parentBAndInfirmChild)))
                .isEqualByComparingTo("1408.00"); // 300 + 2*554
        assertThat(cent(parentAndChildLines, "ON428.80")).isEqualByComparingTo("565.44"); // 2816 - 2250.56
        assertThat(cent(
                        PersonalTaxModel.exactLines(parentBAndInfirmChild.toBuilder()
                                .childInfirm(false)
                                .claimsProvincialSpouseAmount(false)
                                .firstAdultClaims(claims().eligibleDependantClaimant(FIRST)
                                        .provincialEligibleDependantClaimant(FIRST)
                                        .build())
                                .build()),
                        "ON428.80"))
                .isEqualByComparingTo("0.00");

        // 3. Single taxpayer with ONLY an infirm parent who declines (b) (PersonalTaxCase.Claimant.NOBODY) claims
        // NEITHER (a) nor (b) for
        // anyone -> s. 118(4)(a) does NOT fire -> entitlement to (b) remains -> s. 118(4)(c) still bars (d) and
        // s. 118(1)(e) / TA 2007 s. 9(7.1) still subtract statutory (b) / s. 9(4).
        PersonalTaxCase declinedOnHighParent = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .adultDependantIncome(new BigDecimal("17000.00"))
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().eligibleDependantClaimant(PersonalTaxCase.Claimant.NOBODY)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(declinedOnHighParent)).isEmpty();
        var declinedHighLines = PersonalTaxModel.exactLines(declinedOnHighParent);
        assertThat(cent(declinedHighLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(declinedHighLines, "T1.30450")).isEqualByComparingTo("0.00");
        assertThat(cent(declinedHighLines, "T1.30425")).isEqualByComparingTo("6581.00"); // 8773 - statutory (b) 2192
        assertThat(cent(declinedHighLines, "ON428.58160")).isEqualByComparingTo("0.00");
        assertThat(cent(declinedHighLines, "ON428.58185")).isEqualByComparingTo("6122.00");

        PersonalTaxCase declinedOnLowParent = declinedOnHighParent.toBuilder()
                .adultDependantIncome(new BigDecimal("5000.00"))
                .firstAdultClaims(PersonalTaxCase.DependantClaims.builder()
                        .eligibleDependantClaimant(PersonalTaxCase.Claimant.NOBODY)
                        .provincialEligibleDependantClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(declinedOnLowParent)).isEmpty();
        var declinedLowLines = PersonalTaxModel.exactLines(declinedOnLowParent);
        assertThat(cent(declinedLowLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(declinedLowLines, "T1.30450")).isEqualByComparingTo("0.00");
        assertThat(cent(declinedLowLines, "T1.30425")).isEqualByComparingTo("0.00");
        assertThat(cent(declinedLowLines, "ON428.58160")).isEqualByComparingTo("7132.00");
        assertThat(cent(declinedLowLines, "ON428.58185")).isEqualByComparingTo("0.00");
    }

    @Test
    void coupleWithSpouseKeepsSpouseMarriedDuringTransferAndSeparateReturnCheck() {
        // Married couple where first is disabled, has tuition and an infirm, disabled parent:
        // CoupleCase.withSpouse must keep first married (spouseNetIncome != null) when preparing spouse for
        // unusedAmounts, so first uses caregiver (s. 118(1)(d)) + parent disability instead of becoming single.
        CoupleCase transferWithParent = new CoupleCase(
                PersonalTaxCase.nothing()
                        .age(23)
                        .rentalIncome(new BigDecimal("29802.71"))
                        .interest(new BigDecimal("31301.13"))
                        .disability(true)
                        .childInfirm(true)
                        .tuitionFees(new BigDecimal("16949.42"))
                        .inflation(new BigDecimal("0.018"))
                        .build(),
                PersonalTaxCase.nothing()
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
                        .build(),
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
        transferWithParent = given(
                transferWithParent,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .caregiverClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .build()),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        assertThat(transferWithParent.refusals()).isEmpty();
        var secondLines = PersonalTaxModel.exactLines(transferWithParent.secondReturn());
        assertThat(cent(secondLines, "T1.32600")).isEqualByComparingTo("1568.00");

        // Couple where first dies electing s. 70(2) while second receives a transfer: second must stay married when
        // computing unusedAmounts(personWithFacts) inside CoupleCase.withSpouse.
        CoupleCase deadFirstElectingRot = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("25000.00"))
                        .employmentOwedAtDeath(new BigDecimal("8000.00"))
                        .electsRightsOrThings(true)
                        .disability(true)
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .employmentIncome(new BigDecimal("90000.00"))
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                true,
                true,
                null,
                false,
                null);
        deadFirstElectingRot = given(
                deadFirstElectingRot,
                f -> f.claimsProvincialSpouseAmount(false)
                        .finalReturnClaims(finalReturnClaims("8547.97", "0", "0", "6070.31", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("1793.03", "0", "0", "0", "0", "4423.69", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false),
                s -> s.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true));
        assertThat(deadFirstElectingRot.refusals()).isEmpty();
        var rotSecondLines = PersonalTaxModel.exactLines(deadFirstElectingRot.secondReturn());
        assertThat(cent(rotSecondLines, "T1.32600")).isGreaterThan(BigDecimal.ZERO);
    }

    @Test
    void rightsOrThingsProvincialRefusalNamesAndOverEntitlementClamping() {
        PersonalTaxCase overClaimedSingle = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("60000.00"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("10000.00"))
                .electsRightsOrThings(true)
                .disability(true)
                .finalReturnClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .disabilityAmount(new BigDecimal("50000.00"))
                        .ontarioDisabilityAmount(new BigDecimal("50000.00"))
                        .ontarioMedicalExpenses(new BigDecimal("50000.00"))
                        .build())
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .disabilityAmount(BigDecimal.ZERO)
                        .allowableMedicalExpenses(BigDecimal.ZERO)
                        .ontarioDisabilityAmount(BigDecimal.ZERO)
                        .ontarioMedicalExpenses(BigDecimal.ZERO)
                        .ontarioAdoptionExpenses(new BigDecimal("100.00"))
                        .ontarioPensionAmount(new BigDecimal("100.00"))
                        .ontarioCppEiAmounts(new BigDecimal("100.00"))
                        .ontarioTuitionAmount(new BigDecimal("100.00"))
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(overClaimedSingle))
                .containsExactlyInAnyOrder(
                        "finalReturnClaims.disabilityAmount",
                        "finalReturnClaims.provincialDisabilityAmount",
                        "finalReturnClaims.provincialAllowableMedicalExpenses",
                        "rightsOrThingsReturn.claims.provincialAdoptionExpenses",
                        "rightsOrThingsReturn.claims.provincialPensionAmount",
                        "rightsOrThingsReturn.claims.provincialCppEiAmounts",
                        "rightsOrThingsReturn.claims.provincialTuitionAmount");
    }

    @Test
    void secondDisabledParentAgeRoundingIn2027MatchesStatuteAndWorksheet() {
        // Second disabled parent ($30,000 income, age 70 vs 60) in 2027 (its published amounts):
        // PersonalTaxModel.secondDependant
        // must preserve secondAdultDependantAgeAtYearEnd so TA 2007 s. 9(13) / Worksheet ON428 applies the parent's age
        // amount cleanly (2027 ON bracket[0] > 30000, taxOn = 1515.00 exact, age 70 ON428.58480 = 450.00, the $10,714
        // disability and $6,475 age amounts less $30,000 over the $13,261 basic amount; age 60 = 0).
        PersonalTaxCase marriedWithAgedParent = PersonalTaxCase.nothing()
                .year(2027)
                .inflation(new BigDecimal("0.02"))
                .otherIncome(new BigDecimal("80000.00"))
                .spouseNetIncome(new BigDecimal("60000.00"))
                .adultDependantIncome(new BigDecimal("40000.00"))
                .secondAdultDependantIncome(new BigDecimal("30000.00"))
                .secondAdultDependantDisabled(true)
                .secondAdultDependantAgeAtYearEnd(70)
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().build())
                .secondAdultClaims(claims().disabilityClaimant(FIRST).build())
                .build();
        var agedLines = PersonalTaxModel.exactLines(marriedWithAgedParent);
        assertThat(cent(agedLines, "ON428.58480")).isEqualByComparingTo("450.00");

        var youngParentLines = PersonalTaxModel.exactLines(marriedWithAgedParent.toBuilder()
                .secondAdultDependantAgeAtYearEnd(60)
                .claimsProvincialSpouseAmount(false)
                .firstAdultClaims(claims().build())
                .secondAdultClaims(claims().build())
                .build());
        assertThat(cent(youngParentLines, "ON428.58480")).isEqualByComparingTo("0.00");
    }

    @Test
    void childCareWithoutPositiveDeductionExcludedFromSupplementAndNonOtherCareOrSupervisionRefused() {
        PersonalTaxCase y2026 = PersonalTaxCase.nothing().year(2026).build();
        BigDecimal fedBase = PersonalReferenceData.federalAmount(y2026, PersonalReferenceData.FederalYear::disability);
        BigDecimal fedSupp =
                PersonalReferenceData.federalAmount(y2026, PersonalReferenceData.FederalYear::disabilitySupplement);
        BigDecimal fedThresh =
                PersonalReferenceData.federalAmount(y2026, PersonalReferenceData.FederalYear::disabilityCareThreshold);
        BigDecimal fedFullDisabledChild = fedBase.add(fedSupp);
        BigDecimal onBase = PersonalReferenceData.ontarioAmount(y2026, PersonalReferenceData.OntarioYear::disability);
        BigDecimal onSupp =
                PersonalReferenceData.ontarioAmount(y2026, PersonalReferenceData.OntarioYear::disabilitySupplement);
        BigDecimal onThresh =
                PersonalReferenceData.ontarioAmount(y2026, PersonalReferenceData.OntarioYear::disabilityCareThreshold);
        BigDecimal onFullDisabledChild = onBase.add(onSupp);

        // 1. Single taxpayer with $0 earned income: childCarePayments is not included in any s. 63 deduction, so C(a)
        // and M(a) stay at full under-18 disabled child supplement.
        PersonalTaxCase singleZeroEarned = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .childAge(10)
                .childDisabled(true)
                .childCarePayments(List.of(PersonalTaxCase.ChildCarePayment.of(
                        PersonalTaxCase.ChildTarget.FIRST_CHILD, new BigDecimal("5000.00"))))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        assertThat(PersonalTaxModel.childCareDeduction(singleZeroEarned)).isEqualByComparingTo("0.00");
        var singleLines = PersonalTaxModel.exactLines(singleZeroEarned);
        assertThat(cent(singleLines, "T1.31800")).isEqualByComparingTo(fedFullDisabledChild);
        assertThat(cent(singleLines, "ON428.58480")).isEqualByComparingTo(onFullDisabledChild);

        // 2. Supporting couple with equal incomes and no s. 63(2.1) election -> both line 21400 = $0 -> pooled
        // childCarePayments excluded from C(a)/M(a); with election (higher spouse deducts > $0), full $5,000 Part A
        // reduces C(a)/M(a).
        PersonalTaxCase eqFirst = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("50000.00"))
                .weeksSupportingPersonUnavailable(4)
                .childDisabled(true)
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .childCarePayments(List.of(PersonalTaxCase.ChildCarePayment.of(
                        PersonalTaxCase.ChildTarget.FIRST_CHILD, new BigDecimal("5000.00"))))
                .build();
        PersonalTaxCase eqSecond = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("50000.00"))
                .build();
        CoupleCase equalNoElection = new CoupleCase(
                eqFirst,
                eqSecond,
                BigDecimal.ZERO,
                false,
                null,
                10,
                false,
                false,
                false,
                false,
                null,
                false,
                false,
                null,
                false,
                true);
        equalNoElection = given(
                equalNoElection,
                f -> f.claimsProvincialSpouseAmount(false),
                s -> s.claimsProvincialSpouseAmount(false));
        var noElecLines = PersonalTaxModel.exactLines(equalNoElection.firstReturn());
        assertThat(cent(noElecLines, "T1.31800")).isEqualByComparingTo(fedFullDisabledChild);
        assertThat(cent(noElecLines, "ON428.58480")).isEqualByComparingTo(onFullDisabledChild);

        CoupleCase equalElected = equalNoElection.withPeople(
                eqFirst.toBuilder().childCareElectedHigherIncomeFirst(true).build(), eqSecond);

        equalElected = given(
                equalElected, f -> f.claimsProvincialSpouseAmount(false), s -> s.claimsProvincialSpouseAmount(false));
        var elecLines = PersonalTaxModel.exactLines(equalElected.firstReturn());
        assertThat(cent(elecLines, "T1.31800"))
                .isEqualByComparingTo(fedFullDisabledChild.subtract(new BigDecimal("5000.00").subtract(fedThresh)));
        assertThat(cent(elecLines, "ON428.58480"))
                .isEqualByComparingTo(onFullDisabledChild.subtract(new BigDecimal("5000.00").subtract(onThresh)));

        // 3. Non-supporting couple (death year): first has $0 earned income + $5,000 Part A (deduction $0), second has
        // $60,000 employment + $4,200 Part A (deduction $4,200) -> only second's $4,200 enters C(a)/M(a).
        CoupleCase nonSupportingMixed = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("80000.00"))
                        .childDisabled(true)
                        .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                                .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                                .build())
                        .childCarePayments(List.of(PersonalTaxCase.ChildCarePayment.of(
                                PersonalTaxCase.ChildTarget.FIRST_CHILD, new BigDecimal("5000.00"))))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .employmentIncome(new BigDecimal("60000.00"))
                        .childCarePayments(List.of(PersonalTaxCase.ChildCarePayment.of(
                                PersonalTaxCase.ChildTarget.FIRST_CHILD, new BigDecimal("4200.00"))))
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                10,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                false,
                false,
                null,
                false,
                true);
        nonSupportingMixed = given(
                nonSupportingMixed,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().disabilityClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var mixedLines = PersonalTaxModel.exactLines(nonSupportingMixed.firstReturn());
        assertThat(cent(mixedLines, "T1.31800"))
                .isEqualByComparingTo(fedFullDisabledChild.subtract(new BigDecimal("4200.00").subtract(fedThresh)));
        assertThat(cent(mixedLines, "ON428.58480"))
                .isEqualByComparingTo(onFullDisabledChild.subtract(new BigDecimal("4200.00").subtract(onThresh)));

        // 4. Non-OTHER medical expense with positive careOrSupervision (even <= amount) must be refused.
        PersonalTaxCase nonOtherCare = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .disability(true)
                .ownMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("2000.00"),
                        PersonalTaxCase.MedicalExpenseKind.ATTENDANT_CARE_CAP,
                        new BigDecimal("500.00"))))
                .childAge(10)
                .childDisabled(true)
                .firstChildMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                        PersonalTaxCase.Claimant.FIRST,
                        new BigDecimal("1500.00"),
                        PersonalTaxCase.MedicalExpenseKind.FULL_TIME_ATTENDANT_AT_HOME,
                        new BigDecimal("300.00"))))
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .disabilityClaimant(PersonalTaxCase.Claimant.NOBODY)
                        .build())
                .build();
        assertThat(PersonalTaxModel.refusals(nonOtherCare))
                .containsExactlyInAnyOrder(
                        "medicalExpenses[0].careOrSupervision", "dependants[0].medicalExpenses[0].careOrSupervision");
    }

    @Test
    void separateReturnGiftsIgnoreExplicitFinalGiftsClaimAndDisabilityTransferIgnoresMarriage() {
        // 1. Deceased with $23,251.18 total gifts and explicit final-return giftsClaim = $4,143.36 (omitted
        // rightsOrThingsClaims): leftGifts must draw from available - onFinal ($19,107.82) within s. 118.93's
        // oneReturn cap computed on full available ($23,251.18), eliminating separate-return tax instead of treating
        // c.giftsClaim() as a household ceiling across both returns.
        PersonalTaxCase partialFinalGiftClaim = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("40000.00"))
                .donations(new BigDecimal("23251.18"))
                .giftsClaim(new BigDecimal("4143.36"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentOwedAtDeath(new BigDecimal("25000.00"))
                .electsRightsOrThings(true)
                .claimsProvincialSpouseAmount(false)
                .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "3505.44", "0", "0", "0"))
                .rightsOrThingsClaimsSpouseAmount(false)
                .rightsOrThingsClaimsProvincialSpouseAmount(false)
                .build();
        assertThat(PersonalTaxModel.refusals(partialFinalGiftClaim)).isEmpty();
        var giftLines = PersonalTaxModel.exactLines(partialFinalGiftClaim);
        assertThat(cent(giftLines, "T1.34900")).isEqualByComparingTo("1171.57"); // 200*0.14 + 3943.36*0.29 = 1171.57
        // No Canada employment amount on the separate return (none on the final return, s. 70(2)(c)): 14% of $1,501.
        assertThat(cent(giftLines, PersonalTaxModel.RIGHTS_OR_THINGS_TAX)).isEqualByComparingTo("210.14");

        // 2. ITA s. 118.3(2)(a)(ii)(B): marriage is ignored when checking hypothetical (b) for disability transfer
        // (eligibleDependantClaimantIds empty for a married couple or excluding stepparent in a union year must still
        // permit claimantIds members to claim 31800 / 58480 / tax reduction C, while non-infirm NIECE_OR_NEPHEW fails).
        PersonalTaxCase marriedChildDis = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .spouseNetIncome(new BigDecimal("60000.00"))
                .childAge(10)
                .childDisabled(true)
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .claimantIds(List.of(PersonalTaxCase.Claimant.FIRST, PersonalTaxCase.Claimant.SECOND))
                        .eligibleDependantClaimantIds(List.of())
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .claimsProvincialSpouseAmount(false)
                .build();
        assertThat(PersonalTaxModel.refusals(marriedChildDis)).isEmpty();
        var childDisLines = PersonalTaxModel.exactLines(marriedChildDis);
        assertThat(cent(childDisLines, "T1.31800")).isEqualByComparingTo("16373.00");
        assertThat(cent(childDisLines, "ON428.58480")).isEqualByComparingTo("16615.00");

        PersonalTaxCase unionStepparentDis = marriedChildDis.toBuilder()
                .unionDate(LocalDate.parse("2026-06-01"))
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .claimantIds(List.of(PersonalTaxCase.Claimant.FIRST, PersonalTaxCase.Claimant.SECOND))
                        .eligibleDependantClaimantIds(List.of(PersonalTaxCase.Claimant.SECOND))
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .claimsProvincialSpouseAmount(false)
                .build();
        assertThat(PersonalTaxModel.refusals(unionStepparentDis)).isEmpty();
        assertThat(cent(PersonalTaxModel.exactLines(unionStepparentDis), "T1.31800"))
                .isEqualByComparingTo("16373.00");

        PersonalTaxCase marriedAdultDis = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .spouseNetIncome(new BigDecimal("60000.00"))
                .adultDependantIncome(BigDecimal.ZERO)
                .adultDependantInfirm(false)
                .adultDependantDisabled(true)
                .firstAdultClaims(PersonalTaxCase.DependantClaims.builder()
                        .claimantIds(List.of(PersonalTaxCase.Claimant.FIRST, PersonalTaxCase.Claimant.SECOND))
                        .eligibleDependantClaimantIds(List.of())
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .claimsProvincialSpouseAmount(false)
                .build();
        assertThat(PersonalTaxModel.refusals(marriedAdultDis)).isEmpty();
        assertThat(cent(PersonalTaxModel.exactLines(marriedAdultDis), "T1.31800"))
                .isEqualByComparingTo("10341.00");

        PersonalTaxCase nonInfirmNieceDis = marriedChildDis.toBuilder()
                .childRelationship(PersonalTaxCase.Relationship.NIECE_OR_NEPHEW)
                .build();
        assertThat(PersonalTaxModel.refusals(nonInfirmNieceDis))
                .containsExactly("dependants[0].claims.disabilityClaimantId");
    }

    @Test
    void coupleSeparateReturnReceivesUnclaimedHouseholdGiftPool() {
        // 1. first holds $1,997.09 household pool + own gifts exceeding first's explicit giftsClaim = $2,893.14 (so $0
        // drawn from pool). second dies with employmentOwedAtDeath = $27,409.26, explicit giftsClaim = $0 on final,
        // and omitted rightsOrThingsClaims -> secondReturn()'s separate return sees the full $1,997.09 unclaimed pool.
        PersonalTaxCase firstWithPool = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("80000.00"))
                .ownGiftsCarriedForward(Map.of(2021, new BigDecimal("5172.94"), 2024, new BigDecimal("611.93")))
                .donationsCarriedForward(Map.of(2025, new BigDecimal("1997.09")))
                .giftsClaim(new BigDecimal("2893.14"))
                .build();
        PersonalTaxCase secondDeceased = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("40000.00"))
                .employmentOwedAtDeath(new BigDecimal("27409.26"))
                .giftsClaim(BigDecimal.ZERO)
                .build();
        CoupleCase poolToSecondRot = new CoupleCase(
                firstWithPool,
                secondDeceased,
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                false,
                false,
                null,
                false,
                null);
        poolToSecondRot = given(
                poolToSecondRot,
                f -> f.claimsProvincialSpouseAmount(false),
                s -> s.claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "1997.09", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false));
        // The separate return claims the whole pool, unrefused: it sees all of it.
        assertThat(poolToSecondRot.refusals()).isEmpty();
        var secondLines = PersonalTaxModel.exactLines(poolToSecondRot.secondReturn());
        assertThat(cent(secondLines, "T1.34900")).isEqualByComparingTo("0.00");
        // Separate return tax: Fed (27409.26 - 16452)*0.14 - gifts(1997.09) (no CEA: none on the final return, s.
        // 70(2)(c)) -> 984.86; ON=0 after LIFT.
        assertThat(cent(secondLines, PersonalTaxModel.RIGHTS_OR_THINGS_TAX)).isEqualByComparingTo("984.86");
        var noPoolSecondLines = PersonalTaxModel.exactLines(poolToSecondRot
                .withPeople(
                        poolToSecondRot.first().toBuilder()
                                .donationsCarriedForward(Map.of())
                                .build(),
                        poolToSecondRot.second().toBuilder()
                                .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "0", "0", "0", "0"))
                                .build())
                .secondReturn());
        // No Canada employment amount on the separate return (none on the final return, s. 70(2)(c)): 14% of $1,501
        // more.
        assertThat(cent(noPoolSecondLines, PersonalTaxModel.RIGHTS_OR_THINGS_TAX))
                .isEqualByComparingTo("1534.02");

        // Verify explicit rightsOrThingsClaims on second claiming from first's unclaimed pool passes refusals().
        CoupleCase explicitSecondRotClaimFromPool = poolToSecondRot.withPeople(
                poolToSecondRot.first(),
                poolToSecondRot.second().toBuilder()
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "1000.00", "0", "0", "0"))
                        .build());
        assertThat(explicitSecondRotClaimFromPool.refusals()).isEmpty();

        // 2. Both spouses die in year and first elects s. 70(2) ahead of second in household order: pool consumed by
        // first's final ($400.00) + first's separate return ($1,091.64 on $20,000 owed, given; first worked after basic
        // + a CEA now nil, the least
        // cent whose line 21, 29% of $891.64 half up, is $258.58) = $1,491.64 FIFO (all $500 of 2024 + $991.64 of
        // 2025), leaving {2025=505.45} for second's separate return.
        CoupleCase bothDieFirstDrawsPart = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("40000.00"))
                        .donationsCarriedForward(
                                Map.of(2024, new BigDecimal("500.00"), 2025, new BigDecimal("1497.09")))
                        .giftsClaim(new BigDecimal("400.00"))
                        .employmentOwedAtDeath(new BigDecimal("20000.00"))
                        .electsRightsOrThings(true)
                        .build(),
                secondDeceased.toBuilder().electsRightsOrThings(true).build(),
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                true,
                false,
                null,
                false,
                null,
                LocalDate.parse("2026-09-01"));
        bothDieFirstDrawsPart = given(
                bothDieFirstDrawsPart,
                f -> f.claimsProvincialSpouseAmount(false)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "1091.64", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false),
                s -> s.claimsProvincialSpouseAmount(false)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "505.44", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false));
        // The second's separate return claims $505.44 of the $505.45 left, unrefused.
        assertThat(bothDieFirstDrawsPart.refusals()).isEmpty();

        // 3. Symmetric case: first dies with giftsClaim = 0 + active s. 70(2) while second drew $800.00 from pool on
        // second's final return ($1,000 claim - $200 own) -> firstReturn() sees only $1,197.09 unclaimed pool.
        CoupleCase poolToFirstRot = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("40000.00"))
                        .donationsCarriedForward(Map.of(2025, new BigDecimal("1997.09")))
                        .employmentOwedAtDeath(new BigDecimal("27409.26"))
                        .giftsClaim(BigDecimal.ZERO)
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("80000.00"))
                        .ownGifts(new BigDecimal("200.00"))
                        .giftsClaim(new BigDecimal("1000.00"))
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                true,
                false,
                null,
                false,
                null);
        poolToFirstRot = given(
                poolToFirstRot,
                f -> f.claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "0", "1197.09", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(false)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false),
                s -> s.claimsProvincialSpouseAmount(false));
        // The first's separate return claims all $1,197.09 left, unrefused.
        assertThat(poolToFirstRot.refusals()).isEmpty();
    }

    @Test
    void sameDayDeathBeforeDecember31WithInfirmNonDisabledChildTakesHigherNetIncome() {
        // Both die same day before Dec 31 with an infirm non-disabled child and no childEligibleIndividual: neither can
        // claim (b), (b.1), or 31800, so Ontario tax reduction (B + C) follows higher net income (second here, even if
        // first also had Ontario tax before reduction).
        CoupleCase sameDayBeforeDec31 = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("40000.00"))
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("100000.00"))
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                10,
                true,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                true,
                false,
                null,
                false,
                null,
                LocalDate.parse("2026-06-30"));
        sameDayBeforeDec31 = given(
                sameDayBeforeDec31,
                f -> f.childEligibleIndividual(false)
                        .claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().build()),
                s -> s.childEligibleIndividual(true).claimsProvincialSpouseAmount(false));
        var secondLines = PersonalTaxModel.exactLines(sameDayBeforeDec31.secondReturn());
        assertThat(cent(secondLines, "T1.30500")).isEqualByComparingTo("0.00");
        assertThat(OntarioTaxModel.personalAmount(
                        sameDayBeforeDec31.secondReturn(),
                        PersonalTaxModel.netIncome(sameDayBeforeDec31.secondReturn())))
                .isEqualByComparingTo("1408.00"); // 300 A + 554 B + 554 C
        assertThat(OntarioTaxModel.personalAmount(
                        sameDayBeforeDec31.firstReturn(), PersonalTaxModel.netIncome(sameDayBeforeDec31.firstReturn())))
                .isEqualByComparingTo("300.00"); // A only
    }

    @Test
    void explicitGiftsClaimRanksByTotalTaxWithGivenGiftsRatherThanStrippingThem() {
        // Grandchild (infirm, income 10,000) gives larger federal (b) (+2,740 D(II) - 10,000) than non-infirm
        // parent (income 9,500), whereas Ontario s. 9(4) has no D so parent gives more ON428.58160 (2,632 vs 2,132).
        // With explicit giftsClaim = 85,000 wiping out federal tax on both options (and Ontario tax remaining above the
        // tax reduction), total tax with given gifts is lower on parent; with giftsClaim = null, beforeGifts prefers
        // grandchild.
        PersonalTaxCase baseSingle = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("55000.00"))
                .nonEligibleDividends(new BigDecimal("120000.00"))
                .donations(new BigDecimal("85000.00"))
                .childAge(10)
                .childInfirm(true)
                .childRelationship(PersonalTaxCase.Relationship.GRANDCHILD)
                .childNetIncome(new BigDecimal("10000.00"))
                .adultDependantIncome(new BigDecimal("9500.00"))
                .adultDependantInfirm(false)
                .claimsProvincialSpouseAmount(false)
                .giftsClaim(new BigDecimal("83902.82"))
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .firstAdultClaims(claims().build())
                .build();
        var singleGivenGifts = PersonalTaxModel.exactLines(baseSingle.toBuilder()
                .giftsClaim(new BigDecimal("85000.00"))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().build())
                .firstAdultClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build());
        var singleOpenGifts = PersonalTaxModel.exactLines(baseSingle);
        assertThat(cent(singleGivenGifts, "T1.30400")).isLessThan(cent(singleOpenGifts, "T1.30400"));
        assertThat(cent(singleGivenGifts, "ON428.58160")).isEqualByComparingTo("2632.00");
        assertThat(cent(singleOpenGifts, "ON428.58160")).isEqualByComparingTo("2132.00");

        // Same ranking via CoupleCase.survivorsChoice / householdKey:
        PersonalTaxCase survivorSecond = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("30000.00"))
                .build();
        CoupleCase coupleGivenGifts = new CoupleCase(
                baseSingle.toBuilder().giftsClaim(new BigDecimal("85000.00")).build(),
                survivorSecond,
                BigDecimal.ZERO,
                false,
                new BigDecimal("9500.00"),
                10,
                true,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                false,
                false,
                null,
                false,
                null);
        coupleGivenGifts = given(
                coupleGivenGifts,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false).giftsClaim(new BigDecimal("0")));
        var coupleGivenFirstLines = PersonalTaxModel.exactLines(coupleGivenGifts.firstReturn());
        CoupleCase coupleOpenGifts = new CoupleCase(
                baseSingle,
                survivorSecond,
                BigDecimal.ZERO,
                false,
                new BigDecimal("9500.00"),
                10,
                true,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                false,
                false,
                null,
                false,
                null);
        coupleOpenGifts = given(
                coupleOpenGifts,
                f -> f.claimsProvincialSpouseAmount(false)
                        .giftsClaim(new BigDecimal("83902.82"))
                        .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build())
                        .firstAdultClaims(claims().claimantIds(List.of(FIRST)).build()),
                s -> s.claimsProvincialSpouseAmount(false).giftsClaim(new BigDecimal("0")));
        var coupleOpenFirstLines = PersonalTaxModel.exactLines(coupleOpenGifts.firstReturn());
        assertThat(cent(coupleGivenFirstLines, "T1.30400")).isLessThan(cent(coupleOpenFirstLines, "T1.30400"));
        assertThat(cent(coupleGivenFirstLines, "ON428.58160")).isEqualByComparingTo("2632.00");
        assertThat(cent(coupleOpenFirstLines, "ON428.58160")).isEqualByComparingTo("2132.00");
    }

    @Test
    void declinesFederalEligibleDependantOrSpouseAmountWhenAmtCarryoverLowersTotalTax() {
        // Single return: with federal AMT carryover 40427 capped by s. 120.2(1)(b), claiming 30400 cuts 40427
        // and Ontario 61540 while ON428.58160 still applies by entitlement under TA 2007 s. 9(4); declining 30400
        // lowers total tax.
        PersonalTaxCase singleWithAmt = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("60000.00"))
                .childAge(8)
                .minimumTaxCarryovers(Map.of(2025, new BigDecimal("20000.00")))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(
                        claims().provincialEligibleDependantClaimant(FIRST).build())
                .build();
        var singleLines = PersonalTaxModel.exactLines(singleWithAmt);
        var forcedClaimLines = PersonalTaxModel.exactLines(singleWithAmt.toBuilder()
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build());
        assertThat(cent(singleLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(singleLines, "ON428.58160")).isEqualByComparingTo("11029.00");
        assertThat(cent(singleLines, "T1.42000").add(cent(singleLines, "ON428.90")))
                .isLessThan(cent(forcedClaimLines, "T1.42000").add(cent(forcedClaimLines, "ON428.90")));

        // Small AMT carryover where declining 30400 adds tax still claims 30400 normally:
        var smallAmtLines = PersonalTaxModel.exactLines(singleWithAmt.toBuilder()
                .minimumTaxCarryovers(Map.of(2025, new BigDecimal("100.00")))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build());
        assertThat(cent(smallAmtLines, "T1.30400")).isEqualByComparingTo("16452.00");

        // With child + infirm parent (past reduction threshold) when declining 30400 wins: still entitled to (b), so
        // s. 118(4)(c) bars (d) 30450 while ON428.58160 keeps 11029.00.
        var childAndParentLines = PersonalTaxModel.exactLines(singleWithAmt.toBuilder()
                .otherIncome(new BigDecimal("80000.00"))
                .adultDependantIncome(BigDecimal.ZERO)
                .adultDependantInfirm(true)
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(
                        claims().provincialEligibleDependantClaimant(FIRST).build())
                .firstAdultClaims(claims().build())
                .build());
        assertThat(cent(childAndParentLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(childAndParentLines, "T1.30450")).isEqualByComparingTo("0.00");
        assertThat(cent(childAndParentLines, "ON428.58160")).isEqualByComparingTo("11029.00");

        // Regular all-year couple: open claimsSpouseAmount (null) + supportsSpouse + AMT carryover declines 30300
        // while keeping supportsSpouse so ON428.58120 stays 11029.00 via TA 2007 s. 9(3) entitlement.
        PersonalTaxCase firstAmt = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("60000.00"))
                .minimumTaxCarryovers(Map.of(2025, new BigDecimal("20000.00")))
                .build();
        PersonalTaxCase zeroSecond = PersonalTaxCase.nothing().year(2026).build();
        CoupleCase regularCouple = new CoupleCase(
                firstAmt,
                zeroSecond,
                BigDecimal.ZERO,
                true,
                null,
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
                null);
        regularCouple = given(
                regularCouple,
                f -> f.claimsSpouseAmount(false).claimsProvincialSpouseAmount(true),
                s -> s.claimsProvincialSpouseAmount(false));
        var regFirstLines = PersonalTaxModel.exactLines(regularCouple.firstReturn());
        var forcedACouple = regularCouple.withPeople(
                firstAmt.toBuilder().claimsSpouseAmount(true).build(), zeroSecond);
        forcedACouple = given(
                forcedACouple, f -> f.claimsProvincialSpouseAmount(true), s -> s.claimsProvincialSpouseAmount(false));
        var forcedFirstLines = PersonalTaxModel.exactLines(forcedACouple.firstReturn());
        assertThat(cent(regFirstLines, "T1.30300")).isEqualByComparingTo("0.00");
        assertThat(cent(regFirstLines, "ON428.58120")).isEqualByComparingTo("11029.00");
        assertThat(cent(regFirstLines, "T1.42000").add(cent(regFirstLines, "ON428.90")))
                .isLessThan(cent(forcedFirstLines, "T1.42000").add(cent(forcedFirstLines, "ON428.90")));
        assertThat(cent(forcedFirstLines, "T1.30300")).isEqualByComparingTo("16452.00");

        // Without AMT carryover, open claimsSpouseAmount claims 30300 normally:
        var noAmtCouple = regularCouple.withPeople(
                firstAmt.toBuilder().minimumTaxCarryovers(Map.of()).build(), zeroSecond);
        noAmtCouple = given(
                noAmtCouple,
                f -> f.claimsSpouseAmount(true).claimsProvincialSpouseAmount(true),
                s -> s.claimsProvincialSpouseAmount(false));
        assertThat(cent(PersonalTaxModel.exactLines(noAmtCouple.firstReturn()), "T1.30300"))
                .isEqualByComparingTo("16452.00");

        // Survivor couple in death year: open claimsSpouseAmount + child + AMT carryover declines both (a) and
        // (b) federally (30300 = 0, 30400 = 0) while retaining Ontario s. 9(3)/9(4) entitlement (11029.00).
        CoupleCase survivorCouple = new CoupleCase(
                firstAmt,
                zeroSecond,
                BigDecimal.ZERO,
                true,
                null,
                8,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                false,
                true,
                null,
                false,
                null);
        survivorCouple = given(
                survivorCouple,
                f -> f.claimsSpouseAmount(false)
                        .claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var survFirstLines = PersonalTaxModel.exactLines(survivorCouple.firstReturn());
        assertThat(cent(survFirstLines, "T1.30300")).isEqualByComparingTo("0.00");
        assertThat(cent(survFirstLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(survFirstLines, "ON428.58120").max(cent(survFirstLines, "ON428.58160")))
                .isEqualByComparingTo("11029.00");

        // Union couple: open claimsSpouseAmount + child + AMT carryover declines both (a) and (b) federally.
        LocalDate unionDate = LocalDate.parse("2026-06-15");
        CoupleCase unionCouple = new CoupleCase(
                firstAmt.toBuilder().unionDate(unionDate).build(),
                zeroSecond.toBuilder().unionDate(unionDate).build(),
                BigDecimal.ZERO,
                true,
                null,
                8,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        unionCouple = given(
                unionCouple,
                f -> f.claimsSpouseAmount(false)
                        .claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                .provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var unionFirstLines = PersonalTaxModel.exactLines(unionCouple.firstReturn());
        assertThat(cent(unionFirstLines, "T1.30300")).isEqualByComparingTo("0.00");
        assertThat(cent(unionFirstLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(unionFirstLines, "ON428.58120").max(cent(unionFirstLines, "ON428.58160")))
                .isEqualByComparingTo("11029.00");
    }

    @Test
    void openDisabledChildDecouplesCaregiverAndDisabilityAndEnforcesEligibleDependantBar() {
        // 1. Open infirm + disabled child (cg = FIRST, dis = SECOND): tax ties on 30500 ($383.60 on both), while only
        // second can use 31800 + 58480. Household order (FIRST before SECOND, caregiver outer, disability inner) picks
        // caregiver = FIRST, disability = SECOND.
        PersonalTaxCase lowFirst = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("20500.00"))
                .build();
        PersonalTaxCase midSecond = PersonalTaxCase.nothing()
                .year(2026)
                .otherIncome(new BigDecimal("45000.00"))
                .build();
        CoupleCase infirmDisabled = new CoupleCase(
                lowFirst.toBuilder().childDisabled(true).build(),
                midSecond,
                BigDecimal.ZERO,
                false,
                null,
                10,
                true,
                false,
                false,
                false,
                null,
                false,
                false,
                null,
                false,
                null);
        infirmDisabled = given(
                infirmDisabled,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().caregiverClaimant(FIRST)
                                .disabilityClaimant(SECOND)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var idFirstLines = PersonalTaxModel.exactLines(infirmDisabled.firstReturn());
        var idSecondLines = PersonalTaxModel.exactLines(infirmDisabled.secondReturn());
        assertThat(cent(idFirstLines, "T1.30500")).isEqualByComparingTo("2740.00");
        assertThat(cent(idFirstLines, "T1.31800")).isEqualByComparingTo("0.00");
        assertThat(cent(idFirstLines, "ON428.58480")).isEqualByComparingTo("0.00");
        assertThat(cent(idSecondLines, "T1.30500")).isEqualByComparingTo("0.00");
        assertThat(cent(idSecondLines, "T1.31800")).isEqualByComparingTo("16373.00");
        assertThat(cent(idSecondLines, "ON428.58480")).isEqualByComparingTo("16615.00");

        // Mid-year death before Dec 31 with infirm + disabled child: survivor gets 30500 (deceased married all year
        // cannot satisfy s. 118(1)(b.1)), while deceased can independently claim 31800 if survivor does not claim (b)
        // on that child (e.g., survivor claims spouse amount (a) instead).
        CoupleCase deathInfirmDisabled = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("20500.00"))
                        .claimsSpouseAmount(true)
                        .childDisabled(true)
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("45000.00"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
                10,
                true,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                false,
                true,
                null,
                false,
                null);
        deathInfirmDisabled = given(
                deathInfirmDisabled,
                f -> f.claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().disabilityClaimant(SECOND).build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var didFirstLines = PersonalTaxModel.exactLines(deathInfirmDisabled.firstReturn());
        var didSecondLines = PersonalTaxModel.exactLines(deathInfirmDisabled.secondReturn());
        assertThat(cent(didFirstLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(didFirstLines, "T1.30500")).isEqualByComparingTo("0.00");
        assertThat(cent(didFirstLines, "T1.31800")).isEqualByComparingTo("0.00");
        assertThat(cent(didSecondLines, "T1.31800")).isEqualByComparingTo("16373.00");
        assertThat(cent(didSecondLines, "ON428.58480")).isEqualByComparingTo("16615.00");

        // Same-day death before Dec 31 with non-infirm disabled child and childEligibleIndividual = FIRST while
        // second claims 31800: first retains Ontario tax reduction B + C under TA 2007 s. 20(7)(b).
        CoupleCase sameDayDisabledSplit = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("21000.00"))
                        .childDisabled(true)
                        .childEligibleIndividual(true)
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("60000.00"))
                        .childEligibleIndividual(false)
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                10,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                true,
                false,
                null,
                false,
                null,
                LocalDate.parse("2026-06-30"));
        sameDayDisabledSplit = given(
                sameDayDisabledSplit,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().disabilityClaimant(SECOND).build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var sdSecondLines = PersonalTaxModel.exactLines(sameDayDisabledSplit.secondReturn());
        assertThat(cent(sdSecondLines, "T1.31800")).isEqualByComparingTo("16373.00");
        assertThat(OntarioTaxModel.personalAmount(
                        sameDayDisabledSplit.firstReturn(),
                        PersonalTaxModel.netIncome(sameDayDisabledSplit.firstReturn())))
                .isEqualByComparingTo("1408.00"); // 300 A + 554 B + 554 C in 2026

        // 2. Staggered deaths (2028-07-18, firstDies=false, survivorDeath=2028-09-20) with child 1 (age 14, income
        // 2,000, not disabled) and child 2 (age 16, income 0, disabled): under ITA s. 118.3(2)(a) & Folio S1-F1-C2
        // ¶2.35.1, survivor (first) claiming (b) for child 2 would bar deceased (second) from child 2's 31800,
        // so household picks (b) for child 1 (30400) on first and 31800/58480 for child 2 on second!
        PersonalTaxCase survFirst = PersonalTaxCase.nothing()
                .year(2028)
                .otherIncome(new BigDecimal("35000.00"))
                .childNetIncome(new BigDecimal("2000.00"))
                .secondChildAge(16)
                .secondChildDisabled(true)
                .build();
        PersonalTaxCase decSecond = PersonalTaxCase.nothing()
                .year(2028)
                .otherIncome(new BigDecimal("55000.00"))
                .build();
        CoupleCase twoChildF3 = new CoupleCase(
                survFirst,
                decSecond,
                BigDecimal.ZERO,
                false,
                null,
                14,
                false,
                false,
                false,
                false,
                LocalDate.parse("2028-07-18"),
                false,
                false,
                null,
                false,
                null,
                LocalDate.parse("2028-09-20"));
        twoChildF3 = given(
                twoChildF3,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build())
                        .secondChildClaims(claims().disabilityClaimant(SECOND).build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var f3FirstLines = PersonalTaxModel.exactLines(twoChildF3.firstReturn());
        var f3SecondLines = PersonalTaxModel.exactLines(twoChildF3.secondReturn());
        // first claims (b) on firstChild (with $2,000 income) instead of secondChild, freeing child 2's 31800 for
        // second.
        BigDecimal firstBasic2028 = FederalTaxModel.basicPersonalAmount(
                twoChildF3.firstReturn(), PersonalTaxModel.incomeWithoutSplitDeduction(twoChildF3.firstReturn()));
        assertThat(cent(f3FirstLines, "T1.30400"))
                .isEqualByComparingTo(firstBasic2028.subtract(new BigDecimal("2000")));
        assertThat(cent(f3FirstLines, "T1.31800")).isEqualByComparingTo("0.00");
        assertThat(cent(f3SecondLines, "T1.31800")).isPositive();
        assertThat(cent(f3SecondLines, "ON428.58480")).isPositive();

        // When first has ONLY the disabled child (child 1) and forces (b) on it, second gets 0.00 on 31800 (s.
        // 118.3(2)(a)'s bar).
        CoupleCase oneChildF3Forced = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2028)
                        .otherIncome(new BigDecimal("45000.00"))
                        .childDisabled(true)
                        .build(),
                decSecond,
                BigDecimal.ZERO,
                false,
                null,
                16,
                false,
                false,
                false,
                false,
                LocalDate.parse("2028-07-18"),
                false,
                false,
                null,
                false,
                null,
                LocalDate.parse("2028-09-20"));
        oneChildF3Forced = given(
                oneChildF3Forced,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        // Even with secondChildToFirst-free single child: survivor (first) gets (b) AND 31800; if forced on child 1
        // with dis = SECOND, s. 118.3(2)(a) bars second.
        var oneForcedFirst = PersonalTaxModel.exactLines(oneChildF3Forced.firstReturn());
        var oneForcedSecond = PersonalTaxModel.exactLines(oneChildF3Forced.secondReturn());
        assertThat(cent(oneForcedFirst, "T1.30400")).isPositive();
        assertThat(cent(oneForcedFirst, "T1.31800")).isPositive();
        assertThat(cent(oneForcedSecond, "T1.31800")).isEqualByComparingTo("0.00");

        // 3. Union couple with claimsSpouseAmount = Boolean.FALSE, open child (b), bothSupport = true, and AMT
        // carryover
        // on second declines (b) federally (T1.30400 = 0.00) when it raises 40427 and ON428.61540.
        LocalDate unionDate = LocalDate.parse("2027-03-08");
        PersonalTaxCase uFirst = PersonalTaxCase.nothing()
                .year(2027)
                .otherIncome(new BigDecimal("10000.00"))
                .unionDate(unionDate)
                .claimsSpouseAmount(true)
                .build();
        PersonalTaxCase uSecond = PersonalTaxCase.nothing()
                .year(2027)
                .otherIncome(new BigDecimal("60000.00"))
                .minimumTaxCarryovers(Map.of(2026, new BigDecimal("15000.00")))
                .unionDate(unionDate)
                .claimsSpouseAmount(false)
                .build();
        CoupleCase unionExplicitFalseA = new CoupleCase(
                uFirst,
                uSecond,
                BigDecimal.ZERO,
                true,
                null,
                10,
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
                null,
                null,
                true);
        var uSecondWithB = PersonalTaxModel.exactLines(given(
                        unionExplicitFalseA,
                        f -> f.claimsProvincialSpouseAmount(true)
                                .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                        .provincialEligibleDependantClaimant(SECOND)
                                        .build()),
                        s -> s)
                .secondReturn());
        unionExplicitFalseA = given(
                unionExplicitFalseA,
                f -> f.claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().provincialEligibleDependantClaimant(SECOND)
                                .build()),
                s -> s);
        var uSecondLines = PersonalTaxModel.exactLines(unionExplicitFalseA.secondReturn());
        assertThat(cent(uSecondLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(uSecondLines, "ON428.58160")).isPositive();
        assertThat(cent(uSecondLines, "T1.40427")).isGreaterThan(cent(uSecondWithB, "T1.40427"));
        assertThat(cent(uSecondLines, "ON428.61540")).isGreaterThan(cent(uSecondWithB, "ON428.61540"));
        assertThat(cent(uSecondLines, "T1.42000").add(cent(uSecondLines, "ON428.90")))
                .isLessThan(cent(uSecondWithB, "T1.42000").add(cent(uSecondWithB, "ON428.90")));

        // Also with parentIncome and adult medical expenses on second (adult context without blocking the child's;
        // adultDependantInfirm = false avoids an extra Ontario tax-reduction C that would absorb all remaining tax):
        CoupleCase unionAdultCtx = new CoupleCase(
                uFirst.toBuilder()
                        .adultDependantInfirm(false)
                        .firstAdultMedicalExpenses(List.of(PersonalTaxCase.MedicalExpense.of(
                                PersonalTaxCase.Claimant.SECOND, new BigDecimal("1000.00"))))
                        .build(),
                uSecond,
                BigDecimal.ZERO,
                true,
                new BigDecimal("10000.00"),
                10,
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
                null,
                null,
                true);
        var uAdultSecondWithB = PersonalTaxModel.exactLines(given(
                        unionAdultCtx,
                        f -> f.claimsProvincialSpouseAmount(true)
                                .firstChildClaims(claims().eligibleDependantClaimant(SECOND)
                                        .provincialEligibleDependantClaimant(SECOND)
                                        .build())
                                .firstAdultClaims(claims().build()),
                        s -> s)
                .secondReturn());
        unionAdultCtx = given(
                unionAdultCtx,
                f -> f.claimsProvincialSpouseAmount(true)
                        .firstChildClaims(claims().provincialEligibleDependantClaimant(SECOND)
                                .build())
                        .firstAdultClaims(claims().build()),
                s -> s);
        var uAdultSecondLines = PersonalTaxModel.exactLines(unionAdultCtx.secondReturn());
        assertThat(cent(uAdultSecondLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(uAdultSecondLines, "ON428.58160")).isPositive();
        assertThat(cent(uAdultSecondLines, "T1.40427")).isGreaterThan(cent(uAdultSecondWithB, "T1.40427"));

        // Death year with claimsSpouseAmount = Boolean.FALSE, open child (b), and AMT carryover on survivor also
        // declines federal (b) (30400 = 0.00) while keeping Ontario s. 9(4) (ON428.58160 > 0) when it lowers tax:
        CoupleCase deathExplicitFalseA = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2027)
                        .otherIncome(new BigDecimal("60000.00"))
                        .minimumTaxCarryovers(Map.of(2026, new BigDecimal("15000.00")))
                        .claimsSpouseAmount(false)
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2027)
                        .otherIncome(new BigDecimal("10000.00"))
                        .build(),
                BigDecimal.ZERO,
                true,
                null,
                10,
                false,
                false,
                false,
                false,
                LocalDate.parse("2027-07-18"),
                false,
                true,
                null,
                false,
                null);
        deathExplicitFalseA = given(
                deathExplicitFalseA,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var deathFirstLines = PersonalTaxModel.exactLines(deathExplicitFalseA.firstReturn());
        var deathFirstWithB = PersonalTaxModel.exactLines(given(
                        deathExplicitFalseA,
                        f -> f.firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                        s -> s)
                .firstReturn());
        assertThat(cent(deathFirstLines, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(deathFirstLines, "ON428.58160")).isPositive();
        assertThat(cent(deathFirstLines, "T1.40427")).isGreaterThan(cent(deathFirstWithB, "T1.40427"));
        assertThat(cent(deathFirstLines, "T1.42000").add(cent(deathFirstLines, "ON428.90")))
                .isLessThan(cent(deathFirstWithB, "T1.42000").add(cent(deathFirstWithB, "ON428.90")));

        // 4. Union year s. 118.3(2)(a) bar: two children (child 1 non-disabled with 2,000 income, child 2 disabled)
        // while second
        // claims spouse amount (so only first may claim (b)): first picks child 1 for (b) (leaving child 2's 31800
        // for second), whereas forcing (b) onto child 2 by first bars second from 31800 under s. 118.3(2)(a).
        CoupleCase unionTwoChildrenF3 = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2027)
                        .otherIncome(new BigDecimal("35000.00"))
                        .childNetIncome(new BigDecimal("2000.00"))
                        .unionDate(unionDate)
                        .secondChildAge(14)
                        .secondChildDisabled(true)
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2027)
                        .otherIncome(new BigDecimal("55000.00"))
                        .unionDate(unionDate)
                        .claimsSpouseAmount(true)
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                12,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                null);
        unionTwoChildrenF3 = given(
                unionTwoChildrenF3,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build())
                        .secondChildClaims(claims().disabilityClaimant(SECOND).build()),
                s -> s.claimsProvincialSpouseAmount(true));
        var uF3First = PersonalTaxModel.exactLines(unionTwoChildrenF3.firstReturn());
        var uF3Second = PersonalTaxModel.exactLines(unionTwoChildrenF3.secondReturn());
        BigDecimal uFirstBasic = FederalTaxModel.basicPersonalAmount(
                unionTwoChildrenF3.firstReturn(),
                PersonalTaxModel.incomeWithoutSplitDeduction(unionTwoChildrenF3.firstReturn()));
        assertThat(cent(uF3First, "T1.30400")).isEqualByComparingTo(uFirstBasic.subtract(new BigDecimal("2000")));
        assertThat(cent(uF3Second, "T1.30400")).isEqualByComparingTo("0.00");
        assertThat(cent(uF3Second, "T1.31800")).isPositive();

        CoupleCase unionSingleChildF3Forced = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2027)
                        .otherIncome(new BigDecimal("35000.00"))
                        .unionDate(unionDate)
                        .childDisabled(true)
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2027)
                        .otherIncome(new BigDecimal("55000.00"))
                        .unionDate(unionDate)
                        .claimsSpouseAmount(true)
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                14,
                false,
                false,
                false,
                false,
                null,
                false,
                true,
                null,
                false,
                true);

        unionSingleChildF3Forced = given(
                unionSingleChildF3Forced,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .disabilityClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(true));
        var uForcedFirst = PersonalTaxModel.exactLines(unionSingleChildF3Forced.firstReturn());
        var uForcedSecond = PersonalTaxModel.exactLines(unionSingleChildF3Forced.secondReturn());
        assertThat(cent(uForcedFirst, "T1.30400")).isPositive();
        assertThat(cent(uForcedFirst, "T1.31800")).isPositive();
        assertThat(cent(uForcedSecond, "T1.31800")).isEqualByComparingTo("0.00");

        // 5. Legacy scalar childCareExpenses maps onto FIRST_CHILD across two-child and couple cases (counting full
        // paid expenses when s. 63 deduction > 0):
        PersonalTaxCase y2026 = PersonalTaxCase.nothing().year(2026).build();
        BigDecimal fedBase = PersonalReferenceData.federalAmount(y2026, PersonalReferenceData.FederalYear::disability);
        BigDecimal fedSupp =
                PersonalReferenceData.federalAmount(y2026, PersonalReferenceData.FederalYear::disabilitySupplement);
        BigDecimal fedThresh =
                PersonalReferenceData.federalAmount(y2026, PersonalReferenceData.FederalYear::disabilityCareThreshold);
        BigDecimal fedFull = fedBase.add(fedSupp);
        BigDecimal onBase = PersonalReferenceData.ontarioAmount(y2026, PersonalReferenceData.OntarioYear::disability);
        BigDecimal onSupp =
                PersonalReferenceData.ontarioAmount(y2026, PersonalReferenceData.OntarioYear::disabilitySupplement);
        BigDecimal onThresh =
                PersonalReferenceData.ontarioAmount(y2026, PersonalReferenceData.OntarioYear::disabilityCareThreshold);
        BigDecimal onFull = onBase.add(onSupp);

        PersonalTaxCase singleLegacyCare = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("6000.00"))
                .otherIncome(new BigDecimal("80000.00"))
                .childAge(10)
                .childDisabled(true)
                .secondChildAge(5)
                .childCareExpenses(new BigDecimal("5000.00"))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .secondChildClaims(claims().build())
                .build();
        var singleLegacyLines = PersonalTaxModel.exactLines(singleLegacyCare);
        assertThat(PersonalTaxModel.childCareDeduction(singleLegacyCare)).isEqualByComparingTo("4000.00");
        assertThat(cent(singleLegacyLines, "T1.31800"))
                .isEqualByComparingTo(fedFull.subtract(new BigDecimal("4000.00").subtract(fedThresh)));
        assertThat(cent(singleLegacyLines, "ON428.58480"))
                .isEqualByComparingTo(onFull.subtract(new BigDecimal("4000.00").subtract(onThresh)));

        PersonalTaxCase singleLegacyZeroEarned = singleLegacyCare.toBuilder()
                .employmentIncome(BigDecimal.ZERO)
                .secondChildAge(null)
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        var singleLegacyZeroLines = PersonalTaxModel.exactLines(singleLegacyZeroEarned);
        assertThat(PersonalTaxModel.childCareDeduction(singleLegacyZeroEarned)).isEqualByComparingTo("0.00");
        assertThat(cent(singleLegacyZeroLines, "T1.31800")).isEqualByComparingTo(fedFull);
        assertThat(cent(singleLegacyZeroLines, "ON428.58480")).isEqualByComparingTo(onFull);

        PersonalTaxCase singleLegacySecondDisabled = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("30000.00"))
                .childAge(10)
                .secondChildAge(5)
                .secondChildDisabled(true)
                .childCareExpenses(new BigDecimal("5000.00"))
                .claimsProvincialSpouseAmount(false)
                .firstChildClaims(claims().build())
                .secondChildClaims(claims().disabilityClaimant(FIRST)
                        .provincialEligibleDependantClaimant(FIRST)
                        .build())
                .build();
        var secondDisLines = PersonalTaxModel.exactLines(singleLegacySecondDisabled);
        assertThat(cent(secondDisLines, "T1.31800")).isEqualByComparingTo(fedFull);
        assertThat(cent(secondDisLines, "ON428.58480")).isEqualByComparingTo(onFull);

        CoupleCase coupleLegacyCare = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .employmentIncome(new BigDecimal("6000.00"))
                        .otherIncome(new BigDecimal("34000.00"))
                        .childCareExpenses(new BigDecimal("4500.00"))
                        .childDisabled(true)
                        .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                                .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                                .build())
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .employmentIncome(new BigDecimal("60000.00"))
                        .childCareExpenses(new BigDecimal("1500.00"))
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                10,
                false,
                false,
                false,
                false,
                null,
                false,
                false,
                null,
                false,
                true);

        coupleLegacyCare = given(
                coupleLegacyCare,
                f -> f.claimsProvincialSpouseAmount(false),
                s -> s.claimsProvincialSpouseAmount(false));
        var coupleLegacyFirst = coupleLegacyCare.firstReturn();
        var coupleLegacyLines = PersonalTaxModel.exactLines(coupleLegacyFirst);
        assertThat(PersonalTaxModel.childCareDeduction(coupleLegacyFirst)).isEqualByComparingTo("4000.00");
        assertThat(cent(coupleLegacyLines, "T1.31800"))
                .isEqualByComparingTo(fedFull.subtract(new BigDecimal("4000.00").subtract(fedThresh)));
        assertThat(cent(coupleLegacyLines, "ON428.58480"))
                .isEqualByComparingTo(onFull.subtract(new BigDecimal("4000.00").subtract(onThresh)));

        CoupleCase coupleLegacyZeroDed = coupleLegacyCare.withPeople(
                coupleLegacyCare.first().toBuilder()
                        .employmentIncome(BigDecimal.ZERO)
                        .otherIncome(new BigDecimal("40000.00"))
                        .build(),
                coupleLegacyCare.second());

        coupleLegacyZeroDed = given(
                coupleLegacyZeroDed,
                f -> f.claimsProvincialSpouseAmount(false),
                s -> s.claimsProvincialSpouseAmount(false));
        var coupleLegacyZeroFirst = coupleLegacyZeroDed.firstReturn();
        var coupleLegacyZeroLines = PersonalTaxModel.exactLines(coupleLegacyZeroFirst);
        assertThat(PersonalTaxModel.childCareDeduction(coupleLegacyZeroFirst)).isEqualByComparingTo("0.00");
        assertThat(cent(coupleLegacyZeroLines, "T1.31800")).isEqualByComparingTo(fedFull);
        assertThat(cent(coupleLegacyZeroLines, "ON428.58480")).isEqualByComparingTo(onFull);

        // Two disabled children with equal child-care payments and an earned-income cap below total payments:
        // s. 63 deduction ($6,000 = 2/3 of $9,000) is allocated pro-rata ($3,000 each) rather than $5,000 each.
        PersonalTaxCase twoDisabledChildren = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(new BigDecimal("9000.00"))
                .childAge(10)
                .childDisabled(true)
                .secondChildAge(12)
                .secondChildDisabled(true)
                .childCarePayments(List.of(
                        PersonalTaxCase.ChildCarePayment.of(
                                PersonalTaxCase.ChildTarget.FIRST_CHILD, new BigDecimal("5000.00")),
                        PersonalTaxCase.ChildCarePayment.of(
                                PersonalTaxCase.ChildTarget.SECOND_CHILD, new BigDecimal("5000.00"))))
                .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .secondChildClaims(PersonalTaxCase.DependantClaims.builder()
                        .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                        .build())
                .claimsProvincialSpouseAmount(false)
                .build();
        assertThat(PersonalTaxModel.childCareDeduction(twoDisabledChildren)).isEqualByComparingTo("6000.00");
        var twoChildLines = PersonalTaxModel.exactLines(twoDisabledChildren);
        assertThat(cent(twoChildLines, "T1.31800")).isEqualByComparingTo(fedFull.multiply(BigDecimal.valueOf(2)));

        CoupleCase deathLegacyMixed = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2026)
                        .otherIncome(new BigDecimal("80000.00"))
                        .childCareExpenses(new BigDecimal("5000.00"))
                        .childDisabled(true)
                        .firstChildClaims(PersonalTaxCase.DependantClaims.builder()
                                .disabilityClaimant(PersonalTaxCase.Claimant.FIRST)
                                .build())
                        .build(),
                PersonalTaxCase.nothing()
                        .year(2026)
                        .employmentIncome(new BigDecimal("60000.00"))
                        .childCareExpenses(new BigDecimal("4200.00"))
                        .build(),
                BigDecimal.ZERO,
                false,
                null,
                10,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-06-30"),
                false,
                false,
                null,
                false,
                true);

        deathLegacyMixed = given(
                deathLegacyMixed,
                f -> f.claimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().disabilityClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var deathLegacyLines = PersonalTaxModel.exactLines(deathLegacyMixed.firstReturn());
        assertThat(cent(deathLegacyLines, "T1.31800"))
                .isEqualByComparingTo(fedFull.subtract(new BigDecimal("4200.00").subtract(fedThresh)));
        assertThat(cent(deathLegacyLines, "ON428.58480"))
                .isEqualByComparingTo(onFull.subtract(new BigDecimal("4200.00").subtract(onThresh)));

        // 6. Separate return electing (a) federally after final return claimed (b): Ontario chooses independently
        // between s. 9(3) and s. 9(4) (CoupleExamplesTest.spouseAmountOnTheSeparateReturnAfterB: 5678.27, not 5736.19):
        CoupleCase rotAfterB = new CoupleCase(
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
        rotAfterB = given(
                rotAfterB,
                f -> f.claimsSpouseAmount(false)
                        .claimsProvincialSpouseAmount(false)
                        .electsRightsOrThings(true)
                        .finalReturnClaims(finalReturnClaims("0", "0", "0", "0", "0", "0"))
                        .rightsOrThingsClaims(separateReturnClaims("0", "0", "0", "1501", "0", "0", "0", "0"))
                        .rightsOrThingsClaimsSpouseAmount(true)
                        .rightsOrThingsClaimsProvincialSpouseAmount(false)
                        .firstChildClaims(claims().claimantIds(List.of(FIRST))
                                .eligibleDependantClaimant(FIRST)
                                .provincialEligibleDependantClaimant(FIRST)
                                .rightsOrThingsProvincialEligibleDependantClaimant(FIRST)
                                .build()),
                s -> s.claimsProvincialSpouseAmount(false));
        var rotAfterBLines = PersonalTaxModel.exactLines(rotAfterB.firstReturn());
        assertThat(cent(rotAfterBLines, "T1.30400")).isEqualByComparingTo("16452.00");
        assertThat(cent(rotAfterBLines, PersonalTaxModel.RIGHTS_OR_THINGS_TAX)).isEqualByComparingTo("5678.27");
    }

    /**
     * When a balance's converted value at the year's rate rounds to $0.00 ($0.01 × 0.20 / 0.50 = 0.004), a living
     * year deducts and takes nothing, whereas a dying year still deducts and exhausts the $0.01 balance under s.
     * 111(2)(b)'s reading of (1.1)(b).
     */
    @Test
    void zeroRoundedConvertedTotalLeavesLivingBalanceIntactYetDeductsInDyingYear() {
        var living = PersonalTaxCase.nothing()
                .year(2026)
                .capitalGains(new BigDecimal("100"))
                .capitalGainsInclusion(new BigDecimal("0.20"))
                .inclusionChange(new LossCarryBackModel.InclusionChange(2026, new BigDecimal("0.20")))
                .netCapitalLosses(Map.of(2024, new BigDecimal("0.01")))
                .build();
        assertThat(PersonalTaxModel.netCapitalLossesLimit(living)).isEqualByComparingTo("0.00");
        assertThat(PersonalTaxModel.netCapitalLossesClaimed(living)).isEqualByComparingTo("0.00");
        assertThat(PersonalTaxModel.netCapitalLossesCarriedForward(living))
                .containsExactlyEntriesOf(Map.of(2024, new BigDecimal("0.01")));
        assertThat(PersonalTaxModel.compare(living))
                .containsEntry("T1.25300", "0.00")
                .containsEntry(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".2024", "0.01");

        var dying = living.toBuilder()
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .build();
        assertThat(PersonalTaxModel.netCapitalLossesLimit(dying)).isEqualByComparingTo("0.01");
        assertThat(PersonalTaxModel.netCapitalLossesClaimed(dying)).isEqualByComparingTo("0.01");
        assertThat(PersonalTaxModel.refusals(dying.toBuilder()
                        .netCapitalLossesClaim(new BigDecimal("0.01"))
                        .build()))
                .isEmpty();
        assertThat(PersonalTaxModel.compare(dying)).containsEntry("T1.25300", "0.01");

        var yearBeforeDeath = living.toBuilder().diesNextYear(true).build();
        assertThat(PersonalTaxModel.netCapitalLossesCarriedForward(yearBeforeDeath))
                .isEmpty();
        assertThat(PersonalTaxModel.compare(yearBeforeDeath))
                .containsEntry("T1.25300", "0.01")
                .doesNotContainKey(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".2024");
    }

    private static final PersonalTaxCase.Claimant FIRST = PersonalTaxCase.Claimant.FIRST;

    private static final PersonalTaxCase.Claimant SECOND = PersonalTaxCase.Claimant.SECOND;

    /** The couple with each one's elections given, as the case works them. */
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

    /** Step 6 with the return's federal and Ontario tax and {@code care} its CARE credit. */
    private static Step6Model.Step6 taxes(PersonalTaxCase c, String netFederalTax, String ontarioTax, String care) {
        return Step6Model.step6(
                c,
                new BigDecimal(netFederalTax),
                BigDecimal.ZERO,
                new BigDecimal(ontarioTax),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new BigDecimal(care));
    }

    /** Bases of Part I's alone. */
    private static PersonalTaxCase.InstalmentBases partI(String amount) {
        return new PersonalTaxCase.InstalmentBases(
                new BigDecimal(amount), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
