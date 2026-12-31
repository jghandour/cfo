package com.jagsits.financial.common.reference;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Province;
import java.time.Year;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;

/** Where what a year reads depends on the province's strategy. The provinces are fixed, so a lookup builds no key. */
public final class TablesByProvince {

    private final Map<Province, TablesByYear> byProvince = new EnumMap<>(Province.class);

    public TablesByProvince() {
        for (var province : Province.values()) {
            byProvince.put(province, new TablesByYear());
        }
    }

    public TablesUsed get(Province province, Year year, Function<Year, TablesUsed> tables) {
        return getRequired(byProvince, province).get(year, tables);
    }
}
