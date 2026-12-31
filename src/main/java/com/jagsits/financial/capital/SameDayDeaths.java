package com.jagsits.financial.capital;

import com.jagsits.financial.capital.CapitalPropertyRequest.Person;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who died first of a day's deaths: an account's taker at one death dies after it (s. 70(5)(b): it acquires the
 * property "at the time of the death"), so each account's chain of takers orders the deaths it passes at on one day;
 * deaths no chain orders keep the request's order of its people.
 */
final class SameDayDeaths {

    private final Map<PartyId, Set<PartyId>> after = new HashMap<>();

    /** That a day's death comes after another's. */
    void add(PartyId first, PartyId then) {
        after.computeIfAbsent(first, _ -> new LinkedHashSet<>()).add(then);
    }

    /** Whether one death comes after another by the chains given. */
    boolean follows(PartyId then, PartyId first) {
        var seen = new HashSet<PartyId>();
        var next = new ArrayList<PartyId>(List.of(first));
        while (!next.isEmpty()) {
            PartyId p = next.removeLast();
            for (PartyId q : after.getOrDefault(p, Set.of())) {
                if (q.equals(then)) {
                    return true;
                }
                if (seen.add(q)) {
                    next.add(q);
                }
            }
        }
        return false;
    }

    /** The people with a date of death in the order they died: by day, a day's by the chains, then as listed. */
    List<PersonId> order(List<Person> people) {
        var dying = new ArrayList<Person>();
        people.forEach(p -> p.findDateOfDeath().ifPresent(_ -> dying.add(p)));
        var ordered = new ArrayList<PersonId>();
        var placed = new HashSet<PersonId>();
        while (ordered.size() < dying.size()) {
            Person first = dying.stream()
                    .filter(p -> !placed.contains(p.getId()))
                    .filter(p -> dying.stream().noneMatch(q -> !placed.contains(q.getId()) && precedes(q, p)))
                    .findFirst()
                    // A cycle is refused by validation; were one to reach here, the listed order stands.
                    .orElseGet(() -> dying.stream()
                            .filter(p -> !placed.contains(p.getId()))
                            .findFirst()
                            .orElseThrow());
            placed.add(first.getId());
            ordered.add(first.getId());
        }
        return ordered;
    }

    private boolean precedes(Person q, Person p) {
        return q.findDateOfDeath().orElseThrow().isBefore(p.findDateOfDeath().orElseThrow())
                || after.getOrDefault(q.getId(), Set.of()).contains(p.getId());
    }
}
