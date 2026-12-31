package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.trust;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.DistributedProperty;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.EstateIncomeTax;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Allocation;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Contribution;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Distribution;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Holding;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.ReceivedFrom;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Slip;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.TrustType;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.WindingUp;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The T3 calculator's own steps, each worked from the provision it names: a holding's winding-up on either side of the
 * year's s. 104(4) day, a distribution at cost or at fair market value (s. 107(2), (4.1)), a slip's boxes as given, and
 * the tables a return reads. The whole returns are its worked examples' (EstateIncomeTaxWorkedExamplesTest and the two
 * beside it).
 */
class EstateIncomeTaxCalculatorTest implements WithAssertions {

    private static WindingUp windingUp(String date, String proceeds) {
        return WindingUp.builder()
                .date(day(date))
                .proceedsOfDisposition(money(proceeds))
                .build();
    }

    /**
     * A trust created March 1, 2005 has its 21-year day on March 1, 2026 (s. 104(4)(b)). A holding wound up on
     * February 1 is gone by the day: its shares, costing $1,000, are cancelled for $1,200, a $200 gain, and the day
     * disposes of nothing of it. A holding wound up on June 30 is still held on the day: deemed disposed of at its
     * $1,500 value against its $1,000 cost, a $500 gain, and reacquired at $1,500, so the $1,400 its winding-up returns
     * is a $100 loss. The trust's gains: $600.
     */
    @Test
    void aWindingUpBeforeTheDeemedDispositionDayLeavesNothingForIt() {
        var result = EstateIncomeTaxTestUtils.calculate(trust().trustCreated(day("2005-03-01"))
                .holdings(List.of(
                        Holding.builder()
                                .name("Before")
                                .costAmount(money("1000"))
                                .windingUp(windingUp("2026-02-01", "1200"))
                                .build(),
                        Holding.builder()
                                .name("After")
                                .costAmount(money("1000"))
                                .fairMarketValue(money("1500"))
                                .windingUp(windingUp("2026-06-30", "1400"))
                                .build()))
                .build());

        var deemed = result.findDeemedDisposition().orElseThrow();
        assertThat(deemed.date()).isEqualTo(day("2026-03-01"));
        assertThat(deemed.properties()).singleElement().satisfies(property -> {
            assertThat(property.name()).isEqualTo("After");
            assertThat(property.proceeds()).isEqualTo(money("1500"));
            assertThat(property.gain()).isEqualTo(money("500"));
            assertThat(property.stopLoss()).isEqualTo(Money.ZERO);
        });
        assertThat(result.windingUps())
                .extracting(w -> w.name(), w -> w.date(), w -> w.proceeds(), w -> w.gain())
                .containsExactly(
                        tuple("Before", day("2026-02-01"), money("1200"), money("200")),
                        tuple("After", day("2026-06-30"), money("1400"), money("-100")));
        assertThat(result.holdings())
                .extracting(h -> h.name(), h -> h.costAmount())
                .containsExactly(tuple("Before", Money.ZERO), tuple("After", Money.ZERO));
        // Half of the $600.
        assertThat(result.tax().taxableCapitalGains()).isEqualTo(money("300"));
    }

