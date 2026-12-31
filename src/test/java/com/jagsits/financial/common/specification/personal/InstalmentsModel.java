package com.jagsits.financial.common.specification.personal;

import com.jagsits.financial.common.specification.corporate.PaymentsModel;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Quarterly tax instalments (ITA s. 156(1), s. 156.1, s. 161(4.01), ITR s. 5300) and next year's instalment reminder
 * (INNS1), written without the engine.
 *
 * <p>Sources: the ITA as stored (src/test/resources/law/ita-2026-11-29.txt), s. 70(2), s. 117(2.1), s. 122.51(2), s.
 * 122.7(2), (3), s. 156(1), s. 156.1(1) to (3), s. 161(4.01), (9); ITR s. 5300 (itr-2026-11-12.txt); Taxation Act,
 * 2007 (on-taxation-act-2026-07-01.txt) s. 84(1), s. 115(1), (3), (3.1); Guide T4011 (forms/t4011-2023.txt);
 * Interpretation Act s. 26 (interpretation-act-2026-11-12.txt).
 *
 * <p>Readings: Ontario's instalment threshold is $3,000 (strictly over, s. 156.1(2)(b)). Under ITA s. 70(2)(a), tax
 * payable on an elected separate return of rights or things is computed and paid "as if (a) the taxpayer were another
 * person" on that separate return, so it is excluded from the individual's {@code netTaxOwing} (s. 156.1(1)),
 * current-year amounts (s. 156(1)(a)(i)), and its instalment bases (ITR s. 5300, TA 2007 s. 115(3)). Under s.
 * 156(1)(b)(ii), September and December's instalment rounds once after halving the excess {@code last - 0.5 *
 * secondLast}. Ontario's base is negative where s. 84
 * deems more paid than the tax (s. 115(3)'s "less", where the section writes "the amount, if any, by which" for each
 * floor it means; ITA s. 257, which Part XVII brings in by s. 1(5), reaches only an algebraic formula): an amount
 * payable on it is never below nil, and s. 115(1)(b)(ii) subtracts a negative half-base as written, so a year after
 * one with a negative base asks more in September and December than the base it follows.
 */
public final class InstalmentsModel {

    private static final BigDecimal FOUR = new BigDecimal("4");
    private static final BigDecimal HALF = new BigDecimal("0.5");

    private InstalmentsModel() {}

    /**
     * One instalment due date of the year and what each statutory option asks on it.
     *
     * @param contributions the CPP contributions on self-employed earnings due with it by each way (CPP Act s.
     *     33(3), SelfEmployedCppModel.instalment), beside the tax
     */
    public record Instalment(
            LocalDate dueDate,
            LocalDate paymentDate,
            BigDecimal currentYear,
            BigDecimal priorYear,
            BigDecimal noCalculation,
            BigDecimal reminders,
            SelfEmployedCppModel.Instalment contributions) {}

    /**
     * The year's instalment summary and quarterly schedule.
     *
     * @param selfEmployedContributionsByInstalments the CPP contributions on self-employed earnings are paid with the
     *     instalments (CPP Act s. 33(1), SelfEmployedCppModel.byInstalments)
     */
    public record Instalments(
            boolean required,
            boolean precedingYearsOverThreshold,
            List<Instalment> instalments,
            boolean selfEmployedContributionsByInstalments) {}

    /** One instalment due date on next year's CRA reminder. */
    public record ReminderInstalment(
            LocalDate dueDate,
            LocalDate paymentDate,
            BigDecimal reminders,
            BigDecimal priorYear,
            BigDecimal contributionsReminders,
            BigDecimal contributionsPriorYear) {}

    /** Next year's instalment reminder, worked from this year's return. */
    public record Reminder(int year, BigDecimal netTaxOwing, boolean sent, List<ReminderInstalment> instalments) {}

