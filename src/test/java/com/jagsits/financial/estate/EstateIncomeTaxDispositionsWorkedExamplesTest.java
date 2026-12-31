package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.calculate;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.estate;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.ontario;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.trust;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.AttributedGain;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.EstateIncomeTax;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Allocation;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Contribution;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.DividendsOnTheShares;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Holding;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Received;
import com.jagsits.financial.personal.tax.EstateT3Slip;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/**
 * The T3 calculator at whole cases worked by hand from the law before the engine ran, each with its working, on what a
 * trust disposes of: its 21-year deemed disposition (ITA s. 104(4)), its distributions at cost or at fair market value
 * (s. 107(2), (2.1), (4.1)) and a loss on one suspended (s. 40(3.4)), the gains s. 75(2) makes a contributor's, and the
 * stop-loss rule on shares wound up or distributed (s. 112(3.2), (3.3), (3.31), (3.32), (6.1); S.C. 2026, c. 3, s.
 * 40(4)). Each trust is an inter vivos trust in Ontario, taxed at the top rates (s. 122(1)(a); Taxation Act, 2007 s.
 * 7.1(1)(a)), with no minimum tax, unless it says otherwise.
 */
class EstateIncomeTaxDispositionsWorkedExamplesTest implements WithAssertions {

    /** Each distribution's property: its name, proceeds, recipient's cost, gain, suspended loss and stop-loss. */
    private ListAssert<Tuple> assertDistributed(EstateIncomeTax response) {
        return assertThat(response.distributions().stream()
                .flatMap(d -> d.properties().stream())
                .map(p -> tuple(p.name(), p.proceeds(), p.cost(), p.gain(), p.suspendedLoss(), p.stopLoss()))
                .toList());
    }

    private Tuple distributed(
            String name, String proceeds, String cost, String gain, String suspendedLoss, String stopLoss) {
        return tuple(name, money(proceeds), money(cost), money(gain), money(suspendedLoss), money(stopLoss));
    }

    /** The deemed disposition's day and each property's proceeds, adjusted cost base, gain and stop-loss. */
    private void assertDeemed(
            EstateIncomeTax response, String date, String proceeds, String adjustedCostBase, String gain, String stop) {
        var deemed = response.findDeemedDisposition().orElseThrow();
        assertThat(deemed.date()).isEqualTo(day(date));
        assertThat(deemed.properties())
                .extracting(
                        p -> p.name(), p -> p.proceeds(), p -> p.adjustedCostBase(), p -> p.gain(), p -> p.stopLoss())
                .containsExactly(tuple("opco", money(proceeds), money(adjustedCostBase), money(gain), money(stop)));
    }

    /** The one winding-up's proceeds, gain and stop-loss. */
    private void assertWoundUp(EstateIncomeTax response, String proceeds, String gain, String stopLoss) {
        assertThat(response.windingUps())
                .extracting(w -> w.name(), w -> w.proceeds(), w -> w.gain(), w -> w.stopLoss())
                .containsExactly(tuple("opco", money(proceeds), money(gain), money(stopLoss)));
    }

    /** The OpCo shares' cost amount at the year's end. */
    private void assertHeldAt(EstateIncomeTax response, String costAmount) {
        assertThat(response.holdings())
                .extracting(h -> h.name(), h -> h.costAmount())
                .containsExactly(tuple("opco", money(costAmount)));
    }

    /** Taxable capital gains and taxable income, then federal, Ontario and total tax at the trusts' top rates. */
    private void assertTax(
            EstateIncomeTax response,
            String taxableCapitalGains,
            String taxableIncome,
            String federal,
            String ontario,
            String total) {
        var tax = response.tax();
        assertThat(tax.taxableCapitalGains()).isEqualTo(money(taxableCapitalGains));
        assertThat(tax.taxableIncome()).isEqualTo(money(taxableIncome));
        assertThat(tax.federalTax()).isEqualTo(money(federal));
        assertThat(ontario(response).tax()).isEqualTo(money(ontario));
        assertThat(tax.totalTax()).isEqualTo(money(total));
        assertThat(tax.minimumTax().additionalTaxes()).isEqualTo(money("0"));
    }

    private static Holding.HoldingBuilder opco(String costAmount) {
        return Holding.builder().name("opco").costAmount(money(costAmount));
    }

