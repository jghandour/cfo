package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.registered.FhsaTestUtils.calculate;

import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest.Contribution;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest.Withdrawal;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The FHSA calculator at whole cases worked by hand from the law before the engine ran, each with its working (ITA s.
 * 146.6(1), 207.01(1), 207.021; T1 Schedule 15, RC728 Schedule A). Each asserts the figures its working gives.
 */
class FhsaWorkedExamplesTest implements WithAssertions {

    /**
     * Written for a defect found: the engine floored the bracket (E − F) of the annual FHSA limit's (b) at nil.
     *
     * <p>Sam opened an FHSA in 2025 with $5,000 transferred from an RRSP (s. 146(16)(a.2)) and contributed nothing
     * else; 2025's limit was nil and 2026's carryforward is the least of $8,000 and (b) − (a) = $3,000 − $0, $3,000. In
     * 2026 Sam contributes $14,000 on February 2 and, on March 16, transfers $3,000 to an RRSP designated under
     * paragraph (a) of "designated amount" (s. 207.01(1)).
     *
     * <p>s. 146.6(1) "annual FHSA limit": E, the net RRSP-to-FHSA transfer amount at the year's end, $5,000 less the
     * $3,000 designated, $2,000; F, for 2025, the lesser of G − H ($5,000) and $8,000 plus 2025's carryforward:
     * $5,000. (b): $8,000 + $3,000 − ($2,000 − $5,000) = $14,000; s. 257 floors only (b)'s result, and (E − F) is a
     * term inside it, not a formula of its own, so its −$3,000 adds (Schedule 15's line 36, "Line 24 minus line 35",
     * has no floor either). (a): $14,000 + B ($0) − C ($0) = $14,000. The annual limit $14,000. Step 3: the maximum
     * deduction $14,000, available contributions $14,000, all deducted, nothing carried forward; next year's B and
     * carryforward nil.
     *
     * <p>The excess (s. 207.01(1) "excess FHSA amount", RC728 Schedule A): D, the lesser of $8,000 plus the
     * carryforward and $40,000 − G ($5,000), $11,000. February: $14,000 − $11,000 = $3,000; March: $3,000 before the
     * designated transfer, nil after it. Tax at 1% (s. 207.021): $30.00 for each, $60.00 for the year; nil at the
     * year's end. T4FHSA: box 18 $14,000; box 36 $3,000.
     */
    @Test
    void aTransferDesignatedOutOfTheExcessAddsToTheNextLimitThroughEMinusF() {
        var response = calculate(FhsaRequest.builder()
                .year(Year.of(2026))
                .birthDate(day("1995-03-01"))
                .firstOpenedYear(Year.of(2025))
                .fhsaCarryforward(money("3000"))
                .priorRrspTransfersIn(money("5000"))
                .contributions(List.of(Contribution.builder()
                        .date(day("2026-02-02"))
                        .amount(money("14000"))
                        .build()))
                .withdrawals(List.of(Withdrawal.builder()
                        .date(day("2026-03-16"))
                        .amount(money("3000"))
                        .type(Withdrawal.Type.DESIGNATED_TRANSFER)
                        .build()))
                .build());

        var schedule15 = response.schedule15();
        assertThat(schedule15.netRrspToFhsaTransferAmount()).isEqualTo(money("2000"));
        assertThat(schedule15.rrspTransferOffsetF()).isEqualTo(money("5000"));
        assertThat(schedule15.partB()).isEqualTo(money("14000"));
        assertThat(schedule15.partA()).isEqualTo(money("14000"));
        assertThat(schedule15.annualFhsaLimit()).isEqualTo(money("14000"));
        assertThat(schedule15.maxDeduction()).isEqualTo(money("14000"));
        assertThat(schedule15.availableContributions()).isEqualTo(money("14000"));
        assertThat(schedule15.deductionClaimed()).isEqualTo(money("14000"));
        assertThat(schedule15.unusedContributionsCarriedForward()).isEqualTo(money("0"));
        assertThat(schedule15.nextAnnualLimitCarryoverB()).isEqualTo(money("0"));
        assertThat(schedule15.nextFhsaCarryforward()).isEqualTo(money("0"));

        var excess = response.excessTax();
        assertThat(excess.participationRoom()).isEqualTo(money("11000"));
        assertThat(excess.months().stream()
                        .filter(m -> m.highestExcess().isPositive())
                        .map(m -> tuple(m.month().getValue(), m.highestExcess(), m.tax()))
                        .toList())
                .containsExactly(tuple(2, money("3000"), money("30.00")), tuple(3, money("3000"), money("30.00")));
        assertThat(excess.tax()).isEqualTo(money("60.00"));
        assertThat(excess.yearEndExcess()).isEqualTo(money("0"));
        assertThat(excess.nextLifetimeUsed()).isEqualTo(money("16000"));
        assertThat(response.t4Fhsa().contributions()).isEqualTo(money("14000"));
        assertThat(response.t4Fhsa().designatedTransfersOut()).isEqualTo(money("3000"));
    }
}
