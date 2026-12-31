package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * The refundable medical expense supplement (T1 line 45200) from the Income Tax Act, written without the engine: s.
 * 122.51(2)'s A − B for an eligible individual (s. 122.51(1)), worked on the Federal Worksheet's lines for line 45200.
 *
 * <p>Sources: the Act as stored (src/test/resources/law/ita-2026-11-29.txt), s. 122.51, s. 122.6 "adjusted income", s.
 * 117.1(1) and (2); the enactments of the amounts (S.C. 1998, c. 19, s. 32: $2,500 for 1997 on; S.C. 2006, c. 4, s.
 * 70: $1,000 for 2006 on and $21,663 for 2005 on); the 2025 Federal Worksheet (forms/t1-federal-worksheet-2025.txt,
 * line 45200); CRA's indexation pages (forms/cra-indexation-2026-03.txt, cra-indexation-2027-2026-11.txt). Everyone is
 * resident in Canada throughout the year ((a)); the cases have no Wage Earner Protection Program payment or
 * wage-loss replacement benefit ((c)), no return under s. 104(23)(d), 128(2)(e) or 150(4), and nothing under
 * s. 56(1)(q.1), 56(6), s. 79, s. 40(3.21) or s. 60(y), (z) (s. 122.6 (a), (b)).
 *
 * <p>Readings: the $2,500 is chained from 1999, the stored enactments not carrying s. 117.1's words for 1998 to 2000
 * (S.C. 1998, c. 19, s. 21 brought it into s. 117.1 from 1998; S.C. 2000, c. 19, s. 23 rewrote the adjustment for 2001
 * on): the chain from 1999 rounds to every amount CRA prints. (c)'s employment income is s. 5's, net of what s. 8
 * deducts (lines 21200 and 22900), nil at least: (c) reads it with no "without reference to section 8". A spouse is
 * the one cohabiting at the end of the year: none where either dies in the year or they live apart at its end.
 */
public final class MedicalExpenseSupplementModel {

    private MedicalExpenseSupplementModel() {}