    /** 1,000 shares. */
    private static DividendsOnTheShares.DividendsOnTheSharesBuilder shares() {
        return DividendsOnTheShares.builder().shares(BigDecimal.valueOf(1000));
    }

    private static Received.ReceivedBuilder received(String date) {
        return Received.builder().date(day(date));
    }

    /** Part of the OpCo shares to {@code name} on {@code date}, s. 75(2) applied to the trust's property. */
    private static EstateIncomeTaxRequest.Distribution.DistributionBuilder distribution(
            String name, String date, String share) {
        return EstateIncomeTaxRequest.Distribution.builder()
                .name(name)
                .date(day(date))
                .properties(List.of(EstateIncomeTaxRequest.DistributedProperty.builder()
                        .name("opco")
                        .share(Rate.of(share))
                        .build()))
                .subsection75Applied(true);
    }

    private static EstateIncomeTaxRequest.WindingUp windingUp(String date) {
        return EstateIncomeTaxRequest.WindingUp.builder()
                .date(day(date))
                .proceedsOfDisposition(money("100"))
                .build();
    }

    // The 21-year day and distributions

    /**
     * A trust created June 15, 2005 with $100,000 of investment income holds OpCo shares costing $100, worth $60,000 at
     * the end of 2025 and $90,000 at the end of 2026, a quarter received on s. 75(2)'s terms from Pat; on September 30,
     * 2026 it distributes half of them to Sam (Pat neither Sam nor Sam's spouse, and living). s. 104(4)(b): June 15,
     * 2026, the shares deemed disposed of at $60,000 (the end of the year before, the request's convention), a $59,900
     * gain, 25% of it, $14,975.00, Pat's (s. 75(2)). The distribution after the day: s. 107(4.1) applies to the
     * reacquired shares, so s. 107(2.1): proceeds half of $60,000, $30,000.00, Sam's cost $30,000.00, no gain; the
     * other half held at $30,000.00. Taxable capital gains 50% × $44,925 = $22,462.50; taxable income $122,462.50;
     * federal $40,412.63, Ontario $25,141.55, total $65,554.18; adjusted taxable income $144,925, the minimum amount
     * $29,709.63 under the tax.
     */
    @Test
    void theTwentyOneYearDayBeforeADistributionAtValue() {
        var response = calculate(trust().trustCreated(day("2005-06-15"))
                .investmentIncome(money("100000"))
                .holdings(List.of(opco("100")
                        .yearEndValue(money("90000"))
                        .previousYearEndValue(money("60000"))
                        .contributions(List.of(Contribution.builder()
                                .name("pat")
                                .share(Rate.of("0.25"))
                                .build()))
                        .build()))
                .distributions(List.of(distribution("sam", "2026-09-30", "0.5").build())));

        assertDeemed(response, "2026-06-15", "60000", "100", "59900", "0");
        assertThat(response.findDeemedDisposition().orElseThrow().attributedGains())
                .extracting(AttributedGain::name, AttributedGain::amount)
                .containsExactly(tuple("pat", money("14975")));
        assertThat(response.distributions().getFirst().atFairMarketValue()).isTrue();
        assertDistributed(response).containsExactly(distributed("opco", "30000", "30000", "0", "0", "0"));
        assertHeldAt(response, "30000");
        assertTax(response, "22462.50", "122462.50", "40412.63", "25141.55", "65554.18");
        assertThat(response.tax().minimumTax().netAdjustedTaxableIncome()).isEqualTo(money("144925"));
        assertThat(response.tax().minimumTax().minimumAmount()).isEqualTo(money("29709.63"));
    }

