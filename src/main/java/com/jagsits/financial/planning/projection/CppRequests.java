package com.jagsits.financial.planning.projection;

import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.personal.benefit.child.ChildBenefitRules;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord;
import com.jagsits.financial.personal.benefit.cpp.CppEstimateRequest;
import com.jagsits.financial.personal.benefit.cpp.CppPensionSource;
import com.jagsits.financial.personal.benefit.cpp.CppServiceCanadaEstimate;
import com.jagsits.financial.personal.benefit.cpp.FutureEarnings;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.projector.ChildBenefitRequests;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.EarningsCppPension;
import com.jagsits.financial.planning.person.EstimateCppPension;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

final class CppRequests {

    private CppRequests() {}

    /**
     * The page's request: the pension at each start age, the plan's first payment's age in detail. With CPP in the
     * plan, on the projection's own request ({@code asked}: its source, the statement's years before the start and
     * the income received each month in the plan's, or Service Canada's estimate; its election to stop; its prices and
     * wages), so its start age's pension is the projection's. Without, a typical year's pay as future earnings.
     */
    static CppEstimateRequest pageRequest(Taxpayer person, DatedPlan plan, @Nullable CppEstimateRequest asked) {
        var request = CppEstimateRequest.builder()
                .birthDate(person.getBirthDate())
                .asOfYear(Year.from(plan.request().getStartDate()))
                .inflationRate(plan.request().getAssumptions().getInflationRate());
        if (asked == null || person.findCpp().isEmpty()) {
            var future = futureEarnings(person, plan).orElse(null);
            return request.source(
                            CppEarningsRecord.builder().futureEarnings(future).build())
                    .starts(CppCalculator.EachAge.builder().build())
                    .build();
        }
        var one = asked.getStarts().getOneStart();
        // The calculator starts at a whole age: the one reached by the month before the plan's first payment.
        YearMonth first = YearMonth.from(plan.events().getPensionStart(person.getId(), LifeEvent.Pension.CPP));
        return request.source(
                        switch (asked.getSource()) {
                            case CppEarningsRecord record -> record;
                            // EACH_AGE gives no post-retirement benefit, all an estimate's income received is for.
                            case CppServiceCanadaEstimate estimate ->
                                estimate.toBuilder().incomeReceived(Map.of()).build();
                        })
                .starts(CppCalculator.EachAge.builder()
                        .detailStartAge(person.ageOn(first.minusMonths(1).atEndOfMonth()))
                        .electedToStop(one.findElectedToStop().orElse(null))
                        .build())
                .prices(asked.findPrices().orElse(null))
                .wages(asked.findWages().orElse(null))
                .build();
    }

    /**
     * The person's months as a family allowance recipient (CPP Act s. 42(1), Regulations s. 77(1)): those given for
     * children not in the plan, and each plan child's months as a qualified dependant (ChildBenefitRules: to its death's
     * month and the six after it ITA s. 122.62(9) deems, the plan's dependant dying on its last year's December 31) that
     * the person is in, while alive: to the death's month, the one its familyAllowanceRecipientId names while alive ((a):
     * the spouse who "remained at home ... as the child's primary caregiver" stands for the recipient); else, and in
     * each deemed month (no one is at home as the caregiver of a child who has died), one the child benefits count it
     * for ((c): "considered to be an eligible individual" under s. 122.62, ChildBenefitRules.countedMonths). The
     * calculator keeps those before the child reaches seven.
     */
    private static List<CppEarningsRecord.FamilyAllowanceMonths> familyAllowanceMonths(
            Taxpayer person, EarningsCppPension cpp, DatedPlan plan, ChildBenefitRules childRules) {
        var months = new ArrayList<CppEarningsRecord.FamilyAllowanceMonths>();
        cpp.getFamilyAllowanceMonths()
                .forEach(given -> months.add(CppEarningsRecord.FamilyAllowanceMonths.builder()
                        .from(given.getFrom())
                        .to(given.getTo())
                        .childBorn(given.findChildBorn().orElse(null))
                        .build()));
        var events = plan.events();
        for (var child : plan.request().getDependants()) {
            if (child.getType() != Dependant.Type.CHILD) {
                continue;
            }
            LocalDate died = child.findLastYear().map(Years::lastDay).orElse(null);
            childRules
                    .qualifiedDependantMonths(child.getBirthDate(), died)
                    .ifPresent(dependant ->
                            months.addAll(childMonths(person, child, dependant, died, events, childRules)));
        }
        return months;
    }

