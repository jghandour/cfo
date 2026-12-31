package com.jagsits.financial.payroll;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@WithinBonus
@NotDeductedWithinDirected
@EmployerPaidWithinBenefits
@PeriodRegularRemunerationOfABonusAlone
@PaidInItsPayPeriod
@RppWithinRegisteredPlanContributions
@PaysLeftInYear
@RetroactiveIncreaseRate
@ElectedAtAge
@CppMonthsGiven
@DeathBeforeTheYearsEnd
@PaidAfterDeathOnlyIfOwed
@NotRecoveredWithinTwelveMonths
@FromFirstStoredYear(PayPeriodCalculator.class)
public class PayPeriodRequest implements YearsRead {

    @Min(2000)
    @Max(2200)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Year year;

    /** Grows the YMPE, EI maximum, brackets and credits for years after the latest reference data. Defaults to 0. */
    @NotNull
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @Builder.Default
    @Given
    Rate inflationRate = Rate.ZERO;

    /** How often the employee is paid: the number of pays in the year (T4127's P). */
    @FormLine(form = Form.T4127, line = "P", name = "Number of pay periods in the year")
    @NotNull
    @Builder.Default
    Frequency frequency = Frequency.BIWEEKLY;

    /** Gross pay for the period, pensionable and insurable. */
    @FormLine(
            form = Form.T4127,
            line = "I",
            name = "Gross remuneration for the pay period",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    Money grossPay;

    /**
     * Pay for an earlier pay period, missed then and paid with this one, apart from its gross pay: the remuneration of
     * the period it's paid in (Income Tax Regulations s. 102(1)), insurable and in T4127's I; the year s. 106(1) and s.
     * 103(1) expect counts it once. For the CPP it's paid in respect of employment in another pay period, so isn't
     * ordinary remuneration (CPP Regulations s. 3): no share of the basic exemption, s. 5(3)'s rate on it, with a
     * bonus as one portion.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "102(1)(c)", name = "Notional remuneration for the year")
    Money arrears = Money.ZERO;

    /**
     * A non-periodic payment made with this pay: CPP and EI on it without a share of the basic exemption; its federal
     * tax by Income Tax Regulations s. 103 (bonusType), the province's by T4127's method for non-periodic payments.
     */
    @FormLine(form = Form.T4127, line = "B", name = "Gross bonus", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money bonus = Money.ZERO;

    /**
     * A bonus (Income Tax Regulations s. 103(2)) or a retroactive increase in remuneration (s. 103(3)); alike under s.
     * 103(1)'s threshold.
     */
    @NotNull
    @Builder.Default
    BonusType bonusType = BonusType.BONUS;

    /**
     * For a retroactive increase: the regular pay for one period at the previous rate, gross (s. 103(3)(b)'s "previous
     * rate of remuneration"); the pay's taxable benefits and deductions are taken as this pay's.
     */
    @Statute(
            act = Act.INCOME_TAX_REGULATIONS,
            section = "103(3)",
            name = "Withholding on a retroactive increase to an employee of higher remuneration")
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money previousGrossPay;

    /**
     * For a retroactive increase: s. 103(3)(c)'s "number of pay periods in respect of which the increase in
     * remuneration is retroactive".
     */
    @Statute(
            act = Act.INCOME_TAX_REGULATIONS,
            section = "103(3)",
            name = "Withholding on a retroactive increase to an employee of higher remuneration")
    @Min(1)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Integer retroactivePayPeriods;

    /**
     * For a bonus paid on its own, on another day of the pay period in which it's paid (the period crossing the year's
     * start, the year before's): that period's regular remuneration (Income Tax Regulations s. 103(2)(a)(i), "paid ...
     * in the pay period in which the [bonus] is paid"), as its own pay had it: its gross pay, arrears and taxable
     * benefits (T4127's I) and what s. 100(3) took off it (F, F2, U1, and F5A, the enhanced CPP deducted from it). The
     * bonus's federal part is s. 103(2) on it (s. 100(3.1)'s and F1's shares the period's; the pay periods and rates
     * the bonus's year's), and the province's T4127 A takes it for I. Empty: the pay's own, as when none was paid on
     * another day.
     */
    @Statute(
            act = Act.INCOME_TAX_REGULATIONS,
            section = "103(2)",
            name = "Withholding on a bonus to an employee of higher remuneration")
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    RegularRemuneration payPeriodRegularRemuneration;

    /**
     * Contributions to a registered pension plan, an RRSP, a PRPP or a retirement compensation arrangement the
     * employee directs deducted from the pay and sent to the plan: off the pay's taxable income as far as deducted
     * (T4127's F), and deducted on the return.
     */
    @FormLine(
            form = Form.T4127,
            line = "F",
            name = "Registered plan contributions deducted from the pay",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money registeredPlanContributions = Money.ZERO;

    /**
     * Those directed from the bonus with this pay: off its taxable amount as far as deducted (T4127's F3), and deducted
     * on the return.
     */
    @FormLine(
            form = Form.T4127,
            line = "F3",
            name = "Registered plan contributions deducted from the bonus",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money bonusRegisteredPlanContributions = Money.ZERO;

    /**
     * Of the bonus, the part that's a non-cash benefit, such as an employer's contribution to a group RRSP the employee
     * can't withdraw before retirement or termination (T4130): the bonus's under s. 103 and T4127's B, pensionable with
     * it, not insurable (EI Insurable Earnings and Collection of Premiums Regulations s. 2(3)(a)) and not paid in cash.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money bonusNonCashBenefit = Money.ZERO;

    /**
     * Of the registered plan contributions (F), the RRSP premiums the employer pays the plan itself as a non-cash
     * benefit (an employer's contribution to a group RRSP, T4130), in the pay's taxable benefits: F as Income Tax
     * Regulations s. 100(3)(c) lets it be, the employer believing it deductible, but not deducted from the cash paid.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money employerPaidRegisteredPlanContributions = Money.ZERO;

    /**
     * Of the bonus's registered plan contributions (F3), the RRSP premiums the employer pays the plan itself, in the
     * bonus's non-cash benefit.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money bonusEmployerPaidRegisteredPlanContributions = Money.ZERO;

    /**
     * Of the registered plan contributions deducted from the pay and its bonus (T4127's F and F3), those to a
     * registered pension plan or deductible ones to a retirement compensation arrangement: T4 box 20's (RC4120: an
     * RRSP's, a PRPP's or an FHSA's aren't), so the year's T4 holds them; a pay's own deductions don't read it. Left
     * out, none.
     */
    @FormLine(form = Form.T4, line = "20", name = "RPP contributions", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money rppContributions = Money.ZERO;

    /**
     * Alimony or maintenance a legal document dated before May 1, 1997 requires deducted from the pay (T4127's F2): off
     * the pay's taxable income as far as deducted, and deducted on the return (line 22000, ITA s. 60(b)).
     */
    @FormLine(
            form = Form.T4127,
            line = "F2",
            name = "Support payments deducted from the pay",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money supportPayments = Money.ZERO;

    /**
     * Union dues directed from the pay (T4127's U1): off the pay's taxable income as far as deducted, and deducted on
     * the return (line 21200, ITA s. 8(1)(i)(iv), (vi)), all of them: none taken as levied for a pension,
     * superannuation or insurance, which s. 8(5) disallows.
     */
    @FormLine(form = Form.T4127, line = "U1", name = "Union dues for the pay period", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money unionDues = Money.ZERO;

    /**
     * Of the support payments directed (F2), what the employer didn't deduct: the employer's fact, as no Act sizes what
     * it deducts of a deduction the employee directs (Income Tax Regulations s. 100(3): what it "deducts or
     * withholds"). Empty: deducted whole where the cash bears it after the tax, CPP, EI and the directed deductions
     * before it, else none.
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "100(3)(d)", name = "Support payments not deducted")
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money supportPaymentsNotDeducted;

    /** Of the union dues directed (U1), what the employer didn't deduct; empty as for F2. */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "100(3)(b)", name = "Union dues not deducted")
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money unionDuesNotDeducted;

    /**
     * Of the registered plan contributions directed from the cash (F less the premiums the employer pays the plan
     * itself), what the employer didn't deduct; empty as for F2.
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "100(3)", name = "Registered plan contributions not deducted")
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money registeredPlanContributionsNotDeducted;

    /** The same of the bonus's (F3 less the premiums the employer pays the plan itself); empty as for F2. */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "100(3)", name = "Registered plan contributions not deducted")
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money bonusRegisteredPlanContributionsNotDeducted;

    /**
     * Of the pay's contributions at the base and first additional rates (C, a lapse benefit's included, a recovery
     * not), what the employer didn't deduct: the employer's fact, as the Act sizes the whole contribution, never the
     * part a short pay deducts (CPP Act s. 21(1); s. 21(2) makes the employer liable for what it didn't, s. 21(4) lets
     * it recover it later). At most the pay's C. Empty: deducted whole where the cash bears it after the tax, else
     * none.
     */
    @Statute(act = Act.CANADA_PENSION_PLAN, section = "21(1)", name = "Remittance of contributions")
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money cppNotDeducted;

    /** The same of the second additional contributions (C2), after C; empty as for C. */
    @Statute(act = Act.CANADA_PENSION_PLAN, section = "21(1)", name = "Remittance of contributions")
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money secondAdditionalCppNotDeducted;

    /** The same of the EI premiums (EI Act s. 82(1)), after C and C2; empty as for C. */
    @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "82(1)", name = "Remittance of premiums")
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money eiPremiumsNotDeducted;

    /**
     * Taxable benefits given with the pay that aren't paid in cash or insurable, such as an employer's contributions to
     * a group RRSP the employee can't withdraw: pensionable (T4127's PI) and taxed (in its I), not insurable (IE), and
     * not in the take-home pay.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money taxableBenefits = Money.ZERO;

    /**
     * For the year, as the letter gives it, by kind: deductions a tax services office authorized withholding to allow
     * for (T4127's F1, their total), each on its own line of the return.
     */
    @FormLine(form = Form.T4127, line = "F1", name = "Annual deductions authorized by a tax services office")
    @NotNull
    @Valid
    @Builder.Default
    AuthorizedDeductions authorizedDeductions = AuthorizedDeductions.NONE;

    /**
     * When the authorization starts after the year's first pay: the pays left in the year when it started, that one
     * included (T4127's PR), so each later pay takes P × F1 ÷ PR off its annualized income. Empty: from the first pay.
     */
    @FormLine(form = Form.T4127, line = "PR", name = "Pay periods left in the year")
    @Min(1)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Integer authorizedDeductionsPaysLeft;

    /**
     * For the year, from the TD1: the deduction for living in a prescribed northern or intermediate zone (T4127's HD),
     * deducted on the return in computing taxable income (line 25500, ITA s. 110.7(1)(b)).
     */
    @FormLine(
            form = Form.T4127,
            line = "HD",
            name = "Annual deduction for living in a prescribed zone",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money northernResidentsDeduction = Money.ZERO;

    /** Age reached in the year. Empty: from birthDate (the calculator fills it in). */
    // Filled from birthDate before validation, so @NotNull reports a pay with neither.
    @SuppressWarnings("MultipleNullnessAnnotations")
    @NotNull(message = "must not be null without a birthDate")
    @Min(14)
    @Max(120)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Integer age;

    /**
     * Instead of age: the age reached in the year is worked out from it, and in the year of the 18th or 70th birthday
     * the pensionable months.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate birthDate;

    /**
     * The employee's death, in the year or before: their contributory period ends with its month (CPP Act ss. 17(a),
     * 19(a): the months "before ... they die ... including ... the month in which they die"), so the year's pensionable
     * months are worked out to it, from the birth date where it's given. Empty: none by the year's end.
     */
    @Statute(act = Act.CANADA_PENSION_PLAN, section = "49", name = "Contributory period")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate dateOfDeath;

    /**
     * This pay's date. The year's pays are dated on its schedule (from the first of its dates in the year), so those
     * outside the pensionable months deduct no CPP, nor does this one when its month is outside them, and a year whose
     * schedule has 27 bi-weekly or 53 weekly pays has that many (T4127's P). Empty: one pay each 12/P months from
     * January.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate payDate;

    /**
     * The pay day of the pay period this pay is a payment of, where it's paid on another day before it (CPP Regulations
     * s. 3: "pay day", "pay period"): a second regular salary of the period's frequency. The pays whose pay period's pay
     * day is one day are that period's, in the order given: the first takes the period's share of the basic exemption,
     * the next what's left of it (s. 5(2): one A and one B a pay period), and Income Tax Regulations s. 106(1)'s
     * expected year holds the earlier ones. Its schedule is the pay day's. Empty: its payDate's own period.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate payDay;

    /**
     * The months of the year CPP is deducted in, the year's maximums prorated by them (CPP Act ss. 17, 17.1, 19): from
     * the month after the 18th birthday to the month of the 70th or of death, and before an election to stop. In the
     * year CPP starts they run from the month after the birthday's where the birth date is given, else they're the
     * year's last; otherwise from January. Beside cppElectionRevoked they're those the ages or the death give, from
     * January, which the revocation then cuts: not T4127's PM, which counts it already. Empty: from the birth date in
     * the years of the 18th and 70th birthdays (one of them required there, {@link CppMonthsGiven}) and to the date of
     * death in its year, else by the age reached in the year, all 12 from 18 to 69 and none otherwise.
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @FormLine(
            form = Form.T4127,
            line = "PM",
            name = "Total number of months during which CPP and/or QPP contributions are required to be deducted")
    @Min(0)
    @Max(12)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Integer pensionableMonths;

    /**
     * The month of the pay's year the employee elected to stop contributing (form CPT30, CPP Act s. 12(1)(c)(ii)), in
     * effect from the next (s. 12(1.1)(b)): no CPP on a pay dated after it, and the year's maximums and basic exemption
     * prorated to the months before it (s. 17(b), 17.1(b), 19(b), despite the pensionable months'). Empty: none in the
     * year.
     */
    @FormLine(form = Form.CPT30, line = "Part C", name = "Election to stop making CPP contributions")
    @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1)(c)(ii)", name = "Contributory salary and wages")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    YearMonth cppElectedToStop;

    /**
     * No CPP on this pay: the employee gave a copy of an election to stop (form CPT30: 65 to 69 and receiving CPP) in
     * effect for it. On the year's first pay, it leaves T4 box 28 blank (RC4120); a pay dated outside the pensionable
     * months deducts none without it.
     */
    @FormLine(form = Form.CPT30, line = "Part C", name = "Election to stop making CPP contributions")
    @FormLine(form = Form.T4, line = "28", name = "Exempt")
    boolean cppStopped;

    /**
     * The month of the pay's year an election to stop, made in an earlier year, is revoked in (form CPT30 Part D),
     * ceasing to have effect from the next (CPP Act s. 12(1.1)(c)): in the payroll calculator, a pay dated in or before
     * it deducts no CPP, one after it does, and the year's maximums and basic exemption are prorated by the months
     * after it, less those after 70 or the death (s. 17(c), 17.1(c), 19(c)). cppStopped is false beside it: the
     * revocation gives the months the election was in effect. Empty: none revoked in the year.
     */
    @FormLine(form = Form.CPT30, line = "Part D", name = "Revocation of a prior election")
    @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1.1)(c)", name = "Election")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    YearMonth cppElectionRevoked;

    /** No EI premiums (e.g. an owner-manager above the voting-share limit). */
    @FormLine(form = Form.T4, line = "28", name = "Exempt")
    boolean eiExempt;

    /**
     * Pay the employee earned before their death and was owed at it, paid to their estate (T4001, Death of an
     * employee), its amount as the pay's gross pay where it's the pay period's own pay, paid on its pay day, or as
     * arrears where it's an earlier period's (CPP Regulations s. 3: not ordinary remuneration). Income tax is withheld
     * from it as from the estate's, the person receiving it being the employee (Income Tax Regulations s. 100(1)),
     * which has given no TD1; CPP is deducted as on the year's contributory salary and wages whatever its date, the
     * Income Tax Act putting it in the year of death's income (CPP Act ss. 8(1), 12(1); ITA s. 70(1)(a), (2)), so
     * within the CPP months to the death, as received at it: none where they don't cover the death (s. 12(1)(c), (d):
     * under an election to stop, after 70); it isn't insurable, not being received by the insured person (SOR/97-33 s.
     * 2(1)(a)).
     */
    boolean owedAtDeath;

    /**
     * None of it ordinary remuneration, "the remuneration paid to an employee on a pay day in respect of employment in
     * the relevant pay period" (CPP Regulations s. 3): paid on a day that isn't the employee's pay day, or, on one, not
     * for that pay period's employment (a one-time payment beside the employer's regular pays), so it takes no share of
     * the basic exemption, s. 5(3)'s rate on all of it.
     */
    boolean notOnPayDay;

    /**
     * An hourly or daily pay's T4127 P, the pay periods in the year ("Other P = ... any other number of pay periods for
     * the year"): the hours or days the employee is expected to be paid for. Empty: the frequency's, 2,000 hours or 240
     * days (those CPP Regulations s. 5(5)(a)(i)'s $1.75 and (ii)'s $14.58 are of $3,500). The pay's share of the basic
     * exemption is the regulation's either way.
     */
    @FormLine(form = Form.T4127, line = "P", name = "Number of pay periods in the year")
    @Min(1)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Integer payPeriodsInYear;

    /**
     * For an employee not ordinarily paid at a frequency (CPP Regulations s. 5(5)(a), (b)), as a one-time payment where
     * the employer pays no regular remuneration at the time: "the number of days in the period" the payment is for, its
     * pay period ("where there is no usual period, the period for which the employee is actually paid on a pay day", s.
     * 3). Its share of the basic exemption is then s. 5(5)(c)'s, the greater of $3,500 × the days ÷ 365 and $67.30.
     * Empty: the employee is ordinarily paid at the pay's frequency, s. 5(5)(a)'s share.
     */
    @Statute(
            act = Act.CANADA_PENSION_PLAN_REGULATIONS,
            section = "5(5)(c)",
            name = "Basic exemption for a pay period in any other case")
    @Min(1)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Integer daysInPayPeriod;

    /** Empty: the basic personal amount for the annualized pay (T4127's BPAF), as when no TD1 is filed. */
    @FormLine(form = Form.TD1, line = "13", name = "Total claim amount", precision = Precision.DOLLARS)
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money federalClaim;

    /** From the province's TD1. Empty: the province's basic personal amount, as when none is filed. */
    @FormLineByJurisdiction(by = ProvincialTotalClaim.class, method = "totalClaim", precision = Precision.DOLLARS)
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money provincialClaim;

    /**
     * Dependants under 19 and dependants with an impairment the employee claims on the province's TD1 for its tax
     * reduction (T4127's Y, at its amount each).
     */
    @Min(0)
    @Max(20)
    int provincialReductionDependants;

    @FormLine(form = Form.T4, line = "10", name = "Province of employment")
    @NotNull
    @Builder.Default
    Province province = Province.DEFAULT;

    /** More tax the employee asked to have deducted from each pay (TD1). */
    @FormLine(form = Form.T4127, line = "L", name = "Additional tax deductions requested", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money additionalTax = Money.ZERO;

    @NotNull
    @Valid
    @Builder.Default
    YearToDate yearToDate = YearToDate.builder().build();

    /**
     * Earlier payments' CPP and EI this employer failed to deduct and hasn't recovered, each with its payment's date: a
     * pay within the 12 months after one may deduct it (CPP Act s. 21(4), EI Act s. 82(6)). Empty: none.
     */
    @Builder.Default
    List<@NotNull @Valid DeductionNotRecovered> deductionsNotRecovered = List.of();

    /** The pay's remuneration: its gross pay, arrears, taxable benefits and bonus. */
    Money remuneration() {
        return regularRemuneration().plus(bonus);
    }

    /**
     * The pay as it's withheld on: one owed at the employee's death as the estate's, with no TD1 (claims, additional
     * tax, the northern residents deduction) or tax services office letter of its own, and no EI.
     */
    PayPeriodRequest asWithheld() {
        return owedAtDeath
                ? toBuilder()
                        .eiExempt(true)
                        .federalClaim(null)
                        .provincialClaim(null)
                        .provincialReductionDependants(0)
                        .additionalTax(Money.ZERO)
                        .northernResidentsDeduction(Money.ZERO)
                        .authorizedDeductions(AuthorizedDeductions.NONE)
                        .authorizedDeductionsPaysLeft(null)
                        .build()
                : this;
    }

    /** T4127's I: the gross pay, arrears and taxable benefits, without the bonus. */
    Money regularRemuneration() {
        return grossPay.plus(arrears).plus(taxableBenefits);
    }

    Optional<Integer> findAge() {
        return Optional.ofNullable(age);
    }

    @JsonIgnore
    public int getAge() {
        return findAge().orElseThrow(() -> new IllegalStateException("No age until the calculator fills it in"));
    }

    PayPeriodRequest withAgeIn(Year year) {
        return age != null || birthDate == null ? this : withAge(year.getValue() - birthDate.getYear());
    }

    Optional<LocalDate> findBirthDate() {
        return Optional.ofNullable(birthDate);
    }

    Optional<LocalDate> findDateOfDeath() {
        return Optional.ofNullable(dateOfDeath);
    }

    public Optional<LocalDate> findPayDate() {
        return Optional.ofNullable(payDate);
    }

    Optional<LocalDate> findPayDay() {
        return Optional.ofNullable(payDay);
    }

    /** The pay day of the pay period this pay is a payment of: its payDay, else its payDate; empty for an undated pay. */
    Optional<LocalDate> findPayPeriodPayDay() {
        return findPayDay().or(this::findPayDate);
    }

    Optional<Integer> findAuthorizedDeductionsPaysLeft() {
        return Optional.ofNullable(authorizedDeductionsPaysLeft);
    }

    /**
     * T4127's P, the pay periods in the year: with a pay date, its schedule's dates in the year, so 27 bi-weekly or 53
     * weekly where they fall so (T4127: "26 (or 27 where applicable)"; CPP Regulations s. 5(6): the periods "ending in
     * a year", each ending on its pay date); else the frequency's, which a schedule by months always has.
     */
    int paysInYear() {
        if (payPeriodsInYear != null) {
            return payPeriodsInYear;
        }
        return isPaidWeeklyOrBiweekly() && payDate != null ? payDatesInYear().size() : frequency.getPaymentsPerYear();
    }

    /**
     * Weekly or bi-weekly: the pays whose year can hold 53 or 27 of them (T4127's P; CPP Regulations s. 5(6), which
     * names them alone).
     */
    boolean isPaidWeeklyOrBiweekly() {
        return frequency == Frequency.WEEKLY || frequency == Frequency.BIWEEKLY;
    }

    /** The pays in the year are given for hourly or daily pay alone: the others' are their frequency's or dates'. */
    // Bean Validation reads it by reflection.
    @SuppressWarnings("unused")
    @JsonIgnore
    @AssertTrue(message = "payPeriodsInYear is for an HOURLY or DAILY frequency")
    boolean isPayPeriodsInYearForHoursOrDays() {
        return payPeriodsInYear == null || frequency == Frequency.HOURLY || frequency == Frequency.DAILY;
    }

    /**
     * The year's pay dates on this pay's schedule, its pay period's pay day's, in order: weekly and bi-weekly pays step
     * by their days, the others by months on its day. Empty without a pay date.
     */
    List<LocalDate> payDatesInYear() {
        var on = findPayPeriodPayDay();
        if (on.isEmpty() || !frequency.isDated()) {
            return List.of();
        }
        LocalDate day = on.get();
        Year in = getYear();
        LocalDate first = in.atDay(1);
        LocalDate before = switch (frequency) {
            case SINGLE, HOURLY, DAILY, TWENTY_TWO_A_YEAR, SEMI_MONTHLY_FOR_TEN_MONTHS, MONTHLY_FOR_TEN_MONTHS -> day;
            case WEEKLY, BIWEEKLY, QUADRI_WEEKLY -> {
                int days = frequency.getDaysApart();
                long periods = Math.floorDiv(ChronoUnit.DAYS.between(first, day), days) + 1;
                yield day.minusDays(periods * days);
            }
            case SEMI_MONTHLY, MONTHLY, QUARTERLY, SEMI_ANNUALLY, YEARLY ->
                day.minusYears(day.getYear() - in.getValue() + 1L);
        };
        return frequency
                .paymentDates(before)
                .dropWhile(d -> d.isBefore(first))
                .takeWhile(d -> Year.from(d).equals(in))
                .toList();
    }

    /**
     * F1 as this pay's withholding takes it in a year of {@code payPeriods}: the letter's amount, or (P × F1) / PR from
     * a later pay (T4127).
     */
    WorkingMoney authorizedDeductionsForWithholding(int payPeriods) {
        return findAuthorizedDeductionsPaysLeft()
                .map(left -> authorizedDeductions.total().times(payPeriods).dividedBy(left))
                .orElse(authorizedDeductions.total().toWorking());
    }

    /** Whether the request states what the employer didn't deduct of any source or directed deduction. */
    boolean statesNotDeducted() {
        return cppNotDeducted != null
                || secondAdditionalCppNotDeducted != null
                || eiPremiumsNotDeducted != null
                || supportPaymentsNotDeducted != null
                || unionDuesNotDeducted != null
                || registeredPlanContributionsNotDeducted != null
                || bonusRegisteredPlanContributionsNotDeducted != null;
    }

    Optional<Money> findCppNotDeducted() {
        return Optional.ofNullable(cppNotDeducted);
    }

    Optional<Money> findSecondAdditionalCppNotDeducted() {
        return Optional.ofNullable(secondAdditionalCppNotDeducted);
    }

    Optional<Money> findEiPremiumsNotDeducted() {
        return Optional.ofNullable(eiPremiumsNotDeducted);
    }

    Optional<Money> findSupportPaymentsNotDeducted() {
        return Optional.ofNullable(supportPaymentsNotDeducted);
    }

    Optional<Money> findUnionDuesNotDeducted() {
        return Optional.ofNullable(unionDuesNotDeducted);
    }

    Optional<Money> findRegisteredPlanContributionsNotDeducted() {
        return Optional.ofNullable(registeredPlanContributionsNotDeducted);
    }

    Optional<Money> findBonusRegisteredPlanContributionsNotDeducted() {
        return Optional.ofNullable(bonusRegisteredPlanContributionsNotDeducted);
    }

    Optional<Money> findPreviousGrossPay() {
        return Optional.ofNullable(previousGrossPay);
    }

    Optional<Integer> findRetroactivePayPeriods() {
        return Optional.ofNullable(retroactivePayPeriods);
    }

    Optional<Integer> findDaysInPayPeriod() {
        return Optional.ofNullable(daysInPayPeriod);
    }

    /** A payment on no pay day has no pay period's share of the exemption (s. 3, s. 5(3)), so no days of one. */
    // Bean Validation reads it by reflection.
    @SuppressWarnings("unused")
    @JsonIgnore
    @AssertTrue(message = "daysInPayPeriod must be empty for a pay notOnPayDay")
    boolean isDaysInPayPeriodOnAPayDay() {
        return daysInPayPeriod == null || !notOnPayDay;
    }

    Optional<RegularRemuneration> findPayPeriodRegularRemuneration() {
        return Optional.ofNullable(payPeriodRegularRemuneration);
    }

    /**
     * The regular remuneration s. 103(2)(a)(i) and T4127's A take for this pay's bonus where it's its period's paid on
     * another day; empty where none is given or it had no I (T4127's "If I = 0" then reads the most recent I).
     */
    Optional<RegularRemuneration> findBonusPeriodRegularRemuneration() {
        return findPayPeriodRegularRemuneration()
                .filter(r -> bonus.isPositive()
                        && bonusType == BonusType.BONUS
                        && r.remuneration().isPositive());
    }

    public enum BonusType {
        BONUS,
        RETROACTIVE_INCREASE
    }

    Optional<Integer> findPensionableMonths() {
        return Optional.ofNullable(pensionableMonths);
    }

    Optional<YearMonth> findCppElectedToStop() {
        return Optional.ofNullable(cppElectedToStop);
    }

    Optional<YearMonth> findCppElectionRevoked() {
        return Optional.ofNullable(cppElectionRevoked);
    }

    @Override
    public List<YearRead> yearsRead() {
        return findYear().map(year -> List.of(YearRead.of(year, "year"))).orElse(List.of());
    }

    Optional<Year> findYear() {
        return Optional.ofNullable(year);
    }

    @JsonIgnore
    public Year getYear() {
        return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
    }

    Optional<Money> findFederalClaim() {
        return Optional.ofNullable(federalClaim);
    }

    Optional<Money> findProvincialClaim() {
        return Optional.ofNullable(provincialClaim);
    }

    /**
     * One earlier payment's CPP and EI premiums the employer failed to deduct from it and hasn't recovered: its C and
     * C2 together the Act's one amount (CPP Act s. 21(4)), apart as T4127 has them for the enhanced share a recovery
     * deducts from its payment (Income Tax Regulations s. 100(3)(e)), and its premiums the other (EI Act s. 82(6)),
     * either nil, at least a cent in all.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DeductionNotRecovered {

        /** The payment's date, the 12 months' start (Interpretation Act s. 28). */
        @Statute(
                act = Act.INTERPRETATION_ACT,
                section = "28",
                name = "Calculation of a period of months after or before a specified day")
        @NotNull
        LocalDate payDate;

        /** Its base and first additional CPP not deducted (T4127's C). */
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "21(4)", name = "Amount the employer failed to deduct")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money cpp = Money.ZERO;

        /** Its second additional CPP not deducted (C2). */
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "21(4)", name = "Amount the employer failed to deduct")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money secondAdditionalCpp = Money.ZERO;

        @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "82(6)", name = "Premium not deducted")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eiPremiums = Money.ZERO;

        /** The CPP Act s. 21(4)'s one amount: C and C2 together. */
        public Money contributions() {
            return cpp.plus(secondAdditionalCpp);
        }

        /** The last day a later payment may recover it: the same day 12 months on (Interpretation Act s. 28(c)). */
        public LocalDate lastDay() {
            return payDate.plusMonths(12);
        }

        /**
         * What it says that its payment's year can't hold, by its field: each amount past that year's maximum, or the
         * two together under a cent. Empty: none (a missing amount is validation's {@code @NotNull}'s).
         */
        @SuppressWarnings("ConstantValue")
        public void reportPastItsYear(
                ContributionTables tables, InflationIndex wages, Violations violations, Object... prefix) {
            if (payDate == null) {
                return;
            }
            Year year = Year.from(payDate);
            boolean cppReported = false;
            if (cpp != null && cpp.isGreaterThan(tables.maximumCpp(year, wages))) {
                violations.at("must not be more than its year's maximum contribution", appendPath(prefix, "cpp"));
                cppReported = true;
            }
            if (secondAdditionalCpp != null
                    && secondAdditionalCpp.isGreaterThan(tables.maximumSecondAdditionalCpp(year, wages))) {
                violations.at(
                        "must not be more than its year's maximum contribution",
                        appendPath(prefix, "secondAdditionalCpp"));
            }
            if (eiPremiums != null && eiPremiums.isGreaterThan(tables.maximumEiPremiums(year, wages))) {
                violations.at("must not be more than its year's maximum premium", appendPath(prefix, "eiPremiums"));
            }
            if (!cppReported
                    && cpp != null
                    && secondAdditionalCpp != null
                    && eiPremiums != null
                    && !contributions().plus(eiPremiums).isPositive()) {
                violations.at("must be at least a cent with eiPremiums", appendPath(prefix, "cpp"));
            }
        }

        private static Object[] appendPath(Object[] prefix, String field) {
            var path = Arrays.copyOf(prefix, prefix.length + 1);
            path[prefix.length] = field;
            return path;
        }
    }

