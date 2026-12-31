package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.max;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.min;
import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.AssignedInPay;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.AssignedPortion;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.AssignmentResponse;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.CppEstimate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Pension sharing (CPP Act s. 65.1): the joint contributory periods (s. 65.1(8)) and the period of cohabitation within
 * the first (Regulations s. 78.2), each pension's portion assigned to the other spouse by part (s. 65.1(9)), when it
 * commences and ceases (s. 65.1(10), (11)), and what each spouse is paid while it runs.
 */
@RequiredArgsConstructor
final class PensionAssignment {

    private final CppTables tables;
    private final CppPensionSteps steps;

    @Builder(toBuilder = true)
    record Spouse(EarningsBasis basis, CppEstimate pension) {

        Spouse {
            requireNonNull(basis);
            requireNonNull(pension);
        }
    }

    AssignmentResponse assign(
            EarningsBasis basis,
            CppEstimate own,
            CppCalculator.OneStart one,
            CppCalculator.Assignment assignment,
            @Nullable Spouse spouse,
            CppPensionSteps.Indexes indexes) {
        var spousePension = spouse == null ? null : spouse.pension();
        var spouseBasis = spouse == null ? null : spouse.basis();
        var prices = indexes.pensionIndex();
        var wages = indexes.growth();
        var periods = periods(basis, one.getFirstPayment(), assignment, spouseBasis, wages);
        YearMonth commences = assignment.getApproved().plusMonths(1);
        var ceases = ceases(one, assignment);
        var response = AssignmentResponse.builder()
                .jointContributoryMonths(periods.joint())
                .firstAdditionalJointContributoryMonths(periods.firstAdditional())
                .secondAdditionalJointContributoryMonths(periods.secondAdditional())
                .cohabitationMonths(periods.cohabitation())
                .commences(commences)
                .ceases(ceases.orElse(null))
                .spousePension(spousePension == null ? null : spousePension.withoutYears())
                .inPay(Collections.emptyNavigableMap());
        YearMonth last = ceases.filter(c -> c.isBefore(one.getScheduleUntil())).orElse(one.getScheduleUntil());
        Year from = firstYear(commences, own, spousePension);
        Year to = Year.from(last);
        if (last.isBefore(commences) || to.isBefore(from)) {
            return response.build();
        }
        var contributor = InPay.of(own, to, prices, steps);
        var spouseInPay = spousePension == null ? InPay.none(from, to) : InPay.of(spousePension, to, prices, steps);
        var byYear = new LinkedHashMap<Year, AssignedInPay>();
        for (Year year = from; !year.isAfter(to); year = year.plusYears(1)) {
            byYear.put(year, assigned(year, contributor, spouseInPay, periods));
        }
        return response.inPay(CppInPay.byMonth(commences, byYear)).build();
    }

    private static Year firstYear(YearMonth commences, CppEstimate own, @Nullable CppEstimate spousePension) {
        return Stream.of(
                        Year.from(commences),
                        own.indexedFrom(),
                        spousePension == null ? own.indexedFrom() : spousePension.indexedFrom())
                .max(naturalOrder())
                .orElseThrow();
    }

    private static AssignedInPay assigned(Year year, InPay contributor, InPay spouse, Periods periods) {
        var toSpouse = contributor.portion(year, periods);
        var toContributor = spouse.portion(year, periods);
        // Paid at the cent: what moves rounded half up, so the two payments add up to the two pensions.
        Money moved = moved(year, contributor, spouse, toSpouse, toContributor, periods)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return AssignedInPay.builder()
                .toSpouse(toSpouse.shown())
                .toContributor(toContributor.shown())
                .contributorPaid(contributor.paid(year).plus(moved))
                .spousePaid(spouse.paid(year).minus(moved))
                .build();
    }

    /**
     * What the assignments move to the contributor, the spouse's portion less theirs. "A portion of" a pension is at
     * most the pension (s. 65.1(1)), so a portion past it moves the whole pension; otherwise the difference is worked
     * from each pension's parts over the periods' common divisor and rounded once, as the portions' sum alone would be.
     */
    private static WorkingMoney moved(
            Year year, InPay contributor, InPay spouse, Portion toSpouse, Portion toContributor, Periods periods) {
        WorkingMoney contributorPaid = contributor.paid(year).toWorking();
        WorkingMoney spousePaid = spouse.paid(year).toWorking();
        if (toSpouse.total().isGreaterThan(contributorPaid)
                || toContributor.total().isGreaterThan(spousePaid)) {
            return toContributor.total().min(spousePaid).minus(toSpouse.total().min(contributorPaid));
        }
        return periods.moved(contributor.numerator(year, periods), spouse.numerator(year, periods));
    }

