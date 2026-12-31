package com.jagsits.financial.planning.budget;

import static org.apache.commons.collections4.CollectionUtils.isEmpty;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.BudgetItemId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AmountRule;
import com.jagsits.financial.planning.common.AmountTables;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.MaritalStatus;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.person.Timeline;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultBudgetProjector implements BudgetProjector {

    private final AmountTables tables;

    @Override
    public List<BudgetYear> project(Budget budget, Market market, Timeline timeline, LifeEvents events) {
        var inflation = market.prices();
        var basis = timeline.getPerson(budget.getAgeBasisPersonId());
        var dates = new HashMap<BudgetItemId, Map<Year, List<LocalDate>>>();
        budget.getExpenses().forEach(e -> dates.put(e.getId(), paymentDatesByYear(e, timeline)));
        budget.getTransfers().forEach(t -> dates.put(t.getId(), paymentDatesByYear(t, timeline)));
        var expenseAmounts = budget.getExpenses().stream()
                .map(e -> e.getAmount().rule(tables, market))
                .toList();
        var transferAmounts = budget.getTransfers().stream()
                .map(t -> t.getAmount().rule(tables, market))
                .toList();
        var sharesByGroup = indexGroupShares(budget.getGroupShares(), events);

        return timeline.years()
                .map(year -> {
                    var ages = new LinkedHashMap<PersonId, Integer>();
                    timeline.people().stream()
                            .filter(p -> events.isAlive(p.getId(), year))
                            .forEach(p -> ages.put(p.getId(), p.ageIn(year)));
                    boolean survivor = ages.keySet().stream()
                            .anyMatch(id -> events.maritalStatus(id, year) == MaritalStatus.WIDOWED);
                    var ledger = new YearLedger();
                    for (int e = 0; e < budget.getExpenses().size(); e++) {
                        var expense = budget.getExpenses().get(e);
                        var yearDates =
                                dates.getOrDefault(expense.getId(), Map.of()).getOrDefault(year, List.of());
                        switch (expenseAmounts.get(e)) {
                            case AmountRule.Scheduled scheduled -> {
                                WorkingMoney estimate = scheduled
                                        .payment(year, 1, Math.max(1, yearDates.size()))
                                        .times(scheduleFactor(expense, basis.ageIn(year)));
                                if (survivor && expense.getFrequency().isRecurring()) {
                                    estimate = estimate.times(expense.getSurvivorFactor());
                                }
                                // Paid at the cent, the year's estimate exact.
                                Money amount = estimate.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                                var paidBy = expense.findPaidBy().orElse(null);
                                if (paidBy != null) {
                                    int open = paidUntilClosing(
                                            yearDates,
                                            events.findLastDay(paidBy.getCorporationId())
                                                    .orElse(LocalDate.MAX));
                                    if (open == 0) {
                                        addPayments(ledger.payments, expense, amount, yearDates);
                                    } else if (!amount.isZero()) {
                                        ledger.addCorporatePayments(
                                                expense, paidBy, amount, yearDates.subList(0, open));
                                        addPayments(
                                                ledger.payments,
                                                expense,
                                                amount,
                                                yearDates.subList(open, yearDates.size()));
                                    }
                                } else if (!amount.isZero()
                                        && !expense.isInKind()
                                        && expense.getGroup() != null
                                        && expense.findCarryingChargeFor().isEmpty()
                                        && sharesByGroup.containsKey(expense.getGroup())) {
                                    var groupShares = sharesByGroup.get(expense.getGroup());
                                    for (var date : yearDates) {
                                        var matched = findGroupShare(groupShares, date);
                                        if (matched == null) {
                                            addPayments(ledger.payments, expense, amount, List.of(date));
                                        } else {
                                            ledger.addCorporatePayments(expense, matched, amount, List.of(date));
                                        }
                                    }
                                } else {
                                    addPayments(ledger.payments, expense, amount, yearDates);
                                }
                            }
                            case AmountRule.OnTheDay onTheDay -> {
                                for (int k = 0; k < yearDates.size(); k++) {
                                    var payment = AmountRule.YearPayment.builder()
                                            .left(yearDates.size() - k)
                                            .count(yearDates.size())
                                            .build();
                                    ledger.payments.add(expensePayment(
                                            expense, yearDates.get(k), Money.ZERO, onTheDay.payment(payment)));
                                }
                            }
                        }
                    }

                    for (int i = 0; i < budget.getTransfers().size(); i++) {
                        var transfer = budget.getTransfers().get(i);
                        var yearDates =
                                dates.getOrDefault(transfer.getId(), Map.of()).getOrDefault(year, List.of());
                        var each = Payment.Transfer.builder()
                                .amount(Money.ZERO)
                                .transferId(transfer.getId())
                                .fromAccountId(transfer.getFromAccountId())
                                .toAccountId(transfer.getToAccountId())
                                .rrspWithdrawal(transfer.findRrspWithdrawal().orElse(null))
                                .fhsaQualifyingWithdrawal(transfer.isFhsaQualifyingWithdrawal())
                                .childBenefits(transfer.getAmount() instanceof PlanAmount.ChildBenefits);
                        switch (transferAmounts.get(i)) {
                            case AmountRule.Scheduled scheduled -> {
                                int count = Math.max(1, yearDates.size());
                                // Paid at the cent, the year's estimate exact.
                                for (int k = 0; k < yearDates.size(); k++) {
                                    Money pay = scheduled.payment(year, k + 1, count);
                                    if (!pay.isZero()) {
                                        ledger.payments.add(each.date(yearDates.get(k))
                                                .amount(pay)
                                                .build());
                                    }
                                }
                            }
                            case AmountRule.OnTheDay onTheDay -> {
                                for (int k = 0; k < yearDates.size(); k++) {
                                    var payment = AmountRule.YearPayment.builder()
                                            .left(yearDates.size() - k)
                                            .count(yearDates.size())
                                            .build();
                                    ledger.payments.add(each.date(yearDates.get(k))
                                            .dayAmount(onTheDay.payment(payment))
                                            .build());
                                }
                            }
                        }
                    }

                    return BudgetYear.builder()
                            .year(year)
                            .ages(ages)
                            .survivor(survivor)
                            .inflationFactor(inflation.at(year))
                            .payments(byDate(ledger.payments))
                            .taxableBenefits(ledger.benefits)
                            .employeeBenefits(ledger.employeeBenefits)
                            .build();
                })
                .toList();
    }

    /**
     * A year's payments by date, a day's in the order added (as a stable sort), placed by day of the year in one pass.
     */
    private static List<Payment> byDate(List<Payment> payments) {
        int[] days = new int[payments.size()];
        int[] next = new int[368];
        for (int i = 0; i < days.length; i++) {
            days[i] = payments.get(i).date().getDayOfYear();
            next[days[i] + 1]++;
        }
        for (int day = 1; day < next.length; day++) {
            next[day] += next[day - 1];
        }
        var sorted = new Payment[payments.size()];
        for (int i = 0; i < days.length; i++) {
            sorted[next[days[i]]++] = payments.get(i);
        }
        return Arrays.asList(sorted);
    }

    /**
     * How many of a year's payment dates a corporation pays its share on: those to its last day (its closing, or the
     * day before an earlier estate's wind-up of it, LifeEvents.findLastDay). The household pays the rest in full, as a
     * wound-up corporation pays nothing.
     */
    private static int paidUntilClosing(List<LocalDate> dates, LocalDate closing) {
        int open = 0;
        while (open < dates.size() && !dates.get(open).isAfter(closing)) {
            open++;
        }
        return open;
    }

    private static void addPayments(List<Payment> payments, Expense expense, Money amount, List<LocalDate> dates) {
        if (amount.isZero()) {
            return;
        }
        var carryingChargeFor = expense.findCarryingChargeFor();
        dates.forEach(date -> payments.add(carryingChargeFor
                .<Payment>map(account -> Payment.CarryingCharge.builder()
                        .date(date)
                        .amount(amount)
                        .expenseId(expense.getId())
                        .fromAccountId(expense.getFromAccountId())
                        .forAccountId(account)
                        .build())
                .orElseGet(() -> expensePayment(expense, date, amount, null))));
    }

    private static Payment.Expense expensePayment(
            Expense expense, LocalDate date, Money amount, AmountRule.@Nullable DayAmount dayAmount) {
        return Payment.Expense.builder()
                .date(date)
                .amount(amount)
                .expenseId(expense.getId())
                .fromAccountId(expense.getFromAccountId())
                .dayAmount(dayAmount)
                .inKind(expense.isInKind() && expense.findPaidBy().isEmpty())
                .character(expense.taxCharacter())
                .donor(
                        expense.taxCharacter() == TaxCharacter.DONATION
                                ? expense.findDonor().orElse(null)
                                : null)
                .forPersonId(expense.findForPersonId().orElse(null))
                .medicalKind(expense.taxCharacter() == TaxCharacter.MEDICAL_EXPENSE ? expense.getMedicalKind() : null)
                .careOrSupervision(
                        expense.taxCharacter() == TaxCharacter.MEDICAL_EXPENSE && expense.isCareOrSupervision())
                .schoolCost(expense.isSchoolCost())
                .businessPart(expense.findBusinessPart().orElse(null))
                .build();
    }

    static Map<Year, List<LocalDate>> paymentDatesByYear(BudgetItem item, Timeline timeline) {
        LocalDate start = item.getStartDate();
        LocalDate last = Years.lastDay(timeline.getLastYear());
        LocalDate end = item.findEndDate().filter(e -> e.isBefore(last)).orElse(last);
        var byYear = new HashMap<Year, List<LocalDate>>();
        List<LocalDate> yearDates = new ArrayList<>();
        LocalDate yearEnd = LocalDate.MIN;
        for (var dates = item.getFrequency().paymentDates(start).iterator(); dates.hasNext(); ) {
            var date = dates.next();
            if (date.isAfter(end)) {
                break;
            }
            if (date.isBefore(timeline.startDate())) {
                continue;
            }
            if (date.isAfter(yearEnd)) {
                var year = Year.from(date);
                yearEnd = Years.lastDay(year);
                yearDates = byYear.computeIfAbsent(year, _ -> new ArrayList<>());
            }
            yearDates.add(date);
        }
        return byYear;
    }

    @Builder
    private record ActiveShare(LocalDate firstDay, LocalDate lastDay, Expense.PaidBy paidBy) {}

    private static Map<String, List<ActiveShare>> indexGroupShares(List<GroupShare> groupShares, LifeEvents events) {
        if (groupShares.isEmpty()) {
            return Map.of();
        }
        var byGroup = new HashMap<String, List<ActiveShare>>();
        for (var share : groupShares) {
            var span = share.getSpan();
            LocalDate firstDay = span.findStarts().isEmpty()
                    ? LocalDate.MIN
                    : span.findFirstDay(events).orElse(null);
            if (firstDay == null) {
                continue;
            }
            LocalDate spanEnd = span.findLastDay(events).orElse(LocalDate.MAX);
            LocalDate corpEnd =
                    events.findLastDay(share.getPaidBy().getCorporationId()).orElse(LocalDate.MAX);
            LocalDate lastDay = spanEnd.isBefore(corpEnd) ? spanEnd : corpEnd;
            if (!lastDay.isBefore(firstDay)) {
                byGroup.computeIfAbsent(share.getGroup(), _ -> new ArrayList<>())
                        .add(ActiveShare.builder()
                                .firstDay(firstDay)
                                .lastDay(lastDay)
                                .paidBy(share.getPaidBy())
                                .build());
            }
        }
        return byGroup;
    }

    private static Expense.@Nullable PaidBy findGroupShare(List<ActiveShare> shares, LocalDate date) {
        for (var share : shares) {
            if (!date.isBefore(share.firstDay()) && !date.isAfter(share.lastDay())) {
                return share.paidBy();
            }
        }
        return null;
    }

    private static final class YearLedger {

        final List<Payment> payments = new ArrayList<>();
        final Map<PersonId, Money> benefits = new LinkedHashMap<>();
        final Map<PersonId, Map<CorporationId, Money>> employeeBenefits = new LinkedHashMap<>();

        void addCorporatePayments(
                Expense expense, Expense.PaidBy paidBy, Money amount, List<LocalDate> corporateDates) {
            Money corporate = amount.times(paidBy.getShare()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            corporateDates.forEach(date -> payments.add(Payment.CorporateExpense.builder()
                    .date(date)
                    .amount(corporate)
                    .expenseId(expense.getId())
                    .fromAccountId(expense.getFromAccountId())
                    .donation(expense.taxCharacter() == TaxCharacter.DONATION)
                    .inKind(expense.isInKind())
                    .paidBy(paidBy)
                    .build()));
            Money corporatePaid = corporate.times(corporateDates.size());
            paidBy.findTaxableBenefitTo().ifPresent(to -> {
                benefits.merge(to, corporatePaid, Money::plus);
                if (paidBy.isEmployeeBenefit()) {
                    employeeBenefits
                            .computeIfAbsent(to, _ -> new LinkedHashMap<>())
                            .merge(paidBy.getCorporationId(), corporatePaid, Money::plus);
                }
            });
            addPayments(payments, expense, amount.minus(corporate), corporateDates);
        }
    }

    static Factor scheduleFactor(Expense expense, int age) {
        if (isEmpty(expense.getSchedule())) {
            return Factor.ONE;
        }
        return expense.getSchedule().stream()
                .filter(s -> s.covers(age))
                .map(ScheduleSegment::getFactor)
                .findFirst()
                .orElse(Factor.ZERO);
    }
}
