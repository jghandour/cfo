package com.jagsits.financial.planning.business;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SimpleInterest;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.planning.common.AmountRule;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.common.Totals;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.person.Timeline;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.Builder;

/**
 * What a business earns and costs by date, for any owner: each owner's side wraps them in its own flows. Its income and
 * running costs without a {@code frequency} accrue by days, while running costs with a {@code frequency} pay on their
 * scheduled dates, never past {@code closes} (the last day it earns in the year: a wind-up's day before it).
 */
public final class BusinessAccruals {

    /** Maximum conventions deductible in a taxation year under ITA s. 20(10). */
    public static final int MAX_CONVENTIONS_PER_YEAR = 2;

    private static final int MONTHS = 12;

    private BusinessAccruals() {}

    /** The year's business income from the plan's start. */
    public static Money income(
            BusinessOwner owner, LocalDate closes, TaxYear taxYear, Timeline timeline, Market market) {
        return income(owner, closes, taxYear.start(), taxYear.end().plusDays(1), timeline, market);
    }

    /** Its business income from the plan's start, from {@code from} to {@code to} (exclusive). */
    public static Money income(
            BusinessOwner owner, LocalDate closes, LocalDate from, LocalDate to, Timeline timeline, Market market) {
        var income = owner.getBusinessIncome();
        return income == null
                ? Money.ZERO
                : accrual(
                        income.getAmount(),
                        income.findStartDate().orElse(from),
                        income.findEndDate().filter(e -> e.isBefore(closes)).orElse(closes),
                        max(from, timeline.startDate()),
                        to,
                        market);
    }

    /**
     * The year's business income as its fiscal year earns it, to {@code closes}: from the plan's start too, what was
     * earned before it being the fiscal year's all the same; the whole year's to {@code closes} where it was carried on
     * before the plan (undated).
     */
    public static Money fiscalYearIncome(BusinessOwner owner, LocalDate closes, TaxYear taxYear, Market market) {
        var income = owner.getBusinessIncome();
        return income == null
                ? Money.ZERO
                : accrual(
                        income.getAmount(),
                        income.findStartDate().orElse(taxYear.start()),
                        income.findEndDate().filter(e -> e.isBefore(closes)).orElse(closes),
                        taxYear.start(),
                        taxYear.end().plusDays(1),
                        market);
    }

    /**
     * What fiscalYearIncome takes of the year to the end of each of its twelve fiscal months: twelve amounts, the last
     * the year's, each month's what its end's less the one before.
     */
    public static List<Money> fiscalYearIncomeToMonthEnds(
            BusinessOwner owner, LocalDate closes, TaxYear taxYear, Market market) {
        var income = owner.getBusinessIncome();
        if (income == null) {
            return Collections.nCopies(MONTHS, Money.ZERO);
        }
        LocalDate endExclusive = taxYear.end().plusDays(1);
        return IntStream.rangeClosed(1, MONTHS)
                .mapToObj(k -> accrual(
                        income.getAmount(),
                        income.findStartDate().orElse(taxYear.start()),
                        income.findEndDate().filter(e -> e.isBefore(closes)).orElse(closes),
                        taxYear.start(),
                        k == MONTHS ? endExclusive : taxYear.start().plusMonths(k),
                        market))
                .toList();
    }

    /**
     * The part of the year's business income its fiscal year earns, to {@code closes} (fiscalYearIncome): all of it for
     * a business carried on through the year, none without one.
     */
    public static Rate fiscalYearShare(BusinessOwner owner, LocalDate closes, TaxYear taxYear, Market market) {
        var income = owner.getBusinessIncome();
        if (income == null) {
            return Rate.ZERO;
        }
        var amount = income.getAmount();
        Money yearly = amount.getGrowth().grow(amount.getValue(), Year.from(taxYear.end()), market);
        return yearly.isZero()
                ? Rate.ZERO
                : fiscalYearIncome(owner, closes, taxYear, market).shareOf(yearly);
    }

