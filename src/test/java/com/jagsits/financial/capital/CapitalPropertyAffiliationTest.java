package com.jagsits.financial.capital;

import static com.jagsits.financial.capital.CapitalPropertyTestUtils.account;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.beneficiaries;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.buy;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.calculate;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.held;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.holding;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.household;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.person;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.sell;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.spouses;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.trust;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.year;
import static com.jagsits.financial.common.testing.TestUtils.day;

import com.jagsits.financial.capital.CapitalPropertyRequest.ConnectedIndividuals;
import com.jagsits.financial.capital.CapitalPropertyRequest.MajorityInterestGroup;
import com.jagsits.financial.capital.CapitalPropertyRequest.YearAffiliations;
import com.jagsits.financial.capital.CapitalPropertyResponse.Realization;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Who is affiliated (ITA s. 251.1), read through what it does to a loss: a person's is superficial, a corporation's or
 * a trust's suspended, where an affiliated person acquires and holds the property. Each case names its paragraph:
 * spouses (a), a corporation and who controls it (b), two corporations (c), a trust and its majority-interest
 * beneficiaries (g), two trusts (h), a registered plan's trust; the year's facts; and no one affiliated with the dead.
 */
class CapitalPropertyAffiliationTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId KIT = PersonId.of("kit");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final TrustId FAMILY = TrustId.of("family");
    private static final TrustId KITS_TRUST = TrustId.of("second");

    /**
     * Whether a $300 loss of the seller's on March 1 is held back (superficial or suspended) where the buyer acquires
     * the units on March 15 and holds them, under the year's facts.
     */
    private static boolean heldBack(String seller, String buyer, YearAffiliations... facts) {
        var response = calculate(household()
                .affiliations(List.of(facts))
                .holdings(List.of(holding(seller, "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", seller, 100, "700", "1000"), buy("2026-03-15", buyer, 100)))
                .build());
        var sold = response.dispositions().getFirst();
        return sold.superficialLoss().plus(sold.suspendedLoss()).isPositive();
    }

    private static MajorityInterestGroup group(String... members) {
        var beneficiaryIds = new ArrayList<PartyId>(members.length);
        for (String member : members) {
            beneficiaryIds.add(PartyId.of(member));
        }
        return MajorityInterestGroup.builder().beneficiaryIds(beneficiaryIds).build();
    }

    // (4)(a), (1)(a)

    /** A person is affiliated with themselves ((4)(a)), with no facts given; another person only by a paragraph. */
    @Test
    void aPersonIsAffiliatedWithThemselves() {
        assertThat(heldBack("alex-n", "alex-n")).isTrue();
        assertThat(heldBack("holdco-n", "holdco-n")).isTrue();
        assertThat(heldBack("alex-n", "sam-n")).isFalse();
        assertThat(heldBack("alex-n", "sam-n", year(2026).build())).isFalse();
    }

    @Test
    void spousesAreAffiliated() {
        var married = year(2026).spouses(List.of(spouses("sam", "alex"))).build();
        assertThat(heldBack("alex-n", "sam-n", married)).isTrue();
        assertThat(heldBack("sam-n", "alex-n", married)).isTrue();
        assertThat(heldBack("alex-n", "kit-n", married)).isFalse();
    }

    // The year's facts

    /**
     * A year's facts hold all year; a year not given takes the nearest earlier year's, and one before the first the
     * first's: married in 2025's facts and not in 2027's, a 2026 sale reads 2025's; with 2027's the only facts, they
     * are 2026's too.
     */
    @Test
    void aYearNotGivenTakesTheNearestEarlierYears() {
        var married = year(2025).spouses(List.of(spouses("alex", "sam"))).build();
        var apart = year(2027).build();
        assertThat(heldBack("alex-n", "sam-n", married, apart)).isTrue();
        assertThat(heldBack("alex-n", "sam-n", apart, married)).isTrue();
        assertThat(heldBack(
                        "alex-n",
                        "sam-n",
                        year(2025).build(),
                        year(2026).spouses(List.of(spouses("alex", "sam"))).build()))
                .isTrue();
        assertThat(heldBack(
                        "alex-n",
                        "sam-n",
                        year(2026).build(),
                        year(2025).spouses(List.of(spouses("alex", "sam"))).build()))
                .isFalse();
        // Before the first year given, the first's.
        assertThat(heldBack(
                        "alex-n",
                        "sam-n",
                        year(2027).spouses(List.of(spouses("alex", "sam"))).build()))
                .isTrue();
    }

    /**
     * Each acquisition is an affiliated person's by the facts of its own day: Sam buys on December 20, 2025, married
     * to Alex only from 2026; his January 5 sale's period reaches back to December 6, but she wasn't affiliated when
     * she acquired, so nothing is superficial. Bought on January 2, it is.
     */
    @Test
    void anAcquisitionIsAnAffiliatedPersonsByItsOwnDaysFacts() {
        var facts = List.of(
                year(2025).build(),
                year(2026).spouses(List.of(spouses("alex", "sam"))).build());
        var before = calculate(household()
                .affiliations(facts)
                .holdings(List.of(holding("alex-n", "2025-11-30", 100)))
                .trades(List.of(buy("2025-12-20", "sam-n", 100), sell("2026-01-05", "alex-n", 100, "700", "1000")))
                .build());
        assertThat(before.dispositions().getFirst().superficialLoss()).isEqualTo(Money.ZERO);

        var after = calculate(household()
                .affiliations(facts)
                .holdings(List.of(holding("alex-n", "2025-11-30", 100)))
                .trades(List.of(buy("2026-01-02", "sam-n", 100), sell("2026-01-05", "alex-n", 100, "700", "1000")))
                .build());
        assertThat(after.dispositions().getFirst().superficialLoss()).isEqualTo(Money.of("300"));
    }

    // (1)(b), (c): corporations

    /** (b)(i): a corporation and the person who controls it, more than half the votes; exactly half doesn't. */
    @Test
    void aCorporationAndThePersonControllingIt() {
        assertThat(heldBack(
                        "alex-n",
                        "holdco-n",
                        year(2026)
                                .corporations(List.of(held("holdco", Map.of("alex", 51))))
                                .build()))
                .isTrue();
        assertThat(heldBack(
                        "holdco-n",
                        "alex-n",
                        year(2026)
                                .corporations(List.of(held("holdco", Map.of("alex", 51))))
                                .build()))
                .isTrue();
        assertThat(heldBack(
                        "alex-n",
                        "holdco-n",
                        year(2026)
                                .corporations(List.of(held("holdco", Map.of("alex", 50))))
                                .build()))
                .isFalse();
    }

    /** (b)(iii): the spouse of the person controlling it. */
    @Test
    void aCorporationAndTheSpouseOfThePersonControllingIt() {
        var facts = year(2026)
                .corporations(List.of(held("holdco", Map.of("alex", 51))))
                .spouses(List.of(spouses("alex", "sam")))
                .build();
        assertThat(heldBack("holdco-n", "sam-n", facts)).isTrue();
        assertThat(heldBack("holdco-n", "kit-n", facts)).isFalse();
    }

    /**
     * (b)(ii): each member of an affiliated group of persons by which it is controlled: Alex and Sam with 30 votes
     * each control it together, an affiliated group only if married.
     */
    @Test
    void aCorporationAndEachMemberOfAnAffiliatedGroupControllingIt() {
        var together = held("holdco", Map.of("alex", 30, "sam", 30));
        assertThat(heldBack(
                        "holdco-n",
                        "alex-n",
                        year(2026)
                                .corporations(List.of(together))
                                .spouses(List.of(spouses("alex", "sam")))
                                .build()))
                .isTrue();
        assertThat(heldBack(
                        "holdco-n",
                        "alex-n",
                        year(2026).corporations(List.of(together)).build()))
                .isFalse();
    }

    /** s. 251.1(3) "controlled": indirectly. Alex controls HoldCo, which controls OpCo: OpCo is affiliated with him. */
    @Test
    void controlIsDirectOrThroughAControlledCorporation() {
        var facts = year(2026)
                .corporations(List.of(held("holdco", Map.of("alex", 60)), held("opco", Map.of("holdco", 60))))
                .build();
        assertThat(heldBack("alex-n", "opco-n", facts)).isTrue();
        assertThat(heldBack("opco-n", "holdco-n", facts)).isTrue();
    }

    /** (c)(i): two corporations controlled by the same person. */
    @Test
    void twoCorporationsControlledByTheSamePerson() {
        assertThat(heldBack(
                        "holdco-n",
                        "opco-n",
                        year(2026)
                                .corporations(
                                        List.of(held("holdco", Map.of("alex", 60)), held("opco", Map.of("alex", 60))))
                                .build()))
                .isTrue();
        assertThat(heldBack(
                        "holdco-n",
                        "opco-n",
                        year(2026)
                                .corporations(
                                        List.of(held("holdco", Map.of("alex", 60)), held("opco", Map.of("kit", 60))))
                                .build()))
                .isFalse();
    }

    /**
     * (c)(ii), (iii) read "a group of persons" by which a corporation is controlled, and a corporation one person
     * controls is not also controlled by a group that person is in. HoldCo (Alex's alone) holds 60 of OpCo's votes and
     * Kit 40: OpCo is controlled by HoldCo, and by Alex through it. SisterCo, HoldCo's and Kit's 50 each, is
     * controlled only by them together. Kit is affiliated with neither HoldCo nor Alex, so (ii) doesn't affiliate OpCo
     * and SisterCo, and OpCo has no group for (iii): OpCo's loss with SisterCo buying is allowed. With Kit's 40 votes
     * 50 of 100 instead, no one controls OpCo alone, HoldCo and Kit control each, and (iii) affiliates the two.
     */
    @Test
    void aCorporationOnePersonControlsIsNotControlledByAGroupWithARedundantMember() {
        var alexsHoldco = held("holdco", Map.of("alex", 100));
        var sisterco = held("sisterco", Map.of("holdco", 50, "kit", 50));
        assertThat(heldBack(
                        "opco-n",
                        "sisterco-n",
                        year(2026)
                                .corporations(
                                        List.of(alexsHoldco, held("opco", Map.of("holdco", 60, "kit", 40)), sisterco))
                                .build()))
                .isFalse();
        assertThat(heldBack(
                        "opco-n",
                        "sisterco-n",
                        year(2026)
                                .corporations(
                                        List.of(alexsHoldco, held("opco", Map.of("holdco", 50, "kit", 50)), sisterco))
                                .build()))
                .isTrue();
    }

    // (1)(g), (h): trusts

    /** (g)(i): a trust and its majority-interest beneficiary; (ii): and a person affiliated with that beneficiary. */
    @Test
    void aTrustAndItsMajorityInterestBeneficiary() {
        var facts = year(2026)
                .trusts(List.of(beneficiaries("family")
                        .majorityInterestBeneficiaryIds(List.of(PartyId.of("alex")))
                        .build()))
                .spouses(List.of(spouses("alex", "sam")))
                .build();
        assertThat(heldBack("alex-n", "family-n", facts)).isTrue();
        assertThat(heldBack("family-n", "alex-n", facts)).isTrue();
        assertThat(heldBack("family-n", "sam-n", facts)).isTrue();
        assertThat(heldBack("family-n", "kit-n", facts)).isFalse();
        // A trust the year doesn't list has no beneficiaries.
        assertThat(heldBack("second-n", "alex-n", facts)).isFalse();
    }

    /**
     * (h): two trusts, a contributor to one affiliated with a contributor to the other, and (i) a majority-interest
     * beneficiary of each affiliated. Alex and Sam, married, each settle a trust for themselves: affiliated. With no
     * contributor given, or the contributors not affiliated, they aren't.
     */
    @Test
    void twoTrustsThroughTheirContributorsAndBeneficiaries() {
        var married = year(2026).spouses(List.of(spouses("alex", "sam")));
        var alexs = beneficiaries("family").majorityInterestBeneficiaryIds(List.of(PartyId.of("alex")));
        var sams = beneficiaries("second").majorityInterestBeneficiaryIds(List.of(PartyId.of("kit")));
        // (g) alone doesn't reach: Kit is affiliated with neither Alex nor the family trust.
        assertThat(heldBack(
                        "family-n",
                        "second-n",
                        married.trusts(List.of(alexs.build(), sams.build())).build()))
                .isFalse();
        var samsForSam = beneficiaries("second").majorityInterestBeneficiaryIds(List.of(PartyId.of("sam")));
        assertThat(heldBack(
                        "family-n",
                        "second-n",
                        year(2026)
                                .spouses(List.of(spouses("alex", "sam")))
                                .trusts(List.of(
                                        alexs.contributorIds(List.of(PartyId.of("alex")))
                                                .build(),
                                        samsForSam
                                                .contributorIds(List.of(PartyId.of("sam")))
                                                .build()))
                                .build()))
                .isTrue();
    }

    /**
     * (4)(d)(iv): individuals connected by blood relationship, marriage, common-law partnership or adoption are deemed
     * affiliated in testing the contributors: Alex's and Kit's trusts, Kit his child, each with the same
     * majority-interest beneficiary (Sam): affiliated only with the connection given.
     */
    @Test
    void connectedContributorsAreDeemedAffiliated() {
        var alexs = beneficiaries("family")
                .majorityInterestBeneficiaryIds(List.of(PartyId.of("sam")))
                .contributorIds(List.of(PartyId.of("alex")))
                .build();
        var kits = beneficiaries("second")
                .majorityInterestBeneficiaryIds(List.of(PartyId.of("sam")))
                .contributorIds(List.of(PartyId.of("kit")))
                .build();
        assertThat(heldBack(
                        "family-n",
                        "second-n",
                        year(2026).trusts(List.of(alexs, kits)).build()))
                .isFalse();
        assertThat(heldBack(
                        "family-n",
                        "second-n",
                        year(2026)
                                .trusts(List.of(alexs, kits))
                                .connectedIndividuals(List.of(ConnectedIndividuals.builder()
                                        .first(ALEX)
                                        .second(KIT)
                                        .build()))
                                .build()))
                .isTrue();
    }

    /**
     * (h)(iii): no majority-interest beneficiary of either; each member of a majority-interest group of each affiliated
     * with at least one member of a group of the other: {Kit, Sam} and {Kit, Alex}, Alex and Sam married.
     */
    @Test
    void twoTrustsThroughTheirGroups() {
        var facts = year(2026)
                .spouses(List.of(spouses("alex", "sam")))
                .trusts(List.of(
                        beneficiaries("family")
                                .majorityInterestGroups(List.of(group("kit", "sam")))
                                .contributorIds(List.of(PartyId.of("alex")))
                                .build(),
                        beneficiaries("second")
                                .majorityInterestGroups(List.of(group("kit", "alex")))
                                .contributorIds(List.of(PartyId.of("alex")))
                                .build()))
                .build();
        assertThat(heldBack("family-n", "second-n", facts)).isTrue();
        // Not married, Sam is affiliated with no member of the other's group, nor Alex with any of the first's.
        assertThat(heldBack(
                        "family-n",
                        "second-n",
                        year(2026)
                                .trusts(List.of(
                                        beneficiaries("family")
                                                .majorityInterestGroups(List.of(group("kit", "sam")))
                                                .contributorIds(List.of(PartyId.of("alex")))
                                                .build(),
                                        beneficiaries("second")
                                                .majorityInterestGroups(List.of(group("kit", "alex")))
                                                .contributorIds(List.of(PartyId.of("alex")))
                                                .build()))
                                .build()))
                .isFalse();
    }

    // A registered plan's trust

    /**
     * A registered plan's trust is affiliated with whoever is affiliated with its owner, read without (g): the owner,
     * the owner's spouse, a corporation the owner controls; not someone the owner is affiliated with only through a
     * personal trust's (g).
     */
    @Test
    void aRegisteredPlansTrustIsAffiliatedAsItsOwnerIsWithoutTrusts() {
        var facts = year(2026)
                .spouses(List.of(spouses("alex", "sam")))
                .corporations(List.of(held("holdco", Map.of("alex", 60))))
                .trusts(List.of(beneficiaries("family")
                        .majorityInterestBeneficiaryIds(List.of(PartyId.of("kit"), PartyId.of("alex")))
                        .build()))
                .build();
        assertThat(heldBack("alex-n", "alex-tfsa", facts)).isTrue();
        assertThat(heldBack("alex-n", "sam-tfsa", facts)).isTrue();
        assertThat(heldBack("holdco-n", "alex-tfsa", facts)).isTrue();
        assertThat(heldBack("kit-n", "alex-tfsa", facts)).isFalse();
        // Sam is affiliated with the family trust through Alex, its beneficiary ((g)(ii)); her plan's trust, read
        // without (g), isn't.
        assertThat(heldBack("family-n", "sam-n", facts)).isTrue();
        assertThat(heldBack("family-n", "sam-tfsa", facts)).isFalse();
    }

    /**
     * A plan's trust and a personal trust by (h): the plan's owner is its only beneficiary and its contributor. Alex's
     * TFSA and the family trust he settled and is the majority-interest beneficiary of are affiliated; a trust Kit
     * settled for Kit isn't with Alex's TFSA.
     */
    @Test
    void aRegisteredPlansTrustAndAPersonalTrust() {
        var alexs = year(2026)
                .trusts(List.of(
                        beneficiaries("family")
                                .majorityInterestBeneficiaryIds(List.of(PartyId.of("alex")))
                                .contributorIds(List.of(PartyId.of("alex")))
                                .build(),
                        beneficiaries("second")
                                .majorityInterestBeneficiaryIds(List.of(PartyId.of("kit")))
                                .contributorIds(List.of(PartyId.of("kit")))
                                .build()))
                .build();
        assertThat(heldBack("family-n", "alex-tfsa", alexs)).isTrue();
        assertThat(heldBack("second-n", "alex-tfsa", alexs)).isFalse();
    }

    /** The same answer whichever of the two is asked first, a plan's trust or a taxpayer. */
    @Test
    void affiliationReadsTheSameEitherWay() {
        var facts = new YearlyAffiliations(
                List.of(year(2026)
                        .spouses(List.of(spouses("alex", "sam")))
                        .trusts(List.of(beneficiaries("family")
                                .majorityInterestBeneficiaryIds(List.of(ALEX))
                                .contributorIds(List.of(ALEX))
                                .build()))
                        .build()),
                List.of(person("alex"), person("sam"), person("kit", "2026-06-15")));
        var when = facts.at(day("2026-03-01"), false);
        Holder alexsPlan = Holder.Plan.builder()
                .account(AccountId.of("alex-tfsa"))
                .party(ALEX)
                .build();
        Holder samsPlan = Holder.Plan.builder()
                .account(AccountId.of("sam-tfsa"))
                .party(SAM)
                .build();
        Holder kitsPlan = Holder.Plan.builder()
                .account(AccountId.of("kit-tfsa"))
                .party(KIT)
                .build();
        Holder family = Holder.taxpayer(FAMILY);

        assertThat(facts.affiliated(alexsPlan, Holder.taxpayer(SAM), when)).isTrue();
        assertThat(facts.affiliated(Holder.taxpayer(SAM), alexsPlan, when)).isTrue();
        assertThat(facts.affiliated(alexsPlan, family, when)).isTrue();
        assertThat(facts.affiliated(family, alexsPlan, when)).isTrue();
        assertThat(facts.affiliated(alexsPlan, samsPlan, when)).isTrue();
        assertThat(facts.affiliated(kitsPlan, family, when)).isFalse();
        assertThat(facts.affiliated(kitsPlan, alexsPlan, when)).isFalse();
        assertThat(facts.affiliated(kitsPlan, Holder.taxpayer(HOLDCO), when)).isFalse();
        assertThat(alexsPlan.taxed()).isFalse();
        assertThat(alexsPlan.id()).isEqualTo("alex-tfsa");
        assertThat(family.taxed()).isTrue();
        assertThat(family.id()).isEqualTo("family");
        assertThat(facts.deaths()).containsExactly(day("2026-06-15"));
    }

    /** The year's affiliated persons as the plan asks them of the calculator's facts. */
    @Test
    void theYearsAffiliatedPersonsFromItsFacts() {
        var persons = YearlyAffiliations.of(CapitalPropertyTestUtils.NORMALIZER
                .normalize(household()
                        .affiliations(List.of(year(2026)
                                .spouses(List.of(spouses("alex", "sam")))
                                .corporations(
                                        List.of(held("holdco", Map.of("alex", 60)), held("opco", Map.of("holdco", 60))))
                                .trusts(List.of(beneficiaries("family")
                                        .majorityInterestBeneficiaryIds(List.of(KIT))
                                        .build()))
                                .build()))
                        .build())
                .getAffiliations()
                .getFirst());

        assertThat(persons.isAffiliated(SAM, HOLDCO)).isTrue();
        assertThat(persons.isAffiliated(OPCO, ALEX)).isTrue();
        assertThat(persons.isAffiliated(FAMILY, KIT)).isTrue();
        assertThat(persons.isAffiliated(FAMILY, ALEX)).isFalse();
        assertThat(persons.isAffiliated(KITS_TRUST, KIT)).isFalse();
    }

    /**
     * s. 251.1(4)(d)(iv): in determining whether a contributor to one trust is affiliated with a contributor to another
     * trust, connected individuals (Alex and Kit) are deemed affiliated — transitively through corporations ((c)(i))
     * and trusts ((g)(ii)) — without leaking into non-contributor affiliations or treating connected individuals as
     * spouses ((b)(iii)).
     */
    @Test
    void connectedIndividualsApplyTransitivelyToTrustContributorsWithoutLeaking() {
        var connected = ConnectedIndividuals.builder().first(ALEX).second(KIT).build();
        // HoldCo (controlled by Alex) contributes to family; OpCo (controlled by Kit) contributes to second.
        var throughCorps = year(2026)
                .connectedIndividuals(List.of(connected))
                .corporations(List.of(held("holdco", Map.of("alex", 100)), held("opco", Map.of("kit", 100))))
                .trusts(List.of(
                        beneficiaries("family")
                                .majorityInterestBeneficiaryIds(List.of(SAM))
                                .contributorIds(List.of(HOLDCO))
                                .build(),
                        beneficiaries("second")
                                .majorityInterestBeneficiaryIds(List.of(SAM))
                                .contributorIds(List.of(OPCO))
                                .build()))
                .build();
        assertThat(heldBack("family-n", "second-n", throughCorps)).isTrue();
        // Connected individuals do not affiliate outside contributor testing.
        assertThat(heldBack("holdco-n", "opco-n", throughCorps)).isFalse();
        assertThat(heldBack("alex-n", "kit-n", throughCorps)).isFalse();

        // Alex contributes to family; third trust (beneficiary Kit) contributes to second -> (g)(ii) affiliates Alex
        // with third trust for contributor testing.
        var thirdTrust = TrustId.of("third");
        var throughTrust = CapitalPropertyRequest.builder()
                .people(List.of(person("alex"), person("sam"), person("kit")))
                .trusts(List.of(trust("family"), trust("second"), trust("third")))
                .accounts(List.of(account("family-n", "family"), account("second-n", "second")))
                .affiliations(List.of(year(2026)
                        .connectedIndividuals(List.of(connected))
                        .trusts(List.of(
                                beneficiaries("family")
                                        .majorityInterestBeneficiaryIds(List.of(SAM))
                                        .contributorIds(List.of(ALEX))
                                        .build(),
                                beneficiaries("second")
                                        .majorityInterestBeneficiaryIds(List.of(SAM))
                                        .contributorIds(List.of(thirdTrust))
                                        .build(),
                                beneficiaries("third")
                                        .majorityInterestBeneficiaryIds(List.of(KIT))
                                        .build()))
                        .build()))
                .holdings(List.of(holding("family-n", "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", "family-n", 100, "700", "1000"), buy("2026-03-15", "second-n", 100)))
                .build();
        assertThat(calculate(throughTrust).dispositions().getFirst().suspendedLoss())
                .isEqualTo(Money.of("300"));

        // Connected individuals are deemed affiliated, not spouses: Alex is not affiliated with Kit's OpCo under
        // (b)(iii).
        var notSpouses = year(2026)
                .connectedIndividuals(List.of(connected))
                .corporations(List.of(held("opco", Map.of("kit", 100))))
                .trusts(List.of(
                        beneficiaries("family")
                                .majorityInterestBeneficiaryIds(List.of(SAM))
                                .contributorIds(List.of(ALEX))
                                .build(),
                        beneficiaries("second")
                                .majorityInterestBeneficiaryIds(List.of(SAM))
                                .contributorIds(List.of(OPCO))
                                .build()))
                .build();
        assertThat(heldBack("family-n", "second-n", notSpouses)).isFalse();
    }

    // No one is affiliated with the dead

    /**
     * From a person's death no one is affiliated with them, themselves included, read at the day's end: Alex sells at a
     * loss on March 1 and buys back on March 10, then dies on March 20, before the period's end: he owns nothing then
     * (s. 70(5)), so the loss is not superficial. Dying on April 1, after the period, it is.
     */
    @Test
    void aSellerDeadByThePeriodsEndHasNoSuperficialLoss() {
        assertThat(superficialWhereAlexDies("2026-03-20")).isEqualTo(Money.ZERO);
        assertThat(superficialWhereAlexDies("2026-03-31")).isEqualTo(Money.ZERO);
        assertThat(superficialWhereAlexDies("2026-04-01")).isEqualTo(Money.of("300"));
    }

    private static Money superficialWhereAlexDies(String dateOfDeath) {
        return calculate(CapitalPropertyRequest.builder()
                        .people(List.of(person("alex", dateOfDeath)))
                        .accounts(List.of(account("alex-n", "alex")))
                        .holdings(List.of(holding("alex-n", "2026-02-28", 100)))
                        .trades(List.of(
                                sell("2026-03-01", "alex-n", 100, "700", "1000"), buy("2026-03-10", "alex-n", 100)))
                        .build())
                .dispositions()
                .getFirst()
                .superficialLoss();
    }

    /**
     * A marriage ends with a death: Sam buys on March 10 and dies on March 20; at the period's end she is no one's
     * spouse and owns nothing, so Alex's loss of March 1 is not superficial. A purchase on the day she dies, before
     * its end, is still an affiliated person's, but she doesn't own it at the period's end either.
     */
    @Test
    void aSpouseDeadByThePeriodsEndHoldsNoSubstitute() {
        for (var bought : List.of("2026-03-10", "2026-03-20")) {
            var response = calculate(CapitalPropertyRequest.builder()
                    .people(List.of(person("alex"), person("sam", "2026-03-20")))
                    .accounts(List.of(account("alex-n", "alex"), account("sam-n", "sam")))
                    .affiliations(List.of(
                            year(2026).spouses(List.of(spouses("alex", "sam"))).build()))
                    .holdings(List.of(holding("alex-n", "2026-02-28", 100)))
                    .trades(List.of(sell("2026-03-01", "alex-n", 100, "700", "1000"), buy(bought, "sam-n", 100)))
                    .build());
            assertThat(response.dispositions().getFirst().superficialLoss()).isEqualTo(Money.ZERO);
        }
    }

    /**
     * A dead beneficiary's interest in a trust is no one's: the family trust, Alex its majority-interest beneficiary,
     * sells at a loss and Sam, his spouse, buys: affiliated with the trust through him ((g)(ii)), her units suspend
     * the loss. Alex dies on June 15: from the next day she is affiliated with neither, and the loss is the trust's on
     * June 15. With Sam and Kit a majority-interest group of a second trust that bought too, the group goes with Sam's
     * death, not Alex's.
     */
    @Test
    void aDeadBeneficiarysInterestAndSpouseAreNoOnes() {
        var response = calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex", "2026-06-15"), person("sam")))
                .trusts(List.of(trust("family")))
                .accounts(List.of(account("sam-n", "sam"), account("family-n", "family")))
                .affiliations(List.of(year(2026)
                        .spouses(List.of(spouses("alex", "sam")))
                        .trusts(List.of(beneficiaries("family")
                                .majorityInterestBeneficiaryIds(List.of(ALEX))
                                .majorityInterestGroups(List.of(group("alex", "sam"), group("sam")))
                                .build()))
                        .build()))
                .holdings(List.of(holding("family-n", "2026-02-28", 100)))
                .trades(List.of(sell("2026-03-01", "family-n", 100, "700", "1000"), buy("2026-03-10", "sam-n", 100)))
                .build());

        assertThat(response.dispositions().getFirst().suspendedLoss()).isEqualTo(Money.of("300"));
        assertThat(response.suspendedLosses().getFirst().realizations())
                .containsExactly(Realization.builder()
                        .date(day("2026-06-15"))
                        .transferorId(FAMILY)
                        .loss(Money.of("300"))
                        .build());
    }
}
