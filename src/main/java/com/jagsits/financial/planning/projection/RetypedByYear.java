package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.funding.Retyped;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * What the corporations' closes in a household year retyped (by corporation), by the household year each part is dated
 * in: the year itself, and the year before it, where a corporation's taxation year ending in the year began in the one
 * before (s. 249(1)(a)): a capital dividend it paid then, found past its CDA at its close (s. 83(2)(a)).
 *
 * @param thisYear the parts dated in the year
 * @param yearBefore the parts dated in the year before it
 */
@Builder(toBuilder = true)
record RetypedByYear(Map<CorporationId, List<Retyped>> thisYear, Map<CorporationId, List<Retyped>> yearBefore) {

    RetypedByYear {
        thisYear = Maps.copyOf(thisYear);
        yearBefore = Maps.copyOf(yearBefore);
    }

    private static final RetypedByYear NONE =
            builder().thisYear(Map.of()).yearBefore(Map.of()).build();

    /**
     * {@code retyped}'s parts by the year they're dated in, {@code year} or the one before: as given where every part is
     * dated in {@code year} (a plan whose every corporation's year ends December 31). Throws for a part dated in any
     * other: no taxation year is longer than 53 weeks (s. 249.1(1)(a)).
     */
    static RetypedByYear of(Year year, Map<CorporationId, List<Retyped>> retyped) {
        if (retyped.isEmpty()) {
            return NONE;
        }
        boolean allInTheYear = true;
        for (var parts : retyped.values()) {
            for (var part : parts) {
                if (!Year.from(part.date()).equals(year)) {
                    allInTheYear = false;
                }
            }
        }
        if (allInTheYear) {
            return builder().thisYear(retyped).yearBefore(Map.of()).build();
        }
        Year before = year.minusYears(1);
        var thisYear = new LinkedHashMap<CorporationId, List<Retyped>>();
        var yearBefore = new LinkedHashMap<CorporationId, List<Retyped>>();
        retyped.forEach((corporationId, parts) -> parts.forEach(part -> {
            Year dated = Year.from(part.date());
            if (dated.equals(year)) {
                thisYear.computeIfAbsent(corporationId, _ -> new ArrayList<>()).add(part);
            } else if (dated.equals(before)) {
                yearBefore
                        .computeIfAbsent(corporationId, _ -> new ArrayList<>())
                        .add(part);
            } else {
                throw new IllegalStateException(
                        corporationId + " retyped a dividend of " + part.date() + " at a close in " + year);
            }
        }));
        return builder()
                .thisYear(unmodifiableMap(thisYear))
                .yearBefore(unmodifiableMap(yearBefore))
                .build();
    }
}
