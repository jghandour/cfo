package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.max;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.min;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.prorate;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.DisabilityQualification;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What the record's disabilities give a contributor whose retirement pension is first paid in a month: for each, in
 * order of the month deemed disabled, whether a disability pension (s. 44(1)(b), (2), 69, 70) and a post-retirement
 * disability benefit (s. 44(1)(h), (4), 70.01, 70.02) are payable and for which months; the amounts are
 * {@link CppPensionSteps}'.
 * <p>
 * A disability pension: a disability deemed before the retirement pension's first month, with the minimum qualifying
 * period at the month deemed or, applying late, the earlier one s. 51.3 deems ((b)(i), (ii)); from the fourth month
 * after it (the next where one was received in the five years before, s. 69), ceasing with the month the contributor
 * ceases to be disabled, the month before the retirement pension, the month of the 65th birthday (s. 2(2) excepts s.
 * 70) or the month of death (s. 70(1)). One deemed in or after the retirement pension's first month gives none (s.
 * 66.1(1.1) allows no cancellation in favour of it); a cancellation under s. 66.1 is a later first payment in the
 * request.
 * <p>
 * A post-retirement disability benefit: the minimum qualifying period of s. 44(4) ending after 2018 ((h)), for the
 * months the retirement pension is payable, from the fourth month after the month after December 2018 deemed disabled
 * (the next where either was received in the five years before, s. 70.01), ceasing with the month the contributor
 * ceases to be disabled, reaches 65 (s. 2(2)'s month, which s. 2(2) doesn't except as it does s. 70) or dies (s.
 * 70.02).
 */
@RequiredArgsConstructor
final class CppDisabilities {

    private final CppTables tables;
    private final PayrollDeductionCalculator deductions;

    @Builder(toBuilder = true)
    record Payable(YearMonth first, YearMonth last) {

        Payable {
            requireNonNull(first);
            requireNonNull(last);
        }
    }

    /**
     * @param pensionQualification        s. 44(2)'s, for a disability deemed before the retirement pension at under 65;
     *     empty for one deemed before minimumQualifyingPeriodFrom, taken as approved
     * @param postRetirementQualification s. 44(4)'s, for one while the retirement pension is payable before 65
     */
    @Builder(toBuilder = true)
    record Decision(
            CppEarningsRecord.Disability disability,
            YearMonth onset,
            List<DisabilityExclusion> earlier,
            @Nullable DisabilityQualification pensionQualification,
            @Nullable Payable pension,
            @Nullable DisabilityQualification postRetirementQualification,
            @Nullable Payable postRetirement,
            @Nullable YearMonth retirementFrom) {

        Decision {
            requireNonNull(disability);
            requireNonNull(onset);
            earlier = List.copyOf(earlier);
        }

        Optional<Payable> findPension() {
            return Optional.ofNullable(pension);
        }

        /**
         * The runs its pension is priced on: the earlier disabilities' and, after them, its own (the month it's deemed
         * ends the contributory period the pension is worked on).
         */
        List<DisabilityExclusion> priced() {
            return Stream.concat(earlier.stream(), exclusions(List.of(this)).stream())
                    .toList();
        }

        Optional<Payable> findPostRetirement() {
            return Optional.ofNullable(postRetirement);
        }

        Optional<YearMonth> findRetirementFrom() {
            return Optional.ofNullable(retirementFrom);
        }

        YearMonth deemed() {
            return disability.getFrom();
        }
    }