    /**
     * s. 107(2), (4.1): land costing $100 and worth $160, a quarter of it received from Alex on s. 75(2)'s terms, goes
     * to a beneficiary at its cost, no gain, unless s. 75(2) applied to property of the trust ((b)); then each part
     * goes at its value unless the beneficiary is "the person ... from whom the particular trust ... received the
     * property" or their spouse ((c)) or that person no longer exists ((d)). To Alex: his quarter at its $25 cost, the
     * rest at its $120 value, proceeds $145, a $45 gain, none of it on his part. To Kit: all at value, a $60 gain,
     * Alex's quarter of it ($15) his. To Kit after Alex's death: his quarter at cost again, a $45 gain. To Jo, from
     * whom the other three quarters came: those at their $75 cost, Alex's quarter at its $40 value, proceeds $115, a
     * $15 gain, all of it on Alex's part and his.
     */
    @Test
    void aDistributionIsAtCostUnlessSection75AppliedAndThePropertyCameFromAnother() {
        var alexs = ReceivedFrom.builder().name("Alex").share(Rate.of("0.25"));
        var result = EstateIncomeTaxTestUtils.calculate(trust().distributions(List.of(
                        distribution("Sam").build(),
                        distribution("Alex", alexs.beneficiaryOrSpouse(true).build())
                                .subsection75Applied(true)
                                .build(),
                        distribution("Kit", alexs.beneficiaryOrSpouse(false).build())
                                .subsection75Applied(true)
                                .build(),
                        distribution("KitAfterAlex", alexs.inExistence(false).build())
                                .subsection75Applied(true)
                                .build(),
                        Distribution.builder()
                                .name("Jo")
                                .subsection75Applied(true)
                                .properties(List.of(EstateIncomeTaxRequest.DistributedProperty.builder()
                                        .name("Land")
                                        .costAmount(money("100"))
                                        .fairMarketValue(money("160"))
                                        .contributions(List.of(Contribution.builder()
                                                .name("Alex")
                                                .share(Rate.of("0.25"))
                                                .build()))
                                        .receivedFrom(List.of(
                                                ReceivedFrom.builder()
                                                        .name("Alex")
                                                        .share(Rate.of("0.25"))
                                                        .build(),
                                                ReceivedFrom.builder()
                                                        .share(Rate.of("0.75"))
                                                        .exactShareGiven(Ratio.of(3, 4))
                                                        .beneficiaryOrSpouse(true)
                                                        .build()))
                                        .build()))
                                .build()))
                .build());

        assertThat(result.distributions())
                .extracting(
                        d -> d.name(),
                        d -> d.atFairMarketValue(),
                        d -> d.properties().getFirst().proceeds(),
                        d -> d.properties().getFirst().gain())
                .containsExactly(
                        tuple("Sam", false, money("100"), Money.ZERO),
                        tuple("Alex", true, money("145"), money("45")),
                        tuple("Kit", true, money("160"), money("60")),
                        tuple("KitAfterAlex", true, money("145"), money("45")),
                        tuple("Jo", true, money("115"), money("15")));
        DistributedProperty partly = result.distributions().get(1).properties().getFirst();
        assertThat(partly.cost()).isEqualTo(money("145"));
        assertThat(result.distributions().get(1).attributedGains()).isEmpty();
        assertThat(result.distributions().get(2).attributedGains())
                .singleElement()
                .satisfies(gain -> {
                    assertThat(gain.name()).isEqualTo("Alex");
                    assertThat(gain.amount()).isEqualTo(money("15"));
                });
        assertThat(result.distributions().get(3).attributedGains()).isEmpty();
        assertThat(result.distributions().get(4).attributedGains())
                .singleElement()
                .satisfies(gain -> assertThat(gain.amount()).isEqualTo(money("15")));
        // The trust keeps $45 of each of the three gains: half of the $135 taxable.
        assertThat(result.tax().taxableCapitalGains()).isEqualTo(money("67.50"));
    }

    /**
     * The warning of slips past the income is of slips given: $1,000 of investment income under $2,000 of carrying
     * charges leaves no income to pay Alex's $500 out of, the slips chosen are nil, and with none given nothing is
     * warned.
     */
    @Test
    void noSlipsGivenNoSlipsWarningThoughTheIncomeIsBelowNil() {
        var result = EstateIncomeTaxTestUtils.calculate(trust().investmentIncome(money("1000"))
                .carryingCharges(money("2000"))
                .allocations(List.of(Allocation.builder()
                        .name("Alex")
                        .otherIncome(money("500"))
                        .build()))
                .build());

        assertThat(result.warnings()).extracting(w -> w.code()).doesNotContain("T3_SLIPS_PAST_THE_INCOME");
    }

