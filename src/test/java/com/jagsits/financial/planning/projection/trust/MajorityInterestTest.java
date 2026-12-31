package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.investment.Affiliation;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.projection.PlanProjection;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import java.time.Year;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** s. 251.1(3), worked from the Act before the engine ran. */
class MajorityInterestTest implements WithAssertions {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");
    private static final PersonId KIT = PersonId.of("kit");

    /**
     * Alex's alter ego trust: Alex has its income interest only, Sam (Alex's spouse: a plan's two taxpayers given no
     * relationship) and Kit (an adult dependant) its capital, their values left out (an equal share each, the
     * convention). Sam dies on December 31, 2026. From January 1 to the death: Alex holds all the income interests
     * ((3)(a)), and Sam with them, Alex's spouse and so affiliated (s. 251.1(1)(a)); Kit's capital interest is 50%, not
     * more than 50% ((3)(b)), and Kit is affiliated with neither (individuals only with a spouse). After the death, the
     * rest of December 31 and so a time in 2026, Sam's interest is gone and Kit's is all the capital interests: Kit is
     * one then ("of a trust at any time ... at that time"), so the trust and Kit are affiliated in 2026 (s.
     * 251.1(1)(g)(i)), which s. 40(3.4) reads for a loss on the trust's disposition where Kit acquires the property.
     * Before the fix Kit was one only from 2027. Worked from the Act before the engine ran with Sam not Alex's spouse
     * and Alex holding no capital interest; the plan made them spouses and gave Alex a capital interest by default, so
     * the case was set as the plan reads it and worked again from the Act.
     */
    @Test
    void aSurvivorIsOneAfterADecember31Death() throws Exception {
        var plan = dated(PLAN);
        var trust = plan.request().getTrusts().getFirst();

        assertThat(MajorityInterest.in(trust, Year.of(2026), plan)).containsExactlyInAnyOrder(ALEX, SAM, KIT);
        assertThat(MajorityInterest.in(trust, Year.of(2027), plan)).containsExactlyInAnyOrder(ALEX, KIT);
    }

    /**
     * s. 251.1(3) "majority-interest group of beneficiaries", worked from the Act before the engine ran, on the plan
     * above: in 2026, Alex alone holds all the income interests, so he is a group of one; Sam's and Kit's capital
     * interests are half each, so neither alone is more than half and together they are, a group of two; after Sam's
     * December 31 death, Kit's are all of them, a group of one. In 2027 Alex and Kit, each alone.
     */
    @Test
    void itsGroupsOfBeneficiaries() throws Exception {
        var plan = dated(PLAN);
        var trust = plan.request().getTrusts().getFirst();

        assertThat(MajorityInterest.groups(trust, Year.of(2026), plan))
                .containsExactlyInAnyOrder(Set.of(ALEX), Set.of(SAM, KIT), Set.of(KIT));
        assertThat(MajorityInterest.groups(trust, Year.of(2027), plan))
                .containsExactlyInAnyOrder(Set.of(ALEX), Set.of(KIT));
    }

    /**
     * s. 251.1(1)(h), worked from the Act before the engine ran: Sam transfers an account to a family trust for Kit
     * (Alex's and Sam's child, a dependant with no parent given) in 2026, so Sam is its contributor; Alex is the alter
     * ego trust's, its settlor. The contributors are spouses ((a)), and Kit is a majority-interest beneficiary of both
     * (of the family trust by (4)(d)(i), of the alter ego trust after Sam's death): the two trusts are affiliated by
     * (h)(i). Each pair of the three is connected (s. 251(6): marriage, blood).
     */
    @Test
    void twoTrustsAffiliatedByTheirContributors() throws Exception {
        var plan = dated(TWO_TRUSTS);
        var affiliation = TrustAffiliations.of(
                new Affiliation() {
                    @Override
                    public Set<PartyId> of(PartyId party, Year year) {
                        return Set.of(party);
                    }
                },
                plan);
        var facts = affiliation.facts(Year.of(2026), List.of());
        assertThat(facts.getTrusts())
                .extracting(t -> t.getTrustId().toString(), t -> t.getContributorIds())
                .containsExactlyInAnyOrder(
                        tuple("alter-ego-trust", List.of(ALEX)), tuple("family-trust", List.of(SAM)));
        assertThat(facts.getConnectedIndividuals()).hasSize(3);
        assertThat(affiliation.of(TrustId.of("alter-ego-trust"), Year.of(2026))).contains(TrustId.of("family-trust"));
    }

    /**
     * s. 251.1(3) "a person whose interest as a beneficiary, if any": Alex's alter ego trust, Alex its only beneficiary
     * (income and capital); Sam, his wife since 2000, living apart from him since June 30, 2022 and not divorced, has
     * no interest, but hers "if any" (none) with Alex's, her spouse's ((1)(a): a marriage ends with a divorce or a death),
     * is all of it: she is one in 2026, as Alex is. Worked from the Act before the engine ran.
     */
    @Test
    void aSeparatedMarriedSpouseOfTheBeneficiaryIsOne() throws Exception {
        var plan = dated(SEPARATED);
        var trust = plan.request().getTrusts().getFirst();

        assertThat(MajorityInterest.in(trust, Year.of(2026), plan)).containsExactlyInAnyOrder(ALEX, SAM);
    }