    /**
     * The disabilities as s. 55.2(9) leaves them paid, in order of the month deemed, each decided against those before
     * it as they are paid (their months excluded by reason of disability, s. 44(2)(b)(iii); their receipt, s. 69,
     * 70.01; their cessation, s. 44(2)(a)(ii)): on the record as it stands in the month it's deemed (the divisions that
     * took place before it), a benefit it gives first payable after the month following a later division decided, its
     * qualification with it, on the record then (s. 55.2(9) reaching only a benefit payable by that month), where that
     * record gives it; one that gives no benefit then but does on the record after a later division is paid from the
     * month after that division, where a month of it is left ("in no case ... in respect of the month in which the
     * division takes place or any prior month"), its qualification that record's. One with no month left is paid
     * nothing, so it excludes nothing either (s. 49(c), 44(2)(b)(iii): a month "excluded ... by reason of disability"
     * is one a benefit that became payable caused to be, s. 51(1)'s B).
     */
    List<Decision> decidePaid(
            LocalDate birth,
            CppEarningsRecord record,
            YearMonth firstPayment,
            @Nullable YearMonth death,
            InflationIndex growth) {
        var froms = record.getDivisions().stream()
                .flatMap(d -> d.findTookPlace().stream())
                .map(t -> t.plusMonths(1))
                .distinct()
                .sorted()
                .toList();
        var records = new ArrayList<CppEarningsRecord>();
        records.add(froms.isEmpty() ? record : CppPensionSteps.asAt(record, YearMonth.of(Year.MIN_VALUE, 1)));
        froms.forEach(from -> records.add(CppPensionSteps.asAt(record, from)));
        var decider = new Decider(birth, firstPayment, death, growth);
        var paid = new ArrayList<Decision>();
        for (var d : record.getDisabilities().stream()
                .sorted(comparing(CppEarningsRecord.Disability::getFrom))
                .toList()) {
            var before = List.copyOf(paid);
            var periods =
                    records.stream().map(r -> decider.decide(r, d, before)).toList();
            paid.add(paid(froms, periods));
        }
        return paid;
    }

    /** One disability's decisions, a division period's each, merged as {@link #decidePaid} has them paid. */
    private static Decision paid(List<YearMonth> froms, List<Decision> periods) {
        var atDeemed = periods.get(period(froms, periods.getFirst().deemed()));
        var decision = atDeemed.toBuilder();
        atDeemed.findPension()
                .map(p -> periods.get(period(froms, p.first())))
                .filter(then -> then.findPension().isPresent())
                .ifPresent(then -> decision.pension(then.pension())
                        .pensionQualification(then.pensionQualification())
                        .retirementFrom(then.retirementFrom()));
        atDeemed.findPostRetirement()
                .map(p -> periods.get(period(froms, p.first())))
                .filter(then -> then.findPostRetirement().isPresent())
                .ifPresent(then -> decision.postRetirement(then.postRetirement())
                        .postRetirementQualification(then.postRetirementQualification()));
        int i = period(froms, atDeemed.deemed());
        if (atDeemed.findPension().isEmpty()) {
            for (int j = i + 1; j < periods.size(); j++) {
                YearMonth from = froms.get(j - 1);
                var later = periods.get(j);
                var pension = later.findPension().filter(p -> !from.isAfter(p.last()));
                if (pension.isPresent()) {
                    decision.pension(pension.get().toBuilder()
                                    .first(max(pension.get().first(), from))
                                    .build())
                            .pensionQualification(later.pensionQualification())
                            .retirementFrom(later.findRetirementFrom().orElse(null));
                    break;
                }
            }
        }
        if (atDeemed.findPostRetirement().isEmpty()) {
            for (int j = i + 1; j < periods.size(); j++) {
                YearMonth from = froms.get(j - 1);
                var later = periods.get(j);
                var benefit = later.findPostRetirement().filter(p -> !from.isAfter(p.last()));
                if (benefit.isPresent()) {
                    decision.postRetirement(benefit.get().toBuilder()
                                    .first(max(benefit.get().first(), from))
                                    .build())
                            .postRetirementQualification(later.postRetirementQualification());
                    break;
                }
            }
        }
        return decision.build();
    }

    /**
     * A disability decided on one record, against the disabilities before it as {@link #decidePaid} has them paid.
     */
    @RequiredArgsConstructor
    private final class Decider {

        private final LocalDate birth;
        private final YearMonth firstPayment;
        private final @Nullable YearMonth death;
        private final InflationIndex growth;

