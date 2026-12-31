package com.jagsits.financial.accounting.compliance;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.MonthDay;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * Federal corporate filing rules read from {@code reference/tax/corporate/payments/federal.json}.
 */
@Value
@Builder
class ComplianceTables implements ReferenceFile {

    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    JsonNode instalments;
    JsonNode balanceDue;
    Filing filing;

    @Value
    @Builder
    static class Filing {
        int monthsAfterYearEnd;
        Money t1135Threshold;
        int t5DiscontinuanceDays;
        MonthDay individualFilingDue;
    }
}
