package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import lombok.Builder;

public interface ReturnTax {

    Money onEmployment(Year year, Employment employment, InflationIndex inflation);

    TablesUsed tablesUsed(Year year);

    /**
     * A year's employment as the return takes it: the base CPP and EI as credits, the enhanced CPP as a deduction.
     *
     * @param registeredPlanDeduction    the registered plan contributions deducted from the pay, all of them deducted
     * @param supportPayments            pre-May 1997 support deducted from the pay, all of it deductible (line 22000)
     * @param authorizedDeductions       the deductions a tax services office authorized withholding to allow for, each
     *                                   on its line
     * @param northernResidentsDeduction the TD1's deduction for living in a prescribed zone, at most a share of net
     *                                   income (line 25500, ITA s. 110.7(1)(b))
     */
    @Builder(toBuilder = true)
    record Employment(
            Province province,
            int age,
            Money employmentIncome,
            Money baseCpp,
            Money enhancedCpp,
            Money eiPremiums,
            Money registeredPlanDeduction,
            Money supportPayments,
            Money unionDues,
            PayPeriodRequest.AuthorizedDeductions authorizedDeductions,
            Money northernResidentsDeduction) {

        public Employment {
            requireNonNull(province);
            requireNonNull(employmentIncome);
            requireNonNull(baseCpp);
            requireNonNull(enhancedCpp);
            requireNonNull(eiPremiums);
            requireNonNull(registeredPlanDeduction);
            requireNonNull(supportPayments);
            requireNonNull(unionDues);
            requireNonNull(authorizedDeductions);
            requireNonNull(northernResidentsDeduction);
        }
    }
}
