package com.jagsits.financial.payroll;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.TimeLimitsTestUtils;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxTestUtils;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/** Wires the payroll calculators and the request's normalizer without Spring, as {@link PayrollBeanConfig} does. */
public final class PayrollTestUtils {

    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final TimeLimits TIME_LIMITS = TimeLimitsTestUtils.of();
    private static final PayrollBeanConfig CONFIG = new PayrollBeanConfig();
    private static final ContributionTables TABLES = ContributionTablesTestUtils.of();
    private static final Undated<PayrollTables> REMITTANCES = CONFIG.payrollRemittances(REFERENCE);

    static final PayrollDeductionCalculator DEDUCTIONS = CONFIG.payrollDeductionCalculator(TABLES);
    static final PayPeriodCalculator PAY_PERIODS =
            CONFIG.payPeriodCalculator(TABLES, PersonalTaxTestUtils.incomeTaxWithholding());
    static final PayrollCalculator CALCULATOR = CONFIG.payrollCalculator(
            TABLES,
            DEDUCTIONS,
            PersonalTaxTestUtils.returnTax(),
            PAY_PERIODS,
            CONFIG.employerPayroll(REMITTANCES, TIME_LIMITS),
            ByProvince.of(
                    List.of(new OntarioPayrollBeanConfig().ontarioEmployerHealthTax(REFERENCE, TIME_LIMITS)),
                    ProvincialPayrollTax::province),
            REMITTANCES,
            "test");

    /** The tests' clock: October 30, 2026 in Toronto, as every test context's is. */
    static final PayrollNormalizer NORMALIZER = CONFIG.payrollNormalizer(
            ValidatorTestUtils.of(
                    Map.of(
                            CppMonthsGiven.Validator.class,
                            () -> new CppMonthsGiven.Validator(TABLES),
                            ElectedAtAge.Validator.class,
                            () -> new ElectedAtAge.Validator(TABLES),
                            NotRecoveredWithinTwelveMonths.ForEmployee.class,
                            () -> new NotRecoveredWithinTwelveMonths.ForEmployee(TABLES),
                            NotRecoveredWithinTwelveMonths.ForPay.class,
                            () -> new NotRecoveredWithinTwelveMonths.ForPay(TABLES)),
                    CALCULATOR,
                    PAY_PERIODS),
            Clock.fixed(LocalDate.parse("2026-10-30").atStartOfDay(TORONTO).toInstant(), TORONTO));

    private PayrollTestUtils() {}

    public static PayrollCalculator calculator() {
        return CALCULATOR;
    }

    /** The request normalized (completed and validated), then its year, as the endpoint answers it. */
    static PayrollCalculator.PayrollResponse calculate(PayrollRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }
}
