package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.payroll.IncomeTaxWithholding.PayTax;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** An employer's year of payroll: each pay's deductions, each employee's T4, the remittances and the payroll tax. */
public interface PayrollCalculator extends Calculator {

    PayrollResponse calculate(PayrollRequest request);

    /**
     * The employer's year: its employees', its T4 Summary, its remitting and its payroll tax.
     *
     * @param remitting   how often the employer remits, from its average monthly withholding
     * @param remittances each remittance of the year's pays, by the day it's due (Form PD7A's voucher)
     * @param payrollTax  the province's payroll tax for the year, on its return's lines
     */
    @Builder(toBuilder = true)
    record PayrollResponse(
            Engine engine,
            Year year,
            List<EmployeeYear> employees,
            T4Summary t4Summary,
            Remitting remitting,
            List<Remittance> remittances,
            PayrollTax payrollTax,
            List<Warning> warnings)
            implements Warned<PayrollResponse> {

        @Override
        public PayrollResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static PayrollResponseBuilder builder() {
            return new PayrollResponseBuilder().warnings(List.of());
        }

        public PayrollResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(year);
            employees = List.copyOf(employees);
            requireNonNull(t4Summary);
            requireNonNull(remitting);
            remittances = List.copyOf(remittances);
            requireNonNull(payrollTax);
        }
    }

    /**
     * One employee's year with the employer.
     *
     * @param payPeriods the pay periods in the year (T4127's P), the pays' schedule's
     * @param pays       each pay's deductions in order, its pay stub, with the pays before it as its year to date
     * @param t4         the year's T4 of the pays
     * @param eiPremiumsNotDeducted
     *                   the EI premiums the year's pays required but couldn't deduct and no later pay in it recovered,
     *                   beside box 18 (what they deducted, the recovered with them): the employer's to pay (EI Act s.
     *                   82(4)), the employee's credit all the same (ITA s. 118.7(a), line 31200)
     * @param eiPremiumsRecoveredYearBefore
     *                   the year before's EI premiums not deducted that this year's pays recovered: no figure of
     *                   this year's T4, reported for the year they were required (RC4120), so the amount that year's
     *                   box 18 is amended by (T4001)
     * @param deductionsNotRecovered
     *                   the year's pays' CPP and EI not deducted and not recovered whose 12 months run past the year:
     *                   the next year's request's (CPP Act s. 21(4), EI Act s. 82(6))
     * @param t1         the employee's return on that T4 alone; none for a year of lapses alone, whose T4 no pay
     *                   gives the return's facts for (the age, the province of residence)
     */
    @Builder(toBuilder = true)
    record EmployeeYear(
            @Nullable String name,

            @FormLine(form = Form.T4127, line = "P", name = "Number of pay periods in the year")
            int payPeriods,

            List<PayPeriodDeductions> pays,
            T4Slip t4,

            @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "82(6)", name = "Premium not deducted")
            Money eiPremiumsNotDeducted,

            @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "82(6)", name = "Premium not deducted")
            Money eiPremiumsRecoveredYearBefore,

            List<PayPeriodRequest.DeductionNotRecovered> deductionsNotRecovered,

            @Nullable EmploymentReturn t1) {

        public EmployeeYear {
            pays = List.copyOf(pays);
            requireNonNull(t4);
            requireNonNull(eiPremiumsNotDeducted);
            requireNonNull(eiPremiumsRecoveredYearBefore);
            deductionsNotRecovered = List.copyOf(deductionsNotRecovered);
        }
    }

    /**
     * The boxes of the employee's T4 as RC4120 fills them from the pays: box 26 up to the YAMPE and box 24 up to the
     * maximum insurable earnings, whether or not CPP or EI was deducted on all of it.
     *
     * @param rppContributions  the contributions to a registered pension plan (or deductible ones to a retirement
     *                          compensation arrangement) deducted from the pays, of their T4127's F and F3, and the
     *                          year to date's
     * @param unionDues         the union dues deducted from the pays and the year to date's
     * @param cppExempt         box 28's CPP/QPP: no pensionable earnings or contributions, and no election to stop
     *                          (RC4120 leaves it blank for an employee who gave a CPT30, made in the year or before)
     * @param eiExempt          box 28's EI: no insurable earnings or premiums
     * @param otherTaxableBenefits
     *                          code 40, in box 14 too: the RRSP premiums the employer paid the plan (RC4120: "Your
     *                          RRSP or FHSA contribution is a taxable benefit") and the CPP and EI it paid and could no
     *                          longer recover; the request's taxable benefits, of no code it gives, aren't in it
     */
    @Builder(toBuilder = true)
    record T4Slip(
            @FormLine(form = Form.T4, line = "10", name = "Province of employment")
            Province provinceOfEmployment,

            @FormLine(form = Form.T4, line = "20", name = "RPP contributions", precision = Precision.CENTS)
            Money rppContributions,

            @FormLine(form = Form.T4, line = "44", name = "Union dues", precision = Precision.CENTS)
            Money unionDues,

            @FormLine(form = Form.T4, line = "28", name = "Exempt")
            boolean cppExempt,

            @FormLine(form = Form.T4, line = "28", name = "Exempt")
            boolean eiExempt,

            @FormLine(form = Form.T4, line = "14", name = "Employment income", precision = Precision.CENTS)
            Money employmentIncome,

            @FormLine(form = Form.T4, line = "16", name = "Employee's CPP contributions", precision = Precision.CENTS)
            Money cpp,

            @FormLine(
                    form = Form.T4,
                    line = "16A",
                    name = "Employee's second CPP contributions",
                    precision = Precision.CENTS)
            Money secondAdditionalCpp,

            @FormLine(form = Form.T4, line = "18", name = "Employee's EI premiums", precision = Precision.CENTS)
            Money eiPremiums,

            @FormLine(form = Form.T4, line = "22", name = "Income tax deducted", precision = Precision.CENTS)
            Money incomeTaxDeducted,

            @FormLine(form = Form.T4, line = "24", name = "EI insurable earnings", precision = Precision.CENTS)
            Money insurableEarnings,

            @FormLine(form = Form.T4, line = "26", name = "CPP/QPP pensionable earnings", precision = Precision.CENTS)
            Money pensionableEarnings,

            @FormLine(
                    form = Form.T4,
                    line = "40",
                    name = "Other taxable allowances and benefits",
                    precision = Precision.CENTS)
            Money otherTaxableBenefits) {

        public T4Slip {
            requireNonNull(provinceOfEmployment);
            requireNonNull(rppContributions);
            requireNonNull(unionDues);
            requireNonNull(employmentIncome);
            requireNonNull(cpp);
            requireNonNull(secondAdditionalCpp);
            requireNonNull(eiPremiums);
            requireNonNull(incomeTaxDeducted);
            requireNonNull(insurableEarnings);
            requireNonNull(pensionableEarnings);
            requireNonNull(otherTaxableBenefits);
        }
    }

    /**
     * The employer's T4 Summary for the year (RC4120): its slips' totals and the employer's own CPP and EI. The
     * employer's second CPP contributions are the employees' (CPP Act s. 9), the rest of its CPP line 27.
     */
    @Builder(toBuilder = true)
    record T4Summary(
            @FormLine(form = Form.T4_SUMMARY, line = "14", name = "Employment income", precision = Precision.CENTS)
            Money employmentIncome,

            @FormLine(
                    form = Form.T4_SUMMARY,
                    line = "16",
                    name = "Employees' CPP contributions",
                    precision = Precision.CENTS)
            Money cpp,

            @FormLine(
                    form = Form.T4_SUMMARY,
                    line = "16A",
                    name = "Employees' second CPP contribution",
                    precision = Precision.CENTS)
            Money secondAdditionalCpp,

            @FormLine(form = Form.T4_SUMMARY, line = "18", name = "Employees' EI premiums", precision = Precision.CENTS)
            Money eiPremiums,

            @FormLine(form = Form.T4_SUMMARY, line = "19", name = "Employer's EI premiums", precision = Precision.CENTS)
            Money employerEi,

            @FormLine(
                    form = Form.T4_SUMMARY,
                    line = "20",
                    name = "Registered pension plan (RPP) contributions",
                    precision = Precision.CENTS)
            Money rppContributions,

            @FormLine(form = Form.T4_SUMMARY, line = "22", name = "Income tax deducted", precision = Precision.CENTS)
            Money incomeTaxDeducted,

            @FormLine(
                    form = Form.T4_SUMMARY,
                    line = "27",
                    name = "Employer's CPP contributions",
                    precision = Precision.CENTS)
            Money employerCpp,

            @FormLine(
                    form = Form.T4_SUMMARY,
                    line = "27A",
                    name = "Employer's second CPP contributions",
                    precision = Precision.CENTS)
            Money employerSecondAdditionalCpp,

            @FormLine(form = Form.T4_SUMMARY, line = "88", name = "Total number of T4 slips filed")
            int slips) {

        public T4Summary {
            requireNonNull(employmentIncome);
            requireNonNull(cpp);
            requireNonNull(secondAdditionalCpp);
            requireNonNull(eiPremiums);
            requireNonNull(employerEi);
            requireNonNull(rppContributions);
            requireNonNull(incomeTaxDeducted);
            requireNonNull(employerCpp);
            requireNonNull(employerSecondAdditionalCpp);
        }

        @FormLine(form = Form.T4_SUMMARY, line = "80", name = "Total deductions reported", precision = Precision.CENTS)
        @JsonProperty
        public Money totalDeductions() {
            return cpp.plus(secondAdditionalCpp)
                    .plus(eiPremiums)
                    .plus(employerEi)
                    .plus(incomeTaxDeducted)
                    .plus(employerCpp)
                    .plus(employerSecondAdditionalCpp);
        }
    }

    /**
     * The employee's return with this T4 as their only income (the basic personal amounts claimed, the year's CPP and EI
     * as Schedule 8 and T2204 claim them, the pays' registered plan contributions, support and union dues deducted), and
     * the CPP and EI the pays deducted past the year's refunded with it.
     */
    @Builder(toBuilder = true)
    record EmploymentReturn(
            @FormLine(form = Form.T1, line = "43500", name = "Total payable", precision = Precision.CENTS)
            Money totalPayable,

            @FormLine(form = Form.T1, line = "44800", name = "CPP or QPP overpayment", precision = Precision.CENTS)
            Money cppOverpayment,

            @FormLine(
                    form = Form.T1,
                    line = "45000",
                    name = "Employment insurance (EI) overpayment",
                    precision = Precision.CENTS)
            Money eiOverpayment,

            @FormLine(form = Form.T1, line = "48400", name = "Refund", precision = Precision.CENTS)
            Money refund,

            @FormLine(form = Form.T1, line = "48500", name = "Balance owing", precision = Precision.CENTS)
            Money balanceOwing) {

        public EmploymentReturn {
            requireNonNull(totalPayable);
            requireNonNull(cppOverpayment);
            requireNonNull(eiOverpayment);
            requireNonNull(refund);
            requireNonNull(balanceOwing);
        }
    }

    /**
     * One remittance of source deductions, as Form PD7A's voucher has it (T4001).
     *
     * @param type              the remitter type its period is by
     * @param periodStart       the first day of the remitting period the pays' dates fall in: a month, a quarter, or
     *                          an accelerated remitter's part of a month (Income Tax Regulations s. 108(1.1))
     * @param periodEnd         its last day; the voucher takes its year and month
     * @param dueDate           the day it's due, by the remitter type (s. 108(1), (1.1), (1.12)), or within 7 days of
     *                          the day the employer ceased to carry on business where that's sooner (s. 108(2))
     * @param paymentDate       the day it may be paid: the due date, or the next day that isn't a holiday where it is
     *                          one (Interpretation Act s. 26); the day the projection pays it
     * @param grossPayroll      the remuneration paid in the period before deductions, its taxable benefits included, in
     *                          dollars ("dollars only", T4001), the nearest, half up; a quarterly remitter's, the
     *                          quarter's last month's only
     * @param numberOfEmployees the employees paid in each pay group's last pay period of the period
     */
    @Builder(toBuilder = true)
    record Remittance(
            RemitterType type,
            LocalDate periodStart,

            @FormLine(form = Form.PD7A, line = "End of remitting period", name = "End of remitting period")
            LocalDate periodEnd,

            LocalDate dueDate,
            LocalDate paymentDate,

            @FormLine(
                    form = Form.PD7A,
                    line = "Gross payroll in remitting period",
                    name = "Gross payroll in remitting period",
                    precision = Precision.DOLLARS)
            Money grossPayroll,

            @FormLine(
                    form = Form.PD7A,
                    line = "Number of employees in last pay period",
                    name = "Number of employees in last pay period")
            int numberOfEmployees,

            @FormLine(form = Form.PD7A, line = "Amount paid", name = "Amount paid", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1)", name = "Remittance of deductions")
            Money amountPaid,

            @JsonIgnore TablesUsed tables) {

        public Remittance {
            requireNonNull(type);
            requireNonNull(periodStart);
            requireNonNull(periodEnd);
            requireNonNull(dueDate);
            requireNonNull(paymentDate);
            requireNonNull(grossPayroll);
            requireNonNull(amountPaid);
            requireNonNull(tables);
        }
    }

    /**
     * One pay's deductions, its pay stub (T4127).
     *
     * @param cpp                 base and first additional CPP: the pay over its share of the basic exemption, up to
     *                            the year's maximum less what's been deducted
     * @param secondAdditionalCpp the pay between the YMPE and the YAMPE, counted on the year's pensionable earnings
     * @param pensionableEarnings the pay's remuneration with its bonus where CPP applies to it (CPP Act s. 12(1): in
     *                            its contributory months, a pay owed at the death whatever its date, none in a month a
     *                            disability excludes or after an election to stop), else nil
     * @param insurableEarnings   the pay's gross pay, arrears and bonus where insurable (SOR/97-33 s. 2(1): none on a
     *                            pay owed at the death), else nil
     * @param enhancedCpp         the regular pay's share of the pay's first and second additional CPP: what a bonus
     *                            paid on its own later in its pay period gives as its period's
     * @param bonusEnhancedCpp    the bonus's share of the pay's first and second additional CPP
     * @param bonusTax            the income tax on the bonus: T4127's TB, or the flat rate when the year's income with
     *                            it is low
     * @param payDate             the pay's date: the request's, as placed in the year where it has none, or a pay of
     *                            its own's; empty for a single pay without one
     * @param grossPay            T4127's I, which "includes ... taxable benefits": the pay, its arrears and its
     *                            taxable benefits
     * @param cashPay             what's paid in cash: the pay, its arrears and its bonus, the benefits and the bonus's
     *                            non-cash benefit aside
     * @param deemedPayment       what Income Tax Regulations s. 100(3) leaves of the regular pay, the payment its
     *                            withholding is worked on: a later payment of its pay period holds it in s. 106(1)'s
     *                            expected year
     * @param deemedBonusPayment  what s. 100(3) leaves of the bonus: less the registered plan contributions deducted
     *                            from it and the enhanced CPP the CPP Regulations deducted from it (ss. 5(3), 5.1),
     *                            as a later pay's s. 106(1) expected year holds it (below nil where they are more
     *                            than the bonus: the payment's balance is of the payment in all)
     * @param employerPaidPremiums of F and F3, the RRSP premiums the employer pays the plan itself as a benefit, not
     *                            deducted from the cash paid
     * @param registeredPlanContributions F: what's deducted of the RRSP, RPP and PRPP contributions directed, as far as
     *                            the cash goes after the source deductions (F2 and U1 before it), with the premiums
     *                            the employer pays the plan itself
     * @param registeredPlanContributionsNotDeducted
     *                            of those directed from the cash, what it couldn't bear
     * @param supportPayments     F2: what's deducted of the support directed, the first the cash bears after the
     *                            source deductions
     * @param unionDues           U1: what's deducted of the union dues directed, after F2
     * @param bonusesCpp          the base and first additional CPP the year's bonuses to this pay require, deducted or
     *                            not (the credits are on what's payable, ITA s. 118.7(b)), its own (the pay's with it
     *                            less without it) with the earlier ones': the next pay's year to date; empty while the
     *                            year to date leaves out what its bonuses bore and no pay has deducted CPP
     * @param bonusesEiPremiums   the EI premiums they require, the same way (s. 118.7(a))
     * @param bonusesCppDeducted  of {@code bonusesCpp}, what was deducted, for T4127's floor on the earlier bonuses'
     *                            term in TB ("after deducting CPP and EI"); empty while {@code bonusesCpp} is
     * @param bonusesEiPremiumsDeducted
     *                            of {@code bonusesEiPremiums}, what was deducted, the same way
     * @param bonusCpp            this pay's bonus's own base and first additional CPP: the pay's with it less
     *                            without it, the regular pay taking the year's room first
     * @param bonusSecondAdditionalCpp
     *                            its own second additional CPP, the same way
     * @param bonusEiPremiums     its own EI premiums, the same way: this pay's bonus alone, where {@code
     *                            bonusesEiPremiums} carries the year's bonuses to date to the next pay
     * @param cppRecovered        an earlier pay's CPP not deducted (its C and C2 together) this pay deducts besides its
     *                            own, whole, from what's left after its deductions (CPP Act s. 21(4)): none where none
     * @param eiPremiumsRecovered an earlier pay's EI not deducted it deducts the same way (EI Act s. 82(6))
     * @param deductionsNotRecoveredBenefit
     *                            the earlier pays' CPP and EI not deducted whose 12 months ended, unrecovered, before
     *                            this pay (on a pay of its own, on its date): the employer's payment a benefit then
     *                            (ITA s. 6(1)(a)), in the pay's I and PI, not its IE
     * @param refusals what the request is refused on for the pay, each error's field relative to the pay: a deduction
     *                 it states not deducted past the pay's, or the lines it states deducted past what the cash bears
     *                 with the tax. Its figures are worked on as stated, so the year goes on.
     */
    @Builder(toBuilder = true)
    record PayPeriodDeductions(
            @Nullable LocalDate payDate,
            int paysPerYear,

            @FormLine(
                    form = Form.T4127,
                    line = "I",
                    name = "Gross remuneration for the pay period",
                    precision = Precision.CENTS)
            Money grossPay,

            @Planner @JsonIgnore Money cashPay,

            @Planner @JsonIgnore Money deemedPayment,

            @Planner @JsonIgnore Money deemedBonusPayment,

            @Planner @JsonIgnore Money employerPaidPremiums,

            @FormLine(form = Form.T4127, line = "B", name = "Gross bonus", precision = Precision.CENTS)
            Money bonus,

            @FormLine(
                    form = Form.T4127,
                    line = "F",
                    name = "Registered plan contributions deducted from the pay",
                    precision = Precision.CENTS)
            Money registeredPlanContributions,

            @FormLine(
                    form = Form.T4127,
                    line = "F3",
                    name = "Registered plan contributions deducted from the bonus",
                    precision = Precision.CENTS)
            Money bonusRegisteredPlanContributions,

            @FormLine(
                    form = Form.T4127,
                    line = "F2",
                    name = "Support payments deducted from the pay",
                    precision = Precision.CENTS)
            Money supportPayments,

            @FormLine(
                    form = Form.T4127,
                    line = "U1",
                    name = "Union dues for the pay period",
                    precision = Precision.CENTS)
            Money unionDues,

            @FormLine(
                    form = Form.T4127,
                    line = "PI",
                    name = "Pensionable earnings for the pay period",
                    precision = Precision.CENTS)
            Money pensionableEarnings,

            @FormLine(
                    form = Form.T4127,
                    line = "IE",
                    name = "Insurable earnings for the pay period",
                    precision = Precision.CENTS)
            Money insurableEarnings,

            @FormLine(
                    form = Form.T4127,
                    line = "C",
                    name = "CPP contributions for the pay period",
                    precision = Precision.CENTS)
            Money cpp,

            @FormLine(
                    form = Form.T4127,
                    line = "C2",
                    name = "Second additional CPP contributions for the pay period",
                    precision = Precision.CENTS)
            Money secondAdditionalCpp,

            @FormLine(
                    form = Form.T4127,
                    line = "EI",
                    name = "EI premiums for the pay period",
                    precision = Precision.CENTS)
            Money eiPremiums,

            @FormLine(
                    form = Form.T4127,
                    line = "F5A",
                    name = "CPP additional contributions deducted from the periodic income",
                    precision = Precision.CENTS)
            Money enhancedCpp,

            @FormLine(
                    form = Form.T4127,
                    line = "F5B",
                    name = "CPP additional contributions deducted from the non-periodic payment",
                    precision = Precision.CENTS)
            Money bonusEnhancedCpp,

            PayTax tax,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "103(2)",
                    name = "Withholding on a bonus to an employee of higher remuneration")
            Money bonusTax,

            @Statute(act = Act.INCOME_TAX_ACT, section = "153(1)", name = "Withholding")
            Money incomeTaxNotWithheld,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "21(4)", name = "Amount the employer failed to deduct")
            Money cppNotDeducted,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "21(4)", name = "Amount the employer failed to deduct")
            Money secondAdditionalCppNotDeducted,

            @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "82(6)", name = "Premium not deducted")
            Money eiPremiumsNotDeducted,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "100(3)",
                    name = "Registered plan contributions not deducted")
            Money registeredPlanContributionsNotDeducted,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "100(3)",
                    name = "Registered plan contributions not deducted")
            Money bonusRegisteredPlanContributionsNotDeducted,

            @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "100(3)(d)", name = "Support payments not deducted")
            Money supportPaymentsNotDeducted,

            @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "100(3)(b)", name = "Union dues not deducted")
            Money unionDuesNotDeducted,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "21(4)", name = "Amount the employer failed to deduct")
            @Nullable
            Recovered cppRecovered,

            @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "82(6)", name = "Premium not deducted") @Nullable
            Recovered eiPremiumsRecovered,

            List<Lapsed> deductionsNotRecoveredBenefit,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "9", name = "Employer's contribution")
            Money employerCpp,

            @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "68", name = "Employer's premium")
            Money employerEi,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "103(2)",
                    name = "Withholding on a bonus to an employee of higher remuneration")
            @JsonIgnore
            @Nullable
            Money bonusesCpp,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "103(2)",
                    name = "Withholding on a bonus to an employee of higher remuneration")
            @JsonIgnore
            Money bonusesEiPremiums,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "103(2)",
                    name = "Withholding on a bonus to an employee of higher remuneration")
            @JsonIgnore
            @Nullable
            Money bonusesCppDeducted,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "103(2)",
                    name = "Withholding on a bonus to an employee of higher remuneration")
            @JsonIgnore
            Money bonusesEiPremiumsDeducted,

            @Planner @JsonIgnore Money bonusCpp,

            @Planner @JsonIgnore Money bonusSecondAdditionalCpp,

            @Planner @JsonIgnore Money bonusEiPremiums,

            @JsonIgnore TablesUsed tables,
            @JsonIgnore List<ValidationError> refusals) {

        public static PayPeriodDeductionsBuilder builder() {
            return new PayPeriodDeductionsBuilder()
                    .deductionsNotRecoveredBenefit(List.of())
                    .refusals(List.of());
        }

        public PayPeriodDeductions {
            deductionsNotRecoveredBenefit = List.copyOf(deductionsNotRecoveredBenefit);
            refusals = List.copyOf(refusals);
            requireNonNull(grossPay);
            requireNonNull(cashPay);
            requireNonNull(deemedPayment);
            requireNonNull(deemedBonusPayment);
            requireNonNull(employerPaidPremiums);
            requireNonNull(bonus);
            requireNonNull(registeredPlanContributions);
            requireNonNull(bonusRegisteredPlanContributions);
            requireNonNull(supportPayments);
            requireNonNull(unionDues);
            requireNonNull(pensionableEarnings);
            requireNonNull(insurableEarnings);
            requireNonNull(cpp);
            requireNonNull(secondAdditionalCpp);
            requireNonNull(eiPremiums);
            requireNonNull(enhancedCpp);
            requireNonNull(bonusEnhancedCpp);
            requireNonNull(tax);
            requireNonNull(bonusTax);
            requireNonNull(incomeTaxNotWithheld);
            requireNonNull(cppNotDeducted);
            requireNonNull(secondAdditionalCppNotDeducted);
            requireNonNull(eiPremiumsNotDeducted);
            requireNonNull(registeredPlanContributionsNotDeducted);
            requireNonNull(bonusRegisteredPlanContributionsNotDeducted);
            requireNonNull(supportPaymentsNotDeducted);
            requireNonNull(unionDuesNotDeducted);
            requireNonNull(employerCpp);
            requireNonNull(employerEi);
            requireNonNull(bonusesEiPremiums);
            requireNonNull(bonusesEiPremiumsDeducted);
            requireNonNull(bonusCpp);
            requireNonNull(bonusSecondAdditionalCpp);
            requireNonNull(bonusEiPremiums);
            requireNonNull(tables);
        }

        /** Whether the request is refused on the pay. */
        boolean refused() {
            return !refusals.isEmpty();
        }

        /** What's withheld of T + TB: as far as the cash goes, the rest {@link #incomeTaxNotWithheld}. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "153(1)", name = "Withholding")
        @JsonProperty
        public Money incomeTax() {
            return tax.perPay().plus(bonusTax).minus(incomeTaxNotWithheld);
        }

        @Planner
        @JsonProperty
        public Money totalDeductions() {
            return sourceDeductions()
                    .minus(notDeducted())
                    .plus(recovered())
                    .plus(registeredPlanContributions)
                    .plus(bonusRegisteredPlanContributions)
                    .minus(employerPaidPremiums)
                    .plus(supportPayments)
                    .plus(unionDues);
        }

        /** The CPP and EI the pay requires, deducted or not, and the tax withheld: what's remitted of the employee's. */
        private Money sourceDeductions() {
            return cpp.plus(secondAdditionalCpp).plus(eiPremiums).plus(incomeTax());
        }

        private Money notDeducted() {
            return cppNotDeducted.plus(secondAdditionalCppNotDeducted).plus(eiPremiumsNotDeducted);
        }

        /** What the pay deducts of earlier pays' CPP and EI not deducted: no remittance, the employer paid it then. */
        private Money recovered() {
            return Recovered.amountOf(cppRecovered).plus(Recovered.amountOf(eiPremiumsRecovered));
        }

        @Planner
        @JsonProperty
        public Money netPay() {
            return cashPay.minus(totalDeductions());
        }

        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1)", name = "Remittance of deductions")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "21(1)", name = "Remittance of contributions")
        @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "82(1)", name = "Remittance of premiums")
        @JsonProperty
        public Money remittance() {
            return sourceDeductions().plus(employerCpp).plus(employerEi);
        }

        @Planner
        @JsonProperty
        public Money employerCost() {
            return cashPay.plus(employerPaidPremiums)
                    .plus(employerCpp)
                    .plus(employerEi)
                    .plus(notDeducted())
                    .minus(recovered());
        }
    }

    /**
     * An earlier pay's CPP and EI not deducted whose right to recover ended unrecovered: the employer's payment of them a
     * benefit to the employee.
     *
     * @param payDate the earlier pay's date
     * @param lastDay the last day a later payment could have recovered it: the same day 12 months on (Interpretation
     *                Act s. 28(c)), or the employee's death (CPP Act s. 21(4), EI Act s. 82(6): no payment is "made to
     *                the employee" after it), the benefit enjoyed then (ITA s. 6(1)(a)); on a pay of its own, that
     *                pay's date
     */
    @Builder(toBuilder = true)
    record Lapsed(
            LocalDate payDate,
            LocalDate lastDay,

            @Statute(act = Act.INCOME_TAX_ACT, section = "6(1)(a)", name = "Value of benefits")
            Money amount) {

        public Lapsed {
            requireNonNull(payDate);
            requireNonNull(lastDay);
            requireNonNull(amount);
        }
    }

    /**
     * An earlier pay's amount not deducted that a later pay deducts (CPP Act s. 21(4), EI Act s. 82(6)).
     *
     * @param payDate the earlier pay's date, the 12 months' start
     */
    @Builder(toBuilder = true)
    record Recovered(
            LocalDate payDate,

            @Statute(act = Act.CANADA_PENSION_PLAN, section = "21(4)", name = "Amount the employer failed to deduct")
            @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "82(6)", name = "Premium not deducted")
            Money amount) {

        public Recovered {
            requireNonNull(payDate);
            requireNonNull(amount);
        }

        static Money amountOf(@Nullable Recovered recovered) {
            return recovered == null ? Money.ZERO : recovered.amount();
        }
    }
}
