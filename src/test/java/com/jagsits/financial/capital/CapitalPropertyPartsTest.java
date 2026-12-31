package com.jagsits.financial.capital;

import static com.jagsits.financial.capital.CapitalPropertyTestUtils.X;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.account;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.buy;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.holding;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.person;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.sell;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.spouses;
import static com.jagsits.financial.capital.CapitalPropertyTestUtils.year;
import static com.jagsits.financial.common.testing.TestUtils.day;

import com.jagsits.financial.common.Units;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import java.math.BigDecimal;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The parts the calculator is made of, each on its own where a request reaches it only in passing: the order of a
 * day's deaths, an account's units through its trades, the facts at a time, and the rules' table.
 */
class CapitalPropertyPartsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId KIT = PersonId.of("kit");
    private static final PersonId JO = PersonId.of("jo");

    private static Units units(int units) {
        return Units.of(BigDecimal.valueOf(units));
    }

    // SameDayDeaths: s. 70(5)(b), a taker acquires "at the time of the death", so dies after it

    @Test
    void oneDeathFollowsAnotherThroughTheChains() {
        var deaths = new SameDayDeaths();
        deaths.add(ALEX, SAM);
        deaths.add(ALEX, KIT);
        deaths.add(SAM, JO);
        deaths.add(KIT, JO);
        deaths.add(JO, PersonId.of("lee"));

        assertThat(deaths.follows(SAM, ALEX)).isTrue();
        assertThat(deaths.follows(JO, ALEX)).isTrue();
        assertThat(deaths.follows(PersonId.of("lee"), ALEX)).isTrue();
        assertThat(deaths.follows(ALEX, JO)).isFalse();
        assertThat(deaths.follows(SAM, KIT)).isFalse();
        assertThat(deaths.follows(ALEX, PersonId.of("nobody"))).isFalse();
    }

    /** By day; a day's deaths by the chains, then as listed; the living aren't in it. */
    @Test
    void theDeadAreOrderedByDayThenByTheChainsThenAsListed() {
        var people = List.of(
                person("jo", "2026-06-15"),
                person("sam", "2026-06-15"),
                person("lee"),
                person("kit", "2026-03-01"),
                person("alex", "2026-06-15"));

        assertThat(new SameDayDeaths().order(people)).containsExactly(KIT, JO, SAM, ALEX);

        var chained = new SameDayDeaths();
        chained.add(ALEX, SAM);
        chained.add(SAM, JO);
        assertThat(chained.order(people)).containsExactly(KIT, ALEX, SAM, JO);

        // Chains at odds are refused before the calculator; were one to reach it, the listed order stands.
        var atOdds = new SameDayDeaths();
        atOdds.add(JO, SAM);
        atOdds.add(SAM, JO);
        assertThat(atOdds.order(people)).containsExactly(KIT, ALEX, JO, SAM);
        assertThat(atOdds.order(
                        List.of(person("kit", "2026-03-01"), person("sam", "2026-06-15"), person("jo", "2026-06-15"))))
                .containsExactly(KIT, SAM, JO);
    }

    // HeldProperty: an account's units after each event

    @Test
    void anAccountsUnitsAreItsStatementsAndItsTradesSince() {
        var property = new HeldProperty(CapitalPropertyTestUtils.NORMALIZER.normalize(CapitalPropertyRequest.builder()
                .people(List.of(person("alex")))
                .accounts(List.of(account("a", "alex"), account("b", "alex"), account("c", "alex")))
                .holdings(List.of(holding("a", "2026-01-31", 100), holding("a", "2026-03-31", 70)))
                .trades(List.of(
                        sell("2026-03-01", "a", 40, "400", "400"),
                        buy("2026-03-10", "b", 25),
                        buy("2026-03-20", "a", 10),
                        sell("2026-04-10", "b", 5, "50", "50")))
                .build()));
        var a = AccountId.of("a");
        var b = AccountId.of("b");
        var c = AccountId.of("c");

        assertThat(property.events()).hasSize(4);
        assertThat(property.lastOnOrBefore(day("2026-02-28"))).isEqualTo(-1);
        assertThat(property.lastOnOrBefore(day("2026-03-10"))).isEqualTo(1);
        assertThat(property.lastOnOrBefore(day("2027-01-01"))).isEqualTo(3);
        assertThat(property.units(a, X, -1)).isEqualTo(units(100));
        assertThat(property.units(a, X, 0)).isEqualTo(units(60));
        assertThat(property.units(a, X, 3)).isEqualTo(units(70));
        // Nothing before an account's first units, nor of a security it never held.
        assertThat(property.units(b, X, 0)).isEqualTo(Units.ZERO);
        assertThat(property.units(b, X, 1)).isEqualTo(units(25));
        assertThat(property.units(c, X, 3)).isEqualTo(Units.ZERO);
        assertThat(property.units(a, "Y", 3)).isEqualTo(Units.ZERO);
        // The fewest from just after one position through another.
        assertThat(property.lowest(a, X, -1, 3)).isEqualTo(units(60));
        assertThat(property.lowest(a, X, 0, 0)).isEqualTo(units(60));
        assertThat(property.lowest(a, X, 2, 3)).isEqualTo(units(70));
        assertThat(property.lowest(b, X, -1, 3)).isEqualTo(Units.ZERO);
        assertThat(property.lowest(b, X, 1, 3)).isEqualTo(units(20));
        assertThat(property.lowest(c, X, -1, 3)).isEqualTo(Units.ZERO);
        assertThat(property.acquisitions(X))
                .extracting(HeldProperty.Acquired::account, HeldProperty.Acquired::opening)
                .containsExactly(tuple(a, true), tuple(b, false), tuple(a, false));
        assertThat(property.acquisitions("Y")).isEmpty();
        assertThat(HeldProperty.firstOnOrAfter(property.acquisitions(X), day("2026-03-10")))
                .isEqualTo(1);
        assertThat(HeldProperty.firstOnOrAfter(property.acquisitions(X), day("2026-03-11")))
                .isEqualTo(2);
        assertThat(property.eventsOf("Y")).isEmpty();
        assertThat(property.eventsOf(X)).hasSize(4);
    }

    // YearlyAffiliations: the facts at a time

    @Test
    void theDeadByATimeAreThoseDeadBeforeItsDayOrAtItsEnd() {
        var facts = new YearlyAffiliations(
                List.of(year(2026).spouses(List.of(spouses("alex", "sam"))).build()),
                List.of(person("sam", "2026-09-01"), person("alex", "2026-06-15"), person("kit")));

        assertThat(facts.at(day("2026-06-14"), true).dead()).isEmpty();
        assertThat(facts.at(day("2026-06-14"), true)).isSameAs(facts.at(day("2026-01-01"), false));
        assertThat(facts.at(day("2026-06-15"), false).dead()).isEmpty();
        assertThat(facts.at(day("2026-06-15"), true).dead()).containsExactly(ALEX);
        assertThat(facts.at(day("2026-09-01"), false).dead()).containsExactly(ALEX);
        assertThat(facts.at(day("2026-09-02"), false).dead()).containsExactlyInAnyOrder(ALEX, SAM);
        assertThat(facts.deaths()).containsExactlyInAnyOrder(day("2026-06-15"), day("2026-09-01"));
        // The spouses to Alex's death, no one's after it.
        assertThat(facts.affiliated(Holder.taxpayer(ALEX), Holder.taxpayer(SAM), facts.at(day("2026-06-15"), false)))
                .isTrue();
        assertThat(facts.affiliated(Holder.taxpayer(ALEX), Holder.taxpayer(SAM), facts.at(day("2026-06-15"), true)))
                .isFalse();
        assertThat(facts.affiliated(Holder.taxpayer(SAM), Holder.taxpayer(ALEX), facts.at(day("2026-07-01"), false)))
                .isFalse();
        assertThat(facts.affiliated(Holder.taxpayer(ALEX), Holder.taxpayer(ALEX), facts.at(day("2026-07-01"), false)))
                .isFalse();
        // With no facts given a time is its own year's, and only a person themselves is affiliated.
        var none = new YearlyAffiliations(List.of(), List.of());
        assertThat(none.at(day("2031-05-05"), false).year().getValue()).isEqualTo(2031);
        assertThat(none.affiliated(Holder.taxpayer(ALEX), Holder.taxpayer(SAM), none.at(day("2031-05-05"), false)))
                .isFalse();
    }

    // The rules' table

    /** s. 112(3.2)(a)(iii): the estate's first three taxation years for a death from August 12, 2024, its first before. */
    @Test
    void anEstatesFirstTaxationYearsByTheDeath() {
        var rules = CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                .file();

        assertThat(rules.estatesFirstTaxationYears(day("2024-08-11"))).isEqualTo(1);
        assertThat(rules.estatesFirstTaxationYears(day("2024-08-12"))).isEqualTo(3);
        assertThat(rules.getCapitalDividendStopLossShare().value()).isEqualByComparingTo("0.5");
    }

    /** A validator is asked nothing of no request. */
    @Test
    void noRequestIsValid() {
        assertThat(new KnownCapitalPropertyReferences.Validator(CapitalPropertyTestUtils.RULES).isValid(null, null))
                .isTrue();
    }

    /** A request's and a response's small parts answer as they are given. */
    @Test
    void theRequestsAndTheResponsesOwnParts() {
        var corporation = CapitalPropertyRequest.Corporation.builder()
                .id(CorporationId.of("holdco"))
                .taxYearEnd(MonthDay.parse("--06-30"))
                .build();
        assertThat(corporation.findTaxYearEnd()).contains(MonthDay.parse("--06-30"));
        assertThat(CapitalPropertyTestUtils.corporation("opco").findTaxYearEnd())
                .isEmpty();
        assertThat(sell("2026-03-01", "a", 1, "1", "1").getType())
                .isEqualTo(CapitalPropertyRequest.Trade.Type.DISPOSITION);
        assertThat(buy("2026-03-01", "a", 1).getType()).isEqualTo(CapitalPropertyRequest.Trade.Type.ACQUISITION);

        var response = CapitalPropertyTestUtils.calculate(CapitalPropertyRequest.builder()
                .people(List.of(person("alex")))
                .accounts(List.of(account("a", "alex")))
                .trades(List.of(sell("2026-03-01", "a", 1, "2", "1")))
                .build());
        var warning = Warning.of(Year.of(2026), "TAKEN", List.of(), "an amount taken");
        assertThat(response.withAmountsTaken(List.of(warning)).warnings()).containsExactly(warning);
        assertThat(response.withAmountsTaken(List.of(warning)).dispositions()).isEqualTo(response.dispositions());
    }

    // The dead's spouses, interests and groups

    /**
     * The year's facts are read without the dead's spouses and their interests as a trust's beneficiary, and the
     * shares the year gives them stand for whoever took them. Sam, who controls HoldCo and is the family trust's
     * majority-interest beneficiary, dies on June 15: before, Alex (her spouse) is affiliated with HoldCo ((b)(iii)),
     * HoldCo with the trust ((g)(ii)), and the two trusts with her their one group each ((h)(iii)); after, none is.
     * Kit and Jo, married, a trust of Kit's and one whose group is Jo alone stay as they were.
     */
    @Test
    void theYearsFactsWithoutTheDead() {
        var holdco = CorporationId.of("holdco");
        var family = TrustId.of("family");
        var second = TrustId.of("second");
        var kits = TrustId.of("kits");
        var facts = new YearlyAffiliations(
                List.of(year(2026)
                        .spouses(List.of(spouses("alex", "sam"), spouses("kit", "jo")))
                        .corporations(List.of(Shareholdings.builder()
                                .corporationId(holdco)
                                .shareClasses(List.of(ShareClass.builder()
                                        .id(CapitalPropertyTestUtils.VOTING)
                                        .voting(true)
                                        .issuedShares(BigDecimal.valueOf(100))
                                        .build()))
                                .shareholders(List.of(Shareholding.builder()
                                        .holderId(SAM)
                                        .shareClassId(CapitalPropertyTestUtils.VOTING)
                                        .shares(BigDecimal.valueOf(60))
                                        .build()))
                                .build()))
                        .trusts(List.of(
                                beneficiaries(family, List.of(SAM), List.of(List.of(SAM)), KIT),
                                beneficiaries(second, List.of(), List.of(List.of(SAM), List.of(SAM, ALEX)), KIT),
                                beneficiaries(kits, List.of(KIT), List.of(List.of(KIT)), KIT),
                                beneficiaries(TrustId.of("jos"), List.of(), List.of(List.of(JO)), KIT)))
                        .build()),
                List.of(person("alex"), person("sam", "2026-06-15"), person("kit"), person("jo")));
        var before = facts.at(day("2026-06-15"), false);
        var after = facts.at(day("2026-06-16"), false);

        assertThat(facts.affiliated(Holder.taxpayer(ALEX), Holder.taxpayer(holdco), before))
                .isTrue();
        assertThat(facts.affiliated(Holder.taxpayer(ALEX), Holder.taxpayer(holdco), after))
                .isFalse();
        assertThat(facts.affiliated(Holder.taxpayer(holdco), Holder.taxpayer(family), before))
                .isTrue();
        assertThat(facts.affiliated(Holder.taxpayer(holdco), Holder.taxpayer(family), after))
                .isFalse();
        assertThat(facts.affiliated(Holder.taxpayer(family), Holder.taxpayer(second), before))
                .isTrue();
        assertThat(facts.affiliated(Holder.taxpayer(family), Holder.taxpayer(second), after))
                .isFalse();
        assertThat(facts.affiliated(Holder.taxpayer(KIT), Holder.taxpayer(JO), after))
                .isTrue();
        assertThat(facts.affiliated(Holder.taxpayer(kits), Holder.taxpayer(JO), after))
                .isTrue();
        // Kit, his trust's majority-interest beneficiary, is affiliated with the one member of the other's group.
        assertThat(facts.affiliated(Holder.taxpayer(kits), Holder.taxpayer(TrustId.of("jos")), after))
                .isTrue();
    }

    private static CapitalPropertyRequest.TrustBeneficiaries beneficiaries(
            TrustId trust, List<PersonId> majority, List<List<PersonId>> groups, PersonId contributor) {
        return CapitalPropertyRequest.TrustBeneficiaries.builder()
                .trustId(trust)
                .contributorIds(List.of(contributor))
                .majorityInterestBeneficiaryIds(List.<PartyId>copyOf(majority))
                .majorityInterestGroups(groups.stream()
                        .map(group -> CapitalPropertyRequest.MajorityInterestGroup.builder()
                                .beneficiaryIds(List.<PartyId>copyOf(group))
                                .build())
                        .toList())
                .build();
    }
}
