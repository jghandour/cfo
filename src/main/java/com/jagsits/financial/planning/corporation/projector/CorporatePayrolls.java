package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByCalendarYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.payroll.PayrollCalculator;
import com.jagsits.financial.payroll.PayrollCalculator.PayrollResponse;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.planning.business.PayrollYearRequests;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * Each corporation's year of payroll, through the payroll calculator: the household's pays of the people it employs,
 * with what it pays apart from them, completed with how it remits (its associated group's amounts of the years before,
 * Income Tax Regulations s. 108(1.2)) and its payroll tax's facts (its associated group's share of the exemption); in
 * the year it closes, the closing as the day it ceased to carry on business and to have its establishment, its last.
 */
@RequiredArgsConstructor
final class CorporatePayrolls {

    private final PayrollCalculator calculator;
    private final List<Corporation> corporations;
    private final Market market;
    private final Year start;
    private final LifeEvents events;
    private final Associations associations;
    private final MonthlyWithholding withholding;

    @ByCalendarYear("a payroll's year")
    private final Map<Year, Map<CorporationId, PayrollRequest>> household;
    /** Each year's total remuneration by corporation, for those that paid any in the province of their payroll tax. */
    @ByCalendarYear("a payroll's year")
    private final Map<Year, Map<CorporationId, Money>> remunerationPaid = new HashMap<>();

    /** A corporation's calendar year of payroll as asked and answered. */
    @Builder(toBuilder = true)
    record Paid(Year year, PayrollRequest request, PayrollResponse response) {

        Paid {
            requireNonNull(year);
            requireNonNull(request);
            requireNonNull(response);
        }