    /**
     * A trust created December 31, 2005 with $100,000 of investment income holds OpCo shares costing $1,000, worth
     * $50,000 at the end of 2025 and $80,000 at the end of 2026; on March 31, 2026 it distributes 40% of them to Sam, no
     * property received on s. 75(2)'s terms: s. 107(2)(a), proceeds 40% × $1,000 = $400.00, Sam's cost $400.00, no
     * gain. s. 104(4)(b): December 31, 2026, the 60% still held deemed disposed of at 60% × $80,000 = $48,000.00 (the
     * year's end) against $600: a $47,400.00 gain, reacquired at $48,000.00. Taxable capital gains $23,700, taxable
     * income $123,700; federal $40,821.00, Ontario $25,395.61, total $66,216.61; the minimum amount $30,217.00 under it.
     */
    @Test
    void aDistributionAtCostBeforeTheTwentyOneYearDay() {
        var response = calculate(trust().trustCreated(day("2005-12-31"))
                .investmentIncome(money("100000"))
                .holdings(List.of(opco("1000")
                        .yearEndValue(money("80000"))
                        .previousYearEndValue(money("50000"))
                        .build()))
                .distributions(List.of(distribution("sam", "2026-03-31", "0.4")
                        .subsection75Applied(false)
                        .build())));

        assertDistributed(response).containsExactly(distributed("opco", "400", "400", "0", "0", "0"));
        assertDeemed(response, "2026-12-31", "48000", "600", "47400", "0");
        assertHeldAt(response, "48000");
        assertTax(response, "23700", "123700", "40821", "25395.61", "66216.61");
        assertThat(response.tax().minimumTax().minimumAmount()).isEqualTo(money("30217"));
    }

    /**
     * The trust of {@code theTwentyOneYearDayBeforeADistributionAtValue}, its gain all its own, pays Sam $60,000 of
     * gains, $100 past its own $59,900. What's paid as gains is income at its taxable part, $30,000.00, within the
     * trust's income, so s. 104(6)(b) deducts it all (line 29). s. 104(21)(d): the gains designated at most the net
     * taxable capital gains, $29,950: box 21 $59,900.00; the $50.00 past them Sam's other income (box 26). Total income
     * $129,950, net and taxable income $99,950.00. Federal 33% × $99,950 = $32,983.50; Ontario 20.53% × $99,950 =
     * $20,519.735, $20,519.74 at the cent; total $53,503.24.
     */
    @Test
    void gainsPaidPastTheTrustsOwnAreTheBeneficiarysOtherIncome() {
        var response = calculate(trust().trustCreated(day("2005-06-15"))
                .investmentIncome(money("100000"))
                .holdings(List.of(opco("100")
                        .yearEndValue(money("90000"))
                        .previousYearEndValue(money("60000"))
                        .build()))
                .allocations(List.of(Allocation.builder()
                        .name("Sam")
                        .capitalGains(money("60000"))
                        .build())));

        assertDeemed(response, "2026-06-15", "60000", "100", "59900", "0");
        assertHeldAt(response, "60000");
        var tax = response.tax();
        assertThat(tax.totalIncome()).isEqualTo(money("129950"));
        assertThat(tax.incomeAllocations()).isEqualTo(money("30000"));
        assertThat(tax.slips())
                .extracting(EstateT3Slip::name, EstateT3Slip::capitalGains, EstateT3Slip::otherIncome)
                .containsExactly(tuple("Sam", money("59900"), money("50")));
        assertThat(tax.taxableIncome()).isEqualTo(money("99950"));
        assertThat(tax.federalTax()).isEqualTo(money("32983.50"));
        assertThat(ontario(response).tax()).isEqualTo(money("20519.74"));
        assertThat(tax.totalTax()).isEqualTo(money("53503.24"));
    }

    /**
     * A trust with $100,000 of investment income and $10,000 of other net capital gains; s. 107(4.1) puts its
     * distributions at fair market value (s. 107(2.1)). To Sam, OpCo's shares, cost amount $60,000, value $20,000:
     * proceeds and Sam's cost $20,000.00, a $40,000 loss; Sam affiliated (a discretionary beneficiary, s.
     * 251.1(4)(d)(i)) and owning them at the 30 days' end (s. 40(3.3)): s. 40(3.4)(a) makes the loss nil, (b) the
     * $40,000.00 the trust's later. To Lee, not affiliated, HoldCo's, cost amount $5,000, value $3,000: a $2,000.00
     * loss. Net capital gains $8,000, taxable $4,000, taxable income $104,000; federal $34,320.00, Ontario $21,351.20,
     * total $55,671.20; the minimum amount $22,140.00 under it.
     */
    @Test
    void aLossOnADistributionToAnAffiliatedBeneficiaryIsSuspended() {
        var response = calculate(trust().investmentIncome(money("100000"))
                .capitalGains(money("10000"))
                .distributions(List.of(
                        EstateIncomeTaxRequest.Distribution.builder()
                                .name("sam")
                                .properties(List.of(EstateIncomeTaxRequest.DistributedProperty.builder()
                                        .name("opco")
                                        .costAmount(money("60000"))
                                        .fairMarketValue(money("20000"))
                                        .build()))
                                .subsection75Applied(true)
                                .build(),
                        EstateIncomeTaxRequest.Distribution.builder()
                                .name("lee")
                                .properties(List.of(EstateIncomeTaxRequest.DistributedProperty.builder()
                                        .name("holdco")
                                        .costAmount(money("5000"))
                                        .fairMarketValue(money("3000"))
                                        .build()))
                                .subsection75Applied(true)
                                .affiliated(false)
                                .build())));

        assertDistributed(response)
                .containsExactly(
                        distributed("opco", "20000", "20000", "0", "40000", "0"),
                        distributed("holdco", "3000", "3000", "-2000", "0", "0"));
        assertTax(response, "4000", "104000", "34320", "21351.20", "55671.20");
        assertThat(response.tax().minimumTax().minimumAmount()).isEqualTo(money("22140"));
    }