        private Decision decide(CppEarningsRecord record, CppEarningsRecord.Disability d, List<Decision> decisions) {
            var rules = tables.disability();
            YearMonth birthMonth = YearMonth.from(birth);
            // s. 2(2): an age is reached at the beginning of the month after the birthday's; s. 70 is excepted from it.
            YearMonth reach65 = birthMonth.plusYears(tables.standardAge()).plusMonths(1);
            YearMonth birthday65 = birthMonth.plusYears(tables.standardAge());
            var runs = exclusions(decisions);
            YearMonth deemed = d.getFrom();
            YearMonth onset = d.findBecameDisabled().orElse(deemed);
            var decision = Decision.builder().disability(d).onset(onset).earlier(runs);
            boolean alive = death == null || !deemed.isAfter(death);
            if (!alive || !deemed.isBefore(reach65)) {
                return decision.build();
            }
            if (deemed.isBefore(firstPayment)) {
                boolean approved = Year.from(deemed).isBefore(rules.getMinimumQualifyingPeriodFrom());
                var q = approved
                        ? null
                        : new QualificationCheck(
                                        birth, record, runs, previousCessation(decisions, false), false, growth)
                                .evaluate(d, onset);
                decision.pensionQualification(q);
                YearMonth first =
                        deemed.plusMonths(receivedWithin(decisions, deemed, false) ? 1 : rules.getWaitingMonths());
                YearMonth last =
                        min(d.findTo().map(to -> min(to, birthday65)).orElse(birthday65), firstPayment.minusMonths(1));
                if (death != null) {
                    last = min(last, death);
                }
                boolean beforePlan =
                        Year.from(deemed).isBefore(tables.calculation().getContributoryPeriodEarliestYear());
                if ((q == null ? !beforePlan : q.qualifies()) && !first.isAfter(last)) {
                    decision.pension(Payable.builder().first(first).last(last).build());
                    boolean at65 = last.equals(birthday65) && (death == null || death.isAfter(last));
                    decision.retirementFrom(at65 ? birthday65.plusMonths(1) : null);
                }
            }
            YearMonth beneficiary = max(deemed, firstPayment);
            boolean disabledAsBeneficiary = beneficiary.isBefore(reach65)
                    && d.findTo().filter(to -> to.isBefore(beneficiary)).isEmpty()
                    && (death == null || !death.isBefore(beneficiary));
            if (!Year.from(deemed).isBefore(rules.getPostRetirementFrom()) && disabledAsBeneficiary) {
                var q = new QualificationCheck(
                                birth,
                                record,
                                earlierRuns(runs, deemed),
                                previousCessation(decisions, true),
                                true,
                                growth)
                        .evaluate(d, onset);
                decision.postRetirementQualification(q);
                YearMonth first = max(
                        deemed.plusMonths(receivedWithin(decisions, deemed, true) ? 1 : rules.getWaitingMonths()),
                        firstPayment);
                YearMonth last = d.findTo().map(to -> min(to, reach65)).orElse(reach65);
                if (death != null) {
                    last = min(last, death);
                }
                if (q.qualifies() && !first.isAfter(last)) {
                    decision.postRetirement(
                            Payable.builder().first(first).last(last).build());
                }
            }
            return decision.build();
        }
    }

    /**
     * The disability pensions payable before the one deemed in {@code deemed}: one deemed in the same month, which
     * excludes only months after it, left out.
     */
    private static List<DisabilityExclusion> earlierRuns(List<DisabilityExclusion> runs, YearMonth deemed) {
        return runs.stream().filter(r -> r.from().isBefore(deemed)).toList();
    }

    /** The division period a month is in: the number of the divisions' months after that are in or before it. */
    private static int period(List<YearMonth> froms, YearMonth month) {
        int i = 0;
        while (i < froms.size() && !froms.get(i).isAfter(month)) {
            i++;
        }
        return i;
    }

    /** s. 49(c), of the disabilities as {@link #decidePaid} has them. */
    static List<DisabilityExclusion> exclusions(List<Decision> decisions) {
        return decisions.stream()
                .flatMap(d -> d.findPension().stream()
                        .map(p -> DisabilityExclusion.builder()
                                .from(d.deemed())
                                .firstPayable(p.first())
                                .lastPayable(p.last())
                                .onset(d.onset())
                                .build()))
                .toList();
    }

