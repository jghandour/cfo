package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OntarioHolidaysBeanConfig;
import com.jagsits.financial.common.OntarioInsuranceBeanConfig;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxTestDouble;
import com.jagsits.financial.corporate.tax.OntarioCorporateTaxBeanConfig;
import com.jagsits.financial.estate.OntarioEstateBeanConfig;
import com.jagsits.financial.hst.OntarioHstBeanConfig;
import com.jagsits.financial.payroll.OntarioPayrollBeanConfig;
import com.jagsits.financial.personal.benefit.child.OntarioChildBenefitBeanConfig;
import com.jagsits.financial.personal.benefit.credit.OntarioSalesTaxCreditBeanConfig;
import com.jagsits.financial.personal.benefit.oas.OntarioGainsBeanConfig;
import com.jagsits.financial.personal.registered.OntarioRegisteredBeanConfig;
import com.jagsits.financial.personal.tax.OntarioTaxBeanConfig;
import com.jagsits.financial.planning.household.projector.OntarioHouseholdBeanConfig;
import com.jagsits.financial.realty.OntarioRealtyBeanConfig;
import java.time.LocalDate;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import tools.jackson.databind.json.JsonMapper;

/**
 * A redemption's capital dividend its return finds past the CDA, retyped in its corporation's closing year: the retype
 * reaches the redemption's loss (s. 112(3)(a)) and the closing reads what s. 40(3.6)(b) added with it.
 */
class RetypedRedemptionTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final PersonId ALEX = PersonId.of("p1");
    private static final Money LOWERED_BY = Money.of(30_000);
    private static final AnnotationConfigApplicationContext CONTEXT = startContext();

    @AfterAll
    static void close() {
        CONTEXT.close();
    }

    private final ProjectionEngine engine = CONTEXT.getBean(ProjectionEngine.class);
    private final PlanNormalizer normalizer = CONTEXT.getBean(PlanNormalizer.class);
    private final JsonMapper json = Json.mapper();

    /**
     * Worked from the law before the engine ran (ITA s. 83(2), 84(3), 112(3)(a), 40(3.6), 184(2), read in
     * src/test/resources/law/); the draw's size, which the household's needs set, read from the run. Alex holds all
     * of OpCo's 100 common shares (cost $160,000, paid-up capital $100); OpCo holds $200,000 of cash earning nothing,
     * its capital dividend account $50,000 as the plan has it, $20,000 as its 2027 return reads it (LowerCda: a CDA
     * the funding planned with that the return doesn't find). On January 1, 2027 Alex freezes it for $150,000 (s.
     * 86), Alex and Kid subscribing $50 each for 50 growth shares; the wasting freeze redeems his frozen shares as the
     * household draws on OpCo, capital dividends first. OpCo closes on June 30, 2027. The frozen shares vote, so Alex
     * controls OpCo after the redemption and is affiliated with it (s. 251.1(1)(b)).
     *
     * <ul>
     *   <li>January 1: $30,050 redeemed, paid-up capital $20.03, the rest a $30,029.97 dividend (s. 84(3)), drawn as
     *       a capital dividend; its return finds $10,029.97 past the $20,000 account immediately before it (s.
     *       83(2)(a)), which would bear Part III tax (s. 184(2)): the year pays it non-eligible instead, $20,000
     *       capital.
     *   <li>Its loss: cost $32,053.33 ($160,000 × 30,050 / 150,000) less the $20.03, $32,033.30. s. 112(3)(a): (i)
     *       the $20,000 capital dividend, (ii) $32,033.30 less the $10,029.97 taxable, $22,003.33: $20,000 off, a
     *       $12,033.30 loss, $10,029.97 more than with the dividend all capital ((i) $30,029.97 off). s. 40(3.6)(a)
     *       makes it nil, (b) adds it to the cost of the shares Alex owns immediately after.
     *   <li>June 30, the closing: the frozen shares left paid their $119,950, $79.97 of paid-up capital and a
     *       $119,870.03 dividend (s. 84(2)), non-eligible (no account left): cost $127,946.67 with the addition's
     *       part, no capital dividend received on them ((i) nil): their loss in full. The growth shares share OpCo's
     *       $50,100 left, Alex's $25,050 a $50 return of capital and a $25,000 non-eligible dividend against $50 of
     *       cost with the addition's other part: a loss of that part. Together: $127,866.70 and the whole $12,033.30
     *       addition, $139,900 (the $160,050 of cost less the $150 of paid-up capital and the $20,000 s. 112(3)(a)
     *       took off); without the retype the addition was $2,003.33 and the year's loss $129,870.03, without the
     *       addition $127,866.70.
     *   <li>Non-eligible dividends $10,029.97 + $119,870.03 + $25,000 = $154,900; OpCo pays no tax (no Part III).
     * </ul>
     */
    @Test
    void aRedemptionsCapitalDividendRetypedInAClosingYearMovesTheLossTheClosingReads() {
        var result = engine.project(
                normalizer
                        .normalize(json.readValue(PLAN, ProjectionRequest.class))
                        .value(),
                false);
        var year = result.years().get(1);
        var funding = year.household().corporateFunding().get(OPCO).nominal().dividends();
        assertThat(funding.capital()).isEqualTo(Money.of(20_000));
        assertThat(funding.nonEligible()).isEqualTo(Money.of("10029.97"));
        var income = year.household().taxes().get(ALEX).nominal().income();
        assertThat(income.nonEligibleDividends()).isEqualTo(Money.of(154_900));
        assertThat(income.sharesGainOrLoss()).isEqualTo(Money.of(-139_900));
        assertThat(result.warnings()).extracting(w -> w.nominal().code()).containsExactly("TOSI");
    }

    /**
     * Whether a retype kept through the move its own run makes can be past the account the year ends with: it can't,
     * as the run's days before the close are the retype's run's (OpenCorporateYear.settle). Worked from the Act before
     * the engine ran, as above but OpCo holding $30,000 of cash and $170,000 of XEQT at a cost of $283,333.33: the rounds
     * without the retype owe $6,017.98 of Part III tax (s. 184(2): 3/5 of $10,029.97) settled at the close, which they
     * hold for the Crown only past the closing day; the January 1 draw, $30,050, is paid from its cash ($30,100 with
     * the subscriptions), nothing sold before it. So the account immediately before it is the return's $20,000 in every
     * round, and the retype $10,029.97: the T2054 for January 1 a $20,000 capital dividend against a $20,000 account,
     * nothing past it. The closing day's sale of the XEQT, a $113,333.33 loss, comes after it (s. 83(2)(a): the account
     * "immediately before" the dividend became payable).
     */
    @Test
    void aRetypeKeptThroughItsOwnRunIsTheAccountItReads() {
        var result = engine.project(
                normalizer
                        .normalize(json.readValue(HELD_AT_A_LOSS, ProjectionRequest.class))
                        .value(),
                false);
        var year = result.years().get(1);
        var funding = year.household().corporateFunding().get(OPCO).nominal().dividends();
        assertThat(funding.capital()).isEqualTo(Money.of(20_000));
        assertThat(funding.nonEligible()).isEqualTo(Money.of("10029.97"));
        var opco = year.corporations().get(OPCO).nominal();
        assertThat(opco.realizedGain()).isEqualTo(Money.of("-113333.33"));
        assertThat(opco.tax().capitalDividendElections()).singleElement().satisfies(e -> {
            assertThat(e.payable()).isEqualTo(LocalDate.parse("2027-01-01"));
            assertThat(e.dividend()).isEqualTo(Money.of(20_000));
            assertThat(e.cdaImmediatelyBefore()).isEqualTo(Money.of(20_000));
            assertThat(e.excess()).isEqualTo(Money.ZERO);
        });
    }

    private static AnnotationConfigApplicationContext startContext() {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment()
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "test",
                        Map.of(
                                "financial.engine-version", "test",
                                "financial.time-zone", "America/Toronto")));
        context.register(
                ProjectionBeanConfig.class,
                OntarioTaxBeanConfig.class,
                OntarioGainsBeanConfig.class,
                OntarioChildBenefitBeanConfig.class,
                OntarioSalesTaxCreditBeanConfig.class,
                OntarioPayrollBeanConfig.class,
                OntarioCorporateTaxBeanConfig.class,
                OntarioHstBeanConfig.class,
                OntarioHolidaysBeanConfig.class,
                OntarioEstateBeanConfig.class,
                OntarioRegisteredBeanConfig.class,
                OntarioHouseholdBeanConfig.class,
                OntarioInsuranceBeanConfig.class,
                OntarioRealtyBeanConfig.class,
                PlanningTestUtils.TestBeanConfig.class,
                LowerCda.class);
        context.refresh();
        return context;
    }

    /** OpCo's 2027 returns read an opening capital dividend account $30,000 less than the plan's. */
    @Configuration(proxyBeanMethods = false)
    static class LowerCda {
        @Bean
        static BeanPostProcessor lowerOpcosCda() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    return bean instanceof CorporateTaxCalculator calculator
                            ? CorporateTaxTestDouble.builder()
                                    .delegate(calculator)
                                    .onOptimized(req -> calculator.optimized(lowered(req)))
                                    .onTried((req, tried) -> calculator.tried(lowered(req), tried))
                                    .onCalculateElected(req -> calculator.calculate(
                                            CorporateTaxCalculator.elected(lowered(req.request()))))
                                    .build()
                            : bean;
                }
            };
        }
    }

    private static CorporateTaxRequest lowered(CorporateTaxRequest request) {
        if (!request.getYear().equals(Year.of(2027))) {
            return request;
        }
        return request.toBuilder()
                .corporations(request.getCorporations().stream()
                        .map(c -> !c.getId().equals(OPCO)
                                ? c
                                : c.withOpeningChanged(o -> o.toBuilder()
                                        .notional(o.getNotional().toBuilder()
                                                .cda(o.getNotional().cda().minus(LOWERED_BY))
                                                .cdaNetGains(o.getNotional()
                                                        .cdaNetGains()
                                                        .minus(LOWERED_BY))
                                                .build())
                                        .build()))
                        .toList())
                .build();
    }

    private static final String PLAN = """
            {"startDate": "2026-01-01",
             "people": [
               {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                "retirementDate": "2026-01-01", "lifeExpectancy": 58},
               {"_type": "DEPENDANT", "id": "kid", "name": "Kid", "birthDate": "2015-01-01"}],
             "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
             "budget": {"ageBasisPersonId": "p1", "expenses": [
               {"id": "living", "name": "Living", "amount": {"_type": "FIXED", "value": 30000},
                "frequency": "YEARLY", "starts": {"_type": "DATE", "date": "2027-01-01"}}]},
             "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0,
                           "annualReturnRate": 0}],
             "corporations": [{"id": "opco", "name": "OpCo",
               "shareholders": [{"holderId": "p1", "holdings": [
                 {"shareClassId": "common", "shares": 100, "adjustedCostBase": 160000}], "tosiExcluded": true}],
               "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 100}],
               "closes": {"_type": "DATE", "date": "2027-06-30"},
               "opening": {"notional": {"cda": 50000}},
               "accounts": [{"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 200000,
                             "annualReturnRate": 0}],
               "freeze": {"freezes": {"_type": "DATE", "date": "2027-01-01"}, "value": 150000, "shareholders": [
                 {"holderId": "p1", "shares": 50, "adjustedCostBase": 50},
                 {"holderId": "kid", "shares": 50, "adjustedCostBase": 50}]},
               "freezePayouts": {"_type": "WASTING"}}],
             "drawdown": {"sources": [
               {"_type": "DIVIDENDS", "corporationId": "opco", "pool": "CAPITAL_DIVIDEND_ACCOUNT"},
               {"_type": "DIVIDENDS", "corporationId": "opco", "pool": "NON_ELIGIBLE"}]}}
            """;

    /** As {@link #PLAN}, OpCo holding $30,000 of cash and $170,000 of XEQT at a cost of $283,333.33. */
    private static final String HELD_AT_A_LOSS = PLAN.replace("\"balance\": 200000,", "\"balance\": 30000,")
            .replace("\"annualReturnRate\": 0}],\n   \"freeze\"", """
                    "annualReturnRate": 0},
                      {"id": "opco-investments", "name": "Investments", "_type": "NON_REGISTERED", "holdings": {
                        "_type": "LISTED", "investments": [{"id": "opco-equity", "name": "All-equity ETF",
                        "security": "XEQT", "balance": 170000, "adjustedCostBase": 283333.33,
                        "annualReturnRate": 0}]}}],
                      "freeze\"""");
}