    // The stop-loss rule on a winding-up

    /**
     * A trust with $100,000 of investment income and $50,000 of other net capital gains holds 1,000 OpCo shares
     * costing $30,100, paid-up capital $100. On June 30, 2026 OpCo winds up: $100 returned and a $20,000 capital
     * dividend (s. 84(2), 83(2)) kept, $20 a share. The shares are disposed of for the $100 (s. 54 (j)): a $30,000 loss.
     * s. 112(3.2)(a): the lesser of $20,000 and $30,000, $20,000; (b) nil: stopLoss $20,000.00, the loss $10,000.00,
     * not suspended (s. 40(3.3)(c)); the holding's cost amount at the year's end $0.00. Net capital gains $40,000,
     * taxable $20,000, taxable income $120,000; federal $39,600.00, Ontario $24,636.00, total $64,236.00; the minimum
     * amount $28,700.00 under it.
     */
    @Test
    void aWindingUpsLossIsLessTheCapitalDividendsOnTheShares() {
        var response = calculate(trust().investmentIncome(money("100000"))
                .capitalGains(money("50000"))
                .holdings(List.of(opco("30100")
                        .dividendsOnTheShares(List.of(shares().received(List.of(received("2026-06-30")
                                        .capitalDividendsPerShare(UnitPrice.of(20))
                                        .build()))
                                .build()))
                        .windingUp(windingUp("2026-06-30"))
                        .build())));

        assertWoundUp(response, "100", "-10000", "20000");
        assertHeldAt(response, "0");
        assertTax(response, "20000", "120000", "39600", "24636", "64236");
        assertThat(response.tax().minimumTax().minimumAmount()).isEqualTo(money("28700"));
    }

    /**
     * A trust with $100,000 of investment income and $50,000.01 of other net capital gains; its 2,000 OpCo shares,
     * acquired at an earlier 21-year day with a $40 a share gain then, are in two parts of 1,000, each with a $20 a
     * share capital dividend kept after it (September 30 and October 31, 2025). On June 30, 2026 they are cancelled for
     * $100 against their $30,100.02 cost: a $30,000.02 loss, $15,000.01 each part's. s. 112(3.3) on each: (a) the lesser
     * of $20,000 and $15,000.01 exceeds ½ × the lesser of $15,000.01 and $40,000, $7,500.005, by $7,500.005; each a
     * working figure, the total written at the cent once: stopLoss $15,000.01, the loss $15,000.01 (the parts each at
     * the cent would make $15,000.02). Net capital gains $35,000.00, taxable $17,500, taxable income $117,500; federal
     * $38,775.00, Ontario $24,122.75, total $62,897.75; the minimum amount $27,675.00 under it.
     */
    @Test
    void theStopLossOfPartsIsWrittenAtTheCentOnce() {
        var response = calculate(trust().investmentIncome(money("100000"))
                .capitalGains(money("50000.01"))
                .holdings(List.of(opco("30100.02")
                        .dividendsOnTheShares(List.of(
                                shares().deemedDispositionGainPerShare(UnitPrice.of(40))
                                        .received(List.of(received("2025-09-30")
                                                .capitalDividendsPerShare(UnitPrice.of(20))
                                                .build()))
                                        .build(),
                                shares().deemedDispositionGainPerShare(UnitPrice.of(40))
                                        .received(List.of(received("2025-10-31")
                                                .capitalDividendsPerShare(UnitPrice.of(20))
                                                .build()))
                                        .build()))
                        .windingUp(windingUp("2026-06-30"))
                        .build())));

        assertWoundUp(response, "100", "-15000.01", "15000.01");
        assertHeldAt(response, "0");
        assertTax(response, "17500", "117500", "38775", "24122.75", "62897.75");
        assertThat(response.tax().minimumTax().minimumAmount()).isEqualTo(money("27675"));
    }

