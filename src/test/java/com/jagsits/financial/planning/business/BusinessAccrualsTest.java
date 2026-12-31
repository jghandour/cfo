package com.jagsits.financial.planning.business;

import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A taxation year across January 1 earns each calendar year's days at that year's amount over that year's length:
 * $365,000 in 2026 grown 10% a year is $1,000 a day in 2026, $1,100 in 2027 and $441,650 over 366 days in 2028.
 */
class BusinessAccrualsTest implements WithAssertions {

    private static final Year Y2026 = Year.of(2026);

    private static final BusinessIncome INCOME = Json.mapper().readValue("""
                    {"amount": {"_type": "FIXED", "value": 365000, "growth": {"_type": "INFLATION"}}}
                    """, BusinessIncome.class);

    private static final BusinessOwner OPCO = new BusinessOwner() {
        @Override
        public BusinessIncome getBusinessIncome() {
            return INCOME;
        }

        @Override
        public List<RunningCost> getRunningCosts() {
            return List.of();
        }

        @Override
        public Optional<BeforeStart> findBeforeStart() {
            return Optional.empty();
        }

        @Override
        public DeductibleFrom expensesDeductibleFrom(LocalDate date) {
            return DeductibleFrom.BUSINESS_INCOME;
        }
    };

    private static final Market MARKET = Market.constant(
            Assumptions.builder()
                    .inflationRate(Rate.of("0.10"))
                    .wageGrowthRate(Rate.ZERO)
                    .shelterRate(Rate.ZERO)
                    .indexationRate(Rate.ZERO)
                    .build(),
            Y2026);

    @Test
    void aYearEndingJune30TakesEachCalendarYearsDaysAtItsOwnAmount() {
        var taxYear = TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30"));

        // July 1 to December 31, 2026: 184 days at $1,000; January 1 to June 30, 2027: 181 days at $1,100.
        assertThat(BusinessAccruals.fiscalYearIncome(OPCO, LocalDate.MAX, taxYear, MARKET))
                .isEqualTo(Money.of(383_100));
    }

    @Test
    void aYearEndingOnALeapDayTakesTheLeapYearsDaysOverItsLength() {
        var taxYear = TaxYear.endingIn(Year.of(2028), MonthDay.parse("--02-29"));

        // March 1 to December 31, 2027: 306 days at $1,100; January 1 to February 29, 2028: 60 days of $441,650 over
        // 366, $72,401.6393, the sum at the cent.
        assertThat(BusinessAccruals.fiscalYearIncome(OPCO, LocalDate.MAX, taxYear, MARKET))
                .isEqualTo(Money.of("409001.64"));
    }

    @Test
    void aCalendarYearIsItsOwnAmount() {
        assertThat(BusinessAccruals.fiscalYearIncome(OPCO, LocalDate.MAX, TaxYear.calendar(Y2026), MARKET))
                .isEqualTo(Money.of(365_000));
    }