    /** s. 44(2)(a)(ii), (4)(c). */
    private static @Nullable YearMonth previousCessation(List<Decision> before, boolean postRetirement) {
        return payable(before, postRetirement).stream()
                .map(Payable::last)
                .max(YearMonth::compareTo)
                .orElse(null);
    }

    private static List<Payable> payable(List<Decision> before, boolean postRetirement) {
        var payable = new ArrayList<Payable>();
        for (var d : before) {
            d.findPension().ifPresent(payable::add);
            if (postRetirement) {
                d.findPostRetirement().ifPresent(payable::add);
            }
        }
        return payable;
    }

    /** s. 69, 70.01: in receipt within the five years before the month the applicant became disabled. */
    private boolean receivedWithin(List<Decision> before, YearMonth deemed, boolean postRetirement) {
        YearMonth from = deemed.minusYears(tables.disability().getWaitingWaivedYears());
        return payable(before, postRetirement).stream().anyMatch(p -> {
            YearMonth last = min(p.last(), deemed.minusMonths(1));
            return !last.isBefore(p.first()) && !last.isBefore(from);
        });
    }

    /**
     * s. 44(1)(b)(ii), (h)(ii), with (h)(i) also ending after 2018; or as it would have been had no division under s.
     * 55 or 55.1 been made ((b)(iii), (h)(iii)); the one counted at the month deemed where none.
     */
    @RequiredArgsConstructor
    private final class QualificationCheck {

        private final LocalDate birth;
        private final CppEarningsRecord record;
        private final List<DisabilityExclusion> earlier;
        private final @Nullable YearMonth cessation;
        private final boolean postRetirement;
        private final InflationIndex growth;

        DisabilityQualification evaluate(CppEarningsRecord.Disability d, YearMonth onset) {
            var rules = tables.disability();
            // S.C. 2007, c. 11, s. 36: (i.1) for an application from its month, a late applicant's only if deemed
            // (under (1)(b)(ii)) from 15 months before; (4)(b) has no such limit.
            boolean longFromApplication =
                    postRetirement || !d.findApplied().orElse(d.getFrom()).isBefore(rules.getLongYearsAppliedFrom());
            var atDeemed = counted(d.getFrom(), false, longFromApplication);
            boolean earlierMonth = onset.isBefore(d.getFrom())
                    && (!postRetirement || !Year.from(onset).isBefore(rules.getPostRetirementFrom()));
            if (atDeemed.qualifies()) {
                return atDeemed;
            }
            if (earlierMonth) {
                boolean longAtOnset =
                        postRetirement || (longFromApplication && !onset.isBefore(rules.getLongYearsLateDeemedFrom()));
                var atOnset = counted(onset, true, longAtOnset);
                if (atOnset.qualifies()) {
                    return atOnset;
                }
                if (!postRetirement && familyAllowanceDeemed(onset, longFromApplication)) {
                    return atDeemed.toBuilder().qualifies(true).build();
                }
            }
            if (!record.getDivisions().isEmpty()) {
                var undivided = new QualificationCheck(
                                birth,
                                record.toBuilder().divisions(List.of()).build(),
                                earlier,
                                cessation,
                                postRetirement,
                                growth)
                        .counted(d.getFrom(), false, longFromApplication);
                if (undivided.qualifies()) {
                    return undivided;
                }
            }
            return atDeemed;
        }

