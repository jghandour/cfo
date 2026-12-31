package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.calculate;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.estate;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.ontario;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.trust;

import com.jagsits.financial.common.id.RecipientId;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.EstateIncomeTax;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Allocation;
import com.jagsits.financial.personal.tax.BeneficiaryCode;
import com.jagsits.financial.personal.tax.EstateT3Slip;
import com.jagsits.financial.personal.tax.T3Policy;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/**
 * The T3 calculator at whole cases worked by hand from the law before the engine ran, each with its working, on what a
 * trust pays out: its deduction (ITA s. 104(6)(b)) and its beneficiaries' income (s. 104(13)(a)), the dividends and
 * gains it designates to them (s. 104(19), (21), (21.3)), the income and gains it designates to keep against its losses
 * (s. 104(13.1), (13.2), (13.3), 111(1.1)), their minimum tax (s. 127.52(1)(g), (i)), and what s. 75(2) makes a
 * contributor's (s. 104(22), (22.1)). Every trust is in Ontario in 2026.
 */
class EstateIncomeTaxAllocationsWorkedExamplesTest implements WithAssertions {

    private static final T3Policy MOST_THE_LOSSES_CAN_USE = T3Policy.builder()
            .amountsDesignated(T3Policy.AmountsDesignated.MOST_THE_LOSSES_CAN_USE)
            .build();

    /** Each slip's name, box 21 (capital gains) and box 26 (other income). */
    private ListAssert<Tuple> assertSlips(EstateIncomeTax response) {
        return assertThat(response.tax().slips().stream()
                .map(s -> tuple(s.name(), s.capitalGains(), s.otherIncome()))
                .toList());
    }

    private Tuple slip(String name, String capitalGains, String otherIncome) {
        return tuple(name, money(capitalGains), money(otherIncome));
    }

    /** T3 lines 28 (income designated), 29 (income allocations), 35, 34 and taxable income. */
    private void assertLines(
            EstateIncomeTax response,
            String designated,
            String allocations,
            String netCapitalLossDeduction,
            String nonCapitalLossDeduction,
            String taxableIncome) {
        var tax = response.tax();
        assertThat(tax.incomeDesignated()).isEqualTo(money(designated));
        assertThat(tax.incomeAllocations()).isEqualTo(money(allocations));
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(money(netCapitalLossDeduction));
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(money(nonCapitalLossDeduction));
        assertThat(tax.taxableIncome()).isEqualTo(money(taxableIncome));
    }

