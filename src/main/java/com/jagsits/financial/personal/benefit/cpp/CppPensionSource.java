package com.jagsits.financial.personal.benefit.cpp;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * What a CPP retirement pension is worked out from, by "_type": a person's earnings (EARNINGS), or Service Canada's
 * estimate of it at 65 (ESTIMATE).
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = CppEarningsRecord.class, name = "EARNINGS"),
    @JsonSubTypes.Type(value = CppServiceCanadaEstimate.class, name = "ESTIMATE")
})
public sealed interface CppPensionSource permits CppEarningsRecord, CppServiceCanadaEstimate {

    @JsonIgnore
    Type getType();

    enum Type {
        EARNINGS,
        ESTIMATE
    }
}
