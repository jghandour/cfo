package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The employee's CPP contributions and EI premiums on the year's pay as one employer's, where the request gives none
 * (its {@code payDeductions} left out): T1 lines 30800 (the base contribution, ITA s. 118.7 B(b)), 22215 (the first and
 * second additional, s. 60(e.1)) and 31200 (the premium, s. 118.7 B(a)), worked from the CPP Act and the EI Act.
 *
 * <p>Sources: the CPP Act as stored (src/test/resources/law/cpp-act-2026-11-29.txt): s. 2(2) (an age reached at the
 * beginning of the next month), s. 8(1), (1.1) and (1.2), s. 12(1)(a) to (d), (1.1)(b), s. 17(a), (b), 17.1(a), (b),
 * 17(c), 17.1(c), 18(1)(c), (2), (3), 18.1(1)(b), (2), 19(a) to (d), 20(2), 62(2), 68; form CPT30 (an election to
 * stop contributing, Part C, and its revocation, Part D, made from the day after the 65th birthday to the day before
 * the 70th; the Interpretation Act s. 30); the EI Act (law/ei-act-2026-10-19.txt) s. 4(3), (4) and s. 67. The rates and the 2026 amounts as T4127, 122nd edition, January 2026 (forms/t4127-2026-01.txt, Tables 8.3 to 8.7); EI's maximum
 * insurable earnings before rounding (2026 $68,951.06, 2027 $70,898.49) and 2027's published maximum and rate ($70,800,
 * 1.64%) from the Office of the Chief Actuary's 2027 Actuarial Report on the Employment Insurance Premium Rate, Table 23,
 * and CRA's "EI premium rates and maximums", as the payroll model reads them (read 2026-11-01, not stored).
 *
 * <p>Conventions, not law (the request's, docs/model/personal-tax.md): past the last published year the wage measure
 * of s. 18(1)(c) and the average weekly earnings of EI s. 4(3) grow at the request's inflation rate for the year, and
 * EI's premium rate is the last published (s. 66 sets each year's). Rounding, which the Acts leave open: as the
 * return's T1 Schedule 8 (forms/t1-schedule-8-2025.txt) writes it, a part year's maximums and basic exemption copied
 * to the cent from Part 2's monthly proration table, and each contribution (lines 11, 12 and 22) and the premium to
 * the cent, half up.
 */
public final class PayDeductionsModel {

    private static final BigDecimal TWELVE = new BigDecimal("12");

    /** The request's fields a part year or an election is refused on (its CppMonthsKnown and CppElectedAtAge). */
    public static final String PENSIONABLE_EARNINGS = "pensionableEarnings";

    public static final String PENSIONABLE_MONTHS = "pensionableMonths";

    public static final String CPP_ELECTED_TO_STOP = "cppElectedToStop";

    public static final String CPP_ELECTION_REVOKED = "cppElectionRevoked";

    public static final String BIRTH_DATE = "birthDate";

    public static final String CPP_RETIREMENT_PENSION_FIRST_PAYMENT = "cppRetirementPensionFirstPayment";

    private PayDeductionsModel() {}

    /**
     * The case with its contributions and premium worked from its pay, where it leaves them to be worked; {@code death}
     * the day it dies in the year, if it does (a couple's member's is the couple's).
     */
    public static PersonalTaxCase applied(PersonalTaxCase c, @Nullable LocalDate death) {
        if (!c.t4Slips().isEmpty()) {
            return appliedFromT4Slips(c, death);
        }
        if (!c.payDeductionsWorked() || !refusals(c, death).isEmpty()) {
            return c;
        }
        BigDecimal insurable = c.eiExempt() ? BigDecimal.ZERO : c.employmentIncome();
        BigDecimal premium =
                PersonalTaxModel.line(insurable.min(maximumInsurableEarnings(c)).multiply(eiRate(c)));
        if (stoppedBefore(c)) {
            // s. 12(1)(c), (1.1)(b): an election made in an earlier year has effect all of this one.
            return c.toBuilder()
                    .baseCppContributions(BigDecimal.ZERO)
                    .enhancedCppContributions(BigDecimal.ZERO)
                    .eiPremiums(premium)
                    .build();
        }
        Worked worked = worked(c, death);
        return c.toBuilder()
                .baseCppContributions(worked.base())
                .enhancedCppContributions(worked.first().add(worked.second()))
                .eiPremiums(premium)
                .build();
    }

