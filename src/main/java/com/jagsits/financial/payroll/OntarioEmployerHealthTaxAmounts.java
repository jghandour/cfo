package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Ontario's Employer Health Tax for a year (reference/payroll/payroll-tax/on.json), on its annual return's lines
 * (2272E).
 *
 * @param exemption       the exemption claimed: the employer's, or its share of an associated group's
 * @param exemptionThreshold the payroll past which the employer has no exemption: $5,000,000 × its days with a
 *                        permanent establishment in Ontario ÷ the year's
 * @param rate            the rate for the remuneration before the exemption, on all of what's above it
 * @param instalments     each monthly instalment, by the day it's due, December's in the next year; none under the
 *                        instalment threshold
 * @param instalmentsPaid the instalments for the year, December's pay's among them; empty where only the year's
 *                        tax is asked for
 * @param groups          by the request's associated groups, in order: what each one's agreement may allocate
 * @param due             the return's day, March 15 of the next year (R.R.O. 1990, Reg. 319 s. 3(1)(b)), or 40
 *                        days after the employer ceased to have a permanent establishment in Ontario before the
 *                        year's end (s. 3(2)), and the day it may be delivered and paid, past Ontario's holidays
 *                        (Legislation Act, 2006 s. 89(1))
 */
@JsonTypeName("ON")
@Builder(toBuilder = true)
public record OntarioEmployerHealthTaxAmounts(
        @FormLine(
                form = Form.ON_EHT_RETURN,
                line = "1",
                name = "Total Ontario Remuneration",
                precision = Precision.CENTS)
        @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "1(1)", name = "Total Ontario remuneration")
        Money remuneration,

        @FormLine(
                form = Form.ON_EHT_RETURN,
                line = "2",
                name = "Exemption for Eligible Employers",
                precision = Precision.CENTS)
        @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "2.1(2)", name = "Exemption amount")
        Money exemption,

        @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "2.1(7)", name = "Exemption threshold")
        Money exemptionThreshold,

        @FormLine(form = Form.ON_EHT_RETURN, line = "4", name = "Tax Rate")
        @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "2(2)", name = "Employer health tax")
        Rate rate,

        List<Instalment> instalments,

        @FormLine(form = Form.ON_EHT_RETURN, line = "6", name = "Instalments Paid", precision = Precision.CENTS)
        Money instalmentsPaid,

        List<Group> groups,

        DueDay due,
        @JsonIgnore TablesUsed tables)
        implements PayrollTax {

    public OntarioEmployerHealthTaxAmounts {
        requireNonNull(remuneration);
        requireNonNull(exemption);
        requireNonNull(exemptionThreshold);
        requireNonNull(rate);
        instalments = List.copyOf(instalments);
        requireNonNull(instalmentsPaid);
        groups = List.copyOf(groups);
        requireNonNull(due);
        requireNonNull(tables);
    }

    public static OntarioEmployerHealthTaxAmountsBuilder builder() {
        return new OntarioEmployerHealthTaxAmountsBuilder()
                .instalments(List.of())
                .instalmentsPaid(Money.ZERO)
                .groups(List.of())
                .tables(TablesUsed.NONE);
    }

    @FormLine(form = Form.ON_EHT_RETURN, line = "3", name = "Taxable Ontario Remuneration", precision = Precision.CENTS)
    @JsonProperty
    public Money taxableRemuneration() {
        return remuneration.minus(exemption).atLeastZero();
    }

    @FormLine(form = Form.ON_EHT_RETURN, line = "5", name = "Total Tax Payable", precision = Precision.CENTS)
    @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "2(2)", name = "Employer health tax")
    @Override
    @JsonProperty
    public Money tax() {
        // "Multiply line 3 by line 4 and enter the result on line 5", a line in dollars and cents (2272E).
        return taxableRemuneration().times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** Owing where positive, overpaid where negative. */
    @FormLine(form = Form.ON_EHT_RETURN, line = "7", name = "Balance Due/Refund", precision = Precision.CENTS)
    @Override
    @JsonProperty
    public Money balanceDue() {
        return tax().minus(instalmentsPaid);
    }

    /**
     * An associated group's allocation agreement (2262E).
     *
     * @param totalAvailableExemptionAmount the most its agreement may allocate in all: nil over the group's threshold
     *                                      (s. 2.1(4.0.3)), else the highest exemption any member would have were it
     *                                      not associated (s. 2.1(4.0.2)); empty where the group's other members
     *                                      aren't given, so it isn't known
     */
    @Builder(toBuilder = true)
    public record Group(
            @FormLine(
                    form = Form.ON_EHT_ASSOCIATED_EMPLOYERS_ALLOCATION,
                    line = "Total",
                    name = "Total Available Exemption Amount",
                    precision = Precision.DOLLARS)
            @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "2.1(4.0.2)", name = "Allocation agreement")
            @Nullable
            Money totalAvailableExemptionAmount)
            implements PayrollTax.Group {

        @Override
        public Optional<Money> findTotalAvailableExemptionAmount() {
            return Optional.ofNullable(totalAvailableExemptionAmount);
        }
    }

    /**
     * An instalment and its two days.
     *
     * @param dueDate     the 15th of the month after the remuneration's (s. 3(1); Reg. 319 s. 2)
     * @param paymentDate the day it may be paid: the due date, or the next day that isn't a holiday where it is one
     *                    (Legislation Act, 2006 s. 89(1)); the day the projection pays it
     */
    @Builder(toBuilder = true)
    public record Instalment(
            LocalDate dueDate,
            LocalDate paymentDate,

            @Statute(act = Act.EMPLOYER_HEALTH_TAX_ACT, section = "3(4)", name = "Instalment amount, employer")
            Money amount)
            implements PayrollTax.Instalment {

        public Instalment {
            requireNonNull(dueDate);
            requireNonNull(paymentDate);
            requireNonNull(amount);
        }
    }
}
