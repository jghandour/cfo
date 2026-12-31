package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.TaxpayerIncome;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import java.time.Year;
import java.util.HashMap;
import java.util.Map;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * Each of a couple separating in a year, what the year's returns read of their time married and not separated (ITA s.
 * 118(1)(a) C.1): their income, their RRSP premiums and their OAS pension of it.
 */
final class SeparationIncomes {

    private final Map<Year, Map<PersonId, Money>> incomeWhileMarried = new HashMap<>();
    /**
     * Each one's RRSP premiums paid while married and before the separation (as their contributions available to
     * deduct), the year's deduction taken from the period's income up to them (the owner, 2026-10-30).
     */
    private final Map<Year, Map<PersonId, Money>> premiumsWhileMarried = new HashMap<>();

    private final Map<Year, Map<PersonId, Money>> oasWhileMarried = new HashMap<>();
    /** Year → the three above as one value for each who has an income while married: what the returns are given. */
    private final Map<Year, Map<PersonId, TaxpayerIncome.SeparationIncome>> whileMarried = new HashMap<>();

    /** What was booked up to a day in the year (the separation or the union's start). */
    @Builder(toBuilder = true)
    record BookedToDay(
            @SharedMutable("transient read-once parameter record")
            Map<PersonId, Money> adjusted,

            @SharedMutable("transient read-once parameter record")
            Map<PersonId, ReturnAmounts> amounts,

            @SharedMutable("transient read-once parameter record")
            Map<PersonId, Money> premiums) {

        BookedToDay {
            requireNonNull(adjusted);
            requireNonNull(amounts);
            requireNonNull(premiums);
        }
    }

    /**
     * Each one's income while married is their net income as if nothing were deductible under s. 20(1)(ww) (s.
     * 118(4)(a.2), as the spouse amount reads a couple's), worked out on what was booked to the separation, less the
     * same to the union's day in the year it began: a period's income is the year's to its end less the year's to its
     * start. The year's split income isn't taken out (it's added back), nor rights or things (a death's). The RRSP
     * deduction, which s. 146(5) takes from the year's income with no date, is the period's for the premiums paid in it
     * (those available to deduct at the separation less those at the union's day), up to the year's (the owner,
     * 2026-10-30).
     *
     * @param toSeparation what was booked to the separation
     * @param toUnion      the same to the union's day
     */
    void separated(Year year, BookedToDay toSeparation, BookedToDay toUnion) {
        var income = incomeWhileMarried.computeIfAbsent(year, _ -> new HashMap<>());
        toSeparation
                .adjusted()
                .forEach((personId, adjusted) -> income.put(
                        personId,
                        adjusted.minus(toUnion.adjusted().getOrDefault(personId, Money.ZERO))
                                .atLeastZero()));
        var oas = oasWhileMarried.computeIfAbsent(year, _ -> new HashMap<>());
        toSeparation
                .amounts()
                .forEach((personId, amounts) -> oas.put(
                        personId,
                        amounts.lines()
                                .oasPension()
                                .minus(toUnion.amounts()
                                        .getOrDefault(personId, ReturnAmounts.NONE)
                                        .lines()
                                        .oasPension())
                                .atLeastZero()));
        var premiums = premiumsWhileMarried.computeIfAbsent(year, _ -> new HashMap<>());
        toSeparation
                .premiums()
                .forEach((personId, paid) -> premiums.put(
                        personId,
                        paid.minus(toUnion.premiums().getOrDefault(personId, Money.ZERO))
                                .atLeastZero()));
        var separation = new HashMap<PersonId, TaxpayerIncome.SeparationIncome>();
        income.forEach((personId, married) -> separation.put(
                personId,
                TaxpayerIncome.SeparationIncome.builder()
                        .income(married)
                        .rrspPremiumsWhileMarried(premiums.getOrDefault(personId, Money.ZERO))
                        .oasPensionWhileMarried(oas.getOrDefault(personId, Money.ZERO))
                        .build()));
        whileMarried.put(year, Map.copyOf(separation));
    }

    /** Each one who separated in the year; empty where no one did. */
    Map<PersonId, TaxpayerIncome.SeparationIncome> in(Year year) {
        return whileMarried.getOrDefault(year, Map.of());
    }

    Snapshot snapshot() {
        return new Snapshot(
                copyByYear(incomeWhileMarried),
                copyByYear(premiumsWhileMarried),
                copyByYear(oasWhileMarried),
                new HashMap<>(whileMarried));
    }

    void restore(Snapshot snapshot) {
        incomeWhileMarried.clear();
        incomeWhileMarried.putAll(copyByYear(snapshot.incomeWhileMarried));
        premiumsWhileMarried.clear();
        premiumsWhileMarried.putAll(copyByYear(snapshot.premiumsWhileMarried));
        oasWhileMarried.clear();
        oasWhileMarried.putAll(copyByYear(snapshot.oasWhileMarried));
        whileMarried.clear();
        whileMarried.putAll(snapshot.whileMarried);
    }

    private static Map<Year, Map<PersonId, Money>> copyByYear(Map<Year, Map<PersonId, Money>> source) {
        var copy = new HashMap<Year, Map<PersonId, Money>>(source.size());
        source.forEach((y, inner) -> copy.put(y, new HashMap<>(inner)));
        return copy;
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final Map<Year, Map<PersonId, Money>> incomeWhileMarried;
        private final Map<Year, Map<PersonId, Money>> premiumsWhileMarried;
        private final Map<Year, Map<PersonId, Money>> oasWhileMarried;
        private final Map<Year, Map<PersonId, TaxpayerIncome.SeparationIncome>> whileMarried;
    }
}
