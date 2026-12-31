package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.PropertyAtDeathTestUtils.calculate;
import static com.jagsits.financial.estate.PropertyAtDeathTestUtils.capitalProperty;
import static com.jagsits.financial.estate.PropertyAtDeathTestUtils.death;
import static com.jagsits.financial.estate.PropertyAtDeathTestUtils.depreciableClass;
import static com.jagsits.financial.estate.PropertyAtDeathTestUtils.depreciableProperty;
import static com.jagsits.financial.estate.PropertyAtDeathTestUtils.property;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.estate.PropertyAtDeath.Disposition;
import com.jagsits.financial.estate.PropertyAtDeath.Income;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.ChildOrGrandchild;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.ChildOrGrandchildTransfer;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.IncomeFrom;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.Spouse;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.SpouseTransfer;
import java.time.Year;
import java.util.List;
import java.util.stream.IntStream;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/**
 * The property at death calculator at whole cases worked by hand from the law before the engine ran, each with its
 * working: capital property deemed sold or rolled over to a spouse (ITA s. 70(5), (6), (6.2)), a principal residence's
 * exemption (s. 40(2)(b)) and a home rented in part (s. 13(7)(c), 45(1)(b)), depreciable property's classes, their
 * recapture and terminal loss and a building's proceeds redetermined with its land (s. 13(1), (21.1), 20(16), Reg.
 * 1101(1), (1ac)) and its recipient's capital cost (s. 70(5)(c), (d)), and an RRSP, a RRIF and a TFSA passing to a
 * spouse, a spouse trust, a successor or a child (s. 146(1), (1.1), (8.8), (8.9), 146.2(1), 146.3(1), (6), (6.11),
 * 60(l)). Every death is in 2026, its inclusion rate one half.
 */
class PropertyAtDeathWorkedExamplesTest implements WithAssertions {

    /** Each property's id, deemed proceeds, capital gain and its recipient's cost (s. 70(5)(a), (b), 70(6)(d)). */
    private ListAssert<Tuple> assertDispositions(PropertyAtDeath response) {
        return assertThat(response.properties().stream()
                .map(d -> tuple(d.propertyId(), d.deemedProceeds(), d.capitalGain(), d.recipientCost()))
                .toList());
    }

    private Tuple disposition(String id, String proceeds, String gain, String recipientCost) {
        return tuple(id, money(proceeds), money(gain), money(recipientCost));
    }