    /** The runs of the child's months as a qualified dependant ({@code dependant}) that the person is in. */
    private static List<CppEarningsRecord.FamilyAllowanceMonths> childMonths(
            Taxpayer person,
            Dependant child,
            MonthPeriod dependant,
            @Nullable LocalDate died,
            LifeEvents events,
            ChildBenefitRules childRules) {
        var months = new ArrayList<CppEarningsRecord.FamilyAllowanceMonths>();
        YearMonth last = dependant.findTo().orElseThrow();
        var counted = countedFor(person, child, last, died, events, childRules);
        YearMonth from = null;
        for (YearMonth month = dependant.getFrom(); !month.isAfter(last); month = month.plusMonths(1)) {
            boolean recipient = recipientIn(person, child, month, died, counted, events);
            if (recipient && from == null) {
                from = month;
            }
            if (from != null && (!recipient || month.equals(last))) {
                months.add(CppEarningsRecord.FamilyAllowanceMonths.builder()
                        .from(from)
                        .to(recipient ? month : month.minusMonths(1))
                        .childBorn(YearMonth.from(child.getBirthDate()))
                        .build());
                from = null;
            }
        }
        return months;
    }

    private static boolean recipientIn(
            Taxpayer person,
            Dependant child,
            YearMonth month,
            @Nullable LocalDate died,
            Set<YearMonth> counted,
            LifeEvents events) {
        if (events.getDeath(person.getId()).isBefore(month.atDay(1))) {
            return false;
        }
        boolean deemed = died != null && YearMonth.from(died).isBefore(month);
        var named = child.findFamilyAllowanceRecipientId()
                .filter(id -> !deemed && !events.getDeath(id).isBefore(month.atDay(1)));
        if (named.isPresent()) {
            return named.get().equals(person.getId());
        }
        return counted.contains(month);
    }

    /**
     * The months the child benefits count the child as the person's qualified dependant, the child as the plan's child
     * benefits requests have it from its birth's month to {@code last}, with its death: each of the person's periods of
     * having ceased to reside read as a request's one departure and return, a month counted where none bars it.
     */
    private static Set<YearMonth> countedFor(
            Taxpayer person,
            Dependant child,
            YearMonth last,
            @Nullable LocalDate died,
            LifeEvents events,
            ChildBenefitRules rules) {
        var span = new ArrayList<YearMonth>();
        for (YearMonth month = YearMonth.from(child.getBirthDate());
                !month.isAfter(last);
                month = month.plusMonths(1)) {
            span.add(month);
        }
        return ChildBenefitRequests.child(child, person.getId(), span, died, events)
                .map(theirs ->
                        ChildBenefitRequests.countedWhileResident(span, theirs, person.periodsCeasedToReside(), rules))
                .orElse(Set.of());
    }

    private static List<CppEarningsRecord.Disability> disabilities(EarningsCppPension cpp) {
        return cpp.getDisabilities().stream()
                .map(d -> CppEarningsRecord.Disability.builder()
                        .from(d.getFrom())
                        .to(d.findTo().orElse(null))
                        .becameDisabled(d.findBecameDisabled().orElse(null))
                        .applied(d.findApplied().orElse(null))
                        .build())
                .toList();
    }

