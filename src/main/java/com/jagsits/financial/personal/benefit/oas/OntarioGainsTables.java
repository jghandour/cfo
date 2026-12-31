package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.Indexing;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * reference/benefits/gis-supplement/{year}/on.json: Ontario's GAINS for the benefit year from that July. A later year's
 * maximum is s. 1.1's adjustment of the latest ({@link OntarioGains}), the other amounts the latest's.
 */
@Value
@Builder
@SuppressWarnings("ClassCanBeRecord")
class OntarioGainsTables implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Year year;
    Money maximumMonthly;
    /** s. 2(4), (4.1). */
    Money reduction;

    Money singleIncomeStep;
    Money coupleIncomeStep;
    /** s. 5(4). */
    Money minimumMonthly;
    /** s. 1.1(1), (4). */
    Indexing indexing;
}
