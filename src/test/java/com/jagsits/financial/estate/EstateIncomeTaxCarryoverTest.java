package com.jagsits.financial.estate;

import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.calculate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.LocalDate;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Trust minimum tax carryover tracking by origination taxation year (ITA s. 120.2(1)(a), (3); T3 Schedule 12 Part 7):
 * deductible only in the 7 immediately following taxation years, consumed oldest first (FIFO), expiring unused
 * after 7 years.
 */
class EstateIncomeTaxCarryoverTest implements WithAssertions {

    /**
     * Inter vivos trust in 2026 with $100,000 of investment income (regular federal tax $33,000.00, minimum amount
     * $20,500.00, room $12,500.00) and buckets {2020: $1,500, 2023: $2,500}: claiming $2,000 consumes $1,500 from 2020
     * first and $500 from 2023, leaving {2023: $2,000}. When 2026 generates $8,000 of additional taxes alongside {2021:
     * $3,000}, both remain in carryoverByYear with total carryoverForNextYear $11,000.
     */
    @Test
    void fifoConsumesOldestBucketsFirstAndAppendsCurrentYearsAdditionalTaxes() {
        var partialClaim = calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .investmentIncome(Money.of(100_000))
                .minimumTaxCarriedForward(Map.of(
                        LocalDate.parse("2020-12-31"), Money.of(1_500),
                        LocalDate.parse("2023-12-31"), Money.of(2_500)))
                .minimumTaxCarryoverClaimed(Money.of(2_000))
                .build());

        var schedule = partialClaim.tax().minimumTax();
        assertThat(schedule.carryoverApplied()).isEqualTo(Money.of(2_000));
        assertThat(schedule.carryoverExpired()).isEqualTo(Money.ZERO);
        assertThat(schedule.carryoverForNextYear()).isEqualTo(Money.of(2_000));
        assertThat(schedule.carryoverByYear())
                .containsExactlyEntriesOf(Map.of(LocalDate.parse("2023-12-31"), Money.of(2_000)));

