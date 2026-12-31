package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.payroll.PayTaxBasis;
import com.jagsits.financial.payroll.ProvincialTotalClaim;
import java.time.Year;
import lombok.Builder;

/**
 * One province's part of a pay's withholding (T4127), on its own tables, for payroll's IncomeTaxWithholding. Another
 * province is another implementation, a bean of the province's own config, picked by the pay's province of employment
 * (PayTaxBasis).
 */
interface ProvincialWithholding extends ProvincialTotalClaim {

    Province province();

    TablesUsed tablesUsed(Year year);

    /**
     * T4127's provincial steps (Option 1, steps 4 and 5) on {@code annual}, the pay's annual taxable income (A): the
     * basic tax less the claim (the employee's TD1, else the basic personal amount) and {@code credits} (CPP and EI)
     * at the lowest rate, then what the province adds or takes off.
     */
    Withholding withholding(
            Year year, InflationIndex inflation, PayTaxBasis basis, WorkingMoney annual, WorkingMoney credits);

    /**
     * The province's part of the flat rate on a non-periodic payment in place of the bonus method's, and its own test
     * of when it applies.
     */
    LowIncomeRate lowIncomeRate();

    /**
     * The flat rate for a payment whose annual income is no more than a limit.
     *
     * @param annualIncomeUpTo the flat rate applies when T4127's annual taxable income with the payment (A) is no more
     *                         than this
     */
    @Builder(toBuilder = true)
    record LowIncomeRate(Money annualIncomeUpTo, Rate rate, TablesUsed tables) {

        public LowIncomeRate {
            requireNonNull(annualIncomeUpTo);
            requireNonNull(rate);
            requireNonNull(tables);
        }
    }

    /**
     * T4127's steps (TCP, T4, V1, V2, S, T2), unrounded as the guide works them; what the province doesn't have is
     * zero.
     *
     * @param additionalTax V2, additional tax on taxable income (such as a provincial health levy)
     */
    @Builder(toBuilder = true)
    record Withholding(
            Money claim,
            WorkingMoney basic,
            WorkingMoney surtax,
            WorkingMoney additionalTax,
            WorkingMoney taxReduction,
            WorkingMoney tax) {

        public Withholding {
            requireNonNull(claim);
            requireNonNull(basic);
            requireNonNull(surtax);
            requireNonNull(additionalTax);
            requireNonNull(taxReduction);
            requireNonNull(tax);
        }
    }
}
