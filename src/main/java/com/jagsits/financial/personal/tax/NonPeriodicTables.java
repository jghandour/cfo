package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * reference/payroll/non-periodic/federal.json.
 */
@Value
@Builder
class NonPeriodicTables implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    LowIncome lowIncome;

    /** Income Tax Regulations s. 103(1). */
    @Value
    @Builder
    static class LowIncome {
        Money remunerationUpTo;
        Rate rate;
    }
}
