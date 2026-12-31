package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.TablesUsed;
import lombok.Builder;
import lombok.With;

/**
 * CPP and EI on a year's employment income: the employee's (deducted from pay) and the employer's.
 *
 * @param pensionableEarnings the pay CPP applies to, up to the YAMPE (none outside the contribution ages, or once
 *                            CPP is stopped), as the T4 reports it whether or not contributions were withheld on it
 * @param insurableEarnings   the pay EI applies to, up to the maximum insurable earnings (none when exempt)
 */
@With
@Builder(toBuilder = true)
public record PayrollDeductions(
        CppContributions cpp,

        @FormLine(form = Form.T4, line = "18", name = "Employee's EI premiums", precision = Precision.CENTS)
        Money eiPremiums,

        @Statute(act = Act.CANADA_PENSION_PLAN, section = "9", name = "Employer's contribution")
        Money employerCpp,

        @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "68", name = "Employer's premium")
        Money employerEi,

        @JsonIgnore
        @FormLine(form = Form.T4, line = "26", name = "CPP/QPP pensionable earnings", precision = Precision.CENTS)
        Money pensionableEarnings,

        @JsonIgnore @FormLine(form = Form.T4, line = "24", name = "EI insurable earnings", precision = Precision.CENTS)
        Money insurableEarnings,

        @JsonIgnore TablesUsed tables) {

    public PayrollDeductions {
        requireNonNull(cpp);
        requireNonNull(eiPremiums);
        requireNonNull(employerCpp);
        requireNonNull(employerEi);
        requireNonNull(pensionableEarnings);
        requireNonNull(insurableEarnings);
        requireNonNull(tables);
    }

    /** Base CPP contributions: a non-refundable credit. */
    @JsonIgnore
    public Money getCppBase() {
        return cpp.base();
    }

    /** First and second additional CPP contributions: a deduction from income. */
    @JsonIgnore
    public Money getCppEnhanced() {
        return cpp.firstAdditional().plus(cpp.secondAdditional());
    }

    public Money employer() {
        return employerCpp.plus(employerEi);
    }

    /**
     * CPP contributions by ESDC's parts: base, first additional (to the YMPE) and second (from it to the YAMPE). The tax
     * side reads two (base, a credit; enhanced, a deduction), the characters {@code PersonIncome} and {@code ReturnAmounts}
     * carry.
     */
    @Builder(toBuilder = true)
    public record CppContributions(
            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "11",
                    name = "Required base contributions on CPP pensionable earnings",
                    precision = Precision.CENTS)
            @Statute(act = Act.CANADA_PENSION_PLAN, section = "8(1)", name = "Employee's base contribution")
            Money base,

            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "12",
                    name = "Required first additional contributions on CPP pensionable earnings",
                    precision = Precision.CENTS)
            @FormLine(form = Form.T1_SCHEDULE_8, line = "26", name = "Amount from line 18", precision = Precision.CENTS)
            @Statute(
                    act = Act.CANADA_PENSION_PLAN,
                    section = "8(1.1)",
                    name = "Employee's first additional contribution")
            Money firstAdditional,

            @FormLine(
                    form = Form.T4,
                    line = "16A",
                    name = "Employee's second CPP contributions",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "22",
                    name = "Required second additional contributions on CPP pensionable earnings",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "27",
                    name = "Amount from line 22 (if any)",
                    precision = Precision.CENTS)
            Money secondAdditional) {
        public static final CppContributions NONE = CppContributions.builder()
                .base(Money.ZERO)
                .firstAdditional(Money.ZERO)
                .secondAdditional(Money.ZERO)
                .build();

        public CppContributions {
            requireNonNull(base);
            requireNonNull(firstAdditional);
            requireNonNull(secondAdditional);
        }

        @Planner
        @JsonProperty
        public Money total() {
            return base.plus(firstAdditional).plus(secondAdditional);
        }

        /** Base and first additional: the T4's first CPP contributions. */
        @FormLine(form = Form.T4, line = "16", name = "Employee's CPP contributions", precision = Precision.CENTS)
        @FormLine(
                form = Form.T1_SCHEDULE_8,
                line = "13",
                name = "Required base and first additional contributions on pensionable earnings",
                precision = Precision.CENTS)
        public Money first() {
            return base.plus(firstAdditional);
        }
    }
}
