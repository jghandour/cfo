package com.jagsits.financial.corporate.association;

import static com.jagsits.financial.corporate.association.AssociationTestUtils.JAN_1;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.YEAR;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.associated;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.businessLimitNil;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.c;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.commonClass;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.groups;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.p;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.relatedCorps;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.sc;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.shareClass;
import static com.jagsits.financial.corporate.association.AssociationTestUtils.t;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.association.AssociationTestUtils.Req;
import jakarta.validation.ConstraintValidatorContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Pure JUnit tests covering ITA ss. 251, 251.1, and 256 association/related/affiliated rules, T4012's six conditions,
 * IT-64R4 ¶32 and s. 256(4) trustee saving, Schedule 28 elections, normalizer completion, and all request validators.
 */
class AssociationRulesAndValidationTest implements WithAssertions {

    private static final LocalDate JUL_1 = LocalDate.parse("2026-07-01");
    private static final LocalDate DEC_31 = LocalDate.parse("2026-12-31");

    @Nested
    class SixConditionsAndCoreRules {

        @Test
        void conditionOneOneControlsTheOther() {
            var result = Req.of()
                    .corporation("X")
                    .corporation("Y")
                    .corporation("Z")
                    .holds("X", "Y", 100)
                    .holds("Y", "Z", 51)
                    .run();

            assertThat(associated(result, "X")).containsExactly("Y", "Z");
            assertThat(groups(result)).containsExactly(Set.of("X", "Y", "Z"));
            assertThat(result.corporations().get(c("Y")).schedule9())
                    .extracting(l -> l.corporationId().value(), AssociationResponse.Schedule9Line::relationship)
                    .containsExactly(
                            tuple("X", AssociationResponse.Relationship.PARENT),
                            tuple("Z", AssociationResponse.Relationship.SUBSIDIARY));
            var z = result.corporations().get(c("Y")).schedule9().get(1);
            assertThat(z.commonShares()).isEqualByComparingTo("51");
            assertThat(z.commonSharesShare().value()).isEqualByComparingTo("0.51");
        }

        @Test
        void conditionTwoTheSameGroupControlsBoth() {
            var result = Req.of("Bob", "Ike")
                    .corporation("ABC")
                    .corporation("XYZ")
                    .holds("Bob", "ABC", 40)
                    .holds("Ike", "ABC", 20)
                    .holds("Bob", "XYZ", 30)
                    .holds("Ike", "XYZ", 40)
                    .run();

            assertThat(associated(result, "ABC")).containsExactly("XYZ");
        }

        @Test
        void conditionThreeRelatedControllersOneWithAQuarter() {
            var result = Req.of("Billy", "Brother")
                    .related("Billy", "Brother")
                    .corporation("AB")
                    .corporation("CD")
                    .holds("Billy", "AB", 100)
                    .holds("Billy", "CD", 25)
                    .holds("Brother", "CD", 75)
                    .run();

            assertThat(associated(result, "AB")).containsExactly("CD");
        }

        @Test
        void conditionFourAPersonAndARelatedGroupBothDirections() {
            var result = Req.of("Buddy", "Daughter1", "Daughter2")
                    .related("Buddy", "Daughter1")
                    .related("Buddy", "Daughter2")
                    .related("Daughter1", "Daughter2")
                    .corporation("AY")
                    .corporation("AZ", commonClass(100), shareClass("A", false, false, false, 100, 1))
                    .holds("Buddy", "AY", 100)
                    .holds("Daughter1", "AZ", 50)
                    .holds("Daughter2", "AZ", 50)
                    .holds("Buddy", "AZ", "A", 50)
                    .run();

            assertThat(associated(result, "AY")).containsExactly("AZ");

            // Reversed order in request exercises personAndRelatedGroup(personsY, controllersX, ...)
            var reversed = Req.of("Buddy", "Daughter1", "Daughter2")
                    .related("Buddy", "Daughter1")
                    .related("Buddy", "Daughter2")
                    .related("Daughter1", "Daughter2")
                    .corporation("AZ", commonClass(100), shareClass("A", false, false, false, 100, 1))
                    .corporation("AY")
                    .holds("Daughter1", "AZ", 50)
                    .holds("Daughter2", "AZ", 50)
                    .holds("Buddy", "AZ", "A", 50)
                    .holds("Buddy", "AY", 100)
                    .run();

            assertThat(associated(reversed, "AZ")).containsExactly("AY");
        }

        @Test
        void conditionFiveTwoRelatedGroups() {
            var family = Req.of("Anne", "D1", "D2", "S1", "S2");
            var children = new String[] {"D1", "D2", "S1", "S2"};
            for (int i = 0; i < children.length; i++) {
                family.related("Anne", children[i]);
                for (int j = i + 1; j < children.length; j++) {
                    family.related(children[i], children[j]);
                }
            }
            var result = family.corporation("One")
                    .corporation("Two")
                    .holds("Anne", "One", 33)
                    .holds("D1", "One", 33)
                    .holds("D2", "One", 34)
                    .holds("Anne", "Two", 33)
                    .holds("S1", "Two", 33)
                    .holds("S2", "Two", 34)
                    .run();

            assertThat(associated(result, "One")).containsExactly("Two");
        }

        @Test
        void conditionSixThroughAThirdCorporation() {
            var result = Req.of("Billy", "Brother")
                    .related("Billy", "Brother")
                    .corporation("AB")
                    .corporation("CD")
                    .corporation("XY")
                    .holds("Brother", "AB", 100)
                    .holds("AB", "CD", 100)
                    .holds("AB", "XY", 25)
                    .holds("Billy", "XY", 75)
                    .run();

            assertThat(associated(result, "CD")).containsExactly("AB", "XY");
            assertThat(groups(result)).containsExactly(Set.of("AB", "CD", "XY"));
        }

        @Test
        void relatedControllersWithoutAQuarterAreRelatedOnly() {
            var result = Req.of("Billy", "Brother")
                    .related("Billy", "Brother")
                    .corporation("AB")
                    .corporation("CD")
                    .holds("Billy", "AB", 100)
                    .holds("Brother", "CD", 100)
                    .run();

            assertThat(associated(result, "AB")).isEmpty();
            assertThat(result.corporations().get(c("AB")).schedule9())
                    .extracting(l -> l.corporationId().value(), AssociationResponse.Schedule9Line::relationship)
                    .containsExactly(tuple("CD", AssociationResponse.Relationship.RELATED));
            assertThat(groups(result)).isEmpty();
        }

        @Test
        void specifiedClassExcludedAndControlByValue() {
            var specified = Req.of("Billy", "Brother")
                    .related("Billy", "Brother")
                    .corporation("AB")
                    .corporation("CD", commonClass(100), shareClass("A", false, false, true, 100, 1))
                    .holds("Billy", "AB", 100)
                    .holds("Brother", "CD", 100)
                    .holds("Billy", "CD", "A", 25)
                    .run();
            assertThat(associated(specified, "AB")).isEmpty();
            assertThat(relatedCorps(specified, "AB")).containsExactly("CD");

            var byValue = Req.of("Alex", "Sam")
                    .corporation(
                            "X",
                            shareClass("V", true, false, false, 10, 1),
                            shareClass("C", false, true, false, 100, 10))
                    .corporation("Y")
                    .holds("Sam", "X", "V", 10)
                    .holds("Alex", "X", "C", 100)
                    .holds("Alex", "Y", 100)
                    .run();
            assertThat(associated(byValue, "X")).containsExactly("Y");
            assertThat(relatedCorps(byValue, "X")).isEmpty();
        }

        @Test
        void minorsTurning18AndIndependentlyManaged() {
            var minor = Req.of("Alex")
                    .child("Kid", LocalDate.parse("2016-03-01"), "Alex")
                    .related("Alex", "Kid")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Alex", "X", 100)
                    .holds("Kid", "Y", 100)
                    .run();
            assertThat(associated(minor, "X")).containsExactly("Y");

            var adult = Req.of("Alex")
                    .child("Kid", LocalDate.parse("2007-12-31"), "Alex")
                    .related("Alex", "Kid")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Alex", "X", 100)
                    .holds("Kid", "Y", 100)
                    .run();
            assertThat(associated(adult, "X")).isEmpty();
            assertThat(relatedCorps(adult, "X")).containsExactly("Y");

            // Turning 18 mid-year: associated in the year, NOT associatedAtYearEnd
            var turning18 = Req.of("Alex")
                    .child("Kid", LocalDate.parse("2008-06-30"), "Alex")
                    .related("Alex", "Kid")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Alex", "X", 100)
                    .holds("Kid", "Y", 100)
                    .run();
            assertThat(associated(turning18, "X")).containsExactly("Y");
            assertThat(turning18.corporations().get(c("X")).associatedAtYearEnd())
                    .isEmpty();
        }

