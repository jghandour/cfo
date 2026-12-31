package com.jagsits.financial.planning.flow;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.function.Predicate;

public interface MoneyFlow {

    /** Written out rather than as a comparing chain, whose key extractors cost more than the comparison. */
    @SuppressWarnings("ComparatorCombinators") // the chain is what this replaces, for speed
    Comparator<MoneyFlow> ON_THE_DAY = (a, b) -> {
        int byDate = a.date().compareTo(b.date());
        return byDate != 0 ? byDate : a.stage().compareTo(b.stage());
    };

    /** A year's run holds only its own days (docs/model/projection.md, Flows): refuses a flow dated outside it. */
    static void requireInRun(Collection<? extends MoneyFlow> flows, Predicate<LocalDate> inRun) {
        if (flows instanceof java.util.List<? extends MoneyFlow> list) {
            for (int i = 0; i < list.size(); i++) {
                var flow = list.get(i);
                if (!inRun.test(flow.date())) {
                    throw new IllegalStateException("A year's run holds only its own days: " + flow);
                }
            }
            return;
        }
        for (var flow : flows) {
            if (!inRun.test(flow.date())) {
                throw new IllegalStateException("A year's run holds only its own days: " + flow);
            }
        }
    }

    LocalDate date();

    Money amount();

    @JsonProperty
    FlowOrigin origin();

    @JsonProperty
    TaxCharacter character();

    DayStage stage();

    /** None for an amount the plan gives. */
    @JsonIgnore
    default TablesUsed tables() {
        return TablesUsed.NONE;
    }

    /** Nothing for other kinds, nor for the household's share it pays for a corporation, which counts it as its own. */
    default void tally(Spending spending) {}
}
