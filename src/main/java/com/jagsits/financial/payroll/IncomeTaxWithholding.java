package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import lombok.Builder;

public interface IncomeTaxWithholding {

    /**
     * From one pay, in the employee's province: the federal part by the Income Tax Regulations (ss. 102, 103 and 106,
     * Schedule I), the province's by CRA's payroll deductions formulas (T4127, Option 1).
     */
    PayTax perPay(Year year, PayTaxBasis basis, InflationIndex inflation);

    TablesUsed tablesUsed(Year year);

    TablesUsed lowIncomeTablesUsed();

    /**
     * The income tax to deduct from one pay. The federal part as the Income Tax Regulations prescribe it: s. 102(1) on
     * Schedule I's ranges, s. 106(1) past them or for a pay period Schedule I has none for. The provincial part by the
     * payroll deductions formulas' steps (T4127, Option 1): the annualized pay, the provincial tax on it for a year,
     * and the pay's share; V1, V2 and S only where the province has them (zero elsewhere).
     *
     * @param federalClaim                 s. 102(1)(d)'s personal credits, Schedule I s. 2's mid-point of the greater
     *                                     of the basic personal amount and the TD1's claim; under s. 106(1), the claim
     *                                     (the basic personal amount without one)
     * @param notionalRemuneration         s. 102(1)(c): the mid-point of the payment's range in Schedule I × the pays
     *                                     in the year, the federal tax's basis; nil under s. 106(1) or below the first
     *                                     range
     * @param notionalTax                  s. 102(1)(e): the tax on it less the personal credits, EI and CPP at the
     *                                     appropriate percentage; nil under s. 106(1)
     * @param expectedRemuneration         s. 106(1): the remuneration the employer may reasonably be expected to pay in
     *                                     the year, the federal tax's basis past Schedule I; nil under s. 102(1)
     * @param expectedTax                  s. 106(1): the tax that may reasonably be expected on it; nil under s. 102(1)
     * @param federalPerPay                s. 102(1)(i): the notional tax ÷ the pays in the year, to the five cents;
     *                                     under s. 106(1), the payment's proportion of the year's tax, to the cent
     * @param provincialPerPay             T2 ÷ P, to the cent
     * @param perPay                       federalPerPay + provincialPerPay + additionalTax
     * @param annualTaxableIncomeWithBonus the year's income with the pay's non-periodic payment and the earlier ones
     * @param bonusTax                     the federal part by s. 103(2) (s. 102 on the pay with the payment spread over
     *                                     the year's pays, less s. 102 on the pay, × the pays) or, for a retroactive
     *                                     increase, s. 103(3) (s. 102 on the pay less on the previous rate, × the
     *                                     periods it covers), and the province's year's tax with the payment less
     *                                     without it (T4127), each jurisdiction's part or its flat rate where its test
     *                                     of a low income is met, to the cent
     */
    @Builder(toBuilder = true)
    record PayTax(
            @FormLine(form = Form.T4127, line = "A", name = "Annual taxable income")
            Money annualTaxableIncome,

            @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "102(1)(d)", name = "Personal credits mid-point")
            Money federalClaim,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "102(1)(c)",
                    name = "Notional remuneration for the year")
            Money notionalRemuneration,

            @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "102(1)(e)", name = "Notional tax for the year")
            Money notionalTax,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "106(1)",
                    name = "Withholding on a payment past Schedule I")
            Money expectedRemuneration,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "106(1)",
                    name = "Withholding on a payment past Schedule I")
            Money expectedTax,

            @FormLine(form = Form.T4127, line = "TCP", name = "Provincial or territorial total claim")
            Money provincialClaim,

            @FormLine(form = Form.T4127, line = "T4", name = "Annual basic provincial or territorial tax")
            Money basicProvincialTax,

            @FormLine(form = Form.T4127, line = "V1", name = "Provincial surtax")
            Money provincialSurtax,

            @FormLine(form = Form.T4127, line = "V2", name = "Additional tax calculated on taxable income")
            Money provincialAdditionalTax,

            @FormLine(form = Form.T4127, line = "S", name = "Provincial tax reduction")
            Money provincialTaxReduction,

            @FormLine(form = Form.T4127, line = "T2", name = "Annual provincial or territorial tax deduction")
            Money provincialTax,

            @FormLine(form = Form.T4127, line = "L", name = "Additional tax deductions requested")
            Money additionalTax,

            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "102(1)(i)",
                    name = "Amount to be deducted or withheld from a periodic payment")
            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "106(1)",
                    name = "Withholding on a payment past Schedule I")
            Money federalPerPay,

            @FormLine(form = Form.T4127, line = "T2 / P", name = "Provincial or territorial tax for the pay period")
            Money provincialPerPay,

            @FormLine(
                    form = Form.T4127,
                    line = "T",
                    name = "Tax deductions for the pay period",
                    precision = Precision.CENTS)
            Money perPay,

            @FormLine(form = Form.T4127, line = "A", name = "Annual taxable income")
            Money annualTaxableIncomeWithBonus,

            @FormLine(form = Form.T4127, line = "TB", name = "Tax on the bonus", precision = Precision.CENTS)
            Money bonusTax,

            @JsonIgnore TablesUsed tables) {

        /** None required: a benefit with no payment of remuneration to withhold from (ITA s. 153(1), T4130). */
        static final PayTax NONE = builder()
                .annualTaxableIncome(Money.ZERO)
                .federalClaim(Money.ZERO)
                .notionalRemuneration(Money.ZERO)
                .notionalTax(Money.ZERO)
                .expectedRemuneration(Money.ZERO)
                .expectedTax(Money.ZERO)
                .provincialClaim(Money.ZERO)
                .basicProvincialTax(Money.ZERO)
                .provincialSurtax(Money.ZERO)
                .provincialAdditionalTax(Money.ZERO)
                .provincialTaxReduction(Money.ZERO)
                .provincialTax(Money.ZERO)
                .additionalTax(Money.ZERO)
                .federalPerPay(Money.ZERO)
                .provincialPerPay(Money.ZERO)
                .perPay(Money.ZERO)
                .annualTaxableIncomeWithBonus(Money.ZERO)
                .bonusTax(Money.ZERO)
                .tables(TablesUsed.NONE)
                .build();

        public PayTax {
            requireNonNull(annualTaxableIncome);
            requireNonNull(federalClaim);
            requireNonNull(notionalRemuneration);
            requireNonNull(notionalTax);
            requireNonNull(expectedRemuneration);
            requireNonNull(expectedTax);
            requireNonNull(provincialClaim);
            requireNonNull(basicProvincialTax);
            requireNonNull(provincialSurtax);
            requireNonNull(provincialAdditionalTax);
            requireNonNull(provincialTaxReduction);
            requireNonNull(provincialTax);
            requireNonNull(additionalTax);
            requireNonNull(federalPerPay);
            requireNonNull(provincialPerPay);
            requireNonNull(perPay);
            requireNonNull(annualTaxableIncomeWithBonus);
            requireNonNull(bonusTax);
            requireNonNull(tables);
        }
    }
}
