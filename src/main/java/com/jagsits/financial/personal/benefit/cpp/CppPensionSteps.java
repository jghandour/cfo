package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.common.Money.MC;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.max;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.min;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.months;
import static com.jagsits.financial.personal.benefit.cpp.ContributoryPeriod.prorate;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.CountedQualification;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.CppEstimate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * Amounts are monthly, in the dollars of the year the pension starts. The steps are the sections' own: contributory
 * period s. 49, 53 ({@link ContributoryPeriod}); average monthly pensionable earnings s. 48 ({@link
 * AverageMonthlyPensionableEarnings}); additional pensions s. 48.1, 48.2, 51.1, 51.2 ({@link
 * AdditionalMonthlyPensionableEarnings}); each part s. 46(1); start-age adjustment s. 46(3.1); post-retirement benefit
 * s. 59.1; minimum qualifying period s. 44(3); death benefit s. 57; survivor's pension s. 58; disability pension s. 56
 * and post-retirement disability benefit s. 59.2, when each is payable {@link CppDisabilities}'.
 */
final class CppPensionSteps {

    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    private final CppTables tables;
    private final PayrollDeductionCalculator deductions;
    private final CppDisabilities disabilities;
    private final CppChildBenefits children;

    CppPensionSteps(CppTables tables, PayrollDeductionCalculator deductions) {
        this.tables = tables;
        this.deductions = deductions;
        this.disabilities = new CppDisabilities(tables, deductions);
        this.children = new CppChildBenefits(tables);
    }

    @Builder(toBuilder = true)
    record Indexes(InflationIndex growth, InflationIndex pensionIndex) {

        Indexes {
            requireNonNull(growth);
            requireNonNull(pensionIndex);
        }
    }

    /** The disabilities on an earnings record as s. 55.2(9) leaves them paid: Service Canada's estimate has none. */
    List<CppDisabilities.Decision> decideDisabilities(
            LocalDate birth,
            CppEarningsRecord record,
            YearMonth firstPayment,
            @Nullable YearMonth death,
            InflationIndex growth) {
        return disabilities.decidePaid(birth, record, firstPayment, death, growth);
    }

    /**
     * s. 44(1)(e), (f), 75, with the disabilities decided for {@code one.getFirstPayment()} and a death that met s.
     * 44(3)'s minimum qualifying period or not, leaving a survivor or not; amounts in pay to
     * {@code one.getScheduleUntil()}'s year.
     */
    List<CppCalculator.ChildBenefit> childBenefits(
            EarningsBasis basis,
            CppCalculator.OneStart one,
            boolean deathQualifies,
            InflationIndex growth,
            InflationIndex pensionIndex) {
        @Nullable
        YearMonth death = one.findDeath().map(CppCalculator.Death::month).orElse(null);
        boolean survivor =
                one.findDeath().flatMap(CppCalculator.Death::findSurvivor).isPresent();
        return children.benefits(CppChildBenefits.Inputs.builder()
                .birth(basis.birth())
                .disabilities(basis.disabilities(one.getFirstPayment(), death, growth))
                .death(death)
                .deathQualifies(deathQualifies)
                .survivor(survivor)
                .children(one.getChildren())
                .until(one.getScheduleUntil())
                .pensionIndex(pensionIndex)
                .build());
    }

    /**
     * The record's disabilities as s. 55.2(9) leaves them paid ({@link CppDisabilities#decidePaid}), a disability
     * pension's amounts each month's on the record as it stands then: from its first month paid, and from the month
     * after each later division, worked afresh with it in (s. 55.2(9), {@code inPay}'s entry for that month).
     */
    List<CppCalculator.DisabilityBenefit> disabilityBenefits(
            LocalDate birth,
            CppEarningsRecord record,
            YearMonth firstPayment,
            @Nullable YearMonth death,
            YearMonth until,
            Indexes indexes) {
        var growth = indexes.growth();
        var pensionIndex = indexes.pensionIndex();
        var calculator = new DisabilityBenefitCalculator(birth, until, growth, pensionIndex);
        var benefits = new ArrayList<CppCalculator.DisabilityBenefit>();
        for (var d : disabilities.decidePaid(birth, record, firstPayment, death, growth)) {
            var read = tables.used(Year.from(ContributoryPeriod.start(birth, tables)), Year.from(d.deemed()));
            d.findPension().ifPresent(p -> benefits.add(calculator.disabilityPension(record, d, p)));
            d.findPostRetirement()
                    .ifPresent(p -> benefits.add(CppCalculator.PostRetirementDisabilityBenefit.builder()
                            .deemed(d.deemed())
                            .qualification(requireNonNull(d.postRetirementQualification()))
                            .firstPayment(p.first())
                            .lastPayment(p.last())
                            .inPay(CppInPay.byMonth(p.first(), postRetirementDisabilityBenefit(p, until, pensionIndex)))
                            .tables(read)
                            .build()));
            if (d.findPension().isEmpty() && d.findPostRetirement().isEmpty()) {
                var counted =
                        d.pensionQualification() != null ? d.pensionQualification() : d.postRetirementQualification();
                benefits.add(CppCalculator.NoDisabilityBenefit.builder()
                        .deemed(d.deemed())
                        .qualification(counted)
                        .tables(counted == null ? TablesUsed.NONE : read)
                        .build());
            }
        }
        return benefits;
    }

    /**
     * s. 56(1), (3) to (5): 75% of the retirement pension's parts on a contributory period ending with the month
     * deemed disabled, the base's average over the months or 48, the greater (s. 56(4)), none of s. 51.1's or 51.2's
     * values (s. 51(1)(b), (c)), the MPEA of that year; each part to the cent, the sum to the cent; then adjusted each
     * January (s. 45(2)).
     */
    @RequiredArgsConstructor
    private final class DisabilityBenefitCalculator {

        private final LocalDate birth;
        private final YearMonth until;
        private final InflationIndex growth;
        private final InflationIndex pensionIndex;

        private CppCalculator.DisabilityPension disabilityPension(
                CppEarningsRecord record, CppDisabilities.Decision d, CppDisabilities.Payable p) {
            var pension = disabilityPensionOn(asAt(record, p.first()), d, p);
            var changes = record.getDivisions().stream()
                    .flatMap(division -> division.findTookPlace().stream())
                    .map(t -> t.plusMonths(1))
                    .filter(from -> from.isAfter(p.first()) && !from.isAfter(p.last()))
                    .distinct()
                    .sorted()
                    .toList();
            var inPay = pension.inPay();
            for (YearMonth from : changes) {
                inPay = CppInPay.changedFrom(
                        inPay,
                        from,
                        disabilityPensionOn(asAt(record, from), d, p).inPay());
            }
            return pension.toBuilder().inPay(inPay).build();
        }

        private CppCalculator.DisabilityPension disabilityPensionOn(
                CppEarningsRecord record, CppDisabilities.Decision d, CppDisabilities.Payable p) {
            var rules = tables.disability();
            Year commences = Year.from(p.first());
            var parts = fromEarnings(
                    birth,
                    record,
                    d.priced(),
                    PensionTerms.builder()
                            .startAge(tables.standardAge())
                            .monthsAfterStandard(0)
                            .firstPayment(p.first())
                            .contributoryPeriodEnd(d.deemed())
                            .mpeaYear(commences)
                            .floor(AverageMonthlyPensionableEarnings.Floor.DISABILITY)
                            .minimumMonths(tables.disabilityMinimumMonths(Year.from(d.deemed())))
                            .contributionsEnd(d.deemed())
                            .disabilityPension(true)
                            .build(),
                    growth,
                    pensionIndex);
            Money flatRate = disabilityFlatRate(commences, pensionIndex);
            Money monthly = flatRate.plus(parts.base()
                    .plus(parts.firstAdditional())
                    .plus(parts.secondAdditional())
                    .times(rules.getRetirementPensionRate())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            Year last = Year.from(min(p.last(), until));
            return CppCalculator.DisabilityPension.builder()
                    .deemed(d.deemed())
                    .qualification(d.pensionQualification())
                    .firstPayment(p.first())
                    .lastPayment(p.last())
                    .mpea(parts.mpea())
                    .base(parts.base())
                    .firstAdditional(parts.firstAdditional())
                    .secondAdditional(parts.secondAdditional())
                    .flatRate(flatRate)
                    .monthly(monthly)
                    .inPay(CppInPay.byMonth(
                            p.first(),
                            last.isBefore(commences) ? Map.of() : inPay(monthly, commences, last, pensionIndex)))
                    .retirementFrom(d.findRetirementFrom().orElse(null))
                    .tables(parts.tables())
                    .build();
        }
    }

    /** s. 56(2); each later year adjusted as s. 45(2) adjusts a benefit. */
    private Money disabilityFlatRate(Year year, InflationIndex pensionIndex) {
        var rules = tables.disability();
        Year from = rules.getFlatRateYear();
        if (year.isBefore(from)) {
            return rules.getEarlierFlatRateMonthly();
        }
        return getRequired(inPay(rules.getFlatRateMonthly(), from.minusYears(1), year, pensionIndex), year);
    }

    /** s. 59.2; each later year adjusted as s. 45(2) adjusts a benefit, to {@code until}'s. */
    private Map<Year, Money> postRetirementDisabilityBenefit(
            CppDisabilities.Payable p, YearMonth until, InflationIndex pensionIndex) {
        var rules = tables.disability();
        Year from = rules.getPostRetirementBenefitYear();
        Year first = Year.from(p.first());
        Year last = Year.from(min(p.last(), until));
        if (last.isBefore(first)) {
            return Map.of();
        }
        var chained = inPay(rules.getPostRetirementBenefitMonthly(), from.minusYears(1), last, pensionIndex);
        var byYear = new LinkedHashMap<Year, Money>();
        for (Year year = first; !year.isAfter(last); year = year.plusYears(1)) {
            byYear.put(year, getRequired(chained, year));
        }
        return byYear;
    }

    private int monthsAfterStandard(LocalDate birth, YearMonth firstPayment) {
        return (int) YearMonth.from(birth.plusYears(tables.standardAge()))
                .plusMonths(1)
                .until(firstPayment, ChronoUnit.MONTHS);
    }

    /**
     * s. 49(b)(i), 49.1(a), 49.2(a): their 70th birthday's month, since an age is reached at the beginning of the
     * month after it (s. 2(2)).
     */
    private YearMonth beforeReaching70(LocalDate birth) {
        return YearMonth.from(birth.plusYears(tables.latestAge()));
    }

    /**
     * s. 42(1) "family allowance recipient", Regulations s. 77(1)(c): a recipient for a child "prior to [the] child
     * reaching seven years of age", reached at the beginning of the month after the seventh birthday's (s. 2(2)); of
     * each run whose child's birth month is given, the months to that birthday's. One without, as given.
     */
    CppEarningsRecord familyAllowanceRecipient(CppEarningsRecord record) {
        var runs = new ArrayList<CppEarningsRecord.FamilyAllowanceMonths>();
        boolean cut = false;
        for (var run : record.getFamilyAllowanceMonths()) {
            var born = run.findChildBorn().orElse(null);
            YearMonth seventh = born == null ? null : born.plusYears(tables.familyAllowanceChildAge());
            if (seventh == null || !run.getTo().isAfter(seventh)) {
                runs.add(run);
            } else {
                cut = true;
                if (!run.getFrom().isAfter(seventh)) {
                    runs.add(run.withTo(seventh));
                }
            }
        }
        return cut ? record.toBuilder().familyAllowanceMonths(runs).build() : record;
    }