    /**
     * The joint contributory periods (s. 65.1(8)): from January 1966, 2019 or 2024, or the month the elder reaches 18
     * if later, to the later of the two contributory periods' ends or, with one contributor, the later of theirs and
     * the earlier of the month the other reaches 70 and the approval; the first leaving out, under a double assignment
     * ((6)), the months s. 49(c) or (d) excludes from both spouses' periods. The period of cohabitation (Regulations
     * s. 78.2): the months cohabited from the marriage's or the start of cohabiting, within the first, deemed to end
     * with the joint contributory period (s. 65.1(8)).
     */
    private Periods periods(
            EarningsBasis basis,
            YearMonth firstPayment,
            CppCalculator.Assignment assignment,
            @Nullable EarningsBasis spouseBasis,
            InflationIndex wages) {
        var birth = basis.birth();
        var calculation = tables.calculation();
        var rules = tables.assignment();
        var spouse = assignment.getSpouse();
        int age18 = calculation.getContributoryPeriodStartAge();
        YearMonth elder18 = min(reaches(birth, age18), reaches(spouse.getBirthDate(), age18));
        YearMonth jointFrom =
                max(calculation.getContributoryPeriodEarliestYear().atMonth(1), elder18);
        YearMonth firstFrom = max(calculation.getFirstAdditionalStartYear().atMonth(1), elder18);
        YearMonth secondFrom = max(calculation.getSecondAdditionalStartYear().atMonth(1), elder18);
        YearMonth ownEnd = steps.contributoryPeriodEnd(birth, firstPayment);
        Predicate<YearMonth> excluded;
        YearMonth end;
        switch (spouse) {
            case CppCalculator.ContributingSpouse s -> {
                end = max(ownEnd, steps.contributoryPeriodEnd(s.getBirthDate(), s.getFirstPayment()));
                var ownExcluded = basis.excludedFromContributoryPeriod(firstPayment, wages);
                var spouseExcluded =
                        requireNonNull(spouseBasis).excludedFromContributoryPeriod(s.getFirstPayment(), wages);
                excluded = ownExcluded.and(spouseExcluded);
            }
            case CppCalculator.NonContributingSpouse s -> {
                end = max(
                        ownEnd,
                        min(reaches(s.getBirthDate(), rules.getNonContributorEndAge()), assignment.getApproved()));
                excluded = _ -> false;
            }
        }
        YearMonth cohabitedFrom =
                assignment.findCohabitedFrom().filter(jointFrom::isBefore).orElse(jointFrom);
        YearMonth cohabitedTo = assignment
                .findLivingApartFrom()
                .map(apart -> min(end, apart.minusMonths(1)))
                .orElse(end);
        return Periods.builder()
                .joint(months(jointFrom, end, excluded))
                .firstAdditional(months(firstFrom, end, _ -> false))
                .secondAdditional(months(secondFrom, end, _ -> false))
                .cohabitation(months(cohabitedFrom, cohabitedTo, excluded))
                .shareRate(rules.getShareRate())
                .build();
    }

    /** s. 65.1(11)(a) to (d). */
    private Optional<YearMonth> ceases(CppCalculator.OneStart one, CppCalculator.Assignment assignment) {
        var spouse = assignment.getSpouse();
        var becomesContributor = switch (spouse) {
            case CppCalculator.ContributingSpouse _ -> Optional.<YearMonth>empty();
            case CppCalculator.NonContributingSpouse s -> s.findContributorFrom();
        };
        return Stream.of(
                        one.findDeath().map(CppCalculator.Death::month),
                        spouse.findDeath(),
                        assignment
                                .findLivingApartFrom()
                                .map(apart ->
                                        apart.plusMonths(tables.assignment().getMonthsAfterSeparation())),
                        becomesContributor,
                        assignment.findDivorced())
                .flatMap(Optional::stream)
                .min(naturalOrder());
    }

    /**
     * s. 2(2): an age is reached at the beginning of the month after the birthday's.
     */
    private static YearMonth reaches(LocalDate birth, int age) {
        return YearMonth.from(birth.plusYears(age)).plusMonths(1);
    }

    private static int months(YearMonth from, YearMonth to, Predicate<YearMonth> excluded) {
        int months = 0;
        for (YearMonth month = from; !month.isAfter(to); month = month.plusMonths(1)) {
            if (!excluded.test(month)) {
                months++;
            }
        }
        return months;
    }

