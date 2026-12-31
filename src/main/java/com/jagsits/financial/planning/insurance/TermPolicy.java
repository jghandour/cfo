package com.jagsits.financial.planning.insurance;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
final class TermPolicy extends LifeInsurancePolicy {

    @NotNull
    @Min(1)
    @Max(100)
    Integer termYears;

    @JsonIgnore
    @Override
    public Type getType() {
        return Type.TERM;
    }

    @Override
    public LocalDate coverageEnd() {
        return getStartDate().plusYears(termYears).minusDays(1);
    }

    @Override
    public LocalDate premiumEnd() {
        return coverageEnd();
    }
}
