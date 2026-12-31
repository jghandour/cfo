package com.jagsits.financial.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Used by the API (through Spring's mapper), reference data and tests. Unknown fields are rejected; a written
 * {@code null} is a field left out (a builder's preset default stands; {@code @JsonSetter(nulls = AS_IS)} keeps one);
 * nulls, empty collections, maps and strings aren't written, nor map entries holding one; every amount ({@code Money},
 * {@code Rate}, {@code Factor}) is, a zero too. Properties are written in
 * alphabetical order, a record's too, so a class turning into a record leaves the JSON byte for byte the same.
 */
public final class Json {

    private static final JsonMapper MAPPER = configure(JsonMapper.builder()).build();

    private Json() {}

    public static JsonMapper.Builder configure(JsonMapper.Builder builder) {
        return builder.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
                .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                .disable(MapperFeature.SORT_CREATOR_PROPERTIES_FIRST)
                .changeDefaultNullHandling(nulls -> JsonSetter.Value.forValueNulls(Nulls.SKIP))
                .changeDefaultPropertyInclusion(inclusion -> inclusion
                        .withValueInclusion(JsonInclude.Include.NON_EMPTY)
                        .withContentInclusion(JsonInclude.Include.NON_EMPTY));
    }

    public static JsonMapper mapper() {
        return MAPPER;
    }
}
