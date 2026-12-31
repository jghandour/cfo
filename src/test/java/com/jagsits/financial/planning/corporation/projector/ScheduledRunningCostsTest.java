package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Corporate running costs with a {@code frequency} book on their exact payment dates while undated running costs
 * continue to accrue at each month end.
 */
class ScheduledRunningCostsTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");

    private static final String OPCO_JSON = """
            {"id": "opco", "name": "OpCo", "accounts": [
              {"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 50000,
               "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true}],
             "runningCosts": [
              {"name": "Annual software", "amount": {"_type": "FIXED", "value": 1200, "growth": {"_type": "NONE"}},
               "starts": {"_type": "DATE", "date": "2026-01-01"}},
              {"name": "Quarterly retainer", "amount": {"_type": "FIXED", "value": 500, "growth": {"_type": "NONE"}},
               "frequency": "QUARTERLY", "starts": {"_type": "DATE", "date": "2026-02-10"}},
              {"name": "Legal filing", "amount": {"_type": "FIXED", "value": 2500, "growth": {"_type": "NONE"}},
               "frequency": "SINGLE", "starts": {"_type": "DATE", "date": "2026-03-15"}}]}""";

    @Test
    void booksScheduledRunningCostsOnTheirPaymentDatesAlongsideMonthlyAccruals() {
        var corporation = Json.mapper().readValue(OPCO_JSON, Corporation.class);
        var timeline = Timeline.of(
                CorporateYearRuns.YEAR.atDay(1),
                List.of(Taxpayer.builder()
                        .id(PersonId.of("p1"))
                        .name("Alex")
                        .birthDate(LocalDate.parse("1976-01-01"))
                        .retirementDate(LocalDate.parse("2026-12-31"))
                        .lifeExpectancy(50)
                        .build()));
        var planned = MonthlyAccruals.of(MonthlyAccruals.Inputs.builder()
                .corporation(corporation)
                .closes(LocalDate.MAX)
                .taxYear(TaxYear.calendar(CorporateYearRuns.YEAR))
                .timeline(timeline)
                .market(CorporateYearRuns.market())
                .businessIncome(Money.ZERO)
                .hst(HstMethod.Kept.NONE)
                .build());
        var state = CorporateYearRuns.state(corporation, CorporateYearRuns.YEAR.atDay(1));
        var run = CorporateYearRuns.begin(state, CorporateYearRuns.inputs(planned), OPCO);
        run.finish();

        // $1,200 accrued + 4 × $500 quarterly + $2,500 single = $5,700.
        assertThat(run.booked().runningCosts()).isEqualTo(Money.of(5700));
        assertThat(run.booked().flows())
                .filteredOn(f -> f instanceof CorporateFlow.RunningCost
                        && !f.date().equals(f.date().withDayOfMonth(f.date().lengthOfMonth())))
                .extracting(CorporateFlow::date, CorporateFlow::amount)
                .containsExactly(
                        tuple(LocalDate.parse("2026-02-10"), Money.of(500)),
                        tuple(LocalDate.parse("2026-03-15"), Money.of(2500)),
                        tuple(LocalDate.parse("2026-05-10"), Money.of(500)),
                        tuple(LocalDate.parse("2026-08-10"), Money.of(500)),
                        tuple(LocalDate.parse("2026-11-10"), Money.of(500)));
    }

    @Test
    void capsBusinessConventionsAtTwoPerTaxationYearAndDisallowsWithoutBusiness() {
        var json = """
                {"id": "opco", "name": "OpCo", "accounts": [
                  {"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 50000,
                   "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true}],
                 "businessIncome": {"amount": {"_type": "FIXED", "value": 100000, "growth": {"_type": "NONE"}}},
                 "runningCosts": [
                  {"name": "Conv 1", "amount": {"_type": "FIXED", "value": 1000, "growth": {"_type": "NONE"}},
                   "frequency": "SINGLE", "starts": {"_type": "DATE", "date": "2026-02-10"}, "category": "CONVENTION"},
                  {"name": "Conv 2", "amount": {"_type": "FIXED", "value": 1500, "growth": {"_type": "NONE"}},
                   "frequency": "SINGLE", "starts": {"_type": "DATE", "date": "2026-05-10"}, "category": "CONVENTION"},
                  {"name": "Conv 3", "amount": {"_type": "FIXED", "value": 2000, "growth": {"_type": "NONE"}},
                   "frequency": "SINGLE", "starts": {"_type": "DATE", "date": "2026-09-10"}, "category": "CONVENTION"},
                  {"name": "Inv Conv", "amount": {"_type": "FIXED", "value": 800, "growth": {"_type": "NONE"}},
                   "frequency": "SINGLE", "starts": {"_type": "DATE", "date": "2026-01-10"},
                   "category": "CONVENTION", "deductibleFrom": "INVESTMENT_INCOME"}]}""";
        var corporation = Json.mapper().readValue(json, Corporation.class);
        var timeline = Timeline.of(
                CorporateYearRuns.YEAR.atDay(1),
                List.of(Taxpayer.builder()
                        .id(PersonId.of("p1"))
                        .name("Alex")
                        .birthDate(LocalDate.parse("1976-01-01"))
                        .retirementDate(LocalDate.parse("2026-12-31"))
                        .lifeExpectancy(50)
                        .build()));
        var planned = MonthlyAccruals.of(MonthlyAccruals.Inputs.builder()
                .corporation(corporation)
                .closes(LocalDate.MAX)
                .taxYear(TaxYear.calendar(CorporateYearRuns.YEAR))
                .timeline(timeline)
                .market(CorporateYearRuns.market())
                .businessIncome(Money.ZERO)
                .hst(HstMethod.Kept.NONE)
                .build());
        var state = CorporateYearRuns.state(corporation, CorporateYearRuns.YEAR.atDay(1));
        var run = CorporateYearRuns.begin(state, CorporateYearRuns.inputs(planned), OPCO);
        run.finish();

        // First two business conventions ($1,000 + $1,500) are deductible; third ($2,000) and investment-income ($800)
        // are not.
        assertThat(run.booked().business().get(TaxCharacter.DEDUCTIBLE_EXPENSE)).isEqualTo(Money.of(2500));
        assertThat(run.booked().business().get(TaxCharacter.NON_TAXABLE)).isEqualTo(Money.of(2800));
    }

    @Test
    void bookedConventionsShareCapAcrossBeforeStartExpensesAndZeroAmountDoesNotConsumeSlot() {
        var booked = new CorporateBookedFlows(OPCO);
        booked.beforeStart(BusinessAccruals.BeforeStart.builder()
                .amounts(Map.of(TaxCharacter.DEDUCTIBLE_EXPENSE, Money.of(500)))
                .conventions(1)
                .build());
        // Zero-amount budget convention must not consume the remaining slot.
        booked.book(CorporateFlow.Expense.builder()
                .date(LocalDate.parse("2026-04-01"))
                .amount(Money.ZERO)
                .corporationId(OPCO)
                .expenseId(ExpenseId.of("zero-conv"))
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .convention(true)
                .build());
        // Second real convention (via budget expense) takes the remaining slot.
        booked.book(CorporateFlow.Expense.builder()
                .date(LocalDate.parse("2026-05-01"))
                .amount(Money.of(700))
                .corporationId(OPCO)
                .expenseId(ExpenseId.of("conv-2"))
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .convention(true)
                .build());
        // Copy preserves the count; third convention on the copy is non-deductible.
        var copy = booked.copy();
        copy.book(CorporateFlow.RunningCost.builder()
                .date(LocalDate.parse("2026-09-01"))
                .amount(Money.of(900))
                .corporationId(OPCO)
                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                .convention(true)
                .build());

        assertThat(copy.business().get(TaxCharacter.DEDUCTIBLE_EXPENSE)).isEqualTo(Money.of(1200));
        assertThat(copy.business().get(TaxCharacter.NON_TAXABLE)).isEqualTo(Money.of(900));
        assertThat(copy.deductibleExpenses()).isEqualTo(Money.of(700));
    }
}
