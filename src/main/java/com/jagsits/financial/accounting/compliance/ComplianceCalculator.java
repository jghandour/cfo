package com.jagsits.financial.accounting.compliance;

import com.jagsits.financial.common.reference.Calculator;

/**
 * Determines statutory tax filings and corporate minute-book entries for a corporation's taxation year and events.
 */
public interface ComplianceCalculator extends Calculator {

    ComplianceResponse evaluate(ComplianceRequest request);
}
