package com.jagsits.financial.common.reference;

import java.time.Clock;
import java.time.Year;
import java.util.SortedSet;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultPublishedYears implements PublishedYears {

    private final ReferenceData referenceData;
    private final Clock clock;

    /** Read when asked: the year tables are read by the beans that use them, after this one is made. */
    @Override
    public SortedSet<Year> years() {
        var years = new TreeSet<Year>();
        referenceData.yearTables().values().forEach(table -> years.addAll(table.years()));
        return years;
    }

    @Override
    public Year current() {
        return Year.now(clock);
    }
}
