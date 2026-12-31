package com.jagsits.financial.common;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A period outside Canada, as the OAS pension reads it (OAS Act s. 9): from the day one leaves to the day one is back.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class PeriodAbroad {

    @Statute(
            act = Act.OLD_AGE_SECURITY_ACT,
            section = "9(1)",
            name = "Suspension of pension where pensioner leaves Canada")
    @Statute(
            act = Act.OLD_AGE_SECURITY_ACT,
            section = "9(3)",
            name = "Suspension of pension where pensioner ceases to reside in Canada")
    @NotNull
    Type type;

    @Statute(
            act = Act.OLD_AGE_SECURITY_ACT,
            section = "9(1)",
            name = "Suspension of pension where pensioner leaves Canada")
    @NotNull
    LocalDate from;

    /**
     * Empty: they don't come back.
     */
    @Statute(
            act = Act.OLD_AGE_SECURITY_ACT,
            section = "9(1)",
            name = "Suspension of pension where pensioner leaves Canada")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate to;

    /**
     * The country they live in while abroad, as reference/oas/agreements.json names it, where an agreement pays the
     * pension abroad only in its country (the United States' before October 1, 1997). Empty: one with no agreement the
     * pension reads.
     */
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "40(1)", name = "Agreements with other countries")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    String country;

    public Optional<LocalDate> findTo() {
        return Optional.ofNullable(to);
    }

    public Optional<String> findCountry() {
        return Optional.ofNullable(country);
    }

    public LocalDate until() {
        return findTo().orElse(LocalDate.MAX);
    }

    /**
     * The day they ceased to reside in Canada of the period of non-residence they're in on the day: begun before it and
     * not back by it. Null-safe, for a request before validation too (the list or a period may be missing).
     */
    @SuppressWarnings("ConstantValue")
    public static Optional<LocalDate> findCeasedToResideIn(@Nullable List<PeriodAbroad> periods, LocalDate day) {
        if (periods == null) {
            return Optional.empty();
        }
        return periods.stream()
                .filter(p -> p != null
                        && p.getType() == Type.CEASED_TO_RESIDE
                        && p.getFrom() != null
                        && p.getFrom().isBefore(day)
                        && p.until().isAfter(day))
                .findFirst()
                .map(PeriodAbroad::getFrom);
    }

    public enum Type {
        /** Absent from Canada while still residing there (s. 9(1)). */
        ABSENT,
        /** Ceased to reside in Canada, until they resume residence (s. 9(3)). */
        CEASED_TO_RESIDE
    }
}
