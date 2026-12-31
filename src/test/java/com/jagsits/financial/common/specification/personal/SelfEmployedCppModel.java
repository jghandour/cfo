package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.YearMonth;
import org.jspecify.annotations.Nullable;

/**
 * CPP contributions on self-employed earnings for the return (T1 Schedule 8 Parts 4 and 5; T1 lines 22200, 31000 and
 * 42100; ON428 line 58280), written from the Canada Pension Plan and the Income Tax Act without the engine.
 *
 * <p>Sources: the CPP Act as stored (src/test/resources/law/cpp-act-2026-11-12.xml, read 2026-12-14): s. 2(2), s.
 * 10(1), (1.1), (1.2), s. 11.1(2) and Schedule 1, s. 11.2 and
 * Schedule 2 (2% and 8%), s. 12(1), (1.1), s. 13(1), (1.1), (1.2), (2), s. 14, s. 15(1), 15.1(1), 15.2(1), s. 16, s.
 * 17, 17.1, 18, 18.1, 19, 20(2), s. 33(1), (3); the ITA (ita-2026-11-12.xml) s. 60(e), s. 118.7 B(c), s. 127.52(1)(j)(iii),
 * s. 156.1(1); the Taxation Act, 2007 (on-taxation-act-2026-07-01.txt) s. 9(9); T1 Schedule 8 (2025)
 * (forms/t1-schedule-8-2025.txt) Parts 2, 4 and 5 for the lines and their rounding.
 *
 * <p>Facts the law asks that the request can't express: the amounts the employers deducted on account of the basic
 * exemption (s. 10(1)(a)(i)), read as the lesser of the contributory salary and the person's basic exemption, one
 * employer's for the whole year; where the pay deductions are given, not worked, the split of the additional
 * contributions between the first and the second (s. 15.1, 15.2), read as the first at the base's contributory salary;
 * which form an election revoked in a year with no pensionable employment was made by (a CPT30 or Schedule 8's line
 * 50372), read as Schedule 8's (s. 13(1)(c)); the contributions for the preceding years (s. 33(3)(a)(ii), (b)), so the
 * instalments' part is the year's own, as estimated by the return (s. 33(3)(a)(i)); an election to include salary under
 * s. 13(3) and a CPT20 (none); and a provincial pension plan (none).
 *
 * <p>The form departs from the Act once: s. 10(1.2)(a) reads "the amount by which the individual's contributory
 * self-employed earnings ... exceeds the individual's maximum pensionable earnings", the self-employed earnings alone,
 * less (b) the salary on which a second additional contribution was made; Schedule 8 Part 5's lines 33 to 42 take the
 * band past the maximum pensionable earnings that the salary and the earnings together reach. The model follows the
 * Act.
 */
public final class SelfEmployedCppModel {

    /** ITA s. 60(e)(i): 1/2. */
    private static final BigDecimal HALF = new BigDecimal("0.5");

    private static final BigDecimal TWELVE = new BigDecimal("12");

    private static final BigDecimal FOUR = new BigDecimal("4");

    private SelfEmployedCppModel() {}

    /**
     * Schedule 8 Part 4 or 5's working: the self-employed earnings (s. 14, T1 line 27, nil below), the contributory
     * earnings (s. 13), the months that prorate them and the person's maximums and basic exemption (s. 17, 17.1, 19),
     * the employers' deductions read against them, and the contributions (s. 10), each to the cent.
     */
    public record Contributions(
            BigDecimal selfEmployedEarnings,
            int earningsMonths,
            BigDecimal contributoryEarnings,
            int maximumMonths,
            BigDecimal maximumPensionableEarnings,
            BigDecimal additionalMaximumPensionableEarnings,
            BigDecimal basicExemption,
            BigDecimal exemptionUnused,
            BigDecimal salaryContributedOnBase,
            BigDecimal salaryContributedOnFirst,
            BigDecimal salaryContributedOnSecond,
            BigDecimal base,
            BigDecimal first,
            BigDecimal second) {

        /** T1 line 42100, Schedule 8 Part 4 line 14: what s. 10 asks, all three. */
        public BigDecimal payable() {
            return base.add(first).add(second);
        }

        /**
         * T1 line 31000, s. 118.7 B(c): the amount by which the contributions "exceed ... the amount deductible under
         * paragraph 60(e)", so what the deduction's half, written to the cent half up, leaves of the base: on an odd
         * cent the deduction has it, not both (Schedule 8 Part 4 line 15 writes one half for both).
         */
        public BigDecimal credit() {
            return base.subtract(halfTheBase());
        }

        /** s. 60(e)(i): half the base contribution, written to the cent, half up (Schedule 8 Part 4 line 15). */
        private BigDecimal halfTheBase() {
            return PersonalTaxModel.line(base.multiply(HALF));
        }

        /**
         * T1 line 22200, s. 60(e): half the base (i) and the additional contributions (ii); Schedule 8 Part 4 line 17,
         * line 15 at the cent with line 16.
         */
        public BigDecimal deduction() {
            return halfTheBase().add(first).add(second);
        }
    }

