package com.jagsits.financial.app.guide;

import java.math.BigDecimal;
import java.time.Year;
import java.util.Set;

/** The reference data's figures the guide shows. */
public interface ReferenceFigures {

    /**
     * The number at {@code path} in a file under reference/ ({@code {year}} in its name the latest year's): dotted
     * names, {@code [i]} for a list's element.
     */
    BigDecimal value(String file, String path);

    /**
     * The same figure in a year: of a file with {@code {year}} in its name, that year's, or the latest earlier one the
     * file has (as the calculators' years do); a file without it is the same every year.
     *
     * @throws com.jagsits.financial.common.validation.InvalidRequestException when the year is before the file's first
     */
    BigDecimal value(String file, String path, Year year);

    /** The years a file with {@code {year}} in its name has; none for a file without it. */
    Set<Year> years(String file);
}
