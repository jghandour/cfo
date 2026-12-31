package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.max;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.min;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.ChildBenefit;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The benefits each of the contributor's children is paid (s. 44(1)(e), (f), 59, 74, 76), in runs of months at one
 * rate.
 * <p>
 * A disabled contributor's child's benefit goes with each disability pension or post-retirement disability benefit,
 * from the later of the month it's first payable and the month after the child's birth (s. 74(2)(a)), ceasing with the
 * payment for the month the child ceases to be a dependent child, dies, or the contributor's benefit ceases to be
 * payable for any reason other than reaching 65 (s. 76(1)): past a cessation at 65 it runs while the contributor is
 * disabled and alive, the child being a dependent child of a contributor who is disabled (s. 42(1)), the orphan's
 * benefit taking over at the death (s. 76(3)). An orphan's benefit goes to each child of a contributor who met s.
 * 44(3)'s minimum qualifying period, from the later of the month after the death and the month after the birth (s.
 * 74(2)(b)), ceasing with the month the child ceases to be a dependent child or dies (s. 76(2)). A dependent child is
 * under 18 (s. 2(2): to the month of the 18th birthday), or under 25 at a school or university (s. 42(1)); applications
 * are taken as made in time, and no adoption or parenting time ends one (s. 74(2), 76(1)(d), (e)). Each is paid to the
 * one presumed to have decision-making responsibility for the child while under 18, the contributor for a disabled
 * contributor's child and the survivor for an orphan (s. 75), then to the child.
 */
@RequiredArgsConstructor
final class CppChildBenefits {

    private final CppTables tables;

    @Builder(toBuilder = true)
    private record Window(
            ChildBenefit.Type type,
            YearMonth from,
            @Nullable YearMonth to) {

        Window {
            requireNonNull(type);
            requireNonNull(from);
        }

        Optional<YearMonth> findTo() {
            return Optional.ofNullable(to);
        }
    }

    @Builder(toBuilder = true)
    record Inputs(
            LocalDate birth,

            @SharedMutable("transient read-once parameter record")
            List<CppDisabilities.Decision> disabilities,

            @Nullable YearMonth death,
            boolean deathQualifies,
            boolean survivor,

            @SharedMutable("transient read-once parameter record")
            List<CppCalculator.Child> children,

            YearMonth until,
            InflationIndex pensionIndex) {

        Inputs {
            requireNonNull(birth);
            requireNonNull(disabilities);
            requireNonNull(children);
            requireNonNull(until);
            requireNonNull(pensionIndex);
        }
    }

    /**
     * Each child's benefits from the contributor, their disabilities decided for their retirement pension's start, dying
     * in {@code death} (empty: none asked) having met s. 44(3)'s minimum qualifying period or not, with a
     * {@code survivor} or not; amounts in pay to {@code until}'s year.
     */
    List<ChildBenefit> benefits(Inputs inputs) {
        var children = inputs.children();
        if (children.isEmpty()) {
            return List.of();
        }
        var windows = windows(inputs.birth(), inputs.disabilities(), inputs.death(), inputs.deathQualifies());
        var schedule = new Schedule(inputs.until(), inputs.pensionIndex());
        var benefits = new ArrayList<ChildBenefit>();
        for (int k = 0; k < children.size(); k++) {
            var child = children.get(k);
            YearMonth born = YearMonth.from(child.getBirthDate());
            YearMonth student = born.plusYears(tables.child().getStudentAge());
            YearMonth end = child.findDeath().map(died -> min(died, student)).orElse(student);
            for (var w : windows) {
                YearMonth to = w.findTo().map(t -> min(t, end)).orElse(end);
                var payees = Payees.builder()
                        .presumedResponsible(presumedResponsible(w.type(), inputs.survivor()))
                        .adult(born.plusYears(tables.survivor().getDependentChildAge())
                                .plusMonths(1))
                        .build();
                benefits.addAll(schedule.runs(w.type(), k, child, max(w.from(), born.plusMonths(1)), to, payees));
            }
        }
        return benefits;
    }

    /**
     * s. 75(1): paid to the one with decision-making responsibility while the child is under 18, from {@code adult}
     * (the month it's reached, s. 2(2)) to the child.
     */
    @Builder(toBuilder = true)
    private record Payees(ChildBenefit.@Nullable Responsible presumedResponsible, YearMonth adult) {

        Payees {
            requireNonNull(adult);
        }

        @Nullable
        YearMonth paidToChildFrom(YearMonth first, YearMonth last) {
            return adult.isAfter(last) ? null : max(adult, first);
        }
    }

    /** s. 75(2)(a), (b). */
    private static ChildBenefit.@Nullable Responsible presumedResponsible(ChildBenefit.Type type, boolean survivor) {
        return switch (type) {
            case DISABLED_CONTRIBUTORS_CHILD -> ChildBenefit.Responsible.CONTRIBUTOR;
            case ORPHAN -> survivor ? ChildBenefit.Responsible.SURVIVOR : null;
        };
    }

