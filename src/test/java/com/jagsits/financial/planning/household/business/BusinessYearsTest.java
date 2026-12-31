package com.jagsits.financial.planning.household.business;

import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.budget.BudgetProjector.BudgetYear;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.budget.Payment;
import com.jagsits.financial.planning.business.BusinessIncome;
import com.jagsits.financial.planning.business.RunningCost;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

@NullMarked
class BusinessYearsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final BusinessId BIZ = BusinessId.of("biz");
    private static final AccountId CASH = AccountId.of("cash");

    @Test
    void householdExpenseBusinessPartExcludesPaymentsBeforeBusinessStartAndAfterClose() {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1980-01-01"))
                .retirementDate(LocalDate.parse("2045-01-01"))
                .lifeExpectancy(85)
                .build();
        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), List.of(alex));
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2065-12-31"))
                        .build()));
        var business = Business.builder()
                .id(BIZ)
                .name("Consulting")
                .ownerId(ALEX)
                .toAccountId(CASH)
                .businessIncome(BusinessIncome.builder()
                        .amount(PlanAmount.Fixed.builder()
                                .value(Money.of(12_000))
                                .growth(Growth.none())
                                .build()
                                .normalized(Growth.none()))
                        .starts(PlanDate.of(LocalDate.parse("2026-04-01")))
                        .ends(PlanDate.of(LocalDate.parse("2026-09-30")))
                        .build())
                .build();
        var part =
                Expense.BusinessPart.builder().businessId(BIZ).share(Rate.ONE).build();
        var budget2026 = BudgetYear.builder()
                .year(Year.of(2026))
                .ages(Map.of(ALEX, 46))
                .survivor(false)
                .inflationFactor(Factor.ONE)
                .payments(List.of(
                        expense("pre-start", "2026-03-31", 1_000, part),
                        expense("on-start", "2026-04-01", 2_000, part),
                        expense("in-period", "2026-09-30", 500, part),
                        expense("after-close", "2026-10-01", 1_500, part)))
                .taxableBenefits(Map.of())
                .employeeBenefits(Map.of())
                .build();

        var years = BusinessYears.of(
                List.of(business),
                List.of(budget2026),
                timeline,
                events,
                Market.constant(
                        Assumptions.builder()
                                .inflationRate(Rate.ZERO)
                                .wageGrowthRate(Rate.ZERO)
                                .shelterRate(Rate.ZERO)
                                .indexationRate(Rate.ZERO)
                                .build(),
                        timeline.getStartYear()),
                PlanningTestUtils.personalTaxRules());

        var forms = years.forms(Year.of(2026), ALEX);
        assertThat(forms).hasSize(1);
        assertThat(forms.getFirst().getOtherExpenses()).isEqualTo(Money.of(2_500));
    }

    @Test
    void scheduledRunningCostsEmitDatedPaymentsAndFeedT2125() {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1980-01-01"))
                .retirementDate(LocalDate.parse("2045-01-01"))
                .lifeExpectancy(85)
                .build();
        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), List.of(alex));
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2065-12-31"))
                        .build()));
        var business = Business.builder()
                .id(BIZ)
                .name("Consulting")
                .ownerId(ALEX)
                .toAccountId(CASH)
                .businessIncome(BusinessIncome.builder()
                        .amount(PlanAmount.Fixed.builder()
                                .value(Money.of(50_000))
                                .growth(Growth.none())
                                .build()
                                .normalized(Growth.none()))
                        .starts(PlanDate.of(LocalDate.parse("2026-01-01")))
                        .ends(PlanDate.of(LocalDate.parse("2026-12-31")))
                        .build())
                .runningCosts(List.of(
                        RunningCost.builder()
                                .name("Annual filing")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(1_200))
                                        .growth(Growth.none())
                                        .build()
                                        .normalized(Growth.none()))
                                .frequency(Frequency.SINGLE)
                                .starts(PlanDate.of(LocalDate.parse("2026-03-15")))
                                .build(),
                        RunningCost.builder()
                                .name("Client lunches")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(200))
                                        .growth(Growth.none())
                                        .build()
                                        .normalized(Growth.none()))
                                .frequency(Frequency.QUARTERLY)
                                .starts(PlanDate.of(LocalDate.parse("2026-01-20")))
                                .category(ExpenseCategory.MEALS_AND_ENTERTAINMENT)
                                .build()))
                .build();

        var years = BusinessYears.of(
                List.of(business),
                List.of(),
                timeline,
                events,
                Market.constant(
                        Assumptions.builder()
                                .inflationRate(Rate.ZERO)
                                .wageGrowthRate(Rate.ZERO)
                                .shelterRate(Rate.ZERO)
                                .indexationRate(Rate.ZERO)
                                .build(),
                        timeline.getStartYear()),
                PlanningTestUtils.personalTaxRules());

        var forms = years.forms(Year.of(2026), ALEX);
        assertThat(forms).hasSize(1);
        assertThat(forms.getFirst().getOtherExpenses()).isEqualTo(Money.of(1_200));
        assertThat(forms.getFirst().getMealsAndEntertainment()).isEqualTo(Money.of(800));
        assertThat(years.costPayments())
                .extracting(BusinessYears.CostPayment::date, BusinessYears.CostPayment::amount)
                .containsExactly(
                        tuple(LocalDate.parse("2026-03-15"), Money.of(1_200)),
                        tuple(LocalDate.parse("2026-01-20"), Money.of(200)),
                        tuple(LocalDate.parse("2026-04-20"), Money.of(200)),
                        tuple(LocalDate.parse("2026-07-20"), Money.of(200)),
                        tuple(LocalDate.parse("2026-10-20"), Money.of(200)));
    }

    @Test
    void midYearStartFeedsPreStartScheduledCostToT2125WithoutCashOutflow() {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1980-01-01"))
                .retirementDate(LocalDate.parse("2045-01-01"))
                .lifeExpectancy(85)
                .build();
        var timeline = Timeline.of(LocalDate.parse("2026-04-01"), List.of(alex));
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2065-12-31"))
                        .build()));
        var business = Business.builder()
                .id(BIZ)
                .name("Consulting")
                .ownerId(ALEX)
                .toAccountId(CASH)
                .businessIncome(BusinessIncome.builder()
                        .amount(PlanAmount.Fixed.builder()
                                .value(Money.of(12_000))
                                .growth(Growth.none())
                                .build()
                                .normalized(Growth.none()))
                        .starts(PlanDate.of(LocalDate.parse("2026-01-01")))
                        .ends(PlanDate.of(LocalDate.parse("2026-12-31")))
                        .build())
                .runningCosts(List.of(
                        RunningCost.builder()
                                .name("Pre-start license")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(600))
                                        .growth(Growth.none())
                                        .build()
                                        .normalized(Growth.none()))
                                .frequency(Frequency.SINGLE)
                                .starts(PlanDate.of(LocalDate.parse("2026-02-15")))
                                .build(),
                        RunningCost.builder()
                                .name("Post-start filing")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(400))
                                        .growth(Growth.none())
                                        .build()
                                        .normalized(Growth.none()))
                                .frequency(Frequency.SINGLE)
                                .starts(PlanDate.of(LocalDate.parse("2026-06-15")))
                                .build()))
                .build();

        var years = BusinessYears.of(
                List.of(business),
                List.of(),
                timeline,
                events,
                Market.constant(
                        Assumptions.builder()
                                .inflationRate(Rate.ZERO)
                                .wageGrowthRate(Rate.ZERO)
                                .shelterRate(Rate.ZERO)
                                .indexationRate(Rate.ZERO)
                                .build(),
                        timeline.getStartYear()),
                PlanningTestUtils.personalTaxRules());

        var forms = years.forms(Year.of(2026), ALEX);
        assertThat(forms).hasSize(1);
        // Both pre-start ($600) and post-start ($400) deduct on T2125.
        assertThat(forms.getFirst().getOtherExpenses()).isEqualTo(Money.of(1_000));
        // Only post-start ($400) emits a cash outflow.
        assertThat(years.costPayments())
                .extracting(BusinessYears.CostPayment::date, BusinessYears.CostPayment::amount)
                .containsExactly(tuple(LocalDate.parse("2026-06-15"), Money.of(400)));
    }

    @Test
    void normalizerDefaultsUndatedRunningCostStartsToBusinessStartsOrPlanStart() {
        var normalizer = new DefaultBusinessNormalizer();
        var planStart = LocalDate.parse("2026-03-15");
        var futureStart = PlanDate.of(LocalDate.parse("2027-06-01"));
        var undatedCost = RunningCost.builder()
                .name("Insurance")
                .amount(PlanAmount.Fixed.builder().value(Money.of(1_200)).build())
                .build();

        var futureBusiness = Business.builder()
                .id(BIZ)
                .name("Future Consulting")
                .ownerId(ALEX)
                .businessIncome(BusinessIncome.builder()
                        .amount(PlanAmount.Fixed.builder()
                                .value(Money.of(50_000))
                                .build())
                        .starts(futureStart)
                        .build())
                .runningCosts(List.of(undatedCost))
                .build();
        var normalizedFuture = normalizer.normalize(futureBusiness, planStart, CASH);
        assertThat(normalizedFuture.getRunningCosts().getFirst().findStarts()).contains(futureStart);

        var ongoingBusiness = futureBusiness.withBusinessIncome(
                futureBusiness.getBusinessIncome().withStarts(null));
        var normalizedOngoing = normalizer.normalize(ongoingBusiness, planStart, CASH);
        assertThat(normalizedOngoing.getRunningCosts().getFirst().findStarts())
                .contains(PlanDate.of(LocalDate.parse("2026-01-01")));
    }

    @Test
    void futureStartingBusinessClampsRunningCostAccrualAndPaymentsToBusinessStart() {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1980-01-01"))
                .retirementDate(LocalDate.parse("2045-01-01"))
                .lifeExpectancy(85)
                .build();
        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), List.of(alex));
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2027-12-31"))
                        .build()));
        var normalizer = new DefaultBusinessNormalizer();
        var business = normalizer.normalize(
                Business.builder()
                        .id(BIZ)
                        .name("Future Consulting")
                        .ownerId(ALEX)
                        .businessIncome(BusinessIncome.builder()
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(36_500))
                                        .growth(Growth.none())
                                        .build())
                                .starts(PlanDate.of(LocalDate.parse("2027-04-01")))
                                .ends(PlanDate.of(LocalDate.parse("2027-12-31")))
                                .build())
                        .runningCosts(List.of(
                                // Undated accrued cost: normalizer defaults starts to 2027-04-01.
                                RunningCost.builder()
                                        .name("Undated office")
                                        .amount(PlanAmount.Fixed.builder()
                                                .value(Money.of(3_650))
                                                .growth(Growth.none())
                                                .build())
                                        .build(),
                                // Explicit pre-start accrued cost: clamped to 2027-04-01.
                                RunningCost.builder()
                                        .name("Pre-start software")
                                        .amount(PlanAmount.Fixed.builder()
                                                .value(Money.of(3_650))
                                                .growth(Growth.none())
                                                .build())
                                        .starts(PlanDate.of(LocalDate.parse("2026-01-01")))
                                        .build(),
                                // Pre-start SINGLE cost: dropped because it falls before 2027-04-01.
                                RunningCost.builder()
                                        .name("Pre-start one-time")
                                        .amount(PlanAmount.Fixed.builder()
                                                .value(Money.of(500))
                                                .growth(Growth.none())
                                                .build())
                                        .frequency(Frequency.SINGLE)
                                        .starts(PlanDate.of(LocalDate.parse("2026-06-15")))
                                        .build(),
                                // Pre-start QUARTERLY cost: only dates on/after 2027-04-01 pay (Apr 20, Jul 20, Oct
                                // 20).
                                RunningCost.builder()
                                        .name("Quarterly membership")
                                        .amount(PlanAmount.Fixed.builder()
                                                .value(Money.of(100))
                                                .growth(Growth.none())
                                                .build())
                                        .frequency(Frequency.QUARTERLY)
                                        .starts(PlanDate.of(LocalDate.parse("2026-01-20")))
                                        .build()))
                        .build(),
                LocalDate.parse("2026-01-01"),
                CASH);

        var years = BusinessYears.of(
                List.of(business),
                List.of(),
                timeline,
                events,
                Market.constant(
                        Assumptions.builder()
                                .inflationRate(Rate.ZERO)
                                .wageGrowthRate(Rate.ZERO)
                                .shelterRate(Rate.ZERO)
                                .indexationRate(Rate.ZERO)
                                .build(),
                        timeline.getStartYear()),
                PlanningTestUtils.personalTaxRules());

        // 2026 has zero activity: no T2125 form, no accruals, no cost payments before 2027-04-01.
        assertThat(years.forms(Year.of(2026), ALEX)).isEmpty();
        assertThat(years.accruals())
                .allSatisfy(a -> assertThat(a.date()).isAfterOrEqualTo(LocalDate.parse("2027-04-01")));
        assertThat(years.costPayments())
                .extracting(BusinessYears.CostPayment::date, BusinessYears.CostPayment::amount)
                .containsExactly(
                        tuple(LocalDate.parse("2027-04-20"), Money.of(100)),
                        tuple(LocalDate.parse("2027-07-20"), Money.of(100)),
                        tuple(LocalDate.parse("2027-10-20"), Money.of(100)));
        // 2027 Apr 1..Dec 31 is 275 days of 365: each $3,650/yr accrued cost = $2,750, plus 3 × $100 = $5,800.
        assertThat(years.forms(Year.of(2027), ALEX))
                .singleElement()
                .satisfies(form -> assertThat(form.getOtherExpenses()).isEqualTo(Money.of(5_800)));
    }

    @Test
    void capsConventionsAtTwoPerYearAcrossRunningCostsAndBudgetExpenses() {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1980-01-01"))
                .retirementDate(LocalDate.parse("2045-01-01"))
                .lifeExpectancy(85)
                .build();
        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), List.of(alex));
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build()));
        var business = Business.builder()
                .id(BIZ)
                .name("Consulting")
                .ownerId(ALEX)
                .toAccountId(CASH)
                .businessIncome(BusinessIncome.builder()
                        .amount(PlanAmount.Fixed.builder()
                                .value(Money.of(50_000))
                                .growth(Growth.none())
                                .build()
                                .normalized(Growth.none()))
                        .starts(PlanDate.of(LocalDate.parse("2026-01-01")))
                        .ends(PlanDate.of(LocalDate.parse("2026-12-31")))
                        .build())
                .runningCosts(List.of(
                        RunningCost.builder()
                                .name("Conv 1")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(1_000))
                                        .growth(Growth.none())
                                        .build()
                                        .normalized(Growth.none()))
                                .frequency(Frequency.SINGLE)
                                .starts(PlanDate.of(LocalDate.parse("2026-02-15")))
                                .category(ExpenseCategory.CONVENTION)
                                .build(),
                        RunningCost.builder()
                                .name("Conv 3")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(3_000))
                                        .growth(Growth.none())
                                        .build()
                                        .normalized(Growth.none()))
                                .frequency(Frequency.SINGLE)
                                .starts(PlanDate.of(LocalDate.parse("2026-09-15")))
                                .category(ExpenseCategory.CONVENTION)
                                .build()))
                .build();
        var budgetConv2 = expense(
                "conv2",
                "2026-05-15",
                2_000,
                Expense.BusinessPart.builder()
                        .businessId(BIZ)
                        .category(ExpenseCategory.CONVENTION)
                        .build());
        var budgetYear = BudgetYear.builder()
                .year(Year.of(2026))
                .ages(Map.of(ALEX, 46))
                .survivor(false)
                .inflationFactor(Factor.ONE)
                .payments(List.of(budgetConv2))
                .taxableBenefits(Map.of())
                .employeeBenefits(Map.of())
                .build();

        var years = BusinessYears.of(
                List.of(business),
                List.of(budgetYear),
                timeline,
                events,
                Market.constant(
                        Assumptions.builder()
                                .inflationRate(Rate.ZERO)
                                .wageGrowthRate(Rate.ZERO)
                                .shelterRate(Rate.ZERO)
                                .indexationRate(Rate.ZERO)
                                .build(),
                        timeline.getStartYear()),
                PlanningTestUtils.personalTaxRules());

        // Conv 1 (Feb, $1,000) + Conv 2 (May, $2,000) deductible; Conv 3 (Sep, $3,000) excluded by s. 20(10).
        assertThat(years.forms(Year.of(2026), ALEX))
                .singleElement()
                .satisfies(form -> assertThat(form.getOtherExpenses()).isEqualTo(Money.of(3_000)));
    }

    @Test
    void midYearStartCarriesPreStartConventionCountIntoPostStartCap() {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1980-01-01"))
                .retirementDate(LocalDate.parse("2045-01-01"))
                .lifeExpectancy(85)
                .build();
        var timeline = Timeline.of(LocalDate.parse("2026-04-01"), List.of(alex));
        var events = LifeEvents.of(List.of(
                LifeEvent.Birth.builder()
                        .personId(ALEX)
                        .parents(List.of())
                        .date(alex.getBirthDate())
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build()));
        var business = Business.builder()
                .id(BIZ)
                .name("Consulting")
                .ownerId(ALEX)
                .toAccountId(CASH)
                .businessIncome(BusinessIncome.builder()
                        .amount(PlanAmount.Fixed.builder()
                                .value(Money.of(50_000))
                                .growth(Growth.none())
                                .build()
                                .normalized(Growth.none()))
                        .starts(PlanDate.of(LocalDate.parse("2026-01-01")))
                        .ends(PlanDate.of(LocalDate.parse("2026-12-31")))
                        .build())
                .runningCosts(List.of(
                        RunningCost.builder()
                                .name("Pre-start conv 1")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(1_000))
                                        .growth(Growth.none())
                                        .build()
                                        .normalized(Growth.none()))
                                .frequency(Frequency.SINGLE)
                                .starts(PlanDate.of(LocalDate.parse("2026-02-10")))
                                .category(ExpenseCategory.CONVENTION)
                                .build(),
                        RunningCost.builder()
                                .name("Post-start conv 2")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(1_500))
                                        .growth(Growth.none())
                                        .build()
                                        .normalized(Growth.none()))
                                .frequency(Frequency.SINGLE)
                                .starts(PlanDate.of(LocalDate.parse("2026-06-10")))
                                .category(ExpenseCategory.CONVENTION)
                                .build(),
                        RunningCost.builder()
                                .name("Post-start conv 3")
                                .amount(PlanAmount.Fixed.builder()
                                        .value(Money.of(2_000))
                                        .growth(Growth.none())
                                        .build()
                                        .normalized(Growth.none()))
                                .frequency(Frequency.SINGLE)
                                .starts(PlanDate.of(LocalDate.parse("2026-09-10")))
                                .category(ExpenseCategory.CONVENTION)
                                .build()))
                .build();

        var years = BusinessYears.of(
                List.of(business),
                List.of(),
                timeline,
                events,
                Market.constant(
                        Assumptions.builder()
                                .inflationRate(Rate.ZERO)
                                .wageGrowthRate(Rate.ZERO)
                                .shelterRate(Rate.ZERO)
                                .indexationRate(Rate.ZERO)
                                .build(),
                        timeline.getStartYear()),
                PlanningTestUtils.personalTaxRules());

        // Pre-start conv 1 ($1,000) + post-start conv 2 ($1,500) deductible; post-start conv 3 ($2,000) excluded.
        assertThat(years.forms(Year.of(2026), ALEX))
                .singleElement()
                .satisfies(form -> assertThat(form.getOtherExpenses()).isEqualTo(Money.of(2_500)));
    }

    private static Payment.Expense expense(String id, String date, long amount, Expense.BusinessPart businessPart) {
        return Payment.Expense.builder()
                .date(LocalDate.parse(date))
                .amount(Money.of(amount))
                .expenseId(ExpenseId.of(id))
                .fromAccountId(CASH)
                .character(TaxCharacter.NON_TAXABLE)
                .businessPart(businessPart)
                .build();
    }
}
