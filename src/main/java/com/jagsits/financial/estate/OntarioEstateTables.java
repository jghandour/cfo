package com.jagsits.financial.estate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/** reference/tax/estate/on.json: the estate administration tax and the succession law's dates. */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
class OntarioEstateTables implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Money exemptValue;
    Rate taxRate;
    Money valueRoundedUpTo;
    /** Succession Law Reform Act s. 17(5): the day s. 17(3) came into force. */
    LocalDate separationRevokesGiftsFrom;
    /** The days of the week the Ministry of Finance, which receives the Estate Information Return, is closed on. */
    List<DayOfWeek> ministryClosedOn;
}
