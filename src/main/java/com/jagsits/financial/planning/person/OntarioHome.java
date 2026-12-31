package com.jagsits.financial.planning.person;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Province;
import java.time.LocalDate;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** What the Northern Ontario energy credit asks (Taxation Act, 2007 s. 103.12(2), (4)). */
@JsonTypeName("ON")
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class OntarioHome implements ProvincialHome {

    @Builder.Default
    boolean northern = false;

    /** Within the province; left out: they don't move. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate leftNorth;

    @Override
    public Province province() {
        return Province.ON;
    }

    public Optional<LocalDate> findLeftNorth() {
        return Optional.ofNullable(leftNorth);
    }
}
