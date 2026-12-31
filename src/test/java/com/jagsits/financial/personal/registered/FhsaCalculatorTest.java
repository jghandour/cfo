package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.personal.registered.FhsaTestUtils.CALCULATOR;
import static com.jagsits.financial.personal.registered.FhsaTestUtils.NORMALIZER;
import static com.jagsits.financial.personal.registered.FhsaTestUtils.RULES;
import static com.jagsits.financial.personal.registered.FhsaTestUtils.calculate;

import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.PublishedTable;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest.Contribution;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest.TransferFromRrsp;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest.Withdrawal;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaResponse;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Pure JUnit unit, boundary, refusal, and validation tests for {@link DefaultFhsaCalculator},
 * {@link DefaultFhsaNormalizer}, {@link DefaultFhsaRules}, {@link CarryforwardWithinCap}, and
 * {@link PriorDesignationsWithinCaps} (zero Spring).
 */
class FhsaCalculatorTest implements WithAssertions {

    @Test
    void rulesAccessorsAndPre2023Limit() {
        assertThat(RULES.firstYear()).isEqualTo(Year.of(2023));
        assertThat(RULES.annualLimit(Year.of(2022))).isEqualTo(Money.ZERO);
        assertThat(RULES.annualLimit(Year.of(2026))).isEqualTo(Money.of(8_000));
        assertThat(RULES.maxCarryforward()).isEqualTo(Money.of(8_000));
        assertThat(RULES.lifetimeLimit()).isEqualTo(Money.of(40_000));
        assertThat(RULES.minimumAge()).isEqualTo(18);
        assertThat(RULES.maxAge()).isEqualTo(71);
        assertThat(RULES.maxParticipationYears()).isEqualTo(15);
        assertThat(CALCULATOR.tablesUsed(Year.of(2026)).read())
                .extracting(PublishedTable::type, PublishedTable::jurisdiction)
                .containsExactlyInAnyOrder(
                        tuple(ReferenceTable.Type.FHSA, Jurisdiction.FEDERAL),
                        tuple(ReferenceTable.Type.RRSP, Jurisdiction.FEDERAL),
                        tuple(ReferenceTable.Type.LUMP_SUM_WITHHOLDING, Province.ON));
    }

