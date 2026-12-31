package com.jagsits.financial.payroll;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** reference/payroll/remittances.json. */
@Value
@Builder
class PayrollTables implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    /**
     * A new employer stays one while its monthly withholding amount is under this, among s. 108(1.4)(b)'s conditions
     * ((i)).
     */
    Money newEmployerMonthlyWithholdingBelow;
    /** In order; the last has no upper bound. */
    List<RemitterRule> remitterTypes;

    Optional<RemitterRule> findRemitterType(WorkingMoney averageMonthlyWithholding) {
        return remitterTypes.stream()
                .filter(r -> r.getAverageMonthlyWithholdingBelow() == null
                        || averageMonthlyWithholding.isLessThan(
                                r.getAverageMonthlyWithholdingBelow().toWorking()))
                .findFirst();
    }

    /** The last type has no bound, so there always is one. */
    RemitterRule getRemitterType(WorkingMoney averageMonthlyWithholding) {
        return findRemitterType(averageMonthlyWithholding)
                .orElseThrow(() -> new IllegalStateException("The last remitter type must have no bound"));
    }

    @Value
    @Builder
    static class RemitterRule {
        RemitterType type;

        @Nullable
        Money averageMonthlyWithholdingBelow;
        /** CRA's wording of when remittances are due, as the payroll page shows it by type. */
        String due;
    }
}