    /**
     * Its year before the plan's start, by tax character, together with the number of business conventions already
     * attended in that taxation year before the start (ITA s. 20(10)).
     */
    @Builder(toBuilder = true)
    public record BeforeStart(Map<TaxCharacter, Money> amounts, int conventions) {
        public static final BeforeStart NONE =
                builder().amounts(Map.of()).conventions(0).build();

        public BeforeStart {
            amounts = Maps.copyOf(amounts);
        }
    }

    /**
     * Its year before the plan's start, by tax character: what its books give (beforeStart), or else what the plan's
     * own business income and running costs accrue (or pay on their {@code frequency} dates) from its year's first day
     * to the day before the start, each accrued running cost by its character at each month's end (or the start's eve)
     * as the run books its months ({@link #months}), and the HST the quick method kept on its sales in those days.
     *
     * @param hstKept the fiscal year's HST kept before the start
     */
    public static BeforeStart beforeStart(
            BusinessOwner owner, LocalDate closes, TaxYear taxYear, LocalDate start, Market market, Money hstKept) {
        var before = Totals.byEnum(TaxCharacter.class);
        var entered = owner.findBeforeStart();
        if (entered.isPresent()) {
            before.add(TaxCharacter.BUSINESS_INCOME, entered.get().getBusinessIncome());
            before.add(TaxCharacter.DEDUCTIBLE_EXPENSE, entered.get().getExpenses());
            return BeforeStart.builder().amounts(before.asMap()).conventions(0).build();
        }
        LocalDate yearStart = taxYear.start();
        var income = owner.getBusinessIncome();
        if (income != null) {
            addIfAny(
                    before,
                    TaxCharacter.BUSINESS_INCOME,
                    accrual(
                            income.getAmount(),
                            income.findStartDate().orElse(yearStart),
                            income.findEndDate().filter(e -> e.isBefore(closes)).orElse(closes),
                            yearStart,
                            start,
                            market));
        }
        addIfAny(before, TaxCharacter.BUSINESS_INCOME, hstKept);
        int conventions = 0;
        var beforeScheduled =
                new ArrayList<>(scheduledCostsBetween(owner, closes, yearStart, start.minusDays(1), market));
        beforeScheduled.sort(comparing(ScheduledCost::date));
        for (var scheduled : beforeScheduled) {
            TaxCharacter effective = scheduled.character();
            if (scheduled.convention() && effective == TaxCharacter.DEDUCTIBLE_EXPENSE) {
                conventions++;
                if (conventions > MAX_CONVENTIONS_PER_YEAR) {
                    effective = TaxCharacter.NON_TAXABLE;
                }
            }
            addIfAny(before, effective, scheduled.amount());
        }
        for (var cost : owner.getRunningCosts()) {
            if (cost.findFrequency().isPresent()) {
                continue;
            }
            Money accruedBefore = Money.ZERO;
            for (LocalDate from = yearStart; from.isBefore(start); ) {
                LocalDate to = from.plusMonths(1).isAfter(start) ? start : from.plusMonths(1);
                Money accrued = accrual(
                        cost.getAmount(),
                        cost.getStartDate(),
                        cost.findEndDate().filter(e -> e.isBefore(closes)).orElse(closes),
                        yearStart,
                        to,
                        market);
                addIfAny(before, character(owner, cost, to.minusDays(1)), accrued.minus(accruedBefore));
                accruedBefore = accrued;
                from = to;
            }
        }
        return BeforeStart.builder()
                .amounts(before.asMap())
                .conventions(conventions)
                .build();
    }

    /**
     * Inputs to {@link #months(MonthsInputs)}.
     *
     * @param yearIncome the year's business income from the plan's start ({@link #income})
     * @param hst        what its HST method keeps in the year
     */
    @Builder(toBuilder = true)
    public record MonthsInputs(
            BusinessOwner owner,
            LocalDate closes,
            TaxYear taxYear,
            Timeline timeline,
            Market market,
            Money yearIncome,
            HstMethod.Kept hst) {
        public MonthsInputs {
            requireNonNull(owner);
            requireNonNull(closes);
            requireNonNull(taxYear);
            requireNonNull(timeline);
            requireNonNull(market);
            requireNonNull(yearIncome);
            requireNonNull(hst);
        }
    }

