package com.jagsits.financial.corporate.association;

import static com.jagsits.financial.corporate.association.AssociationTestUtils.businessLimitNil;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.c;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.fixed;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.groups;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.shareClass;

import com.jagsits.financial.common.id.Id;
import com.jagsits.financial.corporate.association.AssociationResponse.RelatedAndAssociated;
import com.jagsits.financial.corporate.association.AssociationResponse.Relationship;
import com.jagsits.financial.corporate.association.AssociationTestUtils.Req;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/**
 * The association calculator at whole cases worked by hand from the law before the engine ran, each with its working:
 * shares deemed through trusts and a corporate beneficiary (ITA s. 256(1.2)(d), (f)), a trustee's death (s. 104(1)),
 * a minor's shares (s. 256(1.3)), a taxation year of its own (s. 249.1(1)(a)), and a third corporation's holdings and
 * election (s. 256(2)), each with the relationships s. 251 and Schedule 9 give. Each asserts what its working
 * concludes; a list whose order the law doesn't set is compared in any order.
 */
class AssociationWorkedExamplesTest implements WithAssertions {

    private static RelatedAndAssociated corporation(AssociationResponse response, String id) {
        return response.corporations().get(c(id));
    }

    private static List<String> ids(List<? extends Id> ids) {
        return ids.stream().map(Id::value).toList();
    }