    private static Distribution.DistributionBuilder distribution(String name) {
        return distribution(name, null);
    }

    /** Land costing $100 and worth $160, a quarter of it Alex's by s. 75(2), with the part it was received in. */
    private static Distribution.DistributionBuilder distribution(String name, @Nullable ReceivedFrom from) {
        var land = EstateIncomeTaxRequest.DistributedProperty.builder()
                .name("Land")
                .costAmount(money("100"))
                .fairMarketValue(money("160"))
                .contributions(List.of(Contribution.builder()
                        .name("Alex")
                        .share(Rate.of("0.25"))
                        .build()));
        if (from != null) {
            land.receivedFrom(List.of(from));
        }
        return Distribution.builder().name(name).properties(List.of(land.build()));
    }

    /**
     * s. 104(19) designates "a portion" of a dividend, the slip's box 49 saying which: of $1,000 of eligible dividends
     * paid out, a slip giving $600 in box 49 and $400 in box 26 reports those, where with no slip the whole $1,000 is
     * designated.
     */
    @Test
    void aSlipGivenReportsItsBoxes() {
        var paidOut = Allocation.builder().name("Sam").eligibleDividends(money("1000"));

        var designatedWhole = Json.mapper()
                .valueToTree(EstateIncomeTaxTestUtils.calculate(trust().eligibleDividends(money("1000"))
                        .allocations(List.of(paidOut.build()))
                        .build()));
        assertThat(designatedWhole
                        .path("tax")
                        .path("slips")
                        .path(0)
                        .path("eligibleDividends")
                        .decimalValue())
                .isEqualByComparingTo("1000");

        var bySlip = Json.mapper()
                .valueToTree(EstateIncomeTaxTestUtils.calculate(trust().eligibleDividends(money("1000"))
                        .allocations(List.of(paidOut.slip(Slip.builder()
                                        .eligibleDividends(money("600"))
                                        .otherIncome(money("400"))
                                        .build())
                                .build()))
                        .build()));
        var slip = bySlip.path("tax").path("slips").path(0);
        assertThat(slip.path("eligibleDividends").decimalValue()).isEqualByComparingTo("600");
        assertThat(slip.path("otherIncome").decimalValue()).isEqualByComparingTo("400");
    }

    /**
     * s. 112(3.2)(b) on a loss s. 104(4) deems, at the end of its day: a trust created March 1, 2005 holds shares
     * costing $10,000 and worth $6,000 on March 1, 2026, a $4,000 loss. On its 100 shares it designated to a
     * corporation $10 a share on shares owned since March 2, 2025, with 5% or less owned: owned throughout the 365 days
     * that end with the day, so (3.32) leaves the $1,000 out; $5 a share on shares owned since March 3, a day short,
     * which counts; and a life insurance capital dividend of $2 a share ((b)(ii)). $700 comes off: a $3,300 loss.
     */
    @Test
    void aDeemedDispositionsLossIsLessTheDividendsDesignated() {
        var result = EstateIncomeTaxTestUtils.calculate(trust().trustCreated(day("2005-03-01"))
                .holdings(List.of(Holding.builder()
                        .name("OpCo")
                        .costAmount(money("10000"))
                        .fairMarketValue(money("6000"))
                        .dividendsOnTheShares(List.of(EstateIncomeTaxRequest.DividendsOnTheShares.builder()
                                .shares(BigDecimal.valueOf(100))
                                .received(List.of(
                                        EstateIncomeTaxRequest.Received.builder()
                                                .date(day("2026-01-15"))
                                                .designatedToCorporationsPartnershipsOrTrustsPerShare(UnitPrice.of(10))
                                                .fivePercentOrLessOfEachClassOwned(true)
                                                .ownedSince(day("2025-03-02"))
                                                .build(),
                                        EstateIncomeTaxRequest.Received.builder()
                                                .date(day("2026-01-15"))
                                                .designatedToCorporationsPartnershipsOrTrustsPerShare(UnitPrice.of(5))
                                                .fivePercentOrLessOfEachClassOwned(true)
                                                .ownedSince(day("2025-03-03"))
                                                .build(),
                                        EstateIncomeTaxRequest.Received.builder()
                                                .date(day("2026-01-15"))
                                                .lifeInsuranceCapitalDividendsDesignatedPerShare(UnitPrice.of(2))
                                                .build()))
                                .build()))
                        .build()))
                .build());

        var property = result.findDeemedDisposition().orElseThrow().properties().getFirst();
        assertThat(property.stopLoss()).isEqualTo(money("700"));
        assertThat(property.gain()).isEqualTo(money("-3300"));
        assertThat(result.holdings().getFirst().costAmount()).isEqualTo(money("6000"));
    }

