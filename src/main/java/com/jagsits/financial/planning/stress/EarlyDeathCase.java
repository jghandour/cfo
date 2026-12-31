package com.jagsits.financial.planning.stress;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.person.Taxpayer;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** None: each taxpayer, in a run of their own. One planned to die sooner keeps their own age. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class EarlyDeathCase implements StressCase {

    @Size(max = 100)
    @Nullable
    String name;

    @NotNull
    @Min(0)
    Integer yearsAfterRetirement;

    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    PersonId personId;

    @Override
    public Optional<PersonId> findPersonId() {
        return Optional.ofNullable(personId);
    }

    @Override
    public List<Run> runs(Context context) {
        return context.taxpayers().stream()
                .filter(t -> findPersonId().map(t.getId()::equals).orElse(true))
                .map(t -> {
                    int age = age(t, context.startYear());
                    return Run.builder()
                            .personId(t.getId())
                            .lifeExpectancies(Map.of(t.getId(), age))
                            .applies(age < t.getLifeExpectancy())
                            .build();
                })
                .toList();
    }

    private int age(Taxpayer taxpayer, Year startYear) {
        Year retired = Year.from(taxpayer.getRetirementDate());
        Year from = retired.isBefore(startYear) ? startYear : retired;
        return Math.min(
                Years.between(Year.from(taxpayer.getBirthDate()), from.plusYears(yearsAfterRetirement)),
                taxpayer.getLifeExpectancy());
    }
}