    /** Each individual's relatives (s. 251(2)(a)), those with none left out. */
    private static Map<String, List<String>> relatives(AssociationResponse response) {
        var relatives = new LinkedHashMap<String, List<String>>();
        response.relatedIndividuals().forEach((person, others) -> {
            if (!others.isEmpty()) {
                relatives.put(person.value(), ids(others));
            }
        });
        return relatives;
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    /** T2 Schedule 9: each line's corporation, code (line 400) and lines 500 to 650. */
    private ListAssert<Tuple> assertSchedule9(AssociationResponse response, String filer) {
        return assertThat(corporation(response, filer).schedule9().stream()
                .map(l -> tuple(
                        l.corporationId().value(),
                        l.relationship(),
                        plain(l.commonShares()),
                        plain(l.commonSharesShare().value()),
                        plain(l.preferredShares()),
                        plain(l.preferredSharesShare().value())))
                .toList());
    }

    /** A line of the filer's Schedule 9 on which it holds none of the corporation's shares. */
    private Tuple line(String corporation, Relationship relationship) {
        return line(corporation, relationship, "0", "0");
    }

    private Tuple line(String corporation, Relationship relationship, String common, String commonShare) {
        return tuple(corporation, relationship, common, commonShare, "0", "0");
    }

    private ListAssert<String> assertNotAtArmsLength(AssociationResponse response, String corporation) {
        return assertThat(ids(corporation(response, corporation).notAtArmsLengthPersons()));
    }

    // s. 256(1.2)(f), (d): shares deemed through trusts and a corporate beneficiary

    /**
     * The family trust owns all 100 of OpCo's and all 100 of HoldCo's voting common shares; its beneficiaries are Alex,
     * whose interest is worth 30% of all of them, and HoldCo, 70%, neither by a discretion. Alex owns all of SideCo.
     *
     * <p>s. 256(1.2)(f)(iii): Alex is deemed to own 30 of OpCo's and 30 of HoldCo's shares, HoldCo 70 of OpCo's (and 70
     * of its own, which (d), deeming shares owned by "another corporation" its shareholders', never passes on). (d):
     * the 70 OpCo shares deemed HoldCo's are deemed its shareholder's, the trust's, which already owns them: nothing
     * new is deemed, and the request isn't refused as a circle. Alex owns 30%, no more (the endless series would give
     * him 30% + 70% x 30% + ... = 100%, controlling both and associating SideCo with them). HoldCo controls OpCo (70
     * votes): they are associated (s. 256(1)(a)). Alex controls SideCo and neither of the others; a trust is related to
     * no one under s. 251(2), so SideCo is associated with no one. Not at arm's length (s. 251(1)): OpCo and HoldCo
     * each with the trust (its controller, s. 251(2)(b)(i)) and each other (both controlled by it, (c)(i)); SideCo with
     * Alex and the trust, of which Alex is a beneficiary ((b), s. 248(25)(a)).
     */
    @Test
    void aTrustHoldingItsCorporateBeneficiaryDeemsItsSharesOnce() {
        var response = Req.of("alex")
                .trustWithBeneficiaries(
                        "family-trust",
                        List.of(),
                        null,
                        List.of(),
                        List.of(fixed("alex", "0.3"), fixed("holdco", "0.7")))
                .corporation("opco")
                .corporation("holdco")
                .corporation("sideco")
                .holds("family-trust", "opco", 100)
                .holds("family-trust", "holdco", 100)
                .holds("alex", "sideco", 100)
                .run();

        assertThat(groups(response)).containsExactly(Set.of("opco", "holdco"));
        assertThat(corporation(response, "sideco").associated()).isFalse();
        assertNotAtArmsLength(response, "opco").containsExactlyInAnyOrder("family-trust", "holdco");
        assertNotAtArmsLength(response, "holdco").containsExactlyInAnyOrder("family-trust", "opco");
        assertNotAtArmsLength(response, "sideco").containsExactlyInAnyOrder("alex", "family-trust");
    }

    /**
     * Pat's estate owns all 100 of OpCo's voting common shares; under Pat's will Alex's interest is worth 40% of all of
     * them and Robin's 60%, neither by a discretion. Robin died after Pat: Robin's interest is now Robin's estate's,
     * whose one beneficiary, Sam, takes all of it by a fixed interest. Sam owns all of SamCo; Alex and Sam are
     * unrelated.
     *
     * <p>s. 256(1.2)(f)(iii): Alex is deemed to own 40 of OpCo's shares, Robin's estate 60; (f) deems shares "owned, or
     * deemed by this subsection to be owned, ... by a trust" its beneficiaries', so the 60 are Sam's: Sam controls OpCo
     * (more than half its value and votes, (c)) and SamCo, associated (s. 256(1)(b)). Not at arm's length (s. 251(1);
     * worked after the engine ran): OpCo with Pat's estate alone (its controller, s. 251(2)(b)(i)); SamCo with Sam (its
     * controller), Robin's estate (Sam its beneficiary, (b), s. 248(25)(a)) and Pat's estate (Sam beneficially
     * interested in it through Robin's estate, s. 248(25)(a)).
     */
    @Test
    void anHeirsEstatePassesItsDeemedSharesToItsBeneficiary() {
        var response = Req.of("alex", "sam")
                .in(2027)
                .trustWithBeneficiaries(
                        "estate-of-pat",
                        List.of(),
                        null,
                        List.of(),
                        List.of(fixed("alex", "0.4"), fixed("estate-of-robin", "0.6")))
                .trustWithBeneficiaries("estate-of-robin", List.of(), null, List.of(), List.of(fixed("sam", null)))
                .corporation("opco")
                .corporation("samco")
                .holds("estate-of-pat", "opco", 100)
                .holds("sam", "samco", 100)
                .run();

        assertThat(groups(response)).containsExactly(Set.of("opco", "samco"));
        assertNotAtArmsLength(response, "opco").containsExactly("estate-of-pat");
        assertNotAtArmsLength(response, "samco").containsExactlyInAnyOrder("sam", "estate-of-robin", "estate-of-pat");
    }

    // s. 104(1): a trustee's death

    /**
     * Alex's trust holds all of OpCo and Jordan's trust all of ServiceCo (100 voting common shares each), Alex and
     * Jordan their one discretionary beneficiaries; Sam, the trustee of both, dies on December 31, 2027, a period of
     * its own with no trustees. No one is related to anyone. The year of the projection
     * corporations-hst-quick-associate-trustee-dies whose association it is.
     *
     * <p>To December 31 each trust is read to include Sam (s. 104(1)), who controls both corporations: associated at a
     * time in the year, so for the year (s. 256(1)), one group. For s. 251 too: both controlled by Sam, they're related
     * (s. 251(2)(c)(i)), each related to Sam ((b)(i)) and to its trust controlling it. From December 31, the year's
     * end: Alex is deemed to own all of OpCo's shares and Jordan all of ServiceCo's (s. 256(1.2)(f)(ii)), unrelated,
     * neither holding the other's: nothing associated at the year's end. Schedule 9: each lists the other, associated
     * at a time in the year (neither the other's parent or subsidiary), holding none of its shares at the year's end.
     */
    @Test
    void aTrusteeDyingOnTheYearsLastDayLeavesThemAssociatedForTheYearNotAtItsEnd() {
        var response = Req.of("alex", "sam", "jordan")
                .in(2027)
                .trust("alex-trust", List.of("sam"), null, "alex")
                .trust("jordan-trust", List.of("sam"), null, "jordan")
                .corporation("opco")
                .corporation("serviceco")
                .holds("alex-trust", "opco", 100)
                .holds("jordan-trust", "serviceco", 100)
                .from(LocalDate.parse("2027-12-31"))
                .trusteeDies("sam")
                .holds("alex-trust", "opco", 100)
                .holds("jordan-trust", "serviceco", 100)
                .run();

        assertThat(groups(response)).containsExactly(Set.of("opco", "serviceco"));
        assertThat(corporation(response, "opco").associatedAtYearEnd()).isEmpty();
        assertThat(corporation(response, "serviceco").associatedAtYearEnd()).isEmpty();
        assertSchedule9(response, "opco").containsExactly(line("serviceco", Relationship.ASSOCIATED));
        assertSchedule9(response, "serviceco").containsExactly(line("opco", Relationship.ASSOCIATED));
        assertThat(ids(corporation(response, "opco").relatedCorporations())).containsExactly("serviceco");
        assertThat(ids(corporation(response, "opco").relatedIndividuals())).containsExactly("sam");
        assertThat(ids(corporation(response, "opco").relatedTrusts())).containsExactly("alex-trust");
        assertThat(ids(corporation(response, "serviceco").relatedIndividuals())).containsExactly("sam");
        assertThat(ids(corporation(response, "serviceco").relatedTrusts())).containsExactly("jordan-trust");
    }

    // s. 256(1.3): a minor's shares

    /**
     * Alex owns all of Alex Consulting; Jordan, Alex's child, under 18 all of 2026 (born June 1, 2010), owns all of
     * Jordan Designs and manages its business and affairs without a significant degree of Alex's influence.
     *
     * <p>Without the exception s. 256(1.3) would deem Jordan's shares Alex's, who would control both (s.
     * 256(1)(a)); the exception keeps them Jordan's alone. Jordan and Alex each control their own and neither owns
     * shares of the other's: none of (b) to (e) applies, no group. s. 256(1.3) is for association only: each
     * corporation is controlled by one person, Alex and Jordan related (s. 251(2)(a), (6)(a)), so the two corporations
     * are related (s. 251(2)(c)(ii)), each one's Schedule 9 listing the other as related, owning none of its shares.
     * Not at arm's length (s. 251(1)(a); worked after the engine ran): each with Alex, Jordan and the other
     * corporation.
     */
    @Test
    void aMinorManagingTheirOwnCorporationKeepsItsSharesTheirs() {
        var response = Req.of("alex")
                .child("jordan", LocalDate.parse("2010-06-01"), "alex")
                .manages("jordan", "jordanco")
                .related("alex", "jordan")
                .corporation("alexco")
                .corporation("jordanco")
                .holds("alex", "alexco", 100)
                .holds("jordan", "jordanco", 100)
                .run();

        assertThat(groups(response)).isEmpty();
        assertSchedule9(response, "alexco").containsExactly(line("jordanco", Relationship.RELATED));
        assertSchedule9(response, "jordanco").containsExactly(line("alexco", Relationship.RELATED));
        assertThat(relatives(response)).isEqualTo(Map.of("alex", List.of("jordan"), "jordan", List.of("alex")));
        assertNotAtArmsLength(response, "alexco").containsExactlyInAnyOrder("alex", "jordan", "jordanco");
        assertNotAtArmsLength(response, "jordanco").containsExactlyInAnyOrder("alex", "jordan", "alexco");
    }

    // s. 249.1(1)(a), 256(1): a taxation year of its own

    /**
     * AB Holdings and CD Operations have the taxation year July 1, 2026 to June 30, 2027, its year 2027, the calendar
     * year of its end (s. 249(1.1)). Alex holds all of both; on January 1, 2027 he sells CD to Sam, not related to him.
     *
     * <p>To December 31 Alex controls both: associated (s. 256(1)(b)) at a time in the year, so for the year, one
     * group; from January 1 none of (a) to (e) holds, which doesn't undo the first period's. At June 30, 2027 they
     * aren't associated. Related (s. 251(2)(c)(i)) at a time in the year: AB and CD. The individuals related to each
     * ((b)(i), a controller): AB Alex; CD Alex, then Sam. Alex and Sam aren't related to each other. Not at arm's
     * length (s. 251(1)(a)): AB with Alex and CD; CD with Alex, Sam and AB. Schedule 9: each lists the other as
     * associated, no shares held either way. Worked after the engine ran: each one's controllers (s. 251.1(1)(b)) are
     * the end of the taxation year's, AB's Alex and CD's Sam.
     */
    @Test
    void aTaxationYearAcrossTwoCalendarYearsIsAssociatedAsAWhole() {
        var response = Req.of("alex", "sam")
                .taxYear("2026-07-01", "2027-06-30")
                .corporation("ab")
                .corporation("cd")
                .holds("alex", "ab", 100)
                .holds("alex", "cd", 100)
                .from(LocalDate.parse("2027-01-01"))
                .holds("alex", "ab", 100)
                .holds("sam", "cd", 100)
                .run();

        assertThat(response.year()).isEqualTo(Year.of(2027));
        assertThat(response.taxYearStart()).isEqualTo(LocalDate.parse("2026-07-01"));
        assertThat(response.taxYearEnd()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(groups(response)).containsExactly(Set.of("ab", "cd"));
        assertThat(corporation(response, "ab").associatedAtYearEnd()).isEmpty();
        assertThat(corporation(response, "cd").associatedAtYearEnd()).isEmpty();
        assertSchedule9(response, "ab").containsExactly(line("cd", Relationship.ASSOCIATED));
        assertSchedule9(response, "cd").containsExactly(line("ab", Relationship.ASSOCIATED));
        assertThat(ids(corporation(response, "ab").relatedCorporations())).containsExactly("cd");
        assertThat(ids(corporation(response, "cd").relatedCorporations())).containsExactly("ab");
        assertThat(ids(corporation(response, "ab").relatedIndividuals())).containsExactly("alex");
        assertThat(ids(corporation(response, "cd").relatedIndividuals())).containsExactlyInAnyOrder("alex", "sam");
        assertThat(relatives(response)).isEmpty();
        assertNotAtArmsLength(response, "ab").containsExactlyInAnyOrder("alex", "cd");
        assertNotAtArmsLength(response, "cd").containsExactlyInAnyOrder("alex", "sam", "ab");
        assertThat(corporation(response, "ab").controlledBy())
                .map(AssociationWorkedExamplesTest::ids)
                .containsExactly(List.of("alex"));
        assertThat(corporation(response, "cd").controlledBy())
                .map(AssociationWorkedExamplesTest::ids)
                .containsExactly(List.of("sam"));
    }

    /**
     * s. 249.1(1)(a): no fiscal period of a corporation ends more than 53 weeks after it began. One beginning at the
     * start of January 1, 2026 reaches 53 weeks (371 days) at the start of January 7, 2027, so it can end at the end of
     * January 6, 2027: 365 + 6 = 371 days, the longest accepted (a day more is refused,
     * invalid-tax-year-of-53-weeks-and-a-day). Its year is 2027, the calendar year of its end (s. 249(1.1)). Alex alone
     * holds OpCo: nothing associated.
     */
    @Test
    void aTaxationYearOfExactly53WeeksIsTaken() {
        var response = Req.of("alex")
                .taxYear("2026-01-01", "2027-01-06")
                .corporation("opco")
                .holds("alex", "opco", 100)
                .run();

        assertThat(response.year()).isEqualTo(Year.of(2027));
        assertThat(response.taxYearStart()).isEqualTo(LocalDate.parse("2026-01-01"));
        assertThat(response.taxYearEnd()).isEqualTo(LocalDate.parse("2027-01-06"));
        assertThat(groups(response)).isEmpty();
        assertThat(corporation(response, "opco").associated()).isFalse();
    }

    // s. 256(2): a third corporation

    /**
     * T4012 (2025), Schedule 9, condition 6: "Corp AB owns 100% of the issued share capital of Corp CD. It also owns
     * 25% of the class A shares (other than shares of a specified class) of Corp XY, whose controlling shareholder is
     * Billy. Billy's brother controls Corp AB. Corps AB, CD, and XY are associated." Alex is Billy, Sam his brother.
     *
     * <p>AB controls CD (s. 256(1)(a)); Schedule 9: CD is AB's subsidiary (100 common shares, 100%), AB CD's parent. AB
     * is Sam's, XY Alex's (75 votes), related; AB's 25 XY shares are deemed its shareholders' by value (s.
     * 256(1.2)(d)), all Sam's: (c), associated; Schedule 9: XY is AB's associate (25 common, 25%), AB XY's (holding
     * none of AB). CD and XY: Sam controls CD through AB (s. 256(6.1)) and owns 25 of XY's, so (c) again (and s.
     * 256(2)); Schedule 9 associated, no shares either way. One group. Related (s. 251(2)): AB and CD ((c)(i)), AB and
     * XY and CD and XY ((c)(ii)); each corporation related to Alex and Sam ((b)(i), (iii)). Not at arm's length (s.
     * 251(1)(a); worked after the engine ran): each with Alex, Sam and the other two.
     *
     * <p>CD's controllers (s. 251.1(1)(b)), worked from the law before the engine ran again, for a defect found: AB,
     * which holds all its votes, and Sam through AB (s. 251.1(3), indirectly), each alone ((b)(i)). AB and Sam together
     * are no group beside that: either controls it without the other (docs/model/association.md, Readings).
     */
    @Test
    void aCorporationAssociatesTwoThroughItsHoldings() {
        var response = Req.of("alex", "sam")
                .related("alex", "sam")
                .corporation("ab")
                .corporation("cd")
                .corporation("xy", shareClass("a", true, true, false, 100, 1))
                .holds("sam", "ab", 100)
                .holds("ab", "cd", 100)
                .holds("alex", "xy", "a", 75)
                .holds("ab", "xy", "a", 25)
                .run();

        assertThat(groups(response)).containsExactly(Set.of("ab", "cd", "xy"));
        assertSchedule9(response, "ab")
                .containsExactlyInAnyOrder(
                        line("cd", Relationship.SUBSIDIARY, "100", "1"),
                        line("xy", Relationship.ASSOCIATED, "25", "0.25"));
        assertSchedule9(response, "cd")
                .containsExactlyInAnyOrder(line("ab", Relationship.PARENT), line("xy", Relationship.ASSOCIATED));
        assertSchedule9(response, "xy")
                .containsExactlyInAnyOrder(line("ab", Relationship.ASSOCIATED), line("cd", Relationship.ASSOCIATED));
        assertThat(ids(corporation(response, "ab").relatedCorporations())).containsExactlyInAnyOrder("cd", "xy");
        assertThat(ids(corporation(response, "cd").relatedCorporations())).containsExactlyInAnyOrder("ab", "xy");
        assertThat(ids(corporation(response, "xy").relatedCorporations())).containsExactlyInAnyOrder("ab", "cd");
        for (var id : List.of("ab", "cd", "xy")) {
            assertThat(ids(corporation(response, id).relatedIndividuals())).containsExactlyInAnyOrder("alex", "sam");
        }
        assertNotAtArmsLength(response, "ab").containsExactlyInAnyOrder("alex", "sam", "cd", "xy");
        assertNotAtArmsLength(response, "cd").containsExactlyInAnyOrder("alex", "sam", "ab", "xy");
        assertNotAtArmsLength(response, "xy").containsExactlyInAnyOrder("alex", "sam", "ab", "cd");
        assertThat(corporation(response, "cd").controlledBy())
                .map(AssociationWorkedExamplesTest::ids)
                .containsExactlyInAnyOrder(List.of("sam"), List.of("ab"));
    }

    /**
     * Alex and Sam are unrelated. Alex owns all 100 voting common shares of A Co, Sam all of B Co's. C Co has 100
     * voting preferred shares at $1, all Alex's, and 100 non-voting common shares at $10, all Sam's; C Co elects on
     * Schedule 28.
     *
     * <p>A Co and C Co: Alex controls both by votes: associated (s. 256(1)(b)), related (s. 251(2)(c)(i)) and
     * affiliated (s. 251.1(1)(c)(i)). B Co and C Co: Sam controls C Co by value ($1,000 of $1,100, s. 256(1.2)(c)), so
     * associated ((b)); holding no votes, Sam doesn't control it under s. 251 or 251.1: neither related nor affiliated.
     * A Co and B Co: not directly associated, related or affiliated, but both associated with C Co, so associated with
     * each other (s. 256(2)(a)): each of the three is associated (T2 line 160) and lists the other two on Schedule 9 as
     * associated, no shares held, and associated at the year's end. For s. 125, C Co's election deems A Co and B Co not
     * associated with each other (s. 256(2)(b)(ii)): two groups, A Co with C Co and B Co with C Co, and C Co's business
     * limit nil.
     */
    @Test
    void aThirdCorporationsElectionSplitsItsGroupAndNilsItsBusinessLimit() {
        var response = Req.of("alex", "sam")
                .corporation("a-co")
                .corporation("b-co")
                .corporation(
                        "c-co",
                        shareClass("voting", true, false, false, 100, 1),
                        shareClass("common", false, true, false, 100, 10))
                .holds("alex", "a-co", 100)
                .holds("sam", "b-co", 100)
                .holds("alex", "c-co", "voting", 100)
                .holds("sam", "c-co", "common", 100)
                .elects("c-co")
                .run();

        for (var id : List.of("a-co", "b-co", "c-co")) {
            assertThat(corporation(response, id).associated()).as(id).isTrue();
        }
        assertSchedule9(response, "a-co")
                .containsExactlyInAnyOrder(
                        line("b-co", Relationship.ASSOCIATED), line("c-co", Relationship.ASSOCIATED));
        assertSchedule9(response, "b-co")
                .containsExactlyInAnyOrder(
                        line("a-co", Relationship.ASSOCIATED), line("c-co", Relationship.ASSOCIATED));
        assertSchedule9(response, "c-co")
                .containsExactlyInAnyOrder(
                        line("a-co", Relationship.ASSOCIATED), line("b-co", Relationship.ASSOCIATED));
        assertThat(ids(corporation(response, "a-co").associatedAtYearEnd())).containsExactlyInAnyOrder("b-co", "c-co");
        assertThat(ids(corporation(response, "b-co").associatedAtYearEnd())).containsExactlyInAnyOrder("a-co", "c-co");
        assertThat(ids(corporation(response, "c-co").associatedAtYearEnd())).containsExactlyInAnyOrder("a-co", "b-co");
        assertThat(groups(response)).containsExactlyInAnyOrder(Set.of("a-co", "c-co"), Set.of("b-co", "c-co"));
        assertThat(businessLimitNil(response)).containsExactly("c-co");
        assertThat(ids(corporation(response, "a-co").relatedCorporations())).containsExactly("c-co");
        assertThat(ids(corporation(response, "b-co").relatedCorporations())).isEmpty();
        assertThat(ids(corporation(response, "c-co").relatedCorporations())).containsExactly("a-co");
        assertThat(ids(corporation(response, "a-co").affiliatedPersons()))
                .contains("c-co")
                .doesNotContain("b-co");
        assertThat(ids(corporation(response, "b-co").affiliatedPersons())).doesNotContain("a-co", "c-co");
    }

    /**
     * ITA s. 256(4) trustee saving through a $0-FMV voting holding corporation (with s. 256(6.1)(a) voting control):
     * Alex is sole executor of two unrelated deceased individuals' estates (Estate A and Estate B). Estate A holds 100%
     * of $0-FMV voting preferred shares of HoldCo A, which holds 100% of $0-FMV voting preferred shares of OpCo A;
     * Estate B directly holds 100% of OpCo B. Both OpCo A and OpCo B are controlled by Alex solely as executor of
     * estates created on the deaths of unrelated individuals, so s. 256(4) deems them not associated.
     */
    @Test
    void trusteeSavingReachesThroughZeroFmvVotingHoldingCorporation() {
        var response = Req.of("alex", "deceased-a", "deceased-b")
                .trust("estate-a", List.of("alex"), "deceased-a")
                .trust("estate-b", List.of("alex"), "deceased-b")
                .corporation("holdco-a", shareClass("voting", true, false, false, 100, 0))
                .corporation("opco-a", shareClass("voting", true, false, false, 100, 0))
                .corporation("opco-b")
                .holds("estate-a", "holdco-a", "voting", 100)
                .holds("holdco-a", "opco-a", "voting", 100)
                .holds("estate-b", "opco-b", 100)
                .run();

        assertThat(groups(response)).containsExactly(Set.of("holdco-a", "opco-a"));
        assertThat(corporation(response, "opco-b").associated()).isFalse();
    }

    @Test
    void groupsRejectsSubsetOverflow() {
        var tooMany = java.util.stream.IntStream.range(0, Groups.MAX_SUBSET_SIZE + 1)
                .mapToObj(i -> com.jagsits.financial.common.id.PersonId.of("p" + i))
                .map(com.jagsits.financial.common.id.PartyId.class::cast)
                .toList();
        assertThatThrownBy(() -> Groups.of(tooMany))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Too many persons");
    }
}
