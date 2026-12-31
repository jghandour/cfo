package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.id.PersonId;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * A retirement pension is first paid for no month before the one after the 60th birthday's (CPP Act s. 67(3.1)(a),
 * s. 2(2)), and for any month after: the Act sets no latest.
 */
class CppPensionFromEarliestAgeTest implements WithAssertions {

    private static final LocalDate BORN = LocalDate.parse("1966-05-15");

    private final Validator validator = PersonalTaxEngineTestUtils.validator();

    @Test
    void theMonthAfterThe60thBirthdaysIsTheEarliest() {
        assertThat(refusals(BORN, YearMonth.parse("2026-06"))).isEmpty();
        assertThat(refusals(BORN, YearMonth.parse("2026-05"))).containsExactly("must not be before 2026-06");
        assertThat(refusals(BORN, YearMonth.parse("2020-01"))).containsExactly("must not be before 2026-06");
    }

    @Test
    void aMonthPast70IsTheLaws() {
        assertThat(refusals(BORN, YearMonth.parse("2038-03"))).isEmpty();
    }

    @Test
    void withoutABirthDateNothingIsRefusedHere() {
        assertThat(refusals(null, YearMonth.parse("2026-05"))).isEmpty();
    }

    private List<String> refusals(@Nullable LocalDate birthDate, YearMonth firstPayment) {
        var person = PersonalTaxRequest.Taxpayer.builder()
                .id(PersonId.of("p1"))
                .age(60)
                .birthDate(birthDate)
                .cppRetirementPensionFirstPayment(firstPayment)
                .build();
        return validator.validate(person).stream()
                .filter(v -> v.getPropertyPath().toString().equals("cppRetirementPensionFirstPayment"))
                .map(ConstraintViolation::getMessage)
                .toList();
    }
}
