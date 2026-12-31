package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.YearlyAffiliations;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.association.AssociationRequest;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.EstateWills;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** s. 251.1(1)(b), (c)(iii) and (g), worked from the Act before the engine ran. */
class AffiliationsTest implements WithAssertions {

    private final AssociationCalculator calculator = PlanningTestUtils.associationCalculator();

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final CorporationId A = CorporationId.of("a");
    private static final CorporationId B = CorporationId.of("b");
    private static final Year YEAR = Year.of(2026);

    /**
     * Alex and Sam, not spouses, hold half of A and half of B each; together they control both, and each member of
     * that group is affiliated with itself in the other, so A and B are affiliated ((c)(iii), (4)(a)), though neither
     * is affiliated with Alex or Sam ((b)(ii) wants an affiliated group). Capital property is told the holdings, from which
     * it draws the same: its request has both corporations' holders.
     */
    @Test
    void unaffiliatedGroupControllingTwoCorporationsReachesCapitalProperty() throws Exception {
        var affiliations = Affiliations.of(
                Associations.of(
                        calculator,
                        List.of(corporation("a"), corporation("b")),
                        LifeEvents.of(List.of()),
                        List.of(ALEX, SAM)),
                List.of(corporation("a"), corporation("b")),
                LifeEvents.of(List.of()));

        assertThat(affiliations.of(A, YEAR)).contains(B);
        assertThat(affiliations.of(A, YEAR)).doesNotContain(ALEX, SAM);

        var facts = affiliations.facts(YEAR, List.<PartyId>of(A, B, ALEX, SAM));
        assertThat(facts.getCorporations())
                .extracting(Shareholdings::getCorporationId)
                .containsExactlyInAnyOrder(A, B);
        assertThat(facts.getCorporations())
                .allSatisfy(held -> assertThat(held.getShareholders())
                        .extracting(Shareholding::getHolderId)
                        .containsExactlyInAnyOrder(ALEX, SAM));
    }

    /**
     * Alex holds all of A and Sam, holding nothing, is Alex's spouse: A is affiliated with Alex ((b)(i)) and with Sam
     * ((b)(iii)), and Sam with A, the calculator's answer.
     */
    @Test
    void controllersSpouseIsAffiliatedWithTheCorporation() throws Exception {
        var events = LifeEvents.of(List.of(LifeEvent.Union.builder()
                .first(ALEX)
                .second(SAM)
                .date(LocalDate.parse("2020-01-01"))
                .cohabitedFrom(LocalDate.MIN)
                .build()));
        var alexOnly = corporation("a").toBuilder()
                .shareholders(List.of(Corporation.Shareholder.builder()
                        .holderId(ALEX)
                        .holdings(List.of(Corporation.Holding.builder()
                                .shareClassId(ShareClassId.of("common"))
                                .shares(BigDecimal.valueOf(100))
                                .build()))
                        .build()))
                .build();
        var affiliations = Affiliations.of(
                Associations.of(calculator, List.of(alexOnly), events, List.of(ALEX)), List.of(alexOnly), events);

        assertThat(affiliations.of(A, YEAR)).contains(ALEX, SAM);
        assertThat(affiliations.of(SAM, YEAR)).contains(A, ALEX);
    }

    /**
     * Alex, no one's spouse, holds 50 of A's 100 shares and Sam (his adult child, a taxpayer) 50; Alex dies at the end
     * of 2026 with no heir to them (no spouse, s. 70(6)), so in 2027 his estate holds his 50, Sam its only heir in the
     * plan: the whole of its income and capital, so its majority-interest beneficiary (s. 251.1(3)) and affiliated with
     * it ((g)(i)). The estate and Sam, an affiliated group, control A and neither alone does, so Sam is affiliated with
     * A ((b)(ii)), and so is the estate. Worked from the Act before the engine ran, at first with Alex's 60 and Sam's
     * 40, which the engine rightly refused: 60 alone controls, so Sam is a needless member of the group.
     */
    @Test
    void anEstatesHeirIsItsMajorityInterestBeneficiary() throws Exception {
        var events = LifeEvents.of(List.of(
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2080-12-31"))
                        .build()));
        var a = corporation("a").toBuilder()
                .shareholders(List.of(holding(ALEX, 50), holding(SAM, 50)))
                .build();
        var affiliations = Affiliations.of(
                Associations.of(calculator, List.of(a), events, List.of(ALEX, SAM)), List.of(a), events);
        var estate = TrustId.of("alex-estate");

        var facts = affiliations.facts(Year.of(2027), List.<PartyId>of(A, SAM));

        assertThat(facts.getCorporations().getFirst().getShareholders())
                .extracting(Shareholding::getHolderId)
                .containsExactlyInAnyOrder(estate, SAM);
        assertThat(facts.getTrusts()).singleElement().satisfies(t -> {
            assertThat(t.getTrustId()).isEqualTo(estate);
            assertThat(t.getMajorityInterestBeneficiaryIds()).containsExactly(SAM);
        });
        var persons = YearlyAffiliations.of(facts);
        assertThat(persons.isAffiliated(SAM, A)).isTrue();
        assertThat(persons.isAffiliated(estate, A)).isTrue();
        assertThat(affiliations.facts(YEAR, List.<PartyId>of(A, SAM)).getTrusts())
                .isEmpty();
    }

