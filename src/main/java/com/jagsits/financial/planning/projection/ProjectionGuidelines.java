package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
class ProjectionGuidelines implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Rate wageGrowthOverInflationRate;
    Rate shelterOverInflationRate;
}