    /**
     * The months whose income from pensionable employment received is contributory salary and wages but for a
     * disability's exclusion (s. 12(1)): from the month after the 18th birthday's ((a); s. 2(2)) to the 70th's ((d)),
     * the month an election to stop is made in ((c), s. 12(1.1)(b)) and the month of death (s. 49(b)(ii)), each where
     * earlier.
     */
    Predicate<YearMonth> contributory(LocalDate birth, @Nullable YearMonth electedToStop, @Nullable YearMonth death) {
        YearMonth from = YearMonth.from(birth.plusYears(tables.calculation().getContributoryPeriodStartAge()))
                .plusMonths(1);
        YearMonth last = beforeReaching70(birth);
        if (electedToStop != null) {
            last = min(last, electedToStop);
        }
        if (death != null) {
            last = min(last, death);
        }
        YearMonth to = last;
        return month -> !month.isBefore(from) && !month.isAfter(to);
    }

    /** s. 49(b), 49.1, 49.2. */
    YearMonth contributoryPeriodEnd(LocalDate birth, YearMonth firstPayment) {
        return min(firstPayment.minusMonths(1), beforeReaching70(birth));
    }

    /** s. 49(c). */
    private List<DisabilityExclusion> exclusions(
            LocalDate birth,
            CppEarningsRecord record,
            YearMonth firstPayment,
            @Nullable YearMonth death,
            InflationIndex growth) {
        return CppDisabilities.exclusions(disabilities.decidePaid(birth, record, firstPayment, death, growth));
    }

    /** s. 49(c), (d). */
    Predicate<YearMonth> excludedFromContributoryPeriod(
            LocalDate birth,
            CppEarningsRecord record,
            YearMonth firstPayment,
            @Nullable YearMonth electedToStop,
            InflationIndex growth) {
        return ContributoryPeriod.of(
                ContributoryPeriod.Inputs.builder()
                        .birth(birth)
                        .record(record)
                        .disabilities(exclusions(birth, record, firstPayment, null, growth))
                        .end(contributoryPeriodEnd(birth, firstPayment))
                        .contributing(beforeReaching70(birth))
                        .electedToStop(electedToStop)
                        .firstPayment(firstPayment)
                        .build(),
                tables,
                deductions,
                growth)::excludes;
    }

    /**
     * The age reached by the month before the first payment: the start age a whole-year start is asked for. Counted in
     * months from the birthday's, as an age is reached (s. 2(2)), so a February 29 birthday falls in February in a
     * common year too.
     */
    private static int startAge(LocalDate birth, YearMonth firstPayment) {
        return (int) (YearMonth.from(birth).until(firstPayment.minusMonths(1), ChronoUnit.MONTHS) / 12);
    }

    /**
     * Service Canada's estimate grows with wages, as the YMPE it follows does, to the year it's first paid (or, already
     * being paid, stays in the estimate's dollars); then the start-age adjustment.
     */
    CppEstimate.FromServiceCanada fromServiceCanada(
            LocalDate birth, CppServiceCanadaEstimate estimate, YearMonth firstPayment, InflationIndex growth) {
        Year indexedFrom = Collections.max(List.of(growth.base(), Year.from(firstPayment)));
        Factor growthFactor = growth.at(indexedFrom);
        WorkingMoney base = serviceCanadaBase(estimate.getAnnualAt65(), growthFactor);
        Factor adjustment = adjustment(monthsAfterStandard(birth, firstPayment), firstPayment);
        return CppEstimate.FromServiceCanada.builder()
                .startAge(startAge(birth, firstPayment))
                .firstPayment(firstPayment)
                .indexedFrom(indexedFrom)
                .base(cents(base))
                .annualAt65(estimate.getAnnualAt65())
                .growthFactor(growthFactor)
                .adjustmentFactor(adjustment)
                .nominal(CppEstimate.Amounts.builder()
                        .monthly(cents(base.times(adjustment)))
                        .build())
                .tables(tables.pensionTables())
                .build();
    }

    /** The planner's reading of Service Canada's estimate: a month's at 65, grown with wages; unrounded. */
    private static WorkingMoney serviceCanadaBase(Money annualAt65, Factor growthFactor) {
        return annualAt65.toWorking().dividedBy(TWELVE).times(growthFactor);
    }

    /**
     * The base a formula works from: an earnings record's as the response has it, its parts being at the cent;
     * Service Canada's estimate's unrounded, rebuilt from the estimate.
     */
    private static WorkingMoney workingBase(CppEstimate pension) {
        return switch (pension) {
            case CppEstimate.FromServiceCanada estimate ->
                serviceCanadaBase(estimate.annualAt65(), estimate.growthFactor());
            case CppEstimate.FromEarnings earnings -> earnings.base().toWorking();
        };
    }