        /** The remittance of the remitting period a pay made on {@code date} falls in. */
        PayrollCalculator.Remittance remittance(LocalDate date) {
            return response.remittances().stream()
                    .filter(r -> !date.isBefore(r.periodStart()) && !date.isAfter(r.periodEnd()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No remitting period for a pay on " + date));
        }
    }

    /**
     * The year's: each corporation that pays remuneration in it (none for one that pays none), its pays' remittances
     * then counted for the years after.
     */
    Map<CorporationId, Paid> year(Year y, List<CorporateFlow.Scheduled> flows) {
        var given = new LinkedHashMap<CorporationId, PayrollRequest>();
        for (var c : corporations) {
            var own = flows.stream()
                    .filter(f -> f.corporationId().equals(c.getId()))
                    .toList();
            given(c, y, own).ifPresent(request -> given.put(c.getId(), request));
        }
        var completed = new LinkedHashMap<CorporationId, PayrollRequest>();
        given.forEach((id, request) -> {
            var corporation = corporations.stream()
                    .filter(c -> c.getId().equals(id))
                    .findFirst()
                    .orElseThrow();
            var closing = closingIn(id, y);
            completed.put(
                    id,
                    request.toBuilder()
                            .remitting(remitting(corporation, y).toBuilder()
                                    .ceasedBusiness(closing.orElse(null))
                                    .build())
                            .payrollTax(request.getPayrollTax().toBuilder()
                                    .ceasedEstablishment(closing.orElse(null))
                                    .establishmentDays(
                                            closing.map(LocalDate::getDayOfYear).orElse(null))
                                    .yearsSubjectToTax(yearsSubjectToTax(corporation, y))
                                    .priorYearRemuneration(priorYearRemuneration(corporation, y)
                                            .orElse(null))
                                    .build())
                            .build());
        });
        var exemptions = exemptions(y, completed);
        var paid = new LinkedHashMap<CorporationId, Paid>();
        var byMonth = new HashMap<CorporationId, SortedMap<Integer, Money>>();
        completed.forEach((id, alone) -> {
            var request = alone.toBuilder()
                    .payrollTax(alone.getPayrollTax().toBuilder()
                            .groups(Optional.ofNullable(exemptions.get(id)).stream()
                                    .toList())
                            .build())
                    .build();
            var response = calculator.calculate(request);
            paid.put(
                    id,
                    Paid.builder().year(y).request(request).response(response).build());
            byMonth.put(id, response.remitting().remitted());
        });
        withholding.add(y, byMonth);
        var remunerated = new HashMap<CorporationId, Money>();
        paid.forEach((id, p) -> {
            if (p.response().payrollTax().remuneration().isPositive()) {
                remunerated.put(id, p.response().payrollTax().remuneration());
            }
        });
        remunerationPaid.put(y, remunerated);
        return paid;
    }

    /**
     * The years before in which it was subject to its payroll tax: those of the plan it paid remuneration in the
     * province in, whether or not it owed any (docs/model/payroll.md), and those before the plan its opening gives;
     * not given, the two before the plan's first year where it pays in that one (a convention: an employer in its
     * first is taken as past its first two years subject to the tax).
     */
    private Set<Year> yearsSubjectToTax(Corporation c, Year y) {
        var id = c.getId();
        var years = new HashSet<Year>();
        var before = c.getPayrollTaxBefore().findYearsSubjectToTax();
        if (before.isPresent()) {
            years.addAll(before.get());
        } else if (y.equals(start) || paidIn(id, start)) {
            years.add(start.minusYears(2));
            years.add(start.minusYears(1));
        }
        for (Year a = start; a.isBefore(y); a = a.plusYears(1)) {
            if (paidIn(id, a)) {
                years.add(a);
            }
        }
        return years;
    }

    /**
     * Last year's remuneration, nil for a year it paid none; in the plan's first, its last return's as its opening gives
     * it (none not given).
     */
    private Optional<Money> priorYearRemuneration(Corporation c, Year y) {
        if (y.equals(start)) {
            return c.getPayrollTaxBefore().findRemuneration();
        }
        return Optional.of(
                remunerationPaid.getOrDefault(y.minusYears(1), Map.of()).getOrDefault(c.getId(), Money.ZERO));
    }

    private boolean paidIn(CorporationId id, Year y) {
        return remunerationPaid.getOrDefault(y, Map.of()).containsKey(id);
    }

    /** The corporation's closing where it's in the year: its last day of business and of its establishment. */
    private Optional<LocalDate> closingIn(CorporationId id, Year y) {
        return events.findClosing(id).filter(day -> Year.from(day).equals(y));
    }

    /**
     * The days of the year a corporation has its establishment (the payroll tax's exemption proration): to its closing
     * in the year, none after a closing before it, else all of them.
     */
    private int establishmentDays(CorporationId id, Year y) {
        return events.findClosing(id)
                .map(day -> Year.from(day).isBefore(y) ? 0 : Year.from(day).equals(y) ? day.getDayOfYear() : y.length())
                .orElse(y.length());
    }

    /**
     * The household's year of pays of its employees, with what it pays apart from them in the province of its
     * establishment; none where it pays nothing.
     */
    private Optional<PayrollRequest> given(Corporation c, Year y, List<CorporateFlow.Scheduled> own) {
        var pays = household.getOrDefault(y, Map.of()).get(c.getId());
        var other = otherRemuneration(own);
        if (pays == null && other.isEmpty()) {
            return Optional.empty();
        }
        var request = pays != null ? pays : PayrollYearRequests.year(List.of(), market.indexation(), market.wages());
        return Optional.of(request.toBuilder()
                .payrollTax(request.getPayrollTax().toBuilder()
                        .province(c.getProvince())
                        .otherRemuneration(other)
                        .build())
                .build());
    }

    /**
     * What it pays apart from the pays: the employee benefits of those it pays no salary in the year, which have no
     * pay to be given with, each on its day (remuneration, as its payroll tax's statute has it). A salary
     * owed at an employee's death is a pay of the year it's paid (owedAtDeath).
     */
    private static List<PayrollRequest.OtherRemuneration> otherRemuneration(List<CorporateFlow.Scheduled> own) {
        var salaried = new HashSet<PersonId>();
        for (var flow : own) {
            if (flow instanceof CorporateFlow.Payroll p && !p.owedAtDeath() && p.personId() != null) {
                salaried.add(p.personId());
            }
        }
        var other = new ArrayList<PayrollRequest.OtherRemuneration>();
        for (var flow : own) {
            Money amount = Money.ZERO;
            if (flow instanceof CorporateFlow.Expense e
                    && e.employeeBenefit()
                    && (e.employee() == null || !salaried.contains(e.employee()))) {
                amount = e.amount();
            }
            if (amount.isPositive()) {
                other.add(PayrollRequest.OtherRemuneration.builder()
                        .paid(flow.date())
                        .amount(amount)
                        .build());
            }
        }
        return other;
    }

    /**
     * Each group of associated employers' agreement, for each corporation in one that pays remuneration in the year
     * with another (an employer, as its payroll tax's statute has it, is one that pays remuneration to an employee; one
     * alone is associated with no employer): the members' remuneration together, the most days any had its
     * establishment (empty for the whole year), each other member's remuneration, days and allocation, and its own
     * share. Each member's remuneration is the payroll calculator's, for its year of payroll asked alone; what the group
     * may allocate in all is the calculator's too, its total available exemption amount for the largest member's year
     * with the group's facts and nothing yet allocated. The agreement is the plan's (a convention, the statute leaving
     * it to the members): largest payroll first, each allocated what its own payroll can use and the rest left to the
     * next. Whether the group may allocate it, and how much of its share the member has, is the calculator's
     * (docs/model/payroll.md).
     */
    private Map<CorporationId, PayrollRequest.AssociatedGroup> exemptions(
            Year y, Map<CorporationId, PayrollRequest> alone) {
        var groups = new LinkedHashMap<Group, List<CorporationId>>();
        for (var c : corporations) {
            if (alone.containsKey(c.getId())) {
                associations
                        .groupOf(c.getId(), y)
                        .ifPresent(name -> groups.computeIfAbsent(
                                        Group.builder()
                                                .name(name)
                                                .province(c.getProvince())
                                                .build(),
                                        _ -> new ArrayList<>())
                                .add(c.getId()));
            }
        }
        var exemptions = new HashMap<CorporationId, PayrollRequest.AssociatedGroup>();
        groups.values().stream().filter(members -> members.size() > 1).forEach(members -> {
            var remuneration = new LinkedHashMap<CorporationId, Money>();
            members.forEach(id -> remuneration.put(
                    id,
                    calculator.calculate(getRequired(alone, id)).payrollTax().remuneration()));
            Money total = Money.sum(remuneration.values());
            int highest = members.stream()
                    .mapToInt(id -> establishmentDays(id, y))
                    .max()
                    .orElse(y.length());
            var largestFirst = members.stream()
                    .sorted(comparing((CorporationId id) -> getRequired(remuneration, id))
                            .reversed())
                    .toList();
            var allocated = new HashMap<CorporationId, Money>();
            members.forEach(id -> allocated.put(id, Money.ZERO));
            var group = GroupContext.builder()
                    .year(y)
                    .total(total)
                    .highest(highest)
                    .remuneration(remuneration)
                    .allocated(allocated)
                    .build();
            var first = largestFirst.getFirst();
            Money remaining = calculator
                    .calculate(withGroup(getRequired(alone, first), first, group))
                    .payrollTax()
                    .groups()
                    .getFirst()
                    .findTotalAvailableExemptionAmount()
                    .orElseThrow(() -> new IllegalStateException("the request gives the group's other members"));
            for (var id : largestFirst) {
                Money claimed = remaining.min(getRequired(remuneration, id));
                allocated.put(id, claimed);
                remaining = remaining.minus(claimed);
            }
            members.forEach(id -> exemptions.put(
                    id,
                    withGroup(getRequired(alone, id), id, group)
                            .getPayrollTax()
                            .getGroups()
                            .getFirst()));
        });
        return exemptions;
    }

    @Builder(toBuilder = true)
    private record GroupContext(
            Year year,
            Money total,
            int highest,

            @SharedMutable("transient read-once parameter record")
            Map<CorporationId, Money> remuneration,

            @SharedMutable("transient read-once parameter record")
            Map<CorporationId, Money> allocated) {
        private GroupContext {
            requireNonNull(year);
            requireNonNull(total);
            requireNonNull(remuneration);
            requireNonNull(allocated);
        }
    }

    /** A member's year of payroll in its group: the group's facts, the other members' and what each is allocated. */
    private PayrollRequest withGroup(PayrollRequest alone, CorporationId id, GroupContext group) {
        var y = group.year();
        var others = new ArrayList<PayrollRequest.Member>();
        group.remuneration().forEach((member, paid) -> {
            if (!member.equals(id)) {
                int days = establishmentDays(member, y);
                others.add(PayrollRequest.Member.builder()
                        .remuneration(paid)
                        .establishmentDays(days < y.length() ? days : null)
                        .allocated(getRequired(group.allocated(), member))
                        .build());
            }
        });
        return alone.toBuilder()
                .payrollTax(alone.getPayrollTax().toBuilder()
                        .groups(List.of(PayrollRequest.AssociatedGroup.builder()
                                .remuneration(group.total())
                                .highestDays(group.highest() < y.length() ? group.highest() : null)
                                .allocated(getRequired(group.allocated(), id))
                                .members(others)
                                .build()))
                        .build())
                .build();
    }

    /**
     * Its group's amounts and months of the two calendar years before (s. 108(1.2)), the plan's or its opening figures;
     * its opt-in to quarterly remitting (s. 108(1.12)) and its election to remit by the year before's average (s.
     * 108(1.11)), each the plan's own.
     */
    private PayrollRequest.Remitting remitting(Corporation c, Year y) {
        return PayrollRequest.Remitting.builder()
                .secondYearBefore(withholding.findSecondYearBefore(y, c.getId()).orElse(null))
                .firstYearBefore(withholding.findFirstYearBefore(y, c.getId()).orElse(null))
                .remitsQuarterly(c.isQuarterlyRemitter())
                .precedingYearElection(c.isPrecedingYearElection())
                .build();
    }

    /** An associated group for the payroll tax exemption, in one province, whose exemption it shares. */
    @Builder(toBuilder = true)
    private record Group(String name, Province province) {

        private Group {
            requireNonNull(name);
            requireNonNull(province);
        }
    }

    Snapshot snapshot() {
        var paidCopy = new HashMap<Year, Map<CorporationId, Money>>(remunerationPaid.size());
        remunerationPaid.forEach((y, byCorp) -> paidCopy.put(y, new HashMap<>(byCorp)));
        return new Snapshot(withholding.snapshot(), paidCopy);
    }

    void restore(Snapshot snapshot) {
        withholding.restore(snapshot.withholding);
        remunerationPaid.clear();
        snapshot.remunerationPaid.forEach((y, byCorp) -> remunerationPaid.put(y, new HashMap<>(byCorp)));
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final MonthlyWithholding.Snapshot withholding;

        @ByCalendarYear("a payroll's year")
        private final Map<Year, Map<CorporationId, Money>> remunerationPaid;
    }
}
