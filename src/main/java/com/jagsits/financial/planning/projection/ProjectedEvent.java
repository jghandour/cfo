package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * A life event with the ages of the people it's about.
 *
 * @param ages personId → age on the event's date, for the people it's about (an account's owner; none for a birth or a
 *             corporation's closing)
 */
@Builder(toBuilder = true)
public record ProjectedEvent(LifeEvent event, Map<PersonId, Integer> ages) {

    public ProjectedEvent {
        requireNonNull(event);
        ages = unmodifiableMap(new LinkedHashMap<>(ages));
    }
}
