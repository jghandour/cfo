package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.calculate;
import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The personal tax calculator at whole cases outside its reference model's scope (docs/testing.md, Scenarios: {@code
 * PersonalTaxComparisonTest} is the other test of every T1, ON428, T1A, T691, T1206, T2209, T2036, T778 and T2125 line
 * within its draws): Ontario's overlapping brackets under high projected inflation (beyond the model's 4% draw), the
 * pension-splitting search's tie-breaking near last year's split ({@code splitPensionDeductionLastYear}), and T1A
 * carry-back trimming with {@code LOSS_CARRYBACK_PAST_THE_LOSS} warnings when {@code precedingYears} is omitted.
 */
class PersonalTaxWorkedExamplesTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");

    private static OntarioTaxAmounts ontario(PersonalTax tax) {
        return (OntarioTaxAmounts) tax.provincial();
    }

    /**
     * Ontario's overlapping brackets in a projected year (2030 at 10% inflation, $155,000 of other income): the indexed
     * 9.15% / 11.16% bracket crosses the unindexed $150,000 bracket (Taxation Act, 2007 s. 23(1) para. 1.1; surtax s.
     * 16(1)). Originally worked by hand on 2026's tables and re-recorded after 2027's published tables were stored; the
     * figures asserted here are regression figures from that re-record (not re-worked by hand).
     */
    @Test
    void ontarioOverlappingBracketsInProjectedYear() {
        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2030))
                .inflationRate(Rate.of("0.1"))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .age(40)
                        .otherIncome(money("155000"))
                        .build()))
                .build());

        var alex = tax(response, ALEX);
        var on = ontario(alex);
        assertThat(on.taxOnTaxableIncome()).isEqualTo(money("11401.18"));
        assertThat(on.surtax()).isEqualTo(money("661.25"));
        assertThat(on.tax()).isEqualTo(money("11171.05"));
        assertThat(on.healthPremium()).isEqualTo(money("750"));
        assertThat(on.total()).isEqualTo(money("11921.05"));
        assertThat(alex.federalTax()).isEqualTo(money("23435.03"));
        assertThat(alex.totalTax()).isEqualTo(money("35356.08"));
    }

    /**
     * ON428 Part A column selection inside the bracket overlap (2030 at 10% inflation, $151,000.50 of other income,
     * between unindexed $150,000 and the indexed 11.16% start): uses the "more than $150,000" column (9.15% + 12.16% =
     * 21.31%) rather than the 9.15% column (docs/model/personal-tax.md, Readings). Originally worked by hand on 2026's
     * tables and re-recorded after 2027's published tables were stored; the figures asserted here are regression
     * figures from that re-record (not re-worked by hand).
     */
    @Test
    void ontarioOverlappingBracketsColumnInOverlap() {
        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2030))
                .inflationRate(Rate.of("0.1"))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .age(40)
                        .otherIncome(money("151000.5"))
                        .build()))
                .build());

        var alex = tax(response, ALEX);
        var on = ontario(alex);
        assertThat(on.taxOnTaxableIncome()).isEqualTo(money("10914.84"));
        assertThat(on.surtax()).isEqualTo(money("423.29"));
        assertThat(on.tax()).isEqualTo(money("10446.75"));
        assertThat(on.healthPremium()).isEqualTo(money("750"));
        assertThat(on.total()).isEqualTo(money("11196.75"));
        assertThat(alex.federalTax()).isEqualTo(money("22615.13"));
        assertThat(alex.totalTax()).isEqualTo(money("33811.88"));
    }

    /**
     * Pension splitting ({@code LEAST_TAX}) keeps last year's split when it ties within {@code NEAR_THE_LEAST} ($0.05):
     * Alex and Sam, both 70, each with $52,000 of RRIF income in 2026; Alex split $4,000.10 last year ({@code
     * splitPensionDeductionLastYear}). At $4,000.10 (Alex net income $47,999.90, health premium $450), combined tax is
     * $4,693.58 + $6,682.69 = $11,376.27, tying the least at $4,000.00, so $4,000.10 is elected on Alex's line 21000
     * and Sam's line 11600.
     */
    @Test
    void pensionSplittingKeepsLastYearsSplitWithinTie() {
        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.LEAST_TAX)
                        .build())
                .people(List.of(
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(ALEX)
                                .age(70)
                                .rrifPayments(money("52000"))
                                .splitPensionDeductionLastYear(money("4000.1"))
                                .build(),
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(SAM)
                                .age(70)
                                .rrifPayments(money("52000"))
                                .build()))
                .build());

        var alex = tax(response, ALEX);
        var sam = tax(response, SAM);
        assertThat(alex.splitPensionDeduction()).isEqualTo(money("4000.1"));
        assertThat(sam.electedSplitPensionAmount()).isEqualTo(money("4000.1"));
        assertThat(alex.totalTax()).isEqualTo(money("4693.58"));
        assertThat(sam.totalTax()).isEqualTo(money("6682.69"));
    }

    /**
     * Pension splitting ({@code LEAST_TAX}) picks the split nearest last year's within {@code NEAR_THE_LEAST} ($0.05)
     * in last year's direction when last year's split itself is past the tie: Alex and Sam, both 70, each with $52,000
     * of RRIF income in 2026; Alex split $4,010.00 last year (~$0.41 over the least). The nearest split within $0.05 of
     * the search's least is $4,001.75 (Alex $4,693.22, Sam $6,683.12, combined $11,376.34).
     */
    @Test
    void pensionSplittingKeepsNearestWithinTieInLastYearsDirection() {
        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.LEAST_TAX)
                        .build())
                .people(List.of(
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(ALEX)
                                .age(70)
                                .rrifPayments(money("52000"))
                                .splitPensionDeductionLastYear(money("4010"))
                                .build(),
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(SAM)
                                .age(70)
                                .rrifPayments(money("52000"))
                                .build()))
                .build());

        var alex = tax(response, ALEX);
        var sam = tax(response, SAM);
        assertThat(alex.splitPensionDeduction()).isEqualTo(money("4001.75"));
        assertThat(sam.electedSplitPensionAmount()).isEqualTo(money("4001.75"));
        assertThat(alex.totalTax()).isEqualTo(money("4693.22"));
        assertThat(sam.totalTax()).isEqualTo(money("6683.12"));
    }

    /**
     * Form T1A carry-back without {@code precedingYears} trims lines past the year's loss in order (first previous year
     * first) and emits {@code LOSS_CARRYBACK_PAST_THE_LOSS} (ITA s. 111(8), Form T1A Parts 2 and 5).
     *
     * <ul>
     *   <li>Alex: $5,000 interest, $2,000 rent, $8,000 carrying charges, $1,000 RRSP deduction, −$6,000 share loss:
     *       non-capital loss L = $3,000 − $1,000 = $2,000; net capital loss R = $6,000 × 1/2 = $3,000.
     *   <li>T1A asks $1,500 non-capital to year −1 (granted) and $1,000 to year −2 (trimmed to $500, warning for $500),
     *       plus $1,000 net capital to year −3 (granted).
     *   <li>Carried forward: no non-capital loss; net capital loss {2026: $2,000}.
     * </ul>
     */
    @Test
    void lossCarrybackWithoutPrecedingYearsTrimsInOrderAndWarns() {
        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .age(50)
                        .interestAndInvestmentIncome(money("5000"))
                        .rentalIncome(money("2000"))
                        .carryingCharges(money("8000"))
                        .rrspDeduction(money("1000"))
                        .sharesGainOrLoss(money("-6000"))
                        .lossCarryback(T1ALossCarryback.builder()
                                .nonCapitalLossToFirstYear(money("1500"))
                                .nonCapitalLossToSecondYear(money("1000"))
                                .netCapitalLossToThirdYear(money("1000"))
                                .build())
                        .build()))
                .build());

        var granted = getRequired(response.carriedForward().lossCarrybacks(), ALEX);
        assertThat(granted.nonCapitalLosses()).containsExactly(money("1500"), money("500"), Money.ZERO);
        assertThat(granted.netCapitalLosses()).containsExactly(Money.ZERO, Money.ZERO, money("1000"));
        assertThat(getRequired(response.carriedForward().nonCapitalLosses(), ALEX))
                .isEmpty();
        assertThat(response.carriedForward().netCapitalLosses())
                .isEqualTo(Map.of(ALEX, Map.of(Year.of(2026), money("2000"))));
        assertThat(response.warnings())
                .extracting(Warning::code, Warning::amount)
                .containsExactly(tuple("LOSS_CARRYBACK_PAST_THE_LOSS", money("500")));
    }

    /**
     * Final return with s. 164(6)(c) capital losses transferred and the entire year's net capital loss claimed on line
     * 25300 (ITA ss. 3(b), 111(1)(b), (2), (8), 164(6)(c), (f)): without {@code precedingYears}, a T1A line within O
     * ($10,000) is trimmed to nil because R = N − c = $30,000 − $30,000 = $0, emitting {@code
     * LOSS_CARRYBACK_PAST_THE_LOSS} for $10,000.
     *
     * <ul>
     *   <li>Alex dies 2026-06-15: $100,000 other income, −$80,000 shares (S = $40,000), +$60,000 bonds (G = $30,000),
     *       $40,000 transferred (T = $20,000); N = $30,000, O = $10,000, c = $30,000; taxable income $70,000.
     * </ul>
     */
    @Test
    void finalReturnCapitalLossesTransferredAllClaimedTrimsCarrybackToNil() {
        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .age(50)
                        .otherIncome(money("100000"))
                        .sharesGainOrLoss(money("-80000"))
                        .bondsGainOrLoss(money("60000"))
                        .capitalLossesTransferred(money("40000"))
                        .netCapitalLossForYearClaimed(money("30000"))
                        .lossCarryback(T1ALossCarryback.builder()
                                .netCapitalLossToFirstYear(money("10000"))
                                .build())
                        .dateOfDeath(day("2026-06-15"))
                        .build()))
                .build());

        var alex = tax(response, ALEX);
        assertThat(alex.netCapitalLossDeduction()).isEqualTo(money("30000"));
        assertThat(alex.taxableIncome()).isEqualTo(money("70000"));
        assertThat(response.carriedForward().lossCarrybacks()).isEmpty();
        assertThat(getRequired(response.carriedForward().netCapitalLosses(), ALEX))
                .isEmpty();
        assertThat(response.warnings())
                .extracting(Warning::code, Warning::amount)
                .containsExactly(tuple("LOSS_CARRYBACK_PAST_THE_LOSS", money("10000")));
    }

    /**
     * Final return with s. 164(6)(c) capital losses transferred creating a non-capital loss under s. 111(2) and s.
     * 111(8) E(b) (ITA ss. 3, 111(1)(b), (2), (8), 164(6)(c), (f)): without {@code precedingYears}, the T1A non-capital
     * line is capped at the non-capital loss without the election ($5,000), trimming $15,000 to $5,000 with {@code
     * LOSS_CARRYBACK_PAST_THE_LOSS} for $10,000.
     *
     * <ul>
     *   <li>Alex dies 2026-06-15: $5,000 other income, −$20,000 shares (S = $10,000), $20,000 transferred (T = $10,000),
     *       c = $20,000; N = $20,000, O = $10,000; L = $20,000 − $5,000 = $15,000; without election o = $10,000, L' =
     *       $5,000. Carried forward: {2026: $10,000}.
     * </ul>
     */
    @Test
    void finalReturnCapitalLossesTransferredCapsNonCapitalCarryback() {
        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .age(50)
                        .otherIncome(money("5000"))
                        .sharesGainOrLoss(money("-20000"))
                        .capitalLossesTransferred(money("20000"))
                        .netCapitalLossForYearClaimed(money("20000"))
                        .lossCarryback(T1ALossCarryback.builder()
                                .nonCapitalLossToFirstYear(money("15000"))
                                .build())
                        .dateOfDeath(day("2026-06-15"))
                        .build()))
                .build());

        var alex = tax(response, ALEX);
        assertThat(alex.netCapitalLossDeduction()).isEqualTo(money("20000"));
        assertThat(alex.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(getRequired(response.carriedForward().lossCarrybacks(), ALEX).nonCapitalLosses())
                .containsExactly(money("5000"), Money.ZERO, Money.ZERO);
        assertThat(response.carriedForward().nonCapitalLosses())
                .isEqualTo(Map.of(ALEX, Map.of(Year.of(2026), money("10000"))));
        assertThat(response.warnings())
                .extracting(Warning::code, Warning::amount)
                .containsExactly(tuple("LOSS_CARRYBACK_PAST_THE_LOSS", money("10000")));
    }

    /**
     * Final return with s. 164(6)(c) capital losses transferred where own loss O caps the net capital carry-back
     * (ITA ss. 3(b), 111(1)(b), (2), (8), 164(6)(c), (f)): without {@code precedingYears}, $25,000 asked (within R =
     * $25,000) is capped at min(R, O) = min($25,000, $10,000) = $10,000, emitting {@code LOSS_CARRYBACK_PAST_THE_LOSS}
     * for $15,000.
     *
     * <ul>
     *   <li>Alex dies 2026-06-15: $100,000 other income, −$80,000 shares (S = $40,000), +$60,000 bonds (G = $30,000),
     *       $40,000 transferred (T = $20,000), c = $5,000; N = $30,000, O = $10,000, R = $25,000; taxable income
     *       $95,000; carried forward {2026: $15,000}.
     * </ul>
     */
    @Test
    void finalReturnCapitalLossesTransferredOwnLossCapsCarryback() {
        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .age(50)
                        .otherIncome(money("100000"))
                        .sharesGainOrLoss(money("-80000"))
                        .bondsGainOrLoss(money("60000"))
                        .capitalLossesTransferred(money("40000"))
                        .netCapitalLossForYearClaimed(money("5000"))
                        .lossCarryback(T1ALossCarryback.builder()
                                .netCapitalLossToFirstYear(money("25000"))
                                .build())
                        .dateOfDeath(day("2026-06-15"))
                        .build()))
                .build());

        var alex = tax(response, ALEX);
        assertThat(alex.netCapitalLossDeduction()).isEqualTo(money("5000"));
        assertThat(alex.taxableIncome()).isEqualTo(money("95000"));
        assertThat(getRequired(response.carriedForward().lossCarrybacks(), ALEX).netCapitalLosses())
                .containsExactly(money("10000"), Money.ZERO, Money.ZERO);
        assertThat(response.carriedForward().netCapitalLosses())
                .isEqualTo(Map.of(ALEX, Map.of(Year.of(2026), money("15000"))));
        assertThat(response.warnings())
                .extracting(Warning::code, Warning::amount)
                .containsExactly(tuple("LOSS_CARRYBACK_PAST_THE_LOSS", money("15000")));
    }

    /**
     * Final return with s. 164(6)(d) terminal loss transferred (ITA ss. 3, 9(2), 20(16), 111(8), 164(6)(b), (d), (f)):
     * without {@code precedingYears}, the T1A non-capital line is capped at the non-capital loss without the election
     * ($5,000), trimming $30,000 to $5,000 with {@code LOSS_CARRYBACK_PAST_THE_LOSS} for $25,000.
     *
     * <ul>
     *   <li>Alex dies 2026-06-15: $15,000 pension, −$20,000 rental loss, $25,000 terminal loss transferred; E(a) =
     *       $45,000, F = $15,000, L = $30,000; without election L' = $20,000 − $15,000 = $5,000; carried forward
     *       {2026: $25,000}.
     * </ul>
     */
    @Test
    void finalReturnTerminalLossTransferredCapsNonCapitalCarryback() {
        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .age(50)
                        .pensionPlanIncome(money("15000"))
                        .rentalIncome(money("-20000"))
                        .terminalLossTransferred(money("25000"))
                        .lossCarryback(T1ALossCarryback.builder()
                                .nonCapitalLossToFirstYear(money("30000"))
                                .build())
                        .dateOfDeath(day("2026-06-15"))
                        .build()))
                .build());

        assertThat(getRequired(response.carriedForward().lossCarrybacks(), ALEX).nonCapitalLosses())
                .containsExactly(money("5000"), Money.ZERO, Money.ZERO);
        assertThat(response.carriedForward().nonCapitalLosses())
                .isEqualTo(Map.of(ALEX, Map.of(Year.of(2026), money("25000"))));
        assertThat(response.warnings())
                .extracting(Warning::code, Warning::amount)
                .containsExactly(tuple("LOSS_CARRYBACK_PAST_THE_LOSS", money("25000")));
    }
}
