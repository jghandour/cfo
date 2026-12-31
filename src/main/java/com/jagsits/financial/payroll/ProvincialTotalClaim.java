package com.jagsits.financial.payroll;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import java.time.Year;

/**
 * The total claim a province's withholding takes from the employee's provincial TD1: each province has a TD1 of its own
 * and names its line for the total, so a pay's {@code provincialClaim} is {@code @FormLineByJurisdiction} of this.
 */
public interface ProvincialTotalClaim {

    /**
     * The claim the withholding takes: the employee's own total claim amount, else the province's basic personal amount
     * at {@code annual}, the pay's annual taxable income (T4127's A), as when no provincial TD1 is filed.
     */
    Money totalClaim(Year year, InflationIndex inflation, PayTaxBasis basis, WorkingMoney annual);
}
