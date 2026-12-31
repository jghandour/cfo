package com.jagsits.financial.planning.flow;

import static java.util.Collections.emptyMap;
import static java.util.Collections.unmodifiableMap;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.planning.common.Totals;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import lombok.AccessLevel;
import lombok.Builder;

@Builder(toBuilder = true, access = AccessLevel.PRIVATE)
public record TaxableAmounts(@Planner Map<TaxCharacter, Money> byCharacter) {

    public static final TaxableAmounts NONE = of(new EnumMap<>(TaxCharacter.class));

    public TaxableAmounts {
        if (byCharacter.isEmpty()) {
            byCharacter = emptyMap();
        } else if (byCharacter.size() == 1) {
            var entry = byCharacter.entrySet().iterator().next();
            byCharacter = Map.of(entry.getKey(), entry.getValue());
        } else {
            var copy = new EnumMap<TaxCharacter, Money>(TaxCharacter.class);
            copy.putAll(byCharacter);
            byCharacter = unmodifiableMap(copy);
        }
    }

    private static TaxableAmounts of(Map<TaxCharacter, Money> fresh) {
        return TaxableAmounts.builder().byCharacter(fresh).build();
    }

    public static TaxableAmounts of(TaxCharacter character, Money amount) {
        return of(Map.of(character, amount));
    }

    public static TaxableAmounts of(Totals<TaxCharacter> totals) {
        var map = totals.asMap();
        return map.isEmpty() ? NONE : of(map);
    }

    public Money get(TaxCharacter character) {
        return byCharacter.getOrDefault(character, Money.ZERO);
    }

    /** Its capital gains and losses of every kind ({@link TaxCharacter#isCapitalGain}). */
    public Money capitalGains() {
        return sumOf(TaxCharacter::isCapitalGain);
    }

    /** Those a fund's slip reports ({@link TaxCharacter#isCapitalGainOnASlip}). */
    public Money capitalGainsOnSlips() {
        return sumOf(TaxCharacter::isCapitalGainOnASlip);
    }

    private Money sumOf(Predicate<TaxCharacter> which) {
        var total = Money.ZERO;
        for (var entry : byCharacter.entrySet()) {
            if (which.test(entry.getKey())) {
                total = total.plus(entry.getValue());
            }
        }
        return total;
    }

    public Money total() {
        return Money.sum(byCharacter.values());
    }

    @JsonIgnore
    public boolean isZero() {
        for (var amount : byCharacter.values()) {
            if (!amount.equals(Money.ZERO)) {
                return false;
            }
        }
        return true;
    }

    public TaxableAmounts plus(TaxCharacter character, Money amount) {
        if (amount.isZero() && byCharacter.containsKey(character)) {
            return this;
        }
        var sum = copy();
        sum.merge(character, amount, Money::plus);
        return of(sum);
    }

    public TaxableAmounts plus(TaxableAmounts other) {
        if (other.byCharacter.isEmpty()) {
            return this;
        }
        if (byCharacter.isEmpty()) {
            return other;
        }
        var sum = copy();
        other.byCharacter.forEach((character, amount) -> sum.merge(character, amount, Money::plus));
        return of(sum);
    }

    public TaxableAmounts minus(TaxableAmounts other) {
        if (other.byCharacter.isEmpty()) {
            return this;
        }
        var diff = copy();
        other.byCharacter.forEach((character, amount) -> diff.merge(character, amount.negate(), Money::plus));
        return of(diff);
    }

    public TaxableAmounts map(UnaryOperator<Money> f) {
        if (byCharacter.isEmpty()) {
            return this;
        }
        var mapped = new EnumMap<TaxCharacter, Money>(TaxCharacter.class);
        byCharacter.forEach((character, amount) -> mapped.put(character, f.apply(amount)));
        return of(mapped);
    }

    private EnumMap<TaxCharacter, Money> copy() {
        var copy = new EnumMap<TaxCharacter, Money>(TaxCharacter.class);
        copy.putAll(byCharacter);
        return copy;
    }
}
