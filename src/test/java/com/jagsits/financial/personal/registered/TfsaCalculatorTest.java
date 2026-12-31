package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.personal.registered.TfsaTestUtils.CALCULATOR;
import static com.jagsits.financial.personal.registered.TfsaTestUtils.LIMITS;
import static com.jagsits.financial.personal.registered.TfsaTestUtils.NORMALIZER;
import static com.jagsits.financial.personal.registered.TfsaTestUtils.calculate;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest.Contribution;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest.Distribution;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Pure JUnit unit, boundary, indexing, and validation tests for {@link DefaultTfsaCalculator},
 * {@link DefaultTfsaNormalizer}, and {@link DefaultTfsaLimits} (zero Spring).
 */
class TfsaCalculatorTest implements WithAssertions {

    @ParameterizedTest
    @CsvSource({
        "2009, 5000.00",
        "2013, 5500.00",
        "2015, 10000.00",
        "2016, 5500.00",
        "2019, 6000.00",
        "2023, 6500.00",
        "2024, 7000.00",
        "2025, 7000.00",
        "2026, 7000.00",
        "2027, 7500.00"
    })
    void publishedAnnualLimits(int year, String expectedLimit) {
        TfsaResponse response = calculate(TfsaRequest.builder()
                .year(Year.of(year))
                .birthDate(LocalDate.parse("1970-01-01"))
                .build());
        assertThat(response.dollarLimit()).isEqualTo(Money.of(new BigDecimal(expectedLimit)));
        assertThat(response.roomAtStartOfYear()).isEqualTo(Money.of(new BigDecimal(expectedLimit)));
        assertThat(response.unusedRoom()).isEqualTo(Money.of(new BigDecimal(expectedLimit)));
        assertThat(response.totalExcess()).isEqualTo(Money.ZERO);
        assertThat(response.excessTax()).isEqualTo(Money.ZERO);
        assertThat(response.months()).hasSize(12);
    }

    @Test
    void pre2009LimitIsZeroAndTablesUsedIsNonEmpty() {
        assertThat(LIMITS.annualLimit(
                        Year.of(2008), com.jagsits.financial.common.InflationIndex.of(Year.of(2008), Rate.ZERO)))
                .isEqualTo(Money.ZERO);
        assertThat(CALCULATOR.tablesUsed(Year.of(2026)).read()).isNotEmpty();
    }

