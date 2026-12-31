package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OntarioHolidaysBeanConfig;
import com.jagsits.financial.common.OntarioInsuranceBeanConfig;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.OntarioCorporateTaxBeanConfig;
import com.jagsits.financial.estate.OntarioEstateBeanConfig;
import com.jagsits.financial.hst.OntarioHstBeanConfig;
import com.jagsits.financial.payroll.OntarioPayrollBeanConfig;
import com.jagsits.financial.personal.benefit.child.OntarioChildBenefitBeanConfig;
import com.jagsits.financial.personal.benefit.credit.OntarioSalesTaxCreditBeanConfig;
import com.jagsits.financial.personal.benefit.oas.OntarioGainsBeanConfig;
import com.jagsits.financial.personal.registered.OntarioRegisteredBeanConfig;
import com.jagsits.financial.personal.tax.OntarioTaxBeanConfig;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.funding.Retyped;
import com.jagsits.financial.planning.household.projector.AccountPlan;
import com.jagsits.financial.planning.household.projector.AccountProjector;
import com.jagsits.financial.planning.household.projector.AccountSimulation;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.household.projector.OntarioHouseholdBeanConfig;
import com.jagsits.financial.realty.OntarioRealtyBeanConfig;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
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
 * A capital dividend of the household's year before, retyped at a close in the year (a corporation's taxation year that
 * began in the year before, s. 249(1)(a), its return finding the dividend past its CDA, s. 83(2)(a)). No plan reaches
 * it while every corporation's year ends December 31, so it's driven below the request: the household's projector is
 * started keeping the year before's books (AccountPlan.retypesReachTheYearBefore), and at 2027's end handed a retype of
 * 2026's October 1 capital dividend as a close of 2027 would hand it (CorporateRun.endYear, RetypedByYear).
 */
class RetypedYearBeforeTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final PersonId ALEX = PersonId.of("p1");
    private static final Money RETYPED = Money.of(30_000);

    /** $30,000 of 2026's October 1 capital dividend from OpCo to Alex, paid non-eligible instead. */
    private static final Retyped OCTOBER_FIRST = Retyped.builder()
            .date(LocalDate.parse("2026-10-01"))
            .moved(Dividends.of(DividendType.NON_ELIGIBLE, RETYPED))
            .build();

    private static final AnnotationConfigApplicationContext CONTEXT = startContext();

    @AfterAll
    static void close() {
        CONTEXT.close();
    }

    private final ProjectionEngine engine = CONTEXT.getBean(ProjectionEngine.class);
    private final PlanNormalizer normalizer = CONTEXT.getBean(PlanNormalizer.class);
    private final JsonMapper json = Json.mapper();

    /**
     * Worked from the law and the 2026 tables (src/main/resources/reference/tax/personal/2026) before the engine ran.
     * Alex, 56, retired, with nothing but OpCo: the $40,000 car on October 1, 2026 is drawn on OpCo as a capital
     * dividend (its $100,000 account covers it), tax-free (s. 83(2)): 2026's return has no income. At 2027's end
     * $30,000 of it is retyped non-eligible, so 2026's return is reassessed with a $30,000 non-eligible dividend:
     *
     * <ul>
     *   <li>Taxable: $30,000 grossed up 15% (s. 82(1)(b)(i)), $34,500.
     *   <li>Federal: 14% of $34,500, $4,830, less the basic personal amount's credit (14% of $16,452, $2,303.28) and
     *       the dividend tax credit (9/13 of the $4,500 gross-up, s. 121(b)(ii), $3,115.38): nil.
     *   <li>Ontario: 5.05% of $34,500, $1,742.25, less the basic personal amount's credit (5.05% of $12,989, $655.94)
     *       and the dividend tax credit (22.895% of the gross-up, Taxation Act, 2007 s. 19.1(a.3), $1,030.28): $56.03,
     *       no surtax; the tax reduction (s. 20: twice the $300 basic, $600, less $56.03) takes it all: nil.
     *   <li>The Ontario health premium on $34,500 of taxable income: 6% of what's past $20,000, $870, capped at $300.
     * </ul>
     *
     * So the reassessment adds $300 of tax, owed with 2027's balance (paid in a later row: the year before's flows show
     * none); what it takes back of the benefits paid on 2026's income (the GST/HST credit, the Ontario sales tax credit
     * from July 2027) is an overpayment, not tax. 2026's reported funding dividends from OpCo are retyped ($30,000
     * non-eligible, the rest capital), and its return is reported as reassessed, as a year's own retype is
     * (RetypedRedemptionTest): the $30,000 non-eligible dividend on it (s. 184(3)(c), (d)(ii): the excess is a separate
     * taxable dividend received when the original became payable, so 2026's income, its T5 amended) and the $300 its
     * tax. 2027 draws nothing on OpCo and keeps its own.
     */
    @Test
    void aCapitalDividendOfTheYearBeforeRetypedReassessesThatYear() {
        var result = engine.project(
                normalizer
                        .normalize(json.readValue(PLAN, ProjectionRequest.class))
                        .value(),
                false);
        var years = result.years();
        var y2026 = years.get(0);
        assertThat(y2026.year()).isEqualTo(Year.of(2026));

        var funding2026 =
                y2026.household().corporateFunding().get(OPCO).nominal().dividends();
        assertThat(funding2026.nonEligible()).isEqualTo(RETYPED);
        assertThat(funding2026.eligible()).isEqualTo(Money.ZERO);
        assertThat(funding2026.capital()).isEqualTo(Money.of(10_000));

        var filed2026 = y2026.household().taxes().get(ALEX).nominal();
        assertThat(filed2026.income().nonEligibleDividends()).isEqualTo(RETYPED);
        assertThat(filed2026.totalTax()).isEqualTo(Money.of(300));

        var y2027 = years.get(1);
        var funding2027 = y2027.household().corporateFunding().get(OPCO);
        assertThat(funding2027.nominal().dividends().total()).isEqualTo(Money.ZERO);
        assertThat(y2026.nominal().flows().reassessedTax()).isEqualTo(Money.ZERO);
        assertThat(y2027.nominal()
                        .flows()
                        .reassessedTax()
                        .plus(years.get(2).nominal().flows().reassessedTax()))
                .isEqualTo(Money.of(300));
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
                RetypeTheYearBefore.class);
        context.refresh();
        return context;
    }

    /** The household's projector keeping the year before's books, a retype of 2026's handed it at 2027's end. */
    @Configuration(proxyBeanMethods = false)
    static class RetypeTheYearBefore {
        @Bean
        static BeanPostProcessor retypeTheYearBefore() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    return bean instanceof AccountProjector projector ? new KeepingTheYearBefore(projector) : bean;
                }
            };
        }
    }

    private record KeepingTheYearBefore(AccountProjector projector) implements AccountProjector {

        @Override
        public AccountSimulation start(AccountPlan plan) {
            return new RetypingTheYearBefore(projector.start(plan.withRetypesReachTheYearBefore(true)));
        }
    }

    private record RetypingTheYearBefore(AccountSimulation simulation) implements AccountSimulation {

        @Override
        public AccountsYear step(
                Year year, List<HouseholdFlow.Scheduled> decided, List<AccountPlan.CorporateAttribution> attributions) {
            return simulation.step(year, decided, attributions);
        }

        @Override
        public YearEndRework reworkSuperficialLosses(Year year) {
            return simulation.reworkSuperficialLosses(year);
        }

        /** As CorporateRun.endYear hands a close's parts: the year before's first. */
        @Override
        public YearEndRework retypeCapital(Year year, Map<CorporationId, List<Retyped>> retyped) {
            if (!year.equals(Year.of(2027))) {
                return simulation.retypeCapital(year, retyped);
            }
            var yearBefore = simulation.retypeCapital(Year.of(2026), Map.of(OPCO, List.of(OCTOBER_FIRST)));
            return yearBefore.plus(simulation.retypeCapital(year, retyped));
        }

        @Override
        public Drawn drawnSoFar() {
            return simulation.drawnSoFar();
        }

        @Override
        public List<DividendReceived> receivedIn(CorporationId corporationId, TaxYear taxYear) {
            return simulation.receivedIn(corporationId, taxYear);
        }
    }

    private static final String PLAN = """
            {"startDate": "2026-01-01",
             "people": [
               {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1970-01-01",
                "retirementDate": "2026-01-01", "lifeExpectancy": 60}],
             "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
             "budget": {"ageBasisPersonId": "p1", "expenses": [
               {"id": "car", "name": "Car", "amount": {"_type": "FIXED", "value": 40000},
                "frequency": "SINGLE", "starts": {"_type": "DATE", "date": "2026-10-01"}}]},
             "accounts": [{"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0,
                           "annualReturnRate": 0}],
             "corporations": [{"id": "opco", "name": "OpCo",
               "shareholders": [{"holderId": "p1", "holdings": [
                 {"shareClassId": "common", "shares": 100, "adjustedCostBase": 100}], "tosiExcluded": true}],
               "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 100}],
               "opening": {"notional": {"cda": 100000}},
               "accounts": [{"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 200000,
                             "annualReturnRate": 0}]}],
             "drawdown": {"sources": [
               {"_type": "DIVIDENDS", "corporationId": "opco", "pool": "CAPITAL_DIVIDEND_ACCOUNT"},
               {"_type": "DIVIDENDS", "corporationId": "opco", "pool": "NON_ELIGIBLE"}]}}
            """;
}