    /**
     * Its year's months from the plan's start, each one's what accrued to its end less what accrued before it, each at
     * the cent, so the months are at the cent and add up to the year exactly; the HST kept to a month's end pro rata to
     * the business income to it, the year's at the year's.
     */
    public static List<Month> months(MonthsInputs inputs) {
        var owner = inputs.owner();
        var closes = inputs.closes();
        var taxYear = inputs.taxYear();
        var timeline = inputs.timeline();
        var market = inputs.market();
        var yearIncome = inputs.yearIncome();
        var hst = inputs.hst();
        var months = new ArrayList<Month>();
        LocalDate yearStart = taxYear.start();
        LocalDate yearEnd = taxYear.end();
        var costs = owner.getRunningCosts().stream()
                .filter(c -> c.findFrequency().isEmpty())
                .toList();
        Money incomeBefore = Money.ZERO;
        Money hstBefore = Money.ZERO;
        var costsBefore = new ArrayList<>(Collections.nCopies(costs.size(), Money.ZERO));
        for (LocalDate cursor = yearStart; !cursor.isAfter(yearEnd); ) {
            LocalDate endOfMonth = YearMonth.from(cursor).atEndOfMonth();
            LocalDate monthEnd = endOfMonth.isAfter(yearEnd) ? yearEnd : endOfMonth;
            LocalDate next = monthEnd.plusDays(1);
            Money income = income(owner, closes, yearStart, next, timeline, market);
            var month = Month.builder()
                    .end(monthEnd)
                    .income(income.minus(incomeBefore))
                    .hstKept(Money.ZERO);
            if (yearIncome.isPositive()) {
                Money kept = income.compareTo(yearIncome) == 0
                        ? hst.kept()
                        : hst.kept().proRata(income, yearIncome).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                month.hstKept(kept.minus(hstBefore));
                hstBefore = kept;
            }
            var monthCosts = new ArrayList<Cost>(costs.size());
            for (int i = 0; i < costs.size(); i++) {
                var cost = costs.get(i);
                Money accrued = cost(cost, closes, yearStart, next, timeline, market);
                monthCosts.add(Cost.builder()
                        .amount(accrued.minus(costsBefore.get(i)))
                        .character(character(owner, cost, monthEnd))
                        .build());
                costsBefore.set(i, accrued);
            }
            months.add(month.costs(monthCosts).build());
            incomeBefore = income;
            cursor = next;
        }
        return List.copyOf(months);
    }

    /**
     * A month of its year from the plan's start.
     *
     * @param end         its last day (the year's, cut at it)
     * @param income      the business income it earned
     * @param hstKept     the HST its method kept in it
     * @param costs       each running cost's, in the owner's order
     */
    @Builder(toBuilder = true)
    public record Month(LocalDate end, Money income, Money hstKept, List<Cost> costs) {
        public Month {
            requireNonNull(end);
            requireNonNull(income);
            requireNonNull(hstKept);
            costs = List.copyOf(costs);
        }

        public static MonthBuilder builder() {
            return new MonthBuilder().costs(List.of());
        }
    }

    /** A running cost's accrual in a month, by its character on the month's last day. */
    @Builder(toBuilder = true)
    public record Cost(Money amount, TaxCharacter character) {
        public Cost {
            requireNonNull(amount);
            requireNonNull(character);
        }
    }

    /**
     * Its year's scheduled running costs (those with a {@link Frequency}) from the plan's start, each on its payment
     * date, never past {@code closes} or the year's end.
     */
    public static List<ScheduledCost> scheduledCosts(
            BusinessOwner owner, LocalDate closes, TaxYear taxYear, Timeline timeline, Market market) {
        return scheduledCostsBetween(owner, closes, max(taxYear.start(), timeline.startDate()), taxYear.end(), market);
    }

