package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Money;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
public interface ProvincialPartI extends Deflatable<ProvincialPartI> {

    @JsonProperty
    Money businessLimit();

    @JsonProperty
    Money smallBusinessIncome();

    @JsonProperty
    Money basicTax();

    @JsonProperty
    Money smallBusinessDeduction();

    @JsonProperty
    Money nonBusinessForeignTaxCredit();

    @JsonProperty
    Money total();
}