    /**
     * s. 75(2) on a winding-up: shares costing $1,000 are cancelled for $1,600, a $600 gain; half the shares were
     * received on s. 75(2)'s terms, so $300 is their contributor's and the trust keeps $300, $150 of it taxable.
     */
    @Test
    void aWindingUpsGainOnPropertySection75ReachesIsItsContributors() {
        var result = EstateIncomeTaxTestUtils.calculate(trust().holdings(List.of(Holding.builder()
                        .name("OpCo")
                        .costAmount(money("1000"))
                        .windingUp(WindingUp.builder()
                                .date(day("2026-06-30"))
                                .proceedsOfDisposition(money("1600"))
                                .contributions(List.of(Contribution.builder()
                                        .name("Alex")
                                        .share(Rate.of("0.5"))
                                        .build()))
                                .build())
                        .build()))
                .build());

        var windingUp = result.windingUps().getFirst();
        assertThat(windingUp.gain()).isEqualTo(money("600"));
        assertThat(windingUp.attributedGains()).singleElement().satisfies(gain -> {
            assertThat(gain.name()).isEqualTo("Alex");
            assertThat(gain.amount()).isEqualTo(money("300"));
        });
        assertThat(result.tax().taxableCapitalGains()).isEqualTo(money("150"));
    }

    /**
     * s. 107(4): an alter ego trust's property goes to anyone but its settlor at fair market value while the settlor
     * lives and in the year that ends on their death; after the death, at cost as any trust's (s. 107(2)).
     */
    @Test
    void anAlterEgoTrustsDistributionToAnotherIsAtValueUntilTheDeath() {
        var alterEgo = EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.ALTER_EGO_TRUST)
                .trustCreated(day("2010-01-01"))
                .settlorDateOfBirth(day("1940-01-01"));
        var toAnother = distribution("Kit").lifetimeBeneficiary(false);

        var alive = EstateIncomeTaxTestUtils.calculate(alterEgo.distributions(
                        List.of(toAnother.build(), distribution("Settlor").build()))
                .build());
        assertThat(alive.distributions())
                .extracting(d -> d.name(), d -> d.atFairMarketValue())
                .containsExactly(tuple("Kit", true), tuple("Settlor", false));

        var yearOfTheDeath =
                EstateIncomeTaxTestUtils.calculate(alterEgo.lifetimeBeneficiaryDateOfDeath(day("2026-06-15"))
                        .taxYearEnd(day("2026-06-15"))
                        .distributions(List.of(toAnother.date(day("2026-06-15")).build()))
                        .build());
        assertThat(yearOfTheDeath.distributions().getLast().atFairMarketValue()).isTrue();

