package com.jagsits.financial.planning.person;

import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.StatusOnJuly1977;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Implemented by the area that reads the calculators (planning.person doesn't depend on them). */
public interface PensionRules {

    int cppEarliestAge();

    int cppLatestAge();

    int oasEarliestAge();

    int oasLatestAge();

    @Nullable
    String oasPeriodAbroadFromProblem(
            @Nullable LocalDate birthDate, PeriodAbroad period, @Nullable PeriodAbroad previous);

    @Nullable
    String oasPeriodAbroadToProblem(@Nullable LocalDate birthDate, PeriodAbroad period);

    @Nullable
    String oasResidenceBefore1952Problem(
            @Nullable LocalDate birthDate, @Nullable Integer residencyYears, int residencyMonths, int monthsBefore1952);

    @Nullable
    String oasJuly1977Problem(@Nullable LocalDate birthDate, StatusOnJuly1977 status);

    @Nullable
    String oasResidentInCanadaSinceProblem(
            @Nullable LocalDate birthDate, @Nullable List<PeriodAbroad> periodsAbroad, LocalDate since);

    List<String> oasAgreementCountries();
}
