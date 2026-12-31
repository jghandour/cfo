package com.jagsits.financial.common.reference;

import java.util.Map;

public interface ReferenceData {

    <T extends ReferenceFile> Undated<T> read(ReferenceTable table, String path, Class<T> type);

    /**
     * Every published year of a file whose path has a {year} part, e.g. "tax/personal/{year}/federal.json" or
     * "oas/{year}.json", which is the table named. At least one year must exist.
     */
    <T extends ReferenceFile> ByYear<T> byYear(ReferenceTable table, String pattern, Class<T> type);

    Map<ReferenceTable, ByYear<? extends ReferenceFile>> yearTables();

    Map<String, ReferenceFile> undatedFiles();
}