    /**
     * anEstatesHeirIsItsMajorityInterestBeneficiary's estate, in 2027, beside a family trust Alex settled in 2020 for
     * Sam alone. Alex is the estate's contributor (s. 251.1(3): his property passed to it at his death, a transfer
     * "directly or indirectly, in any manner whatever", s. 248(8)) as he is the family trust's, and affiliated with
     * himself ((4)(a)); Sam is each one's majority-interest beneficiary and its one group of one: the two trusts are
     * affiliated ((h)(i)). Worked from the Act before the engine ran.
     */
    @Test
    void anEstateIsAffiliatedWithATrustItsDeceasedContributedTo() throws Exception {
        var events = LifeEvents.of(List.of(
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2080-12-31"))
                        .build()));
        var a = corporation("a").toBuilder()
                .shareholders(List.of(holding(ALEX, 50), holding(SAM, 50)))
                .build();
        var affiliations = Affiliations.of(
                Associations.of(calculator, List.of(a), events, List.of(ALEX, SAM)), List.of(a), events);
        var estate = TrustId.of("alex-estate");
        var family = TrustId.of("family");

        var facts = affiliations.facts(Year.of(2027), List.<PartyId>of(A, SAM));

        assertThat(facts.getTrusts()).singleElement().satisfies(t -> {
            assertThat(t.getContributorIds()).containsExactly(ALEX);
            assertThat(t.getMajorityInterestGroups())
                    .singleElement()
                    .satisfies(g -> assertThat(g.getBeneficiaryIds()).containsExactly(SAM));
        });
        var trusts = new ArrayList<>(facts.getTrusts());
        trusts.add(CapitalPropertyRequest.TrustBeneficiaries.builder()
                .trustId(family)
                .majorityInterestBeneficiaryIds(List.of(SAM))
                .majorityInterestGroups(List.of(CapitalPropertyRequest.MajorityInterestGroup.builder()
                        .beneficiaryIds(List.of(SAM))
                        .build()))
                .contributorIds(List.of(ALEX))
                .build());
        var withFamily = facts.toBuilder().trusts(trusts).build();
        assertThat(YearlyAffiliations.of(withFamily).isAffiliated(estate, family))
                .isTrue();
    }

    /**
     * Alex, widowed, dies at the end of 2026; his non-registered account passes to his estate, no one taking it, and Jo,
     * his adult child, is its only heir in the plan: the whole of its income and capital, so its majority-interest
     * beneficiary (s. 251.1(3)) and affiliated with it ((g)(i)), though it holds no shares. The estate is a party to the
     * capital property request as the account's taker, so its acquisition at the death is tested against Jo's December
     * loss. Worked from the Act before the engine ran.
     */
    @Test
    void anEstateTakingAnAccountIsAffiliatedWithItsHeir() {
        var jo = PersonId.of("jo");
        var events = LifeEvents.of(List.of(
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(jo)
                        .date(LocalDate.parse("2080-12-31"))
                        .build()));
        var affiliations =
                Affiliations.of(Associations.of(calculator, List.of(), events, List.of(ALEX, jo)), List.of(), events);
        var estate = TrustId.estateOf(ALEX);

        var facts = affiliations.facts(YEAR, List.<PartyId>of(ALEX, estate, jo));

        assertThat(facts.getTrusts()).singleElement().satisfies(t -> {
            assertThat(t.getTrustId()).isEqualTo(estate);
            assertThat(t.getMajorityInterestBeneficiaryIds()).containsExactly(jo);
        });
        assertThat(YearlyAffiliations.of(facts).isAffiliated(jo, estate)).isTrue();
    }

