package com.jagsits.financial.payroll.specification;

import static com.jagsits.financial.payroll.specification.PayrollLaw.EHT_INSTALMENTS_OVER;
import static com.jagsits.financial.payroll.specification.PayrollLaw.EHT_THRESHOLD;
import static com.jagsits.financial.payroll.specification.PayrollLaw.NEW_EMPLOYER_UNDER;
import static com.jagsits.financial.payroll.specification.PayrollLaw.QUARTERLY_UNDER;
import static com.jagsits.financial.payroll.specification.PayrollLaw.THRESHOLD_1;
import static com.jagsits.financial.payroll.specification.PayrollLaw.THRESHOLD_2;
import static com.jagsits.financial.payroll.specification.PayrollModel.MC;

import com.jagsits.financial.payroll.specification.PayrollModel.Case;
import com.jagsits.financial.payroll.specification.PayrollModel.Context;
import com.jagsits.financial.payroll.specification.PayrollModel.Frequency;
import com.jagsits.financial.payroll.specification.PayrollModel.NonPeriodic;
import com.jagsits.financial.payroll.specification.PayrollModel.Pay;
import com.jagsits.financial.payroll.specification.PayrollModel.Tables;
import com.jagsits.financial.payroll.specification.PayrollModel.YearToDate;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * An employer's year of payroll in Ontario written again from the law: each employee's pays in date order, each
 * deducting what T4127 and the Regulations give with the year to date its earlier pays leave (PayrollModel's pay); each
 * employee's T4 boxes (RC4120); the employer's remittances of the deductions and its own CPP and EI (CPP Act s. 21(1),
 * EI Act s. 82(1), Income Tax Regulations s. 108, CPP Regulations s. 8), by the remitter type the years before give,
 * each dated; and its Employer Health Tax for the year.
 *
 * <p>The law read, as stored in src/test/resources/law (phase 0 of the payroll turn, 2026-11-06): the Income Tax
 * Regulations ss. 100 to 110; the CPP Act ss. 8 to 23 and its Regulations ss. 5, 5.1, 8; the EI Act s. 82 and the
 * Insurable Earnings and Collection of Premiums Regulations; the Interpretation Act ss. 26, 35(1) ("holiday") and the
 * Holidays Act ss. 2, 4; the Employer Health Tax Act ss. 1, 2, 2.1, 2.1.1, 3(1), (2), (4), (4.01), 5(1), (2), (11) and
 * R.R.O. 1990, Reg. 319 ss. 2, 3; Ontario's Legislation Act, 2006 ss. 88, 89(1), (5) and the Employment Standards Act,
 * 2000 s. 1(1) "public holiday" (Family Day); the CPP Regulations s. 8(2) and the Insurable Earnings and Collection of
 * Premiums Regulations s. 4(5); and, in src/test/resources/forms, T4127 (January 2026), T4001 (2025) chapter 8 and Form
 * PD7A's boxes, RC4120 (2025).
 *
 * <p>Facts the law asks that the year's request (PayrollRequest) can't say, each taken here as given: a pay's own that
 * PayrollModel lists (the birth month of an employee given by age, a retirement pension starting in the year but
 * through the CPP months, T4127's K3, LCF and LCP); and the holidays where a remittance is due beyond those the
 * Interpretation Act s. 35(1) names throughout Canada (its (a) and (b): a province's or a municipality's proclaimed
 * days and non-juridical days). Every other fact these provisions ask, the request gives: the pays one by one, arrears,
 * a bonus's pay period's regular pay paid on another day, a pay's pay period's pay day where it's paid on an earlier
 * day, each pay's EI exemption, a pay period's end, the months excluded by disability, a death, the year to date's
 * months and the CPP and EI its bonuses bore, the two years before by month with the other employers and their ties
 * (Reg. 108(1.2), (1.3)), the election, compliance and quarterly remitting, the month an employer became a new one, the
 * associated corporations' monthly withholding, the days it ceased to carry on business and to have its establishment,
 * its eligibility, establishment days, groups and their members, and the remuneration its instalments' rate is read
 * from. Not modelled: registered charities (EHT Act s. 2.1(9) to (11)) and designated members of a partnership (s.
 * 2.1(4.1)).
 */
final class PayrollYearModel {

    private PayrollYearModel() {}

    static final String REGULAR = "REGULAR";
    static final String QUARTERLY = "QUARTERLY";
    static final String THRESHOLD_1_TYPE = "ACCELERATED_THRESHOLD_1";
    static final String THRESHOLD_2_TYPE = "ACCELERATED_THRESHOLD_2";

    /** ITA s. 88(1): "not less than 90% of the issued shares of each class". */
    private static final BigDecimal WOUND_UP_THRESHOLD = new BigDecimal("0.9");

    /** The employer's year. */
    @Builder(toBuilder = true)
    record Employer(
            Year year,
            BigDecimal inflation,
            @Nullable BigDecimal wageInflation,
            List<Employee> employees,
            Remitting remitting,
            HealthTax healthTax) {

        Employer {
            employees = List.copyOf(employees);
        }

        BigDecimal wageGrowth() {
            return wageInflation == null ? inflation : wageInflation;
        }
    }

    /**
     * One employee and the pays the employer made them in the year, from January.
     *
     * @param periodEnd the end of one of the employee's pay periods on the employer's schedule; without one, the first
     *     pay's date (a period ending on its pay day)
     * @param pensionableMonths the months CPP is deducted in, given (T4127's PM); empty, from the age or birth date;
     *     beside a revocation the months the ages or the death give, which it cuts
     * @param cppElectionRevoked the month an election to stop made in an earlier year is revoked in (CPT30 Part D),
     *     each pay's; empty, none revoked in the year
     * @param authorized the year's deductions a tax services office authorizes (T4127's F1)
     * @param yearToDate what the employer paid and deducted in the year before the first pay given; none, nothing
     * @param undated the pays given without their dates ({@link #undatedDates})
     * @param deductionsNotRecovered earlier payments' CPP and EI the employer failed to deduct and hasn't recovered,
     *     each by the date of the payment (CPP Act s. 21(4), EI Act s. 82(6) ask which payments, and when, a fact the
     *     year to date can't give); none given, none
     * @param deathOfItsOwn the death given as the employee's own (PayrollRequest.Employee's dateOfDeath) where pays are
     *     given too, beside each pay's: refused, the request having each pay's for it; with no pays, the death is
     *     always given so, there being no pay to give it
     */
    @Builder(toBuilder = true)
    record Employee(
            Frequency frequency,
            @Nullable LocalDate periodEnd,
            @Nullable Integer age,
            @Nullable LocalDate birthDate,
            @Nullable LocalDate dateOfDeath,
            @Nullable Integer pensionableMonths,
            @Nullable Integer cppElectedToStop,
            @Nullable YearMonth cppElectionRevoked,
            boolean cppStopped,
            Set<Integer> disabledMonths,
            @Nullable BigDecimal federalClaim,
            @Nullable BigDecimal provincialClaim,
            int dependants,
            BigDecimal additionalTax,
            BigDecimal northern,
            PayrollModel.Authorized authorized,
            @Nullable Opening yearToDate,
            boolean undated,
            List<Paid> pays,
            @Nullable List<NotRecovered> deductionsNotRecovered,
            boolean deathOfItsOwn,
            @Nullable Integer payPeriodsInYear) {

        Employee {
            disabledMonths = Set.copyOf(disabledMonths);
            pays = List.copyOf(pays);
            deductionsNotRecovered = deductionsNotRecovered == null ? List.of() : List.copyOf(deductionsNotRecovered);
            authorized = authorized == null ? PayrollModel.Authorized.NONE : authorized;
        }

        List<NotRecovered> notRecovered() {
            return Objects.requireNonNull(deductionsNotRecovered);
        }

        /**
         * Whether the first pay given, by date, is of excluded employment (EI Act s. 5(2)): the year to date's
         * insurable earnings, where it doesn't give them, are then none (PayPeriodRequest.YearToDate's
         * insurableEarnings: "Empty: the remuneration ...; none where the employment isn't insurable", read as the
         * employment's at the first pay); given, they stand whatever it is. With no pays, insurable.
         */
        boolean firstExempt() {
            return pays.stream()
                    .min(Comparator.comparing(Paid::date))
                    .map(Paid::eiExempt)
                    .orElse(false);
        }

        /**
         * Whether the last pay given, by date, is of excluded employment: a lapse's pay of its own after it (its
         * benefit arises then) takes the employment's status at the last pay; with no pays, insurable.
         */
        boolean lastExempt() {
            return pays.stream()
                    .max(Comparator.comparing(Paid::date))
                    .map(Paid::eiExempt)
                    .orElse(false);
        }

        /**
         * The year to date the first pay given starts from: the opening's factors, its remuneration (IYTD) the
         * pensionable earnings where it gives none, as the request's field says; nothing without an opening.
         */
        YearToDate opening() {
            if (yearToDate == null) {
                return YearToDate.NONE.toBuilder().remuneration(BigDecimal.ZERO).build();
            }
            YearToDate f = yearToDate.factors();
            return f.remuneration() != null
                    ? f
                    : f.toBuilder().remuneration(f.pensionable()).build();
        }
    }

    /**
     * An employee's year with the employer before the first pay given, as T4127's factors (IYTD, PIYTD, D, D2, D1, B1,
     * F5BYTD, F4, the most recent I), and RC4120's boxes of it: the income tax deducted (box 22's), the RPP
     * contributions and union dues deducted (boxes 20 and 44's, none when left out) and its insurable earnings (box
     * 24's: left out, its remuneration, as RC4120 has the CRA take box 14 where box 24 is blank; nil for an employee
     * whose employment isn't insurable). What the request can't say of it (a fact the law asks, listed in the class's
     * Javadoc) but {@code byMonth}: the remuneration it was paid in each month (the Employer Health Tax's instalments,
     * s. 3(4)'s S), its total the remuneration; none given, all of it in the first given pay's month.
     */
    @Builder(toBuilder = true)
    record Opening(
            YearToDate factors,
            BigDecimal incomeTax,
            @Nullable BigDecimal insurable,
            @Nullable BigDecimal rpp,
            @Nullable BigDecimal unionDues,
            @Nullable Map<Integer, BigDecimal> byMonth) {}

    /**
     * A pay as PayrollModel's Case has it: its amounts by T4127's names there.
     *
     * @param pensionPlan of {@code rpp} and {@code bonusRpp} (T4127's F and F3), what went to a registered pension plan
     *     or, deductible, to a retirement compensation arrangement: RC4120's box 20 has those alone, not an RRSP's;
     *     left out, none
     * @param authorizedPaysLeft T4127's PR, where the authorized deductions start after the year's first pay
     * @param periodRegular for a bonus paid on its own, its pay period's regular remuneration paid on another day
     *     (PayrollModel.RegularPay); left out, the pay's own
     * @param bonusNonCash of the bonus, the part that's a non-cash benefit (PayrollModel.Case's); left out, none
     * @param notOnPayDay paid on a day that isn't the employee's pay day (CPP Regulations s. 3: "the day on which
     *     remuneration ordinarily is paid"), so none of it is ordinary remuneration: no share of the basic exemption,
     *     s. 5(3)'s rate on all of it
     * @param employerPaid of {@code rpp} (F), the RRSP premiums the employer pays the plan itself (an employer's
     *     contribution to a group RRSP, T4130), in {@code benefits}: a non-cash benefit, F as Reg. 100(3)(c) lets a
     *     premium be (the employer believing it deductible), but nothing taken from the cash paid; left out, none
     * @param bonusEmployerPaid the same of {@code bonusRpp} (F3), in {@code bonusNonCash}; left out, none
     * @param supportNotDeducted of {@code support} (F2), what the employer didn't deduct, its fact; left out, the
     *     rule's ({@link #cash}); likewise {@code unionDuesNotDeducted} of U1, {@code rppNotDeducted} of F less {@code
     *     employerPaid} and {@code bonusRppNotDeducted} of F3 less {@code bonusEmployerPaid}
     * @param cppNotDeducted of the pay's C, what the employer didn't deduct, its fact (PayPeriodRequest's
     *     cppNotDeducted); left out, the rule's ({@link #cash}); likewise {@code secondNotDeducted} of C2 and {@code
     *     eiNotDeducted} of the EI premiums
     * @param payDay the pay day of the pay period this pay is a payment of, where it's paid on an earlier day (CPP
     *     Regulations s. 3: "pay day", "pay period"); left out, its own date ({@link #payPeriodPayDay})
     * @param eiExempt the pay is of employment excluded from insurable employment (EI Act s. 5(2)): no insurable
     *     earnings, no premium (ss. 67, 82(1))
     */
    @Builder(toBuilder = true)
    record Paid(
            LocalDate date,
            BigDecimal grossPay,
            BigDecimal arrears,
            BigDecimal benefits,
            BigDecimal bonus,
            NonPeriodic nonPeriodic,
            BigDecimal rpp,
            BigDecimal bonusRpp,
            @Nullable BigDecimal bonusNonCash,
            @Nullable BigDecimal employerPaid,
            @Nullable BigDecimal bonusEmployerPaid,
            @Nullable BigDecimal pensionPlan,
            BigDecimal support,
            BigDecimal unionDues,
            boolean owedAtDeath,
            @Nullable Integer authorizedPaysLeft,
            PayrollModel.@Nullable RegularPay periodRegular,
            boolean notOnPayDay,
            @Nullable BigDecimal supportNotDeducted,
            @Nullable BigDecimal unionDuesNotDeducted,
            @Nullable BigDecimal rppNotDeducted,
            @Nullable BigDecimal bonusRppNotDeducted,
            @Nullable BigDecimal cppNotDeducted,
            @Nullable BigDecimal secondNotDeducted,
            @Nullable BigDecimal eiNotDeducted,
            @Nullable LocalDate payDay,
            boolean eiExempt) {

        Paid {
            bonusNonCash = bonusNonCash == null ? BigDecimal.ZERO : bonusNonCash;
            employerPaid = employerPaid == null ? BigDecimal.ZERO : employerPaid;
            bonusEmployerPaid = bonusEmployerPaid == null ? BigDecimal.ZERO : bonusEmployerPaid;
            pensionPlan = pensionPlan == null ? BigDecimal.ZERO : pensionPlan;
        }

        /** The bonus as it's paid in cash (its non-cash part within it, where the request refuses more). */
        BigDecimal cashBonus() {
            return bonus.subtract(Objects.requireNonNull(bonusNonCash).min(bonus));
        }

        /** The pay day of the pay period it's a payment of: its payDay, else its own date. */
        LocalDate payPeriodPayDay() {
            return payDay == null ? date : payDay;
        }

        /** The premiums the employer pays the plan itself, the pay's and the bonus's. */
        BigDecimal paidToThePlan() {
            return Objects.requireNonNull(employerPaid).add(Objects.requireNonNull(bonusEmployerPaid));
        }
    }

    /**
     * Reg. 108(1.2)(a)'s aggregate required to be remitted for a year (the group's) and (b)'s months, as a total and
     * its months, and by month for the year's other months: the employer's own and the associated corporations'.
     */
    @Builder(toBuilder = true)
    record PastYear(
            BigDecimal required,
            int months,
            Map<Integer, BigDecimal> remitted,
            Map<Integer, BigDecimal> associated,
            List<OtherEmployer> others) {

        PastYear {
            remitted = remitted == null ? Map.of() : Map.copyOf(remitted);
            associated = associated == null ? Map.of() : Map.copyOf(associated);
            others = others == null ? List.of() : List.copyOf(others);
        }
    }

    /**
     * Another employer given apart, by month, with its ties to the employer.
     *
     * @param associated associated with the employer in its taxation year ending in the second calendar year after
     *     (Reg. 108(1.2))
     * @param acquired the calendar year the employer's taxation year ends in which it acquired the other's business
     *     property (Reg. 108(1.3)(a) or (b)); null when none
     * @param woundUp a winding-up of the other employer in which the employer acquired all or substantially all of its
     *     business property (Reg. 108(1.3)(c), ITA s. 88(1)); null when none
     */
    @Builder(toBuilder = true)
    record OtherEmployer(
            Map<Integer, BigDecimal> remitted,
            boolean associated,
            @Nullable Year acquired,
            @Nullable WoundUp woundUp) {

        OtherEmployer {
            remitted = Map.copyOf(remitted);
        }
    }

    /**
     * A winding-up of another employer from which the employer acquired all or substantially all of its business
     * property (Reg. 108(1.3)(c)): deemed associated where ITA s. 88(1) applies — immediately before the winding-up,
     * the employer owned at least 90% of the issued shares of every class of the subsidiary's capital stock and all
     * remaining shares were owned by persons dealing at arm's length with the employer (s. 251(1)).
     *
     * @param year the calendar year in which the employer's taxation year ends in which it acquired the property
     * @param employerId the employer's id among the shareholders
     * @param shareClasses each issued share class of the subsidiary immediately before the winding-up
     * @param shareholders the shareholdings immediately before the winding-up
     * @param notAtArmsLengthPersons party ids with whom the employer did not deal at arm's length immediately before
     *     the winding-up (s. 251(1))
     */
    @Builder(toBuilder = true)
    record WoundUp(
            Year year,
            String employerId,
            List<WoundUpClass> shareClasses,
            List<WoundUpHolding> shareholders,
            Set<String> notAtArmsLengthPersons) {

        WoundUp {
            shareClasses = shareClasses == null ? List.of() : List.copyOf(shareClasses);
            shareholders = shareholders == null ? List.of() : List.copyOf(shareholders);
            notAtArmsLengthPersons = notAtArmsLengthPersons == null ? Set.of() : Set.copyOf(notAtArmsLengthPersons);
        }
    }

    /** A class of issued shares of the wound-up subsidiary immediately before the winding-up (ITA s. 88(1)). */
    @Builder(toBuilder = true)
    record WoundUpClass(String id, BigDecimal issuedShares) {}

    /** A shareholder's holding of a share class immediately before the winding-up (ITA s. 88(1)). */
    @Builder(toBuilder = true)
    record WoundUpHolding(String holderId, String shareClassId, BigDecimal shares) {}

    /**
     * What Reg. 108 asks of the employer.
     *
     * @param electsPrecedingYear an election under s. 108(1.11), the Minister advised
     * @param compliant throughout the 12 months before each time s. 108(1.12)(b), (c) and (1.4)(b)(ii), (iii) look at,
     *     every remittance made and return filed on time
     * @param remitsQuarterly whether the employer remits quarterly where s. 108(1.12) or (1.13) lets it ("may")
     * @param newEmployerFrom the month of the year from which the employer is a new employer (s. 108(1.4)(a)): the
     *     month it first became an employer, or January if it became one in an earlier year and still is
     * @param associatedMonthly the associated corporations' monthly withholding amounts (s. 108(1.21)), by month
     * @param ceasedBusiness the day the employer ceased to carry on business (s. 108(2)), its last; null when it
     *     carries on
     */
    @Builder(toBuilder = true)
    record Remitting(
            @Nullable PastYear secondBefore,
            @Nullable PastYear firstBefore,
            boolean electsPrecedingYear,
            boolean compliant,
            boolean remitsQuarterly,
            @Nullable Integer newEmployerFrom,
            Map<Integer, BigDecimal> associatedMonthly,
            @Nullable LocalDate ceasedBusiness) {

        Remitting {
            associatedMonthly = Collections.unmodifiableMap(new TreeMap<>(associatedMonthly));
        }
    }

    /**
     * What the Employer Health Tax Act asks of the employer.
     *
     * @param establishmentDays s. 2.1(2)'s B and (7)'s D: the days of the year it has a permanent establishment in
     *     Ontario and is an eligible employer; when null, every day to {@code ceasedEstablishment}, else all of them
     * @param ceasedEstablishment the day it ceased to have a permanent establishment in Ontario, its last; null when it
     *     has one at the year's end
     * @param yearsSubjectToTax the years before in which the employer was subject to the tax, for s. 3(4) R's (a)
     *     and (b); none given (null), none
     * @param estimatedRemuneration (a)'s estimated total for the year; null: the year's own
     * @param priorYearRemuneration (b)'s total Ontario remuneration paid during the immediately preceding year; null:
     *     the year's own
     */
    @Builder(toBuilder = true)
    record HealthTax(
            boolean eligible,
            @Nullable Integer establishmentDays,
            List<Group> groups,
            List<OtherPaid> otherPaid,
            @Nullable LocalDate ceasedEstablishment,
            @Nullable Set<Year> yearsSubjectToTax,
            @Nullable BigDecimal estimatedRemuneration,
            @Nullable BigDecimal priorYearRemuneration) {

        HealthTax {
            groups = List.copyOf(groups);
            otherPaid = List.copyOf(otherPaid);
            yearsSubjectToTax = yearsSubjectToTax == null ? Set.of() : Set.copyOf(yearsSubjectToTax);
        }
    }

    /**
     * Remuneration the employer pays apart from the pays, on the day it's paid: s. 1 "remuneration" is "all payments,
     * benefits and allowances" the Income Tax Act's ss. 5 to 7 include in income "and, without limiting the generality
     * of the foregoing, includes salaries and wages", s. 2(1.2) para. 2 deems a benefit "received or enjoyed" by an
     * employee remuneration paid by the employer, and s. 2(6) includes remuneration received after the employment
     * ended "in respect of the previous employment"; s. 2(2) taxes what's "paid by the employer during the year".
     */
    @Builder(toBuilder = true)
    record OtherPaid(LocalDate paid, BigDecimal amount) {}

    /**
     * A group of associated employers the employer is in for the year (s. 2.1(0.1), (3.1)).
     *
     * @param remuneration the aggregate total Ontario remuneration the group paid in the year, the employer's included
     * @param highestDays the largest D among the members, so the group's threshold is s. 2.1(8.1)'s; all the year's
     *     days when null
     * @param allocated what the group's agreement allocates to the employer (s. 2.1(4.0.2))
     * @param members the group's other members given: each one's remuneration, days with a permanent establishment in
     *     Ontario (null all the year's), eligibility and allocation
     */
    @Builder(toBuilder = true)
    record Group(BigDecimal remuneration, @Nullable Integer highestDays, BigDecimal allocated, List<Member> members) {

        static GroupBuilder builder() {
            return new GroupBuilder().members(List.of());
        }
    }

    /** Another member of an associated group. */
    @Builder(toBuilder = true)
    record Member(BigDecimal remuneration, @Nullable Integer days, boolean eligible, BigDecimal allocated) {}

    /**
     * An earlier payment's employee's CPP (its C and C2 together: s. 21(4)'s "an amount that the employer previously
     * failed to deduct" is the payment's, one amount) and EI premium (s. 82(6)'s "such premium") not deducted and not
     * yet recovered, by the payment's date; {@code death} the employee's date of death, where the employee dies;
     * {@code second} of {@code cpp}, its C2 (the request's secondAdditionalCpp, its cpp the C), none where empty.
     */
    @Builder(toBuilder = true)
    record NotRecovered(
            LocalDate payDate,
            BigDecimal cpp,
            BigDecimal ei,
            @Nullable LocalDate death,
            @Nullable BigDecimal second) {

        NotRecovered(LocalDate payDate, BigDecimal cpp, BigDecimal ei) {
            this(payDate, cpp, ei, null, null);
        }

        /** Of {@code cpp}, the C2. */
        BigDecimal secondCpp() {
            return second == null ? BigDecimal.ZERO : second;
        }

        /** Of {@code cpp}, the C (base and first additional). */
        BigDecimal baseCpp() {
            return cpp.subtract(secondCpp());
        }

        /**
         * The enhanced part of {@code cpp} (ITA s. 60(e.1): the first additional contribution and the second), which
         * Reg. 100(3)(e) takes off the payment that recovers it: its C at the first additional rate's share (T4127's
         * F5) and its C2, at the rates of the year it was payable for (CPP Act s. 8(1): the earlier pay's, where the
         * base rate has changed since).
         */
        BigDecimal enhancedShare() {
            var rates = PayrollModel.cpp(Year.from(payDate));
            return PayrollModel.enhanced(
                    rates.baseRate().add(PayrollLaw.FIRST_ADDITIONAL_RATE), baseCpp(), secondCpp());
        }

        /**
         * The last day a later payment is "within 12 months after the making of the payment": Interpretation Act s.
         * 28, the months counted from the next, the day itself excluded, and the last month's day of the same number
         * included, or that month's last day where it has none (August 31's runs to the next August 31, February 29's
         * to the next February 28): {@link LocalDate#plusMonths}'s day.
         */
        LocalDate twelveMonths() {
            return payDate.plusMonths(12);
        }

        /**
         * The last day the employer may recover it: the 12 months' ({@link #twelveMonths}), or the death's where it
         * comes first. s. 21(4) and s. 82(6) recover only from a payment "made to the employee" (the insured person),
         * and after the death none is: what's owed at the death is paid to the estate (ITA s. 70(2)). So the right is
         * extinguished at the death, the benefit enjoyed then (s. 6(1)(a), s. 6(15)(a): "at any time an obligation ...
         * is settled or extinguished"); an amount of a payment after the death, never recoverable, on that payment's
         * own day.
         */
        LocalDate lastDay() {
            LocalDate twelve = twelveMonths();
            if (death == null || !death.isBefore(twelve)) {
                return twelve;
            }
            return death.isBefore(payDate) ? payDate : death;
        }

        /**
         * Whether a payment on {@code day} may recover it: after the payment (s. 28(b) excludes its day, so a later
         * payment the same day isn't within the months after it) and on or before the last day.
         */
        boolean recoverableOn(LocalDate day) {
            return day.isAfter(payDate) && !day.isAfter(lastDay());
        }
    }

    /**
     * An earlier payment's amount a pay recovers, or one lapsed into its benefit, by the earlier payment's date; a
     * lapsed one with the last day the employer could recover it ({@link NotRecovered#lastDay}).
     */
    record Recovered(
            LocalDate payDate, BigDecimal amount, @Nullable LocalDate lastDay) {

        Recovered(LocalDate payDate, BigDecimal amount) {
            this(payDate, amount, null);
        }
    }

    /**
     * What a pay's cash bore of its deductions ({@link #cash}): the income tax withheld and what wasn't (T + TB less
     * it), the CPP (C, C2) and EI not deducted, the earlier payments' amounts it recovered, one of each Act's at most,
     * and the earlier payments' amounts lapsed into its benefit ({@code lapsed}, their total in its I and PI).
     * {@code ofItsOwn} for a lapse given as a pay of its own, no pay after it in the year; {@code nothingRequired} for
     * one that's the only remuneration the employer gives the employee in the year
     * ({@link #nothingRequired(Pay, BigDecimal)}); {@code refused} for one whose directed deductions given as deducted
     * its cash can't bear, {@code sourcesNotBorne} whose CPP and EI given as deducted it can't bear after the tax (each
     * its own error on the pay, {@link #cash}); {@code overTheLine} the request's fields that state more not deducted
     * than the pay's own line ("cppNotDeducted", "secondAdditionalCppNotDeducted", "eiPremiumsNotDeducted").
     */
    @Builder(toBuilder = true)
    record Cash(
            BigDecimal cash,
            BigDecimal taxWithheld,
            BigDecimal taxNotWithheld,
            BigDecimal cppNotDeducted,
            BigDecimal secondNotDeducted,
            BigDecimal eiNotDeducted,
            BigDecimal rppNotDeducted,
            BigDecimal bonusRppNotDeducted,
            BigDecimal supportNotDeducted,
            BigDecimal unionDuesNotDeducted,
            @Nullable Recovered cppRecovered,
            @Nullable Recovered eiRecovered,
            List<Recovered> lapsed,
            boolean ofItsOwn,
            boolean nothingRequired,
            boolean refused,
            boolean sourcesNotBorne,
            List<String> overTheLine) {

        Cash {
            lapsed = List.copyOf(lapsed);
            overTheLine = overTheLine == null ? List.of() : List.copyOf(overTheLine);
        }

        BigDecimal lapsedTotal() {
            return lapsed.stream().map(Recovered::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal recovered() {
            return (cppRecovered == null ? BigDecimal.ZERO : cppRecovered.amount())
                    .add(eiRecovered == null ? BigDecimal.ZERO : eiRecovered.amount());
        }

        BigDecimal notDeducted() {
            return cppNotDeducted.add(secondNotDeducted).add(eiNotDeducted);
        }
    }

    /**
     * A pay's deductions; {@code remuneration} its gross pay, arrears, taxable benefits (a lapse's included) and bonus;
     * {@code cash} what its cash bore.
     */
    @Builder(toBuilder = true)
    record PayResult(
            LocalDate date,
            Paid paid,
            Pay pay,
            BigDecimal remuneration,
            BigDecimal rpp,
            BigDecimal unionDues,
            @Nullable Cash cash) {

        /** Box 22's: what was withheld. */
        BigDecimal incomeTax() {
            return cash == null ? pay.incomeTax() : cash.taxWithheld();
        }

        /** The EI premium deducted from the pay (box 18's). */
        BigDecimal eiDeducted() {
            return cash == null ? pay.ei() : pay.ei().subtract(cash.eiNotDeducted());
        }

        /**
         * What's remitted for the pay: the tax withheld, its CPP and EI whether deducted or not (CPP Act s. 21(2), EI
         * Act s. 82(4): the employer liable for "the whole amount that should have been deducted and remitted from the
         * time it should have been deducted") and the employer's shares. A recovery is no remittance: it went with the
         * earlier pay.
         */
        BigDecimal remittance() {
            return pay.remittance().subtract(pay.incomeTax()).add(incomeTax());
        }
    }

    /**
     * RC4120's boxes; {@code cppExempt} and {@code eiExempt} box 28's; {@code code40} the "Other information" area's
     * code 40, "Other taxable allowances and benefits ... that you did not include elsewhere on the T4 slip": the
     * earlier payments' amounts lapsed into a benefit (T4130: "use code 40, unless the CRA tells you to use a different
     * code"), and the premiums the employer paid a group RRSP itself (the pay's and the bonus's, a benefit of that
     * kind: RC4120's code 40 has the employer's RRSP contributions). The request's other taxable benefits name no
     * kind, and their codes differ by kind (30 housing, 34 an automobile, 36 a loan, 40 the rest), so code 40 can't
     * say which of them it holds and holds none of them.
     */
    @Builder(toBuilder = true)
    record T4(
            BigDecimal box14,
            BigDecimal box16,
            BigDecimal box16A,
            BigDecimal box18,
            BigDecimal box20,
            BigDecimal box22,
            BigDecimal box24,
            BigDecimal box26,
            BigDecimal box44,
            BigDecimal code40,
            boolean cppExempt,
            boolean eiExempt,
            BigDecimal eiNotDeducted,
            BigDecimal eiHeldNotDeducted) {}

    /**
     * One employee's year.
     *
     * @param periods the pay periods in the year (T4127's P, Reg. 102(1)(c)'s B, CPP Regulations s. 5(6)'s count);
     *     nil in a year with no pays given, which has no schedule (its lapses' pays are none of its periods)
     * @param maximumMonths the months the year's CPP maximums are prorated by (CPP Act ss. 17, 17.1, 19)
     * @param t1 the employee's return on the T4 alone; none in a year with no pays given, whose facts (the age, the
     *     province of residence) no pay gives (design Settled (6))
     * @param notRecovered the amounts still within their 12 months after the year's last pay, for the next year
     * @param refused the pays whose directed deductions given as deducted exceed what their cash leaves, or whose CPP
     *     and EI given as deducted their cash doesn't bear after the tax, by their paths ({@code pays[k]}, k the
     *     request's order), and the fields stating more not deducted than their line ({@code pays[k].cppNotDeducted})
     */
    @Builder(toBuilder = true)
    record EmployeeYear(
            int periods,
            int maximumMonths,
            Tables tables,
            List<PayResult> pays,
            T4 t4,
            PayrollReturnModel.@Nullable Return t1,
            List<NotRecovered> notRecovered,
            List<String> refused) {}

    /**
     * One remittance: Form PD7A's remitting period, its amount paid, gross payroll and number of employees, and when
     * it's due.
     */
    @Builder(toBuilder = true)
    record Remittance(
            String type,
            LocalDate from,
            LocalDate to,
            LocalDate due,
            BigDecimal amount,
            BigDecimal grossPayroll,
            int employees) {

        /** Interpretation Act s. 26: a due day that's a holiday may be paid on the next day that isn't. */
        LocalDate paymentDate() {
            return notAHoliday(due);
        }
    }

    /**
     * The year's tax; {@code dueDate} the day its return is (s. 5(1), (2)), with what's left of the tax (s. 5(11)), and
     * {@code due} the day it may be delivered and paid, past a holiday; {@code instalments} those s. 3 asks, each by
     * its day; {@code refused} the request's fields of an agreement the Act provides for none, the year then not
     * worked.
     */
    @Builder(toBuilder = true)
    record HealthTaxYear(
            BigDecimal remuneration,
            BigDecimal exemption,
            BigDecimal threshold,
            BigDecimal rate,
            BigDecimal tax,
            LocalDate dueDate,
            LocalDate due,
            List<HealthTaxInstalment> instalments,
            List<@Nullable BigDecimal> totalAvailable,
            List<String> refused) {}

    /**
     * s. 3(4)'s P, due on the day the instalment is required to be paid, payable on the next day that isn't an Ontario
     * holiday where that is one (Legislation Act, 2006 s. 89(1)).
     */
    @Builder(toBuilder = true)
    record HealthTaxInstalment(LocalDate due, LocalDate paymentDate, BigDecimal amount) {}

    /**
     * The employer's year.
     *
     * @param type the year's remitter type as s. 108(1), (1.1), (1.11) and (1.12) give it, a new employer's quarterly
     *     months (s. 108(1.13)) aside
     * @param averageMonthlyWithholding this year's own, for the years after (s. 108(1.2)); null with no month to divide
     *     by
     * @param refused the request's fields that say what can't be ({@link #overTheBonus}), refused before the year's
     *     worked (its other figures the model's all the same)
     */
    @Builder(toBuilder = true)
    record PayrollYear(
            List<EmployeeYear> employees,
            String type,
            @Nullable BigDecimal averageMonthlyWithholding,
            List<Remittance> remittances,
            HealthTaxYear healthTax,
            List<String> refused) {}

    /**
     * The year the request is for: its pays', else the remuneration paid apart's, else, with neither, the year the
     * first employee's first earlier amount lapses in (PayrollRequest: a year whose only remuneration is its lapses);
     * the request names no year of its own.
     */
    static Year requestYear(Employer e) {
        if (e.employees().stream().anyMatch(employee -> !employee.pays().isEmpty())
                || !e.healthTax().otherPaid().isEmpty()) {
            return e.year();
        }
        return e.employees().stream()
                .flatMap(employee -> employee.notRecovered().stream())
                .findFirst()
                .map(n -> Year.of(n.twelveMonths().getYear()))
                .orElse(e.year());
    }

    static PayrollYear calculate(Employer given) {
        Employer e = given.toBuilder().year(requestYear(given)).build();
        var employees = new ArrayList<EmployeeYear>();
        for (Employee employee : e.employees()) {
            employees.add(employee(e, employee));
        }
        // A lapse's pay that's the only remuneration has nothing to remit (T4130: "Also, you do not have to remit your
        // share"), so no remitting period of its own.
        var payments = employees.stream().flatMap(y -> remitted(y).stream()).toList();
        String type = type(e.remitting(), e.year());
        List<Remittance> remittances =
                remittances(
                                payments,
                                monthTypes(e, type, payments),
                                e.remitting().ceasedBusiness())
                        .stream()
                        .map(r -> r.toBuilder()
                                .employees(employeesPaid(e, employees, r))
                                .build())
                        .toList();
        BigDecimal remuneration = employees.stream()
                .map(y -> y.t4().box14())
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .add(e.healthTax().otherPaid().stream()
                        .map(OtherPaid::amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
        Tables tables = employees.isEmpty()
                ? PayrollModel.tables(probe(e.year(), e.inflation(), e.wageInflation()))
                : employees.getFirst().tables();
        return PayrollYear.builder()
                .employees(employees)
                .type(type)
                .averageMonthlyWithholding(ownAverage(payments))
                .remittances(remittances)
                .healthTax(healthTax(e, tables, remuneration, paidByMonth(e, employees)))
                .refused(refused(e, employees))
                .build();
    }

    /**
     * The employee's pays the remittances hold: all but a lapse's that's the only remuneration, from which nothing is
     * withheld or remitted (T4130), so no payment Form PD7A counts.
     */
    private static List<PayResult> remitted(EmployeeYear employee) {
        return employee.pays().stream()
                .filter(p -> p.cash() == null || !p.cash().nothingRequired())
                .toList();
    }

    /**
     * Form PD7A's "Number of employees in last pay period" (T4001: the employees paid in each pay group's last pay
     * period of the remitting period, added together): a pay group the employees paid on the same schedule, its last
     * pay period the latest day in the period one of them was paid, the employees paid that day counted.
     */
    static int employeesPaid(Employer e, List<EmployeeYear> employees, Remittance r) {
        var last = new TreeMap<Frequency, LocalDate>();
        for (int i = 0; i < employees.size(); i++) {
            Frequency f = e.employees().get(i).frequency();
            for (PayResult p : remitted(employees.get(i))) {
                if (!p.date().isBefore(r.from()) && !p.date().isAfter(r.to())) {
                    last.merge(f, p.date(), (a, b) -> a.isAfter(b) ? a : b);
                }
            }
        }
        int count = 0;
        for (int i = 0; i < employees.size(); i++) {
            LocalDate day = last.get(e.employees().get(i).frequency());
            if (day != null
                    && remitted(employees.get(i)).stream()
                            .anyMatch(p -> p.date().equals(day))) {
                count++;
            }
        }
        return count;
    }

    /**
     * s. 3(4)'s S for each month: the remuneration each pay and each other payment pays in it, an employee's year to
     * date's in the months it gives, else in the month of their first pay given (Opening).
     */
    static Map<Integer, BigDecimal> paidByMonth(Employer e, List<EmployeeYear> employees) {
        var byMonth = new TreeMap<Integer, BigDecimal>();
        employees.forEach(
                y -> y.pays().forEach(p -> byMonth.merge(p.date().getMonthValue(), p.remuneration(), BigDecimal::add)));
        for (int i = 0; i < employees.size(); i++) {
            var pays = employees.get(i).pays();
            Opening opening = e.employees().get(i).yearToDate();
            if (opening != null && opening.byMonth() != null) {
                opening.byMonth().forEach((month, amount) -> byMonth.merge(month, amount, BigDecimal::add));
            } else if (!pays.isEmpty()) {
                byMonth.merge(
                        pays.getFirst().date().getMonthValue(),
                        Objects.requireNonNull(e.employees().get(i).opening().remuneration()),
                        BigDecimal::add);
            }
        }
        e.healthTax().otherPaid().forEach(o -> byMonth.merge(o.paid().getMonthValue(), o.amount(), BigDecimal::add));
        return byMonth;
    }

    /**
     * The employee's pays in date order, each with the year to date the earlier ones leave and the count of later ones
     * (what Reg. 103(1) and s. 106(1) "may reasonably be expected" read: the pays the request lists after it, at this
     * pay's rate). Each pay
     * first gives the benefit of the amounts whose
     * 12 months ended before its day ({@link #lapsedBefore}), then bears what its cash can ({@link #cash}) and recovers
     * what it can ({@link #recover}); the amounts whose 12 months end after the year's last pay but in the year are
     * each a pay of its own on that last day.
     */
    static EmployeeYear employee(Employer e, Employee given) {
        Employee employee = given.undated() ? dated(e.year(), given) : given;
        Case base = base(e.year(), e.inflation(), e.wageInflation(), employee);
        Tables t = PayrollModel.tables(base);
        Set<Integer> months = PayrollModel.cppMonths(base);
        int maximumMonths = PayrollModel.maximumMonths(base, months);
        int periods = periods(employee, e.year());
        List<Integer> order = IntStream.range(0, employee.pays().size())
                .boxed()
                .sorted(Comparator.comparing(k -> employee.pays().get(k).date()))
                .toList();
        List<Paid> pays = order.stream().map(k -> employee.pays().get(k)).toList();
        var open = new ArrayList<NotRecovered>();
        employee.notRecovered()
                .forEach(n ->
                        open.add(n.toBuilder().death(employee.dateOfDeath()).build()));
        open.sort(Comparator.comparing(NotRecovered::payDate));
        var refused = new ArrayList<String>();
        YearToDate ytd = paidBefore(employee, t);
        var results = new ArrayList<PayResult>();
        var before = new ArrayList<YearToDate>();
        for (int k = 0; k < pays.size(); k++) {
            Paid paid = pays.get(k);
            List<Recovered> lapsed = lapsedBefore(open, paid.date());
            var year = new YearOfPays(
                    t,
                    maximumMonths,
                    periods,
                    laterPays(pays, k, employee, months),
                    laterRate(pays, k, employee),
                    months);
            PayResult result = onePay(
                    employee,
                    base,
                    ytd,
                    paid,
                    lapsed,
                    open,
                    Lapse.NONE,
                    year,
                    soFar(
                            results,
                            before,
                            paid.payPeriodPayDay(),
                            true,
                            employee.undated(),
                            contributory(employee, months)));
            Cash cash = Objects.requireNonNull(result.cash());
            String at = "pays[" + order.get(k) + "]";
            if (cash.refused()) {
                refused.add(at);
            }
            if (cash.sourcesNotBorne()) {
                refused.add(at);
            }
            cash.overTheLine().forEach(field -> refused.add(at + "." + field));
            results.add(result);
            before.add(ytd);
            ytd = after(ytd, base, t, result, months, employee);
        }
        if (!open.isEmpty()) {
            Lapse lapse = pays.isEmpty()
                            && Objects.requireNonNull(employee.opening().remuneration())
                                            .signum()
                                    == 0
                    ? Lapse.ONLY_REMUNERATION
                    : Lapse.OF_ITS_OWN;
            var year = new YearOfPays(
                    t, maximumMonths, periods, Later.NONE, laterRate(pays, pays.size(), employee), months);
            for (LocalDate day = nextLapse(open, e.year()); day != null; day = nextLapse(open, e.year())) {
                LocalDate on = day;
                List<NotRecovered> ending =
                        open.stream().filter(n -> n.lastDay().equals(on)).toList();
                open.removeAll(ending);
                List<Recovered> lapsed = ending.stream()
                        .map(n -> new Recovered(n.payDate(), n.cpp().add(n.ei()), n.lastDay()))
                        .toList();
                PayResult result = ofItsOwn(
                        employee,
                        base,
                        ytd,
                        day,
                        lapsed,
                        open,
                        lapse,
                        year,
                        soFar(results, before, day, false, employee.undated(), contributory(employee, months)));
                results.add(result);
                ytd = after(ytd, base, t, result, months, employee);
            }
        }
        T4 t4 = t4(employee, t, maximumMonths, results);
        return EmployeeYear.builder()
                .periods(pays.isEmpty() ? 0 : periods)
                .maximumMonths(maximumMonths)
                .tables(t)
                .pays(results)
                .t4(t4)
                .t1(
                        pays.isEmpty()
                                ? null
                                : PayrollReturnModel.of(PayrollReturnModel.Facts.builder()
                                        .year(e.year())
                                        .tables(t)
                                        .months(maximumMonths)
                                        .t4(t4)
                                        .registeredPlans(registeredPlans(employee, results))
                                        // ITA s. 60(b): the support paid in the year, the year to date's with it.
                                        .support(sum(results, r -> r.paid().support())
                                                .add(employee.opening().supportPaid()))
                                        .northern(employee.northern())
                                        .authorized(employee.authorized())
                                        .age(base.ageReached())
                                        .inflation(e.inflation())
                                        .build()))
                .notRecovered(List.copyOf(open))
                .refused(refused)
                .build();
    }

    /**
     * The opening year to date with what s. 106(1)'s year reads of it as paid: its regular remuneration as s. 100(3)
     * left it, with FYTD (left out, the request's default: box 20 less F4, at least nil) and box 44's union dues
     * (PayrollModel.regularPaid), and its insurable earnings (given, as given; left out, as for the T4 ({@link #t4}),
     * less the earlier bonuses' non-cash parts, PayrollModel.insurablePaid).
     */
    private static YearToDate paidBefore(Employee employee, Tables t) {
        YearToDate opening = employee.opening();
        Opening given = employee.yearToDate();
        if (given == null) {
            return opening.toBuilder()
                    .regularPaid(BigDecimal.ZERO)
                    .insurable(BigDecimal.ZERO)
                    .build();
        }
        BigDecimal box20 = Objects.requireNonNullElse(given.rpp(), BigDecimal.ZERO);
        BigDecimal plans = opening.registeredPlans() != null
                ? opening.registeredPlans()
                : box20.subtract(opening.bonusesRpp()).max(BigDecimal.ZERO);
        BigDecimal dues = Objects.requireNonNullElse(given.unionDues(), BigDecimal.ZERO);
        BigDecimal insurable = given.insurable() != null
                ? given.insurable()
                : employee.firstExempt() ? BigDecimal.ZERO : PayrollModel.insurablePaid(opening);
        return opening.toBuilder()
                .regularPaid(PayrollModel.regularPaid(opening, t, plans, dues))
                .insurable(insurable)
                .build();
    }

    /**
     * What each pay shares of the year: the tables, the CPP months, the pay periods, the pay periods after it ({@link
     * #laterPays}) and the rate they're expected at where the pay is no period's regular pay ({@link #laterRate}).
     */
    private record YearOfPays(
            Tables tables,
            int maximumMonths,
            int periods,
            Later later,
            PayrollModel.LaterRate laterRate,
            Set<Integer> months) {}

    /**
     * The first day in {@code year} an open amount's right to recover ends, or null where none ends in it (each then
     * carried to the next year). Taken again after each lapse's pay, so an amount that pay leaves not deducted lapses
     * in turn where its own last day is in the year (a death later in it).
     */
    private static @Nullable LocalDate nextLapse(List<NotRecovered> open, Year year) {
        return open.stream()
                .map(NotRecovered::lastDay)
                .filter(d -> d.getYear() == year.getValue())
                .min(Comparator.naturalOrder())
                .orElse(null);
    }

    /**
     * A lapse's pay of its own on {@code day}. Where the right to recover what it leaves not deducted ends that same
     * day (on or after the employee's death: s. 21(4) and s. 82(6) recover only from a payment "made to the employee"),
     * the employer bears it then, a benefit at the death too (ITA s. 6(1)(a), s. 6(15)(a)) and, received in the
     * contributory period, pensionable in turn (CPP Act s. 12(1)): still one pay, its benefit the least fixed point B =
     * lapsed + its own not-deducted amount on B, to the cent. From the lapsed amounts each round adds at most 5.95% of
     * the last round's increase, rounded, and the amount is non-decreasing in B and bounded by the year's maximum, so
     * the cents end it in finitely many rounds; its own amount is listed among its benefits on its own day and not
     * carried.
     */
    private static PayResult ofItsOwn(
            Employee employee,
            Case base,
            YearToDate ytd,
            LocalDate day,
            List<Recovered> lapsed,
            List<NotRecovered> open,
            Lapse lapse,
            YearOfPays y,
            SoFar soFar) {
        Paid paid = ofItsOwn(day, employee);
        BigDecimal own = BigDecimal.ZERO;
        while (true) {
            var carried = new ArrayList<>(open);
            var benefits = new ArrayList<>(lapsed);
            if (own.signum() > 0) {
                benefits.add(new Recovered(day, own, day));
            }
            PayResult result = onePay(employee, base, ytd, paid, benefits, carried, lapse, y, soFar);
            // Every amount ending this day was taken off before, so one ending on it now is this pay's own.
            BigDecimal next = carried.isEmpty() || !carried.getLast().lastDay().equals(day)
                    ? BigDecimal.ZERO
                    : carried.getLast().cpp().add(carried.getLast().ei());
            if (next.compareTo(own) == 0) {
                if (next.signum() > 0) {
                    carried.removeLast();
                }
                open.clear();
                open.addAll(carried);
                return result;
            }
            own = next;
        }
    }

    /**
     * What a pay's period has paid before it, the period whose pay day is {@code day} (CPP Regulations s. 5(2): one A,
     * "the qualifying payment of remuneration for the pay period", and one B a period; s. 3: the pay period is "the
     * usual period for which an employee is paid on a pay day", so a payment of it paid on an earlier day,
     * {@link Paid#payDay}, is one of its payments, in the order paid): {@code payDay}, whether the day is a pay day,
     * which a pay given is ({@code given}; one given as not on a pay day, {@link Paid#notOnPayDay}, is that alone) and
     * a lapse's pay of its own is where a pay given that day is (else s. 3: its remuneration isn't "paid ... on a pay
     * day", so s. 5(3), no exemption); {@code earlier}, the period's ordinary remuneration the day's earlier payments
     * on a pay day paid (their gross pay and taxable benefits). Of each, what {@link PayrollModel#pay} takes as its own
     * A: s. 3's ordinary remuneration is "the remuneration paid ... on a pay day in respect of employment in the
     * relevant pay period", remuneration being contributory salary and wages (s. 3, the Act's s. 12), so the gross pay
     * and its taxable benefits, of the earlier payments that are contributory salary and wages alone
     * ({@code contributory}): one received where s. 12(1)(a) to (d) excludes its income is no "remuneration" (s. 3), so
     * no part of the period's A, and B is set against A alone; not its arrears or a lapse's benefit given with it
     * (another period's employment), or its bonus or a retroactive increase, s. 5(3)'s (PayrollModel.pay), nor the
     * regular pay a bonus paid on its own names ({@link Paid#periodRegular}), which that payment doesn't pay. Pays
     * given no date ({@code undated}) are never joined to each other, whatever day the model gives them; a lapse's pay
     * of its own on one's day is. For a pay given, {@code payments}, the day's earlier payments as s. 106(1)'s expected
     * year reads them, contributory or not (the income tax's remuneration, Reg. 100(1), not the CPP Regulations') (each
     * pay given's year to date before it in {@code before}, by its place in {@code results}); none before it, none.
     */
    private static SoFar soFar(
            List<PayResult> results,
            List<YearToDate> before,
            LocalDate day,
            boolean given,
            boolean undated,
            Predicate<PayResult> contributory) {
        List<Integer> those = IntStream.range(0, results.size())
                .filter(k -> !(given && undated)
                        && results.get(k).paid().payPeriodPayDay().equals(day)
                        && !results.get(k).paid().notOnPayDay())
                .boxed()
                .toList();
        List<PayResult> that = those.stream().map(results::get).toList();
        boolean payDay = given
                || that.stream().anyMatch(r -> r.cash() == null || !r.cash().ofItsOwn());
        PayrollModel.EarlierPayments payments = !given || that.isEmpty()
                ? null
                : PayrollModel.EarlierPayments.builder()
                        .directed(PayrollModel.RegularPay.builder()
                                .grossPay(sum(that, r -> r.paid().grossPay()))
                                .arrears(BigDecimal.ZERO)
                                .benefits(sum(that, r -> r.paid().benefits()))
                                .rpp(sum(that, r -> r.paid().rpp().add(notDeducted(r, Cash::rppNotDeducted))))
                                .support(sum(
                                        that, r -> r.paid().support().add(notDeducted(r, Cash::supportNotDeducted))))
                                .unionDues(sum(
                                        that,
                                        r -> r.paid().unionDues().add(notDeducted(r, Cash::unionDuesNotDeducted))))
                                .enhancedCpp(BigDecimal.ZERO)
                                .build())
                        .employerPaid(
                                sum(that, r -> Objects.requireNonNull(r.paid().employerPaid())))
                        .ytdBefore(before.get(those.getFirst()))
                        .build();
        return new SoFar(
                payDay,
                sum(
                        that.stream().filter(contributory).toList(),
                        r -> r.paid().grossPay().add(r.paid().benefits())),
                payments);
    }

    /** Whether a pay worked is the employee's contributory salary and wages ({@link #contributes}). */
    private static Predicate<PayResult> contributory(Employee employee, Set<Integer> months) {
        return r -> contributes(
                employee, months, r.paid(), r.cash() != null && r.cash().ofItsOwn());
    }

    /** Of a pay's directed line, what its cash didn't bear ({@code line} of its cash); none without one. */
    private static BigDecimal notDeducted(PayResult r, Function<Cash, BigDecimal> line) {
        return r.cash() == null ? BigDecimal.ZERO : line.apply(r.cash());
    }

    /** {@link #soFar}'s. */
    private record SoFar(boolean payDay, BigDecimal earlier, PayrollModel.@Nullable EarlierPayments payments) {}

    /**
     * A pay's part in a lapse: none (a pay given), a lapse's pay of its own (no pay after its day in the year), or one
     * that's the only remuneration the employer gives the employee in the year.
     */
    enum Lapse {
        NONE,
        OF_ITS_OWN,
        ONLY_REMUNERATION
    }

    /**
     * A pay of nothing on {@code day}, a lapse's own; after the employee's death, or after a last pay to the estate
     * (what lapses from it is the estate's too), withheld on as the estate's (no TD1 of the employee's applies to a
     * payment after it: PayPeriodRequest's owedAtDeath, "no TD1").
     */
    private static Paid ofItsOwn(LocalDate day, Employee employee) {
        return Paid.builder()
                .date(day)
                .grossPay(BigDecimal.ZERO)
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .bonus(BigDecimal.ZERO)
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(BigDecimal.ZERO)
                .bonusRpp(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .eiExempt(employee.lastExempt())
                .owedAtDeath((employee.dateOfDeath() != null && day.isAfter(employee.dateOfDeath()))
                        || (!employee.pays().isEmpty()
                                && employee.pays().getLast().owedAtDeath()))
                .build();
    }

    /**
     * One pay worked: its case (a lapse's benefit beside its taxable benefits), whether it contributes, its deductions
     * and, where the year bounds them, what its cash bore. A lapse's pay that is the only remuneration the employer
     * gives the employee in the year deducts nothing and the employer pays no share (T4130: "there is no remuneration
     * from which to withhold deductions. You do not have to withhold CPP contributions ... Also, you do not have to
     * remit your share"), so nothing is required of it ({@link #nothingRequired}); its pensionable earnings are box
     * 26's all the same ("Always report the value of the non-cash benefit in box 14 ... and box 26").
     */
    private static PayResult onePay(
            Employee employee,
            Case base,
            YearToDate ytd,
            Paid paid,
            List<Recovered> lapsed,
            List<NotRecovered> open,
            Lapse lapse,
            YearOfPays y,
            SoFar soFar) {
        BigDecimal benefit = lapsed.stream().map(Recovered::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Case one = base.toBuilder()
                .grossPay(paid.grossPay())
                .arrears(paid.arrears())
                .benefits(paid.benefits().add(benefit))
                .lapsedBenefit(benefit)
                .bonus(paid.bonus())
                .nonPeriodic(paid.nonPeriodic())
                .rpp(paid.rpp())
                .bonusRpp(paid.bonusRpp())
                .bonusNonCash(Objects.requireNonNull(paid.bonusNonCash()))
                .employerPaid(paid.employerPaid())
                .bonusEmployerPaid(paid.bonusEmployerPaid())
                .support(paid.support())
                .unionDues(paid.unionDues())
                .payDate(paid.date())
                .owedAtDeath(paid.owedAtDeath())
                .authorizedPaysLeft(paid.authorizedPaysLeft())
                .periodRegular(paid.periodRegular())
                .supportNotDeducted(paid.supportNotDeducted())
                .unionDuesNotDeducted(paid.unionDuesNotDeducted())
                .rppNotDeducted(paid.rppNotDeducted())
                .bonusRppNotDeducted(paid.bonusRppNotDeducted())
                .cppNotDeducted(paid.cppNotDeducted())
                .secondNotDeducted(paid.secondNotDeducted())
                .eiNotDeducted(paid.eiNotDeducted())
                .eiExempt(paid.eiExempt())
                .notOnPayDay(paid.notOnPayDay() || !soFar.payDay())
                .earlierOrdinary(soFar.earlier())
                .earlierPayments(paid.notOnPayDay() || !soFar.payDay() ? null : soFar.payments())
                // T4127's L is "for the pay period requested by the employee" (TD1; T4001: "more tax deducted from
                // the remuneration they receive"), not Reg. 102's amount: a lapse's pay of its own pays nothing and is
                // no pay period's, so nothing is asked of it.
                .additionalTax(lapse == Lapse.NONE ? base.additionalTax() : BigDecimal.ZERO)
                .regularAlone(PayrollModel.RegularPay.builder()
                        .grossPay(paid.grossPay())
                        .arrears(BigDecimal.ZERO)
                        .benefits(paid.benefits())
                        .rpp(paid.rpp())
                        .support(paid.support())
                        .unionDues(paid.unionDues())
                        .enhancedCpp(BigDecimal.ZERO)
                        .build())
                .build();
        // A pay that is no period's regular pay expects the later periods at another's rate (PayrollModel.LaterRate).
        boolean noPeriodsPay = paid.notOnPayDay()
                || (paid.bonus().signum() > 0
                        && paid.grossPay()
                                        .add(paid.arrears())
                                        .add(paid.benefits())
                                        .signum()
                                == 0
                        && one.bonusPeriodRegular() == null
                        && soFar.payments() == null);
        if (lapse == Lapse.NONE && noPeriodsPay) {
            one = one.toBuilder().laterRate(y.laterRate()).build();
        }
        boolean contributes = contributes(employee, y.months(), paid, lapse != Lapse.NONE);
        Context x = new Context(
                y.tables(),
                y.maximumMonths(),
                contributes,
                y.periods(),
                employee.frequency().pays,
                y.later().periods(),
                y.later().covered());
        Bounded bounded = bounded(one, ytd, x, paid, lapse);
        Paid deducted = asDeducted(paid, bounded.cash());
        int cppAt = -1;
        for (int k : recoveryOrder(open, paid.date(), NotRecovered::cpp)) {
            NotRecovered n = open.get(k);
            BigDecimal enhanced = n.enhancedShare();
            Bounded with = enhanced.signum() == 0 ? bounded : held(one, ytd, x, bounded, enhanced, lapse);
            if (n.cpp().compareTo(leftAfterSource(with.cash(), with.pay()).subtract(fromTheCash(deducted))) <= 0) {
                cppAt = k;
                bounded = with;
                break;
            }
        }
        Pay pay = bounded.pay();
        Cash cash = recover(
                bounded.cash().toBuilder()
                        .lapsed(lapsed)
                        .ofItsOwn(lapse != Lapse.NONE)
                        .build(),
                pay,
                fromTheCash(deducted),
                paid.date(),
                open,
                cppAt);
        BigDecimal cpp = cash.cppNotDeducted().add(cash.secondNotDeducted());
        if (cpp.signum() > 0 || cash.eiNotDeducted().signum() > 0) {
            open.add(new NotRecovered(
                    paid.date(), cpp, cash.eiNotDeducted(), employee.dateOfDeath(), cash.secondNotDeducted()));
        }
        BigDecimal remuneration = paid.grossPay()
                .add(paid.arrears())
                .add(paid.benefits())
                .add(benefit)
                .add(paid.bonus());
        return PayResult.builder()
                .date(paid.date())
                .paid(deducted)
                .pay(pay)
                .remuneration(remuneration)
                .rpp(Objects.requireNonNull(deducted.pensionPlan()))
                .unionDues(deducted.unionDues())
                .cash(cash)
                .build();
    }

    /** The pay worked on {@code one} and bounded by its cash ({@link #cash}). */
    private static Bounded bounded(Case one, YearToDate ytd, Context x, Paid paid, Lapse lapse) {
        Pay pay = PayrollModel.pay(one, ytd, x);
        if (lapse == Lapse.ONLY_REMUNERATION) {
            pay = nothingRequired(pay, one.grossPay().add(one.arrears()).add(one.benefits()));
        }
        return cash(one, ytd, x, pay, paid.cashBonus(), lapse == Lapse.ONLY_REMUNERATION);
    }

    /**
     * A lapse's pay that's the only remuneration the employer gives the employee in the year: ITA s. 153(1) requires
     * the tax "from the payment", and there's none; T4130: "there is no remuneration from which to withhold
     * deductions", "You do not have to withhold CPP contributions on the amount of the benefit", "You do not have to
     * withhold income tax on the amount of the benefit, even if the value of the benefit is taxable", "Also, you do not
     * have to remit your share of the CPP amounts". So none of T4127's figures is worked: C, C2, EI, T and the
     * employer's shares nil, and nothing is required that the cash didn't bear. Its pensionable and insurable earnings
     * stay the benefit's (box 26: "even if you did not have to deduct CPP/QPP contributions"), and so does its
     * remuneration as s. 100(3) leaves it, {@code paid}, nothing being deducted from it (what a later pay's s. 106(1)
     * year reads of it).
     */
    private static Pay nothingRequired(Pay pay, BigDecimal paid) {
        BigDecimal z = BigDecimal.ZERO;
        return pay.toBuilder()
                .cpp(z)
                .secondCpp(z)
                .ei(z)
                .f5a(z)
                .f5b(z)
                .tax(new PayrollModel.Tax(z, z, z, z, z, z, z, z, z, z, z, z, z, z))
                .bonusTax(z)
                .federalBonusTax(z)
                .annualTaxableIncomeWithBonus(z)
                .employerCpp(z)
                .employerEi(z)
                .bonusCpp(z)
                .bonusEi(z)
                .federal(
                        new PayrollModel.Federal(z, z, z, z, new PayrollModel.Determination(z, z, z, true, z), paid, z))
                .build();
    }

    /**
     * Pay owed at the death is contributory salary and wages only where CPP covers the death
     * ({@link PayrollModel#coversTheDeath}): the same for the pay's own CPP and for its place in an earlier pay's
     * expected year. A lapse's pay of its own after the death isn't owed at it: its benefit arises after it, no income
     * of the year of death by ITA s. 70, so it's contributory only in the CPP months (s. 49(b)(ii)).
     */
    private static boolean contributes(Employee employee, Set<Integer> months, Paid paid, boolean ofItsOwn) {
        int month = paid.date().getMonthValue();
        return !employee.cppStopped()
                && (months.contains(month)
                        || (paid.owedAtDeath()
                                && !ofItsOwn
                                && PayrollModel.coversTheDeath(
                                        employee.dateOfDeath(), paid.date(), months, employee.disabledMonths())));
    }

    /**
     * The year to date after a pay: what it paid and required, deducted or not; a recovery moves none of it (T4001).
     */
    private static YearToDate after(
            YearToDate ytd, Case base, Tables t, PayResult result, Set<Integer> months, Employee employee) {
        Paid paid = result.paid();
        Pay pay = result.pay();
        Cash cash = result.cash();
        BigDecimal benefit = cash == null ? BigDecimal.ZERO : cash.lapsedTotal();
        boolean ofItsOwn = cash != null && cash.ofItsOwn();
        Case one = base.toBuilder().bonus(paid.bonus()).build();
        return YearToDate.builder()
                .remuneration(Objects.requireNonNull(ytd.remuneration()).add(result.remuneration()))
                .pensionable(ytd.pensionable().add(pay.pensionable()))
                .cpp(ytd.cpp().add(pay.cpp()))
                .secondCpp(ytd.secondCpp().add(pay.secondCpp()))
                .ei(ytd.ei().add(pay.ei()))
                .bonuses(ytd.bonuses().add(paid.bonus()))
                .bonusesEnhancedCpp(ytd.bonusesEnhancedCpp().add(pay.f5b()))
                // s. 100(3)(e): the bonus as paid, less the enhanced CPP the Regulations deducted from it (not F5B).
                .bonusesEnhancedDeducted(ytd.bonusesEnhanced().add(pay.federal().enhancedOnBonus()))
                .bonusesRpp(ytd.bonusesRpp().add(paid.bonusRpp()))
                .mostRecentPay(ytd.mostRecentAfter(
                        paid.grossPay().add(paid.arrears()).add(paid.benefits()).add(benefit)))
                .bonusesCpp(PayrollModel.bonusesCppAfter(ytd, contributes(employee, months, paid, ofItsOwn), pay, t))
                .bonusesEi(PayrollModel.earlierBonusesEi(ytd, one, t).add(pay.bonusEi()))
                .bonusesCppDeducted(PayrollModel.bonusesDeductedAfter(
                        ytd.bonusesCppDeducted(),
                        PayrollModel.earlierBonusesCpp(ytd, contributes(employee, months, paid, ofItsOwn), t),
                        pay.bonusCpp(),
                        cash == null ? BigDecimal.ZERO : cash.cppNotDeducted().min(pay.bonusCpp())))
                .bonusesEiDeducted(PayrollModel.bonusesDeductedAfter(
                        ytd.bonusesEiDeducted(),
                        PayrollModel.earlierBonusesEi(ytd, one, t),
                        pay.bonusEi(),
                        cash == null ? BigDecimal.ZERO : cash.eiNotDeducted().min(pay.bonusEi())))
                .registeredPlans(
                        ytd.registeredPlans() == null
                                ? null
                                : ytd.registeredPlans().add(paid.rpp()))
                .bonusesNonCash(ytd.bonusesNonCash().add(paid.bonus().subtract(paid.cashBonus())))
                // s. 106(1)'s year reads each pay as s. 100(3) left it as paid, its insurable earnings as paid.
                .regularPaid(PayrollModel.regularPaid(ytd, t).add(pay.federal().deemedRegular()))
                .bonusesPaid(PayrollModel.bonusesPaid(ytd)
                        .add(paid.bonus()
                                .subtract(paid.bonusRpp())
                                .subtract(pay.federal().enhancedOnBonus())
                                .max(BigDecimal.ZERO)))
                .insurable(PayrollModel.insurablePaid(ytd).add(pay.insurable()))
                .build();
    }

    /** A pay's figures worked on what its cash bore, and what the cash bore. */
    record Bounded(Pay pay, Cash cash) {}

    /**
     * What a pay's cash (its gross pay, arrears and the bonus's cash: its taxable benefits and a bonus's non-cash part
     * are no cash) bears of its deductions. Each Act requires its amount "from" the remuneration (CPP Act s. 21(1), EI
     * Act s. 82(1)(a), ITA s. 153(1): "from the payment"), and no Act ranks them. The design's convention: the tax
     * first (whole while the cash covers it; what it can't bear isn't required of the payment, s. 153(1)'s "from the
     * payment"), then C, then C2, then EI, then the deductions the employee directs ({@link #directedDeducted}).
     *
     * <p>What a pay deducted is the employer's fact where the request states it: each Act sizes the whole amount, never
     * the part a short pay deducts (CPP Act s. 21(1), EI Act s. 82(1); Reg. 100(3) takes off the payment what the
     * employer "deducts or withholds"), so a line stated is deducted as stated, its amount less what's stated not
     * deducted ({@link Source}), and a statement past the pay's own line is refused on its field. The tax reads what's
     * deducted (Reg. 100(3)(e) the enhanced CPP, T4127's bonus floor the CPP and EI), so each set of lines is tried
     * with the tax worked on it. Where everything fits (the lines stated as stated, each left out whole), everything
     * is deducted. Else the directed lines, each whole or none ({@link #directedDeducted}), with the source lines as
     * stated or whole. Where those aren't borne, no directed line is deducted (a pay stating one positive refused), and
     * each source line left out is, in order C, C2, EI, whole where the cash bears it with the lines taken so far (the
     * stated among them) and the tax worked on them, else none of it: one evaluation a line, at a fixed set, so nothing
     * rests on the tax moving one way. A pay whose stated source lines aren't borne with everything else nil is
     * refused (the request states no tax withheld, and the tax is taken first). A lapse's pay that's the year's only
     * remuneration has nothing required of it ({@link #nothingRequired}), so nothing is withheld or not withheld.
     */
    static Bounded cash(Case one, YearToDate ytd, Context x, Pay full, BigDecimal cashBonus, boolean onlyRemuneration) {
        BigDecimal cash = one.grossPay().add(one.arrears()).add(cashBonus);
        Cash.CashBuilder whole = Cash.builder()
                .cash(cash)
                .cppNotDeducted(BigDecimal.ZERO)
                .secondNotDeducted(BigDecimal.ZERO)
                .eiNotDeducted(BigDecimal.ZERO)
                .rppNotDeducted(BigDecimal.ZERO)
                .bonusRppNotDeducted(BigDecimal.ZERO)
                .supportNotDeducted(BigDecimal.ZERO)
                .unionDuesNotDeducted(BigDecimal.ZERO)
                .lapsed(List.of())
                .ofItsOwn(false);
        if (onlyRemuneration) {
            return new Bounded(
                    full,
                    whole.taxWithheld(BigDecimal.ZERO)
                            .taxNotWithheld(BigDecimal.ZERO)
                            .nothingRequired(true)
                            .build());
        }
        whole.overTheLine(Source.overTheLine(one, full));
        PayrollModel.Deducted sources = Source.taken(one, full, true);
        BigDecimal source = Source.total(sources);
        boolean stated = Arrays.stream(Directed.values()).anyMatch(d -> d.notDeducted(one) != null);
        Case everything = stated ? leftOutWhole(asStated(one), one) : one;
        Pay all = stated || Source.stated(one) ? PayrollModel.pay(everything, ytd, x, sources) : full;
        if (all.incomeTax().add(source).add(fromTheCash(everything)).compareTo(cash) <= 0) {
            Cash borne = whole.taxWithheld(all.incomeTax())
                    .taxNotWithheld(BigDecimal.ZERO)
                    .build();
            return new Bounded(all, notDirected(Source.undeducted(borne, full, sources), one, everything));
        }
        Bounded directed = directedDeducted(one, ytd, x, whole.build(), full, sources);
        if (directed != null) {
            return directed;
        }
        Case none = nothingDirected(one);
        PayrollModel.Deducted taken = Source.taken(one, full, false);
        for (Source s : Source.values()) {
            if (s.notDeducted(one) == null && s.of(full).signum() > 0) {
                PayrollModel.Deducted tried = s.with(taken, s.of(full));
                Pay worked = PayrollModel.pay(none, ytd, x, tried);
                if (worked.incomeTax().add(Source.total(tried)).compareTo(cash) <= 0) {
                    taken = tried;
                }
            }
        }
        Pay pay = PayrollModel.pay(none, ytd, x, taken);
        BigDecimal withheld = pay.incomeTax().min(cash);
        BigDecimal deducted = Source.total(taken);
        boolean statedNotBorne =
                deducted.signum() > 0 && pay.incomeTax().add(deducted).compareTo(cash) > 0;
        Cash bounded = whole.taxWithheld(withheld)
                .taxNotWithheld(pay.incomeTax().subtract(withheld))
                .build();
        Cash undirected = notDirected(Source.undeducted(bounded, full, taken), one, none).toBuilder()
                .refused(fromTheCash(asStated(one)).signum() > 0)
                .sourcesNotBorne(statedNotBorne)
                .build();
        return new Bounded(pay, undirected);
    }

    /**
     * Once the source deductions are as stated or whole ({@code sources}), the deductions the employee directs (T4127's
     * F2, U1, F and F3): what's deducted is the employer's fact where it states it (Reg. 100(3) takes off the payment
     * only what the employer "deducts or withholds"; no Act sizes a directed deduction the cash can't bear), each line
     * stated deducted as stated ({@link #asStated}). Each line left out, in the design's order (F2, support "required
     * by a legal document", T4127; then U1, F, F3: no Act ranks them), is deducted whole where what the cash leaves
     * after the CPP and EI bears it with the lines taken so far and the tax worked on all of them, else none of it, the
     * next line tried, starting from the lines stated even where they alone aren't borne (a line taken lowers the
     * payment the tax is worked on, and a cent of it at a Schedule I range's edge the tax a step); the tax of the last
     * set taken is the pay's. Each test is one evaluation at a fixed set of deductions, so nothing rests on the tax
     * moving one way. Null where the set taken isn't borne ({@link #cash}). {@code whole} the cash with nothing left
     * undeducted.
     */
    private static @Nullable Bounded directedDeducted(
            Case one, YearToDate ytd, Context x, Cash whole, Pay full, PayrollModel.Deducted sources) {
        BigDecimal room = whole.cash().subtract(Source.total(sources));
        Case taken = asStated(one);
        Pay pay = PayrollModel.pay(taken, ytd, x, sources);
        for (Directed d : Directed.values()) {
            if (d.notDeducted(one) != null || d.fromTheCash(one).signum() == 0) {
                continue;
            }
            Case tried = d.deducting(taken, d.fromTheCash(one));
            Pay worked = PayrollModel.pay(tried, ytd, x, sources);
            if (borne(tried, worked).compareTo(room) <= 0) {
                taken = tried;
                pay = worked;
            }
        }
        if (borne(taken, pay).compareTo(room) > 0) {
            return null;
        }
        Cash borne = whole.toBuilder()
                .taxWithheld(pay.incomeTax())
                .taxNotWithheld(BigDecimal.ZERO)
                .build();
        return new Bounded(pay, notDirected(Source.undeducted(borne, full, sources), one, taken));
    }

    /** What a pay deducting {@code taken}'s directed lines takes from the cash with its tax, CPP and EI aside. */
    private static BigDecimal borne(Case taken, Pay pay) {
        return fromTheCash(taken).add(pay.incomeTax());
    }

    /**
     * A source deduction, by T4127's line (C, C2, EI, the order the cash bears them in), with the request's field that
     * states what of it the employer didn't deduct.
     */
    enum Source {
        C("cppNotDeducted"),
        C2("secondAdditionalCppNotDeducted"),
        EI("eiPremiumsNotDeducted");

        private final String field;

        Source(String field) {
            this.field = field;
        }

        /** The pay's line as determined. */
        BigDecimal of(Pay p) {
            return switch (this) {
                case C -> p.cpp();
                case C2 -> p.secondCpp();
                case EI -> p.ei();
            };
        }

        BigDecimal of(PayrollModel.Deducted d) {
            return switch (this) {
                case C -> d.cpp();
                case C2 -> d.second();
                case EI -> d.ei();
            };
        }

        @Nullable
        BigDecimal notDeducted(Case c) {
            return switch (this) {
                case C -> c.cppNotDeducted();
                case C2 -> c.secondNotDeducted();
                case EI -> c.eiNotDeducted();
            };
        }

        /** {@code d} with {@code amount} of this line deducted. */
        PayrollModel.Deducted with(PayrollModel.Deducted d, BigDecimal amount) {
            return switch (this) {
                case C -> d.toBuilder().cpp(amount).build();
                case C2 -> d.toBuilder().second(amount).build();
                case EI -> d.toBuilder().ei(amount).build();
            };
        }

        /** Whether {@code one} states any source line. */
        static boolean stated(Case one) {
            return Arrays.stream(values()).anyMatch(s -> s.notDeducted(one) != null);
        }

        /**
         * Each line stated deducted as stated (its line less what's stated not deducted, nil where that's more), each
         * left out whole where {@code leftOutWhole}, else none.
         */
        static PayrollModel.Deducted taken(Case one, Pay full, boolean leftOutWhole) {
            var d = new PayrollModel.Deducted(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
            for (Source s : values()) {
                BigDecimal not = s.notDeducted(one);
                BigDecimal line = s.of(full);
                d = s.with(
                        d,
                        not == null
                                ? leftOutWhole ? line : BigDecimal.ZERO
                                : line.subtract(not).max(BigDecimal.ZERO));
            }
            return d;
        }

        static BigDecimal total(PayrollModel.Deducted d) {
            return d.cpp().add(d.second()).add(d.ei());
        }

        /** The fields of {@code one} that state more not deducted than the pay's own line (a nil line's any). */
        static List<String> overTheLine(Case one, Pay full) {
            return Arrays.stream(values())
                    .filter(s -> s.notDeducted(one) != null
                            && Objects.requireNonNull(s.notDeducted(one)).compareTo(s.of(full)) > 0)
                    .map(s -> s.field)
                    .toList();
        }

        /** {@code cash} with what {@code taken} leaves undeducted of {@code full}'s source lines. */
        static Cash undeducted(Cash cash, Pay full, PayrollModel.Deducted taken) {
            return cash.toBuilder()
                    .cppNotDeducted(full.cpp().subtract(taken.cpp()))
                    .secondNotDeducted(full.secondCpp().subtract(taken.second()))
                    .eiNotDeducted(full.ei().subtract(taken.ei()))
                    .build();
        }
    }

    /** What {@code taken} leaves undeducted of {@code one}'s directed deductions. */
    private static Cash notDirected(Cash cash, Case one, Case taken) {
        return cash.toBuilder()
                .supportNotDeducted(one.support().subtract(taken.support()))
                .unionDuesNotDeducted(one.unionDues().subtract(taken.unionDues()))
                .rppNotDeducted(one.rpp().subtract(taken.rpp()))
                .bonusRppNotDeducted(one.bonusRpp().subtract(taken.bonusRpp()))
                .build();
    }

    /**
     * A deduction the employee directs, by T4127's line: what of it the cash bears (all but the premiums the employer
     * pays the plan itself, of F and F3, deducted whole beside it: no cash borne) and what the employer states it
     * didn't deduct.
     */
    enum Directed {
        F2,
        U1,
        F,
        F3;

        BigDecimal fromTheCash(Case c) {
            return switch (this) {
                case F2 -> c.support();
                case U1 -> c.unionDues();
                case F -> c.rpp().subtract(c.paidRpp());
                case F3 -> c.bonusRpp().subtract(c.paidBonusRpp());
            };
        }

        @Nullable
        BigDecimal notDeducted(Case c) {
            return switch (this) {
                case F2 -> c.supportNotDeducted();
                case U1 -> c.unionDuesNotDeducted();
                case F -> c.rppNotDeducted();
                case F3 -> c.bonusRppNotDeducted();
            };
        }

        /** What {@code cash} leaves undeducted of this line. */
        BigDecimal notDeducted(Cash cash) {
            return switch (this) {
                case F2 -> cash.supportNotDeducted();
                case U1 -> cash.unionDuesNotDeducted();
                case F -> cash.rppNotDeducted();
                case F3 -> cash.bonusRppNotDeducted();
            };
        }

        /** {@code c} with {@code amount} of this line deducted from the cash. */
        Case deducting(Case c, BigDecimal amount) {
            return switch (this) {
                case F2 -> c.toBuilder().support(amount).build();
                case U1 -> c.toBuilder().unionDues(amount).build();
                case F -> c.toBuilder().rpp(c.paidRpp().add(amount)).build();
                case F3 -> c.toBuilder().bonusRpp(c.paidBonusRpp().add(amount)).build();
            };
        }
    }

    /** {@code taken} with each line {@code one} leaves out deducted whole. */
    private static Case leftOutWhole(Case taken, Case one) {
        Case c = taken;
        for (Directed d : Directed.values()) {
            if (d.notDeducted(one) == null) {
                c = d.deducting(c, d.fromTheCash(one));
            }
        }
        return c;
    }

    /** {@code one} with none of its directed deductions taken from the cash. */
    static Case nothingDirected(Case one) {
        Case c = one;
        for (Directed d : Directed.values()) {
            c = d.deducting(c, BigDecimal.ZERO);
        }
        return c;
    }

    /**
     * {@code one} with each line the employer states deducted as stated (as directed less not deducted), the rest none.
     */
    static Case asStated(Case one) {
        Case c = one;
        for (Directed d : Directed.values()) {
            BigDecimal not = d.notDeducted(one);
            c = d.deducting(
                    c, not == null ? BigDecimal.ZERO : d.fromTheCash(one).subtract(not));
        }
        return c;
    }

    /** Of the deductions the employee directs, those the cash bears: all but what the employer pays the plan. */
    static BigDecimal fromTheCash(Case c) {
        return directed(c).subtract(c.paidRpp()).subtract(c.paidBonusRpp());
    }

    /** What a pay deducted from its cash of the deductions directed. */
    static BigDecimal fromTheCash(Paid paid) {
        return directed(paid).subtract(paid.paidToThePlan());
    }

    /** The deductions the employee directs (T4127's F, F3, F2 and U1). */
    static BigDecimal directed(Case c) {
        return c.rpp().add(c.bonusRpp()).add(c.support()).add(c.unionDues());
    }

    /** What a pay deducted of the deductions directed (its Paid's F, F3, F2 and U1 the deducted). */
    static BigDecimal directed(Paid paid) {
        return paid.rpp().add(paid.bonusRpp()).add(paid.support()).add(paid.unionDues());
    }

    /**
     * {@code paid} as deducted: its F, F3, F2 and U1 what was, and of F and F3's registered pension plan part (box
     * 20's) what was deducted, the RRSP part left undeducted first; the premiums the employer pays a group RRSP itself
     * are RRSP premiums, never box 20's, so only what the cash bore of F and F3 covers it.
     */
    static Paid asDeducted(Paid paid, Cash cash) {
        BigDecimal rpp = paid.rpp().subtract(cash.rppNotDeducted());
        BigDecimal bonusRpp = paid.bonusRpp().subtract(cash.bonusRppNotDeducted());
        return paid.toBuilder()
                .rpp(rpp)
                .bonusRpp(bonusRpp)
                .support(paid.support().subtract(cash.supportNotDeducted()))
                .unionDues(paid.unionDues().subtract(cash.unionDuesNotDeducted()))
                .pensionPlan(Objects.requireNonNull(paid.pensionPlan())
                        .min(rpp.add(bonusRpp).subtract(paid.paidToThePlan())))
                .build();
    }

    /**
     * The pay {@code without} a recovery, its own deductions held as it deducts them (each source and directed line as
     * deducted, its refusals), with the tax reworked on them and a CPP recovery's {@code enhanced} part off the payment
     * (Reg. 100(3)(e)), withheld whole. CPP Act s. 21(4) has the employer deduct the amount recovered "in addition to
     * the amount required by subsection (1) to be deducted therefrom", so a recovery never re-decides the pay's own
     * deductions: it comes from what the cash leaves after them.
     */
    private static Bounded held(
            Case one, YearToDate ytd, Context x, Bounded without, BigDecimal enhanced, Lapse lapse) {
        Cash cash = without.cash();
        Pay own = without.pay();
        PayrollModel.Deducted sources = new PayrollModel.Deducted(
                own.cpp().subtract(cash.cppNotDeducted()),
                own.secondCpp().subtract(cash.secondNotDeducted()),
                own.ei().subtract(cash.eiNotDeducted()));
        Case c = one.toBuilder().recoveredEnhanced(enhanced).build();
        for (Directed d : Directed.values()) {
            c = d.deducting(c, d.fromTheCash(one).subtract(d.notDeducted(cash)));
        }
        Pay pay = PayrollModel.pay(c, ytd, x, sources);
        if (lapse == Lapse.ONLY_REMUNERATION) {
            pay = nothingRequired(pay, c.grossPay().add(c.arrears()).add(c.benefits()));
        }
        return new Bounded(
                pay,
                cash.toBuilder()
                        .taxWithheld(pay.incomeTax())
                        .taxNotWithheld(BigDecimal.ZERO)
                        .build());
    }

    /** What the cash leaves after the source deductions taken. */
    static BigDecimal leftAfterSource(Cash cash, Pay pay) {
        return cash.cash()
                .subtract(cash.taxWithheld())
                .subtract(pay.cpp().subtract(cash.cppNotDeducted()))
                .subtract(pay.secondCpp().subtract(cash.secondNotDeducted()))
                .subtract(pay.ei().subtract(cash.eiNotDeducted()));
    }

    /**
     * The earlier payments' amounts this payment on {@code day} recovers (CPP Act s. 21(4), EI Act s. 82(6)): at most
     * one of each Act's ("more than one such amount", "more than one other such premium"), each "an amount equal to
     * the amount", whole, from what's left after the pay's own deductions; within 12 months after the earlier payment
     * ({@link NotRecovered#recoverableOn}); a pay with no cash left recovers nothing. The Acts' "may" leaves the rest
     * open, the design's conventions: whenever it can, the oldest amount that fits whole first, CPP's before EI's.
     * The CPP's, {@code cppAt} (-1 for none), is chosen with its own tax: the enhanced part it recovers comes off the
     * payment (Reg. 100(3)(e): "where an employer deducts or withholds from a payment of remuneration ... an amount
     * that is deductible under paragraph 60(e.1)"), so each candidate, in order ({@link #recoveryOrder}), is tried on
     * the pay's own deductions held and its tax worked with the candidate ({@link #held}); the first that fits is
     * taken, finitely many tries. EI's reads no tax.
     */
    static Cash recover(Cash cash, Pay pay, BigDecimal directed, LocalDate day, List<NotRecovered> open, int cppAt) {
        BigDecimal left = leftAfterSource(cash, pay).subtract(directed);
        Recovered cpp = null;
        if (cppAt >= 0) {
            NotRecovered n = open.get(cppAt);
            cpp = new Recovered(n.payDate(), n.cpp());
            left = left.subtract(n.cpp());
            open.set(cppAt, n.toBuilder().cpp(BigDecimal.ZERO).second(null).build());
        }
        int eiAt = oldestThatFits(open, day, left, NotRecovered::ei);
        Recovered ei = null;
        if (eiAt >= 0) {
            NotRecovered n = open.get(eiAt);
            ei = new Recovered(n.payDate(), n.ei());
            open.set(eiAt, n.toBuilder().ei(BigDecimal.ZERO).build());
        }
        open.removeIf(n -> n.cpp().signum() == 0 && n.ei().signum() == 0);
        return cash.toBuilder().cppRecovered(cpp).eiRecovered(ei).build();
    }

    /**
     * The open amounts {@code day}'s payment may recover, by the order they're tried in: the oldest first; of two of
     * one day, the larger, then the one listed first (Settled (3), the tie rule).
     */
    static List<Integer> recoveryOrder(
            List<NotRecovered> open, LocalDate day, Function<NotRecovered, BigDecimal> amount) {
        return IntStream.range(0, open.size())
                .filter(k ->
                        amount.apply(open.get(k)).signum() > 0 && open.get(k).recoverableOn(day))
                .boxed()
                .sorted(Comparator.<Integer, LocalDate>comparing(
                                k -> open.get(k).payDate())
                        .thenComparing(k -> amount.apply(open.get(k)), Comparator.reverseOrder())
                        .thenComparing(Comparator.naturalOrder()))
                .toList();
    }

    /**
     * Of the amounts {@code day}'s payment may recover that fit {@code left} whole, the oldest; of two of one day, the
     * larger, then the one listed first (Settled (3), the tie rule); -1 where none.
     */
    private static int oldestThatFits(
            List<NotRecovered> open, LocalDate day, BigDecimal left, Function<NotRecovered, BigDecimal> amount) {
        int best = -1;
        for (int k = 0; k < open.size(); k++) {
            NotRecovered n = open.get(k);
            BigDecimal a = amount.apply(n);
            if (a.signum() > 0 && n.recoverableOn(day) && a.compareTo(left) <= 0) {
                if (best < 0) {
                    best = k;
                    continue;
                }
                NotRecovered b = open.get(best);
                int byDate = n.payDate().compareTo(b.payDate());
                if (byDate < 0 || (byDate == 0 && a.compareTo(amount.apply(b)) > 0)) {
                    best = k;
                }
            }
        }
        return best;
    }

    /**
     * The amounts whose 12 months ended before {@code day}, taken off {@code open}: the right to deduct them ended with
     * their last day, so the employer bore the employee's contribution or premium, a benefit (ITA s. 6(1)(a)) enjoyed
     * then (s. 6(15)(a)'s "settled or extinguished"), given with the first pay after.
     */
    static List<Recovered> lapsedBefore(List<NotRecovered> open, LocalDate day) {
        var lapsed = new ArrayList<Recovered>();
        for (var it = open.iterator(); it.hasNext(); ) {
            NotRecovered n = it.next();
            if (n.lastDay().isBefore(day)) {
                lapsed.add(new Recovered(n.payDate(), n.cpp().add(n.ei()), n.lastDay()));
                it.remove();
            }
        }
        return lapsed;
    }

    /**
     * The registered plan contributions deducted in the year (the return's lines 20700 and 20800): the pays' F and F3
     * and the year to date's FYTD and F4, its FYTD box 20's less F4 where it gives none (YearToDate's).
     */
    static BigDecimal registeredPlans(Employee employee, List<PayResult> pays) {
        BigDecimal deducted = sum(pays, r -> r.paid().rpp().add(r.paid().bonusRpp()));
        Opening opening = employee.yearToDate();
        if (opening == null) {
            return deducted;
        }
        YearToDate f = opening.factors();
        BigDecimal regular = f.registeredPlans() != null
                ? f.registeredPlans()
                : Objects.requireNonNullElse(opening.rpp(), BigDecimal.ZERO)
                        .subtract(f.bonusesRpp())
                        .max(BigDecimal.ZERO);
        return deducted.add(regular).add(f.bonusesRpp());
    }

    /**
     * RC4120: box 14 what was paid, box 26 the pensionable earnings up to the additional maximum pensionable earnings
     * (prorated by the months, CPP Act s. 17.1), box 24 the insurable earnings up to the maximum; box 28 marked where
     * nothing had to be withheld all year, CPP's left blank for an employee who gave a copy of a filled out Form CPT30
     * ("reported '0' in box 26 and the employee gave you a copy"): an election made in the year, one in effect from
     * an earlier year ({@code cppStopped}), or one revoked in the year (Part D), box 26 then without what was paid in
     * and before the revocation's month (the pays the election had effect for, which contribute nothing). Each box
     * is the year's (RC4120: "the total income tax you deducted", "the total amount of pensionable earnings paid"), so
     * what the employee's year to date paid and deducted is in it with the pays given.
     */
    static T4 t4(Employee employee, Tables t, int maximumMonths, List<PayResult> pays) {
        YearToDate before = employee.opening();
        Opening opening = employee.yearToDate();
        BigDecimal incomeTaxBefore = opening == null ? BigDecimal.ZERO : opening.incomeTax();
        BigDecimal remunerationBefore = Objects.requireNonNull(before.remuneration());
        // Given, as given (premiums to date, box 18's, were on them); left out, the remuneration, none where the first
        // pay's employment is excluded (PayPeriodRequest.YearToDate's insurableEarnings: "Empty: ... none where the
        // employment isn't insurable").
        BigDecimal insurableBefore = opening != null && opening.insurable() != null
                ? opening.insurable()
                : employee.firstExempt() ? BigDecimal.ZERO : remunerationBefore;
        BigDecimal rppBefore = opening == null || opening.rpp() == null ? BigDecimal.ZERO : opening.rpp();
        BigDecimal duesBefore = opening == null || opening.unionDues() == null ? BigDecimal.ZERO : opening.unionDues();
        BigDecimal pensionable = before.pensionable().add(sum(pays, p -> p.pay().pensionable()));
        BigDecimal insurable = insurableBefore.add(sum(pays, p -> p.pay().insurable()));
        BigDecimal box16 = before.cpp().add(sum(pays, p -> p.pay().cpp()));
        BigDecimal recovered = eiRecoveredOfTheYear(pays);
        BigDecimal held = eiHeldNotDeducted(employee, pays);
        BigDecimal box18 =
                before.ei().subtract(held).add(sum(pays, PayResult::eiDeducted)).add(recovered);
        BigDecimal box24 = insurable.min(t.maximumInsurableEarnings());
        BigDecimal box26 = pensionable.min(PayrollModel.cents(PayrollModel.prorated(t.yampe(), maximumMonths)));
        return T4.builder()
                .box14(remunerationBefore.add(sum(pays, PayResult::remuneration)))
                .box16(box16)
                .box16A(before.secondCpp().add(sum(pays, p -> p.pay().secondCpp())))
                .box18(box18)
                .box20(rppBefore.add(sum(pays, PayResult::rpp)))
                .box22(incomeTaxBefore.add(sum(pays, PayResult::incomeTax)))
                .box24(box24)
                .box26(box26)
                .box44(duesBefore.add(sum(pays, PayResult::unionDues)))
                .code40(sum(
                        pays,
                        p -> (p.cash() == null ? BigDecimal.ZERO : p.cash().lapsedTotal())
                                .add(p.paid().paidToThePlan())))
                .cppExempt(box16.signum() == 0
                        && box26.signum() == 0
                        && employee.cppElectedToStop() == null
                        && employee.cppElectionRevoked() == null
                        && !employee.cppStopped())
                .eiExempt(box18.signum() == 0 && box24.signum() == 0)
                .eiNotDeducted(sum(
                                pays,
                                p -> p.cash() == null
                                        ? BigDecimal.ZERO
                                        : p.cash().eiNotDeducted())
                        .add(held)
                        .subtract(recovered))
                .eiHeldNotDeducted(held)
                .build();
    }

    /**
     * The year to date's EI premiums not deducted: the request's entries dated in the pays' year, payments the year to
     * date holds. D1 is what the earlier pays required, deducted or not (EI Act s. 82(2): the maximum reached by "the
     * insurable earnings paid"; s. 67: the premium payable on them), but box 18 is "the amount of EI premiums you
     * deducted" (RC4120), so D1 comes into it less these, and those the year doesn't recover are among its premiums not
     * deducted. With no pays given no entry is of the year (refused, {@link #notRecoveredRefused}).
     */
    private static BigDecimal eiHeldNotDeducted(Employee employee, List<PayResult> pays) {
        if (employee.pays().isEmpty()) {
            return BigDecimal.ZERO;
        }
        int year = pays.getFirst().date().getYear();
        return employee.notRecovered().stream()
                .filter(n -> n.payDate().getYear() == year)
                .map(NotRecovered::ei)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * The EI premiums the year's pays recover of the year's earlier pays' shortfalls (its pays' own and those the year
     * to date holds, {@link #eiHeldNotDeducted}): RC4120 ("Recovering EI not previously deducted"), "the EI premiums
     * has to be reported on the T4 slip for the year they were required", so box 18 has them, deducted in the year (EI
     * Act s. 95: "premiums deducted during a year", line 45000), and they're no longer not deducted. A recovery of the
     * year before's shortfall amends that year's T4, which this year's response doesn't hold: it shows only on the
     * recovering pay's stub (eiPremiumsRecovered).
     */
    static BigDecimal eiRecoveredOfTheYear(List<PayResult> pays) {
        return sum(pays, p -> {
            Recovered r = p.cash() == null ? null : p.cash().eiRecovered();
            return r == null || r.payDate().getYear() != p.date().getYear() ? BigDecimal.ZERO : r.amount();
        });
    }

    /**
     * The EI premiums the year's pays recover of the year before's shortfalls: deducted in this year, but reported on
     * that year's T4, which they amend (RC4120: "the EI premiums has to be reported on the T4 slip for the year they
     * were required"), so beside this year's box 18.
     */
    static BigDecimal eiRecoveredOfTheYearBefore(List<PayResult> pays) {
        return sum(pays, p -> {
            Recovered r = p.cash() == null ? null : p.cash().eiRecovered();
            return r == null || r.payDate().getYear() == p.date().getYear() ? BigDecimal.ZERO : r.amount();
        });
    }

    /**
     * What the request says that can't be: refused before the year's worked ({@link #overTheBonus},
     * {@link #payDayRefused}, {@link #notRecoveredRefused}, {@link #outsideTheYear}, {@link #deathRefused},
     * {@link #revocationRefused}), else once it's worked, what each employee's year refuses.
     */
    static List<String> refused(Employer e, List<EmployeeYear> employees) {
        var before = new ArrayList<>(overTheBonus(e));
        before.addAll(payDayRefused(e));
        before.addAll(notRecoveredRefused(e));
        before.addAll(outsideTheYear(e));
        before.addAll(deathRefused(e));
        before.addAll(revocationRefused(e));
        if (!before.isEmpty()) {
            return before;
        }
        var worked = new ArrayList<String>();
        for (int i = 0; i < employees.size(); i++) {
            for (String pay : employees.get(i).refused()) {
                worked.add("employees[" + i + "]." + pay);
            }
        }
        return worked;
    }

    /**
     * The request's earlier amounts not recovered that can't be, each by its field's path: its {@code payDate} where
     * it's on or after the first pay given (two of one date are two payments', Settled (3)) or its 12 months ended
     * before the first pay in an earlier year (the benefit that year's) or where the year to date shows earlier pays
     * ({@link #earlierPays}: one may have given its benefit); one whose 12 months end in the year before the first pay
     * otherwise lapses with it (ITA s. 6(1)(a), 6(15)(a): enjoyed in the year, given with the first pay after its last
     * day, {@link #lapsedBefore}); with no pays given, the
     * year is the lapses', so where it isn't dated before the year (a payment in the year would be a pay given) or
     * doesn't lapse in it; its {@code cpp} where it's below nil, more than its own year's maximum (CPP Act ss. 8, 9 and
     * the Regulations s. 5(8), 5.1(3): the year's maximum contributions, base, first and second additional), or none
     * at all with no EI either; its {@code eiPremiums} where below nil or more than its year's maximum premium (EI Act
     * s. 82(2) and SOR/97-33 s. 3). An employee with no pays given and no amounts has nothing in the year ({@code
     * pays}).
     */
    static List<String> notRecoveredRefused(Employer e) {
        var refused = new ArrayList<String>();
        for (int i = 0; i < e.employees().size(); i++) {
            Employee employee = e.employees().get(i).undated()
                    ? dated(e.year(), e.employees().get(i))
                    : e.employees().get(i);
            LocalDate first = employee.pays().stream()
                    .map(Paid::date)
                    .min(Comparator.naturalOrder())
                    .orElse(null);
            List<NotRecovered> entries = employee.notRecovered();
            String path = "employees[" + i + "].";
            if (first == null && entries.isEmpty()) {
                refused.add(path + "pays");
            }
            for (int n = 0; n < entries.size(); n++) {
                NotRecovered entry = entries.get(n);
                String q = path + "deductionsNotRecovered[" + n + "].";
                boolean inTheYear = entry.payDate().getYear() == e.year().getValue();
                boolean date = first != null
                        ? !entry.payDate().isBefore(first)
                                // A payment earlier in the year is one the year to date holds.
                                || (inTheYear && !earlierPays(employee))
                                || (entry.twelveMonths().isBefore(first)
                                        && (entry.twelveMonths().getYear()
                                                        != e.year().getValue()
                                                || earlierPays(employee)))
                        : entry.twelveMonths().getYear() != e.year().getValue() || inTheYear;
                if (date) {
                    refused.add(q + "payDate");
                }
                if (entry.baseCpp().signum() < 0
                        || overTheMaximum(e, entry, true)
                        || (entry.cpp().signum() == 0 && entry.ei().signum() == 0)) {
                    refused.add(q + "cpp");
                }
                if (entry.secondCpp().signum() < 0 || overTheSecondMaximum(e, entry)) {
                    refused.add(q + "secondAdditionalCpp");
                }
                if (entry.ei().signum() < 0 || overTheMaximum(e, entry, false)) {
                    refused.add(q + "eiPremiums");
                }
            }
            refused.addAll(pastTheYearToDate(e, employee, path, refused));
        }
        return refused;
    }

    /**
     * The year's entries (payments the year to date holds) past what it says their pays required: an entry's EI is of
     * D1 (what the earlier pays required, deducted or not: EI Act s. 82(2), s. 67), its C of D and its C2 of D2, so the
     * year's entries together are at most each. Each figure is refused once, on the entry, in the request's order, that
     * first takes the year's running total past the year to date's; an entry refused at its date ({@code refused}: on
     * or after the first pay, of no year to date) isn't counted. Only where a year to date shows earlier pays: else the
     * year's entries are refused at their dates.
     */
    private static List<String> pastTheYearToDate(Employer e, Employee employee, String path, List<String> refused) {
        var past = new ArrayList<String>();
        if (!earlierPays(employee)) {
            return past;
        }
        YearToDate before = employee.opening();
        BigDecimal cpp = BigDecimal.ZERO;
        BigDecimal second = BigDecimal.ZERO;
        BigDecimal ei = BigDecimal.ZERO;
        boolean cppPast = false;
        boolean secondPast = false;
        boolean eiPast = false;
        List<NotRecovered> entries = employee.notRecovered();
        for (int n = 0; n < entries.size(); n++) {
            NotRecovered entry = entries.get(n);
            String q = path + "deductionsNotRecovered[" + n + "].";
            if (entry.payDate().getYear() != e.year().getValue() || refused.contains(q + "payDate")) {
                continue;
            }
            cpp = cpp.add(entry.baseCpp());
            second = second.add(entry.secondCpp());
            ei = ei.add(entry.ei());
            if (!cppPast && cpp.compareTo(before.cpp()) > 0) {
                cppPast = true;
                past.add(q + "cpp");
            }
            if (!secondPast && second.compareTo(before.secondCpp()) > 0) {
                secondPast = true;
                past.add(q + "secondAdditionalCpp");
            }
            if (!eiPast && ei.compareTo(before.ei()) > 0) {
                eiPast = true;
                past.add(q + "eiPremiums");
            }
        }
        return past;
    }

    /**
     * Whether the year to date shows pays in the year before the first given: any remuneration (an earlier pay after
     * an entry's last day would have given its benefit, held then in the year to date, which can't say whether it did).
     */
    private static boolean earlierPays(Employee employee) {
        if (employee.yearToDate() == null) {
            return false;
        }
        BigDecimal paid = employee.opening().remuneration();
        return paid == null || paid.signum() > 0;
    }

    /**
     * The employer's facts of another year than the request's (its pays', else its lapses', {@link #requestYear}): the
     * day it ceased to carry on business, whose 7 days run for what it withheld in the year (Reg. 108(2)), and the day
     * it ceased to have a permanent establishment, whose return is the year's (EHT Act s. 5(2): "before the end of a
     * year"), each a day of the year; the years it was subject to the tax, the years before it (s. 3(4)'s R reads the
     * two years before). A cessation in a later year isn't one in this year (its business and establishment then the
     * whole year's), and one in an earlier year leaves nothing of the year to work.
     */
    static List<String> outsideTheYear(Employer e) {
        var refused = new ArrayList<String>();
        LocalDate business = e.remitting().ceasedBusiness();
        if (business != null && business.getYear() != e.year().getValue()) {
            refused.add("remitting.ceasedBusiness");
        }
        LocalDate establishment = e.healthTax().ceasedEstablishment();
        if (establishment != null && establishment.getYear() != e.year().getValue()) {
            refused.add("payrollTax.ceasedEstablishment");
        }
        // Never null after HealthTax's constructor, which makes a missing one Set.of().
        if (Objects.requireNonNull(e.healthTax().yearsSubjectToTax()).stream().anyMatch(y -> !y.isBefore(e.year()))) {
            refused.add("payrollTax.yearsSubjectToTax");
        }
        return refused;
    }

    /**
     * The employee's own death that can't be (PayrollRequest.Employee's dateOfDeath): given beside pays, which each
     * give it ({@link Employee#deathOfItsOwn}), or, with no pays, outside the request's year (its lapses' year,
     * {@link #requestYear}: a death in another year ends the right to recover then, the benefit that year's); and a pay
     * dated after it that isn't owed at it, on its {@code payDate} (an employee earns nothing after their death: what's
     * paid after it is what was owed at it, T4001).
     */
    static List<String> deathRefused(Employer e) {
        var refused = new ArrayList<String>();
        for (int i = 0; i < e.employees().size(); i++) {
            Employee employee = e.employees().get(i);
            LocalDate death = employee.dateOfDeath();
            boolean withPays = !employee.pays().isEmpty();
            if (death != null
                    && ((withPays && employee.deathOfItsOwn())
                            || (!withPays && death.getYear() != e.year().getValue()))) {
                refused.add("employees[" + i + "].dateOfDeath");
            }
            for (int k = 0; k < employee.pays().size(); k++) {
                Paid paid = employee.pays().get(k);
                if (death != null
                        && !employee.undated()
                        && !paid.owedAtDeath()
                        && paid.date().isAfter(death)) {
                    refused.add("employees[" + i + "].pays[" + k + "].payDate");
                }
            }
        }
        return refused;
    }

    /**
     * A revocation that can't be, on each pay's field: outside the year; beside an election made in the year (s.
     * 12(1.1)(f)); or in a month {@link #lastRevocationMonth} doesn't allow. One given as in effect for the pays beside
     * it is refused on each pay's {@code cppStopped}, the field the revocation's months contradict.
     */
    static List<String> revocationRefused(Employer e) {
        var refused = new ArrayList<String>();
        for (int i = 0; i < e.employees().size(); i++) {
            Employee employee = e.employees().get(i);
            YearMonth revoked = employee.cppElectionRevoked();
            if (revoked == null) {
                continue;
            }
            boolean cannot = revoked.getYear() != e.year().getValue()
                    || employee.cppElectedToStop() != null
                    || revoked.getMonthValue()
                            > lastRevocationMonth(
                                    e.year(), employee.age(), employee.birthDate(), employee.dateOfDeath());
            for (int k = 0; k < employee.pays().size(); k++) {
                String at = "employees[" + i + "].pays[" + k + "].";
                if (cannot) {
                    refused.add(at + "cppElectionRevoked");
                }
                if (employee.cppStopped()) {
                    refused.add(at + "cppStopped");
                }
            }
        }
        return refused;
    }

    /**
     * The last month of {@code year} an election to stop can be revoked in, 0 for none. It's revoked "in the prescribed
     * form" (s. 12(1.1)(a)), CPT30, whose Part B has the employee "at least 65 years of age, but under 70" (to the day
     * before the 70th birthday), and of one made in an earlier year (s. 12(1.1)(e)), so after the year of the first day
     * one can be made, the day after the 65th birthday; without a birth date, at an age reached of 66 to 70. No later
     * than the death's month: a revocation is the employee's own (Part D's certification).
     */
    static int lastRevocationMonth(
            Year year, @Nullable Integer age, @Nullable LocalDate birth, @Nullable LocalDate death) {
        int y = year.getValue();
        int last;
        if (birth == null) {
            int reached = Objects.requireNonNull(age);
            last = reached >= 66 && reached <= 70 ? 12 : 0;
        } else {
            YearMonth under70 = YearMonth.from(birth.plusYears(70).minusDays(1));
            boolean madeBefore = birth.plusYears(65).plusDays(1).getYear() < y;
            last = !madeBefore || under70.getYear() < y ? 0 : under70.getYear() > y ? 12 : under70.getMonthValue();
        }
        if (death != null && death.getYear() <= y) {
            last = death.getYear() < y ? 0 : Math.min(last, death.getMonthValue());
        }
        return last;
    }

    /** The C2 more than its payment's year's maximum second additional contribution (CPP Regulations s. 5.1(3)). */
    private static boolean overTheSecondMaximum(Employer e, NotRecovered entry) {
        Year year = Year.of(entry.payDate().getYear());
        return !year.isBefore(PayrollLaw.FIRST_PUBLISHED)
                && entry.secondCpp()
                                .compareTo(PayrollModel.tables(probe(year, e.inflation()))
                                        .maximumSecondCpp(12))
                        > 0;
    }

    /** The CPP ({@code cpp}) or EI amount more than the maximum of its payment's year, worked as that year's. */
    private static boolean overTheMaximum(Employer e, NotRecovered entry, boolean cpp) {
        Year year = Year.of(entry.payDate().getYear());
        if (year.isBefore(PayrollLaw.FIRST_PUBLISHED)) {
            return false;
        }
        Tables t = PayrollModel.tables(probe(year, e.inflation()));
        return cpp
                ? entry.baseCpp().compareTo(t.maximumCpp(12)) > 0
                : entry.ei().compareTo(t.maximumPremium()) > 0;
    }

    /**
     * Undated pays as the request dates them (PayPeriodRequest's payDate: "one pay each 12/P months from January"): the
     * year's k-th pay on the first of month 12k/P + 1 (T4127's P the year's pays, {@code p}: the frequency's, a ten
     * months' employee's or an hourly or daily employee's given, no schedule to count 53 weekly periods from), so a
     * weekly or semi-monthly year pays several in a month; the listed pays the year's first, or, after a year to date,
     * its last (PayrollRequest's yearToDate: "Undated pays after it are the year's last").
     */
    static List<LocalDate> undatedDates(Year year, int p, int listed, boolean afterYearToDate) {
        int from = afterYearToDate ? Math.max(0, p - listed) : 0;
        var dates = new ArrayList<LocalDate>();
        for (int k = from; k < from + listed; k++) {
            dates.add(LocalDate.of(year.getValue(), Math.min(12, k * 12 / p + 1), 1));
        }
        return dates;
    }

    /** The employee with each undated pay at its date ({@link #undatedDates}), in the order given. */
    static Employee dated(Year year, Employee e) {
        List<LocalDate> dates = undatedDates(year, periods(e, year), e.pays().size(), e.yearToDate() != null);
        var pays = new ArrayList<Paid>();
        for (int k = 0; k < e.pays().size(); k++) {
            pays.add(e.pays().get(k).toBuilder().date(dates.get(k)).build());
        }
        return e.toBuilder().pays(pays).build();
    }

    /**
     * What a pay's fields say that can't be: a bonus's non-cash part more than the bonus (the part is "of the bonus",
     * so no more of it than there is); the premiums the employer pays the plan itself more than the contributions they
     * are of (F, F3) or the benefit they're paid as (the taxable benefits, the bonus's non-cash part), refused on the
     * premiums; a period's regular remuneration paid on another day where s. 103(2)(a)(i) can't read it ({@link
     * #periodRegularRefused}).
     */
    static List<String> overTheBonus(Employer e) {
        var refused = new ArrayList<String>();
        for (int i = 0; i < e.employees().size(); i++) {
            List<Paid> pays = e.employees().get(i).pays();
            for (int k = 0; k < pays.size(); k++) {
                Paid paid = pays.get(k);
                String at = "employees[" + i + "].pays[" + k + "].";
                BigDecimal nonCash = Objects.requireNonNull(paid.bonusNonCash());
                if (nonCash.compareTo(paid.bonus()) > 0) {
                    refused.add(at + "bonusNonCashBenefit");
                }
                if (more(Objects.requireNonNull(paid.employerPaid()), paid.rpp(), paid.benefits())) {
                    refused.add(at + "employerPaidRegisteredPlanContributions");
                }
                if (more(Objects.requireNonNull(paid.bonusEmployerPaid()), paid.bonusRpp(), nonCash)) {
                    refused.add(at + "bonusEmployerPaidRegisteredPlanContributions");
                }
                if (periodRegularRefused(paid)) {
                    refused.add(at + "payPeriodRegularRemuneration");
                }
            }
        }
        return refused;
    }

    /**
     * A pay's pay period's pay day (CPP Regulations s. 3) given where the pay can't be a payment of that period, each
     * by its field's path: a pay with no date (none to place it in a period), one given as paid off a pay day (none of
     * it the period's ordinary remuneration), one of a frequency with no schedule of pay days ({@link
     * PayrollModel#dated}), or a pay day outside the pay's own period as the request can tell it: in another year
     * (s. 5(6) counts each year's periods apart), before the day paid (a payment after its period's pay day is no
     * payment "on a pay day" of it), or on or after the pay's next date on its frequency from the day paid ({@link
     * #nextOnFrequency}: then the day paid is in an earlier period).
     */
    static List<String> payDayRefused(Employer e) {
        var refused = new ArrayList<String>();
        for (int i = 0; i < e.employees().size(); i++) {
            Employee employee = e.employees().get(i);
            for (int k = 0; k < employee.pays().size(); k++) {
                Paid paid = employee.pays().get(k);
                LocalDate payDay = paid.payDay();
                if (payDay == null) {
                    continue;
                }
                if (employee.undated()
                        || paid.notOnPayDay()
                        || !PayrollModel.dated(employee.frequency())
                        || payDay.getYear() != paid.date().getYear()
                        || payDay.isBefore(paid.date())
                        || !payDay.isBefore(nextOnFrequency(employee.frequency(), paid.date()))) {
                    refused.add("employees[" + i + "].pays[" + k + "].payDay");
                }
            }
        }
        return refused;
    }

    /**
     * The pay's next date on its frequency from {@code date} (PayPeriodRequest's payDay, its constraint's "its next
     * date on the pay's frequency"): days or months on, a semi-monthly pay 15 days on in its month (to the month's end)
     * from the 15th or before, else the next month's day 15 before.
     */
    static LocalDate nextOnFrequency(Frequency f, LocalDate date) {
        return switch (f) {
            case WEEKLY -> date.plusWeeks(1);
            case BIWEEKLY -> date.plusWeeks(2);
            case QUADRI_WEEKLY -> date.plusWeeks(4);
            case SEMI_MONTHLY ->
                date.getDayOfMonth() <= 15
                        ? date.withDayOfMonth(Math.min(date.getDayOfMonth() + 15, date.lengthOfMonth()))
                        : date.plusMonths(1).withDayOfMonth(date.getDayOfMonth() - 15);
            case MONTHLY -> date.plusMonths(1);
            case QUARTERLY -> date.plusMonths(3);
            case SEMI_ANNUALLY -> date.plusMonths(6);
            case YEARLY -> date.plusYears(1);
            case HOURLY, DAILY, TWENTY_TWO_A_YEAR, SEMI_MONTHLY_FOR_TEN_MONTHS, MONTHLY_FOR_TEN_MONTHS ->
                throw new IllegalArgumentException(f + " has no schedule of pay days");
        };
    }

    /**
     * A period's regular remuneration paid on another day given where s. 103(2)(a)(i) can't read it: a pay with no
     * bonus; a retroactive increase (s. 103(3) reads the rates, not the period's pay); a pay with gross pay, arrears
     * or taxable benefits of its own, which is then the period's regular pay ("paid ... in the pay period"), so the
     * request gives the period two.
     */
    private static boolean periodRegularRefused(Paid paid) {
        return paid.periodRegular() != null
                && (paid.bonus().signum() <= 0
                        || paid.nonPeriodic() instanceof NonPeriodic.RetroactiveIncrease
                        || paid.grossPay().signum() > 0
                        || paid.arrears().signum() > 0
                        || paid.benefits().signum() > 0);
    }

    /** Whether the premiums paid the plan are more than the contributions or the benefit they're of. */
    private static boolean more(BigDecimal premiums, BigDecimal contributions, BigDecimal benefit) {
        return premiums.compareTo(contributions) > 0 || premiums.compareTo(benefit) > 0;
    }

    /**
     * The pay periods after a pay, {@code periods}, and of those, {@code covered}, the ones whose pay is contributory
     * salary and wages (CPP Act s. 12(1)).
     */
    record Later(int periods, int covered) {
        static final Later NONE = new Later(0, 0);
    }

    /**
     * The pay periods after the k-th pay's, for what Reg. 103(1) and s. 106(1) "may reasonably be expected": the pay
     * period is the unit (s. 102(1)(c): "the total of ... the payment ... made in the pay period"; s. 106(1)(b): "for a
     * pay period"), so each later period the request lists counts once, however many payments it's paid in, and the
     * k-th pay's own period's later payments never (that period is this pay's). A period is its pay day ({@link
     * Paid#payPeriodPayDay}), joined as {@link #soFar} joins payments: a pay with no date is a unit of its own. A pay
     * given off a pay day ({@link Paid#notOnPayDay}) is no period's (CPP Regulations s. 3: a pay period is "the usual
     * period for which an employee is paid on a pay day"), so no later period, an undated one too. A bonus paid on its
     * own in a period whose regular pay was paid on another day ({@link Paid#periodRegular}) is no later period's pay,
     * that pay being counted already. Of them, those whose pay CPP covers ({@link #contributes}): a period's pay is its
     * first payment listed, by date, the month it's received in (s. 12(1)).
     */
    static Later laterPays(List<Paid> pays, int k, Employee employee, Set<Integer> months) {
        Object own = period(pays, k, employee.undated());
        var later = new LinkedHashMap<Object, Boolean>();
        for (int j = k + 1; j < pays.size(); j++) {
            Paid paid = pays.get(j);
            if (paid.notOnPayDay()) {
                continue;
            }
            Object period = period(pays, j, employee.undated());
            if (Case.bonusPeriodRegular(paid.periodRegular(), paid.bonus(), paid.nonPeriodic()) == null
                    && !period.equals(own)) {
                later.putIfAbsent(period, contributes(employee, months, paid, false));
            }
        }
        int covered = (int) later.values().stream().filter(c -> c).count();
        return new Later(later.size(), covered);
    }

    /** The pay period the j-th pay is a payment of, as {@link #laterPays} tells them apart. */
    private static Object period(List<Paid> pays, int j, boolean undated) {
        Paid paid = pays.get(j);
        return undated || paid.notOnPayDay() ? Integer.valueOf(j) : paid.payPeriodPayDay();
    }

    /**
     * PayrollModel.LaterRate before the k-th pay: the most recent pay period listed before it with regular pay (a
     * payment on a pay day with gross pay or taxable benefits), at its ordinary pay in all, each of its payments listed
     * before the k-th (as a later pay period is, {@link #laterPays}: the period is the unit, s. 102(1)(c), s. 106(1)(b)),
     * as the request directs their deductions; with none, the opening year to date's most recent pay (T4127's I), its
     * deductions none; with neither, nil.
     */
    static PayrollModel.LaterRate laterRate(List<Paid> pays, int k, Employee employee) {
        for (int j = k - 1; j >= 0; j--) {
            Paid paid = pays.get(j);
            if (!paid.notOnPayDay() && paid.grossPay().add(paid.benefits()).signum() > 0) {
                Object period = period(pays, j, employee.undated());
                List<Paid> its = IntStream.range(0, k)
                        .filter(i -> !pays.get(i).notOnPayDay()
                                && period(pays, i, employee.undated()).equals(period))
                        .mapToObj(pays::get)
                        .toList();
                return new PayrollModel.LaterRate(
                        PayrollModel.RegularPay.builder()
                                .grossPay(sumOf(its, Paid::grossPay))
                                .arrears(BigDecimal.ZERO)
                                .benefits(sumOf(its, Paid::benefits))
                                .rpp(sumOf(its, Paid::rpp))
                                .support(sumOf(its, Paid::support))
                                .unionDues(sumOf(its, Paid::unionDues))
                                .enhancedCpp(BigDecimal.ZERO)
                                .build(),
                        sumOf(its, p -> Objects.requireNonNull(p.employerPaid())),
                        paid.eiExempt());
            }
        }
        BigDecimal recent = Objects.requireNonNullElse(employee.opening().mostRecentPay(), BigDecimal.ZERO);
        return new PayrollModel.LaterRate(
                PayrollModel.RegularPay.builder()
                        .grossPay(recent)
                        .arrears(BigDecimal.ZERO)
                        .benefits(BigDecimal.ZERO)
                        .rpp(BigDecimal.ZERO)
                        .support(BigDecimal.ZERO)
                        .unionDues(BigDecimal.ZERO)
                        .enhancedCpp(BigDecimal.ZERO)
                        .build(),
                BigDecimal.ZERO,
                // A lapse after the last pay (k past it) is no pay's, and expects no later pays.
                k < pays.size() && pays.get(k).eiExempt());
    }

    private static BigDecimal sumOf(List<Paid> pays, Function<Paid, BigDecimal> amount) {
        return pays.stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * CPP Regulations s. 5(6)'s "27 bi-weekly or 53 weekly pay periods ending in a year": the employer's schedule's
     * periods whose end falls in the year, counted from one period's end every 7 or 14 days, whether or not the
     * employee was paid in each; the same number is T4127's P ("52 (or 53 where applicable)", chapter 6: "determine the
     * number of pay periods at the start of the year") and Reg. 102(1)(c)'s B ("the maximum number of such pay periods
     * in that year"). A period that ends in the year but is paid in the next counts in this one. So T4001's 2025
     * example 2, a Wednesday's weekly pay in a year beginning on a Wednesday, is in a year of 53 periods, whatever pays
     * its example totals. The schedule is the given period end's, else the first pay on a pay day's; with neither (an
     * undated employee, or only payments off a pay day), the frequency's count.
     */
    static int periods(Employee employee, Year year) {
        if (!PayrollModel.dated(employee.frequency())) {
            return Objects.requireNonNullElse(employee.payPeriodsInYear(), employee.frequency().pays);
        }
        int days = switch (employee.frequency()) {
            case WEEKLY -> 7;
            case BIWEEKLY -> 14;
            default -> 0;
        };
        // A payment off a pay day ends no pay period (s. 3), so it can't set the schedule.
        LocalDate onPayDay = employee.pays().stream()
                .filter(paid -> !paid.notOnPayDay())
                .findFirst()
                .map(Paid::payPeriodPayDay)
                .orElse(null);
        LocalDate end = employee.periodEnd() != null ? employee.periodEnd() : onPayDay;
        if (days == 0 || employee.undated() || end == null) {
            return employee.frequency().pays;
        }
        while (end.getYear() >= year.getValue()) {
            end = end.minusDays(days);
        }
        while (end.getYear() < year.getValue()) {
            end = end.plusDays(days);
        }
        int count = 0;
        for (; end.getYear() == year.getValue(); end = end.plusDays(days)) {
            count++;
        }
        return count;
    }

    /**
     * Reg. 108(1.2): the quotient of the amounts required to be remitted for the year by the months for which they
     * were. A year with no such month has no quotient, so no average: it is neither under $3,000 (s. 108(1.12)(a)) nor
     * $25,000 or more (s. 108(1.1)); s. 108(1.13) is what lets an employer with no years before remit quarterly. The
     * months are the year's months in which any member of the group had amounts to remit, each once ("the number of
     * months in the particular year, not exceeding twelve"); T4001 chapter 8: "the number of months in that year
     * (maximum 12) that you had to make payments in". Given by month, (a)'s aggregate is each amount "required to be
     * remitted ... by the employer or ... by each corporation associated with the corporation", the employer's and the
     * associated corporations' alike, and (b)'s months those for which any of them had an amount; the total's months
     * are others, counted as given.
     */
    static @Nullable BigDecimal average(@Nullable PastYear year) {
        return average(year, null);
    }

    /**
     * The same, an other employer given apart counted where it's associated with the employer in its taxation year
     * ending in {@code associatedIn} (the second calendar year after), or deemed so by Reg. 108(1.3): "in the taxation
     * year and each taxation year ending at any time in the next two following calendar years" after the employer's
     * acquiring its business's property.
     */
    static @Nullable BigDecimal average(@Nullable PastYear year, @Nullable Year associatedIn) {
        if (year == null) {
            return null;
        }
        BigDecimal total = year.required();
        var byMonth = new TreeMap<Integer, BigDecimal>();
        var counted = new ArrayList<>(List.of(year.remitted(), year.associated()));
        for (var other : year.others()) {
            boolean deemedByAcquired = withinDeemedWindow(other.acquired(), associatedIn);
            WoundUp woundUp = other.woundUp();
            boolean deemedByWoundUp =
                    woundUp != null && withinDeemedWindow(woundUp.year(), associatedIn) && woundUpQualifies(woundUp);
            if (other.associated() || deemedByAcquired || deemedByWoundUp) {
                counted.add(other.remitted());
            }
        }
        for (var amounts : counted) {
            for (var entry : amounts.entrySet()) {
                byMonth.merge(entry.getKey(), entry.getValue(), BigDecimal::add);
                total = total.add(entry.getValue());
            }
        }
        int months = year.months()
                + (int) byMonth.values().stream().filter(a -> a.signum() > 0).count();
        if (months == 0) {
            return null;
        }
        return total.divide(BigDecimal.valueOf(Math.min(12, months)), MC);
    }

    /** Reg. 108(1.3): in the acquisition's calendar year and the next two following calendar years. */
    private static boolean withinDeemedWindow(@Nullable Year acquired, @Nullable Year associatedIn) {
        if (associatedIn == null || acquired == null) {
            return false;
        }
        int diff = associatedIn.getValue() - acquired.getValue();
        return diff >= 0 && diff <= 2;
    }

    /**
     * ITA s. 88(1): whether the winding-up qualifies with {@code woundUp.employerId()} as the parent — at least 90% of
     * the issued shares of every class immediately before the winding-up owned by the employer (multiple holdings of
     * the same class aggregated), and every other listed holder dealing at arm's length with the employer (s. 251(1)).
     * Shares of a class no listed holder holds are taken as held at arm's length.
     */
    static boolean woundUpQualifies(WoundUp woundUp) {
        if (woundUp.shareClasses().isEmpty() || woundUp.shareholders().isEmpty()) {
            return false;
        }
        var ownedByClass = new LinkedHashMap<String, BigDecimal>();
        for (WoundUpHolding holding : woundUp.shareholders()) {
            if (holding.holderId().equals(woundUp.employerId())) {
                ownedByClass.merge(holding.shareClassId(), holding.shares(), BigDecimal::add);
            } else if (holding.shares().signum() > 0
                    && woundUp.notAtArmsLengthPersons().contains(holding.holderId())) {
                return false;
            }
        }
        for (WoundUpClass shareClass : woundUp.shareClasses()) {
            BigDecimal owned = ownedByClass.getOrDefault(shareClass.id(), BigDecimal.ZERO);
            if (owned.compareTo(shareClass.issuedShares().multiply(WOUND_UP_THRESHOLD)) < 0) {
                return false;
            }
        }
        return true;
    }

    /** This year's own average for the years after, by the months its pays had amounts to remit in. */
    static @Nullable BigDecimal ownAverage(List<PayResult> payments) {
        var byMonth = new TreeMap<Integer, BigDecimal>();
        for (PayResult p : payments) {
            byMonth.merge(p.date().getMonthValue(), p.remittance(), BigDecimal::add);
        }
        int months = (int) byMonth.values().stream().filter(a -> a.signum() > 0).count();
        BigDecimal total = byMonth.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return average(PastYear.builder().required(total).months(months).build());
    }

    /**
     * The year's type: s. 108(1.1) by the second year before's average, (1.11)'s election by the first year before's,
     * and s. 108(1.12) quarterly where either year's is under $3,000, the employer compliant and remitting so. s.
     * 108(1.1) is "subject to subsection (1.11)" alone, so an employer it reaches remits as it says unless it elects
     * under s. 108(1.11); s. 108(1.12) and (1.13) qualify only s. 108(1)'s monthly remitting, which s. 108(1) makes
     * "subject to subsections (1.1) to (1.13)": quarterly is open to a regular remitter, one by election included.
     */
    static String type(Remitting r, Year year) {
        BigDecimal second = average(r.secondBefore(), year);
        BigDecimal first = average(r.firstBefore(), year.plusYears(1));
        String type = second == null || second.compareTo(THRESHOLD_1) < 0
                ? REGULAR
                : second.compareTo(THRESHOLD_2) < 0 ? THRESHOLD_1_TYPE : THRESHOLD_2_TYPE;
        if (!type.equals(REGULAR) && r.electsPrecedingYear() && first != null) {
            if (first.compareTo(THRESHOLD_1) < 0) {
                type = REGULAR;
            } else if (first.compareTo(THRESHOLD_2) < 0) {
                type = THRESHOLD_1_TYPE;
            }
        }
        boolean small = (first != null && first.compareTo(QUARTERLY_UNDER) < 0)
                || (second != null && second.compareTo(QUARTERLY_UNDER) < 0);
        return type.equals(REGULAR) && r.remitsQuarterly() && r.compliant() && small ? QUARTERLY : type;
    }

    /**
     * Each month's type: the year's, but quarterly in a month a regular remitter is a new employer throughout and
     * remits so (s. 108(1.13)). A new employer ceases to be one at the end of the quarter (s. 108(1.41)) of the first
     * month it doesn't meet s. 108(1.4)(b)'s conditions: they are one set the employer must meet ("(i) ..., (ii) ...
     * and (iii)"), so failing any of them ends it, as T4001 chapter 8 reads it ("If you no longer meet either of these
     * conditions"); the monthly withholding amount (s. 108(1.21)) is what its pays in the month have to remit, the
     * associated corporations' added.
     */
    static Map<Integer, String> monthTypes(Employer e, String type, List<PayResult> payments) {
        var r = e.remitting();
        var types = new TreeMap<Integer, String>();
        Integer from = r.newEmployerFrom();
        int until = 0;
        if (from != null && r.remitsQuarterly() && type.equals(REGULAR)) {
            until = 12;
            for (int m = from; m <= 12; m++) {
                if (!r.compliant() || monthly(m, payments, r).compareTo(NEW_EMPLOYER_UNDER) >= 0) {
                    until = quarterEnd(m);
                    break;
                }
            }
        }
        for (int m = 1; m <= 12; m++) {
            types.put(m, from != null && m >= from && m <= until ? QUARTERLY : type);
        }
        return types;
    }

    private static BigDecimal monthly(int month, List<PayResult> payments, Remitting r) {
        return payments.stream()
                .filter(p -> p.date().getMonthValue() == month)
                .map(PayResult::remittance)
                .reduce(r.associatedMonthly().getOrDefault(month, BigDecimal.ZERO), BigDecimal::add);
    }

    private static int quarterEnd(int month) {
        return (month - 1) / 3 * 3 + 3;
    }

    /**
     * The remittances: each pay's deductions with the employer's CPP and EI on it (CPP Act s. 21(1), EI Act s. 82(1)),
     * by the period its payment date falls in for its month's type (T4001: "based on when an employee is paid"), each
     * due as Reg. 108 (and CPP Regulations s. 8, alike) says. Form PD7A's gross payroll is the period's remuneration in
     * dollars, a quarter's its last month's only: "(dollars only)" (T4001), to the nearest dollar (the owner's
     * convention for a line in dollars).
     */
    static List<Remittance> remittances(
            List<PayResult> payments, Map<Integer, String> types, @Nullable LocalDate ceasedBusiness) {
        var periods = new TreeMap<String, Remittance>();
        for (PayResult p : payments) {
            String type = types.get(p.date().getMonthValue());
            LocalDate[] span = span(type, p.date(), types);
            LocalDate from = span[0];
            LocalDate to = span[1];
            // s. 108(2) reaches what was withheld by the day the employer ceased: its period ends then, and what it
            // pays
            // after is remitted apart.
            if (ceasedBusiness != null && !ceasedBusiness.isBefore(from) && ceasedBusiness.isBefore(to)) {
                if (p.date().isAfter(ceasedBusiness)) {
                    from = ceasedBusiness.plusDays(1);
                } else {
                    to = ceasedBusiness;
                }
            }
            BigDecimal gross = type.equals(QUARTERLY) && p.date().getMonthValue() != to.getMonthValue()
                    ? BigDecimal.ZERO
                    : p.remuneration();
            String key = from + "/" + to;
            Remittance before = periods.get(key);
            periods.put(
                    key,
                    Remittance.builder()
                            .type(type)
                            .from(from)
                            .to(to)
                            .due(ceased(due(type, span[1]), p.date(), ceasedBusiness))
                            .amount(
                                    before == null
                                            ? p.remittance()
                                            : before.amount().add(p.remittance()))
                            .grossPayroll(
                                    before == null
                                            ? gross
                                            : before.grossPayroll().add(gross))
                            .build());
        }
        return periods.values().stream()
                .map(x -> x.toBuilder()
                        .grossPayroll(PayrollModel.dollars(x.grossPayroll()))
                        .build())
                .toList();
    }

    /**
     * The remitting period a payment on {@code date} falls in: a month; a quarter, from its first month remitted
     * quarterly (a new employer's from the month it became one); s. 108(1.1)(a)'s halves or (b)'s four periods.
     */
    static LocalDate[] span(String type, LocalDate date, Map<Integer, String> types) {
        LocalDate first = date.withDayOfMonth(1);
        LocalDate last = date.withDayOfMonth(date.lengthOfMonth());
        int day = date.getDayOfMonth();
        return switch (type) {
            case QUARTERLY -> {
                int end = quarterEnd(date.getMonthValue());
                int start = end - 2;
                while (!QUARTERLY.equals(types.get(start))) {
                    start++;
                }
                yield new LocalDate[] {
                    first.withMonth(start), first.withMonth(end).plusMonths(1).minusDays(1)
                };
            }
            case THRESHOLD_1_TYPE ->
                day <= 15
                        ? new LocalDate[] {first, date.withDayOfMonth(15)}
                        : new LocalDate[] {date.withDayOfMonth(16), last};
            case THRESHOLD_2_TYPE -> {
                int start = day <= 7 ? 1 : day <= 14 ? 8 : day <= 21 ? 15 : 22;
                yield new LocalDate[] {date.withDayOfMonth(start), start == 22 ? last : date.withDayOfMonth(start + 6)};
            }
            default -> new LocalDate[] {first, last};
        };
    }

    /**
     * Reg. 108(1): the 15th of the next month; (1.1)(a) the 25th of the month for its first half, the 10th of the next
     * for its second; (1.1)(b) "the third day, not including a Saturday or holiday, after the end of" the period;
     * (1.12) and (1.13) the 15th of the month after the quarter: the day due, a holiday or not
     * ({@link Remittance#paymentDate} the day s. 26 lets it be paid on).
     */
    static LocalDate due(String type, LocalDate to) {
        return switch (type) {
            case THRESHOLD_1_TYPE ->
                to.getDayOfMonth() == 15
                        ? to.withDayOfMonth(25)
                        : to.plusMonths(1).withDayOfMonth(10);
            case THRESHOLD_2_TYPE -> {
                LocalDate d = to;
                int counted = 0;
                while (counted < 3) {
                    d = d.plusDays(1);
                    if (d.getDayOfWeek() != DayOfWeek.SATURDAY && !holiday(d)) {
                        counted++;
                    }
                }
                yield d;
            }
            default -> to.plusMonths(1).withDayOfMonth(15);
        };
    }

    /**
     * Reg. 108(2): "Where an employer has ceased to carry on business, any amount deducted or withheld ... that has not
     * been remitted ... shall be paid within 7 days of the day when the employer ceased", the day itself not counted
     * (as CPP Regulations s. 8(2)'s "within seven days of ceasing" and SOR/97-33 s. 4(5)'s "within 7 days after the
     * day" put it): the amounts are those withheld on or before that day, unremitted then, so a pay after it keeps its
     * own day; one before it is due by then where its own day is later.
     */
    static LocalDate ceased(LocalDate due, LocalDate paid, @Nullable LocalDate ceasedBusiness) {
        if (ceasedBusiness == null || paid.isAfter(ceasedBusiness)) {
            return due;
        }
        LocalDate within = ceasedBusiness.plusDays(7);
        return within.isBefore(due) ? within : due;
    }

    /** Interpretation Act s. 26: the day, or the next following that is not a holiday. */
    static LocalDate notAHoliday(LocalDate day) {
        LocalDate d = day;
        while (holiday(d)) {
            d = d.plusDays(1);
        }
        return d;
    }

    /**
     * Interpretation Act s. 35(1) "holiday", the days it names throughout Canada: Sunday, New Year's Day, Good Friday,
     * Easter Monday, Victoria Day (Holidays Act s. 4), Canada Day (July 2 when July 1 is a Sunday, s. 2), Labour Day,
     * the National Day for Truth and Reconciliation, Thanksgiving (the second Monday in October, appointed by the
     * proclamation of January 31, 1957 for each year), Remembrance Day and Christmas Day. The Sovereign's birthday is
     * Victoria Day by proclamation (SI/2023-15), adding no day. A day named that falls on a Sunday moves nowhere but
     * Canada Day: the Act names the day, not a day off in lieu. The days of (a) and (b), a province's or a
     * municipality's own proclamations and non-juridical days, are facts the request can't say (the class's Javadoc).
     */
    static boolean holiday(LocalDate d) {
        return PayrollLaw.FEDERAL_HOLIDAYS.isHoliday(d);
    }

    /** Easter Sunday in the Gregorian calendar (the anonymous Gregorian computus). */
    static LocalDate easter(int year) {
        return PayrollLaw.easter(year);
    }

    /**
     * The employer's exemption: nil where it isn't eligible, its own alone, or in groups the lesser of what the groups
     * not over their thresholds allocate it and its own.
     */
    private static BigDecimal exemption(HealthTax h, BigDecimal own, BigDecimal days) {
        if (!h.eligible()) {
            return BigDecimal.ZERO;
        }
        if (h.groups().isEmpty()) {
            return own;
        }
        BigDecimal allocated = BigDecimal.ZERO;
        for (Group g : h.groups()) {
            BigDecimal highest = g.highestDays() == null ? days : BigDecimal.valueOf(g.highestDays());
            if (g.remuneration().compareTo(EHT_THRESHOLD.multiply(highest).divide(days, MC)) <= 0) {
                allocated = allocated.add(g.allocated());
            }
        }
        return allocated.min(own);
    }

    /**
     * EHT Act ss. 2(2), 2.1. The exemption threshold is s. 2.1(7)'s $5,000,000 × D/E and the exemption s. 2.1(2)'s A ×
     * B/C, both unrounded (the Act rounds neither), nil over the threshold (s. 2.1(5)) or for an employer not eligible
     * (s. 2.1(1)(b)). One in a group of associated employers has the lesser of what its groups allocate it and its
     * own s. 2.1(2) amount (s. 2.1(4.0.1)); a group whose aggregate is over its threshold, the highest of its members'
     * (s. 2.1(8.1)), allocates nil (s. 2.1(4.0.3)), and nothing allocated is nil (s. 2.1(4.0.4)). What the group may
     * allocate in all is its total available, the highest s. 2.1(2) amount of the members given (s. 2.1(4.0.2)); an
     * agreement allocating more in all, the employer's and the members' together, isn't one the Act provides for, so is
     * refused. The rate is the employer's own total
     * Ontario remuneration's, not the group's (s. 2(2)).
     */
    static HealthTaxYear healthTax(
            Employer e, Tables t, BigDecimal remuneration, Map<Integer, BigDecimal> paidByMonth) {
        var h = e.healthTax();
        BigDecimal days = BigDecimal.valueOf(e.year().length());
        // B: the days it has a permanent establishment in Ontario, none after the one it ceased to.
        LocalDate ceased = h.ceasedEstablishment();
        BigDecimal establishment = h.establishmentDays() != null
                ? BigDecimal.valueOf(h.establishmentDays())
                : ceased != null ? BigDecimal.valueOf(ceased.getDayOfYear()) : days;
        BigDecimal threshold = EHT_THRESHOLD.multiply(establishment).divide(days, MC);
        BigDecimal own = remuneration.compareTo(threshold) <= 0
                ? t.ehtExemption().multiply(establishment).divide(days, MC)
                : BigDecimal.ZERO;
        BigDecimal exemption = exemption(h, own, days);
        // The return's line 2 as the employer writes it, in dollars and cents (2272E's figures are), so line 3 and the
        // instalments' E read it; line 5, line 3 × line 4, likewise to the cent: the Act rounds neither.
        BigDecimal written = PayrollModel.cents(exemption);
        BigDecimal rate = PayrollModel.ehtRate(remuneration);
        List<@Nullable BigDecimal> available = h.groups().stream()
                .map(g -> totalAvailable(t, days, g, h.eligible() ? own : BigDecimal.ZERO))
                .map(a -> a == null ? null : PayrollModel.dollars(a))
                .toList();
        LocalDate dueDate = returnDueDate(e.year(), ceased);
        return HealthTaxYear.builder()
                .remuneration(remuneration)
                .exemption(written)
                .threshold(threshold)
                .rate(rate)
                .tax(PayrollModel.cents(
                        rate.multiply(remuneration.subtract(written).max(BigDecimal.ZERO))))
                .dueDate(dueDate)
                .due(returnDue(e.year(), ceased))
                .instalments(instalments(e, remuneration, written, paidByMonth, dueDate))
                .totalAvailable(available)
                // One not eligible is in no group (s. 2.1(0.1)), so no agreement of its to refuse: its exemption is
                // nil.
                .refused(refused(h, remuneration, available))
                .build();
    }

    /**
     * A group's remuneration is its eligible members' together, the employer's included where it's eligible (s. 2.1's
     * associated employers' total Ontario remuneration): one under them is refused first, as nothing else can be read
     * from it; else the agreements allocating more than their total available.
     */
    private static List<String> refused(HealthTax h, BigDecimal remuneration, List<@Nullable BigDecimal> available) {
        var under = new ArrayList<String>();
        for (int j = 0; j < h.groups().size(); j++) {
            Group g = h.groups().get(j);
            BigDecimal members = g.members().stream()
                    .filter(Member::eligible)
                    .map(Member::remuneration)
                    .reduce(h.eligible() ? remuneration : BigDecimal.ZERO, BigDecimal::add);
            if (g.remuneration().compareTo(members) < 0) {
                under.add("payrollTax.groups[" + j + "].remuneration");
            }
        }
        if (!under.isEmpty()) {
            return under;
        }
        return h.eligible() ? overAvailable(h.groups(), available) : List.of();
    }

    /**
     * The groups whose members are all given and whose agreement allocates more in all than their total available, by
     * the request's field; without them what it allocates in all isn't known.
     */
    private static List<String> overAvailable(List<Group> groups, List<@Nullable BigDecimal> available) {
        var refused = new ArrayList<String>();
        for (int j = 0; j < groups.size(); j++) {
            Group g = groups.get(j);
            BigDecimal most = available.get(j);
            BigDecimal allocated = g.members().stream().map(Member::allocated).reduce(g.allocated(), BigDecimal::add);
            if (!g.members().isEmpty() && most != null && allocated.compareTo(most) > 0) {
                refused.add("payrollTax.groups[" + j + "].allocated");
            }
        }
        return refused;
    }

    /**
     * s. 2.1(4.0.2), (4.0.3): what a group may allocate in all, nil over the group's threshold, else the highest s.
     * 2.1(2) amount any member would have alone (the employer's {@code own}; an ineligible member none), each A × B/C
     * within its own threshold (s. 2.1(7)), nil over it (s. 2.1(5)); not known (null) under the threshold where the
     * group's other members aren't given.
     */
    private static @Nullable BigDecimal totalAvailable(Tables t, BigDecimal days, Group g, BigDecimal own) {
        BigDecimal highest = g.highestDays() == null ? days : BigDecimal.valueOf(g.highestDays());
        if (g.remuneration().compareTo(EHT_THRESHOLD.multiply(highest).divide(days, MC)) > 0) {
            return BigDecimal.ZERO;
        }
        if (g.members().isEmpty()) {
            return null;
        }
        BigDecimal available = own;
        for (Member m : g.members()) {
            BigDecimal b = m.days() == null ? days : BigDecimal.valueOf(m.days());
            if (m.eligible()
                    && m.remuneration().compareTo(EHT_THRESHOLD.multiply(b).divide(days, MC)) <= 0) {
                available = available.max(t.ehtExemption().multiply(b).divide(days, MC));
            }
        }
        return available;
    }

    /**
     * s. 3(4)(a)'s "first or second consecutive year in which the employer is subject to tax" and (b)'s "after the
     * first two consecutive years": the employer's first two consecutive years subject to the tax are one pair, the
     * first; the year is past them once both years of a consecutive pair are before last year's end, else among them.
     */
    static boolean firstOrSecondYear(Year year, @Nullable Set<Year> before) {
        if (before == null) {
            return true;
        }
        for (Year first : before) {
            Year second = first.plusYears(1);
            if (second.isBefore(year) && before.contains(second)) {
                return false;
            }
        }
        return true;
    }

    /**
     * EHT Act s. 3: over $1,200,000 for the year (s. 3(1) para. 2, (2)(a.1)), an instalment on February 15 of the year
     * and the 15th of each of the following 11 months (Reg. 319 s. 2), omitting any instalment whose statutory due date
     * falls after the return's due date (s. 5(2), (11); Reg. 319 s. 3(2)), a day on an Ontario holiday run to the next
     * (Legislation Act, 2006 s. 89(1)); each P = (S − E) × R (s. 3(4)): S the remuneration paid during the month last
     * ending before its day, so February 15's January's, January 15's of the next year December's; E the exemption
     * not deducted from the earlier instalments, up to S (s. 3(4.01)); R the s. 2(2) rate on the year's estimate in its
     * first two years subject to the tax ((a)), else on last year's ((b)).
     * An instalment of nil is none to pay, so not listed. The rest of the tax is paid with the return (s. 5(11)).
     */
    static List<HealthTaxInstalment> instalments(
            Employer e,
            BigDecimal remuneration,
            BigDecimal exemption,
            Map<Integer, BigDecimal> paidByMonth,
            LocalDate returnDueDate) {
        var instalments = new ArrayList<HealthTaxInstalment>();
        if (remuneration.compareTo(EHT_INSTALMENTS_OVER) <= 0) {
            return instalments;
        }
        var h = e.healthTax();
        BigDecimal base = firstOrSecondYear(e.year(), h.yearsSubjectToTax())
                ? h.estimatedRemuneration()
                : h.priorYearRemuneration();
        BigDecimal rate = PayrollModel.ehtRate(base == null ? remuneration : base);
        BigDecimal left = exemption;
        for (int month = 1; month <= 12; month++) {
            LocalDate due = e.year().atMonth(month).plusMonths(1).atDay(15);
            if (due.isAfter(returnDueDate)) {
                break;
            }
            BigDecimal s = paidByMonth.getOrDefault(month, BigDecimal.ZERO);
            BigDecimal deducted = left.min(s);
            left = left.subtract(deducted);
            BigDecimal p = PayrollModel.cents(s.subtract(deducted).multiply(rate));
            if (p.signum() > 0) {
                LocalDate payable = due;
                while (ontarioHoliday(payable)) {
                    payable = payable.plusDays(1);
                }
                instalments.add(HealthTaxInstalment.builder()
                        .due(due)
                        .paymentDate(payable)
                        .amount(p)
                        .build());
            }
        }
        return instalments;
    }

    /**
     * The instalments for the year due on or before the return's statutory due date (s. 5(2), (11); Reg. 319 ss. 2,
     * 3(2)): what the return remits is the tax less them all, "the unpaid balance of tax ... to which the return
     * relates" (s. 5(11)).
     */
    static BigDecimal instalmentsPaid(HealthTaxYear h) {
        return h.instalments().stream().map(HealthTaxInstalment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The day the Act names, before a holiday runs it on ({@link #returnDue}). */
    static LocalDate returnDueDate(Year year, @Nullable LocalDate ceased) {
        return ceased != null && ceased.isBefore(year.atMonth(12).atDay(31))
                ? ceased.plusDays(40)
                : year.plusYears(1).atMonth(3).atDay(15);
    }

    /**
     * EHT Act s. 5(1) and Reg. 319 s. 3(1)(b): March 15 of the next year; s. 5(2) and Reg. 319 s. 3(2): "within forty
     * days after the employer ceases to have the permanent establishment" where it ceases "before the end of a year"
     * (its last day before December 31), "after a specified day" excluding the day (Legislation Act, 2006 s. 89(5));
     * a day on an Ontario holiday runs to the next that isn't (s. 89(1)).
     */
    static LocalDate returnDue(Year year, @Nullable LocalDate ceased) {
        LocalDate due = returnDueDate(year, ceased);
        while (ontarioHoliday(due)) {
            due = due.plusDays(1);
        }
        return due;
    }

    /**
     * Legislation Act, 2006 s. 88(2) to (5): Sunday, New Year's Day (and the Monday after when it's a Sunday), Family
     * Day (the third Monday in February, Employment Standards Act, 2000 s. 1(1)), Good Friday, Easter Monday, Victoria
     * Day, Canada Day (July 2 when July 1 is a Sunday), Labour Day, Thanksgiving Day, Remembrance Day, Christmas Day,
     * Boxing Day, and the Monday or Tuesday after a Christmas on a Saturday or Sunday. Victoria Day and Thanksgiving
     * are the federal days ({@link #holiday}). Para. 12's proclaimed days are facts the request can't say.
     */
    static boolean ontarioHoliday(LocalDate d) {
        return PayrollLaw.ONTARIO_HOLIDAYS.isHoliday(d);
    }

    /**
     * The year's figures by the response's JSON paths (docs/api.md): each pay's stub, each employee's T4, the T4
     * Summary, the remitting, the remittances (Form PD7A's vouchers) and the payroll tax.
     */
    static Map<String, String> paths(PayrollYear y) {
        if (!y.refused().isEmpty()) {
            return Map.of(
                    "refused", String.join(",", y.refused().stream().sorted().toList()));
        }
        if (!y.healthTax().refused().isEmpty()) {
            return Map.of("refused", String.join(",", y.healthTax().refused()));
        }
        var out = new LinkedHashMap<String, String>();
        for (int i = 0; i < y.employees().size(); i++) {
            EmployeeYear employee = y.employees().get(i);
            String prefix = "employees[" + i + "].";
            out.put(prefix + "payPeriods", String.valueOf(employee.periods()));
            for (int k = 0; k < employee.pays().size(); k++) {
                stub(
                        out,
                        prefix + "pays[" + k + "].",
                        employee.periods(),
                        employee.pays().get(k));
            }
            T4 t4 = employee.t4();
            out.put(prefix + "t4.provinceOfEmployment", "ON");
            out.put(prefix + "t4.employmentIncome", PayrollModel.money(t4.box14()));
            out.put(prefix + "t4.cpp", PayrollModel.money(t4.box16()));
            out.put(prefix + "t4.secondAdditionalCpp", PayrollModel.money(t4.box16A()));
            out.put(prefix + "t4.eiPremiums", PayrollModel.money(t4.box18()));
            out.put(prefix + "t4.rppContributions", PayrollModel.money(t4.box20()));
            out.put(prefix + "t4.incomeTaxDeducted", PayrollModel.money(t4.box22()));
            out.put(prefix + "t4.insurableEarnings", PayrollModel.money(t4.box24()));
            out.put(prefix + "t4.pensionableEarnings", PayrollModel.money(t4.box26()));
            out.put(prefix + "t4.unionDues", PayrollModel.money(t4.box44()));
            out.put(prefix + "t4.cppExempt", String.valueOf(t4.cppExempt()));
            out.put(prefix + "t4.eiExempt", String.valueOf(t4.eiExempt()));
            out.put(prefix + "t4.otherTaxableBenefits", PayrollModel.money(t4.code40()));
            var t1 = employee.t1();
            if (t1 != null) {
                out.put(prefix + "t1.totalPayable", PayrollModel.money(t1.totalPayable()));
                out.put(prefix + "t1.cppOverpayment", PayrollModel.money(t1.cppOverpayment()));
                out.put(prefix + "t1.eiOverpayment", PayrollModel.money(t1.eiOverpayment()));
                out.put(prefix + "t1.refund", PayrollModel.money(t1.refund()));
                out.put(prefix + "t1.balanceOwing", PayrollModel.money(t1.balanceOwing()));
            }
            out.put(prefix + "eiPremiumsNotDeducted", PayrollModel.money(t4.eiNotDeducted()));
            out.put(
                    prefix + "eiPremiumsRecoveredYearBefore",
                    PayrollModel.money(eiRecoveredOfTheYearBefore(employee.pays())));
            for (int n = 0; n < employee.notRecovered().size(); n++) {
                NotRecovered left = employee.notRecovered().get(n);
                String q = prefix + "deductionsNotRecovered[" + n + "].";
                out.put(q + "payDate", left.payDate().toString());
                out.put(q + "cpp", PayrollModel.money(left.baseCpp()));
                out.put(q + "secondAdditionalCpp", PayrollModel.money(left.secondCpp()));
                out.put(q + "eiPremiums", PayrollModel.money(left.ei()));
            }
        }
        t4Summary(out, y);
        out.put("remitting.type", y.type());
        BigDecimal average = y.averageMonthlyWithholding();
        if (average != null) {
            out.put("remitting.averageMonthlyWithholding", PayrollModel.money(average));
        }
        var remitted = new TreeMap<Integer, BigDecimal>();
        y.employees()
                .forEach(employee -> employee.pays()
                        .forEach(p -> remitted.merge(p.date().getMonthValue(), p.remittance(), BigDecimal::add)));
        remitted.entrySet().stream()
                .filter(m -> m.getValue().signum() != 0)
                .forEach(m -> out.put("remitting.remitted." + m.getKey(), PayrollModel.money(m.getValue())));
        for (int j = 0; j < y.remittances().size(); j++) {
            Remittance r = y.remittances().get(j);
            String p = "remittances[" + j + "].";
            out.put(p + "type", r.type());
            out.put(p + "periodStart", r.from().toString());
            out.put(p + "periodEnd", r.to().toString());
            out.put(p + "dueDate", r.due().toString());
            out.put(p + "paymentDate", r.paymentDate().toString());
            out.put(p + "amountPaid", PayrollModel.money(r.amount()));
            out.put(p + "grossPayroll", PayrollModel.money(r.grossPayroll()));
            out.put(p + "numberOfEmployees", String.valueOf(r.employees()));
        }
        var h = y.healthTax();
        out.put("payrollTax._type", "ON");
        out.put(
                "payrollTax.taxableRemuneration",
                PayrollModel.money(h.remuneration().subtract(h.exemption()).max(BigDecimal.ZERO)));
        out.put("payrollTax.remuneration", PayrollModel.money(h.remuneration()));
        out.put("payrollTax.exemptionThreshold", PayrollModel.money(h.threshold()));
        out.put("payrollTax.exemption", PayrollModel.money(h.exemption()));
        out.put("payrollTax.rate", h.rate().stripTrailingZeros().toPlainString());
        out.put("payrollTax.tax", PayrollModel.money(h.tax()));
        out.put("payrollTax.due.dueDate", h.dueDate().toString());
        out.put("payrollTax.due.paymentDate", h.due().toString());
        out.put("payrollTax.instalmentsPaid", PayrollModel.money(instalmentsPaid(h)));
        out.put("payrollTax.balanceDue", PayrollModel.money(h.tax().subtract(instalmentsPaid(h))));
        for (int j = 0; j < h.totalAvailable().size(); j++) {
            var available = h.totalAvailable().get(j);
            if (available != null) {
                out.put("payrollTax.groups[" + j + "].totalAvailableExemptionAmount", PayrollModel.money(available));
            }
        }
        for (int j = 0; j < h.instalments().size(); j++) {
            var instalment = h.instalments().get(j);
            out.put(
                    "payrollTax.instalments[" + j + "].dueDate",
                    instalment.due().toString());
            out.put(
                    "payrollTax.instalments[" + j + "].paymentDate",
                    instalment.paymentDate().toString());
            out.put("payrollTax.instalments[" + j + "].amount", PayrollModel.money(instalment.amount()));
        }
        return out;
    }

    /**
     * A pay's stub (PayrollCalculator.PayPeriodDeductions): T4127's I (the pay's gross, arrears and taxable benefits:
     * "Gross remuneration for the pay period. This includes ... taxable benefits"), B, F, F3, F2, U1, PI and IE as the
     * pay has them, its deductions, and what the pay costs and leaves in cash (the response's netPay and employerCost,
     * the planner's: what's paid in cash, its gross pay and bonus, its taxable benefits and the bonus's non-cash part
     * not). The deductions are what's taken from the cash: of F and F3, the premiums the employer pays the plan itself
     * as the benefit (T4130) aren't, so the net pay is the cash less what's deducted from it, and they're of the
     * employer's cost, paid to the plan.
     */
    private static void stub(Map<String, String> out, String p, int periods, PayResult result) {
        Pay pay = result.pay();
        Paid paid = result.paid();
        Cash cash = result.cash();
        BigDecimal i = result.remuneration().subtract(paid.bonus());
        BigDecimal gross = paid.grossPay().add(paid.arrears());
        BigDecimal deductions = cash == null
                ? pay.cpp()
                        .add(pay.secondCpp())
                        .add(pay.ei())
                        .add(pay.incomeTax())
                        .add(fromTheCash(paid))
                : cash.cash()
                        .subtract(leftAfterSource(cash, pay))
                        .add(fromTheCash(paid))
                        .add(cash.recovered());
        out.put(p + "payDate", result.date().toString());
        out.put(p + "paysPerYear", String.valueOf(periods));
        out.put(p + "grossPay", PayrollModel.money(i));
        out.put(p + "bonus", PayrollModel.money(paid.bonus()));
        out.put(p + "registeredPlanContributions", PayrollModel.money(paid.rpp()));
        out.put(p + "bonusRegisteredPlanContributions", PayrollModel.money(paid.bonusRpp()));
        out.put(p + "supportPayments", PayrollModel.money(paid.support()));
        out.put(p + "unionDues", PayrollModel.money(paid.unionDues()));
        out.put(p + "pensionableEarnings", PayrollModel.money(pay.pensionable()));
        out.put(p + "insurableEarnings", PayrollModel.money(pay.insurable()));
        out.put(p + "cpp", PayrollModel.money(pay.cpp()));
        out.put(p + "secondAdditionalCpp", PayrollModel.money(pay.secondCpp()));
        out.put(p + "eiPremiums", PayrollModel.money(pay.ei()));
        out.put(p + "enhancedCpp", PayrollModel.money(pay.f5a()));
        out.put(p + "bonusEnhancedCpp", PayrollModel.money(pay.f5b()));
        out.put(p + "bonusTax", PayrollModel.money(pay.bonusTax()));
        out.put(p + "employerCpp", PayrollModel.money(pay.employerCpp()));
        out.put(p + "employerEi", PayrollModel.money(pay.employerEi()));
        out.put(p + "incomeTax", PayrollModel.money(result.incomeTax()));
        payTax(out, p + "tax.", pay, paid);
        out.put(p + "totalDeductions", PayrollModel.money(deductions));
        out.put(p + "netPay", PayrollModel.money(gross.add(paid.cashBonus()).subtract(deductions)));
        out.put(p + "remittance", PayrollModel.money(result.remittance()));
        BigDecimal cost = gross.add(paid.cashBonus())
                .add(paid.paidToThePlan())
                .add(pay.employerCpp())
                .add(pay.employerEi());
        out.put(
                p + "employerCost",
                PayrollModel.money(
                        cash == null ? cost : cost.add(cash.notDeducted()).subtract(cash.recovered())));
        if (cash != null) {
            pastTheCash(out, p, cash);
        }
    }

    /**
     * The stub's figures of what its cash couldn't bear (s. 153(1), s. 227(8)'s "amount that should have been deducted
     * or withheld"; CPP Act s. 21(2), (4); EI Act s. 82(4), (6)), what it recovered of earlier payments (s. 21(4), s.
     * 82(6)), and the earlier payments' amounts lapsed into its benefit (ITA s. 6(1)(a)).
     */
    private static void pastTheCash(Map<String, String> out, String p, Cash cash) {
        out.put(p + "incomeTaxNotWithheld", PayrollModel.money(cash.taxNotWithheld()));
        out.put(p + "cppNotDeducted", PayrollModel.money(cash.cppNotDeducted()));
        out.put(p + "secondAdditionalCppNotDeducted", PayrollModel.money(cash.secondNotDeducted()));
        out.put(p + "eiPremiumsNotDeducted", PayrollModel.money(cash.eiNotDeducted()));
        out.put(p + "registeredPlanContributionsNotDeducted", PayrollModel.money(cash.rppNotDeducted()));
        out.put(p + "bonusRegisteredPlanContributionsNotDeducted", PayrollModel.money(cash.bonusRppNotDeducted()));
        out.put(p + "supportPaymentsNotDeducted", PayrollModel.money(cash.supportNotDeducted()));
        out.put(p + "unionDuesNotDeducted", PayrollModel.money(cash.unionDuesNotDeducted()));
        recovered(out, p + "cppRecovered.", cash.cppRecovered());
        recovered(out, p + "eiPremiumsRecovered.", cash.eiRecovered());
        for (int n = 0; n < cash.lapsed().size(); n++) {
            recovered(
                    out,
                    p + "deductionsNotRecoveredBenefit[" + n + "].",
                    cash.lapsed().get(n));
        }
    }

    private static void recovered(Map<String, String> out, String p, @Nullable Recovered r) {
        if (r != null) {
            out.put(p + "payDate", r.payDate().toString());
            out.put(p + "amount", PayrollModel.money(r.amount()));
            if (r.lastDay() != null) {
                out.put(p + "lastDay", r.lastDay().toString());
            }
        }
    }

    /**
     * The pay's tax as T4127 and the Regulations work it (IncomeTaxWithholding's PayTax): A, the federal part's
     * determination (s. 102(1)'s notional remuneration and tax, or s. 106(1)'s expected), the bonus's federal part,
     * Ontario's T4, V1, V2, S and T2, and the period's.
     */
    private static void payTax(Map<String, String> out, String p, Pay pay, Paid paid) {
        var tax = pay.tax();
        var regular = pay.federal().regular();
        BigDecimal notional = regular.notional() ? regular.remuneration() : BigDecimal.ZERO;
        BigDecimal expected = regular.notional() ? BigDecimal.ZERO : regular.remuneration();
        out.put(p + "annualTaxableIncome", PayrollModel.money(tax.a().max(BigDecimal.ZERO)));
        out.put(p + "federalClaim", PayrollModel.money(tax.tc()));
        out.put(p + "notionalRemuneration", PayrollModel.money(notional));
        out.put(p + "notionalTax", PayrollModel.money(regular.notional() ? regular.annualTax() : BigDecimal.ZERO));
        out.put(p + "expectedRemuneration", PayrollModel.money(expected));
        out.put(p + "expectedTax", PayrollModel.money(regular.notional() ? BigDecimal.ZERO : regular.annualTax()));
        out.put(p + "provincialClaim", PayrollModel.money(tax.tcp()));
        out.put(p + "basicProvincialTax", PayrollModel.money(tax.t4()));
        out.put(p + "provincialSurtax", PayrollModel.money(tax.v1()));
        out.put(p + "provincialAdditionalTax", PayrollModel.money(tax.v2()));
        out.put(p + "provincialTaxReduction", PayrollModel.money(tax.s()));
        out.put(p + "provincialTax", PayrollModel.money(tax.t2()));
        out.put(p + "additionalTax", PayrollModel.money(tax.l()));
        out.put(p + "federalPerPay", PayrollModel.money(tax.federalPerPay()));
        out.put(p + "provincialPerPay", PayrollModel.money(tax.provincialPerPay()));
        out.put(p + "perPay", PayrollModel.money(tax.perPay()));
        out.put(p + "bonusTax", PayrollModel.money(pay.bonusTax()));
        out.put(
                p + "annualTaxableIncomeWithBonus",
                PayrollModel.money(paid.bonus().signum() > 0 ? pay.annualTaxableIncomeWithBonus() : BigDecimal.ZERO));
    }

    /**
     * The T4 Summary (RC4120): its slips' boxes added up; the employer's CPP the employees' (CPP Act s. 9: "an amount
     * equal to" the employee's), its second additional contributions on line 27A and the rest on line 27; its EI
     * premiums 1.4 times the employee's (EI Act s. 68): each pay's, and on the year to date's the 1.4 times its
     * premiums to the cent (its pays one by one a fact the request can't say). The Summary is the year's, so what the
     * employer paid and deducted before the first pay given is in it as it is in the slips' boxes. Line 80 the seven
     * lines' total; line 88 the slips.
     */
    private static void t4Summary(Map<String, String> out, PayrollYear y) {
        BigDecimal box14 = BigDecimal.ZERO;
        BigDecimal box16 = BigDecimal.ZERO;
        BigDecimal box16A = BigDecimal.ZERO;
        BigDecimal box18 = BigDecimal.ZERO;
        BigDecimal box20 = BigDecimal.ZERO;
        BigDecimal box22 = BigDecimal.ZERO;
        BigDecimal employerEi = BigDecimal.ZERO;
        for (EmployeeYear employee : y.employees()) {
            box14 = box14.add(employee.t4().box14());
            box16 = box16.add(employee.t4().box16());
            box16A = box16A.add(employee.t4().box16A());
            box18 = box18.add(employee.t4().box18());
            box20 = box20.add(employee.t4().box20());
            box22 = box22.add(employee.t4().box22());
            BigDecimal before = employee.t4()
                    .box18()
                    .subtract(sum(employee.pays(), PayResult::eiDeducted))
                    .subtract(eiRecoveredOfTheYear(employee.pays()))
                    .add(employee.t4().eiHeldNotDeducted());
            employerEi = employerEi
                    .add(sum(employee.pays(), p -> p.pay().employerEi()))
                    .add(PayrollModel.cents(PayrollLaw.EMPLOYER_EI_FACTOR.multiply(before)));
        }
        out.put("t4Summary.employmentIncome", PayrollModel.money(box14));
        out.put("t4Summary.cpp", PayrollModel.money(box16));
        out.put("t4Summary.secondAdditionalCpp", PayrollModel.money(box16A));
        out.put("t4Summary.eiPremiums", PayrollModel.money(box18));
        out.put("t4Summary.employerEi", PayrollModel.money(employerEi));
        out.put("t4Summary.rppContributions", PayrollModel.money(box20));
        out.put("t4Summary.incomeTaxDeducted", PayrollModel.money(box22));
        out.put("t4Summary.employerCpp", PayrollModel.money(box16));
        out.put("t4Summary.employerSecondAdditionalCpp", PayrollModel.money(box16A));
        out.put(
                "t4Summary.totalDeductions",
                PayrollModel.money(box16.add(box16A)
                        .add(box18)
                        .add(employerEi)
                        .add(box22)
                        .add(box16)
                        .add(box16A)));
        out.put("t4Summary.slips", String.valueOf(y.employees().size()));
    }

    /** The employee's case with no pay yet: what every pay shares. */
    static Case base(Year year, BigDecimal inflation, Employee employee) {
        return base(year, inflation, null, employee);
    }

    static Case base(Year year, BigDecimal inflation, @Nullable BigDecimal wageInflation, Employee employee) {
        return probe(year, inflation, wageInflation).toBuilder()
                .frequency(employee.frequency())
                .payPeriodsInYear(employee.payPeriodsInYear())
                .authorized(employee.authorized())
                .northern(employee.northern())
                .age(employee.age())
                .birthDate(employee.birthDate())
                .dateOfDeath(employee.dateOfDeath())
                .pensionableMonths(employee.pensionableMonths())
                .cppElectedToStop(employee.cppElectedToStop())
                .cppElectionRevoked(employee.cppElectionRevoked())
                .disabledMonths(employee.disabledMonths())
                .cppStopped(employee.cppStopped())
                .eiExempt(employee.firstExempt())
                .federalClaim(employee.federalClaim())
                .provincialClaim(employee.provincialClaim())
                .dependants(employee.dependants())
                .additionalTax(employee.additionalTax())
                .build();
    }

    /** A case of no pay in the year: monthly, age 40, nothing deducted or claimed. */
    static Case probe(Year year, BigDecimal inflation) {
        return probe(year, inflation, null);
    }

    static Case probe(Year year, BigDecimal inflation, @Nullable BigDecimal wageInflation) {
        return Case.builder()
                .year(year)
                .inflation(inflation)
                .wageInflation(wageInflation)
                .frequency(Frequency.MONTHLY)
                .grossPay(BigDecimal.ZERO)
                .arrears(BigDecimal.ZERO)
                .bonus(BigDecimal.ZERO)
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(BigDecimal.ZERO)
                .bonusRpp(BigDecimal.ZERO)
                .bonusNonCash(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .authorized(PayrollModel.Authorized.NONE)
                .northern(BigDecimal.ZERO)
                .age(40)
                .disabledMonths(Set.of())
                .additionalTax(BigDecimal.ZERO)
                .ytd(YearToDate.NONE)
                .build();
    }

    private static BigDecimal sum(List<PayResult> pays, Function<PayResult, BigDecimal> amount) {
        return pays.stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