    // A graduated rate estate's first three taxation years (s. 112(3.2)(a)(iii))

    /**
     * Alex died September 15, 2025, with a $24 a share gain on his 1,000 OpCo shares (s. 70(5)); his graduated rate
     * estate took them at $30,100. Its 2026 year is its second. On June 30, 2026 OpCo winds up: $100 returned and a
     * $20,000 capital dividend kept, a $30,000 loss. s. 112(3.2)(a): $20,000 exceeds (iii), ½ × the lesser of $30,000
     * and $24,000, $12,000, by $8,000: stopLoss $8,000.00, the loss $22,000.00. An allowable capital loss of $11,000 and
     * no gain: a net capital loss of $11,000 (s. 111(8)); no tax.
     */
    @Test
    void anEstatesStopLossIsLessHalfTheGainAtDeath() {
        assertEstatesStopLoss(
                calculate(estate(2026, "2025-09-15").holdings(List.of(estatesShares(24, "2026-06-30")))),
                "-22000",
                "8000",
                "11000",
                "2026-12-31");
    }

    /**
     * Alex died June 15, 2025; his estate makes its accounts up to May 31 (s. 249(1)(b), (5)): its years end May 31,
     * 2026, 2027 and 2028, its third, within its 36 months. His gain at death $40 a share. On May 15, 2028 OpCo winds
     * up: a $30,000 loss. s. 112(3.2)(a)(iii), the disposition in its third year and the death after August 11, 2024:
     * ½ × the lesser of $30,000 and $40,000, $15,000; $20,000 exceeds it by $5,000: stopLoss $5,000.00, the loss
     * $25,000.00 (counted as calendar years 2028 would be its fourth, the loss $10,000). A net capital loss of $12,500
     * under May 31, 2028; no tax.
     */
    @Test
    void anEstatesThirdYearIsItsFiscalPeriods() {
        assertEstatesStopLoss(
                calculate(estate(2028, "2025-06-15")
                        .taxYearEnd(day("2028-05-31"))
                        .holdings(List.of(estatesShares(40, "2028-05-15")))),
                "-25000",
                "5000",
                "12500",
                "2028-05-31");
    }

    /**
     * Alex died June 15, 2025; his estate's years are calendar years, January 1 to June 15, 2028 its fourth (its 36
     * months end, s. 249(4.1)). His gain at death $40 a share. On May 15, 2028 OpCo winds up: a $30,000 loss. (iii) is
     * nil, the disposition not in the first three years: stopLoss $20,000.00, the loss $10,000.00. A net capital loss
     * of $5,000; no tax.
     */
    @Test
    void anEstatesFourthYearHasNoGainAtDeath() {
        assertEstatesStopLoss(
                calculate(estate(2028, "2025-06-15")
                        .taxYearEnd(day("2028-06-15"))
                        .holdings(List.of(estatesShares(40, "2028-05-15")))),
                "-10000",
                "20000",
                "5000",
                "2028-06-15");
    }

    /**
     * Alex died June 15, 2024, before August 12, 2024: s. 40(4) of S.C. 2026, c. 3 reads s. 112(3.2)(a)(iii) as before,
     * "the trust's first taxation year", 2024 alone. On May 15, 2025, in the estate's second year, OpCo winds up: a
     * $30,000 loss, (iii) nil: stopLoss $20,000.00, the loss $10,000.00 (a later death would have made it $25,000). A
     * net capital loss of $5,000; no tax.
     */
    @Test
    void anEstateOfADeathBeforeAugust12_2024HasOnlyItsFirstYear() {
        assertEstatesStopLoss(
                calculate(estate(2025, "2024-06-15").holdings(List.of(estatesShares(40, "2025-05-15")))),
                "-10000",
                "20000",
                "5000",
                "2025-12-31");
    }

