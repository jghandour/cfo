package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNullElse;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.StatusOnJuly1977;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultOasRules implements OasRules {

    private final ByYear<OasTables> tables;
    private final OasPensionSteps steps;
    private final QuarterlyGis quarterlyGis;
    private final OasAgreements agreements;

    @Override
    public int earliestAge(Year year) {
        return tables.forYear(year).getEarliestAge();
    }

    @Override
    public int latestAge(Year year) {
        return tables.forYear(year).getLatestAge();
    }

    @Override
    public YearMonth firstPaymentAt(LocalDate birthDate, int age) {
        return OasPensionSteps.firstPaymentAt(birthDate, age);
    }

    @Override
    public int fullResidencyYears(Year year) {
        return tables.forYear(year).getFullResidencyYears();
    }

    @Override
    public boolean allowanceAge(LocalDate birthDate, YearMonth month) {
        return !month.isBefore(allowanceFrom(birthDate))
                && !month.isAfter(YearMonth.from(birthDate.plusYears(earliestAge(Year.from(month)))));
    }

    @Override
    public YearMonth allowanceFrom(LocalDate birthDate) {
        return YearMonth.from(
                        birthDate.plusYears(tables.forYear(referenceYear()).getAllowanceAge()))
                .plusMonths(1);
    }

    @Override
    public boolean qualifies(Year year, int residencyYears) {
        return residencyYears >= tables.forYear(year).getMinimumResidencyYears();
    }

    @Override
    public boolean qualifiesAbroad(Year year, int residencyYears) {
        return residencyYears >= tables.forYear(year).getMinimumResidencyYearsAbroad();
    }

    @Override
    public Money fullPensionFrom75(YearMonth month, InflationIndex inflation) {
        return steps.fullPensionFrom75(month, inflation);
    }

    @Override
    public GisThresholds gisThresholds(Year year, InflationIndex inflation) {
        var gis = quarterlyGis.forMonth(year.atMonth(12), inflation).getGis();
        return GisThresholds.builder()
                .single(gis.getSingle().getIncomeThreshold())
                .spouseReceivesOas(gis.getSpouseReceivesOas().getIncomeThreshold())
                .spouseWithoutOas(gis.getSpouseWithoutOas().getIncomeThreshold())
                .build();
    }

    @Override
    public List<Agreement> agreements() {
        // Each country once, from its first version's day.
        var first = new LinkedHashMap<String, OasAgreements.Agreement>();
        agreements.getAgreements().forEach(a -> first.putIfAbsent(a.getCountry(), a));
        return first.values().stream()
                .map(a -> Agreement.builder()
                        .country(a.getCountry())
                        .name(a.getName())
                        .inForce(a.getInForce())
                        .build())
                .toList();
    }

    @Override
    public @Nullable String periodAbroadFromProblem(
            @Nullable LocalDate birthDate, PeriodAbroad period, @Nullable PeriodAbroad previous) {
        if (birthDate != null && !period.getFrom().isAfter(birthDate)) {
            return "must be after the birth date";
        }
        if (previous != null && period.getFrom().isBefore(previous.until())) {
            return previous.findTo().isPresent()
                    ? "must not be before the previous period's end"
                    : "must not follow a period with no end";
        }
        return null;
    }

    @Override
    public @Nullable String periodAbroadToProblem(@Nullable LocalDate birthDate, PeriodAbroad period) {
        return period.findTo().filter(to -> !to.isAfter(period.getFrom())).isPresent() ? "must be after from" : null;
    }

    @Override
    public @Nullable String residenceBefore1952Problem(
            @Nullable LocalDate birthDate,
            @Nullable Integer residencyYears,
            int residencyMonths,
            int monthsBefore1952) {
        if (monthsBefore1952 <= 0) {
            return null;
        }
        int given = requireNonNullElse(residencyYears, fullResidencyYears(referenceYear())) * 12 + residencyMonths;
        if (monthsBefore1952 > given) {
            return "must not be more than the residence given";
        }
        if (birthDate == null) {
            return null;
        }
        LocalDate at18 = birthDate.plusYears(tables.forYear(referenceYear()).getAdultAge());
        long possible = agreements.getAgreements().stream()
                .map(OasAgreements.Agreement::getResidenceFrom)
                .filter(at18::isBefore)
                .mapToLong(from -> ChronoUnit.MONTHS.between(at18, from))
                .max()
                .orElse(0);
        return monthsBefore1952 > possible ? "must not be more than the months from the 18th birthday to 1952" : null;
    }

    @Override
    public @Nullable String july1977Problem(@Nullable LocalDate birthDate, StatusOnJuly1977 status) {
        if (birthDate == null) {
            return null;
        }
        var rule = tables.forYear(referenceYear()).getJuly1977();
        if (status == StatusOnJuly1977.PENSIONER) {
            return birthDate.plusYears(earliestAge(referenceYear())).isAfter(rule.getDate())
                    ? "needs one 65 by July 1, 1977"
                    : null;
        }
        return birthDate.plusYears(rule.getAge()).isAfter(rule.getDate()) ? "needs one 25 by July 1, 1977" : null;
    }

    @Override
    public @Nullable String residentInCanadaSinceProblem(
            @Nullable LocalDate birthDate, @Nullable List<PeriodAbroad> periodsAbroad, LocalDate since) {
        if (birthDate == null) {
            return null;
        }
        if (!since.isAfter(birthDate)) {
            return "must be after the birth date";
        }
        LocalDate at65 = birthDate.plusYears(earliestAge(referenceYear()));
        if (since.isAfter(at65)) {
            return "must be by the 65th birthday";
        }
        return PeriodAbroad.findCeasedToResideIn(periodsAbroad, at65)
                        .filter(leaves -> !since.isBefore(leaves))
                        .isPresent()
                ? "must be before the period of non-residence they're in at 65"
                : null;
    }

    @Override
    public Year referenceYear() {
        return tables.latestYear();
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tables.used(year);
    }
}