    /** Schedule 8 Part 3 (CPP Act s. 38(1)) and T2204 (EI Act s. 96) on the request's T4 slips. */
    private static PersonalTaxCase appliedFromT4Slips(PersonalTaxCase c, @Nullable LocalDate death) {
        BigDecimal totalPensionable = BigDecimal.ZERO;
        BigDecimal totalInsurable = BigDecimal.ZERO;
        BigDecimal box16 = BigDecimal.ZERO;
        BigDecimal box16A = BigDecimal.ZERO;
        BigDecimal box18 = BigDecimal.ZERO;
        for (var slip : c.t4Slips()) {
            totalPensionable = totalPensionable.add(slip.pensionableEarnings());
            totalInsurable = totalInsurable.add(slip.insurableEarnings());
            box16 = box16.add(slip.cpp());
            box16A = box16A.add(slip.secondAdditionalCpp());
            box18 = box18.add(slip.eiPremiums());
        }
        int months = coveredMonths(
                c.year(),
                Objects.requireNonNull(c.birthDate()),
                death,
                c.disabledMonths(),
                c.cppElectedToStop(),
                c.cppElectionRevoked());
        BigDecimal ympe = ympe(c);
        BigDecimal yampe = yampe(c);
        BigDecimal mpe = prorated(ympe, months);
        BigDecimal ampe = prorated(yampe, months);
        YearMonth pension = pensionFirstPaidIn(c);
        BigDecimal exemption = pension == null
                ? prorated(yearsBasicExemption(c), months)
                : pensionYearExemption(
                        c, Objects.requireNonNull(c.birthDate()), death, totalPensionable, ympe, pension);
        BigDecimal line2 = ampe.min(totalPensionable);
        BigDecimal line4 = line2.subtract(mpe).max(BigDecimal.ZERO);
        BigDecimal line7 = line2.subtract(line4).subtract(exemption).max(BigDecimal.ZERO);
        BigDecimal baseShare = PersonalReferenceData.cpp(c.year()).actualBaseContributionShare();
        BigDecimal line9 = PersonalTaxModel.line(box16.multiply(baseShare));
        BigDecimal line10 = box16.subtract(line9);
        BigDecimal line11 = PersonalTaxModel.line(line7.multiply(baseRate(c)));
        BigDecimal line12 = PersonalTaxModel.line(line7.multiply(firstAdditionalRate(c)));
        BigDecimal line21 = box16A;
        BigDecimal line22 = PersonalTaxModel.line(line4.multiply(secondAdditionalRate(c)));
        BigDecimal line16 = line9.subtract(line11);
        BigDecimal line19 = line10.subtract(line12);
        BigDecimal line20 = line16.add(line19);
        BigDecimal line23 = line21.subtract(line22);
        BigDecimal line24 = line20.add(line23);
        BigDecimal baseCpp;
        BigDecimal enhancedCpp;
        BigDecimal cppOverpayment;
        if (line24.signum() > 0) {
            baseCpp = line11;
            enhancedCpp = line12.add(line22);
            cppOverpayment = line24;
        } else {
            BigDecimal line35 = BigDecimal.ZERO;
            if (line16.signum() >= 0) {
                baseCpp = line11;
            } else {
                BigDecimal line31 = line16.negate();
                BigDecimal line32 = line19.signum() > 0 ? line19.min(line31) : BigDecimal.ZERO;
                BigDecimal line33 = line31.subtract(line32);
                line35 = line23.signum() > 0 && line33.signum() > 0 ? line23.min(line33) : BigDecimal.ZERO;
                baseCpp = line9.add(line32).add(line35);
            }
            BigDecimal line43;
            if (line19.signum() >= 0) {
                line43 = line12;
            } else {
                BigDecimal line38 = line19.negate();
                BigDecimal line39 = line16.signum() > 0 ? line16.min(line38) : BigDecimal.ZERO;
                BigDecimal line40 = line38.subtract(line39);
                BigDecimal line42 = line23.signum() > 0 && line40.signum() > 0
                        ? line40.min(line23.subtract(line35))
                        : BigDecimal.ZERO;
                line43 = line10.add(line39).add(line42);
            }
            BigDecimal line47;
            if (line23.signum() >= 0) {
                line47 = line22;
            } else {
                BigDecimal line45 = line23.negate();
                BigDecimal line46 = line20.signum() > 0 ? line20.min(line45) : BigDecimal.ZERO;
                line47 = line21.add(line46);
            }
            enhancedCpp = line43.add(line47);
            cppOverpayment = BigDecimal.ZERO;
        }
        var ei = PersonalReferenceData.ei(c.year());
        BigDecimal maxInsurable = maximumInsurableEarnings(c);
        BigDecimal requiredEi =
                PersonalTaxModel.line(totalInsurable.min(maxInsurable).multiply(ei.employeeRate()));
        BigDecimal eiOverpayment;
        if (totalInsurable.compareTo(ei.premiumsRefundedEarnings()) <= 0) {
            eiOverpayment = box18;
        } else {
            BigDecimal over = box18.subtract(requiredEi).max(BigDecimal.ZERO);
            BigDecimal lowEarningsRefund = ei.premiumsRefundedEarnings().subtract(totalInsurable.subtract(box18));
            eiOverpayment =
                    lowEarningsRefund.compareTo(ei.overpaymentRefundedOver()) > 0 ? over.max(lowEarningsRefund) : over;
        }
        BigDecimal eiPremiums = box18.subtract(eiOverpayment).min(requiredEi).max(BigDecimal.ZERO);
        return c.toBuilder()
                .baseCppContributions(baseCpp)
                .enhancedCppContributions(enhancedCpp)
                .eiPremiums(eiPremiums)
                .cppOverpayment(cppOverpayment)
                .eiOverpayment(eiOverpayment)
                .build();
    }

