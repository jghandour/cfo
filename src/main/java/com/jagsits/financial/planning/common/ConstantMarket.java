package com.jagsits.financial.planning.common;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import java.time.LocalDate;
import lombok.Builder;

@Builder(toBuilder = true)
record ConstantMarket(InflationIndex prices, InflationIndex wages, InflationIndex shelter, InflationIndex indexation)
        implements Market {

    ConstantMarket {
        requireNonNull(prices);
        requireNonNull(wages);
        requireNonNull(shelter);
        requireNonNull(indexation);
    }

    @Override
    public Factor growth(Rate expected, LocalDate from, LocalDate to) {
        return Market.compoundedAt(expected, from, to);
    }

    @Override
    public WorkingMoney yieldBase(Money value, Rate expected, LocalDate from, LocalDate to) {
        return Market.yieldBaseAt(value, expected, from, to);
    }
}
