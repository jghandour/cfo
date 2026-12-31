package com.jagsits.financial.payroll;

import com.jagsits.financial.common.reference.ReferenceDataTestUtils;

/** The CPP and EI tables as the application reads them, without Spring. */
public final class ContributionTablesTestUtils {

    private ContributionTablesTestUtils() {}

    public static ContributionTables of() {
        return new PayrollBeanConfig().contributionTables(ReferenceDataTestUtils.of());
    }

    public static PayrollDeductionCalculator deductions() {
        return new PayrollBeanConfig().payrollDeductionCalculator(of());
    }
}
