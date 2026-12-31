package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.investment.Distributions;
import com.jagsits.financial.planning.projection.PlanProjection;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * ITA s. 75(2) attribution of a trust's investment capital gains and losses ({@link TrustInvestments#attributed}):
 * gains realized on a reversionary transferor's property are deemed theirs in full regardless of capital losses on
 * other holdings in the trust, and paid-out shares are worked against {@code payableCapitalGains} (total gains without
 * s. 75(2) attributed capital losses).
 */
class TrustInvestmentsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId PAT = PersonId.of("pat");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId CASEY = PersonId.of("casey");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final int designatedPersonUnderAge =
            PlanningTestUtils.corporateAttributionRules().getDesignatedPersonUnderAge();

    /**
     * Alex's reversionary property realizes a $10,000 capital gain while another non-reverting holding realizes a
     * $6,000 capital loss (net $4,000 paid out to Sam). Under s. 75(2), Alex's full $10,000 gain is attributed ($4,000
     * via the payout to Sam and $6,000 kept), Sam takes no taxable capital gain, and the trust's own net capital loss
     * ($4,000 - $10,000 = -$6,000) stays on the T3.
     */
    @Test
    void reversionaryGainIsAttributedInFullWhenPartiallyOffsetByNonAttributedLoss() {
        var alex = reverting(ALEX, Money.of(10_000));
        var earned = earned(Money.of(4_000), List.of(alex));
        var payouts = List.of(capitalGainsPayout(SAM, Money.of(4_000)));

        var attributed = TrustInvestments.attributed(payouts, earned, earned);

        assertThat(attributed)
                .extracting(
                        TrustInvestments.Payout::personId,
                        TrustInvestments.Payout::taxpayerId,
                        TrustInvestments.Payout::kept,
                        TrustInvestments.Payout::contributors,
                        TrustInvestments.Payout::capitalGains)
                .containsExactly(
                        tuple(SAM, ALEX, false, true, Money.of(4_000)), tuple(ALEX, ALEX, true, true, Money.of(6_000)));
        assertThat(attributedTo(attributed, ALEX)).isEqualTo(Money.of(10_000));
        assertThat(beneficiaryGains(attributed, SAM)).isEqualTo(Money.ZERO);
    }

    /**
     * Alex's reversionary property realizes a $10,000 capital gain while another non-reverting holding realizes a
     * $15,000 capital loss (net -$5,000, so nothing is paid out). Under s. 75(2), Alex still reports the full $10,000
     * capital gain as kept deemed income rather than having it wiped out to nil.
     */
    @Test
    void reversionaryGainIsAttributedInFullWhenLargerNonAttributedLossErasesNetGains() {
        var alex = reverting(ALEX, Money.of(10_000));
        var earned = earned(Money.of(-5_000), List.of(alex));

        var attributed = TrustInvestments.attributed(List.of(), earned, earned);

        assertThat(attributed)
                .extracting(
                        TrustInvestments.Payout::personId,
                        TrustInvestments.Payout::taxpayerId,
                        TrustInvestments.Payout::kept,
                        TrustInvestments.Payout::contributors,
                        TrustInvestments.Payout::capitalGains)
                .containsExactly(tuple(ALEX, ALEX, true, true, Money.of(10_000)));
    }

    /**
     * Two reversionary transferors realize $10,000 (Alex) and $30,000 (Pat) while non-reverting property realizes a
     * $32,000 loss (net $8,000 paid out to Sam). The $8,000 payout splits proportionally (1:3) between Alex ($2,000)
     * and Pat ($6,000) with nothing shifted to Sam, and kept deemed income brings each to their full s. 75(2) gain.
     */
    @Test
    void multipleReversionaryGainsSplitPayoutProportionallyWithoutShiftingToBeneficiary() {
        var alex = reverting(ALEX, Money.of(10_000));
        var pat = reverting(PAT, Money.of(30_000));
        var earned = earned(Money.of(8_000), List.of(alex, pat));
        var payouts = List.of(capitalGainsPayout(SAM, Money.of(8_000)));

        var attributed = TrustInvestments.attributed(payouts, earned, earned);

        assertThat(attributed)
                .extracting(
                        TrustInvestments.Payout::personId,
                        TrustInvestments.Payout::taxpayerId,
                        TrustInvestments.Payout::kept,
                        TrustInvestments.Payout::contributors,
                        TrustInvestments.Payout::capitalGains)
                .containsExactly(
                        tuple(SAM, ALEX, false, true, Money.of(2_000)),
                        tuple(SAM, PAT, false, true, Money.of(6_000)),
                        tuple(ALEX, ALEX, true, true, Money.of(8_000)),
                        tuple(PAT, PAT, true, true, Money.of(24_000)));
        assertThat(attributedTo(attributed, ALEX)).isEqualTo(Money.of(10_000));
        assertThat(attributedTo(attributed, PAT)).isEqualTo(Money.of(30_000));
        assertThat(beneficiaryGains(attributed, SAM)).isEqualTo(Money.ZERO);
    }

    /**
     * Alex (reversionary) has a $10,000 gain, Pat (reversionary) has a $6,000 loss, and the trust's own non-reverting
     * property has a $5,000 gain (total $9,000; payable gains excluding Pat's s. 75(2) loss = $9,000 - (-$6,000) =
     * $15,000). {@link TrustInvestments#payouts} pays $15,000 to Sam, and {@link TrustInvestments#attributed} computes
     * shares against that same $15,000: $10,000 to Alex, $5,000 to Sam, and Pat's -$6,000 loss kept on Pat's slip.
     */
    @Test
    void paidOutSharesUsePayableGainsExcludingAttributedCapitalLosses() throws Exception {
        var request = Json.mapper().readValue(EQUAL_PLAN, ProjectionRequest.class);
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        var plan = projection.dated(request, RunInputs.PLAN);
        var trust = plan.request().getTrusts().getFirst();

        var alex = reverting(ALEX, Money.of(10_000));
        var pat = reverting(PAT, Money.of(-6_000));
        var earned = earned(Money.of(9_000), List.of(alex, pat));

        var payouts = TrustInvestments.payouts(trust, Year.of(2026), earned, plan, designatedPersonUnderAge);
        var attributed = TrustInvestments.attributed(payouts, earned, earned);

        assertThat(payouts)
                .extracting(TrustInvestments.Payout::personId, TrustInvestments.Payout::capitalGains)
                .containsExactly(tuple(SAM, Money.of(15_000)));
        assertThat(attributed)
                .extracting(
                        TrustInvestments.Payout::personId,
                        TrustInvestments.Payout::taxpayerId,
                        TrustInvestments.Payout::kept,
                        TrustInvestments.Payout::contributors,
                        TrustInvestments.Payout::capitalGains)
                .containsExactly(
                        tuple(SAM, SAM, false, false, Money.of(5_000)),
                        tuple(SAM, ALEX, false, true, Money.of(10_000)),
                        tuple(PAT, PAT, true, true, Money.of(-6_000)));
        assertThat(attributedTo(attributed, ALEX)).isEqualTo(Money.of(10_000));
        assertThat(attributedTo(attributed, PAT)).isEqualTo(Money.of(-6_000));
        assertThat(beneficiaryGains(attributed, SAM)).isEqualTo(Money.of(5_000));
    }

    /**
     * Partial payout (50% of $15,000 payable gains = $7,500) with a year-end payout sale realizing an extra $400 of
     * attributed gain for Alex: the payout splits $5,000 to Alex and $2,500 to Sam, Alex keeps the remaining $5,000
     * plus the $400 sale gain ($5,400 kept, $10,400 total), and Pat keeps the -$6,000 attributed loss.
     */
    @Test
    void partialPayoutAndSaleGainKeepReversionaryAndBeneficiarySharesBalanced() {
        var alexBefore = reverting(ALEX, Money.of(10_000));
        var patBefore = reverting(PAT, Money.of(-6_000));
        var before = earned(Money.of(9_000), List.of(alexBefore, patBefore));
        var alexAfter = reverting(ALEX, Money.of(10_400));
        var after = earned(Money.of(9_400), List.of(alexAfter, patBefore));
        var payouts = List.of(capitalGainsPayout(SAM, Money.of(7_500)));

        var attributed = TrustInvestments.attributed(payouts, before, after);

        assertThat(attributed)
                .extracting(
                        TrustInvestments.Payout::personId,
                        TrustInvestments.Payout::taxpayerId,
                        TrustInvestments.Payout::kept,
                        TrustInvestments.Payout::contributors,
                        TrustInvestments.Payout::capitalGains)
                .containsExactly(
                        tuple(SAM, SAM, false, false, Money.of(2_500)),
                        tuple(SAM, ALEX, false, true, Money.of(5_000)),
                        tuple(ALEX, ALEX, true, true, Money.of(5_400)),
                        tuple(PAT, PAT, true, true, Money.of(-6_000)));
        assertThat(attributedTo(attributed, ALEX)).isEqualTo(Money.of(10_400));
        assertThat(attributedTo(attributed, PAT)).isEqualTo(Money.of(-6_000));
        assertThat(beneficiaryGains(attributed, SAM)).isEqualTo(Money.of(2_500));
    }

    /**
     * Baseline without offsetting losses: Alex has $6,000 attributed capital gains and the trust's own holdings have
     * $4,000 (total $10,000 paid equally to Sam and Casey). Each $5,000 payout attributes $3,000 to Alex and leaves
     * $2,000 to the beneficiary, with nothing kept.
     */
    @Test
    void withoutOffsettingLossesPayoutsSplitExactlyBetweenContributorAndBeneficiaries() {
        var alex = reverting(ALEX, Money.of(6_000));
        var earned = earned(Money.of(10_000), List.of(alex));
        var payouts = List.of(capitalGainsPayout(SAM, Money.of(5_000)), capitalGainsPayout(CASEY, Money.of(5_000)));

        var attributed = TrustInvestments.attributed(payouts, earned, earned);

        assertThat(attributed)
                .extracting(
                        TrustInvestments.Payout::personId,
                        TrustInvestments.Payout::taxpayerId,
                        TrustInvestments.Payout::kept,
                        TrustInvestments.Payout::contributors,
                        TrustInvestments.Payout::capitalGains)
                .containsExactly(
                        tuple(SAM, SAM, false, false, Money.of(2_000)),
                        tuple(SAM, ALEX, false, true, Money.of(3_000)),
                        tuple(CASEY, CASEY, false, false, Money.of(2_000)),
                        tuple(CASEY, ALEX, false, true, Money.of(3_000)));
        assertThat(attributedTo(attributed, ALEX)).isEqualTo(Money.of(6_000));
        assertThat(beneficiaryGains(attributed, SAM)).isEqualTo(Money.of(2_000));
        assertThat(beneficiaryGains(attributed, CASEY)).isEqualTo(Money.of(2_000));
    }

    private static TrustInvestments.Transferred reverting(PersonId transferor, Money realizedGainOrLoss) {
        return TrustInvestments.Transferred.builder()
                .transferor(transferor)
                .reverts(true)
                .fundedBy(Map.of())
                .property(Rate.ONE)
                .fromProperty(Distributions.NONE)
                .fromPropertyRealized(realizedGainOrLoss)
                .attributed(Distributions.NONE)
                .attributedRealized(realizedGainOrLoss)
                .deemedFromProperty(Money.ZERO)
                .deemedAttributed(Money.ZERO)
                .build();
    }

    private static TrustInvestments.Earned earned(Money realized, List<TrustInvestments.Transferred> transferred) {
        return TrustInvestments.Earned.builder()
                .distributions(Distributions.NONE)
                .realized(realized)
                .deemed(Money.ZERO)
                .transferred(transferred)
                .build();
    }

    private static TrustInvestments.Payout capitalGainsPayout(PersonId beneficiary, Money capitalGains) {
        return TrustInvestments.Payout.builder()
                .personId(beneficiary)
                .taxpayerId(beneficiary)
                .toDependant(false)
                .kept(false)
                .contributors(false)
                .interest(Money.ZERO)
                .eligibleDividends(Money.ZERO)
                .nonEligibleDividends(Money.ZERO)
                .capitalGains(capitalGains)
                .build();
    }

    private static Money attributedTo(List<TrustInvestments.Payout> payouts, PersonId contributor) {
        return Money.sum(payouts.stream()
                .filter(p -> p.contributors() && p.taxpayerId().equals(contributor))
                .map(TrustInvestments.Payout::capitalGains)
                .toList());
    }

    private static Money beneficiaryGains(List<TrustInvestments.Payout> payouts, PersonId beneficiary) {
        return Money.sum(payouts.stream()
                .filter(p -> !p.contributors() && p.taxpayerId().equals(beneficiary))
                .map(TrustInvestments.Payout::capitalGains)
                .toList());
    }

    private static final String EQUAL_PLAN = """
            {
              "startDate": "2026-01-01",
              "supporterIds": [],
              "people": [
                {"_type": "TAXPAYER", "id": "alex", "name": "Alex", "birthDate": "1970-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 70},
                {"_type": "TAXPAYER", "id": "sam", "name": "Sam", "birthDate": "1975-01-01",
                 "retirementDate": "2040-01-01", "lifeExpectancy": 85}
              ],
              "relationships": [],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
              "budget": {"ageBasisPersonId": "alex"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "alex", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "corporations": [],
              "trusts": [
                {"id": "family-trust", "name": "Family trust", "created": "2026-01-01",
                 "beneficiaries": [{"beneficiaryId": "sam"}]}
              ]
            }
            """;
}