    /**
     * s. 156.1(1) "net tax owing" (b), A + B − C − E, the final return's (a separate return of rights or things is
     * another person's, s. 70(2)(a)): its taxes, line 43500, Part I's with line 41500 (s. 117(2.1) deems it tax
     * payable but for sections 118 to 118.9, 120.2, 121 and Subdivision C, which s. 156.1 isn't), less, by (1.1)(b),
     * the credits
     * relating to them that become payable by the balance-due day: the workers benefit and the medical expense
     * supplement, deemed paid at the end of the year (s. 122.7(2), (3); s. 122.51(2)), and the province's refundable
     * credits, deemed paid on the balance-due day (Ontario's s. 84(1)), "on" being no later than the day; less the tax
     * deducted (C and E, line 43700). Line 42100's contributions aren't a tax A names: line 43500 less them. Nil at
     * least: the definition is an algebraic formula (s. 257).
     */
    public static BigDecimal netTaxOwing(Step6Model.Step6 step6) {
        return step6.totalPayable()
                .subtract(step6.selfEmployedContributions())
                .subtract(step6.incomeTaxDeducted())
                .subtract(step6.workersBenefit())
                .subtract(step6.medicalExpenseSupplement())
                .subtract(step6.provincialCredits())
                .max(BigDecimal.ZERO);
    }

    /**
     * The year's instalment bases, one a tax, the final return's (a s. 70(2) return's tax is another person's): Part
     * I's, its tax payable (Reg. 5300 (a)) with line 41500 (s. 117(2.1)) less line 41800, which is Part X.5's, so line
     * 42000 less line 41800 (the request has no accumulated income payment, so line 41800 is nil and Part X.5's base
     * nil), nothing deemed by s. 120(2) outside Quebec; Part I.2's, line 42200 (s. 180.2(6) applying "sections 155 to
     * 156.1" to it); the province's, line 42800 (Reg. 5300's excess, read for the province by s. 115(3)) less its s. 84
     * credits (Taxation Act, 2007 s. 115(3), (3.1)), negative where they pass it.
     */
    public static PersonalTaxCase.InstalmentBases bases(Step6Model.Step6 step6) {
        return new PersonalTaxCase.InstalmentBases(
                step6.netFederalTax(),
                step6.socialBenefitsRepayment(),
                BigDecimal.ZERO,
                step6.provincialTax().subtract(step6.provincialCredits()));
    }

    /** Instalments from a single person's {@link PersonalTaxModel#exactLines}. */
    public static Instalments instalments(PersonalTaxCase c, Map<String, String> exactLines) {
        return instalments(c, Step6Model.step6(c, exactLines));
    }

    /** The year's instalments from its Step 6. */
    public static Instalments instalments(PersonalTaxCase c, Step6Model.Step6 step6) {
        BigDecimal ownNetTaxOwing = netTaxOwing(step6);
        boolean precedingOver = overThreshold(c.netTaxOwingLastYear()) || overThreshold(c.netTaxOwingYearBefore());
        boolean required = overThreshold(ownNetTaxOwing) && precedingOver;
        // s. 156(1)(a)(i): the year's own tax payable under each Part, estimated as the return has it: its bases.
        var current = bases(step6);
        List<LocalDate> dates = dueDates(c.year(), c.dateOfDeath());
        BigDecimal contributions = step6.selfEmployedContributions();
        var out = new ArrayList<Instalment>(dates.size());
        for (int i = 0; i < dates.size(); i++) {
            LocalDate dueDate = dates.get(i);
            out.add(new Instalment(
                    dueDate,
                    PaymentsModel.payable(dueDate),
                    quarters(current),
                    quarters(c.instalmentBasesLastYear()),
                    noCalculation(i, c.instalmentBasesLastYear(), c.instalmentBasesYearBefore()),
                    noCalculation(i, c.netTaxOwingLastYear(), c.netTaxOwingYearBefore()),
                    SelfEmployedCppModel.instalment(c, contributions, required, i)));
        }
        return new Instalments(
                required, precedingOver, List.copyOf(out), SelfEmployedCppModel.byInstalments(contributions, required));
    }