    @Test
    void scheduledCostsPayOnTheirDatesAndAccruedCostsStayInMonths() {
        var accrued = RunningCost.builder()
                .name("Annual software")
                .amount(PlanAmount.Fixed.builder().value(Money.of(1200)).build().normalized(Growth.none()))
                .starts(PlanDate.of(LocalDate.parse("2026-01-01")))
                .build();
        var quarterly = RunningCost.builder()
                .name("Quarterly bookkeeping")
                .amount(PlanAmount.Fixed.builder().value(Money.of(500)).build().normalized(Growth.none()))
                .frequency(Frequency.QUARTERLY)
                .starts(PlanDate.of(LocalDate.parse("2026-02-15")))
                .build();
        var single = RunningCost.builder()
                .name("Legal filing")
                .amount(PlanAmount.Fixed.builder().value(Money.of(2500)).build().normalized(Growth.none()))
                .frequency(Frequency.SINGLE)
                .starts(PlanDate.of(LocalDate.parse("2026-06-10")))
                .category(ExpenseCategory.MEALS_AND_ENTERTAINMENT)
                .build();
        var owner = ownerWithCosts(List.of(accrued, quarterly, single));
        var taxYear = TaxYear.calendar(Y2026);
        var timeline = timeline(LocalDate.parse("2026-01-01"));

        var months = BusinessAccruals.months(BusinessAccruals.MonthsInputs.builder()
                .owner(owner)
                .closes(LocalDate.MAX)
                .taxYear(taxYear)
                .timeline(timeline)
                .market(MARKET)
                .yearIncome(Money.ZERO)
                .hst(HstMethod.Kept.NONE)
                .build());
        var monthCostTotal = months.stream()
                .flatMap(m -> m.costs().stream())
                .map(BusinessAccruals.Cost::amount)
                .reduce(Money.ZERO, Money::plus);
        assertThat(monthCostTotal).isEqualTo(Money.of(1200));

        var scheduled = BusinessAccruals.scheduledCosts(owner, LocalDate.MAX, taxYear, timeline, MARKET);
        assertThat(scheduled)
                .containsExactly(
                        BusinessAccruals.ScheduledCost.builder()
                                .date(LocalDate.parse("2026-02-15"))
                                .amount(Money.of(500))
                                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                                .build(),
                        BusinessAccruals.ScheduledCost.builder()
                                .date(LocalDate.parse("2026-05-15"))
                                .amount(Money.of(500))
                                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                                .build(),
                        BusinessAccruals.ScheduledCost.builder()
                                .date(LocalDate.parse("2026-08-15"))
                                .amount(Money.of(500))
                                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                                .build(),
                        BusinessAccruals.ScheduledCost.builder()
                                .date(LocalDate.parse("2026-11-15"))
                                .amount(Money.of(500))
                                .character(TaxCharacter.DEDUCTIBLE_EXPENSE)
                                .build(),
                        BusinessAccruals.ScheduledCost.builder()
                                .date(LocalDate.parse("2026-06-10"))
                                .amount(Money.of(2500))
                                .character(TaxCharacter.MEALS_AND_ENTERTAINMENT)
                                .build());
    }

    @Test
    void scheduledCostsRespectBeforeStartAndCloses() {
        var monthly = RunningCost.builder()
                .name("Retainer")
                .amount(PlanAmount.Fixed.builder().value(Money.of(300)).build().normalized(Growth.none()))
                .frequency(Frequency.MONTHLY)
                .starts(PlanDate.of(LocalDate.parse("2026-01-10")))
                .build();
        var owner = ownerWithCosts(List.of(monthly));
        var taxYear = TaxYear.calendar(Y2026);
        var planStart = LocalDate.parse("2026-04-01");
        var closes = LocalDate.parse("2026-06-30");
        var timeline = timeline(planStart);

        var before = BusinessAccruals.beforeStart(owner, closes, taxYear, planStart, MARKET, Money.ZERO);
        // Jan 10, Feb 10, Mar 10 -> $900 before start
        assertThat(before.amounts().get(TaxCharacter.DEDUCTIBLE_EXPENSE)).isEqualTo(Money.of(900));

        var scheduled = BusinessAccruals.scheduledCosts(owner, closes, taxYear, timeline, MARKET);
        // Apr 10, May 10, Jun 10 (capped at closes = Jun 30)
        assertThat(scheduled)
                .extracting(BusinessAccruals.ScheduledCost::date)
                .containsExactly(
                        LocalDate.parse("2026-04-10"), LocalDate.parse("2026-05-10"), LocalDate.parse("2026-06-10"));
    }

