package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.projection.PlanProjection;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * s. 75(2)'s share of the trust's holding, as the projection asks the spousal attribution calculator for it
 * (holdingShareReached) and applies it to an amount: held exactly, the amount it gives rounded once at the cent.
 */
class ReversionaryShareTest implements WithAssertions {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    /**
     * Alex gives the family trust $100,000 on condition that Alex determines who receives it (s. 75(2)(a)(ii): "pass to
     * persons to be determined by the person") and Sam $1,100,000, together buying its OpCo shares. Sam is the trust's
     * beneficiary with an interest in its capital (the plan's default), so the trust holds Sam's gift on condition that
     * it may revert to the person it was received from (s. 75(2)(a)(i)). Both live and are resident in Canada on the
     * day: s. 75(2) makes 100,000 / 1,200,000, 1/12, of the holding Alex's and 1,100,000 / 1,200,000, 11/12, Sam's. Of a $1,800,000.06 loss on the shares, 1/12 is $150,000.005 exactly: $150,000.01, the part deemed
     * Alex's (TrustYears' released loss). Through the share at sixteen places (0.0833333333333333) times the loss at
     * ten, the old path, it fell under the half: $150,000.00.
     */
    @Test
    void aShareOfTheHoldingIsAppliedExactly() throws Exception {
        var request = Json.mapper().readValue(PLAN, ProjectionRequest.class);
        // The engine's own dating (PlanProjection#dated), the only maker of a DatedPlan.
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        var plan = projection.dated(request, RunInputs.PLAN);
        var trust = request.getTrusts().getFirst();

        var shares =
                ContributedProperty.reversionary(trust, CorporationId.of("opco"), LocalDate.parse("2027-06-30"), plan);

        Ratio twelfth = Ratio.of(BigDecimal.ONE, new BigDecimal("12"));
        assertThat(shares)
                .containsEntry(PersonId.of("alex"), twelfth)
                .containsEntry(PersonId.of("sam"), Ratio.of(new BigDecimal("11"), new BigDecimal("12")));
        Money loss = Money.of("1800000.06");
        assertThat(loss.times(twelfth)).isEqualTo(Money.of("150000.01"));
        assertThat(loss.times(Rate.of(twelfth)).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .isEqualTo(Money.of("150000.00"));
    }

    private static final String PLAN = """
            {
              "startDate": "2026-01-01",
              "supporterIds": [],
              "people": [
                {"_type": "TAXPAYER", "id": "alex", "name": "Alex", "birthDate": "1970-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 70},
                {"_type": "TAXPAYER", "id": "sam", "name": "Sam", "birthDate": "1970-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 70}
              ],
              "relationships": [],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
              "budget": {"ageBasisPersonId": "alex"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "alex", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "corporations": [
                {"id": "opco", "name": "OpCo",
                 "shareholders": [{"holderId": "family-trust", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                 "shareClasses": [{"id": "common", "_type": "COMMON"}],
                 "accounts": [{"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0,
                   "annualReturnRate": 0}]}
              ],
              "trusts": [
                {"id": "family-trust", "name": "Family trust", "created": "2026-01-01",
                 "beneficiaries": [{"beneficiaryId": "sam"}],
                 "contributions": [
                   {"_type": "GIFT", "id": "gift-1", "contributorId": "alex", "date": "2026-01-01", "amount": 100000,
                    "corporationId": "opco", "contributorDetermines": true},
                   {"_type": "GIFT", "id": "gift-2", "contributorId": "sam", "date": "2026-01-01", "amount": 1100000,
                    "corporationId": "opco"}]}
              ]
            }
            """;
}
