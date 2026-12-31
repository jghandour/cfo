package com.jagsits.financial.common;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;

/**
 * reference/tax/losses.json: statutory transitional years for net capital and non-capital loss carry-forwards
 * (ITA ss. 38, 111(1)(a), 111(8)).
 */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
public class LossRules implements ReferenceFile {

    public static final String FILE = "tax/losses.json";

    private static final LossRules LOADED = load();

    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Year netCapitalLossNotOneHalfFrom;
    Year netCapitalLossNotOneHalfTo;
    Year nonCapitalLossTwentyYearsFrom;
    Year pre1986CapitalLossBalanceBefore;

    public static LossRules current() {
        return LOADED;
    }

    private static LossRules load() {
        var mapper = Json.mapper()
                .rebuild()
                .changeDefaultVisibility(
                        visibility -> visibility.withCreatorVisibility(JsonAutoDetect.Visibility.NON_PRIVATE))
                .changeDefaultNullHandling(nulls -> JsonSetter.Value.forValueNulls(Nulls.DEFAULT))
                .enable(
                        DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                        DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .build();
        try (var in = LossRules.class.getResourceAsStream("/reference/" + FILE)) {
            if (in == null) {
                throw new IllegalStateException("Missing reference/" + FILE);
            }
            return mapper.readValue(in, LossRules.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read reference/" + FILE, e);
        }
    }
}