    /**
     * anEstatesHeirIsItsMajorityInterestBeneficiary's estate, A redeeming its 50 shares on January 1, 2027: Sam, its
     * majority-interest beneficiary, holds every voting share left, so controls A ((b)(i)) and the estate is affiliated
     * with it immediately after ((g)(i)), its loss denied (s. 40(3.6)); with a corporation outside the plan holding 60
     * of 100 left beside Sam's 40, Sam controls nothing, and the estate is affiliated with no one controlling A; with
     * that corporation one of the plan's that Sam holds all of, Sam controls A through it ("directly or indirectly in
     * any manner whatever", s. 251.1(3)) and the estate is affiliated again. Worked from the Act before the engine ran.
     */
    @Test
    void anEstateIsAffiliatedAfterARedemptionWhereItsBeneficiaryControlsTheHoldersLeft() throws Exception {
        var events = LifeEvents.of(List.of(
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2080-12-31"))
                        .build()));
        var day = LocalDate.parse("2027-01-01");
        var aDirect = corporation("a");
        var directAssociations = Associations.of(calculator, List.of(aDirect), events, List.of(ALEX, SAM));

        assertThat(Affiliations.estateAffiliatedAfterRedemption(ALEX, A, day, directAssociations, events))
                .isTrue();

        var outside = Corporation.Shareholder.builder()
                .holderId(B)
                .holdings(List.of(Corporation.Holding.builder()
                        .shareClassId(ShareClassId.of("common"))
                        .shares(BigDecimal.valueOf(60))
                        .build()))
                .build();
        var aWithOutside = corporation("a").toBuilder()
                .shareholders(List.of(holding(ALEX, 50), holding(SAM, 40), outside))
                .build();
        var outsideAssociations = Associations.of(calculator, List.of(aWithOutside), events, List.of(ALEX, SAM));
        assertThat(Affiliations.estateAffiliatedAfterRedemption(ALEX, A, day, outsideAssociations, events))
                .isFalse();

        // B a plan corporation Sam holds all of: Sam controls A through it (s. 251.1(3) "controlled", indirectly).
        var b = corporation("b").toBuilder()
                .shareholders(List.of(holding(SAM, 100)))
                .build();
        var indirectAssociations = Associations.of(calculator, List.of(aWithOutside, b), events, List.of(ALEX, SAM));
        assertThat(Affiliations.estateAffiliatedAfterRedemption(ALEX, A, day, indirectAssociations, events))
                .isTrue();
    }

    /**
     * Alex's estate leaves the household (separated spouse Pat's gifts revoked) and his will's gift over names Carol
     * (60%) and Dan (40%): {@code facts()} reports Carol (and only Carol) as a majority-interest beneficiary and
     * {@code {Carol}} as the minimal group. After a redemption of Alex's shares, A is affiliated with Alex's estate
     * when Carol controls the remaining shares (s. 251.1(1)(g)(ii)), and not affiliated when Dan alone does.
     */
    @Test
    void giftOverBeneficiariesWeightedByInterestValueGovernEstateFactsAndPostRedemptionAffiliation() throws Exception {
        var pat = PersonId.of("pat");
        var carol = PersonId.of("carol");
        var dan = PersonId.of("dan");
        var events = LifeEvents.of(List.of(
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(pat)
                        .date(LocalDate.parse("2010-01-01"))
                        .cohabitedFrom(LocalDate.MIN)
                        .giftsToPartnerRevoked(Set.of(ALEX, pat))
                        .build(),
                LifeEvent.Separation.builder()
                        .first(ALEX)
                        .second(pat)
                        .date(LocalDate.parse("2020-01-01"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(pat)
                        .date(LocalDate.parse("2080-12-31"))
                        .build()));
        var wills = EstateWills.builder()
                .byTestator(Map.of(
                        ALEX,
                        EstateWills.Will.builder()
                                .trusteeIds(List.of())
                                .giftOver(List.of(
                                        AssociationRequest.Trust.Beneficiary.builder()
                                                .id(carol)
                                                .discretionary(false)
                                                .interestValue(Rate.of("0.60"))
                                                .build(),
                                        AssociationRequest.Trust.Beneficiary.builder()
                                                .id(dan)
                                                .discretionary(false)
                                                .interestValue(Rate.of("0.40"))
                                                .build()))
                                .representativesAct(false)
                                .build()))
                .outsideRelated(Map.of())
                .build();
        var aCarol = corporation("a").toBuilder()
                .shareholders(List.of(holding(ALEX, 50), holding(carol, 50)))
                .build();
        var carolAssociations = Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(List.of(aCarol))
                .events(events)
                .individuals(List.of(ALEX, pat, carol, dan))
                .prescribedRateOn(_ -> Rate.ZERO)
                .wills(wills)
                .opening(YEAR)
                .build());
        var affiliations = Affiliations.of(carolAssociations, List.of(aCarol), events);
        var estate = TrustId.estateOf(ALEX);

        var facts = affiliations.facts(Year.of(2027), List.<PartyId>of(A, estate, carol, dan));
        assertThat(facts.getTrusts()).singleElement().satisfies(t -> {
            assertThat(t.getTrustId()).isEqualTo(estate);
            assertThat(t.getMajorityInterestBeneficiaryIds()).containsExactly(carol);
            assertThat(t.getMajorityInterestGroups())
                    .singleElement()
                    .satisfies(g -> assertThat(g.getBeneficiaryIds()).containsExactly(carol));
        });
        assertThat(YearlyAffiliations.of(facts).isAffiliated(carol, estate)).isTrue();
        assertThat(YearlyAffiliations.of(facts).isAffiliated(dan, estate)).isFalse();

        var day = LocalDate.parse("2027-01-01");
        assertThat(Affiliations.estateAffiliatedAfterRedemption(ALEX, A, day, carolAssociations, events))
                .isTrue();

        var aDan = corporation("a").toBuilder()
                .shareholders(List.of(holding(ALEX, 50), holding(dan, 50)))
                .build();
        var danAssociations = Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(List.of(aDan))
                .events(events)
                .individuals(List.of(ALEX, pat, carol, dan))
                .prescribedRateOn(_ -> Rate.ZERO)
                .wills(wills)
                .opening(YEAR)
                .build());
        assertThat(Affiliations.estateAffiliatedAfterRedemption(ALEX, A, day, danAssociations, events))
                .isFalse();
    }