    static final Contributions NONE = new Contributions(
            BigDecimal.ZERO,
            0,
            BigDecimal.ZERO,
            0,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO);

    /** The year's contributions on the person's self-employed earnings; none without a business. */
    public static Contributions contributions(PersonalTaxCase c) {
        if (c.businesses().isEmpty()) {
            return NONE;
        }
        BigDecimal earnings = T2125Model.netSelfEmploymentIncome(c).max(BigDecimal.ZERO);
        Employment employment = employment(c);
        int earningsMonths = earningsMonths(c);
        BigDecimal contributory = PersonalTaxModel.line(
                earnings.multiply(BigDecimal.valueOf(earningsMonths)).divide(TWELVE, MathContext.DECIMAL128));
        int maximumMonths = maximumMonths(c);
        BigDecimal mpe = PayDeductionsModel.prorated(PayDeductionsModel.ympe(c), maximumMonths);
        BigDecimal ampe = PayDeductionsModel.prorated(PayDeductionsModel.yampe(c), maximumMonths);
        BigDecimal exemption =
                basicExemption(c, maximumMonths, employment.salary().add(contributory));
        BigDecimal unused = exemption.subtract(employment.exemptionDeducted()).max(BigDecimal.ZERO);
        BigDecimal maximumContributory = mpe.subtract(exemption);
        BigDecimal onBase = contributoryLessExemption(contributory, unused)
                .min(maximumContributory.subtract(employment.onBase()))
                .max(BigDecimal.ZERO);
        BigDecimal onFirst = contributoryLessExemption(contributory, unused)
                .min(maximumContributory.subtract(employment.onFirst()))
                .max(BigDecimal.ZERO);
        BigDecimal onSecond = contributory
                .min(ampe)
                .subtract(mpe)
                .max(BigDecimal.ZERO)
                .subtract(employment.onSecond())
                .max(BigDecimal.ZERO);
        return new Contributions(
                earnings,
                earningsMonths,
                contributory,
                maximumMonths,
                mpe,
                ampe,
                exemption,
                unused,
                employment.onBase(),
                employment.onFirst(),
                employment.onSecond(),
                // Each rate on its earnings line at the cent (Part 4 lines 9 and 6, Part 5 lines 30 and 42).
                PersonalTaxModel.line(baseRate(c).multiply(PersonalTaxModel.line(onBase))),
                PersonalTaxModel.line(firstAdditionalRate(c).multiply(PersonalTaxModel.line(onFirst))),
                PersonalTaxModel.line(secondAdditionalRate(c).multiply(PersonalTaxModel.line(onSecond))));
    }

    /** s. 10(1)(a), (1.1)(a): the contributory earnings less the basic exemption the employers didn't deduct. */
    private static BigDecimal contributoryLessExemption(BigDecimal contributory, BigDecimal unused) {
        return contributory.subtract(unused);
    }

    /** Schedule 1's self-employed rate for the year (employee + employer shares). */
    static BigDecimal baseRate(PersonalTaxCase c) {
        var cpp = PersonalReferenceData.cpp(c.year());
        return cpp.employeeBaseRate().multiply(BigDecimal.ONE.add(cpp.employerFactor()));
    }

    private static BigDecimal firstAdditionalRate(PersonalTaxCase c) {
        var cpp = PersonalReferenceData.cpp(c.year());
        return cpp.employeeFirstAdditionalRate().multiply(BigDecimal.ONE.add(cpp.employerFactor()));
    }