    /** 1,000 OpCo shares costing $30,100, wound up for $100 with a $20 a share capital dividend kept. */
    private static Holding estatesShares(long gainAtDeathPerShare, String woundUp) {
        return opco("30100")
                .dividendsOnTheShares(List.of(shares().capitalGainAtDeathPerShare(UnitPrice.of(gainAtDeathPerShare))
                        .received(List.of(received(woundUp)
                                .capitalDividendsPerShare(UnitPrice.of(20))
                                .build()))
                        .build()))
                .windingUp(windingUp(woundUp))
                .build();
    }

    private void assertEstatesStopLoss(
            EstateIncomeTax response, String gain, String stopLoss, String netCapitalLoss, String lossYear) {
        assertWoundUp(response, "100", gain, stopLoss);
        assertHeldAt(response, "0");
        assertThat(response.tax().netCapitalLoss()).isEqualTo(money(netCapitalLoss));
        assertThat(response.tax().netCapitalLosses()).containsExactly(Map.entry(day(lossYear), money(netCapitalLoss)));
        assertThat(response.tax().taxableIncome()).isEqualTo(money("0"));
        assertThat(response.tax().totalTax()).isEqualTo(money("0"));
    }

    // The stop-loss rule on a distribution at value

    /**
     * Every case below: a trust with $100,000 of investment income and $50,000 of other net capital gains distributes
     * its OpCo shares (cost amount $60,000, worth $30,000 at the end of 2025, the convention for June 30) to Alex on
     * June 30, 2026, at fair market value (s. 107(4.1), (2.1)): proceeds and Alex's cost $30,000.00, a $30,000 loss
     * before s. 112(3.2).
     */
    private static EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder rollout(
            DividendsOnTheShares onTheShares, boolean affiliated, String share) {
        return trust().investmentIncome(money("100000"))
                .capitalGains(money("50000"))
                .holdings(List.of(opco("60000")
                        .previousYearEndValue(money("30000"))
                        .dividendsOnTheShares(List.of(onTheShares))
                        .build()))
                .distributions(List.of(distribution("alex", "2026-06-30", share)
                        .affiliated(affiliated)
                        .build()));
    }

    /**
     * In 2025 OpCo paid $50 a share, $50,000, which the trust designated under s. 104(19) to HoldCo, a corporate
     * beneficiary: s. 112(3.2)(b)(i) counts it. The loss minus (a) nil and (b) $50,000 leaves no loss, never a gain:
     * stopLoss $30,000.00, the loss nil; Alex affiliated, but s. 40(3.4) takes the loss as s. 112(3.2) deems it: nothing
     * suspended. Held at $0.00. Taxable capital gains $25,000, taxable income $125,000; federal $41,250.00, Ontario
     * $25,662.50, total $66,912.50; the minimum amount $30,750.00 under it.
     */
    @Test
    void dividendsDesignatedToACorporationTakeTheWholeLoss() {
        var response = calculate(rollout(
                shares().received(List.of(received("2025-03-31")
                                .designatedToCorporationsPartnershipsOrTrustsPerShare(UnitPrice.of(50))
                                .build()))
                        .build(),
                true,
                "1"));

        assertDistributed(response).containsExactly(distributed("opco", "30000", "30000", "0", "0", "30000"));
        assertHeldAt(response, "0");
        assertTax(response, "25000", "125000", "41250", "25662.50", "66912.50");
        assertThat(response.tax().minimumTax().minimumAmount()).isEqualTo(money("30750"));
    }

    /**
     * In 2025 OpCo paid a $20 a share capital dividend and a $5 a share taxable dividend, both kept. Alex not
     * affiliated. s. 112(3.2)(a): the lesser of $20,000 and $30,000 − $5,000 ((ii)(A)), $20,000: stopLoss $20,000.00,
     * the loss $10,000.00. Taxable capital gains $20,000, taxable income $120,000; federal $39,600.00, Ontario
     * $24,636.00, total $64,236.00.
     */
    @Test
    void capitalDividendsWithinTheLossLessTheTaxableOnes() {
        var response = calculate(rollout(
                shares().received(List.of(received("2025-09-30")
                                .capitalDividendsPerShare(UnitPrice.of(20))
                                .taxableDividendsPerShare(UnitPrice.of(5))
                                .build()))
                        .build(),
                false,
                "1"));

        assertDistributed(response).containsExactly(distributed("opco", "30000", "30000", "-10000", "0", "20000"));
        assertTax(response, "20000", "120000", "39600", "24636", "64236");
    }