    @Test
    void scheduledCostsAcrossNonCalendarFiscalYearApplyInflationEndsAndCharacterByDate() {
        // Fiscal year Jul 1, 2026 - Jun 30, 2027; plan starts Nov 1, 2026; business ends Dec 31, 2026.
        // Quarterly $1,000 (10% inflation from 2026 -> $1,100 in 2027) starting Jan 15, 2026, ending Apr 30, 2027.
        var quarterly = RunningCost.builder()
                .name("Advisory")
                .amount(PlanAmount.Fixed.builder().value(Money.of(1000)).build().normalized(Growth.inflation()))
                .frequency(Frequency.QUARTERLY)
                .starts(PlanDate.of(LocalDate.parse("2026-01-15")))
                .ends(PlanDate.of(LocalDate.parse("2027-04-30")))
                .build();
        var owner = ownerWithCosts(
                List.of(quarterly),
                Optional.empty(),
                date -> date.isAfter(LocalDate.parse("2026-12-31"))
                        ? DeductibleFrom.INVESTMENT_INCOME
                        : DeductibleFrom.BUSINESS_INCOME);
        var taxYear = TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30"));
        var planStart = LocalDate.parse("2026-11-01");
        var timeline = timeline(planStart);

        // Pre-start within fiscal year (Jul 1 - Oct 31, 2026): Jul 15 and Oct 15 -> $2,000 business expense.
        var before = BusinessAccruals.beforeStart(owner, LocalDate.MAX, taxYear, planStart, MARKET, Money.ZERO);
        assertThat(before.amounts().get(TaxCharacter.DEDUCTIBLE_EXPENSE)).isEqualTo(Money.of(2000));

        // Post-start within fiscal year (Nov 1, 2026 - Jun 30, 2027), capped by cost ends Apr 30, 2027:
        // Jan 15, 2027 and Apr 15, 2027 at $1,100 each, deducted from investment income.
        var scheduled = BusinessAccruals.scheduledCosts(owner, LocalDate.MAX, taxYear, timeline, MARKET);
        assertThat(scheduled)
                .containsExactly(
                        BusinessAccruals.ScheduledCost.builder()
                                .date(LocalDate.parse("2027-01-15"))
                                .amount(Money.of(1100))
                                .character(TaxCharacter.INVESTMENT_EXPENSE)
                                .build(),
                        BusinessAccruals.ScheduledCost.builder()
                                .date(LocalDate.parse("2027-04-15"))
                                .amount(Money.of(1100))
                                .character(TaxCharacter.INVESTMENT_EXPENSE)
                                .build());
    }

    @Test
    void enteredBeforeStartOverridesPreStartScheduledCostsWithoutAffectingPostStartPayments() {
        var monthly = RunningCost.builder()
                .name("Retainer")
                .amount(PlanAmount.Fixed.builder().value(Money.of(300)).build().normalized(Growth.none()))
                .frequency(Frequency.MONTHLY)
                .starts(PlanDate.of(LocalDate.parse("2026-01-10")))
                .ends(PlanDate.of(LocalDate.parse("2026-05-31")))
                .build();
        var entered = BeforeStart.builder()
                .businessIncome(Money.of(10_000))
                .expenses(Money.of(750))
                .build();
        var owner = ownerWithCosts(List.of(monthly), Optional.of(entered), _ -> DeductibleFrom.BUSINESS_INCOME);
        var taxYear = TaxYear.calendar(Y2026);
        var planStart = LocalDate.parse("2026-04-01");
        var timeline = timeline(planStart);

        var before = BusinessAccruals.beforeStart(owner, LocalDate.MAX, taxYear, planStart, MARKET, Money.ZERO);
        assertThat(before.amounts().get(TaxCharacter.DEDUCTIBLE_EXPENSE)).isEqualTo(Money.of(750));

        var scheduled = BusinessAccruals.scheduledCosts(owner, LocalDate.MAX, taxYear, timeline, MARKET);
        assertThat(scheduled)
                .extracting(BusinessAccruals.ScheduledCost::date)
                .containsExactly(LocalDate.parse("2026-04-10"), LocalDate.parse("2026-05-10"));
    }