    /**
     * The person's CPP as the projection pays it, on the plan's own start, prices and wages, with its amounts in pay to
     * the plan's last year and their death and its survivor: the statement's years before the plan starts (or Service
     * Canada's estimate) and the benefits in pay at the start. The income projection completes it with what it works
     * out: the salaries an earnings record adds, the earnings after the pension starts, and the survivor's own pension.
     */
    static CppEstimateRequest cppPension(Taxpayer person, DatedPlan plan, ChildBenefitRules childRules) {
        var cpp = person.findCpp().orElseThrow(() -> new IllegalArgumentException("No CPP for " + person.getId()));
        Year start = plan.timeline().getStartYear();
        CppPensionSource source = switch (cpp) {
            case EarningsCppPension statement -> {
                var priorEarnings = new LinkedHashMap<Year, Money>();
                statement.getEarnings().forEach((year, amount) -> {
                    if (year.isBefore(start)) {
                        priorEarnings.put(year, amount);
                    }
                });
                yield CppEarningsRecord.builder()
                        .familyAllowanceMonths(familyAllowanceMonths(person, statement, plan, childRules))
                        .disabilities(disabilities(statement))
                        .earnings(priorEarnings)
                        .build();
            }
            case EstimateCppPension estimate ->
                CppServiceCanadaEstimate.builder()
                        .annualAt65(estimate.getAnnualAt65())
                        .build();
        };
        YearMonth first = YearMonth.from(plan.events().getPensionStart(person.getId(), LifeEvent.Pension.CPP));
        return CppEstimateRequest.builder()
                .birthDate(person.getBirthDate())
                .inflationRate(plan.request().getAssumptions().getInflationRate())
                .asOfYear(start)
                .source(source)
                .starts(CppCalculator.OneStart.builder()
                        .firstPayment(first)
                        .scheduleUntil(plan.timeline().getLastYear().atMonth(12))
                        .death(CppCalculator.Death.builder()
                                .date(plan.events().getDeath(person.getId()))
                                .survivor(survivor(person, plan).orElse(null))
                                .build())
                        .postRetirementBenefitsInPay(cpp.getPostRetirementBenefitsInPay())
                        .children(children(person, plan))
                        .build())
                .prices(InflationIndexRequest.of(plan.market().indexation()))
                .wages(InflationIndexRequest.of(plan.market().wages()))
                .build();
    }

    /**
     * The person's children in the plan (CPP Act s. 42(1) "child"), each with their birth date and the months they're
     * at school, for the disabled contributor's child's and orphan's benefits; the plan has no child's death.
     */
    private static List<CppCalculator.Child> children(Taxpayer person, DatedPlan plan) {
        return plan.request().getDependants().stream()
                .filter(child -> child.getType() == Dependant.Type.CHILD
                        && plan.events().parentsOf(child.getId()).contains(person.getId()))
                .map(child -> CppCalculator.Child.builder()
                        .birthDate(child.getBirthDate())
                        .school(child.getSchool().stream()
                                .map(s -> CppCalculator.SchoolAttendance.builder()
                                        .from(s.getFrom())
                                        .to(s.getTo())
                                        .attendance(
                                                switch (s.getAttendance()) {
                                                    case FULL_TIME -> CppCalculator.SchoolAttendance.Type.FULL_TIME;
                                                    case PART_TIME -> CppCalculator.SchoolAttendance.Type.PART_TIME;
                                                })
                                        .build())
                                .toList())
                        .build())
                .toList();
    }

