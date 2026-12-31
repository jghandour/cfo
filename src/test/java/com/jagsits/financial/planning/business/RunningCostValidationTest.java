package com.jagsits.financial.planning.business;

import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class RunningCostValidationTest implements WithAssertions {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    private static final PlanAmount.Fixed AMOUNT =
            PlanAmount.Fixed.builder().value(Money.of(1000)).build();

    @Test
    void acceptsAccruedAndValidScheduledCosts() {
        var accrued = RunningCost.builder().amount(AMOUNT).build();
        var single = RunningCost.builder()
                .amount(AMOUNT)
                .frequency(Frequency.SINGLE)
                .starts(PlanDate.of(LocalDate.parse("2026-05-01")))
                .build();
        var quarterly = RunningCost.builder()
                .amount(AMOUNT)
                .frequency(Frequency.QUARTERLY)
                .starts(PlanDate.of(LocalDate.parse("2026-01-15")))
                .ends(PlanDate.of(LocalDate.parse("2026-12-31")))
                .build();

        assertThat(VALIDATOR.validate(accrued)).isEmpty();
        assertThat(VALIDATOR.validate(single)).isEmpty();
        assertThat(VALIDATOR.validate(quarterly)).isEmpty();
    }

    @Test
    void singleRequiresStartsAndForbidsEnds() {
        var missingStart =
                RunningCost.builder().amount(AMOUNT).frequency(Frequency.SINGLE).build();
        var withEnd = RunningCost.builder()
                .amount(AMOUNT)
                .frequency(Frequency.SINGLE)
                .starts(PlanDate.of(LocalDate.parse("2026-05-01")))
                .ends(PlanDate.of(LocalDate.parse("2026-05-01")))
                .build();

        assertThat(VALIDATOR.validate(missingStart))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("starts");
        assertThat(VALIDATOR.validate(withEnd))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("ends");
    }

    @Test
    void rejectsEndBeforeStartAndUndatedFrequencies() {
        var inverted = RunningCost.builder()
                .amount(AMOUNT)
                .frequency(Frequency.MONTHLY)
                .starts(PlanDate.of(LocalDate.parse("2026-06-01")))
                .ends(PlanDate.of(LocalDate.parse("2026-05-01")))
                .build();
        var hourly =
                RunningCost.builder().amount(AMOUNT).frequency(Frequency.HOURLY).build();

        assertThat(VALIDATOR.validate(inverted))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("ends");
        assertThat(VALIDATOR.validate(hourly))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("frequency");
    }

    @Test
    void conventionRequiresFrequency() {
        var undated = RunningCost.builder()
                .amount(AMOUNT)
                .category(ExpenseCategory.CONVENTION)
                .build();
        var dated = RunningCost.builder()
                .amount(AMOUNT)
                .category(ExpenseCategory.CONVENTION)
                .frequency(Frequency.SINGLE)
                .starts(PlanDate.of(LocalDate.parse("2026-05-01")))
                .build();

        assertThat(VALIDATOR.validate(undated))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("frequency");
        assertThat(VALIDATOR.validate(dated)).isEmpty();
    }
}
