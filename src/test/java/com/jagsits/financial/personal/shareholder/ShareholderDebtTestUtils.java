package com.jagsits.financial.personal.shareholder;

import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.PrescribedRatesTestUtils;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import java.time.LocalDate;
import java.util.Map;

/**
 * Wires the shareholder debts calculator, prescribed rates, and normalizer without Spring, and holds what the shareholder
 * debts tests share (a part a second test class needs moves here): 2026's first and last days.
 */
final class ShareholderDebtTestUtils {

    static final LocalDate START = LocalDate.parse("2026-01-01");
    static final LocalDate END = LocalDate.parse("2026-12-31");

    private static final ShareholderDebtBeanConfig CONFIG = new ShareholderDebtBeanConfig();

    static final Undated<PrescribedRates> RATES = PrescribedRatesTestUtils.of();
    static final DefaultShareholderDebtCalculator CALCULATOR =
            (DefaultShareholderDebtCalculator) CONFIG.shareholderDebtCalculator(RATES, "test");
    static final ShareholderDebtNormalizer NORMALIZER = new DefaultShareholderDebtNormalizer(ValidatorTestUtils.of(
            Map.of(DatedWithinRun.Validator.class, () -> new DatedWithinRun.Validator(RATES)), CALCULATOR));

    private ShareholderDebtTestUtils() {}
}