    /** Next year's instalment reminder from a single person's {@link PersonalTaxModel#exactLines}. */
    public static Reminder reminder(PersonalTaxCase c, Map<String, String> exactLines) {
        return reminder(c, Step6Model.step6(c, exactLines));
    }

    /** Next year's instalment reminder from the year's Step 6. */
    public static Reminder reminder(PersonalTaxCase c, Step6Model.Step6 step6) {
        int nextYear = c.year() + 1;
        BigDecimal ownNetTaxOwing = netTaxOwing(step6);
        var bases = bases(step6);
        BigDecimal contributions = step6.selfEmployedContributions();
        BigDecimal contributionsLastYear = c.selfEmployedContributionsLastYear();
        List<LocalDate> dates = dueDates(nextYear, c.dateOfDeath());
        var out = new ArrayList<ReminderInstalment>(dates.size());
        for (int i = 0; i < dates.size(); i++) {
            LocalDate dueDate = dates.get(i);
            out.add(new ReminderInstalment(
                    dueDate,
                    PaymentsModel.payable(dueDate),
                    noCalculation(i, ownNetTaxOwing, c.netTaxOwingLastYear()),
                    quarters(bases),
                    noCalculation(i, contributions, contributionsLastYear),
                    PersonalTaxModel.line(contributions.divide(FOUR, MathContext.DECIMAL128))));
        }
        boolean sent = !out.isEmpty() && (overThreshold(ownNetTaxOwing) || overThreshold(c.netTaxOwingLastYear()));
        return new Reminder(nextYear, ownNetTaxOwing, sent, List.copyOf(out));
    }

    /**
     * A quarter of each tax's base, each at the cent (s. 156(1)(a)), the day's amount their total; nil on a negative
     * base, nothing being payable below nil.
     */
    private static BigDecimal quarters(PersonalTaxCase.InstalmentBases bases) {
        return bases.each().stream()
                .map(b -> PersonalTaxModel.line(b.max(BigDecimal.ZERO).divide(FOUR, MathContext.DECIMAL128)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * s. 156(1)(b) on each tax's bases (s. 180.2(6), s. 204.94(4) and Taxation Act, 2007 s. 115(1)(b) each apply it to
     * their own tax), each at the cent and never on their sum: one tax's fall leaves another's rise to pay.
     */
    private static BigDecimal noCalculation(
            int quarter, PersonalTaxCase.InstalmentBases last, PersonalTaxCase.InstalmentBases secondLast) {
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < 4; i++) {
            total = total.add(
                    noCalculation(quarter, last.each().get(i), secondLast.each().get(i)));
        }
        return total;
    }

    /**
     * s. 156(1)(b), Taxation Act, 2007 s. 115(1)(b): March and June a quarter of {@code secondLast}, nil at least;
     * September and December half of what {@code last} exceeds half of {@code secondLast} by, "if any", a negative
     * {@code secondLast} as written.
     */
    private static BigDecimal noCalculation(int quarter, BigDecimal last, BigDecimal secondLast) {
        if (quarter < 2) {
            return PersonalTaxModel.line(secondLast.max(BigDecimal.ZERO).divide(FOUR, MathContext.DECIMAL128));
        }
        return PersonalTaxModel.line(
                last.subtract(secondLast.multiply(HALF)).max(BigDecimal.ZERO).multiply(HALF));
    }

    /** s. 156.1(3): no instalment due on or after {@code dateOfDeath}. */
    private static List<LocalDate> dueDates(int year, @Nullable LocalDate dateOfDeath) {
        var dates = PersonalReferenceData.payments().instalmentDates();
        var out = new ArrayList<LocalDate>(dates.size());
        for (String mmDd : dates) {
            LocalDate d = LocalDate.parse(year + "-" + mmDd);
            if (dateOfDeath == null || d.isBefore(dateOfDeath)) {
                out.add(d);
            }
        }
        return out;
    }

    private static boolean overThreshold(BigDecimal netTaxOwing) {
        return netTaxOwing.compareTo(PersonalReferenceData.payments().instalmentThreshold()) > 0;
    }
}
