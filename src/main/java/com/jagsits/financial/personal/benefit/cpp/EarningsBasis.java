package com.jagsits.financial.personal.benefit.cpp;

import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.AssumedQualification;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.CppEstimate;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.SurvivorQualification;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a person's pension is worked out on, chosen once from the request's {@link CppPensionSource}: their earnings
 * record, or Service Canada's estimate of the pension at 65, which has no record to cut short, to disable on or to
 * exclude months from, so answers none of those.
 */
sealed interface EarningsBasis {

    LocalDate birth();

    CppEstimate estimate(YearMonth firstPayment, InflationIndex growth, InflationIndex pensionIndex);

    /**
     * The pension's changes in pay for the divisions that take place after its first payment (s. 46(4), 55.2(9)), in
     * the order they take effect; none for Service Canada's estimate, which has no divisions.
     */
    List<CppPensionSteps.Reworked> reworked(CppEstimate pension, InflationIndex growth, InflationIndex pensionIndex);

    /**
     * The basis as it stands for a month: the record's divisions that took place before it (s. 55.2(9)), one given no
     * month among them.
     */
    EarningsBasis asAt(YearMonth month);

    /**
     * The months after {@code month} from which a division changes what's payable: each the month after one that takes
     * place in or after it, in order; none for Service Canada's estimate.
     */
    List<YearMonth> changesAfter(YearMonth month);

    /** The pension asked for a start age: first paid the month after the birthday that age is reached. */
    default CppEstimate estimate(int startAge, InflationIndex growth, InflationIndex pensionIndex) {
        return estimate(YearMonth.from(birth().plusYears(startAge)).plusMonths(1), growth, pensionIndex);
    }

    List<CppDisabilities.Decision> disabilities(
            YearMonth firstPayment, @Nullable YearMonth death, InflationIndex growth);

    List<CppCalculator.DisabilityBenefit> disabilityBenefits(
            YearMonth firstPayment,
            @Nullable YearMonth death,
            YearMonth until,
            InflationIndex growth,
            InflationIndex pensionIndex);

    /** s. 49(c), (d). */
    Predicate<YearMonth> excludedFromContributoryPeriod(YearMonth firstPayment, InflationIndex growth);

    /**
     * A contributor who dies before their pension starts leaves a survivor's pension on what they'd earned by then (s.
     * 49(b), 58(3.3)(b), (3.6)(b)); none otherwise.
     */
    @Nullable
    CppEstimate survivorBasis(YearMonth died, YearMonth first, InflationIndex wages, InflationIndex pensionIndex);

    /**
     * The contributor's retirement pension the death benefit and the survivor's pension are worked out on (s. 57(2),
     * 58(3)): the survivor basis, else the pension as payable for the month of death.
     */
    CppEstimate contributorsPension(
            CppEstimate estimate,
            @Nullable CppEstimate survivorBasis,
            YearMonth first,
            InflationIndex wages,
            InflationIndex pensionIndex);

    /** s. 44(3). */
    SurvivorQualification qualification(YearMonth died, YearMonth first, InflationIndex wages);

    /**
     * The earnings record with its future earnings added, from the year after the last earnings year (or the base year,
     * with none) to the last day of work.
     */
    EarningsBasis withFutureEarnings(InflationIndex prices);

    /**
     * Each year's contributory salary and wages received from {@code from} on, the months {@code excluded} by reason of
     * disability left out (s. 12(1)(b)), where positive: the post-retirement earnings the record gives by month.
     */
    List<CppCalculator.PostRetirementEarnings> postRetirementEarnings(Year from, Predicate<YearMonth> excluded);

    /** A year's post-retirement employment and self-employment earnings from the record (s. 59.1). */
    @Builder(toBuilder = true)
    record PostRetirementYear(Year year, Money employment, Money selfEmployed) {

        public PostRetirementYear {
            requireNonNull(year);
            requireNonNull(employment);
            requireNonNull(selfEmployed);
        }
    }

    /** Each year from {@code from} on with positive employment or self-employed earnings on the record. */
    default List<PostRetirementYear> postRetirementYears(Year from, Predicate<YearMonth> excluded) {
        return postRetirementEarnings(from, excluded).stream()
                .map(earned -> PostRetirementYear.builder()
                        .year(earned.getYear())
                        .employment(earned.getEarnings())
                        .selfEmployed(Money.ZERO)
                        .build())
                .toList();
    }

    /**
     * On the source, its months received kept where {@code contributory} (s. 12(1)(a), (c), (d): {@link
     * CppPensionSteps#contributory}).
     */
    static EarningsBasis of(
            CppPensionSteps steps,
            LocalDate birth,
            CppPensionSource source,
            Predicate<YearMonth> contributory,
            @Nullable YearMonth electedToStop) {
        return switch (source) {
            case CppEarningsRecord record ->
                Earned.builder()
                        .steps(steps)
                        .birth(birth)
                        .record(steps.familyAllowanceRecipient(record.receivedIn(contributory)))
                        .lastGiven(record.years().stream().max(naturalOrder()).orElse(null))
                        .electedToStop(electedToStop)
                        .build();
            case CppServiceCanadaEstimate estimate ->
                Estimated.builder()
                        .steps(steps)
                        .birth(birth)
                        .estimate(estimate.receivedIn(contributory))
                        .build();
        };
    }

