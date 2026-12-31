package com.jagsits.financial.planning.simulation;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.planning.stress.PresetCase;
import com.jagsits.financial.planning.stress.StressCase;
import com.jagsits.financial.planning.stress.StressPreset;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * reference/planning/stress-cases.json: each preset as the case it runs, of another kind than a preset.
 */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
public class StressPresets implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Map<StressPreset, StressCase> presets;

    StressCase get(StressPreset preset) {
        return getRequired(presets, preset);
    }

    /**
     * Every preset is there, and none is a preset itself (it would run as itself forever).
     */
    void check() {
        var missing = EnumSet.allOf(StressPreset.class);
        missing.removeAll(presets.keySet());
        if (!missing.isEmpty()) {
            throw new IllegalStateException("stress-cases.json has no case for " + missing);
        }
        presets.forEach((preset, stressCase) -> {
            // A test of one kind, not a question each kind answers: a new kind needs nothing here.
            if (stressCase instanceof PresetCase) {
                throw new IllegalStateException("stress-cases.json's " + preset + " is a preset itself");
            }
        });
    }
}
