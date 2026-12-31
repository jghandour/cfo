package com.jagsits.financial.accounting.compliance;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.reference.TablesUsed;
import java.util.List;

/**
 * Corporate-law minute-book requirements for a province's business corporations statute (resolutions, solvency tests,
 * registers, articles of amendment, wind-up and dissolution).
 */
interface ProvincialCompliance {

    Province province();

    List<ComplianceResponse.MinuteBookEntry> minuteBookEntries(ComplianceRequest request, TimeLimits timeLimits);

    TablesUsed tablesUsed(TimeLimits timeLimits);
}