    @Test
    void engineTablesIncludeWithholdingOnlyWhenTaxableWithdrawalsOccur() {
        FhsaResponse withoutTaxable = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2026))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-06-01"))
                        .amount(Money.of(2_000))
                        .type(Withdrawal.Type.QUALIFYING)
                        .build()))
                .build());
        assertThat(withoutTaxable.engine().tables())
                .extracting(PublishedTable::type, PublishedTable::jurisdiction)
                .containsExactly(tuple(ReferenceTable.Type.FHSA, Jurisdiction.FEDERAL));

        FhsaResponse withTaxable = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2026))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-09-01"))
                        .amount(Money.of(2_000))
                        .type(Withdrawal.Type.TAXABLE)
                        .build()))
                .build());
        assertThat(withTaxable.engine().tables())
                .extracting(PublishedTable::type, PublishedTable::jurisdiction)
                .containsExactlyInAnyOrder(
                        tuple(ReferenceTable.Type.FHSA, Jurisdiction.FEDERAL),
                        tuple(ReferenceTable.Type.RRSP, Jurisdiction.FEDERAL),
                        tuple(ReferenceTable.Type.LUMP_SUM_WITHHOLDING, Province.ON));
    }

    @Test
    void maximumParticipationPeriodEndsByAnniversaryAgeOrQualifyingWithdrawal() {
        // Never opened -> mppEnd null, not within MPP
        FhsaResponse unopened = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .build());
        assertThat(unopened.maximumParticipationPeriodEnd()).isNull();
        assertThat(unopened.withinMaximumParticipationPeriod()).isFalse();
        assertThat(unopened.schedule15().annualFhsaLimit()).isEqualTo(Money.ZERO);
        assertThat(unopened.excessTax().participationRoom()).isEqualTo(Money.ZERO);

        // Young holder opened 2023 -> 2023 + 15 = 2038
        FhsaResponse byAnniversary = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2023))
                .build());
        assertThat(byAnniversary.maximumParticipationPeriodEnd()).isEqualTo(Year.of(2038));
        assertThat(byAnniversary.withinMaximumParticipationPeriod()).isTrue();

        // Older holder born 1957 (turns 71 in 2028) opened 2023 -> ends 2028 (age < anniversary)
        FhsaResponse byAge = calculate(FhsaRequest.builder()
                .year(Year.of(2028))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1957-06-01"))
                .firstOpenedYear(Year.of(2023))
                .build());
        assertThat(byAge.maximumParticipationPeriodEnd()).isEqualTo(Year.of(2028));
        assertThat(byAge.withinMaximumParticipationPeriod()).isTrue();
        // Ending this year zeroes next carryforwards
        assertThat(byAge.schedule15().nextFhsaCarryforward()).isEqualTo(Money.ZERO);
        assertThat(byAge.excessTax().nextParticipationRoomCarryforward()).isEqualTo(Money.ZERO);

        // After MPP ends (2029 > 2028): withinMpp false, room and annual limit zero
        FhsaResponse afterMpp = calculate(FhsaRequest.builder()
                .year(Year.of(2029))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1957-06-01"))
                .firstOpenedYear(Year.of(2023))
                .priorRrspTransfersIn(Money.of(5_000))
                .priorRrspTransferOffsetF(Money.of(3_000))
                .build());
        assertThat(afterMpp.withinMaximumParticipationPeriod()).isFalse();
        assertThat(afterMpp.schedule15().annualFhsaLimit()).isEqualTo(Money.ZERO);
        assertThat(afterMpp.schedule15().rrspTransferOffsetF()).isEqualTo(Money.of(3_000));
        assertThat(afterMpp.excessTax().participationRoom()).isEqualTo(Money.ZERO);

        // First qualifying withdrawal in 2025 -> MPP ends 2026; all 2026 contributions are post-qualifying
        FhsaResponse afterPriorQw = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2023))
                .firstQualifyingWithdrawalYear(Year.of(2025))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-02-01"))
                        .amount(Money.of(2_000))
                        .build()))
                .build());
        assertThat(afterPriorQw.maximumParticipationPeriodEnd()).isEqualTo(Year.of(2026));
        assertThat(afterPriorQw.schedule15().postQualifyingContributions()).isEqualTo(Money.of(2_000));
        assertThat(afterPriorQw.schedule15().annualFhsaLimit()).isEqualTo(Money.ZERO);
    }

    @Test
    void t4FhsaBoxesPostQualifyingSameYearAndPartialDeduction() {
        // First year 2026: $5,000 before QW (Mar 1), $10,000 QW (Jun 1), $1,000 after QW (Aug 1),
        // $2,000 taxable withdrawal (10% Ontario withholding = $200), $500 cessation, $1,500 transfer to RRSP,
        // $1,000 RRSP transfer in (non-spousal) and $500 spousal RRSP transfer in.
        FhsaResponse response = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2026))
                .contributions(List.of(
                        Contribution.builder()
                                .date(LocalDate.parse("2026-03-01"))
                                .amount(Money.of(5_000))
                                .build(),
                        Contribution.builder()
                                .date(LocalDate.parse("2026-08-01"))
                                .amount(Money.of(1_000))
                                .build()))
                .transfersFromRrsp(List.of(
                        TransferFromRrsp.builder()
                                .date(LocalDate.parse("2026-04-01"))
                                .amount(Money.of(1_000))
                                .spousal(false)
                                .build(),
                        TransferFromRrsp.builder()
                                .date(LocalDate.parse("2026-04-02"))
                                .amount(Money.of(500))
                                .spousal(true)
                                .build()))
                .withdrawals(List.of(
                        Withdrawal.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .amount(Money.of(10_000))
                                .type(Withdrawal.Type.QUALIFYING)
                                .build(),
                        Withdrawal.builder()
                                .date(LocalDate.parse("2026-09-01"))
                                .amount(Money.of(2_000))
                                .type(Withdrawal.Type.TAXABLE)
                                .build(),
                        Withdrawal.builder()
                                .date(LocalDate.parse("2026-10-01"))
                                .amount(Money.of(500))
                                .type(Withdrawal.Type.CESSATION)
                                .build(),
                        Withdrawal.builder()
                                .date(LocalDate.parse("2026-11-01"))
                                .amount(Money.of(1_500))
                                .type(Withdrawal.Type.TRANSFER_TO_RRSP_OR_RRIF)
                                .build()))
                .deductionClaimed(Money.of(3_000))
                .build());

        assertThat(response.maximumParticipationPeriodEnd()).isEqualTo(Year.of(2027));
        assertThat(response.t4Fhsa().contributions()).isEqualTo(Money.of(6_000));
        assertThat(response.t4Fhsa().qualifyingWithdrawals()).isEqualTo(Money.of(10_000));
        assertThat(response.t4Fhsa().taxableWithdrawals()).isEqualTo(Money.of(2_000));
        assertThat(response.t4Fhsa().cessationAmounts()).isEqualTo(Money.of(500));
        assertThat(response.t4Fhsa().incomeTaxDeducted()).isEqualTo(Money.of(200));
        assertThat(response.t4Fhsa().rrspTransfersIn()).isEqualTo(Money.of(1_000));
        assertThat(response.t4Fhsa().spousalRrspTransfersIn()).isEqualTo(Money.of(500));
        assertThat(response.taxFreeTransfersToRrspOrRrif()).isEqualTo(Money.of(1_500));
        assertThat(response.schedule15().postQualifyingContributions()).isEqualTo(Money.of(1_000));
        assertThat(response.schedule15().deductionClaimed()).isEqualTo(Money.of(3_000));
        assertThat(response.schedule15().unusedContributionsCarriedForward()).isEqualTo(Money.of(2_000));
        // Taxable ($2,000) + cessation ($500) with no excess creates $2,500 re-participation room
        assertThat(response.excessTax().nextUnusedReParticipationRoom()).isEqualTo(Money.of(2_500));
    }

    @Test
    void unflooredBracketAndDesignatedTransfersAndWithdrawalsWithDeathCutoff() {
        // Docs/model/fhsa.md example: opened 2025 with $5,000 RRSP transfer -> 2026 carryforward $3,000.
        // In 2026: $14,000 contributed Jan 10 (excess = 14,000 - 11,000 = 3,000),
        // $3,000 designated transfer out Jan 10 (same-day inflow before outflow, so Jan peak is 3,000, Feb is 0).
        // E = 5,000 - 3,000 = 2,000; F = 5,000; Part B = 11,000 - (2,000 - 5,000) = 14,000!
        FhsaResponse unfloored = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1990-01-01"))
                .firstOpenedYear(Year.of(2025))
                .fhsaCarryforward(Money.of(3_000))
                .priorRrspTransfersIn(Money.of(5_000))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-01-10"))
                        .amount(Money.of(14_000))
                        .build()))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-01-10"))
                        .amount(Money.of(3_000))
                        .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                        .build()))
                .build());
        assertThat(unfloored.schedule15().netRrspToFhsaTransferAmount()).isEqualTo(Money.of(2_000));
        assertThat(unfloored.schedule15().rrspTransferOffsetF()).isEqualTo(Money.of(5_000));
        assertThat(unfloored.schedule15().partB()).isEqualTo(Money.of(14_000));
        assertThat(unfloored.schedule15().annualFhsaLimit()).isEqualTo(Money.of(14_000));
        assertThat(unfloored.t4Fhsa().designatedTransfersOut()).isEqualTo(Money.of(3_000));
        assertThat(unfloored.excessTax().months().get(0).highestExcess()).isEqualTo(Money.of(3_000));
        assertThat(unfloored.excessTax().months().get(1).highestExcess()).isEqualTo(Money.ZERO);
        assertThat(unfloored.excessTax().tax()).isEqualTo(Money.of(30));

        // Designated withdrawal + death on Feb 20: Jan ($2,000 excess -> $20), Feb ($2,000 -> $20), Mar-Dec zero
        FhsaResponse deathAndDesWithdrawal = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1990-01-01"))
                .firstOpenedYear(Year.of(2025))
                .priorContributions(Money.of(8_000))
                .priorTotalAnnualLimits(Money.of(8_000))
                .priorTotalDeductions(Money.of(8_000))
                .priorLifetimeUsed(Money.of(8_000))
                .participationRoomCarryforward(Money.ZERO)
                .unusedReParticipationRoom(Money.of(1_000))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-01-05"))
                        .amount(Money.of(11_000)) // 9,000 gross room -> 2,000 excess
                        .build()))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-02-10"))
                        .amount(Money.of(1_000))
                        .type(Withdrawal.Type.DESIGNATED_WITHDRAWAL)
                        .build()))
                .dateOfDeath(LocalDate.parse("2026-02-20"))
                .build());
        assertThat(deathAndDesWithdrawal.t4Fhsa().designatedWithdrawals()).isEqualTo(Money.of(1_000));
        assertThat(deathAndDesWithdrawal.excessTax().months().get(0).tax()).isEqualTo(Money.of(20));
        assertThat(deathAndDesWithdrawal.excessTax().months().get(1).tax()).isEqualTo(Money.of(20));
        assertThat(deathAndDesWithdrawal.excessTax().months().get(2).tax()).isEqualTo(Money.ZERO);
        assertThat(deathAndDesWithdrawal.excessTax().tax()).isEqualTo(Money.of(40));
        assertThat(deathAndDesWithdrawal.excessTax().nextUnusedReParticipationRoom())
                .isEqualTo(Money.ZERO);
    }

    private static Set<ValidationError> errors(FhsaRequest request) {
        try {
            CALCULATOR.calculate(NORMALIZER.normalize(request));
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    private static ValidationError error(String field, String message) {
        return ValidationError.of(field, message);
    }

    @Test
    void refusesInvalidRequestsWithExactFieldAndMessage() {
        var born1995 = LocalDate.parse("1995-03-01");

        // Year before 2023
        assertThat(errors(FhsaRequest.builder()
                        .year(Year.of(2022))
                        .birthDate(born1995)
                        .build()))
                .containsExactly(error("from2023", "year must be 2023 or later: FHSAs began in 2023"));

        // Carryforward over $8,000 cap
        assertThat(errors(FhsaRequest.builder()
                        .year(Year.of(2026))
                        .birthDate(born1995)
                        .firstOpenedYear(Year.of(2024))
                        .fhsaCarryforward(Money.of(9_000))
                        .build()))
                .containsExactly(error("fhsaCarryforward", "must be at most $8,000"));

        // Designated withdrawal past excess on its day
        assertThat(errors(FhsaRequest.builder()
                        .year(Year.of(2026))
                        .birthDate(born1995)
                        .firstOpenedYear(Year.of(2025))
                        .contributions(List.of(Contribution.builder()
                                .date(LocalDate.parse("2026-02-02"))
                                .amount(Money.of(9_000))
                                .build()))
                        .withdrawals(List.of(Withdrawal.builder()
                                .date(LocalDate.parse("2026-03-02"))
                                .amount(Money.of(1_500))
                                .type(Withdrawal.Type.DESIGNATED_WITHDRAWAL)
                                .build()))
                        .build()))
                .containsExactly(
                        error("withdrawals[0].amount", "must be at most the excess FHSA amount on its day, $1000"));

        // Designated transfer with no RRSP transfers in, and priorDesignatedTransfersOut > priorRrspTransfersIn
        assertThat(errors(FhsaRequest.builder()
                        .year(Year.of(2026))
                        .birthDate(born1995)
                        .firstOpenedYear(Year.of(2025))
                        .priorDesignatedTransfersOut(Money.of("0.01"))
                        .withdrawals(List.of(Withdrawal.builder()
                                .date(LocalDate.parse("2026-03-02"))
                                .amount(Money.of("0.01"))
                                .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error(
                                "withdrawals[0].amount",
                                "must be at most the RRSP transfers in to its day less those designated before it"),
                        error("priorDesignatedTransfersOut", "must be at most priorRrspTransfersIn"));

        // Designated withdrawal past contributions (second withdrawal of $500 stays within $500 priorContributions)
        assertThat(errors(FhsaRequest.builder()
                        .year(Year.of(2026))
                        .birthDate(born1995)
                        .firstOpenedYear(Year.of(2025))
                        .priorContributions(Money.of(500))
                        .priorDesignatedTransfersOut(Money.of(100))
                        .transfersFromRrsp(List.of(TransferFromRrsp.builder()
                                .date(LocalDate.parse("2026-02-02"))
                                .amount(Money.of(10_000))
                                .build()))
                        .withdrawals(List.of(
                                Withdrawal.builder()
                                        .date(LocalDate.parse("2026-03-02"))
                                        .amount(Money.of(1_500))
                                        .type(Withdrawal.Type.DESIGNATED_WITHDRAWAL)
                                        .build(),
                                Withdrawal.builder()
                                        .date(LocalDate.parse("2026-03-03"))
                                        .amount(Money.of(500))
                                        .type(Withdrawal.Type.DESIGNATED_WITHDRAWAL)
                                        .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error(
                                "withdrawals[0].amount",
                                "must be at most the contributions to its day less those designated before it"),
                        error("priorDesignatedTransfersOut", "must be at most priorRrspTransfersIn"));

        // Designation after one past excess on the same day: only the first is refused
        assertThat(errors(FhsaRequest.builder()
                        .year(Year.of(2026))
                        .birthDate(born1995)
                        .firstOpenedYear(Year.of(2025))
                        .transfersFromRrsp(List.of(TransferFromRrsp.builder()
                                .date(LocalDate.parse("2026-02-02"))
                                .amount(Money.of(10_000))
                                .build()))
                        .withdrawals(List.of(
                                Withdrawal.builder()
                                        .date(LocalDate.parse("2026-03-02"))
                                        .amount(Money.of("2000.01"))
                                        .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                                        .build(),
                                Withdrawal.builder()
                                        .date(LocalDate.parse("2026-03-02"))
                                        .amount(Money.of(1_500))
                                        .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                                        .build()))
                        .build()))
                .containsExactly(
                        error("withdrawals[0].amount", "must be at most the excess FHSA amount on its day, $2000"));

        // Designation past excess does not consume transfers for a later valid designation
        assertThat(errors(FhsaRequest.builder()
                        .year(Year.of(2026))
                        .birthDate(born1995)
                        .firstOpenedYear(Year.of(2025))
                        .transfersFromRrsp(List.of(TransferFromRrsp.builder()
                                .date(LocalDate.parse("2026-02-02"))
                                .amount(Money.of(10_000))
                                .build()))
                        .withdrawals(List.of(
                                Withdrawal.builder()
                                        .date(LocalDate.parse("2026-03-02"))
                                        .amount(Money.of(9_000))
                                        .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                                        .build(),
                                Withdrawal.builder()
                                        .date(LocalDate.parse("2026-03-03"))
                                        .amount(Money.of(2_000))
                                        .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                                        .build()))
                        .build()))
                .containsExactly(
                        error("withdrawals[0].amount", "must be at most the excess FHSA amount on its day, $2000"));

        // Prior designated withdrawals > prior contributions + designated withdrawal past contributions
        assertThat(errors(FhsaRequest.builder()
                        .year(Year.of(2026))
                        .birthDate(born1995)
                        .firstOpenedYear(Year.of(2025))
                        .priorContributions(Money.of("1227.05"))
                        .priorDesignatedWithdrawals(Money.of("1227.06"))
                        .transfersFromRrsp(List.of(TransferFromRrsp.builder()
                                .date(LocalDate.parse("2026-02-02"))
                                .amount(Money.of(10_000))
                                .build()))
                        .withdrawals(List.of(
                                Withdrawal.builder()
                                        .date(LocalDate.parse("2026-03-02"))
                                        .amount(Money.of("135.93"))
                                        .type(Withdrawal.Type.DESIGNATED_WITHDRAWAL)
                                        .build(),
                                Withdrawal.builder()
                                        .date(LocalDate.parse("2026-03-03"))
                                        .amount(Money.of(2_000))
                                        .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                                        .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("priorDesignatedWithdrawals", "must be at most priorContributions"),
                        error(
                                "withdrawals[0].amount",
                                "must be at most the contributions to its day less those designated before it"));

        // Designations past transfers + priorRrspTransferOffsetF + priorDesignatedTransfersOut
        assertThat(errors(FhsaRequest.builder()
                        .year(Year.of(2026))
                        .birthDate(born1995)
                        .firstOpenedYear(Year.of(2025))
                        .priorRrspTransfersIn(Money.of(5_000))
                        .priorDesignatedTransfersOut(Money.of(6_000))
                        .priorRrspTransferOffsetF(Money.of(7_000))
                        .transfersFromRrsp(List.of(TransferFromRrsp.builder()
                                .date(LocalDate.parse("2026-04-01"))
                                .amount(Money.of(2_000))
                                .build()))
                        .withdrawals(List.of(Withdrawal.builder()
                                .date(LocalDate.parse("2026-03-02"))
                                .amount(Money.of(1_000))
                                .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error(
                                "withdrawals[0].amount",
                                "must be at most the RRSP transfers in to its day less those designated before it"),
                        error("priorRrspTransferOffsetF", "must be at most priorRrspTransfersIn"),
                        error("priorDesignatedTransfersOut", "must be at most priorRrspTransfersIn"));
    }

    @Test
    void carryforwardAndDesignationRefusalsAndNormalizerGathering() {
        // Default year filled from clock when omitted
        FhsaResponse defaulted = calculate(FhsaRequest.builder()
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2026))
                .build());
        assertThat(defaulted.year()).isEqualTo(Year.of(2026));

        // CarryforwardWithinCap rejects > $8,000 on all three carryforward fields
        FhsaRequest badCarryforward = FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2024))
                .fhsaCarryforward(Money.of(8_001))
                .priorYearCarryforward(Money.of(8_001))
                .participationRoomCarryforward(Money.of(8_001))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(badCarryforward))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "fhsaCarryforward", "priorYearCarryforward", "participationRoomCarryforward"));

        // Calculator refuses designation > RRSP transfers in, > contributions, and > current excess
        FhsaRequest badDesignations = FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2026))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-01-05"))
                        .amount(Money.of(10_000)) // excess = 2,000
                        .build()))
                .withdrawals(List.of(
                        Withdrawal.builder()
                                .date(LocalDate.parse("2026-01-06"))
                                .amount(Money.of(500))
                                .type(Withdrawal.Type.DESIGNATED_TRANSFER) // 0 RRSP transfers in -> refused
                                .build(),
                        Withdrawal.builder()
                                .date(LocalDate.parse("2026-01-07"))
                                .amount(Money.of(11_000))
                                .type(Withdrawal.Type.DESIGNATED_WITHDRAWAL) // > 10,000 contributions -> refused
                                .build(),
                        Withdrawal.builder()
                                .date(LocalDate.parse("2026-01-08"))
                                .amount(Money.of(3_000))
                                .type(Withdrawal.Type.DESIGNATED_WITHDRAWAL) // > 2,000 excess -> refused
                                .build(),
                        Withdrawal.builder()
                                .date(LocalDate.parse("2026-01-09"))
                                .amount(Money.of(2_000))
                                .type(Withdrawal.Type.DESIGNATED_WITHDRAWAL) // valid because refused ones count as none
                                .build()))
                .build();
        assertThat(CALCULATOR.refusals(badDesignations))
                .extracting(ValidationError::field)
                .containsExactlyInAnyOrder("withdrawals[0].amount", "withdrawals[1].amount", "withdrawals[2].amount");

        // Normalizer gathers PriorDesignationsWithinCaps refusals + calculator refusals (R0 U R1)
        FhsaRequest gatheredRefusals = FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2024))
                .priorRrspTransfersIn(Money.of(1_000))
                .priorDesignatedTransfersOut(Money.of(2_000))
                .priorRrspTransferOffsetF(Money.of(2_000))
                .priorContributions(Money.of(1_000))
                .priorDesignatedWithdrawals(Money.of(2_000))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-01-10"))
                        .amount(Money.of(500))
                        .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                        .build()))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(gatheredRefusals))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "priorDesignatedTransfersOut",
                                        "priorRrspTransferOffsetF",
                                        "priorDesignatedWithdrawals",
                                        "withdrawals[0].amount"));
    }

    @Test
    void edgeCasesOutOfOrderTransactionsAndPriorCarryovers() {
        // Year before firstOpenedYear -> rejected by normalizer; calculator itself reports withinMpp false
        FhsaRequest beforeOpenedReq = FhsaRequest.builder()
                .year(Year.of(2024))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2025))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(beforeOpenedReq)).isInstanceOf(InvalidRequestException.class);
        assertThat(CALCULATOR.calculate(beforeOpenedReq).withinMaximumParticipationPeriod())
                .isFalse();

        // Later year with non-zero prior carryovers, priorDesignatedTransfersOut, priorPostQualifyingContributions,
        // unusedContributions, out-of-order transactions, and QW in the final MPP year (byQw >= byAge)
        FhsaResponse laterYear = calculate(FhsaRequest.builder()
                .year(Year.of(2028))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1957-06-01")) // turns 71 in 2028
                .firstOpenedYear(Year.of(2023))
                .firstQualifyingWithdrawalYear(Year.of(2028))
                .priorAnnualLimitCarryoverB(Money.of(1_000))
                .priorTotalAnnualLimits(Money.of(16_000))
                .priorTotalDeductions(Money.of(12_000))
                .unusedContributions(Money.of(4_000))
                .priorPostQualifyingContributions(Money.of(500))
                .priorRrspTransfersIn(Money.of(4_000))
                .priorDesignatedTransfersOut(Money.of(1_000))
                .priorRrspTransferOffsetF(Money.of(2_000))
                .withdrawals(List.of(
                        Withdrawal.builder()
                                .date(LocalDate.parse("2028-01-10"))
                                .amount(Money.ZERO)
                                .type(Withdrawal.Type.QUALIFYING)
                                .build(),
                        // Listed BEFORE the Mar 1 contribution to verify chronological sorting
                        Withdrawal.builder()
                                .date(LocalDate.parse("2028-04-01"))
                                .amount(Money.of(2_000))
                                .type(Withdrawal.Type.TAXABLE)
                                .build()))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2028-03-01"))
                        .amount(Money.of(10_000))
                        .build()))
                .build());
        assertThat(laterYear.maximumParticipationPeriodEnd()).isEqualTo(Year.of(2028));
        assertThat(laterYear.schedule15().partA()).isEqualTo(Money.of(11_000));
        assertThat(laterYear.schedule15().netRrspToFhsaTransferAmount()).isEqualTo(Money.of(3_000));
        assertThat(laterYear.schedule15().unusedContributionsCarriedForward()).isEqualTo(Money.of(2_000));
        assertThat(laterYear.excessTax().months().get(2).highestExcess()).isEqualTo(Money.of(2_000));
        assertThat(laterYear.excessTax().months().get(4).highestExcess()).isEqualTo(Money.ZERO);

        // Two withdrawals where only the first is refused, exercising Normalizer.notGiven preserving the second
        FhsaRequest twoWithdrawals = FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2024))
                .priorRrspTransfersIn(Money.of(1_000))
                .priorDesignatedTransfersOut(Money.of(2_000))
                .withdrawals(List.of(
                        Withdrawal.builder()
                                .date(LocalDate.parse("2026-01-10"))
                                .amount(Money.of(500))
                                .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                                .build(),
                        Withdrawal.builder()
                                .date(LocalDate.parse("2026-02-10"))
                                .amount(Money.of(100))
                                .type(Withdrawal.Type.TAXABLE)
                                .build()))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(twoWithdrawals)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void priorDesignationsValidatorAcceptsIncompleteRequestsBeforeFieldValidation() {
        var validator = new PriorDesignationsWithinCaps.Validator();
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid(
                        FhsaRequest.builder().priorRrspTransfersIn(null).build(), null))
                .isTrue();
        assertThat(validator.isValid(
                        FhsaRequest.builder()
                                .priorRrspTransfersIn(Money.ZERO)
                                .priorDesignatedTransfersOut(null)
                                .build(),
                        null))
                .isTrue();
        assertThat(validator.isValid(
                        FhsaRequest.builder()
                                .priorRrspTransfersIn(Money.ZERO)
                                .priorDesignatedTransfersOut(Money.ZERO)
                                .priorRrspTransferOffsetF(null)
                                .build(),
                        null))
                .isTrue();
    }

    @Test
    void priorExcessAbsorbedByTaxableWithdrawalAndConsumingReParticipationRoom() {
        // Prior excess $10,000, d = $8,000, no inflows, $2,000 taxable withdrawal:
        // Taxable withdrawal eliminates the $2,000 remaining excess -> no phantom re-participation room.
        FhsaResponse absorbedByTaxable = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2025))
                .priorYearEndExcess(Money.of(10_000))
                .priorTotalAnnualLimits(Money.of(8_000))
                .priorTotalDeductions(Money.of(8_000))
                .priorAnnualLimitCarryoverB(Money.of(10_000))
                .priorLifetimeUsed(Money.of(8_000))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-02-01"))
                        .amount(Money.of(2_000))
                        .type(Withdrawal.Type.TAXABLE)
                        .build()))
                .build());
        assertThat(absorbedByTaxable.excessTax().participationRoom()).isEqualTo(Money.ZERO);
        assertThat(absorbedByTaxable.excessTax().yearEndExcess()).isEqualTo(Money.ZERO);
        assertThat(absorbedByTaxable.excessTax().nextUnusedReParticipationRoom())
                .isEqualTo(Money.ZERO);
        assertThat(absorbedByTaxable.excessTax().nextLifetimeUsed()).isEqualTo(Money.of(16_000));

        // Prior excess $5,000 + $5,000 inflow - $8,000 gross room = $2,000 excess; $3,000 taxable withdrawal
        // absorbs $2,000 excess and creates $1,000 new re-participation room.
        FhsaResponse partialTaxable = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2025))
                .priorYearEndExcess(Money.of(5_000))
                .priorTotalAnnualLimits(Money.of(8_000))
                .priorLifetimeUsed(Money.of(8_000))
                .contributions(List.of(Contribution.builder()
                        .date(LocalDate.parse("2026-01-15"))
                        .amount(Money.of(5_000))
                        .build()))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-03-01"))
                        .amount(Money.of(3_000))
                        .type(Withdrawal.Type.TAXABLE)
                        .build()))
                .build());
        assertThat(partialTaxable.excessTax().yearEndExcess()).isEqualTo(Money.ZERO);
        assertThat(partialTaxable.excessTax().nextUnusedReParticipationRoom()).isEqualTo(Money.of(1_000));

        // Prior excess $10,000 absorbs d ($8,000) and $2,000 of $3,000 prior re-participation room, leaving $1,000.
        FhsaResponse consumesReParticipation = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2025))
                .priorYearEndExcess(Money.of(10_000))
                .unusedReParticipationRoom(Money.of(3_000))
                .priorLifetimeUsed(Money.of(8_000))
                .build());
        assertThat(consumesReParticipation.excessTax().participationRoom()).isEqualTo(Money.of(1_000));
        assertThat(consumesReParticipation.excessTax().yearEndExcess()).isEqualTo(Money.ZERO);
        assertThat(consumesReParticipation.excessTax().nextUnusedReParticipationRoom())
                .isEqualTo(Money.of(1_000));
        assertThat(consumesReParticipation.excessTax().nextLifetimeUsed()).isEqualTo(Money.of(16_000));
    }

    @Test
    void rrspOverTransferDoesNotExhaustLifetimeLimitAndFallbackAdjustsForPriorExcess() {
        // Year 1: $45,000 RRSP transfer into FHSA (d = $8,000) -> $37,000 excess, G capped at $8,000 (not $40,000).
        FhsaResponse year1 = calculate(FhsaRequest.builder()
                .year(Year.of(2025))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2025))
                .transfersFromRrsp(List.of(TransferFromRrsp.builder()
                        .date(LocalDate.parse("2025-02-01"))
                        .amount(Money.of(45_000))
                        .build()))
                .build());
        assertThat(year1.excessTax().yearEndExcess()).isEqualTo(Money.of(37_000));
        assertThat(year1.excessTax().nextLifetimeUsed()).isEqualTo(Money.of(8_000));

        // Year 2 with priorLifetimeUsed omitted: fallback subtracts priorYearEndExcess ($37,000) from net RRSP
        // transfers ($45,000), giving priorLifetimeUsed = $8,000 -> d = $8,000 -> yearEndExcess = $29,000, G = $16,000.
        FhsaResponse year2Fallback = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2025))
                .priorRrspTransfersIn(Money.of(45_000))
                .priorYearEndExcess(Money.of(37_000))
                .build());
        assertThat(year2Fallback.excessTax().yearEndExcess()).isEqualTo(Money.of(29_000));
        assertThat(year2Fallback.excessTax().nextLifetimeUsed()).isEqualTo(Money.of(16_000));

        // Mixed cash + RRSP excess fallback: Year 1 had $3,000 cash (B = $3,000) + $9,000 RRSP (limits = $0,
        // excess = $4,000). Fallback: 0 + (9,000 - (4,000 - 3,000)) = $8,000 -> Year 2 absorbs $4,000 -> G = $12,000.
        FhsaResponse mixedFallback = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2025))
                .priorRrspTransfersIn(Money.of(9_000))
                .priorAnnualLimitCarryoverB(Money.of(3_000))
                .priorYearEndExcess(Money.of(4_000))
                .build());
        assertThat(mixedFallback.excessTax().participationRoom()).isEqualTo(Money.of(4_000));
        assertThat(mixedFallback.excessTax().yearEndExcess()).isEqualTo(Money.ZERO);
        assertThat(mixedFallback.excessTax().nextLifetimeUsed()).isEqualTo(Money.of(12_000));
    }

    @Test
    void rejectsTransactionsDatedAfterDateOfDeathAndAllowsOnDateOfDeath() {
        var death = LocalDate.parse("2026-06-15");

        // Transactions on the date of death are allowed
        FhsaResponse onDeath = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .birthDate(LocalDate.parse("1995-01-01"))
                .firstOpenedYear(Year.of(2026))
                .dateOfDeath(death)
                .contributions(List.of(Contribution.builder()
                        .date(death)
                        .amount(Money.of(4_000))
                        .build()))
                .transfersFromRrsp(List.of(TransferFromRrsp.builder()
                        .date(death)
                        .amount(Money.of(1_000))
                        .build()))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(death)
                        .amount(Money.of(500))
                        .type(Withdrawal.Type.TAXABLE)
                        .build()))
                .build());
        assertThat(onDeath.t4Fhsa().contributions()).isEqualTo(Money.of(4_000));

        // Transactions after the date of death (including in the same month) are rejected
        assertThat(errors(FhsaRequest.builder()
                        .year(Year.of(2026))
                        .province(Province.ON)
                        .birthDate(LocalDate.parse("1995-01-01"))
                        .firstOpenedYear(Year.of(2026))
                        .dateOfDeath(death)
                        .contributions(List.of(Contribution.builder()
                                .date(LocalDate.parse("2026-06-16"))
                                .amount(Money.of(1_000))
                                .build()))
                        .transfersFromRrsp(List.of(TransferFromRrsp.builder()
                                .date(LocalDate.parse("2026-06-20"))
                                .amount(Money.of(1_000))
                                .build()))
                        .withdrawals(List.of(Withdrawal.builder()
                                .date(LocalDate.parse("2026-07-01"))
                                .amount(Money.of(500))
                                .type(Withdrawal.Type.TAXABLE)
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("contributions[0].date", "must not be after the date of death"),
                        error("transfersFromRrsp[0].date", "must not be after the date of death"),
                        error("withdrawals[0].date", "must not be after the date of death"));

        // Direct validator null-safety
        var validator = new TransactionsNotAfterDeath.FhsaValidator();
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid(FhsaRequest.builder().year(Year.of(2026)).build(), null))
                .isTrue();
    }

    @Test
    void fhsaRequestConstraintBranches() {
        var noYear =
                FhsaRequest.builder().birthDate(LocalDate.parse("1995-01-01")).build();
        assertThat(noYear.isFrom2023()).isTrue();
        assertThat(noYear.isValidFirstOpenedYear()).isTrue();
        assertThat(noYear.isValidFirstQualifyingWithdrawalYear()).isTrue();
        assertThat(noYear.isOpenedWhenActive()).isTrue();
        assertThat(noYear.isNoPriorBalancesInFirstYear()).isTrue();
        assertThat(noYear.isDatedInTheYear()).isTrue();
        assertThat(noYear.withFirstOpenedYear(Year.of(2023)).isValidFirstOpenedYear())
                .isTrue();
        assertThat(noYear.withFirstOpenedYear(Year.of(2022)).isValidFirstOpenedYear())
                .isFalse();
        assertThat(noYear.withFirstOpenedYear(Year.of(2024))
                        .withFirstQualifyingWithdrawalYear(Year.of(2024))
                        .isValidFirstQualifyingWithdrawalYear())
                .isTrue();
        assertThat(noYear.withFirstQualifyingWithdrawalYear(Year.of(2024)).isValidFirstQualifyingWithdrawalYear())
                .isFalse();
        assertThat(noYear.withFirstOpenedYear(Year.of(2024))
                        .withFirstQualifyingWithdrawalYear(Year.of(2023))
                        .isValidFirstQualifyingWithdrawalYear())
                .isFalse();
        assertThat(noYear.withYear(Year.of(2025))
                        .withFirstOpenedYear(Year.of(2024))
                        .withFirstQualifyingWithdrawalYear(Year.of(2026))
                        .isValidFirstQualifyingWithdrawalYear())
                .isFalse();

        // Exercise every prior-balance clause in isOpenedWhenActive() and isNoPriorBalancesInFirstYear()
        var one = Money.of(1);
        var zero = Money.ZERO;
        var unopened = noYear.withYear(Year.of(2026));
        var firstYear = unopened.withFirstOpenedYear(Year.of(2026));
        var cases = List.of(
                unopened.withTransfersFromRrsp(List.of(TransferFromRrsp.builder()
                        .date(LocalDate.parse("2026-01-02"))
                        .amount(one)
                        .build())),
                unopened.withWithdrawals(List.of(Withdrawal.builder()
                        .date(LocalDate.parse("2026-01-02"))
                        .amount(one)
                        .type(Withdrawal.Type.TAXABLE)
                        .build())),
                unopened.withFhsaCarryforward(one),
                unopened.withParticipationRoomCarryforward(one),
                unopened.withUnusedReParticipationRoom(one),
                unopened.withPriorYearEndExcess(one),
                unopened.withPriorAnnualLimitCarryoverB(one),
                unopened.withPriorTotalAnnualLimits(one),
                unopened.withPriorTotalDeductions(one),
                unopened.withUnusedContributions(one),
                unopened.withPriorPostQualifyingContributions(one),
                unopened.withPriorRrspTransfersIn(one),
                unopened.withPriorDesignatedTransfersOut(one),
                unopened.withPriorRrspTransferOffsetF(one),
                unopened.withPriorYearCarryforward(one),
                unopened.withPriorContributions(one),
                unopened.withPriorDesignatedWithdrawals(one),
                unopened.withPriorLifetimeUsed(one));
        assertThat(cases).allSatisfy(r -> assertThat(r.isOpenedWhenActive()).isFalse());
        assertThat(unopened.withParticipationRoomCarryforward(zero)
                        .withPriorContributions(zero)
                        .withPriorLifetimeUsed(zero)
                        .isOpenedWhenActive())
                .isTrue();

        var firstYearCases = List.of(
                firstYear.withFhsaCarryforward(one),
                firstYear.withParticipationRoomCarryforward(one),
                firstYear.withUnusedReParticipationRoom(one),
                firstYear.withPriorYearEndExcess(one),
                firstYear.withPriorAnnualLimitCarryoverB(one),
                firstYear.withPriorTotalAnnualLimits(one),
                firstYear.withPriorTotalDeductions(one),
                firstYear.withUnusedContributions(one),
                firstYear.withPriorPostQualifyingContributions(one),
                firstYear.withPriorRrspTransfersIn(one),
                firstYear.withPriorDesignatedTransfersOut(one),
                firstYear.withPriorRrspTransferOffsetF(one),
                firstYear.withPriorYearCarryforward(one),
                firstYear.withPriorContributions(one),
                firstYear.withPriorDesignatedWithdrawals(one),
                firstYear.withPriorLifetimeUsed(one));
        assertThat(firstYearCases)
                .allSatisfy(r -> assertThat(r.isNoPriorBalancesInFirstYear()).isFalse());
        assertThat(firstYear
                        .withParticipationRoomCarryforward(zero)
                        .withPriorContributions(zero)
                        .withPriorLifetimeUsed(zero)
                        .isNoPriorBalancesInFirstYear())
                .isTrue();
    }
}