    /**
     * The person's survivor (CPP Act s. 42(1), LifeEvents.findSurvivor), for a death in the plan (none for the last to
     * die or a death after it ends, where no survivor is paid in the plan): their birth date, their marriage (s. 63(7),
     * (7.1)), and their request of s. 58(7). Neither the months they maintain a dependent child nor those they're
     * disabled (s. 42(1), (2)(a)): read only for months before 2019 (s. 44(1)(d)(i), 58(1)(a)), and a plan starts no
     * earlier than every calculator's first stored year, so none of its deaths reaches them.
     */
    private static Optional<CppCalculator.Survivor> survivor(Taxpayer person, DatedPlan plan) {
        var events = plan.events();
        LocalDate died = events.getDeath(person.getId());
        return events.findSurvivor(person.getId())
                .filter(_ -> !Year.from(died).isAfter(plan.timeline().getLastYear()))
                .map(plan.timeline()::getPerson)
                .map(spouse -> CppCalculator.Survivor.builder()
                        .birthDate(spouse.getBirthDate())
                        .marriage(marriage(person, spouse, died, plan).orElse(null))
                        .fullDisabilityPensionRequest(
                                fullDisabilityPensionRequest(spouse).orElse(null))
                        .build());
    }

    /**
     * The person's marriage to the survivor, their last by the death (CPP Act s. 63(7)): its date, the start of living
     * together (its date or one before, s. 63(7.1)), and the plan's word on the person's health at it. Empty: none
     * dated (a common-law partner, or a marriage from before the plan).
     */
    private static Optional<CppCalculator.Marriage> marriage(
            Taxpayer person, Taxpayer spouse, LocalDate died, DatedPlan plan) {
        return plan.events().unions().stream()
                .filter(u -> Set.of(u.first(), u.second()).equals(Set.of(person.getId(), spouse.getId())))
                .filter(u -> !u.commonLaw()
                        && !u.date().equals(LocalDate.MIN)
                        && !u.date().isAfter(died))
                .max(comparing(LifeEvent.Union::date))
                .map(u -> CppCalculator.Marriage.builder()
                        .date(u.date())
                        .cohabitedFrom(u.cohabitedFrom().equals(LocalDate.MIN) ? null : u.cohabitedFrom())
                        .survivalExpected(u.survivalExpectedAtMarriage())
                        .build());
    }

    private static Optional<CppCalculator.FullDisabilityPensionRequest> fullDisabilityPensionRequest(
            Taxpayer survivor) {
        return survivor.findCpp()
                .flatMap(cpp -> switch (cpp) {
                    case EarningsCppPension earnings -> earnings.findFullDisabilityPensionRequest();
                    case EstimateCppPension _ -> Optional.empty();
                })
                .map(r -> CppCalculator.FullDisabilityPensionRequest.builder()
                        .prejudicedBySurvivorsPension(r.isPrejudicedBySurvivorsPension())
                        .prejudicedByDisabilityPension(r.isPrejudicedByDisabilityPension())
                        .toApplicantsAdvantage(r.isToApplicantsAdvantage())
                        .build());
    }

    /**
     * A typical year's pay: each recurring salary of a fixed amount × its payments a year (a single payment, such as a
     * bonus, isn't a typical year's; one following a limit has no amount of its own), until the last of them ends,
     * indexed when any is. None without one.
     */
    private static Optional<FutureEarnings> futureEarnings(Taxpayer person, DatedPlan plan) {
        var salaries = PayrollRequests.fixedSalaries(person, plan.request()).toList();
        Money annual = salaries.stream()
                .flatMap(
                        i -> i
                                .getAmount()
                                .findValue()
                                .map(value -> value.times(i.getFrequency().getPaymentsPerYear()))
                                .stream())
                .collect(Money.summing());
        if (annual.isZero()) {
            return Optional.empty();
        }
        return Optional.of(FutureEarnings.builder()
                .annualAmount(annual)
                .untilDate(salaries.stream()
                        .flatMap(i -> i.getSpan().findLastDay(plan.events()).stream())
                        .max(naturalOrder())
                        .orElse(null))
                .indexed(salaries.stream()
                        .anyMatch(i -> i.getAmount()
                                .findFixed()
                                .filter(fixed -> fixed.getGrowth().indexed())
                                .isPresent()))
                .build());
    }
}