    /**
     * An inter vivos trust with no regular tax pays the minimum tax on {@code adjusted} (no exemption, s. 127.51 C):
     * 20.5% of it the federal tax, the additional taxes and the carryover (s. 127.5, 120.2(3)); Ontario's additional
     * tax 5.05% / 20.5% of it with 56% on it (s. 19.2(3.1), (6)).
     */
    private void assertMinimumTax(
            EstateIncomeTax response, String adjusted, String minimumAmount, String ontario, String total) {
        var tax = response.tax();
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(money(adjusted));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money(minimumAmount));
        assertThat(tax.federalTax()).isEqualTo(money(minimumAmount));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money(minimumAmount));
        assertThat(tax.minimumTax().carryoverForNextYear()).isEqualTo(money(minimumAmount));
        assertThat(ontario(response).additionalTax()).isEqualTo(money(ontario));
        assertThat(ontario(response).tax()).isEqualTo(money(ontario));
        assertThat(tax.totalTax()).isEqualTo(money(total));
    }

    // Designations against the trust's losses

    /**
     * A graduated rate estate (death June 30, 2025) with $30,000 of interest and a $20,000 gain all paid to Alex, $6,000
     * of net capital and $12,000 of non-capital losses, designating what the losses can use. Line 28 $18,000: s.
     * 104(13.2)'s $6,000 and s. 104(13.1)'s $12,000, the other $4,000 of the $10,000 taxable gain and $8,000 of the
     * interest; line 29 $22,000; taxable income nil, no losses left. The net taxable capital gains $10,000 − $6,000 =
     * $4,000 (s. 104(21.3)); s. 104(21) designates Alex's $6,000 before s. 104(13.2), held to $4,000 by (d), and (b)
     * takes the $6,000 off it: box 21 nil, box 26 $22,000. Adjusted taxable income $18,000 + ($20,000 − $10,000 −
     * $4,000) − $6,000 − half the $12,000 = $12,000 (s. 127.52(1)(g)(ii)(A), (i)); the minimum amount $2,460, all a
     * carryover (s. 120.2(3)), s. 127.5 lifted for the estate (s. 127.55).
     */
    @Test
    void theLossesKeepTheIncomeAndGainsTheyUse() {
        var response = calculate(estate(2026, "2025-06-30")
                .capitalGains(money("20000"))
                .investmentIncome(money("30000"))
                .netCapitalLosses(Map.of(day("2025-12-31"), money("6000")))
                .nonCapitalLosses(Map.of(day("2025-12-31"), money("12000")))
                .policy(MOST_THE_LOSSES_CAN_USE)
                .allocations(List.of(Allocation.builder()
                        .name("Alex")
                        .capitalGains(money("20000"))
                        .otherIncome(money("30000"))
                        .build())));

        assertLines(response, "18000", "22000", "6000", "12000", "0");
        assertThat(response.tax().totalTax()).isEqualTo(money("0"));
        assertSlips(response).containsExactly(slip("Alex", "0", "22000"));
        assertThat(response.tax().minimumTax().netAdjustedTaxableIncome()).isEqualTo(money("12000"));
        assertThat(response.tax().minimumTax().minimumAmount()).isEqualTo(money("2460"));
        assertThat(response.tax().minimumTax().additionalTaxes()).isEqualTo(money("2460"));
    }

    /**
     * $80,000 of interest, $30,000 of it paid to Alex, and $12,000 of non-capital losses: with $38,000 of taxable income
     * kept against them, nothing is designated.
     */
    @Test
    void nothingIsDesignatedWhereTheIncomeKeptTakesTheLosses() {
        var response = calculate(estate(2026, "2025-06-30")
                .investmentIncome(money("80000"))
                .nonCapitalLosses(Map.of(day("2025-12-31"), money("12000")))
                .policy(MOST_THE_LOSSES_CAN_USE)
                .allocations(List.of(Allocation.builder()
                        .name("Alex")
                        .otherIncome(money("30000"))
                        .build())));

        assertLines(response, "0", "30000", "0", "12000", "38000");
        assertSlips(response).containsExactly(slip("Alex", "0", "30000"));
    }

    /**
     * A $20,000 gain all paid to Sam and $10,000 of other income kept, with $20,000 of net capital losses, $10,000
     * claimed, and the estate designating what its losses can use. Taxable capital gains $10,000, total income $20,000;
     * net income $10,000. The claim is within the losses and the s. 3(b) amount (s. 111(1.1)(a)(i)): taxable income
     * nil. The designation can take nothing, s. 111(1.1)(a)(i) capping the year's deduction at the $10,000 of taxable
     * gains already claimed: line 35 stays $10,000 and $10,000 of losses carry forward. Net taxable capital gains
     * $10,000 − $10,000 = nil (s. 104(21.3)): box 21 nil, Sam's $10,000 taxable gain his other income (box 26).
     */
    @Test
    void aDesignationTakesNothingWhereTheClaimHasTheGains() {
        var response = calculate(estate(2026, "2025-06-30")
                .capitalGains(money("20000"))
                .otherIncome(money("10000"))
                .netCapitalLosses(Map.of(day("2025-12-31"), money("20000")))
                .netCapitalLossDeduction(money("10000"))
                .policy(MOST_THE_LOSSES_CAN_USE)
                .allocations(List.of(Allocation.builder()
                        .name("Sam")
                        .capitalGains(money("20000"))
                        .build())));

        assertThat(response.tax().netIncome()).isEqualTo(money("10000"));
        assertLines(response, "0", "10000", "10000", "0", "0");
        assertThat(response.tax().netCapitalLosses()).containsExactly(Map.entry(day("2025-12-31"), money("10000")));
        assertThat(response.tax().totalTax()).isEqualTo(money("0"));
        assertSlips(response).containsExactly(slip("Sam", "0", "10000"));
    }

    /**
     * A $20,000 gain all paid to Sam and $10,000 of other income kept, with $8,000 of net capital losses, all claimed
     * (line 35 as given). Net income $10,000; the claim within the losses and the year's $10,000 of taxable capital
     * gains (s. 111(1.1)(a)(i)): taxable income $2,000, no losses left. Federal 14% × $2,000 = $280.00, Ontario 5.05% =
     * $101.00: $381.00. Net taxable capital gains $10,000 − $8,000 = $2,000 (s. 104(21.3)): Sam's box 21 $4,000, the
     * $8,000 of the taxable gain not designated his other income (s. 104(13), box 26).
     */
    @Test
    void netCapitalLossesClaimedPastTheGainsKeptComeOffTheGainsDesignated() {
        var response = calculate(estate(2026, "2025-06-30")
                .capitalGains(money("20000"))
                .otherIncome(money("10000"))
                .netCapitalLosses(Map.of(day("2025-12-31"), money("8000")))
                .netCapitalLossDeduction(money("8000"))
                .allocations(List.of(Allocation.builder()
                        .name("Sam")
                        .capitalGains(money("20000"))
                        .build())));

        assertLines(response, "0", "10000", "8000", "0", "2000");
        assertThat(response.tax().federalTax()).isEqualTo(money("280"));
        assertThat(ontario(response).tax()).isEqualTo(money("101"));
        assertThat(response.tax().totalTax()).isEqualTo(money("381"));
        assertSlips(response).containsExactly(slip("Sam", "4000", "8000"));
    }

    /**
     * An inter vivos trust's own $1,000 gain, all paid to Sam; $100 of net capital losses, all claimed; $100 of taxable
     * gains designated under s. 104(13.2). Taxable capital gains $500, total income $500. s. 104(13.2)'s A/B × C is the
     * whole $100: line 28 $100, line 29 $400, net income $100; line 35 $100; taxable income nil (s. 104(13.3)). Net
     * taxable capital gains $500 − $100 = $400 (s. 104(21.3)); Sam's amount for s. 104(21) is the one before s.
     * 104(13.2), $500, held to $400 by (d); (13.2)(b) takes the $100 off it: $300, box 21 $600, box 26 the other $100.
     * Adjusted taxable income $100 + $500 − $400 − $100 = $100: the minimum amount $20.50; Ontario's $5.05 + $2.83 =
     * $7.88; total tax $28.38 (T4013's line 921, giving Sam the whole $400, isn't followed: the Act takes the $100 off
     * twice).
     */
    @Test
    void theGainsDesignatedBesideLossesAreLessTheLossesTwice() {
        var response = calculate(trust().trustCreated(day("2015-06-15"))
                .capitalGains(money("1000"))
                .netCapitalLosses(Map.of(day("2025-12-31"), money("100")))
                .netCapitalLossDeduction(money("100"))
                .amountsDesignated(EstateIncomeTaxRequest.AmountsDesignated.builder()
                        .taxableCapitalGains(money("100"))
                        .build())
                .allocations(List.of(Allocation.builder()
                        .name("Sam")
                        .capitalGains(money("1000"))
                        .build())));

        assertLines(response, "100", "400", "100", "0", "0");
        assertSlips(response).containsExactly(slip("Sam", "600", "100"));
        assertMinimumTax(response, "100", "20.50", "7.88", "28.38");
    }

    /**
     * An inter vivos trust's own $1,000 gain, all paid to Sam; $500 of net capital losses; the policy designating the
     * most the losses can use. Designating $500 would leave nil net taxable capital gains, so no s. 104(21) designation,
     * B nil, and s. 104(13.2) allows nothing: the most is $499.99. Line 28 $499.99, line 29 $0.01, line 35 $499.99,
     * taxable income nil; net capital losses left $0.01. Sam's s. 104(21) designation is held to $0.01 and (13.2)(b)
     * takes $499.99 off it, not below nil: box 21 nil, box 26 $0.01. Adjusted taxable income $499.99 + $500 − $0.01 −
     * $499.99 = $499.99: the minimum amount $102.50; Ontario's $25.25 + $14.14 = $39.39; total tax $141.89.
     */
    @Test
    void theLossesTakeEveryGainButACent() {
        var response = calculate(trust().trustCreated(day("2015-06-15"))
                .capitalGains(money("1000"))
                .netCapitalLosses(Map.of(day("2025-12-31"), money("500")))
                .policy(MOST_THE_LOSSES_CAN_USE)
                .allocations(List.of(Allocation.builder()
                        .name("Sam")
                        .capitalGains(money("1000"))
                        .build())));

        assertLines(response, "499.99", "0.01", "499.99", "0", "0");
        assertThat(response.tax().netCapitalLosses()).containsExactly(Map.entry(day("2025-12-31"), money("0.01")));
        assertSlips(response).containsExactly(slip("Sam", "0", "0.01"));
        assertMinimumTax(response, "499.99", "102.50", "39.39", "141.89");
    }

    /**
     * An inter vivos trust's own $1,000 gain and $600 of other income ($1,100 of income), $100 of net capital losses;
     * Sam paid $1,400 of gains and $500 of other income, $1,200 past the income: each cut at 11/12, $641.67 of taxable
     * gains and $458.33 of other income. s. 104(13.2) takes $100 (within B, the $500 the s. 104(21) designations can
     * take, and C): line 28 $100, line 29 $1,000, net income $100, line 35 $100, taxable income nil (the designation
     * stands, s. 104(13.3)). Sam's s. 104(21) designation, on his $641.67 before s. 104(13.2), held to $500 − $100 =
     * $400 by (d), less the $100 ((13.2)(b)): $300, box 21 $600; box 26 $458.33 + $241.67 = $700. Adjusted taxable
     * income $1,600 − $1,000 − $400 − $100 = $100: the minimum amount $20.50; Ontario's $7.88; total tax $28.38. At
     * $1,283.34 of capital gains payable the taxable gains are still $641.67, the payable gains' supremum.
     */
    @Test
    void theDesignationStandsWherePayoutsPastTheIncomeAreCut() {
        var response = calculate(trust().trustCreated(day("2015-06-15"))
                .capitalGains(money("1000"))
                .otherIncome(money("600"))
                .netCapitalLosses(Map.of(day("2025-12-31"), money("100")))
                .policy(MOST_THE_LOSSES_CAN_USE)
                .allocations(List.of(Allocation.builder()
                        .name("Sam")
                        .capitalGains(money("1400"))
                        .otherIncome(money("500"))
                        .build())));

        assertThat(response.tax().totalIncome()).isEqualTo(money("1100"));
        assertLines(response, "100", "1000", "100", "0", "0");
        assertSlips(response).containsExactly(slip("Sam", "600", "700"));
        assertThat(response.tax().slips().getFirst().incomePayable().capitalGains())
                .isEqualTo(money("1283.34"));
        assertThat(response.tax().slips().getFirst().incomePayable().otherIncome())
                .isEqualTo(money("458.33"));
        assertMinimumTax(response, "100", "20.50", "7.88", "28.38");
    }

    /**
     * An inter vivos trust's own $2,000 of gains and $1,000 of other income, all paid out: Alex $1,000 of gains and the
     * $1,000 of other income, Sam $1,000 of gains; $400 of non-capital and $60 of net capital losses, all claimed, $400
     * designated under s. 104(13.1) and $60 under s. 104(13.2). s. 104(13.1) A/B × $400, A the income "computed without
     * reference to this Act", a gain whole: Alex $2,000 and Sam $1,000 of $3,000, $266.67 and $133.33, off the gains
     * first. s. 104(21): Alex $500 − $266.67 = $233.33, Sam $500 − $133.33 = $366.67, $600 within the $940 of net
     * taxable capital gains. s. 104(13.2) split by them (A/B × C): Alex $23.33, Sam $36.67. Line 28 $460, line 29
     * $1,540, line 35 $60, line 34 $400, taxable income nil. Alex $210, box 21 $420, box 26 $1,000; Sam $330, box 21
     * $660. Adjusted taxable income $460 + $400 − $60 − $200 = $600: the minimum amount $123.00; Ontario's $30.30 +
     * $16.97 = $47.27; total tax $170.27.
     */
    @Test
    void theGainsKeptAreSplitByTheGainsDesignated() {
        var response = twoBeneficiaries(
                Allocation.builder().name("Alex").capitalGains(money("1000")).otherIncome(money("1000")),
                Allocation.builder().name("Sam").capitalGains(money("1000")));

        assertLines(response, "460", "1540", "60", "400", "0");
        assertSlips(response).containsExactly(slip("Alex", "420", "1000"), slip("Sam", "660", "0"));
        assertMinimumTax(response, "600", "123", "47.27", "170.27");
    }

    /**
     * The same trust and year, but its terms have a gain as capital, so each beneficiary's share of its income computed
     * without reference to the Act (s. 104(13.1) A) is given: Alex the $1,000 of other income, Sam none. s. 104(13.1):
     * all $400 Alex's, off his gains: $100. s. 104(21): Alex $100, Sam $500, $600 in all. s. 104(13.2): Alex $100 /
     * $600 × $60 = $10, Sam $50. Alex $90, box 21 $180, box 26 $1,000; Sam $450, box 21 $900. Every other figure the
     * same: line 28 $460, the minimum tax on $600, total tax $170.27.
     */
    @Test
    void theIncomeKeptIsSplitByTheTrustsOwnIncome() {
        var response = twoBeneficiaries(
                Allocation.builder()
                        .name("Alex")
                        .capitalGains(money("1000"))
                        .otherIncome(money("1000"))
                        .incomeOfTheTrust(money("1000")),
                Allocation.builder().name("Sam").capitalGains(money("1000")).incomeOfTheTrust(money("0")));

        assertLines(response, "460", "1540", "60", "400", "0");
        assertSlips(response).containsExactly(slip("Alex", "180", "1000"), slip("Sam", "900", "0"));
        assertMinimumTax(response, "600", "123", "47.27", "170.27");
    }

    private EstateIncomeTax twoBeneficiaries(Allocation.AllocationBuilder alex, Allocation.AllocationBuilder sam) {
        return calculate(trust().trustCreated(day("2015-06-15"))
                .capitalGains(money("2000"))
                .otherIncome(money("1000"))
                .netCapitalLosses(Map.of(day("2025-12-31"), money("60")))
                .netCapitalLossDeduction(money("60"))
                .nonCapitalLosses(Map.of(day("2025-12-31"), money("400")))
                .nonCapitalLossDeduction(money("400"))
                .amountsDesignated(EstateIncomeTaxRequest.AmountsDesignated.builder()
                        .income(money("400"))
                        .taxableCapitalGains(money("60"))
                        .build())
                .allocations(List.of(alex.build(), sam.build())));
    }

    // Payouts and their minimum tax

    /**
     * An inter vivos trust with $200,000 of gains, half paid to Alex and designated, $20,000 of foreign income with
     * $3,000 (15%) withheld and a $10,000 non-capital loss. Taxable capital gains $100,000; line 29 $50,000, box 21
     * $100,000. Total income $120,000, net income $70,000, taxable income $60,000. Federal 33% × $60,000 = $19,800; the
     * foreign tax credit the lesser of $3,000 and $5,657.14; Division E's tax $16,800. Adjusted taxable income $200,000
     * + $20,000 − $50,000 − $50,000 designated ((g)(ii)(A)) − $5,000 ((i)(i)) = $115,000; the minimum amount
     * $23,575.00; the special foreign tax credit (s. 127.54(2)) $3,000; federal tax $20,575.00; additional taxes $23,575
     * − $19,800 = $3,775.00. Ontario: $12,318.00; additional tax $929.94 + 56% $520.77 = $1,450.71; its foreign tax
     * credit nil (s. 21(3): D the special credit's $3,000); $13,768.71. Total $34,343.71.
     */
    @Test
    void gainsPaidOutAndDesignatedAreAddedBackForTheMinimumTax() {
        var response = calculate(trust().capitalGains(money("200000"))
                .foreignIncome(money("20000"))
                .foreignTaxPaid(money("3000"))
                .nonCapitalLosses(Map.of(day("2025-12-31"), money("10000")))
                .allocations(List.of(Allocation.builder()
                        .name("Alex")
                        .capitalGains(money("100000"))
                        .build())));

        var tax = response.tax();
        assertThat(tax.totalIncome()).isEqualTo(money("120000"));
        assertThat(tax.netIncome()).isEqualTo(money("70000"));
        assertLines(response, "0", "50000", "0", "10000", "60000");
        assertSlips(response).containsExactly(slip("Alex", "100000", "0"));
        assertThat(tax.federalTaxOnTaxableIncome()).isEqualTo(money("19800"));
        assertThat(tax.federalForeignTaxCredit()).isEqualTo(money("3000"));
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(money("115000"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("23575"));
        assertThat(tax.minimumTax().specialForeignTaxCredit()).isEqualTo(money("3000"));
        assertThat(tax.federalTax()).isEqualTo(money("20575"));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("3775"));
        assertThat(ontario(response).taxOnTaxableIncome()).isEqualTo(money("12318"));
        assertThat(ontario(response).additionalTax()).isEqualTo(money("1450.71"));
        assertThat(ontario(response).foreignTaxCredit()).isEqualTo(money("0"));
        assertThat(ontario(response).tax()).isEqualTo(money("13768.71"));
        assertThat(tax.totalTax()).isEqualTo(money("34343.71"));
    }

    /**
     * A family trust receives $90,000 of non-eligible dividends and pays $45,000 each to Alex and to HoldCo, which
     * closes before December 31, so s. 104(19) can't designate its part. Both deducted (s. 104(6)(b)): $90,000.
     * HoldCo's $45,000 stays the trust's dividend (s. 82(1)(b)): gross-up $6,750, net and taxable income $6,750.
     * Federal 33% × $6,750 = $2,227.50 less 9.0301% × $51,750 = $4,673.08: nil; Ontario $1,385.78 less 2.9863% ×
     * $51,750: nil. Alex's slip: box 23 $45,000, box 32 $51,750, box 39 $4,673.08. HoldCo's (a corporation): box 23
     * nil, box 26 $45,000, all dividends not designated, boxes 32 and 39 blank.
     */
    @Test
    void dividendsPaidToACorporationThatClosesAreNotDesignated() {
        var response = calculate(trust().nonEligibleDividends(money("90000"))
                .allocations(List.of(
                        Allocation.builder()
                                .name("Alex")
                                .recipientId(RecipientId.of("alex"))
                                .nonEligibleDividends(money("45000"))
                                .build(),
                        Allocation.builder()
                                .name("HoldCo")
                                .recipientId(RecipientId.of("holdco"))
                                .beneficiaryCode(BeneficiaryCode.CORPORATION)
                                .nonEligibleDividends(money("45000"))
                                .dividendsDesignated(false)
                                .build())));

        var tax = response.tax();
        assertThat(tax.incomeAllocations()).isEqualTo(money("90000"));
        assertThat(tax.dividendGrossUp()).isEqualTo(money("6750"));
        assertThat(tax.taxableIncome()).isEqualTo(money("6750"));
        assertThat(tax.federalDividendTaxCredit()).isEqualTo(money("4673.08"));
        assertThat(tax.totalTax()).isEqualTo(money("0"));
        assertThat(tax.slips())
                .extracting(
                        EstateT3Slip::name,
                        EstateT3Slip::nonEligibleDividends,
                        EstateT3Slip::taxableNonEligibleDividends,
                        EstateT3Slip::nonEligibleDividendTaxCredit,
                        EstateT3Slip::otherIncome,
                        EstateT3Slip::dividendsNotDesignated)
                .containsExactly(
                        tuple("Alex", money("45000"), money("51750"), money("4673.08"), money("0"), money("0")),
                        tuple("HoldCo", money("0"), money("0"), money("0"), money("45000"), money("45000")));
    }

    // A contributor's (s. 75(2))

    /**
     * An inter vivos trust keeps $1,000 of other income; $1,000 of foreign income from property Alex contributed, $150
     * withheld, is Alex's (s. 75(2)): none of the trust's income, foreign tax deduction or credit. Alex's slip: box 25
     * $1,000 less the $150 (s. 20(11), (12)), $850; box 34 nil (s. 104(22.1) deems tax paid only on what s. 104(22)
     * designates). Federal 33% × $1,000 = $330; Ontario 20.53% = $205.30; total $535.30; a quarter $133.83.
     */
    @Test
    void aContributorsForeignIncomeIsNetOfItsTaxOnTheirSlip() {
        var response = calculate(trust().trustCreated(day("2020-01-01"))
                .otherIncome(money("1000"))
                .allocations(List.of(Allocation.builder()
                        .name("Alex")
                        .recipientId(RecipientId.of("alex"))
                        .foreignIncome(money("1000"))
                        .foreignTaxPaid(money("150"))
                        .deemedIncomeOfThePerson(true)
                        .build())));

        var tax = response.tax();
        assertThat(tax.totalIncome()).isEqualTo(money("1000"));
        assertThat(tax.foreignInvestmentIncome()).isEqualTo(money("0"));
        assertThat(tax.foreignTaxDeduction()).isEqualTo(money("0"));
        assertThat(tax.taxableIncome()).isEqualTo(money("1000"));
        assertThat(tax.slips())
                .extracting(EstateT3Slip::name, EstateT3Slip::foreignIncome, EstateT3Slip::foreignTaxPaid)
                .containsExactly(tuple("Alex", money("850"), money("0")));
        assertThat(tax.federalTax()).isEqualTo(money("330"));
        assertThat(ontario(response).tax()).isEqualTo(money("205.30"));
        assertThat(tax.totalTax()).isEqualTo(money("535.30"));
        assertThat(response.instalments().instalments())
                .allSatisfy(i -> assertThat(i.currentYear()).isEqualTo(money("133.83")));
    }

    /**
     * An inter vivos trust reports $400 of net capital gains: $1,000 on property Alex contributed (s. 75(2)) and a $600
     * loss of its own; $1,000 of other income kept. s. 38 and s. 3(b) net its own alone: an allowable capital loss of
     * $300, a net capital loss of $300 for the year (s. 111(8)) under December 31, 2026. Alex's $500 taxable is
     * reported (total income $1,500) and allocated off whole (line 29 $500): net and taxable income $1,000; box 21
     * $1,000. Federal $330; the minimum amount $205, under it; Ontario $205.30; total $535.30.
     */
    @Test
    void aContributorsGainBesideTheTrustsOwnLoss() {
        var response = calculate(trust().trustCreated(day("2020-01-01"))
                .capitalGains(money("400"))
                .otherIncome(money("1000"))
                .allocations(List.of(Allocation.builder()
                        .name("Alex")
                        .capitalGains(money("1000"))
                        .deemedIncomeOfThePerson(true)
                        .build())));

        var tax = response.tax();
        assertThat(tax.taxableCapitalGains()).isEqualTo(money("500"));
        assertThat(tax.totalIncome()).isEqualTo(money("1500"));
        assertThat(tax.netCapitalLoss()).isEqualTo(money("300"));
        assertThat(tax.netCapitalLosses()).containsExactly(Map.entry(day("2026-12-31"), money("300")));
        assertLines(response, "0", "500", "0", "0", "1000");
        assertSlips(response).containsExactly(slip("Alex", "1000", "0"));
        assertThat(tax.federalTax()).isEqualTo(money("330"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("205"));
        assertThat(ontario(response).tax()).isEqualTo(money("205.30"));
        assertThat(tax.totalTax()).isEqualTo(money("535.30"));
    }

    /**
     * $1,500 of capital gains reported, $1,000 on property Alex contributed (s. 75(2)) and $500 the trust's own, all
     * paid to Sam; $1,000 of other income kept; $400 of net capital losses, $200 claimed. Line 01 $250 + $500 = $750,
     * total income $1,750; Alex's $500 and Sam's $250 off it, line 29 $750, net income $1,000; the claim within the
     * trust's own $250 (s. 111(1.1)(a)(i)): taxable income $800, $200 of losses carried forward. Net taxable capital
     * gains $250 − $200 = $50, the trust's own: Sam's box 21 $100, box 26 $200; Alex's box 21 $1,000. Federal 33% × $800
     * = $264; adjusted taxable income $1,000, the minimum amount $205, under it; Ontario $164.24; total $428.24.
     */
    @Test
    void aContributorsGainBesideTheGainsDesignatedToOthers() {
        var response = calculate(trust().trustCreated(day("2020-01-01"))
                .capitalGains(money("1500"))
                .otherIncome(money("1000"))
                .netCapitalLosses(Map.of(day("2025-12-31"), money("400")))
                .netCapitalLossDeduction(money("200"))
                .allocations(List.of(
                        Allocation.builder()
                                .name("Alex")
                                .capitalGains(money("1000"))
                                .deemedIncomeOfThePerson(true)
                                .build(),
                        Allocation.builder()
                                .name("Sam")
                                .capitalGains(money("500"))
                                .build())));

        var tax = response.tax();
        assertThat(tax.taxableCapitalGains()).isEqualTo(money("750"));
        assertThat(tax.totalIncome()).isEqualTo(money("1750"));
        assertThat(tax.netIncome()).isEqualTo(money("1000"));
        assertLines(response, "0", "750", "200", "0", "800");
        assertThat(tax.netCapitalLosses()).containsExactly(Map.entry(day("2025-12-31"), money("200")));
        assertSlips(response).containsExactly(slip("Alex", "1000", "0"), slip("Sam", "100", "200"));
        assertThat(tax.federalTax()).isEqualTo(money("264"));
        assertThat(tax.minimumTax().netAdjustedTaxableIncome()).isEqualTo(money("1000"));
        assertThat(tax.minimumTax().minimumAmount()).isEqualTo(money("205"));
        assertThat(ontario(response).tax()).isEqualTo(money("164.24"));
        assertThat(tax.totalTax()).isEqualTo(money("428.24"));
    }
}
