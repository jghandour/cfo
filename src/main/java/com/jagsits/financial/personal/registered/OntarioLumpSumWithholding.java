package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.util.List;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * Ontario's part of the withholding on a lump sum (reference/registered/withholding/on.json): O. Reg. 138/17 s. 2
 * takes it from CRA's RC4157, whose rates are the federal and Ontario parts together.
 */
@RequiredArgsConstructor
final class OntarioLumpSumWithholding implements ProvincialLumpSumWithholding {

    private final WithholdingTiers tiers;
    private final TablesUsed tables;

    static OntarioLumpSumWithholding of(Undated<Reference> read) {
        return new OntarioLumpSumWithholding(read.file().getWithdrawalWithholding(), read.used());
    }

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public Rate rate(Money amount) {
        return tiers.rate(amount);
    }

    @Override
    public List<Money> tierLimits() {
        return tiers.limits();
    }

    @Override
    public TablesUsed tablesUsed() {
        return tables;
    }

    @Value
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Reference implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        WithholdingTiers withdrawalWithholding;
    }
}
