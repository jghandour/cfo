package com.jagsits.financial.planning.stress;

import com.jagsits.financial.common.id.PersonId;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class PresetCase implements StressCase {

    @NotNull
    StressPreset preset;

    public static PresetCase of(StressPreset preset) {
        return PresetCase.builder().preset(preset).build();
    }

    @Override
    public Optional<PersonId> findPersonId() {
        return Optional.empty();
    }

    @Override
    public List<Run> runs(Context context) {
        return context.preset(preset).runs(context).stream()
                .map(run -> run.toBuilder()
                        .tables(run.tables().plus(context.presetsUsed()))
                        .build())
                .toList();
    }
}