    /** Each depreciable property's capital cost to its recipient and the part of it deemed allowed (s. 70(5)(c), (d)). */
    private ListAssert<Tuple> assertCapitalCosts(PropertyAtDeath response) {
        return assertThat(response.properties().stream()
                .filter(d -> d.type() == PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                .map(d -> tuple(d.propertyId(), d.recipientCapitalCost(), d.depreciationDeemedAllowed()))
                .toList());
    }

    private Tuple capitalCost(String id, String capitalCost, String deemedAllowed) {
        return tuple(id, money(capitalCost), money(deemedAllowed));
    }

    /** Each class: what is left of it after the dispositions (Area A column 7), recaptured and a terminal loss. */
    private ListAssert<Tuple> assertClasses(PropertyAtDeath response) {
        return assertThat(response.depreciableClasses().entrySet().stream()
                .map(e -> tuple(
                        e.getKey(),
                        e.getValue().undepreciatedCapitalCostAfter(),
                        e.getValue().recapturedCapitalCostAllowance(),
                        e.getValue().terminalLoss()))
                .toList());
    }

    private Tuple ccaClass(String id, String after, String recaptured, String terminalLoss) {
        return tuple(id, money(after), money(recaptured), money(terminalLoss));
    }

    /**
     * Each RRSP's and RRIF's T4RSP boxes 34 and 18 or 28, T4RIF boxes 18, 16 or 22 and 24: deemed received, refund of
     * premiums, deemed received, designated benefit, eligible amount.
     */
    private ListAssert<Tuple> assertPlans(PropertyAtDeath response) {
        return assertThat(response.properties().stream()
                .filter(d -> d.type() == PropertyAtDeathCalculator.Type.RRSP
                        || d.type() == PropertyAtDeathCalculator.Type.RRIF)
                .map(d -> tuple(
                        d.propertyId(),
                        d.rrspDeemedReceived(),
                        d.refundOfPremiums(),
                        d.rrifDeemedReceived(),
                        d.designatedBenefit(),
                        d.eligibleAmount()))
                .toList());
    }

    private Tuple rrsp(String id, String deemedReceived, String refundOfPremiums) {
        return tuple(id, money(deemedReceived), money(refundOfPremiums), money("0"), money("0"), money("0"));
    }

    private Tuple rrif(String id, String deemedReceived, String designatedBenefit, String eligibleAmount) {
        return tuple(
                id, money("0"), money("0"), money(deemedReceived), money(designatedBenefit), money(eligibleAmount));
    }

    /** Each property's value passing to the estate and to the spouse or the trust. */
    private ListAssert<Tuple> assertPassing(PropertyAtDeath response) {
        return assertThat(response.properties().stream()
                .map(d -> tuple(d.propertyId(), d.toEstate(), d.toSpouse()))
                .toList());
    }

    private Tuple passing(String id, String toEstate, String toSpouse) {
        return tuple(id, money(toEstate), money(toSpouse));
    }

    /** Schedule 3 line 19700 and T1 line 12700. */
    private void assertCapitalGains(Income income, String total, String taxable) {
        assertThat(income.totalCapitalGains()).isEqualTo(money(total));
        assertThat(income.taxableCapitalGains()).isEqualTo(money(taxable));
    }

    private static Disposition only(PropertyAtDeath response, String id) {
        return response.properties().stream()
                .filter(d -> d.propertyId().equals(id))
                .findFirst()
                .orElseThrow();
    }

    private static List<Year> years(int first, int last) {
        return IntStream.rangeClosed(first, last).mapToObj(Year::of).toList();
    }

    private static Spouse spouse() {
        return Spouse.builder().build();
    }

    // Capital property and a residence

    /**
     * No spouse, all to the estate: shares worth $300,000 (cost $120,000) and a half interest in common in vacant land
     * (the whole worth $150,000, cost $200,000). s. 70(5)(a): the shares' proceeds $300,000, a $180,000 gain (s.
     * 40(1)(a)(i)); the half's $75,000 against a $100,000 cost, a $25,000 loss (s. 39(1)(b)), land not being
     * personal-use property (s. 40(2)(g)(iii)). s. 70(5)(b): the estate acquires each at those proceeds. Line 19700
     * $155,000, line 12700 half of it, $77,500; $375,000 to the estate.
     */
    @Test
    void sharesAndAHalfInterestInLandAreDeemedSoldAtTheirValue() {
        var response = calculate(death("2026-06-15")
                .properties(List.of(
                        capitalProperty("alex-shares", "300000", "120000").build(),
                        capitalProperty("alex-cottage-land", "150000", "200000")
                                .deceasedShare(Rate.of("0.5"))
                                .build())));

        assertDispositions(response)
                .containsExactly(
                        disposition("alex-shares", "300000", "180000", "300000"),
                        disposition("alex-cottage-land", "75000", "-25000", "75000"));
        assertCapitalGains(response.finalReturn(), "155000", "77500");
        assertPassing(response)
                .containsExactly(passing("alex-shares", "300000", "0"), passing("alex-cottage-land", "75000", "0"));
    }

    /**
     * Shares to Sam (worth $300,000, cost $120,000), the representative electing s. 70(5) for them in the final return,
     * and bonds to a spouse trust (worth $50,000, cost $40,000) not shown to have vested in it within the 36 months. The
     * election displaces s. 70(6) (s. 70(6.2)): proceeds $300,000, a $180,000 gain, Sam's cost $300,000 (s. 70(5)(b)).
     * The bonds: s. 70(6) needs the vesting shown, so s. 70(5): proceeds $50,000, a $10,000 gain, the trust's cost
     * $50,000. Line 19700 $190,000, line 12700 $95,000; neither rolled over, $350,000 to Sam or the trust.
     */
    @Test
    void anElectionOrAnUnvestedTrustLeavesTheDeemedSale() {
        var response = calculate(death("2026-06-15")
                .spouse(spouse())
                .properties(List.of(
                        capitalProperty("alex-shares", "300000", "120000")
                                .passesTo(PassesTo.SPOUSE)
                                .subsection70_5Elected(true)
                                .build(),
                        capitalProperty("alex-bonds", "50000", "40000")
                                .passesTo(PassesTo.SPOUSE_TRUST)
                                .vestedIndefeasibly(false)
                                .build())));

        assertDispositions(response)
                .containsExactly(
                        disposition("alex-shares", "300000", "180000", "300000"),
                        disposition("alex-bonds", "50000", "10000", "50000"));
        assertThat(response.properties()).noneMatch(Disposition::rolledOver);
        assertCapitalGains(response.finalReturn(), "190000", "95000");
        assertPassing(response)
                .containsExactly(passing("alex-shares", "0", "300000"), passing("alex-bonds", "0", "50000"));
    }

    /**
     * No spouse, all to the estate; resident in Canada in each acquisition year. A home worth $1,200,000 (cost
     * $400,000), owned 20 years, each designated (2007 to 2026): s. 40(2)(b), A $800,000, B 1 + 20, C 20, so A − A × B /
     * C is −$40,000, nil: the whole $800,000 exempt, no gain. A cottage worth $600,000 (cost $200,000), owned 10 years,
     * none designated: never a principal residence (s. 54 "principal residence" (c)), so s. 40(2)(b) doesn't apply: its
     * gain the whole $400,000. Line 19700 $400,000, line 12700 $200,000; the estate takes each at its value (s.
     * 70(5)(b)).
     */
    @Test
    void aHomeDesignatedEveryYearIsExemptAndACottageNeverDesignatedIsNot() {
        var response = calculate(death("2026-06-15")
                .properties(List.of(
                        property("alex-home", PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE, "1200000")
                                .adjustedCostBase(money("400000"))
                                .yearsOwned(20)
                                .designatedYears(years(2007, 2026))
                                .build(),
                        property("alex-cottage", PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE, "600000")
                                .adjustedCostBase(money("200000"))
                                .yearsOwned(10)
                                .designatedYears(List.of())
                                .build())));

        assertThat(response.properties())
                .extracting(
                        Disposition::propertyId,
                        Disposition::principalResidenceExemption,
                        Disposition::capitalGain,
                        Disposition::recipientCost)
                .containsExactly(
                        tuple("alex-home", money("800000"), money("0"), money("1200000")),
                        tuple("alex-cottage", money("0"), money("400000"), money("600000")));
        assertCapitalGains(response.finalReturn(), "400000", "200000");
    }

    /**
     * No spouse, all to the estate. A home owned since 2017, designated each of its 10 years, worth $1,000,000 (the
     * house $400,000) and costing $500,000 (the house $300,000); a basement apartment rented since, a quarter of the use
     * made of it, its Class 1 class $60,000. s. 13(7)(c): a quarter of the house is depreciable property at $75,000,
     * proceeds $100,000; the class $60,000 − $75,000 (F the lesser of $100,000 and $75,000): $15,000 recaptured (s.
     * 13(1)), line 12600; not rental property (Reg. 1100(14)(a)), so no class of its own; its gain $100,000 − $75,000 =
     * $25,000. s. 45(1)(b): the land's quarter is capital property, proceeds $150,000, cost $50,000, gain $100,000; the
     * residence is three quarters, proceeds $750,000, cost $375,000, its $375,000 gain all exempt (s. 40(2)(b), (1 + 10)
     * / 10). Line 19700 $125,000, line 12700 $62,500. The estate acquires each part at its value; the quarter's
     * $75,000 capital cost isn't more than $100,000, so its capital cost is $100,000, nothing deemed allowed.
     */
    @Test
    void aHomeRentedInPartIsAResidenceADepreciableShareAndItsLand() {
        var response = calculate(death("2026-06-30")
                .depreciableClasses(List.of(
                        depreciableClass("basement-apartment", "1", "60000").build()))
                .properties(List.of(property("home", PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE, "1000000")
                        .adjustedCostBase(money("500000"))
                        .yearsOwned(10)
                        .designatedYears(years(2017, 2026))
                        .incomeUseShare(Rate.of("0.25"))
                        .classId("basement-apartment")
                        .capitalCost(money("300000"))
                        .buildingFairMarketValue(money("400000"))
                        .build())));

        assertThat(response.properties())
                .extracting(
                        Disposition::type,
                        Disposition::deemedProceeds,
                        Disposition::adjustedCostBase,
                        Disposition::principalResidenceExemption,
                        Disposition::capitalGain,
                        Disposition::recipientCost)
                .containsExactly(
                        tuple(
                                PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE,
                                money("750000"),
                                money("375000"),
                                money("375000"),
                                money("0"),
                                money("750000")),
                        tuple(
                                PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY,
                                money("100000"),
                                money("75000"),
                                money("0"),
                                money("25000"),
                                money("100000")),
                        tuple(
                                PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY,
                                money("150000"),
                                money("50000"),
                                money("0"),
                                money("100000"),
                                money("150000")));
        assertCapitalCosts(response).containsExactly(capitalCost("home", "100000", "0"));
        assertClasses(response).containsExactly(ccaClass("basement-apartment", "-15000", "15000", "0"));
        assertThat(response.finalReturn().rentalIncome()).isEqualTo(money("15000"));
        assertCapitalGains(response.finalReturn(), "125000", "62500");
    }

    /**
     * No spouse, all to the estate. A home owned since 2017, designated each of its 10 years, worth $880,000 (the house
     * $400,000, land $480,000) and costing $1,200,000 (the house $800,000, land $400,000), with $320,000 of prior
     * non-arm's-length capital gains on the land within three years before death; a quarter rented since acquisition,
     * its Class 1 class $150,000. s. 13(7)(c) and s. 45(1)(b): the personal three quarters (value $660,000, cost
     * $900,000) has no gain and its loss is nil (s. 40(2)(g)(iii)); the building's quarter has value $100,000 and
     * capital cost $200,000 (cost amount $150,000); the land's quarter has value $120,000, cost $100,000, and scaled
     * three-year gains $320,000 × 0.25 = $80,000. Under s. 13(21.1)(a): (i)(B) is min($120,000, $100,000 − $80,000) =
     * $20,000; (i) is $100,000 + $120,000 − $20,000 = $200,000; (ii) is max($100,000, min($150,000, $200,000)) =
     * $150,000, so building proceeds are $150,000 (eliminating the $50,000 terminal loss, class UCC after $0) and land
     * proceeds are $120,000 − $50,000 = $70,000, a $30,000 capital loss. Estate costs: personal $660,000, building
     * $100,000 (capital cost $200,000, $50,000 deemed allowed: s. 70(5)(d)(i)), land $70,000 (s. 70(5)(d)(ii)). Line
     * 19700 −$30,000, line 12700 $0, line 12600 $0.
     */
    @Test
    void aPartiallyRentedHomesLandsThreeYearGainsReduceItsTerminalLoss() {
        var response = calculate(death("2026-06-30")
                .depreciableClasses(List.of(
                        depreciableClass("basement-apartment", "1", "150000").build()))
                .properties(List.of(property("home", PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE, "880000")
                        .adjustedCostBase(money("1200000"))
                        .yearsOwned(10)
                        .designatedYears(years(2017, 2026))
                        .incomeUseShare(Rate.of("0.25"))
                        .classId("basement-apartment")
                        .capitalCost(money("800000"))
                        .buildingFairMarketValue(money("400000"))
                        .capitalGainsWithinThreeYears(money("320000"))
                        .build())));

        assertThat(response.properties())
                .extracting(
                        Disposition::type,
                        Disposition::deemedProceeds,
                        Disposition::adjustedCostBase,
                        Disposition::principalResidenceExemption,
                        Disposition::capitalGain,
                        Disposition::recipientCost)
                .containsExactly(
                        tuple(
                                PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE,
                                money("660000"),
                                money("900000"),
                                money("0"),
                                money("0"),
                                money("660000")),
                        tuple(
                                PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY,
                                money("150000"),
                                money("200000"),
                                money("0"),
                                money("0"),
                                money("100000")),
                        tuple(
                                PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY,
                                money("70000"),
                                money("100000"),
                                money("0"),
                                money("-30000"),
                                money("70000")));
        assertCapitalCosts(response).containsExactly(capitalCost("home", "200000", "50000"));
        assertClasses(response).containsExactly(ccaClass("basement-apartment", "0", "0", "0"));
        assertThat(response.finalReturn().rentalIncome()).isEqualTo(money("0"));
        assertCapitalGains(response.finalReturn(), "-30000", "0");
    }

    // Depreciable property

    /**
     * No spouse, all to the estate; nothing added in the year. A bakery's Class 8 ovens (capital cost $50,000, worth
     * $10,000, its class $30,000), a profession's Class 50 laptop ($3,000, worth $1,500, its class $1,000) and a rental's
     * Class 8 fridge and stove ($5,000, worth $4,000, its class $2,000): each a class apart (Reg. 1101(1); s. 248(1)
     * "business" includes a profession). Each deemed sold at its value (s. 70(5)(a)), F the lesser of that and its
     * capital cost (s. 13(21)): the bakery's $20,000 left, a terminal loss (s. 20(16)), line 13500 −$20,000; the
     * practice's −$500 recaptured (s. 13(1)), line 13700 $500; the rental's −$2,000 recaptured, line 12600 $2,000; line
     * 13900 nil. No gain, no capital loss on depreciable property (s. 39(1)(b)(i)). The estate acquires each at its
     * value, its capital cost the deceased's, the difference deemed allowed (s. 70(5)(c)): $50,000 and $40,000, $3,000
     * and $1,500, $5,000 and $1,000.
     */
    @Test
    void aBusinessAProfessionAndARentalEachHaveTheirOwnClass() {
        var response = calculate(death("2026-06-30")
                .depreciableClasses(List.of(
                        depreciableClass("bakery-equipment", "8", "30000")
                                .incomeFrom(IncomeFrom.BUSINESS)
                                .businessName("Alex's Bakery")
                                .build(),
                        depreciableClass("rental-appliances", "8", "2000").build(),
                        depreciableClass("practice-computers", "50", "1000")
                                .incomeFrom(IncomeFrom.PROFESSION)
                                .businessName("Alex Consulting")
                                .build()))
                .properties(List.of(
                        depreciableProperty("ovens", "bakery-equipment", "10000", "50000")
                                .build(),
                        depreciableProperty("fridge-and-stove", "rental-appliances", "4000", "5000")
                                .build(),
                        depreciableProperty("laptop", "practice-computers", "1500", "3000")
                                .build())));

        assertClasses(response)
                .containsExactly(
                        ccaClass("bakery-equipment", "20000", "0", "20000"),
                        ccaClass("rental-appliances", "-2000", "2000", "0"),
                        ccaClass("practice-computers", "-500", "500", "0"));
        var finalReturn = response.finalReturn();
        assertThat(finalReturn.businessIncome()).isEqualTo(money("-20000"));
        assertThat(finalReturn.professionalIncome()).isEqualTo(money("500"));
        assertThat(finalReturn.rentalIncome()).isEqualTo(money("2000"));
        assertThat(finalReturn.commissionIncome()).isEqualTo(money("0"));
        assertCapitalGains(finalReturn, "0", "0");
        assertDispositions(response)
                .containsExactly(
                        disposition("ovens", "10000", "0", "10000"),
                        disposition("fridge-and-stove", "4000", "0", "4000"),
                        disposition("laptop", "1500", "0", "1500"));
        assertCapitalCosts(response)
                .containsExactly(
                        capitalCost("ovens", "50000", "40000"),
                        capitalCost("fridge-and-stove", "5000", "1000"),
                        capitalCost("laptop", "3000", "1500"));
    }

    /**
     * No spouse, all to the estate. A Class 1 rental's class of $60,000 holding two buildings costing $40,000 each
     * (under $50,000, so pooled: Reg. 1101(1ac)): a garage worth $50,000, listed first, and a cabin worth $10,000 on
     * Alex's land (cost $30,000, worth $60,000), taken in the request's order (T4011). The garage: its cost amount
     * $60,000 × $40,000 / $80,000 = $30,000 (s. 248(1) "cost amount" (a)); $50,000 isn't below the lesser of that and
     * $40,000, so proceeds $50,000, a $10,000 gain; F $40,000 leaves $20,000. The cabin: its cost amount the $20,000
     * left; $10,000 is below it, its land disposed of too, so s. 13(21.1)(a): (i) $10,000 + $60,000 − $30,000 =
     * $40,000, (ii) the greater of $10,000 and $20,000: proceeds $20,000; the land's $10,000 + $60,000 − $20,000 =
     * $50,000, a $20,000 gain. The class: $0 left. The garage to the estate at $50,000, its capital cost the same; the
     * cabin at $10,000, its capital cost $40,000, $20,000 deemed allowed (s. 70(5)(d)(i)); the land at $50,000 (s.
     * 70(5)(d)(ii)). Line 19700 $30,000, line 12700 $15,000, line 12600 $0.
     */
    @Test
    void aPooledClassIsWorkedInTheRepresentativesOrder() {
        var response = calculate(death("2026-06-30")
                .depreciableClasses(List.of(
                        depreciableClass("small-buildings", "1", "60000").build()))
                .properties(List.of(
                        depreciableProperty("garage", "small-buildings", "50000", "40000")
                                .building(true)
                                .build(),
                        depreciableProperty("cabin", "small-buildings", "10000", "40000")
                                .building(true)
                                .subjacentLandId("cabin-land")
                                .build(),
                        capitalProperty("cabin-land", "60000", "30000").build())));

        assertDispositions(response)
                .containsExactly(
                        disposition("garage", "50000", "10000", "50000"),
                        disposition("cabin", "20000", "0", "10000"),
                        disposition("cabin-land", "50000", "20000", "50000"));
        assertCapitalCosts(response)
                .containsExactly(capitalCost("garage", "50000", "0"), capitalCost("cabin", "40000", "20000"));
        assertClasses(response).containsExactly(ccaClass("small-buildings", "0", "0", "0"));
        assertCapitalGains(response.finalReturn(), "30000", "15000");
        assertThat(response.finalReturn().rentalIncome()).isEqualTo(money("0"));
    }

    /**
     * No spouse, all to the estate. A Class 1 rental building, a class of its own (capital cost $200,000, worth
     * $100,000, its class $150,000), on Alex's land (cost $100,000, worth $120,000), with $80,000 of capital gains on
     * the land in the three years before the death by Alex or someone not at arm's length with him. s. 13(21.1)(a):
     * (i)(B) the lesser of $120,000 and $100,000 − $80,000, $20,000; (i) $100,000 + $120,000 − $20,000 = $200,000; (ii)
     * the greater of $100,000 and $150,000: proceeds $150,000. The land's $100,000 + $120,000 − $150,000 = $70,000, a
     * $30,000 loss (s. 39(1)(b)). The class: $0 left. The estate's cost of the building its $100,000 value, its capital
     * cost $200,000, $50,000 deemed allowed (s. 70(5)(b), (d)(i)); the land at $70,000 (s. 70(5)(d)(ii)). Line 19700
     * −$30,000, line 12700 $0.
     */
    @Test
    void theLandsGainsInTheThreeYearsBeforeLowerItsCostAmount() {
        var response = calculate(death("2026-06-30")
                .depreciableClasses(List.of(
                        depreciableClass("rental-building", "1", "150000").build()))
                .properties(List.of(
                        depreciableProperty("rental-building", "rental-building", "100000", "200000")
                                .building(true)
                                .subjacentLandId("rental-land")
                                .build(),
                        capitalProperty("rental-land", "120000", "100000")
                                .capitalGainsWithinThreeYears(money("80000"))
                                .build())));

        assertDispositions(response)
                .containsExactly(
                        disposition("rental-building", "150000", "0", "100000"),
                        disposition("rental-land", "70000", "-30000", "70000"));
        assertCapitalCosts(response).containsExactly(capitalCost("rental-building", "200000", "50000"));
        assertClasses(response).containsExactly(ccaClass("rental-building", "0", "0", "0"));
        assertCapitalGains(response.finalReturn(), "-30000", "0");
    }

    /**
     * No spouse, all to the estate. A Class 1 rental building, a class of its own (capital cost $200,000, worth
     * $120,000, its class $180,000), on land Alex doesn't hold but someone not at arm's length with him owns. $120,000 is
     * below the lesser of $180,000 and $200,000 and no land is disposed of, so s. 13(21.1)(b): $120,000 + 1/2 ×
     * ($180,000 − $120,000) = $150,000. The class: $30,000 left, a terminal loss (s. 20(16)), line 12600 −$30,000; no
     * gain. The estate's cost its $120,000 value, its capital cost $200,000, $50,000 deemed allowed (s. 70(5)(b),
     * (d)(i)).
     */
    @Test
    void aTerminalLossIsHalvedWhereTheLandWasOwnedNotAtArmsLength() {
        var response = calculate(death("2026-06-30")
                .depreciableClasses(List.of(
                        depreciableClass("rental-building", "1", "180000").build()))
                .properties(List.of(depreciableProperty("rental-building", "rental-building", "120000", "200000")
                        .building(true)
                        .subjacentLandOwnedNotAtArmsLength(true)
                        .build())));

        assertDispositions(response).containsExactly(disposition("rental-building", "150000", "0", "120000"));
        assertCapitalCosts(response).containsExactly(capitalCost("rental-building", "200000", "50000"));
        assertClasses(response).containsExactly(ccaClass("rental-building", "30000", "0", "30000"));
        assertThat(response.finalReturn().rentalIncome()).isEqualTo(money("-30000"));
        assertCapitalGains(response.finalReturn(), "0", "0");
    }

    /**
     * Both resident in Canada. A Class 1 rental building, a class of its own (capital cost $200,000, worth $100,000, its
     * class $150,000), to the estate, on Alex's land (cost $100,000, worth $250,000) to Sam. The land rolls over (s.
     * 70(6)(d)(ii)) at its $100,000 cost. The building: s. 13(21.1)(a), (i) $100,000 + $250,000 − $100,000 = $250,000,
     * (ii) $150,000: proceeds $150,000. The land's, notwithstanding any other provision: (iii) $100,000 + $100,000 −
     * (iv) $150,000 = $50,000, a $50,000 loss (s. 39(1)(b)). Sam's cost of the land stays $100,000 (s. 13(21.1)(a)'s
     * closing words; s. 70(5)(d)(ii) reaches only property s. 70(5)(a) disposed of). The class: $0 left; the building's
     * cost its $100,000 value, its capital cost $200,000, $50,000 deemed allowed (s. 70(5)(d)(i)). Line 19700 −$50,000,
     * line 12700 $0, line 12600 $0.
     */
    @Test
    void landRolledOverToTheSpouseUnderABuildingLeftToTheEstate() {
        var response = calculate(death("2026-06-30")
                .spouse(spouse())
                .depreciableClasses(List.of(
                        depreciableClass("rental-building", "1", "150000").build()))
                .properties(List.of(
                        depreciableProperty("rental-building", "rental-building", "100000", "200000")
                                .building(true)
                                .subjacentLandId("rental-land")
                                .build(),
                        capitalProperty("rental-land", "250000", "100000")
                                .passesTo(PassesTo.SPOUSE)
                                .build())));

        assertDispositions(response)
                .containsExactly(
                        disposition("rental-building", "150000", "0", "100000"),
                        disposition("rental-land", "50000", "-50000", "100000"));
        assertThat(only(response, "rental-land").rolledOver()).isTrue();
        assertCapitalCosts(response).containsExactly(capitalCost("rental-building", "200000", "50000"));
        assertClasses(response).containsExactly(ccaClass("rental-building", "0", "0", "0"));
        assertCapitalGains(response.finalReturn(), "-50000", "0");
        assertThat(response.finalReturn().rentalIncome()).isEqualTo(money("0"));
    }

    /**
     * No spouse, all to the estate. A Class 1 rental building (capital cost $200,000, worth $300,000, its class
     * $150,000) on Alex's land (cost $100,000, worth $250,000). $300,000 isn't below the lesser of the cost amount and
     * the capital cost, so s. 13(21.1) doesn't apply. The class: F $200,000, $150,000 − $200,000 = −$50,000 recaptured
     * (s. 13(1), T776 line 9947), line 12600 $50,000. Gains: the building $300,000 − $200,000 = $100,000 (s. 54
     * "adjusted cost base" (a)), the land $150,000. The estate acquires each at its value, the building's capital cost
     * too (s. 70(5)(b), (c)): nothing deemed allowed. Line 19700 $250,000, line 12700 $125,000.
     */
    @Test
    void aRentalBuildingWorthMoreThanItCostIsRecaptured() {
        var response = calculate(death("2026-06-30")
                .depreciableClasses(
                        List.of(depreciableClass("class-1", "1", "150000").build()))
                .properties(List.of(
                        depreciableProperty("rental-building", "class-1", "300000", "200000")
                                .building(true)
                                .subjacentLandId("rental-land")
                                .build(),
                        capitalProperty("rental-land", "250000", "100000").build())));

        assertDispositions(response)
                .containsExactly(
                        disposition("rental-building", "300000", "100000", "300000"),
                        disposition("rental-land", "250000", "150000", "250000"));
        assertCapitalCosts(response).containsExactly(capitalCost("rental-building", "300000", "0"));
        assertClasses(response).containsExactly(ccaClass("class-1", "-50000", "50000", "0"));
        assertThat(response.finalReturn().rentalIncome()).isEqualTo(money("50000"));
        assertCapitalGains(response.finalReturn(), "250000", "125000");
    }

    /**
     * No spouse, all to the estate. Two Class 1 rental buildings costing $200,000 each, so each a class of its own
     * (Reg. 1101(1ac), 1100(14)(a)): A worth $300,000, its class $150,000; B worth $120,000, its class $180,000, on
     * Alex's land (cost $100,000, worth $150,000). A: F $200,000, $50,000 recaptured, a $100,000 gain. B: s.
     * 13(21.1)(a), (i) $120,000 + $150,000 − $100,000 = $170,000, (ii) $180,000: proceeds $170,000; the land's
     * $100,000, no gain; B's class $10,000 left, a terminal loss; B's capital cost $200,000, $30,000 deemed allowed (s.
     * 70(5)(d)(i)); the land at $100,000. The estate's cost of A its $300,000 value, its capital cost the same; of B its
     * $120,000 value. Line 12600 $50,000 − $10,000 = $40,000, line 19700 $100,000, line 12700 $50,000.
     */
    @Test
    void rentalBuildingsCostingFiftyThousandOrMoreAreClassesOfTheirOwn() {
        var response = calculate(death("2026-06-30")
                .depreciableClasses(List.of(
                        depreciableClass("building-a", "1", "150000").build(),
                        depreciableClass("building-b", "1", "180000").build()))
                .properties(List.of(
                        depreciableProperty("rental-a", "building-a", "300000", "200000")
                                .building(true)
                                .build(),
                        depreciableProperty("rental-b", "building-b", "120000", "200000")
                                .building(true)
                                .subjacentLandId("land-b")
                                .build(),
                        capitalProperty("land-b", "150000", "100000").build())));

        assertDispositions(response)
                .containsExactly(
                        disposition("rental-a", "300000", "100000", "300000"),
                        disposition("rental-b", "170000", "0", "120000"),
                        disposition("land-b", "100000", "0", "100000"));
        assertCapitalCosts(response)
                .containsExactly(capitalCost("rental-a", "300000", "0"), capitalCost("rental-b", "200000", "30000"));
        assertClasses(response)
                .containsExactly(
                        ccaClass("building-a", "-50000", "50000", "0"), ccaClass("building-b", "10000", "0", "10000"));
        assertThat(response.finalReturn().rentalIncome()).isEqualTo(money("40000"));
        assertCapitalGains(response.finalReturn(), "100000", "50000");
    }

    /**
     * T4011's (2023) special amount, its two trucks, here a rental's equipment: Alex dies on July 15, 2026, both
     * resident in Canada; one Class 8 class of $33,500, the items taken in the request's order. To Sam (capital cost
     * $22,500, worth $20,000): s. 70(6)(d)(i), the lesser of $22,500 and the cost amount $33,500 × $22,500 / $50,000 =
     * $15,075; $18,425 left. To the estate (capital cost $27,500, worth $15,000): s. 70(5)(a), $15,000; $3,425 left, a
     * terminal loss (s. 20(16)), line 12600 −$3,425. No gain, no loss. Sam's cost $15,075, capital cost $22,500, $7,425
     * deemed allowed (s. 70(6)(d), (e), 70(5)(c)); the estate's $15,000 and $27,500, $12,500 deemed allowed. $20,000 to
     * Sam, $15,000 to the estate.
     */
    @Test
    void equipmentToTheSpouseRollsOverAtItsShareOfTheClass() {
        var response = calculate(death("2026-07-15")
                .spouse(spouse())
                .depreciableClasses(
                        List.of(depreciableClass("class-8", "8", "33500").build()))
                .properties(List.of(
                        depreciableProperty("rental-equipment-to-sam", "class-8", "20000", "22500")
                                .passesTo(PassesTo.SPOUSE)
                                .build(),
                        depreciableProperty("rental-equipment-to-estate", "class-8", "15000", "27500")
                                .build())));

        assertDispositions(response)
                .containsExactly(
                        disposition("rental-equipment-to-sam", "15075", "0", "15075"),
                        disposition("rental-equipment-to-estate", "15000", "0", "15000"));
        assertThat(only(response, "rental-equipment-to-sam").rolledOver()).isTrue();
        assertCapitalCosts(response)
                .containsExactly(
                        capitalCost("rental-equipment-to-sam", "22500", "7425"),
                        capitalCost("rental-equipment-to-estate", "27500", "12500"));
        assertClasses(response).containsExactly(ccaClass("class-8", "3425", "0", "3425"));
        assertThat(response.finalReturn().rentalIncome()).isEqualTo(money("-3425"));
        assertCapitalGains(response.finalReturn(), "0", "0");
        assertPassing(response)
                .containsExactly(
                        passing("rental-equipment-to-sam", "0", "20000"),
                        passing("rental-equipment-to-estate", "15000", "0"));
    }

    /**
     * No spouse, all to the estate. Two Class 1 rental buildings on one lot (cost $100,000, worth $250,000), each a
     * class of its own: the front (capital cost $200,000, worth $100,000, its class $150,000) and the back ($100,000,
     * worth $60,000, its class $90,000). s. 13(21.1)(a) reads the land's value and cost amount as they stand for each,
     * so the order moves neither: the front (i) $250,000, (ii) $150,000, proceeds $150,000; the back (i) $210,000, (ii)
     * $90,000, proceeds $90,000. The land: $250,000 − $50,000 − $30,000 = $170,000, a $70,000 gain. The classes: $0
     * left each; no gain on either building. Their capital costs $200,000 and $100,000, $50,000 and $10,000 deemed
     * allowed (s. 70(5)(d)(i)); the land at $170,000 (s. 70(5)(d)(ii)). Line 19700 $70,000, line 12700 $35,000, line
     * 12600 $0.
     */
    @Test
    void twoBuildingsOnOneLotEachReadTheLandAsItStands() {
        var response = calculate(death("2026-06-30")
                .depreciableClasses(List.of(
                        depreciableClass("front-building", "1", "150000").build(),
                        depreciableClass("back-building", "1", "90000").build()))
                .properties(List.of(
                        depreciableProperty("front", "front-building", "100000", "200000")
                                .building(true)
                                .subjacentLandId("lot")
                                .build(),
                        depreciableProperty("back", "back-building", "60000", "100000")
                                .building(true)
                                .subjacentLandId("lot")
                                .build(),
                        capitalProperty("lot", "250000", "100000").build())));

        assertThat(response.properties())
                .extracting(Disposition::propertyId, Disposition::deemedProceeds, Disposition::capitalGain)
                .containsExactly(
                        tuple("front", money("150000"), money("0")),
                        tuple("back", money("90000"), money("0")),
                        tuple("lot", money("170000"), money("70000")));
        assertThat(only(response, "lot").recipientCost()).isEqualTo(money("170000"));
        assertCapitalCosts(response)
                .containsExactly(capitalCost("front", "200000", "50000"), capitalCost("back", "100000", "10000"));
        assertClasses(response)
                .containsExactly(ccaClass("front-building", "0", "0", "0"), ccaClass("back-building", "0", "0", "0"));
        assertCapitalGains(response.finalReturn(), "70000", "35000");
        assertThat(response.finalReturn().rentalIncome()).isEqualTo(money("0"));
    }

    /**
     * No spouse, all to the estate. Half, in common with Sam, of a Class 1 rental building (the whole: capital cost
     * $400,000, worth $200,000) and of its land (cost $200,000, worth $500,000); Alex's own class $150,000. His interest:
     * the building's capital cost $200,000, so a class of its own (Reg. 1100(14)(a), 1101(1ac)), value $100,000; the
     * land's cost $100,000, value $250,000. s. 13(21.1)(a): (i) $100,000 + $250,000 − $100,000 = $250,000, (ii)
     * $150,000: proceeds $150,000; the land's $200,000, a $100,000 gain. The class: $0 left. The estate's cost of his
     * half of the building its $100,000 value, its capital cost $200,000, $50,000 deemed allowed (s. 70(5)(b), (d)(i));
     * of the land $200,000 (s. 70(5)(d)(ii)). Line 19700 $100,000, line 12700 $50,000, line 12600 $0.
     */
    @Test
    void aHalfInterestInABuildingAndItsLand() {
        var response = calculate(death("2026-06-30")
                .depreciableClasses(List.of(
                        depreciableClass("rental-building", "1", "150000").build()))
                .properties(List.of(
                        depreciableProperty("rental-building", "rental-building", "200000", "400000")
                                .building(true)
                                .deceasedShare(Rate.of("0.5"))
                                .subjacentLandId("rental-land")
                                .build(),
                        capitalProperty("rental-land", "500000", "200000")
                                .deceasedShare(Rate.of("0.5"))
                                .build())));

        assertDispositions(response)
                .containsExactly(
                        disposition("rental-building", "150000", "0", "100000"),
                        disposition("rental-land", "200000", "100000", "200000"));
        assertCapitalCosts(response).containsExactly(capitalCost("rental-building", "200000", "50000"));
        assertClasses(response).containsExactly(ccaClass("rental-building", "0", "0", "0"));
        assertCapitalGains(response.finalReturn(), "100000", "50000");
        assertThat(response.finalReturn().rentalIncome()).isEqualTo(money("0"));
    }

    // Registered plans

    /**
     * T4040's Example 2 (Martin and Élaine) at the value at death: an unmatured RRSP worth $185,000 naming Sam, the
     * spouse, who has it transferred to Sam's own RRSP. s. 146(8.8): $185,000 deemed received (T4RSP box 34); paid to
     * the spouse, a refund of premiums (s. 146(1), box 18), deducted from it (s. 146(8.9)): Alex's line 12900 $0. Sam's
     * line 12900 $185,000 (s. 146(8)), and line 20800 $185,000 (s. 60(l)(i), (v)(A)). $185,000 to Sam.
     */
    @Test
    void anRrspToTheSpouseTransferredToTheirOwn() {
        var response = calculate(death("2026-06-15")
                .spouse(spouse())
                .properties(List.of(property("alex-rrsp", PropertyAtDeathCalculator.Type.RRSP, "185000")
                        .passesTo(PassesTo.SPOUSE)
                        .spouseTransfersTo(SpouseTransfer.RRSP)
                        .build())));

        assertPlans(response).containsExactly(rrsp("alex-rrsp", "185000", "185000"));
        assertThat(response.finalReturn().rrspIncome()).isEqualTo(money("0"));
        assertThat(response.spouse().rrspIncome()).isEqualTo(money("185000"));
        assertThat(response.spouse().rrspDeduction()).isEqualTo(money("185000"));
        assertPassing(response).containsExactly(passing("alex-rrsp", "0", "185000"));
    }

    /**
     * An unmatured RRSP worth $100,000 to Sam, born April 1, 1954, 72 at the end of 2026, so past the RRSP's age limit
     * (s. 146(2)(b.4)): Sam transfers it to a RRIF. $100,000 deemed received (s. 146(8.8)), a refund of premiums
     * deducted (s. 146(1), (8.9)): Alex's line 12900 $0. Sam's line 12900 $100,000 (s. 146(8)), deducted on line 23200
     * (s. 60(l)(ii.1), (v)(B)), line 20800 $0.
     */
    @Test
    void aSpouseOverTheAgeLimitTransfersToARrif() {
        var response = calculate(death("2026-06-15")
                .spouse(Spouse.builder().birthDate(day("1954-04-01")).build())
                .properties(List.of(property("alex-rrsp", PropertyAtDeathCalculator.Type.RRSP, "100000")
                        .passesTo(PassesTo.SPOUSE)
                        .spouseTransfersTo(SpouseTransfer.RRIF)
                        .build())));

        assertPlans(response).containsExactly(rrsp("alex-rrsp", "100000", "100000"));
        assertThat(response.finalReturn().rrspIncome()).isEqualTo(money("0"));
        assertThat(response.spouse().rrspIncome()).isEqualTo(money("100000"));
        assertThat(response.spouse().otherDeductions()).isEqualTo(money("100000"));
        assertThat(response.spouse().rrspDeduction()).isEqualTo(money("0"));
    }

    /**
     * The last annuitant of a RRIF worth $250,000 naming Sam, the spouse, as beneficiary; its 2026 minimum amount
     * $12,000, $5,000 received before the death; Sam transfers it to Sam's own RRIF. s. 146.3(6): $250,000 deemed
     * received (T4RIF box 18); paid to the spouse, a designated benefit (s. 146.3(1)), $250,000 × [1 − 0] off (s.
     * 146.3(6.2)): Alex's line 13000 $0. Sam's line 11500 $250,000 (s. 146.3(5); T4040 Chart 7). The eligible amount (s.
     * 146.3(6.11)): $250,000 × [1 − ($12,000 − $5,000) / $250,000] = $243,000 (box 24), Sam's line 23200 (s. 60(l)(iii),
     * (v)(B.2)). $250,000 to Sam.
     */
    @Test
    void aRrifsDesignatedBenefitToTheSpouseLessTheUnpaidMinimum() {
        var response = calculate(death("2026-06-15")
                .spouse(spouse())
                .properties(List.of(property("alex-rrif", PropertyAtDeathCalculator.Type.RRIF, "250000")
                        .passesTo(PassesTo.SPOUSE)
                        .spouseTransfersTo(SpouseTransfer.RRIF)
                        .minimumAmount(money("12000"))
                        .receivedInTheYear(money("5000"))
                        .build())));

        assertPlans(response).containsExactly(rrif("alex-rrif", "250000", "250000", "243000"));
        assertThat(response.finalReturn().otherIncome()).isEqualTo(money("0"));
        assertThat(response.spouse().pensionIncome()).isEqualTo(money("250000"));
        assertThat(response.spouse().otherDeductions()).isEqualTo(money("243000"));
        assertPassing(response).containsExactly(passing("alex-rrif", "0", "250000"));
    }

    /**
     * A RRIF worth $400,000 whose contract names Sam, the spouse, to carry on as its annuitant. s. 146.3(6) deems an
     * amount received only where the last annuitant dies; Alex isn't the last, so nothing (T4RIF box 18 $0, line 13000
     * $0; T4040 Chart 7). No designated benefit: Sam reports nothing at the death; the fund goes on as Sam's, nothing to
     * the estate.
     */
    @Test
    void aRrifsSuccessorAnnuitantTakesItOnWithNothingReceived() {
        var response = calculate(death("2026-06-15")
                .spouse(spouse())
                .properties(List.of(property("alex-rrif", PropertyAtDeathCalculator.Type.RRIF, "400000")
                        .passesTo(PassesTo.SUCCESSOR)
                        .build())));

        assertPlans(response).containsExactly(rrif("alex-rrif", "0", "0", "0"));
        assertThat(response.finalReturn()).isEqualTo(Income.NONE);
        assertThat(response.spouse()).isEqualTo(Income.NONE);
        assertThat(only(response, "alex-rrif").rolledOver()).isTrue();
        assertPassing(response).containsExactly(passing("alex-rrif", "0", "400000"));
    }

    /**
     * A TFSA worth $95,000 naming Sam, the spouse, its successor, and a second worth $20,000 to the estate. Sam, the
     * survivor, acquires all Alex's rights as holder (s. 146.2(1) "holder" (b)): it goes on as Sam's. No provision puts
     * a TFSA's value in the holder's income at death (s. 146.2(6)); the second stays exempt through the exempt period
     * (s. 146.2(9)). Every line $0; $95,000 to Sam, rolled over, $20,000 to the estate.
     */
    @Test
    void aTfsaToItsSuccessorHolderAndOneToTheEstate() {
        var response = calculate(death("2026-06-15")
                .spouse(spouse())
                .properties(List.of(
                        property("alex-tfsa", PropertyAtDeathCalculator.Type.TFSA, "95000")
                                .passesTo(PassesTo.SUCCESSOR)
                                .build(),
                        property("alex-second-tfsa", PropertyAtDeathCalculator.Type.TFSA, "20000")
                                .build())));

        assertThat(response.finalReturn()).isEqualTo(Income.NONE);
        assertThat(response.spouse()).isEqualTo(Income.NONE);
        assertThat(response.properties())
                .extracting(Disposition::propertyId, Disposition::rolledOver)
                .containsExactly(tuple("alex-tfsa", true), tuple("alex-second-tfsa", false));
        assertPassing(response)
                .containsExactly(passing("alex-tfsa", "0", "95000"), passing("alex-second-tfsa", "20000", "0"));
    }

    /**
     * An RRSP worth $100,000, a RRIF worth $50,000 (its minimum $3,000, $1,000 received) and a TFSA worth $20,000, each
     * to a trust for Sam created by Alex's will. The RRSP: $100,000 deemed received (s. 146(8.8)); the trust was no
     * one's spouse (s. 146(1) "refund of premiums" (a), 104(2)), so no refund of premiums, no s. 146(8.9) deduction:
     * Alex's line 12900 $100,000. The RRIF: $50,000 deemed received (s. 146.3(6)); no designated benefit (s. 146.3(1)),
     * so no s. 146.3(6.2) deduction and no eligible amount (s. 146.3(6.11)): line 13000 $50,000. The TFSA: the trust is
     * no survivor (s. 146.2(1)), nothing rolled over, nothing on the return. Schedule 3 nil; Sam's lines nil; $170,000
     * to the trust.
     */
    @Test
    void plansLeftToASpouseTrustAreTheDeceasedsIncome() {
        var response = calculate(death("2026-06-15")
                .spouse(spouse())
                .properties(List.of(
                        property("alex-rrsp", PropertyAtDeathCalculator.Type.RRSP, "100000")
                                .passesTo(PassesTo.SPOUSE_TRUST)
                                .build(),
                        property("alex-rrif", PropertyAtDeathCalculator.Type.RRIF, "50000")
                                .passesTo(PassesTo.SPOUSE_TRUST)
                                .minimumAmount(money("3000"))
                                .receivedInTheYear(money("1000"))
                                .build(),
                        property("alex-tfsa", PropertyAtDeathCalculator.Type.TFSA, "20000")
                                .passesTo(PassesTo.SPOUSE_TRUST)
                                .build())));

        assertPlans(response).containsExactly(rrsp("alex-rrsp", "100000", "0"), rrif("alex-rrif", "50000", "0", "0"));
        assertThat(only(response, "alex-tfsa").rolledOver()).isFalse();
        assertThat(response.finalReturn().rrspIncome()).isEqualTo(money("100000"));
        assertThat(response.finalReturn().otherIncome()).isEqualTo(money("50000"));
        assertCapitalGains(response.finalReturn(), "0", "0");
        assertThat(response.spouse()).isEqualTo(Income.NONE);
        assertPassing(response)
                .containsExactly(
                        passing("alex-rrsp", "0", "100000"),
                        passing("alex-rrif", "0", "50000"),
                        passing("alex-tfsa", "0", "20000"));
    }

    /**
     * No spouse. An RRSP ($80,000) and a RRIF ($120,000; minimum $5,000, $1,000 received) to Robin, 35, infirm, whose
     * 2025 net income was $20,000: over the basic personal amount, $16,129, but not $16,129 + the disability amount
     * $10,138 = $26,267, so dependent (s. 146(1.1)). The RRSP: $80,000 deemed received, a refund of premiums (s. 146(1)
     * (b)) deducted (s. 146(8.9)): Alex's line 12900 $0; Robin's line 12900 $80,000 and 20800 $80,000 (s. 60(l)(i),
     * (v)(A); 35 within s. 146(2)(b.4)). The RRIF: $120,000 deemed received, a designated benefit (s. 146.3(1) (b))
     * deducted (s. 146.3(6.2)): line 13000 $0; the eligible amount $120,000 × [1 − ($5,000 − $1,000) / $120,000] =
     * $116,000 (s. 146.3(6.11)); Robin's line 13000 $120,000, line 23200 $116,000 (s. 60(l)(iii), (v)(B.2)).
     */
    @Test
    void anInfirmChildsRefundOfPremiumsAndDesignatedBenefit() {
        var response = calculate(death("2026-06-15")
                .childrenOrGrandchildren(List.of(ChildOrGrandchild.builder()
                        .id("robin")
                        .birthDate(day("1991-08-20"))
                        .infirm(true)
                        .previousYearIncome(money("20000"))
                        .build()))
                .properties(List.of(
                        property("alex-rrsp", PropertyAtDeathCalculator.Type.RRSP, "80000")
                                .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                .childOrGrandchildId("robin")
                                .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.RRSP)
                                .build(),
                        property("alex-rrif", PropertyAtDeathCalculator.Type.RRIF, "120000")
                                .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                .childOrGrandchildId("robin")
                                .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.RRIF)
                                .minimumAmount(money("5000"))
                                .receivedInTheYear(money("1000"))
                                .build())));