    /**
     * The retirement pension first payable in {@code firstPayment}, on the record as it stands then (the divisions that
     * took place before it). A division that took place after the person reached 65 and before it is in the record,
     * but the increase it brings takes the factor of the months from the division to the start alone (s. 46(6)): each
     * such division in the order they took place, its increase the basic amount with it less without it, the start's
     * factor on the rest; the pension's factor the sum over its basic amount.
     */
    CppEstimate.FromEarnings fromEarnings(
            LocalDate birth,
            CppEarningsRecord record,
            YearMonth firstPayment,
            @Nullable YearMonth electedToStop,
            InflationIndex growth,
            InflationIndex pensionIndex) {
        var atStart = asAt(record, firstPayment);
        YearMonth reaches65 =
                YearMonth.from(birth.plusYears(tables.standardAge())).plusMonths(1);
        var after65 = atStart.getDivisions().stream()
                .filter(d ->
                        d.findTookPlace().filter(t -> !t.isBefore(reaches65)).isPresent())
                .sorted(Comparator.comparing(
                        d -> requireNonNull(d.findTookPlace().orElse(null))))
                .toList();
        var before = retirement(birth, without(atStart, after65), firstPayment, electedToStop, growth, pensionIndex);
        if (after65.isEmpty()) {
            return before;
        }
        Factor start = before.adjustmentFactor();
        WorkingMoney paid = basicAmount(before).toWorking().times(start);
        for (int i = 0; i < after65.size(); i++) {
            var division = after65.get(i);
            var with = retirement(
                    birth,
                    without(atStart, after65.subList(i + 1, after65.size())),
                    firstPayment,
                    electedToStop,
                    growth,
                    pensionIndex);
            Money increase = basicAmount(with).minus(basicAmount(before));
            YearMonth tookPlace = division.findTookPlace().orElseThrow();
            Factor factor = increase.isPositive()
                    ? adjustment((int) tookPlace.until(firstPayment, ChronoUnit.MONTHS), firstPayment)
                    : start;
            paid = paid.plus(increase.toWorking().times(factor));
            before = with;
        }
        Money basic = basicAmount(before);
        return before.toBuilder()
                .adjustmentFactor(basic.isPositive() ? Factor.of(paid.ratioTo(basic)) : start)
                .nominal(CppEstimate.Amounts.builder()
                        .monthly(paid.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .build())
                .build();
    }

    /**
     * The retirement pension as a division after its start changes it (s. 46(4), 55.2(9)): for each, one at a time in
     * the order they took place (each division under s. 55 or 55.1 its own, those of one month in the request's order),
     * the monthly amount from the month after, in the dollars of the year the pension's amounts are in. The factor
     * after an increase is (F1 × P1 + F2 × E) ÷ P2: F1 the start's, F2 the lesser of 1 and that of a pension first
     * payable in the month after the division, P1 and P2 the basic amounts immediately before and following it, E the
     * increase. A division that brings none isn't s. 46(4)'s, so the factor applicable before it stays ("the adjustment
     * factor applicable after the increase", where an earlier one brought one; else the start's) on the whole. Each
     * division's F1 is the start's, as the words have it, so a second division after the start reworks the first's
     * increase at the start's factor. Divisions of one month give one change from it, as the last of them leaves it.
     */
    List<Reworked> reworked(
            LocalDate birth,
            CppEarningsRecord record,
            CppEstimate.FromEarnings pension,
            @Nullable YearMonth electedToStop,
            InflationIndex growth,
            InflationIndex pensionIndex) {
        YearMonth start = pension.firstPayment();
        var after = record.getDivisions().stream()
                .filter(d -> d.findTookPlace().filter(t -> !t.isBefore(start)).isPresent())
                .sorted(Comparator.comparing(
                        d -> requireNonNull(d.findTookPlace().orElse(null))))
                .toList();
        var changes = new ArrayList<Reworked>();
        Factor startFactor = pension.adjustmentFactor();
        Factor applicable = startFactor;
        Money before = basicAmount(pension);
        for (int i = 0; i < after.size(); i++) {
            YearMonth from = after.get(i).findTookPlace().orElseThrow().plusMonths(1);
            // The record with this division and those before it: one taking place later in its month isn't yet.
            var asIt = without(asAt(record, from), after.subList(i + 1, after.size()));
            var reworked = retirement(birth, asIt, start, electedToStop, growth, pensionIndex);
            Money with = basicAmount(reworked);
            Money increase = with.minus(before);
            WorkingMoney monthly = increase.isPositive()
                    ? before.toWorking()
                            .times(startFactor)
                            .plus(increase.toWorking()
                                    .times(lesserOfOne(adjustment(monthsAfterStandard(birth, from), from))))
                    : with.toWorking().times(applicable);
            Factor factor = with.isPositive() ? Factor.of(monthly.ratioTo(with)) : applicable;
            applicable = factor;
            if (!changes.isEmpty() && changes.getLast().from().equals(from)) {
                changes.removeLast();
            }
            changes.add(Reworked.builder()
                    .from(from)
                    .pension(reworked.toBuilder()
                            .adjustmentFactor(factor)
                            .nominal(CppEstimate.Amounts.builder()
                                    .monthly(monthly.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                                    .build())
                            .build())
                    .build());
            before = with;
        }
        return changes;
    }

    /**
     * A change to the retirement pension in pay: from {@code from}, the pension as reworked, its parts those with the
     * division and its factor s. 46(4)'s, in the dollars of the year its amounts are in.
     */
    @Builder
    record Reworked(YearMonth from, CppEstimate.FromEarnings pension) {

        Money monthly() {
            return pension.nominal().monthly();
        }

        CppCalculator.ReworkedRetirementPension asGiven() {
            return CppCalculator.ReworkedRetirementPension.builder()
                    .from(from)
                    .base(pension.base())
                    .firstAdditional(pension.firstAdditional())
                    .secondAdditional(pension.secondAdditional())
                    .adjustmentFactor(pension.adjustmentFactor())
                    .build();
        }
    }

    /**
     * The record as it stands for a month: the divisions that took place before it (s. 55.2(9), Regulations s.
     * 54.2(2)), one given no month among them (taken as before 65 and the first payment).
     */
    static CppEarningsRecord asAt(CppEarningsRecord record, YearMonth month) {
        var divisions = record.getDivisions().stream()
                .filter(d -> d.findTookPlace().map(t -> t.isBefore(month)).orElse(true))
                .toList();
        return divisions.size() == record.getDivisions().size()
                ? record
                : record.toBuilder().divisions(divisions).build();
    }

    private static CppEarningsRecord without(CppEarningsRecord record, List<CppEarningsRecord.EarningsDivision> left) {
        if (left.isEmpty()) {
            return record;
        }
        // By identity: two divisions alike are two divisions.
        Set<CppEarningsRecord.EarningsDivision> out = Collections.newSetFromMap(new IdentityHashMap<>());
        out.addAll(left);
        return record.toBuilder()
                .divisions(record.getDivisions().stream()
                        .filter(d -> !out.contains(d))
                        .toList())
                .build();
    }

    private static Money basicAmount(CppEstimate pension) {
        return pension.base().plus(pension.firstAdditional()).plus(pension.secondAdditional());
    }

    private static Factor lesserOfOne(Factor factor) {
        return factor.compareTo(Factor.ONE) < 0 ? factor : Factor.ONE;
    }

    /**
     * Retirement pension before start-age division adjustments, applying s. 46(2)'s disability-weighted base protection
     * for a former disability pension recipient when a division reduces the retirement pension otherwise payable.
     */
    private CppEstimate.FromEarnings retirement(
            LocalDate birth,
            CppEarningsRecord record,
            YearMonth firstPayment,
            @Nullable YearMonth electedToStop,
            InflationIndex growth,
            InflationIndex pensionIndex) {
        var exclusions = exclusions(birth, record, firstPayment, null, growth);
        var terms = PensionTerms.builder()
                .startAge(startAge(birth, firstPayment))
                .monthsAfterStandard(monthsAfterStandard(birth, firstPayment))
                .firstPayment(firstPayment)
                .contributoryPeriodEnd(min(firstPayment.minusMonths(1), beforeReaching70(birth)))
                .mpeaYear(Year.from(firstPayment))
                .floor(AverageMonthlyPensionableEarnings.Floor.BASIC_NUMBER)
                .contributionsEnd(beforeReaching70(birth))
                .electedToStop(electedToStop)
                .build();
        var divided = calculateFromEarnings(birth, record, exclusions, terms, growth, pensionIndex);
        var pension = divided.pension();
        if (record.getDivisions().isEmpty() || divided.disabledMonths() == 0) {
            return pension;
        }
        var undivided =
                fromEarnings(birth, without(record, record.getDivisions()), exclusions, terms, growth, pensionIndex);
        if (!basicAmount(pension).isLessThan(basicAmount(undivided))) {
            return pension;
        }
        Money base = undivided
                .base()
                .times(divided.disabledMonths())
                .plus(pension.base().times(divided.contributoryMonths()))
                .dividedBy((long) divided.disabledMonths() + divided.contributoryMonths())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return pension.toBuilder()
                .base(base)
                .nominal(CppEstimate.Amounts.builder()
                        .monthly(adjusted(
                                base,
                                pension.firstAdditional(),
                                pension.secondAdditional(),
                                pension.adjustmentFactor()))
                        .build())
                .build();
    }

    /**
     * s. 57(2)(c)(i), 58(3.3)(b), (3.6)(b): the contributory period to the death (s. 49(b)) and the MPEA of its year,
     * unadjusted.
     */
    CppEstimate contributorsPensionNonePayable(
            LocalDate birth,
            CppEarningsRecord record,
            YearMonth death,
            YearMonth firstPayment,
            @Nullable YearMonth electedToStop,
            Indexes indexes) {
        YearMonth end = min(death, beforeReaching70(birth));
        return fromEarnings(
                birth,
                record,
                exclusions(birth, record, firstPayment, death, indexes.growth()),
                PensionTerms.builder()
                        .startAge(tables.standardAge())
                        .monthsAfterStandard(0)
                        .firstPayment(death.plusMonths(1))
                        .contributoryPeriodEnd(end)
                        .mpeaYear(Year.from(death))
                        .floor(AverageMonthlyPensionableEarnings.Floor.SURVIVOR)
                        .contributionsEnd(end)
                        .electedToStop(electedToStop)
                        .death(death)
                        .build(),
                indexes.growth(),
                indexes.pensionIndex());
    }

    /**
     * s. 57(2)(c)(ii), (3)(a), 58(3.2)(b), (3.5)(b): its own contributory period and MPEA, the base's average over the
     * months or 36, the greater (s. 57(3)), unadjusted.
     */
    CppEstimate contributorsPensionPayable(
            LocalDate birth,
            CppEarningsRecord record,
            YearMonth firstPayment,
            @Nullable YearMonth electedToStop,
            InflationIndex growth,
            InflationIndex pensionIndex) {
        return fromEarnings(
                birth,
                record,
                exclusions(birth, record, firstPayment, null, growth),
                PensionTerms.builder()
                        .startAge(startAge(birth, firstPayment))
                        .monthsAfterStandard(0)
                        .firstPayment(firstPayment)
                        .contributoryPeriodEnd(min(firstPayment.minusMonths(1), beforeReaching70(birth)))
                        .mpeaYear(Year.from(firstPayment))
                        .floor(AverageMonthlyPensionableEarnings.Floor.SURVIVOR)
                        .contributionsEnd(beforeReaching70(birth))
                        .electedToStop(electedToStop)
                        .build(),
                growth,
                pensionIndex);
    }

    /**
     * @param monthsAfterStandard the months the start-age adjustment counts (0: none)
     * @param floor               the months the base's average is over at least (s. 48(1), 56(4), 57(3)): the basic
     *                            number, a survivor's 36, or a disability pension's minimumMonths
     * @param contributionsEnd    the last month second additional contributions are made for (s. 8(1.2), 17, 17.1)
     * @param disabilityPension   s. 51(1)(b), (c): no s. 51.1 or 51.2 value for a month excluded by reason of
     *     disability
     */
    @Builder(toBuilder = true)
    private record PensionTerms(
            int startAge,
            int monthsAfterStandard,
            YearMonth firstPayment,
            YearMonth contributoryPeriodEnd,
            Year mpeaYear,
            AverageMonthlyPensionableEarnings.Floor floor,
            int minimumMonths,
            YearMonth contributionsEnd,
            boolean disabilityPension,
            @Nullable YearMonth electedToStop,
            @Nullable YearMonth death) {

        PensionTerms {
            requireNonNull(firstPayment);
            requireNonNull(contributoryPeriodEnd);
            requireNonNull(mpeaYear);
            requireNonNull(floor);
            requireNonNull(contributionsEnd);
        }
    }

    @Builder(toBuilder = true)
    private record Calculated(CppEstimate.FromEarnings pension, int disabledMonths, int contributoryMonths) {

        Calculated {
            requireNonNull(pension);
        }
    }

    private CppEstimate.FromEarnings fromEarnings(
            LocalDate birth,
            CppEarningsRecord record,
            List<DisabilityExclusion> exclusions,
            PensionTerms terms,
            InflationIndex growth,
            InflationIndex pensionIndex) {
        return calculateFromEarnings(birth, record, exclusions, terms, growth, pensionIndex)
                .pension();
    }

    private Calculated calculateFromEarnings(
            LocalDate birth,
            CppEarningsRecord record,
            List<DisabilityExclusion> exclusions,
            PensionTerms terms,
            InflationIndex growth,
            InflationIndex pensionIndex) {
        YearMonth retirementStart = terms.disabilityPension() || terms.death() != null ? null : terms.firstPayment();
        var period = ContributoryPeriod.of(
                ContributoryPeriod.Inputs.builder()
                        .birth(birth)
                        .record(record)
                        .disabilities(exclusions)
                        .end(terms.contributoryPeriodEnd())
                        .contributing(terms.contributionsEnd())
                        .electedToStop(terms.electedToStop())
                        .death(terms.death())
                        .firstPayment(retirementStart)
                        .build(),
                tables,
                deductions,
                growth);
        var average = AverageMonthlyPensionableEarnings.of(
                period,
                terms.floor(),
                terms.minimumMonths(),
                tables.generalDropoutRate(terms.firstPayment()),
                tables.calculation());
        Ratio mpea = exactMpea(terms.mpeaYear(), birth, growth);
        Ratio b = earningsMultiplier(birth, exclusions, terms, mpea, growth, pensionIndex);
        Money base = basePension(b, average.average());
        Money firstAdditional = firstAdditionalPension(
                b, AdditionalMonthlyPensionableEarnings.first(period, tables, growth, terms.disabilityPension()));
        Money secondAdditional = secondAdditionalPension(
                b, AdditionalMonthlyPensionableEarnings.second(period, tables, growth, terms.disabilityPension()));
        Factor adjustment = adjustment(terms.monthsAfterStandard(), terms.firstPayment());
        var pension = CppEstimate.FromEarnings.builder()
                .startAge(terms.startAge())
                .firstPayment(terms.firstPayment())
                .indexedFrom(terms.mpeaYear())
                .mpea(Money.ofDollars(mpea))
                .base(base)
                .firstAdditional(firstAdditional)
                .secondAdditional(secondAdditional)
                .adjustmentFactor(adjustment)
                .nominal(CppEstimate.Amounts.builder()
                        .monthly(adjusted(base, firstAdditional, secondAdditional, adjustment))
                        .build())
                .years(years(period, average))
                .tables(tablesRead(period, terms.mpeaYear(), birth))
                .build();
        return Calculated.builder()
                .pension(pension)
                .disabledMonths(period.disabledMonths())
                .contributoryMonths(period.contributoryMonths())
                .build();
    }

    /**
     * s. 51(1), B: the MPEA of the year the benefit becomes payable ((b)); for a contributor born after 1932 whose
     * retirement pension doesn't commence before 1998, once a month after the 60th birthday is excluded by reason of
     * disability, the MPEA for the year a benefit first became payable by that disability × the Pension Index's ratio
     * from that year to this benefit's ((a)), the first such disability pension's.
     */
    private Ratio earningsMultiplier(
            LocalDate birth,
            List<DisabilityExclusion> exclusions,
            PensionTerms terms,
            Ratio mpea,
            InflationIndex growth,
            InflationIndex pensionIndex) {
        var rules = tables.disability();
        if (!birth.isAfter(rules.getDisabledAfterBornAfter())
                || Year.from(terms.firstPayment()).isBefore(rules.getDisabledAfterPensionFrom())) {
            return mpea;
        }
        YearMonth after =
                YearMonth.from(birth.plusYears(rules.getDisabledAfterAge())).plusMonths(1);
        return exclusions.stream()
                .filter(e -> !e.lastPayable().isBefore(max(after, e.from().plusMonths(1)))
                        && !after.isAfter(terms.contributoryPeriodEnd()))
                .map(DisabilityExclusion::firstPayable)
                .min(YearMonth::compareTo)
                .map(first -> exactMpea(Year.from(first), birth, growth)
                        .times(Ratio.of(pensionIndex.highestBetween(Year.from(first), terms.mpeaYear()))))
                .orElse(mpea);
    }

    /**
     * s. 46(1)(a): 25% of the average monthly pensionable earnings (s. 48), a share of the MPEA; to the cent, half up,
     * as each part is: ESDC's published maximums (published/cpp-estimate) all match only so.
     */
    private Money basePension(Ratio mpea, Ratio average) {
        return Money.ofDollars(mpea.times(Ratio.of(tables.calculation().getBaseReplacementRate()))
                .times(average)
                .dividedBy(12));
    }

    /** s. 46(1)(b), 48.1. */
    private Money firstAdditionalPension(Ratio mpea, Ratio average) {
        return Money.ofDollars(mpea.times(Ratio.of(tables.calculation().getFirstAdditionalReplacementRate()))
                .times(average)
                .dividedBy(12));
    }

    /** s. 46(1)(c), 48.2. */
    private Money secondAdditionalPension(Ratio mpea, Ratio average) {
        return Money.ofDollars(mpea.times(Ratio.of(tables.calculation().getSecondAdditionalReplacementRate()))
                .times(average)
                .dividedBy(12));
    }

    private static Money adjusted(Money base, Money firstAdditional, Money secondAdditional, Factor adjustment) {
        return cents(
                base.plus(firstAdditional).plus(secondAdditional).toWorking().times(adjustment));
    }

    /**
     * The pension's monthly amount before it's paid at the cent: its base (unrounded for Service Canada's estimate)
     * and parts × the start-age adjustment, which a real amount is worked from.
     */
    static WorkingMoney workingNominal(CppEstimate pension) {
        return workingBase(pension)
                .plus(pension.firstAdditional().plus(pension.secondAdditional()).toWorking())
                .times(pension.adjustmentFactor());
    }

    private static List<CppYear> years(ContributoryPeriod period, AverageMonthlyPensionableEarnings average) {
        return period.segments().stream()
                .map(s -> CppYear.builder()
                        .year(s.year())
                        .months(s.months())
                        .earnings(s.earnings())
                        .ympe(s.ympe())
                        .ympeShare(Rate.of(s.ratio()))
                        .countedMonths(average.counted().getOrDefault(s, 0))
                        .excluded(average.reasons().get(s))
                        .build())
                .toList();
    }

    private TablesUsed tablesRead(ContributoryPeriod period, Year mpeaYear, LocalDate birth) {
        Year mpeaFrom = mpeaYear.minusYears(tables.mpeaYears(mpeaYear, birth) - 1L);
        Year periodFrom = Year.from(period.start());
        return tables.used(mpeaFrom.isBefore(periodFrom) ? mpeaFrom : periodFrom, mpeaYear);
    }

    /**
     * The minimum qualifying period for the death benefit, the survivor's pension and the orphan's benefit (s.
     * 44(1)(c), (d), (f), 44(3)), over the contributory period to the death or the pension's start.
     */
    CountedQualification minimumQualifyingPeriod(
            LocalDate birth,
            CppEarningsRecord record,
            YearMonth death,
            YearMonth firstPayment,
            @Nullable YearMonth electedToStop,
            InflationIndex growth) {
        YearMonth end = min(min(death, beforeReaching70(birth)), firstPayment.minusMonths(1));
        var period = ContributoryPeriod.of(
                ContributoryPeriod.Inputs.builder()
                        .birth(birth)
                        .record(record)
                        .disabilities(exclusions(birth, record, firstPayment, death, growth))
                        .end(end)
                        .contributing(end)
                        .electedToStop(electedToStop)
                        .death(death)
                        .firstPayment(firstPayment.isAfter(death) ? null : firstPayment)
                        .build(),
                tables,
                deductions,
                growth);
        var tally = qualifyingYears(birth, period);
        return CountedQualification.builder()
                .contributedYears(tally.contributed())
                .countedYears(tally.counted())
                .qualifies(meetsMinimumQualifyingPeriod(tally))
                .tables(tables.used(Year.from(period.start()), Year.from(end)))
                .build();
    }

    @Builder(toBuilder = true)
    private record QualifyingYears(int contributed, int counted) {}

    /** s. 44(3)(a): a year counts while any month of it is left in the period. */
    private QualifyingYears qualifyingYears(LocalDate birth, ContributoryPeriod period) {
        // The year of the 65th birthday: s. 2(2)'s deeming excepts s. 44(3)(a).
        Year lastFullyCounted = Year.from(birth.plusYears(
                tables.calculation().getSurvivorQualifyingPeriod().getAfterAge()));
        var counted = new TreeSet<Year>();
        var contributed = new TreeSet<Year>();
        for (var segment : period.segments()) {
            // s. 8, 19: base contributions on earnings above the basic exemption prorated by the year's months in the
            // period not excluded; at or under it the base unadjusted earnings are nil too (s. 53(1)).
            boolean contributes = !segment.atOrUnderExemption();
            boolean outOfContributoryPeriod = segment.disability() // s. 49(c)
                    || (!contributes && segment.childRearing()); // s. 49(d)
            boolean excludedAfter65 = !contributes && segment.year().isAfter(lastFullyCounted); // s. 44(3)(a)
            if (!outOfContributoryPeriod && !excludedAfter65) {
                counted.add(segment.year());
                if (contributes) {
                    contributed.add(segment.year());
                }
            }
        }
        return QualifyingYears.builder()
                .contributed(contributed.size())
                .counted(counted.size())
                .build();
    }

    private boolean meetsMinimumQualifyingPeriod(QualifyingYears years) {
        var period = tables.calculation().getSurvivorQualifyingPeriod();
        return years.contributed() >= period.getEnoughYears()
                || (years.contributed() >= period.getMinimumYears()
                        && years.contributed() * period.getShareOfYearsDivisor() >= years.counted());
    }

    /** s. 57; before 2019 s. 57(1)(a)'s, after 2018 s. 57(1)(b)'s fixed sum or s. 57(1.2)'s larger one. */
    Money deathBenefit(
            CppEstimate contributorsPension,
            YearMonth died,
            YearMonth first,
            boolean receivedDisabilityPension,
            boolean survivorPensionPayable,
            Indexes indexes) {
        var rules = tables.deathBenefit();
        Year year = Year.from(died);
        if (year.isBefore(rules.getAmountFrom())) {
            return earningsRelatedDeathBenefit(contributorsPension, year, indexes.pensionIndex(), indexes.growth());
        }
        return additionalDeathBenefitPayable(died, first, receivedDisabilityPension, survivorPensionPayable)
                ? rules.getAdditionalAmount()
                : rules.getAmount();
    }

    /**
     * s. 57(1.2): (a) a death after 2024, (c) of a contributor who received no retirement pension (first paid for a
     * later month) nor disability pension (the caller's: none paid for a month to the death's), (d) with no survivor's
     * pension payable (no survivor, or s. 63(7) pays none); (b), the minimum qualifying period, the caller has checked.
     */
    private boolean additionalDeathBenefitPayable(
            YearMonth died, YearMonth first, boolean receivedDisabilityPension, boolean survivorPensionPayable) {
        boolean diedAfter2024 = !Year.from(died).isBefore(tables.deathBenefit().getAdditionalFrom());
        boolean receivedRetirementPension = !first.isAfter(died);
        return diedAfter2024 && !receivedRetirementPension && !receivedDisabilityPension && !survivorPensionPayable;
    }

    TablesUsed deathBenefitTablesUsed(YearMonth died) {
        Year year = Year.from(died);
        return year.isBefore(tables.deathBenefit().getAmountFrom()) ? tables.used(year, year) : tables.pensionTables();
    }

    /** s. 57(1)(a), (1.1), (2)(c). */
    private Money earningsRelatedDeathBenefit(
            CppEstimate contributorsPension, Year year, InflationIndex prices, InflationIndex wages) {
        var rules = tables.deathBenefit();
        // s. 57(2)(c)(ii)'s product, unrounded: the Act rounds it nowhere.
        WorkingMoney monthly =
                workingBase(contributorsPension).times(prices.highestBetween(contributorsPension.indexedFrom(), year));
        Money lesser = cents(monthly.times(rules.getPensionMonths())
                .min(tables.ympe(year, wages).toWorking().times(rules.getYmpeRate())));
        return year.isBefore(rules.getCappedFrom()) ? lesser : lesser.min(rules.getCap());
    }

    /**
     * The survivor's pension each month from the one after the death (s. 58(1)) to {@code until}, a month paying as the
     * one before unless its year, the rate or the survivor's own pension in pay changed.
     */
    SurvivorSchedule survivorPension(
            CppEstimate contributorsPension,
            CppCalculator.Survivor survivor,
            YearMonth death,
            YearMonth until,
            InflationIndex prices,
            InflationIndex wages) {
        var ceiling = ownBaseCeilings(survivor, death, wages);
        // An age is reached at the beginning of the month after the birthday's (s. 2(2)).
        YearMonth older = YearMonth.from(
                        survivor.getBirthDate().plusYears(tables.survivor().getOlderAge()))
                .plusMonths(1);
        var benefits = postRetirementDisabilityBenefits(survivor, until, prices);
        // s. 46(5): the survivor's pension's full amount, s. 58(1)'s, as though no retirement pension were payable.
        var withoutOwn = survivor.withRetirementPension(null);
        var payments = new ArrayList<CppCalculator.SurvivorPayment>();
        SurvivorMonth last = null;
        Money paid = Money.ZERO;
        Money full = Money.ZERO;
        for (YearMonth month = death.plusMonths(1); !month.isAfter(until); month = month.plusMonths(1)) {
            var key = survivorMonth(survivor, death, month, older);
            if (last != null
                    && key.withYear(last.year()).equals(last)
                    && !key.year().equals(last.year())) {
                paid = adjustedAnnually(paid, contributorsPension.indexedFrom(), last.year(), key.year(), prices);
                full = adjustedAnnually(full, contributorsPension.indexedFrom(), last.year(), key.year(), prices);
                last = key;
            } else if (!key.equals(last)) {
                paid = survivorPensionMonth(contributorsPension, survivor, key, ceiling, prices);
                full = key.ownInPay()
                        ? survivorPensionMonth(
                                contributorsPension,
                                withoutOwn,
                                survivorMonth(withoutOwn, death, month, older),
                                ceiling,
                                prices)
                        : paid;
                last = key;
            }
            Money amount = paid.plus(postRetirementDisabilityExcess(survivor, key, month, benefits, prices));
            payments.add(CppCalculator.SurvivorPayment.builder()
                    .month(month)
                    .paid(amount)
                    .reduction(
                            key.ownInPay() && key.payable() ? full.minus(amount).max(Money.ZERO) : Money.ZERO)
                    .build());
        }
        TablesUsed read = TablesUsed.NONE;
        if (!survivor.getDisabilityPensions().isEmpty()) {
            var combiner = new SurvivorDisabilityCombiner(contributorsPension, survivor, death, older, prices, wages);
            for (var own : survivor.getDisabilityPensions()) {
                read = read.plus(combiner.combine(own, payments));
            }
        }
        withOwnPension(survivor, payments, prices);
        return SurvivorSchedule.builder().payments(payments).tables(read).build();
    }

    /**
     * The survivor's own retirement pension each month it's payable: its basic amount B × its adjustment factor F, each
     * as the pension stands in the month (a division after its start reworks both from the month after, s. 46(4)), to
     * the cent, adjusted each January from the year its amounts are in (s. 45(2)); a year before that one takes it back
     * by the index. s. 46(5): in a month the survivor's pension is reduced by R and F is below 1, F applies only to B
     * less R brought to that year's dollars (R', at most B): (B − R') × F + R'. The ratio isn't s. 45(2)'s, so
     * unrounded; the Act's is from the year the pension commenced, which the amounts' year stands in for.
     */
    private void withOwnPension(
            CppCalculator.Survivor survivor, List<CppCalculator.SurvivorPayment> payments, InflationIndex prices) {
        var own = survivor.findRetirementPension().orElse(null);
        if (own == null || payments.isEmpty()) {
            return;
        }
        Year from = own.getIndexedFrom();
        CppCalculator.RetirementPension lastStanding = null;
        Money lastReduction = null;
        Year lastYear = null;
        Money amount = Money.ZERO;
        for (int i = 0; i < payments.size(); i++) {
            var p = payments.get(i);
            if (p.month().isBefore(own.getFirstPayment())) {
                continue;
            }
            Year year = Year.from(p.month());
            var standing = own.asAt(p.month());
            if (!Objects.equals(lastStanding, standing)
                    || !p.reduction().equals(lastReduction)
                    || !year.equals(lastYear)) {
                Factor factor = ownAdjustment(survivor, standing);
                WorkingMoney basic = standing.basicMonthly().toWorking();
                WorkingMoney relieved =
                        factor.compareTo(Factor.ONE) < 0 && p.reduction().isPositive()
                                ? p.reduction()
                                        .toWorking()
                                        .times(
                                                year.isBefore(from)
                                                        ? prices.between(year, from)
                                                        : Factor.ONE.dividedBy(prices.highestBetween(from, year)))
                                        .min(basic)
                                : WorkingMoney.ZERO;
                Money monthly = cents(basic.minus(relieved).times(factor).plus(relieved));
                amount = year.isBefore(from)
                        ? cents(monthly.toWorking().times(prices.between(from, year)))
                        : cents(adjustedFrom(monthly.toWorking(), from, year, prices));
                lastStanding = standing;
                lastReduction = p.reduction();
                lastYear = year;
            }
            payments.set(i, p.toBuilder().retirementPension(amount).build());
        }
    }

    /**
     * The survivor's own pension's factor: as given (a rework's, s. 46(4)'s), else s. 46(3), (3.1)'s for its first
     * payment.
     */
    private Factor ownAdjustment(CppCalculator.Survivor survivor, CppCalculator.RetirementPension own) {
        return own.findAdjustmentFactor()
                .orElseGet(() -> adjustment(
                        monthsAfterStandard(survivor.getBirthDate(), own.getFirstPayment()), own.getFirstPayment()));
    }

    @Builder(toBuilder = true)
    record SurvivorSchedule(List<CppCalculator.SurvivorPayment> payments, TablesUsed tables) {

        SurvivorSchedule {
            payments = List.copyOf(payments);
            requireNonNull(tables);
        }
    }

    /**
     * s. 58(6) to (7), (6.1), (6.2): the survivor's own disability pension combined with the survivor's pension in the
     * months both are payable (from the later of the years each commenced); (7) pays the disability pension in full
     * and brings the survivor's pension to the aggregate instead. Later years adjust that year's as a benefit (s.
     * 45(2)); a month the survivor's pension pays nothing pays the disability pension in full.
     */
    @RequiredArgsConstructor
    private final class SurvivorDisabilityCombiner {

        private final CppEstimate contributorsPension;
        private final CppCalculator.Survivor survivor;
        private final YearMonth death;
        private final YearMonth older;
        private final InflationIndex prices;
        private final InflationIndex wages;

        private TablesUsed combine(
                CppCalculator.OwnDisabilityPension own, List<CppCalculator.SurvivorPayment> payments) {
            var rules = tables.survivor();
            Rate share = tables.disability().getRetirementPensionRate();
            if (payments.isEmpty()) {
                return TablesUsed.NONE;
            }
            Year commenced = Year.from(own.getFirstPayment());
            Year last = Year.from(min(own.getLastPayment(), payments.getLast().month()));
            if (last.isBefore(commenced)) {
                return TablesUsed.NONE;
            }
            Money fullMonthly = own.getFlatRate()
                    .plus(own.getBase()
                            .plus(own.getFirstAdditional())
                            .plus(own.getSecondAdditional())
                            .times(share)
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            var full = inPay(fullMonthly, commenced, last, prices);
            var both = payments.stream()
                    .filter(p -> !p.month().isBefore(own.getFirstPayment())
                            && !p.month().isAfter(own.getLastPayment())
                            && p.paid().isPositive())
                    .findFirst();
            TablesUsed read = TablesUsed.NONE;
            Map<Year, Money> combined = Map.of();
            boolean inFull = false;
            if (both.isPresent()) {
                YearMonth first = both.get().month();
                Year from = Year.from(first);
                var key = survivorMonth(survivor, death, first, older);
                Parts portion = contributorsPortion(contributorsPension, from, prices)
                        .times(rules.getUnderAge65Rate())
                        .times(reducedForAge(key.monthsUnder45()))
                        .roundedToCent();
                Money flat = flatRate(from, prices).max(adjusted(own.getFlatRate(), commenced, from, prices));
                Money base = adjusted(
                        own.getBase().times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                        commenced,
                        from,
                        prices);
                Money firstAdditional = adjusted(
                        own.getFirstAdditional().times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                        commenced,
                        from,
                        prices);
                Money secondAdditional = adjusted(
                        own.getSecondAdditional().times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                        commenced,
                        from,
                        prices);
                Money fullThen = getRequired(full, from);
                WorkingMoney aggregate;
                Rate baseRate = tables.calculation().getBaseReplacementRate();
                if (!Year.from(death).isBefore(rules.getDisabilityCombinedFrom())
                        || !Year.from(own.getDeemed()).isBefore(rules.getDisabilityCombinedFrom())) {
                    WorkingMoney ceiling = mpea(from, survivor.getBirthDate(), wages)
                            .times(baseRate)
                            .times(rules.getDisabilityCeilingShareRate())
                            .dividedBy(TWELVE);
                    aggregate = flat.toWorking()
                            .plus(greaterAndShare(portion.base(), base.toWorking())
                                    .min(ceiling))
                            .plus(greaterAndShare(portion.first(), firstAdditional.toWorking()))
                            .plus(greaterAndShare(portion.second(), secondAdditional.toWorking()))
                            .max(fullThen.toWorking());
                    inFull = survivor.fullDisabilityPension();
                    read = tables.used(from.minusYears(tables.mpeaYears(from, survivor.getBirthDate()) - 1L), from);
                } else {
                    WorkingMoney ceiling = averageYmpe(from, rules.getEarlyCeilingYmpeYears(), wages)
                            .times(baseRate)
                            .dividedBy(TWELVE);
                    Money earnings = adjusted(
                            own.getBase()
                                    .plus(own.getFirstAdditional())
                                    .plus(own.getSecondAdditional())
                                    .times(share)
                                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                            commenced,
                            from,
                            prices);
                    aggregate = flat.toWorking()
                            .plus(portion.total().plus(earnings.toWorking()).min(ceiling));
                    read = tables.used(from.minusYears(rules.getEarlyCeilingYmpeYears() - 1L), from);
                }
                Money amount = cents(aggregate
                        .minus((inFull ? fullThen : both.get().paid()).toWorking())
                        .atLeastZero());
                combined = last.isBefore(from) ? Map.of() : inPay(amount, from, last, prices);
            }
            for (int i = 0; i < payments.size(); i++) {
                var p = payments.get(i);
                if (p.month().isBefore(own.getFirstPayment()) || p.month().isAfter(own.getLastPayment())) {
                    continue;
                }
                Year year = Year.from(p.month());
                var paid = p.toBuilder().disabilityPension(getRequired(full, year));
                if (both.isPresent()
                        && !p.month().isBefore(both.get().month())
                        && p.paid().isPositive()) {
                    if (inFull) {
                        paid.paid(getRequired(combined, year));
                    } else {
                        paid.disabilityPension(getRequired(combined, year));
                    }
                }
                payments.set(i, paid.build());
            }
            return read;
        }
    }

    private static Money adjusted(Money monthly, Year from, Year to, InflationIndex prices) {
        return getRequired(inPay(monthly, from, to, prices), to);
    }

    /** s. 58(6)(a)(ii)(A), (b), (c). */
    private WorkingMoney greaterAndShare(WorkingMoney survivors, WorkingMoney disability) {
        return survivors
                .max(disability)
                .plus(survivors.min(disability).times(tables.survivor().getDisabilityLesserShareRate()));
    }

    /**
     * s. 58(3) raises the portions by the Pension Index's ratio only for the months commencing with an event of (a) to
     * (e), so a year without one adjusts the amount in pay as s. 45(2) does every benefit: the ratio to three
     * decimals, the amount to the cent (Regulations s. 62); the Pension Index never falls (s. 43(2)).
     */
    private static Money adjustedAnnually(Money paid, Year indexedFrom, Year from, Year to, InflationIndex prices) {
        Factor ratio = prices.highestBetween(indexedFrom, to).dividedBy(prices.highestBetween(indexedFrom, from));
        return paid.times(ratio.roundedTo(12).roundedTo(3)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * @param own          the survivor's own retirement pension as it stands in the month (s. 46(4)'s rework in it);
     *     empty: none in pay
     * @param payable      before 2019, whether s. 44(1)(d)(i) pays this survivor (always after 2018, (ii))
     * @param monthsUnder45 s. 58(1)(a)(ii)'s months, each a 120th off the earnings-related part (0 after 2018)
     */
    @With
    @Builder(toBuilder = true)
    private record SurvivorMonth(
            Year year,
            boolean atOlderRate,
            CppCalculator.@Nullable RetirementPension own,
            boolean payable,
            long monthsUnder45) {

        SurvivorMonth {
            requireNonNull(year);
        }

        boolean ownInPay() {
            return own != null;
        }
    }

    private SurvivorMonth survivorMonth(
            CppCalculator.Survivor survivor, YearMonth death, YearMonth month, YearMonth older) {
        boolean atOlderRate = !month.isBefore(older);
        var own = survivor.findRetirementPension()
                .filter(p -> !month.isBefore(p.getFirstPayment()))
                .map(p -> p.asAt(month))
                .orElse(null);
        boolean conditional = Year.from(month).isBefore(tables.survivor().getEverySurvivorFrom()) && !atOlderRate;
        return SurvivorMonth.builder()
                .year(Year.from(month))
                .atOlderRate(atOlderRate)
                .own(own)
                .payable(!conditional || payableBefore2019(survivor, death, month))
                .monthsUnder45(conditional && own == null ? monthsUnder45(survivor, death, month) : 0)
                .build();
    }

    /**
     * s. 44(1)(d)(i)(B), before 2019 for a survivor under 65: reached 35 (at the beginning of the month after the
     * birthday's, s. 2(2)), a survivor with dependent children at the death, or disabled, payable from the month after
     * the one they first became a survivor who is disabled (s. 72(a)(ii)).
     */
    private boolean payableBefore2019(CppCalculator.Survivor survivor, YearMonth death, YearMonth month) {
        YearMonth reachedLeastAge = YearMonth.from(
                        survivor.getBirthDate().plusYears(tables.survivor().getLeastAge()))
                .plusMonths(1);
        return !death.isBefore(reachedLeastAge)
                || survivor.withDependentChildren(death)
                || (survivor.disabledIn(month)
                        && firstDisabled(survivor, death).filter(month::isAfter).isPresent());
    }

    /** The first month from the death in which the survivor is disabled (s. 42(2)(a)); empty: none. */
    private static Optional<YearMonth> firstDisabled(CppCalculator.Survivor survivor, YearMonth death) {
        return survivor.getDisabilities().stream()
                .filter(d -> d.findTo().filter(death::isAfter).isEmpty())
                .map(d -> d.getFrom().isBefore(death) ? death : d.getFrom())
                .min(Comparator.naturalOrder());
    }

    /**
     * s. 58(1)(a)(ii)'s reductions, each the months the survivor's age is under 45 at its time: the death's, unless a
     * survivor with dependent children or disabled then; and one for each time after the death the survivor ceases to
     * be (iii) a survivor with dependent children not then disabled, or (iv) disabled not then with dependent
     * children.
     */
    private long monthsUnder45(CppCalculator.Survivor survivor, YearMonth death, YearMonth month) {
        YearMonth unreduced = YearMonth.from(
                        survivor.getBirthDate().plusYears(tables.survivor().getUnreducedAge()))
                .plusMonths(1);
        long months = survivor.withDependentChildren(death) || survivor.disabledIn(month)
                ? 0
                : Math.max(0, death.until(unreduced, ChronoUnit.MONTHS));
        for (YearMonth m = death.plusMonths(1); !m.isAfter(month); m = m.plusMonths(1)) {
            if (protectedFromReduction(survivor, m.minusMonths(1)) && !protectedFromReduction(survivor, m)) {
                months += Math.max(0, m.until(unreduced, ChronoUnit.MONTHS));
            }
        }
        return months;
    }

    private static boolean protectedFromReduction(CppCalculator.Survivor survivor, YearMonth month) {
        return survivor.withDependentChildren(month) || survivor.disabledIn(month);
    }

    /** s. 58(1), (1.1), (2); nothing in a month s. 44(1)(d)(i) doesn't pay. */
    private Money survivorPensionMonth(
            CppEstimate contributorsPension,
            CppCalculator.Survivor survivor,
            SurvivorMonth key,
            OwnBaseCeilings ceiling,
            InflationIndex prices) {
        if (!key.payable()) {
            return Money.ZERO;
        }
        var rules = tables.survivor();
        // Each part's share to the cent, as ESDC's maximums are its parts' (published/cpp-estimate): the Act rounds no
        // initial amount, and the parts are amounts of their own (s. 58(1)(a)(ii)(A) to (C)).
        Parts portion = contributorsPortion(contributorsPension, key.year(), prices)
                .times(key.atOlderRate() ? rules.getAge65AndOlderRate() : rules.getUnderAge65Rate())
                .times(reducedForAge(key.monthsUnder45()))
                .roundedToCent();
        WorkingMoney earningsRelated = ownInPay(key, prices)
                .map(own -> besideOwnPension(portion, own, survivor, key, ceiling, prices))
                .orElseGet(portion::total);
        WorkingMoney monthly = key.atOlderRate()
                ? earningsRelated
                : earningsRelated.plus(flatRate(key.year(), prices).toWorking());
        return cents(monthly);
    }

    /**
     * s. 59.2's post-retirement disability benefit each year to {@code until}'s, where the survivor has one; none
     * otherwise.
     */
    private Map<Year, Money> postRetirementDisabilityBenefits(
            CppCalculator.Survivor survivor, YearMonth until, InflationIndex prices) {
        var rules = tables.disability();
        Year from = rules.getPostRetirementBenefitYear();
        return survivor.getPostRetirementDisabilityBenefits().isEmpty()
                        || Year.from(until).isBefore(from)
                ? Map.of()
                : inPay(rules.getPostRetirementBenefitMonthly(), from.minusYears(1), Year.from(until), prices);
    }

    /**
     * s. 58(2)(a)(i)(A): in a month a post-retirement disability benefit is payable to a survivor under 65 beside their
     * own retirement pension commenced after 1997, the greater of it and the flat rate. Only that part changes with it
     * (its start or end is no event of s. 58(3)): the benefit's excess over the year's flat rate, added to the amount
     * in pay.
     */
    private Money postRetirementDisabilityExcess(
            CppCalculator.Survivor survivor,
            SurvivorMonth key,
            YearMonth month,
            Map<Year, Money> benefits,
            InflationIndex prices) {
        boolean underParagraphA = key.payable()
                && key.ownInPay()
                && !key.atOlderRate()
                && survivor.findRetirementPension()
                        .filter(p -> !Year.from(p.getFirstPayment())
                                .isBefore(tables.survivor().getOwnPensionOffsetFrom()))
                        .isPresent();
        if (!underParagraphA
                || survivor.getPostRetirementDisabilityBenefits().stream().noneMatch(b -> b.payableIn(month))) {
            return Money.ZERO;
        }
        return getRequired(benefits, key.year())
                .minus(flatRate(key.year(), prices))
                .max(Money.ZERO);
    }

    /**
     * s. 58(1.1)'s flat rate benefit in a year: 1986's, each later year the year before's × the Pension Index's ratio,
     * as s. 45(2) and Regulations s. 62 adjust a benefit; a year before 1986 has 1986's.
     */
    private Money flatRate(Year year, InflationIndex pensionIndex) {
        var rules = tables.survivor();
        Year from = rules.getFlatRateYear();
        return year.isAfter(from)
                ? getRequired(inPay(rules.getFlatRateMonthly(), from, year, pensionIndex), year)
                : rules.getFlatRateMonthly();
    }

    private Factor reducedForAge(long monthsUnder45) {
        if (monthsUnder45 == 0) {
            return Factor.ONE;
        }
        long months = tables.survivor().getReductionMonths();
        return Factor.of(
                BigDecimal.valueOf(Math.max(0, months - monthsUnder45)).divide(BigDecimal.valueOf(months), MC));
    }

    /**
     * The contributor's retirement pension's parts before the start-age adjustment, raised by the Pension Index from
     * the year they're in to the month's (s. 58(3), (3.1), (3.4)), each to the cent (Regulations s. 62(2)), as ESDC's
     * maximums for a survivor's pension begun in January are (published/cpp-estimate).
     */
    private static Parts contributorsPortion(CppEstimate contributorsPension, Year year, InflationIndex prices) {
        return Parts.builder()
                .base(workingBase(contributorsPension))
                .first(contributorsPension.firstAdditional().toWorking())
                .second(contributorsPension.secondAdditional().toWorking())
                .build()
                .times(prices.highestBetween(contributorsPension.indexedFrom(), year))
                .roundedToCent();
    }

    /**
     * The survivor's own parts as s. 58(2) reads them, each "adjusted in accordance with subsection 45(2)" from the
     * year they're in to the month's.
     */
    private static Optional<Parts> ownInPay(SurvivorMonth key, InflationIndex prices) {
        return Optional.ofNullable(key.own())
                .map(p -> Parts.builder()
                        .base(adjustedFrom(p.getBase().toWorking(), p.getIndexedFrom(), key.year(), prices))
                        .first(adjustedFrom(p.getFirstAdditional().toWorking(), p.getIndexedFrom(), key.year(), prices))
                        .second(adjustedFrom(
                                p.getSecondAdditional().toWorking(), p.getIndexedFrom(), key.year(), prices))
                        .build())
                .filter(p -> p.total().isPositive());
    }

    /**
     * An amount in {@code from}'s dollars adjusted to {@code to}'s as s. 45(2) adjusts a benefit: each later year's
     * product of the year before's and the Pension Index's ratio, the ratio to three decimals and the product to the
     * cent (Regulations s. 62); the amount in {@code from} as it is. s. 45(2) runs only forward: a year before
     * {@code from} takes it back by the index, unrounded.
     */
    static WorkingMoney adjustedFrom(WorkingMoney amount, Year from, Year to, InflationIndex prices) {
        if (to.isBefore(from)) {
            return amount.times(prices.between(from, to));
        }
        WorkingMoney adjusted = amount;
        Factor pensionIndex = Factor.ONE;
        for (Year year = from.plusYears(1); !year.isAfter(to); year = year.plusYears(1)) {
            // The Pension Index never falls (s. 43(2)).
            Factor next = pensionIndex.max(prices.between(from, year));
            // The indexes' 16 digits can put an exact half (1.0005 at 0.05%) a hair under it: within 10⁻¹² is exact.
            adjusted = cents(adjusted.times(
                            next.dividedBy(pensionIndex).roundedTo(12).roundedTo(3)))
                    .toWorking();
            pensionIndex = next;
        }
        return adjusted;
    }

    /**
     * What the survivor's own pension can be brought to: 25% of 1/12 of the later of the year the survivor first
     * qualified (s. 58(9)) and the year their own pension began's MPEA (s. 58(2)(a)(i)(B)(II), (c)(i)(B)) or, for (b)
     * and (d), of the average of its YMPE and the two preceding years' ((b)(ii)(B), (d)(i)(B)), each unrounded in that
     * year and adjusted a year at a time from it (s. 45(2)).
     */
    @Builder(toBuilder = true)
    private record OwnBaseCeilings(Year year, WorkingMoney offsetMonthly, WorkingMoney earlyMonthly) {

        OwnBaseCeilings {
            requireNonNull(year);
            requireNonNull(offsetMonthly);
            requireNonNull(earlyMonthly);
        }

        /** "adjusted in accordance with subsection 45(2) as if the benefit had commenced to be payable in" its year. */
        WorkingMoney offset(Year paid, InflationIndex prices) {
            return adjustedFrom(offsetMonthly, year, paid, prices);
        }

        WorkingMoney early(Year paid, InflationIndex prices) {
            return adjustedFrom(earlyMonthly, year, paid, prices);
        }
    }

    TablesUsed survivorPensionTablesUsed(CppCalculator.Survivor survivor, YearMonth death) {
        Year year = ownBaseCeilingYear(survivor, death);
        int years = Math.max(
                tables.mpeaYears(year, survivor.getBirthDate()),
                tables.survivor().getEarlyCeilingYmpeYears());
        return tables.used(year.minusYears(years - 1L), year);
    }

    /**
     * s. 58(2)'s year for the ceiling: the later of the year the survivor first became qualified (s. 58(9)) and the
     * year their own retirement pension commenced.
     */
    private Year ownBaseCeilingYear(CppCalculator.Survivor survivor, YearMonth death) {
        Year qualified = Year.from(firstQualified(survivor, death));
        return survivor.findRetirementPension()
                .map(p -> Year.from(p.getFirstPayment()))
                .filter(y -> y.isAfter(qualified))
                .orElse(qualified);
    }

    /**
     * s. 58(9): the month after the first month the survivor meets s. 44(1)(d)'s criteria: the death's after 2018
     * ((ii)); before, the death's where they had reached 65 or 35 (s. 2(2)), had dependent children or were disabled
     * then ((i)), else the first month they're disabled, reach 65, or January 2019, whichever is first.
     */
    private YearMonth firstQualified(CppCalculator.Survivor survivor, YearMonth death) {
        var rules = tables.survivor();
        YearMonth everySurvivor = rules.getEverySurvivorFrom().atMonth(1);
        if (!death.isBefore(everySurvivor)) {
            return death.plusMonths(1);
        }
        LocalDate birth = survivor.getBirthDate();
        YearMonth reached35 =
                YearMonth.from(birth.plusYears(rules.getLeastAge())).plusMonths(1);
        YearMonth reached65 =
                YearMonth.from(birth.plusYears(rules.getOlderAge())).plusMonths(1);
        if (!death.isBefore(reached35)
                || !death.isBefore(reached65)
                || survivor.withDependentChildren(death)
                || survivor.disabledIn(death)) {
            return death.plusMonths(1);
        }
        YearMonth met = reached65.isBefore(everySurvivor) ? reached65 : everySurvivor;
        met = firstDisabled(survivor, death).filter(met::isAfter).orElse(met);
        return met.plusMonths(1);
    }

    private OwnBaseCeilings ownBaseCeilings(CppCalculator.Survivor survivor, YearMonth death, InflationIndex wages) {
        Year year = ownBaseCeilingYear(survivor, death);
        Rate rate = tables.calculation().getBaseReplacementRate();
        return OwnBaseCeilings.builder()
                .year(year)
                .offsetMonthly(
                        mpea(year, survivor.getBirthDate(), wages).times(rate).dividedBy(TWELVE))
                .earlyMonthly(averageYmpe(year, tables.survivor().getEarlyCeilingYmpeYears(), wages)
                        .times(rate)
                        .dividedBy(TWELVE))
                .build();
    }

    /**
     * The earnings-related survivor's pension beside the survivor's own retirement pension (s. 58(2)): for an own
     * pension begun after 1997, under 65 or born after 1932 ((a), (c)), {@link #offsetBesideOwnPension}; otherwise from
     * 65 ((d)) the base portion at most what brings their own base to the early ceiling and the additional portions
     * whole, under 65 ((b)(ii)) the base portion alone at most what brings their whole own pension to it.
     */
    private WorkingMoney besideOwnPension(
            Parts portion,
            Parts own,
            CppCalculator.Survivor survivor,
            SurvivorMonth key,
            OwnBaseCeilings ceilings,
            InflationIndex prices) {
        var rules = tables.survivor();
        Year ownFrom = survivor.findRetirementPension()
                .map(p -> Year.from(p.getFirstPayment()))
                .orElseThrow(() -> new IllegalStateException("An own pension in pay has its first payment"));
        boolean offset = !ownFrom.isBefore(rules.getOwnPensionOffsetFrom())
                && (!key.atOlderRate()
                        || !Year.from(survivor.getBirthDate()).isBefore(rules.getOwnPensionOffsetBornFrom()));
        if (offset) {
            return offsetBesideOwnPension(portion, own, ceilings.offset(key.year(), prices));
        }
        WorkingMoney ceiling = ceilings.early(key.year(), prices);
        return key.atOlderRate()
                ? portion.base()
                        .min(ceiling.minus(own.base()))
                        .atLeastZero()
                        .plus(portion.first())
                        .plus(portion.second())
                : portion.base().min(ceiling.minus(own.total())).atLeastZero();
    }

    /** s. 58(2)(a)(i)-(iii), (c)(i)-(iii). */
    private WorkingMoney offsetBesideOwnPension(Parts portion, Parts own, WorkingMoney maximumBase) {
        Rate offset = tables.survivor().getOwnPensionOffsetRate();
        WorkingMoney base = reduced(portion.base(), own.base(), offset)
                .min(maximumBase.minus(own.base()))
                .atLeastZero();
        return base.plus(reduced(portion.first(), own.first(), offset))
                .plus(reduced(portion.second(), own.second(), offset));
    }

    private static WorkingMoney reduced(WorkingMoney portion, WorkingMoney own, Rate offset) {
        return portion.minus(portion.times(offset).min(own.times(offset)));
    }

    @Builder(toBuilder = true)
    private record Parts(WorkingMoney base, WorkingMoney first, WorkingMoney second) {

        Parts {
            requireNonNull(base);
            requireNonNull(first);
            requireNonNull(second);
        }

        Parts times(Factor factor) {
            return toBuilder()
                    .base(base.times(factor))
                    .first(first.times(factor))
                    .second(second.times(factor))
                    .build();
        }

        Parts times(Rate rate) {
            return toBuilder()
                    .base(base.times(rate))
                    .first(first.times(rate))
                    .second(second.times(rate))
                    .build();
        }

        Parts roundedToCent() {
            return toBuilder()
                    .base(cents(base).toWorking())
                    .first(cents(first).toWorking())
                    .second(cents(second).toWorking())
                    .build();
        }

        WorkingMoney total() {
            return base.plus(first).plus(second);
        }
    }

    TablesUsed postRetirementBenefitTablesUsed(LocalDate birth, Year year) {
        Year paid = year.plusYears(1);
        return tables.used(paid.minusYears(tables.mpeaYears(paid, birth) - 1L), paid);
    }

    @Builder
    record PostRetirementInputs(
            LocalDate birth,
            Year year,
            Money earnings,
            YearMonth electionMade,
            YearMonth firstPayment,
            @Nullable YearMonth death,
            Predicate<YearMonth> disabled,
            InflationIndex growth) {

        PostRetirementInputs {
            requireNonNull(birth);
            requireNonNull(year);
            requireNonNull(earnings);
            requireNonNull(electionMade);
            requireNonNull(firstPayment);
            requireNonNull(disabled);
            requireNonNull(growth);
        }
    }

    /**
     * s. 59.1(1), (1.1), (3), (5), 76.1: each portion [(A × F / B) × C × D × E] / 12 to the cent (Canada.ca's maximum
     * new benefit is its portions'), F 1 (no provincial plan's contributions), B the year's YMPE.
     */
    Money postRetirementBenefit(PostRetirementInputs inputs) {
        var earned = postRetirementEarnings(inputs);
        return postRetirementBenefitFrom(inputs.birth(), inputs.year(), earned, inputs.growth());
    }

    /**
     * s. 59.1 with both employment and self-employed earnings (s. 13, 14, 53(1), 53.1(1), 53.2(1)): whole-year
     * unadjusted pensionable earnings (calling {@code PayrollDeductionCalculator.onReturn} for s. 10 contributions
     * when self-employed earnings are positive), less prorated YMPE/YAMPE in the pension's first year (s. 59.1(2),
     * (4), (6)).
     */
    Money postRetirementBenefit(
            LocalDate birth,
            EarningsBasis.PostRetirementYear earned,
            CppCalculator.OneStart one,
            Predicate<YearMonth> disabled,
            InflationIndex growth) {
        Year year = earned.year();
        Money employment = earned.employment();
        Money selfEmployed = earned.selfEmployed();
        @Nullable YearMonth electedToStop = one.findElectedToStop().orElse(null);
        @Nullable
        YearMonth death = one.findDeath().map(CppCalculator.Death::month).orElse(null);
        YearMonth firstPayment = one.getFirstPayment();
        if ((electedToStop != null && Year.from(electedToStop).isBefore(year))
                || (death != null && Year.from(death).isBefore(year))) {
            return Money.ZERO;
        }
        YearMonth electionMade =
                electedToStop != null && Year.from(electedToStop).equals(year)
                        ? electedToStop
                        : year.plusYears(1).atMonth(1);
        if (!selfEmployed.isPositive()) {
            return postRetirementBenefit(PostRetirementInputs.builder()
                    .birth(birth)
                    .year(year)
                    .earnings(employment)
                    .electionMade(electionMade)
                    .firstPayment(firstPayment)
                    .death(death)
                    .disabled(disabled)
                    .growth(growth)
                    .build());
        }
        int seMonths = ContributoryPeriod.selfEmployedMonths(birth, year, electedToStop, disabled, tables);
        Money seContributory = seMonths == 0 ? Money.ZERO : ContributoryPeriod.prorateCents(selfEmployed, seMonths);
        Money total = employment.plus(seContributory);
        boolean hasEmployment = employment.isPositive();
        YearMonth maxEnd = min(electionMade.minusMonths(1), min(year.atMonth(12), beforeReaching70(birth)));
        if (death != null && Year.from(death).equals(year)) {
            maxEnd = min(maxEnd, death);
        }
        int months = 0;
        for (YearMonth m = year.atMonth(1); !m.isAfter(maxEnd); m = m.plusMonths(1)) {
            if (!disabled.test(m)) {
                months++;
            }
        }
        int disabledBeforeStart = disabledBeforeStart(year, firstPayment, disabled);
        Ratio dollars = Ratio.inDollars(total);
        Ratio exemption = basicExemption(BasicExemptionInputs.builder()
                .birth(birth)
                .year(year)
                .earnings(dollars)
                .months(months)
                .electionMade(electionMade)
                .hasEmployment(hasEmployment)
                .firstPayment(firstPayment)
                .death(death)
                .disabledBeforeStart(disabledBeforeStart)
                .growth(growth)
                .build());
        if (months <= 0 || dollars.compareTo(exemption) <= 0) {
            return Money.ZERO;
        }
        var rules = tables.calculation();
        Money ympe = tables.ympe(year, growth);
        Ratio maximum = prorate(ympe, months);
        Ratio base;
        Ratio firstBase;
        Ratio second;
        if (seContributory.isPositive() && !year.isBefore(tables.firstContributionYear())) {
            var seParts = ContributoryPeriod.selfEmployedUnadjusted(
                    ContributoryPeriod.SelfEmployedYear.builder()
                            .birth(birth)
                            .year(year)
                            .empEarnings(employment)
                            .seRaw(selfEmployed)
                            .totalEarnings(total)
                            .counted(months)
                            .maximum(maximum)
                            .exemption(exemption)
                            .electedToStop(electedToStop)
                            .death(death)
                            .firstPayment(firstPayment)
                            .disabled(disabled)
                            .build(),
                    tables,
                    deductions,
                    growth);
            base = seParts.base();
            firstBase = seParts.first();
            second = seParts.second();
        } else {
            base = dollars.min(maximum);
            firstBase = base;
            Money yampe = tables.yampe(year, growth);
            second = yampe == null
                    ? Ratio.ZERO
                    : dollars.min(prorate(yampe, months)).minus(maximum).atLeastZero();
        }
        if (year.equals(Year.from(firstPayment))) {
            int before = firstPayment.getMonthValue() - 1;
            Money yampe = tables.yampe(year, growth);
            base = base.minus(prorate(ympe, before)).atLeastZero();
            firstBase = firstBase.minus(prorate(ympe, before)).atLeastZero();
            second = yampe == null
                    ? Ratio.ZERO
                    : second.minus(prorate(yampe, before)).atLeastZero();
        }
        Rate phaseIn = year.isBefore(rules.getFirstAdditionalStartYear())
                ? Rate.ZERO
                : rules.getFirstAdditionalPhaseInRates().getOrDefault(year, Rate.ONE);
        var postEarnings = PostRetirementEarnings.builder()
                .base(base)
                .first(firstBase.times(Ratio.of(phaseIn)))
                .second(second)
                .build();
        return postRetirementBenefitFrom(birth, year, postEarnings, growth);
    }

    private Money postRetirementBenefitFrom(
            LocalDate birth, Year year, PostRetirementEarnings earned, InflationIndex growth) {
        Ratio share = postRetirementShare(birth, year, growth);
        Ratio ympe = Ratio.inDollars(tables.ympe(year, growth));
        var rates = tables.postRetirementBenefit();
        return Stream.of(
                        earned.base().times(Ratio.of(rates.getBaseRate())),
                        earned.first().times(Ratio.of(rates.getFirstAdditionalRate())),
                        earned.second().times(Ratio.of(rates.getSecondAdditionalRate())))
                .map(portion -> Money.ofDollars(portion.times(share).dividedBy(ympe)))
                .collect(Money.summing());
    }

    @Builder(toBuilder = true)
    private record PostRetirementEarnings(Ratio base, Ratio first, Ratio second) {

        PostRetirementEarnings {
            requireNonNull(base);
            requireNonNull(first);
            requireNonNull(second);
        }
    }

    /**
     * A of s. 59.1(1.1), (3), (5) from s. 53(1), 53.1(1), 53.2's amounts; in the year the pension becomes payable s.
     * 59.1(2), (4), (6); the first's phased in for 2019 to 2022 (s. 59.1(3)(a) to (d)). The maximums are s. 17's and
     * 17.1's, prorated by the months before 70 is reached ((a)), or, in the year of an election to stop, by the months
     * in the year before the election is made ((b)): those before the month it's made in ({@code electionMade}, the
     * next year's January when none is made in the year).
     */
    @Statute(
            act = Act.CANADA_PENSION_PLAN,
            section = "17(b)",
            name = "Amount of maximum pensionable earnings — election to stop")
    @Statute(act = Act.CANADA_PENSION_PLAN, section = "19(b)", name = "Amount of basic exemption — election to stop")
    private PostRetirementEarnings postRetirementEarnings(PostRetirementInputs inputs) {
        LocalDate birth = inputs.birth();
        Year year = inputs.year();
        Money earnings = inputs.earnings();
        YearMonth electionMade = inputs.electionMade();
        YearMonth firstPayment = inputs.firstPayment();
        @Nullable YearMonth death = inputs.death();
        Predicate<YearMonth> disabled = inputs.disabled();
        InflationIndex growth = inputs.growth();
        if (death != null && Year.from(death).isBefore(year)) {
            return PostRetirementEarnings.builder()
                    .base(Ratio.ZERO)
                    .first(Ratio.ZERO)
                    .second(Ratio.ZERO)
                    .build();
        }
        YearMonth maxEnd = min(electionMade.minusMonths(1), min(year.atMonth(12), beforeReaching70(birth)));
        if (death != null && Year.from(death).equals(year)) {
            maxEnd = min(maxEnd, death);
        }
        int months = 0;
        for (YearMonth m = year.atMonth(1); !m.isAfter(maxEnd); m = m.plusMonths(1)) {
            if (!disabled.test(m)) {
                months++;
            }
        }
        Ratio dollars = Ratio.inDollars(earnings);
        if (months <= 0
                || dollars.compareTo(basicExemption(BasicExemptionInputs.builder()
                                .birth(birth)
                                .year(year)
                                .earnings(dollars)
                                .months(months)
                                .electionMade(electionMade)
                                .hasEmployment(true)
                                .firstPayment(firstPayment)
                                .death(death)
                                .disabledBeforeStart(disabledBeforeStart(year, firstPayment, disabled))
                                .growth(growth)
                                .build()))
                        <= 0) {
            return PostRetirementEarnings.builder()
                    .base(Ratio.ZERO)
                    .first(Ratio.ZERO)
                    .second(Ratio.ZERO)
                    .build();
        }
        var rules = tables.calculation();
        Money ympe = tables.ympe(year, growth);
        Ratio maximum = prorate(ympe, months);
        Ratio base = dollars.min(maximum);
        Money yampe = tables.yampe(year, growth);
        Ratio second = yampe == null
                ? Ratio.ZERO
                : dollars.min(prorate(yampe, months)).minus(maximum).atLeastZero();
        if (year.equals(Year.from(firstPayment))) {
            int before = firstPayment.getMonthValue() - 1;
            base = base.minus(prorate(ympe, before)).atLeastZero();
            second = yampe == null
                    ? Ratio.ZERO
                    : second.minus(prorate(yampe, before)).atLeastZero();
        }
        Rate phaseIn = year.isBefore(rules.getFirstAdditionalStartYear())
                ? Rate.ZERO
                : rules.getFirstAdditionalPhaseInRates().getOrDefault(year, Rate.ONE);
        return PostRetirementEarnings.builder()
                .base(base)
                .first(base.times(Ratio.of(phaseIn)))
                .second(second)
                .build();
    }

    @Builder(toBuilder = true)
    private record BasicExemptionInputs(
            LocalDate birth,
            Year year,
            Ratio earnings,
            int months,
            YearMonth electionMade,
            boolean hasEmployment,
            YearMonth firstPayment,
            @Nullable YearMonth death,
            int disabledBeforeStart,
            InflationIndex growth) {

        BasicExemptionInputs {
            requireNonNull(birth);
            requireNonNull(year);
            requireNonNull(earnings);
            requireNonNull(electionMade);
            requireNonNull(firstPayment);
            requireNonNull(growth);
        }
    }

    private static int disabledBeforeStart(Year year, YearMonth firstPayment, Predicate<YearMonth> disabled) {
        if (!year.equals(Year.from(firstPayment))) {
            return 0;
        }
        int count = 0;
        for (int m = 1; m < firstPayment.getMonthValue(); m++) {
            if (disabled.test(year.atMonth(m))) {
                count++;
            }
        }
        return count;
    }

    /**
     * s. 19(a), (b): the Year's Basic Exemption prorated by the months its maximums are; in the year the pension
     * becomes payable s. 19(d), where pre-start months subtract disability exclusion months (s. 19(d), (d)(ii)(B)),
     * the months an election has effect for start the month after it's made (s. 12(1.1)(b)), and post-start months
     * subtract months after reaching 70 or death, whichever is earlier (s. 19(d)(i)(B)(II); s. 2(2) excepts s. 19(d)).
     */
    private Ratio basicExemption(BasicExemptionInputs inputs) {
        Year year = inputs.year();
        Money yearly = tables.basicExemption(year, inputs.growth());
        if (!year.equals(Year.from(inputs.firstPayment()))) {
            return prorate(yearly, inputs.months());
        }
        int before = inputs.firstPayment().getMonthValue() - 1;
        int preStart = Math.max(0, before - inputs.disabledBeforeStart());
        Ratio excess = inputs.earnings().minus(prorate(tables.ympe(year, inputs.growth()), preStart));
        if (!excess.isPositive()) {
            return prorate(yearly, preStart);
        }
        int payable = 12 - before;
        // CPT30 (s. 12(1.1)(b)) has effect from the month after it is made; Schedule 8 (s. 13(1.1)(e)) from the month
        // itself.
        int electionHasEffect = monthsToDecember(
                year, inputs.hasEmployment() ? inputs.electionMade().plusMonths(1) : inputs.electionMade());
        int after70 = monthsToDecember(
                year,
                YearMonth.from(inputs.birth().plusYears(tables.latestAge())).plusMonths(1));
        var death = inputs.death();
        int afterDeath = death == null
                ? 0
                : Year.from(death).isBefore(year)
                        ? 12
                        : Year.from(death).equals(year) ? monthsToDecember(year, death.plusMonths(1)) : 0;
        int increased = Math.max(0, payable - Math.max(electionHasEffect, Math.max(after70, afterDeath)));
        return prorate(yearly, preStart).plus(prorate(yearly, increased).min(excess));
    }

    private static int monthsToDecember(Year year, YearMonth from) {
        return Math.max(0, months(max(year.atMonth(1), from), year.atMonth(12)));
    }

    /**
     * D × E / 12: the MPEA of the year it's paid from and the start-age adjustment as for a pension payable in its
     * January, "based on the age of the contributor on January 1" (70's from 70, s. 59.1(7)).
     */
    private Ratio postRetirementShare(LocalDate birth, Year year, InflationIndex growth) {
        YearMonth paid = year.plusYears(1).atMonth(1);
        return exactMpea(Year.from(paid), birth, growth)
                .times(Ratio.of(adjustment(monthsAfterStandard(birth, paid), paid)))
                .dividedBy(12);
    }

    /**
     * A monthly amount in pay each year from {@code from} to {@code to}, to the cent, raised each January by the
     * Pension Index (s. 43, 45(2); Regulations s. 62).
     */
    static Map<Year, Money> inPay(Money monthly, Year from, Year to, InflationIndex prices) {
        var byYear = new LinkedHashMap<Year, Money>();
        Money amount = monthly;
        byYear.put(from, amount);
        Factor pensionIndex = Factor.ONE;
        for (Year year = from.plusYears(1); !year.isAfter(to); year = year.plusYears(1)) {
            // The Pension Index never falls (s. 43(2)).
            Factor next = pensionIndex.max(prices.between(from, year));
            // The indexes' 16 digits can put an exact half (1.0005 at 0.05%) a hair under it: within 10⁻¹² is exact.
            amount = amount.times(next.dividedBy(pensionIndex).roundedTo(12).roundedTo(3))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            byYear.put(year, amount);
            pensionIndex = next;
        }
        return byYear;
    }

    /**
     * The start-age adjustment of a pension that becomes payable in {@code payable} (s. 46(3), (3.1)): 1 − A × B
     * before 65 (Regulations s. 78.3), 1 + A × B after (s. 78.4), A the months from 65 "or 60 months, whichever is
     * less", B the rate for the month it becomes payable.
     */
    private Factor adjustment(int monthsFrom65, YearMonth payable) {
        var rates = tables.startAdjustment(payable);
        int months = Math.min(Math.abs(monthsFrom65), (tables.latestAge() - tables.standardAge()) * 12);
        return Factor.of(
                monthsFrom65 < 0
                        ? BigDecimal.ONE.subtract(
                                rates.getReductionPerMonthRate().value().multiply(BigDecimal.valueOf(months), MC))
                        : BigDecimal.ONE.add(
                                rates.getIncreasePerMonthRate().value().multiply(BigDecimal.valueOf(months), MC)));
    }

    /**
     * The Maximum Pensionable Earnings Average (s. 42(1)) of one born on {@code birth}: the average of the year's YMPE
     * and the four before (two before 1998 or for one born before 1933, three in 1998).
     */
    private WorkingMoney mpea(Year year, LocalDate birth, InflationIndex growth) {
        return averageYmpe(year, tables.mpeaYears(year, birth), growth);
    }

    private WorkingMoney averageYmpe(Year year, int count, InflationIndex growth) {
        return WorkingMoney.ofDollars(exactAverageYmpe(year, count, growth));
    }

    private Ratio exactMpea(Year year, LocalDate birth, InflationIndex growth) {
        return exactAverageYmpe(year, tables.mpeaYears(year, birth), growth);
    }

    private Ratio exactAverageYmpe(Year year, int count, InflationIndex growth) {
        Money sum = Money.ZERO;
        for (Year y = year.minusYears(count - 1); !y.isAfter(year); y = y.plusYears(1)) {
            sum = sum.plus(tables.ympe(y, growth));
        }
        return Ratio.inDollars(sum).dividedBy(count);
    }

    /** Half up to the cent, as a benefit is paid and its parts are (Regulations s. 62). */
    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    TablesUsed tablesUsed(Year year) {
        return tables.used(year, year);
    }
}
