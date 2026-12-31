package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TrustTaxationYears;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Payouts past the trust's income where a stress case's lower inclusion rate on the gains kept bends the income left,
 * which the reference model doesn't draw, worked by hand from s. 104(6)(b) A and s. 104(13)(a) before the engine ran:
 * an estate's $10,000 of capital gains, all paid out, $3,000 of interest (s. 20(1)(c)), the 2024 proposal's 2/3 with
 * 1/2 on the first $2,000 kept. Paid out at a share s, $10,000 (1 - s) is kept; past $2,000 kept, its taxable gains are
 * $6,666.67 less $2,000 x 1/6 ($333.33), so the income left is $3,333.33 - $6,666.67 s, nil at s = 1/2 ($5,000 kept,
 * past $2,000). $5,000 of gains on the slip, $3,333.33 deducted, net income nil (2026-11-16: or $4,999.99, the lines
 * written at the cent, its taxable part $3,333.33 as well).
 */
class T3ReturnTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private static final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    private static final IndexedByYear<TaxTables.Federal> federalTables = PersonalTaxEngineTestUtils.federalTables();

    @Test
    void payoutsPastTheIncomeWithTheLowerRateOnGainsKept() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(10_000))
                .carryingCharges(Money.of(3_000))
                .allocations(List.of(EstateAllocation.builder()
                        .capitalGains(Money.of(10_000))
                        .build()))
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(YEAR)
                                .rate(Rate.of(BigDecimal.valueOf(2).divide(BigDecimal.valueOf(3), Money.MC)))
                                .lowerRateUpTo(Money.of(2_000))
                                .lowerRate(Rate.of(new BigDecimal("0.5")))
                                .build())
                        .build())
                .build();

        var tax = engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO));

        // Written at the cent, $4,999.99 paid out of the gains leaves the income nil too (its taxable part $3,333.33):
        // the share is found on the low side.
        assertThat(tax.slips().getFirst().capitalGains()).isBetween(Money.of("4999.99"), Money.of("5000.00"));
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of("3333.33"));
        assertThat(tax.netIncome()).isEqualTo(Money.ZERO);
    }

    /**
     * Two beneficiaries paid $1,000.01 of eligible dividends and $500.03 of interest each, past the trust's income
     * ($2,000.02 of dividends and $1,000.06 of interest less $700 of carrying charges): written down to the cent, each
     * allocation's part steps as the share rises, a dividend's cent moving the income left by two cents at most (the
     * cent and its gross-up's). The search stops
     * on the low side within that step in a few lines, not Rate's places.
     */
    @Test
    void payoutsPastTheIncomeFoundWithinACentsStep() {
        var allocation = EstateAllocation.builder()
                .eligibleDividends(Money.of("1000.01"))
                .otherIncome(Money.of("500.03"))
                .build();
        var income = EstateIncome.builder()
                .province(Province.ON)
                .eligibleDividends(Money.of("2000.02"))
                .investmentIncome(Money.of("1000.06"))
                .carryingCharges(Money.of(700))
                .allocations(List.of(allocation, allocation))
                .build();
        var federal = federalTables.forYear(YEAR, InflationIndex.of(YEAR, Rate.ZERO));

        var lines = PayoutWithinIncome.withinIncome(federal, YEAR, income);

        assertThat(lines.steps()).isBetween(1, 8);
        Money parts = Money.sum(lines.income().allocations().stream()
                .map(a -> a.eligibleDividends().plus(a.otherIncome()))
                .toList());
        Money left = lines.beforeAllocations().plus(lines.grossUps()).minus(parts);
        assertThat(left).isBetween(Money.ZERO, Money.of("0.02"));
    }

    /**
     * $2,000 of interest less $1,000.01 of carrying charges, $1,000 paid to each of two beneficiaries: the $999.99 of
     * income is $499.995 each, written down $499.99, and s. 104(6)(b) deducts what became payable, so the cent left goes
     * onto a slip by largest remainder, the fractions and payouts equal, to the first: $500.00 and $499.99, line 27
     * their $999.99, net income nil (worked by hand before the engine ran).
     */
    @Test
    void theRemainderGoesOntoTheSlips() {
        var allocation = EstateAllocation.builder().otherIncome(Money.of(1_000)).build();
        var income = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of(2_000))
                .carryingCharges(Money.of("1000.01"))
                .allocations(List.of(allocation, allocation))
                .build();

        var tax = engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(tax.slips())
                .extracting(EstateT3Slip::otherIncome)
                .containsExactly(Money.of("500.00"), Money.of("499.99"));
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of("999.99"));
        assertThat(tax.netIncome()).isEqualTo(Money.ZERO);
    }

    /**
     * $100 of capital gains ($50 taxable) less $49.99 of carrying charges leaves $0.01 of trust income, all $100 paid
     * out: at $0.01 paid out, taxable gains round to $0.01 (incomeLeft = $0.00), and at $0.02 paid out taxable gains
     * are still $0.01 (incomeLeft = $0.00), turning negative only at $0.03 (s* = 3/10000). The exact supremum walk
     * traverses the zero plateau to $0.02 rather than stopping at $0.01.
     */
    @Test
    void payoutsPastTheIncomeTraversesZeroPlateauExactSupremum() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(100))
                .carryingCharges(Money.of("49.99"))
                .allocations(List.of(
                        EstateAllocation.builder().capitalGains(Money.of(100)).build()))
                .build();

        var tax = engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(tax.slips().getFirst().capitalGains()).isEqualTo(Money.of("0.02"));
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of("0.01"));
        assertThat(tax.netIncome()).isEqualTo(Money.ZERO);
    }

    /**
     * The gift claim's search on a real Ontario return (T3Return.leastTaxClaim, LEAST_TAX): an estate keeping $150 of
     * eligible dividends and $60 of interest, $1,000 of gifts. The gift credits and the dividend tax credits take the
     * tax to nil well before the limit, the credits still growing past it: the least is that plateau's first cent,
     * checked against every cent to net income.
     */
    @Test
    void leastTaxClaimIsThePlateausFirstCent() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .eligibleDividends(Money.of(150))
                .investmentIncome(Money.of(60))
                .donations(Money.of(1_000))
                .build();
        var inflation = InflationIndex.of(YEAR, Rate.ZERO);

        var searched = engine.graduatedRateEstate(YEAR, income, inflation);

        // A claim past 75% of net income is taken to it, so every cent to net income covers the limit.
        Money limit = searched.netIncome();
        Money least = null;
        Money first = Money.ZERO;
        for (Money claim = Money.ZERO; !claim.isGreaterThan(limit); claim = claim.plus(Money.CENT)) {
            var tax = engine.graduatedRateEstate(
                            YEAR,
                            income.toBuilder()
                                    .donationsClaimed(new Claim.Given(claim))
                                    .build(),
                            inflation)
                    .totalTax();
            if (least == null || tax.isLessThan(least)) {
                least = tax;
                first = claim;
            }
        }
        assertThat(searched.donationsClaimed()).isEqualTo(first);
        assertThat(searched.totalTax()).isEqualTo(least);
        assertThat(searched.warnings()).isEmpty();
    }

    /**
     * The gift claim's search on a trust at the top rate where the minimum tax applies throughout (a case the reference
     * model drew): past a claim of $921.05 the federal regular gift credit is capped at the tax on taxable income
     * ($265.95), while under s. 127.531(c) the uncapped s. 118.1(3) formula credit continues to reduce federal minimum
     * tax and Ontario's s. 19.2 additional tax all the way to the 75% net income limit ($1,278.19). Checked against
     * every cent of the limit.
     */
    @Test
    void leastTaxClaimOptimizesDonationsPastRegularTaxUnderMinimumTax() {
        var income = EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .capitalGains(Money.of("4643.67"))
                .eligibleDividends(Money.of("655.92"))
                .investmentIncome(Money.of("188.26"))
                .foreignIncome(Money.of("884.81"))
                .foreignTaxPaid(Money.of("4.01"))
                .netCapitalLosses(NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), Money.of("1560.09"))))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of("783.53")))
                .donations(Money.of("4313.78"))
                .netCapitalLossDeduction(Money.of("114.83"))
                .nonCapitalLossDeduction(Money.of("783.53"))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .capitalGains(Money.of("1842.76"))
                        .eligibleDividends(Money.of("375.31"))
                        .otherIncome(Money.of("804.10"))
                        .foreignIncome(Money.of("352.41"))
                        .individualWhoseDeathIsThatDeath(true)
                        .dividendsDesignated(true)
                        .build()))
                .build();
        var inflation = InflationIndex.of(YEAR, Rate.ZERO);

        var searched = engine.graduatedRateEstate(YEAR, income, inflation);

        Money limit = Money.of("1278.19");
        assertThat(searched.donationsClaimed().plus(searched.donationsCarriedForward()))
                .isEqualTo(income.donations());
        assertThat(searched.donationsClaimed()).isEqualTo(Money.of("1278.17"));
        assertThat(searched.warnings()).isEmpty();
        Money least = searched.totalTax();
        // Tax is strictly higher one cent below, equal from the chosen cent to the limit, and no whole-dollar sample
        // or nearby cent beats it.
        assertThat(taxAtClaim(income, inflation, Money.of("1278.16"))).isGreaterThan(least);
        for (Money claim = Money.of("1273.00"); !claim.isGreaterThan(limit); claim = claim.plus(Money.CENT)) {
            Money tax = taxAtClaim(income, inflation, claim);
            assertThat(tax).isGreaterThanOrEqualTo(least);
            if (claim.isLessThan(searched.donationsClaimed())) {
                assertThat(tax).isGreaterThan(least);
            }
        }
        for (Money claim = Money.ZERO; claim.isLessThan(limit); claim = claim.plus(Money.DOLLAR)) {
            assertThat(taxAtClaim(income, inflation, claim)).isGreaterThan(least);
        }
    }

    /**
     * s. 127.531(c) on a top-rate trust with capital gains (AMT adjusted taxable income exceeds regular taxable
     * income): $10,000 of capital gains ($5,000 taxable, $10,000 AMT adjusted taxable income) and $6,000 of gifts
     * (75% limit $3,750). Regular federal tax on taxable income is $1,650 (33% of $5,000); gross minimum amount is
     * $2,050 (20.5% of $10,000). A gift claim of $3,750 gives an uncapped s. 118.1(3) formula credit of $1,199.50
     * (14% of $200 + 33% of $3,550), which is below $1,650; with $4,000 of non-capital losses claimed, regular taxable
     * income is $1,000 (regular tax $330) while AMT adjusted taxable income is $8,000 (50% of non-capital loss
     * disallowed; gross minimum amount $1,640). Claiming $3,750 caps Schedule 11 line 17 at $330, but s. 127.531(c)
     * allows 4/5 of the uncapped $1,199.50 ($959.60) against minimum tax, leaving minimumAmount $680.40 instead of
     * $1,376.00, and Ontario's s. 19.2 additional tax falls accordingly. {@code LEAST_TAX} claims the full $3,750
     * rather than stalling at $1,115.16 where regular tax hits nil.
     */
    @Test
    void minimumTaxDonationCreditIsUncappedByRegularTaxAndLeastTaxSearchesPastRegularTax() {
        var income = EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .capitalGains(Money.of(10_000))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(4_000)))
                .nonCapitalLossDeduction(Money.of(4_000))
                .donations(Money.of(6_000))
                .build();
        var inflation = InflationIndex.of(YEAR, Rate.ZERO);

        var searched = engine.graduatedRateEstate(YEAR, income, inflation);

        assertThat(searched.donationsClaimed()).isEqualTo(Money.of("3749.99"));
        assertThat(searched.federalTaxOnTaxableIncome()).isEqualTo(Money.of(330));
        assertThat(searched.federalDonationCredit()).isEqualTo(Money.of(330));
        assertThat(searched.minimumTax().minimumAmount()).isEqualTo(Money.of("680.40"));
        assertThat(searched.federalTax()).isEqualTo(Money.of("680.40"));
        // Ontario s. 19.2: 5.05 / 20.5 * $680.40 = $167.61, plus 56% surtax $93.86 = $261.47.
        assertThat(((OntarioEstateTaxAmounts) searched.provincial()).additionalTax())
                .isEqualTo(Money.of("261.47"));
        assertThat(searched.warnings()).isEmpty();

        // Stopping at $1,115.16 (where regular federal tax hits nil) would leave far higher AMT and total tax.
        var atRegularCap = engine.graduatedRateEstate(
                YEAR,
                income.toBuilder()
                        .donationsClaimed(new Claim.Given(Money.of("1115.16")))
                        .build(),
                inflation);
        assertThat(atRegularCap.minimumTax().minimumAmount()).isEqualTo(Money.of("1376.00"));
        assertThat(searched.totalTax()).isLessThan(atRegularCap.totalTax());
    }

    /**
     * When uncapped s. 127.531(c) donation credits drive minimumAmount to nil mid-range, {@code LEAST_TAX} stops at the
     * first cent where tax hits nil and closes the remaining plateau without exhausting evaluations.
     */
    @Test
    void leastTaxClaimStopsAtFirstCentWhereMinimumAmountHitsZero() {
        var income = EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .investmentIncome(Money.of(10_000))
                .capitalGains(Money.of(10_000))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(14_000)))
                .nonCapitalLossDeduction(Money.of(14_000))
                .donations(Money.of(11_000))
                .build();
        var inflation = InflationIndex.of(YEAR, Rate.ZERO);

        var searched = engine.graduatedRateEstate(YEAR, income, inflation);

        Money limit = Money.of(11_000);
        Money chosen = searched.donationsClaimed();
        Money least = searched.totalTax();
        assertThat(chosen).isGreaterThan(Money.ZERO).isLessThan(limit);
        assertThat(searched.minimumTax().minimumAmount()).isEqualTo(Money.ZERO);
        assertThat(least).isEqualTo(Money.ZERO);
        assertThat(searched.warnings()).isEmpty();
        // Strictly positive tax one cent below, zero across a neighborhood above, and no dollar step below hits zero.
        assertThat(taxAtClaim(income, inflation, chosen.minus(Money.CENT))).isGreaterThan(Money.ZERO);
        Money low = chosen.minus(Money.of(5)).atLeastZero();
        Money high = chosen.plus(Money.of(5)).min(limit);
        for (Money claim = low; !claim.isGreaterThan(high); claim = claim.plus(Money.CENT)) {
            Money tax = taxAtClaim(income, inflation, claim);
            if (claim.isLessThan(chosen)) {
                assertThat(tax).isGreaterThan(Money.ZERO);
            } else {
                assertThat(tax).isEqualTo(Money.ZERO);
            }
        }
        for (Money claim = Money.ZERO; claim.isLessThan(chosen); claim = claim.plus(Money.of(25))) {
            assertThat(taxAtClaim(income, inflation, claim)).isGreaterThan(Money.ZERO);
        }
        assertThat(taxAtClaim(income, inflation, limit)).isEqualTo(Money.ZERO);
    }

    private Money taxAtClaim(EstateIncome income, InflationIndex inflation, Money claim) {
        return engine.graduatedRateEstate(
                        YEAR,
                        income.toBuilder()
                                .donationsClaimed(new Claim.Given(claim))
                                .build(),
                        inflation)
                .totalTax();
    }

    /**
     * An alter ego trust before the year of the death s. 104(4)(a) fixes: $11,000 of interest, $1,000 of it Sam's under
     * s. 75(2) (no income of the trust's), $4,000 paid to Alex, whose death it is, and $3,000 to Sam. s. 104(6)(b)'s A
     * is the $7,000 of the trust's income payable; B(i)(A) the $3,000 payable to a beneficiary other than Alex. The
     * trust deducts $4,000 of its own $10,000: net income $6,000, Sam's slip still the $3,000 paid.
     */
    @Test
    void anAlterEgoTrustDeductsOnlyWhatsPayableToTheIndividualWhoseDeathItIs() {
        var income = EstateIncome.builder()
                .rates(TrustRates.TOP)
                .province(Province.ON)
                .investmentIncome(Money.of(11_000))
                .lifetimeBenefitBeforeDeath(true)
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(4_000))
                                .build(),
                        EstateAllocation.builder()
                                .name("Sam")
                                .otherIncome(Money.of(3_000))
                                .individualWhoseDeathIsThatDeath(false)
                                .build(),
                        EstateAllocation.builder()
                                .name("Sam")
                                .otherIncome(Money.of(1_000))
                                .individualWhoseDeathIsThatDeath(false)
                                .deemedIncomeOfThePerson(true)
                                .build()))
                .build();

        var tax = engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(tax.netIncome()).isEqualTo(Money.of(6_000));
        assertThat(tax.taxableIncome()).isEqualTo(Money.of(6_000));
        assertThat(tax.slips())
                .extracting(EstateT3Slip::otherIncome)
                .containsExactly(Money.of(4_000), Money.of(3_000), Money.of(1_000));
    }

    /**
     * $3,000 of interest, $1,000 of it Sam's under s. 75(2), line 29 given as $500: what s. 75(2) makes a contributor's
     * is no income of the trust's, so line 29 can't leave any of it with the trust.
     */
    @Test
    void lineTwentyNineBelowWhatSection752MakesTheContributorsIsRefused() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of(3_000))
                .incomeAllocations(Money.of(500))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Sam")
                        .otherIncome(Money.of(1_000))
                        .deemedIncomeOfThePerson(true)
                        .build()))
                .build();

        assertThatThrownBy(() -> engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("incomeAllocations"));
    }

    /**
     * $10,000 of interest all paid to Alex, $6,000 of non-capital losses, line 29 given as $4,000 under
     * MOST_THE_LOSSES_CAN_USE: with line 29 given, line 28 designates nothing (the $6,000 line 29 leaves is the trust's
     * already, s. 104(6)(b) "the amount that the trust claims"). Net income $10,000 - $4,000 = $6,000, line 34 the
     * $6,000 of losses, taxable income nil.
     */
    @Test
    void lineTwentyEightDesignatesNothingWhereLineTwentyNineIsGiven() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .investmentIncome(Money.of(10_000))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(6_000)))
                .incomeAllocations(Money.of(4_000))
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .otherIncome(Money.of(10_000))
                        .build()))
                .policy(T3Policy.DEFAULT.withAmountsDesignated(T3Policy.AmountsDesignated.MOST_THE_LOSSES_CAN_USE))
                .build();

        var tax = engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(tax.incomeDesignated()).isEqualTo(Money.ZERO);
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of(4_000));
        assertThat(tax.netIncome()).isEqualTo(Money.of(6_000));
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of(6_000));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
    }

    /**
     * Line 28 given as $5,000 of taxable capital gains with line 35 left out: $10,000 of gains ($5,000 taxable) all paid
     * to Alex, beside $1,000 of interest Sam's under s. 75(2), $5,000 of net capital losses of 2024. Kept by the
     * designation, the $5,000 is what line 35 then takes whole, leaving no net taxable capital gains (s. 104(21.3)), so
     * s. 104(13.2)'s C has no room under s. 104(21)(d)'s D: refused.
     */
    @Test
    void gainsDesignatedThatTheLossesThenAbsorbAreRefused() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(10_000))
                .investmentIncome(Money.of(1_000))
                .netCapitalLosses(NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), Money.of(5_000))))
                .amountsDesignated(EstateIncome.Designations.builder()
                        .income(Money.ZERO)
                        .taxableCapitalGains(Money.of(5_000))
                        .build())
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .capitalGains(Money.of(10_000))
                                .build(),
                        EstateAllocation.builder()
                                .name("Sam")
                                .otherIncome(Money.of(1_000))
                                .deemedIncomeOfThePerson(true)
                                .build()))
                .build();

        assertThatThrownBy(() -> engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("amountsDesignated.taxableCapitalGains"));
    }

    /**
     * $1,000 of foreign income (no foreign tax) all paid to Alex, $400 of non-capital losses, line 28 given as $400 of
     * income: s. 104(13.1) takes it off Alex's foreign income (gains and other income first, none here), so his box 25
     * is $600 and the trust keeps $400 of foreign income, its net income, which line 34 takes to nil. Line 29 is line 27
     * less line 28, $600.
     */
    @Test
    void incomeDesignatedComesOffTheForeignIncomePaidOut() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .foreignIncome(Money.of(1_000))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(400)))
                .amountsDesignated(EstateIncome.Designations.builder()
                        .income(Money.of(400))
                        .taxableCapitalGains(Money.ZERO)
                        .build())
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .foreignIncome(Money.of(1_000))
                        .build()))
                .build();

        var tax = engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(tax.slips().getFirst().foreignIncome()).isEqualTo(Money.of(600));
        assertThat(tax.incomeDesignated()).isEqualTo(Money.of(400));
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of(600));
        assertThat(tax.netIncome()).isEqualTo(Money.of(400));
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of(400));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
    }

    /**
     * $1,000 of non-eligible dividends all paid to Alex, $460 of non-capital losses, line 28 given as $400 of income: s.
     * 104(13.1) takes it off his non-eligible dividends, so his box 23 is $600 and the trust keeps $400 of them, grossed
     * up 15% (s. 82(1)(b)), $460 of net income, which line 34 takes to nil.
     */
    @Test
    void incomeDesignatedComesOffTheNonEligibleDividendsPaidOut() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .nonEligibleDividends(Money.of(1_000))
                .nonCapitalLosses(Map.of(LocalDate.parse("2024-12-31"), Money.of(460)))
                .amountsDesignated(EstateIncome.Designations.builder()
                        .income(Money.of(400))
                        .taxableCapitalGains(Money.ZERO)
                        .build())
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .nonEligibleDividends(Money.of(1_000))
                        .build()))
                .build();

        var tax = engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(tax.slips().getFirst().nonEligibleDividends()).isEqualTo(Money.of(600));
        assertThat(tax.netIncome()).isEqualTo(Money.of(460));
        assertThat(tax.nonCapitalLossDeduction()).isEqualTo(Money.of(460));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
    }

    /**
     * Line 28 given as $500 of taxable capital gains where the only gains paid out, $2,000, are Sam's under s. 75(2)
     * (the trust's $10,000 of its own kept), $1,000 of interest paid to Alex: s. 104(21)'s designation is of gains paid
     * to a beneficiary of the trust's own, so s. 104(13.2) has none to share: refused.
     */
    @Test
    void gainsDesignatedWithNoneOfTheTrustsPaidOutAreRefused() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(12_000))
                .investmentIncome(Money.of(1_000))
                .amountsDesignated(EstateIncome.Designations.builder()
                        .income(Money.ZERO)
                        .taxableCapitalGains(Money.of(500))
                        .build())
                .allocations(List.of(
                        EstateAllocation.builder()
                                .name("Alex")
                                .otherIncome(Money.of(1_000))
                                .build(),
                        EstateAllocation.builder()
                                .name("Sam")
                                .capitalGains(Money.of(2_000))
                                .deemedIncomeOfThePerson(true)
                                .build()))
                .build();

        assertThatThrownBy(() -> engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("amountsDesignated.taxableCapitalGains"));
    }

    /**
     * $10,000 of capital gains ($5,000 taxable) all paid to Alex, line 35 given as the $5,000 of 2024 net capital losses,
     * line 28 given as $1,000 of taxable capital gains and $5,000 of income: line 35 leaves no net taxable capital gains
     * (s. 104(21.3)), so s. 104(13.2)'s part has no room, and s. 104(13.1)'s is at most the $5,000 s. 104(6) deducts less
     * the $1,000: both refused.
     */
    @Test
    void gainsDesignatedPastALineThirtyFiveGivenAreRefusedWithTheIncome() {
        var income = EstateIncome.builder()
                .province(Province.ON)
                .capitalGains(Money.of(10_000))
                .netCapitalLosses(NetCapitalLosses.of(Map.of(LocalDate.parse("2024-12-31"), Money.of(5_000))))
                .netCapitalLossDeduction(Money.of(5_000))
                .amountsDesignated(EstateIncome.Designations.builder()
                        .income(Money.of(5_000))
                        .taxableCapitalGains(Money.of(1_000))
                        .build())
                .allocations(List.of(EstateAllocation.builder()
                        .name("Alex")
                        .capitalGains(Money.of(10_000))
                        .build()))
                .build();

        assertThatThrownBy(() -> engine.graduatedRateEstate(YEAR, income, InflationIndex.of(YEAR, Rate.ZERO)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "amountsDesignated.taxableCapitalGains", "amountsDesignated.income"));
    }

    /**
     * Schedule 12's carryover (s. 120.2(1)(a): "the 7 taxation years immediately preceding") for 2026: 2018's $100 is past the
     * seven years, 2020's nil is nothing, 2025's $200 is claimable, and 2026's own $300 is no preceding year's.
     */
    @Test
    void theCarryoverIsOfTheSevenPrecedingYears() {
        var federal = federalTables.forYear(YEAR, InflationIndex.of(YEAR, Rate.ZERO));

        var pool = T3Schedule12.CarryoverPool.of(
                federal,
                TrustTaxationYears.calendar(YEAR),
                Map.of(
                        LocalDate.parse("2018-12-31"),
                        Money.of(100),
                        LocalDate.parse("2020-12-31"),
                        Money.ZERO,
                        LocalDate.parse("2025-12-31"),
                        Money.of(200),
                        LocalDate.parse("2026-12-31"),
                        Money.of(300)));

        assertThat(pool.claimable()).containsExactly(entry(LocalDate.parse("2025-12-31"), Money.of(200)));
        assertThat(pool.claimableTotal()).isEqualTo(Money.of(200));
        assertThat(pool.expiredBefore()).isEqualTo(Money.of(100));
    }

    /**
     * Line 35 converts prior-year net capital losses unrounded ({@code A × B / C}) across loss years before rounding
     * once to the cent (s. 111(1.1)(a)), and exhausting the rounded limit absorbs all balances without stranding a
     * rounding cent.
     */
    @Test
    void lineThirtyFiveSumsUnroundedAcrossLossYearsWithoutStrandingACent() {
        var twoThirdsFrom2026 = LawChanges.builder()
                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                        .from(YEAR)
                        .rate(Rate.of(BigDecimal.valueOf(2).divide(BigDecimal.valueOf(3), Money.MC)))
                        .lowerRateUpTo(Money.ZERO)
                        .build())
                .build();
        // Two $1.00 balances at 1/2 converted to 2/3: $1.3333... each -> per-balance rounding $2.66, unrounded sum
        // $2.67.
        var roundUp = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .capitalGains(Money.of(1_000))
                        .netCapitalLosses(NetCapitalLosses.of(Map.of(
                                LocalDate.parse("2024-12-31"),
                                Money.DOLLAR,
                                LocalDate.parse("2025-12-31"),
                                Money.DOLLAR)))
                        .lawChanges(twoThirdsFrom2026)
                        .build(),
                InflationIndex.of(YEAR, Rate.ZERO));
        assertThat(roundUp.netCapitalLossDeduction()).isEqualTo(Money.of("2.67"));
        assertThat(roundUp.netCapitalLosses()).isEmpty();

        var thirtyPercentFrom2026 = LawChanges.builder()
                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                        .from(YEAR)
                        .rate(Rate.of("0.3"))
                        .lowerRateUpTo(Money.ZERO)
                        .build())
                .build();
        // $0.04 + $0.05 at 1/2 converted to 3/10: $0.09 × 0.60 = $0.054 -> rounds down to $0.05 yet exhausts both
        // pools.
        var roundDown = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .capitalGains(Money.of(1_000))
                        .netCapitalLosses(NetCapitalLosses.of(Map.of(
                                LocalDate.parse("2024-12-31"),
                                Money.of("0.04"),
                                LocalDate.parse("2025-12-31"),
                                Money.of("0.05"))))
                        .lawChanges(thirtyPercentFrom2026)
                        .build(),
                InflationIndex.of(YEAR, Rate.ZERO));
        assertThat(roundDown.netCapitalLossDeduction()).isEqualTo(Money.of("0.05"));
        assertThat(roundDown.netCapitalLosses()).isEmpty();
    }
}