    /** s. 122.51(2) A(a): maximum supplement for the case's year. */
    public static BigDecimal maximum(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::mesMaximum);
    }

    /** s. 122.51(1) "eligible individual" (c): earnings floor for the case's year. */
    public static BigDecimal earningsFloor(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::mesIncomeFloor);
    }

    /** s. 122.51(2) B(b): adjusted family net income threshold for the case's year. */
    public static BigDecimal threshold(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::mesIncomeThreshold);
    }

    /** One column of the worksheet's lines 1 to 5: a person's adjusted income (s. 122.6). */
    public record Column(BigDecimal line1, BigDecimal line2, BigDecimal line3, BigDecimal line4, BigDecimal line5) {}

    /**
     * The Federal Worksheet's lines for line 45200, each at the cent, and (c)'s incomes from offices, employments and
     * businesses; {@code spouse} absent without a cohabiting spouse at the end of the year.
     */
    public record Worksheet(
            Column you,
            @Nullable Column spouse,
            BigDecimal line6,
            BigDecimal line7,
            BigDecimal line8,
            BigDecimal line9,
            BigDecimal line10,
            BigDecimal line11,
            BigDecimal line12,
            BigDecimal line13,
            BigDecimal line14,
            BigDecimal line15,
            BigDecimal line16,
            BigDecimal incomeFromSources) {}

    /**
     * The worksheet for the year's return as the case files it: where the salary owed at death is elected onto a s.
     * 70(2) return, the final return without it. D is the amount s. 118.2(1)'s formula determines on the final
     * return's own facts, whatever it claims: s. 118.93 holds the deductions claimed, not what the formula determines;
     * and the s. 70(2) return's amount is never in it, (2) deeming no payment for that return, filed for the same year
     * as another person's.
     */
    public static @Nullable Worksheet worksheet(PersonalTaxCase year) {
        PersonalTaxCase r =
                year.employmentOwedAtDeath().signum() > 0 && Boolean.TRUE.equals(year.electsRightsOrThings())
                        ? RightsOrThingsModel.finalReturn(year)
                        : PersonalTaxModel.onFinalReturn(year);
        return worksheet(r, FederalTaxModel.medicalExpenseAmount(r));
    }

    /**
     * The worksheet for the return {@code r} (a final return without what it elects onto a s. 70(2) return), D's s.
     * 118.2(1) amount {@code formula} (line 10); none where the person isn't an eligible individual or has nothing on
     * lines 21500 and 33200.
     */
    public static @Nullable Worksheet worksheet(PersonalTaxCase r, BigDecimal formula) {
        BigDecimal employment = PersonalTaxModel.line(r.employmentIncome()
                .subtract(PersonalTaxModel.employmentDeductions(r))
                .max(BigDecimal.ZERO));
        BigDecimal line9 = PersonalTaxModel.line(r.disabilitySupportsDeduction());
        BigDecimal line10 = PersonalTaxModel.line(formula);
        // (c): the incomes from offices and employments (i) and from the businesses carried on alone (ii), each one's.
        BigDecimal incomeFromSources = employment.add(T2125Model.incomes(r));
        var ref = PersonalReferenceData.federal(r.year());
        if (!adult(r, ref.mesFromAge())
                || incomeFromSources.compareTo(earningsFloor(r)) < 0
                || line9.add(line10).signum() == 0) {
            return null;
        }
        Column you = column(PersonalTaxModel.netIncome(r), PersonalTaxModel.incomeWithoutSplitDeduction(r));
        Column spouse = cohabitingAtYearEnd(r)
                ? column(
                        java.util.Objects.requireNonNull(r.spouseNetIncome()),
                        java.util.Objects.requireNonNull(r.spouseNetIncome()).add(r.spouseSplitIncome()))
                : null;
        BigDecimal line6 = you.line5().add(spouse == null ? BigDecimal.ZERO : spouse.line5());
        BigDecimal line7 = threshold(r);
        BigDecimal line8 = line6.subtract(line7).max(BigDecimal.ZERO);
        BigDecimal line11 = line9.add(line10);
        BigDecimal rate = ref.mesRate();
        BigDecimal line13 = PersonalTaxModel.line(line11.multiply(rate));
        BigDecimal line14 = line13.min(maximum(r));
        BigDecimal line15 = PersonalTaxModel.line(line8.multiply(ref.mesReductionRate()));
        BigDecimal line16 = line14.subtract(line15).max(BigDecimal.ZERO);
        return new Worksheet(
                you,
                spouse,
                line6,
                line7,
                line8,
                line9,
                line10,
                line11,
                rate,
                line13,
                line14,
                line15,
                line16,
                incomeFromSources);
    }

    /** T1 line 45200. */
    public static final String SUPPLEMENT = "T1.45200";

    /** The worksheet's lines, each under this prefix and its name in the response. */
    public static final String WORKSHEET = "line45200Worksheet";

    /**
     * Line 45200 and, where there is one, the worksheet's lines, named as the response names them ({@code WORKSHEET} 1
     * where there is one, 0 where not: the lines carry amounts alone).
     */
    public static java.util.Map<String, String> lines(PersonalTaxCase year) {
        var w = worksheet(year);
        var lines = new java.util.LinkedHashMap<String, String>();
        lines.put(SUPPLEMENT, PersonalTaxModel.cents(w == null ? BigDecimal.ZERO : w.line16()));
        lines.put(WORKSHEET, w == null ? "0" : "1");
        if (w == null) {
            return lines;
        }
        column(lines, "you", w.you());
        if (w.spouse() != null) {
            column(lines, "spouse", w.spouse());
        }
        put(lines, "adjustedFamilyNetIncome", w.line6());
        put(lines, "incomeThreshold", w.line7());
        put(lines, "incomeOverThreshold", w.line8());
        put(lines, "disabilitySupportsDeduction", w.line9());
        put(lines, "medicalExpenses", w.line10());
        put(lines, "expenses", w.line11());
        put(lines, "rate", w.line12());
        put(lines, "expensesAtRate", w.line13());
        put(lines, "lesserOfMaximum", w.line14());
        put(lines, "reduction", w.line15());
        put(lines, "supplement", w.line16());
        put(lines, "incomeFromSources", w.incomeFromSources());
        return lines;
    }

    private static void column(java.util.Map<String, String> lines, String name, Column column) {
        put(lines, name + ".netIncome", column.line1());
        put(lines, name + ".deductionsAddedBack", column.line2());
        put(lines, name + ".incomeWithAddBacks", column.line3());
        put(lines, name + ".incomeTakenOut", column.line4());
        put(lines, name + ".adjustedIncome", column.line5());
    }

    private static void put(java.util.Map<String, String> lines, String name, BigDecimal amount) {
        lines.put(WORKSHEET + "." + name, PersonalTaxModel.cents(amount));
    }

    /** The supplement (line 45200), nil where there is no worksheet. */
    public static BigDecimal supplement(PersonalTaxCase r, BigDecimal formula) {
        var w = worksheet(r, formula);
        return w == null ? BigDecimal.ZERO : w.line16();
    }

    /**
     * Lines 1 to 5: the net income, what s. 122.6 adds back that the request holds (the s. 20(1)(ww) deduction: the
     * income computed as if it weren't deductible, less the net income), nothing taken out (line 4).
     */
    private static Column column(BigDecimal netIncome, BigDecimal withoutSplitDeduction) {
        BigDecimal line1 = PersonalTaxModel.line(netIncome);
        BigDecimal line2 = PersonalTaxModel.line(withoutSplitDeduction).subtract(line1);
        BigDecimal line3 = line1.add(line2);
        BigDecimal line4 = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        return new Column(line1, line2, line3, line4, line3.subtract(line4).max(BigDecimal.ZERO));
    }

    /**
     * "eligible individual" (b): 18 before the end of the year; one dying before the 18th birthday never reaches it (the
     * birth date given).
     */
    private static boolean adult(PersonalTaxCase r, int adultAge) {
        LocalDate death = r.dateOfDeath();
        LocalDate birth = r.birthDate();
        if (death != null && birth != null) {
            return !birth.plusYears(adultAge).isAfter(death);
        }
        return r.age() >= adultAge;
    }

    /**
     * s. 122.6's "cohabiting spouse ... at the end of the year": none where either dies in the year (the one who dies
     * has none at its end either) or they are separated at it.
     */
    private static boolean cohabitingAtYearEnd(PersonalTaxCase r) {
        return r.spouseNetIncome() != null && !r.noSpouseAtYearEnd() && !r.separatedInYear() && !r.finalReturn();
    }
}
