package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.calculate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * ITA s. 129(6) and s. 125(1)(a)(i)(C): interest from an associated corporation that deducts it from its active
 * business leaves Schedule 7 property income (lines 032, 092, 715, 745) and becomes deemed active business income
 * (line DD, or line 540 when clause 125(1)(a)(i)(C) applies; Ontario Schedule 500 follows line DD; BusinessLimits
 * includes eligible deemed income).
 */
class FromAssociatedCorporationsTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId OUTSIDE = CorporationId.of("outside");
    private static final Year YEAR = Year.of(2026);

    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();

    @Test
    void associatedCcpcInterestMovesFromAiiToSbdEligibleActiveBusinessIncome() {
        var request = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.of("0.5"))
                                .investmentIncome(CorporateInvestmentIncome.builder()
                                        .interest(Money.of(50_000))
                                        .build())
                                .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                        .payerId(OPCO)
                                        .deductiblePortion(Money.of(40_000))
                                        .build()))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.of("0.5"))
                                .activeBusinessIncome(Money.of(100_000))
                                .build()))
                .build();

        var holdco = getRequired(calculate(request).corporations(), HOLDCO);

        assertThat(holdco.schedule7().propertyIncome()).isEqualTo(Money.of(10_000));
        assertThat(holdco.schedule7().aggregateInvestmentIncome()).isEqualTo(Money.of(10_000));
        assertThat(holdco.schedule7().adjustedPropertyIncome()).isEqualTo(Money.of(10_000));
        assertThat(holdco.schedule7().adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(10_000));
        assertThat(holdco.schedule7().incomeFromAssociatedNonCcpcCorporations()).isEqualTo(Money.ZERO);
        assertThat(holdco.schedule7().incomeEligible()).isEqualTo(Money.of(40_000));
        assertThat(holdco.federal().smallBusinessIncome()).isEqualTo(Money.of(40_000));
        assertThat(holdco.federal().refundableInvestmentTax()).isEqualTo(Money.of(1_067));
        assertThat(((OntarioCorporateTaxAmounts) holdco.provincial()).smallBusinessIncome())
                .isEqualTo(Money.of(40_000));
    }

    @Test
    void largestIncomeFirstAllocatesLimitToHoldCoWithDeemedActiveBusinessIncomeOnly() {
        var request = CorporateTaxRequest.builder()
                .policy(LARGEST_INCOME_FIRST)
                .year(YEAR)
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .associatedGroup("group")
                                .investmentIncome(CorporateInvestmentIncome.builder()
                                        .interest(Money.of(40_000))
                                        .build())
                                .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                        .payerId(OPCO)
                                        .deductiblePortion(Money.of(40_000))
                                        .build()))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .associatedGroup("group")
                                .activeBusinessIncome(Money.of(10_000))
                                .build()))
                .build();

        var holdco = getRequired(calculate(request).corporations(), HOLDCO);
        var opco = getRequired(calculate(request).corporations(), OPCO);

        assertThat(holdco.smallBusinessDeduction().businessLimit().schedule23().percentage())
                .isEqualTo(Rate.of("0.98"));
        assertThat(opco.smallBusinessDeduction().businessLimit().schedule23().percentage())
                .isEqualTo(Rate.of("0.02"));
        assertThat(holdco.federal().smallBusinessIncome()).isEqualTo(Money.of(40_000));
        assertThat(opco.federal().smallBusinessIncome()).isEqualTo(Money.of(10_000));
    }

    @Test
    void largestIncomeFirstCapsSmallIncomeShareWhenTotalExceedsBusinessLimit() {
        var request = CorporateTaxRequest.builder()
                .policy(LARGEST_INCOME_FIRST)
                .year(YEAR)
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .associatedGroup("group")
                                .investmentIncome(CorporateInvestmentIncome.builder()
                                        .interest(Money.of(400_000))
                                        .build())
                                .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                        .payerId(OPCO)
                                        .deductiblePortion(Money.of(400_000))
                                        .build()))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .associatedGroup("group")
                                .activeBusinessIncome(Money.of(300_000))
                                .build()))
                .build();

        var holdco = getRequired(calculate(request).corporations(), HOLDCO);
        var opco = getRequired(calculate(request).corporations(), OPCO);

        assertThat(holdco.smallBusinessDeduction().businessLimit().schedule23().percentage())
                .isEqualTo(Rate.of("0.80"));
        assertThat(opco.smallBusinessDeduction().businessLimit().schedule23().percentage())
                .isEqualTo(Rate.of("0.20"));
        assertThat(holdco.federal().smallBusinessIncome()).isEqualTo(Money.of(400_000));
        assertThat(opco.federal().smallBusinessIncome()).isEqualTo(Money.of(100_000));
    }

    /**
     * s. 125(3)(a): with the outside associates' 30% given and the members' left out, {@code LARGEST_INCOME_FIRST}
     * shares the other 70% among them, and no agreement giving them each a percentage on a 5% grid (theirs and the
     * outside's no more than 100%) gives the members more small business income, federal (line 400's) or the
     * province's. The group's limit is ground by its taxable capital alone (s. 125(5.1)(a); Ontario's the same, TA 2007
     * s. 31(5.5.1)), so the federal limit and the province's are the same share of the whole. Measured on the income the
     * limits reach rather than the tax, which each member's lines written in whole dollars move by a few dollars between
     * agreements reaching the same income.
     */
    @Test
    void largestIncomeFirstWithTheOutsideShareGivenIsNoWorseThanAnyAgreement() {
        var chosen = calculate(outsideGiven(null, null));
        var holdco = getRequired(chosen.corporations(), HOLDCO);
        var opco = getRequired(chosen.corporations(), OPCO);
        assertThat(holdco.smallBusinessDeduction()
                        .businessLimit()
                        .schedule23()
                        .percentage()
                        .plus(opco.smallBusinessDeduction()
                                .businessLimit()
                                .schedule23()
                                .percentage()))
                .isEqualTo(Rate.of("0.7"));
        for (int h = 0; h <= 70; h += 5) {
            for (int o = 0; h + o <= 70; o += 5) {
                var agreed = calculate(outsideGiven(percent(h), percent(o)));
                assertThat(federalSmallBusinessIncome(chosen))
                        .as("federal, %d%% and %d%%", h, o)
                        .isGreaterThanOrEqualTo(federalSmallBusinessIncome(agreed));
                assertThat(provincialSmallBusinessIncome(chosen))
                        .as("Ontario, %d%% and %d%%", h, o)
                        .isGreaterThanOrEqualTo(provincialSmallBusinessIncome(agreed));
            }
        }
    }

    /** A group of one whose outside associates are given at 0%: it takes the whole limit, ground by theirs. */
    @Test
    void largestIncomeFirstGivesAGroupOfOneWhatTheOutsideShareLeaves() {
        var request = CorporateTaxRequest.builder()
                .policy(LARGEST_INCOME_FIRST)
                .year(YEAR)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .associatedGroup("group")
                        .activeBusinessIncome(Money.of(100_000))
                        .outsideAssociates(OutsideAssociates.builder()
                                .businessLimitShare(Rate.ZERO)
                                .adjustedAggregateInvestmentIncome(Money.of(60_000))
                                .build())
                        .build()))
                .build();
        var limit = getRequired(calculate(request).corporations(), HOLDCO)
                .smallBusinessDeduction()
                .businessLimit();
        assertThat(limit.schedule23().percentage()).isEqualTo(Rate.ONE);
        // 5 × ($60,000 − $50,000) off $500,000 (s. 125(5.1)(b)).
        assertThat(limit.businessLimitAfterAssignment()).isEqualTo(Money.of(450_000));

        var unknown = request.withCorporations(List.of(request.getCorporations()
                .getFirst()
                .withOutsideAssociates(OutsideAssociates.builder()
                        .adjustedAggregateInvestmentIncome(Money.of(60_000))
                        .build())));
        assertThat(getRequired(calculate(unknown).corporations(), HOLDCO)
                        .smallBusinessDeduction()
                        .businessLimit()
                        .businessLimitAfterAssignment())
                .isEqualTo(Money.ZERO);
    }

    /** s. 125(3)(b): the members' given percentages and the outside associates' past 100%: nil for every member. */
    @Test
    void aGivenAgreementPastOneHundredPercentWithTheOutsideShareIsNil() {
        var past = calculate(outsideGiven(Rate.of("0.5"), Rate.of("0.25"), Rate.of("0.3")));
        assertThat(past.corporations().values())
                .allSatisfy(tax -> assertThat(
                                tax.smallBusinessDeduction().businessLimit().businessLimitAfterAssignment())
                        .isEqualTo(Money.ZERO));
    }

    private static Money federalSmallBusinessIncome(CorporateTaxResponse response) {
        return response.corporations().values().stream()
                .map(tax -> tax.federal().smallBusinessIncome())
                .collect(Money.summing());
    }

    private static Money provincialSmallBusinessIncome(CorporateTaxResponse response) {
        return response.corporations().values().stream()
                .map(tax -> ((OntarioCorporateTaxAmounts) tax.provincial()).smallBusinessIncome())
                .collect(Money.summing());
    }

    private static Rate percent(int percent) {
        return Rate.of(BigDecimal.valueOf(percent).movePointLeft(2));
    }

    private static CorporateTaxRequest outsideGiven(@Nullable Rate holdco, @Nullable Rate opco) {
        return outsideGiven(holdco, opco, Rate.of("0.3"));
    }

    private static CorporateTaxRequest outsideGiven(@Nullable Rate holdco, @Nullable Rate opco, Rate outside) {
        return CorporateTaxRequest.builder()
                .policy(LARGEST_INCOME_FIRST)
                .year(YEAR)
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .associatedGroup("group")
                                .businessLimitShare(holdco)
                                .activeBusinessIncome(Money.of(250_000))
                                .outsideAssociates(OutsideAssociates.builder()
                                        .businessLimitShare(outside)
                                        .adjustedAggregateInvestmentIncome(Money.of(40_000))
                                        .taxableCapital(Money.of(11_000_000))
                                        .build())
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .associatedGroup("group")
                                .businessLimitShare(opco)
                                .activeBusinessIncome(Money.of(120_000))
                                .build()))
                .build();
    }

    @Test
    void positiveClauseCIncomeGoesToLine540AndLeavesOntarioAndFederalSbd() {
        var request = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.ONE)
                                .activeBusinessIncome(Money.of(20_000))
                                .investmentIncome(CorporateInvestmentIncome.builder()
                                        .interest(Money.of(40_000))
                                        .build())
                                .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                        .payerId(OPCO)
                                        .deductiblePortion(Money.of(40_000))
                                        .payerNotACcpcOrElected(true)
                                        .build()))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.ZERO)
                                .build()))
                .build();

        var holdco = getRequired(calculate(request).corporations(), HOLDCO);

        assertThat(holdco.schedule7().propertyIncome()).isEqualTo(Money.ZERO);
        assertThat(holdco.schedule7().aggregateInvestmentIncome()).isEqualTo(Money.ZERO);
        assertThat(holdco.schedule7().incomeFromAssociatedNonCcpcCorporations()).isEqualTo(Money.of(40_000));
        assertThat(holdco.schedule7().incomeEligible()).isEqualTo(Money.of(20_000));
        assertThat(holdco.federal().smallBusinessIncome()).isEqualTo(Money.of(20_000));
        assertThat(((OntarioCorporateTaxAmounts) holdco.provincial()).smallBusinessIncome())
                .isEqualTo(Money.of(20_000));
        assertThat(holdco.fullRateTaxableIncome()).isEqualTo(Money.of(40_000));
    }

    @Test
    void negativeClauseCNetIsZeroOnLine540AndReducesEligibleActiveBusinessIncome() {
        var request = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.ONE)
                                .activeBusinessIncome(Money.of(50_000))
                                .investmentIncome(CorporateInvestmentIncome.builder()
                                        .interest(Money.of(1_000))
                                        .expenses(Money.of(5_000))
                                        .build())
                                .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                        .payerId(OPCO)
                                        .deductiblePortion(Money.of(1_000))
                                        .expenses(Money.of(5_000))
                                        .payerNotACcpcOrElected(true)
                                        .build()))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.ZERO)
                                .build()))
                .build();

        var holdco = getRequired(calculate(request).corporations(), HOLDCO);

        assertThat(holdco.schedule7().propertyIncome()).isEqualTo(Money.ZERO);
        assertThat(holdco.schedule7().propertyLosses()).isEqualTo(Money.ZERO);
        assertThat(holdco.schedule7().incomeFromAssociatedNonCcpcCorporations()).isEqualTo(Money.ZERO);
        assertThat(holdco.schedule7().incomeEligible()).isEqualTo(Money.of(46_000));
        assertThat(((OntarioCorporateTaxAmounts) holdco.provincial()).smallBusinessIncome())
                .isEqualTo(Money.of(46_000));
    }

    @Test
    void psbRecipientKeepsPsbIncomeOutOfSbdWhileDeemedAssociatedIncomeRemainsEligible() {
        var request = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.ONE)
                                .activeBusinessIncome(Money.of(100_000))
                                .personalServicesBusiness(PersonalServicesBusiness.builder()
                                        .incorporatedEmployee(true)
                                        .build())
                                .investmentIncome(CorporateInvestmentIncome.builder()
                                        .interest(Money.of(40_000))
                                        .build())
                                .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                        .payerId(OPCO)
                                        .deductiblePortion(Money.of(40_000))
                                        .build()))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.ZERO)
                                .build()))
                .build();

        var holdco = getRequired(calculate(request).corporations(), HOLDCO);

        assertThat(holdco.schedule7().personalServicesBusinessIncome()).isEqualTo(Money.of(100_000));
        assertThat(holdco.schedule7().incomeEligible()).isEqualTo(Money.of(40_000));
        assertThat(holdco.federal().smallBusinessIncome()).isEqualTo(Money.of(40_000));
        assertThat(holdco.federal().personalServicesTaxableIncome()).isEqualTo(Money.of(100_000));
        assertThat(holdco.fullRateTaxableIncome()).isEqualTo(Money.ZERO);
        assertThat(((OntarioCorporateTaxAmounts) holdco.provincial()).smallBusinessIncome())
                .isEqualTo(Money.of(40_000));
    }

    @Test
    void acceptsOutsideAssociateWhenAnotherMemberInSameGroupCarriesOutsideAssociatesAndT5SlipInterest() {
        var request = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.of("0.5"))
                                .t5Slips(List.of(CorporateT5Slip.builder()
                                        .payerId(com.jagsits.financial.common.id.PayerId.of("outside"))
                                        .interest(Money.of(25_000))
                                        .build()))
                                .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                        .payerId(OUTSIDE)
                                        .deductiblePortion(Money.of(25_000))
                                        .build()))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.ZERO)
                                .outsideAssociates(OutsideAssociates.builder()
                                        .businessLimitShare(Rate.of("0.5"))
                                        .build())
                                .build()))
                .build();

        var holdco = getRequired(calculate(request).corporations(), HOLDCO);
        assertThat(holdco.schedule7().incomeEligible()).isEqualTo(Money.of(25_000));
        assertThat(holdco.schedule7().aggregateInvestmentIncome()).isEqualTo(Money.ZERO);
    }

    @Test
    void validationRefusesUnassociatedSelfDifferentGroupMissingOutsideAndOverTotals() {
        var baseIncome = CorporateInvestmentIncome.builder()
                .interest(Money.of(1_000))
                .expenses(Money.of(100))
                .build();

        var unassociated = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(HOLDCO)
                        .investmentIncome(baseIncome)
                        .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                .payerId(OPCO)
                                .deductiblePortion(Money.of(500))
                                .build()))
                        .build()))
                .build();
        assertRefusedFields(unassociated, List.of("corporations[0].fromAssociatedCorporations[0].payerId"));

        var selfAndOtherGroup = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .associatedGroup("group")
                                .investmentIncome(baseIncome)
                                .fromAssociatedCorporations(List.of(
                                        IncomeFromAssociatedCorporation.builder()
                                                .payerId(HOLDCO)
                                                .deductiblePortion(Money.of(500))
                                                .build(),
                                        IncomeFromAssociatedCorporation.builder()
                                                .payerId(OPCO)
                                                .deductiblePortion(Money.of(500))
                                                .build()))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .associatedGroup("other")
                                .build()))
                .build();
        assertRefusedFields(
                selfAndOtherGroup,
                List.of(
                        "corporations[0].fromAssociatedCorporations[0].payerId",
                        "corporations[0].fromAssociatedCorporations[1].payerId"));

        var overBoth = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.ONE)
                                .investmentIncome(baseIncome)
                                .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                        .payerId(OPCO)
                                        .deductiblePortion(Money.of(1_001))
                                        .expenses(Money.of(101))
                                        .build()))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .associatedGroup("group")
                                .businessLimitShare(Rate.ZERO)
                                .build()))
                .build();
        assertRefusedFields(
                overBoth,
                List.of("corporations[0].fromAssociatedCorporations", "corporations[0].fromAssociatedCorporations"));
    }

    /** The stated rule these tests check, beside the default objective ({@link LeastTaxAgreementTest}). */
    private static final CorporateTaxPolicy LARGEST_INCOME_FIRST = CorporateTaxPolicy.builder()
            .businessLimitAgreement(CorporateTaxPolicy.BusinessLimitAgreement.LARGEST_INCOME_FIRST)
            .build();

    private void assertRefusedFields(CorporateTaxRequest request, List<String> fields) {
        assertThatThrownBy(() -> normalizer.normalize(request))
                .isInstanceOf(InvalidRequestException.class)
                .satisfies(ex -> assertThat(((InvalidRequestException) ex).getErrors())
                        .extracting(com.jagsits.financial.common.validation.ValidationError::field)
                        .containsExactlyInAnyOrderElementsOf(fields));
    }
}