    private List<Window> windows(
            LocalDate birth,
            List<CppDisabilities.Decision> disabilities,
            @Nullable YearMonth death,
            boolean deathQualifies) {
        YearMonth birthMonth = YearMonth.from(birth);
        YearMonth birthday65 = birthMonth.plusYears(tables.standardAge());
        YearMonth reach65 = birthday65.plusMonths(1);
        var windows = new ArrayList<Window>();
        for (var d : disabilities) {
            var ceases = d.disability().findTo().orElse(null);
            d.findPension().ifPresent(p -> windows.add(disabled(p, birthday65, ceases, death)));
            d.findPostRetirement().ifPresent(p -> windows.add(disabled(p, reach65, ceases, death)));
        }
        if (death != null && deathQualifies) {
            windows.add(Window.builder()
                    .type(ChildBenefit.Type.ORPHAN)
                    .from(death.plusMonths(1))
                    .build());
        }
        return windows;
    }

    /**
     * The disabled contributor's child's window of a benefit last payable in {@code last}: to it, or where it ceased
     * for reaching 65 in {@code at65} (and not for recovery or death), while the contributor is disabled and alive.
     */
    private static Window disabled(
            CppDisabilities.Payable p, YearMonth at65, @Nullable YearMonth ceases, @Nullable YearMonth death) {
        boolean for65 = p.last().equals(at65)
                && (ceases == null || ceases.isAfter(at65))
                && (death == null || death.isAfter(at65));
        YearMonth to = p.last();
        if (for65) {
            to = ceases == null ? death : death == null ? ceases : min(ceases, death);
        }
        return Window.builder()
                .type(ChildBenefit.Type.DISABLED_CONTRIBUTORS_CHILD)
                .from(p.first())
                .to(to)
                .build();
    }

    @RequiredArgsConstructor
    private final class Schedule {

        private final YearMonth until;
        private final InflationIndex pensionIndex;

        private List<ChildBenefit> runs(
                ChildBenefit.Type type, int k, CppCalculator.Child child, YearMonth from, YearMonth to, Payees payees) {
            var runs = new ArrayList<ChildBenefit>();
            YearMonth first = null;
            YearMonth last = from;
            boolean runPartTime = false;
            for (YearMonth month = from; !month.isAfter(to); month = month.plusMonths(1)) {
                var partTime = partTimeStudent(child, month);
                if (first != null && (partTime.isEmpty() || partTime.get() != runPartTime)) {
                    runs.add(run(type, k, first, last, runPartTime, payees));
                    first = null;
                }
                if (partTime.isPresent() && first == null) {
                    first = month;
                    runPartTime = partTime.get();
                }
                last = month;
            }
            if (first != null) {
                runs.add(run(type, k, first, last, runPartTime, payees));
            }
            return runs;
        }

        private ChildBenefit run(
                ChildBenefit.Type type, int k, YearMonth first, YearMonth last, boolean partTime, Payees payees) {
            var inPay = new LinkedHashMap<Year, Money>();
            for (Year year = Year.from(first); !year.isAfter(Year.from(min(last, until))); year = year.plusYears(1)) {
                Money full = flatRate(year, pensionIndex);
                inPay.put(
                        year,
                        partTime
                                ? full.times(tables.child().getPartTimeStudentRate())
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                                : full);
            }
            return ChildBenefit.builder()
                    .type(type)
                    .child(k)
                    .presumedResponsible(payees.presumedResponsible())
                    .paidToChildFrom(payees.paidToChildFrom(first, last))
                    .firstPayment(first)
                    .lastPayment(last)
                    .partTimeStudent(partTime)
                    .inPay(CppInPay.byMonth(first, inPay))
                    .build();
        }
    }

    /**
     * Whether the child is a dependent child in {@code month} (s. 42(1)) and, if so, whether a part-time student
     * ((b)(ii): not where any of the month's attendance is full-time); empty: not one.
     */
    private Optional<Boolean> partTimeStudent(CppCalculator.Child child, YearMonth month) {
        YearMonth born = YearMonth.from(child.getBirthDate());
        if (!month.isAfter(born.plusYears(tables.survivor().getDependentChildAge()))) {
            return Optional.of(false);
        }
        if (month.isAfter(born.plusYears(tables.child().getStudentAge()))) {
            return Optional.empty();
        }
        var attending =
                child.getSchool().stream().filter(s -> s.includes(month)).toList();
        return attending.isEmpty()
                ? Optional.empty()
                : Optional.of(attending.stream()
                        .allMatch(s -> s.getAttendance() == CppCalculator.SchoolAttendance.Type.PART_TIME));
    }

    /**
     * s. 59(1): earlierFlatRateMonthly before flatRateYear; that year's flatRateMonthly × the Pension Index's ratio
     * plus flatRateAdded; each later year the one before's × the ratio, as s. 45(2) adjusts a benefit.
     */
    private Money flatRate(Year year, InflationIndex pensionIndex) {
        var rules = tables.child();
        Year from = rules.getFlatRateYear();
        if (year.isBefore(from)) {
            return rules.getEarlierFlatRateMonthly();
        }
        Money first = getRequired(inPay(rules.getFlatRateMonthly(), from.minusYears(1), from, pensionIndex), from)
                .plus(rules.getFlatRateAdded());
        return getRequired(inPay(first, from, year, pensionIndex), year);
    }

    private static Map<Year, Money> inPay(Money monthly, Year from, Year to, InflationIndex pensionIndex) {
        return CppPensionSteps.inPay(monthly, from, to, pensionIndex);
    }
}
