package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The pension from its source (an earnings record with its future earnings added, or Service Canada's estimate) for
 * every start age from 60 to 70, or on one start with its amounts in pay, a survivor's basis and qualification, and the
 * post-retirement benefits of the years asked.
 */
@RequiredArgsConstructor
class DefaultCppCalculator implements CppCalculator {

    private static final int MONTHS = 12;

    private static final int LAST_AGE = 100;

    /** Before any division's month: the record with only the divisions given none. */
    private static final YearMonth EARLIEST = YearMonth.of(Year.MIN_VALUE, 1);

    private final CppPensionSteps steps;
    private final PensionAssignment assignment;
    private final CppPensionTables pension;
    private final String engineVersion;

    @Override
    public CppEstimateResponse calculate(CppEstimateRequest request) {
        var indexation = indexation(request);
        return switch (request.getStarts()) {
            case CppCalculator.EachAge each -> eachAge(request, each, indexation);
            case CppCalculator.OneStart one -> oneStart(request, one, indexation);
        };
    }

    private EarningsBasis basis(
            LocalDate birth,
            CppPensionSource source,
            Predicate<YearMonth> contributory,
            @Nullable YearMonth electedToStop,
            Indexation indexation) {
        return EarningsBasis.of(steps, birth, source, contributory, electedToStop)
                .withFutureEarnings(indexation.prices());
    }

    private Indexation indexation(CppEstimateRequest request) {
        var inflation = InflationIndex.of(request.getAsOfYear(), request.getInflationRate());
        var prices = request.findPrices().map(InflationIndexRequest::index).orElse(inflation);
        return Indexation.builder()
                .prices(prices)
                .pensionIndex(pension.pensionIndex(prices))
                .wages(request.findWages().map(InflationIndexRequest::index).orElse(inflation))
                .build();
    }

    private EachAgeResponse eachAge(CppEstimateRequest request, CppCalculator.EachAge each, Indexation indexation) {
        var birth = request.getBirthDate();
        var basis = basis(birth, request.getSource(), steps.contributory(birth, null, null), null, indexation);
        var starts = ageEstimates(request, basis, each, indexation);
        var estimates = starts.stream().map(AgeStart::estimate).toList();
        return EachAgeResponse.builder()
                .engine(Engine.of(engineVersion, tablesRead(estimates)))
                .asOfYear(request.getAsOfYear())
                .earliestAge(pension.getEarliestAge())
                .standardAge(pension.getStandardAge())
                .latestAge(pension.getLatestAge())
                .estimates(withBreakEvens(request.getBirthDate(), starts, indexation))
                .build();
    }

    private static TablesUsed tablesRead(List<AgeEstimate> estimates) {
        return estimates.stream().map(e -> e.pension().tables()).collect(TablesUsed.summing());
    }

    /**
     * Each start age's pension, an election to stop on the record of the ages first paid by the month it's made in (s.
     * 12(1)(c)(i): only those have a pension payable then).
     */
    private List<AgeStart> ageEstimates(
            CppEstimateRequest request, EarningsBasis basis, CppCalculator.EachAge each, Indexation indexation) {
        int detailStartAge = each.findDetailStartAge().orElse(pension.getStandardAge());
        var birth = request.getBirthDate();
        var elected = each.findElectedToStop().orElse(null);
        var afterElection = elected == null
                ? basis
                : basis(birth, request.getSource(), steps.contributory(birth, elected, null), elected, indexation);
        return IntStream.rangeClosed(pension.getEarliestAge(), pension.getLatestAge())
                .mapToObj(age -> {
                    YearMonth first = YearMonth.from(birth.plusYears(age)).plusMonths(1);
                    var on = elected != null && !elected.isBefore(first) ? afterElection : basis;
                    var estimate = on.estimate(age, indexation.wages(), indexation.pensionIndex());
                    return AgeStart.builder()
                            .estimate(ageEstimate(estimate, age == detailStartAge, indexation.prices()))
                            .reworked(on.reworked(estimate, indexation.wages(), indexation.pensionIndex()))
                            .build();
                })
                .toList();
    }

    /** A start age's estimate and the divisions after its start that rework it (s. 46(4)), for its break-evens. */
    @Builder
    private record AgeStart(AgeEstimate estimate, List<CppPensionSteps.Reworked> reworked) {

        AgeStart {
            reworked = List.copyOf(reworked);
        }
    }

    private static AgeEstimate ageEstimate(CppEstimate estimate, boolean detailed, InflationIndex prices) {
        var paid = CppEstimate.Amounts.builder()
                .monthly(estimate.nominal().monthly())
                .build();
        return AgeEstimate.builder()
                .pension(
                        detailed
                                ? estimate.withNominal(paid)
                                : estimate.withNominal(paid).withoutYears())
                .real(CppEstimate.Amounts.builder()
                        .monthly(realMonthly(estimate, prices).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .build())
                .build();
    }

    private List<AgeEstimate> withBreakEvens(LocalDate birth, List<AgeStart> starts, Indexation indexation) {
        var earliest = getStart(starts, pension.getEarliestAge());
        var standard = getStart(starts, pension.getStandardAge());
        return starts.stream()
                .map(e -> e.estimate().toBuilder()
                        .breakEvenVs60(breakEvenAgainst(birth, earliest, e, indexation))
                        .breakEvenVs65(breakEvenAgainst(birth, standard, e, indexation))
                        .build())
                .toList();
    }

    /**
     * The pension first paid in the start's month (or the earlier one a disability pension ceasing at 65 deems, s.
     * 70(2)), its amounts in pay to scheduleUntil, and with a death its survivor's basis and qualification.
     */
    private CppOneStartResponse oneStart(
            CppEstimateRequest request, CppCalculator.OneStart asked, Indexation indexation) {
        var birth = request.getBirthDate();
        var elected = asked.findElectedToStop().orElse(null);
        var died = asked.findDeath().map(CppCalculator.Death::month).orElse(null);
        var basis = basis(birth, request.getSource(), steps.contributory(birth, elected, died), elected, indexation);
        var one = asked.toBuilder()
                .firstPayment(retirementStart(basis, asked.getFirstPayment(), died, indexation))
                .build();
        Year lastYear = lastPaid(one);
        var estimate = basis.estimate(one.getFirstPayment(), indexation.wages(), indexation.pensionIndex());
        var reworked = basis.reworked(estimate, indexation.wages(), indexation.pensionIndex());
        var disabilities = disabilityBenefits(basis, one, died, indexation);
        var shared = one.findAssignment()
                .map(a -> assigned(basis, estimate, reworked, one, a, indexation))
                .orElse(null);
        var death = one.findDeath()
                .map(d -> death(basis, estimate, one, d, indexation))
                .orElse(null);
        var children = childBenefits(basis, one, died, death, indexation);
        Predicate<YearMonth> disabled = month -> disabilities.stream().anyMatch(b -> b.excludes(month));
        var received = basis.postRetirementYears(Year.from(one.getFirstPayment()), disabled);
        var postRetirementBenefits = Stream.concat(
                        one.getPostRetirementEarnings().stream()
                                .map(earned ->
                                        postRetirementBenefit(birth, earned, one, disabled, lastYear, indexation)),
                        received.stream()
                                .map(earned ->
                                        postRetirementBenefit(birth, earned, one, disabled, lastYear, indexation)))
                .toList();
        return CppOneStartResponse.builder()
                .engine(Engine.of(
                        engineVersion,
                        tablesRead(estimate, shared, death, postRetirementBenefits)
                                .plus(disabilities.stream()
                                        .map(DisabilityBenefit::tables)
                                        .collect(TablesUsed.summing()))))
                .asOfYear(request.getAsOfYear())
                .pension(estimate)
                .inPay(pensionInPay(estimate, reworked, one, lastYear, indexation.pensionIndex()))
                .reworked(
                        reworked.stream().map(CppPensionSteps.Reworked::asGiven).toList())
                .death(death)
                .postRetirementBenefits(postRetirementBenefits)
                .postRetirementBenefitsInPay(
                        postRetirementBenefitsInPay(one, request.getAsOfYear(), lastYear, indexation.pensionIndex()))
                .assignment(shared)
                .disabilities(disabilities)
                .children(children)
                .build();
    }

    private static TablesUsed tablesRead(
            CppEstimate estimate,
            @Nullable AssignmentResponse shared,
            @Nullable DeathResponse death,
            List<PostRetirementBenefit> benefits) {
        var spousePension = shared == null ? null : shared.spousePension();
        return estimate.tables()
                .plus(spousePension == null ? TablesUsed.NONE : spousePension.tables())
                .plus(death == null ? TablesUsed.NONE : death.tables())
                .plus(benefits.stream().map(PostRetirementBenefit::tables).collect(TablesUsed.summing()));
    }

    /**
     * The pension shared with the spouse (s. 65.1), a contributor's own pension worked out on their source with its
     * future earnings, indexed as the contributor's. Each spouse's portions (s. 65.1(9)) are of their pension as a
     * division on their own record after its start reworks it, from the month after (s. 46(4), 55.2(9)).
     */
    private AssignmentResponse assigned(
            EarningsBasis basis,
            CppEstimate estimate,
            List<CppPensionSteps.Reworked> reworked,
            CppCalculator.OneStart one,
            CppCalculator.Assignment shared,
            Indexation indexation) {
        return switch (shared.getSpouse()) {
            case CppCalculator.ContributingSpouse asked -> {
                var spouseElected = asked.findElectedToStop().orElse(null);
                var spouseBasis = basis(
                        asked.getBirthDate(),
                        asked.getSource(),
                        steps.contributory(
                                asked.getBirthDate(),
                                spouseElected,
                                asked.findDeath().orElse(null)),
                        spouseElected,
                        indexation);
                var spouse = asked.toBuilder()
                        .firstPayment(retirementStart(
                                spouseBasis,
                                asked.getFirstPayment(),
                                asked.findDeath().orElse(null),
                                indexation))
                        .build();
                var spousePension =
                        spouseBasis.estimate(spouse.getFirstPayment(), indexation.wages(), indexation.pensionIndex());
                var spouseReworked = spouseBasis.reworked(spousePension, indexation.wages(), indexation.pensionIndex());
                var withSpouse = shared.withSpouse(spouse);
                var indexes = CppPensionSteps.Indexes.builder()
                        .growth(indexation.wages())
                        .pensionIndex(indexation.pensionIndex())
                        .build();
                var assigned = assignment.assign(
                        basis,
                        estimate,
                        one,
                        withSpouse,
                        PensionAssignment.Spouse.builder()
                                .basis(spouseBasis)
                                .pension(spousePension)
                                .build(),
                        indexes);
                YearMonth last = assigned.findCeases()
                        .filter(c -> c.isBefore(one.getScheduleUntil()))
                        .orElse(one.getScheduleUntil());
                var changes = new TreeSet<YearMonth>();
                reworked.forEach(change -> changes.add(change.from()));
                spouseReworked.forEach(change -> changes.add(change.from()));
                for (YearMonth from : changes) {
                    if (assigned.inPay().isEmpty() || from.isAfter(last)) {
                        break;
                    }
                    var changed = assignment.assign(
                            basis.asAt(from),
                            pensionAt(estimate, reworked, from),
                            one,
                            withSpouse,
                            PensionAssignment.Spouse.builder()
                                    .basis(spouseBasis.asAt(from))
                                    .pension(pensionAt(spousePension, spouseReworked, from))
                                    .build(),
                            indexes);
                    assigned = assigned.toBuilder()
                            .inPay(CppInPay.changedFrom(assigned.inPay(), from, changed.inPay()))
                            .build();
                }
                yield assigned;
            }
            case CppCalculator.NonContributingSpouse _ -> {
                var indexes = CppPensionSteps.Indexes.builder()
                        .growth(indexation.wages())
                        .pensionIndex(indexation.pensionIndex())
                        .build();
                var assigned = assignment.assign(basis, estimate, one, shared, null, indexes);
                YearMonth last = assigned.findCeases()
                        .filter(c -> c.isBefore(one.getScheduleUntil()))
                        .orElse(one.getScheduleUntil());
                for (var change : reworked) {
                    if (assigned.inPay().isEmpty() || change.from().isAfter(last)) {
                        break;
                    }
                    var changed =
                            assignment.assign(basis.asAt(change.from()), change.pension(), one, shared, null, indexes);
                    assigned = assigned.toBuilder()
                            .inPay(CppInPay.changedFrom(assigned.inPay(), change.from(), changed.inPay()))
                            .build();
                }
                yield assigned;
            }
        };
    }

    /** The pension as it stands in the month: as reworked by the last division after its start before it. */
    private static CppEstimate pensionAt(
            CppEstimate pension, List<CppPensionSteps.Reworked> reworked, YearMonth month) {
        CppEstimate at = pension;
        for (var change : reworked) {
            if (!change.from().isAfter(month)) {
                at = change.pension();
            }
        }
        return at;
    }

    /** s. 59.1; in pay from the next January (s. 76.1). */
    private PostRetirementBenefit postRetirementBenefit(
            LocalDate birth,
            CppCalculator.PostRetirementEarnings earned,
            CppCalculator.OneStart one,
            Predicate<YearMonth> disabled,
            Year lastYear,
            Indexation indexation) {
        @Nullable YearMonth electedToStop = one.findElectedToStop().orElse(null);
        @Nullable
        YearMonth death = one.findDeath().map(CppCalculator.Death::month).orElse(null);
        Money monthly = electedToStop != null && Year.from(electedToStop).isBefore(earned.getYear())
                ? Money.ZERO
                : steps.postRetirementBenefit(CppPensionSteps.PostRetirementInputs.builder()
                        .birth(birth)
                        .year(earned.getYear())
                        .earnings(earned.getEarnings())
                        .electionMade(electionMade(one, earned.getYear()))
                        .firstPayment(one.getFirstPayment())
                        .death(death)
                        .disabled(disabled)
                        .growth(indexation.wages())
                        .build());
        return PostRetirementBenefit.builder()
                .year(earned.getYear())
                .monthly(monthly)
                .inPay(CppInPay.byMonth(
                        earned.getYear().plusYears(1).atMonth(1),
                        monthly.isPositive()
                                ? inPay(monthly, earned.getYear().plusYears(1), lastYear, indexation.pensionIndex())
                                : Map.of()))
                .tables(steps.postRetirementBenefitTablesUsed(birth, earned.getYear()))
                .build();
    }

    /** s. 59.1 from the record's employment and self-employed earnings; in pay from the next January (s. 76.1). */
    private PostRetirementBenefit postRetirementBenefit(
            LocalDate birth,
            EarningsBasis.PostRetirementYear earned,
            CppCalculator.OneStart one,
            Predicate<YearMonth> disabled,
            Year lastYear,
            Indexation indexation) {
        Money monthly = steps.postRetirementBenefit(birth, earned, one, disabled, indexation.wages());
        return PostRetirementBenefit.builder()
                .year(earned.year())
                .monthly(monthly)
                .inPay(CppInPay.byMonth(
                        earned.year().plusYears(1).atMonth(1),
                        monthly.isPositive()
                                ? inPay(monthly, earned.year().plusYears(1), lastYear, indexation.pensionIndex())
                                : Map.of()))
                .tables(steps.postRetirementBenefitTablesUsed(birth, earned.year()))
                .build();
    }

    /**
     * The month an election to stop is made in the year, or, with none made in it, the next year's January: as though
     * made after it, every month of the year is before it and none in it has it in effect.
     */
    private static YearMonth electionMade(CppCalculator.OneStart one, Year year) {
        return one.findElectedToStop()
                .filter(elected -> Year.from(elected).equals(year))
                .orElse(year.plusYears(1).atMonth(1));
    }

    private NavigableMap<YearMonth, Money> postRetirementBenefitsInPay(
            CppCalculator.OneStart one, Year asOf, Year lastYear, InflationIndex prices) {
        Money yearly = one.getPostRetirementBenefitsInPay();
        return CppInPay.byMonth(
                asOf.atMonth(1),
                yearly.isPositive()
                        ? inPay(
                                yearly.dividedBy(MONTHS).toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                                asOf,
                                lastYear,
                                prices)
                        : Map.of());
    }

    /**
     * What a death leaves: the minimum qualifying period, and with it met the death benefit and a survivor's pension
     * (neither is paid otherwise, s. 44(1)(c), (d)). A disability pension was received (s. 57(1.2)(c)) where one, as s.
     * 55.2(9) leaves it paid (CppDisabilities.decidePaid), is payable for a month to the death's: one a division would
     * have made payable only for its month or before was never paid.
     */
    private DeathResponse death(
            EarningsBasis recorded,
            CppEstimate estimate,
            CppCalculator.OneStart one,
            CppCalculator.Death death,
            Indexation indexation) {
        YearMonth first = one.getFirstPayment();
        YearMonth died = death.month();
        // What the death leaves is worked on the record as it stands then (s. 55.2(9)).
        var basis = recorded.asAt(died);
        var survivorBasis = basis.survivorBasis(died, first, indexation.wages(), indexation.pensionIndex());
        var contributorsPension = basis.contributorsPension(
                estimate, survivorBasis, first, indexation.wages(), indexation.pensionIndex());
        var qualification = basis.qualification(died, first, indexation.wages());
        var response = DeathResponse.builder().survivorBasis(survivorBasis).qualification(qualification);
        var read = contributorsPension.tables().plus(qualification.tables());
        YearMonth dividedFrom = pension.getSurvivor().getDividedWhileSeparatedFrom();
        var survivor = death.findSurvivor()
                .filter(s -> s.survivorPensionPayable(death.getDate(), dividedFrom))
                .orElse(null);
        if (qualification.qualifies()) {
            boolean receivedDisabilityPension = recorded.disabilities(first, died, indexation.wages()).stream()
                    .flatMap(d -> d.findPension().stream())
                    .anyMatch(p -> !p.first().isAfter(died));
            response.deathBenefit(steps.deathBenefit(
                    contributorsPension,
                    died,
                    first,
                    receivedDisabilityPension,
                    survivor != null,
                    CppPensionSteps.Indexes.builder()
                            .growth(indexation.wages())
                            .pensionIndex(indexation.pensionIndex())
                            .build()));
            read = read.plus(steps.deathBenefitTablesUsed(died));
        }
        if (survivor == null) {
            return response.tables(read).build();
        }
        // The survivor's pension from the month after the death on the record as it stood then, and from the month
        // after a division after the death (s. 55.1(1)(b)(ii)) as though that division were in the record throughout:
        // its amount, and its being payable at all, but never for the division's month or before where it wasn't
        // payable without it (s. 55.2(9)). Under s. 73(3), a division while separated ceases the survivor's pension
        // with the payment for its effective approval month (dividedWhileSeparatedIn). The death benefit, for the
        // death, is the death's alone.
        YearMonth survivorUntil = survivor.findEffectiveDividedWhileSeparatedIn(dividedFrom)
                .filter(ceased -> ceased.isBefore(one.getScheduleUntil()))
                .orElse(one.getScheduleUntil());
        var payments = new ArrayList<CppCalculator.SurvivorPayment>();
        var froms = new ArrayList<YearMonth>();
        froms.add(died);
        froms.addAll(recorded.changesAfter(died));
        for (YearMonth from : froms) {
            if (!from.equals(died) && from.isAfter(survivorUntil)) {
                break;
            }
            var at = recorded.asAt(from);
            var qualified = from.equals(died) ? qualification : at.qualification(died, first, indexation.wages());
            read = read.plus(qualified.tables());
            payments.removeIf(p -> !p.month().isBefore(from));
            if (!qualified.qualifies()) {
                continue;
            }
            var schedule = steps.survivorPension(
                    from.equals(died)
                            ? contributorsPension
                            : at.contributorsPension(
                                    estimate,
                                    at.survivorBasis(died, first, indexation.wages(), indexation.pensionIndex()),
                                    first,
                                    indexation.wages(),
                                    indexation.pensionIndex()),
                    survivor,
                    died,
                    survivorUntil,
                    indexation.pensionIndex(),
                    indexation.wages());
            schedule.payments().stream().filter(p -> !p.month().isBefore(from)).forEach(payments::add);
            read = read.plus(schedule.tables());
        }
        if (payments.isEmpty()) {
            return response.tables(read).build();
        }
        return response.survivorPension(payments)
                .tables(read.plus(steps.survivorPensionTablesUsed(survivor, died)))
                .build();
    }

    /**
     * The month the retirement pension asked from {@code firstPayment} commences: earlier where a disability pension
     * ceasing for reaching 65 deems one applied for (s. 70(2)). The disability pensions are those payable on the record
     * as s. 55.2(9) leaves them paid (CppDisabilities.decidePaid): one only a later division would make payable for
     * the month 65 is reached in is never paid for it, so it deems nothing.
     */
    private static YearMonth retirementStart(
            EarningsBasis basis, YearMonth firstPayment, @Nullable YearMonth died, Indexation indexation) {
        return basis.disabilities(firstPayment, died, indexation.wages()).stream()
                .filter(d -> d.findPension().isPresent())
                .flatMap(d -> d.findRetirementFrom().stream())
                .filter(from -> from.isBefore(firstPayment))
                .min(YearMonth::compareTo)
                .orElse(firstPayment);
    }

    private static List<DisabilityBenefit> disabilityBenefits(
            EarningsBasis basis, CppCalculator.OneStart one, @Nullable YearMonth died, Indexation indexation) {
        return basis.disabilityBenefits(
                one.getFirstPayment(), died, one.getScheduleUntil(), indexation.wages(), indexation.pensionIndex());
    }

    /**
     * The children's benefits, each month's on the record as it stands then (s. 55.2(9)): between one division's
     * month after and the next's, those the record then gives, a run that goes on across one joined; one a later
     * division makes payable paid from the month after it, never before. An orphan's needs the minimum qualifying
     * period as the record stands in the month.
     */
    private List<CppCalculator.ChildBenefit> childBenefits(
            EarningsBasis basis,
            CppCalculator.OneStart one,
            @Nullable YearMonth died,
            @Nullable DeathResponse death,
            Indexation indexation) {
        var froms = new ArrayList<YearMonth>();
        froms.add(EARLIEST);
        froms.addAll(basis.changesAfter(EARLIEST));
        var joined = new ArrayList<CppCalculator.ChildBenefit>();
        for (int k = 0; k < froms.size(); k++) {
            var from = froms.get(k);
            var at = basis.asAt(from);
            boolean qualifies = death != null
                    && ((died == null || !from.isAfter(died))
                            ? death.qualification().qualifies()
                            : at.qualification(died, one.getFirstPayment(), indexation.wages())
                                    .qualifies());
            var runs = steps.childBenefits(at, one, qualifies, indexation.wages(), indexation.pensionIndex());
            if (froms.size() == 1) {
                return runs;
            }
            YearMonth until = k + 1 < froms.size() ? froms.get(k + 1).minusMonths(1) : null;
            for (var run : runs) {
                YearMonth first = ContributoryPeriod.max(run.firstPayment(), from);
                YearMonth last = until == null ? run.lastPayment() : ContributoryPeriod.min(run.lastPayment(), until);
                if (last.isBefore(first)) {
                    continue;
                }
                var clipped = run.toBuilder()
                        .firstPayment(first)
                        .lastPayment(last)
                        .inPay(CppInPay.from(run.inPay(), first)
                                .headMap(Year.from(last).plusYears(1).atMonth(1), false))
                        .build();
                // Only a run the division's month cut is joined: two runs that meet of themselves (at 18, between
                // schools) stay two, as they are with no division.
                var before = joined.stream()
                        .filter(b -> run.firstPayment().isBefore(from)
                                && b.child() == run.child()
                                && b.type() == run.type()
                                && b.partTimeStudent() == run.partTimeStudent()
                                && b.lastPayment().plusMonths(1).equals(first))
                        .findFirst();
                if (before.isPresent()) {
                    joined.set(
                            joined.indexOf(before.get()),
                            before.get().toBuilder()
                                    .lastPayment(last)
                                    .paidToChildFrom(
                                            before.get().findPaidToChildFrom().orElse(clipped.paidToChildFrom()))
                                    .inPay(CppInPay.changedFrom(before.get().inPay(), first, clipped.inPay()))
                                    .build());
                } else {
                    joined.add(clipped);
                }
            }
        }
        return joined;
    }

    /**
     * The year of the last payment asked for: scheduleUntil's, or the death's if earlier, since the pension and post-
     * retirement benefits cease with the payment for the month of death (s. 68, 76.2). A death before the first
     * payment leaves none: the year before the pension's.
     */
    private static Year lastPaid(CppCalculator.OneStart one) {
        YearMonth last = one.findDeath()
                .map(CppCalculator.Death::month)
                .filter(died -> died.isBefore(one.getScheduleUntil()))
                .orElse(one.getScheduleUntil());
        return last.isBefore(one.getFirstPayment())
                ? Year.from(one.getFirstPayment()).minusYears(1)
                : Year.from(last);
    }

    /**
     * The pension in pay by month: from its first payment, and from the month after each division that takes place
     * after it, the reworked amount (s. 46(4), 55.2(9)), each adjusted from the year the pension's amounts are in.
     */
    private NavigableMap<YearMonth, Money> pensionInPay(
            CppEstimate estimate,
            List<CppPensionSteps.Reworked> changes,
            CppCalculator.OneStart one,
            Year lastYear,
            InflationIndex prices) {
        YearMonth last = one.findDeath()
                .map(CppCalculator.Death::month)
                .filter(died -> died.isBefore(one.getScheduleUntil()))
                .orElse(one.getScheduleUntil());
        return inPay(estimate, changes, estimate.indexedFrom(), last, lastYear, prices);
    }

    /**
     * The pension in pay by month from its first payment to {@code last}, adjusted from {@code from}'s year, reworked
     * from each change on.
     */
    private NavigableMap<YearMonth, Money> inPay(
            CppEstimate estimate,
            List<CppPensionSteps.Reworked> changes,
            Year from,
            YearMonth last,
            Year lastYear,
            InflationIndex prices) {
        var byMonth = new TreeMap<>(CppInPay.byMonth(
                estimate.firstPayment(), inPay(estimate.nominal().monthly(), from, lastYear, prices)));
        for (var change : changes) {
            if (byMonth.isEmpty() || change.from().isAfter(last)) {
                break;
            }
            var chained = inPay(change.monthly(), from, lastYear, prices);
            byMonth.tailMap(change.from(), true).clear();
            byMonth.put(change.from(), getRequired(chained, Year.from(change.from())));
            for (Year year = Year.from(change.from()).plusYears(1); !year.isAfter(lastYear); year = year.plusYears(1)) {
                byMonth.put(year.atMonth(1), getRequired(chained, year));
            }
        }
        return byMonth;
    }

    private Map<Year, Money> inPay(Money monthly, Year from, Year to, InflationIndex prices) {
        return to.isBefore(from) ? Map.of() : CppPensionSteps.inPay(monthly, from, to, prices);
    }

    /**
     * The indexes the pension follows: the Pension Index (the pension in pay: its published ratios, then prices),
     * prices (future earnings, and the deflator of real amounts) and wages (the YMPE beyond the published years).
     */
    @Builder(toBuilder = true)
    private record Indexation(InflationIndex prices, InflationIndex pensionIndex, InflationIndex wages) {

        Indexation {
            requireNonNull(prices);
            requireNonNull(pensionIndex);
            requireNonNull(wages);
        }
    }

    private @Nullable BreakEven breakEvenAgainst(
            LocalDate birthDate, AgeStart earlier, AgeStart later, Indexation indexation) {
        return later.estimate().pension().startAge()
                        > earlier.estimate().pension().startAge()
                ? breakEven(birthDate, earlier, later, indexation)
                : null;
    }

    /**
     * Real: each pension's real amount stays level, since CPP is indexed, but for a division after its start, from the
     * month after which it's the reworked pension's (s. 46(4)); nominal: each indexed in pay every January after it
     * starts (s. 45(2), Regulations s. 62), from the reworked amount after such a division.
     */
    private BreakEven breakEven(LocalDate birthDate, AgeStart earlier, AgeStart later, Indexation indexation) {
        YearMonth from = earlier.estimate().pension().firstPayment();
        Year last = Year.from(birthDate.plusYears(LAST_AGE));
        return BreakEven.builder()
                .real(BreakEven.find(
                        birthDate,
                        from,
                        LAST_AGE,
                        WorkingMoney.ZERO,
                        real(earlier, indexation.prices()),
                        real(later, indexation.prices())))
                .nominal(BreakEven.find(
                        birthDate,
                        from,
                        LAST_AGE,
                        nominal(earlier, last, indexation.pensionIndex()),
                        nominal(later, last, indexation.pensionIndex())))
                .build();
    }

    /** Level at the pension's real amount, unrounded: a comparison the planner makes, not a payment. */
    private static Function<YearMonth, WorkingMoney> real(AgeStart start, InflationIndex prices) {
        CppEstimate estimate = start.estimate().pension();
        YearMonth first = estimate.firstPayment();
        Factor deflator = prices.at(Year.from(first));
        var real = new TreeMap<YearMonth, WorkingMoney>();
        real.put(first, realMonthly(estimate, prices));
        start.reworked()
                .forEach(change -> real.put(
                        change.from(),
                        CppPensionSteps.workingNominal(change.pension()).dividedBy(deflator)));
        return month -> month.isBefore(first) ? WorkingMoney.ZERO : CppInPay.at(real, month);
    }

    /** The nominal amount before it's paid ÷ the prices' growth to the year it starts. */
    private static WorkingMoney realMonthly(CppEstimate estimate, InflationIndex prices) {
        return CppPensionSteps.workingNominal(estimate).dividedBy(prices.at(Year.from(estimate.firstPayment())));
    }

    private Function<YearMonth, Money> nominal(AgeStart start, Year last, InflationIndex inflation) {
        CppEstimate estimate = start.estimate().pension();
        YearMonth first = estimate.firstPayment();
        var inPay = inPay(estimate, start.reworked(), Year.from(first), last.atMonth(12), last, inflation);
        return month -> month.isBefore(first) ? Money.ZERO : CppInPay.at(inPay, month);
    }

    private static AgeStart getStart(List<AgeStart> starts, int startAge) {
        return starts.stream()
                .filter(e -> e.estimate().pension().startAge() == startAge)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No estimate at " + startAge));
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return steps.tablesUsed(year);
    }
}