    /**
     * What a tax services office's letter authorizes, by the return's line each is deducted on. The lines' own limits
     * read facts a pay doesn't have (the children for s. 63, the RRSP room, s. 8's facts): each is as authorized.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @CommissionExpensesWithinAuthorized
    public static class AuthorizedDeductions {

        public static final AuthorizedDeductions NONE = builder().build();

        @FormLine(form = Form.T1, line = "21400", name = "Child care expenses", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money childCareExpenses = Money.ZERO;

        @FormLine(form = Form.T1, line = "22000", name = "Support payments made", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money supportPayments = Money.ZERO;

        @FormLine(form = Form.T1, line = "22900", name = "Other employment expenses", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money employmentExpenses = Money.ZERO;

        /**
         * Of employmentExpenses, a commission employee's under s. 8(1)(f): the letter may authorize them (ITA s.
         * 153(1.1) leaves the Minister any lesser amount), and minimum tax adds back half of the rest only (s.
         * 127.52(1)(j)(i)).
         */
        @FormLine(
                form = Form.T691,
                line = "Part 1 line 70",
                name = "Employment expenses claimed and calculated as a commission employee (excluding amounts claimed"
                        + " as a salaried employee)",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money commissionEmployeeExpenses = Money.ZERO;

        @FormLine(form = Form.T1, line = "20800", name = "RRSP deduction", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money rrspContribution = Money.ZERO;

        /** T4127's F1. */
        @JsonIgnore
        public Money total() {
            return childCareExpenses
                    .plus(supportPayments)
                    .plus(employmentExpenses)
                    .plus(rrspContribution);
        }
    }

    /**
     * A pay period's regular remuneration paid on another day than its bonus, as that pay had it: its T4127 I and what
     * Income Tax Regulations s. 100(3) took off it.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @DeductionsWithinRegularRemuneration
    public static class RegularRemuneration {

        @FormLine(
                form = Form.T4127,
                line = "I",
                name = "Gross remuneration for the pay period",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money grossPay = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "102(1)(c)", name = "Notional remuneration for the year")
        Money arrears = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Given
        Money taxableBenefits = Money.ZERO;

        @FormLine(
                form = Form.T4127,
                line = "F",
                name = "Registered plan contributions deducted from the pay",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money registeredPlanContributions = Money.ZERO;

        @FormLine(
                form = Form.T4127,
                line = "F2",
                name = "Support payments deducted from the pay",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money supportPayments = Money.ZERO;

        @FormLine(form = Form.T4127, line = "U1", name = "Union dues for the pay period", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money unionDues = Money.ZERO;

        @FormLine(
                form = Form.T4127,
                line = "F5A",
                name = "CPP additional contributions deducted from the periodic income",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money enhancedCpp = Money.ZERO;

        /** T4127's I: the gross pay, arrears and taxable benefits. */
        Money remuneration() {
            return grossPay.plus(arrears).plus(taxableBenefits);
        }

        /** What s. 100(3) took off it: F, F2, U1 and F5A. */
        Money deductions() {
            return registeredPlanContributions
                    .plus(supportPayments)
                    .plus(unionDues)
                    .plus(enhancedCpp);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @RppWithinRegisteredPlanContributions
    @RemunerationByMonthIsTheYearToDates
    @BonusesDeductedWithinYearToDate
    @WithinBonusesToDate
    public static class YearToDate {
        /**
         * The remuneration this employer has paid this year before this pay (T4127's IYTD), for Income Tax Regulations
         * s. 103(1)'s "total remuneration ... may reasonably be expected": empty, the pensionable earnings.
         */
        @Statute(
                act = Act.INCOME_TAX_REGULATIONS,
                section = "103(1)",
                name = "Withholding on a bonus to an employee of low remuneration")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money remuneration;

        @FormLine(
                form = Form.T4127,
                line = "PIYTD",
                name = "Year-to-date pensionable earnings",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money pensionableEarnings = Money.ZERO;

        @FormLine(
                form = Form.T4127,
                line = "D",
                name = "Employee's year-to-date CPP contributions",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money cpp = Money.ZERO;

        @FormLine(
                form = Form.T4127,
                line = "D2",
                name = "Employee's year-to-date second additional CPP contributions",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money secondAdditionalCpp = Money.ZERO;

        @FormLine(
                form = Form.T4127,
                line = "D1",
                name = "Employee's year-to-date EI premiums",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eiPremiums = Money.ZERO;

        @FormLine(form = Form.T4127, line = "B1", name = "Gross bonuses year-to-date", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money bonuses = Money.ZERO;

        @FormLine(
                form = Form.T4127,
                line = "F5BYTD",
                name = "CPP additional contributions deducted from non-periodic payments year-to-date",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money bonusesEnhancedCpp = Money.ZERO;

        @FormLine(
                form = Form.T4127,
                line = "F4",
                name = "Registered plan contributions deducted from bonuses year-to-date",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money bonusesRegisteredPlanContributions = Money.ZERO;

        /**
         * Of the year's earlier bonuses (B1), the parts that were non-cash benefits (their bonusNonCashBenefit),
         * not insurable (EI Insurable Earnings and Collection of Premiums Regulations s. 2(3)(a)), so not in the EI
         * premiums s. 106(1)'s expected tax credits (ITA s. 118.7).
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Given
        Money bonusesNonCashBenefits = Money.ZERO;

        /**
         * The base and first additional CPP the year's earlier bonuses required (of D), deducted or not, which the
         * bonus's tax credits (on what's payable, ITA s. 118.7(b)) and its floor read (Income Tax Regulations s.
         * 103(2): s. 102 on the year's remuneration with them). Empty: the earlier bonuses at the year's rates, as if
         * no maximum had cut them.
         */
        @Statute(
                act = Act.INCOME_TAX_REGULATIONS,
                section = "103(2)",
                name = "Withholding on a bonus to an employee of higher remuneration")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money bonusesCpp;

        /** The EI premiums they required (of D1), the same way. Empty: the earlier bonuses at the year's rate. */
        @Statute(
                act = Act.INCOME_TAX_REGULATIONS,
                section = "103(2)",
                name = "Withholding on a bonus to an employee of higher remuneration")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money bonusesEiPremiums;

        /**
         * Of bonusesCpp, what was deducted from the earlier bonuses, which T4127's floor on their term in TB (B1 − F4
         * − F5BYTD "cannot be negative after deducting CPP and EI") reads. Empty: all of it.
         */
        @FormLine(form = Form.T4127, line = "TB", name = "Tax on the bonus", precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money bonusesCppDeducted;

        /** Of bonusesEiPremiums, what was deducted, the same way. Empty: all of it. */
        @FormLine(form = Form.T4127, line = "TB", name = "Tax on the bonus", precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money bonusesEiPremiumsDeducted;

        /**
         * The registered plan contributions deducted from the earlier pays (T4127's FYTD, their F), which the return
         * deducts with those from their bonuses (F4) and the pays'. Empty: the RPP contributions (box 20) less F4, at
         * least nil, the least they can be.
         */
        @FormLine(
                form = Form.T4127,
                line = "FYTD",
                name = "Year-to-date registered plan contributions",
                precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money registeredPlanContributions;

        /**
         * The support a legal document dated before May 1, 1997 had deducted from the earlier pays (their F2), which
         * Income Tax Regulations s. 100(3)(d) took off them, so off what s. 106(1)'s expected year holds as paid, and
         * the return deducts with the pays' (line 22000, ITA s. 60(b)).
         */
        @FormLine(
                form = Form.T4127,
                line = "F2",
                name = "Support payments deducted from the pay",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money supportPayments = Money.ZERO;

        /**
         * The remuneration the year to date was paid in each month (1 for January), for the province's payroll tax
         * instalments; its total the year to date's remuneration. Empty: all of it in the month of the first pay given.
         */
        @Builder.Default
        @Given
        Map<@NotNull @Min(1) @Max(12) Integer, @NotNull @PositiveOrZero Money> remunerationByMonth = Map.of();

        /**
         * The gross remuneration of the latest earlier pay that had any (its I: gross pay, arrears and taxable
         * benefits), which T4127's bonus method takes for a pay with none ("If I = 0, use the most recent I"), so a
         * province's part of a bonus paid on its own, where its law reads it so. Empty: none this year.
         */
        @FormLine(
                form = Form.T4127,
                line = "I",
                name = "Gross remuneration for the pay period",
                precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money mostRecentPay;

        /**
         * The income tax deducted so far this year, for the year's T4 (a year of payroll's; a pay's own ignores it).
         */
        @FormLine(form = Form.T4, line = "22", name = "Income tax deducted", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money incomeTaxDeducted = Money.ZERO;

        /**
         * The insurable earnings paid so far this year (RC4120: those EI was worked on), for the year's T4 and its EI
         * overpayment (a pay's own ignores it). Empty: the remuneration (or, without one, the pensionable earnings), as
         * the CRA reads box 14 where box 24 is blank; none where the employment isn't insurable.
         */
        @FormLine(form = Form.T4, line = "24", name = "EI insurable earnings", precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money insurableEarnings;

        /**
         * The contributions to a registered pension plan (or, deductible, to a retirement compensation arrangement)
         * deducted so far this year, for the year's T4 and its return (a pay's own ignores it).
         */
        @FormLine(form = Form.T4, line = "20", name = "RPP contributions", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money rppContributions = Money.ZERO;

        /** The union dues deducted so far this year, for the year's T4 and its return (a pay's own ignores it). */
        @FormLine(form = Form.T4, line = "44", name = "Union dues", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money unionDues = Money.ZERO;

        Money remunerationOr(Money pensionable) {
            return remuneration == null ? pensionable : remuneration;
        }

        /** Whether any of it is given: the employer paid this year before the pays given. */
        boolean showsEarlierPays() {
            return !equals(builder().build());
        }

        /** The insurable earnings paid so far: as given, else the remuneration (RC4120's box 14 for a blank box 24). */
        Money insurableEarningsOr(Money remuneration) {
            return insurableEarnings == null ? remuneration : insurableEarnings;
        }

        Optional<Money> findMostRecentPay() {
            return Optional.ofNullable(mostRecentPay);
        }

        Optional<Money> findBonusesCpp() {
            return Optional.ofNullable(bonusesCpp);
        }

        Optional<Money> findBonusesCppDeducted() {
            return Optional.ofNullable(bonusesCppDeducted);
        }

        Optional<Money> findBonusesEiPremiumsDeducted() {
            return Optional.ofNullable(bonusesEiPremiumsDeducted);
        }

        Optional<Money> findBonusesEiPremiums() {
            return Optional.ofNullable(bonusesEiPremiums);
        }

        Optional<Money> findRegisteredPlanContributions() {
            return Optional.ofNullable(registeredPlanContributions);
        }

        /** FYTD as given, else the RPP contributions not deducted from the bonuses. */
        Money registeredPlanContributionsOrRpp() {
            return findRegisteredPlanContributions()
                    .orElseGet(() -> rppContributions
                            .minus(bonusesRegisteredPlanContributions)
                            .atLeastZero());
        }
    }
}
