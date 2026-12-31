package com.jagsits.financial.planning.investment;

import java.util.List;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class MostGainFirstTrading extends Trading {

    @Override
    public Type getType() {
        return Type.MOST_GAIN_FIRST;
    }

    @Override
    TradingRule rule(List<Investment> investments) {
        return new GainOrderRule(true, investments);
    }
}
