package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByCalendarYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.EarlierYearRemuneration;
import com.jagsits.financial.corporate.tax.UnpaidRemuneration;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomePayment;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The salaries plan corporations couldn't pay when due, from the incomes as declared and as paid: each salary's unpaid
 * pay is owed until a later payment pays it, oldest first. What a payer owes is its own taxation year's (ITA s.
 * 78(4): "unpaid on the day that is 180 days after the end of the taxation year in which the expense was incurred"),
 * accrued on that year's last day.
 *
 * @param missed each year's salaries not paid when due, by payer
 * @param owedAtDeath each employee's salary still owed when they die, by the year: a right or thing, on their final
 *                    return (ITA s. 70(2))
 * @param accruals each taxation year a payer owes salaries at its start or end, or pays an earlier year's: what its
 *                 statements accrue on its last day (the owing's change, booked as the year's salary expense beside the
 *                 pay made), and the facts of s. 78(4)
 */
@Builder(toBuilder = true)
record SalaryArrears(
        @ByCalendarYear("the household's year the pay was due in")
        Map<Year, Map<CorporationId, Money>> missed,

        @ByCalendarYear("the calendar year of the death") Map<Year, Map<PersonId, Money>> owedAtDeath,
        List<CorporateFlow.UnpaidSalaries> accruals)
        implements FlowContributor {

    static final SalaryArrears NONE = SalaryArrears.builder()
            .missed(Map.of())
            .owedAtDeath(Map.of())
            .accruals(List.of())
            .build();

    SalaryArrears {
        missed = unmodifiableMap(new LinkedHashMap<>(missed));
        owedAtDeath = unmodifiableMap(new LinkedHashMap<>(owedAtDeath));
        accruals = List.copyOf(accruals);
    }

    /** Pay owed, of the payer's taxation year it was due in. */
    @Builder(toBuilder = true)
    private record Owed(TaxYear earned, Money amount) {
        private Owed {
            requireNonNull(earned);
            requireNonNull(amount);
        }
    }

    /**
     * @param payers each plan corporation, whose taxation years its arrears are kept by
     */
    static SalaryArrears of(
            List<Income> incomes,
            List<IncomeYear> declared,
            List<IncomeYear> paid,
            Function<PersonId, LocalDate> death,
            Function<CorporationId, Corporation> payers) {
        var missed = new LinkedHashMap<Year, Map<CorporationId, Money>>();
        var owing = new LinkedHashMap<TaxYear, Map<CorporationId, Money>>();
        var parts = new LinkedHashMap<TaxYear, Map<CorporationId, List<UnpaidRemuneration>>>();
        var owedAtDeath = new LinkedHashMap<Year, Map<PersonId, Money>>();
        for (var income : incomes) {
            var payerId = income.employment(incomes).findPayerId();
            if (payerId.isEmpty()) {
                continue;
            }
            var payer = payerId.get();
            var corporation = payers.apply(payer);
            var due = salaries(declared, income.getId());
            var made = salaries(paid, income.getId());
            if (due.equals(made)) {
                continue;
            }
            var dates = new TreeSet<>(due.keySet());
            dates.addAll(made.keySet());
            var queue = new ArrayDeque<Owed>();
            var byYear = new TreeMap<Year, List<LocalDate>>();
            dates.forEach(d ->
                    byYear.computeIfAbsent(Year.from(d), _ -> new ArrayList<>()).add(d));
            LocalDate died = death.apply(income.getPersonId());
            boolean counted = false;
            var years = declared.stream().map(IncomeYear::year).toList();
            // The payer's taxation year the walk is in: what it owes is recorded as each ends.
            TaxYear open = corporation.taxYearContaining(dates.first());
            for (var year : years) {
                for (var date : byYear.getOrDefault(year, List.of())) {
                    if (!counted && date.isAfter(died)) {
                        counted = true;
                        owe(owedAtDeath, died, income.getPersonId(), queue);
                    }
                    while (open.end().isBefore(date)) {
                        owingAtEndOf(open, payer, queue, owing);
                        open = corporation.taxYearAfter(open);
                    }
                    Money base = due.getOrDefault(date, Money.ZERO);
                    Money pay = made.getOrDefault(date, Money.ZERO);
                    if (pay.minus(base).isPositive()) {
                        settle(queue, pay.minus(base), date, open, payer, parts);
                    } else if (base.minus(pay).isPositive()) {
                        queue.add(Owed.builder()
                                .earned(open)
                                .amount(base.minus(pay))
                                .build());
                        add(missed, year, payer, base.minus(pay));
                    }
                }
                if (!counted && year.equals(Year.from(died))) {
                    counted = true;
                    owe(owedAtDeath, died, income.getPersonId(), queue);
                }
            }
            // Through the plan's last day: each year ended by then, and the one it leaves open.
            LocalDate last = Years.lastDay(years.getLast());
            while (!open.start().isAfter(last)) {
                owingAtEndOf(open, payer, queue, owing);
                open = corporation.taxYearAfter(open);
            }
            queue.forEach(owed -> unpaidPart(parts, owed.earned(), payer, owed.amount(), null));
        }
        return SalaryArrears.builder()
                .missed(missed)
                .owedAtDeath(owedAtDeath)
                .accruals(accruals(owing, parts, payers))
                .build();
    }

    /** What the payer still owes as its taxation year ends, added to its other salaries' of that year. */
    private static void owingAtEndOf(
            TaxYear taxYear, CorporationId payer, Deque<Owed> queue, Map<TaxYear, Map<CorporationId, Money>> owing) {
        Money left = queue.stream().map(Owed::amount).collect(Money.summing());
        if (left.isPositive()) {
            owing.computeIfAbsent(taxYear, _ -> new LinkedHashMap<>()).merge(payer, left, Money::plus);
        }
    }

    private static void owe(
            Map<Year, Map<PersonId, Money>> owedAtDeath, LocalDate died, PersonId employee, Deque<Owed> queue) {
        Money owed = queue.stream().map(Owed::amount).collect(Money.summing());
        if (owed.isPositive()) {
            owedAtDeath
                    .computeIfAbsent(Year.from(died), _ -> new LinkedHashMap<>())
                    .merge(employee, owed, Money::plus);
        }
    }

    /**
     * Pays what's owed, oldest first: a part of a taxation year's pay paid in a later one is unpaid at its end, paid on
     * the day (the calculator's s. 78(4) tests it against the year's end).
     *
     * @param paidIn the payer's taxation year holding {@code date}
     */
    private static void settle(
            Deque<Owed> queue,
            Money paid,
            LocalDate date,
            TaxYear paidIn,
            CorporationId payer,
            Map<TaxYear, Map<CorporationId, List<UnpaidRemuneration>>> parts) {
        Money left = paid;
        while (left.isPositive() && !queue.isEmpty()) {
            var oldest = queue.removeFirst();
            Money take = left.min(oldest.amount());
            TaxYear earned = oldest.earned();
            if (!paidIn.equals(earned)) {
                unpaidPart(parts, earned, payer, take, date);
            }
            if (oldest.amount().minus(take).isPositive()) {
                queue.addFirst(
                        oldest.toBuilder().amount(oldest.amount().minus(take)).build());
            }
            left = left.minus(take);
        }
    }

    private static Map<LocalDate, Money> salaries(List<IncomeYear> years, IncomeId incomeId) {
        var salaries = new HashMap<LocalDate, Money>();
        years.forEach(y -> y.payments().stream()
                .filter(p ->
                        (p.type() == IncomePayment.Type.SALARY || p.type() == IncomePayment.Type.SALARY_OWED_AT_DEATH)
                                && incomeId.equals(p.incomeId()))
                .forEach(p -> salaries.merge(p.date(), p.gross(), Money::plus)));
        return salaries;
    }

    private static void unpaidPart(
            Map<TaxYear, Map<CorporationId, List<UnpaidRemuneration>>> parts,
            TaxYear earned,
            CorporationId payer,
            Money amount,
            @Nullable LocalDate paid) {
        parts.computeIfAbsent(earned, _ -> new LinkedHashMap<>())
                .computeIfAbsent(payer, _ -> new ArrayList<>())
                .add(UnpaidRemuneration.builder()
                        .amount(amount)
                        .paymentDate(paid)
                        .build());
    }

    private static void add(Map<Year, Map<CorporationId, Money>> into, Year year, CorporationId payer, Money amount) {
        into.computeIfAbsent(year, _ -> new LinkedHashMap<>()).merge(payer, amount, Money::plus);
    }

    /**
     * Each earlier year's unpaid parts by the payer's taxation year they're paid in, by payer, each naming the year it
     * was earned in by the calendar year that one ends in (the corporate tax request's).
     */
    private static Map<TaxYear, Map<CorporationId, List<EarlierYearRemuneration>>> earlierYearsPaid(
            Map<TaxYear, Map<CorporationId, List<UnpaidRemuneration>>> unpaid,
            Function<CorporationId, Corporation> payers) {
        var earlierYearsPaid = new TreeMap<TaxYear, Map<CorporationId, List<EarlierYearRemuneration>>>();
        for (var year : unpaid.entrySet()) {
            for (var payer : year.getValue().entrySet()) {
                for (var part : payer.getValue()) {
                    if (part.findPaymentDate().isEmpty()) {
                        continue;
                    }
                    LocalDate paid = part.findPaymentDate().get();
                    earlierYearsPaid
                            .computeIfAbsent(
                                    payers.apply(payer.getKey()).taxYearContaining(paid), _ -> new LinkedHashMap<>())
                            .computeIfAbsent(payer.getKey(), _ -> new ArrayList<>())
                            .add(EarlierYearRemuneration.builder()
                                    .year(year.getKey().endsIn())
                                    .yearEnd(year.getKey().end())
                                    .amount(part.getAmount())
                                    .paymentDate(paid)
                                    .build());
                }
            }
        }
        return earlierYearsPaid;
    }

    /**
     * The payers' accruals, in the order of their taxation years' last days: one for each year a payer owes salaries at
     * its start or end, or pays an earlier year's.
     *
     * @param owing what each payer still owes at each of its taxation years' ends
     * @param unpaid each taxation year's salaries unpaid at its end, by payer, each part with the day it's paid (none:
     *     never), the facts the corporate tax calculator's s. 78(4) reads
     */
    private static List<CorporateFlow.UnpaidSalaries> accruals(
            Map<TaxYear, Map<CorporationId, Money>> owing,
            Map<TaxYear, Map<CorporationId, List<UnpaidRemuneration>>> unpaid,
            Function<CorporationId, Corporation> payers) {
        var earlierYearsPaid = earlierYearsPaid(unpaid, payers);
        // What each payer owed as its year started: the year before's, by the year after it.
        var owedBefore = new LinkedHashMap<TaxYear, Map<CorporationId, Money>>();
        owing.forEach((taxYear, byPayer) -> byPayer.forEach((payer, owed) -> owedBefore
                .computeIfAbsent(payers.apply(payer).taxYearAfter(taxYear), _ -> new LinkedHashMap<>())
                .put(payer, owed)));
        var years = new TreeSet<TaxYear>(owing.keySet());
        years.addAll(owedBefore.keySet());
        years.addAll(earlierYearsPaid.keySet());
        var accruals = new ArrayList<CorporateFlow.UnpaidSalaries>();
        for (var year : years) {
            var ofTheYear =
                    new LinkedHashSet<>(owing.getOrDefault(year, Map.of()).keySet());
            ofTheYear.addAll(owedBefore.getOrDefault(year, Map.of()).keySet());
            ofTheYear.addAll(earlierYearsPaid.getOrDefault(year, Map.of()).keySet());
            for (var payer : ofTheYear) {
                Money owed = owing.getOrDefault(year, Map.of()).getOrDefault(payer, Money.ZERO);
                Money before = owedBefore.getOrDefault(year, Map.of()).getOrDefault(payer, Money.ZERO);
                accruals.add(CorporateFlow.UnpaidSalaries.builder()
                        .date(year.end())
                        .amount(owed.minus(before))
                        .owing(owed)
                        .unpaid(unpaid.getOrDefault(year, Map.of()).getOrDefault(payer, List.of()))
                        .earlierYearsPaid(
                                earlierYearsPaid.getOrDefault(year, Map.of()).getOrDefault(payer, List.of()))
                        .corporationId(payer)
                        .build());
            }
        }
        return accruals;
    }

    @Override
    public void addTo(PlanFlows flows) {
        accruals.forEach(flows::add);
    }
}