    /**
     * The earnings the basis works from.
     *
     * @param lastGiven the last year the request's record gives, by year or by month, whatever of its months s. 12(1)
     *                  keeps: its future earnings start after it (empty: none given)
     */
    @Builder(toBuilder = true)
    record Earned(
            CppPensionSteps steps,
            LocalDate birth,
            CppEarningsRecord record,
            @Nullable Year lastGiven,
            @Nullable YearMonth electedToStop)
            implements EarningsBasis {

        private static final int MONTHS = 12;

        @Override
        public CppEstimate estimate(YearMonth firstPayment, InflationIndex growth, InflationIndex pensionIndex) {
            return steps.fromEarnings(birth, record, firstPayment, electedToStop, growth, pensionIndex);
        }

        @Override
        public List<CppPensionSteps.Reworked> reworked(
                CppEstimate pension, InflationIndex growth, InflationIndex pensionIndex) {
            return switch (pension) {
                case CppEstimate.FromEarnings earnings ->
                    steps.reworked(birth, record, earnings, electedToStop, growth, pensionIndex);
                case CppEstimate.FromServiceCanada _ -> List.of();
            };
        }

        @Override
        public List<CppDisabilities.Decision> disabilities(
                YearMonth firstPayment, @Nullable YearMonth death, InflationIndex growth) {
            return steps.decideDisabilities(birth, record, firstPayment, death, growth);
        }

        @Override
        public List<CppCalculator.DisabilityBenefit> disabilityBenefits(
                YearMonth firstPayment,
                @Nullable YearMonth death,
                YearMonth until,
                InflationIndex growth,
                InflationIndex pensionIndex) {
            return steps.disabilityBenefits(
                    birth,
                    record,
                    firstPayment,
                    death,
                    until,
                    CppPensionSteps.Indexes.builder()
                            .growth(growth)
                            .pensionIndex(pensionIndex)
                            .build());
        }

        @Override
        public Predicate<YearMonth> excludedFromContributoryPeriod(YearMonth firstPayment, InflationIndex growth) {
            return steps.excludedFromContributoryPeriod(birth, record, firstPayment, electedToStop, growth);
        }

        @Override
        public @Nullable CppEstimate survivorBasis(
                YearMonth died, YearMonth first, InflationIndex wages, InflationIndex pensionIndex) {
            return died.isBefore(first)
                    ? steps.contributorsPensionNonePayable(
                            birth,
                            record,
                            died,
                            first,
                            electedToStop,
                            CppPensionSteps.Indexes.builder()
                                    .growth(wages)
                                    .pensionIndex(pensionIndex)
                                    .build())
                    : null;
        }

        @Override
        public CppEstimate contributorsPension(
                CppEstimate estimate,
                @Nullable CppEstimate survivorBasis,
                YearMonth first,
                InflationIndex wages,
                InflationIndex pensionIndex) {
            return survivorBasis != null
                    ? survivorBasis
                    : steps.contributorsPensionPayable(birth, record, first, electedToStop, wages, pensionIndex);
        }

        @Override
        public SurvivorQualification qualification(YearMonth died, YearMonth first, InflationIndex wages) {
            return steps.minimumQualifyingPeriod(birth, record, died, first, electedToStop, wages);
        }

        @Override
        public EarningsBasis asAt(YearMonth month) {
            var at = CppPensionSteps.asAt(record, month);
            return at.getDivisions().size() == record.getDivisions().size()
                    ? this
                    : toBuilder().record(at).build();
        }

        @Override
        public List<YearMonth> changesAfter(YearMonth month) {
            return record.getDivisions().stream()
                    .flatMap(d -> d.findTookPlace().stream())
                    .filter(t -> !t.isBefore(month))
                    .map(t -> t.plusMonths(1))
                    .distinct()
                    .sorted()
                    .toList();
        }

        @Override
        public EarningsBasis withFutureEarnings(InflationIndex prices) {
            var future = record.findFutureEarnings();
            if (future.isEmpty()) {
                return this;
            }
            var earnings = new LinkedHashMap<>(record.getEarnings());
            earnings.putAll(futureYears(future.get(), prices));
            return toBuilder()
                    .record(record.toBuilder()
                            .futureEarnings(null)
                            .earnings(earnings)
                            .build())
                    .build();
        }

        @Override
        public List<CppCalculator.PostRetirementEarnings> postRetirementEarnings(
                Year from, Predicate<YearMonth> excluded) {
            return record.getIncomeReceived().keySet().stream()
                    .map(Year::from)
                    .filter(year -> !year.isBefore(from))
                    .distinct()
                    .sorted()
                    .map(year -> CppCalculator.PostRetirementEarnings.builder()
                            .year(year)
                            .earnings(record.earningsIn(year, excluded))
                            .build())
                    .filter(earned -> earned.getEarnings().isPositive())
                    .toList();
        }

        @Override
        public List<PostRetirementYear> postRetirementYears(Year from, Predicate<YearMonth> excluded) {
            var years = new TreeSet<Year>();
            record.getIncomeReceived().keySet().forEach(m -> years.add(Year.from(m)));
            years.addAll(record.getSelfEmployedEarnings().keySet());
            return years.stream()
                    .filter(year -> !year.isBefore(from))
                    .map(year -> PostRetirementYear.builder()
                            .year(year)
                            .employment(record.earningsIn(year, excluded))
                            .selfEmployed(record.selfEmployedEarningsIn(year))
                            .build())
                    .filter(y -> y.employment().isPositive() || y.selfEmployed().isPositive())
                    .toList();
        }

        private Map<Year, Money> futureYears(FutureEarnings future, InflationIndex prices) {
            Year from = lastGiven == null ? prices.base() : lastGiven.plusYears(1);
            var until = Year.from(requireNonNull(future.untilDate()));
            var years = new LinkedHashMap<Year, Money>();
            for (Year year = from; !year.isAfter(until); year = year.plusYears(1)) {
                years.put(year, futureEarnings(future, year, prices));
            }
            return years;
        }

        /**
         * A year's future earnings: in the base year's dollars grown with prices when indexed, otherwise nominal; the
         * final year prorated by months. Worked once and written at the cent, half up, as a year's earnings on the
         * record are (T4 box 14; the owner, 2026-11-18).
         */
        private static Money futureEarnings(FutureEarnings future, Year year, InflationIndex prices) {
            var until = requireNonNull(future.untilDate());
            WorkingMoney annual = Boolean.TRUE.equals(future.indexed())
                    ? future.annualAmount().toWorking().times(prices.at(year))
                    : future.annualAmount().toWorking();
            return (year.equals(Year.from(until))
                            ? annual.times(until.getMonthValue()).dividedBy(MONTHS)
                            : annual)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
    }

    @Builder
    record Estimated(CppPensionSteps steps, LocalDate birth, CppServiceCanadaEstimate estimate)
            implements EarningsBasis {

        @Override
        public CppEstimate estimate(YearMonth firstPayment, InflationIndex growth, InflationIndex pensionIndex) {
            return steps.fromServiceCanada(birth, estimate, firstPayment, growth);
        }

        @Override
        public List<CppPensionSteps.Reworked> reworked(
                CppEstimate pension, InflationIndex growth, InflationIndex pensionIndex) {
            return List.of();
        }

        @Override
        public List<CppDisabilities.Decision> disabilities(
                YearMonth firstPayment, @Nullable YearMonth death, InflationIndex growth) {
            return List.of();
        }

        @Override
        public List<CppCalculator.DisabilityBenefit> disabilityBenefits(
                YearMonth firstPayment,
                @Nullable YearMonth death,
                YearMonth until,
                InflationIndex growth,
                InflationIndex pensionIndex) {
            return List.of();
        }

        @Override
        public Predicate<YearMonth> excludedFromContributoryPeriod(YearMonth firstPayment, InflationIndex growth) {
            return _ -> false;
        }

        @Override
        public @Nullable CppEstimate survivorBasis(
                YearMonth died, YearMonth first, InflationIndex wages, InflationIndex pensionIndex) {
            return null;
        }

        @Override
        public CppEstimate contributorsPension(
                CppEstimate estimate,
                @Nullable CppEstimate survivorBasis,
                YearMonth first,
                InflationIndex wages,
                InflationIndex pensionIndex) {
            return estimate;
        }

        @Override
        public SurvivorQualification qualification(YearMonth died, YearMonth first, InflationIndex wages) {
            return AssumedQualification.builder().build();
        }

        @Override
        public EarningsBasis asAt(YearMonth month) {
            return this;
        }

        @Override
        public List<YearMonth> changesAfter(YearMonth month) {
            return List.of();
        }

        @Override
        public EarningsBasis withFutureEarnings(InflationIndex prices) {
            return this;
        }

        @Override
        public List<CppCalculator.PostRetirementEarnings> postRetirementEarnings(
                Year from, Predicate<YearMonth> excluded) {
            var byYear = new TreeMap<Year, Money>();
            estimate.getIncomeReceived().forEach((month, amount) -> {
                if (!Year.from(month).isBefore(from) && !excluded.test(month)) {
                    byYear.merge(Year.from(month), amount, Money::plus);
                }
            });
            return byYear.entrySet().stream()
                    .filter(e -> e.getValue().isPositive())
                    .map(e -> CppCalculator.PostRetirementEarnings.builder()
                            .year(e.getKey())
                            .earnings(e.getValue())
                            .build())
                    .toList();
        }
    }
}
