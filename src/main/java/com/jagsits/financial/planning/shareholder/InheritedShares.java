package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.Year;
import java.util.Optional;

/**
 * Their spouse who outlives the year of the death and takes by the will, rolled over at the shares' cost (s. 70(6)) and theirs from the day
 * after. The shares' dividends follow them, and so do their TOSI exclusions: an heir is treated as the deceased was for
 * an excluded business and excluded shares (s. 120.4(1.1)(b)). At the last death no one does (SharesAtLastDeath).
 */
public final class InheritedShares {

    private InheritedShares() {}

    public static Optional<PersonId> heir(LifeEvents events, PersonId holder) {
        return events.findHeir(holder);
    }

    /**
     * Whose a taxpayer's shares are in a year: theirs, or after a death in an earlier year their heir's, and so on down
     * the heirs; one who died with no heir keeps them (their estate's).
     */
    public static PersonId holderIn(LifeEvents events, PersonId holder, Year year) {
        var owner = holder;
        while (events.findDeath(owner)
                .map(Year::from)
                .filter(y -> y.isBefore(year))
                .isPresent()) {
            var heir = heir(events, owner);
            if (heir.isEmpty()) {
                return owner;
            }
            owner = heir.get();
        }
        return owner;
    }
}