    /**
     * After A redeems Alex's estate's 50 shares on 2027-01-01, a family trust (discretionary beneficiary Sam, Alex's
     * sole heir) holds 40 shares, Sam holds 20 shares, and an outside corporation holds 40 shares. Neither the trust
     * nor Sam controls A alone, but the trust and Sam are affiliated (s. 251.1(1)(g)(i)), so together they form an
     * affiliated group controlling A (60 of 100 votes, s. 251.1(1)(b)(ii)), affiliating A with Sam and therefore with
     * Alex's estate (s. 251.1(1)(g), s. 40(3.6)).
     */
    @Test
    void trustAndHeirFormingAffiliatedControllingGroupAffiliatesEstateAfterRedemption() throws Exception {
        var family = TrustId.of("family");
        var events = LifeEvents.of(List.of(
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2080-12-31"))
                        .build()));
        var a = corporation("a").toBuilder()
                .shareholders(List.of(
                        holding(ALEX, 50),
                        Corporation.Shareholder.builder()
                                .holderId(family)
                                .holdings(List.of(Corporation.Holding.builder()
                                        .shareClassId(ShareClassId.of("common"))
                                        .shares(BigDecimal.valueOf(40))
                                        .build()))
                                .build(),
                        holding(SAM, 20),
                        Corporation.Shareholder.builder()
                                .holderId(B)
                                .holdings(List.of(Corporation.Holding.builder()
                                        .shareClassId(ShareClassId.of("common"))
                                        .shares(BigDecimal.valueOf(40))
                                        .build()))
                                .build()))
                .build();
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(List.of(a))
                .events(events)
                .individuals(List.of(ALEX, SAM))
                .trusts(_ -> List.of(AssociationRequest.Trust.builder()
                        .id(family)
                        .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                                .id(SAM)
                                .discretionary(true)
                                .build()))
                        .build()))
                .prescribedRateOn(_ -> Rate.ZERO)
                .opening(YEAR)
                .build());

        assertThat(Affiliations.estateAffiliatedAfterRedemption(
                        ALEX, A, LocalDate.parse("2027-01-01"), associations, events))
                .isTrue();
    }

    private static Corporation.Shareholder holding(PersonId holder, int shares) {
        return Corporation.Shareholder.builder()
                .holderId(holder)
                .holdings(List.of(Corporation.Holding.builder()
                        .shareClassId(ShareClassId.of("common"))
                        .shares(BigDecimal.valueOf(shares))
                        .build()))
                .build();
    }

    private static Corporation corporation(String id) throws Exception {
        var common = ShareClassId.of("common");
        var shareClass =
                Json.mapper().readValue("{\"id\": \"common\", \"_type\": \"COMMON\"}", Corporation.ShareClass.class);
        var shareholders = List.of(ALEX, SAM).stream()
                .map(holder -> Corporation.Shareholder.builder()
                        .holderId(holder)
                        .holdings(List.of(Corporation.Holding.builder()
                                .shareClassId(common)
                                .shares(BigDecimal.valueOf(50))
                                .build()))
                        .build())
                .toList();
        return Corporation.builder()
                .id(CorporationId.of(id))
                .shareClasses(List.of(shareClass))
                .shareholders(shareholders)
                .build();
    }
}
