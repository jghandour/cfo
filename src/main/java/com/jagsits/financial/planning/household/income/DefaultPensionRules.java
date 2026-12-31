package com.jagsits.financial.planning.household.income;

import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.StatusOnJuly1977;
import com.jagsits.financial.personal.benefit.cpp.CppRules;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.planning.person.PensionRules;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/** The OAS's ages are those of its reference year, as its estimate's checks read them. */
@RequiredArgsConstructor
class DefaultPensionRules implements PensionRules {

    private final CppRules cpp;
    private final OasRules oas;

    @Override
    public int cppEarliestAge() {
        return cpp.earliestAge();
    }

    @Override
    public int cppLatestAge() {
        return cpp.latestAge();
    }

    @Override
    public int oasEarliestAge() {
        return oas.earliestAge(oas.referenceYear());
    }

    @Override
    public int oasLatestAge() {
        return oas.latestAge(oas.referenceYear());
    }

    @Override
    public @Nullable String oasPeriodAbroadFromProblem(
            @Nullable LocalDate birthDate, PeriodAbroad period, @Nullable PeriodAbroad previous) {
        return oas.periodAbroadFromProblem(birthDate, period, previous);
    }

    @Override
    public @Nullable String oasPeriodAbroadToProblem(@Nullable LocalDate birthDate, PeriodAbroad period) {
        return oas.periodAbroadToProblem(birthDate, period);
    }

    @Override
    public @Nullable String oasResidenceBefore1952Problem(
            @Nullable LocalDate birthDate,
            @Nullable Integer residencyYears,
            int residencyMonths,
            int monthsBefore1952) {
        return oas.residenceBefore1952Problem(birthDate, residencyYears, residencyMonths, monthsBefore1952);
    }

    @Override
    public @Nullable String oasJuly1977Problem(@Nullable LocalDate birthDate, StatusOnJuly1977 status) {
        return oas.july1977Problem(birthDate, status);
    }

    @Override
    public @Nullable String oasResidentInCanadaSinceProblem(
            @Nullable LocalDate birthDate, @Nullable List<PeriodAbroad> periodsAbroad, LocalDate since) {
        return oas.residentInCanadaSinceProblem(birthDate, periodsAbroad, since);
    }

    @Override
    public List<String> oasAgreementCountries() {
        return oas.agreements().stream().map(OasRules.Agreement::country).toList();
    }
}
