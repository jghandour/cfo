package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** JSON also gives their total, which a request repeating a response's may hold and reading ignores. */
@JsonIgnoreProperties(value = "total", allowGetters = true)
@Builder(toBuilder = true)
public record Dividends(
        @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend") @PositiveOrZero
        Money capital,

        @FormLine(
                form = Form.T5,
                line = "24",
                name = "Actual amount of eligible dividends",
                precision = Precision.CENTS)
        @PositiveOrZero
        Money eligible,

        @FormLine(
                form = Form.T5,
                line = "10",
                name = "Actual amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        @PositiveOrZero
        Money nonEligible)
        implements Deflatable<Dividends> {

    public static final Dividends NONE = Dividends.builder()
            .capital(Money.ZERO)
            .eligible(Money.ZERO)
            .nonEligible(Money.ZERO)
            .build();

    public Dividends {
        requireNonNull(capital);
        requireNonNull(eligible);
        requireNonNull(nonEligible);
    }

    @JsonCreator
    static Dividends of(
            @JsonProperty("capital") @Nullable Money capital,
            @JsonProperty("eligible") @Nullable Money eligible,
            @JsonProperty("nonEligible") @Nullable Money nonEligible) {
        return Dividends.builder()
                .capital(requireNonNullElse(capital, Money.ZERO))
                .eligible(requireNonNullElse(eligible, Money.ZERO))
                .nonEligible(requireNonNullElse(nonEligible, Money.ZERO))
                .build();
    }

    public static Dividends of(DividendType type, Money amount) {
        return switch (type) {
            case CAPITAL -> NONE.toBuilder().capital(amount).build();
            case ELIGIBLE -> NONE.toBuilder().eligible(amount).build();
            case NON_ELIGIBLE -> NONE.toBuilder().nonEligible(amount).build();
        };
    }

    /** The dividends of {@code type}. */
    public Money amountOf(DividendType type) {
        return switch (type) {
            case CAPITAL -> capital;
            case ELIGIBLE -> eligible;
            case NON_ELIGIBLE -> nonEligible;
        };
    }

    @Planner
    @JsonProperty
    public Money total() {
        return capital.plus(eligible).plus(nonEligible);
    }

    public Money taxable() {
        return eligible.plus(nonEligible);
    }

    public Dividends plus(Dividends other) {
        return Dividends.builder()
                .capital(capital.plus(other.capital))
                .eligible(eligible.plus(other.eligible))
                .nonEligible(nonEligible.plus(other.nonEligible))
                .build();
    }

    public Dividends minus(Dividends other) {
        return Dividends.builder()
                .capital(capital.minus(other.capital))
                .eligible(eligible.minus(other.eligible))
                .nonEligible(nonEligible.minus(other.nonEligible))
                .build();
    }

    /**
     * {@code part} of these, no more than their total: each kind its share of it, at the cent by the largest remainder
     * (docs/model/conventions.md), the parts adding up to it.
     */
    public Dividends part(Money part) {
        if (!total().isPositive() || part.isZero()) {
            return NONE;
        }
        var kinds = new LinkedHashMap<DividendType, WorkingMoney>();
        kinds.put(DividendType.CAPITAL, capital.toWorking());
        kinds.put(DividendType.ELIGIBLE, eligible.toWorking());
        kinds.put(DividendType.NON_ELIGIBLE, nonEligible.toWorking());
        var shared = part.min(total()).sharedAmongByFigures(kinds);
        return Dividends.builder()
                .capital(Maps.getRequired(shared, DividendType.CAPITAL))
                .eligible(Maps.getRequired(shared, DividendType.ELIGIBLE))
                .nonEligible(Maps.getRequired(shared, DividendType.NON_ELIGIBLE))
                .build();
    }

    public Dividends times(Rate share) {
        return Dividends.builder()
                .capital(capital.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .eligible(eligible.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .nonEligible(nonEligible.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }

    @Override
    public Dividends deflate(Factor inflationFactor) {
        return Dividends.builder()
                .capital(capital.deflate(inflationFactor))
                .eligible(eligible.deflate(inflationFactor))
                .nonEligible(nonEligible.deflate(inflationFactor))
                .build();
    }
}