    /**
     * The months of the joint contributory periods and of the period of cohabitation, and the share of their ratio (s.
     * 65.1(9): 50%).
     */
    @Builder(toBuilder = true)
    private record Periods(int joint, int firstAdditional, int secondAdditional, int cohabitation, Rate shareRate) {

        Periods {
            requireNonNull(shareRate);
        }

        /**
         * A part's portion: × the share of the months of cohabitation ÷ those of its joint period, unrounded;
         * nothing over none (a part whose period has no months is nil).
         */
        WorkingMoney portion(Money part, int periodMonths) {
            return periodMonths == 0
                    ? WorkingMoney.ZERO
                    : part.toWorking()
                            .times(shareRate)
                            .proRata(BigDecimal.valueOf(cohabitation), BigDecimal.valueOf(periodMonths));
        }

        /**
         * A period's months as a divisor: none is 1, its part being nil.
         */
        long divisor(int periodMonths) {
            return Math.max(1, periodMonths);
        }

        WorkingMoney moved(Money own, Money other) {
            long common = divisor(joint) * divisor(firstAdditional) * divisor(secondAdditional);
            return other.minus(own)
                    .toWorking()
                    .proRata(shareRate.value().multiply(BigDecimal.valueOf(cohabitation)), BigDecimal.valueOf(common));
        }
    }

    /**
     * A pension in pay each year, and each of its parts (s. 46(1)) adjusted under s. 45 as the pension is (Regulations
     * s. 62), from the year its amounts are in.
     */
    @Builder(toBuilder = true)
    private record InPay(
            Map<Year, Money> paid,
            Map<Year, Money> base,
            Map<Year, Money> firstAdditional,
            Map<Year, Money> secondAdditional) {

        InPay {
            paid = Maps.copyOf(paid);
            base = Maps.copyOf(base);
            firstAdditional = Maps.copyOf(firstAdditional);
            secondAdditional = Maps.copyOf(secondAdditional);
        }

        static InPay of(CppEstimate pension, Year to, InflationIndex prices, CppPensionSteps steps) {
            Year from = pension.indexedFrom();
            return InPay.builder()
                    .paid(steps.inPay(pension.nominal().monthly(), from, to, prices))
                    .base(steps.inPay(pension.base(), from, to, prices))
                    .firstAdditional(steps.inPay(pension.firstAdditional(), from, to, prices))
                    .secondAdditional(steps.inPay(pension.secondAdditional(), from, to, prices))
                    .build();
        }

        static InPay none(Year from, Year to) {
            var nothing = new LinkedHashMap<Year, Money>();
            for (Year year = from; !year.isAfter(to); year = year.plusYears(1)) {
                nothing.put(year, Money.ZERO);
            }
            return InPay.builder()
                    .paid(nothing)
                    .base(nothing)
                    .firstAdditional(nothing)
                    .secondAdditional(nothing)
                    .build();
        }

        Money paid(Year year) {
            return getRequired(paid, year);
        }

        /**
         * The parts over the periods' common divisor: each × the other periods' months.
         */
        Money numerator(Year year, Periods periods) {
            long joint = periods.divisor(periods.joint());
            long first = periods.divisor(periods.firstAdditional());
            long second = periods.divisor(periods.secondAdditional());
            return part(base, year, periods.joint())
                    .times(first * second)
                    .plus(part(firstAdditional, year, periods.firstAdditional()).times(joint * second))
                    .plus(part(secondAdditional, year, periods.secondAdditional())
                            .times(joint * first));
        }

        private static Money part(Map<Year, Money> part, Year year, int periodMonths) {
            return periodMonths == 0 ? Money.ZERO : getRequired(part, year);
        }

        Portion portion(Year year, Periods periods) {
            return Portion.builder()
                    .base(periods.portion(getRequired(base, year), periods.joint()))
                    .firstAdditional(periods.portion(getRequired(firstAdditional, year), periods.firstAdditional()))
                    .secondAdditional(periods.portion(getRequired(secondAdditional, year), periods.secondAdditional()))
                    .build();
        }
    }

    /** A pension's portions (s. 65.1(9)), unrounded; the response shows each at the cent. */
    @Builder(toBuilder = true)
    private record Portion(WorkingMoney base, WorkingMoney firstAdditional, WorkingMoney secondAdditional) {

        Portion {
            requireNonNull(base);
            requireNonNull(firstAdditional);
            requireNonNull(secondAdditional);
        }

        WorkingMoney total() {
            return base.plus(firstAdditional).plus(secondAdditional);
        }

        AssignedPortion shown() {
            return AssignedPortion.builder()
                    .base(base.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .firstAdditional(firstAdditional.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .secondAdditional(secondAdditional.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .build();
        }
    }
}
