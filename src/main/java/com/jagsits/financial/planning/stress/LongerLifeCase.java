package com.jagsits.financial.planning.stress;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.id.PersonId;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** None: every taxpayer. One planned to die younger lives to this age. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class LongerLifeCase implements StressCase {

    @Size(max = 100)
    @Nullable
    String name;

    @NotNull
    @Min(0)
    @Max(150)
    Integer age;

    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    PersonId personId;

    @Override
    public Optional<PersonId> findPersonId() {
        return Optional.ofNullable(personId);
    }

    @Override
    public List<Run> runs(Context context) {
        var ages = new LinkedHashMap<PersonId, Integer>();
        context.taxpayers().stream()
                .filter(t -> findPersonId().map(t.getId()::equals).orElse(true))
                .filter(t -> t.getLifeExpectancy() < age)
                .forEach(t -> ages.put(t.getId(), age));
        return List.of(
                Run.builder().lifeExpectancies(ages).applies(!ages.isEmpty()).build());
    }
}
