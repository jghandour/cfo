package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.plan;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Yields;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.Year;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/**
 * The passive income planner at whole cases worked by hand from the law before the engine ran, each with its working:
 * this year's passive income grinding next year's federal business limit (ITA s. 125(5.1)), the levels the planner
 * tries and what each costs. The corporate tax model doesn't run the planner, so these are its only worked cases beside
 * the published examples. The rates are {@code tax/corporate/2026/federal.json}'s (s. 123(1), 124(1), 125(1.1),
 * 123.4(2), 125(5.1)(b), 89(1) "general rate income pool") and {@code on.json}'s (the 2.2% small business rate from July
 * 2026: Taxation Act, 2007 s. 31(4)); Ontario doesn't grind its limit by passive income. Each asserts the figures its
 * working gives.
 */
class PassiveIncomeWorkedExamplesTest implements WithAssertions {

    private static PassiveIncomePlanner.PassiveIncomeRequest.PassiveIncomeRequestBuilder interest(String interest) {
        return PassiveIncomePlanner.PassiveIncomeRequest.builder()
                .year(Year.of(2026))
                .activeBusinessIncome(money("500000"))
                .investmentIncome(CorporateInvestmentIncome.builder()
                        .interest(money(interest))
                        .build());
    }

    /** Each level's adjusted aggregate investment income, next year's line 426, its tax, extra tax and GRIP added. */
    private ListAssert<Tuple> assertLevels(PassiveIncomePlanner.PassiveIncomePlan plan) {
        return assertThat(plan.levels().stream()
                .map(l -> tuple(
                        l.adjustedAggregateInvestmentIncome(),
                        l.businessLimit(),
                        l.businessTax(),
                        l.extraTax(),
                        l.gripAdded()))
                .toList());
    }

    private Tuple level(String income, String limit, String tax, String extra, String grip) {
        return tuple(money(income), money(limit), money(tax), money(extra), money(grip));
    }

    /**
     * CRA's Example 1 (ABC Company, $75,000 of adjusted aggregate investment income, its business limit $375,000) as the
     * planner's: this year's $75,000 of interest, all income from property, so Schedule 7's line 745 is $75,000, and
     * $500,000 of next year's active business income. Next year's line 417 is $75,000, line 422 5 × ($75,000 − $50,000)
     * = $125,000, line 426 $500,000 − $125,000 = $375,000; the reduction's threshold $50,000.
     *
     * <p>The limit is gone at $50,000 + $500,000 / 5 = $150,000. The levels are $50,000 to $150,000 by $10,000, and this
     * year's $75,000: at each, L = $500,000 − 5 × (AAII − $50,000); federal 9% on L and 15% on the rest, Ontario 2.2% on
     * all of it, so the tax is 0.09 L + 0.15 ($500,000 − L) + $11,000 ($56,000 at $50,000, $63,500 here, $86,000 at
     * $150,000), the extra tax 6% of the income past L ($7,500 here) and the GRIP added 72% of it ($90,000 here).
     */
    @Test
    void crasExampleOneAsThePlannersLevels() {
        var plan = plan(interest("75000").build());

        assertThat(plan.schedule7().adjustedAggregateInvestmentIncome()).isEqualTo(money("75000"));
        assertThat(plan.businessLimit().adjustedAggregateInvestmentIncome()).isEqualTo(money("75000"));
        assertThat(plan.businessLimit().reduction()).isEqualTo(money("125000"));
        assertThat(plan.businessLimit().reducedBusinessLimit()).isEqualTo(money("375000"));
        assertThat(plan.threshold()).isEqualTo(money("50000"));
        assertThat(plan.eliminatedAt()).isEqualTo(money("150000"));
        assertThat(plan.extraTax()).isEqualTo(money("7500"));
        assertThat(plan.levels().stream()
                        .map(PassiveIncomePlanner.PassiveIncomePlan.Level::adjustedAggregateInvestmentIncome)
                        .toList())
                .containsExactlyInAnyOrder(
                        money("50000"),
                        money("60000"),
                        money("70000"),
                        money("75000"),
                        money("80000"),
                        money("90000"),
                        money("100000"),
                        money("110000"),
                        money("120000"),
                        money("130000"),
                        money("140000"),
                        money("150000"));
        assertThat(plan.levels().stream()
                        .filter(PassiveIncomePlanner.PassiveIncomePlan.Level::current)
                        .map(PassiveIncomePlanner.PassiveIncomePlan.Level::adjustedAggregateInvestmentIncome)
                        .toList())
                .containsExactly(money("75000"));
        assertLevels(plan)
                .contains(
                        level("50000", "500000", "56000", "0", "0"),
                        level("75000", "375000", "63500", "7500", "90000"),
                        level("150000", "0", "86000", "30000", "360000"));
    }