    /**
     * In 2025 OpCo paid a $50 a share taxable dividend, paid out to HoldCo, which closed before December 31, so s.
     * 104(19) couldn't designate it: it stays a taxable dividend received by the trust ((a)(ii)(A)), not one designated
     * to a corporation ((b)); and a $20 a share capital dividend kept. (a): the lesser of $20,000 and $30,000 − $50,000
     * is below nil: nil; stopLoss $0.00, the loss $30,000.00. Taxable capital gains $10,000, taxable income $110,000;
     * federal $36,300.00, Ontario $22,583.00, total $58,883.00.
     */
    @Test
    void taxableDividendsNotDesignatedLeaveTheLossWhole() {
        var response = calculate(rollout(
                shares().received(List.of(received("2025-04-30")
                                .capitalDividendsPerShare(UnitPrice.of(20))
                                .taxableDividendsPerShare(UnitPrice.of(50))
                                .build()))
                        .build(),
                false,
                "1"));

        assertDistributed(response).containsExactly(distributed("opco", "30000", "30000", "-30000", "0", "0"));
        assertTax(response, "10000", "110000", "36300", "22583", "58883");
    }

    /**
     * Half the shares, 500, distributed on June 30, 2026: cost amount $30,000, value $15,000, a $15,000 loss. A $20 a
     * share capital dividend kept in 2025, and another paid that same day: the distribution comes first on its day, so
     * the day's dividend on the shares distributed is Alex's. (a): the lesser of $20 × 500 = $10,000 and $15,000:
     * stopLoss $10,000.00, the loss $5,000.00; the 500 kept held at $30,000.00. Taxable capital gains $22,500, taxable
     * income $122,500; federal $40,425.00, Ontario $25,149.25, total $65,574.25.
     */
    @Test
    void aDividendOnTheDayOfTheDistributionIsTheBeneficiarys() {
        var response = calculate(rollout(
                shares().received(List.of(
                                received("2025-03-31")
                                        .capitalDividendsPerShare(UnitPrice.of(20))
                                        .build(),
                                received("2026-06-30")
                                        .capitalDividendsPerShare(UnitPrice.of(20))
                                        .build()))
                        .build(),
                false,
                "0.5"));

        assertDistributed(response).containsExactly(distributed("opco", "15000", "15000", "-5000", "0", "10000"));
        assertHeldAt(response, "30000");
        assertTax(response, "22500", "122500", "40425", "25149.25", "65574.25");
    }

    /**
     * The shares acquired at an earlier 21-year day with a $40 a share gain then; a $20 a share capital dividend kept
     * after it. s. 112(3.3), in place of (3.2): (a) the lesser of $20,000 and $30,000 exceeds ½ × the lesser of $30,000
     * and $40,000, $15,000, by $5,000: stopLoss $5,000.00, the loss $25,000.00. Taxable capital gains $12,500, taxable
     * income $112,500; federal $37,125.00, Ontario $23,096.25, total $60,221.25.
     */
    @Test
    void sharesAcquiredAtATwentyOneYearDayAreLessHalfItsGain() {
        var response = calculate(rollout(
                shares().deemedDispositionGainPerShare(UnitPrice.of(40))
                        .received(List.of(received("2025-09-30")
                                .capitalDividendsPerShare(UnitPrice.of(20))
                                .build()))
                        .build(),
                false,
                "1"));

        assertDistributed(response).containsExactly(distributed("opco", "30000", "30000", "-25000", "0", "5000"));
        assertTax(response, "12500", "112500", "37125", "23096.25", "60221.25");
    }