        /**
         * s. 44(2.2): a late applicant (s. 44(1)(b)(ii)) is deemed to have made base contributions for the minimum
         * qualifying period if (a) they became disabled in a month they were a family allowance recipient; (b) in that
         * year the child reached seven (s. 2(2): the month after the birthday's) and their base unadjusted pensionable
         * earnings were less than their basic exemption calculated without s. 20(2) (the year's, both on its months in
         * the contributory period); and (c) none is payable otherwise, but one would have been had they become disabled
         * in the year before: in some month of that year.
         */
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "44(2.2)", name = "Late applicant — child-rearing")
        private boolean familyAllowanceDeemed(YearMonth onset, boolean longFromApplication) {
            Year year = Year.from(onset);
            boolean sevenThatYear = record.getFamilyAllowanceMonths().stream()
                    .filter(child -> child.includes(onset))
                    .flatMap(child -> child.findChildBorn().stream())
                    .anyMatch(born -> Year.from(born.plusYears(tables.familyAllowanceChildAge())
                                    .plusMonths(1))
                            .equals(year));
            if (!sevenThatYear) {
                return false;
            }
            YearMonth start = ContributoryPeriod.start(birth, tables);
            int counted = 0;
            for (YearMonth m = max(start, year.atMonth(1)); !m.isAfter(year.atMonth(12)); m = m.plusMonths(1)) {
                YearMonth month = m;
                if (earlier.stream().noneMatch(e -> e.excludes(month))) {
                    counted++;
                }
            }
            if (counted == 0) {
                return false;
            }
            Ratio base = baseUnadjustedPensionableEarnings(year, start, year.atMonth(12), counted);
            if (base.compareTo(prorate(tables.basicExemptionWithoutLimit(year, growth), counted)) >= 0) {
                return false;
            }
            var rules = tables.disability();
            Year before = year.minusYears(1);
            for (YearMonth m = before.atMonth(1); !m.isAfter(before.atMonth(12)); m = m.plusMonths(1)) {
                boolean longYears = longFromApplication && !m.isBefore(rules.getLongYearsLateDeemedFrom());
                if (!m.isBefore(start) && counted(m, true, longYears).qualifies()) {
                    return true;
                }
            }
            return false;
        }

        /**
         * s. 44(2)(a) (or (4)): base contributions at least the basic exemption without s. 20(2) for four of the last
         * six calendar years in the contributory period, for 25 with three of the last six, or for each year after the
         * previous disability benefit ceased (each calendar year after the one it ceased in). The period from 18 or
         * 1966 ((2)(b); from 18 for the post-retirement benefit, (5)) to {@code disabled}, less the months excluded by
         * reason of disability and a family allowance recipient's in a year whose base unadjusted pensionable earnings
         * are under that exemption; the exemption prorated by the year's months in it (s. 19(a)). A late applicant's
         * year of {@code disabled}, its earnings under the Year's Basic Exemption, has that prorated in its place
         * ({@code late}, s. 44(2.1)); the 25 years only where {@code longRecordCounts}.
         */
        private DisabilityQualification counted(YearMonth disabled, boolean late, boolean longRecordCounts) {
            var rules = tables.disability();
            YearMonth reach18 = YearMonth.from(
                            birth.plusYears(tables.calculation().getContributoryPeriodStartAge()))
                    .plusMonths(1);
            YearMonth start = postRetirement ? reach18 : ContributoryPeriod.start(birth, tables);
            Year planStart = tables.calculation().getContributoryPeriodEarliestYear();
            var years = new ArrayList<Boolean>();
            var afterCessation = new ArrayList<Boolean>();
            @Nullable YearMonth previousCessation = cessation;
            for (Year year = Year.from(start);
                    !disabled.isBefore(start) && !year.isAfter(Year.from(disabled));
                    year = year.plusYears(1)) {
                boolean contributes;
                if (year.isBefore(planStart)) {
                    // A post-retirement benefit's period from 18 can begin before the Plan: a year without
                    // contributions.
                    contributes = false;
                } else {
                    int counted = 0;
                    int recipient = 0;
                    for (YearMonth month = max(start, year.atMonth(1));
                            !month.isAfter(min(disabled, year.atMonth(12)));
                            month = month.plusMonths(1)) {
                        YearMonth m = month;
                        if (earlier.stream().noneMatch(e -> e.excludes(m))) {
                            counted++;
                            if (record.getFamilyAllowanceMonths().stream().anyMatch(child -> child.includes(m))) {
                                recipient++;
                            }
                        }
                    }
                    if (counted == 0) {
                        continue;
                    }
                    Ratio base = baseUnadjustedPensionableEarnings(year, start, disabled, counted);
                    Money yearsExemption = tables.basicExemption(year, growth);
                    Ratio threshold = late
                                    && year.equals(Year.from(disabled))
                                    && base.compareTo(Ratio.inDollars(yearsExemption)) < 0
                            ? prorate(yearsExemption, counted)
                            : prorate(tables.basicExemptionWithoutLimit(year, growth), counted);
                    boolean under = base.compareTo(threshold) < 0;
                    if (under && recipient == counted) {
                        continue;
                    }
                    contributes = Money.ofDollars(base).isPositive() && !under;
                }
                years.add(contributes);
                if (previousCessation != null && year.isAfter(Year.from(previousCessation))) {
                    afterCessation.add(contributes);
                }
            }
            int contributed = (int) years.stream().filter(b -> b).count();
            int ofLast = (int) years.subList(Math.max(0, years.size() - rules.getLastYears()), years.size()).stream()
                    .filter(b -> b)
                    .count();
            boolean recent = ofLast >= rules.getOfLastYears();
            boolean longRecord =
                    longRecordCounts && contributed >= rules.getLongYears() && ofLast >= rules.getOfLastYearsLong();
            boolean sinceCessation = previousCessation != null && !afterCessation.contains(false);
            return DisabilityQualification.builder()
                    .countedYears(years.size())
                    .contributedYears(contributed)
                    .contributedOfLastYears(ofLast)
                    .qualifies(recent || longRecord || sinceCessation)
                    .build();
        }

