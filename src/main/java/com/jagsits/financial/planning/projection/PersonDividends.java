package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.annotation.JsonValue;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.id.CorporationId;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/** @param byPayer who paid them → the same by type */
@Builder(toBuilder = true)
record PersonDividends(@JsonUnwrapped Dividends byType, Map<PersonDividends.Payer, Dividends> byPayer)
        implements Deflatable<PersonDividends> {

    PersonDividends {
        requireNonNull(byType);
        byPayer = unmodifiableMap(new LinkedHashMap<>(byPayer));
    }

    @Override
    public PersonDividends deflate(Factor inflationFactor) {
        return PersonDividends.builder()
                .byType(byType.deflate(inflationFactor))
                .byPayer(requireNonNull(Deflatable.deflateEach(byPayer, inflationFactor)))
                .build();
    }

    /**
     * Who paid a dividend: a corporation, or someone outside the plan; written as the corporation's id or "other".
     */
    sealed interface Payer {

        @JsonValue
        String key();

        @Builder(toBuilder = true)
        record Corporation(CorporationId id) implements Payer {

            public Corporation {
                requireNonNull(id);
            }

            public static Corporation of(CorporationId id) {
                return Corporation.builder().id(id).build();
            }

            @Override
            public String key() {
                return id.value();
            }
        }

        enum Other implements Payer {
            OTHER;

            @Override
            public String key() {
                return "other";
            }
        }
    }
}