    /**
     * The taxable capital grind beside the passive one: $500,000 of active business income, $30,000,000 of taxable
     * capital and $120,000 of passive income. s. 125(5.1) takes the greater of the two grinds, each on the whole $500,000:
     * the taxable capital's is $500,000 × ($30M − $10M) / $40M = $250,000, the passive one $5 a dollar over $50,000. So
     * the limit is $250,000 up to $100,000 of passive income, then falls $50,000 a $10,000 and is gone at $150,000; at
     * $120,000, $500,000 − 5 × $70,000 = $150,000.
     *
     * <p>2027's tax at $250,000 of small business income: federal 38% × $500,000 − the 10% abatement $50,000 − 19% ×
     * $250,000 − 13% × $250,000 = $60,000; Ontario 2.2% × $250,000 + 11.5% × $250,000 = $34,250: $94,250. Each $50,000
     * the passive grind moves to the general rate costs the federal 19% − 13% = 6%, $3,000: at $120,000, $6,000.
     */
    @Test
    void theTaxableCapitalGrindBesideThePassiveOne() {
        var plan = plan(interest("120000").taxableCapital(money("30000000")).build());

        assertThat(plan.businessLimit().taxableCapitalReduction()).isEqualTo(money("250000"));
        assertThat(plan.businessLimit().reducedBusinessLimit()).isEqualTo(money("150000"));
        assertThat(plan.eliminatedAt()).isEqualTo(money("150000"));
        assertThat(plan.extraTax()).isEqualTo(money("6000"));
        assertThat(plan.levels().stream()
                        .map(l -> tuple(l.adjustedAggregateInvestmentIncome(), l.businessLimit(), l.businessTax()))
                        .toList())
                .contains(
                        tuple(money("50000"), money("250000"), money("94250")),
                        tuple(money("100000"), money("250000"), money("94250")),
                        tuple(money("120000"), money("150000"), money("100250")),
                        tuple(money("150000"), Money.ZERO, money("109250")));
    }

    /**
     * The grind's cost once the business income is paid out, at the shareholder's 2027 top-bracket rates in Ontario
     * (eligible 39.3435%, non-eligible 48.8902%: the marginal rates' bands, {@code tax/personal/2026/federal.json} and
     * {@code on.json}, Ontario's non-eligible credit 1.9863% from 2027, Taxation Act, 2007 s. 19.1).
     *
     * <ul>
     *   <li>Next year's $500,000 of business income, all within the limit with no grind: federal 9%, $45,000, Ontario
     *       2.2%, $11,000; no GRIP added.
     *   <li>$100,000 of passive income takes 5 × $50,000 off the federal limit, leaving $250,000. The $250,000 shifted
     *       pays federal 15% instead of 9% (+$15,000); Ontario's 2.2% stays on all $500,000. The GRIP adds 72% of the
     *       $250,000 of full rate taxable income: $180,000.
     *   <li>After personal tax: the $15,000 isn't paid out, saving its non-eligible dividend tax, and $180,000 of
     *       dividends go out eligible instead of non-eligible: $15,000 × (1 − 48.8902%) − $180,000 × (48.8902% −
     *       39.3435%) = $7,666.47 − $17,184.06 = −$9,517.59. The grind saves money once paid out.
     *   <li>Each level is the same per dollar shifted (S): 6% × S × 51.1098% − 72% × S × 9.5467% = −3.807036% of S, so
     *       −$1,903.52 at $60,000 of passive income (S = $50,000) up to −$19,035.18 at $150,000 (S = $500,000); none at
     *       $50,000.
     * </ul>
     */
    @Test
    void theGrindsCostAfterPersonalTax() {
        var plan = plan(interest("100000")
                .shareholderRates(PassiveIncomePlanner.PassiveIncomeRequest.ShareholderRates.builder()
                        .eligibleDividendRate(Rate.of("0.393435"))
                        .nonEligibleDividendRate(Rate.of("0.488902"))
                        .build())
                .build());

        assertThat(plan.businessLimit().reducedBusinessLimit()).isEqualTo(money("250000"));
        assertThat(plan.extraTax()).isEqualTo(money("15000"));
        assertThat(plan.extraTaxAfterPersonalTax()).isEqualTo(money("-9517.59"));
        assertLevels(plan).contains(level("100000", "250000", "71000", "15000", "180000"));
        assertThat(plan.levels().stream()
                        .map(l -> tuple(l.adjustedAggregateInvestmentIncome(), l.extraTaxAfterPersonalTax()))
                        .toList())
                .contains(
                        tuple(money("50000"), Money.ZERO),
                        tuple(money("60000"), money("-1903.52")),
                        tuple(money("100000"), money("-9517.59")),
                        tuple(money("150000"), money("-19035.18")));
    }

    @Test
    void validationRefusesInvalidPortfolioAndYearBeforeFirstStoredTable() {
        var badPortfolio = PassiveIncomePlanner.PassiveIncomeRequest.builder()
                .year(Year.of(2026))
                .portfolio(PassiveIncomePlanner.PassiveIncomeRequest.Portfolio.builder()
                        .balance(money("1000000"))
                        .yields(Yields.builder().interestRate(Rate.of("-0.01")).build())
                        .build())
                .build();
        assertThatThrownBy(() -> plan(badPortfolio))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactlyInAnyOrder(
                                        new ValidationError(
                                                "portfolio.yields.interestRate", "must be greater than or equal to 0"),
                                        new ValidationError("activeBusinessIncome", "must not be null")));

        var earlyYear = PassiveIncomePlanner.PassiveIncomeRequest.builder()
                .year(Year.of(2025))
                .activeBusinessIncome(money("500000"))
                .portfolio(PassiveIncomePlanner.PassiveIncomeRequest.Portfolio.builder()
                        .balance(money("2000000"))
                        .yields(Yields.builder()
                                .interestRate(Rate.of("0.01"))
                                .eligibleDividendRate(Rate.of("0.02"))
                                .capitalGainsRate(Rate.of("0.02"))
                                .build())
                        .build())
                .build();
        assertThatThrownBy(() -> plan(earlyYear))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactly(new ValidationError(
                                        "year", "must be 2026 or later: no earlier year's figures are stored")));
    }
}
