package com.jagsits.financial.planning.household.income;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.payroll.PayPeriodRequest;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
class SalaryIncome extends Income {

    @Override
    PlanDate defaultEnds() {
        return PlanDate.Retirement.builder().personId(getPersonId()).build();
    }

    /** Nominal: reduces next year's RRSP room, in proportion to the year's pay. */
    // RC4120: "report, in dollars only, the amount of your employee’s pension adjustment (PA)".
    @FormLine(form = Form.T4, line = "52", name = "Pension adjustment", precision = Precision.DOLLARS)
    @FormLine(form = Form.T1, line = "20600", name = "Pension adjustment", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money pensionAdjustment = Money.ZERO;

    /**
     * Its employment isn't insurable, whatever the plan's holdings and relationships say: a payer outside the plan the
     * person controls more than 40% of the voting shares of, or is related to (EI Act s. 5(2)(b), (i)), or persons not
     * related who don't deal with each other at arm's length in fact (ITA s. 251(1)(c)). A plan corporation's salary is
     * exempt without it on each pay the person then controls more than 40% of its voting shares, or is related to it
     * (s. 251(2)(b)) and not deemed at arm's length: the projection works both out.
     */
    boolean eiExempt;

    /**
     * The Minister of National Revenue is satisfied that, "having regard to all the circumstances of the employment",
     * the person and the plan corporation paying it, though related, "would have entered into a substantially similar
     * contract of employment if they had been dealing with each other at arm's length", so they're deemed to (EI Act s.
     * 5(3)(b)): a ruling to obtain from CRA. Its employment is then insurable, unless the person controls more than 40%
     * of the voting shares (s. 5(2)(b), which no ruling changes). False: not so satisfied, so the employment of a person
     * related to the payer isn't insurable (s. 5(2)(i)). Only for a salary from one of the plan's corporations.
     */
    // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
    @SuppressWarnings("UnrecognisedJavadocTag")
    @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "5(3)", name = "Arm's length dealing")
    boolean deemedAtArmsLength;

    /** With the employer's CPP and EI. Empty: paid from outside the plan. */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @PlanReference(value = PlanReference.Kind.CORPORATION, message = "must be a corporation id")
    @Nullable
    CorporationId payerId;

    /**
     * Where the employee reports for work. Empty: paid by a plan corporation, the corporation's province
     * (IncomeNormalizer); from outside the plan, where the employee lives.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Province provinceOfEmployment;

    /**
     * The salary it's a bonus to: paid by that salary's employer with its pays, withheld on by Income Tax Regulations s.
     * 103 against that employer's remuneration (a pay's bonus, T4127's B). Empty: a salary of its own.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    IncomeId bonusToId;

    /**
     * The salary's last pay of the year before the plan's first, as its stub had it: the pay period a January bonus can
     * fall in (Income Tax Regulations s. 103(2)(a)(i)). Empty: none, a bonus with no pay of the plan in its period
     * withheld on as one with no regular remuneration.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LastPayLastYear lastPayLastYear;

    /**
     * The CPP and EI this salary's employer failed to deduct from its pays before the plan's first year and hasn't
     * recovered, each with its pay's date, from its payroll records (that payroll's `deductionsNotRecovered`): a
     * pay of the plan within the 12 months after one may recover it, else it lapses as a taxable benefit (CPP Act s.
     * 21(4), EI Act s. 82(6)). A salary of its own's: a bonus's are its salary's. Several salaries of one employer give
     * it theirs together. Empty: none.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    List<PayPeriodRequest.@NotNull @Valid DeductionNotRecovered> deductionsNotRecovered;

    /**
     * A one-time salary's: "the number of days in the period" it's paid for (CPP Regulations s. 5(5)(c)), its pay
     * period where there's no usual one ("the period for which the employee is actually paid on a pay day", s. 3).
     * Read where its employer pays no regular salary to the employee at the time, its share of the basic exemption the
     * greater of $3,500 × the days ÷ 365 and $67.30; one paid between a regular salary's pays is paid on none of its
     * pay days, so takes none. Required for a one-time salary that isn't a bonus; empty for the others.
     */
    @Statute(
            act = Act.CANADA_PENSION_PLAN_REGULATIONS,
            section = "5(5)(c)",
            name = "Basic exemption for a pay period in any other case")
    @Min(1)
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Integer daysInPayPeriod;

    @Override
    public Optional<LastPayLastYear> findLastPayLastYear() {
        return Optional.ofNullable(lastPayLastYear);
    }

    @Override
    public List<PayPeriodRequest.DeductionNotRecovered> deductionsNotRecovered() {
        return deductionsNotRecovered == null ? List.of() : deductionsNotRecovered;
    }

    @Override
    public Optional<Integer> findDaysInPayPeriod() {
        return Optional.ofNullable(daysInPayPeriod);
    }

    /** The Minister's determination is of a plan corporation's employment; one outside the plan is eiExempt's. */
    // Bean Validation reads it by reflection.
    @SuppressWarnings("unused")
    @JsonIgnore
    @AssertTrue(message = "deemedAtArmsLength is for a salary from one of the plan's corporations (payerId)")
    boolean isDeemedAtArmsLengthOfAPlanCorporation() {
        return !deemedAtArmsLength || payerId != null;
    }

    // Bean Validation reads it by reflection, the frequency perhaps still missing.
    @SuppressWarnings({"unused", "ConstantValue"})
    @JsonIgnore
    @AssertTrue(message = "daysInPayPeriod is required for a one-time salary that isn't a bonus, and empty for others")
    boolean isDaysInPayPeriodOfAOneTimeSalary() {
        boolean oneTime = getFrequency() != null && !getFrequency().isRecurring() && bonusToId == null;
        return oneTime == (daysInPayPeriod != null);
    }

    @Override
    public Optional<IncomeId> findBonusToId() {
        return Optional.ofNullable(bonusToId);
    }

    @Override
    public Optional<Province> findProvinceOfEmployment() {
        return Optional.ofNullable(provinceOfEmployment);
    }

    @Override
    public Income withPayerProvince(Province payerProvince) {
        return provinceOfEmployment != null || payerId == null
                ? this
                : toBuilder().provinceOfEmployment(payerProvince).build();
    }

    /** A salary's own pays may follow a limit; a bonus pays a fixed amount. */
    @Override
    public boolean followsLimits() {
        return bonusToId == null;
    }

    @Override
    public Optional<CorporationId> findPayerId() {
        return Optional.ofNullable(payerId);
    }

    @Override
    public boolean eiExempt() {
        return eiExempt;
    }

    @Override
    public boolean deemedAtArmsLength() {
        return deemedAtArmsLength;
    }

    @Override
    public Income.Type getType() {
        return Income.Type.SALARY;
    }

    @Override
    public IncomePayment.Type paymentType() {
        return IncomePayment.Type.SALARY;
    }

    @Override
    public Money pensionAdjustment() {
        return pensionAdjustment;
    }
}
