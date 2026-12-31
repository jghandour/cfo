package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The age a return reads is the one attained before the end of the year (s. 118(2) "has attained", s. 122.51(1)
 * "eligible individual" (b)), from the birth date and the date of death the projection passes.
 */
class AgeAttainedTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final LocalDate DEATH = LocalDate.parse("2026-06-30");

    /** Born December 1, 1961, dead June 30, 2026: 64, no age amount (s. 118(2): 65 "before the end of the year"). */
    @Test
    void aDeathBeforeTheSixtyFifthBirthdayIsSixtyFour() {
        assertThat(age(LocalDate.parse("1961-12-01"), DEATH)).isEqualTo(64);
    }

    /** Born December 1, 2008, dead June 30, 2026: 17, not an eligible individual for the supplement (18). */
    @Test
    void aDeathBeforeTheEighteenthBirthdayIsSeventeen() {
        assertThat(age(LocalDate.parse("2008-12-01"), DEATH)).isEqualTo(17);
    }

    /** A death after the birthday, or none in the year, attains the year's age. */
    @Test
    void aDeathAfterTheBirthdayAttainsIt() {
        assertThat(age(LocalDate.parse("1961-03-01"), DEATH)).isEqualTo(65);
        assertThat(age(LocalDate.parse("1961-12-01"), null)).isEqualTo(65);
        assertThat(age(LocalDate.parse("1961-12-01"), LocalDate.parse("2027-01-15")))
                .isEqualTo(65);
    }

    /**
     * ITA s. 122.7(12)(b): born November 1, 2007, dies August 1, 2026 (after June 30, before 19th birthday). Age
     * attained is 18, but for CWB the individual is deemed 19 at year-end, qualifying for basic CWB, disability
     * supplement, and the s. 117(2.1)(b)(i) ACWB add-back.
     */
    @Test
    void postJune30DeathBeforeNineteenthBirthdayUsesDeemedYearEndAgeForCwb() {
        var birth = LocalDate.parse("2007-11-01");
        var death = LocalDate.parse("2026-08-01");
        assertThat(age(birth, death)).isEqualTo(18);
        assertThat(TaxpayerIncome.ageAtYearEnd(YEAR, birth)).isEqualTo(19);

        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(PersonId.of("alex"))
                        .birthDate(birth)
                        .dateOfDeath(death)
                        .employmentIncome(Money.of(12_000))
                        .disability(true)
                        .basicAdvancedWorkersBenefit(Money.of(500))
                        .payDeductions(
                                PersonalTaxRequest.PayDeductions.builder().build())
                        .build()))
                .build();
        var tax = PersonalTaxEngineTestUtils.calculate(request)
                .people()
                .get(PersonId.of("alex"))
                .tax();
        assertThat(tax.workersBenefitDeemedPaid()).isEqualTo(Money.of("2525.00"));
        assertThat(tax.advancedWorkersBenefitAddBack()).isEqualTo(Money.of("500.00"));
    }

    private static int age(LocalDate birthDate, @Nullable LocalDate dateOfDeath) {
        return TaxpayerIncome.ageAttained(YEAR, birthDate, dateOfDeath);
    }
}
