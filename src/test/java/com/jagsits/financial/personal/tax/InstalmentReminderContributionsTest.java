package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * CPP Act ss. 33(1), 33(3) and 34(4)(d): next year's {@link InstalmentReminder} includes self-employed CPP
 * contributions on each instalment day when either preceding year had them, and omits {@code contributions} when
 * neither did.
 */
class InstalmentReminderContributionsTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId ALEX = PersonId.of("alex");

    private final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();
    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    @Test
    void instalmentReminderCarriesSelfEmployedCppRemindersAndPriorYear() {
        var reminder = engine.instalmentReminder(
                YEAR,
                InstalmentReminder.Facts.builder()
                        .instalmentBases(InstalmentBases.builder()
                                .partI(Money.of("8000"))
                                .build())
                        .netTaxOwing(Money.of("8000"))
                        .netTaxOwingLastYear(Money.of("4000"))
                        .dateOfDeath(LocalDate.MAX)
                        .selfEmployedContributions(Money.of("6000"))
                        .selfEmployedContributionsLastYear(Money.of("2000"))
                        .build());

        assertThat(reminder.year()).isEqualTo(Year.of(2027));
        assertThat(reminder.sent()).isTrue();
        assertThat(reminder.instalments()).hasSize(4);

        // March & June: 1/4 of last year ($2,000 / 4 = $500); prior-year: 1/4 of this year ($6,000 / 4 = $1,500).
        for (int i = 0; i < 2; i++) {
            var contrib = Objects.requireNonNull(reminder.instalments().get(i).contributions());
            assertThat(contrib.reminders()).isEqualTo(Money.of("500.00"));
            assertThat(contrib.priorYear()).isEqualTo(Money.of("1500.00"));
        }
        // Sept & Dec: 1/2 of ($6,000 − $2,000 / 2) = $2,500; prior-year: $1,500.
        for (int i = 2; i < 4; i++) {
            var contrib = Objects.requireNonNull(reminder.instalments().get(i).contributions());
            assertThat(contrib.reminders()).isEqualTo(Money.of("2500.00"));
            assertThat(contrib.priorYear()).isEqualTo(Money.of("1500.00"));
        }
    }

    @Test
    void instalmentReminderOmitsContributionsWhenNeitherYearHasSelfEmployedCpp() {
        var reminder = engine.instalmentReminder(
                YEAR,
                InstalmentReminder.Facts.builder()
                        .instalmentBases(InstalmentBases.builder()
                                .partI(Money.of("8000"))
                                .build())
                        .netTaxOwing(Money.of("8000"))
                        .netTaxOwingLastYear(Money.of("4000"))
                        .dateOfDeath(LocalDate.MAX)
                        .build());

        assertThat(reminder.instalments())
                .allSatisfy(i -> assertThat(i.contributions()).isNull());
        assertThat(Json.mapper().writeValueAsString(reminder)).doesNotContain("contributions");
    }

    @Test
    void calculatorPassesSelfEmployedCppIntoInstalmentReminder() {
        var request = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .birthDate(LocalDate.parse("1980-06-15"))
                        .businesses(List.of(PersonalTaxRequest.T2125
                                .builder()
                                .grossSales(Money.of("50000"))
                                .build()))
                        .netTaxOwingLastYear(Money.of("5000"))
                        .selfEmployedContributionsLastYear(Money.of("2000"))
                        .build()))
                .build();

        var response = calculator.calculate(normalizer.normalize(request));
        var alex = Objects.requireNonNull(response.people().get(ALEX));
        Money cpp = alex.tax().selfEmployedCppPayable();
        Money expectedPriorYear = cpp.dividedBy(BigDecimal.valueOf(4)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money expectedSecondHalfReminder = cpp.toWorking()
                .minus(Money.of("2000").toWorking().dividedBy(BigDecimal.TWO))
                .atLeastZero()
                .dividedBy(BigDecimal.TWO)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);

        assertThat(cpp).isGreaterThan(Money.ZERO);
        assertThat(alex.instalmentReminder().sent()).isTrue();
        for (int i = 0; i < 2; i++) {
            var contrib = Objects.requireNonNull(
                    alex.instalmentReminder().instalments().get(i).contributions());
            assertThat(contrib.reminders()).isEqualTo(Money.of("500.00"));
            assertThat(contrib.priorYear()).isEqualTo(expectedPriorYear);
        }
        for (int i = 2; i < 4; i++) {
            var contrib = Objects.requireNonNull(
                    alex.instalmentReminder().instalments().get(i).contributions());
            assertThat(contrib.reminders()).isEqualTo(expectedSecondHalfReminder);
            assertThat(contrib.priorYear()).isEqualTo(expectedPriorYear);
        }
    }
}