    /**
     * The shares owned since January 15, 2024. Received on them: (1) March 31, 2025, a $20 capital dividend kept, 5% or
     * less owned; (2) that day, $5 taxable designated under s. 104(19) to a corporation, less than 5% owned; (3)
     * September 30, 2025, $3 taxable received under s. 84(3), designated to a trust that designates it in turn; (4) that
     * day, a $4 capital dividend kept, the 5% test not established. (3) isn't qualified (s. 112(6.1)(b)). (3.31) leaves
     * (1) out of (a)(i): $4,000. (a)(ii): $30,000 less (2)'s $5,000, $25,000; (a) $4,000. (b)(i): (3.32) leaves (2)
     * out, (3) stays: $3,000. stopLoss $7,000.00, the loss $23,000.00. Net capital gains $27,000, taxable $13,500,
     * taxable income $113,500.
     */
    @Test
    void excludedDividendsAreLeftOutOfTheStopLoss() {
        var response = calculate(rollout(
                shares().received(List.of(
                                received("2025-03-31")
                                        .capitalDividendsPerShare(UnitPrice.of(20))
                                        .ownedSince(day("2024-01-15"))
                                        .fivePercentOrLessOfEachClassOwned(true)
                                        .build(),
                                received("2025-03-31")
                                        .designatedToCorporationsPartnershipsOrTrustsPerShare(UnitPrice.of(5))
                                        .ownedSince(day("2024-01-15"))
                                        .fivePercentOrLessOfEachClassOwned(true)
                                        .lessThanFivePercentOfEachClassOwned(true)
                                        .build(),
                                received("2025-09-30")
                                        .designatedToCorporationsPartnershipsOrTrustsPerShare(UnitPrice.of(3))
                                        .ownedSince(day("2024-01-15"))
                                        .fivePercentOrLessOfEachClassOwned(true)
                                        .lessThanFivePercentOfEachClassOwned(true)
                                        .receivedUnderSubsection84_3(true)
                                        .build(),
                                received("2025-09-30")
                                        .capitalDividendsPerShare(UnitPrice.of(4))
                                        .ownedSince(day("2024-01-15"))
                                        .build()))
                        .build(),
                false,
                "1"));

        assertDistributed(response).containsExactly(distributed("opco", "30000", "30000", "-23000", "0", "7000"));
        assertThat(response.tax().taxableCapitalGains()).isEqualTo(money("13500"));
        assertThat(response.tax().taxableIncome()).isEqualTo(money("113500"));
    }

    /**
     * A trust created June 30, 2005 (its 21-year day June 30, 2026) holds OpCo shares costing $60,000. March 15, 2026:
     * a $10 a share capital dividend kept. June 30: deemed disposed of at their $50,000 value, a $10,000 loss; (3.2):
     * the lesser of $10,000 and $10,000: stopLoss $10,000.00, the loss nil; reacquired at $50,000 with no gain. August
     * 15: an $8 a share capital dividend kept. November 15: all distributed to Alex, not affiliated, at $40,000 (the
     * 2025 year end's): a $10,000 loss. Acquired at the day, so (3.3), counting August's alone: the lesser of $8,000 and
     * $10,000 exceeds ½ × nil by $8,000: stopLoss $8,000.00, the loss $2,000.00. Net capital gains $48,000, taxable
     * $24,000, taxable income $124,000; federal $40,920.00, Ontario $25,457.20, total $66,377.20; the minimum amount
     * $30,340.00 under it.
     */
    @Test
    void theTwentyOneYearDayAndADistributionInOneYearEachTakeTheirOwnDividends() {
        var response = calculate(trust().trustCreated(day("2005-06-30"))
                .investmentIncome(money("100000"))
                .capitalGains(money("50000"))
                .holdings(List.of(opco("60000")
                        .fairMarketValue(money("50000"))
                        .previousYearEndValue(money("40000"))
                        .dividendsOnTheShares(List.of(shares().received(List.of(
                                        received("2026-03-15")
                                                .capitalDividendsPerShare(UnitPrice.of(10))
                                                .build(),
                                        received("2026-08-15")
                                                .capitalDividendsPerShare(UnitPrice.of(8))
                                                .build()))
                                .build()))
                        .build()))
                .distributions(List.of(distribution("alex", "2026-11-15", "1")
                        .affiliated(false)
                        .build())));

        assertDeemed(response, "2026-06-30", "50000", "60000", "0", "10000");
        assertDistributed(response).containsExactly(distributed("opco", "40000", "40000", "-2000", "0", "8000"));
        assertHeldAt(response, "0");
        assertTax(response, "24000", "124000", "40920", "25457.20", "66377.20");
        assertThat(response.tax().minimumTax().minimumAmount()).isEqualTo(money("30340"));
    }
}
