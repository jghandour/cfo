package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.HashMap;
import java.util.Map;

/**
 * Each person's salary owed at their death, by the year: a right or thing on their final return (ITA s. 70(2)),
 * employment income without CPP or EI. Only a year in which someone dies owed salary has an entry.
 */
final class RightsOrThings {

    private final Map<Year, Map<PersonId, Money>> owedAtDeath;

    RightsOrThings(Map<Year, Map<PersonId, Money>> owedAtDeath) {
        this.owedAtDeath = new HashMap<>(owedAtDeath);
    }

    Money owedAtDeath(Year year, PersonId personId) {
        return owedAtDeath.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }
}