    @Test
    void ageEighteenAndResidenceRulesForRoomAndExcess() {
        // Turns 18 in 2026 (born Dec 31, 2008): gets $7,000 for both room and excess
        TfsaResponse turns18 = calculate(TfsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2008-12-31"))
                .residentInCanada(true)
                .build());
        assertThat(turns18.dollarLimit()).isEqualTo(Money.of(7_000));
        assertThat(turns18.roomAtStartOfYear()).isEqualTo(Money.of(7_000));

        // Turns 17 in 2026 (born Jan 1, 2009): s. 207.01(1) room C is nil, excess D takes residence alone ($7,000)
        TfsaResponse minorResident = calculate(TfsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("2009-01-01"))
                .residentInCanada(true)
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-01-10"))
                        .amount(Money.of(8_000))
                        .build()))
                .build());
        assertThat(minorResident.dollarLimit()).isEqualTo(Money.ZERO);
        assertThat(minorResident.roomAtStartOfYear()).isEqualTo(Money.of(7_000));
        assertThat(minorResident.unusedRoom()).isEqualTo(Money.of(-8_000));
        assertThat(minorResident.months().getFirst().highestExcess()).isEqualTo(Money.of(1_000));

        // Non-resident adult: neither room C nor excess D gets the dollar limit
        TfsaResponse nonResident = calculate(TfsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1980-06-01"))
                .residentInCanada(false)
                .unusedRoom(Money.of(1_000))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-02-01"))
                        .amount(Money.of(2_500))
                        .build()))
                .build());
        assertThat(nonResident.dollarLimit()).isEqualTo(Money.ZERO);
        assertThat(nonResident.roomAtStartOfYear()).isEqualTo(Money.of(1_000));
        assertThat(nonResident.unusedRoom()).isEqualTo(Money.of(-1_500));
        assertThat(nonResident.months().get(0).highestExcess()).isEqualTo(Money.ZERO);
        assertThat(nonResident.months().get(1).highestExcess()).isEqualTo(Money.of(1_500));
        assertThat(nonResident.totalExcess()).isEqualTo(Money.of(16_500)); // 11 months * 1,500
        assertThat(nonResident.excessTax()).isEqualTo(Money.of(165));
    }

    @Test
    void qualifyingPortionSameDayOrderingAndTransactionTypes() {
        // Start room: 1,000 unused + 500 last-year distributions + 7,000 limit = 8,500
        // Jan 15: regular contribution 10,000 (excess = 1,500) AND same-day regular distribution 1,000
        //   Same-day contributions come BEFORE distributions, so January's highest excess is 1,500,
        //   then distribution's qualifying portion = min(1,000, 1,500) = 1,000 -> remaining excess = 500
        // Feb 10: qualifying transfer in (5,000) and exempt contribution (3,000) -> ignored
        // Mar 10: qualifying transfer out (2,000) and specified distribution (2,000) -> ignored, not restored
        // Apr 05: regular distribution 2,000 -> qualifying portion = min(2,000, 500) = 500 -> excess becomes 0
        // May 10: regular contribution 1,000 -> excess becomes 1,000 (the extra 1,500 withdrawn in Apr is not room
        //   until next year, verifying the qualifying-portion cap)
        TfsaResponse response = calculate(TfsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1980-01-01"))
                .unusedRoom(Money.of(1_000))
                .distributionsLastYear(Money.of(500))
                .contributions(List.of(
                        Contribution.builder()
                                .date(LocalDate.parse("2026-01-15"))
                                .amount(Money.of(10_000))
                                .type(Contribution.Type.REGULAR)
                                .build(),
                        Contribution.builder()
                                .date(LocalDate.parse("2026-02-10"))
                                .amount(Money.of(5_000))
                                .type(Contribution.Type.QUALIFYING_TRANSFER)
                                .build(),
                        Contribution.builder()
                                .date(LocalDate.parse("2026-02-10"))
                                .amount(Money.of(3_000))
                                .type(Contribution.Type.EXEMPT)
                                .build(),
                        Contribution.builder()
                                .date(LocalDate.parse("2026-05-10"))
                                .amount(Money.of(1_000))
                                .type(Contribution.Type.REGULAR)
                                .build()))
                .distributions(List.of(
                        Distribution.builder()
                                .date(LocalDate.parse("2026-01-15"))
                                .amount(Money.of(1_000))
                                .type(Distribution.Type.REGULAR)
                                .build(),
                        Distribution.builder()
                                .date(LocalDate.parse("2026-03-10"))
                                .amount(Money.of(2_000))
                                .type(Distribution.Type.QUALIFYING_TRANSFER)
                                .build(),
                        Distribution.builder()
                                .date(LocalDate.parse("2026-03-10"))
                                .amount(Money.of(2_000))
                                .type(Distribution.Type.SPECIFIED)
                                .build(),
                        Distribution.builder()
                                .date(LocalDate.parse("2026-04-05"))
                                .amount(Money.of(2_000))
                                .type(Distribution.Type.REGULAR)
                                .build()))
                .build());

        assertThat(response.roomAtStartOfYear()).isEqualTo(Money.of(8_500));
        assertThat(response.months().get(0).month()).isEqualTo(Month.JANUARY);
        assertThat(response.months().get(0).highestExcess()).isEqualTo(Money.of(1_500));
        assertThat(response.months().get(1).highestExcess()).isEqualTo(Money.of(500));
        assertThat(response.months().get(2).highestExcess()).isEqualTo(Money.of(500));
        // April starts with 500 excess before the Apr 5 withdrawal clears it
        assertThat(response.months().get(3).highestExcess()).isEqualTo(Money.of(500));
        // May through December carry the 1,000 excess from the May 10 contribution (8 months * 1,000)
        assertThat(response.months().get(4).highestExcess()).isEqualTo(Money.of(1_000));
        assertThat(response.totalExcess()).isEqualTo(Money.of(11_000));
        assertThat(response.excessTax()).isEqualTo(Money.of(110));
        assertThat(response.unusedRoom()).isEqualTo(Money.of(-2_500));
        assertThat(response.restoredNextYear()).isEqualTo(Money.of(3_000)); // 1,000 + 2,000 regular only
    }

    @Test
    void excessTaxEndsAfterMonthOfDeathAndNegativeOpeningRoom() {
        // Room -3,000 + 7,000 limit = 4,000; 5,000 contributed Jan 2 -> excess 1,000
        // Death March 31: Jan, Feb, Mar taxed (30.00); Apr-Dec zero
        TfsaResponse response = calculate(TfsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1970-01-01"))
                .unusedRoom(Money.of(-3_000))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-01-02"))
                        .amount(Money.of(5_000))
                        .build()))
                .dateOfDeath(LocalDate.parse("2026-03-31"))
                .build());
        assertThat(response.months().get(2).highestExcess()).isEqualTo(Money.of(1_000));
        assertThat(response.months().get(2).tax()).isEqualTo(Money.of(10));
        assertThat(response.months().get(3).highestExcess()).isEqualTo(Money.ZERO);
        assertThat(response.months().get(3).tax()).isEqualTo(Money.ZERO);
        assertThat(response.totalExcess()).isEqualTo(Money.of(3_000));
        assertThat(response.excessTax()).isEqualTo(Money.of(30));
    }

    @Test
    void projectedIndexingWithAndWithoutPricePath() {
        // Without prices: latest published limit ($7,500) stands in 2028
        TfsaResponse flat = calculate(TfsaRequest.builder()
                .year(Year.of(2028))
                .birthDate(LocalDate.parse("1970-01-01"))
                .build());
        assertThat(flat.dollarLimit()).isEqualTo(Money.of(7_500));

        // 2027 unrounded is $7,371.7249182253: 5.14% -> ratio 0.051 -> 7,747.68 -> $7,500;
        // 5.15% -> ratio 0.052 -> 7,755.05 -> $8,000
        TfsaResponse belowHalf = calculate(TfsaRequest.builder()
                .year(Year.of(2028))
                .birthDate(LocalDate.parse("1970-01-01"))
                .prices(InflationIndexRequest.builder()
                        .base(Year.of(2027))
                        .rate(Rate.of("0.02"))
                        .rates(Map.of(Year.of(2028), Rate.of("0.0514")))
                        .build())
                .build());
        assertThat(belowHalf.dollarLimit()).isEqualTo(Money.of(7_500));

        TfsaResponse atHalf = calculate(TfsaRequest.builder()
                .year(Year.of(2028))
                .birthDate(LocalDate.parse("1970-01-01"))
                .prices(InflationIndexRequest.builder()
                        .base(Year.of(2027))
                        .rate(Rate.of("0.02"))
                        .rates(Map.of(Year.of(2028), Rate.of("0.0515")))
                        .build())
                .build());
        assertThat(atHalf.dollarLimit()).isEqualTo(Money.of(8_000));

        // 10-decimal unrounded chain precision (ITA s. 117.1):
        // 7,371.7249182253 × 1.083 × 1.096 = 8,750.0015827359 -> $9,000 (whereas cent-truncated 7,371.72 × 1.083 ×
        // 1.096 = 8,749.99574496 would round down to $8,500).
        TfsaResponse tenDecimalChain = calculate(TfsaRequest.builder()
                .year(Year.of(2029))
                .birthDate(LocalDate.parse("1970-01-01"))
                .prices(InflationIndexRequest.builder()
                        .base(Year.of(2027))
                        .rate(Rate.of("0.02"))
                        .rates(Map.of(Year.of(2028), Rate.of("0.083"), Year.of(2029), Rate.of("0.096")))
                        .build())
                .build());
        assertThat(tenDecimalChain.dollarLimit()).isEqualTo(Money.of(9_000));
    }

    @Test
    void normalizerFillsCurrentYearWhenOmittedAndValidatesConstraints() {
        TfsaResponse defaulted = calculate(
                TfsaRequest.builder().birthDate(LocalDate.parse("1985-05-05")).build());
        assertThat(defaulted.year()).isEqualTo(Year.of(2026));

        // 2009 cannot carry unusedRoom or distributionsLastYear
        TfsaRequest bad2009Room = TfsaRequest.builder()
                .year(Year.of(2009))
                .birthDate(LocalDate.parse("1980-01-01"))
                .unusedRoom(Money.of(100))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(bad2009Room)).isInstanceOf(InvalidRequestException.class);

        TfsaRequest bad2009NegativeRoom = TfsaRequest.builder()
                .year(Year.of(2009))
                .birthDate(LocalDate.parse("1980-01-01"))
                .unusedRoom(Money.of(-100))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(bad2009NegativeRoom)).isInstanceOf(InvalidRequestException.class);

        assertThat(TfsaRequest.builder()
                        .birthDate(LocalDate.parse("1980-01-01"))
                        .build()
                        .isNoRoomBefore2009())
                .isTrue();
        assertThat(TfsaRequest.builder()
                        .birthDate(LocalDate.parse("1980-01-01"))
                        .build()
                        .isDatedInTheYear())
                .isTrue();
        assertThat(TfsaRequest.builder()
                        .year(Year.of(2009))
                        .birthDate(LocalDate.parse("1980-01-01"))
                        .build()
                        .isNoRoomBefore2009())
                .isTrue();

        TfsaRequest bad2009Dist = TfsaRequest.builder()
                .year(Year.of(2009))
                .birthDate(LocalDate.parse("1980-01-01"))
                .distributionsLastYear(Money.of(100))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(bad2009Dist)).isInstanceOf(InvalidRequestException.class);

        // Contribution dated outside the request year is rejected
        TfsaRequest wrongYear = TfsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1980-01-01"))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2025-12-31"))
                        .amount(Money.of(1_000))
                        .build()))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(wrongYear)).isInstanceOf(InvalidRequestException.class);

        // Date of death outside the request year is rejected
        TfsaRequest wrongDeathYear = TfsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1980-01-01"))
                .dateOfDeath(LocalDate.parse("2027-01-01"))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(wrongDeathYear)).isInstanceOf(InvalidRequestException.class);

        // Negative contribution amount is rejected
        TfsaRequest negativeContribution = TfsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1995-03-01"))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-02-02"))
                        .amount(Money.of(-4_500))
                        .build()))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(negativeContribution))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactly(new ValidationError(
                                        "contributions[0].amount", "must be greater than or equal to 0")));
    }

    @Test
    void rejectsTransactionsDatedAfterDateOfDeathAndAllowsOnDateOfDeath() {
        var death = LocalDate.parse("2026-06-15");

        // Contribution and distribution on the date of death are allowed
        TfsaResponse onDeath = calculate(TfsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1980-01-01"))
                .dateOfDeath(death)
                .contributions(List.of(Contribution.builder()
                        .date(death)
                        .amount(Money.of(5_000))
                        .build()))
                .distributions(List.of(Distribution.builder()
                        .date(death)
                        .amount(Money.of(1_000))
                        .build()))
                .build());
        assertThat(onDeath.unusedRoom()).isEqualTo(Money.of(2_000));
        assertThat(onDeath.restoredNextYear()).isEqualTo(Money.of(1_000));

        // Contribution and distribution after the date of death (same month and later month) are rejected
        TfsaRequest afterDeath = TfsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(LocalDate.parse("1980-01-01"))
                .dateOfDeath(death)
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-06-16"))
                        .amount(Money.of(1_000))
                        .build()))
                .distributions(List.of(Distribution.builder()
                        .date(LocalDate.parse("2026-07-01"))
                        .amount(Money.of(500))
                        .build()))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(afterDeath))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactlyInAnyOrder(
                                        new ValidationError(
                                                "contributions[0].date", "must not be after the date of death"),
                                        new ValidationError(
                                                "distributions[0].date", "must not be after the date of death")));

        // Null-safety of validator on incomplete requests
        var validator = new TransactionsNotAfterDeath.TfsaValidator();
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid(TfsaRequest.builder().year(Year.of(2026)).build(), null))
                .isTrue();
    }
}
