package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.projection.PlanProjection;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * s. 251.1(3) "contributor": one who "has at any time made a loan" to the trust, but not a loan at a reasonable rate by
 * one who "deals at arm's length with the trust at that time and is not immediately after that time a majority-interest
 * beneficiary": judged on the loan's day, whatever comes after. Worked from the Act before the engine ran (2026-11-14).
 * Alex lends the family trust $100,000 at an arm's length rate on January 1, 2026; Sam is its only beneficiary.
 */
class TrustContributorsTest implements WithAssertions {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    private static final TrustId TRUST = TrustId.of("family-trust");
    private static final PersonId ALEX = PersonId.of("alex");

    /**
     * Alex and Sam marry in 2028. On the loan's day Alex is related to no beneficiary (s. 251(1)(b), (6)), so deals at
     * arm's length with the trust, and is no beneficiary: the loan makes him no contributor, in 2029 as in 2026.
     */
    @Test
    void aLenderAtArmsLengthThenStaysOutAfterMarryingABeneficiary() throws Exception {
        var relationship = """
                {"_type": "UNION", "personIds": ["alex", "sam"], "startDate": "2028-06-01"}""";

        assertThat(contributors(relationship, Year.of(2026))).isEmpty();
        assertThat(contributors(relationship, Year.of(2029))).isEmpty();
    }

    /**
     * Alex and Sam, married from 2000, separate in 2026 and divorce on January 1, 2027. On the loan's day they are
     * married, so related (s. 251(6)(b)): not at arm's length, and the loan makes Alex a contributor, who "has at any
     * time made" it, in 2029 too.
     */
    @Test
    void aLenderRelatedThenStaysAContributorAfterTheDivorce() throws Exception {
        var relationship = """
                {"_type": "UNION", "personIds": ["alex", "sam"], "startDate": "2000-01-01", "endDate": "2026-06-01",
                 "divorceDate": "2027-01-01"}""";

        assertThat(contributors(relationship, Year.of(2029))).containsExactly(ALEX);
    }

    /**
     * The trust's one beneficiary is HoldCo, which Alex controls (related, s. 251(2)(b)(i)): a person not dealing at
     * arm's length with Alex is beneficially interested in the trust (s. 251(1)(b)), so on the loan's day Alex doesn't
     * deal at arm's length with it, and the loan makes him a contributor. Whether he deals at arm's length with HoldCo
     * is the association calculator's answer (Affiliation.isNotAtArmsLengthOn), given here.
     */
    @Test
    void aLenderControllingACorporateBeneficiaryIsAContributor() throws Exception {
        var plan = PLAN.replace("RELATIONSHIP", "")
                .replace(
                        "\"beneficiaries\": [{\"beneficiaryId\": \"sam\"}]",
                        "\"beneficiaries\": [{\"beneficiaryId\": \"holdco\"}]")
                .replace("\"corporations\": [", HOLDCO);
        Affiliation controlsHoldCo = new Affiliation() {
            @Override
            public Set<PartyId> of(PartyId party, Year year) {
                return Set.of(party);
            }

            @Override
            public boolean isNotAtArmsLengthOn(PersonId person, CorporationId corporation, LocalDate day) {
                return person.equals(ALEX) && corporation.equals(CorporationId.of("holdco"));
            }
        };

        assertThat(contributors(plan, controlsHoldCo, Year.of(2026))).containsExactly(ALEX);
    }

    private List<PartyId> contributors(String relationship, Year year) throws Exception {
        return contributors(PLAN.replace("RELATIONSHIP", relationship), (party, _) -> Set.of(party), year);
    }

    private List<PartyId> contributors(String json, Affiliation affiliation, Year year) throws Exception {
        var request = Json.mapper().readValue(json, ProjectionRequest.class);
        // The engine's own dating (PlanProjection#dated), the only maker of a DatedPlan.
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        var plan = projection.dated(request, RunInputs.PLAN);
        return TrustAffiliations.of(affiliation, plan).facts(year, List.of()).getTrusts().stream()
                .filter(t -> t.getTrustId().equals(TRUST))
                .map(CapitalPropertyRequest.TrustBeneficiaries::getContributorIds)
                .findFirst()
                .orElseThrow();
    }

    private static final String HOLDCO = """
            "corporations": [
                {"id": "holdco", "name": "HoldCo",
                 "shareholders": [{"holderId": "alex", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                 "shareClasses": [{"id": "common", "_type": "COMMON"}],
                 "accounts": [{"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 0,
                   "annualReturnRate": 0}]},
            """;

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
              "relationships": [RELATIONSHIP],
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
                 "contributions": [{"_type": "LOAN", "id": "loan-1", "contributorId": "alex", "date": "2026-01-01", "amount": 100000,
                   "corporationId": "opco", "interestRate": 0.02, "interestAtArmsLength": true}]}
              ]
            }
            """;
}