    /** A scheduled running cost's payment on its date. */
    @Builder(toBuilder = true)
    public record ScheduledCost(LocalDate date, Money amount, TaxCharacter character, boolean convention) {
        public ScheduledCost {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(character);
        }
    }

    private static List<ScheduledCost> scheduledCostsBetween(
            BusinessOwner owner, LocalDate closes, LocalDate from, LocalDate toInclusive, Market market) {
        if (toInclusive.isBefore(from)) {
            return List.of();
        }
        var scheduled = new ArrayList<ScheduledCost>();
        for (var cost : owner.getRunningCosts()) {
            var frequency = cost.findFrequency().orElse(null);
            if (frequency == null) {
                continue;
            }
            LocalDate costEnd =
                    cost.findEndDate().filter(e -> e.isBefore(closes)).orElse(closes);
            LocalDate last = costEnd.isBefore(toInclusive) ? costEnd : toInclusive;
            if (last.isBefore(from)) {
                continue;
            }
            var rule = cost.getAmount().rule(market);
            boolean convention = cost.getCategory() == ExpenseCategory.CONVENTION;
            for (var dates = frequency.paymentDates(cost.getStartDate()).iterator(); dates.hasNext(); ) {
                var date = dates.next();
                if (date.isAfter(last)) {
                    break;
                }
                if (date.isBefore(from)) {
                    continue;
                }
                Money amount = rule.payment(Year.from(date), 1, 1);
                if (!amount.isZero()) {
                    scheduled.add(ScheduledCost.builder()
                            .date(date)
                            .amount(amount)
                            .character(character(owner, cost, date))
                            .convention(convention)
                            .build());
                }
            }
        }
        return List.copyOf(scheduled);
    }

    private static Money cost(
            RunningCost cost, LocalDate closes, LocalDate from, LocalDate to, Timeline timeline, Market market) {
        return accrual(
                cost.getAmount(),
                cost.getStartDate(),
                cost.findEndDate().filter(e -> e.isBefore(closes)).orElse(closes),
                max(from, timeline.startDate()),
                to,
                market);
    }

    /** The cost's own deductibleFrom, else what its owner deducts such costs from on {@code date}. */
    private static TaxCharacter character(BusinessOwner owner, RunningCost cost, LocalDate date) {
        return TaxCharacter.businessExpense(
                cost.getCategory(), cost.findDeductibleFrom().orElseGet(() -> owner.expensesDeductibleFrom(date)));
    }

    /**
     * In startDate dollars, grown by its growth; the days between its dates (inclusive) within a period of at most a
     * year (from inclusive, to exclusive), each calendar year's days at its own year's amount over its own length, so
     * a taxation year across January 1 takes each part at its own; at the cent, half up, so the months booked as what
     * accrued to each one's end less what accrued before it ({@link #months}) are at the cent and add up to the
     * year's.
     */
    private static Money accrual(
            PlanAmount.Fixed yearly,
            LocalDate start,
            LocalDate end,
            LocalDate periodFrom,
            LocalDate periodTo,
            Market market) {
        LocalDate from = max(periodFrom, start);
        LocalDate to = periodTo;
        if (end.isBefore(to.minusDays(1))) {
            to = end.plusDays(1);
        }
        if (!to.isAfter(from)) {
            return Money.ZERO;
        }
        var rule = yearly.rule(market);
        WorkingMoney accrued = inYear(rule, Year.from(from), from, to);
        for (Year year = Year.from(from).plusYears(1); year.atDay(1).isBefore(to); year = year.plusYears(1)) {
            accrued = accrued.plus(inYear(rule, year, year.atDay(1), to));
        }
        return accrued.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** The calendar year's amount for its days from {@code from} to {@code to} (exclusive, cut at its end). */
    private static WorkingMoney inYear(AmountRule.Scheduled rule, Year year, LocalDate from, LocalDate to) {
        return SimpleInterest.proRataInCalendarYear(rule.payment(year, 1, 1), from, to, year);
    }

    private static void addIfAny(Totals<TaxCharacter> totals, TaxCharacter character, Money amount) {
        if (!amount.isZero()) {
            totals.add(character, amount);
        }
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