    private static final String SEPARATED = """
            {
              "startDate": "2026-01-01",
              "people": [
                {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1950-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 80},
                {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1960-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 80}
              ],
              "relationships": [
                {"_type": "UNION", "personIds": ["p1", "p2"], "startDate": "2000-01-01", "endDate": "2022-06-30"}
              ],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
              "budget": {"ageBasisPersonId": "p1"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "trusts": [
                {"id": "alter-ego-trust", "name": "Alter ego trust", "trustType": "ALTER_EGO_TRUST",
                 "settlorId": "p1", "created": "2020-01-01",
                 "beneficiaries": [{"beneficiaryId": "p1"}]}
              ]
            }
            """;

    /**
     * A discretionary family trust's deceased taxpayer, unborn dependant, and closed corporation are not majority-
     * interest beneficiaries when they don't exist in the year; a dependant born mid-year becomes one on their birth
     * date (ITA s. 251.1(3) "at that time").
     */
    @Test
    void familyTrustExcludesDeceasedAndUnbornAndIncludesMidYearBirth() throws Exception {
        var plan = dated(FAMILY_TRUST_LIFE_DATES);
        var trust = plan.request().getTrusts().getFirst();

        // 2026: Sam is alive (dies 2026-12-31) with living spouse Alex, Kid is unborn, HoldCo closes 2026-12-31.
        assertThat(MajorityInterest.in(trust, Year.of(2026), plan))
                .containsExactlyInAnyOrder(PersonId.of("p1"), PersonId.of("p2"), CorporationId.of("holdco"));
        // 2027: Sam is dead (neither Sam nor widow Alex holds an interest), HoldCo is closed, Kid is born mid-year.
        assertThat(MajorityInterest.in(trust, Year.of(2027), plan)).containsExactly(PersonId.of("kid"));
    }

    private DatedPlan dated(String json) throws Exception {
        var request = Json.mapper().readValue(json, ProjectionRequest.class);
        // The engine's own dating (PlanProjection#dated), the only maker of a DatedPlan.
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        return projection.dated(request, RunInputs.PLAN);
    }

    private static final String FAMILY_TRUST_LIFE_DATES = """
            {
              "startDate": "2026-01-01",
              "supporterIds": [],
              "people": [
                {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1950-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 80},
                {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1960-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 66},
                {"_type": "DEPENDANT", "id": "kid", "name": "Kid", "birthDate": "2027-06-15"}
              ],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
              "budget": {"ageBasisPersonId": "p1"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "corporations": [
                {"id": "holdco", "name": "HoldCo", "closes": {"_type": "DATE", "date": "2026-12-31"},
                 "shareholders": [{"holderId": "p1"}],
                 "accounts": [{"id": "hc-cash", "name": "Cash", "_type": "CHEQUING", "balance": 0,
                               "annualReturnRate": 0}]}
              ],
              "trusts": [
                {"id": "family-trust", "name": "Family trust", "created": "2026-01-01",
                 "beneficiaries": [
                   {"beneficiaryId": "p2"},
                   {"beneficiaryId": "kid"},
                   {"beneficiaryId": "holdco"}
                 ]}
              ]
            }
            """;

    private static final String TWO_TRUSTS = """
            {
              "startDate": "2026-01-01",
              "supporterIds": [],
              "people": [
                {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1950-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 80},
                {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1960-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 66},
                {"_type": "DEPENDANT", "id": "kit", "name": "Kit", "birthDate": "2000-01-01"}
              ],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
              "budget": {"ageBasisPersonId": "p1"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0,
                 "annualReturnRate": 0},
                {"id": "sam-broker", "name": "Broker", "_type": "NON_REGISTERED", "ownerId": "p2"}
              ],
              "trusts": [
                {"id": "alter-ego-trust", "name": "Alter ego trust", "trustType": "ALTER_EGO_TRUST",
                 "settlorId": "p1", "created": "2020-01-01",
                 "beneficiaries": [
                   {"beneficiaryId": "p1", "capital": false},
                   {"beneficiaryId": "p2", "income": false},
                   {"beneficiaryId": "kit", "income": false}
                 ]},
                {"id": "family-trust", "name": "Family trust", "created": "2026-03-01",
                 "beneficiaries": [{"beneficiaryId": "kit"}],
                 "transfers": [{"fromAccountId": "sam-broker"}]}
              ]
            }
            """;

    private static final String PLAN = """
            {
              "startDate": "2026-01-01",
              "supporterIds": [],
              "people": [
                {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1950-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 80},
                {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1960-01-01",
                 "retirementDate": "2026-01-01", "lifeExpectancy": 66},
                {"_type": "DEPENDANT", "id": "kit", "name": "Kit", "birthDate": "2000-01-01"}
              ],
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
              "budget": {"ageBasisPersonId": "p1"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0,
                 "annualReturnRate": 0}
              ],
              "trusts": [
                {"id": "alter-ego-trust", "name": "Alter ego trust", "trustType": "ALTER_EGO_TRUST",
                 "settlorId": "p1", "created": "2020-01-01",
                 "beneficiaries": [
                   {"beneficiaryId": "p1", "capital": false},
                   {"beneficiaryId": "p2", "income": false},
                   {"beneficiaryId": "kit", "income": false}
                 ]}
              ]
            }
            """;
}
