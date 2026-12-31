package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.registered.RrspRules;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import org.jspecify.annotations.NullMarked;

/**
 * RRSP rules with round numbers for focused tests: withholding 10% up to $5,000, 20% up to $15,000, 30% over (CRA's
 * composite tiers, federal and provincial together); room 18% of earned income up to a $30,000 dollar limit; a $2,000
 * over-contribution buffer.
 */
@NullMarked
class TieredRrspRules implements RrspRules {

    static final Money DOLLAR_LIMIT = Money.of(30_000);

    @Override
    public TablesUsed tablesUsed() {
        return TablesUsed.NONE;
    }

    @Override
    public List<Year> spousalPremiumYears(Year year) {
        return List.of(year.minusYears(2), year.minusYears(1), year);
    }

    @Override
    public int premiumDaysAfterYearEnd() {
        return 60;
    }

    @Override
    public Year firstDollarLimitYear() {
        return Year.of(2015);
    }

    @Override
    public Money overContributionBuffer() {
        return Money.of(2_000);
    }

    @Override
    public int overContributionBufferAge() {
        return 18;
    }

    @Override
    public Rate overContributionTaxPerMonthRate() {
        return Rate.of("0.01");
    }

    @Override
    public Money transitionalAmountMaximum() {
        return Money.of(6_000);
    }

    @Override
    public Year transitionalAmountBufferAgeBefore() {
        return Year.of(1995);
    }

    @Override
    public int latestConversionAge() {
        return 71;
    }

    @Override
    public Rate withholdingRate(Money amount) {
        if (!amount.isGreaterThan(Money.of(5_000))) {
            return Rate.of("0.10");
        }
        return amount.isGreaterThan(Money.of(15_000)) ? Rate.of("0.30") : Rate.of("0.20");
    }

    @Override
    public List<Money> withholdingTierLimits() {
        return List.of(Money.of(5_000), Money.of(15_000));
    }

    @Override
    public Rate earnedIncomeRate() {
        return Rate.of("0.18");
    }

    @Override
    public Money dollarLimit(Year year, InflationIndex wages) {
        return DOLLAR_LIMIT;
    }

    @Override
    public Money earnedIncomeForDollarLimit(Year year, InflationIndex wages) {
        return DOLLAR_LIMIT.dividedBy(earnedIncomeRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    @Override
    public HomeBuyersPlan homeBuyersPlan() {
        return HomeBuyersPlan.builder()
                .maxWithdrawals(List.of(MaxWithdrawal.builder()
                        .from(LocalDate.parse("2024-04-17"))
                        .amount(Money.of(60_000))
                        .build()))
                .repaymentYears(15)
                .completionDay(MonthDay.parse("--10-01"))
                .acquiredBeforeDays(30)
                .departureRepaymentDays(60)
                .deferred(Deferral.builder()
                        .completionFrom(Year.of(2023))
                        .completionTo(Year.of(2029))
                        .years(3)
                        .build())
                .build();
    }

    @Override
    public LifelongLearningPlan lifelongLearningPlan() {
        return LifelongLearningPlan.builder()
                .maxPerYear(Money.of(10_000))
                .maxTotal(Money.of(20_000))
                .repaymentYears(10)
                .departureRepaymentDays(60)
                .earliestRepaymentYearOfPeriod(3)
                .latestStudentTestedYearOfPeriod(5)
                .latestRepaymentYearOfPeriod(6)
                .lastWithdrawalYearOfPeriod(5)
                .build();
    }
}
