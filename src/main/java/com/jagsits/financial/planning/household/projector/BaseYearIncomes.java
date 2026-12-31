package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvances;
import java.time.Month;
import java.time.Year;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * Each person's returns of the years that have run, as what a later year pays on them reads them: the one lookup of a
 * base year's income. A benefit year's base taxation year ({@link BenefitYear}) for the child benefits, the sales tax
 * credits, the GIS and the Allowance and the RESP's income-tested grants; the preceding year for the Canada workers
 * benefit's advances (ITA s. 122.72). A return is as filed at its year's end, then as each rework since assessed it,
 * read as known when the payment is made ({@link #asKnownBy}).
 *
 * <p>Pre-plan base years ({@code opening.yearBefore} and {@code opening.twoYearsBefore}) are seeded at start when
 * provided; where omitted, nothing is paid on a base year before the plan.
 */
@RequiredArgsConstructor
final class BaseYearIncomes {

    /** The year's s. 122.72(2) figure for the workers benefit's advances. */
    private final PersonalTaxRules taxRules;

    private final Map<Year, Map<PersonId, AssessedIncome>> filed = new HashMap<>();
    /** Year → each person's return as each rework assessed it, by the year at whose end the rework was known. */
    private final Map<Year, Map<PersonId, NavigableMap<Year, AssessedIncome>>> reassessed = new HashMap<>();
    /** The household's returns of each year that has run a supplement may read, as filed. */
    private final Map<Year, Map<PersonId, ReturnAmounts>> returns = new HashMap<>();

    void filed(Year year, PersonId id, AssessedIncome income) {
        filed.computeIfAbsent(year, _ -> new HashMap<>()).put(id, income);
    }

    void reassessed(Year year, Year knownBy, PersonId id, AssessedIncome income) {
        reassessed
                .computeIfAbsent(year, _ -> new HashMap<>())
                .computeIfAbsent(id, _ -> new TreeMap<>())
                .put(knownBy, income);
    }

    void keepReturns(Year year, Map<PersonId, ReturnAmounts> filedReturns) {
        returns.put(year, filedReturns);
    }

    /** The household's returns of the year as filed; none of a year no supplement may read, or before the plan. */
    Optional<Map<PersonId, ReturnAmounts>> findReturns(Year year) {
        return Optional.ofNullable(returns.get(year));
    }

    /**
     * The household's total adjusted income for {@code year} as filed (sum of each person's {@link
     * AssessedIncome#adjustedIncome}), or empty if that year has not run in the plan.
     */
    Optional<Money> familyAdjustedIncome(Year year) {
        var byPerson = filed.get(year);
        if (byPerson == null || byPerson.isEmpty()) {
            return Optional.empty();
        }
        Money total = Money.ZERO;
        for (var income : byPerson.values()) {
            total = total.plus(income.adjustedIncome());
        }
        return Optional.of(total);
    }

    /** The returns as known at the end of {@code knownBy}: as filed, or as the latest rework known by then left them. */
    AsKnown asKnownBy(Year knownBy) {
        return new AsKnown() {
            @Override
            public Optional<AssessedIncome> calendarYear(PersonId id, Year year) {
                return find(id, year, knownBy);
            }

            @Override
            public Optional<GisRequest.BaseYearReturn> gisCalendarYear(PersonId id, Year year) {
                return findGis(id, year, knownBy);
            }
        };
    }

    /**
     * The advance payments on account of the year's tax (ITA s. 122.72), from the preceding year's benefit: the July
     * and October advances as it was known at that year's end, January's as known at the year's own; none where no
     * return holds it (the year before the plan).
     *
     * @param diesBeforeJuly they die in the year before July 1, or died before it
     */
    WorkersBenefitAdvances workersBenefitAdvances(PersonId id, Year year, boolean diesBeforeJuly) {
        Year preceding = year.minusYears(1);
        var asFirstPaid = find(id, preceding, preceding);
        var asRedetermined = find(id, preceding, year);
        var advances = WorkersBenefitAdvances.of(
                year,
                asFirstPaid.map(AssessedIncome::workersBenefitBasic).orElse(Money.ZERO),
                asFirstPaid
                        .map(AssessedIncome::workersBenefitDisabilitySupplement)
                        .orElse(Money.ZERO),
                diesBeforeJuly,
                taxRules.workersBenefitAdvanceSinglePaymentBelow(year));
        return advances.redeterminedFrom(
                year.plusYears(1).atMonth(Month.JANUARY),
                asRedetermined.map(AssessedIncome::workersBenefitBasic).orElse(Money.ZERO),
                asRedetermined
                        .map(AssessedIncome::workersBenefitDisabilitySupplement)
                        .orElse(Money.ZERO),
                diesBeforeJuly);
    }

    private Optional<AssessedIncome> find(PersonId id, Year year, Year knownBy) {
        var reworks = reassessed.getOrDefault(year, Map.of()).get(id);
        var reworked = reworks == null ? null : reworks.floorEntry(knownBy);
        return reworked != null ? Optional.of(reworked.getValue()) : findFiled(id, year);
    }

    private Optional<AssessedIncome> findFiled(PersonId id, Year year) {
        return Optional.ofNullable(filed.getOrDefault(year, Map.of()).get(id));
    }

    /** As the GIS reads the return: a rework that worked none out leaves the one filed. */
    private Optional<GisRequest.BaseYearReturn> findGis(PersonId id, Year year, Year knownBy) {
        return find(id, year, knownBy)
                .map(AssessedIncome::gisIncome)
                .or(() -> findFiled(id, year).map(AssessedIncome::gisIncome));
    }

    /** The returns as known when what is paid on them is paid: a person's of a year, none where the books hold none. */
    interface AsKnown {

        Optional<AssessedIncome> calendarYear(PersonId id, Year year);

        /** The year's return as the GIS reads it (OAS Act s. 2 "income"). */
        Optional<GisRequest.BaseYearReturn> gisCalendarYear(PersonId id, Year year);

        /** ITA s. 122.5(1), 122.6 "base taxation year". */
        default Optional<AssessedIncome> baseTaxationYear(PersonId id, BenefitYear benefitYear) {
            return calendarYear(id, benefitYear.baseYear());
        }

        /** OAS Act s. 2 "base calendar year". */
        default Optional<GisRequest.BaseYearReturn> gisBaseCalendarYear(PersonId id, BenefitYear paymentPeriod) {
            return gisCalendarYear(id, paymentPeriod.baseYear());
        }

        /**
         * These returns with {@code baseYear}'s as each person's was assessed {@code before} a rework: what its
         * benefits were paid on. The GIS keeps the requests it paid on (GisAdjustments), so reads its own as known.
         */
        default AsKnown asPaidOn(Year baseYear, Map<PersonId, AssessedIncome> before) {
            var asKnown = this;
            return new AsKnown() {
                @Override
                public Optional<AssessedIncome> calendarYear(PersonId id, Year year) {
                    var paidOn = year.equals(baseYear) ? before.get(id) : null;
                    return paidOn != null ? Optional.of(paidOn) : asKnown.calendarYear(id, year);
                }

                @Override
                public Optional<GisRequest.BaseYearReturn> gisCalendarYear(PersonId id, Year year) {
                    return asKnown.gisCalendarYear(id, year);
                }
            };
        }
    }

    Snapshot snapshot() {
        return new Snapshot(copyFiled(filed), copyReassessed(reassessed), new HashMap<>(returns));
    }

    void restore(Snapshot snapshot) {
        filed.clear();
        filed.putAll(copyFiled(snapshot.filed));
        reassessed.clear();
        reassessed.putAll(copyReassessed(snapshot.reassessed));
        returns.clear();
        returns.putAll(snapshot.returns);
    }

    private static Map<Year, Map<PersonId, AssessedIncome>> copyFiled(Map<Year, Map<PersonId, AssessedIncome>> source) {
        var copy = new HashMap<Year, Map<PersonId, AssessedIncome>>(source.size());
        source.forEach((year, byPerson) -> copy.put(year, new HashMap<>(byPerson)));
        return copy;
    }

    private static Map<Year, Map<PersonId, NavigableMap<Year, AssessedIncome>>> copyReassessed(
            Map<Year, Map<PersonId, NavigableMap<Year, AssessedIncome>>> source) {
        var copy = new HashMap<Year, Map<PersonId, NavigableMap<Year, AssessedIncome>>>(source.size());
        source.forEach((year, byPerson) -> {
            var inner = new HashMap<PersonId, NavigableMap<Year, AssessedIncome>>(byPerson.size());
            byPerson.forEach((id, byKnown) -> inner.put(id, new TreeMap<>(byKnown)));
            copy.put(year, inner);
        });
        return copy;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final Map<Year, Map<PersonId, AssessedIncome>> filed;
        private final Map<Year, Map<PersonId, NavigableMap<Year, AssessedIncome>>> reassessed;
        private final Map<Year, Map<PersonId, ReturnAmounts>> returns;
    }
}
