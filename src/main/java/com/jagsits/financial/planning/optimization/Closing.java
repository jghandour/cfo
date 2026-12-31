package com.jagsits.financial.planning.optimization;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = Closing.On.class, name = "ON"),
    @JsonSubTypes.Type(value = Closing.Never.class, name = "NEVER")
})
public abstract class Closing {

    @JsonIgnore
    public abstract Type getType();

    public abstract ClosingBuilder<?, ?> toBuilder();

    public abstract Optional<PlanDate> findCloses();

    public enum Type {
        ON,
        NEVER
    }

    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    @Getter
    public static class On extends Closing {

        @NotNull
        @Valid
        PlanDate closes;

        @Override
        public Type getType() {
            return Type.ON;
        }

        @Override
        public Optional<PlanDate> findCloses() {
            return Optional.of(closes);
        }
    }

    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    public static class Never extends Closing {

        @Override
        public Type getType() {
            return Type.NEVER;
        }

        @Override
        public Optional<PlanDate> findCloses() {
            return Optional.empty();
        }
    }
}