        var amtYear = calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .capitalGains(Money.of(200_000))
                .minimumTaxCarriedForward(Map.of(LocalDate.parse("2021-12-31"), Money.of(3_000)))
                .build());

        var amtSchedule = amtYear.tax().minimumTax();
        assertThat(amtSchedule.additionalTaxes()).isEqualTo(Money.of(8_000));
        assertThat(amtSchedule.carryoverApplied()).isEqualTo(Money.ZERO);
        assertThat(amtSchedule.carryoverExpired()).isEqualTo(Money.ZERO);
        assertThat(amtSchedule.carryoverForNextYear()).isEqualTo(Money.of(11_000));
        assertThat(amtSchedule.carryoverByYear())
                .containsExactly(
                        Map.entry(LocalDate.parse("2021-12-31"), Money.of(3_000)),
                        Map.entry(LocalDate.parse("2026-12-31"), Money.of(8_000)));
    }

    /**
     * Exact 7-year boundary (s. 120.2(1)(a)): carryover from Y = 2019 is still deductible in 2026 (Y + 7); any
     * portion of 2019 left unclaimed at the end of 2026 expires, while in 2027 (Y + 8) 2019 drops on entry with zero
     * applied.
     */
    @Test
    void yearMinusSevenIsUsableUntilYearEndWhileYearMinusEightExpiresOnEntry() {
        var usableAtSeven = calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .investmentIncome(Money.of(100_000))
                .minimumTaxCarriedForward(Map.of(
                        LocalDate.parse("2019-12-31"), Money.of(5_000),
                        LocalDate.parse("2024-12-31"), Money.of(1_000)))
                .build());

        assertThat(usableAtSeven.tax().minimumTax().carryoverApplied()).isEqualTo(Money.of(6_000));
        assertThat(usableAtSeven.tax().minimumTax().carryoverExpired()).isEqualTo(Money.ZERO);
        assertThat(usableAtSeven.tax().minimumTax().carryoverForNextYear()).isEqualTo(Money.ZERO);
        assertThat(usableAtSeven.tax().minimumTax().carryoverByYear()).isEmpty();

        var partialAtSeven = calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .investmentIncome(Money.of(100_000))
                .minimumTaxCarriedForward(Map.of(
                        LocalDate.parse("2019-12-31"), Money.of(5_000),
                        LocalDate.parse("2024-12-31"), Money.of(1_000)))
                .minimumTaxCarryoverClaimed(Money.of(2_000))
                .build());

        assertThat(partialAtSeven.tax().minimumTax().carryoverApplied()).isEqualTo(Money.of(2_000));
        assertThat(partialAtSeven.tax().minimumTax().carryoverExpired()).isEqualTo(Money.of(3_000));
        assertThat(partialAtSeven.tax().minimumTax().carryoverForNextYear()).isEqualTo(Money.of(1_000));
        assertThat(partialAtSeven.tax().minimumTax().carryoverByYear())
                .containsExactlyEntriesOf(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_000)));

        var expiredAtEight = calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2027))
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .investmentIncome(Money.of(100_000))
                .minimumTaxCarriedForward(Map.of(LocalDate.parse("2019-12-31"), Money.of(5_000)))
                .build());

        assertThat(expiredAtEight.tax().minimumTax().carryoverApplied()).isEqualTo(Money.ZERO);
        assertThat(expiredAtEight.tax().minimumTax().carryoverExpired()).isEqualTo(Money.of(5_000));
        assertThat(expiredAtEight.tax().minimumTax().carryoverForNextYear()).isEqualTo(Money.ZERO);
        assertThat(expiredAtEight.tax().minimumTax().carryoverByYear()).isEmpty();
    }

    /**
     * Refuses claims above the unexpired 7-year balance, combinations of scalar lump and year-bucketed carryover, and
     * bucket years that do not precede the taxation year.
     */
    @Test
    void validationRefusesOverclaimsDoubledLumpOrNonPriorYearBuckets() {
        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> EstateIncomeTaxTestUtils.NORMALIZER.normalize(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2027))
                        .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                        .investmentIncome(Money.of(100_000))
                        .minimumTaxCarriedForward(Map.of(
                                LocalDate.parse("2019-12-31"), Money.of(5_000),
                                LocalDate.parse("2022-12-31"), Money.of(1_000)))
                        .minimumTaxCarryoverClaimed(Money.of(2_000))
                        .build()))
                .satisfies(e -> assertThat(e.getErrors())
                        .extracting(ValidationError::field)
                        .contains("minimumTaxCarryoverClaimed"));

        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> EstateIncomeTaxTestUtils.NORMALIZER.normalize(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2026))
                        .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                        .minimumTaxCarryover(Money.of(1_000))
                        .minimumTaxCarriedForward(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_000)))
                        .build()))
                .satisfies(e -> assertThat(e.getErrors())
                        .extracting(ValidationError::field)
                        .contains("minimumTaxCarriedForward"));

        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> EstateIncomeTaxTestUtils.NORMALIZER.normalize(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2026))
                        .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                        .minimumTaxCarriedForward(Map.of(LocalDate.parse("2026-12-31"), Money.of(500)))
                        .build()))
                .satisfies(e -> assertThat(e.getErrors())
                        .extracting(ValidationError::field)
                        .contains("minimumTaxCarriedForward"));
    }

    /**
     * Backward compatibility: when only the scalar {@code minimumTaxCarryover} is passed, it is tracked in the
     * immediately preceding taxation year ({@code year - 1}) and combined with current-year additional taxes in
     * {@code carryoverByYear}.
     */
    @Test
    void lumpMinimumTaxCarryoverRemainsTrackedAsPrecedingYear() {
        var applied = calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .investmentIncome(Money.of(100_000))
                .minimumTaxCarryover(Money.of(15_000))
                .build());

        assertThat(applied.tax().minimumTax().carryoverApplied()).isEqualTo(Money.of(12_500));
        assertThat(applied.tax().minimumTax().carryoverExpired()).isEqualTo(Money.ZERO);
        assertThat(applied.tax().minimumTax().carryoverByYear())
                .containsExactlyEntriesOf(Map.of(LocalDate.parse("2025-12-31"), Money.of(2_500)));

        var added = calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .capitalGains(Money.of(200_000))
                .minimumTaxCarryover(Money.of(2_000))
                .build());

        assertThat(added.tax().minimumTax().carryoverByYear())
                .containsExactly(
                        Map.entry(LocalDate.parse("2025-12-31"), Money.of(2_000)),
                        Map.entry(LocalDate.parse("2026-12-31"), Money.of(8_000)));
    }
}
