package com.jagsits.financial.common.reference;

import java.time.Year;
import java.util.List;
import java.util.function.Function;
import lombok.Builder;

/**
 * A request that names the years a calculator reads its tables for, for {@link FromFirstStoredYear} to check each
 * against the first year the calculator has a table for.
 */
public interface YearsRead {

    /** Each year the request makes the calculator read a table for; empty for one not yet filled in. */
    List<YearRead> yearsRead();

    /**
     * A year a request makes the calculator read, and where the request gives it.
     *
     * @param year  the year whose table it reads
     * @param path  where the request gives it: a field's name, then a name or a list's index (an Integer) for each
     *              step down
     * @param shown what the message names as the earliest the field may be, from the first year stored: the year
     *              itself, or what the field is in (a month, a birth date)
     */
    @Builder(toBuilder = true)
    record YearRead(Year year, List<Object> path, Function<Year, Object> shown) {

        public YearRead {
            path = List.copyOf(path);
        }

        public static YearRead of(Year year, Object... path) {
            return YearRead.builder()
                    .year(year)
                    .path(List.of(path))
                    .shown(first -> first)
                    .build();
        }

        public YearRead showing(Function<Year, Object> shown) {
            return toBuilder().shown(shown).build();
        }
    }
}
