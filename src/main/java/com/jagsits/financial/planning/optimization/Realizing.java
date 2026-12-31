package com.jagsits.financial.planning.optimization;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.investment.RealizeGains;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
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
    @JsonSubTypes.Type(value = Realizing.Each.class, name = "EACH"),
    @JsonSubTypes.Type(value = Realizing.Never.class, name = "NEVER")
})
public abstract class Realizing {

    @JsonIgnore
    public abstract Type getType();

    public abstract RealizingBuilder<?, ?> toBuilder();

    public abstract NonRegisteredAccount applyTo(NonRegisteredAccount account);

    public enum Type {
        EACH,
        NEVER
    }

    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    @Getter
    public static class Each extends Realizing {

        @NotNull
        @Valid
        RealizeGains gains;

        @Override
        public Type getType() {
            return Type.EACH;
        }

        @Override
        public NonRegisteredAccount applyTo(NonRegisteredAccount account) {
            return account.withGainsToRealize(gains);
        }
    }

    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    public static class Never extends Realizing {

        @Override
        public Type getType() {
            return Type.NEVER;
        }

        @Override
        public NonRegisteredAccount applyTo(NonRegisteredAccount account) {
            return account.withoutGainsToRealize();
        }
    }
}
