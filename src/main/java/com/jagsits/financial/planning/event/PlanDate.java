package com.jagsits.financial.planning.event;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Optional;
import java.util.function.IntFunction;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * What starts at an event starts on its day and what ends at it ends the day before; a death's day is the last of the
 * life, and a closing's the last of the corporation, so what starts at one starts the next day. A date starts and ends
 * on itself. A plan whose deaths are drawn (a simulation's run) moves what follows them.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = PlanDate.Date.class, name = "DATE"),
    @JsonSubTypes.Type(value = PlanDate.Age.class, name = "AGE"),
    @JsonSubTypes.Type(value = PlanDate.YoungestDependantAge.class, name = "YOUNGEST_DEPENDANT_AGE"),
    @JsonSubTypes.Type(value = PlanDate.Retirement.class, name = "RETIREMENT"),
    @JsonSubTypes.Type(value = PlanDate.PensionStart.class, name = "PENSION_START"),
    @JsonSubTypes.Type(value = PlanDate.Death.class, name = "DEATH"),
    @JsonSubTypes.Type(value = PlanDate.FirstDeath.class, name = "FIRST_DEATH"),
    @JsonSubTypes.Type(value = PlanDate.LastDeath.class, name = "LAST_DEATH"),
    @JsonSubTypes.Type(value = PlanDate.Conversion.class, name = "CONVERSION"),
    @JsonSubTypes.Type(value = PlanDate.Closing.class, name = "CLOSING"),
    @JsonSubTypes.Type(value = PlanDate.Sale.class, name = "SALE"),
    @JsonSubTypes.Type(value = PlanDate.YearAfter.class, name = "YEAR_AFTER")
})
public sealed interface PlanDate {

    static PlanDate of(LocalDate date) {
        return Date.builder().date(date).build();
    }

    /** Empty when it doesn't happen in the plan. */
    Optional<LocalDate> findDay(LifeEvents events);

    /** What checks its references and its order read: itself, or a YEAR_AFTER's event. */
    default PlanDate followed() {
        return this;
    }

    /**
     * As a pension's start, its first payment's month: the month after its day, held between the first payments at the
     * earliest and the latest age, each the pension's own rules' month ({@code firstPaymentAt}); a start that doesn't
     * happen in the plan, the first payment at the default age. The latest is the planner's: the law lets a pension
     * start later (CPP Act s. 67(3.1), OAS Act s. 8(1)) but it earns no more past 70.
     */
    default YearMonth firstPensionMonth(
            LifeEvents known, IntFunction<YearMonth> firstPaymentAt, int earliest, int latest, int fallback) {
        YearMonth first =
                findDay(known).map(day -> YearMonth.from(day).plusMonths(1)).orElse(firstPaymentAt.apply(fallback));
        YearMonth soonest = firstPaymentAt.apply(earliest);
        YearMonth last = firstPaymentAt.apply(latest);
        return first.isBefore(soonest) ? soonest : first.isAfter(last) ? last : first;
    }

    default Optional<LocalDate> findFirstDay(LifeEvents events) {
        return findDay(events);
    }

    default Optional<LocalDate> findLastDay(LifeEvents events) {
        return findDay(events).map(day -> day.minusDays(1));
    }

    /** None for an event until the projection makes it one (its EventDates). */
    default Optional<LocalDate> findDate() {
        return Optional.empty();
    }

    @JsonIgnore
    default LocalDate getDate() {
        return findDate().orElseThrow(() -> new IllegalStateException("Not dated yet: " + this));
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Date implements PlanDate {

        // Written in responses (an optimization's choice): the interface's getDate, which this one overrides, is
        // ignored.
        @JsonProperty
        @NotNull
        LocalDate date;

        // Read before validation (ValidPaymentDates): the date may still be missing.
        @SuppressWarnings("OptionalOfNullableMisuse")
        @Override
        public Optional<LocalDate> findDate() {
            return Optional.ofNullable(date);
        }

        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return findDate();
        }

        @Override
        public Optional<LocalDate> findLastDay(LifeEvents events) {
            return findDate();
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Age implements PlanDate {

        @NotNull
        @NotBlank
        PersonId personId;

        @NotNull
        @PositiveOrZero
        Integer age;

        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return Optional.of(events.getBirthday(personId, age));
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class YoungestDependantAge implements PlanDate {

        @NotNull
        @PositiveOrZero
        Integer age;

        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return Optional.of(events.getYoungestDependantBirthday(age));
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class PensionStart implements PlanDate {

        @NotNull
        @NotBlank
        PersonId personId;

        @NotNull
        LifeEvent.Pension pension;

        /** None for a person who gets no such pension. */
        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return events.findPensionStart(personId, pension);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Death implements PlanDate {

        @NotNull
        @NotBlank
        PersonId personId;

        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return Optional.of(events.getDeath(personId).plusDays(1));
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Retirement implements PlanDate {

        @NotNull
        @NotBlank
        PersonId personId;

        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return Optional.of(events.getRetirement(personId));
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class FirstDeath implements PlanDate {

        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return Optional.of(events.getFirstDeath().plusDays(1));
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class LastDeath implements PlanDate {

        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return Optional.of(events.getLastDeath().plusDays(1));
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Conversion implements PlanDate {

        @NotNull
        @NotBlank
        AccountId accountId;

        /** None for an account that doesn't convert in the plan. */
        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return events.findConversion(accountId);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Closing implements PlanDate {

        @NotNull
        @NotBlank
        CorporationId corporationId;

        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return events.findClosing(corporationId).map(day -> day.plusDays(1));
        }
    }

    /** The day a property is sold; none when the property is not sold in the plan. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Sale implements PlanDate {

        @NotNull
        @NotBlank
        PropertyId propertyId;

        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return events.findSale(propertyId);
        }
    }

    /** January 1 of the year after another plan date's day; none while that one doesn't happen. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class YearAfter implements PlanDate {

        @NotNull
        @Valid
        PlanDate event;

        @Override
        public Optional<LocalDate> findDay(LifeEvents events) {
            return event.findDay(events).map(day -> Year.from(day).plusYears(1).atDay(1));
        }

        @Override
        public PlanDate followed() {
            return event.followed();
        }
    }
}