        @Test
        void multiPeriodAssociationAndDissolvedCorporationAtYearEnd() {
            var sold = Req.of("Alex", "Sam")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Alex", "X", 100)
                    .holds("Alex", "Y", 100)
                    .from(JUL_1)
                    .holds("Alex", "X", 100)
                    .holds("Sam", "Y", 100)
                    .run();
            assertThat(associated(sold, "X")).containsExactly("Y");
            assertThat(sold.corporations().get(c("X")).associatedAtYearEnd()).isEmpty();

            var twoGroups = Req.of("Alex", "Sam")
                    .corporation("A")
                    .corporation("B")
                    .corporation("C")
                    .holds("Alex", "A", 100)
                    .holds("Alex", "B", 100)
                    .holds("Sam", "C", 100)
                    .from(JUL_1)
                    .holds("Alex", "A", 100)
                    .holds("Sam", "B", 100)
                    .holds("Sam", "C", 100)
                    .run();
            assertThat(groups(twoGroups)).containsExactlyInAnyOrder(Set.of("A", "B"), Set.of("B", "C"));

            // Corporation Y dissolved before period 2 -> Schedule 9 shows 0 shares at year end
            var dissolved = Req.of("Alex")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Alex", "X", 100)
                    .holds("X", "Y", 100)
                    .from(JUL_1)
                    .holds("Alex", "X", 100)
                    .run();
            var yLine = dissolved.corporations().get(c("X")).schedule9().getFirst();
            assertThat(yLine.relationship()).isEqualTo(AssociationResponse.Relationship.SUBSIDIARY);
            assertThat(yLine.commonShares()).isEqualByComparingTo("0");
            assertThat(yLine.commonSharesShare()).isEqualTo(Rate.ZERO);
        }

        @Test
        void halfIsNotControlAndQuarterBoundary() {
            var half = Req.of("Alex", "Sam")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Alex", "X", 50)
                    .holds("Sam", "X", 50)
                    .holds("Alex", "Y", 100)
                    .run();
            assertThat(associated(half, "X")).isEmpty();

            var exactQuarter = Req.of("Billy", "Brother")
                    .related("Billy", "Brother")
                    .corporation("AB")
                    .corporation("CD", commonClass(1000))
                    .holds("Billy", "AB", 100)
                    .holds("Billy", "CD", 250)
                    .holds("Brother", "CD", 750)
                    .run();
            var underQuarter = Req.of("Billy", "Brother")
                    .related("Billy", "Brother")
                    .corporation("AB")
                    .corporation("CD", commonClass(1000))
                    .holds("Billy", "AB", 100)
                    .holds("Billy", "CD", 249)
                    .holds("Brother", "CD", 751)
                    .run();
            assertThat(associated(exactQuarter, "AB")).containsExactly("CD");
            assertThat(associated(underQuarter, "AB")).isEmpty();
        }
    }

    @Nested
    class Schedule28AndTrustsAndDeeming {

        @Test
        void schedule28ChainsDiamondsPeriodsAndRedundantTriangle() {
            var chainC = fiveCorpChain("C").run();
            assertThat(groups(chainC)).containsExactlyInAnyOrder(Set.of("A", "B", "C"), Set.of("C", "D", "E"));
            assertThat(businessLimitNil(chainC)).containsExactly("C");

            var chainBC = fiveCorpChain("B", "C").run();
            assertThat(groups(chainBC))
                    .containsExactlyInAnyOrder(Set.of("A", "B"), Set.of("B", "C"), Set.of("C", "D", "E"));
            assertThat(businessLimitNil(chainBC)).containsExactlyInAnyOrder("B", "C");

            var leafE = fiveCorpChain("E").run();
            assertThat(groups(leafE)).containsExactly(Set.of("A", "B", "C", "D", "E"));
            assertThat(businessLimitNil(leafE)).isEmpty();

            var diamondC = diamond("C").run();
            assertThat(groups(diamondC)).containsExactly(Set.of("A", "B", "C", "D"));
            assertThat(businessLimitNil(diamondC)).containsExactly("C");

            var diamondCD = diamond("C", "D").run();
            assertThat(groups(diamondCD)).containsExactlyInAnyOrder(Set.of("A", "C", "D"), Set.of("B", "C", "D"));
            assertThat(businessLimitNil(diamondCD)).containsExactlyInAnyOrder("C", "D");

            // Redundant triangle neighbor: C's direct associates A and B are already directly associated
            var triangle = Req.of("Alex", "Sam")
                    .corporation("A")
                    .corporation(
                            "B",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 10))
                    .corporation("C")
                    .corporation("D")
                    .holds("Alex", "A", 100)
                    .holds("Alex", "B", "V", 100)
                    .holds("Sam", "B", "C", 100)
                    .holds("Alex", "C", 100)
                    .holds("Sam", "D", 100)
                    .elects("C")
                    .run();
            assertThat(groups(triangle)).containsExactly(Set.of("A", "B", "C", "D"));
            assertThat(businessLimitNil(triangle)).isEmpty();

