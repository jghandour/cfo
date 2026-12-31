package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The T3's elections given, each worked by hand from its provision before the engine ran: the return files what's
 * given, cut to what the return allows, or refuses it past what the law lets the trust claim.
 */
class T3ElectionsGivenTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private static final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    private GraduatedRateEstateTax tax(EstateIncome income) {
        return engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO));
    }

    private static EstateIncome.EstateIncomeBuilder kept(Money interest) {
        return EstateIncome.builder().province(Province.ON).investmentIncome(interest);
    }

    /**
     * s. 111(1)(a): $4,000 of $20,000 claimed against $10,000 of income. $15,000 is filed whole, as (1)(a) has no limit
     * to the income: taxable income nil (s. 248(1)), the $15,000 used up (s. 111(3)(a)(i)) with no new loss (s. 111(8)
     * E(b) counts no (1)(a) claim), $5,000 carried.
     */
    @Test
    void line34AsGivenFiledWhole() {
        var claimed = tax(kept(Money.of(10_000))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(20_000)))
                .nonCapitalLossDeduction(Money.of(4_000))
                .build());
        var past = tax(kept(Money.of(10_000))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(20_000)))
                .nonCapitalLossDeduction(Money.of(15_000))
                .build());

        assertThat(claimed.nonCapitalLossDeduction()).isEqualTo(Money.of(4_000));
        assertThat(claimed.taxableIncome()).isEqualTo(Money.of(6_000));
        assertThat(Money.sum(claimed.nonCapitalLosses().values())).isEqualTo(Money.of(16_000));
        assertThat(past.nonCapitalLossDeduction()).isEqualTo(Money.of(15_000));
        assertThat(past.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(Money.sum(past.nonCapitalLosses().values())).isEqualTo(Money.of(5_000));
    }

    /**
     * s. 111(1.1)(a): $1,000 of gains kept, $500 taxable (the s. 3(b) amount), beside $10,000 of interest, $2,000 of net
     * capital losses. $300 claimed is deducted and used: taxable income $10,200, $1,700 carried. $800 claimed deducts
     * the lesser, $500, with no limit to net income, but s. 111(3)(a)(i.1) takes the $800 claimed off the loss:
     * taxable income $10,000, $1,200 carried.
     */
    @Test
    void line35PastTheGainsUsedUpWhole() {
        var within = tax(kept(Money.of(10_000))
                .capitalGains(Money.of(1_000))
                .netCapitalLosses(losses(Money.of(2_000)))
                .netCapitalLossDeduction(Money.of(300))
                .build());
        var past = tax(kept(Money.of(10_000))
                .capitalGains(Money.of(1_000))
                .netCapitalLosses(losses(Money.of(2_000)))
                .netCapitalLossDeduction(Money.of(800))
                .build());

        assertThat(within.netCapitalLossDeduction()).isEqualTo(Money.of(300));
        assertThat(within.taxableIncome()).isEqualTo(Money.of(10_200));
        assertThat(within.netCapitalLosses()).isEqualTo(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_700)));
        assertThat(past.netCapitalLossDeduction()).isEqualTo(Money.of(500));
        assertThat(past.taxableIncome()).isEqualTo(Money.of(10_000));
        assertThat(past.netCapitalLosses()).isEqualTo(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_200)));
    }

    /**
     * $10,000 of interest all paid out, $6,000 of non-capital losses: s. 104(13.1)'s $6,000 is deemed not paid, line 34
     * left out takes it (net income $6,000, taxable income nil), the slip's other income $4,000. $7,000 leaves $1,000
     * of taxable income, so it's invalid (s. 104(13.3)): filed as nil, warned. $10,000.01 passes what s. 104(6) deducts.
     */
    @Test
    void line28AsGivenValidVoidOrRefused() {
        var valid = tax(paidOut(Money.of(6_000)));
        var invalid = tax(paidOut(Money.of(7_000)));

        assertThat(valid.incomeDesignated()).isEqualTo(Money.of(6_000));
        assertThat(valid.incomeAllocations()).isEqualTo(Money.of(4_000));
        assertThat(valid.nonCapitalLossDeduction()).isEqualTo(Money.of(6_000));
        assertThat(valid.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(valid.slips().getFirst().otherIncome()).isEqualTo(Money.of(4_000));
        assertThat(valid.warnings()).isEmpty();
        assertThat(invalid.incomeDesignated()).isEqualTo(Money.ZERO);
        assertThat(invalid.netIncome()).isEqualTo(Money.ZERO);
        assertThat(invalid.slips().getFirst().otherIncome()).isEqualTo(Money.of(10_000));
        assertThat(invalid.warnings()).extracting(w -> w.code()).containsExactly(T3Return.DESIGNATION_INVALID);
        assertThatThrownBy(() -> tax(paidOut(Money.of("10000.01"))))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("amountsDesignated.income"));
    }

    private static EstateIncome paidOut(Money designated) {
        return kept(Money.of(10_000))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(6_000)))
                .allocations(List.of(
                        EstateAllocation.builder().otherIncome(Money.of(10_000)).build()))
                .amountsDesignated(EstateIncome.Designations.builder()
                        .income(designated)
                        .taxableCapitalGains(Money.ZERO)
                        .build())
                .build();
    }

    /**
     * $10,000 of interest all paid out to Alex, line 27 $10,000. s. 104(6)(b) deducts "the amount that the trust claims
     * not exceeding" A − B: $6,000 claimed, net income $4,000, all taxable; s. 104(13)(a) still includes the $10,000
     * in Alex's income (box 26). With $6,000 of non-capital losses and line 28's s. 104(13.1) $3,000, valid as
     * s. 104(13.1)'s C − D is $10,000 − $6,000: net income $4,000 ($3,000 designated, $1,000 neither), line 34 left out
     * $4,000, taxable income nil, box 26 $7,000, $2,000 of losses carried. $7,000.01 passes line 27 less line 28. Without
     * the losses line 28 is void (s. 104(13.3)), so no designation: net income $4,000 as claimed, box 26 $10,000. Left
     * out, line 29 is line 27 less line 28, $10,000, by {@code IN_FULL}.
     */
    @Test
    void line29AsGivenBelowLine27() {
        var claimed = tax(interestPaidOut().incomeAllocations(Money.of(6_000)).build());
        var designated = tax(interestPaidOut()
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(6_000)))
                .amountsDesignated(designatedIncome(Money.of(3_000)))
                .incomeAllocations(Money.of(6_000))
                .build());
        var voided = tax(interestPaidOut()
                .amountsDesignated(designatedIncome(Money.of(3_000)))
                .incomeAllocations(Money.of(6_000))
                .build());
        var inFull = tax(interestPaidOut().build());

        assertThat(claimed.incomeAllocations()).isEqualTo(Money.of(6_000));
        assertThat(claimed.netIncome()).isEqualTo(Money.of(4_000));
        assertThat(claimed.taxableIncome()).isEqualTo(Money.of(4_000));
        assertThat(claimed.slips().getFirst().otherIncome()).isEqualTo(Money.of(10_000));
        assertThat(claimed.elections()).noneMatch(e -> e.election().equals(ElectingT3Return.INCOME_ALLOCATIONS));
        assertThat(designated.incomeDesignated()).isEqualTo(Money.of(3_000));
        assertThat(designated.incomeAllocations()).isEqualTo(Money.of(6_000));
        assertThat(designated.netIncome()).isEqualTo(Money.of(4_000));
        assertThat(designated.nonCapitalLossDeduction()).isEqualTo(Money.of(4_000));
        assertThat(designated.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(Money.sum(designated.nonCapitalLosses().values())).isEqualTo(Money.of(2_000));
        assertThat(designated.slips().getFirst().otherIncome()).isEqualTo(Money.of(7_000));
        assertThat(voided.incomeDesignated()).isEqualTo(Money.ZERO);
        assertThat(voided.incomeAllocations()).isEqualTo(Money.of(6_000));
        assertThat(voided.netIncome()).isEqualTo(Money.of(4_000));
        assertThat(voided.slips().getFirst().otherIncome()).isEqualTo(Money.of(10_000));
        assertThat(voided.warnings()).extracting(w -> w.code()).containsExactly(T3Return.DESIGNATION_INVALID);
        assertThat(inFull.incomeAllocations()).isEqualTo(Money.of(10_000));
        assertThat(inFull.elections())
                .filteredOn(e -> e.election().equals(ElectingT3Return.INCOME_ALLOCATIONS))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.amount()).isEqualTo(Money.of(10_000));
                    assertThat(e.policy()).isEqualTo(T3Policy.IncomeAllocations.IN_FULL.name());
                });
        assertThatThrownBy(() -> tax(interestPaidOut()
                        .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(6_000)))
                        .amountsDesignated(designatedIncome(Money.of(3_000)))
                        .incomeAllocations(Money.of("7000.01"))
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("incomeAllocations"));
    }

    private static EstateIncome.EstateIncomeBuilder interestPaidOut() {
        return kept(Money.of(10_000))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .otherIncome(Money.of(10_000))
                        .build()));
    }

    private static EstateIncome.Designations designatedIncome(Money income) {
        return EstateIncome.Designations.builder()
                .income(income)
                .taxableCapitalGains(Money.ZERO)
                .build();
    }

    /**
     * $1,000 of foreign income kept with $150 of tax, all within s. 20(11)'s 15%: s. 20(12) deducts the $150 (net income
     * $850, no credit left); $150.01 passes the tax kept.
     */
    @Test
    void foreignTaxDeductedAsGiven() {
        var deducted =
                tax(foreign().foreignNonBusinessIncomeTaxDeducted(Money.of(150)).build());

        assertThat(deducted.foreignNonBusinessIncomeTaxDeducted()).isEqualTo(Money.of(150));
        assertThat(deducted.netIncome()).isEqualTo(Money.of(850));
        assertThat(deducted.federalForeignTaxCredit()).isEqualTo(Money.ZERO);
        assertThatThrownBy(() -> tax(foreign()
                        .foreignNonBusinessIncomeTaxDeducted(Money.of("150.01"))
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("foreignNonBusinessIncomeTaxDeducted"));
    }

    /**
     * The same $1,000: s. 126(1)(a) claims $50 of the $150, within (b)'s limit (the tax on it all, $1,000 being the
     * whole income); $150.01 passes the tax left to credit.
     */
    @Test
    void foreignTaxCreditAsGiven() {
        var claimed = tax(
                foreign().foreignTaxCreditClaimed(new Claim.Given(Money.of(50))).build());

        assertThat(claimed.federalForeignTaxCredit()).isEqualTo(Money.of(50));
        assertThatThrownBy(() -> tax(foreign()
                        .foreignTaxCreditClaimed(new Claim.Given(Money.of("150.01")))
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("foreignTaxCreditClaimed"));
    }

    private static EstateIncome.EstateIncomeBuilder foreign() {
        return EstateIncome.builder()
                .province(Province.ON)
                .foreignIncome(Money.of(1_000))
                .foreignTaxPaid(Money.of(150));
    }

    /**
     * s. 120.2(1): $300 of a $1,000 carryover claimed against $500,000 of interest, whose tax is past the minimum amount
     * (20.5% with no exemption, s. 127.51 C (b)), $700 carried on; against $100,000, whose tax ($16,696.01) is under
     * the minimum amount ($20,500), (b) takes it to nil.
     */
    @Test
    void line98AsGiven() {
        var claimed = tax(kept(Money.of(500_000))
                .minimumTaxCarryover(Money.of(1_000))
                .minimumTaxCarryoverClaimed(new Claim.Given(Money.of(300)))
                .build());
        var past = tax(kept(Money.of(100_000))
                .minimumTaxCarryover(Money.of(1_000))
                .minimumTaxCarryoverClaimed(new Claim.Given(Money.of(300)))
                .build());

        assertThat(claimed.minimumTax().carryoverApplied()).isEqualTo(Money.of(300));
        assertThat(claimed.minimumTax().carryoverForNextYear()).isEqualTo(Money.of(700));
        assertThat(past.minimumTax().carryoverApplied()).isEqualTo(Money.ZERO);
    }

    /**
     * An alter ego trust in its settlor Alex's death year: $1,000.01 of gains realized and $1,000.01 deemed (s. 104(4)),
     * the realized paid to Sam, $1,000 of interest to Alex. s. 104(6)(b)'s A is $500.01 of taxable gains (Schedule 9's
     * line, $1,000.01 at half) and the $1,000; its B, what's payable to Sam ($500.005, no line) and the deemed taxable
     * gains ($500.01 as T1055 writes them), $1,000.015; so A − B is $499.995, written $500.00 (B at the cent first
     * would leave $499.99). Line 28's s. 104(13.2) part is at most it: $500.00 isn't refused, $500.01 is.
     */
    @Test
    void line27IsAMinusBAtTheCent() {
        var tax = tax(alterEgoInTheDeathYear(Money.ZERO));

        assertThat(tax.incomeAllocations()).isEqualTo(Money.of(500));
        assertThatCode(() -> tax(alterEgoInTheDeathYear(Money.of(500)))).doesNotThrowAnyException();
        assertThatThrownBy(() -> tax(alterEgoInTheDeathYear(Money.of("500.01"))))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("amountsDesignated.taxableCapitalGains"));
    }

    private static EstateIncome alterEgoInTheDeathYear(Money gainsDesignated) {
        return kept(Money.of(1_000))
                .capitalGains(Money.of("2000.02"))
                .deathDeemedDispositionGains(Money.of("1000.01"))
                .lifetimeBenefitBeforeDeath(true)
                .minimumTaxLifted(true)
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Sam")
                                .capitalGains(Money.of("1000.01"))
                                .individualWhoseDeathIsThatDeath(false)
                                .build(),
                        EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(1_000))
                                .individualWhoseDeathIsThatDeath(true)
                                .build()))
                .amountsDesignated(EstateIncome.Designations.builder()
                        .income(Money.ZERO)
                        .taxableCapitalGains(gainsDesignated)
                        .build())
                .build();
    }

    /**
     * $10,000 of interest and $2,000 of eligible dividends all paid to one beneficiary, whose slip designates $1,000 of
     * the dividends (box 49) and reports the other $1,000 with the interest in box 26 ($11,000): the trust grosses up
     * the $1,000 not designated (s. 104(19) deems only the designated part not received for s. 82(1)(b)), 38%, so its
     * net income is the $380 gross-up, the $12,000 deducted.
     */
    @Test
    void slipAsGiven() {
        var tax = tax(kept(Money.of(10_000))
                .eligibleDividends(Money.of(2_000))
                .allocations(List.of(EstateAllocation.builder()
                        .otherIncome(Money.of(10_000))
                        .eligibleDividends(Money.of(2_000))
                        .slip(slip().eligibleDividends(Money.of(1_000))
                                .otherIncome(Money.of(11_000))
                                .build())
                        .build()))
                .build());

        assertThat(tax.incomeAllocations()).isEqualTo(Money.of(12_000));
        assertThat(tax.dividendGrossUp()).isEqualTo(Money.of(380));
        assertThat(tax.netIncome()).isEqualTo(Money.of(380));
        assertThat(tax.slips().getFirst().eligibleDividends()).isEqualTo(Money.of(1_000));
        assertThat(tax.slips().getFirst().otherIncome()).isEqualTo(Money.of(11_000));
        assertThat(tax.warnings()).isEmpty();
    }

    /**
     * $10,000 of interest less $2,000 of carrying charges, a slip of $10,000 in box 26: past the $8,000 of income
     * (s. 104(6)(b) A), taken at 80%, warned.
     */
    @Test
    void slipPastTheIncomeTakenAtItsShare() {
        var tax = tax(kept(Money.of(10_000))
                .carryingCharges(Money.of(2_000))
                .allocations(List.of(EstateAllocation.builder()
                        .otherIncome(Money.of(10_000))
                        .slip(slip().otherIncome(Money.of(10_000)).build())
                        .build()))
                .build());

        assertThat(tax.slips().getFirst().otherIncome()).isEqualTo(Money.of(8_000));
        assertThat(tax.netIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.warnings()).extracting(w -> w.code()).containsExactly(T3Return.SLIPS_PAST_THE_INCOME);
    }

    /**
     * $10,000 of gains, $5,000 of net capital losses claimed on line 35: the net taxable capital gains are nil (s.
     * 104(21.3)), so box 21's $10,000 is taken to nil (s. 104(21)(d)), its $5,000 taxable part in box 26, warned.
     */
    @Test
    void slipsGainsPastTheNetTaxableCapitalGains() {
        var tax = tax(EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(10_000))
                .netCapitalLosses(losses(Money.of(5_000)))
                .netCapitalLossDeduction(Money.of(5_000))
                .allocations(List.of(EstateAllocation.builder()
                        .capitalGains(Money.of(10_000))
                        .slip(slip().capitalGains(Money.of(10_000)).build())
                        .build()))
                .build());

        assertThat(tax.slips().getFirst().capitalGains()).isEqualTo(Money.ZERO);
        assertThat(tax.slips().getFirst().otherIncome()).isEqualTo(Money.of(5_000));
        assertThat(tax.warnings())
                .extracting(w -> w.code())
                .containsExactly(T3Return.GAINS_PAST_NET_TAXABLE_CAPITAL_GAINS);
    }

    /**
     * $850 of gains paid out with none of the trust's own, $1,000 of other income kept against $1,000 of non-capital
     * losses: its net taxable capital gains are nil (s. 104(21.3)), so no s. 104(21) designation can be made (s.
     * 104(21)(d)) and s. 104(13.2), whose A/B is that designation, can designate nothing: a cent is refused.
     */
    @Test
    void line28sGainsRefusedWithoutTheTrustsOwn() {
        assertThatThrownBy(() -> engine.graduatedRateEstate(
                        Year.of(2025),
                        EstateIncome.builder()
                                .province(Province.ON)
                                .rates(TrustRates.TOP)
                                .otherIncome(Money.of(1_000))
                                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_000)))
                                .nonCapitalLossDeduction(Money.of(1_000))
                                .allocations(List.of(EstateAllocation.builder()
                                        .capitalGains(Money.of(850))
                                        .build()))
                                .amountsDesignated(EstateIncome.Designations.builder()
                                        .income(Money.ZERO)
                                        .taxableCapitalGains(Money.of("0.01"))
                                        .build())
                                .build(),
                        InflationIndex.of(Year.of(2025), Rate.ZERO)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("amountsDesignated.taxableCapitalGains"));
    }

    /**
     * $59.02 of the trust's own gains, $29.51 taxable, $4,351.37 paid out, so its whole income is paid out; line 35
     * given as $1,313.02 is cut to the s. 3(b) amount, $29.51. That leaves no net taxable capital gains (s. 104(21.3),
     * D the whole of what s. 111(1)(b) deducts, the part that absorbs the gains designated among it), so no s. 104(21)
     * designation fits (d), s. 104(13.2)'s B is nil, and designating the $29.51 is refused (docs/model/estate-tax.md,
     * Readings).
     */
    @Test
    void line28sGainsAgainstLine35sOwnLosses() {
        assertThatThrownBy(() -> engine.graduatedRateEstate(
                        Year.of(2037),
                        EstateIncome.builder()
                                .province(Province.ON)
                                .rates(TrustRates.TOP)
                                .capitalGains(Money.of("59.02"))
                                .netCapitalLosses(losses(Money.of(5_000)))
                                .netCapitalLossDeduction(Money.of("1313.02"))
                                .allocations(List.of(EstateAllocation.builder()
                                        .capitalGains(Money.of("4351.37"))
                                        .build()))
                                .amountsDesignated(EstateIncome.Designations.builder()
                                        .income(Money.ZERO)
                                        .taxableCapitalGains(Money.of("29.51"))
                                        .build())
                                .build(),
                        InflationIndex.of(Year.of(2037), Rate.ZERO)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("amountsDesignated.taxableCapitalGains"));
    }

    /**
     * Two beneficiaries each paid two cents of the trust's own four cents of gains, two cents taxable: the net capital
     * loss of a cent claimed leaves a cent of net taxable capital gains (s. 104(21.3)), so each s. 104(21) designation
     * is half a cent, a cent in all ((d)), s. 104(13.2)'s B is a cent and its whole cent can be designated (A/B shares a
     * C of a cent); line 35 left out takes the cent, taxable income nil.
     */
    @Test
    void line28sGainsUpToTheDesignationsTotal() {
        var tax = tax(EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of("0.04"))
                .netCapitalLosses(losses(Money.of("0.01")))
                .allocations(List.of(
                        EstateAllocation.builder()
                                .capitalGains(Money.of("0.02"))
                                .build(),
                        EstateAllocation.builder()
                                .capitalGains(Money.of("0.02"))
                                .build()))
                .amountsDesignated(EstateIncome.Designations.builder()
                        .income(Money.ZERO)
                        .taxableCapitalGains(Money.of("0.01"))
                        .build())
                .build());

        assertThat(tax.incomeDesignated()).isEqualTo(Money.of("0.01"));
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("0.01"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.warnings()).isEmpty();
    }

    /**
     * $1,000 of gains paid out, none in box 21: the payout is the trust's income only at its taxable part, $500 (s.
     * 104(13)(a), s. 38(a)), so box 26 is at most $500; $500.01 is refused.
     */
    @Test
    void box26AtMostTheGainsTaxablePart() {
        var within = tax(gainsInBox26(Money.of(500)));

        assertThat(within.slips().getFirst().otherIncome()).isEqualTo(Money.of(500));
        assertThat(within.incomeAllocations()).isEqualTo(Money.of(500));
        assertThat(within.warnings()).isEmpty();
        assertThatThrownBy(() -> tax(gainsInBox26(Money.of("500.01"))))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("allocations[0].slip.otherIncome"));
    }

    private static EstateIncome gainsInBox26(Money box26) {
        return EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(1_000))
                .allocations(List.of(EstateAllocation.builder()
                        .capitalGains(Money.of(1_000))
                        .slip(slip().otherIncome(box26).build())
                        .build()))
                .build();
    }

    /**
     * $200 of the trust's own gains ($100 taxable) and $50 of interest, all paid to one beneficiary; $150 of net capital
     * losses, $99.99 of them claimed, line 34 given as $20 of $20. s. 104(13.2)'s C is line 28 itself, (i) $150 less
     * (ii) what s. 104(6) still deducts, so $119.99 can be designated though only $100 of gains is paid out: the
     * beneficiary's A/B is one, $19.99 past their gains deemed not paid of their other income (its (a)). Net income
     * $119.99, line 35 $99.99, line 34 $20, taxable income nil; the net taxable capital gains $100 − $99.99 = $0.01 (s.
     * 104(21.3) D: a line 35 of $100 would leave none, and no designation), the s. 104(21) designation of the $100 held
     * to it, less the $119.99 ((13.2)(b)): box 21 nil, box 26 $30.01, line 29 $30.01. $150.01 passes what s. 104(6)
     * deducts: refused.
     */
    @Test
    void line28sGainsPastTheGainsPaidOutComeOffOtherIncome() {
        var tax = tax(gainsPastPaidOut(
                List.of(EstateAllocation.builder()
                        .capitalGains(Money.of(200))
                        .otherIncome(Money.of(50))
                        .build()),
                Money.of("119.99")));

        assertThat(tax.incomeDesignated()).isEqualTo(Money.of("119.99"));
        assertThat(tax.netIncome()).isEqualTo(Money.of("119.99"));
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("99.99"));
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of(20));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of("30.01"));
        assertThat(tax.slips().getFirst().capitalGains()).isEqualTo(Money.ZERO);
        assertThat(tax.slips().getFirst().otherIncome()).isEqualTo(Money.of("30.01"));
        assertThat(tax.warnings()).isEmpty();
        assertThatThrownBy(() -> tax(gainsPastPaidOut(
                        List.of(EstateAllocation.builder()
                                .capitalGains(Money.of(200))
                                .otherIncome(Money.of(50))
                                .build()),
                        Money.of("150.01"))))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("amountsDesignated.taxableCapitalGains"));
    }

    /**
     * The same, the gains paid to Alex and the interest to Sam. Each beneficiary's s. 104(13.2) part is exactly A/B of
     * the $119.99, Alex's whole of it (all the s. 104(21) designations are Alex's) and Sam's nil: Alex's $100 of gains
     * and nothing else is deemed not paid, the $19.99 past them reducing nothing (Alex's s. 104(13) inclusion is nil),
     * while Sam's $50 stays in box 26. Line 28 still takes the $119.99 from line 29, $30.01, the slips' $50 past it
     * (the words' oddity, docs/model/estate-tax.md).
     */
    @Test
    void line28sGainsPastABeneficiarysInclusionReduceNothing() {
        var tax = tax(gainsPastPaidOut(
                List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .capitalGains(Money.of(200))
                                .build(),
                        EstateAllocation.builder()
                                .name("Sam")
                                .otherIncome(Money.of(50))
                                .build()),
                Money.of("119.99")));

        assertThat(tax.incomeDesignated()).isEqualTo(Money.of("119.99"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of("30.01"));
        assertThat(tax.slips())
                .extracting(EstateT3Slip::capitalGains, EstateT3Slip::otherIncome)
                .containsExactly(tuple(Money.ZERO, Money.ZERO), tuple(Money.ZERO, Money.of(50)));
        assertThat(tax.warnings()).isEmpty();
    }

    private static EstateIncome gainsPastPaidOut(List<EstateAllocation> allocations, Money designated) {
        return kept(Money.of(50))
                .capitalGains(Money.of(200))
                .netCapitalLosses(losses(Money.of(150)))
                .netCapitalLossDeduction(Money.of("99.99"))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(20)))
                .nonCapitalLossDeduction(Money.of(20))
                .allocations(allocations)
                .amountsDesignated(EstateIncome.Designations.builder()
                        .income(Money.ZERO)
                        .taxableCapitalGains(designated)
                        .build())
                .build();
    }

    /**
     * s. 111(8) "non-capital loss": carrying charges past property income by $8,000, $20,000 of capital gains ($10,000
     * taxable, F = $10,000), $10,000 claimed on line 35 (E(b) = $10,000 beside E(a) = $8,000): E − F = $8,000 of
     * non-capital loss carried forward. Where instead the $20,000 of capital gains are all paid out under s. 104(6)
     * with no carrying charges, F is still $10,000 and E(a) is nil (s. 104(6)(b) is outside E and F), so claiming
     * $10,000 on line 35 creates no non-capital loss.
     */
    @Test
    void line35PastNetIncomeWithCarryingChargesMakesNonCapitalLoss() {
        var withCharges = tax(EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(20_000))
                .carryingCharges(Money.of(8_000))
                .netCapitalLosses(losses(Money.of(10_000)))
                .netCapitalLossDeduction(Money.of(10_000))
                .build());
        var paidOut = tax(EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(20_000))
                .netCapitalLosses(losses(Money.of(10_000)))
                .netCapitalLossDeduction(Money.of(10_000))
                .allocations(List.of(EstateAllocation.builder()
                        .capitalGains(Money.of(20_000))
                        .build()))
                .build());

        assertThat(withCharges.netIncome()).isEqualTo(Money.of(2_000));
        assertThat(withCharges.netCapitalLossDeduction()).isEqualTo(Money.of(10_000));
        assertThat(withCharges.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(Money.sum(withCharges.nonCapitalLosses().values())).isEqualTo(Money.of(8_000));
        assertThat(paidOut.netIncome()).isEqualTo(Money.ZERO);
        assertThat(paidOut.netCapitalLossDeduction()).isEqualTo(Money.of(10_000));
        assertThat(Money.sum(paidOut.nonCapitalLosses().values())).isEqualTo(Money.ZERO);
    }

    /**
     * ITA s. 127.54(2)(a), s. 120.2(3)(c)(ii) and Ontario TA 2007 s. 21(2) D each read the federal foreign tax credit
     * deductible under s. 126(1), not what line 11180 claims: an inter vivos trust with $10,000 of foreign income and
     * $1,500 of foreign tax paid ($1,500 allowable federally at 33%) that claims $0 on line 11180 still gets $1,500 as
     * its special foreign tax credit (not 2/3 = $1,000), $0 of additional tax, and $0 of Ontario foreign tax credit
     * (A = $1,500 − $1,500 = $0).
     */
    @Test
    void federalForeignTaxDeductibleGovernsSchedule12AndOntario() {
        var result = tax(EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .foreignIncome(Money.of(10_000))
                .foreignTaxPaid(Money.of(1_500))
                .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                .foreignTaxCreditClaimed(new Claim.Given(Money.ZERO))
                .build());

        assertThat(result.federalForeignTaxCredit()).isEqualTo(Money.ZERO);
        assertThat(result.minimumTax().specialForeignTaxCredit()).isEqualTo(Money.of(1_500));
        assertThat(result.minimumTax().additionalTaxes()).isEqualTo(Money.ZERO);
        assertThat(((OntarioEstateTaxAmounts) result.provincial()).foreignTaxCredit())
                .isEqualTo(Money.ZERO);
    }

    /**
     * s. 104(13.1) into eligible dividends and s. 111(8) E(b) post-line-28: $10,000 capital gains ($5,000 taxable),
     * $1,000 eligible dividends paid to Alex, $5,000 carrying charges, $5,000 line 35 given, $1,000 designated under
     * s. 104(13.1). Alex's box 49 drops to nil, restoring the $1,000 dividend and its $380 gross-up to the trust
     * (net income $1,380, line 35 $5,000, taxable income nil); post-line-28 trust income before allocations is $1,380,
     * so the year's non-capital loss is $5,000 − $1,380 = $3,620.
     */
    @Test
    void line28IntoDividendsAndPostLine28NonCapitalLoss() {
        var result = tax(EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(10_000))
                .eligibleDividends(Money.of(1_000))
                .carryingCharges(Money.of(5_000))
                .netCapitalLosses(losses(Money.of(5_000)))
                .netCapitalLossDeduction(Money.of(5_000))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .eligibleDividends(Money.of(1_000))
                        .build()))
                .amountsDesignated(designatedIncome(Money.of(1_000)))
                .build());

        assertThat(result.incomeDesignated()).isEqualTo(Money.of(1_000));
        assertThat(result.incomeAllocations()).isEqualTo(Money.ZERO);
        assertThat(result.dividendGrossUp()).isEqualTo(Money.of(380));
        assertThat(result.netIncome()).isEqualTo(Money.of(1_380));
        assertThat(result.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(Money.sum(result.nonCapitalLosses().values())).isEqualTo(Money.of(3_620));
        assertThat(result.slips().getFirst().eligibleDividends()).isEqualTo(Money.ZERO);
        assertThat(result.slips().getFirst().otherIncome()).isEqualTo(Money.ZERO);
        assertThat(result.warnings()).isEmpty();
    }

    /**
     * s. 104(13.1) into dividends voided by s. 104(13.3): $1,000 eligible dividends paid to Alex with only $1,000 of
     * non-capital losses. Restoring the dividend adds $380 of gross-up ($1,380 net income), leaving $380 taxable > nil,
     * so s. 104(13.3) voids line 28 and reverts the gross-up and slip.
     */
    @Test
    void line28IntoDividendsVoidedByExtraGrossUp() {
        var result = tax(EstateIncome.builder()
                .province(Province.ON)
                .eligibleDividends(Money.of(1_000))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_000)))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .eligibleDividends(Money.of(1_000))
                        .build()))
                .amountsDesignated(designatedIncome(Money.of(1_000)))
                .build());

        assertThat(result.incomeDesignated()).isEqualTo(Money.ZERO);
        assertThat(result.incomeAllocations()).isEqualTo(Money.of(1_000));
        assertThat(result.dividendGrossUp()).isEqualTo(Money.ZERO);
        assertThat(result.netIncome()).isEqualTo(Money.ZERO);
        assertThat(result.slips().getFirst().eligibleDividends()).isEqualTo(Money.of(1_000));
        assertThat(result.warnings()).extracting(w -> w.code()).containsExactly(T3Return.DESIGNATION_INVALID);
    }

    /**
     * s. 104(13.1) into foreign income with >15% tax: $1,000 foreign income with $250 tax paid, all paid to Alex,
     * $1,000 non-capital losses, $1,000 designated. Returning the foreign income to the trust brings back $100 of
     * s. 20(11) deduction (25% − 15%), so net income is $900, line 34 takes $900 ($100 carried), and box 25/34 drop
     * to nil.
     */
    @Test
    void line28IntoForeignIncomeWithExcessTax() {
        var result = tax(EstateIncome.builder()
                .province(Province.ON)
                .foreignIncome(Money.of(1_000))
                .foreignTaxPaid(Money.of(250))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_000)))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .foreignIncome(Money.of(1_000))
                        .build()))
                .amountsDesignated(designatedIncome(Money.of(1_000)))
                .build());

        assertThat(result.incomeDesignated()).isEqualTo(Money.of(1_000));
        assertThat(result.incomeAllocations()).isEqualTo(Money.ZERO);
        assertThat(result.foreignTaxDeduction()).isEqualTo(Money.of(100));
        assertThat(result.netIncome()).isEqualTo(Money.of(900));
        assertThat(result.nonCapitalLossDeduction()).isEqualTo(Money.of(900));
        assertThat(Money.sum(result.nonCapitalLosses().values())).isEqualTo(Money.of(100));
        assertThat(result.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(result.slips().getFirst().foreignIncome()).isEqualTo(Money.ZERO);
        assertThat(result.slips().getFirst().foreignTaxPaid()).isEqualTo(Money.ZERO);
        assertThat(result.warnings()).isEmpty();
    }

    /**
     * Three beneficiaries each paid $100 of eligible dividends ($300 total), $100 designated under s. 104(13.1): each
     * keeps $66.6666... of dividends, floored to $66.66 in box 49 (sum $199.98), fractional $0.0066... -> $0.01 in
     * box 26; trust keeps $100.02 with $38.01 gross-up ($138.01 net income absorbed by losses).
     */
    @Test
    void line28IntoDividendsFloorsPerBeneficiaryBoxesToCent() {
        var allocation =
                EstateAllocation.builder().eligibleDividends(Money.of(100)).build();
        var result = tax(EstateIncome.builder()
                .province(Province.ON)
                .eligibleDividends(Money.of(300))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_000)))
                .allocations(List.of(allocation, allocation, allocation))
                .amountsDesignated(designatedIncome(Money.of(100)))
                .build());

        assertThat(result.dividendGrossUp()).isEqualTo(Money.of("38.01"));
        assertThat(result.netIncome()).isEqualTo(Money.of("138.01"));
        assertThat(result.nonCapitalLossDeduction()).isEqualTo(Money.of("138.01"));
        assertThat(result.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(result.slips())
                .extracting(
                        EstateT3Slip::eligibleDividends,
                        EstateT3Slip::otherIncome,
                        EstateT3Slip::dividendsNotDesignated)
                .containsExactly(
                        tuple(Money.of("66.66"), Money.of("0.01"), Money.of("0.01")),
                        tuple(Money.of("66.66"), Money.of("0.01"), Money.of("0.01")),
                        tuple(Money.of("66.66"), Money.of("0.01"), Money.of("0.01")));
    }

    /**
     * Unequal multi-beneficiary s. 104(13.1) A/B split: Alex paid $100 other income (A/B = 1/3), Sam paid $200
     * eligible dividends (A/B = 2/3), $150 designated. Alex loses $50 of box 26 ($50 left), Sam loses $100 of box 49
     * ($100 left); trust keeps $100 of eligible dividends ($38 gross-up, $188 net income).
     */
    @Test
    void line28UnequalMultiBeneficiaryABSplit() {
        var result = tax(EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of(100))
                .eligibleDividends(Money.of(200))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(1_000)))
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(100))
                                .build(),
                        EstateAllocation.builder()
                                .name("Sam")
                                .eligibleDividends(Money.of(200))
                                .build()))
                .amountsDesignated(designatedIncome(Money.of(150)))
                .build());

        assertThat(result.dividendGrossUp()).isEqualTo(Money.of(38));
        assertThat(result.netIncome()).isEqualTo(Money.of(188));
        assertThat(result.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(result.slips())
                .extracting(EstateT3Slip::otherIncome, EstateT3Slip::eligibleDividends)
                .containsExactly(tuple(Money.of(50), Money.ZERO), tuple(Money.ZERO, Money.of(100)));
    }

    /**
     * Omitted line 35 resolves against kept taxable capital gains after s. 104(13.1): (1) $200 capital gains ($100
     * taxable) all paid out with $100 net capital losses (line 35 left out) and $100 designated under s. 104(13.1)
     * returns the $100 taxable gains to the trust so omitted line 35 takes $100 and s. 104(13.3) stands; (2) $400
     * capital gains ($200 taxable, kept), $200 other income paid out, $200 carrying charges, $200 net capital losses
     * (line 35 left out), $100 designated under s. 104(13.1) raises net income from nil to $100 so omitted line 35
     * claims $100 ahead of non-capital losses and s. 104(13.3) stands.
     */
    @Test
    void line28Section104Subsection13Point1ResolvesOmittedLine35() {
        var paidOutGains = tax(EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(200))
                .netCapitalLosses(losses(Money.of(100)))
                .allocations(List.of(
                        EstateAllocation.builder().capitalGains(Money.of(200)).build()))
                .amountsDesignated(designatedIncome(Money.of(100)))
                .build());
        var carryingCharges = tax(EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(400))
                .investmentIncome(Money.of(200))
                .carryingCharges(Money.of(200))
                .netCapitalLosses(losses(Money.of(200)))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(100)))
                .allocations(List.of(
                        EstateAllocation.builder().otherIncome(Money.of(200)).build()))
                .amountsDesignated(designatedIncome(Money.of(100)))
                .build());

        assertThat(paidOutGains.incomeDesignated()).isEqualTo(Money.of(100));
        assertThat(paidOutGains.netCapitalLossDeduction()).isEqualTo(Money.of(100));
        assertThat(paidOutGains.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(paidOutGains.warnings()).isEmpty();
        assertThat(carryingCharges.incomeDesignated()).isEqualTo(Money.of(100));
        assertThat(carryingCharges.netCapitalLossDeduction()).isEqualTo(Money.of(100));
        assertThat(carryingCharges.nonCapitalLossDeduction()).isEqualTo(Money.ZERO);
        assertThat(carryingCharges.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(carryingCharges.warnings()).isEmpty();
    }

    /**
     * Exact rational sum across multi-beneficiary s. 104(13.2) A/B splits: $103.79 capital gains ($51.90 taxable),
     * three beneficiaries paid $0.02, $0.01, and $102.78 ($51.405 exact taxable total), $1.54 designated under
     * s. 104(13.2) against $2.03 non-capital losses. The s. 104(21) designations, of the gains before s. 104(13.2)
     * ((13.2)(a)), sum exactly to $51.405, within the $51.90 of net taxable capital gains, which rounds HALF_UP to $51.41
     * (not $51.40 from 10-decimal rounding drift), the amount s. 127.52(1)(g)(ii)(A) adds: net income $2.035 + ($103.79
     * − $51.90 − $51.41) − half the $2.03 of line 34 = net adjusted taxable income $1.50 (minimum amount $0.31).
     */
    @Test
    void line28MultiBeneficiaryExactHalfCentMidpoint() {
        var result = engine.graduatedRateEstate(
                Year.of(2025),
                EstateIncome.builder()
                        .province(Province.ON)
                        .capitalGains(Money.of("103.79"))
                        .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of("2.03")))
                        .nonCapitalLossDeduction(Money.of("2.03"))
                        .amountsDesignated(EstateIncome.Designations.builder()
                                .income(Money.ZERO)
                                .taxableCapitalGains(Money.of("1.54"))
                                .build())
                        .allocations(List.of(
                                EstateAllocation.builder()
                                        .capitalGains(Money.of("0.51"))
                                        .slip(slip().capitalGains(Money.of("0.02"))
                                                .build())
                                        .build(),
                                EstateAllocation.builder()
                                        .capitalGains(Money.of("0.51"))
                                        .slip(slip().capitalGains(Money.of("0.01"))
                                                .build())
                                        .build(),
                                EstateAllocation.builder()
                                        .capitalGains(Money.of("102.78"))
                                        .build()))
                        .build(),
                InflationIndex.of(Year.of(2025), Rate.ZERO));

        assertThat(result.minimumTax().netAdjustedTaxableIncome()).isEqualTo(Money.of("1.50"));
        assertThat(result.minimumTax().minimumAmount()).isEqualTo(Money.of("0.31"));
    }

    /**
     * s. 111(1.1)(a) & (3)(b)(ii): net capital losses are kept per loss year at each loss year's own inclusion rate and
     * applied oldest first. Under a 3/4 inclusion rate from 2027, a 2025 loss ($1,000 at 1/2 -> $1,500 at 3/4) is
     * exhausted before a 2027 loss ($2,000 at 3/4); claiming $2,500 in 2028 leaves $1,000 of 2027's balance untouched.
     */
    @Test
    void netCapitalLossesPerLossYearUnderRateChange() {
        var threeQuartersFrom2027 = LawChanges.builder()
                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                        .from(Year.of(2027))
                        .rate(Rate.of("0.75"))
                        .lowerRateUpTo(Money.ZERO)
                        .build())
                .build();
        var result = engine.graduatedRateEstate(
                Year.of(2028),
                EstateIncome.builder()
                        .province(Province.ON)
                        .rates(TrustRates.TOP)
                        .capitalGains(Money.of(10_000))
                        .netCapitalLosses(NetCapitalLosses.of(Map.of(
                                LocalDate.parse("2025-12-31"), Money.of(1_000),
                                LocalDate.parse("2027-12-31"), Money.of(2_000))))
                        .netCapitalLossDeduction(Money.of(2_500))
                        .lawChanges(threeQuartersFrom2027)
                        .build(),
                InflationIndex.of(Year.of(2028), Rate.ZERO));

        assertThat(result.netCapitalLossDeduction()).isEqualTo(Money.of(2_500));
        assertThat(result.netCapitalLosses()).isEqualTo(Map.of(LocalDate.parse("2027-12-31"), Money.of(1_000)));
    }

    private static NetCapitalLosses<LocalDate> losses(Money amount) {
        return NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), amount));
    }

    private static EstateAllocation.Slip.SlipBuilder slip() {
        return EstateAllocation.Slip.builder()
                .capitalGains(Money.ZERO)
                .nonEligibleDividends(Money.ZERO)
                .eligibleDividends(Money.ZERO)
                .foreignIncome(Money.ZERO)
                .otherIncome(Money.ZERO);
    }
}
