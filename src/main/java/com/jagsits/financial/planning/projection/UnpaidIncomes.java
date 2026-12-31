package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomePayment;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.Builder;

@Builder(toBuilder = true)
record UnpaidIncomes(Map<Year, Map<CorporationId, Unpaid>> years) {

    static final UnpaidIncomes NONE = UnpaidIncomes.builder().years(Map.of()).build();

    UnpaidIncomes {
        years = unmodifiableMap(new LinkedHashMap<>(years));
    }

    @Builder(toBuilder = true)
    record Unpaid(Money salaries, Money dividends) {
        Unpaid {
            requireNonNull(salaries);
            requireNonNull(dividends);
        }
    }

    static UnpaidIncomes of(
            List<Income> incomes, List<IncomeYear> declared, List<IncomeYear> paid, SalaryArrears arrears) {
        var payers = new HashMap<IncomeId, CorporationId>();
        incomes.forEach(i -> i.findPayerId().ifPresent(payer -> payers.put(i.getId(), payer)));
        var salaries = arrears.missed();
        var dividends = new LinkedHashMap<Year, Map<CorporationId, Money>>();
        add(declared, payers, dividends, identity());
        add(paid, payers, dividends, Money::negate);
        var years = new LinkedHashMap<Year, Map<CorporationId, Unpaid>>();
        for (var year : declared) {
            var bySalary = salaries.getOrDefault(year.year(), Map.of());
            var byDividend = dividends.getOrDefault(year.year(), Map.of());
            var payersOwing = new LinkedHashSet<>(bySalary.keySet());
            payersOwing.addAll(byDividend.keySet());
            var each = new LinkedHashMap<CorporationId, Unpaid>();
            for (var payer : payersOwing) {
                var unpaid = Unpaid.builder()
                        .salaries(bySalary.getOrDefault(payer, Money.ZERO))
                        .dividends(byDividend.getOrDefault(payer, Money.ZERO))
                        .build();
                if (unpaid.salaries().isPositive() || unpaid.dividends().isPositive()) {
                    each.put(payer, unpaid);
                }
            }
            if (!each.isEmpty()) {
                years.put(year.year(), each);
            }
        }
        return UnpaidIncomes.builder().years(years).build();
    }

    private static void add(
            List<IncomeYear> years,
            Map<IncomeId, CorporationId> payers,
            Map<Year, Map<CorporationId, Money>> dividends,
            Function<Money, Money> sign) {
        for (var year : years) {
            for (var p : year.payments()) {
                var payer = p.incomeId() == null ? null : payers.get(p.incomeId());
                // A salary not paid is owed (SalaryArrears).
                if (payer == null
                        || p.type() == IncomePayment.Type.OTHER
                        || p.type() == IncomePayment.Type.SALARY
                        || p.type() == IncomePayment.Type.SALARY_OWED_AT_DEATH) {
                    continue;
                }
                dividends
                        .computeIfAbsent(year.year(), _ -> new LinkedHashMap<>())
                        .merge(payer, sign.apply(p.gross()), Money::plus);
            }
        }
    }

    /**
     * The first year a corporation didn't pay a salary when due: as a shortfall, a plan that doesn't isn't one that
     * works.
     */
    Optional<Year> findFirstSalaryYear() {
        return years.entrySet().stream()
                .filter(y -> y.getValue().values().stream()
                        .anyMatch(u -> u.salaries().isPositive()))
                .map(Map.Entry::getKey)
                .min(naturalOrder());
    }

    List<Warning> warnings(Function<CorporationId, Corporation> corporations) {
        var warnings = new ArrayList<Warning>();
        years.forEach((year, payers) -> payers.forEach((payer, unpaid) -> {
            if (unpaid.salaries().isPositive()) {
                warnings.add(Warning.builder()
                        .year(year)
                        .code("SALARY_NOT_PAID")
                        .about(List.of(payer))
                        .amount(unpaid.salaries())
                        .message(String.format(
                                "%s couldn't pay this of the year's salaries when due: not the employee's"
                                        + " income until it's paid (ITA s. 5). It's owed, asked again with the next pay (after the"
                                        + " last, each December 31), and deducted when paid, or in the year earned if paid within 180"
                                        + " days of its end (s. 78(4)).",
                                corporations.apply(payer).displayName()))
                        .build());
            }
            if (unpaid.dividends().isPositive()) {
                warnings.add(Warning.builder()
                        .year(year)
                        .code("DIVIDENDS_NOT_PAID")
                        .about(List.of(payer))
                        .amount(unpaid.dividends())
                        .message(String.format(
                                "%s couldn't pay this of the dividends declared to its shareholders: a"
                                        + " corporation can't pay a dividend it can't afford (%s), so it isn't paid or"
                                        + " received.",
                                corporations.apply(payer).displayName(),
                                corporations.apply(payer).corporationsStatute().getSolvencyTest()))
                        .build());
            }
        }));
        return warnings;
    }
}
