package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.StatusOnJuly1977;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The OAS Act's constants, as validation, normalizers and the benefits that read the pension's terms take them
 * (reference/oas); the pension itself is {@link OasCalculator}'s.
 */
public interface OasRules {

    /** s. 3(1), (2); a person's default. */
    int earliestAge(Year year);

    /**
     * No deferral increase for a month after the one the person attains it in (s. 7.1(4)(b)); a later start is the
     * law's too (s. 8(1)).
     */
    int latestAge(Year year);

    /** s. 8(1): the month after the one the person reaches {@code age} in. */
    YearMonth firstPaymentAt(LocalDate birthDate, int age);

    /** s. 3(1)(c); a person's default. */
    int fullResidencyYears(Year year);

    /**
     * Whether a person born on the day is of the Allowances' age for the month (s. 19(1)(b), 21(1)(a): "has attained
     * sixty years of age but has not attained sixty-five"): from the month after the 60th birthday's, payment starting
     * the month after entitlement (s. 23(1)), to the month of the 65th birthday.
     */
    boolean allowanceAge(LocalDate birthDate, YearMonth month);

    /** The first month of the Allowances' age: the month after the 60th birthday's. */
    YearMonth allowanceFrom(LocalDate birthDate);

    /** s. 3(2)(b), 19(1)(c), 21(1)(b). */
    boolean qualifies(Year year, int residencyYears);

    /** s. 3(2)(b), 19(1)(c), 21(1)(b). */
    boolean qualifiesAbroad(Year year, int residencyYears);

    /**
     * The full pension paid in a month from 75, with its increase but no deferral's (s. 7(5)): the most the pension
     * pays then, as Service Canada publishes it.
     */
    Money fullPensionFrom75(YearMonth month, InflationIndex inflation);

    /**
     * The year's GIS income cut-offs for its last quarter (reference/oas), indexed quarter by quarter after the
     * published year: alone, for a couple both on OAS, and for a couple with one on OAS.
     */
    GisThresholds gisThresholds(Year year, InflationIndex inflation);

    /** The GIS income cut-offs for a quarter (reference/oas). */
    @Builder(toBuilder = true)
    record GisThresholds(Money single, Money spouseReceivesOas, Money spouseWithoutOas) {
        public GisThresholds {
            requireNonNull(single);
            requireNonNull(spouseReceivesOas);
            requireNonNull(spouseWithoutOas);
        }
    }

    /** s. 40(1). */
    List<Agreement> agreements();

    /** s. 40(1). */
    @Builder(toBuilder = true)
    record Agreement(String country, String name, LocalDate inForce) {
        public Agreement {
            requireNonNull(country);
            requireNonNull(name);
            requireNonNull(inForce);
        }
    }

    /**
     * What's wrong with a period abroad's first day, if anything: after the birth date, and not before the end of the
     * period before it (periods are in order and don't overlap). None without a birth date to read it against.
     */
    @Nullable
    String periodAbroadFromProblem(@Nullable LocalDate birthDate, PeriodAbroad period, @Nullable PeriodAbroad previous);

    /** What's wrong with a period abroad's last day, if anything: after its first. */
    @Nullable
    String periodAbroadToProblem(@Nullable LocalDate birthDate, PeriodAbroad period);

    /**
     * What's wrong with the months of residence given before January 1, 1952, if anything: no more than the residence
     * given (residencyYears, the full pension's when empty, and residencyMonths), nor than the whole months from the
     * 18th birthday to the day the agreements count residence from. None without a birth date to read it against.
     */
    @Nullable
    String residenceBefore1952Problem(
            @Nullable LocalDate birthDate, @Nullable Integer residencyYears, int residencyMonths, int monthsBefore1952);

    /**
     * What's wrong with what one was on July 1, 1977, if anything: a pensioner then was 65 by then, any other status
     * names one 25 by then (s. 3(1)(a), (b)(i)). None without a birth date to read it against.
     */
    @Nullable
    String july1977Problem(@Nullable LocalDate birthDate, StatusOnJuly1977 status);

    /**
     * What's wrong with the day the residence counted at 65 began, if anything: after the birth date, by the 65th
     * birthday, and before the day they ceased to reside of a period of non-residence they're in at 65.
     */
    @Nullable
    String residentInCanadaSinceProblem(
            @Nullable LocalDate birthDate, @Nullable List<PeriodAbroad> periodsAbroad, LocalDate since);

    Year referenceYear();

    TablesUsed tablesUsed(Year year);
}
