package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.personal.CareCreditModel;
import com.jagsits.financial.common.specification.personal.CoupleCase;
import com.jagsits.financial.common.specification.personal.InstalmentsModel;
import com.jagsits.financial.common.specification.personal.MedicalExpenseSupplementModel;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import com.jagsits.financial.common.specification.personal.Step6Model;
import java.math.BigDecimal;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Net tax owing (s. 156.1(1), (1.1)(b)), the year's instalment test and next year's reminder, the instalment bases a
 * tax, and the T1's lines 23200 to 23400, each case worked by hand from the Act and the form before the model ran.
 */
class PayableHandWorkedTest implements WithAssertions {

    /**
     * Ontario, 2025: line 42000 $7,000 (no advances), line 42800 $3,000, line 43700 $6,800, the CARE credit (ON479
     * line 63050) $300; last year's net tax owing $3,400, the year before's $2,600. The CARE credit is deemed paid on
     * the balance-due day (Taxation Act, 2007 s. 84(1)), so it doesn't "become payable ... after" it (s.
     * 156.1(1.1)(b)) and comes off B: $7,000 + $3,000 − $6,800 − $300 = $2,900, not over $3,000, so no instalments for
     * the year (s. 156.1(2)(b)), though last year's is over. Next year's reminder is sent (the year's $2,900 or last
     * year's $3,400 over): March and June a quarter of $3,400, $850.00; September and December half of $2,900 less
     * half of $3,400, $600.00. The instalment base: $7,000 + $3,000 − $300, $9,700, a quarter $2,425.00.
     */
    @Test
    void theCareCreditComesOffNetTaxOwing() {
        var c = PersonalTaxCase.nothing()
                .year(2025)
                .incomeTaxDeducted(dollars(6_800))
                .netTaxOwingLastYear(dollars(3_400))
                .netTaxOwingYearBefore(dollars(2_600))
                .build();
        var step6 = Step6Model.step6(
                c, dollars(7_000), BigDecimal.ZERO, dollars(3_000), BigDecimal.ZERO, BigDecimal.ZERO, dollars(300));
        assertThat(InstalmentsModel.netTaxOwing(step6)).isEqualByComparingTo("2900.00");
        var instalments = InstalmentsModel.instalments(c, step6);
        assertThat(instalments.required()).isFalse();
        assertThat(instalments.precedingYearsOverThreshold()).isTrue();
        var reminder = InstalmentsModel.reminder(c, step6);
        assertThat(reminder.sent()).isTrue();
        assertThat(reminder.instalments())
                .extracting(InstalmentsModel.ReminderInstalment::reminders)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(
                        new BigDecimal("850.00"),
                        new BigDecimal("850.00"),
                        new BigDecimal("600.00"),
                        new BigDecimal("600.00"));
        assertThat(reminder.instalments().getFirst().priorYear()).isEqualByComparingTo("2425.00");
    }

