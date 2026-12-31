package com.jagsits.financial.payroll.specification;

import static com.jagsits.financial.payroll.specification.PayrollLaw.*;

import com.jagsits.financial.common.Ratio;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The payroll calculator's pay written again from the law, never from the engine: one employee's pay in Ontario, what
 * it deducts (CPP, the second additional CPP, EI, income tax) and what the employer pays and remits on it, with the
 * year to date the earlier pays leave; PayrollYearModel works an employer's year from it, and the year's tables are
 * here.
 *
 * <p>The law read, as stored in src/test/resources/law (current to 2026-09-30, Ontario's at their consolidations): the
 * Canada Pension Plan ss. 2(2), 8, 9, 12, 17, 17.1, 18, 18.1, 19, 20 and its Regulations ss. 3, 5, 5.1, 7; the
 * Employment Insurance Act ss. 4, 68, 82(2), 96 and the Insurable Earnings and Collection of Premiums Regulations
 * (SOR/97-33, read at Justice Laws 2026-11-01) ss. 2(3)(a), 3; the Income Tax Act ss. 117, 117.1, 118(1), (1.1), (10),
 * 153(1), (1.1), 227(3) and its Regulations ss. 100, 103, 108(1.1), (1.12), (1.2) and (read at Justice Laws 2026-11-01,
 * current to 2026-09-30) ss. 102, 106 and Schedule I and the Act's s. 60(e.1); Ontario's Taxation Act, 2007 ss. 6, 16,
 * 20, 23 and O. Reg. 138/17 s. 2; the Employer Health Tax Act ss. 1, 2(2), 2.1, 2.1.1. The return's Schedule 8
 * (5000-S8 E (25)) and T2204 E (25), as stored in src/test/resources/forms (read 2026-11-18), for the overpayments.
 *
 * <p>Facts the law asks that a pay's request (PayPeriodRequest) can't say, each taken here as given: the birth month
 * when only an age is given (the request's default: all twelve months from 18 to 69, none otherwise); the enhanced CPP
 * s. 5 deducted from the opening year to date's bonuses, which s. 106(1)'s expected remuneration reads (the request's
 * year to date has T4127's F5BYTD, which the model takes for it; a pay the year's request lists bears its own, {@link
 * Federal#enhancedOnBonus}), and the enhanced CPP deducted from its regular pays, taken as the first additional share
 * of D whole and D2, less F5BYTD; a pay period of the year the request doesn't list, taken as not paid (the owner,
 * 2026-12-16); a retirement pension starting in the year (s. 19(d)), except through the CPP months given; and T4127's
 * K3, LCF and LCP (other credits a tax services office authorizes, labour-sponsored funds).
 */
final class PayrollModel {

    private PayrollModel() {}

    static final MathContext MC = MathContext.DECIMAL64;

    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    /**
     * What the case's non-periodic payment (its {@code bonus}) is in respect of: Reg. 103(1) treats a bonus and a
     * retroactive increase in remuneration alike under $5,000, s. 103(2) and (3) apart above it. The request says it
     * with the pay's bonusType.
     */
    sealed interface NonPeriodic {
        NonPeriodic BONUS = new Bonus();

        record Bonus() implements NonPeriodic {}

        /**
         * s. 103(3)'s "previous rate of remuneration" ({@code previousRate}: the regular pay a period, gross, before
         * the increase; its taxable benefits, pension contribution, union dues, support and the northern and authorized
         * deductions are taken as this pay's) and "the number of pay periods in respect of which the increase in
         * remuneration is retroactive" ({@code periods}).
         */
        record RetroactiveIncrease(BigDecimal previousRate, int periods) implements NonPeriodic {}
    }

    /**
     * Reg. 103(2)(a)(i)'s "regular remuneration paid by the employer to the employee in the pay period in which the
     * [bonus] is paid", for a bonus paid on its own on another day of that period (the period crossing the year's
     * start, its regular pay may be the year before's): that payment as its own pay had it, T4127's I (gross pay,
     * arrears, taxable benefits) and what s. 100(3) took off it (F, U1, F2, and F5A, the enhanced CPP deducted from it,
     * s. 100(3)(e)), each a fact of that payment, as given. s. 100(3.1)'s and s. 153(1.1)'s shares are the period's,
     * which the bonus's pay applies.
     */
    @Builder(toBuilder = true)
    record RegularPay(
            BigDecimal grossPay,
            BigDecimal arrears,
            BigDecimal benefits,
            BigDecimal rpp,
            BigDecimal support,
            BigDecimal unionDues,
            BigDecimal enhancedCpp) {

        /** T4127's I. */
        BigDecimal remuneration() {
            return grossPay.add(arrears).add(benefits);
        }

        /** The payment as s. 100(3) deems it: I less F, U1, F2 and F5A. */
        BigDecimal deemed() {
            return remuneration()
                    .subtract(rpp)
                    .subtract(unionDues)
                    .subtract(support)
                    .subtract(enhancedCpp);
        }
    }

    /**
     * The pay period's payments made before this one on its pay day, this a second or later payment of the period's
     * ordinary remuneration (neither off a pay day): what s. 106(1)'s expected year reads of them, the period being the
     * unit (s. 102(1)(c): "the total of ... the payment ... made in the pay period"; s. 106(1)(b): "for a pay period"),
     * the pays listed after this one at the period's ordinary remuneration in all. What they paid is the year to
     * date's.
     *
     * @param directed their ordinary remuneration and directed deductions in all, as the request directs them: gross
     *     pay, taxable benefits without a lapse's, F, U1 and F2
     * @param employerPaid of {@code directed}'s F, the premiums the employer pays the plan itself
     * @param ytdBefore the year to date before the period's first payment
     */
    @Builder(toBuilder = true)
    record EarlierPayments(RegularPay directed, BigDecimal employerPaid, YearToDate ytdBefore) {}

    /**
     * The rate the later pay periods are expected at (Reg. 103(1), s. 106(1)) for a pay that is no pay period's regular
     * pay: one paid off a pay day, or a bonus or retroactive increase (T4127's bonus, s. 103) paid alone, with no gross
     * pay, arrears or taxable benefits, and no regular pay given for its period. The law says only "may reasonably be
     * expected"; a convention (after T4127's "If I = 0, use the most recent I"): the most recent regular pay period
     * listed before it, at its ordinary pay in all, as the request directs its deductions; with none, the opening year
     * to date's most recent pay; with neither, nil. The pay standing for the later ones stands for their insurable
     * earnings too: one of excluded employment (EI Act s. 5(2)) stands for none, as this pay stands for its own.
     *
     * @param pay its regular remuneration alone, gross pay and taxable benefits, F, U1 and F2
     * @param employerPaid of its F, the premiums the employer pays the plan itself
     * @param eiExempt whether the pay it's taken from is of excluded employment; with no such pay, whether this one is
     */
    record LaterRate(RegularPay pay, BigDecimal employerPaid, boolean eiExempt) {}

    /** How often the employee is paid: T4127's P. */
    enum Frequency {
        HOURLY(2000),
        DAILY(240),
        WEEKLY(52),
        BIWEEKLY(26),
        QUADRI_WEEKLY(13),
        TWENTY_TWO_A_YEAR(22),
        SEMI_MONTHLY(24),
        SEMI_MONTHLY_FOR_TEN_MONTHS(20),
        MONTHLY(12),
        MONTHLY_FOR_TEN_MONTHS(10),
        QUARTERLY(4),
        SEMI_ANNUALLY(2),
        YEARLY(1);

        final int pays;

        Frequency(int pays) {
            this.pays = pays;
        }
    }

    /**
     * What's been deducted this year before the pay (T4127's IYTD, PIYTD, D, D2, D1, B1, F5BYTD, F4, FYTD).
     *
     * @param mostRecentPay the I of the latest earlier pay that had one, which T4127's bonus method takes for a pay
     *     without ("If I = 0, use the most recent I"); empty before any
     * @param bonusesCpp the base and first additional CPP deducted from the earlier bonuses (of D), which T4127's (B1 −
     *     F4 − F5BYTD) "after deducting CPP and EI" reads; empty, their base and first additional rate on them
     * @param bonusesEi the EI premiums deducted from them (of D1), the same way; empty, the year's rate on them
     * @param bonusesCppDeducted of {@code bonusesCpp}, what was deducted from the earlier bonuses, which T4127's floor
     *     on their term (B1 − F4 − F5BYTD "cannot be negative after deducting CPP and EI") reads: Reg. 100(3) deems the
     *     payment "the balance remaining after the deducting or withholding"; empty, all of it
     * @param bonusesEiDeducted of {@code bonusesEi}, what was deducted, the same way; empty, all of it
     * @param registeredPlans the registered plan contributions deducted from the earlier pays' regular pay (FYTD, their
     *     F), which only the return reads (its line 20700 with F4 and the pays'); empty, box 20's less F4, at least nil
     * @param bonusesNonCash of the earlier bonuses, the non-cash benefits, not insurable (SOR/97-33 s. 2(3)(a)), which
     *     s. 106(1)'s expected EI premiums leave out: the year's earlier pays' (a fact a pay's year to date can't say,
     *     nil before the first pay given)
     * @param regularPaid the earlier pays' regular remuneration as s. 100(3) left each as paid (their bonuses apart),
     *     what s. 106(1)'s year reads of what's been paid ({@link #regularPaid(YearToDate, Tables)}); empty, worked
     *     from the year to date's figures, as a pay's request gives them
     * @param insurable the insurable earnings paid ({@link #insurablePaid}); empty, the request's default
     * @param bonusesEnhancedDeducted the enhanced CPP the CPP Regulations (s. 5(3) on the portion that isn't a
     *     qualifying payment, s. 5.1) deducted from the earlier bonuses, which s. 100(3)(e) takes off each as paid
     *     ({@link #expected}): the opening year to date's F5BYTD (a given total) and each listed pay's own ({@link
     *     Federal#enhancedOnBonus}); empty, F5BYTD
     * @param support the support deducted from the earlier pays (s. 100(3)(d), T4127's F2), which s. 106(1)'s year
     *     takes off what's been paid ({@link #regularPaid(YearToDate, Tables, BigDecimal, BigDecimal)}); empty, none
     */
    @Builder(toBuilder = true)
    record YearToDate(
            @Nullable BigDecimal remuneration,
            BigDecimal pensionable,
            BigDecimal cpp,
            BigDecimal secondCpp,
            BigDecimal ei,
            BigDecimal bonuses,
            BigDecimal bonusesEnhancedCpp,
            BigDecimal bonusesRpp,
            @Nullable BigDecimal mostRecentPay,
            @Nullable BigDecimal bonusesCpp,
            @Nullable BigDecimal bonusesEi,
            @Nullable BigDecimal registeredPlans,
            BigDecimal bonusesNonCash,
            @Nullable BigDecimal bonusesCppDeducted,
            @Nullable BigDecimal bonusesEiDeducted,
            @Nullable BigDecimal regularPaid,
            @Nullable BigDecimal insurable,
            @Nullable BigDecimal bonusesEnhancedDeducted,
            @Nullable BigDecimal support,
            @Nullable BigDecimal bonusesPaid) {

        YearToDate(
                @Nullable BigDecimal remuneration,
                BigDecimal pensionable,
                BigDecimal cpp,
                BigDecimal secondCpp,
                BigDecimal ei,
                BigDecimal bonuses,
                BigDecimal bonusesEnhancedCpp,
                BigDecimal bonusesRpp,
                @Nullable BigDecimal mostRecentPay,
                @Nullable BigDecimal bonusesCpp,
                @Nullable BigDecimal bonusesEi,
                @Nullable BigDecimal registeredPlans,
                BigDecimal bonusesNonCash) {
            this(
                    remuneration,
                    pensionable,
                    cpp,
                    secondCpp,
                    ei,
                    bonuses,
                    bonusesEnhancedCpp,
                    bonusesRpp,
                    mostRecentPay,
                    bonusesCpp,
                    bonusesEi,
                    registeredPlans,
                    bonusesNonCash,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }

        static final YearToDate NONE = new YearToDate(
                null,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                null,
                null,
                null,
                null,
                BigDecimal.ZERO);

        /** The enhanced CPP deducted from the earlier bonuses ({@link #bonusesEnhancedDeducted}). */
        BigDecimal bonusesEnhanced() {
            return bonusesEnhancedDeducted == null ? bonusesEnhancedCpp : bonusesEnhancedDeducted;
        }

        /** The support deducted from the earlier pays ({@link #support}). */
        BigDecimal supportPaid() {
            return support == null ? BigDecimal.ZERO : support;
        }

        /** After a pay whose I is {@code i}: its I where it has one, else the most recent before it. */
        @Nullable
        BigDecimal mostRecentAfter(BigDecimal i) {
            return i.signum() > 0 ? i : mostRecentPay;
        }
    }

    /**
     * Deductions a tax services office authorized withholding to allow for (T4127's F1, their total), each on its own
     * line of the return (lines 21400, 22000, 22900, 20800; {@code commissionExpenses} is the s. 8(1)(f) portion of
     * {@code employmentExpenses}, exempt from T691's 50% add-back under s. 127.52(1)(j)(i)).
     */
    @Builder(toBuilder = true)
    record Authorized(
            BigDecimal childCare,
            BigDecimal support,
            BigDecimal employmentExpenses,
            BigDecimal commissionExpenses,
            BigDecimal rrsp) {

        static final Authorized NONE = builder()
                .childCare(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .employmentExpenses(BigDecimal.ZERO)
                .commissionExpenses(BigDecimal.ZERO)
                .rrsp(BigDecimal.ZERO)
                .build();

        Authorized {
            childCare = childCare == null ? BigDecimal.ZERO : childCare;
            support = support == null ? BigDecimal.ZERO : support;
            employmentExpenses = employmentExpenses == null ? BigDecimal.ZERO : employmentExpenses;
            commissionExpenses = commissionExpenses == null ? BigDecimal.ZERO : commissionExpenses;
            rrsp = rrsp == null ? BigDecimal.ZERO : rrsp;
        }

        static Authorized ofSupport(BigDecimal support) {
            return NONE.toBuilder().support(support).build();
        }

        /** T4127's F1 (commissionExpenses is a subset of employmentExpenses, not added again). */
        BigDecimal total() {
            return childCare.add(support).add(employmentExpenses).add(rrsp);
        }

        /** T691 Part 1 line 77: employment expenses other than a commission employee's under s. 8(1)(f). */
        BigDecimal nonCommissionEmploymentExpenses() {
            return employmentExpenses.subtract(commissionExpenses);
        }
    }

    /**
     * One pay as the request has it (T4127's names beside): I is grossPay + arrears + benefits; B bonus; F rpp; F3
     * bonusRpp; F2 support; U1 unionDues; F1 authorized (PR authorizedPaysLeft); HD northern; TC federalClaim; TCP
     * provincialClaim; L additionalTax; Y's dependants.
     *
     * @param bonusNonCash of the bonus, the part that's a non-cash benefit (an employer's contribution to a group RRSP
     *     the employee can't withdraw, T4001): B's under Reg. 103 and pensionable with it (CPP Act s. 12(1), its income
     *     from pensionable employment; Regulations s. 5(3)), not insurable (SOR/97-33 s. 2(3)(a): "earnings does not
     *     include ... any non-cash benefit"), and not paid in cash; whether it's an RRSP premium the employer believes
     *     deductible is F3's (Reg. 100(3)(c)), given apart
     * @param arrears remuneration for an earlier pay period that went unpaid then, paid with this pay ({@link #pay})
     * @param dateOfDeath the employee's death, in the year or before; none by the year's end, empty
     * @param cppElectionRevoked the month an election to stop made in an earlier year is revoked in (CPT30 Part D),
     *     in the case's year where the request is taken; empty, none revoked in the year
     * @param disabledMonths the months excluded from the employee's contributory period by reason of disability (CPP
     *     Act s. 12(1)(b)), a fact the model takes rather than works out (s. 49's months a disability pension is
     *     payable)
     * @param averageMonthlyWithholding the employer's for the second year before (Reg. 108(1.2)); empty, none given
     * @param payrollTaxExemption what an associated group's agreement allocates the employer (EHT s. 2.1(4.0.2))
     * @param payrollTaxGroupRemuneration that group's total Ontario remuneration; each empty, no group given
     * @param periodRegular for a bonus paid on its own, its pay period's regular remuneration paid on another day
     *     ({@link RegularPay}); empty, the pay's own
     * @param regularAlone the pay's regular remuneration alone as the request has it: its gross pay and taxable
     *     benefits without a lapse's benefit, F, U1 and F2 as directed (what s. 106(1)'s other pays repeat, {@link
     *     #periodRegular}); empty, the pay's own gross pay, benefits and directed deductions
     * @param laterRate the regular pay the later pay periods are expected at where the pay is no pay period's own
     *     regular pay ({@link LaterRate}); empty, the pay's own ({@code regularAlone}) or its period's
     * @param recoveredEnhanced the enhanced CPP (ITA s. 60(e.1)) of an earlier payment's CPP this pay recovers, which
     *     Reg. 100(3)(e) takes off the payment it's deducted from as it does the pay's own (its regular remuneration, else
     *     its bonus); empty, none
     * @param notOnPayDay none of the pay's remuneration is ordinary (CPP Regulations s. 3): paid off a pay day, or a
     *     lapse's pay of its own on a day no pay is paid; s. 5(3)'s rate on all of it
     * @param earlierOrdinary the pay period's ordinary remuneration paid before this pay on its pay day (an earlier pay
     *     that day, or the day's pay before a lapse's pay of its own on it): s. 5(2)'s A "for the pay period" paid in
     *     parts; empty, none
     * @param earlierPayments the same payments as s. 106(1)'s expected year reads them ({@link EarlierPayments});
     *     empty, none (a pay that is its period's only payment, or one off a pay day)
     * @param lapsedBenefit of {@code benefits}, the benefit of earlier payments' amounts not recovered that lapse with
     *     this pay (PayrollYearModel): not ordinary remuneration (CPP Regulations s. 3), the contribution owed on an
     *     earlier payment being in respect of that payment's period's employment, not this pay period's, so s. 5(3)'s
     *     with the rest that isn't; empty, none
     * @param employerPaid of {@code rpp} (F), the premiums the employer pays the plan itself (a group RRSP, T4130): F
     *     all the same (Reg. 100(3)(c)), but nothing the cash bears; empty, none
     * @param bonusEmployerPaid the same of {@code bonusRpp} (F3); empty, none
     * @param supportNotDeducted of {@code support} (F2), what the employer didn't deduct: its fact (Reg. 100(3) takes
     *     off the payment what it "deducts or withholds"), at most what's directed; empty, the rule's
     *     (PayrollYearModel's cash)
     * @param unionDuesNotDeducted the same of {@code unionDues} (U1)
     * @param rppNotDeducted the same of {@code rpp} (F) less {@code employerPaid}
     * @param bonusRppNotDeducted the same of {@code bonusRpp} (F3) less {@code bonusEmployerPaid}
     * @param cppNotDeducted of the pay's C as determined (a lapse's benefit's included, a recovery not), what the
     *     employer didn't deduct: its fact (CPP Act s. 21(1) sizes the whole contribution, never the part a short pay
     *     deducts), the regular pay's part deducted first; at most C (more is refused); empty, the rule's
     *     (PayrollYearModel's cash)
     * @param secondNotDeducted the same of C2 (s. 21(1))
     * @param eiNotDeducted the same of the EI premiums (EI Act s. 82(1))
     */
    @Builder(toBuilder = true)
    record Case(
            Year year,
            BigDecimal inflation,
            @Nullable BigDecimal wageInflation,
            Frequency frequency,
            BigDecimal grossPay,
            BigDecimal arrears,
            BigDecimal bonus,
            NonPeriodic nonPeriodic,
            BigDecimal rpp,
            BigDecimal bonusRpp,
            BigDecimal bonusNonCash,
            BigDecimal support,
            BigDecimal unionDues,
            BigDecimal benefits,
            Authorized authorized,
            @Nullable Integer authorizedPaysLeft,
            BigDecimal northern,
            @Nullable Integer age,
            @Nullable LocalDate birthDate,
            @Nullable LocalDate payDate,
            @Nullable LocalDate dateOfDeath,
            @Nullable Integer pensionableMonths,
            @Nullable Integer cppElectedToStop,
            @Nullable YearMonth cppElectionRevoked,
            Set<Integer> disabledMonths,
            boolean cppStopped,
            boolean eiExempt,
            boolean owedAtDeath,
            @Nullable BigDecimal federalClaim,
            @Nullable BigDecimal provincialClaim,
            int dependants,
            BigDecimal additionalTax,
            YearToDate ytd,
            @Nullable BigDecimal averageMonthlyWithholding,
            @Nullable BigDecimal payrollTaxExemption,
            @Nullable BigDecimal payrollTaxGroupRemuneration,
            @Nullable RegularPay periodRegular,
            @Nullable RegularPay regularAlone,
            @Nullable LaterRate laterRate,
            boolean notOnPayDay,
            @Nullable BigDecimal earlierOrdinary,
            @Nullable EarlierPayments earlierPayments,
            @Nullable BigDecimal lapsedBenefit,
            @Nullable BigDecimal recoveredEnhanced,
            @Nullable BigDecimal employerPaid,
            @Nullable BigDecimal bonusEmployerPaid,
            @Nullable BigDecimal supportNotDeducted,
            @Nullable BigDecimal unionDuesNotDeducted,
            @Nullable BigDecimal rppNotDeducted,
            @Nullable BigDecimal bonusRppNotDeducted,
            @Nullable BigDecimal cppNotDeducted,
            @Nullable BigDecimal secondNotDeducted,
            @Nullable BigDecimal eiNotDeducted,
            @Nullable Integer payPeriodsInYear) {

        Case {
            disabledMonths = Set.copyOf(disabledMonths);
            authorized = authorized == null ? Authorized.NONE : authorized;
        }

        /** Wage growth rate for CPP/EI maximums past the last published year: {@code wageInflation}, else {@code inflation}. */
        BigDecimal wageGrowth() {
            return wageInflation == null ? inflation : wageInflation;
        }

        /** Of F, what the employer pays the plan itself. */
        BigDecimal paidRpp() {
            return employerPaid == null ? BigDecimal.ZERO : employerPaid;
        }

        /** Of F3, what the employer pays the plan itself. */
        BigDecimal paidBonusRpp() {
            return bonusEmployerPaid == null ? BigDecimal.ZERO : bonusEmployerPaid;
        }

        /** The bonus less its non-cash part (SOR/97-33 s. 2(3)(a)), within the bonus where the request refuses more. */
        BigDecimal insurableBonus() {
            return bonus.subtract(bonusNonCash.min(bonus));
        }

        int ageReached() {
            if (age != null) {
                return age;
            }
            if (birthDate == null) {
                throw new IllegalStateException("A case has an age or a birth date");
            }
            return year.getValue() - birthDate.getYear();
        }

        /**
         * The regular remuneration s. 103(2)(a)(i) and T4127's A read for this pay's bonus where it's its period's paid
         * on another day: none for a retroactive increase (s. 103(3) reads the rates), and none where that payment had
         * no I, T4127's "If I = 0" then reading the most recent I as for a pay with none.
         */
        @Nullable
        RegularPay bonusPeriodRegular() {
            return bonusPeriodRegular(periodRegular, bonus, nonPeriodic);
        }

        /** {@link #bonusPeriodRegular()} of a pay's three figures it reads. */
        static @Nullable RegularPay bonusPeriodRegular(
                @Nullable RegularPay periodRegular, BigDecimal bonus, NonPeriodic nonPeriodic) {
            return periodRegular != null
                            && bonus.signum() > 0
                            && nonPeriodic instanceof NonPeriodic.Bonus
                            && periodRegular.remuneration().signum() > 0
                    ? periodRegular
                    : null;
        }
    }

    /** A year's amounts: published, or indexed from the last published by each statute. */
    record Tables(
            BigDecimal ympe,
            BigDecimal yampe,
            BigDecimal maximumInsurableEarnings,
            BigDecimal eiRate,
            List<BigDecimal> federalThresholds,
            List<BigDecimal> federalRates,
            BigDecimal bpafMaximum,
            BigDecimal bpafMinimum,
            BigDecimal canadaEmploymentAmount,
            BigDecimal federalAgeAmount,
            BigDecimal federalAgeThreshold,
            List<BigDecimal> ontarioThresholds,
            List<BigDecimal> ontarioRates,
            BigDecimal ontarioBasicPersonalAmount,
            BigDecimal ontarioAgeAmount,
            BigDecimal ontarioAgeThreshold,
            BigDecimal surtaxFirst,
            BigDecimal surtaxSecond,
            BigDecimal surtaxFirstRate,
            BigDecimal surtaxSecondRate,
            BigDecimal reductionBasic,
            BigDecimal reductionDependant,
            List<HealthPremiumStep> healthPremium,
            BigDecimal ehtExemption,
            BigDecimal baseRate,
            BigDecimal actualBaseContributionShare) {

        /** Schedule 1's and Schedule 2's first additional rate together: Regulations s. 5(2)'s C + D. */
        BigDecimal cppRate() {
            return baseRate.add(FIRST_ADDITIONAL_RATE);
        }

        /** The year's maximum base and first additional contributions (Regulations s. 3), prorated by the months. */
        BigDecimal maximumCpp(int months) {
            return prorated(cppRate().multiply(ympe.subtract(YEARS_BASIC_EXEMPTION)), months);
        }

        BigDecimal maximumBaseCpp(int months) {
            return prorated(baseRate.multiply(ympe.subtract(YEARS_BASIC_EXEMPTION)), months);
        }

        BigDecimal maximumSecondCpp(int months) {
            return prorated(SECOND_ADDITIONAL_RATE.multiply(yampe.subtract(ympe)), months);
        }

        /** SOR/97-33 s. 3(5). */
        BigDecimal maximumPremium() {
            return cents(maximumInsurableEarnings.multiply(eiRate));
        }
    }

    /**
     * Past the last published year, tax brackets, credits and EHT grow with {@code inflation} (prices), while the CPP
     * YMPE/YAMPE and EI maximum insurable earnings grow with {@code wageInflation} (wages), and EI's premium rate is
     * the last published year's (conventions, not law).
     */
    static Tables tables(Case c) {
        return tables(c.year(), c.inflation(), c.wageGrowth());
    }

    static Tables tables(Year requestYear, BigDecimal inflation) {
        return tables(requestYear, inflation, inflation);
    }

    static Tables tables(Year requestYear, BigDecimal inflation, BigDecimal wageInflation) {
        Year year = requestYear.isBefore(FIRST_PUBLISHED) ? FIRST_PUBLISHED : requestYear;
        var cpp = cpp(year);
        var fed = federalTax(year);
        var on = ontarioTax(year);
        if (!year.isAfter(LAST_PUBLISHED)) {
            var ei = ei(wageInflation, year);
            return new Tables(
                    cpp.ympe(),
                    cpp.yampe(),
                    ei.maximumInsurableEarnings(),
                    ei.rate(),
                    fed.thresholds(),
                    fed.rates(),
                    fed.bpafMaximum(),
                    fed.bpafMinimum(),
                    fed.canadaEmploymentAmount(),
                    fed.ageAmount(),
                    fed.ageThreshold(),
                    on.thresholds(),
                    on.rates(),
                    on.basicPersonalAmount(),
                    on.ageAmount(),
                    on.ageThreshold(),
                    on.surtaxFirst(),
                    on.surtaxSecond(),
                    on.surtaxFirstRate(),
                    on.surtaxSecondRate(),
                    on.reductionBasic(),
                    on.reductionDependant(),
                    on.healthPremium(),
                    ehtExemption(inflation, year),
                    cpp.baseRate(),
                    cpp.actualBaseContributionShare());
        }
        BigDecimal cpi = BigDecimal.ONE.add(thousandth(inflation));
        List<BigDecimal> federal = indexThresholds(fed.unroundedThresholds(), fed.thresholdIndexed(), cpi, year);
        List<BigDecimal> ontario = indexThresholds(on.unroundedThresholds(), on.thresholdIndexed(), cpi, year);
        BigDecimal ympe = ympe(wageInflation, year);
        var ei = ei(wageInflation, year);
        return new Tables(
                ympe,
                belowHundred(YAMPE_FACTOR.multiply(ympe)),
                ei.maximumInsurableEarnings(),
                ei.rate(),
                federal,
                fed.rates(),
                indexed(fed.bpafMaximumUnrounded(), cpi, year),
                indexed(fed.bpafMinimumUnrounded(), cpi, year),
                indexed(fed.canadaEmploymentAmountUnrounded(), cpi, year),
                indexed(fed.ageAmountUnrounded(), cpi, year),
                indexed(fed.ageThresholdUnrounded(), cpi, year),
                ontario,
                on.rates(),
                indexed(on.basicPersonalAmountUnrounded(), cpi, year),
                indexed(on.ageAmountUnrounded(), cpi, year),
                indexed(on.ageThresholdUnrounded(), cpi, year),
                indexed(on.surtaxFirstUnrounded(), cpi, year),
                indexed(on.surtaxSecondUnrounded(), cpi, year),
                on.surtaxFirstRate(),
                on.surtaxSecondRate(),
                indexed(on.reductionBasicUnrounded(), cpi, year),
                indexed(on.reductionDependantUnrounded(), cpi, year),
                on.healthPremium(),
                ehtExemption(inflation, year),
                cpp.baseRate(),
                cpp.actualBaseContributionShare());
    }

    private static List<BigDecimal> indexThresholds(
            List<BigDecimal> unrounded, List<Boolean> indexedFlags, BigDecimal cpi, Year year) {
        List<BigDecimal> result = new ArrayList<>(unrounded.size());
        for (int i = 0; i < unrounded.size(); i++) {
            result.add(indexedFlags.get(i) ? indexed(unrounded.get(i), cpi, year) : unrounded.get(i));
        }
        return List.copyOf(result);
    }

    /** ITA s. 117.1(1), (3) and the Taxation Act, 2007 s. 23(2) to (4): last published unrounded amount grown by CPI. */
    private static BigDecimal indexed(BigDecimal unrounded, BigDecimal cpi, Year year) {
        BigDecimal amount = unrounded;
        for (int y = LAST_PUBLISHED.getValue() + 1; y <= year.getValue(); y++) {
            amount = amount.multiply(cpi, MC);
        }
        return halfHigher(amount, 0);
    }

    /** The year's published CPP figures, a year before the first's the first's and one after the last's the last's. */
    static PayrollLaw.CppYear cpp(Year year) {
        Year published =
                year.isBefore(FIRST_PUBLISHED) ? FIRST_PUBLISHED : year.isAfter(LAST_PUBLISHED) ? LAST_PUBLISHED : year;
        return Objects.requireNonNull(CPP.get(published));
    }

    /** CPP Act s. 18(1)(c), (2), (3), from T4127's YMPE before rounding. */
    static BigDecimal ympe(BigDecimal wageGrowth, Year year) {
        var published = cpp(year);
        BigDecimal unrounded = published.ympeBeforeRounding();
        BigDecimal ympe = published.ympe();
        for (int y = LAST_PUBLISHED.getValue() + 1; y <= year.getValue(); y++) {
            unrounded = unrounded.multiply(BigDecimal.ONE.add(wageGrowth), MC);
            ympe = ympe.max(belowHundred(unrounded));
        }
        return ympe;
    }

    /**
     * EI Act s. 4(3), (4), from the Chief Actuary's maximum before rounding; the rate the last published (s. 66 sets
     * each year's).
     */
    static PayrollLaw.EiYear ei(BigDecimal wageGrowth, Year year) {
        var entry = EI.floorEntry(year);
        if (entry == null) {
            entry = Objects.requireNonNull(EI.firstEntry());
        }
        Year last = entry.getKey();
        var published = entry.getValue();
        if (!year.isAfter(last)) {
            return published;
        }
        BigDecimal unrounded = published.beforeRounding();
        for (int y = last.getValue() + 1; y <= year.getValue(); y++) {
            unrounded = unrounded.multiply(BigDecimal.ONE.add(wageGrowth), MC);
        }
        return new PayrollLaw.EiYear(
                belowHundred(unrounded),
                unrounded,
                published.rate(),
                published.employerFactor(),
                published.premiumsRefundedEarnings());
    }

    /**
     * EHT Act s. 2.1(2)'s A, for each five-year period from 2029 by s. 2.1.1(1) to (4), X the last period's before
     * rounding; Ontario's CPI published to September 2026, then grown at the inflation rate (the convention for future
     * CPI).
     */
    static BigDecimal ehtExemption(BigDecimal inflation, Year year) {
        if (year.isBefore(EHT_FIRST_ADJUSTED)) {
            return EHT_EXEMPTION;
        }
        BigDecimal unrounded = EHT_EXEMPTION;
        for (int first = EHT_FIRST_ADJUSTED.getValue(); first <= year.getValue(); first += EHT_INDEXING_PERIOD_YEARS) {
            BigDecimal ratio = ontarioCpi(inflation, first - 1).divide(ontarioCpi(inflation, first - 6), MC);
            unrounded = unrounded.add(unrounded.multiply(thousandth(ratio.subtract(BigDecimal.ONE))));
        }
        return halfHigher(unrounded.movePointLeft(4), 0).movePointRight(4);
    }

    /** EHT Act s. 2.1.1(4): Ontario's CPI for the 12 months to September 30 of {@code year}. */
    static BigDecimal ontarioCpi(BigDecimal inflation, int year) {
        var published = ONTARIO_CPI_TO_SEPTEMBER.get(year);
        if (published != null) {
            return published;
        }
        int last =
                ONTARIO_CPI_TO_SEPTEMBER.keySet().stream().max(Integer::compare).orElseThrow();
        BigDecimal cpi = ONTARIO_CPI_TO_SEPTEMBER
                .get(last)
                .multiply(BigDecimal.ONE.add(inflation).pow(year - last, MC), MC);
        return halfHigher(cpi, 3);
    }

    /**
     * The tax on A at the brackets' rates as T4127 writes it, R × A − K: R the rates of every bracket A is in, K the
     * tax that overcharges below A, to the dollar (Table 8.1's K and KP), each bracket an amount "by which ... exceeds"
     * its lower threshold "and does not exceed" its upper (ITA s. 117(2); Taxation Act, 2007 s. 6(1)). Ontario's
     * $150,000 and $220,000 aren't indexed (s. 23(1) para. 1.1), so in a projected year an indexed threshold can pass
     * them: the brackets then overlap, as s. 6(1)'s paragraphs have it, and both rates apply where they do.
     */
    static BigDecimal bracketTax(BigDecimal a, List<BigDecimal> thresholds, List<BigDecimal> rates) {
        BigDecimal rate = BigDecimal.ZERO;
        BigDecimal from = BigDecimal.ZERO;
        var points = new TreeSet<>(thresholds);
        for (BigDecimal point : points) {
            if (a.compareTo(point) >= 0) {
                from = point;
            }
        }
        for (int i = 0; i < rates.size(); i++) {
            BigDecimal low = i == 0 ? BigDecimal.ZERO : thresholds.get(i - 1);
            BigDecimal high = i < thresholds.size() ? thresholds.get(i) : null;
            if (from.compareTo(low) >= 0 && (high == null || from.compareTo(high) < 0)) {
                rate = rate.add(rates.get(i));
            }
        }
        BigDecimal overcharged = halfHigher(rate.multiply(from).subtract(exactTax(from, thresholds, rates)), 0);
        return rate.multiply(a).subtract(overcharged);
    }

    static BigDecimal exactTax(BigDecimal x, List<BigDecimal> thresholds, List<BigDecimal> rates) {
        BigDecimal tax = BigDecimal.ZERO;
        for (int i = 0; i < rates.size(); i++) {
            BigDecimal low = i == 0 ? BigDecimal.ZERO : thresholds.get(i - 1);
            BigDecimal top = i < thresholds.size() ? x.min(thresholds.get(i)) : x;
            tax = tax.add(rates.get(i).multiply(top.subtract(low).max(BigDecimal.ZERO)));
        }
        return tax;
    }

    static Ratio exactTax(Ratio x, List<BigDecimal> thresholds, List<BigDecimal> rates) {
        Ratio tax = Ratio.ZERO;
        for (int i = 0; i < rates.size(); i++) {
            Ratio low = i == 0 ? Ratio.ZERO : Ratio.of(thresholds.get(i - 1));
            Ratio top = i < thresholds.size() ? x.min(Ratio.of(thresholds.get(i))) : x;
            tax = tax.plus(Ratio.of(rates.get(i)).times(top.minus(low).atLeastZero()));
        }
        return tax;
    }

    /**
     * The months of the year CPP is deducted in (ss. 2(2), 12(1), 17), as the request gives or implies them, none after
     * the month an election to stop is made in: it has effect from the next (s. 12(1.1)(b)), and what's received after
     * isn't contributory salary and wages (s. 12(1)(c)). One reaching an age is deemed to reach it at the start of the
     * next month (s. 2(2)), so income received in the month of the 18th birthday isn't contributory (s. 12(1)(a)) and
     * in the month of the 70th is (s. 12(1)(d)); s. 17(a)'s months "after" 18 and "before" 70 are the same months. A
     * pay counts by the month it's dated in. A month excluded by reason of disability is none (s. 12(1)(b)), so it
     * neither contributes nor counts in the maximums' proration (ss. 17(a), (b), 17.1(a), 19(a): the months before the
     * contributory period ends or after the disability pension ceases, less the excluded months). One born on February
     * 29 reaches an age on February 28 in a year without one (Interpretation Act ss. 28(c), 30), so in February. A
     * death ends the months with its own (s. 17(a)(ii)(B): "before ... they die ... including, if they die, the month
     * in which they die"; s. 19(a) the same); one before the year leaves none. A revoked election has effect to the end
     * of the revocation's month (s. 12(1.1)(c)), so none to it.
     */
    static Set<Integer> cppMonths(Case c) {
        var months = monthsToTheEnd(c);
        months.removeAll(c.disabledMonths());
        if (c.cppElectedToStop() != null) {
            months.removeIf(m -> m > c.cppElectedToStop());
        }
        YearMonth revoked = c.cppElectionRevoked();
        if (revoked != null) {
            months.removeIf(m -> m <= revoked.getMonthValue());
        }
        return months;
    }

    /** The months the ages give, given or implied, to the death's: s. 17(a)'s, before any election or disability. */
    private static Set<Integer> monthsToTheEnd(Case c) {
        var months = givenOrImpliedMonths(c);
        LocalDate death = c.dateOfDeath();
        if (death != null && death.getYear() < c.year().getValue()) {
            months.clear();
        } else if (death != null && death.getYear() == c.year().getValue()) {
            months.removeIf(m -> m > death.getMonthValue());
        }
        return months;
    }

    /**
     * The months the year's maximums and basic exemption are prorated by: in the year an election to stop is made, "the
     * number of months in the year before the election is made" (s. 17(b), 17.1(b), 19(b), despite (a)), so not the
     * month it's made in, whose pay is contributory all the same; in the year one is revoked, the months after the
     * revocation's less those after the 70th birthday's or the death's (s. 17(c), 17.1(c), 19(c), despite (a)), which
     * subtract no month excluded by disability as (b) does; else the CPP months. Only CPP months count: an election
     * outside them has nothing to stop. Reading: s. 2(2) leaves (c) the actual 70th birthday, and the months "after"
     * it are those after its month, as the months "after the election is revoked" are after the revocation's, so the
     * birthday's month counts, on the 1st too (its pay contributory by s. 12(1)(d), which s. 2(2) does reach).
     */
    static int maximumMonths(Case c, Set<Integer> months) {
        Integer elected = c.cppElectedToStop();
        YearMonth revoked = c.cppElectionRevoked();
        if (revoked != null) {
            return (int) monthsToTheEnd(c).stream()
                    .filter(m -> m > revoked.getMonthValue())
                    .count();
        }
        return elected == null
                ? months.size()
                : (int) months.stream().filter(m -> m < elected).count();
    }

    private static Set<Integer> givenOrImpliedMonths(Case c) {
        int age = c.ageReached();
        Integer given = c.pensionableMonths();
        var months = new TreeSet<Integer>();
        LocalDate birth = c.birthDate();
        if (given != null && birth != null && age == CPP_START_AGE) {
            // s. 19(a): the period starts the month after the 18th birthday's, so the given months run from there.
            for (int m = birth.getMonthValue() + 1; m <= Math.min(12, birth.getMonthValue() + given); m++) {
                months.add(m);
            }
            return months;
        }
        if (given != null) {
            boolean last = age == CPP_START_AGE;
            for (int m = 1; m <= given; m++) {
                months.add(last ? 13 - m : m);
            }
            return months;
        }
        if (birth != null && age == CPP_START_AGE) {
            for (int m = birth.getMonthValue() + 1; m <= 12; m++) {
                months.add(m);
            }
        } else if (birth != null && age == CPP_END_AGE) {
            for (int m = 1; m <= birth.getMonthValue(); m++) {
                months.add(m);
            }
        } else if (age >= CPP_START_AGE && age < CPP_END_AGE) {
            for (int m = 1; m <= 12; m++) {
                months.add(m);
            }
        }
        return months;
    }

    /** The year's pay dates on the pay date's schedule, or, undated, the months of one pay each 12/P months. */
    static List<LocalDate> payDates(Case c) {
        LocalDate date = c.payDate();
        int year = c.year().getValue();
        var dates = new ArrayList<LocalDate>();
        if (date == null) {
            int pays = c.frequency().pays;
            for (int k = 0; k < pays; k++) {
                dates.add(LocalDate.of(year, k * 12 / pays + 1, 1));
            }
            return dates;
        }
        switch (c.frequency()) {
            case HOURLY, DAILY, TWENTY_TWO_A_YEAR, SEMI_MONTHLY_FOR_TEN_MONTHS, MONTHLY_FOR_TEN_MONTHS -> {
                // An hour's, a day's or a ten months' employee's pay has no schedule of dates.
            }
            case WEEKLY, BIWEEKLY, QUADRI_WEEKLY -> {
                int days = c.frequency() == Frequency.WEEKLY ? 7 : c.frequency() == Frequency.BIWEEKLY ? 14 : 28;
                LocalDate d = date;
                while (d.minusDays(days).getYear() == year) {
                    d = d.minusDays(days);
                }
                for (; d.getYear() == year; d = d.plusDays(days)) {
                    dates.add(d);
                }
            }
            case SEMI_MONTHLY -> {
                int day = date.getDayOfMonth();
                int low = day <= 15 ? day : day - 15;
                for (int m = 1; m <= 12; m++) {
                    LocalDate first = LocalDate.of(year, m, 1);
                    dates.add(first.withDayOfMonth(Math.min(low, first.lengthOfMonth())));
                    dates.add(first.withDayOfMonth(Math.min(low + 15, first.lengthOfMonth())));
                }
            }
            case MONTHLY, QUARTERLY, SEMI_ANNUALLY, YEARLY -> {
                int step = 12 / c.frequency().pays;
                for (int m = (date.getMonthValue() - 1) % step + 1; m <= 12; m += step) {
                    LocalDate first = LocalDate.of(year, m, 1);
                    dates.add(first.withDayOfMonth(Math.min(date.getDayOfMonth(), first.lengthOfMonth())));
                }
            }
        }
        return dates;
    }

    /**
     * What one pay knows: its CPP months and year, whether it contributes, the pays in its year, {@code laterPays}, the
     * pay periods the request lists after it (the year Reg. 103(1) and s. 106(1) expect,
     * {@link #expectedRemuneration}), and {@code laterCovered}, of those, the ones whose pay is contributory salary and
     * wages (CPP Act s. 12(1)).
     */
    record Context(
            Tables tables, int months, boolean contributes, int pays, int ordinary, int laterPays, int laterCovered) {

        /** The same pay's year, the pay contributing or not ({@code contributes}). */
        Context contributing(boolean contributes) {
            return new Context(tables, months, contributes, pays, ordinary, laterPays, laterCovered);
        }

        /** The same, each later pay contributory as this one is. */
        Context alike() {
            return new Context(tables, months, contributes, pays, ordinary, laterPays, contributes ? laterPays : 0);
        }
    }

    /**
     * One pay's deductions, T4127's factors by name; {@code bonusCpp} and {@code bonusEi} the base and first additional
     * CPP and the EI its bonus bore (the pay's with it less without it).
     */
    @Builder(toBuilder = true)
    record Pay(
            BigDecimal cpp,
            BigDecimal secondCpp,
            BigDecimal ei,
            BigDecimal f5a,
            BigDecimal f5b,
            Tax tax,
            BigDecimal bonusTax,
            BigDecimal federalBonusTax,
            BigDecimal annualTaxableIncomeWithBonus,
            BigDecimal employerCpp,
            BigDecimal employerEi,
            BigDecimal pensionable,
            BigDecimal insurable,
            BigDecimal bonusCpp,
            BigDecimal bonusEi,
            Federal federal) {

        BigDecimal incomeTax() {
            return tax.perPay().add(bonusTax);
        }

        BigDecimal remittance() {
            return cpp.add(secondCpp).add(ei).add(incomeTax()).add(employerCpp).add(employerEi);
        }
    }

    /** T4127's tax factors for one A (steps 1 to 6). */
    @Builder(toBuilder = true)
    record Tax(
            BigDecimal a,
            BigDecimal tc,
            BigDecimal t3,
            BigDecimal t1,
            BigDecimal tcp,
            BigDecimal t4,
            BigDecimal v1,
            BigDecimal v2,
            BigDecimal s,
            BigDecimal t2,
            BigDecimal l,
            BigDecimal federalPerPay,
            BigDecimal provincialPerPay,
            BigDecimal perPay) {}

    /**
     * The two parts of the withholding have different rules. The federal part is ITA s. 153(1)'s "such amount as is
     * determined in accordance with prescribed rules", the Regulations' ({@link #federal}); no federal provision names
     * T4127. Ontario's part is what O. Reg. 138/17 s. 2(1) says, the amount determined by a listed publication, item 5
     * T4127, which the calculator says it uses: T4127's Option 1. s. 2(3) applies the federal s. 106 "with necessary
     * modifications", but s. 106 reaches only a period or an amount the tables make no provision for, and T4127's
     * formulas provide for every one, so it never applies to Ontario's part. Ontario's part of a bonus is TB's T2 with
     * it less without it (T4127's steps 1 and 2), or T4127's 15% less the federal 10% where step 1's A is $5,000 or
     * less.
     *
     * <p>Arrears (a pay period's salary unpaid then, paid in a later one) are remuneration of the pay period they're
     * paid in, not a non-periodic payment: Reg. 103 reaches only "a payment in respect of a bonus or retroactive
     * increase in remuneration" (and s. 103(4)'s lump sums, s. 103(6) listing none of them), and arrears are neither,
     * so s. 102(1) applies to "any payment of remuneration ... for any pay period in which the payment is made", its A
     * the range "in which falls the total of ... the payment ... made in the pay period". For CPP they aren't ordinary
     * remuneration, "the remuneration paid to an employee on a pay day in respect of employment in the relevant pay
     * period" (CPP Regulations s. 3), the period this pay day pays: they're for another's employment, so with the bonus
     * s. 5(3)'s portion "that is not a qualifying payment", no exemption ({@link #cpp}); for T4127, I. A
     * year expected for s. 106(1) and s. 103(1) counts them once. T4001's "treat the overtime pay as a bonus" is for
     * overtime, not salary.
     */
    static Pay pay(Case given, YearToDate ytd, Context x) {
        return pay(given, ytd, x, null);
    }

    /**
     * The CPP a pay deducted where its cash bore less than the contributions its remuneration requires (C and C2,
     * which the pay's figures keep): what Reg. 100(3)(e) takes off the payment is the enhanced CPP the employer
     * "deducts or withholds from a payment of remuneration", so F5A and F5B, and the federal part's enhanced CPP, are
     * worked on what was deducted ({@link PayrollYearModel}'s cash); and T4127's floor of a bonus's term, "cannot be
     * negative after deducting CPP and EI", reads the CPP and EI deducted from the payment (what's deducted, as the
     * design's Settled (5) has it), {@code ei} the pay's EI deducted, the regular pay's first.
     */
    @Builder(toBuilder = true)
    record Deducted(BigDecimal cpp, BigDecimal second, BigDecimal ei) {}

    /**
     * {@link #pay(Case, YearToDate, Context)} with the CPP {@code deducted} (none: all of it). Of what was deducted,
     * the regular pay's portion is taken first and the bonus's what's left, as one s. 5(8) room is ({@link
     * #enhanced}); the credits stay on the contributions required, ITA s. 118.7(b)'s "amount payable".
     */
    static Pay pay(Case given, YearToDate ytd, Context x, @Nullable Deducted deducted) {
        return LastPays.pay(given, ytd, x, deducted, () -> worked(given, ytd, x, deducted));
    }

    private static Pay worked(Case given, YearToDate ytd, Context x, @Nullable Deducted deducted) {
        Case c = given.owedAtDeath() ? asTheEstates(given) : given;
        BigDecimal paid = c.grossPay().add(c.arrears());
        BigDecimal regular = paid.add(c.benefits());
        BigDecimal pensionable = x.contributes() ? regular.add(c.bonus()) : BigDecimal.ZERO;
        BigDecimal insurable = c.eiExempt() ? BigDecimal.ZERO : paid.add(c.insurableBonus());
        // CPP Regulations s. 3, s. 5(1): the ordinary remuneration is the gross pay and its taxable benefits; arrears
        // and
        // a lapse's benefit, another period's, with the bonus, the portion that isn't.
        BigDecimal lapsed = Objects.requireNonNullElse(c.lapsedBenefit(), BigDecimal.ZERO);
        BigDecimal ordinary = c.grossPay().add(c.benefits()).subtract(lapsed);
        BigDecimal notOrdinary = c.arrears().add(lapsed);
        BigDecimal cpp = cpp(ordinary, notOrdinary.add(c.bonus()), ytd, x, c);
        BigDecimal regularCpp = cpp(ordinary, notOrdinary, ytd, x, c);
        BigDecimal second = secondCpp(regular.add(c.bonus()), ytd, x);
        BigDecimal ei = ei(insurable, ytd, x.tables());
        BigDecimal regularEi = ei(c.eiExempt() ? BigDecimal.ZERO : paid, ytd, x.tables());
        BigDecimal cppDeducted = deducted == null ? cpp : deducted.cpp();
        BigDecimal secondDeducted = deducted == null ? second : deducted.second();
        BigDecimal eiDeducted = deducted == null ? ei : deducted.ei();
        BigDecimal f5 = enhanced(x.tables(), cppDeducted, secondDeducted);
        BigDecimal all = regular.add(c.bonus());
        BigDecimal f5a =
                all.signum() == 0 ? BigDecimal.ZERO : cents(f5.multiply(regular).divide(all, MC));
        BigDecimal f5b = all.signum() == 0
                ? BigDecimal.ZERO
                : cents(f5.multiply(c.bonus()).divide(all, MC));

        int p = x.pays();
        BigDecimal f1 = c.authorized().total();
        Integer left = c.authorizedPaysLeft();
        if (left != null) {
            f1 = f1.multiply(BigDecimal.valueOf(p)).divide(BigDecimal.valueOf(left), MC);
        }
        BigDecimal recovered = Objects.requireNonNullElse(c.recoveredEnhanced(), BigDecimal.ZERO);
        BigDecimal recoveredOnRegular = regular.signum() > 0 ? recovered : BigDecimal.ZERO;
        BigDecimal recoveredOnBonus = recovered.subtract(recoveredOnRegular);
        BigDecimal periodic = periodic(c, regular, f5a.add(recoveredOnRegular), p, f1);
        BigDecimal employment = BigDecimal.valueOf(p).multiply(regular);
        var t = x.tables();
        BigDecimal maxBase = t.maximumBaseCpp(x.months());
        BigDecimal maxEi = t.maximumPremium();
        boolean cppReachedRegular = reached(ytd.cpp(), regularCpp, t.maximumCpp(x.months()));
        boolean eiReachedRegular = reached(ytd.ei(), regularEi, maxEi);
        BigDecimal annualRegularBase = BigDecimal.valueOf(p).multiply(base(t, regularCpp));
        BigDecimal annualRegularEi = BigDecimal.valueOf(p).multiply(regularEi);

        BigDecimal cppCredit = credit(x.contributes(), cppReachedRegular, annualRegularBase, maxBase);
        BigDecimal eiCredit = credit(!c.eiExempt(), eiReachedRegular, annualRegularEi, maxEi);
        Tax tax = tax(c, t, p, periodic, employment, cppCredit, eiCredit);
        BigDecimal regularSecond = secondCpp(regular, ytd, x);
        BigDecimal regularCppDeducted = regularCpp.min(cppDeducted);
        BigDecimal regularSecondDeducted = regularSecond.min(secondDeducted);
        BigDecimal enhancedOnRegular =
                enhanced(t, regularCppDeducted, regularSecondDeducted).add(recoveredOnRegular);
        Federal law = federal(
                c,
                ytd,
                x,
                enhancedOnRegular,
                enhanced(t, cppDeducted.subtract(regularCppDeducted), secondDeducted.subtract(regularSecondDeducted))
                        .add(recoveredOnBonus),
                f1);
        tax = tax.toBuilder()
                .tc(law.credits())
                .t3(law.annualTax())
                .t1(law.annualTax())
                .federalPerPay(law.perPay())
                .perPay(law.perPay().add(tax.provincialPerPay()).add(c.additionalTax()))
                .build();

        BigDecimal bonusPeriodic = bonusPeriodic(c, ytd, regular, periodic, f5a, p, f1);
        BigDecimal bonusTerm = nonPeriodicTerm(
                c.bonus(),
                c.bonusRpp(),
                f5b.add(recoveredOnBonus),
                cppDeducted
                        .subtract(regularCppDeducted)
                        .add(secondDeducted.subtract(regularSecondDeducted))
                        .subtract(f5b)
                        .add(eiDeducted.subtract(regularEi.min(eiDeducted))));
        BigDecimal earlierCpp = earlierBonusesCpp(ytd, x.contributes(), t);
        BigDecimal earlierEi = earlierBonusesEi(ytd, given, t);
        BigDecimal toDateTerm = nonPeriodicTerm(
                ytd.bonuses(),
                ytd.bonusesRpp(),
                ytd.bonusesEnhancedCpp(),
                base(t, Objects.requireNonNullElse(ytd.bonusesCppDeducted(), earlierCpp))
                        .add(Objects.requireNonNullElse(ytd.bonusesEiDeducted(), earlierEi)));
        BigDecimal withBonus = bonusPeriodic.max(BigDecimal.ZERO).add(bonusTerm).add(toDateTerm);
        BigDecimal bonusTax = BigDecimal.ZERO;
        if (c.bonus().signum() > 0) {
            BigDecimal withoutBonus = bonusPeriodic.max(BigDecimal.ZERO).add(toDateTerm);
            BigDecimal earlierCppCredit = cppCredit.add(base(t, earlierCpp));
            BigDecimal earlierEiCredit = eiCredit.add(earlierEi);
            Tax with = tax(
                    c,
                    t,
                    p,
                    withBonus,
                    employment.add(c.bonus()).add(ytd.bonuses()),
                    earlierCppCredit.add(base(t, cpp.subtract(regularCpp))).min(maxBase),
                    earlierEiCredit.add(ei.subtract(regularEi)).min(maxEi));
            Tax without = tax(
                    c,
                    t,
                    p,
                    withoutBonus,
                    employment.add(ytd.bonuses()),
                    earlierCppCredit.min(maxBase),
                    earlierEiCredit.min(maxEi));
            // O. Reg. 138/17 s. 2(1): "such amount, if any, as is determined": T4127's difference below nil is none.
            BigDecimal difference = with.t2().subtract(without.t2()).max(BigDecimal.ZERO);
            BigDecimal ontario = withBonus.compareTo(ONTARIO_FLAT_RATE_LIMIT) > 0
                    ? difference
                    : ONTARIO_FLAT_RATE.multiply(c.bonus());
            bonusTax = cents(law.bonus().add(ontario));
        }
        BigDecimal employerEi = cents(EMPLOYER_EI_FACTOR.multiply(ei));
        return new Pay(
                cpp,
                second,
                ei,
                f5a,
                f5b,
                tax,
                bonusTax,
                law.bonus(),
                withBonus,
                cpp.add(second),
                employerEi,
                pensionable,
                insurable,
                cpp.subtract(regularCpp),
                ei.subtract(regularEi),
                law);
    }

    /** T4127's P × (I − F − F2 − F5A − U1) − HD − F1. */
    private static BigDecimal periodic(Case c, BigDecimal regular, BigDecimal f5a, int p, BigDecimal f1) {
        return BigDecimal.valueOf(p)
                .multiply(regular.subtract(c.rpp())
                        .subtract(c.support())
                        .subtract(f5a)
                        .subtract(c.unionDues()))
                .subtract(c.northern())
                .subtract(f1);
    }

    /**
     * T4127's bonus method: "If I = 0, use the most recent I". The note is set under the formulas for A, so it replaces
     * I there alone; the credits stay the period's. A bonus paid on its own in a period whose regular pay was paid on
     * another day takes that pay's factors (I − F − F2 − F5A − U1), T4127's I being the gross remuneration "for the pay
     * period".
     */
    private static BigDecimal bonusPeriodic(
            Case c, YearToDate ytd, BigDecimal regular, BigDecimal periodic, BigDecimal f5a, int p, BigDecimal f1) {
        RegularPay periodRegular = c.bonusPeriodRegular();
        if (periodRegular != null) {
            return BigDecimal.valueOf(p)
                    .multiply(periodRegular.deemed())
                    .subtract(c.northern())
                    .subtract(f1);
        }
        BigDecimal mostRecent = ytd.mostRecentPay();
        if (c.bonus().signum() > 0 && regular.signum() == 0 && mostRecent != null) {
            return periodic(c, mostRecent, f5a, p, f1);
        }
        return periodic;
    }

    /**
     * T4127's (B − F3 − F5B) and (B1 − F4 − F5BYTD) in factor A, each "Result cannot be negative, and the result cannot
     * be negative after deducting CPP and EI". The result is the payment less its registered contributions and its
     * enhanced CPP (F5B: the first and second additional contributions); deducting from it the rest of the CPP and the
     * EI the payment bore (not the enhanced part again, already deducted in it) can't leave it negative, so it's at
     * least the CPP the payment bore less its enhanced CPP, with its EI: the registered contributions taken in A are
     * what's left of the payment once CPP and EI are withheld from it. For this pay's bonus the CPP it bore is the
     * pay's with it less without it; for the year's earlier bonuses, what the year to date says was deducted from them,
     * else their CPP and EI at the rates ({@link #earlierBonusesCpp}).
     *
     * @param withheld the CPP the payment bore less its enhanced CPP, and the EI premium it bore
     */
    static BigDecimal nonPeriodicTerm(
            BigDecimal payment, BigDecimal contributions, BigDecimal enhanced, BigDecimal withheld) {
        return payment.subtract(contributions).subtract(enhanced).max(withheld).max(BigDecimal.ZERO);
    }

    /**
     * The base and first additional CPP deducted from the year's earlier bonuses: the year to date's; where it gives
     * none, their rates on them where this pay contributes (the request's convention for a figure it leaves out).
     */
    static BigDecimal earlierBonusesCpp(YearToDate ytd, boolean contributes, Tables t) {
        if (ytd.bonusesCpp() != null) {
            return ytd.bonusesCpp();
        }
        return contributes ? cents(ytd.bonuses().multiply(t.cppRate())) : BigDecimal.ZERO;
    }

    /**
     * The base and first additional CPP deducted from the year's bonuses after this pay, for the next pay's year to
     * date: what the earlier bonuses bore (as this pay read them) and what this pay's bonus bore. Earlier bonuses left
     * out stay left out through a pay that deducts no CPP, the request's "Empty: the earlier bonuses at the year's
     * rates" being one figure that each pay reads by its own CPP: frozen at this pay's nil, a later pay that deducts
     * would read nil for bonuses its year to date leaves at the rates. This pay's bonus, deducting none, joins them, to
     * be counted at the rates by the next that deducts (docs/model/payroll.md's convention: the year to date has no
     * figure for a part of its bonuses). With no earlier bonuses, what this pay's bonus bore is its figure (nil where
     * it deducts none).
     */
    @Nullable
    static BigDecimal bonusesCppAfter(YearToDate ytd, boolean contributes, Pay pay, Tables t) {
        if (ytd.bonusesCpp() == null && !contributes && ytd.bonuses().signum() > 0) {
            return null;
        }
        return earlierBonusesCpp(ytd, contributes, t).add(pay.bonusCpp());
    }

    /**
     * What was deducted of the year's bonuses' CPP or EI after this pay, for the next pay's year to date ({@code
     * deducted} the year to date's, empty all of what was required): the earlier bonuses' (all of {@code
     * earlierRequired} where empty) and what this pay's bonus bore of {@code bonusRequired}, the regular pay's part
     * borne first ({@code bonusShort} the bonus's part not deducted); empty while all was.
     */
    @Nullable
    static BigDecimal bonusesDeductedAfter(
            @Nullable BigDecimal deducted,
            BigDecimal earlierRequired,
            BigDecimal bonusRequired,
            BigDecimal bonusShort) {
        if (deducted == null && bonusShort.signum() == 0) {
            return null;
        }
        return Objects.requireNonNullElse(deducted, earlierRequired)
                .add(bonusRequired)
                .subtract(bonusShort);
    }

    /**
     * The EI deducted from them: the year to date's, else the year's rate on them; they were paid in life, so their EI
     * is the employee's, not the estate's exemption.
     */
    static BigDecimal earlierBonusesEi(YearToDate ytd, Case given, Tables t) {
        if (ytd.bonusesEi() != null) {
            return ytd.bonusesEi();
        }
        return given.eiExempt() ? BigDecimal.ZERO : cents(ytd.bonuses().multiply(t.eiRate()));
    }

    /**
     * Pay owed at the employee's death, paid to the estate: Reg. 100(1)'s "employee means any person receiving
     * remuneration" and its "remuneration includes any payment that is (a) in respect of (i) salary or wages ... paid
     * to ... former officer or employee", so it's withheld on as the estate's, which gave no TD1 (TC, TCP, Y, L, HD)
     * and has no tax services office letter (F1); and no EI, insurable earnings being what's "received or enjoyed by
     * the insured person" (SOR/97-33 s. 2(1)(a)).
     */
    static Case asTheEstates(Case c) {
        return c.toBuilder()
                .eiExempt(true)
                .federalClaim(null)
                .provincialClaim(null)
                .dependants(0)
                .additionalTax(BigDecimal.ZERO)
                .northern(BigDecimal.ZERO)
                .authorized(Authorized.NONE)
                .authorizedPaysLeft(null)
                .build();
    }

    /**
     * Reg. 103(1): the year's total remuneration from the employer as it "may reasonably be expected", the bonus
     * included: what's been paid (IYTD; empty, the pensionable earnings), this pay with its bonus and the pays the
     * request lists after it ({@link Context#laterPays}), at this pay's rate, or, for a bonus paid on its own, its
     * period's regular pay's (already paid, so in what's been paid, or the year before's); for a later payment of its
     * period ({@link Case#earlierPayments}), the period's ordinary pay in all, as s. 106(1)'s year
     * ({@link #periodRegular}); for a pay that is no period's regular pay, {@link Case#laterRate}'s. A pay period the
     * request doesn't list is taken as not paid (the owner, 2026-12-16: one reading of the year for s. 103(1) and s.
     * 106(1)), so a pay given alone is followed by none.
     */
    static BigDecimal expectedRemuneration(Case c, YearToDate ytd, Context x) {
        RegularPay apart = c.bonusPeriodRegular();
        BigDecimal own = c.grossPay().add(c.benefits());
        // A lapse's benefit is enjoyed once (ITA s. 6(1)(a)): in this pay, not at the year's later pays' rate.
        LaterRate laterRate = c.laterRate();
        RegularPay repeated = apart != null ? apart : laterRate != null ? laterRate.pay() : alone(c);
        BigDecimal rate = repeated.grossPay().add(repeated.benefits());
        EarlierPayments earlier = c.earlierPayments();
        if (apart == null && laterRate == null && earlier != null) {
            rate = rate.add(earlier.directed().grossPay())
                    .add(earlier.directed().benefits());
        }
        BigDecimal paid = ytd.remuneration() == null ? ytd.pensionable() : ytd.remuneration();
        return paid.add(own).add(c.arrears()).add(c.bonus()).add(rate.multiply(BigDecimal.valueOf(x.laterPays())));
    }

    /**
     * The federal part of one pay as the Regulations prescribe it: the regular pay's deduction (s. 102(1), or s. 106(1)
     * past Schedule I) with the personal credits and the year's tax it was worked from, and the bonus's (s. 103(1) or
     * (2)), never below nil: s. 103(2)'s s. 102 on the assumed remuneration less s. 102 on the regular, × the pay
     * periods; s. 103(3)'s at the new rate less at the previous, × the periods it's for; s. 103(1)'s 10% of the
     * payment. {@code deemedRegular} is the pay's regular remuneration as s. 100(3) left it, before the shares (what
     * the later pays' year to date adds of it, {@link YearToDate#regularPaid}); {@code enhancedOnBonus} the enhanced
     * CPP the CPP Regulations deducted from the bonus (s. 5(3) on the portion that isn't a qualifying payment, s. 5.1,
     * and an earlier payment's recovered from it), which s. 100(3)(e) takes off it as paid (what the later pays' year
     * to date adds of it, {@link YearToDate#bonusesEnhancedDeducted}), not T4127's F5B, the pay's share by size.
     */
    record Federal(
            BigDecimal credits,
            BigDecimal annualTax,
            BigDecimal perPay,
            BigDecimal bonus,
            Determination regular,
            BigDecimal deemedRegular,
            BigDecimal enhancedOnBonus) {}

    /**
     * One payment's deduction under s. 102(1) or s. 106(1), with the credits and the year's tax it was worked from:
     * {@code notional} s. 102(1)'s, its {@code remuneration} the notional remuneration (s. 102(1)(c)'s A × B), else s.
     * 106(1)'s, its {@code remuneration} the year's as expected.
     */
    record Determination(
            BigDecimal credits, BigDecimal annualTax, BigDecimal perPay, boolean notional, BigDecimal remuneration) {}

    /**
     * What s. 106(1) reads: the year's expected remuneration, each payment as s. 100(3) deems it, and what the tax
     * expected on it is worked from: the year's pensionable and insurable pay and its gross employment income.
     */
    record Expected(
            BigDecimal remuneration,
            @Nullable Ratio exactRemuneration,
            BigDecimal pensionable,
            BigDecimal insurable,
            BigDecimal employment) {}

    /**
     * The payment s. 102 or s. 106 is applied to is what s. 100(3) leaves of it: the pay (and its taxable benefits)
     * less the registered pension plan contribution ((a)), union dues ((b)), support ((d), s. 60(b)) and "an amount
     * that is deductible under paragraph 60(e.1)" deducted from it ((e): the enhanced CPP, {@link #enhanced}), less the
     * pay's share of the northern residents deduction (s. 100(3.1): "divided by the maximum number of pay periods") and
     * of the deductions a tax services office authorizes (ITA s. 153(1.1): the Minister's "lesser amount", read as the
     * same reduction of the remuneration). The non-periodic payment's is the payment less its own contribution and its
     * own enhanced CPP.
     *
     * <p>Reg. 103(1)'s 10% "of such payment" (the payment as s. 100(3) deems it) applies where "total remuneration ...
     * (including the bonus) may reasonably be expected not to exceed $5,000" ({@link #expectedRemuneration}). Above it
     * a bonus is s. 103(2)'s (s. 102 on the regular pay plus the bonus ÷ the pay periods, less s. 102 on the regular
     * pay, × the pay periods, each s. 102 figure rounded to its five cents first; the regular pay the period's, "paid
     * ... in the pay period in which the [bonus] is paid", so for a bonus paid on its own on another day of the period
     * that day's pay, while the bonus's own payment, its CPP months and its remittance stay its own; the pay periods
     * "in the taxation year ... in which the payment is made", so the bonus's year's, where its period's regular pay
     * was the year before's) and a retroactive increase s.
     * 103(3)'s: s. 103(2) is for "a payment in respect of a bonus" only, so a retroactive increase never takes it. The
     * new rate is this pay's regular remuneration (the increase is in effect when it's paid retroactively) and the
     * previous takes its taxable benefits, each a period's pay at its rate: neither takes what's paid once with it, an
     * earlier period's arrears or a lapse's benefit (an earlier payment's deduction never recovered), each no rate of
     * remuneration (s. 103(2) reads the "remuneration paid ... in the pay period", (3) the "rate"), while s. 102(1)
     * withholds on them with the pay; each rate is a payment of remuneration for this pay period, so s.
     * 100(3) deems each, less the enhanced CPP s. 5 and s. 5.1 would deduct from it ({@link #enhancedOnARate}). Either
     * s. 102 figure past Schedule I is s. 106(1)(b)'s, as for s. 103(2).
     */
    static Federal federal(
            Case c,
            YearToDate ytd,
            Context x,
            BigDecimal enhancedOnRegular,
            BigDecimal enhancedOnPayment,
            BigDecimal f1) {
        BigDecimal periods = BigDecimal.valueOf(x.pays());
        BigDecimal payment =
                c.bonus().subtract(c.bonusRpp()).subtract(enhancedOnPayment).max(BigDecimal.ZERO);
        RegularPay own = RegularPay.builder()
                .grossPay(c.grossPay())
                .arrears(c.arrears())
                .benefits(c.benefits())
                .rpp(c.rpp())
                .support(c.support())
                .unionDues(c.unionDues())
                .enhancedCpp(enhancedOnRegular)
                .build();
        RegularPay apart = c.bonusPeriodRegular();
        PeriodRegular period = apart == null ? null : periodRegular(apart, c, ytd, x, f1, payment, false, own.deemed());
        // s. 106(1)'s aggregate is the year's, whichever payment it's applied to: for a bonus paid on its own, the year
        // its period's regular pay expects (the later pays at that pay's rate), not one of later pays at this
        // payment's own regular pay, which pays no period's.
        PeriodRegular regular = period == null
                ? periodRegular(own, c, ytd, x, f1, payment, true, own.deemed())
                : new PeriodRegular(
                        periodRegular(own, c, ytd, x, f1, payment, true, own.deemed())
                                .payment(),
                        period.expected());
        Determination onRegular = determination(regular.payment(), c, x, regular.expected());
        BigDecimal from = BigDecimal.ZERO;
        BigDecimal less = BigDecimal.ZERO;
        BigDecimal times = BigDecimal.ONE;
        if (c.bonus().signum() > 0) {
            if (period == null) {
                period = regular;
            }
            Determination onPeriod =
                    apart == null ? onRegular : determination(period.payment(), c, x, period.expected());
            if (expectedRemuneration(c, ytd, x).compareTo(FLAT_RATE_LIMIT) <= 0) {
                from = FEDERAL_FLAT_RATE.multiply(payment);
            } else {
                switch (c.nonPeriodic()) {
                    case NonPeriodic.Bonus _ -> {
                        Determination withBonus =
                                determination(period.payment().withBonus(payment), c, x, period.expected());
                        from = withBonus.perPay();
                        less = onPeriod.perPay();
                        times = periods;
                    }
                    case NonPeriodic.RetroactiveIncrease r -> {
                        BigDecimal lapsed = Objects.requireNonNullElse(c.lapsedBenefit(), BigDecimal.ZERO);
                        BigDecimal ordinary = c.grossPay().add(c.benefits()).subtract(lapsed);
                        RegularPay newRate = own.toBuilder()
                                .arrears(BigDecimal.ZERO)
                                .benefits(c.benefits().subtract(lapsed))
                                .enhancedCpp(enhancedOnARate(ordinary, c, ytd, x))
                                .build();
                        PeriodPayment atNewRate = new PeriodPayment(
                                newRate.deemed()
                                        .multiply(periods)
                                        .subtract(c.northern())
                                        .subtract(f1),
                                periods);
                        BigDecimal rate = r.previousRate().add(c.benefits()).subtract(lapsed);
                        PeriodPayment previous = deemed(rate, enhancedOnARate(rate, c, ytd, x), c, periods, f1);
                        Determination onPrevious = determination(previous, c, x, regular.expected());
                        from = determination(atNewRate, c, x, regular.expected())
                                .perPay();
                        less = onPrevious.perPay();
                        times = BigDecimal.valueOf(r.periods());
                    }
                }
            }
        }
        // What's deducted or withheld from the payment is never less than nil: where s. 102's figure on the regular pay
        // (within Schedule I) is more than s. 106's on the assumed pay or the new rate (past it), s. 103(2) and (3)
        // deduct nothing from it, and leave the regular pay's deduction as it is.
        return new Federal(
                onRegular.credits(),
                onRegular.annualTax(),
                onRegular.perPay(),
                bonus(from, less, times),
                onRegular,
                own.deemed(),
                enhancedOnPayment);
    }

    /**
     * The enhanced CPP s. 100(3)(e) takes off a rate of remuneration under s. 103(3), {@code rate} this payment's
     * ordinary pay at it. The words admit the CPP this payment had deducted (for the new rate) or what the Regulations
     * would deduct; the model reads each rate as a pay period's pay at that rate, so the same for both rates: what CPP
     * Regulations ss. 5(2) and 5.1 would deduct from it on its pay day, whatever this payment's employer
     * deducted or recovered with it. Its year to date is the year's to this payment, every earlier payment in it, an
     * earlier bonus included: s. 5(8) caps the year's contributions less those deducted, s. 5.1(1)'s B is "the total
     * remuneration paid ... for the year up to the date of the payment". Each rate is a pay period's pay under s. 102,
     * so it takes the period's basic exemption afresh (s. 5(2)'s B "in respect of the pay period"), whatever the
     * period's earlier payments took of it; only the year's maximums count what was deducted before.
     */
    static BigDecimal enhancedOnARate(BigDecimal rate, Case c, YearToDate ytd, Context x) {
        Case onPayDay = c.toBuilder()
                .earlierOrdinary(null)
                .earlierPayments(null)
                .notOnPayDay(false)
                .build();
        return enhanced(x.tables(), cpp(rate, BigDecimal.ZERO, ytd, x, onPayDay), secondCpp(rate, ytd, x));
    }

    /** A bonus's federal part from its two figures, never below nil. */
    static BigDecimal bonus(BigDecimal from, BigDecimal less, BigDecimal times) {
        return from.subtract(less).multiply(times).max(BigDecimal.ZERO);
    }

    /** A period's regular remuneration as s. 102 is applied to it, and the year s. 106(1) expects with it. */
    record PeriodRegular(PeriodPayment payment, Expected expected) {}

    /**
     * {@code regular}, the period's regular pay, as s. 100(3), (3.1) deem it, and the year s. 106(1) expects with it.
     * "The aggregate of all remuneration that may reasonably be expected to be paid by the employer to the employee in
     * respect of that taxation year" is read as the year the request gives (the owner, 2026-12-16; the year s. 103(1)
     * counts, {@link #expectedRemuneration}): what the year has already paid as it paid it ({@link #regularPaid}: the
     * year to date, which holds the pays listed before this one and the period's earlier payments), this payment
     * ({@code ownDeemed}, its own regular remuneration as s. 100(3) leaves it; its bonus apart), and the pays listed
     * after it ({@link Context#laterPays}) at this pay's regular rate. A pay period the request doesn't list is taken
     * as not paid, so a pay given alone with no year to date is its year's only pay. Each payment as s. 100(3) deems
     * it, "the balance remaining" after what the employer "deducts or withholds" from it; so each later pay is the
     * regular pay alone (no arrears, bonus or lapse's benefit: each paid once, in this payment) less what its own cash
     * would bear of its deductions, worked as a pay of its own on this pay's year to date ({@link #otherPay}). A pay
     * that is its regular pay alone, recovering nothing and stating nothing of what it didn't deduct (that's this
     * payment's fact, never what its later pays may be expected to deduct), is each later pay, with what it deducts.
     * For a bonus paid alone ({@code own} false), the later pays are at its period's regular remuneration as given,
     * which, with arrears, is worked without them likewise; that remuneration itself, paid on another day, is the year
     * to date's (or the year before's), never this payment's.
     *
     * <p>A second or later payment of its period ({@link Case#earlierPayments}): the period's earlier payments are in
     * the year to date as paid, and each later pay is at the period's ordinary remuneration in all. The law sizes no
     * deduction of a pay only expected, so a convention: each later pay is one payment of the period's ordinary
     * remuneration in all (each payment's gross pay and taxable benefits, no arrears, bonus or lapse's benefit) bearing
     * the directed deductions the period's payments direct in all, and the enhanced CPP that one payment would deduct
     * with the period's whole basic exemption (CPP Regulations s. 5(2)), worked as a pay of its own on the year to date
     * before the period's first payment (its CPP and EI room and pensionable earnings to date as that payment saw
     * them; the year to date at this payment would count the period's earlier payments twice).
     *
     * <p>A pay that is no period's regular pay ({@link Case#laterRate}: off a pay day, or a bonus alone with no regular
     * pay given for its period) expects the later periods at that rate, each worked as a pay of its own. A later pay
     * whose month CPP doesn't cover (CPP Act s. 12(1)) deducts no enhanced CPP, so each later pay is worked by whether
     * its pay is contributory ({@link Context#laterCovered}), this pay standing for it only where its own is the same.
     * Each later pay is a period's only payment, on its pay day.
     */
    private static PeriodRegular periodRegular(
            RegularPay regular,
            Case c,
            YearToDate ytd,
            Context x,
            BigDecimal f1,
            BigDecimal payment,
            boolean own,
            BigDecimal ownDeemed) {
        BigDecimal periods = BigDecimal.valueOf(x.pays());
        BigDecimal thisPay = regular.deemed();
        BigDecimal paid = regularPaid(ytd, x.tables()).add(ownDeemed);
        PeriodPayment thisPayment = new PeriodPayment(
                thisPay.multiply(periods).subtract(c.northern()).subtract(f1), periods);
        RegularPay alone = alone(c);
        EarlierPayments earlier = own ? c.earlierPayments() : null;
        LaterRate laterRate = own ? c.laterRate() : null;
        if (earlier != null && laterRate == null) {
            RegularPay inAll = alone.toBuilder()
                    .grossPay(alone.grossPay().add(earlier.directed().grossPay()))
                    .benefits(alone.benefits().add(earlier.directed().benefits()))
                    .rpp(alone.rpp().add(earlier.directed().rpp()))
                    .support(alone.support().add(earlier.directed().support()))
                    .unionDues(alone.unionDues().add(earlier.directed().unionDues()))
                    .build();
            BigDecimal employerPaid = c.paidRpp().add(earlier.employerPaid());
            BigDecimal yearOfRegular = paid.add(laterPeriods(
                            x, covers -> otherPay(inAll, c, earlier.ytdBefore(), x.contributing(covers), employerPaid)))
                    .subtract(c.northern());
            return new PeriodRegular(
                    thisPayment,
                    expected(
                            c,
                            ytd,
                            x,
                            yearOfRegular,
                            payment,
                            inAll.grossPay().add(inAll.benefits()),
                            inAll.grossPay()));
        }
        if (laterRate != null) {
            RegularPay rate = laterRate.pay();
            BigDecimal yearOfRegular = paid.add(laterPeriods(
                            x, covers -> otherPay(rate, c, ytd, x.contributing(covers), laterRate.employerPaid())))
                    .subtract(c.northern());
            return new PeriodRegular(
                    thisPayment,
                    expected(
                            c,
                            ytd,
                            x,
                            yearOfRegular,
                            payment,
                            rate.grossPay().add(rate.benefits()),
                            laterRate.eiExempt() ? BigDecimal.ZERO : rate.grossPay()));
        }
        // A later payment of its period deducts its CPP as one (CPP Regulations s. 5(2)): not what each other pay does.
        boolean isAlone = c.arrears().signum() == 0
                && !c.notOnPayDay()
                && Objects.requireNonNullElse(c.earlierOrdinary(), BigDecimal.ZERO)
                                .signum()
                        == 0
                && c.bonus().signum() == 0
                && c.benefits().compareTo(alone.benefits()) == 0
                && Objects.requireNonNullElse(c.recoveredEnhanced(), BigDecimal.ZERO)
                                .signum()
                        == 0
                && c.supportNotDeducted() == null
                && c.unionDuesNotDeducted() == null
                && c.rppNotDeducted() == null
                && c.bonusRppNotDeducted() == null
                && c.cppNotDeducted() == null
                && c.secondNotDeducted() == null
                && c.eiNotDeducted() == null;
        // This pay is each later pay only where that pay's CPP is as this one's (CPP Act s. 12(1)). A bonus alone's
        // later pays are at its period's regular pay as given where CPP covers them (the convention), the given
        // enhanced CPP being that payment's; a later pay CPP doesn't cover deducts none.
        Function<Boolean, BigDecimal> otherPays = covers -> {
            if (!own && !covers) {
                return regular.toBuilder()
                        .arrears(BigDecimal.ZERO)
                        .enhancedCpp(BigDecimal.ZERO)
                        .build()
                        .deemed();
            }
            return (own
                            ? covers == x.contributes() && isAlone
                            : regular.arrears().signum() == 0)
                    ? thisPay
                    : otherPay(
                            own
                                    ? alone
                                    : regular.toBuilder()
                                            .arrears(BigDecimal.ZERO)
                                            .build(),
                            c,
                            ytd,
                            x.contributing(covers),
                            c.employerPaid());
        };
        BigDecimal yearOfRegular = paid.add(laterPeriods(x, otherPays)).subtract(c.northern());
        RegularPay rate = own ? alone : regular;
        return new PeriodRegular(
                thisPayment,
                expected(c, ytd, x, yearOfRegular, payment, rate.grossPay().add(rate.benefits()), rate.grossPay()));
    }

    /**
     * The later pay periods ({@link Context#laterPays}), each as s. 100(3) deems it ({@code each}, by whether its pay
     * is contributory salary and wages, {@link Context#laterCovered}: a pay CPP doesn't cover deducts no enhanced CPP).
     */
    private static BigDecimal laterPeriods(Context x, Function<Boolean, BigDecimal> each) {
        int covered = x.laterCovered();
        int notCovered = x.laterPays() - covered;
        BigDecimal total = BigDecimal.ZERO;
        if (covered > 0) {
            total = total.add(each.apply(true).multiply(BigDecimal.valueOf(covered)));
        }
        if (notCovered > 0) {
            total = total.add(each.apply(false).multiply(BigDecimal.valueOf(notCovered)));
        }
        return total;
    }

    /**
     * The regular remuneration the year to date paid, each payment as s. 100(3) left it as paid (its bonuses apart,
     * which {@link #expected} reads from B1, F4 and the enhanced CPP deducted from them):
     * {@link YearToDate#regularPaid}, else worked from the request's year to date,
     * {@link #regularPaid(YearToDate, Tables, BigDecimal, BigDecimal)} with FYTD (left out, its default: box 20, none
     * in a pay's request, less F4, at least nil) and no union dues.
     */
    static BigDecimal regularPaid(YearToDate ytd, Tables t) {
        if (ytd.regularPaid() != null) {
            return ytd.regularPaid();
        }
        BigDecimal plans = ytd.registeredPlans() == null ? BigDecimal.ZERO : ytd.registeredPlans();
        return regularPaid(ytd, t, plans, BigDecimal.ZERO);
    }

    /**
     * s. 100(3) on the year to date's regular remuneration: IYTD (left out, PIYTD, as the request reads it) less its
     * bonuses (B1), less what was deducted from the regular pays, {@code registeredPlans} (FYTD, s. 100(3)(a), (c)),
     * {@code unionDues} (box 44, (b)) and the enhanced CPP ((e): the first additional share of D, worked on D whole as
     * the year to date gives it, and D2, less the bonuses' F5BYTD, at least nil) and the support ((d), F2, {@link
     * YearToDate#support}). At least nil: s. 100(3) deems each payment "the
     * balance remaining after the deducting or withholding" of amounts deducted "from the payment", and no more is
     * deducted from a payment than it is, so each payment's balance is at least nil and so is their total; the year to
     * date gives the total alone, so the floor is on the whole.
     */
    static BigDecimal regularPaid(YearToDate ytd, Tables t, BigDecimal registeredPlans, BigDecimal unionDues) {
        BigDecimal paid = ytd.remuneration() == null ? ytd.pensionable() : ytd.remuneration();
        BigDecimal enhanced = enhanced(t, ytd.cpp(), ytd.secondCpp())
                .subtract(ytd.bonusesEnhancedCpp())
                .max(BigDecimal.ZERO);
        return paid.subtract(ytd.bonuses())
                .subtract(registeredPlans)
                .subtract(unionDues)
                .subtract(ytd.supportPaid())
                .subtract(enhanced)
                .max(BigDecimal.ZERO);
    }

    /** The bonuses the year to date paid, each as s. 100(3) left it (at least nil). */
    static BigDecimal bonusesPaid(YearToDate ytd) {
        if (ytd.bonusesPaid() != null) {
            return ytd.bonusesPaid();
        }
        return ytd.bonuses()
                .subtract(ytd.bonusesRpp())
                .subtract(ytd.bonusesEnhanced())
                .max(BigDecimal.ZERO);
    }

    /**
     * The insurable earnings the year to date paid: {@link YearToDate#insurable}, else, as the request's
     * insurableEarnings reads when left out, its remuneration (or, without one, the pensionable earnings), less the
     * earlier bonuses' non-cash parts, which the request's bonusesNonCashBenefits says aren't insurable.
     */
    static BigDecimal insurablePaid(YearToDate ytd) {
        if (ytd.insurable() != null) {
            return ytd.insurable();
        }
        BigDecimal paid = ytd.remuneration() == null ? ytd.pensionable() : ytd.remuneration();
        return paid.subtract(ytd.bonusesNonCash());
    }

    /** The pay's regular remuneration alone, as the request directs its deductions: {@link Case#regularAlone}. */
    private static RegularPay alone(Case c) {
        return c.regularAlone() != null
                ? c.regularAlone()
                : RegularPay.builder()
                        .grossPay(c.grossPay())
                        .arrears(BigDecimal.ZERO)
                        .benefits(c.benefits())
                        .rpp(c.rpp())
                        .support(c.support())
                        .unionDues(c.unionDues())
                        .enhancedCpp(BigDecimal.ZERO)
                        .build();
    }

    /**
     * One of the year's other pays as s. 100(3) deems it: the regular pay alone worked as a pay of its own on the year
     * to date {@code ytd} (this pay's, or the period's before its first payment, {@link #periodRegular}), its cash
     * bearing its tax, CPP and EI and then what the employee directs (PayrollYearModel's cash, the design's order: each
     * line whole or none, by the rule, as this payment's employer's facts of what it didn't deduct are of this payment
     * alone), less the F, U1 and F2 it deducts and the enhanced CPP of the CPP it deducts (s. 100(3)(e)). It recovers
     * nothing: this pay's recovered enhanced CPP, deducted from this payment alone, isn't its. {@code employerPaid}: of
     * its F, the premiums the employer pays the plan itself.
     */
    private static BigDecimal otherPay(
            RegularPay alone, Case c, YearToDate ytd, Context x, @Nullable BigDecimal employerPaid) {
        Case one = c.toBuilder()
                .grossPay(alone.grossPay())
                .arrears(BigDecimal.ZERO)
                .benefits(alone.benefits())
                .bonus(BigDecimal.ZERO)
                .bonusRpp(BigDecimal.ZERO)
                .bonusNonCash(BigDecimal.ZERO)
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(alone.rpp())
                .employerPaid(employerPaid)
                .bonusEmployerPaid(null)
                .recoveredEnhanced(null)
                .support(alone.support())
                .unionDues(alone.unionDues())
                .periodRegular(null)
                .regularAlone(null)
                .laterRate(null)
                // Each a period's only payment on its pay day, with no lapse's benefit (given once, with this one).
                .notOnPayDay(false)
                .earlierOrdinary(null)
                .earlierPayments(null)
                .lapsedBenefit(null)
                .supportNotDeducted(null)
                .unionDuesNotDeducted(null)
                .rppNotDeducted(null)
                .bonusRppNotDeducted(null)
                .cppNotDeducted(null)
                .secondNotDeducted(null)
                .eiNotDeducted(null)
                .build();
        // Its own tax, which its cash bears first, on a year whose later pays are each as it is.
        Context alike = x.alike();
        Pay full = pay(one, ytd, alike);
        PayrollYearModel.Cash cash = PayrollYearModel.cash(one, ytd, alike, full, BigDecimal.ZERO, false)
                .cash();
        return alone.toBuilder()
                .rpp(alone.rpp().subtract(cash.rppNotDeducted()))
                .support(alone.support().subtract(cash.supportNotDeducted()))
                .unionDues(alone.unionDues().subtract(cash.unionDuesNotDeducted()))
                .enhancedCpp(enhanced(
                        x.tables(),
                        full.cpp().subtract(cash.cppNotDeducted()),
                        full.secondCpp().subtract(cash.secondNotDeducted())))
                .build()
                .deemed();
    }

    /** A pay period's regular remuneration {@code rate} (its taxable benefits with it) as s. 100(3), (3.1) deem it. */
    private static PeriodPayment deemed(
            BigDecimal rate, BigDecimal enhancedOnIt, Case c, BigDecimal periods, BigDecimal f1) {
        return new PeriodPayment(
                beforeShares(rate, enhancedOnIt, c)
                        .multiply(periods)
                        .subtract(c.northern())
                        .subtract(f1),
                periods);
    }

    /**
     * A pay period's payment as s. 100(3), (3.1) deem it, kept exactly as {@code timesPeriods} ÷ {@code periods}: s.
     * 100(3.1)'s shares and s. 103(2)(a)(ii)'s "bonus payment divided by the number of pay periods" are quotients no
     * decimal holds (an assumed $3,253.00 semi-monthly at DECIMAL64 is $3,252.99999999999967, the Schedule I range
     * below the one it starts), so the payment is placed in its range and taken in proportion multiplied out.
     */
    record PeriodPayment(BigDecimal timesPeriods, BigDecimal periods) {

        /** s. 103(2)(a)'s assumed remuneration: this regular remuneration and the bonus ÷ the pay periods. */
        PeriodPayment withBonus(BigDecimal bonus) {
            return new PeriodPayment(timesPeriods.add(bonus), periods);
        }

        int compareTo(BigDecimal amount) {
            return timesPeriods.compareTo(amount.multiply(periods));
        }

        /** The whole increments from {@code from} to the payment, the payment at least {@code from}. */
        BigDecimal incrementsFrom(BigDecimal from, BigDecimal increment) {
            return timesPeriods
                    .subtract(from.multiply(periods))
                    .divide(increment.multiply(periods), 0, RoundingMode.FLOOR);
        }

        /** {@code amount} × the payment ÷ {@code whole}, to the cent. */
        BigDecimal proportionOf(BigDecimal amount, BigDecimal whole) {
            return cents(timesPeriods.multiply(amount).divide(whole.multiply(periods), MC));
        }
    }

    /** s. 100(3) alone: the pay less what's deducted from it, before s. 100(3.1)'s and s. 153(1.1)'s shares. */
    private static BigDecimal beforeShares(BigDecimal rate, BigDecimal enhancedOnIt, Case c) {
        return rate.subtract(c.rpp())
                .subtract(c.unionDues())
                .subtract(c.support())
                .subtract(enhancedOnIt);
    }

    /**
     * The enhanced CPP deducted from a payment, Reg. 100(3)(e)'s "amount that is deductible under paragraph 60(e.1) of
     * the Act" the employer "deducts or withholds from a payment of remuneration". ITA s. 60(e.1) (stored in
     * {@code ita-2026-11-12.xml}) deducts the lesser of the total employee contributions payable for the year under
     * CPP Act s. 8(1.1) or (1.2) and the maximum amount of such contributions payable under the plan, which CPP Act
     * s. 8(1.1), (1.2) make "by deduction ... from the remuneration". What's deducted from each payment is what CPP
     * Regulations s. 5 and s. 5.1
     * determine for it: s. 5(2) for the qualifying payment (ordinary remuneration, its period's exemption off), s. 5(3)
     * for the portion that isn't (a bonus or a retroactive increase, no exemption), each a single amount of the base
     * and the first additional contribution together, of which the first additional is D/(C + D), here to the cent as
     * an amount deducted from a payment is (half up, as s. 5(2) rounds); s. 5.1 the second additional on the payment.
     * One pay holding both portions has one s. 5(8) and s. 5.1(3) room: the regular pay, determined each period, takes
     * it first and the non-periodic portion what's left; s. 5.1's E likewise counts the regular pay before the bonus.
     * Not T4127's F5A and F5B, which share the pay's F5 by the portions' sizes and so give the bonus part of the
     * regular pay's exemption: $1,000 weekly with a $2,500 bonus deducts $55.50 from the pay (s. 5(2), $9.33 of it
     * first additional) and $148.75 from the bonus ($25.00); F5A is $9.81 and F5B $24.52.
     */
    static BigDecimal enhanced(Tables t, BigDecimal contributions, BigDecimal second) {
        return enhanced(t.cppRate(), contributions, second);
    }

    /** That, of contributions at {@code cppRate} (Regulations s. 5(2)'s C + D for their year). */
    static BigDecimal enhanced(BigDecimal cppRate, BigDecimal contributions, BigDecimal second) {
        return cents(contributions.multiply(FIRST_ADDITIONAL_RATE).divide(cppRate, MC))
                .add(second);
    }

    /**
     * s. 102(1) on a payment Schedule I has a range for; s. 106(1) on one it hasn't: "(a) for a period for which no
     * provision is made in Schedule I" (quarterly, semi-annual and annual pays: s. 1 has none) or "(b) for a pay period
     * referred to in Schedule I in an amount that is greater than any amount provided for therein". Below the first
     * range neither applies: s. 102(1)(c)'s A is the mid-point of the range "in which falls" the payment, and there is
     * none, so no notional remuneration and nothing determined to deduct (ITA s. 153(1): "such amount as is determined
     * in accordance with prescribed rules"). Past the last range is from the cent after its "up to and including",
     * where the range, one increment wide, ends (midpoint).
     */
    static Determination determination(PeriodPayment payment, Case c, Context x, Expected expected) {
        List<Ranges> schedule = scheduleI(c.frequency());
        if (schedule == null || payment.compareTo(schedule.getLast().upTo().add(new BigDecimal("0.01"))) >= 0) {
            return proportion(payment, c, x, expected);
        }
        BigDecimal midpoint = midpoint(schedule, payment);
        if (midpoint == null) {
            BigDecimal credits = creditsMidpoint(personalCredits(c, x.tables(), BigDecimal.ZERO));
            return new Determination(credits, BigDecimal.ZERO, BigDecimal.ZERO, true, BigDecimal.ZERO);
        }
        return notional(midpoint, c, x);
    }

    /**
     * Schedule I s. 1's paragraph for the pay: none for quarterly, semi-annual or annual pays. Neither the Regulations
     * nor the Act index its ranges or its s. 2 personal-credit mid-points (s. 117.1(2) lists no amount of the
     * Regulations; Regulations s. 100(2) adjusts only the credits inside the definition of personal credits), and the
     * Schedule names no year, so its figures, unchanged since SOR/2007-149, apply as written in every year.
     */
    static @Nullable List<Ranges> scheduleI(Frequency frequency) {
        return switch (frequency) {
            case DAILY -> SCHEDULE_I.get(PayPeriod.DAILY);
            case WEEKLY -> SCHEDULE_I.get(PayPeriod.WEEKLY);
            case BIWEEKLY -> SCHEDULE_I.get(PayPeriod.BI_WEEKLY);
            case QUADRI_WEEKLY -> SCHEDULE_I.get(PayPeriod.FOUR_WEEK);
            case TWENTY_TWO_A_YEAR -> SCHEDULE_I.get(PayPeriod.PERIODS_22);
            case SEMI_MONTHLY -> SCHEDULE_I.get(PayPeriod.SEMI_MONTHLY);
            case MONTHLY -> SCHEDULE_I.get(PayPeriod.MONTHLY_12);
            case MONTHLY_FOR_TEN_MONTHS -> SCHEDULE_I.get(PayPeriod.MONTHLY_10);
            case HOURLY, SEMI_MONTHLY_FOR_TEN_MONTHS, QUARTERLY, SEMI_ANNUALLY, YEARLY -> null;
        };
    }

    /**
     * T4127's P for a case with no schedule to count from: an hourly or daily employee's pays given, else the
     * frequency's (CPP Regulations s. 5(5): an hour's pay one of 2,000, a day's one of 240, $1.75 and $14.58 of the
     * $3,500; (b)'s ten months' employee's 22, 20 or 10).
     */
    static int yearsPays(Case c) {
        return Objects.requireNonNullElse(c.payPeriodsInYear(), c.frequency().pays);
    }

    /**
     * Whether the frequency's pays fall on a schedule of dates: an hour's, a day's or a ten months' employee's don't.
     */
    static boolean dated(Frequency frequency) {
        return switch (frequency) {
            case HOURLY, DAILY, TWENTY_TWO_A_YEAR, SEMI_MONTHLY_FOR_TEN_MONTHS, MONTHLY_FOR_TEN_MONTHS -> false;
            case WEEKLY, BIWEEKLY, QUADRI_WEEKLY, SEMI_MONTHLY, MONTHLY, QUARTERLY, SEMI_ANNUALLY, YEARLY -> true;
        };
    }

    /**
     * The mid-point of the range the payment falls in. Each range is one increment wide, from its start to the cent
     * before the next ($403 to $406.99 bi-weekly): Schedule I builds the ranges by their increments, so the range is
     * the $4 from $403 to $407, its mid-point $405, half an increment above its start; the ".99" only names the last
     * cent in it. Null below the first range.
     */
    static @Nullable BigDecimal midpoint(List<Ranges> schedule, PeriodPayment payment) {
        for (Ranges r : schedule) {
            BigDecimal next = r.upTo().add(new BigDecimal("0.01"));
            if (payment.compareTo(r.from()) >= 0 && payment.compareTo(next) < 0) {
                BigDecimal steps = payment.incrementsFrom(r.from(), r.increment());
                return r.from()
                        .add(steps.multiply(r.increment()))
                        .add(r.increment().divide(BigDecimal.TWO, MC));
            }
        }
        return null;
    }

    /**
     * s. 102(1)(c) to (i). B, "the maximum number of such pay periods in that year", is the pays the year's schedule
     * has (27 bi-weekly in a year that has 27); the brackets are s. 117(2)'s as s. 117.1 adjusts them, the appropriate
     * percentage the lowest rate (ITA s. 248); (e)(iv)'s "contribution rate" is the base rate alone (CPP Act s. 2(1):
     * s. 11.1 and Schedule 1, not s. 11.2's additional rates), its exemption CPP Act s. 20's. The maximums are the
     * employee's for the year: nil EI for an employee whose employment isn't insurable, nil CPP when the year has no
     * contributory months or the employee elected to stop, else the prorated maximum (CPP Act ss. 17, 19). No Canada
     * employment amount and no s. 60(e.1) deduction in the tax: (e) lists what's deducted, and they aren't in it (the
     * enhanced contributions come off the payment instead, s. 100(3)(e)).
     */
    static Determination notional(BigDecimal midpoint, Case c, Context x) {
        var t = x.tables();
        BigDecimal periods = BigDecimal.valueOf(x.pays());
        BigDecimal remuneration = midpoint.multiply(periods);
        BigDecimal credits = creditsMidpoint(personalCredits(c, t, remuneration));
        BigDecimal ei = remuneration.multiply(t.eiRate()).min(maximumPremium(c, t));
        BigDecimal cpp = remuneration
                .subtract(YEARS_BASIC_EXEMPTION)
                .max(BigDecimal.ZERO)
                .multiply(t.baseRate())
                .min(maximumBase(c, x));
        List<BigDecimal> rates = t.federalRates();
        BigDecimal lowest = rates.getFirst();
        BigDecimal tax = exactTax(remuneration, t.federalThresholds(), rates)
                .subtract(lowest.multiply(credits.add(ei).add(cpp)))
                .max(BigDecimal.ZERO);
        return new Determination(credits, tax, fiveCents(tax.divide(periods, MC)), true, remuneration);
    }

    /**
     * s. 106(1), to the cent (it names no rounding). The tax "that may reasonably be expected to be payable under the
     * Act" is Part I's on the aggregate as the amount taxable (s. 117(2)) less the appropriate percentage × the credits
     * the employee's return (s. 227(2), the TD1) claims, or the basic personal amount on that income when none is filed
     * (s. 227(3)), the year's base CPP contributions and EI premiums (s. 118.7) and the Canada employment amount (s.
     * 118(10)): the tax payable under the Act, not s. 102's notional tax, whose personal credits are a defined term of
     * the Regulations. A payment s. 100(3) leaves below nil has nil deducted from it: "the amount to be deducted or
     * withheld ... from any such payment" is never less than nothing, so no negative proportion is withheld. The
     * year's base contributions are worked in twelfths and divided last: the prorated exemption ($3,500 × 11 ÷ 12) is a
     * quotient no decimal holds, and its DECIMAL64 rounding moved an exact half cent of tax ($2,141.755) to the cent
     * below.
     */
    static Determination proportion(PeriodPayment payment, Case c, Context x, Expected e) {
        var t = x.tables();
        BigDecimal credits = c.federalClaim() == null ? basicPersonalAmount(t, e.remuneration()) : c.federalClaim();
        BigDecimal cpp = e.pensionable()
                .multiply(TWELVE)
                .subtract(YEARS_BASIC_EXEMPTION.multiply(BigDecimal.valueOf(x.months())))
                .max(BigDecimal.ZERO)
                .multiply(t.baseRate())
                .divide(TWELVE, MC)
                .min(maximumBase(c, x));
        BigDecimal ei = e.insurable().multiply(t.eiRate()).min(maximumPremium(c, t));
        BigDecimal employment = e.employment().max(BigDecimal.ZERO).min(t.canadaEmploymentAmount());
        List<BigDecimal> rates = t.federalRates();
        BigDecimal lowest = rates.getFirst();
        BigDecimal tax;
        if (e.exactRemuneration() != null) {
            tax = exactTax(e.exactRemuneration().atLeastZero(), t.federalThresholds(), rates)
                    .minus(Ratio.of(lowest)
                            .times(Ratio.of(credits.add(cpp).add(ei).add(employment))))
                    .atLeastZero()
                    .decimal(MC);
        } else {
            tax = exactTax(e.remuneration().max(BigDecimal.ZERO), t.federalThresholds(), rates)
                    .subtract(lowest.multiply(credits.add(cpp).add(ei).add(employment)))
                    .max(BigDecimal.ZERO);
        }
        BigDecimal perPay =
                e.remuneration().signum() <= 0 || payment.timesPeriods().signum() <= 0
                        ? BigDecimal.ZERO
                        : payment.proportionOf(tax, e.remuneration());
        return new Determination(credits, tax, perPay, false, e.remuneration());
    }

    /**
     * The year's remuneration as reasonably expected ({@link #periodRegular}'s year): {@code yearOfRegular}, the
     * regular pays (the northern and authorized deductions whole, not as the shares a pay takes, so no division rounds
     * it), with this payment's bonus ({@code bonus}) and the year's earlier ones (each as s. 100(3) left it as paid,
     * the bonuses less their contributions and the enhanced CPP deducted from them,
     * {@link YearToDate#bonusesEnhanced}); and what the tax expected on it is worked from, the same year, gross: the
     * year to date's employment income (IYTD), pensionable earnings (PIYTD) and insurable earnings
     * ({@link #insurablePaid}) as paid, this pay's own (its arrears and a lapse's benefit with it once, ITA s.
     * 6(1)(a)), and the later pay periods ({@link Context#laterPays}) at {@code rate} (gross pay and taxable benefits)
     * and {@code insurableRate} (the gross pay: not the taxable benefits or a bonus's non-cash part, SOR/97-33 s.
     * 2(3)(a)). The CPP credit (ITA s. 118.7) is on the contributions payable, so on contributory salary and wages
     * alone (CPP Act ss. 8(1), 12(1): none received before 18, in a month excluded by disability, after an election or
     * after 70): this pay's pensionable earnings only where it contributes, and the later pays' only where their pay
     * does ({@link Context#laterCovered}).
     */
    static Expected expected(
            Case c,
            YearToDate ytd,
            Context x,
            BigDecimal yearOfRegular,
            BigDecimal bonus,
            BigDecimal rate,
            BigDecimal insurableRate) {
        BigDecimal later = BigDecimal.valueOf(x.laterPays());
        BigDecimal earlier = bonusesPaid(ytd);
        BigDecimal own = c.grossPay().add(c.benefits()).add(c.arrears()).add(c.bonus());
        BigDecimal paid = ytd.remuneration() == null ? ytd.pensionable() : ytd.remuneration();
        BigDecimal employment = paid.add(own).add(rate.multiply(later));
        BigDecimal pensionable = ytd.pensionable()
                .add(x.contributes() ? own : BigDecimal.ZERO)
                .add(rate.multiply(BigDecimal.valueOf(x.laterCovered())));
        BigDecimal insurable = c.eiExempt()
                ? BigDecimal.ZERO
                : insurablePaid(ytd)
                        .add(c.grossPay())
                        .add(c.arrears())
                        .add(c.insurableBonus())
                        .add(insurableRate.multiply(later));
        BigDecimal beforeF1 = yearOfRegular.add(bonus).add(earlier);
        Integer left = c.authorizedPaysLeft();
        BigDecimal f1Total = c.authorized().total();
        if (left != null && f1Total.signum() > 0) {
            Ratio exactRemuneration =
                    Ratio.of(beforeF1).minus(Ratio.of(f1Total).times(x.pays()).dividedBy(left));
            return new Expected(exactRemuneration.decimal(MC), exactRemuneration, pensionable, insurable, employment);
        }
        return new Expected(beforeF1.subtract(f1Total), null, pensionable, insurable, employment);
    }

    /**
     * Regulations s. 100(1) "personal credits", (b) the credits the employee's return (the TD1's claim) states; the
     * basic personal amount alone without one (ITA s. 227(3)). So a claim under the basic personal amount still counts
     * as that amount. Its income (s. 118(1.1)'s H) is the notional remuneration, the amount s. 102(1)(e)(i) takes "as
     * if that amount represented the employee's amount taxable for that year".
     */
    static BigDecimal personalCredits(Case c, Tables t, BigDecimal income) {
        BigDecimal basic = basicPersonalAmount(t, income);
        return c.federalClaim() == null ? basic : basic.max(c.federalClaim());
    }

    /**
     * ITA s. 118(1.1), as line 30000's worksheet writes it, to the cent, B = C − D × E with E unrounded (D times the
     * excess, divided by the range once, then the line rounded): the tax s. 106(1) expects payable is the return's,
     * which reads the line as written (s. 102's credits are only placed in a Schedule I range by it).
     */
    static BigDecimal basicPersonalAmount(Tables t, BigDecimal income) {
        BigDecimal from = t.federalThresholds().get(2);
        BigDecimal to = t.federalThresholds().get(3);
        BigDecimal range = to.subtract(from);
        BigDecimal excess = income.subtract(from).max(BigDecimal.ZERO).min(range);
        BigDecimal d = t.bpafMaximum().subtract(t.bpafMinimum());
        return cents(t.bpafMaximum().subtract(d.multiply(excess).divide(range, MC)));
    }

    /** Schedule I s. 2, unindexed ({@link #scheduleI}). */
    static BigDecimal creditsMidpoint(BigDecimal credits) {
        for (CreditRange r : PERSONAL_CREDIT_RANGES) {
            if (credits.compareTo(r.upTo()) <= 0) {
                return r.midpoint();
            }
        }
        return credits;
    }

    private static BigDecimal maximumPremium(Case c, Tables t) {
        return c.eiExempt() ? BigDecimal.ZERO : t.maximumPremium();
    }

    private static BigDecimal maximumBase(Case c, Context x) {
        return c.cppStopped() || x.months() == 0 ? BigDecimal.ZERO : x.tables().maximumBaseCpp(x.months());
    }

    /** s. 102(1)(i)(ii). */
    static BigDecimal fiveCents(BigDecimal amount) {
        return halfHigher(amount.multiply(BigDecimal.valueOf(20)), 0)
                .divide(BigDecimal.valueOf(20), 2, RoundingMode.UNNECESSARY);
    }

    private static boolean reached(BigDecimal toDate, BigDecimal deducted, BigDecimal maximum) {
        return toDate.add(deducted).compareTo(centsBelow(maximum)) >= 0;
    }

    /**
     * A year's maximum as a cap on what's deducted: the aggregate "shall not exceed" it (CPP Regulations ss. 5(8),
     * 5.1(3)), so to the cent below, where T4127 chapter 6 rounds C's and C2's (i) half up.
     */
    static BigDecimal centsBelow(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.FLOOR);
    }

    /**
     * K2's base share of a pay's contributions, C × (0.0475/0.0575) from 2027 (0.0495/0.0595 to 2026), a contribution
     * for the pay period and so to the cent (T4127 chapter 1; its January 2026 edition's regular bonus example's K2 of
     * $491.63 is 52 × $46.17 + $123.75 + $74.25 at 14% with EI's).
     */
    private static BigDecimal base(Tables t, BigDecimal contributions) {
        return cents(contributions.multiply(t.baseRate()).divide(t.cppRate(), MC));
    }

    /**
     * K2 (T4127 chapter 4): P × the regular pay's CPP (its base share) and EI, at most the year's maximums. Its note
     * recommends the maximum in the pay that reaches it and after; the request's choice (PayTaxBasis) is the note
     * judged on the regular pay, and the bonus steps add to that the bonus's share (the pay's with it less without it,
     * step 1) and the earlier bonuses' at the year's rates (both steps), as the regular bonus example does, at most the
     * maximums. A recommendation T4127 leaves to the employer is a choice, not the law: the model takes the
     * calculator's.
     */
    private static BigDecimal credit(boolean applies, boolean reached, BigDecimal annual, BigDecimal maximum) {
        if (!applies) {
            return BigDecimal.ZERO;
        }
        return reached ? maximum : annual.min(maximum);
    }

    /**
     * CPP Regulations s. 5(2), (3), (5) to (8): the ordinary remuneration of the period (the pay and its taxable
     * benefits) less the period's exemption, rounded on its own, and {@code other}, the portion that is "not a
     * qualifying payment" (s. 5(3): the bonus, a retroactive increase, arrears), one portion with no exemption, rounded
     * once; the maximum the rates × (the person's maximum pensionable earnings less their basic exemption), each
     * prorated by the CPP months (ss. 17, 19). s. 5(2)'s result is kept below nil where the pay is under the exemption,
     * since (2) is "subject to" (6), which adds its amount "for each pay period" with no condition; the sum is the
     * amount deducted, so nil at least, and the pay's unused exemption doesn't reduce the bonus's. Remuneration off a
     * pay day ({@link Case#notOnPayDay}) isn't "paid ... on a pay day in respect of employment in the relevant pay
     * period" (s. 3's ordinary remuneration), so s. 5(3) on all of it. (2)'s A is "the qualifying payment of
     * remuneration for the pay period" and B the exemption "in respect of the pay period": one A and one B a period, so
     * a later payment of the period ({@link Case#earlierOrdinary}) deducts the period's figure on its ordinary
     * remuneration to date less that figure on the earlier payments'. (7)'s "basic exemption for the pay period" is
     * (5)'s, whatever an earlier payment took of it.
     */
    static BigDecimal cpp(BigDecimal qualifying, BigDecimal notQualifying, YearToDate ytd, Context x, Case c) {
        if (!x.contributes()) {
            return BigDecimal.ZERO;
        }
        BigDecimal exemption = PERIOD_EXEMPTION.get(x.ordinary());
        BigDecimal onPay;
        BigDecimal other = notQualifying;
        if (c.notOnPayDay()) {
            onPay = BigDecimal.ZERO;
            other = other.add(qualifying);
        } else {
            BigDecimal before = Objects.requireNonNullElse(c.earlierOrdinary(), BigDecimal.ZERO);
            onPay = periodFigure(before.add(qualifying), exemption, x).subtract(periodFigure(before, exemption, x));
        }
        BigDecimal total = onPay.add(cents(other.multiply(x.tables().cppRate())));
        if (qualifying.add(notQualifying).compareTo(exemption) > 0) {
            total = total.max(MINIMUM_PREMIUM);
        }
        BigDecimal left = centsBelow(x.tables().maximumCpp(x.months()).subtract(ytd.cpp()));
        return total.min(left).max(BigDecimal.ZERO);
    }

    /**
     * A pay period's base and first additional contributions on its qualifying payments {@code qualifying}: s. 5(2)'s
     * figure plus (6)'s amount, nil at least.
     */
    static BigDecimal periodFigure(BigDecimal qualifying, BigDecimal exemption, Context x) {
        return formula(qualifying, exemption, x.tables().cppRate())
                .add(extraPeriod(exemption, x))
                .max(BigDecimal.ZERO);
    }

    /**
     * CPP Regulations s. 5(2)'s (A − B) × (C + D), to the nearest cent, a tie to the higher of the two (so a negative
     * tie toward nil: −$0.595 is −$0.59); below nil where A is under B.
     */
    static BigDecimal formula(BigDecimal qualifying, BigDecimal exemption, BigDecimal rates) {
        return cents(qualifying.subtract(exemption).multiply(rates));
    }

    /**
     * CPP Regulations s. 5(6)'s amount for a pay period of a year with "27 bi-weekly or 53 weekly pay periods ending"
     * in it, else nil: (a) the Year's Basic Exemption ÷ 27 or 53, cents dropped; (b) the period's exemption under (5)
     * less it; (c) × the rates, to the cent, a tie to the higher. "The employee's basic exemption for the year" is the
     * Year's Basic Exemption, never prorated: in s. 5 "the employee's basic exemption" is the period's share under (5),
     * unprorated ((5)(a)(x): an employee paid annually, $3,500), and (b) sets (a) against that share.
     */
    static BigDecimal extraPeriod(BigDecimal exemption, Context x) {
        boolean extra = (x.ordinary() == 26 && x.pays() == 27) || (x.ordinary() == 52 && x.pays() == 53);
        if (!extra) {
            return BigDecimal.ZERO;
        }
        BigDecimal share = YEARS_BASIC_EXEMPTION.divide(BigDecimal.valueOf(x.pays()), 2, RoundingMode.DOWN);
        return cents(exemption.subtract(share).multiply(x.tables().cppRate()));
    }

    /**
     * CPP Regulations s. 5.1. "Remuneration" there is contributory salary and wages (s. 3), so a pay outside the CPP
     * months adds nothing to the year's.
     */
    static BigDecimal secondCpp(BigDecimal payment, YearToDate ytd, Context x) {
        if (!x.contributes()) {
            return BigDecimal.ZERO;
        }
        var t = x.tables();
        BigDecimal mpe = prorated(t.ympe(), x.months());
        BigDecimal e = payment.add(ytd.pensionable()).subtract(ytd.pensionable().max(mpe));
        if (e.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal left = centsBelow(t.maximumSecondCpp(x.months()).subtract(ytd.secondCpp()));
        return cents(e.multiply(SECOND_ADDITIONAL_RATE)).min(left).max(BigDecimal.ZERO);
    }

    /**
     * SOR/97-33 s. 3(3) to (5); EI Act s. 82(2). Non-cash taxable benefits aren't insurable earnings (s. 2(3)(a)). The
     * employer's is 1.4 × each pay's, to the cent (EI Act ss. 68, 82(1)(b): the premium "for that period").
     */
    static BigDecimal ei(BigDecimal insurable, YearToDate ytd, Tables t) {
        if (insurable.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal premium = cents(insurable.multiply(t.eiRate())).max(MINIMUM_PREMIUM);
        return premium.min(t.maximumPremium().subtract(ytd.ei())).max(BigDecimal.ZERO);
    }

    /**
     * T4127 steps 2 to 6 on one A: K1 to K4, T3, T1; K1P, K2P, T4, V1, V2, S, T2; T. T4127 rounds each contribution and
     * premium for the pay period to the cent (chapter 1), K2's base share of one among them ({@link #base}), F5, F5A
     * and F5B to the cent (its examples), the BPAF to the cent, and T, the pay's tax ("can be rounded to the nearest
     * multiple of $0.05 or $0.01", step 6: the model takes the cent, as the calculator does; the federal part is Reg.
     * 102(1)(i)'s five cents all the same); A, the K's, T1 to T4, V1, V2 and S are not rounded, a formula's working
     * figures that no form has the filer write, shown at the cent ({@link #money}). A negative A (T = L) is shown as
     * nil, as a year's income is.
     */
    static Tax tax(
            Case c, Tables t, int p, BigDecimal a, BigDecimal employment, BigDecimal cppCredit, BigDecimal eiCredit) {
        BigDecimal lowest = t.federalRates().getFirst();
        BigDecimal tc = c.federalClaim() == null ? bpaf(t, a.add(c.northern())) : c.federalClaim();
        BigDecimal t3 = bracketTax(a, t.federalThresholds(), t.federalRates())
                .subtract(lowest.multiply(tc))
                .subtract(lowest.multiply(cppCredit.add(eiCredit)))
                .subtract(lowest.multiply(employment.max(BigDecimal.ZERO).min(t.canadaEmploymentAmount())))
                .max(BigDecimal.ZERO);
        // T4127's T1 by its own name: T3 less nothing outside Quebec and with no labour-sponsored funds credit.
        //noinspection UnnecessaryLocalVariable
        BigDecimal t1 = t3;

        BigDecimal lowestOntario = t.ontarioRates().getFirst();
        BigDecimal tcp = c.provincialClaim() == null ? t.ontarioBasicPersonalAmount() : c.provincialClaim();
        BigDecimal t4 = bracketTax(a, t.ontarioThresholds(), t.ontarioRates())
                .subtract(lowestOntario.multiply(tcp))
                .subtract(lowestOntario.multiply(cppCredit.add(eiCredit)))
                .max(BigDecimal.ZERO);
        BigDecimal v1 = t.surtaxFirstRate()
                .multiply(t4.subtract(t.surtaxFirst()).max(BigDecimal.ZERO))
                .add(t.surtaxSecondRate().multiply(t4.subtract(t.surtaxSecond()).max(BigDecimal.ZERO)));
        BigDecimal v2 = healthPremium(t, a);
        BigDecimal gross = t4.add(v1);
        BigDecimal y = t.reductionDependant().multiply(BigDecimal.valueOf(c.dependants()));
        BigDecimal s = gross.min(
                        BigDecimal.TWO.multiply(t.reductionBasic().add(y)).subtract(gross))
                .max(BigDecimal.ZERO);
        BigDecimal t2 = t4.add(v1).add(v2).subtract(s).max(BigDecimal.ZERO);

        // Ontario's part of the pay is its own T2 ÷ P to the cent: O. Reg. 138/17 s. 2 takes T4127's determination for
        // Ontario's tax, and T4127 rounds "an employee's income tax deduction for a certain pay period"; with the
        // federal part apart (s. 102), Ontario's deduction for the pay period is T2 ÷ P, not T4127's combined T less
        // its T1 ÷ P, which falls a cent as the pay rises where T1 ÷ P rounds up.
        BigDecimal periods = BigDecimal.valueOf(p);
        BigDecimal perPay;
        BigDecimal federalPerPay;
        BigDecimal provincialPerPay;
        if (a.signum() < 0) {
            perPay = c.additionalTax();
            federalPerPay = BigDecimal.ZERO;
            provincialPerPay = BigDecimal.ZERO;
        } else {
            perPay = cents(t1.add(t2).divide(periods, MC)).add(c.additionalTax());
            federalPerPay = cents(t1.divide(periods, MC));
            provincialPerPay = cents(t2.divide(periods, MC));
        }
        return new Tax(
                a, tc, t3, t1, tcp, t4, v1, v2, s, t2, c.additionalTax(), federalPerPay, provincialPerPay, perPay);
    }

    /** T4127 chapter 2's BPAF on NI = A + HD, to the cent. */
    static BigDecimal bpaf(Tables t, BigDecimal ni) {
        BigDecimal from = t.federalThresholds().get(2);
        BigDecimal to = t.federalThresholds().get(3);
        if (ni.compareTo(from) <= 0) {
            return t.bpafMaximum();
        }
        if (ni.compareTo(to) >= 0) {
            return t.bpafMinimum();
        }
        return cents(t.bpafMaximum()
                .subtract(ni.subtract(from)
                        .multiply(t.bpafMaximum().subtract(t.bpafMinimum()))
                        .divide(to.subtract(from), MC)));
    }

    static BigDecimal healthPremium(Tables t, BigDecimal a) {
        BigDecimal premium = BigDecimal.ZERO;
        for (var step : t.healthPremium()) {
            if (a.compareTo(step.over()) > 0) {
                premium = step.from()
                        .add(step.rate().multiply(a.subtract(step.base())))
                        .min(step.cap());
            }
        }
        return premium;
    }

    /** The case's pay, with the request's year to date. */
    static Pay pay(Case c) {
        return pay(c, c.ytd(), context(c));
    }

    /**
     * What a pay given alone shares of its year: the tables, the CPP months and the pay periods. It lists no pay after
     * it, so none is expected (Reg. 103(1), s. 106(1): {@link #expectedRemuneration}), whatever its schedule's dates.
     */
    static Context context(Case c) {
        Set<Integer> months = cppMonths(c);
        List<LocalDate> dates = payDates(c);
        // With a pay date, a weekly or bi-weekly year's periods are its schedule's (53 or 27 where they fall so).
        boolean scheduled =
                c.payDate() != null && (c.frequency() == Frequency.WEEKLY || c.frequency() == Frequency.BIWEEKLY);
        int pays = scheduled ? dates.size() : yearsPays(c);
        LocalDate date = c.payDate();
        boolean contributes = !c.cppStopped()
                && !months.isEmpty()
                && (date == null
                        || months.contains(date.getMonthValue())
                        || (c.owedAtDeath() && coversTheDeath(c.dateOfDeath(), date, months, c.disabledMonths())));
        return new Context(tables(c), maximumMonths(c, months), contributes, pays, c.frequency().pays, 0, 0);
    }

    /**
     * Whether pay owed at the death, received after it, is contributory salary and wages (CPP Act s. 12(1)): CPP covers
     * the death's month ({@code months}, the year's CPP months), so not where the employee had turned 70 ((d)), an
     * election was in effect at the death ((c), s. 12(1.1)(b), (c): from the month after it's made to the month after
     * it's revoked), or the month is excluded by disability ((b)). With no date of death given, the year's CPP months
     * (its pensionable months, given) are taken to end at the death, so CPP covers it where they're any, but for a pay
     * received in a month excluded by disability.
     */
    static boolean coversTheDeath(
            @Nullable LocalDate death, LocalDate paid, Set<Integer> months, Collection<Integer> disabledMonths) {
        if (death == null) {
            return !months.isEmpty() && !disabledMonths.contains(paid.getMonthValue());
        }
        return death.getYear() == paid.getYear() && months.contains(death.getMonthValue());
    }

    /** EI Act s. 96(1), (4), (5), the premiums required as T2204 (2025) line 10 writes them, to the cent. */
    static BigDecimal eiOverpayment(Tables t, BigDecimal insurable, BigDecimal deducted) {
        if (insurable.compareTo(EI_REFUND_EARNINGS) <= 0) {
            return deducted;
        }
        BigDecimal required = cents(insurable.min(t.maximumInsurableEarnings()).multiply(t.eiRate()));
        BigDecimal over = deducted.subtract(required).max(BigDecimal.ZERO);
        BigDecimal refund = EI_REFUND_EARNINGS.subtract(insurable.subtract(deducted));
        return refund.compareTo(BigDecimal.ONE) > 0 ? over.max(refund) : over;
    }

    /** EHT Act s. 2(2). */
    static BigDecimal ehtRate(BigDecimal remuneration) {
        for (var row : EHT_RATES) {
            if (remuneration.compareTo(row.upTo()) <= 0) {
                return row.rate();
            }
        }
        return EHT_TOP_RATE;
    }

    /** ss. 17, 17.1, 19. */
    static BigDecimal prorated(BigDecimal amount, int months) {
        return amount.multiply(BigDecimal.valueOf(months)).divide(TWELVE, MC);
    }

    /** Half up to the cent (T4127 chapter 1; CPP Regulations s. 5(2); SOR/97-33 s. 3(4)). */
    static BigDecimal cents(BigDecimal amount) {
        return halfHigher(amount, 2);
    }

    /** To {@code scale} decimals, a half to the higher. */
    static BigDecimal halfHigher(BigDecimal amount, int scale) {
        return amount.add(BigDecimal.valueOf(5, scale + 1)).setScale(scale, RoundingMode.FLOOR);
    }

    static BigDecimal thousandth(BigDecimal rate) {
        return halfHigher(rate, 3);
    }

    /** CPP Act s. 18(2), 18.1(2); EI Act s. 4(4). */
    static BigDecimal belowHundred(BigDecimal amount) {
        return amount.movePointLeft(2).setScale(0, RoundingMode.FLOOR).movePointRight(2);
    }

    /**
     * A figure as its line, or T4127's rounding, has it written: to the cent, half up. A working figure the law leaves
     * unrounded (T4127's A, T3, T1, T4, V1, V2, S and T2, which its rounding procedures round only as the pay period's
     * deduction; Reg. 102(1)(e)'s notional and s. 106(1)'s expected tax; Reg. 108(1.2)'s average monthly withholding;
     * EHT s. 2.1(7)'s threshold) is shown the same way, every money figure the response gives being to the cent, and
     * the model works from it unrounded. A figure below nil (s. 106(1)'s expected remuneration, when the authorized
     * deductions exceed the year's pay) is written as every response figure is, its half cent away from nil: T4127's
     * "round up" is for the deductions, never below nil, and no law rounds a negative working figure to the higher.
     */
    static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** To the dollar, half up: a line filed in dollars only (Precision.DOLLARS, the owner's convention). */
    static BigDecimal dollars(BigDecimal amount) {
        return halfHigher(amount, 0);
    }
}
