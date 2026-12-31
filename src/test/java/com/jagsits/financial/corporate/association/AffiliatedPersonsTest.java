package com.jagsits.financial.corporate.association;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** s. 251.1(1), worked from the Act before the engine ran. */
class AffiliatedPersonsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId JO = PersonId.of("jo");
    private static final CorporationId A = CorporationId.of("a");
    private static final CorporationId B = CorporationId.of("b");
    private static final CorporationId C = CorporationId.of("c");
    private static final PersonId BOB = PersonId.of("bob");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId OPCO2 = CorporationId.of("opco2");

    /**
     * Alex controls A (51 of 100 votes) and Sam B (all): each corporation is affiliated with its controller ((b)(i))
     * and the controller's spouse ((b)(iii)); A and B with each other, each controlled by a person and those persons
     * affiliated, as spouses ((c)(i), (a)). Jo holds 49 of A's votes and controls C, but is affiliated with no one: C
     * is affiliated with Jo only.
     */
    @Test
    void spousesControllingTwoCorporationsAffiliateThem() {
        var response = respond(true);

        assertThat(response.corporations().get(A).controlledBy()).contains(List.of(ALEX));
        assertThat(response.corporations().get(A).affiliatedPersons()).containsExactlyInAnyOrder(ALEX, SAM, B);
        assertThat(response.corporations().get(B).affiliatedPersons()).containsExactlyInAnyOrder(ALEX, SAM, A);
        assertThat(response.corporations().get(C).affiliatedPersons()).containsExactly(JO);
    }

    /** Not spouses, Alex and Sam aren't affiliated (being related is s. 251's, not s. 251.1's): A and B aren't. */
    @Test
    void relatedButNotSpousesAffiliatesNothing() {
        var response = respond(false);

        assertThat(response.corporations().get(A).affiliatedPersons()).containsExactly(ALEX);
        assertThat(response.corporations().get(B).affiliatedPersons()).containsExactly(SAM);
    }

    /**
     * Alex and Sam, not spouses and so not affiliated, hold half of A and half of B each: neither alone controls
     * either, together they control both. (c)(iii) asks of the corporations only that each is "controlled by a group
     * of persons" with each member of each group affiliated with at least one member of the other, and a member is
     * affiliated with themself ((4)(a)): A and B are affiliated. (b)(ii) wants an affiliated group, which this isn't:
     * neither corporation is affiliated with Alex or Sam.
     */
    @Test
    void unaffiliatedGroupControllingTwoCorporationsAffiliatesThem() {
        var period = AssociationRequest.Period.builder()
                .startDate(LocalDate.parse("2026-01-01"))
                .corporations(List.of(
                        shares(A, List.of(ALEX, SAM), List.of(50, 50)), shares(B, List.of(ALEX, SAM), List.of(50, 50))))
                .build();
        var request = AssociationRequest.builder()
                .year(Year.of(2026))
                .individuals(List.of(
                        AssociationRequest.Individual.builder().id(ALEX).build(),
                        AssociationRequest.Individual.builder().id(SAM).build()))
                .corporations(List.of(
                        AssociationRequest.Corporation.builder().id(A).name("A").build(),
                        AssociationRequest.Corporation.builder().id(B).name("B").build()))
                .periods(List.of(period))
                .build();
        var response = new DefaultAssociationCalculator("test").calculate(request);

        assertThat(response.corporations().get(A).affiliatedPersons()).containsExactly(B);
        assertThat(response.corporations().get(B).affiliatedPersons()).containsExactly(A);
        assertThat(response.corporations().get(A).controlledBy()).isEmpty();
    }

    /**
     * Alex and Bob, not affiliated, hold half of Holdco each; Holdco holds 60 of Opco's 100 votes, and Alex and Bob
     * half of Opco2 each. Together they control Holdco, and so Opco, "directly or indirectly" (s. 251.1(3)), and Opco2:
     * the corporations are controlled by one group, each member affiliated with itself in the other ((c)(iii)).
     */
    @Test
    void groupControllingThroughACorporationAffiliatesWhatItControls() {
        var response = respond(
                List.of(ALEX, BOB),
                List.of(
                        shares(HOLDCO, List.of(ALEX, BOB), List.of(50, 50)),
                        shares(OPCO, List.of(HOLDCO), List.of(60)),
                        shares(OPCO2, List.of(ALEX, BOB), List.of(50, 50))));

        assertThat(response.corporations().get(OPCO).affiliatedPersons()).contains(OPCO2, HOLDCO);
        assertThat(response.corporations().get(OPCO).affiliatedPersons()).doesNotContain(ALEX, BOB);
    }

    /**
     * Alex holds 30 of Opco's 100 votes and all of Holdco, which holds 30, and Bob 25: Alex alone controls Opco (60),
     * and Holdco and Bob together do too (55), neither alone. Opco2 (Holdco 30, Bob 25 of 60 votes) is controlled by
     * that same group, so Opco and Opco2 are affiliated, though one person controls Opco.
     */
    @Test
    void groupBesideAControllingPersonStillAffiliates() {
        var response = respond(
                List.of(ALEX, BOB),
                List.of(
                        shares(HOLDCO, List.of(ALEX), List.of(100)),
                        shares(OPCO, List.of(ALEX, HOLDCO, BOB), List.of(30, 30, 25)),
                        shares(OPCO2, List.of(HOLDCO, BOB), List.of(30, 25), 60)));

        assertThat(response.corporations().get(OPCO).affiliatedPersons()).contains(OPCO2);
    }

    /**
     * s. 251.1(1)(g), (4)(d)(i) and (c)(i)/(b)(ii): a trust with discretionary beneficiary Alex controls Opco, and Alex
     * controls Opco2. The trust is affiliated with Alex ((g)(i)) and Opco2 ((g)(ii)), so Opco and Opco2 are affiliated
     * ((c)(i)).
     */
    @Test
    void discretionaryTrustControllingCorporationAffiliatesWithBeneficiarysCorporation() {
        var family = TrustId.of("family");
        var period = AssociationRequest.Period.builder()
                .startDate(LocalDate.parse("2026-01-01"))
                .corporations(List.of(
                        shares(OPCO, List.of(family), List.of(100)), shares(OPCO2, List.of(ALEX), List.of(100))))
                .build();
        var request = AssociationRequest.builder()
                .year(Year.of(2026))
                .individuals(
                        List.of(AssociationRequest.Individual.builder().id(ALEX).build()))
                .trusts(List.of(AssociationRequest.Trust.builder()
                        .id(family)
                        .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                                .id(ALEX)
                                .discretionary(true)
                                .build()))
                        .build()))
                .corporations(List.of(
                        AssociationRequest.Corporation.builder()
                                .id(OPCO)
                                .name("Opco")
                                .build(),
                        AssociationRequest.Corporation.builder()
                                .id(OPCO2)
                                .name("Opco2")
                                .build()))
                .periods(List.of(period))
                .build();
        var response = new DefaultAssociationCalculator("test").calculate(request);

        assertThat(response.corporations().get(OPCO).affiliatedPersons()).containsExactlyInAnyOrder(family, OPCO2);
        assertThat(response.corporations().get(OPCO2).affiliatedPersons())
                .containsExactlyInAnyOrder(ALEX, family, OPCO);
    }

    /**
     * s. 251.1(3) majority-interest beneficiary pooling with affiliated spouse and s. 251.1(1)(h)/(4)(d)(iv) connected
     * contributors: fixed trust T1 (Alex 30%, spouse Sam 30%, Jo 40%; contributor Alex) controls Opco; fixed trust T2
     * (contributor Bob, connected to Alex; Alex 60%, Jo 40%) controls Opco2; Alex controls Holdco. Alex + Sam hold 60%
     * of T1 -> both are majority-interest beneficiaries, so T1 is affiliated with Alex, Sam, and Holdco, and Opco is
     * affiliated with Holdco. Jo (40%) is not a majority-interest beneficiary of T1.
     */
    @Test
    void fixedTrustMajorityInterestBeneficiariesAndConnectedContributors() {
        var t1 = TrustId.of("t1");
        var t2 = TrustId.of("t2");
        var period = AssociationRequest.Period.builder()
                .startDate(LocalDate.parse("2026-01-01"))
                .spouses(List.of(AssociationRequest.Spouses.builder()
                        .personIds(List.of(ALEX, SAM))
                        .build()))
                .relatedIndividuals(List.of(AssociationRequest.RelatedIndividuals.builder()
                        .personIds(List.of(ALEX, BOB))
                        .build()))
                .corporations(List.of(
                        shares(OPCO, List.of(t1), List.of(100)),
                        shares(OPCO2, List.of(t2), List.of(100)),
                        shares(HOLDCO, List.of(ALEX), List.of(100))))
                .build();
        var request = AssociationRequest.builder()
                .year(Year.of(2026))
                .individuals(List.of(
                        AssociationRequest.Individual.builder().id(ALEX).build(),
                        AssociationRequest.Individual.builder().id(SAM).build(),
                        AssociationRequest.Individual.builder().id(JO).build(),
                        AssociationRequest.Individual.builder().id(BOB).build()))
                .trusts(List.of(
                        AssociationRequest.Trust.builder()
                                .id(t1)
                                .contributorIds(List.of(ALEX))
                                .beneficiaries(List.of(
                                        AssociationRequest.Trust.Beneficiary.builder()
                                                .id(ALEX)
                                                .discretionary(false)
                                                .interestValue(Rate.of("0.3"))
                                                .build(),
                                        AssociationRequest.Trust.Beneficiary.builder()
                                                .id(SAM)
                                                .discretionary(false)
                                                .interestValue(Rate.of("0.3"))
                                                .build(),
                                        AssociationRequest.Trust.Beneficiary.builder()
                                                .id(JO)
                                                .discretionary(false)
                                                .interestValue(Rate.of("0.4"))
                                                .build()))
                                .build(),
                        AssociationRequest.Trust.builder()
                                .id(t2)
                                .contributorIds(List.of(BOB))
                                .beneficiaries(List.of(
                                        AssociationRequest.Trust.Beneficiary.builder()
                                                .id(ALEX)
                                                .discretionary(false)
                                                .interestValue(Rate.of("0.6"))
                                                .build(),
                                        AssociationRequest.Trust.Beneficiary.builder()
                                                .id(JO)
                                                .discretionary(false)
                                                .interestValue(Rate.of("0.4"))
                                                .build()))
                                .build()))
                .corporations(List.of(
                        AssociationRequest.Corporation.builder()
                                .id(OPCO)
                                .name("Opco")
                                .build(),
                        AssociationRequest.Corporation.builder()
                                .id(OPCO2)
                                .name("Opco2")
                                .build(),
                        AssociationRequest.Corporation.builder()
                                .id(HOLDCO)
                                .name("Holdco")
                                .build()))
                .periods(List.of(period))
                .build();
        var response = new DefaultAssociationCalculator("test").calculate(request);

        // T1 and T2 are affiliated under (h) (connected contributors Alex & Bob + majority beneficiary Alex), so Opco,
        // Opco2, and Holdco are all affiliated with one another.
        assertThat(response.corporations().get(OPCO).affiliatedPersons()).contains(HOLDCO, OPCO2, t1);
        assertThat(response.corporations().get(OPCO).affiliatedPersons()).doesNotContain(JO);
        assertThat(response.corporations().get(HOLDCO).affiliatedPersons()).contains(ALEX, SAM, t1, t2, OPCO, OPCO2);
    }

    /**
     * s. 251.1(3), (4)(d)(i), (4)(d)(iii): pooling through discretionary beneficiaries across nested trusts and
     * corporate beneficiaries affiliated via (g)+(c)(i), while a trust without its own beneficial interest is not made a
     * majority-interest beneficiary by (4)(d)(iii).
     */
    @Test
    void discretionaryBeneficiaryPoolingCoversNestedTrustsAndCorporateBeneficiaries() {
        var parentTrust = TrustId.of("parent-trust");
        var subTrust = TrustId.of("sub-trust");
        var otherTrust = TrustId.of("other-trust");
        // Nested discretionary trusts: parentTrust -> subTrust -> Alex; parentTrust controls Opco, Alex controls Opco2.
        // Alex is affiliated with subTrust ((g)(i)), so Alex's 0% + subTrust's 100% > 50% makes Alex a MIB of
        // parentTrust, affiliating parentTrust with Alex and Opco2, and Opco with Opco2.
        // otherTrust has beneficiary Alex (discretionary) but no interest in parentTrust: s. 251.1(4)(d)(iii) keeps
        // otherTrust from becoming a MIB of parentTrust (and without contributors, (h) does not affiliate them).
        var nested = AssociationRequest.builder()
                .year(Year.of(2026))
                .individuals(
                        List.of(AssociationRequest.Individual.builder().id(ALEX).build()))
                .trusts(List.of(
                        AssociationRequest.Trust.builder()
                                .id(parentTrust)
                                .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                                        .id(subTrust)
                                        .discretionary(true)
                                        .build()))
                                .build(),
                        AssociationRequest.Trust.builder()
                                .id(subTrust)
                                .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                                        .id(ALEX)
                                        .discretionary(true)
                                        .build()))
                                .build(),
                        AssociationRequest.Trust.builder()
                                .id(otherTrust)
                                .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                                        .id(ALEX)
                                        .discretionary(true)
                                        .build()))
                                .build()))
                .corporations(List.of(
                        AssociationRequest.Corporation.builder()
                                .id(OPCO)
                                .name("Opco")
                                .build(),
                        AssociationRequest.Corporation.builder()
                                .id(OPCO2)
                                .name("Opco2")
                                .build(),
                        AssociationRequest.Corporation.builder()
                                .id(HOLDCO)
                                .name("Holdco")
                                .build()))
                .periods(List.of(AssociationRequest.Period.builder()
                        .startDate(LocalDate.parse("2026-01-01"))
                        .corporations(List.of(
                                shares(OPCO, List.of(parentTrust), List.of(100)),
                                shares(OPCO2, List.of(ALEX), List.of(100)),
                                shares(HOLDCO, List.of(otherTrust), List.of(100))))
                        .build()))
                .build();
        var nestedResponse = new DefaultAssociationCalculator("test").calculate(nested);
        assertThat(nestedResponse.corporations().get(OPCO).affiliatedPersons()).contains(parentTrust, OPCO2);
        assertThat(nestedResponse.corporations().get(OPCO2).affiliatedPersons()).contains(ALEX, parentTrust, OPCO);
        assertThat(nestedResponse.corporations().get(HOLDCO).affiliatedPersons())
                .doesNotContain(parentTrust);

        // Corporate discretionary beneficiary affiliated via (g)+(c)(i): T1 has discretionary beneficiary Holdco
        // (controlled by Alex) and controls A; T2 has discretionary beneficiary Alex and controls B.
        // Holdco and B become affiliated under (c)(i) once Alex affiliates with T2, making B (a corporation, not a
        // trust) a MIB of T1 (0% + Holdco's 100% > 50%) so T1 affiliates with B under (g)(i) and A with B under (c)(i).
        var t1 = TrustId.of("t1");
        var t2 = TrustId.of("t2");
        var corpBen = AssociationRequest.builder()
                .year(Year.of(2026))
                .individuals(
                        List.of(AssociationRequest.Individual.builder().id(ALEX).build()))
                .trusts(List.of(
                        AssociationRequest.Trust.builder()
                                .id(t1)
                                .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                                        .id(HOLDCO)
                                        .discretionary(true)
                                        .build()))
                                .build(),
                        AssociationRequest.Trust.builder()
                                .id(t2)
                                .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                                        .id(ALEX)
                                        .discretionary(true)
                                        .build()))
                                .build()))
                .corporations(List.of(
                        AssociationRequest.Corporation.builder()
                                .id(HOLDCO)
                                .name("Holdco")
                                .build(),
                        AssociationRequest.Corporation.builder().id(A).name("A").build(),
                        AssociationRequest.Corporation.builder().id(B).name("B").build()))
                .periods(List.of(AssociationRequest.Period.builder()
                        .startDate(LocalDate.parse("2026-01-01"))
                        .corporations(List.of(
                                shares(HOLDCO, List.of(ALEX), List.of(100)),
                                shares(A, List.of(t1), List.of(100)),
                                shares(B, List.of(t2), List.of(100))))
                        .build()))
                .build();
        var corpBenResponse = new DefaultAssociationCalculator("test").calculate(corpBen);
        assertThat(corpBenResponse.corporations().get(B).affiliatedPersons()).contains(t1, A);
        assertThat(corpBenResponse.corporations().get(A).affiliatedPersons()).contains(B);
    }

    private static AssociationResponse respond(List<PersonId> people, List<Shareholdings> held) {
        var period = AssociationRequest.Period.builder()
                .startDate(LocalDate.parse("2026-01-01"))
                .corporations(held)
                .build();
        var request = AssociationRequest.builder()
                .year(Year.of(2026))
                .individuals(people.stream()
                        .map(p -> AssociationRequest.Individual.builder().id(p).build())
                        .toList())
                .corporations(held.stream()
                        .map(h -> AssociationRequest.Corporation.builder()
                                .id(h.getCorporationId())
                                .name(h.getCorporationId().toString())
                                .build())
                        .toList())
                .periods(List.of(period))
                .build();
        return new DefaultAssociationCalculator("test").calculate(request);
    }

    private static AssociationResponse respond(boolean spouses) {
        var period = AssociationRequest.Period.builder()
                .startDate(LocalDate.parse("2026-01-01"))
                .relatedIndividuals(List.of(AssociationRequest.RelatedIndividuals.builder()
                        .personIds(List.of(ALEX, SAM))
                        .build()))
                .corporations(List.of(
                        shares(A, List.of(ALEX, JO), List.of(51, 49)),
                        shares(B, List.of(SAM), List.of(100)),
                        shares(C, List.of(JO), List.of(100))));
        if (spouses) {
            period.spouses(List.of(AssociationRequest.Spouses.builder()
                    .personIds(List.of(ALEX, SAM))
                    .build()));
        }
        var request = AssociationRequest.builder()
                .year(Year.of(2026))
                .individuals(List.of(
                        AssociationRequest.Individual.builder().id(ALEX).build(),
                        AssociationRequest.Individual.builder().id(SAM).build(),
                        AssociationRequest.Individual.builder().id(JO).build()))
                .corporations(List.of(
                        AssociationRequest.Corporation.builder().id(A).name("A").build(),
                        AssociationRequest.Corporation.builder().id(B).name("B").build(),
                        AssociationRequest.Corporation.builder().id(C).name("C").build()))
                .periods(List.of(period.build()))
                .build();
        return new DefaultAssociationCalculator("test").calculate(request);
    }

    private static Shareholdings shares(CorporationId id, List<? extends PartyId> holders, List<Integer> shares) {
        return shares(id, holders, shares, 100);
    }

    private static Shareholdings shares(
            CorporationId id, List<? extends PartyId> holders, List<Integer> shares, int issued) {
        var common = ShareClassId.of("common");
        var shareholders = new ArrayList<Shareholding>(holders.size());
        for (int i = 0; i < holders.size(); i++) {
            shareholders.add(Shareholding.builder()
                    .holderId(holders.get(i))
                    .shareClassId(common)
                    .shares(BigDecimal.valueOf(shares.get(i)))
                    .build());
        }
        return Shareholdings.builder()
                .corporationId(id)
                .shareClasses(List.of(ShareClass.builder()
                        .id(common)
                        .voting(true)
                        .common(true)
                        .issuedShares(BigDecimal.valueOf(issued))
                        .fairMarketValuePerShare(UnitPrice.of(1))
                        .build()))
                .shareholders(shareholders)
                .build();
    }
}