    @Test
    void beforeStartCapsConventionsAtTwoPerTaxationYearChronologically() {
        var c1 = RunningCost.builder()
                .name("Third")
                .amount(PlanAmount.Fixed.builder().value(Money.of(300)).build().normalized(Growth.none()))
                .frequency(Frequency.SINGLE)
                .starts(PlanDate.of(LocalDate.parse("2026-03-10")))
                .category(ExpenseCategory.CONVENTION)
                .build();
        var c2 = RunningCost.builder()
                .name("First")
                .amount(PlanAmount.Fixed.builder().value(Money.of(100)).build().normalized(Growth.none()))
                .frequency(Frequency.SINGLE)
                .starts(PlanDate.of(LocalDate.parse("2026-01-10")))
                .category(ExpenseCategory.CONVENTION)
                .build();
        var c3 = RunningCost.builder()
                .name("Second")
                .amount(PlanAmount.Fixed.builder().value(Money.of(200)).build().normalized(Growth.none()))
                .frequency(Frequency.SINGLE)
                .starts(PlanDate.of(LocalDate.parse("2026-02-10")))
                .category(ExpenseCategory.CONVENTION)
                .build();
        var owner = ownerWithCosts(List.of(c1, c2, c3));
        var before = BusinessAccruals.beforeStart(
                owner, LocalDate.MAX, TaxYear.calendar(Y2026), LocalDate.parse("2026-04-01"), MARKET, Money.ZERO);

        assertThat(before.conventions()).isEqualTo(3);
        assertThat(before.amounts().get(TaxCharacter.DEDUCTIBLE_EXPENSE)).isEqualTo(Money.of(300));
        assertThat(before.amounts().get(TaxCharacter.NON_TAXABLE)).isEqualTo(Money.of(300));

        // Investment-income convention before start is non-deductible and does not consume a s. 20(10) slot.
        var invConv = RunningCost.builder()
                .name("Inv Conv")
                .amount(PlanAmount.Fixed.builder().value(Money.of(400)).build().normalized(Growth.none()))
                .frequency(Frequency.SINGLE)
                .starts(PlanDate.of(LocalDate.parse("2026-01-15")))
                .category(ExpenseCategory.CONVENTION)
                .deductibleFrom(DeductibleFrom.INVESTMENT_INCOME)
                .build();
        var invBefore = BusinessAccruals.beforeStart(
                ownerWithCosts(List.of(invConv)),
                LocalDate.MAX,
                TaxYear.calendar(Y2026),
                LocalDate.parse("2026-04-01"),
                MARKET,
                Money.ZERO);
        assertThat(invBefore.conventions()).isZero();
        assertThat(invBefore.amounts().get(TaxCharacter.NON_TAXABLE)).isEqualTo(Money.of(400));
    }

    private static Timeline timeline(LocalDate start) {
        return Timeline.of(
                start,
                List.of(Taxpayer.builder()
                        .id(PersonId.of("p1"))
                        .name("Alex")
                        .birthDate(LocalDate.parse("1976-01-01"))
                        .retirementDate(LocalDate.parse("2026-12-31"))
                        .lifeExpectancy(50)
                        .build()));
    }

    private static BusinessOwner ownerWithCosts(List<RunningCost> costs) {
        return ownerWithCosts(costs, Optional.empty(), _ -> DeductibleFrom.BUSINESS_INCOME);
    }

    private static BusinessOwner ownerWithCosts(
            List<RunningCost> costs,
            Optional<BeforeStart> beforeStart,
            java.util.function.Function<LocalDate, DeductibleFrom> deductibleFrom) {
        return new BusinessOwner() {
            @Override
            public BusinessIncome getBusinessIncome() {
                return null;
            }

            @Override
            public List<RunningCost> getRunningCosts() {
                return costs;
            }

            @Override
            public Optional<BeforeStart> findBeforeStart() {
                return beforeStart;
            }

            @Override
            public DeductibleFrom expensesDeductibleFrom(LocalDate date) {
                return deductibleFrom.apply(date);
            }
        };
    }
}
