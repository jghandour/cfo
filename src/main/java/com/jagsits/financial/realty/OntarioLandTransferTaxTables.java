package com.jagsits.financial.realty;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

@Value
@Builder
@SuppressWarnings("ClassCanBeRecord")
class OntarioLandTransferTaxTables implements ReferenceFile {

    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    LocalDate fromDate;
    List<Bracket> brackets;
    Money residentialSurtaxThreshold;
    Rate residentialSurtaxRate;
    int residentialSurtaxMinUnits;
    int residentialSurtaxMaxUnits;
    Money maxFirstTimeRefund;
    Toronto toronto;

    @Value
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Bracket {
        @Nullable
        Money upTo;

        Rate rate;
    }

    @Value
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Toronto {
        LocalDate fromDate;
        int residentialMinUnits;
        int residentialMaxUnits;
        Money minimumTaxPayable;
        Money maxFirstTimeRefund;
        List<Bracket> nonResidentialBrackets;
        List<Schedule> residentialSchedules;
    }

    @Value
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Schedule {
        LocalDate effectiveFrom;
        List<Bracket> brackets;
    }
}
