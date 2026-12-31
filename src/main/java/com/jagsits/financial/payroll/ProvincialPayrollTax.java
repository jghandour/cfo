package com.jagsits.financial.payroll;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.time.YearMonth;
import java.util.SortedMap;

public interface ProvincialPayrollTax {

    Province province();

    TablesUsed tablesUsed();

    PayrollTax tax(Year y, Money remuneration, Money exemption);

    /**
     * The year's tax on the province's annual return, with its instalments, its threshold and the day it's due from
     * what the request says of the employer.
     */
    PayrollTax yearReturn(
            Year y,
            SortedMap<YearMonth, Money> remunerationByMonth,
            Money exemption,
            InflationIndex prices,
            PayrollRequest.PayrollTaxFacts facts);

    DueDay balanceDue(Year taxYear);

    /** The remuneration past which the employer has no exemption for the year, from what the request says of it. */
    Money exemptionThreshold(Year year, PayrollRequest.PayrollTaxFacts facts);

    /**
     * The exemption the employer claims for the year on {@code remuneration}, from what the request says of its
     * eligibility and its associated groups.
     */
    Money claimedExemption(Year year, InflationIndex prices, Money remuneration, PayrollRequest.PayrollTaxFacts facts);
}