        var afterTheDeath = EstateIncomeTaxTestUtils.calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.ALTER_EGO_TRUST)
                .trustCreated(day("2010-01-01"))
                .settlorDateOfBirth(day("1940-01-01"))
                .lifetimeBeneficiaryDateOfDeath(day("2026-06-15"))
                .distributions(List.of(toAnother.date(day("2026-06-16")).build()))
                .build());
        assertThat(afterTheDeath.distributions().getFirst().atFairMarketValue()).isFalse();
        assertThat(afterTheDeath
                        .distributions()
                        .getFirst()
                        .properties()
                        .getFirst()
                        .gain())
                .isEqualTo(Money.ZERO);
    }

    /** The request's own questions of its year: the lifetime beneficiary's death, the s. 104(4) day, an estate's first years. */
    @Test
    void theRequestsYear() {
        var alterEgo = EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.ALTER_EGO_TRUST)
                .trustCreated(day("2010-01-01"))
                .settlorDateOfBirth(day("1940-01-01"));
        var alive = alterEgo.build();
        var laterDeath =
                alterEgo.lifetimeBeneficiaryDateOfDeath(day("2027-06-30")).build();
        var yearOfTheDeath = alterEgo.lifetimeBeneficiaryDateOfDeath(day("2026-06-15"))
                .taxYearEnd(day("2026-06-15"))
                .build();
        var yearAfter = yearOfTheDeath.withTaxYearEnd(null);
        var family = trust().trustCreated(day("2005-03-01")).build();

        assertThat(alive.isLifetimeBenefitBeforeDeath()).isTrue();
        assertThat(alive.isLifetimeBeneficiaryDeathYear()).isFalse();
        assertThat(laterDeath.isLifetimeBenefitBeforeDeath()).isTrue();
        assertThat(laterDeath.isLifetimeBeneficiaryDeathYear()).isFalse();
        assertThat(yearOfTheDeath.isLifetimeBenefitBeforeDeath()).isTrue();
        assertThat(yearOfTheDeath.isLifetimeBeneficiaryDeathYear()).isTrue();
        assertThat(yearAfter.isLifetimeBenefitBeforeDeath()).isFalse();
        assertThat(yearAfter.isLifetimeBeneficiaryDeathYear()).isFalse();
        assertThat(family.isLifetimeBenefitBeforeDeath()).isFalse();
        assertThat(family.isLifetimeBeneficiaryDeathYear()).isFalse();

        // s. 104(4): the death's day in the year it ends, none in the year after or before; a trust's 21st
        // anniversary; none without the day it was created, nor past the year's end.
        assertThat(alive.findDeemedDispositionDay()).isEmpty();
        assertThat(laterDeath.findDeemedDispositionDay()).isEmpty();
        assertThat(yearOfTheDeath.findDeemedDispositionDay()).contains(day("2026-06-15"));
        assertThat(yearAfter.findDeemedDispositionDay()).isEmpty();
        assertThat(family.findDeemedDispositionDay()).contains(day("2026-03-01"));
        assertThat(trust().build().findDeemedDispositionDay()).isEmpty();
        var estate = EstateIncomeTaxRequest.builder().year(Year.of(2026)).dateOfDeath(day("2025-06-30"));
        assertThat(estate.trustCreated(day("2005-09-01"))
                        .taxYearEnd(day("2026-06-30"))
                        .build()
                        .findDeemedDispositionDay())
                .isEmpty();

        // s. 112(3.2)(a)(iii): a graduated rate estate's first three taxation years, for a death from August 12, 2024.
        var rules = CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                .file();
        var estateRules = EstateIncomeTaxTestUtils.RULES;
        assertThat(estate.build().isInGraduatedRateEstatesFirstYears(rules, estateRules))
                .isTrue();
        assertThat(estate.year(Year.of(2027)).build().isInGraduatedRateEstatesFirstYears(rules, estateRules))
                .isTrue();
        assertThat(estate.year(Year.of(2028))
                        .taxYearEnd(day("2028-06-30"))
                        .build()
                        .isInGraduatedRateEstatesFirstYears(rules, estateRules))
                .isFalse();
        assertThat(estate.year(Year.of(2029))
                        .taxYearEnd(null)
                        .build()
                        .isInGraduatedRateEstatesFirstYears(rules, estateRules))
                .isFalse();
        assertThat(family.isInGraduatedRateEstatesFirstYears(rules, estateRules))
                .isFalse();
    }

    /** What a valid request always has is asked of it plainly; asked of one without it, it says what is missing. */
    @Test
    void whatValidationRequiresIsMissedByName() {
        var bare = EstateIncomeTaxRequest.builder().build();
        assertThatIllegalStateException().isThrownBy(bare::getYear).withMessageContaining("No year");
        assertThatIllegalStateException().isThrownBy(bare::getDateOfDeath).withMessage("No date of death");
        var property = EstateIncomeTaxRequest.DistributedProperty.builder()
                .name("Land")
                .build();
        assertThatIllegalStateException().isThrownBy(property::getCostAmount).withMessage("No costAmount");
        assertThatIllegalStateException()
                .isThrownBy(property::getFairMarketValue)
                .withMessage("No fairMarketValue");
        assertThatIllegalStateException()
                .isThrownBy(() -> Distribution.builder().name("Sam").build().getDate())
                .withMessage("No date");
        var holding = Holding.builder().name("OpCo").costAmount(money("1")).build();
        assertThatIllegalStateException().isThrownBy(holding::getWindingUp).withMessage("Not wound up");
        assertThatIllegalStateException()
                .isThrownBy(() -> holding.getValueOn(day("2026-06-30")))
                .withMessage("No value for 2026-06-30");
        assertThat(holding.withYearEndValue(money("5")).getValueOn(day("2026-12-31")))
                .isEqualTo(money("5"));
    }

    /**
     * Past the last year's tables the brackets are indexed by the prices given, a rate of their own in some years,
     * else by the request's inflation rate: $60,000 of interest in 2040 bears less tax with prices rising 3% a year
     * than with none.
     */
    @Test
    void theBracketsOfALaterYearAreIndexedByThePricesGiven() {
        var later = EstateIncomeTaxRequest.builder()
                .year(Year.of(2040))
                .dateOfDeath(day("2039-06-30"))
                .investmentIncome(money("60000"));

        Money flat = EstateIncomeTaxTestUtils.calculate(later.build()).tax().totalTax();
        Money byRate = EstateIncomeTaxTestUtils.calculate(
                        later.inflationRate(Rate.of("0.03")).build())
                .tax()
                .totalTax();
        Money byPrices = EstateIncomeTaxTestUtils.calculate(later.inflationRate(Rate.ZERO)
                        .prices(InflationIndexRequest.builder()
                                .base(Year.of(2026))
                                .rate(Rate.of("0.03"))
                                .build())
                        .build())
                .tax()
                .totalTax();

        assertThat(byRate).isLessThan(flat);
        assertThat(byPrices).isLessThan(flat);
    }

    /** A return says which tables it read: the capital property rules' only with a holding's dividends, the estate's
     * only for a graduated rate estate. */
    @Test
    void aReturnListsTheTablesItRead() {
        var calculator = EstateIncomeTaxTestUtils.calculator();
        assertThat(calculator.tablesUsed(Year.of(2026))).isNotNull().isNotEqualTo(TablesUsed.NONE);

        EstateIncomeTax estate = EstateIncomeTaxTestUtils.calculate(EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .dateOfDeath(day("2025-06-30"))
                .build());
        EstateIncomeTax family = EstateIncomeTaxTestUtils.calculate(trust().build());
        EstateIncomeTax withDividends = EstateIncomeTaxTestUtils.calculate(trust().holdings(List.of(Holding.builder()
                        .name("OpCo")
                        .costAmount(money("1000"))
                        .dividendsOnTheShares(List.of(EstateIncomeTaxRequest.DividendsOnTheShares.builder()
                                .shares(BigDecimal.TEN)
                                .build()))
                        .build()))
                .build());

        assertThat(tables(estate)).hasSize(tables(family).size() + 1);
        assertThat(tables(withDividends)).hasSize(tables(family).size() + 1);
        assertThat(tables(estate)).isNotEqualTo(tables(withDividends));
        assertThat(estate.engine().version()).isEqualTo("test");
        assertThat(estate.withAmountsTaken(List.of()).warnings()).isEmpty();
        // A graduated rate estate pays no instalments (s. 156.1(2)(c)).
        assertThat(estate.instalments().required()).isFalse();
    }

    private static List<String> tables(EstateIncomeTax result) {
        return Json.mapper()
                .valueToTree(result)
                .path("engine")
                .path("tables")
                .valueStream()
                .map(Object::toString)
                .toList();
    }

    /** A contribution's share as the plan holds it exactly, where it gives it so; else the rate's. */
    @Test
    void aContributionsExactShare() {
        var contribution =
                Contribution.builder().name("Alex").share(Rate.of("0.3333")).build();
        assertThat(contribution.exactShare()).isEqualTo(Ratio.of(Rate.of("0.3333")));
        assertThat(contribution.withExactShareGiven(Ratio.of(1, 3)).exactShare())
                .isEqualTo(Ratio.of(1, 3));
    }

    // The return's tax as its income moves: worked by hand where the statutes put a fall, a sweep where they put none

    private static BigDecimal figure(EstateIncomeTaxRequest request, String path) {
        JsonNode node = Json.mapper()
                .valueToTree(EstateIncomeTaxTestUtils.calculate(request))
                .path("tax");
        for (String step : StringUtils.split(path, '.')) {
            node = node.path(step);
        }
        return node.decimalValue();
    }

    /** A 2026 testamentary trust at the top rates, under the minimum tax, its foreign tax of $15,000 claimed whole. */
    private static EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder trustUnderMinimumTax() {
        return EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.TESTAMENTARY_TRUST)
                .dateOfDeath(day("2022-01-01"))
                .capitalGains(money("200000"))
                .foreignIncome(money("100000"))
                .foreignTaxPaid(money("15000"))
                .foreignTaxCreditClaimed(money("15000"))
                .netCapitalLosses(Map.of(day("2025-12-31"), money("100000")))
                .netCapitalLossDeduction(money("100000"));
    }

    /**
     * Where more income is less tax (s. 127.54's special foreign tax credit past the minimum amount), worked by hand:
     * with $100,000 of gifted listed-securities gains (s. 38(a.1) nil, s. 127.52(1)(d.1) 30%) and $100,000 of carrying
     * charges, net income ($100,000) equals line 35 at nil other income, so taxable income and the s. 126(1)(b) limit
     * are nil, adjusted taxable income is $180,000, the minimum amount $36,900.00, the special credit 2/3 of $15,000
     * ($10,000.00), federal tax $26,900.00 and Ontario's s. 19.2 additional tax $10,337.48: $37,237.48. $1,000 of other
     * income makes taxable income $1,000 ($330.00 of federal tax) and the s. 126(1) credit $15,000.00, the special
     * credit $5,000.00 more where the minimum amount rises $205.00: federal tax $22,105.00, Ontario's $8,700.09,
     * $30,805.09. From one cent of other income to two, the federal tax on taxable income goes from nil to a cent and
     * the tax from $37,237.48 to $30,316.01.
     */
    @Test
    void theSpecialForeignTaxCreditOutrunsTheMinimumAmount() {
        var trust = trustUnderMinimumTax()
                .giftedSecuritiesCapitalGains(money("100000"))
                .carryingCharges(money("100000"));

        assertThat(figure(trust.build(), "minimumTax.specialForeignTaxCredit")).isEqualByComparingTo("10000.00");
        assertThat(figure(trust.build(), "federalTax")).isEqualByComparingTo("26900.00");
        assertThat(figure(trust.build(), "provincial.tax")).isEqualByComparingTo("10337.48");
        assertThat(figure(trust.build(), "totalTax")).isEqualByComparingTo("37237.48");
        var richer = trust.otherIncome(money("1000")).build();
        assertThat(figure(richer, "minimumTax.specialForeignTaxCredit")).isEqualByComparingTo("15000.00");
        assertThat(figure(richer, "federalTax")).isEqualByComparingTo("22105.00");
        assertThat(figure(richer, "provincial.tax")).isEqualByComparingTo("8700.09");
        assertThat(figure(richer, "totalTax")).isEqualByComparingTo("30805.09");
        assertThat(figure(trust.otherIncome(money("0.01")).build(), "totalTax")).isEqualByComparingTo("37237.48");
        assertThat(figure(trust.otherIncome(money("0.02")).build(), "totalTax")).isEqualByComparingTo("30316.01");
    }

    /**
     * The province's side of the same, worked by hand: with $80,000 of carrying charges and $20,000 of non-capital
     * losses deducted, taxable income is nil, adjusted taxable income $150,000, the minimum amount $30,750.00, the
     * special credit $10,000.00, federal tax $20,750.00 and Ontario's additional tax $7,974.08: $28,724.08. $5,000 of
     * other income makes taxable income $5,000: the federal credit ($6,600.00) stays under 2/3 of $15,000, so federal
     * tax rises to $21,775.00, while Ontario's foreign tax credit ($4,106.00) takes its tax down to $5,288.48: $27,063.48.
     */
    @Test
    void theProvincesForeignTaxCreditCanLowerTheTaxUnderTheMinimumTax() {
        var trust = trustUnderMinimumTax()
                .carryingCharges(money("80000"))
                .nonCapitalLosses(Map.of(LocalDate.parse("2025-12-31"), money("20000")))
                .nonCapitalLossDeduction(money("20000"));

        assertThat(figure(trust.build(), "minimumTax.specialForeignTaxCredit")).isEqualByComparingTo("10000.00");
        assertThat(figure(trust.build(), "federalTax")).isEqualByComparingTo("20750.00");
        assertThat(figure(trust.build(), "provincial.tax")).isEqualByComparingTo("7974.08");
        assertThat(figure(trust.build(), "totalTax")).isEqualByComparingTo("28724.08");
        var richer = trust.otherIncome(money("5000")).build();
        assertThat(figure(richer, "minimumTax.specialForeignTaxCredit")).isEqualByComparingTo("10000.00");
        assertThat(figure(richer, "federalTax")).isEqualByComparingTo("21775.00");
        assertThat(figure(richer, "provincial.foreignTaxCredit")).isEqualByComparingTo("4106.00");
        assertThat(figure(richer, "provincial.tax")).isEqualByComparingTo("5288.48");
        assertThat(figure(richer, "totalTax")).isEqualByComparingTo("27063.48");
    }

    /**
     * With no minimum tax and no foreign tax (a graduated rate estate's interest), more income is never less tax, and a
     * cent more moves the tax by no more than the few cents its lines' rounding can: no threshold the statutes don't put
     * a jump at, from nil to $300,000 by $2,500.
     */
    @Test
    void anEstatesTaxRisesWithItsIncomeWithoutAJump() {
        var estate = EstateIncomeTaxRequest.builder().year(Year.of(2026)).dateOfDeath(day("2025-06-30"));
        BigDecimal before = BigDecimal.ZERO;
        for (int income = 0; income <= 300_000; income += 2_500) {
            BigDecimal tax = figure(estate.investmentIncome(Money.of(income)).build(), "totalTax");
            BigDecimal aCentMore = figure(
                    estate.investmentIncome(Money.of(income).plus(money("0.01")))
                            .build(),
                    "totalTax");
            assertThat(tax).as("at %s", income).isGreaterThanOrEqualTo(before);
            assertThat(aCentMore.subtract(tax).abs()).as("at %s", income).isLessThanOrEqualTo(new BigDecimal("0.05"));
            before = tax;
        }
        assertThat(before).isPositive();
    }
}
