package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.T5Slip;
import com.jagsits.financial.planning.common.AmountTables;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.With;

/**
 * Incomes belonging to dependants in the plan, projected by calendar year and person for their own single-person tax
 * returns.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class DependantIncomes {

    static final DependantIncomes NONE = new DependantIncomes(Map.of());

    private final Map<Year, Map<PersonId, YearIncome>> byYear;

    static DependantIncomes of(
            List<Income> dependantIncomes,
            List<Dependant> dependants,
            Timeline timeline,
            Market market,
            AmountTables amountTables) {
        if (dependantIncomes.isEmpty()) {
            return NONE;
        }
        var firstDays = new HashMap<PersonId, LocalDate>();
        var lastDays = new HashMap<PersonId, LocalDate>();
        dependants.forEach(d -> {
            firstDays.put(d.getId(), Year.from(d.getBirthDate()).atDay(1));
            d.findLastYear().ifPresent(last -> lastDays.put(d.getId(), Years.lastDay(last)));
        });
        LocalDate planStart = timeline.startDate();
        LocalDate planEnd = timeline.getLastYear().atMonth(Month.DECEMBER).atEndOfMonth();
        var byYear = new TreeMap<Year, Map<PersonId, YearIncome>>();
        for (var income : dependantIncomes) {
            LocalDate start = income.getStartDate();
            LocalDate end = income.getEndDate();
            LocalDate personStart = firstDays.getOrDefault(income.getPersonId(), planStart);
            LocalDate minStart = personStart.isAfter(planStart) ? personStart : planStart;
            LocalDate personEnd = lastDays.getOrDefault(income.getPersonId(), planEnd);
            LocalDate maxEnd = personEnd.isBefore(planEnd) ? personEnd : planEnd;
            LocalDate cap = end.isBefore(maxEnd) ? end : maxEnd;
            var dates = income.getFrequency()
                    .paymentDates(start)
                    .takeWhile(d -> !d.isAfter(cap))
                    .filter(d -> !d.isBefore(minStart))
                    .toList();
            if (dates.isEmpty()) {
                continue;
            }
            var scheduled = new HashMap<Year, Integer>();
            for (var d : dates) {
                scheduled.merge(Year.from(d), 1, Integer::sum);
            }
            var target = income.getAmount().rule(amountTables, market);
            var paysMade = new HashMap<Year, Integer>();
            var type = income.getType();
            for (var date : dates) {
                Year year = Year.from(date);
                int pays = scheduled.getOrDefault(year, 1);
                Money amount = target.payment(year, paysMade.merge(year, 1, Integer::sum), pays);
                if (!amount.isPositive()) {
                    continue;
                }
                YearIncome added = switch (type) {
                    case SALARY -> YearIncome.NONE.withEmploymentIncome(amount);
                    case DIVIDEND -> {
                        var divType = income.findDividendType().orElse(DividendType.NON_ELIGIBLE);
                        var addedDiv = Dividends.of(divType, amount);
                        if (divType == DividendType.CAPITAL) {
                            yield YearIncome.NONE.withDividends(addedDiv);
                        }
                        var slipPayer = PayerId.of(income.getId().value());
                        var slip = divType == DividendType.ELIGIBLE
                                ? T5Slip.builder()
                                        .payerId(slipPayer)
                                        .eligibleDividends(amount)
                                        .build()
                                : T5Slip.builder()
                                        .payerId(slipPayer)
                                        .nonEligibleDividends(amount)
                                        .build();
                        yield YearIncome.NONE
                                .withOtherT5Slips(Map.of(slipPayer, slip))
                                .withDividends(addedDiv);
                    }
                    default -> YearIncome.NONE.withOtherIncome(amount);
                };
                if (!added.isEmpty()) {
                    byYear.computeIfAbsent(year, _ -> new LinkedHashMap<>())
                            .merge(income.getPersonId(), added, YearIncome::plus);
                }
            }
        }
        return new DependantIncomes(byYear);
    }

    YearIncome in(Year year, PersonId personId) {
        return byYear.getOrDefault(year, Map.of()).getOrDefault(personId, YearIncome.NONE);
    }

    /** Employment income earned by dependants by calendar year, for RRSP deduction room accrual (ITA s. 146(1)). */
    Map<Year, Map<PersonId, Money>> earnedIncomeByYear() {
        if (byYear.isEmpty()) {
            return Map.of();
        }
        var result = new LinkedHashMap<Year, Map<PersonId, Money>>();
        byYear.forEach((year, byPerson) -> {
            var map = new LinkedHashMap<PersonId, Money>();
            byPerson.forEach((person, income) -> {
                if (income.employmentIncome().isPositive()) {
                    map.put(person, income.employmentIncome());
                }
            });
            if (!map.isEmpty()) {
                result.put(year, map);
            }
        });
        return result;
    }

    /** Entered non-corporate dividends received by each dependant in {@code year}. */
    Map<PersonId, Dividends> dividendsIn(Year year) {
        var forYear = byYear.get(year);
        if (forYear == null || forYear.isEmpty()) {
            return Map.of();
        }
        var result = new LinkedHashMap<PersonId, Dividends>();
        forYear.forEach((person, income) -> {
            if (income.dividends().total().isPositive()) {
                result.put(person, income.dividends());
            }
        });
        return result;
    }

    @With
    @Builder(toBuilder = true)
    record YearIncome(
            Money employmentIncome, Money otherIncome, Map<PayerId, T5Slip> otherT5Slips, Dividends dividends) {

        static final YearIncome NONE = YearIncome.builder()
                .employmentIncome(Money.ZERO)
                .otherIncome(Money.ZERO)
                .otherT5Slips(Map.of())
                .dividends(Dividends.NONE)
                .build();

        YearIncome {
            requireNonNull(employmentIncome);
            requireNonNull(otherIncome);
            otherT5Slips = unmodifiableMap(new LinkedHashMap<>(otherT5Slips));
            requireNonNull(dividends);
        }

        boolean isEmpty() {
            return employmentIncome.isZero()
                    && otherIncome.isZero()
                    && otherT5Slips.isEmpty()
                    && dividends.total().isZero();
        }

        YearIncome plus(YearIncome other) {
            var slips = new LinkedHashMap<>(otherT5Slips);
            other.otherT5Slips.forEach((payer, slip) -> slips.merge(payer, slip, T5Slip::plus));
            return YearIncome.builder()
                    .employmentIncome(employmentIncome.plus(other.employmentIncome))
                    .otherIncome(otherIncome.plus(other.otherIncome))
                    .otherT5Slips(slips)
                    .dividends(dividends.plus(other.dividends))
                    .build();
        }
    }
}
