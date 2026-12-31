package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * An election to stop contributing, or its revocation, is made in a month form CPT30 takes it in: from "the day after
 * you turned 65" to the day before the 70th birthday (the form's "under 70", 70 attained at the birthday's beginning,
 * Interpretation Act s. 30), each by its month; without a birth date, a month of a year the age reached is 65 to 70 in.
 * Each figure worked by hand from the form's words.
 */
class CppElectedAtAgeTest implements WithAssertions {

    private static final String AT_AGE = CppElectedAtAge.AT_AGE;

    private final Validator validator = PersonalTaxEngineTestUtils.validator();

    /** Born mid-month: the 65th birthday's month is the first (the day after is in it). */
    @Test
    void theFirstMonthIsThe65thBirthdaysForOneBornMidMonth() {
        LocalDate born = LocalDate.parse("1961-03-15");
        assertThat(elected(2026, 65, born, "2026-03")).isEmpty();
        assertThat(elected(2026, 65, born, "2026-02")).containsExactly(AT_AGE);
    }

    /** Born on a month's last day: the day after the 65th birthday is the next month's first, so that month is. */
    @Test
    void theFirstMonthIsTheNextForOneBornOnAMonthsLastDay() {
        LocalDate born = LocalDate.parse("1961-03-31");
        assertThat(elected(2026, 65, born, "2026-04")).isEmpty();
        assertThat(elected(2026, 65, born, "2026-03")).containsExactly(AT_AGE);
    }

    /** Born mid-month: the 70th birthday's month is the last (the day before is in it); the next is past 70. */
    @Test
    void theLastMonthIsThe70thBirthdaysForOneBornMidMonth() {
        LocalDate born = LocalDate.parse("1956-06-15");
        assertThat(elected(2026, 70, born, "2026-06")).isEmpty();
        assertThat(elected(2026, 70, born, "2026-07")).containsExactly(AT_AGE);
    }

    /** Born on the 1st: the day before the 70th birthday is the previous month's last, so that month is. */
    @Test
    void theLastMonthIsThePreviousForOneBornOnTheFirst() {
        LocalDate born = LocalDate.parse("1956-06-01");
        assertThat(elected(2026, 70, born, "2026-05")).isEmpty();
        assertThat(elected(2026, 70, born, "2026-06")).containsExactly(AT_AGE);
    }

    /**
     * Household survey seed 14006074: born December 18, 1955, 70 on December 18, 2025; a CPT30 of January 2026 is made
     * at 70, past the form's months, which end with December 2025. The month is read, not the age reached in its year.
     */
    @Test
    void aJanuaryElectionAfterADecember70thIsRefusedByItsMonth() {
        LocalDate born = LocalDate.parse("1955-12-18");
        assertThat(elected(2026, 71, born, "2026-01")).containsExactly(AT_AGE);
        assertThat(elected(2026, 71, born, "2025-12")).isEmpty();
    }

    /** A December 31 birthday's first month is the next year's January, when the age reached in it is 66. */
    @Test
    void aDecember31stBirthdaysFirstMonthIsInTheYearOf66() {
        LocalDate born = LocalDate.parse("1960-12-31");
        assertThat(elected(2026, 66, born, "2026-01")).isEmpty();
        assertThat(elected(2026, 66, born, "2025-12")).containsExactly(AT_AGE);
    }

    @Test
    void withoutABirthDateAMonthOfAYearOf65To70() {
        assertThat(elected(2026, 65, null, "2026-01")).isEmpty();
        assertThat(elected(2026, 70, null, "2026-12")).isEmpty();
        assertThat(elected(2026, 71, null, "2025-12")).isEmpty();
        assertThat(elected(2026, 71, null, "2026-01")).containsExactly(AT_AGE);
        assertThat(elected(2026, 65, null, "2025-12")).containsExactly(AT_AGE);
    }

    /** A revocation is made in the same months (CPT30 Part D). */
    @Test
    void aRevocationIsMadeInTheSameMonths() {
        LocalDate born = LocalDate.parse("1956-06-15");
        assertThat(revoked(born, "2026-06")).isEmpty();
        assertThat(revoked(born, "2026-07")).containsExactly(AT_AGE);
    }

    private List<String> elected(int year, int age, @Nullable LocalDate born, String month) {
        var person = person(age, born).cppElectedToStop(YearMonth.parse(month)).build();
        return refusals(year, person, "cppElectedToStop");
    }

    private List<String> revoked(LocalDate born, String month) {
        var person = person(70, born)
                .cppElectedToStop(YearMonth.parse("2025-03"))
                .cppElectionRevoked(YearMonth.parse(month))
                .build();
        return refusals(2026, person, "cppElectionRevoked");
    }

    private static PersonalTaxRequest.Taxpayer.TaxpayerBuilder person(int age, @Nullable LocalDate born) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(PersonId.of("alex"))
                .province(Province.ON)
                .age(age)
                .birthDate(born);
    }

    private List<String> refusals(int year, PersonalTaxRequest.Taxpayer person, String field) {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(year))
                .people(List.of(person))
                .build();
        return validator.validate(request).stream()
                .filter(v -> v.getPropertyPath().toString().equals("people[0]." + field))
                .map(ConstraintViolation::getMessage)
                .toList();
    }
}
