package com.jagsits.financial.planning.person;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Given;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/**
 * CPP from the Service Canada estimate (My Service Canada Account). It assumes contributions continue until the pension
 * starts, so it overstates CPP for an early retirement.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class EstimateCppPension extends CppPension {

    /** If started at 65, in startDate dollars. */
    @NotNull
    @PositiveOrZero
    @Given
    Money annualAt65;

    @JsonIgnore
    @Override
    public Type getType() {
        return Type.ESTIMATE;
    }
}