        /**
         * s. 53(1), 17(a), 19(a), 12(1)(b), then the record's divisions of the year (s. 55, 55.1): on the earnings
         * received from {@code start} to {@code end}, the base contributions s. 44(2)(a) counts being those "during
         * the contributor's contributory period", which (2)(b)(ii) ends with the month deemed disabled.
         */
        private Ratio baseUnadjustedPensionableEarnings(Year year, YearMonth start, YearMonth end, int counted) {
            Money empEarnings = record.earningsIn(
                    year,
                    max(start, year.atMonth(1)),
                    min(end, year.atMonth(12)),
                    month -> earlier.stream().anyMatch(e -> e.excludes(month)));
            Money seRaw = record.selfEmployedEarningsIn(year);
            Money seContributory = seRaw.isPositive() ? ContributoryPeriod.prorateCents(seRaw, counted) : Money.ZERO;
            Money earnings = empEarnings.plus(seContributory);
            Ratio maximum = prorate(tables.ympe(year, growth), counted);
            Ratio exemption = prorate(tables.basicExemption(year, growth), counted);
            Ratio own;
            if (counted > 0 && seContributory.isPositive() && !year.isBefore(tables.firstContributionYear())) {
                own = ContributoryPeriod.selfEmployedUnadjusted(
                                ContributoryPeriod.SelfEmployedYear.builder()
                                        .birth(birth)
                                        .year(year)
                                        .empEarnings(empEarnings)
                                        .seRaw(seRaw)
                                        .totalEarnings(earnings)
                                        .counted(counted)
                                        .maximum(maximum)
                                        .exemption(exemption)
                                        .disabled(month -> month.isAfter(end)
                                                || earlier.stream().anyMatch(e -> e.excludes(month)))
                                        .build(),
                                tables,
                                deductions,
                                growth)
                        .base();
            } else {
                Ratio dollars = Ratio.inDollars(earnings);
                own = dollars.compareTo(exemption) > 0 ? dollars.min(maximum) : Ratio.ZERO;
            }
            if (record.getDivisions().isEmpty()) {
                return own;
            }
            var parts = EarningsDivisions.Parts.builder()
                    .base(own)
                    .first(own)
                    .second(Ratio.ZERO)
                    .build();
            var divisions = new EarningsDivisions(
                    birth, record, month -> earlier.stream().anyMatch(e -> e.excludes(month)), tables, growth);
            return divisions
                    .divide(year, max(start, year.atMonth(1)), min(end, year.atMonth(12)), counted, parts)
                    .base();
        }
    }
}
