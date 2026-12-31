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
 * reference/payroll/non-periodic/on.json: Ontario's part of the flat rate on a non-periodic payment to an employee
 * whose remuneration is low.
 */
@Value
@Builder
class OntarioNonPeriodicTables implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    LowIncome lowIncome;

    /**
     * Ontario's part of the flat rate, when T4127's annual taxable income with the payment (A) is no more than this.
     */
    @Value
    @Builder
    static class LowIncome {
        Money annualIncomeUpTo;
        Rate rate;
    }
}
