package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Step 6 of the return, the refund or balance owing: the total payable less what was paid toward it in the year. The
 * Canada workers benefit's advance payments are paid on account of the year's tax (ITA s. 122.72(1)) and paid out to
 * the person already, so the return adds them back to its tax (line 41500 in line 42000, s. 117(2.1)) and credits the
 * year's whole benefit at line 45300.
 */
@Builder
public record T1Step6(
        @FormLine(form = T1, line = "43500", name = "Total payable", precision = Precision.CENTS)
        Money totalPayable,

        @FormLine(form = T1, line = "43700", name = "Total income tax deducted", precision = Precision.CENTS)
        Money incomeTaxDeducted,

        @FormLine(form = T1, line = "44800", name = "CPP or QPP overpayment", precision = Precision.CENTS)
        Money cppOverpayment,

        @FormLine(
                form = T1,
                line = "45000",
                name = "Employment insurance (EI) overpayment",
                precision = Precision.CENTS)
        Money eiOverpayment,

        @FormLine(form = T1, line = "45300", name = "Canada workers benefit (CWB)", precision = Precision.CENTS)
        Money workersBenefit,

        @FormLine(
                form = T1,
                line = "45200",
                name = "Refundable medical expense supplement",
                precision = Precision.CENTS)
        Money medicalExpenseSupplement,

        @FormLine(form = T1, line = "47600", name = "Tax paid by instalments", precision = Precision.CENTS)
        Money instalmentsPaid,

        @FormLine(form = T1, line = "47900", name = "Provincial or territorial credits", precision = Precision.CENTS)
        Money provincialCredits) {

    public T1Step6 {
        requireNonNull(totalPayable);
        requireNonNull(incomeTaxDeducted);
        requireNonNull(cppOverpayment);
        requireNonNull(eiOverpayment);
        requireNonNull(workersBenefit);
        requireNonNull(medicalExpenseSupplement);
        requireNonNull(instalmentsPaid);
        requireNonNull(provincialCredits);
    }

    @JsonIgnore
    public PaymentsDeemed paymentsDeemed() {
        return PaymentsDeemed.builder()
                .workersBenefit(workersBenefit)
                .medicalExpenseSupplement(medicalExpenseSupplement)
                .provincialCredits(provincialCredits)
                .build();
    }

    @FormLine(form = T1, line = "48200", name = "Total credits", precision = Precision.CENTS)
    @JsonProperty
    public Money totalCredits() {
        return incomeTaxDeducted
                .plus(cppOverpayment)
                .plus(eiOverpayment)
                .plus(workersBenefit)
                .plus(medicalExpenseSupplement)
                .plus(instalmentsPaid)
                .plus(provincialCredits);
    }

    /** Line 43500 less line 48200: a balance owing (line 48500) positive, a refund (line 48400) negative. */
    @JsonIgnore
    @FormLine(form = T1, line = "167", name = "Refund or balance owing", precision = Precision.CENTS)
    public Money balance() {
        return totalPayable
                .minus(incomeTaxDeducted)
                .minus(instalmentsPaid)
                .minus(cppOverpayment.plus(eiOverpayment))
                .minus(workersBenefit)
                .minus(medicalExpenseSupplement)
                .minus(provincialCredits);
    }

    @FormLine(form = T1, line = "48400", name = "Refund", precision = Precision.CENTS)
    @JsonProperty
    public Money refund() {
        return balance().negate().atLeastZero();
    }

    @FormLine(form = T1, line = "48500", name = "Balance owing", precision = Precision.CENTS)
    @JsonProperty
    public Money balanceOwing() {
        return balance().atLeastZero();
    }
}
