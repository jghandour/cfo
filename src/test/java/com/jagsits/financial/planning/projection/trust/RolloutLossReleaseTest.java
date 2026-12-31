package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;
import static org.mockito.Mockito.mock;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.projection.PlanProjection;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * A rollout's suspended loss where the beneficiary dies with no heir to the shares: their estate holds them (ITA s.
 * 70(5)(b), no spouse to take them, s. 70(6)), and the loss stays suspended while the estate is affiliated with the
 * trust (s. 40(3.4)(b)(i)), as the capital property calculator answers the request the projection makes of it
 * (TradeRecord.rolloutLossRealized). Worked from the Act before the engine ran (2026-11-14). The plan can't express the
 * facts that affiliate the estate (s. 251.1(1)(h) reads contributors connected by blood, (4)(d)(iv), and a third person
 * among both trusts' majority-interest beneficiaries), so they come as the run's affiliations would give them.
 */
class RolloutLossReleaseTest implements WithAssertions {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final CapitalPropertyCalculator calculator = PlanningTestUtils.capitalPropertyCalculator();

    private static final TrustId TRUST = TrustId.of("family-trust");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId FATHER = PersonId.of("father");
    private static final PersonId SISTER = PersonId.of("sister");
    private static final LocalDate ROLLOUT = LocalDate.parse("2027-03-31");
    private static final LocalDate DEATH = LocalDate.parse("2028-12-31");
    private static final String OPCO = "opco";

    /** Sam, unmarried, dies December 31, 2028: no heir (findHeir), so his estate takes the shares. */
    @Test
    void theEstateTakesTheSharesOfABeneficiaryWithNoHeir() throws Exception {
        var plan = dated();

        assertThat(plan.events().getDeath(SAM)).isEqualTo(DEATH);
        assertThat(TrustYears.takers(SAM, plan)).containsExactly(Map.entry(SAM, Associations.estateOf(SAM)));
    }

    /**
     * From 2029 Sam's estate owns the shares the trust distributed him. Sam is the estate's contributor (s. 251.1(3):
     * his property passed to it); his father, the family trust's, connected to him by blood, is deemed affiliated with
     * him ((4)(d)(iv)); his sister, the estate's heir and from 2029 the family trust's majority-interest beneficiary,
     * is affiliated with herself ((4)(a)), a majority-interest beneficiary of each: (h)(i), the two trusts are
     * affiliated. Through the plan's last year a person affiliated with the trust owns the shares, so no 30-day period
     * of (b)(i) begins: the loss stays suspended.
     */
    @Test
    void anEstateAffiliatedWithTheTrustKeepsTheLossSuspended() {
        assertThat(realized(true)).isEmpty();
    }

    /**
     * The same, but the estate's heir is a charity, no beneficiary of the family trust: no majority-interest
     * beneficiary of the estate is affiliated with one of the family trust's, (h)(i) to (iii) fail and the estate isn't
     * affiliated with it. From the death a 30-day period begins throughout which neither the trust nor one affiliated
     * with it owns the shares: the loss is the trust's immediately before it, at 2028's end.
     */
    @Test
    void anEstateNotAffiliatedWithTheTrustReleasesTheLoss() {
        assertThat(realized(false)).singleElement().satisfies(r -> {
            assertThat(r.date()).isEqualTo(DEATH);
            assertThat(r.loss()).isEqualTo(Money.of("10000"));
        });
    }

    /**
     * Sam held no OpCo shares as entered: he received them on the trust's rollout. His death passes them to his estate
     * all the same (s. 70(5)(b)), so the estate holding them is his: the estate's facts (its contributor, s. 251.1(3),
     * and its majority-interest beneficiaries) can be given for s. 251.1(1)(h) only if Associations names him.
     */
    @Test
    void theEstateOfARolloutsBeneficiaryIsTheirs() throws Exception {
        var plan = dated();
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(mock(AssociationCalculator.class))
                .corporations(plan.request().getCorporations())
                .events(plan.events())
                .individuals(plan.request().getTaxpayers().stream()
                        .map(Taxpayer::getId)
                        .toList())
                .shareholders(Shareholders.of(plan.request().getTrusts()))
                .prescribedRateOn(_ -> Rate.ZERO)
                .opening(plan.timeline().getStartYear())
                .build());

        assertThat(associations.deceasedOf(Associations.estateOf(SAM))).contains(SAM);
    }

    /** The $10,000 loss suspended at the rollout, as the calculator realizes it through 2030. */
    private List<CapitalPropertyResponse.Realization> realized(boolean estateAffiliated) {
        PartyId estate = Associations.estateOf(SAM);
        var shares =
                PropertyTrades.distributed(AccountId.of("rollout opco sam"), SAM, OPCO, ROLLOUT, Map.of(SAM, estate));
        var trades = new TradeRecord(
                affiliation(estateAffiliated),
                Map.of(),
                new RequestCache<CapitalPropertyRequest, CapitalPropertyResponse>(calculator::calculate, 4),
                CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                        .file()
                        .getSuperficialLossPeriodDays());
        return trades.rolloutLossRealized(TRUST, shares, OPCO, ROLLOUT, Money.of("10000"), Year.of(2030));
    }

    /**
     * Sam the family trust's majority-interest beneficiary while he lives, his father its contributor; from 2029 his
     * sister its majority-interest beneficiary and, where {@code estateAffiliated}, his estate's too, Sam its
     * contributor, connected to his father by blood.
     */
    private static Affiliation affiliation(boolean estateAffiliated) {
        PartyId estate = Associations.estateOf(SAM);
        return new Affiliation() {
            @Override
            public Set<PartyId> of(PartyId party, Year year) {
                return Set.of(party);
            }

            @Override
            public CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
                boolean after = year.isAfter(Year.from(DEATH));
                var trusts = new ArrayList<CapitalPropertyRequest.TrustBeneficiaries>();
                trusts.add(CapitalPropertyRequest.TrustBeneficiaries.builder()
                        .trustId(TRUST)
                        .majorityInterestBeneficiaryIds(List.of(after ? SISTER : SAM))
                        .contributorIds(List.of(FATHER))
                        .build());
                if (after) {
                    trusts.add(CapitalPropertyRequest.TrustBeneficiaries.builder()
                            .trustId(estate.findTrust().orElseThrow())
                            .majorityInterestBeneficiaryIds(estateAffiliated ? List.of(SISTER) : List.of())
                            .contributorIds(List.of(SAM))
                            .build());
                }
                return CapitalPropertyRequest.YearAffiliations.builder()
                        .year(year)
                        .trusts(trusts)
                        .connectedIndividuals(List.of(CapitalPropertyRequest.ConnectedIndividuals.builder()
                                .first(FATHER)
                                .second(SAM)
                                .build()))
                        .build();
            }

            @Override
            public Optional<LocalDate> findDateOfDeath(PersonId person) {
                return person.equals(SAM) ? Optional.of(DEATH) : Optional.empty();
            }
        };
    }

    private DatedPlan dated() throws Exception {
        return dated(PLAN);
    }

    private DatedPlan dated(String plan) throws Exception {
        var request = Json.mapper().readValue(plan, ProjectionRequest.class);
        // The engine's own dating (PlanProjection#dated), the only maker of a DatedPlan.
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        return projection.dated(request, RunInputs.PLAN);
    }

    private static final String PLAN = """
            {
              "startDate": "2026-01-01",
              "people": [
                {"_type": "TAXPAYER", "id": "sam", "name": "Sam", "birthDate": "1980-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 48}
              ],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
              "budget": {"ageBasisPersonId": "sam"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "sam", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "corporations": [
                {"id": "opco", "name": "OpCo",
                 "shareholders": [{"holderId": "family-trust",
                                   "holdings": [{"shareClassId": "common", "shares": 100}]}],
                 "shareClasses": [{"id": "common", "_type": "COMMON"}],
                 "accounts": [{"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0,
                   "annualReturnRate": 0}]}
              ],
              "trusts": [
                {"id": "family-trust", "name": "Family trust", "created": "2026-01-01",
                 "beneficiaries": [{"beneficiaryId": "sam"}],
                 "rollout": {"date": "2027-03-31", "distributions": [{"personId": "sam", "share": 1}]},
                 "contributions": []}
              ]
            }
            """;
}
