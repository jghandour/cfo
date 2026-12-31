package com.jagsits.financial.planning.investment;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.util.List;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

/** Least gain first is the least tax per dollar raised; most first builds a corporation's capital dividend account. */
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = ByValueTrading.class, name = "BY_VALUE"),
    @JsonSubTypes.Type(value = LeastGainFirstTrading.class, name = "LEAST_GAIN_FIRST"),
    @JsonSubTypes.Type(value = MostGainFirstTrading.class, name = "MOST_GAIN_FIRST"),
    @JsonSubTypes.Type(value = TargetWeightsTrading.class, name = "TARGET_WEIGHTS")
})
public abstract sealed class Trading
        permits ByValueTrading, LeastGainFirstTrading, MostGainFirstTrading, TargetWeightsTrading {

    public enum Type {
        BY_VALUE,
        LEAST_GAIN_FIRST,
        MOST_GAIN_FIRST,
        TARGET_WEIGHTS
    }

    @JsonIgnore
    public abstract Type getType();

    abstract TradingRule rule(List<Investment> investments);

    public abstract TradingBuilder<?, ?> toBuilder();
}