            // Across periods: becomes direct in period 2 -> still nil from period 1
            var becomesDirect = Req.of("Alex", "Sam")
                    .corporation("A")
                    .corporation("B")
                    .corporation(
                            "C",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 10))
                    .holds("Alex", "A", 100)
                    .holds("Sam", "B", 100)
                    .holds("Alex", "C", "V", 100)
                    .holds("Sam", "C", "C", 100)
                    .from(JUL_1)
                    .holds("Alex", "A", 100)
                    .holds("Alex", "B", 100)
                    .holds("Alex", "C", "V", 100)
                    .holds("Sam", "C", "C", 100)
                    .elects("C")
                    .run();
            assertThat(groups(becomesDirect)).containsExactly(Set.of("A", "B", "C"));
            assertThat(businessLimitNil(becomesDirect)).containsExactly("C");
        }

        @Test
        void corporateBeneficiariesDeemedVotesAndLoops() {
            var corpBen = Req.of("Alex", "Lee")
                    .trust("T", List.of("Lee"), null, "HoldCo")
                    .corporation("OpCo")
                    .corporation("HoldCo")
                    .corporation("AlexCo")
                    .holds("T", "OpCo", 100)
                    .holds("Alex", "HoldCo", 100)
                    .holds("Alex", "AlexCo", 100)
                    .run();
            assertThat(associated(corpBen, "OpCo")).containsExactly("HoldCo", "AlexCo");
            assertThat(corpBen.corporations().get(c("HoldCo")).notAtArmsLengthPersons())
                    .contains(t("T"));

            var trustHoldsBen = Req.of("Alex", "Lee")
                    .trust("T", List.of("Lee"), null, "HoldCo", "Alex")
                    .corporation("OpCo")
                    .corporation("HoldCo")
                    .holds("T", "OpCo", 100)
                    .holds("T", "HoldCo", 100)
                    .run();
            assertThat(associated(trustHoldsBen, "OpCo")).containsExactly("HoldCo");

            // s. 256(1.2)(d): A holds 50% of H, which is deemed by (f)(ii) to own T's 20 voting shares of Op, so A is
            // deemed to own 10 voting shares of Op alongside its 45 direct voting shares (55 > 50 -> A controls Op).
            var deemedVotesLookThrough = Req.of("Pat", "Sam", "Lee")
                    .trust("T", List.of("Lee"), null, "H")
                    .corporation("A")
                    .corporation("H", commonClass(10))
                    .corporation(
                            "Op",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 1))
                    .holds("Pat", "A", 100)
                    .holds("A", "H", 5)
                    .holds("Sam", "H", 5)
                    .holds("A", "Op", "V", 45)
                    .holds("T", "Op", "V", 20)
                    .run();
            assertThat(associated(deemedVotesLookThrough, "A")).containsExactly("H", "Op");
            assertThat(associated(deemedVotesLookThrough, "H")).containsExactly("A", "Op");

            // s. 256(1.2)(d) direct holding-corporation voting look-through on skinny voting shares:
            // Alex holds 40% of HoldCo (not controlling HoldCo), HoldCo holds 80% of OpCo's skinny voting shares ($1),
            // Alex holds 20% of OpCo's skinny voting shares ($1), and Sam holds 100% of OpCo's non-voting common
            // ($10k).
            // Alex's deemed votes in OpCo = 20 + 40% * 80 = 52 > 50 -> Alex controls OpCo -> associated with AlexCo.
            var skinnyVotesThroughHoldco = Req.of("Alex", "Sam")
                    .corporation("HoldCo")
                    .corporation("AlexCo")
                    .corporation(
                            "OpCo",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 100))
                    .holds("Alex", "HoldCo", 40)
                    .holds("Sam", "HoldCo", 60)
                    .holds("HoldCo", "OpCo", "V", 80)
                    .holds("Alex", "OpCo", "V", 20)
                    .holds("Sam", "OpCo", "C", 100)
                    .holds("Alex", "AlexCo", 100)
                    .run();
            assertThat(associated(skinnyVotesThroughHoldco, "OpCo")).containsExactly("HoldCo", "AlexCo");

            // s. 256(1.3) + (1.2)(d): minor child manages HoldCo (100%), HoldCo holds 100% of OpCo's skinny voting
            // shares ($1), Sam holds OpCo's non-voting common ($10k), Parent controls ParentCo. Parent is deemed to own
            // the child's deemed voting shares of OpCo -> OpCo associated with ParentCo (and HoldCo via s. 256(2)).
            var minorSkinnyVotesThroughHoldco = Req.of("Parent", "Sam")
                    .child("Kid", LocalDate.parse("2014-03-01"), "Parent")
                    .manages("Kid", "HoldCo")
                    .corporation("HoldCo")
                    .corporation("ParentCo")
                    .corporation(
                            "OpCo",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 100))
                    .holds("Kid", "HoldCo", 100)
                    .holds("HoldCo", "OpCo", "V", 100)
                    .holds("Sam", "OpCo", "C", 100)
                    .holds("Parent", "ParentCo", 100)
                    .run();
            assertThat(associated(minorSkinnyVotesThroughHoldco, "ParentCo")).containsExactly("HoldCo", "OpCo");

            var metAgain = Req.of("Pat", "Lee")
                    .trust("T", List.of("Lee"), null, "K")
                    .corporation("A")
                    .corporation("K")
                    .corporation("H")
                    .holds("Pat", "A", 100)
                    .holds("H", "K", 40)
                    .holds("A", "K", 40)
                    .holds("T", "H", 100)
                    .run();
            assertThat(groups(metAgain)).containsExactly(Set.of("A", "K", "H"));

            // Deeming stops where it comes round: 45% not a quarter (22.5%), 50% exactly a quarter (25%)
            assertThat(associated(comingRound(45).run(), "SamCo")).isEmpty();
            assertThat(associated(comingRound(50).run(), "SamCo")).containsExactly("OpCo");
        }

        @Test
        void minorParentDeemedThroughCorporateBeneficiaryAndHoldingCorp() {
            var corpBen = Req.of("Alex", "Lee")
                    .child("Sam", LocalDate.parse("2014-03-01"), "Alex")
                    .related("Alex", "Sam")
                    .related("Alex", "Lee")
                    .trust("T", List.of(), null, "H")
                    .corporation("X")
                    .corporation("H")
                    .holds("T", "X", 30)
                    .holds("Lee", "X", 25)
                    .holds("Alex", "X", 1)
                    .holds("Sam", "H", 100)
                    .run();
            assertThat(associated(corpBen, "H")).containsExactly("X");

            var managedHolding = Req.of("Alex")
                    .child("Sam", LocalDate.parse("2014-03-01"), "Alex")
                    .manages("Sam", "H")
                    .related("Alex", "Sam")
                    .corporation("H")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Sam", "H", 100)
                    .holds("H", "X", 60)
                    .holds("Alex", "Y", 100)
                    .run();
            assertThat(groups(managedHolding)).containsExactly(Set.of("H", "X", "Y"));
        }

        @Test
        void trustsWithFixedInterestUnvaluedRemainderContributorsAndNestedTrusts() {
            // Fixed interest 0.2 + two unvalued non-discretionary beneficiaries (0.4 each) + contributor
            var result = Req.of("Alex", "Ben1", "Ben2", "Ben3", "Contrib")
                    .trustWithBeneficiaries(
                            "Outer",
                            List.of(),
                            null,
                            List.of("Contrib"),
                            List.of(AssociationRequest.Trust.Beneficiary.builder()
                                    .id(t("Inner"))
                                    .discretionary(true)
                                    .build()))
                    .trustWithBeneficiaries(
                            "Inner",
                            List.of(),
                            null,
                            List.of(),
                            List.of(
                                    AssociationRequest.Trust.Beneficiary.builder()
                                            .id(p("Ben1"))
                                            .discretionary(false)
                                            .interestValue(Rate.of("0.2"))
                                            .build(),
                                    AssociationRequest.Trust.Beneficiary.builder()
                                            .id(p("Ben2"))
                                            .discretionary(false)
                                            .build(),
                                    AssociationRequest.Trust.Beneficiary.builder()
                                            .id(p("Ben3"))
                                            .discretionary(false)
                                            .build()))
                    .corporation("X")
                    .corporation("Y")
                    .holds("Outer", "X", 100)
                    .holds("Contrib", "Y", 100)
                    .run();

            // Contributor deemed 100% of Outer's X shares -> controls X and Y
            assertThat(associated(result, "X")).containsExactly("Y");
            // Nested trust: Ben1/Ben2/Ben3 are beneficially interested in Inner, Inner in Outer -> notAtArmsLength
            assertThat(result.corporations().get(c("X")).notAtArmsLengthPersons())
                    .contains(t("Outer"));
        }

        @Test
        void it64r4Paragraph32AndSection256Subsection4Saving() {
            var p32 = paragraph32(List.of("Uncle")).run();
            assertThat(groups(p32)).containsExactly(Set.of("A", "B", "C"));
            assertThat(relatedCorps(p32, "B")).contains("C");

            var p32NoTrustee = paragraph32(List.of()).run();
            assertThat(associated(p32NoTrustee, "A")).containsExactly("B");
            assertThat(associated(p32NoTrustee, "C")).isEmpty();

            // Spouses' estates -> not saved
            assertThat(associated(
                            twoEstates(true, List.of("Trustee"), List.of("Trustee"), "Heir1", "Heir2")
                                    .run(),
                            "X"))
                    .containsExactly("Y");

            // Unrelated creators' estates -> saved for association, still related under s. 251
            var saved = twoEstates(false, List.of("Trustee"), List.of("Trustee"), "Heir1", "Heir2")
                    .run();
            assertThat(associated(saved, "X")).isEmpty();
            assertThat(relatedCorps(saved, "X")).containsExactly("Y");

            // Same co-trustees -> saved
            var coTrustees = twoEstates(
                            false, List.of("Trustee", "CoTrustee"), List.of("Trustee", "CoTrustee"), "Heir1", "Heir2")
                    .run();
            assertThat(associated(coTrustees, "X")).isEmpty();

            // Non-death trust -> not saved
            var nonDeath = Req.of("Deceased2", "Trustee", "Heir1", "Heir2")
                    .trust("Estate1", List.of("Trustee"), null, "Heir1")
                    .trust("Estate2", List.of("Trustee"), "Deceased2", "Heir2")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Estate1", "X", 100)
                    .holds("Estate2", "Y", 100)
                    .run();
            assertThat(associated(nonDeath, "X")).containsExactly("Y");

            // Same beneficiary -> another reason, not saved
            assertThat(associated(
                            twoEstates(false, List.of("Trustee"), List.of("Trustee"), "Heir1", "Heir1")
                                    .run(),
                            "X"))
                    .containsExactly("Y");

            // One estate controlling both -> not saved
            var oneEstate = Req.of("Deceased", "Trustee", "Heir")
                    .trust("Estate", List.of("Trustee"), "Deceased", "Heir")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Estate", "X", 100)
                    .holds("Estate", "Y", 100)
                    .run();
            assertThat(associated(oneEstate, "X")).containsExactly("Y");

            // Trustee's own shares control Y -> not saved
            var ownShares = Req.of("Deceased", "Trustee", "Heir")
                    .trust("Estate", List.of("Trustee"), "Deceased", "Heir")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Estate", "X", 100)
                    .holds("Trustee", "Y", 100)
                    .run();
            assertThat(associated(ownShares, "X")).containsExactly("Y");

            // Estate controls X through a holding corporation -> saved (exercises reaches/andAbove)
            var throughHoldCo = Req.of("Deceased1", "Deceased2", "Trustee", "Heir1", "Heir2")
                    .trust("Estate1", List.of("Trustee"), "Deceased1", "Heir1")
                    .trust("Estate2", List.of("Trustee"), "Deceased2", "Heir2")
                    .corporation("HoldCo")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Estate1", "HoldCo", 100)
                    .holds("HoldCo", "X", 100)
                    .holds("Estate2", "Y", 100)
                    .run();
            assertThat(associated(throughHoldCo, "HoldCo")).containsExactly("X");
            assertThat(associated(throughHoldCo, "Y")).isEmpty();

            // Dying trustee on Dec 31 -> associated in year, not at year end
            var dying = Req.of("Deceased1", "Deceased2", "Trustee", "Heir1", "Heir2")
                    .related("Deceased1", "Deceased2")
                    .trust("Estate1", List.of("Trustee"), "Deceased1", "Heir1")
                    .trust("Estate2", List.of("Trustee"), "Deceased2", "Heir2")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Estate1", "X", 100)
                    .holds("Estate2", "Y", 100)
                    .from(DEC_31)
                    .trusteeDies("Trustee")
                    .holds("Estate1", "X", 100)
                    .holds("Estate2", "Y", 100)
                    .run();
            assertThat(associated(dying, "X")).containsExactly("Y");
            assertThat(dying.corporations().get(c("X")).associatedAtYearEnd()).isEmpty();
        }

        private Req paragraph32(List<String> trustees) {
            return Req.of("X", "Child1", "Child2", "Uncle")
                    .related("X", "Child1")
                    .related("X", "Child2")
                    .related("Child1", "Child2")
                    .trust("Trust", trustees, null, "Child1", "Child2")
                    .corporation("A")
                    .corporation("B")
                    .corporation("C")
                    .holds("X", "A", 100)
                    .holds("X", "B", 25)
                    .holds("Trust", "B", 75)
                    .holds("Uncle", "C", 100);
        }

        private Req twoEstates(boolean spouses, List<String> t1, List<String> t2, String heir1, String heir2) {
            var req = Req.of("Deceased1", "Deceased2", "Trustee", "CoTrustee", "Heir1", "Heir2");
            if (spouses) {
                req.related("Deceased1", "Deceased2");
            }
            return req.trust("Estate1", t1, "Deceased1", heir1)
                    .trust("Estate2", t2, "Deceased2", heir2)
                    .corporation("X")
                    .corporation("Y")
                    .holds("Estate1", "X", 100)
                    .holds("Estate2", "Y", 100);
        }

        private Req comingRound(long samsPreferred) {
            return Req.of("Alex", "Sam", "Lee")
                    .related("Alex", "Sam")
                    .trustWithBeneficiaries(
                            "T",
                            List.of("Lee"),
                            null,
                            List.of(),
                            List.of(AssociationRequest.Trust.Beneficiary.builder()
                                    .id(c("HoldCo"))
                                    .discretionary(false)
                                    .interestValue(Rate.of("0.5"))
                                    .build()))
                    .corporation(
                            "OpCo",
                            shareClass("V", true, true, false, 1, 200),
                            shareClass("N", false, true, false, 100, 1))
                    .corporation(
                            "HoldCo",
                            shareClass("V", true, true, false, 100 - samsPreferred, 1),
                            shareClass("P", false, false, false, samsPreferred, 1))
                    .corporation("SamCo")
                    .holds("Alex", "OpCo", "V", 1)
                    .holds("T", "OpCo", "N", 100)
                    .holds("T", "HoldCo", "V", 100 - samsPreferred)
                    .holds("Sam", "HoldCo", "P", samsPreferred)
                    .holds("Sam", "SamCo", 100);
        }

        private Req fiveCorpChain(String... elects) {
            var req = Req.of("P1", "P2", "P3", "P4")
                    .corporation("A")
                    .corporation(
                            "B",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 10))
                    .corporation(
                            "C",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 10))
                    .corporation(
                            "D",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 10))
                    .corporation("E")
                    .holds("P1", "A", 100)
                    .holds("P1", "B", "V", 100)
                    .holds("P2", "B", "C", 100)
                    .holds("P2", "C", "V", 100)
                    .holds("P3", "C", "C", 100)
                    .holds("P3", "D", "V", 100)
                    .holds("P4", "D", "C", 100)
                    .holds("P4", "E", 100);
            for (var e : elects) {
                req.elects(e);
            }
            return req;
        }

        private Req diamond(String... elects) {
            var req = Req.of("P1", "P2", "P3", "P4")
                    .corporation(
                            "A",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 10))
                    .corporation(
                            "B",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 10))
                    .corporation(
                            "C",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 10))
                    .corporation(
                            "D",
                            shareClass("V", true, false, false, 100, 1),
                            shareClass("C", false, true, false, 100, 10))
                    .holds("P1", "A", "V", 100)
                    .holds("P2", "A", "C", 100)
                    .holds("P1", "C", "V", 100)
                    .holds("P3", "C", "C", 100)
                    .holds("P2", "D", "V", 100)
                    .holds("P4", "D", "C", 100)
                    .holds("P3", "B", "V", 100)
                    .holds("P4", "B", "C", 100);
            for (var e : elects) {
                req.elects(e);
            }
            return req;
        }
    }

    @Nested
    class RelatedAffiliatedAndMiscBranches {

        @Test
        void relatedUnderSubsections251_2_c_iii_iv_v_vi_and_251_3() {
            // (iii) person + related group; (iv) person + unrelated group; (v) related + unrelated; (vi) two unrelated
            var personAndRelatedGroup = Req.of("A", "B", "C")
                    .related("A", "B")
                    .related("B", "C")
                    .corporation("X")
                    .corporation("Y")
                    .holds("A", "X", 100)
                    .holds("B", "Y", 50)
                    .holds("C", "Y", 50)
                    .run();
            assertThat(relatedCorps(personAndRelatedGroup, "X")).containsExactly("Y");

            // (iv) person related to EVERY member of unrelated group
            var personAndUnrelated = Req.of("A", "B", "C")
                    .related("A", "B")
                    .related("A", "C")
                    .corporation("X")
                    .corporation("Y")
                    .holds("A", "X", 100)
                    .holds("B", "Y", 50)
                    .holds("C", "Y", 50)
                    .run();
            assertThat(relatedCorps(personAndUnrelated, "X")).containsExactly("Y");

            // (v) related group (A, B) + unrelated group (C, D) where A is related to both C and D
            var relAndUnrel = Req.of("A", "B", "C", "D")
                    .related("A", "B")
                    .related("A", "C")
                    .related("A", "D")
                    .corporation("X")
                    .corporation("Y")
                    .holds("A", "X", 50)
                    .holds("B", "X", 50)
                    .holds("C", "Y", 50)
                    .holds("D", "Y", 50)
                    .run();
            assertThat(relatedCorps(relAndUnrel, "X")).containsExactly("Y");

            // (vi) two unrelated groups (A, B) and (C, D) where A-C and B-D
            var twoUnrelated = Req.of("A", "B", "C", "D")
                    .related("A", "C")
                    .related("B", "D")
                    .corporation("X")
                    .corporation("Y")
                    .holds("A", "X", 50)
                    .holds("B", "X", 50)
                    .holds("C", "Y", 50)
                    .holds("D", "Y", 50)
                    .run();
            assertThat(relatedCorps(twoUnrelated, "X")).containsExactly("Y");

            // s. 251(3) through third corp: X related to Z, Y related to Z -> X related to Y (not transitively twice)
            var thirdCorp = Req.of("A", "B", "C")
                    .related("A", "B")
                    .related("B", "C")
                    .corporation("X")
                    .corporation("Z")
                    .corporation("Y")
                    .holds("A", "X", 100)
                    .holds("B", "Z", 100)
                    .holds("C", "Y", 100)
                    .run();
            assertThat(relatedCorps(thirdCorp, "X")).containsExactly("Z", "Y");
        }

        @Test
        void affiliatedSpousesAndTablesUsedAndWarnings() {
            var response = Req.of("Alex", "Sam")
                    .related("Alex", "Sam")
                    .spouses("Alex", "Sam")
                    .corporation("X")
                    .corporation("Y")
                    .holds("Alex", "X", 100)
                    .holds("Sam", "Y", 100)
                    .run();

            assertThat(response.corporations().get(c("X")).affiliatedPersons()).contains(p("Alex"), p("Sam"), c("Y"));
            assertThat(response.relatedIndividuals().get(p("Alex"))).containsExactly(p("Sam"));
            assertThat(AssociationTestUtils.CALCULATOR.tablesUsed(YEAR)).isEqualTo(TablesUsed.NONE);
            var warned = response.withAmountsTaken(List.of(Warning.builder()
                    .code("test")
                    .about(List.of())
                    .message("msg")
                    .build()));
            assertThat(warned.warnings()).hasSize(1);
        }

        @Test
        void zeroValueHoldingCorporationAndZeroIssuedShareClass() {
            var response = Req.of("Alex")
                    .corporation("HoldCo", shareClass("common", true, true, false, 100, 0))
                    .corporation("OpCo", commonClass(100), shareClass("pref", false, false, false, 0, 1))
                    .holds("Alex", "HoldCo", 100)
                    .holds("HoldCo", "OpCo", 100)
                    .run();

            assertThat(associated(response, "HoldCo")).containsExactly("OpCo");
            var line = response.corporations().get(c("HoldCo")).schedule9().getFirst();
            assertThat(line.preferredSharesShare()).isEqualTo(Rate.ZERO);
        }
    }

    @Nested
    class NormalizationAndValidation {

        private static Set<ValidationError> refusals(AssociationRequest request) {
            try {
                AssociationTestUtils.NORMALIZER.normalize(request);
                return Set.of();
            } catch (InvalidRequestException e) {
                return e.getErrors();
            }
        }

        private static ValidationError refused(String field, String message) {
            return ValidationError.of(field, message);
        }

        @Test
        void normalizerDefaultsYearFromClockAndSupportsCustomTaxYear() {
            var noYear = AssociationRequest.builder()
                    .individuals(List.of(AssociationRequest.Individual.builder()
                            .id(p("alex"))
                            .build()))
                    .corporations(List.of(
                            AssociationRequest.Corporation.builder().id(c("a")).build()))
                    .periods(List.of(AssociationRequest.Period.builder()
                            .startDate(JAN_1)
                            .corporations(List.of(Shareholdings.builder()
                                    .corporationId(c("a"))
                                    .shareClasses(List.of(commonClass(100)))
                                    .shareholders(List.of(Shareholding.builder()
                                            .holderId(PartyId.of("alex"))
                                            .shareClassId(sc("common"))
                                            .shares(BigDecimal.valueOf(100))
                                            .build()))
                                    .build()))
                            .build()))
                    .build();
            var normalized = AssociationTestUtils.NORMALIZER.normalize(noYear);
            assertThat(normalized.getYear()).isEqualTo(YEAR);

            var customTaxYear = noYear.toBuilder()
                    .taxYearStart(LocalDate.parse("2025-07-01"))
                    .taxYearEnd(LocalDate.parse("2026-06-30"))
                    .periods(List.of(noYear.getPeriods().getFirst().withStartDate(LocalDate.parse("2025-07-01"))))
                    .build();
            var customNormalized = AssociationTestUtils.NORMALIZER.normalize(customTaxYear);
            assertThat(customNormalized.getYear()).isEqualTo(YEAR);
            assertThat(customNormalized.taxYear().start()).isEqualTo(LocalDate.parse("2025-07-01"));
            assertThat(customNormalized.taxYear().end()).isEqualTo(LocalDate.parse("2026-06-30"));

            assertThatThrownBy(noYear::getYear).isInstanceOf(IllegalStateException.class);
        }

        @Test
        void rejectsInvalidTaxYearDaysAndPeriods() {
            var base = Req.of("alex").corporation("a").holds("alex", "a", 100).build();

            // Only start or only end
            assertThat(refusals(base.withTaxYearStart(JAN_1)))
                    .containsExactly(refused("taxYearEnd", "must be given with taxYearStart"));
            assertThat(refusals(base.withTaxYearEnd(DEC_31)))
                    .containsExactly(refused("taxYearStart", "must be given with taxYearEnd"));
            // End before start
            assertThat(refusals(base.withTaxYearStart(DEC_31).withTaxYearEnd(JAN_1)))
                    .containsExactlyInAnyOrder(
                            refused("taxYearEnd", "must be on or after taxYearStart"),
                            refused("periods[0].startDate", "must be the taxation year's first day"));
            // End before start with empty periods
            assertThat(refusals(
                            base.withTaxYearStart(DEC_31).withTaxYearEnd(JAN_1).withPeriods(List.of())))
                    .containsExactlyInAnyOrder(
                            refused("periods", "must not be empty"),
                            refused("taxYearEnd", "must be on or after taxYearStart"));
            // End year out of range
            assertThatThrownBy(() -> AssociationTestUtils.NORMALIZER.normalize(base.withYear(null)
                            .withTaxYearStart(LocalDate.parse("1999-01-01"))
                            .withTaxYearEnd(LocalDate.parse("1999-12-31"))))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> AssociationTestUtils.NORMALIZER.normalize(base.withYear(null)
                            .withTaxYearStart(LocalDate.parse("2201-01-01"))
                            .withTaxYearEnd(LocalDate.parse("2201-12-31"))))
                    .isInstanceOf(InvalidRequestException.class);
            // End year disagrees with year
            assertThat(refusals(
                            base.withYear(Year.of(2025)).withTaxYearStart(JAN_1).withTaxYearEnd(DEC_31)))
                    .containsExactly(refused("taxYearEnd", "must end in year"));
            // Longer than 53 weeks (both a full two years and 53 weeks + 1 day)
            String fiftyThreeWeeks = "must be within 53 weeks of taxYearStart (ITA s. 249.1(1)(a))";
            assertThat(refusals(base.withYear(null)
                            .withTaxYearStart(LocalDate.parse("2025-01-01"))
                            .withTaxYearEnd(LocalDate.parse("2026-12-31"))))
                    .contains(refused("taxYearEnd", fiftyThreeWeeks));
            assertThat(refusals(
                            base.withYear(null).withTaxYearStart(JAN_1).withTaxYearEnd(LocalDate.parse("2027-01-07"))))
                    .containsExactly(refused("taxYearEnd", fiftyThreeWeeks));
            // First period not on first day
            var badFirst = base.withPeriods(List.of(base.getPeriods().getFirst().withStartDate(JUL_1)));
            assertThat(refusals(badFirst))
                    .containsExactly(refused("periods[0].startDate", "must be the taxation year's first day"));
            // Second period out of order or after year end
            var p1 = base.getPeriods().getFirst();
            assertThatThrownBy(() -> AssociationTestUtils.NORMALIZER.normalize(
                            base.withPeriods(List.of(p1, p1.withStartDate(JAN_1)))))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> AssociationTestUtils.NORMALIZER.normalize(
                            base.withPeriods(List.of(p1, p1.withStartDate(LocalDate.parse("2027-01-01"))))))
                    .isInstanceOf(InvalidRequestException.class);
        }

        @Test
        void rejectsUnknownPartiesTrusteesCircularHoldingsAndExcessInterestValues() {
            // Unknown parent, managed corp, contributor, beneficiary, related individual, holder, duplicate corp
            var unknownParties = AssociationRequest.builder()
                    .year(YEAR)
                    .individuals(List.of(AssociationRequest.Individual.builder()
                            .id(p("alex"))
                            .parentIds(List.of(p("ghost-parent")))
                            .independentlyManagedCorporationIds(List.of(c("ghost-corp")))
                            .build()))
                    .corporations(List.of(
                            AssociationRequest.Corporation.builder().id(c("a")).build()))
                    .trusts(List.of(AssociationRequest.Trust.builder()
                            .id(t("tr"))
                            .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                                    .id(PartyId.of("ghost-ben"))
                                    .build()))
                            .contributorIds(List.of(p("ghost-contrib")))
                            .aroseOnDeathOf(p("ghost-deceased"))
                            .build()))
                    .periods(List.of(AssociationRequest.Period.builder()
                            .startDate(JAN_1)
                            .relatedIndividuals(List.of(AssociationRequest.RelatedIndividuals.builder()
                                    .personIds(List.of(p("alex"), p("ghost-rel")))
                                    .build()))
                            .corporations(List.of(
                                    Shareholdings.builder()
                                            .corporationId(c("a"))
                                            .shareClasses(List.of(commonClass(100)))
                                            .shareholders(List.of(
                                                    Shareholding.builder()
                                                            .holderId(PartyId.of("ghost-holder"))
                                                            .shareClassId(sc("common"))
                                                            .shares(BigDecimal.valueOf(100))
                                                            .build(),
                                                    Shareholding.builder()
                                                            .holderId(PartyId.of("alex"))
                                                            .shareClassId(sc("preferred"))
                                                            .shares(BigDecimal.valueOf(50))
                                                            .build()))
                                            .build(),
                                    Shareholdings.builder()
                                            .corporationId(c("a"))
                                            .shareClasses(List.of(commonClass(100)))
                                            .build(),
                                    Shareholdings.builder()
                                            .corporationId(c("ghost-in-period"))
                                            .shareClasses(List.of(commonClass(100)))
                                            .build()))
                            .build()))
                    .build();
            assertThat(refusals(unknownParties))
                    .contains(
                            refused(
                                    "trusts[0].beneficiaries[0].id",
                                    "must be an individual's, a trust's or a corporation's id"),
                            refused("trusts[0].aroseOnDeathOf", "must be an individual's id"),
                            refused(
                                    "periods[0].corporations[0].shareholders[0].holderId",
                                    "must be an individual's, a corporation's or a trust's id"),
                            refused(
                                    "periods[0].corporations[0].shareholders[1].shareClassId",
                                    "must be one of the corporation's share classes"));

            // Invalid trustees: unknown trust, duplicate trust, self trustee, another trust, corporate trustee, unknown
            var invalidTrustees = AssociationRequest.builder()
                    .year(YEAR)
                    .individuals(List.of(AssociationRequest.Individual.builder()
                            .id(p("alex"))
                            .build()))
                    .corporations(List.of(
                            AssociationRequest.Corporation.builder().id(c("a")).build()))
                    .trusts(List.of(
                            AssociationRequest.Trust.builder().id(t("tr1")).build(),
                            AssociationRequest.Trust.builder().id(t("tr2")).build()))
                    .periods(List.of(AssociationRequest.Period.builder()
                            .startDate(JAN_1)
                            .corporations(List.of(Shareholdings.builder()
                                    .corporationId(c("a"))
                                    .shareClasses(List.of(commonClass(100)))
                                    .build()))
                            .trustees(List.of(
                                    AssociationRequest.Trustees.builder()
                                            .trustId(t("ghost-tr"))
                                            .trusteeIds(List.of(PartyId.of("alex")))
                                            .build(),
                                    AssociationRequest.Trustees.builder()
                                            .trustId(t("tr1"))
                                            .trusteeIds(List.of(
                                                    PartyId.of("tr1"),
                                                    PartyId.of("tr2"),
                                                    PartyId.of("a"),
                                                    PartyId.of("ghost-trustee")))
                                            .build(),
                                    AssociationRequest.Trustees.builder()
                                            .trustId(t("tr1"))
                                            .trusteeIds(List.of(PartyId.of("alex")))
                                            .build()))
                            .build()))
                    .build();
            assertThat(refusals(invalidTrustees))
                    .containsExactlyInAnyOrder(
                            refused("periods[0].trustees[0].trustId", "must be a trust's id"),
                            refused("periods[0].trustees[1].trusteeIds[0]", "must not be the trust itself"),
                            refused(
                                    "periods[0].trustees[1].trusteeIds[1]",
                                    "must be an individual's id, not another trust's"),
                            refused(
                                    "periods[0].trustees[1].trusteeIds[2]",
                                    "must be an individual's id: a corporate trustee isn't supported (s. 256(5))"),
                            refused("periods[0].trustees[1].trusteeIds[3]", "must be an individual's id"),
                            refused("periods[0].trustees[2].trustId", "must name a trust once in a period"));

            // Circular corporate holdings
            var circularCorps = Req.of()
                    .corporation("A")
                    .corporation("B")
                    .holds("A", "B", 100)
                    .holds("B", "A", 100)
                    .build();
            assertThatThrownBy(() -> AssociationTestUtils.NORMALIZER.normalize(circularCorps))
                    .isInstanceOf(InvalidRequestException.class);

            // Circular trust beneficiaries
            var circularTrusts = Req.of("Alex")
                    .trust("T1", List.of(), null, "T2")
                    .trust("T2", List.of(), null, "T1")
                    .corporation("A")
                    .holds("T1", "A", 100)
                    .build();
            assertThat(refusals(circularTrusts))
                    .containsExactly(refused(
                            "trusts", "a trust can't be its own beneficiary, directly or through other trusts"));

            // Interest values > 1
            var excessInterest = AssociationRequest.Trust.builder()
                    .id(t("tr"))
                    .beneficiaries(List.of(
                            AssociationRequest.Trust.Beneficiary.builder()
                                    .id(p("a"))
                                    .discretionary(false)
                                    .interestValue(Rate.of("0.6"))
                                    .build(),
                            AssociationRequest.Trust.Beneficiary.builder()
                                    .id(p("b"))
                                    .discretionary(false)
                                    .interestValue(Rate.of("0.5"))
                                    .build()))
                    .build();
            assertThat(excessInterest.isInterestValuesAtMostTheWhole()).isFalse();
            assertThat(excessInterest.withBeneficiaries(null).isInterestValuesAtMostTheWhole())
                    .isTrue();
        }

        @Test
        void rejectsNullListEntriesAndMissingShareClassValue() {
            var base = Req.of("alex")
                    .corporation("opco")
                    .holds("alex", "opco", 100)
                    .build();
            var basePeriod = base.getPeriods().getFirst();
            var nullEntries = new AssociationRequest(
                    YEAR,
                    null,
                    null,
                    Arrays.asList(base.getIndividuals().getFirst(), null),
                    Arrays.asList(base.getCorporations().getFirst(), null),
                    Arrays.asList((AssociationRequest.Trust) null),
                    Arrays.asList(
                            new AssociationRequest.Period(
                                    JAN_1,
                                    Arrays.asList((AssociationRequest.RelatedIndividuals) null),
                                    Arrays.asList(basePeriod.getCorporations().getFirst(), null),
                                    Arrays.asList((AssociationRequest.Spouses) null),
                                    Arrays.asList((AssociationRequest.Trustees) null)),
                            null));
            assertThat(refusals(nullEntries))
                    .containsExactlyInAnyOrder(
                            refused("individuals[1]", "must not be null"),
                            refused("trusts[0]", "must not be null"),
                            refused("corporations[1]", "must not be null"),
                            refused("periods[1]", "must not be null"),
                            refused("periods[0].corporations[1]", "must not be null"),
                            refused("periods[0].relatedIndividuals[0]", "must not be null"),
                            refused("periods[0].spouses[0]", "must not be null"),
                            refused("periods[0].trustees[0]", "must not be null"));

            var unvaluedClass = ShareClass.builder()
                    .id(sc("common"))
                    .voting(true)
                    .common(true)
                    .issuedShares(BigDecimal.valueOf(100))
                    .build();
            var missingValue = Req.of("alex")
                    .corporation("opco", unvaluedClass)
                    .holds("alex", "opco", 100)
                    .build();
            assertThat(refusals(missingValue))
                    .containsExactly(refused(
                            "periods[0].corporations[0].shareClasses[0].fairMarketValuePerShare",
                            "must be given: s. 256(1.2)(c) deems control by the fair market value of the shares"
                                    + " owned"));
        }

        @Test
        void validatorAndNormalizerNullGuardsAndAmbiguousIds() {
            var ctx = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);
            assertThat(new KnownParties.Validator().isValid(null, ctx)).isTrue();
            assertThat(new KnownTrustees.Validator().isValid(null, ctx)).isTrue();
            assertThat(new NoCircularHoldings.Validator().isValid(null, ctx)).isTrue();
            assertThat(new PeriodsInTheYear.Validator().isValid(null, ctx)).isTrue();
            assertThat(new TaxYearDays.Validator().isValid(null, ctx)).isTrue();

            var nullPeriods = AssociationRequest.builder().year(YEAR).build().withPeriods(null);
            assertThat(new KnownParties.Validator().isValid(nullPeriods, ctx)).isTrue();
            assertThat(new NoCircularHoldings.Validator().isValid(nullPeriods, ctx))
                    .isTrue();
            assertThat(new PeriodsInTheYear.Validator().isValid(nullPeriods, ctx))
                    .isTrue();

            // Ambiguous id present as both individual and corporation -> left unresolved by normalizer
            var ambiguous = AssociationRequest.builder()
                    .year(YEAR)
                    .individuals(List.of(AssociationRequest.Individual.builder()
                            .id(p("same"))
                            .build()))
                    .corporations(List.of(AssociationRequest.Corporation.builder()
                            .id(c("same"))
                            .build()))
                    .periods(List.of(AssociationRequest.Period.builder()
                            .startDate(JAN_1)
                            .corporations(List.of(Shareholdings.builder()
                                    .corporationId(c("same"))
                                    .shareClasses(List.of(commonClass(100)))
                                    .shareholders(List.of(Shareholding.builder()
                                            .holderId(PartyId.of("same"))
                                            .shareClassId(sc("common"))
                                            .shares(BigDecimal.valueOf(100))
                                            .build()))
                                    .build()))
                            .build()))
                    .build();
            assertThatThrownBy(() -> AssociationTestUtils.NORMALIZER.normalize(ambiguous))
                    .isInstanceOf(InvalidRequestException.class);
        }

        @Test
        void exercisesDefensiveNullGuardsInValidatorsAndNormalizer() {
            var ctx = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);
            var normalizer = (DefaultAssociationNormalizer) AssociationTestUtils.NORMALIZER;

            // Null top-level lists
            var allNullLists = new AssociationRequest(YEAR, null, null, null, null, null, null);
            assertThat(normalizer.complete(allNullLists)).isNotNull();
            assertThat(new KnownParties.Validator().isValid(allNullLists, ctx)).isTrue();
            assertThat(new KnownTrustees.Validator().isValid(allNullLists, ctx)).isTrue();
            assertThat(new NoCircularHoldings.Validator().isValid(allNullLists, ctx))
                    .isTrue();

            // Null-element lists inside individuals, corporations, trusts, and periods
            var nullIndividual = new AssociationRequest.Individual(null, null, null, null);
            var nullCorp = new AssociationRequest.Corporation(null, null, false);
            var nullTrust = new AssociationRequest.Trust(null, null, null, null);
            var trustWithNullItems = new AssociationRequest.Trust(
                    t("tr"),
                    Arrays.asList(null, new AssociationRequest.Trust.Beneficiary(null, false, null)),
                    Arrays.asList((PersonId) null),
                    null);
            assertThat(trustWithNullItems.isInterestValuesAtMostTheWhole()).isTrue();

            var periodAllNulls = new AssociationRequest.Period(null, null, null, null, null);
            var periodWithNullItems = new AssociationRequest.Period(
                    JAN_1,
                    Arrays.asList(
                            null,
                            new AssociationRequest.RelatedIndividuals(null),
                            new AssociationRequest.RelatedIndividuals(Arrays.asList((PersonId) null))),
                    Arrays.asList(
                            null,
                            Shareholdings.builder()
                                    .build()
                                    .withShareClasses(null)
                                    .withShareholders(null),
                            Shareholdings.builder()
                                    .corporationId(c("a"))
                                    .build()
                                    .withShareClasses(null)
                                    .withShareholders(null),
                            Shareholdings.builder()
                                    .corporationId(c("a"))
                                    .shareClasses(List.of(commonClass(100)))
                                    .build()
                                    .withShareholders(null),
                            Shareholdings.builder()
                                    .corporationId(c("a"))
                                    .shareClasses(List.of(commonClass(100)))
                                    .build()
                                    .withShareholders(Arrays.asList(
                                            null, Shareholding.builder().build()))),
                    Arrays.asList(
                            null,
                            new AssociationRequest.Spouses(null),
                            new AssociationRequest.Spouses(Arrays.asList((PersonId) null))),
                    Arrays.asList(
                            null,
                            new AssociationRequest.Trustees(null, null),
                            new AssociationRequest.Trustees(t("tr"), Arrays.asList((PartyId) null))));

            var dirty = new AssociationRequest(
                    YEAR,
                    null,
                    null,
                    Arrays.asList(null, nullIndividual),
                    Arrays.asList(null, nullCorp),
                    Arrays.asList(null, nullTrust, trustWithNullItems),
                    Arrays.asList(null, periodAllNulls, periodWithNullItems));

            assertThat(normalizer.complete(dirty)).isNotNull();
            new KnownParties.Validator().isValid(dirty, ctx);
            new KnownTrustees.Validator().isValid(dirty, ctx);
            new NoCircularHoldings.Validator().isValid(dirty, ctx);
            new PeriodsInTheYear.Validator().isValid(dirty, ctx);

            // PeriodsInTheYear: neither year nor taxYearStart/End -> returns true; second period before firstDay ->
            // false
            var noDates = new AssociationRequest(null, null, null, List.of(), List.of(), List.of(), List.of());
            assertThat(new PeriodsInTheYear.Validator().isValid(noDates, ctx)).isTrue();
            var secondBeforeFirst =
                    Req.of("a").corporation("c").holds("a", "c", 100).build();
            var p1 = secondBeforeFirst.getPeriods().getFirst();
            assertThat(new PeriodsInTheYear.Validator()
                            .isValid(
                                    secondBeforeFirst.withPeriods(
                                            List.of(p1, p1.withStartDate(LocalDate.parse("2025-12-31")))),
                                    ctx))
                    .isFalse();

            // TaxYearDays: matching year + start + end is valid
            var matchingYear = secondBeforeFirst.withTaxYearStart(JAN_1).withTaxYearEnd(DEC_31);
            assertThat(new TaxYearDays.Validator().isValid(matchingYear, ctx)).isTrue();
        }

        @Test
        void exercisesRemainingEdgeBranchesInCalculation() {
            // Control by common FMV alone (not votes, not total FMV), plus voting specified class, plus 0-issued class
            var commonFmvControl = Req.of("Alex", "Sam")
                    .corporation(
                            "X",
                            shareClass("V", true, false, false, 100, 10),
                            shareClass("Spec", false, false, true, 1000, 1),
                            shareClass("Empty", false, true, false, 0, 1),
                            shareClass("C", false, true, false, 100, 1))
                    .corporation("Y")
                    .holds("Sam", "X", "V", 100)
                    .holds("Sam", "X", "Spec", 1000)
                    .holds("Alex", "X", "C", 100)
                    .holds("Alex", "Y", 100)
                    .run();
            assertThat(associated(commonFmvControl, "X")).containsExactly("Y");

            // Same related group controls both (RelatedPersons.sameController via relatedX)
            var sameRelGroup = Req.of("A", "B")
                    .related("A", "B")
                    .corporation("X")
                    .corporation("Y")
                    .holds("A", "X", 50)
                    .holds("B", "X", 50)
                    .holds("A", "Y", 50)
                    .holds("B", "Y", 50)
                    .run();
            assertThat(relatedCorps(sameRelGroup, "X")).containsExactly("Y");

            // Two related groups that don't intersect, and two that intersect without a quarter
            var nonIntersectingGroups = Req.of("A", "B", "C", "D")
                    .related("A", "B")
                    .related("C", "D")
                    .related("A", "C")
                    .related("A", "D")
                    .related("B", "C")
                    .related("B", "D")
                    .corporation("X")
                    .corporation("Y")
                    .holds("A", "X", 50)
                    .holds("B", "X", 50)
                    .holds("C", "Y", 50)
                    .holds("D", "Y", 50)
                    .run();
            assertThat(associated(nonIntersectingGroups, "X")).isEmpty();

            var intersectingUnderQuarter = Req.of("A", "B", "C")
                    .related("A", "B")
                    .related("A", "C")
                    .related("B", "C")
                    .corporation("X")
                    .corporation("Y")
                    .holds("A", "X", 10)
                    .holds("B", "X", 90)
                    .holds("A", "Y", 10)
                    .holds("C", "Y", 90)
                    .run();
            assertThat(associated(intersectingUnderQuarter, "X")).isEmpty();

            // Two unrelated groups where g2's members are each related to someone in g1 (second direction of
            // s.251(2)(c)(vi))
            var unrelSecondDir = Req.of("A", "B", "C", "D")
                    .related("A", "C")
                    .related("A", "D")
                    .corporation("X")
                    .corporation("Y")
                    .holds("A", "X", 50)
                    .holds("B", "X", 50)
                    .holds("C", "Y", 50)
                    .holds("D", "Y", 50)
                    .run();
            assertThat(relatedCorps(unrelSecondDir, "X")).containsExactly("Y");

            // s. 251(5)(c) self-relation via trustee holding both + two trusts with different trustees + same deceased
            var sameDeceased = Req.of("Deceased", "T1", "T2", "H1", "H2")
                    .trust("E1", List.of("T1"), "Deceased", "H1")
                    .trust("E2", List.of("T1"), "Deceased", "H2")
                    .trust("E3", List.of("T2"), null, "H2")
                    .corporation("X")
                    .corporation("Y")
                    .corporation("Z")
                    .holds("E1", "X", 100)
                    .holds("E2", "Y", 100)
                    .holds("E3", "Z", 100)
                    .run();
            assertThat(associated(sameDeceased, "X")).containsExactly("Y", "Z");

            // Estate2 aroseOnDeathOf null (dy.isEmpty()) + mixed discretionary & unvalued non-discretionary
            // beneficiaries
            var mixedBenAndNullDy = Req.of("Deceased1", "Trustee", "H1", "H2", "H3")
                    .trustWithBeneficiaries(
                            "E1",
                            List.of("Trustee"),
                            "Deceased1",
                            List.of(),
                            List.of(
                                    AssociationRequest.Trust.Beneficiary.builder()
                                            .id(p("H1"))
                                            .discretionary(true)
                                            .build(),
                                    AssociationRequest.Trust.Beneficiary.builder()
                                            .id(p("H2"))
                                            .discretionary(false)
                                            .build()))
                    .trust("E2", List.of("Trustee"), null, "H3")
                    .corporation("X")
                    .corporation("Y")
                    .holds("E1", "X", 100)
                    .holds("E2", "Y", 100)
                    .run();
            assertThat(associated(mixedBenAndNullDy, "X")).containsExactly("Y");

            // Holding corp with specified class + zero-value class + empty trusteeIds list + dissolved electing corp
            var specAndEmptyTrustees = AssociationRequest.builder()
                    .year(YEAR)
                    .individuals(List.of(AssociationRequest.Individual.builder()
                            .id(p("alex"))
                            .build()))
                    .trusts(List.of(
                            AssociationRequest.Trust.builder().id(t("tr")).build()))
                    .corporations(List.of(
                            AssociationRequest.Corporation.builder()
                                    .id(c("hold"))
                                    .build(),
                            AssociationRequest.Corporation.builder().id(c("op")).build(),
                            AssociationRequest.Corporation.builder()
                                    .id(c("dissolved"))
                                    .schedule28Election(true)
                                    .build()))
                    .periods(List.of(AssociationRequest.Period.builder()
                            .startDate(JAN_1)
                            .trustees(List.of(AssociationRequest.Trustees.builder()
                                    .trustId(t("tr"))
                                    .trusteeIds(List.of())
                                    .build()))
                            .corporations(List.of(
                                    Shareholdings.builder()
                                            .corporationId(c("hold"))
                                            .shareClasses(List.of(
                                                    commonClass(100), shareClass("spec", false, false, true, 100, 1)))
                                            .shareholders(List.of(
                                                    Shareholding.builder()
                                                            .holderId(p("alex"))
                                                            .shareClassId(sc("common"))
                                                            .shares(BigDecimal.valueOf(100))
                                                            .build(),
                                                    Shareholding.builder()
                                                            .holderId(p("alex"))
                                                            .shareClassId(sc("spec"))
                                                            .shares(BigDecimal.valueOf(100))
                                                            .build()))
                                            .build(),
                                    Shareholdings.builder()
                                            .corporationId(c("op"))
                                            .shareClasses(List.of(commonClass(100)))
                                            .shareholders(List.of(Shareholding.builder()
                                                    .holderId(c("hold"))
                                                    .shareClassId(sc("common"))
                                                    .shares(BigDecimal.valueOf(100))
                                                    .build()))
                                            .build()))
                            .build()))
                    .build();
            var specResp = AssociationTestUtils.calculate(specAndEmptyTrustees);
            assertThat(associated(specResp, "hold")).containsExactly("op");
            assertThat(specResp.corporations().get(c("dissolved")).businessLimitNil())
                    .isFalse();

            // Direct helper calls on AssociatedAtATime for empty electing set
            assertThat(AssociatedAtATime.associatedForSmallBusinessDeduction(Map.of(), Set.of()))
                    .isEmpty();
            assertThat(AssociatedAtATime.triggeredThirdCorporations(Map.of(), Set.of()))
                    .isEmpty();
        }

        /**
         * ITA s. 256(6.1)(a)(ii) and (b)(ii) for s. 251(2) related corporations: indirect controlling groups formed by
         * replacing a corporate member of a controlling person or group with its own controlling group.
         */
        @Test
        void indirectControllingGroupsUnderSection256_6_1RelateCorporations() {
            // (a)(ii): {Alex, Bob} controls HoldCo (50/50), HoldCo controls OpCo1 (100%); {Alex, Bob} controls OpCo2
            // (50/50) -> OpCo1 and OpCo2 are controlled by the same group {Alex, Bob} -> related under s. 251(2)(c)(i).
            var parentGroup = Req.of("Alex", "Bob")
                    .corporation("HoldCo")
                    .corporation("OpCo1")
                    .corporation("OpCo2")
                    .holds("Alex", "HoldCo", 50)
                    .holds("Bob", "HoldCo", 50)
                    .holds("HoldCo", "OpCo1", 100)
                    .holds("Alex", "OpCo2", 50)
                    .holds("Bob", "OpCo2", 50)
                    .run();
            assertThat(relatedCorps(parentGroup, "OpCo1")).containsExactlyInAnyOrder("HoldCo", "OpCo2");

            // (b)(ii): {HoldCo1, Charlie} controls OpCo1 (50/50), {Alex, Bob} controls HoldCo1 (50/50) ->
            // {Alex, Bob, Charlie} controls OpCo1, matching OpCo2 (20/20/20 of 100, each needed) -> related under
            // s. 251(2)(c)(i).
            var firstTierExpanded = Req.of("Alex", "Bob", "Charlie")
                    .corporation("HoldCo1")
                    .corporation("OpCo1")
                    .corporation("OpCo2")
                    .holds("Alex", "HoldCo1", 50)
                    .holds("Bob", "HoldCo1", 50)
                    .holds("HoldCo1", "OpCo1", 50)
                    .holds("Charlie", "OpCo1", 50)
                    .holds("Alex", "OpCo2", 20)
                    .holds("Bob", "OpCo2", 20)
                    .holds("Charlie", "OpCo2", 20)
                    .run();
            assertThat(relatedCorps(firstTierExpanded, "OpCo1")).containsExactlyInAnyOrder("HoldCo1", "OpCo2");
            assertThat(relatedCorps(firstTierExpanded, "OpCo2")).containsExactlyInAnyOrder("HoldCo1", "OpCo1");

            // Two holding corporations controlled by the same individual splitting OpCo 50/50: expanding
            // {HoldCo1, HoldCo2} collapses to singleton {Alex} (already in persons, not added as a 2+ group).
            var collapsedToSinglePerson = Req.of("Alex")
                    .corporation("HoldCo1")
                    .corporation("HoldCo2")
                    .corporation("OpCo")
                    .holds("Alex", "HoldCo1", 100)
                    .holds("Alex", "HoldCo2", 100)
                    .holds("HoldCo1", "OpCo", 50)
                    .holds("HoldCo2", "OpCo", 50)
                    .run();
            assertThat(relatedCorps(collapsedToSinglePerson, "OpCo")).containsExactlyInAnyOrder("HoldCo1", "HoldCo2");
        }

        /**
         * ITA s. 256(6.1)(a)(ii): a group controlling a holding corporation via zero-FMV voting shares controls its
         * subsidiary (even though s. 256(1.2)(d) deems them 0% of the subsidiary's shares), directly associating the
         * subsidiary with another corporation the group controls under s. 256(1)(b) and preventing a Schedule 28
         * election on the holding corporation from disassociating them under s. 256(2)(b)(ii).
         */
        @Test
        void zeroFmvVotingHoldCoControlledByGroupAssociatesSubsidiaryAndAffectsSchedule28() {
            var holdCoVoting = shareClass("voting", true, false, false, 100, 0);
            var holdCoCommon = shareClass("common", false, true, false, 100, 100);

            var withHoldCoElection = Req.of("Alex", "Bob", "Carol", "Dave")
                    .corporation("HoldCo", holdCoVoting, holdCoCommon)
                    .elects("HoldCo")
                    .corporation("SubCo")
                    .corporation("OtherCo")
                    .holds("Alex", "HoldCo", "voting", 50)
                    .holds("Bob", "HoldCo", "voting", 50)
                    .holds("Carol", "HoldCo", "common", 50)
                    .holds("Dave", "HoldCo", "common", 50)
                    .holds("HoldCo", "SubCo", 100)
                    .holds("Alex", "OtherCo", 50)
                    .holds("Bob", "OtherCo", 50)
                    .run();

            assertThat(groups(withHoldCoElection)).containsExactly(Set.of("HoldCo", "SubCo", "OtherCo"));
            assertThat(associated(withHoldCoElection, "SubCo")).containsExactlyInAnyOrder("HoldCo", "OtherCo");
            assertThat(businessLimitNil(withHoldCoElection)).isEmpty();

            // Adding a bridge corporation controlled by {Alex, Bob} (votes) and Eve (value) that elects Schedule 28:
            // BridgeCo disassociates Eve's ThirdCo from {HoldCo, SubCo}, while SubCo stays directly associated with
            // BridgeCo and HoldCo.
            var bridgeVoting = shareClass("voting", true, false, false, 100, 0);
            var bridgeCommon = shareClass("common", false, true, false, 100, 100);
            var withBridgeElection = Req.of("Alex", "Bob", "Carol", "Dave", "Eve")
                    .corporation("HoldCo", holdCoVoting, holdCoCommon)
                    .corporation("SubCo")
                    .corporation("BridgeCo", bridgeVoting, bridgeCommon)
                    .elects("BridgeCo")
                    .corporation("ThirdCo")
                    .holds("Alex", "HoldCo", "voting", 50)
                    .holds("Bob", "HoldCo", "voting", 50)
                    .holds("Carol", "HoldCo", "common", 50)
                    .holds("Dave", "HoldCo", "common", 50)
                    .holds("HoldCo", "SubCo", 100)
                    .holds("Alex", "BridgeCo", "voting", 50)
                    .holds("Bob", "BridgeCo", "voting", 50)
                    .holds("Eve", "BridgeCo", "common", 100)
                    .holds("Eve", "ThirdCo", 100)
                    .run();

            assertThat(businessLimitNil(withBridgeElection)).containsExactly("BridgeCo");
            assertThat(groups(withBridgeElection))
                    .containsExactlyInAnyOrder(Set.of("HoldCo", "SubCo", "BridgeCo"), Set.of("BridgeCo", "ThirdCo"));
        }

        /**
         * ITA s. 256(6.1)(a)(ii) and (b)(ii) across multi-tier structures: first-tier group expansion replacing a
         * zero-FMV voting HoldCo with its controlling group, a 3-tier parent chain, and a 3-tier mixed group chain.
         */
        @Test
        void multiTierGroupControlUnderSection256_6_1AssociatesAcrossTiers() {
            var votingZero = shareClass("voting", true, false, false, 100, 0);
            var nonVotingCommon = shareClass("common", false, true, false, 100, 100);

            // (b)(ii): {HoldCo, Eve} controls SubCo (50/50); {Alex, Bob} controls HoldCo via zero-FMV voting shares;
            // {Alex, Bob, Eve} controls OtherCo (20/20/20 vs 40 Frank) -> SubCo and OtherCo associated via s.
            // 256(1)(b),
            // while HoldCo is not associated with either.
            var firstTierGroup = Req.of("Alex", "Bob", "Carol", "Dave", "Eve", "Frank")
                    .corporation("HoldCo", votingZero, nonVotingCommon)
                    .corporation("SubCo")
                    .corporation("OtherCo")
                    .holds("Alex", "HoldCo", "voting", 50)
                    .holds("Bob", "HoldCo", "voting", 50)
                    .holds("Carol", "HoldCo", "common", 50)
                    .holds("Dave", "HoldCo", "common", 50)
                    .holds("HoldCo", "SubCo", 50)
                    .holds("Eve", "SubCo", 50)
                    .holds("Alex", "OtherCo", 20)
                    .holds("Bob", "OtherCo", 20)
                    .holds("Eve", "OtherCo", 20)
                    .holds("Frank", "OtherCo", 40)
                    .run();
            assertThat(groups(firstTierGroup)).containsExactly(Set.of("SubCo", "OtherCo"));

            // 3-tier parent chain (SubCo listed first so recursion traverses MidHoldCo -> TopHoldCo):
            // {Alex, Bob} -> TopHoldCo (zero-FMV voting) -> MidHoldCo (electing) -> SubCo; OtherCo (50/50 Alex & Bob).
            var threeTierChain = Req.of("Alex", "Bob", "Carol", "Dave")
                    .corporation("SubCo")
                    .corporation("MidHoldCo")
                    .elects("MidHoldCo")
                    .corporation("TopHoldCo", votingZero, nonVotingCommon)
                    .corporation("OtherCo")
                    .holds("Alex", "TopHoldCo", "voting", 50)
                    .holds("Bob", "TopHoldCo", "voting", 50)
                    .holds("Carol", "TopHoldCo", "common", 50)
                    .holds("Dave", "TopHoldCo", "common", 50)
                    .holds("TopHoldCo", "MidHoldCo", 100)
                    .holds("MidHoldCo", "SubCo", 100)
                    .holds("Alex", "OtherCo", 50)
                    .holds("Bob", "OtherCo", 50)
                    .run();
            assertThat(groups(threeTierChain)).containsExactly(Set.of("SubCo", "MidHoldCo", "TopHoldCo", "OtherCo"));
            assertThat(businessLimitNil(threeTierChain)).isEmpty();

            // 3-tier mixed group chain: {TopHoldCo (Alex & Bob, zero-FMV voting), Eve} -> MidHoldCo;
            // {MidHoldCo, Frank} -> SubCo; {Alex, Bob, Eve, Frank} (15 each vs 40 Grace) -> OtherCo.
            var threeTierMixed = Req.of("Alex", "Bob", "Carol", "Dave", "Eve", "Frank", "Grace")
                    .corporation("SubCo")
                    .corporation("MidHoldCo")
                    .corporation("TopHoldCo", votingZero, nonVotingCommon)
                    .corporation("OtherCo")
                    .holds("Alex", "TopHoldCo", "voting", 50)
                    .holds("Bob", "TopHoldCo", "voting", 50)
                    .holds("Carol", "TopHoldCo", "common", 50)
                    .holds("Dave", "TopHoldCo", "common", 50)
                    .holds("TopHoldCo", "MidHoldCo", 50)
                    .holds("Eve", "MidHoldCo", 50)
                    .holds("MidHoldCo", "SubCo", 50)
                    .holds("Frank", "SubCo", 50)
                    .holds("Alex", "OtherCo", 15)
                    .holds("Bob", "OtherCo", 15)
                    .holds("Eve", "OtherCo", 15)
                    .holds("Frank", "OtherCo", 15)
                    .holds("Grace", "OtherCo", 40)
                    .run();
            assertThat(groups(threeTierMixed)).containsExactly(Set.of("SubCo", "OtherCo"));
        }

        /**
         * A mutual control cycle created through a discretionary trust beneficiary (Trust holds CorpA, CorpB is a
         * discretionary beneficiary of Trust so CorpB controls CorpA under s. 256(1.2)(f)(ii), and CorpA holds CorpB)
         * terminates cleanly without infinite recursion and excludes self-control.
         */
        @Test
        void controlCycleThroughTrustBeneficiaryTerminatesCleanly() {
            var response = Req.of()
                    .trust("family-trust", List.of(), null, "CorpB")
                    .corporation("CorpA")
                    .corporation("CorpB")
                    .corporation("SideCo")
                    .holds("family-trust", "CorpA", 100)
                    .holds("CorpA", "CorpB", 100)
                    .holds("family-trust", "SideCo", 100)
                    .run();

            assertThat(groups(response)).containsExactly(Set.of("CorpA", "CorpB", "SideCo"));
        }

        @Test
        void unknownSpouseInPeriodIsRefused() {
            var bad = AssociationRequest.builder()
                    .year(YEAR)
                    .individuals(List.of(AssociationRequest.Individual.builder()
                            .id(p("alex"))
                            .build()))
                    .corporations(List.of(
                            AssociationRequest.Corporation.builder().id(c("op")).build()))
                    .periods(List.of(AssociationRequest.Period.builder()
                            .startDate(JAN_1)
                            .spouses(List.of(AssociationRequest.Spouses.builder()
                                    .personIds(List.of(p("alex"), p("ghost")))
                                    .build()))
                            .corporations(List.of(Shareholdings.builder()
                                    .corporationId(c("op"))
                                    .shareClasses(List.of(commonClass(100)))
                                    .shareholders(List.of(Shareholding.builder()
                                            .holderId(p("alex"))
                                            .shareClassId(sc("common"))
                                            .shares(BigDecimal.valueOf(100))
                                            .build()))
                                    .build()))
                            .build()))
                    .build();
            assertThatThrownBy(() -> AssociationTestUtils.NORMALIZER.normalize(bad))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            e -> assertThat(e.getErrors())
                                    .containsExactly(ValidationError.of(
                                            "periods[0].spouses[0].personIds[1]", "must be an individual's id")));
        }
    }
}
