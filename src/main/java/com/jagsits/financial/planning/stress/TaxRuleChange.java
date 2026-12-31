package com.jagsits.financial.planning.stress;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.LawChanges;
import java.time.Year;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({@JsonSubTypes.Type(value = CapitalGainsInclusionChange.class, name = "CAPITAL_GAINS_INCLUSION")})
public sealed interface TaxRuleChange permits CapitalGainsInclusionChange {

    void addTo(LawChanges.LawChangesBuilder law, Year startYear);
}
