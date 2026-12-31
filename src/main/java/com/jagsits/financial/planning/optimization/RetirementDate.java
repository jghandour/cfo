package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * When a taxpayer retires: what follows their retirement (pay ending, a corporation closing, a stress case's path)
 * moves with it.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class RetirementDate implements DecisionVariable {

    static final int LATER_YEARS_OFFERED = 5;

    @NotNull
    @NotBlank
    PersonId personId;

    @NotEmpty
    @Builder.Default
    List<@NotNull LocalDate> dates = List.of();

    @Override
    public int size() {
        return dates.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var date = dates.get(choice - 1);
        return variant.withCalendar(c -> {
            var datesByPerson = new LinkedHashMap<>(c.retirementDates());
            datesByPerson.put(personId, date);
            return c.toBuilder().retirementDates(datesByPerson).build();
        });
    }

    @Override
    public boolean changesPlan() {
        return false;
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withDates(choice == 0 ? List.of() : List.of(dates.get(choice - 1)));
    }

    /**
     * A taxpayer already retired at the plan's start (it's what they did); a date before the start, or after the year
     * they die (Taxpayer's RetiresBeforeLifeExpectancy). The start itself is retiring now.
     */
    @Override
    public List<ValidationError> closedChoices(Variant base, Function<Variant, PlanCalendar> calendar) {
        var dates = calendar.apply(base);
        var taxpayer = base.plan().getTaxpayer(personId);
        if (!taxpayer.getRetirementDate().isAfter(dates.startDate())) {
            return List.of(ValidationError.of("personId", "must name a taxpayer not yet retired at the plan's start"));
        }
        var errors = new ArrayList<ValidationError>();
        for (int i = 0; i < this.dates.size(); i++) {
            String field = "dates[" + i + "]";
            closedBecause(this.dates.get(i), taxpayer, dates)
                    .ifPresent(message -> errors.add(ValidationError.of(field, message)));
        }
        return errors;
    }

    /**
     * Now (the plan's start), then their own month and day each year from the first after the start to five past the
     * plan's own, but the plan's own; none once retired.
     */
    static Optional<Offer> open(Taxpayer taxpayer, PlanCalendar dates) {
        var own = taxpayer.getRetirementDate();
        if (!own.isAfter(dates.startDate())) {
            return Optional.empty();
        }
        var yearly = Stream.iterate(
                        Year.from(dates.startDate()),
                        y -> !y.isAfter(Year.from(own).plusYears(LATER_YEARS_OFFERED)),
                        y -> y.plusYears(1))
                .map(y -> own.withYear(y.getValue()));
        var offered = Stream.concat(Stream.of(dates.startDate()), yearly)
                .filter(d -> !d.equals(own) && closedBecause(d, taxpayer, dates).isEmpty())
                .distinct()
                .toList();
        return offered.isEmpty()
                ? Optional.empty()
                : Optional.of(Offer.builder()
                        .values(RetirementDate.builder()
                                .personId(taxpayer.getId())
                                .dates(offered)
                                .build())
                        .own(RetirementDate.builder()
                                .personId(taxpayer.getId())
                                .dates(List.of(own))
                                .build())
                        .ownAt(Offer.place(offered, own))
                        .build());
    }

    private static Optional<String> closedBecause(LocalDate date, Taxpayer taxpayer, PlanCalendar dates) {
        if (date.isBefore(dates.startDate())) {
            return Optional.of("must not be before the plan's start");
        }
        if (Year.from(date).isAfter(Year.from(dates.events().getDeath(taxpayer.getId())))) {
            return Optional.of("must not be after the year they die");
        }
        return Optional.empty();
    }
}
