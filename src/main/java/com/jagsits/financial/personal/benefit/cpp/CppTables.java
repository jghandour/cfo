package com.jagsits.financial.personal.benefit.cpp;

import static java.util.Collections.unmodifiableNavigableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.*;
import com.jagsits.financial.payroll.ContributionTables;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * reference/cpp/ympe-history.json and the rules in reference/cpp/retirement-pension.json. A year after the
 * history takes its YMPE and YAMPE from the contribution tables (cpp/<year>.json, indexed and rounded as s. 18 and
 * 18.1 say), so pensions and contributions use one YMPE.
 */
@Builder(toBuilder = true)
record CppTables(
        NavigableMap<Year, Money> ympe,
        NavigableMap<Year, Money> yampe,
        IndexedByYear<ContributionTables.Cpp> contributions,
        int standardAge,
        int latestAge,
        int familyAllowanceChildAge,
        NavigableMap<Year, CppPensionTables.StartAdjustment> startAdjustments,
        CppPensionTables.Calculation calculation,
        CppPensionTables.PostRetirementBenefit postRetirementBenefit,
        CppPensionTables.DeathBenefit deathBenefit,
        CppPensionTables.Disability disability,
        CppPensionTables.Child child,
        CppPensionTables.Survivor survivor,
        CppPensionTables.Assignment assignment,
        TablesUsed pensionTables,
        TablesUsed historyTables) {

    CppTables {
        ympe = unmodifiableNavigableMap(new TreeMap<>(ympe));
        yampe = unmodifiableNavigableMap(new TreeMap<>(yampe));
        requireNonNull(contributions);
        startAdjustments = unmodifiableNavigableMap(new TreeMap<>(startAdjustments));
        requireNonNull(calculation);
        requireNonNull(postRetirementBenefit);
        requireNonNull(deathBenefit);
        requireNonNull(disability);
        requireNonNull(child);
        requireNonNull(survivor);
        requireNonNull(assignment);
        requireNonNull(pensionTables);
        requireNonNull(historyTables);
    }

    /**
     * The history and the contribution tables must agree on every year both publish, or the app won't start.
     */
    static CppTables of(
            Undated<History> historyFile,
            Undated<CppPensionTables> pensionFile,
            IndexedByYear<ContributionTables.Cpp> contributions) {
        var history = historyFile.file();
        var pension = pensionFile.file();
        contributions.published().years().forEach(year -> {
            var published = contributions.published().forYear(year);
            if (!published.getYmpe().equals(history.getYmpe().get(year))
                    || !published.getYampe().equals(history.getYampe().get(year))) {
                throw new IllegalStateException(
                        "cpp/ympe-history.json and cpp/" + year + ".json disagree on the YMPE or YAMPE");
            }
        });
        return CppTables.builder()
                .ympe(new TreeMap<>(history.getYmpe()))
                .yampe(new TreeMap<>(history.getYampe()))
                .contributions(contributions)
                .standardAge(pension.getStandardAge())
                .latestAge(pension.getLatestAge())
                .familyAllowanceChildAge(pension.getFamilyAllowanceChildAge())
                .startAdjustments(pension.getStartAdjustments())
                .calculation(pension.getCalculation())
                .postRetirementBenefit(pension.getPostRetirementBenefit())
                .deathBenefit(pension.getDeathBenefit())
                .disability(pension.getDisability())
                .child(pension.getChild())
                .survivor(pension.getSurvivor())
                .assignment(pension.getAssignment())
                .pensionTables(pensionFile.used())
                .historyTables(historyFile.used())
                .build();
    }

    Money ympe(Year year, InflationIndex growth) {
        return year.isAfter(ympe.lastKey())
                ? contributions.forYear(year, growth).getYmpe()
                : published(ympe, year);
    }

    /** s. 42(1). */
    int mpeaYears(Year year, LocalDate birth) {
        var years = calculation.getMpeaYears();
        return Year.from(birth).isBefore(calculation.getMpeaFewestYearsBornBefore())
                ? years.firstEntry().getValue()
                : published(years, year);
    }

    CppPensionTables.StartAdjustment startAdjustment(YearMonth payable) {
        return published(startAdjustments, Year.from(payable));
    }

    /** s. 56(4), (4.1). */
    int disabilityMinimumMonths(Year deemed) {
        return published(disability.getMinimumMonthsAfterDropout(), deemed);
    }

    /** s. 48(4)(a)(i). */
    Rate generalDropoutRate(YearMonth payable) {
        return published(calculation.getGeneralDropoutRates(), Year.from(payable));
    }

    /** s. 20. */
    Money basicExemption(Year year, InflationIndex growth) {
        return year.isBefore(calculation.getBasicExemptionFixedFrom())
                ? ympe(year, growth)
                        .times(published(calculation.getBasicExemptionYmpeRates(), year))
                        .toMoney(calculation.getBasicExemptionRoundTo(), RoundingMode.FLOOR)
                : calculation.getBasicExemption();
    }

    /**
     * s. 20(1)'s amount, "calculated without regard to subsection 20(2)" (s. 44(2)(a), (4)): the share of the YMPE to
     * the multiple below, in every year.
     */
    Money basicExemptionWithoutLimit(Year year, InflationIndex growth) {
        return ympe(year, growth)
                .times(published(calculation.getBasicExemptionYmpeRates(), year))
                .toMoney(calculation.getBasicExemptionRoundTo(), RoundingMode.FLOOR);
    }

    /** Earliest year published in the payroll contribution tables (for s. 10 self-employed rate lookups). */
    Year firstContributionYear() {
        return java.util.Collections.min(contributions.published().years());
    }

    /**
     * The published YAMPE from 2024, the contribution tables' after; null before it existed.
     */
    @Nullable
    Money yampe(Year year, InflationIndex growth) {
        if (year.isBefore(yampe.firstKey())) {
            return null;
        }
        return year.isAfter(yampe.lastKey())
                ? contributions.forYear(year, growth).getYampe()
                : published(yampe, year);
    }

    TablesUsed used(Year from, Year to) {
        return Stream.iterate(from, y -> !y.isAfter(to), y -> y.plusYears(1))
                .filter(y -> y.isAfter(ympe.lastKey()) || (!y.isBefore(yampe.firstKey()) && y.isAfter(yampe.lastKey())))
                .map(contributions::used)
                .collect(TablesUsed.summing())
                .plus(pensionTables)
                .plus(from.isAfter(ympe.lastKey()) ? TablesUsed.NONE : historyTables);
    }

    /**
     * A year before the first published uses the first.
     */
    private static <V> V published(NavigableMap<Year, V> values, Year year) {
        var known = values.floorEntry(year);
        return known == null ? values.firstEntry().getValue() : known.getValue();
    }

    @Value
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class History implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Map<Year, Money> ympe;
        Map<Year, Money> yampe;
    }
}
