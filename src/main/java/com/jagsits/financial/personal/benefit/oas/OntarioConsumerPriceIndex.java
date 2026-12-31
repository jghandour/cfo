package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.YearMonth;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * reference/benefits/gis-supplement/on-consumer-price-index.json: Statistics Canada's monthly Consumer Price Index for
 * Ontario, which GAINS's maximum follows (Ontario Guaranteed Annual Income Act s. 1.1(1) "cost of living index").
 */
@Value
@Builder
@SuppressWarnings("ClassCanBeRecord")
class OntarioConsumerPriceIndex implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    int publishedDecimals;
    List<OasTables.ConsumerPriceIndex> months;

    Factor month(YearMonth month, InflationIndex prices) {
        var last = months.getLast();
        if (month.isAfter(last.getMonth())) {
            return last.getIndexFactor()
                    .times(prices.between(last.getMonth(), month))
                    .roundedTo(publishedDecimals);
        }
        return months.stream()
                .filter(m -> m.getMonth().equals(month))
                .findFirst()
                .map(OasTables.ConsumerPriceIndex::getIndexFactor)
                .orElseThrow(() -> new IllegalArgumentException("No Ontario CPI for " + month));
    }
}
