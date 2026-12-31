package com.jagsits.financial.hst;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class OntarioHst implements ProvincialHst {

    private final Undated<HstTables> tables;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public String name() {
        return "HST";
    }

    @Override
    public TablesUsed tablesUsed() {
        return tables.used();
    }

    @Override
    public HstTables tables() {
        return tables.file();
    }
}
