package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1_FEDERAL_WORKSHEET;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The Federal Worksheet's lines for line 45200, the refundable medical expense supplement (ITA s. 122.51), each written
 * at the cent, half up, the next reading it as written.
 *
 * @param spouse           the cohabiting spouse's column at the end of the year (s. 122.6); none without one
 * @param incomeFromSources s. 122.51(1) "eligible individual" (c): the incomes from offices and employments, net of
 *     what s. 8 deducts (line 21200, line 22900), at least nil ((i)), and from the businesses carried on alone, a loss
 *     not netted ((ii)); the request has no Wage Earner Protection Program payment, and a s. 70(2) return's rights or
 *     things aren't the individual's income for the year
 * @param medicalExpenses  line 10: line 33200 of each return of the year (D), a s. 70(2) return's with the final
 *     return's
 */
@Builder(toBuilder = true)
public record MedicalExpenseSupplementLines(
        Column you,
        @Nullable Column spouse,

        @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 6", name = "Adjusted family net income")
        Money adjustedFamilyNetIncome,

        @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 7", name = "Income threshold")
        Money incomeThreshold,

        @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 8", name = "Line 6 minus line 7")
        Money incomeOverThreshold,

        @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 9", name = "Amount from line 21500 of your return")
        Money disabilitySupportsDeduction,

        @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 10", name = "Amount from line 33200 of your return")
        Money medicalExpenses,

        @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 11", name = "Line 9 plus line 10")
        Money expenses,

        @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 12", name = "Applicable rate")
        Rate rate,

        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "45200 line 13",
                name = "Line 11 multiplied by the percentage from line 12")
        Money expensesAtRate,

        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "45200 line 14",
                name = "Line 13 or the maximum, whichever is less")
        Money lesserOfMaximum,

        @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 15", name = "Amount from line 8 at 5%")
        Money reduction,

        @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 16", name = "Line 14 minus line 15")
        Money supplement,

        @Statute(act = Act.INCOME_TAX_ACT, section = "122.51(1) \"eligible individual\"", name = "Eligible individual")
        Money incomeFromSources)
        implements Deflatable<MedicalExpenseSupplementLines> {

    public MedicalExpenseSupplementLines {
        requireNonNull(you);
        requireNonNull(adjustedFamilyNetIncome);
        requireNonNull(incomeThreshold);
        requireNonNull(incomeOverThreshold);
        requireNonNull(disabilitySupportsDeduction);
        requireNonNull(medicalExpenses);
        requireNonNull(expenses);
        requireNonNull(rate);
        requireNonNull(expensesAtRate);
        requireNonNull(lesserOfMaximum);
        requireNonNull(reduction);
        requireNonNull(supplement);
        requireNonNull(incomeFromSources);
    }

    @Override
    public MedicalExpenseSupplementLines deflate(Factor inflationFactor) {
        return toBuilder()
                .you(you.deflate(inflationFactor))
                .spouse(spouse == null ? null : spouse.deflate(inflationFactor))
                .adjustedFamilyNetIncome(adjustedFamilyNetIncome.deflate(inflationFactor))
                .incomeThreshold(incomeThreshold.deflate(inflationFactor))
                .incomeOverThreshold(incomeOverThreshold.deflate(inflationFactor))
                .disabilitySupportsDeduction(disabilitySupportsDeduction.deflate(inflationFactor))
                .medicalExpenses(medicalExpenses.deflate(inflationFactor))
                .expenses(expenses.deflate(inflationFactor))
                .expensesAtRate(expensesAtRate.deflate(inflationFactor))
                .lesserOfMaximum(lesserOfMaximum.deflate(inflationFactor))
                .reduction(reduction.deflate(inflationFactor))
                .supplement(supplement.deflate(inflationFactor))
                .incomeFromSources(incomeFromSources.deflate(inflationFactor))
                .build();
    }

    /**
     * Lines 1 to 5 for one person, s. 122.6's adjusted income. The form's line 2 adds back the UCCB and RDSP repayments
     * (s. 60(y), (z)), its line 4 takes out their income (s. 56(6), 56(1)(q.1)), none of which the request can hold;
     * the Act also adds back the s. 20(1)(ww) deduction (line 23200's split income), which the form's line 2 leaves
     * out: line 2 holds it, the engine following the Act.
     */
    @Builder(toBuilder = true)
    public record Column(
            @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 1", name = "Net income amount from line 23600")
            Money netIncome,

            @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 2", name = "Deductions added back")
            Money deductionsAddedBack,

            @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 3", name = "Line 1 plus line 2")
            Money incomeWithAddBacks,

            @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 4", name = "Income taken out")
            Money incomeTakenOut,

            @FormLine(form = T1_FEDERAL_WORKSHEET, line = "45200 line 5", name = "Line 3 minus line 4")
            Money adjustedIncome)
            implements Deflatable<Column> {

        public Column {
            requireNonNull(netIncome);
            requireNonNull(deductionsAddedBack);
            requireNonNull(incomeWithAddBacks);
            requireNonNull(incomeTakenOut);
            requireNonNull(adjustedIncome);
        }

        /** s. 122.6 "adjusted income": net income with the s. 20(1)(ww) deduction added back, at least nil. */
        static Column of(PersonalTax tax) {
            Money addedBack = tax.adjustedIncome().minus(tax.netIncome()).atLeastZero();
            Money withAddBacks = tax.netIncome().plus(addedBack);
            return Column.builder()
                    .netIncome(tax.netIncome())
                    .deductionsAddedBack(addedBack)
                    .incomeWithAddBacks(withAddBacks)
                    .incomeTakenOut(Money.ZERO)
                    .adjustedIncome(withAddBacks.atLeastZero())
                    .build();
        }

        @Override
        public Column deflate(Factor inflationFactor) {
            return toBuilder()
                    .netIncome(netIncome.deflate(inflationFactor))
                    .deductionsAddedBack(deductionsAddedBack.deflate(inflationFactor))
                    .incomeWithAddBacks(incomeWithAddBacks.deflate(inflationFactor))
                    .incomeTakenOut(incomeTakenOut.deflate(inflationFactor))
                    .adjustedIncome(adjustedIncome.deflate(inflationFactor))
                    .build();
        }
    }
}
