package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;
import lombok.With;

/**
 * A point in the plan, with its net worth.
 *
 * @param ages personId → age on the milestone's date, for the people born and alive then (none at the end who died that
 *     year)
 */
@With
@Builder(toBuilder = true)
public record Milestone(Type type, LocalDate date, Map<PersonId, Integer> ages, NetWorth nominal, NetWorth real) {

    public Milestone {
        requireNonNull(type);
        requireNonNull(date);
        ages = unmodifiableMap(new LinkedHashMap<>(ages));
        requireNonNull(nominal);
        requireNonNull(real);
    }

    public enum Type {
        TODAY,
        /**
         * When the household is fully retired (the later retirement date), at the nearest year end: July-December
         * dates use that year's December 31, January-June the year before's. Left out when that's before the start.
         */
        RETIREMENT,
        END_OF_PLAN
    }
}
