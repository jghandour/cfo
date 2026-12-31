package com.jagsits.financial.planning.common;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * Normalized, each is one of those but NONE (a rate of none): a run's market moves all but a RATE. WAGES grow as the
 * YMPE does.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = Growth.None.class, name = "NONE"),
    @JsonSubTypes.Type(value = Growth.Inflation.class, name = "INFLATION"),
    @JsonSubTypes.Type(value = Growth.Wages.class, name = "WAGES"),
    @JsonSubTypes.Type(value = Growth.Shelter.class, name = "SHELTER"),
    @JsonSubTypes.Type(value = Growth.OwnRate.class, name = "RATE")
})
public sealed interface Growth {

    static Growth none() {
        return None.builder().build();
    }

    static Growth inflation() {
        return Inflation.builder().build();
    }

    static Growth of(Rate rate) {
        return OwnRate.builder().rate(rate).build();
    }

    default Growth normalized() {
        return this;
    }

    Money grow(Money amount, Year year, Market market);

    /**
     * What something worth 1 on {@code from} is worth on {@code to}: each year's step compounded by the share of the
     * year it covers, as an account grows between dates (a property's value).
     */
    Factor between(LocalDate from, LocalDate to, Market market);

    /**
     * An index's growth between dates: each year's step (its rate, or the step to the next year on a path) compounded
     * by the share of that year.
     */
    static Factor along(InflationIndex index, LocalDate from, LocalDate to) {
        return Market.compounded(
                from,
                to,
                year -> index.findRate()
                        .orElseGet(() -> Rate.of(
                                index.between(year, year.plusYears(1)).value().subtract(BigDecimal.ONE))));
    }

    /**
     * Whether it grows with an index, prices or wages (a calculator that takes only that, or nothing, asks).
     */
    default boolean indexed() {
        return false;
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class None implements Growth {

        @Override
        public Growth normalized() {
            return Growth.of(Rate.ZERO);
        }

        @Override
        public Money grow(Money amount, Year year, Market market) {
            return amount;
        }

        @Override
        public Factor between(LocalDate from, LocalDate to, Market market) {
            return Factor.ONE;
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class Inflation implements Growth {

        @Override
        public boolean indexed() {
            return true;
        }

        @Override
        public Money grow(Money amount, Year year, Market market) {
            return amount.times(market.prices().at(year)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        @Override
        public Factor between(LocalDate from, LocalDate to, Market market) {
            return along(market.prices(), from, to);
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class Wages implements Growth {

        @Override
        public boolean indexed() {
            return true;
        }

        @Override
        public Money grow(Money amount, Year year, Market market) {
            return amount.times(market.wages().at(year)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        @Override
        public Factor between(LocalDate from, LocalDate to, Market market) {
            return along(market.wages(), from, to);
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class Shelter implements Growth {

        @Override
        public boolean indexed() {
            return true;
        }

        @Override
        public Money grow(Money amount, Year year, Market market) {
            return amount.times(market.shelter().at(year)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        @Override
        public Factor between(LocalDate from, LocalDate to, Market market) {
            return along(market.shelter(), from, to);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class OwnRate implements Growth {

        @NotNull
        @DecimalMin("-0.1")
        @DecimalMax("0.2")
        @Given
        Rate rate;

        @Override
        public Money grow(Money amount, Year year, Market market) {
            return rate.isZero()
                    ? amount
                    : amount.times(InflationIndex.of(market.prices().base(), rate)
                                    .at(year))
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        @Override
        public Factor between(LocalDate from, LocalDate to, Market market) {
            return along(InflationIndex.of(market.prices().base(), rate), from, to);
        }
    }
}