    /**
     * The employee's contributions on the year's pay as one employer's (s. 8(1), (1.1), (1.2)), each to the cent, with
     * the contributory salary they're on and the basic exemption the employer applied to it (the lesser of the two).
     */
    public record Worked(
            BigDecimal base, BigDecimal first, BigDecimal second, BigDecimal salary, BigDecimal exemptionDeducted) {

        static final Worked NONE =
                new Worked(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    /**
     * {@link #applied}'s contributions apart; none where an election made before the year has effect all of it, or
     * the case is refused.
     */
    public static Worked worked(PersonalTaxCase c, @Nullable LocalDate death) {
        if (!refusals(c, death).isEmpty() || stoppedBefore(c)) {
            return Worked.NONE;
        }
        boolean partYear = partYear(c, death);
        BigDecimal earnings = cppEarnings(c, partYear);
        int months = months(c, partYear, death);
        BigDecimal ympe = ympe(c);
        BigDecimal yampe = yampe(c);
        // s. 17(a), (b), 17.1(a), (b), 19(a), (b): the proportion the months covered are of 12, as Schedule 8 Part 2
        // writes it.
        BigDecimal mpe = prorated(ympe, months);
        BigDecimal ampe = prorated(yampe, months);
        YearMonth pension = pensionFirstPaidIn(c);
        BigDecimal exemption = pension == null
                ? prorated(yearsBasicExemption(c), months)
                : pensionYearExemption(c, Objects.requireNonNull(c.birthDate()), death, earnings, ympe, pension);
        // s. 8(1)(a), (b) and (1.1): the salary less the basic exemption, no more than the maximum contributory
        // earnings (Schedule 8 lines 11 and 12).
        BigDecimal contributory = earnings.min(mpe).subtract(exemption).max(BigDecimal.ZERO);
        BigDecimal base = PersonalTaxModel.line(baseRate(c).multiply(contributory));
        BigDecimal first = PersonalTaxModel.line(firstAdditionalRate(c).multiply(contributory));
        // s. 8(1.2)(a): the salary up to the additional maximum, past the maximum pensionable earnings (line 22).
        BigDecimal second = PersonalTaxModel.line(secondAdditionalRate(c)
                .multiply(earnings.min(ampe).subtract(mpe).max(BigDecimal.ZERO)));
        return new Worked(base, first, second, earnings, earnings.min(exemption));
    }

    /** The employee's contribution rate for the year (Schedule 1). */
    static BigDecimal baseRate(PersonalTaxCase c) {
        return PersonalReferenceData.cpp(c.year()).employeeBaseRate();
    }

    static BigDecimal firstAdditionalRate(PersonalTaxCase c) {
        return PersonalReferenceData.cpp(c.year()).employeeFirstAdditionalRate();
    }

    static BigDecimal secondAdditionalRate(PersonalTaxCase c) {
        return PersonalReferenceData.cpp(c.year()).employeeSecondAdditionalRate();
    }

    static BigDecimal yearsBasicExemption(PersonalTaxCase c) {
        return PersonalReferenceData.cpp(c.year()).basicExemption();
    }

    /** s. 18.1(1)(b), (2): yampeFactor times the YMPE, down to $100. */
    static BigDecimal yampe(PersonalTaxCase c) {
        return belowHundred(PersonalReferenceData.cpp(c.year()).yampeFactor().multiply(ympe(c)));
    }

    /**
     * Whether CPP covers only some of the year's months: the year of the 18th or 70th birthday (the age on December 31),
     * of death or with months a disability excludes (s. 17(a)), or the year an election to stop contributing is made or
     * revoked in (s. 17(b), (c)), where the request gives the pay of the months covered and the months or a birth date.
     */
    public static boolean partYear(PersonalTaxCase c, @Nullable LocalDate death) {
        return death != null
                || c.age() == 18
                || c.age() == 70
                || !c.disabledMonths().isEmpty()
                || electedIn(c) != null
                || revokedIn(c) != null;
    }

    /**
     * What a request working the pay deductions is refused for: an election to stop contributing made after the year
     * or outside the months CPT30 takes it in ({@link #electedOutsideTheAges}), or before the retirement pension it
     * needs is first paid for (s. 12(1)(c)(i)); a revocation of none, of one made in its own year or later (s.
     * 12(1.1)(e)), after the year or outside those months; with pay, the birth date in the year a retirement pension is
     * first paid for (s. 19(d)(i)(B)(II) reads the months after 70 is reached); a first payment, with a birth date,
     * before the month 60 is reached in ({@link #beforeTheEarliestAge}); in a part year with pay, the pay of the
     * months covered not given, or their months with no birth date to find them by. An election in effect all year
     * leaves nothing to give.
     */
    public static List<String> refusals(PersonalTaxCase c, @Nullable LocalDate death) {
        var refused = new ArrayList<String>();
        YearMonth made = c.cppElectedToStop();
        YearMonth pension = c.cppRetirementPensionFirstPayment();
        if (made != null && (outsideItsMonths(c, made) || (pension != null && made.isBefore(pension)))) {
            refused.add(CPP_ELECTED_TO_STOP);
        }
        YearMonth revoked = c.cppElectionRevoked();
        if (revoked != null && (made == null || revoked.getYear() <= made.getYear() || outsideItsMonths(c, revoked))) {
            refused.add(CPP_ELECTION_REVOKED);
        }
        if (pension != null && beforeTheEarliestAge(c, pension)) {
            refused.add(CPP_RETIREMENT_PENSION_FIRST_PAYMENT);
        }
        boolean withPay = c.payDeductionsWorked() && c.employmentIncome().signum() > 0;
        if (withPay && pensionFirstPaidIn(c) != null && c.birthDate() == null) {
            refused.add(BIRTH_DATE);
        }
        if (withPay && !stoppedBefore(c) && partYear(c, death)) {
            if (c.pensionableEarnings() == null) {
                refused.add(PENSIONABLE_EARNINGS);
            }
            if (c.pensionableMonths() == null && c.birthDate() == null) {
                refused.add(PENSIONABLE_MONTHS);
            }
        }
        return refused;
    }

    /**
     * An election or revocation outside the months its form takes it in: in a year with self-employed earnings and no
     * income from pensionable employment, the election to exclude self-employed earnings (Schedule 8 line 50372 or
     * 50374, CPP Act s. 13(1)(b), (c), (1.1)(f)), {@link #outsideSection13Months}; else CPT30's.
     */
    private static boolean outsideItsMonths(PersonalTaxCase c, YearMonth month) {
        return excludesSelfEmployedEarnings(c, month)
                ? outsideSection13Months(c, month)
                : electedOutsideTheAges(c, month);
    }

    /**
     * Whether a month given in the year is s. 13(1)(b)'s or (c)'s: the year has a business and no income from
     * pensionable employment, so no CPT30 can be made in it (s. 12(1)(c)(ii) excludes income from employment), and (1.1)(f)
     * lets the self-employed election be made.
     */
    static boolean excludesSelfEmployedEarnings(PersonalTaxCase c, YearMonth month) {
        return month.getYear() == c.year()
                && c.employmentIncome().signum() == 0
                && !c.businesses().isEmpty();
    }

    /**
     * s. 13(1.2): the month may not be (a) before the one in which 65 is reached, the month after the birthday's (s.
     * 2(2) not excepting (a)), nor (c) after the one in which 70 is reached, the birthday's own ((c) excepted from s.
     * 2(2)); (b)'s retirement pension is {@link #refusals}'. Without a birth date, the age reached in the year from 65
     * to 70, as CPT30's.
     */
    private static boolean outsideSection13Months(PersonalTaxCase c, YearMonth month) {
        LocalDate birth = c.birthDate();
        if (birth == null) {
            return electedOutsideTheAges(c, month);
        }
        YearMonth from = YearMonth.from(birth.plusYears(65)).plusMonths(1);
        YearMonth to = YearMonth.from(birth.plusYears(70));
        return month.isBefore(from) || month.isAfter(to);
    }

    /**
     * An election made after the year, or outside CPT30's months, the prescribed form's (s. 12(1.1)(a)): from "the day
     * after you turned 65" to the day before the 70th birthday (the form's "under 70", attained at the birthday's
     * beginning, Interpretation Act s. 30: s. 2(2) deems ages only in the Act's provisions), each by its month. Without a
     * birth date, the age reached in the election's year from 65 to 70: no month of it can be shown outside.
     */
    private static boolean electedOutsideTheAges(PersonalTaxCase c, YearMonth made) {
        if (made.getYear() > c.year()) {
            return true;
        }
        LocalDate birth = c.birthDate();
        if (birth == null) {
            int age = c.age() - (c.year() - made.getYear());
            return age < 65 || age > 70;
        }
        YearMonth from = YearMonth.from(birth.plusYears(65).plusDays(1));
        YearMonth to = YearMonth.from(birth.plusYears(70).minusDays(1));
        return made.isBefore(from) || made.isAfter(to);
    }

    /**
     * A retirement pension is payable "commencing with the latest of (a) the month in which the applicant reached sixty
     * years of age" (s. 67(3.1)), the age reached at the beginning of the month after the birthday's (s. 2(2), s. 67 not
     * excepted): a first payment before that month is refused, with a birth date to find it by. None is too late: (b)
     * to (d) only push it later.
     */
    private static boolean beforeTheEarliestAge(PersonalTaxCase c, YearMonth firstPayment) {
        LocalDate birth = c.birthDate();
        return birth != null
                && firstPayment.isBefore(YearMonth.from(birth.plusYears(60)).plusMonths(1));
    }

    /** The month an election to stop contributing is made in, where it is made in the year. */
    private static @Nullable YearMonth electedIn(PersonalTaxCase c) {
        YearMonth made = c.cppElectedToStop();
        return made != null && made.getYear() == c.year() ? made : null;
    }

    /** The month an election made before the year is revoked in, where it is revoked in the year. */
    private static @Nullable YearMonth revokedIn(PersonalTaxCase c) {
        YearMonth revoked = c.cppElectionRevoked();
        return revoked != null && revoked.getYear() == c.year() ? revoked : null;
    }

    /** The month a retirement pension is first paid for, where it is in the year. */
    static @Nullable YearMonth pensionFirstPaidIn(PersonalTaxCase c) {
        YearMonth first = c.cppRetirementPensionFirstPayment();
        return first != null && first.getYear() == c.year() ? first : null;
    }

    /**
     * An election made before the year and not revoked: in effect from the next month (s. 12(1.1)(b)), so all of this
     * one. One revoked before the year has effect in none of it (s. 12(1.1)(c)).
     */
    static boolean stoppedBefore(PersonalTaxCase c) {
        YearMonth made = c.cppElectedToStop();
        return made != null && made.getYear() < c.year() && c.cppElectionRevoked() == null;
    }

    /**
     * s. 19(d), despite (a) to (c), in the year a retirement pension becomes payable, from the beginning of the month
     * {@code first} (s. 62(2)): the basic exemption of the months before it less the months a disability excludes (all
     * the year's, as (b) reads them), increased, where the contributory salary is more than the YMPE so prorated, by
     * the lesser of (i) the basic exemption of the months it's payable for (to the month of death, s. 68) past the
     * greater of (I) the months an election made in the year has effect for and (II) the months after 70 is reached or
     * after death, and (ii) that excess. Reading: a death's months come off through (II) though s. 68 already ends the
     * months payable there, the words' oddity, worked as written. Each part to the cent as Schedule 8's table writes
     * it.
     */
    private static BigDecimal pensionYearExemption(
            PersonalTaxCase c,
            LocalDate birth,
            @Nullable LocalDate death,
            BigDecimal earnings,
            BigDecimal ympe,
            YearMonth first) {
        BigDecimal yearsExemption = yearsBasicExemption(c);
        int before = Math.max(0, first.getMonthValue() - 1 - c.disabledMonths().size());
        BigDecimal exemption = prorated(yearsExemption, before);
        BigDecimal ympeBefore = prorated(ympe, before);
        if (earnings.compareTo(ympeBefore) <= 0) {
            return exemption;
        }
        int last = death != null && death.getYear() == c.year() ? death.getMonthValue() : 12;
        int payable = Math.max(0, last - first.getMonthValue() + 1);
        YearMonth made = electedIn(c);
        int elected = made == null ? 0 : 12 - made.getMonthValue();
        int increasing = Math.max(0, payable - Math.max(elected, afterSeventyOrDeath(c.year(), birth, death)));
        return exemption.add(prorated(yearsExemption, increasing).min(earnings.subtract(ympeBefore)));
    }

    /**
     * The months after 70 is reached or after death, whichever is earlier, as s. 17(c), 17.1(c) and 19(c), (d) read
     * them: s. 2(2) excepts them, so 70 is reached on the birthday, the months after it those after its month.
     */
    static int afterSeventyOrDeath(int year, LocalDate birth, @Nullable LocalDate death) {
        int age = year - birth.getYear();
        int afterSeventy = age > 70 ? 12 : age == 70 ? 12 - birth.getMonthValue() : 0;
        int afterDeath = death != null && death.getYear() == year ? 12 - death.getMonthValue() : 0;
        return Math.max(afterSeventy, afterDeath);
    }

    /** s. 12(1): the contributory salary, the part year's pay in its months, else all of it. */
    private static BigDecimal cppEarnings(PersonalTaxCase c, boolean partYear) {
        if (partYear) {
            BigDecimal given = c.pensionableEarnings();
            if (given == null) {
                throw new IllegalStateException("a part year's pensionable earnings aren't given: " + c);
            }
            return given;
        }
        return c.employmentIncome();
    }

    /**
     * The months CPP covers: as the request gives them, else from the birth date and the death. In any other year, all
     * twelve from 19 to 69 and none outside (s. 12(1)(a), (d)).
     */
    private static int months(PersonalTaxCase c, boolean partYear, @Nullable LocalDate death) {
        if (!partYear) {
            return c.age() > 18 && c.age() < 70 ? 12 : 0;
        }
        Integer given = c.pensionableMonths();
        if (given != null) {
            return given;
        }
        LocalDate birth = c.birthDate();
        if (birth == null) {
            throw new IllegalStateException("a part year's months aren't given: " + c);
        }
        return coveredMonths(c.year(), birth, death, c.disabledMonths(), c.cppElectedToStop(), c.cppElectionRevoked());
    }

    /**
     * The months that prorate the year's maximums and basic exemption. In the year an election to stop is made, s.
     * 17(b), 17.1(b) and 19(b), "despite paragraph (a)": the months before it is made, less the months a disability
     * excludes. Reading: the month it's made in isn't before it (its pay is still contributory, s. 12(1.1)(b)), and the
     * months subtracted are all the year's excluded months, as the words have it. After the year it's made in, none.
     * In the year it's revoked in, s. 17(c), 17.1(c), 19(c), despite (a): the months after the revocation's less those
     * after 70 is reached or after death, whichever is earlier ({@link #afterSeventyOrDeath}), no disabled months
     * subtracted; one revoked before the year, as if not made.
     *
     * <p>Otherwise s. 17(a): the months after the 18th birthday's and before the 70th's are reached, with the month of
     * death, but those a disability excludes (s. 17(a)(i)(B), (ii)(C)). An age is reached at the beginning of the month
     * after the birthday's (s. 2(2)), so the pay of the 18th birthday's month isn't contributory (s. 12(1)(a)) and the
     * 70th's is (s. 12(1)(d)): from the month after the 18th birthday's to the 70th birthday's, to the month of death.
     * Only the months matter, so a February 29 birthday in a common year is February's either way
     * (docs/model/conventions.md).
     */
    public static int coveredMonths(
            int year,
            LocalDate birth,
            @Nullable LocalDate death,
            Set<Integer> disabled,
            @Nullable YearMonth elected,
            @Nullable YearMonth revoked) {
        if (revoked != null && revoked.getYear() == year) {
            return Math.max(0, 12 - revoked.getMonthValue() - afterSeventyOrDeath(year, birth, death));
        }
        if (elected != null && revoked == null && elected.getYear() == year) {
            return Math.max(0, elected.getMonthValue() - 1 - disabled.size());
        }
        if (elected != null && revoked == null && elected.getYear() < year) {
            return 0;
        }
        int age = year - birth.getYear();
        int first = age < 18 ? 13 : age == 18 ? birth.getMonthValue() + 1 : 1;
        int last = age > 70 ? 0 : age == 70 ? birth.getMonthValue() : 12;
        if (death != null && death.getYear() == year) {
            last = Math.min(last, death.getMonthValue());
        }
        int months = 0;
        for (int m = first; m <= last; m++) {
            if (!disabled.contains(m)) {
                months++;
            }
        }
        return months;
    }

    /**
     * s. 18(1)(c), (2), (3): last year's amount before rounding times the wage measure's growth, down to $100, never
     * below last year's.
     */
    static BigDecimal ympe(PersonalTaxCase c) {
        int last = PersonalReferenceData.latestCppYear();
        if (c.year() <= last) {
            return PersonalReferenceData.cpp(c.year()).ympe();
        }
        var latest = PersonalReferenceData.cpp(last);
        BigDecimal unrounded = latest.ympeBeforeRounding();
        BigDecimal ympe = latest.ympe();
        for (int y = last + 1; y <= c.year(); y++) {
            unrounded = unrounded.multiply(BigDecimal.ONE.add(c.wageInflationIn(y)), MathContext.DECIMAL128);
            ympe = ympe.max(belowHundred(unrounded));
        }
        return ympe;
    }

    /** EI Act s. 4(3), (4): from the last published year's amount before rounding, down to $100. */
    private static BigDecimal maximumInsurableEarnings(PersonalTaxCase c) {
        int last = PersonalReferenceData.latestEiYear();
        if (c.year() <= last) {
            return PersonalReferenceData.ei(c.year()).maxInsurableEarnings();
        }
        BigDecimal unrounded = PersonalReferenceData.ei(last).maxInsurableEarningsBeforeRounding();
        for (int y = last + 1; y <= c.year(); y++) {
            unrounded = unrounded.multiply(BigDecimal.ONE.add(c.wageInflationIn(y)), MathContext.DECIMAL128);
        }
        return belowHundred(unrounded);
    }

    private static BigDecimal eiRate(PersonalTaxCase c) {
        return PersonalReferenceData.ei(c.year()).employeeRate();
    }

    /** An amount's share for the months, to the cent (Schedule 8 Part 2's table). */
    static BigDecimal prorated(BigDecimal amount, int months) {
        return PersonalTaxModel.line(
                amount.multiply(BigDecimal.valueOf(months)).divide(TWELVE, MathContext.DECIMAL128));
    }

    static BigDecimal belowHundred(BigDecimal amount) {
        return amount.movePointLeft(2).setScale(0, RoundingMode.FLOOR).movePointRight(2);
    }
}