    private static BigDecimal secondAdditionalRate(PersonalTaxCase c) {
        var cpp = PersonalReferenceData.cpp(c.year());
        return cpp.employeeSecondAdditionalRate().multiply(BigDecimal.ONE.add(cpp.employerFactor()));
    }

    /**
     * The pay's side: the contributory salary, the basic exemption the employers deducted on it, and the salary and
     * wages on which each contribution was made (s. 15(1)(a), 15.1(1)(a), 15.2(1): the amounts deducted divided by the
     * employee's rate, the base and first additional together by their rates together, none deducted past s. 8(2)'s
     * amounts, one employer under this Act alone).
     */
    private record Employment(
            BigDecimal salary,
            BigDecimal exemptionDeducted,
            BigDecimal onBase,
            BigDecimal onFirst,
            BigDecimal onSecond) {}

    private static Employment employment(PersonalTaxCase c) {
        if (c.employmentIncome().signum() == 0) {
            return new Employment(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        BigDecimal box16;
        BigDecimal second;
        BigDecimal salary;
        BigDecimal exemptionDeducted;
        if (c.payDeductionsWorked()) {
            var worked = PayDeductionsModel.worked(c, c.dateOfDeath());
            box16 = worked.base().add(worked.first());
            second = worked.second();
            salary = worked.salary();
            exemptionDeducted = worked.exemptionDeducted();
        } else {
            BigDecimal base = c.baseCppContributions();
            // The first additional contribution is on the base's contributory salary (s. 8(1), (1.1)): the request's
            // enhanced contributions less it are the second's.
            BigDecimal first = base.multiply(PayDeductionsModel.firstAdditionalRate(c))
                    .divide(PayDeductionsModel.baseRate(c), MathContext.DECIMAL128);
            second = c.enhancedCppContributions().subtract(first).max(BigDecimal.ZERO);
            box16 = base.add(first);
            BigDecimal given = c.pensionableEarnings();
            salary = base.signum() == 0 ? BigDecimal.ZERO : given == null ? c.employmentIncome() : given;
            exemptionDeducted = salary.min(
                    PayDeductionsModel.prorated(PayDeductionsModel.yearsBasicExemption(c), maximumMonths(c)));
        }
        // Convention (the law leaves it open: CPP Regulations s. 5(2), (3) deduct the base and first additional
        // contributions as one amount, T4 box 16): the salary on which each was made is box 16 divided by the two
        // rates together, one division, as Schedule 8 Part 5's line 20 (docs/model/conventions.md).
        BigDecimal onBaseAndFirst = box16.divide(
                PayDeductionsModel.baseRate(c).add(PayDeductionsModel.firstAdditionalRate(c)), MathContext.DECIMAL128);
        return new Employment(
                salary,
                exemptionDeducted,
                onBaseAndFirst,
                onBaseAndFirst,
                second.divide(PayDeductionsModel.secondAdditionalRate(c), MathContext.DECIMAL128));
    }

    /**
     * s. 13(1): the months of the year whose share of the self-employed earnings is contributory. An election to
     * exclude them, or a CPT30 (s. 12(1.1)(g)), made before the year and not revoked leaves none (s. 13(2)(a), (b)); one
     * revoked before the year has no effect in it. In the year an election is made, despite (a): CPT30's, (d), the
     * months "before the election is made", the month it's made in not before it; Schedule 8 line 50372's, (b), those
     * before the first day of its month (deemed made then, (1.1)(e)); each less every month a disability excludes. In
     * the year one is revoked, CPT30's, (e), the months after its month; line 50374's, (c), those from its month on
     * (deemed revoked on its first day); each less the months after 70 is reached, the birthday's month (s. 2(2)
     * excepting (1)(c), (e)). Otherwise (a): the months after 18 is reached and before 70 is, s. 2(2) deeming each
     * reached at the beginning of the month after the birthday's, so from the month after the 18th birthday's to the
     * 70th birthday's, less those a disability excludes (s. 13(2)(a)); a death prorates nothing ((a) doesn't name it).
     * Reading: "the number of months ... before" an election and "after" a revocation count the whole months on that
     * side of the day it is made, or deemed made, on.
     */
    static int earningsMonths(PersonalTaxCase c) {
        int year = c.year();
        YearMonth made = inEffect(c);
        YearMonth revoked = c.cppElectionRevoked();
        boolean employed = c.employmentIncome().signum() > 0;
        if (made != null && revoked != null && revoked.getYear() == year) {
            int after = employed ? 12 - revoked.getMonthValue() : 13 - revoked.getMonthValue();
            return Math.max(0, after - afterSeventy(c));
        }
        if (made != null && made.getYear() == year) {
            return Math.max(0, made.getMonthValue() - 1 - c.disabledMonths().size());
        }
        if (made != null) {
            return 0;
        }
        return monthsByAge(c, null);
    }

    /**
     * s. 17, 17.1 and 19's months, which prorate the maximums and the basic exemption: in the year an election is made
     * (b), the months before it is made or deemed made, less those a disability excludes; in the year one is revoked
     * (c), the months after it is revoked or deemed revoked, less those after 70 is reached or after death, whichever is
     * earlier; otherwise (a), the months after 18 is reached and before 70 is, to the month of death, less those a
     * disability excludes. A year after an election made before it has no such paragraph: all twelve.
     */
    static int maximumMonths(PersonalTaxCase c) {
        int year = c.year();
        YearMonth made = inEffect(c);
        YearMonth revoked = c.cppElectionRevoked();
        boolean employed = c.employmentIncome().signum() > 0;
        if (made != null && revoked != null && revoked.getYear() == year) {
            int after = employed ? 12 - revoked.getMonthValue() : 13 - revoked.getMonthValue();
            return Math.max(0, after - afterSeventyOrDeath(c));
        }
        if (made != null && made.getYear() == year) {
            return Math.max(0, made.getMonthValue() - 1 - c.disabledMonths().size());
        }
        if (made != null) {
            return 12;
        }
        return monthsByAge(c, c.dateOfDeath());
    }

    /** The election, where one made in or before the year has effect in it (none revoked before the year). */
    private static @Nullable YearMonth inEffect(PersonalTaxCase c) {
        YearMonth made = c.cppElectedToStop();
        YearMonth revoked = c.cppElectionRevoked();
        if (made == null || made.getYear() > c.year() || (revoked != null && revoked.getYear() < c.year())) {
            return null;
        }
        return made;
    }

    /**
     * s. 13(1)(a), 17(a): from the month after the 18th birthday's to the 70th birthday's, to {@code death}'s month
     * where one is given, less the months a disability excludes. The birthday's month is asked only in the years of
     * 18 and 70.
     */
    private static int monthsByAge(PersonalTaxCase c, @Nullable LocalDate death) {
        int age = ageInTheYear(c);
        int first = age < 18 ? 13 : age == 18 ? birthMonth(c) + 1 : 1;
        int last = age > 70 ? 0 : age == 70 ? birthMonth(c) : 12;
        if (death != null && death.getYear() == c.year()) {
            last = Math.min(last, death.getMonthValue());
        }
        int months = 0;
        for (int m = first; m <= last; m++) {
            if (!c.disabledMonths().contains(m)) {
                months++;
            }
        }
        return months;
    }

    /**
     * s. 19, despite (a) to (c) in the year a retirement pension becomes payable ((d)): the exemption of the months
     * before it less those a disability excludes, increased where {@code aggregate}, the contributory salary and
     * self-employed earnings together, is more than the YMPE so prorated, by the lesser of (i) the exemption of the
     * months it's payable for past the greater of (I) the months an election has effect for (CPT30's from the month
     * after it's made, s. 12(1.1)(b); line 50372's from its month, s. 13(1.1)(e)) and (II) those after 70 is reached or
     * after death, and (ii) that excess. Otherwise (a) to (c)'s months of the Year's Basic Exemption.
     */
    private static BigDecimal basicExemption(PersonalTaxCase c, int maximumMonths, BigDecimal aggregate) {
        BigDecimal yearsExemption = PayDeductionsModel.yearsBasicExemption(c);
        YearMonth first = PayDeductionsModel.pensionFirstPaidIn(c);
        if (first == null) {
            return PayDeductionsModel.prorated(yearsExemption, maximumMonths);
        }
        int before = Math.max(0, first.getMonthValue() - 1 - c.disabledMonths().size());
        BigDecimal exemption = PayDeductionsModel.prorated(yearsExemption, before);
        BigDecimal ympeBefore = PayDeductionsModel.prorated(PayDeductionsModel.ympe(c), before);
        if (aggregate.compareTo(ympeBefore) <= 0) {
            return exemption;
        }
        LocalDate death = c.dateOfDeath();
        int last = death != null && death.getYear() == c.year() ? death.getMonthValue() : 12;
        int payable = Math.max(0, last - first.getMonthValue() + 1);
        YearMonth made = inEffect(c);
        int elected = 0;
        if (made != null && made.getYear() == c.year()) {
            elected = c.employmentIncome().signum() > 0 ? 12 - made.getMonthValue() : 13 - made.getMonthValue();
        }
        int increasing = Math.max(0, payable - Math.max(elected, afterSeventyOrDeath(c)));
        return exemption.add(
                PayDeductionsModel.prorated(yearsExemption, increasing).min(aggregate.subtract(ympeBefore)));
    }

    /** The months after 70 is reached, the birthday's month the last before (s. 2(2) excepting s. 13(1)(c), (e)). */
    private static int afterSeventy(PersonalTaxCase c) {
        int age = ageInTheYear(c);
        return age > 70 ? 12 : age == 70 ? 12 - birthMonth(c) : 0;
    }

    /** s. 17(c), 17.1(c), 19(c): the months after 70 is reached or after death, whichever is earlier. */
    private static int afterSeventyOrDeath(PersonalTaxCase c) {
        LocalDate death = c.dateOfDeath();
        int afterDeath = death != null && death.getYear() == c.year() ? 12 - death.getMonthValue() : 0;
        return Math.max(afterSeventy(c), afterDeath);
    }

    /** The age reached in the year, by the birth date where it's given. */
    private static int ageInTheYear(PersonalTaxCase c) {
        LocalDate birth = c.birthDate();
        return birth == null ? c.age() : c.year() - birth.getYear();
    }

    private static int birthMonth(PersonalTaxCase c) {
        LocalDate birth = c.birthDate();
        if (birth == null) {
            throw new IllegalStateException("the year of 18 or 70 with self-employed earnings and no birth date: " + c);
        }
        return birth.getMonthValue();
    }

    /**
     * CPP Act s. 33(1): the contributions are paid with the tax's instalments where the person is required by s. 156
     * of the ITA to pay instalments of the tax for the year (s. 156.1(2) reading the tax alone) and they are more than
     * $40; else all with the balance.
     */
    public static boolean byInstalments(BigDecimal payable, boolean instalmentsRequired) {
        return instalmentsRequired
                && payable.compareTo(PersonalReferenceData.payments().selfEmployedContributionsThreshold()) > 0;
    }

    /**
     * What each of s. 33(3)'s ways asks of the contributions on an instalment day, as the tax's: (a)(i) a quarter of
     * the year's, as the return estimates them; (a)(ii) a quarter of the preceding year's; (b) a quarter of the second
     * preceding year's in March and June, half of what the preceding year's exceeds half of it by in September and
     * December, rounded once after halving; and what the Minister's notices state (s. 34(4)(d)), read as (b)'s, the
     * notices' no-calculation option worked on the contributions of the two preceding years. Each to the cent.
     */
    public record Instalment(
            BigDecimal currentYear, BigDecimal priorYear, BigDecimal noCalculation, BigDecimal reminders) {

        public static final Instalment NONE =
                new Instalment(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    /** {@link Instalment} on the {@code quarter}'s day (0 for March 15); none where not {@link #byInstalments}. */
    public static Instalment instalment(
            PersonalTaxCase c, BigDecimal payable, boolean instalmentsRequired, int quarter) {
        if (!byInstalments(payable, instalmentsRequired)) {
            return Instalment.NONE;
        }
        BigDecimal last = c.selfEmployedContributionsLastYear();
        BigDecimal secondLast = c.selfEmployedContributionsYearBefore();
        BigDecimal noCalculation = quarter < 2
                ? quarterOf(secondLast)
                : PersonalTaxModel.line(last.subtract(secondLast.multiply(HALF))
                        .max(BigDecimal.ZERO)
                        .multiply(HALF));
        return new Instalment(quarterOf(payable), quarterOf(last), noCalculation, noCalculation);
    }

    private static BigDecimal quarterOf(BigDecimal amount) {
        return PersonalTaxModel.line(amount.divide(FOUR, MathContext.DECIMAL128));
    }
}