    /**
     * Ontario, 2026: line 42000 $1,000, line 42800 $400, line 43700 $4,000, the CARE credit $600; last year's net tax
     * owing $3,200 (over the $3,000). s. 156.1(1)'s A + B − C − E is $1,000 + $400 − $4,000 − $600, −$3,200: an
     * algebraic formula, so nil (s. 257). The reminder: March and June a quarter of last year's $3,200, $800.00;
     * September and December half of what nil exceeds half of $3,200 by, "if any" (s. 156(1)(b)(ii)): none, $0.00;
     * sent, last year's being over. Ontario's base is line 42800 less the s. 84 credit, $400 − $600, −$200, as its s.
     * 115(3) writes it ("less"): a quarter of it is no amount payable, so the year's prior-year option is $250.00, Part
     * I's alone.
     */
    @Test
    void netTaxOwingIsNeverBelowNil() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .incomeTaxDeducted(dollars(4_000))
                .netTaxOwingLastYear(dollars(3_200))
                .build();
        var step6 = Step6Model.step6(
                c, dollars(1_000), BigDecimal.ZERO, dollars(400), BigDecimal.ZERO, BigDecimal.ZERO, dollars(600));
        assertThat(InstalmentsModel.netTaxOwing(step6)).isEqualByComparingTo("0.00");
        assertThat(InstalmentsModel.bases(step6).provincial()).isEqualByComparingTo("-200.00");
        var reminder = InstalmentsModel.reminder(c, step6);
        assertThat(reminder.netTaxOwing()).isEqualByComparingTo("0.00");
        assertThat(reminder.sent()).isTrue();
        assertThat(reminder.instalments())
                .extracting(InstalmentsModel.ReminderInstalment::reminders)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(
                        new BigDecimal("800.00"),
                        new BigDecimal("800.00"),
                        new BigDecimal("0.00"),
                        new BigDecimal("0.00"));
        assertThat(reminder.instalments().getFirst().priorYear()).isEqualByComparingTo("250.00");
    }

    /**
     * 2026: line 42000 $5,000, of which line 41500's $400 of advances (T1: lines 41700, 41500 and 41800 added) (s. 117(2.1) deems them tax payable, and s. 156.1
     * isn't among the provisions it excepts); the workers benefit $1,000 (line 45300) and the medical expense
     * supplement $600 (line 45200), each deemed paid at the end of the year (s. 122.7(2), s. 122.51(2)), so before the
     * balance-due day: line 43700 $1,000. Net tax owing $4,600 + $400 − $1,000 − $1,000 − $600 = $2,400.
     */
    @Test
    void theBenefitsDeemedPaidAtTheYearsEndComeOff() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .incomeTaxDeducted(dollars(1_000))
                .build();
        var step6 = Step6Model.step6(
                c,
                dollars(4_600),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                dollars(1_000),
                dollars(400),
                dollars(600),
                BigDecimal.ZERO);
        assertThat(step6.advancedWorkersBenefit()).isEqualByComparingTo("400.00");
        assertThat(step6.netFederalTax()).isEqualByComparingTo("5000.00");
        assertThat(InstalmentsModel.netTaxOwing(step6)).isEqualByComparingTo("2400.00");
    }

    /**
     * Each tax's instalments on its own base (s. 156(1)(b) applied to Part I.2 by s. 180.2(6)): the year before, Part
     * I's base $8,000 and Part I.2's $4,000; last year, Part I's $10,000 and Part I.2's nil. March and June a quarter of
     * each of the year before's, $2,000.00 + $1,000.00; September and December, Part I's half of ($10,000 − $4,000),
     * $3,000.00, and Part I.2's half of (nil − $2,000), "if any", nil: $3,000.00, where one base summed ($10,000 and
     * $12,000) would give $2,000.00. The prior-year option a quarter of last year's, $2,500.00.
     */
    @Test
    void eachTaxsInstalmentsOnItsOwnBase() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .instalmentBasesYearBefore(new PersonalTaxCase.InstalmentBases(
                        dollars(8_000), dollars(4_000), BigDecimal.ZERO, BigDecimal.ZERO))
                .instalmentBasesLastYear(new PersonalTaxCase.InstalmentBases(
                        dollars(10_000), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
                .build();
        var step6 = Step6Model.step6(
                c,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO);
        var days = InstalmentsModel.instalments(c, step6).instalments();
        assertThat(days)
                .extracting(InstalmentsModel.Instalment::noCalculation)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(
                        new BigDecimal("3000.00"),
                        new BigDecimal("3000.00"),
                        new BigDecimal("3000.00"),
                        new BigDecimal("3000.00"));
        assertThat(days.getFirst().priorYear()).isEqualByComparingTo("2500.00");
    }

    /**
     * Ontario's base negative (Taxation Act, 2007 s. 115(3): line 42800 "less" the s. 84 credits, no "if any"). 2026:
     * line 42800 $1,000, the CARE credit $3,250: the year's provincial base −$2,250, next year's prior-year option on it
     * nil. With last year's provincial base −$2,250 and the year before's $4,000: March and June a quarter of $4,000,
     * $1,000.00; September and December half of what −$2,250 exceeds $2,000 by, none, nil; the prior-year option a
     * quarter of −$2,250, nil. The year after, last year's $4,000 and the year before's −$2,250: March and June nil;
     * September and December half of $4,000 less half of −$2,250, half of $5,125, $2,562.50 (s. 115(1)(b)(ii) as
     * written); the prior-year option $1,000.00.
     */
    @Test
    void aProvincialBasePastWhichSection84DeemsMorePaidIsNegative() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .instalmentBasesLastYear(provincialBase(-2_250))
                .instalmentBasesYearBefore(provincialBase(4_000))
                .build();
        var step6 = Step6Model.step6(
                c, BigDecimal.ZERO, BigDecimal.ZERO, dollars(1_000), BigDecimal.ZERO, BigDecimal.ZERO, dollars(3_250));
        assertThat(InstalmentsModel.bases(step6).provincial()).isEqualByComparingTo("-2250.00");
        assertThat(InstalmentsModel.reminder(c, step6).instalments().getFirst().priorYear())
                .isEqualByComparingTo("0");
        var days = InstalmentsModel.instalments(c, step6).instalments();
        assertThat(days)
                .extracting(InstalmentsModel.Instalment::noCalculation)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(
                        new BigDecimal("1000.00"), new BigDecimal("1000.00"), BigDecimal.ZERO, BigDecimal.ZERO);
        assertThat(days.getFirst().priorYear()).isEqualByComparingTo("0");
        var after = c.toBuilder()
                .year(2027)
                .instalmentBasesLastYear(provincialBase(4_000))
                .instalmentBasesYearBefore(provincialBase(-2_250))
                .build();
        var afterDays = InstalmentsModel.instalments(after, step6).instalments();
        assertThat(afterDays)
                .extracting(InstalmentsModel.Instalment::noCalculation)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(
                        BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("2562.50"), new BigDecimal("2562.50"));
        assertThat(afterDays.getFirst().priorYear()).isEqualByComparingTo("1000.00");
    }

    private static PersonalTaxCase.InstalmentBases provincialBase(long dollars) {
        return new PersonalTaxCase.InstalmentBases(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, dollars(dollars));
    }

    /**
     * Total income $60,000 ($58,000 of employment income and $2,000 of other income that is split income); an RRSP
     * deduction of $5,000; split income $2,000 (s. 20(1)(ww)), foreign tax deducted $150 (s. 20(12)) and a shareholder's
     * loan repaid $1,000 (s. 20(1)(j)): line 23200 $3,150.00, line 23300 $8,150.00, line 23400 $51,850.00, line 23600
     * $51,850.00.
     */
    @Test
    void line23200IsTheTotalOfItsParts() {
        var c = PersonalTaxCase.nothing()
                .year(2026)
                .employmentIncome(dollars(58_000))
                .splitOtherIncome(dollars(2_000))
                .rrspDeduction(dollars(5_000))
                .foreignTaxDeducted(dollars(150))
                .shareholderLoanRepaid(dollars(1_000))
                .build();
        var lines = PersonalTaxModel.exactLines(c);
        assertThat(new BigDecimal(lines.get("T1.15000"))).isEqualByComparingTo("60000.00");
        assertThat(new BigDecimal(lines.get("T1.23200"))).isEqualByComparingTo("3150.00");
        assertThat(new BigDecimal(lines.get("T1.23300"))).isEqualByComparingTo("8150.00");
        assertThat(new BigDecimal(lines.get("T1.23400"))).isEqualByComparingTo("51850.00");
        assertThat(new BigDecimal(lines.get("T1.23600"))).isEqualByComparingTo("51850.00");
    }

    /**
     * The draws reach the instalment test's edges (docs/model/personal-tax.md, Instalments and balance-due day): net
     * tax owing within $3 of the $3,000 threshold, at or under it by less than the CARE credit (Taxation Act, 2007 s.
     * 84(1) deeming it paid on the balance-due day, s. 156.1(1.1)(b) taking it off) on a couple's return, the workers
     * benefit's advances added back, and a death before an instalment day, over 3,000 households. A single's CARE
     * credit at the edge is counted but not required: one alone with the credit seldom has $3,000 of tax to reach it.
     */
    @Test
    void theDrawsReachTheInstalmentTestsEdges() {
        var seen = new java.util.TreeMap<String, Integer>();
        PersonalTaxGenerators.households().sampleStream().limit(3_000).forEach(h -> {
            if (h instanceof PersonalTaxGenerators.Household.Couple(var couple)) {
                countCouple(couple, seen);
                return;
            }
            if (!(h instanceof PersonalTaxGenerators.Household.Single(var c))) {
                return;
            }
            Step6Model.Step6 step6;
            try {
                step6 = Step6Model.step6(c, PersonalTaxModel.exactLines(c));
            } catch (RuntimeException open) {
                return;
            }
            BigDecimal owing = InstalmentsModel.netTaxOwing(step6);
            if (owing.subtract(THRESHOLD).abs().compareTo(new BigDecimal("3")) <= 0) {
                seen.merge("within $3 of the threshold", 1, Integer::sum);
            }
            if (step6.provincialCredits().signum() > 0) {
                seen.merge("a CARE credit", 1, Integer::sum);
            }
            if (careDecides(step6)) {
                seen.merge("the CARE credit decides it", 1, Integer::sum);
            }
            if (step6.advancedWorkersBenefit().signum() > 0) {
                seen.merge("advances added back", 1, Integer::sum);
            }
            var death = c.dateOfDeath();
            if (death != null && death.getYear() == c.year() && death.getMonthValue() < 12) {
                seen.merge("a death before an instalment day", 1, Integer::sum);
            }
        });
        assertThat(seen)
                .as("draws: %s", seen)
                .containsKeys(
                        "within $3 of the threshold",
                        "a couple's CARE credit decides it",
                        "advances added back",
                        "a death before an instalment day");
    }

    private static final BigDecimal THRESHOLD = new BigDecimal("3000");

    /**
     * Line 23200's parts drawn on one return (s. 20(1)(ww)'s split income, s. 20(11) and (12)'s foreign tax, s.
     * 20(1)(j)'s loan repaid, s. 164(6)(d)'s terminal loss), over 3,000 households: each part, and all four together.
     */
    @Test
    void theDrawsReachLine23200sPartsOnOneReturn() {
        var seen = new java.util.TreeMap<String, Integer>();
        PersonalTaxGenerators.households().sampleStream().limit(3_000).forEach(h -> {
            java.util.List<PersonalTaxCase> returns = switch (h) {
                case PersonalTaxGenerators.Household.Single(var person) -> java.util.List.of(person);
                case PersonalTaxGenerators.Household.Couple(var couple) ->
                    java.util.List.of(couple.firstReturn(), couple.secondReturn());
                case PersonalTaxGenerators.Household.Pair(var first, var second) -> java.util.List.of(first, second);
            };
            for (var r : returns) {
                java.util.Map<String, String> lines;
                try {
                    lines = PersonalTaxModel.exactLines(r);
                } catch (RuntimeException open) {
                    continue;
                }
                int parts = 0;
                for (String part : java.util.List.of(
                        "splitIncome", "foreignTaxDeduction", "shareholderLoanDeduction", "terminalLossTransferred")) {
                    if (new BigDecimal(lines.getOrDefault(PersonalTaxModel.LINE_23200 + part, "0")).signum() > 0) {
                        seen.merge(part, 1, Integer::sum);
                        parts++;
                    }
                }
                if (parts == 4) {
                    seen.merge("all four on one return", 1, Integer::sum);
                }
            }
        });
        assertThat(seen)
                .as("draws: %s", seen)
                .containsKeys(
                        "splitIncome",
                        "foreignTaxDeduction",
                        "shareholderLoanDeduction",
                        "terminalLossTransferred",
                        "all four on one return");
    }

    /** Net tax owing at or under the threshold, over it with the CARE credit added back. */
    private static boolean careDecides(Step6Model.Step6 step6) {
        BigDecimal owing = InstalmentsModel.netTaxOwing(step6);
        return owing.compareTo(THRESHOLD) <= 0
                && owing.add(step6.provincialCredits()).compareTo(THRESHOLD) > 0;
    }

    /** Each spouse's Step 6 as the comparison works it, the couple's workers benefit in it. */
    private static void countCouple(CoupleCase couple, java.util.Map<String, Integer> seen) {
        try {
            var returns = java.util.List.of(couple.firstReturn(), couple.secondReturn());
            var benefits = couple.workersBenefits();
            var limits = couple.advancedWorkersBenefitLimits();
            for (int i = 0; i < 2; i++) {
                var r = returns.get(i);
                var lines = PersonalTaxModel.exactLines(r);
                var step6 = Step6Model.step6(
                        r,
                        new BigDecimal(lines.get("T1.42000")),
                        new BigDecimal(lines.get("T1.23500")),
                        new BigDecimal(lines.get("ON428.90")),
                        benefits[i],
                        limits[i],
                        new BigDecimal(lines.getOrDefault(MedicalExpenseSupplementModel.SUPPLEMENT, "0")),
                        new BigDecimal(lines.getOrDefault(CareCreditModel.CARE_CREDIT, "0")));
                if (step6.provincialCredits().signum() > 0) {
                    seen.merge("a couple's CARE credit", 1, Integer::sum);
                }
                if (careDecides(step6)) {
                    seen.merge("a couple's CARE credit decides it", 1, Integer::sum);
                }
            }
        } catch (RuntimeException open) {
            // an election the couple leaves open
        }
    }

    private static BigDecimal dollars(long amount) {
        return BigDecimal.valueOf(amount);
    }
}