        assertPlans(response)
                .containsExactly(rrsp("alex-rrsp", "80000", "80000"), rrif("alex-rrif", "120000", "120000", "116000"));
        assertThat(response.finalReturn().rrspIncome()).isEqualTo(money("0"));
        assertThat(response.finalReturn().otherIncome()).isEqualTo(money("0"));
        var robin = response.childrenOrGrandchildren().get("robin");
        assertThat(robin.rrspIncome()).isEqualTo(money("80000"));
        assertThat(robin.rrspDeduction()).isEqualTo(money("80000"));
        assertThat(robin.otherIncome()).isEqualTo(money("120000"));
        assertThat(robin.otherDeductions()).isEqualTo(money("116000"));
    }

    /**
     * No spouse. An RRSP ($50,000) and a RRIF ($100,000; minimum $6,000, $2,000 received) to Sam, a child of 14 (born
     * March 10, 2012) with no 2025 income, so dependent (s. 146(1.1), $16,129), both used for a term-to-18 annuity. The
     * RRSP: $50,000 deemed received, a refund of premiums deducted: Alex's line 12900 $0, Sam's $50,000. The RRIF:
     * $100,000 deemed received, a designated benefit deducted: line 13000 $0, Sam's $100,000; not infirm, so no eligible
     * amount (s. 146.3(6.11)). s. 60(l)(v)(B.1): $150,000 less what the designated benefit exceeds the notional eligible
     * amount, $100,000 × [1 − $4,000 / $100,000] = $96,000, by: $146,000 on Sam's line 23200.
     */
    @Test
    void aMinorChildsTermTo18Annuity() {
        var response = calculate(death("2026-06-15")
                .childrenOrGrandchildren(List.of(ChildOrGrandchild.builder()
                        .id("sam")
                        .birthDate(day("2012-03-10"))
                        .build()))
                .properties(List.of(
                        property("alex-rrsp", PropertyAtDeathCalculator.Type.RRSP, "50000")
                                .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                .childOrGrandchildId("sam")
                                .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                .build(),
                        property("alex-rrif", PropertyAtDeathCalculator.Type.RRIF, "100000")
                                .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                .childOrGrandchildId("sam")
                                .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                .minimumAmount(money("6000"))
                                .receivedInTheYear(money("2000"))
                                .build())));

        assertPlans(response)
                .containsExactly(rrsp("alex-rrsp", "50000", "50000"), rrif("alex-rrif", "100000", "100000", "0"));
        assertThat(response.finalReturn().rrspIncome()).isEqualTo(money("0"));
        assertThat(response.finalReturn().otherIncome()).isEqualTo(money("0"));
        var sam = response.childrenOrGrandchildren().get("sam");
        assertThat(sam.rrspIncome()).isEqualTo(money("50000"));
        assertThat(sam.otherIncome()).isEqualTo(money("100000"));
        assertThat(sam.otherDeductions()).isEqualTo(money("146000"));
    }

    /**
     * No spouse. An RRSP ($75,000) and a RRIF ($40,000) to Taylor, 28, not infirm, whose 2025 net income, $25,000, was
     * over $16,129, dependency not established: not dependent (s. 146(1.1)). No refund of premiums, no designated
     * benefit, no deduction (s. 146(8.9), 146.3(6.2)): Alex's line 12900 $75,000, line 13000 $40,000; $115,000 to
     * Taylor with nothing on Taylor's return.
     */
    @Test
    void anAdultChildNotDependentLeavesThePlansOnTheFinalReturn() {
        var response = calculate(death("2026-06-15")
                .childrenOrGrandchildren(List.of(ChildOrGrandchild.builder()
                        .id("taylor")
                        .age(28)
                        .previousYearIncome(money("25000"))
                        .build()))
                .properties(List.of(
                        property("alex-rrsp", PropertyAtDeathCalculator.Type.RRSP, "75000")
                                .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                .childOrGrandchildId("taylor")
                                .build(),
                        property("alex-rrif", PropertyAtDeathCalculator.Type.RRIF, "40000")
                                .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                .childOrGrandchildId("taylor")
                                .build())));

        assertPlans(response).containsExactly(rrsp("alex-rrsp", "75000", "0"), rrif("alex-rrif", "40000", "0", "0"));
        assertThat(response.finalReturn().rrspIncome()).isEqualTo(money("75000"));
        assertThat(response.finalReturn().otherIncome()).isEqualTo(money("40000"));
        var taylor = response.childrenOrGrandchildren().get("taylor");
        assertThat(List.of(taylor.rrspIncome(), taylor.otherIncome(), taylor.rrspDeduction(), taylor.otherDeductions()))
                .containsOnly(money("0"));
        assertThat(response.properties())
                .extracting(Disposition::toChildOrGrandchild)
                .containsExactly(money("75000"), money("40000"));
    }
}
