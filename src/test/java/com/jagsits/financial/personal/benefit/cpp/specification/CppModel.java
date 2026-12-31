package com.jagsits.financial.personal.benefit.cpp.specification;

import static com.jagsits.financial.personal.benefit.cpp.specification.CppLaw.*;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Ratio;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The CPP retirement pension a contributor would get starting at each age from 60 to 70, and the benefits on their
 * record, read from the Canada Pension Plan (R.S.C. 1985, c. C-8) and its Regulations (C.R.C., c. 385), their text in
 * src/test/resources/law. What the law can't say is the planner's, and named so (Wages, Planner), as is what a request
 * in whole years can't (Case). A reading the words leave a choice on is on the method it governs.
 */
final class CppModel {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    private CppModel() {}

    /** {@code parts}' least months standing for s. 48(1)'s basic number, whatever disability made it. */
    private static final int BASIC_NUMBER = -1;

    /**
     * Whether a disability pension is payable is the law's ({@link #disabilityBenefits}); {@code runs} are those
     * payable, once a case is read for a pension's start ({@link #payable}), whose months are excluded.
     *
     * @param earnings      a year's contributory salary and wages (s. 12(1): before 70), of its months not excluded (s.
     *                      12(1)(b)); a missing year none
     * @param familyAllowance the months given as a family allowance recipient, each child's: an allowance's, or the
     *                      Canada child benefit's as its eligible individual (s. 42(1), Regulations s. 77(1)(c)); the
     *                      accessor reads them under seven ({@link #familyAllowance()})
     * @param asOfYear      the year whose dollars real amounts are in
     * @param inflationRate the planner's growth of both, unless pricePath or wagePath gives one's own
     * @param pricePath     prices' growth, standing in for the CPI the Pension Index follows; empty: inflationRate
     * @param wagePath      wages' growth, the YMPE's after the published years; empty: inflationRate
     * @param serviceCanada Service Canada's estimate of the pension at 65, a year's in the as-of year's dollars, in
     *                      place of the record (which is then not read); empty: the record's
     * @param divisions     divisions of unadjusted pensionable earnings with a spouse (s. 55, 55.1); null: none
     * @param childrenBorn  the birth month of a family allowance run's child, where known (s. 44(2.2)(b)(i))
     * @param received      for years not in earnings, each month's income from pensionable employment received in it
     *                      (s. 12(1)), once {@link #contributory} has kept the months (a), (c) and (d) leave in
     * @param paying        the disability pension being worked out (s. 56), its months not yet in runs: payable, they're
     *                      excluded by reason of disability, so s. 12(1)(b) leaves their income out of the year's
     *                      contributory salary and wages (empty: none)
     * @param receivedIn    the years the request gives months received in, kept once {@link #contributory} has dropped
     *                      months: the future's earnings start after the last year given (empty: received's)
     * @param history       the divisions with their months as given, where {@code divisions} has some in the record
     *                      throughout ({@link #divided}): the record each month's disability benefits were paid on (s.
     *                      55.2(9)), which alone decides the months excluded by reason of disability (empty: {@code
     *                      divisions})
     */
    @Builder(toBuilder = true)
    record Case(
            LocalDate birthDate,
            Map<Year, BigDecimal> earnings,
            List<Months> familyAllowance,
            Map<Months, YearMonth> childrenBorn,
            List<Disabled> disabilities,
            List<Run> runs,
            @Nullable Future future,
            BigDecimal inflationRate,
            Year asOfYear,
            @Nullable Growth pricePath,
            @Nullable Growth wagePath,
            @Nullable BigDecimal serviceCanada,
            @Nullable List<Division> divisions,
            Map<YearMonth, BigDecimal> received,
            Map<Year, BigDecimal> selfEmployed,
            @Nullable YearMonth electedToStop,
            @Nullable YearMonth death,
            @Nullable Run paying,
            @Nullable Set<Year> receivedIn,
            @Nullable List<Division> history) {
        Case {
            requireNonNull(birthDate);
            received = Collections.unmodifiableNavigableMap(new TreeMap<>(received));
            selfEmployed = selfEmployed == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(selfEmployed));
            divisions = divisions == null ? List.of() : List.copyOf(divisions);
            history = history == null ? null : List.copyOf(history);
            earnings = Collections.unmodifiableMap(new TreeMap<>(earnings));
            familyAllowance = List.copyOf(familyAllowance);
            childrenBorn = Map.copyOf(childrenBorn);
            disabilities = disabilities.stream()
                    .sorted(Comparator.comparing(Disabled::deemed))
                    .toList();
            runs = List.copyOf(runs);
            requireNonNull(inflationRate);
            requireNonNull(asOfYear);
        }

        /**
         * The months a family allowance recipient (s. 42(1), Regulations s. 77(1)(c)): of each run given whose child's
         * birth is known, those before the child reaches seven (s. 2(2): the month after the seventh birthday's); one
         * without, as given. s. 77(1)(c)'s "under seven years of age" is read as the Act reaches an age, not at the
         * birthday (Interpretation Act s. 30): the regulation completes s. 42(1)'s definition, whose own period is
         * "prior to a child reaching seven years of age".
         */
        @Override
        public List<Months> familyAllowance() {
            var read = new ArrayList<Months>();
            for (var run : familyAllowance) {
                var under = underSeven(run);
                if (under != null) {
                    read.add(under);
                }
            }
            return read;
        }

        /** Each run's child's birth month, the runs {@link #familyAllowance()}'s. */
        @Override
        public Map<Months, YearMonth> childrenBorn() {
            var read = new HashMap<Months, YearMonth>();
            childrenBorn.forEach((run, born) -> {
                var under = underSeven(run);
                if (under != null) {
                    read.put(under, born);
                }
            });
            return read;
        }

        /** The runs as the request gives them. */
        List<Months> givenFamilyAllowance() {
            return familyAllowance;
        }

        /** Each given run's child's birth month. */
        Map<Months, YearMonth> givenChildrenBorn() {
            return childrenBorn;
        }

        private @Nullable Months underSeven(Months run) {
            YearMonth born = childrenBorn.get(run);
            if (born == null) {
                return run;
            }
            YearMonth last = reaches(born, FAMILY_ALLOWANCE_CHILD_AGE).minusMonths(1);
            if (run.from().isAfter(last)) {
                return null;
            }
            return run.to() != null && !run.to().isAfter(last) ? run : new Months(run.from(), last);
        }

        boolean recipient(YearMonth month) {
            for (var run : familyAllowance) {
                var under = underSeven(run);
                if (under != null && under.includes(month)) {
                    return true;
                }
            }
            return false;
        }

        /** The case with its divisions as given, each from its month ({@code history}). */
        Case asGiven() {
            return history == null
                    ? this
                    : toBuilder().divisions(history).history(null).build();
        }

        /** s. 49(c). */
        boolean excluded(YearMonth month) {
            for (var d : runs) {
                if (d.excludes(month)) {
                    return true;
                }
            }
            return false;
        }

        Optional<Run> disability(YearMonth month) {
            for (var d : runs) {
                if (d.excludes(month)) {
                    return Optional.of(d);
                }
            }
            return Optional.empty();
        }

        Growth prices() {
            return pricePath == null ? Growth.constant(inflationRate) : pricePath;
        }

        Growth wages() {
            return wagePath == null ? Growth.constant(inflationRate) : wagePath;
        }

        static CaseBuilder builder() {
            return new CaseBuilder()
                    .familyAllowance(List.of())
                    .childrenBorn(Map.of())
                    .disabilities(List.of())
                    .runs(List.of())
                    .received(Map.of())
                    .selfEmployed(Map.of());
        }

        /** Net self-employment earnings for {@code year} (s. 14), floored at zero. */
        BigDecimal selfEmployedIn(Year year) {
            return selfEmployed.getOrDefault(year, BigDecimal.ZERO).max(BigDecimal.ZERO);
        }

        /** Months in {@code year} by which self-employed earnings are prorated (CPP Act s. 13). */
        int selfEmployedMonths(Year year) {
            return selfEmployedMonths(year, null);
        }

        /**
         * As {@link #selfEmployedMonths(Year)}, the contributory period ending by reason of disability with
         * {@code through} (s. 13(1)(a)(ii)(B): the months before the one after it; empty: none ends).
         */
        private int selfEmployedMonths(Year year, @Nullable YearMonth through) {
            YearMonth birth = YearMonth.from(birthDate);
            YearMonth from = reaches(birth, CONTRIBUTORY_AGE);
            YearMonth to = reaches(birth, LATEST_AGE).minusMonths(1);
            if (through != null) {
                to = min(to, through);
            }
            if (electedToStop != null) {
                if (electedToStop.getYear() < year.getValue()) {
                    return 0;
                }
                if (electedToStop.getYear() == year.getValue()) {
                    to = min(to, electedToStop.minusMonths(1));
                }
            }
            YearMonth first = max(from, year.atMonth(1));
            YearMonth last = min(to, year.atMonth(12));
            if (first.isAfter(last)) {
                return 0;
            }
            int count = 0;
            for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) {
                if (!excluded(m) && (paying == null || !paying.excludes(m))) {
                    count++;
                }
            }
            return count;
        }

        BigDecimal contributorySelfEmployed(Year year) {
            return contributorySelfEmployed(year, null);
        }

        /** s. 13(1)(a), the contributory period ending by reason of disability with {@code through} (empty: none). */
        BigDecimal contributorySelfEmployed(Year year, @Nullable YearMonth through) {
            BigDecimal raw = selfEmployedIn(year);
            if (raw.signum() <= 0) {
                return BigDecimal.ZERO;
            }
            int m = selfEmployedMonths(year, through);
            if (m == 0) {
                return BigDecimal.ZERO;
            }
            return m == 12
                    ? raw
                    : raw.multiply(BigDecimal.valueOf(m)).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
        }

        /**
         * s. 12(1)(b): the year's income received, the months excluded by reason of disability left out, those after
         * {@code through} too (empty: none); null for a year the months don't give.
         */
        @Nullable
        BigDecimal received(Year year, @Nullable YearMonth through) {
            BigDecimal sum = null;
            // The year's months alone: the months are a sorted map (the constructor's), asked once a year.
            var months = received instanceof NavigableMap<YearMonth, BigDecimal> sorted
                    ? sorted.subMap(year.atMonth(1), true, year.atMonth(12), true)
                    : received;
            for (var e : months.entrySet()) {
                YearMonth m = e.getKey();
                if (m.getYear() != year.getValue()) {
                    continue;
                }
                sum = sum == null ? BigDecimal.ZERO : sum;
                if (!excluded(m)
                        && (paying == null || !paying.excludes(m))
                        && (through == null || !m.isAfter(through))) {
                    sum = sum.add(e.getValue());
                }
            }
            return sum;
        }

        /**
         * The record the law reads: the earnings given, then the future's from the year after the last given (the as-of
         * year with none) to its last day of work.
         */
        Map<Year, BigDecimal> record() {
            if (future == null) {
                return earnings;
            }
            var all = new TreeMap<>(earnings);
            var given = new TreeSet<>(earnings.keySet());
            if (receivedIn != null) {
                given.addAll(receivedIn);
            }
            received.keySet().forEach(m -> given.add(Year.of(m.getYear())));
            Year from = given.isEmpty() ? asOfYear : given.last().plusYears(1);
            for (Year y = from; !y.isAfter(Year.from(future.until())); y = y.plusYears(1)) {
                all.put(y, future.in(this, y));
            }
            return all;
        }
    }

    /**
     * The planner's growth of prices or wages: each year's over the year before, at its own rate where rates gives one,
     * else at rate.
     */
    record Growth(BigDecimal rate, Map<Year, BigDecimal> rates) {
        Growth {
            requireNonNull(rate);
            rates = Collections.unmodifiableMap(new TreeMap<>(rates));
        }

        static Growth constant(BigDecimal rate) {
            return new Growth(rate, Map.of());
        }

        BigDecimal in(Year year) {
            return BigDecimal.ONE.add(rates.getOrDefault(year, rate));
        }

        /** The factor from {@code from}'s level to {@code to}'s. */
        BigDecimal between(Year from, Year to) {
            if (to.isBefore(from)) {
                return BigDecimal.ONE.divide(between(to, from), MC);
            }
            BigDecimal factor = BigDecimal.ONE;
            for (Year y = from.plusYears(1); !y.isAfter(to); y = y.plusYears(1)) {
                factor = factor.multiply(in(y), MC);
            }
            return factor;
        }
    }

    /**
     * Earnings expected after the record, as the request states its convention (FutureEarnings): a year's amount, in
     * the as-of year's dollars grown with the planner's inflation when indexed, else nominal; the last year to the
     * month of the last day of work, by months.
     */
    @Builder(toBuilder = true)
    record Future(BigDecimal annual, LocalDate until, boolean indexed) {
        Future {
            requireNonNull(annual);
            requireNonNull(until);
        }

        BigDecimal in(Case c, Year year) {
            BigDecimal amount = indexed ? annual.multiply(Planner.index(c, year), MC) : annual;
            // At the cent, half up, as a year's earnings on the record are (the owner, 2026-11-18).
            return (year.equals(Year.from(until))
                            ? amount.multiply(BigDecimal.valueOf(until.getMonthValue()))
                                    .divide(TWELVE, MC)
                            : amount)
                    .setScale(2, RoundingMode.HALF_UP);
        }
    }

    /**
     * @param mpea             s. 42(1)'s Maximum Pensionable Earnings Average for the year it becomes payable
     * @param base             s. 46(1)(a), to the cent, before the adjustment
     * @param adjustmentFactor s. 46(3.1), Regulations s. 78.3, 78.4
     * @param nominal          the first payment, in the dollars of its year
     * @param real             the same in the case's as-of year's dollars (the planner's)
     */
    @Builder(toBuilder = true)
    record Estimate(
            int startAge,
            LocalDate firstPayment,
            BigDecimal mpea,
            BigDecimal base,
            BigDecimal firstAdditional,
            BigDecimal secondAdditional,
            BigDecimal adjustmentFactor,
            BigDecimal nominal,
            BigDecimal real,
            @Nullable BreakEven breakEvenVs60Real,
            @Nullable BreakEven breakEvenVs60Nominal,
            @Nullable BreakEven breakEvenVs65Real,
            @Nullable BreakEven breakEvenVs65Nominal) {}

    /**
     * @param age at the end of the month, in years
     * @param tie the totals equal that month to a millionth of a dollar: a tie the engine's finite digits may put a
     *            month either side, or none in the 100th birthday's month, the window's last
     */
    @Builder(toBuilder = true)
    record BreakEven(BigDecimal age, YearMonth month, boolean tie) {
        /** In the 100th birthday's month, the last of the window (the age past 100 only there). */
        boolean lastMonth() {
            return age.compareTo(BigDecimal.valueOf(Planner.LAST_AGE)) > 0;
        }
    }

    static List<Estimate> estimate(Case c) {
        return estimate(c, null);
    }

    /**
     * With an election to stop made in {@code election} (empty: none): it can be made only while a retirement pension
     * is payable (s. 12(1)(c)(i)), so it reaches a start age's record where that age is first paid by then.
     */
    static List<Estimate> estimate(Case c, @Nullable YearMonth election) {
        var wages = Wages.of(c);
        YearMonth birthMonth = YearMonth.from(c.birthDate());
        var pensions = new ArrayList<Pension>();
        for (int age = EARLIEST_AGE; age <= LATEST_AGE; age++) {
            YearMonth first = reaches(birthMonth, age);
            var read = contributory(c, election != null && !election.isBefore(first) ? election : null, null);
            pensions.add(pension(read, wages, first));
        }
        Pension at60 = pensions.getFirst();
        Pension at65 = pensions.get(STANDARD_AGE - EARLIEST_AGE);
        var estimates = new ArrayList<Estimate>();
        for (int i = 0; i < pensions.size(); i++) {
            Pension p = pensions.get(i);
            int age = EARLIEST_AGE + i;
            boolean vs60 = age > EARLIEST_AGE;
            boolean vs65 = age > STANDARD_AGE;
            estimates.add(Estimate.builder()
                    .startAge(age)
                    .firstPayment(p.firstPayment().atDay(1))
                    .mpea(p.mpea())
                    .base(p.base())
                    .firstAdditional(p.firstAdditional())
                    .secondAdditional(p.secondAdditional())
                    .adjustmentFactor(p.factor())
                    .nominal(p.nominal())
                    .real(Planner.real(c, p))
                    .breakEvenVs60Real(vs60 ? Planner.breakEven(c, birthMonth, at60, p, Stream.REAL) : null)
                    .breakEvenVs60Nominal(vs60 ? Planner.breakEven(c, birthMonth, at60, p, Stream.NOMINAL) : null)
                    .breakEvenVs65Real(vs65 ? Planner.breakEven(c, birthMonth, at65, p, Stream.REAL) : null)
                    .breakEvenVs65Nominal(vs65 ? Planner.breakEven(c, birthMonth, at65, p, Stream.NOMINAL) : null)
                    .build());
        }
        return estimates;
    }

    /** s. 2(2): an age is reached at the beginning of the month after the birthday's month. */
    static YearMonth reaches(YearMonth birthMonth, int age) {
        return birthMonth.plusYears(age).plusMonths(1);
    }

    /**
     * Its parts to the cent.
     *
     * @param unrounded the parts' sum × the factor, before the cent: what the planner deflates
     * @param changes   from the month after each division at or after the start, the pension in the start's dollars,
     *                  unrounded, and its parts (s. 46(4), 55.2(9)); of two in one month, the last's
     */
    record Pension(
            YearMonth firstPayment,
            BigDecimal mpea,
            BigDecimal base,
            BigDecimal firstAdditional,
            BigDecimal secondAdditional,
            BigDecimal factor,
            BigDecimal unrounded,
            BigDecimal nominal,
            NavigableMap<YearMonth, Change> changes) {
        Pension {
            changes = Collections.unmodifiableNavigableMap(new TreeMap<>(changes));
        }

        Pension(
                YearMonth firstPayment,
                BigDecimal mpea,
                BigDecimal base,
                BigDecimal firstAdditional,
                BigDecimal secondAdditional,
                BigDecimal factor,
                BigDecimal unrounded,
                BigDecimal nominal) {
            this(
                    firstPayment,
                    mpea,
                    base,
                    firstAdditional,
                    secondAdditional,
                    factor,
                    unrounded,
                    nominal,
                    Collections.emptyNavigableMap());
        }

        Pension withChanges(NavigableMap<YearMonth, Change> changes) {
            return new Pension(
                    firstPayment, mpea, base, firstAdditional, secondAdditional, factor, unrounded, nominal, changes);
        }

        /** The month's amount in the start's dollars, unrounded: the start's, or the last change's by then. */
        BigDecimal unroundedAt(YearMonth month) {
            var change = changes.floorEntry(month);
            return change == null ? unrounded : change.getValue().unrounded();
        }

        /** As in pay for the month: the start's, or with the parts and amount of the last change by then. */
        Pension inPayAt(YearMonth month) {
            var entry = changes.floorEntry(month);
            if (entry == null) {
                return this;
            }
            var change = entry.getValue();
            return new Pension(
                    firstPayment,
                    mpea,
                    change.base(),
                    change.first(),
                    change.second(),
                    factor,
                    change.unrounded(),
                    cents(change.unrounded()));
        }
    }

    /** A pension from the month after a division after its start: its amount unrounded, and its parts. */
    record Change(BigDecimal unrounded, BigDecimal base, BigDecimal first, BigDecimal second) {}

    /**
     * A run of months of one year in a contributory period, each with the same pensionable earnings (s. 52(1): the
     * year's unadjusted pensionable earnings spread over its months in the period).
     */
    private record Block(Year year, Ratio perMonth, int months, boolean childRearing, int after65) {
        Ratio total() {
            return perMonth.times(months);
        }
    }

    /**
     * The retirement pension first paid in {@code firstPayment}. s. 46(6): "any increase ... attributable to the
     * division" is each division's own, one at a time (inOrder): the basic amount with it and those before it less
     * without it; an increase takes the factor from its taking place ({@link #afterDivision}), a decrease or none the
     * start's. Divisions in one month don't net against each other.
     */
    static Pension pension(Case c, Wages wages, YearMonth firstPayment) {
        YearMonth reach65 = reaches(YearMonth.from(c.birthDate()), STANDARD_AGE);
        BigDecimal estimate = c.serviceCanada();
        if (estimate != null) {
            BigDecimal base = serviceCanadaBase(c, estimate, firstPayment);
            BigDecimal factor = adjustmentFactor(firstPayment, reach65);
            BigDecimal unrounded = base.multiply(factor, MC);
            return new Pension(
                    firstPayment,
                    BigDecimal.ZERO,
                    cents(base),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    factor,
                    unrounded,
                    cents(unrounded));
        }
        BigDecimal factor = adjustmentFactor(firstPayment, reach65);
        // In the record at the start: a division before 65 and before it (one given no month taken so).
        YearMonth recordFor = min(firstPayment, reach65);
        var parts = startParts(divided(c, d -> d.inRecordFor(recordFor)), wages, firstPayment);
        BigDecimal unrounded = total(parts).multiply(factor);
        // s. 46(6): each division from 65 to the month before the start, one at a time (inOrder).
        var after65 = inOrder(c, reach65, firstPayment);
        var taken = new HashSet<Integer>();
        for (int i : after65) {
            YearMonth t = requireNonNull(c.divisions().get(i).tookPlace());
            taken.add(i);
            var with = startParts(
                    dividedBy(c, j -> c.divisions().get(j).inRecordFor(recordFor) || taken.contains(j)),
                    wages,
                    firstPayment);
            BigDecimal increase = total(with).subtract(total(parts));
            unrounded =
                    unrounded.add(increase.multiply(increase.signum() > 0 ? afterDivision(t, firstPayment) : factor));
            parts = with;
        }
        BigDecimal p2 = total(parts);
        BigDecimal startFactor = after65.isEmpty() || p2.signum() == 0 ? factor : unrounded.divide(p2, MC);
        var pension = new Pension(
                firstPayment,
                parts.mpea(),
                parts.base(),
                parts.first(),
                parts.second(),
                startFactor,
                unrounded,
                cents(unrounded));
        return pension.withChanges(afterStart(c, wages, pension));
    }

    /**
     * s. 46(6): the factor of an increase a division after 65 brings, from the time interval between its taking place
     * and the start alone. As Regulations s. 78.4 counts from the month after 65 is reached to the start's, the
     * interval runs from the month after the division's to the start's, at most 60 months, at the start's rate.
     */
    private static BigDecimal afterDivision(YearMonth tookPlace, YearMonth firstPayment) {
        long months = Math.min(tookPlace.until(firstPayment, ChronoUnit.MONTHS), ADJUSTMENT_MONTHS);
        return BigDecimal.ONE.add(BigDecimal.valueOf(months).multiply(increasePerMonth(firstPayment)));
    }

    /**
     * s. 46(4) with s. 55.2(9): from the month after each division at or after the start, one at a time (inOrder), the
     * pension in the start's dollars, unrounded. P1 and P2 are the basic amounts at the start immediately before and
     * after the division (s. 55.2(9): calculated as though divided throughout); F1 the factor the pension first became
     * payable with (s. 46(6)'s single factor where that applied) each time, as "at the time the retirement pension
     * first became payable" reads, so a later division's working takes an earlier one's increase at F1. Where the
     * division increases it, F1 × P1 + F2 × E, its ratio to P2 the factor applicable after the increase; where it
     * doesn't, s. 46(4) doesn't reach it and the factor applicable before it stays (the last s. 46(4) gave, else F1),
     * applied to P2. Two divisions in one month are two changes in it: the second's is the month's.
     */
    private static NavigableMap<YearMonth, Change> afterStart(Case c, Wages wages, Pension atStart) {
        YearMonth start = atStart.firstPayment();
        var changes = new TreeMap<YearMonth, Change>();
        BigDecimal p1 = atStart.base().add(atStart.firstAdditional()).add(atStart.secondAdditional());
        YearMonth reach65 = reaches(YearMonth.from(c.birthDate()), STANDARD_AGE);
        BigDecimal f1 = atStart.factor();
        BigDecimal applicable = f1;
        var taken = new HashSet<Integer>();
        for (int i : inOrder(c, start, null)) {
            YearMonth t = requireNonNull(c.divisions().get(i).tookPlace());
            taken.add(i);
            var parts = startParts(
                    dividedBy(c, j -> c.divisions().get(j).inRecordFor(start) || taken.contains(j)), wages, start);
            BigDecimal p2 = total(parts);
            BigDecimal increase = p2.subtract(p1);
            BigDecimal amount;
            if (increase.signum() > 0) {
                BigDecimal f2 = adjustmentFactor(t.plusMonths(1), reach65).min(BigDecimal.ONE);
                amount = f1.multiply(p1).add(f2.multiply(increase));
                applicable = amount.divide(p2, MC);
            } else {
                amount = applicable.multiply(p2);
            }
            changes.put(t.plusMonths(1), new Change(amount, parts.base(), parts.first(), parts.second()));
            p1 = p2;
        }
        return changes;
    }

    /**
     * The indices of the divisions that took place from {@code from} to the month before {@code to} (empty: on), each
     * its own division under s. 55 or 55.1 (s. 46(4), (6)): in the order they took place, those of one month in the
     * request's.
     */
    private static List<Integer> inOrder(Case c, YearMonth from, @Nullable YearMonth to) {
        var order = new ArrayList<Integer>();
        for (int i = 0; i < c.divisions().size(); i++) {
            YearMonth t = c.divisions().get(i).tookPlace();
            if (t != null && !t.isBefore(from) && (to == null || t.isBefore(to))) {
                order.add(i);
            }
        }
        // Stable: one month's in the request's order.
        order.sort(Comparator.comparing(
                (Integer i) -> requireNonNull(c.divisions().get(i).tookPlace())));
        return order;
    }

    /**
     * The request's paths refused for the divisions' months, the pension first paid in {@code firstPayment} (empty: each
     * age's estimate, whose earliest is the month 60 is reached): a division takes place in its last year at the
     * earliest (s. 55.1(1)(c)(i): a death during the year apart; a divorce with no year apart); one given no month is
     * taken as before 65 and before the first payment (the owner's convention), so it's refused where its last year
     * isn't before both years.
     */
    static SortedSet<String> divisionRefusals(Case c, @Nullable YearMonth firstPayment) {
        var refused = new TreeSet<String>();
        if (c.serviceCanada() != null) {
            return refused;
        }
        YearMonth birth = YearMonth.from(c.birthDate());
        YearMonth first = firstPayment != null ? firstPayment : reaches(birth, EARLIEST_AGE);
        int latest = Math.min(reaches(birth, STANDARD_AGE).getYear(), first.getYear());
        for (int i = 0; i < c.divisions().size(); i++) {
            var d = c.divisions().get(i);
            YearMonth t = d.tookPlace();
            if (t == null ? d.to().getValue() >= latest : t.getYear() < d.to().getValue()) {
                refused.add("source.divisions[" + i + "].tookPlace");
            }
        }
        return refused;
    }

    /**
     * s. 55.2(9): the record for a benefit for {@code month}, each division that took place before it in the record
     * throughout.
     */
    static Case asFor(Case c, YearMonth month) {
        return divided(c, d -> d.inRecordFor(month));
    }

    /** The record as divided for the months from {@code from} (empty: the first) to the one before {@code to}. */
    private record Epoch(
            Case c, @Nullable YearMonth from, @Nullable YearMonth to) {
        boolean covers(YearMonth month) {
            return (from == null || !month.isBefore(from)) && (to == null || month.isBefore(to));
        }
    }

    /**
     * s. 55.2(9): every benefit for a month is worked on the record as divided by the divisions that took place before
     * it (from the month after each, "the adjusted benefit"), and none not payable without a division is paid for its
     * month or before: the record as it stands from each month a division changes it.
     */
    private static List<Epoch> epochs(Case c) {
        var from = new TreeSet<YearMonth>();
        for (var d : c.divisions()) {
            YearMonth t = d.tookPlace();
            if (t != null) {
                from.add(t.plusMonths(1));
            }
        }
        if (from.isEmpty()) {
            return List.of(new Epoch(c, null, null));
        }
        var epochs = new ArrayList<Epoch>();
        epochs.add(new Epoch(divided(c, d -> d.tookPlace() == null), null, from.first()));
        for (YearMonth m : from) {
            epochs.add(new Epoch(asFor(c, m), m, from.higher(m)));
        }
        return epochs;
    }

    /** {@link #epochs}' months, each from the record as it stands for it. */
    private static <T> List<T> byMonth(Case c, Function<Case, List<T>> each, Function<T, YearMonth> month) {
        var epochs = epochs(c);
        if (epochs.size() == 1) {
            return each.apply(c);
        }
        var out = new ArrayList<T>();
        for (var epoch : epochs) {
            for (T t : each.apply(epoch.c())) {
                if (epoch.covers(month.apply(t))) {
                    out.add(t);
                }
            }
        }
        out.sort(Comparator.comparing(month));
        return out;
    }

    /** The case with the divisions {@code kept}, each in the record throughout (s. 55.2(9): "subject to the division"). */
    private static Case divided(Case c, java.util.function.Predicate<Division> kept) {
        return dividedBy(c, i -> kept.test(c.divisions().get(i)));
    }

    /** {@link #divided} by the divisions' indices in the request: those {@code kept}. */
    private static Case dividedBy(Case c, java.util.function.IntPredicate kept) {
        var divisions = new ArrayList<Division>();
        for (int i = 0; i < c.divisions().size(); i++) {
            if (kept.test(i)) {
                divisions.add(c.divisions().get(i).withTookPlace(null));
            }
        }
        return c.toBuilder()
                .history(c.history() != null ? c.history() : c.divisions())
                .divisions(divisions)
                .build();
    }

    private record StartParts(Parts parts, boolean disabilityProtected) {}

    private static Parts startParts(Case c, Wages wages, YearMonth firstPayment) {
        return startPartsDetail(c, wages, firstPayment).parts();
    }

    /**
     * s. 46(1), (2): the retirement pension's parts at {@code firstPayment}, applying s. 46(2)'s disability-weighted
     * base protection for a former disability pension recipient when a division reduces the retirement pension
     * otherwise payable.
     */
    private static StartParts startPartsDetail(Case c, Wages wages, YearMonth firstPayment) {
        Case withRuns = payable(c, wages, firstPayment, null);
        YearMonth end = periodEnd(c, firstPayment);
        Year mpeaYear = Year.of(firstPayment.getYear());
        YearMonth contributing =
                reaches(YearMonth.from(c.birthDate()), LATEST_AGE).minusMonths(1);
        var dividedBase = base(withRuns, wages, end, mpeaYear, firstPayment, contributing);
        var divided = partsFrom(withRuns, wages, dividedBase, end, firstPayment, BASIC_NUMBER, true);
        if (withRuns.divisions().isEmpty() || dividedBase.disabled() == 0) {
            return new StartParts(divided, false);
        }
        var undivided = parts(
                withRuns.toBuilder().divisions(List.of()).build(),
                wages,
                end,
                mpeaYear,
                firstPayment,
                BASIC_NUMBER,
                true,
                contributing);
        if (total(divided).compareTo(total(undivided)) >= 0) {
            return new StartParts(divided, false);
        }
        int disabledMonths = dividedBase.disabled();
        int contributoryMonths = months(dividedBase.blocks());
        BigDecimal base = cents(undivided
                .base()
                .multiply(BigDecimal.valueOf(disabledMonths))
                .add(divided.base().multiply(BigDecimal.valueOf(contributoryMonths)))
                .divide(BigDecimal.valueOf((long) disabledMonths + contributoryMonths), MC));
        return new StartParts(new Parts(divided.mpea(), base, divided.first(), divided.second()), true);
    }

    private static BigDecimal total(Parts parts) {
        return parts.base().add(parts.first()).add(parts.second());
    }

    /**
     * The retirement pension in pay by month from its first payment to {@code until}: an entry at the first month, each
     * January, and each month a division after the start changes it in (s. 55.2(9)); each year's adjusted from the
     * start's (s. 45(2), Regulations s. 62), a change's amount taken to the cent in the start's year first.
     */
    static NavigableMap<YearMonth, BigDecimal> retirementInPay(Case c, Pension p, YearMonth until) {
        var entries = new TreeMap<YearMonth, BigDecimal>();
        Year from = indexedFrom(c, p.firstPayment());
        YearMonth first = max(p.firstPayment(), from.atMonth(1));
        for (YearMonth m = first; !m.isAfter(until); m = m.plusMonths(1)) {
            if (m.equals(first) || m.getMonthValue() == 1 || p.changes().containsKey(m)) {
                entries.put(m, adjusted(c, p.unroundedAt(m), from, Year.from(m)));
            }
        }
        return inPay(entries);
    }

    /**
     * A benefit in pay by month, as the law pays it month by month: each entry the amount for its month and each after
     * until the next; kept are the first, each January's and each that changes the amount.
     */
    static NavigableMap<YearMonth, BigDecimal> inPay(Map<YearMonth, BigDecimal> entries) {
        var kept = new TreeMap<YearMonth, BigDecimal>();
        for (var e : new TreeMap<>(entries).entrySet()) {
            var before = kept.lastEntry();
            if (before == null
                    || e.getKey().getMonthValue() == 1
                    || before.getValue().compareTo(e.getValue()) != 0) {
                kept.put(e.getKey(), e.getValue());
            }
        }
        return Collections.unmodifiableNavigableMap(kept);
    }

    /** Each year's amount from {@code first}: in its own year from it, in each later year from January. */
    static NavigableMap<YearMonth, BigDecimal> inPay(YearMonth first, Map<Year, BigDecimal> byYear) {
        var entries = new TreeMap<YearMonth, BigDecimal>();
        byYear.forEach((year, amount) -> entries.put(year.equals(Year.from(first)) ? first : year.atMonth(1), amount));
        return inPay(entries);
    }

    /**
     * The pension asked from {@code asked} as one start has it: from the month s. 70(2) deems where earlier.
     */
    static Pension oneStart(Case c, Wages wages, YearMonth asked) {
        return pension(c, wages, retirementStart(c, wages, asked, null));
    }

    /**
     * The retirement pension a survivor's pension is a share of when the contributor dies with none payable (s. 58(3),
     * (3.1), (3.4); s. 57(2)(c)(i), (3), 58(3.2)(a), (3.5)(a)), unadjusted for age: the contributory periods end with
     * the month of death (s. 49(b)(ii), 49.1(b), 49.2(b)), or the 70th birthday's if sooner; the MPEA the year of
     * death's (s. 57(3)(b), 58(3.3)(b), (3.6)(b)); the child-rearing deduction leaving at least 36 (s. 48(2)(a)(ii)).
     */
    @SuppressWarnings("SameParameterValue")
    static Parts survivorBasis(Case given, Wages wages, YearMonth death, YearMonth firstPayment) {
        // As the record stood at the death; a later division's from the month after, in the survivor's pension.
        Case c = asFor(given, death);
        YearMonth reach70 = reaches(YearMonth.from(c.birthDate()), LATEST_AGE);
        YearMonth end = death.isBefore(reach70) ? death : reach70.minusMonths(1);
        return parts(
                payable(c, wages, firstPayment, death),
                wages,
                end,
                Year.of(death.getYear()),
                death.plusMonths(1),
                SURVIVOR_MONTHS,
                true,
                end);
    }

    /**
     * s. 58(3), (3.1), (3.4), and the year whose dollars it's in: dead before the pension, {@link #survivorBasis}'s, in
     * the year of death; with the pension payable for the month of death (s. 57(2)(c)(ii), (3)(a), 58(3.2)(b),
     * (3.5)(b)), the parts on the pension's own contributory period (s. 51), in the year it became payable, the Pension
     * Index's ratio raising them from there.
     */
    static Portion portion(Case c, Wages wages, YearMonth death, YearMonth firstPayment) {
        BigDecimal estimate = c.serviceCanada();
        if (estimate != null) {
            // The planner's: an estimate can't be cut short at a death, so its pension stands.
            return new Portion(
                    indexedFrom(c, firstPayment),
                    serviceCanadaBase(c, estimate, firstPayment),
                    BigDecimal.ZERO,
                    BigDecimal.ZERO);
        }
        if (death.isBefore(firstPayment)) {
            var basis = survivorBasis(c, wages, death, firstPayment);
            return new Portion(Year.of(death.getYear()), basis.base(), basis.first(), basis.second());
        }
        var parts = parts(
                payable(c, wages, firstPayment, death),
                wages,
                periodEnd(c, firstPayment),
                Year.of(firstPayment.getYear()),
                firstPayment,
                SURVIVOR_MONTHS,
                true,
                reaches(YearMonth.from(c.birthDate()), LATEST_AGE).minusMonths(1));
        return new Portion(Year.of(firstPayment.getYear()), parts.base(), parts.first(), parts.second());
    }

    /**
     * The planner's reading of Service Canada's estimate (CppServiceCanadaEstimate): all base, a month's, grown with
     * wages from the as-of year to the year it starts, as the YMPE it follows is; a pension already started stays in
     * the as-of year's dollars. Unrounded.
     */
    private static BigDecimal serviceCanadaBase(Case c, BigDecimal estimate, YearMonth firstPayment) {
        return estimate.divide(TWELVE, MC).multiply(c.wages().between(c.asOfYear(), indexedFrom(c, firstPayment)), MC);
    }

    /** Its first payment's year, or for Service Canada's estimate the as-of year if later. */
    static Year indexedFrom(Case c, YearMonth firstPayment) {
        Year first = Year.of(firstPayment.getYear());
        return c.serviceCanada() != null && first.isBefore(c.asOfYear()) ? c.asOfYear() : first;
    }

    /** s. 49(b)(i), (iii); s. 67(3.1) sets no latest start. */
    private static YearMonth periodEnd(Case c, YearMonth firstPayment) {
        return min(
                firstPayment.minusMonths(1),
                reaches(YearMonth.from(c.birthDate()), LATEST_AGE).minusMonths(1));
    }

    /** s. 58; in {@code year}'s dollars. */
    record Portion(Year year, BigDecimal base, BigDecimal first, BigDecimal second) {}

    /**
     * The survivor's own retirement pension, as the request gives it: its parts before the adjustment (s. 58(2):
     * without regard to s. 46(3) to (6)), in indexedFrom's dollars, the adjustment factor of s. 46(3) or (3.1) at its
     * start (empty: s. 46(3.1)'s for its first payment, Regulations s. 78.3, 78.4), and each division of their own after
     * its start that reworked it, in order ({@link Rework}).
     */
    @Builder(toBuilder = true)
    record OwnPension(
            YearMonth firstPayment,
            Year indexedFrom,
            BigDecimal base,
            BigDecimal first,
            BigDecimal second,
            @Nullable BigDecimal adjustmentFactor,
            List<Rework> reworked) {
        OwnPension {
            reworked = List.copyOf(reworked);
        }

        static OwnPensionBuilder builder() {
            return new OwnPensionBuilder().reworked(List.of());
        }

        /**
         * The pension as it stands in {@code month}: the parts and factor of the last rework in force by then, else
         * the start's (s. 46(4), 55.2(9)).
         */
        OwnPension asAt(YearMonth month) {
            OwnPension standing = this;
            for (var rework : reworked) {
                if (!month.isBefore(rework.from())) {
                    standing = new OwnPension(
                            firstPayment,
                            indexedFrom,
                            rework.base(),
                            rework.first(),
                            rework.second(),
                            rework.adjustmentFactor(),
                            List.of());
                }
            }
            return standing;
        }

        /** How many reworks are in force by {@code month}: each one's first month is s. 58(3)(e)'s event. */
        long reworksBy(YearMonth month) {
            return reworked.stream().filter(r -> !month.isBefore(r.from())).count();
        }
    }

    /**
     * The survivor's own retirement pension as a division of their unadjusted pensionable earnings after its start
     * reworked it (s. 46(4), 55.2(9)): from the month after the division, its parts with the division before the
     * adjustment, in the pension's indexedFrom's dollars, and the factor s. 46(4) gives (or s. 46(3), (3.1)'s at the
     * start, where the division doesn't increase it).
     */
    record Rework(YearMonth from, BigDecimal base, BigDecimal first, BigDecimal second, BigDecimal adjustmentFactor) {
        Rework {
            requireNonNull(from);
            requireNonNull(base);
            requireNonNull(first);
            requireNonNull(second);
            requireNonNull(adjustmentFactor);
        }
    }

    /** s. 58(7), Regulations s. 54.4: written request to pay the disability pension in full. */
    record FullDisabilityRequest(
            boolean prejudicedBySurvivorsPension,
            boolean prejudicedByDisabilityPension,
            boolean toApplicantsAdvantage) {

        static FullDisabilityRequest granted() {
            return new FullDisabilityRequest(true, false, true);
        }

        boolean isGranted() {
            return prejudicedBySurvivorsPension && !prejudicedByDisabilityPension && toApplicantsAdvantage;
        }
    }

    /**
     * For the months before 2019, whether they're a survivor with dependent children (s. 42(1)) and when they're
     * disabled (s. 42(2)(a)).
     *
     * @param dependentChildrenUntil           the last month they maintain a dependent child of the contributor, from
     *                                         the death; empty: none at the death
     * @param disabled                         the months they're disabled, each run's first and last (empty last:
     *                                         still)
     * @param marriage                         their marriage to the contributor (s. 63(7), (7.1)); empty: not married
     * @param dividedWhileSeparated            s. 44.2 bars the survivor's pension
     * @param dividedWhileSeparatedIn          s. 73(3) ceases the survivor's pension with the payment for this month
     * @param disabilityPensions               their own disability pensions, in order (s. 58(6) to (7))
     * @param fullDisabilityRequest            s. 58(7) request (Regulations s. 54.4's circumstances, the applicant's
     *                                         written request, the Minister's opinion); empty: none made
     * @param postRetirementDisabilityBenefits their own post-retirement disability benefit's runs, each from its first
     *                                         payment (s. 70.01) to its last (s. 70.02), in order
     */
    @Builder(toBuilder = true)
    record Survivor(
            LocalDate birthDate,
            @Nullable OwnPension own,
            @Nullable YearMonth dependentChildrenUntil,
            List<Months> disabled,
            @Nullable Marriage marriage,
            boolean dividedWhileSeparated,
            @Nullable YearMonth dividedWhileSeparatedIn,
            List<OwnDisability> disabilityPensions,
            @Nullable FullDisabilityRequest fullDisabilityRequest,
            List<Months> postRetirementDisabilityBenefits) {
        Survivor {
            requireNonNull(birthDate);
            disabled = List.copyOf(disabled);
            disabilityPensions = List.copyOf(disabilityPensions);
            postRetirementDisabilityBenefits = List.copyOf(postRetirementDisabilityBenefits);
        }

        /** s. 73(3): effective cessation month (January 2025 or later, S.C. 2024, c. 17, s. 196(2)). */
        @Nullable
        YearMonth effectiveDividedWhileSeparatedIn() {
            return dividedWhileSeparatedIn != null && !dividedWhileSeparatedIn.isBefore(YearMonth.parse("2025-01"))
                    ? dividedWhileSeparatedIn
                    : null;
        }

        static SurvivorBuilder builder() {
            return new SurvivorBuilder()
                    .disabled(List.of())
                    .disabilityPensions(List.of())
                    .postRetirementDisabilityBenefits(List.of());
        }

        boolean fullDisabilityPension() {
            return fullDisabilityRequest != null && fullDisabilityRequest.isGranted();
        }

        /**
         * s. 58(2)(a)(i)(A)'s "is payable", month by month: in a month of a run given (the request's runs are those
         * payable).
         */
        boolean postRetirementDisabilityBenefitIn(YearMonth month) {
            return postRetirementDisabilityBenefits.stream().anyMatch(run -> run.includes(month));
        }

        boolean withDependentChildren(YearMonth month) {
            return dependentChildrenUntil != null && !month.isAfter(dependentChildrenUntil);
        }

        boolean disabledIn(YearMonth month) {
            return disabled.stream()
                    .anyMatch(d -> !month.isBefore(d.from()) && (d.to() == null || !month.isAfter(d.to())));
        }
    }

    /**
     * s. 63(7), (7.1): married on {@code date}, cohabiting from {@code cohabitedFrom} (empty: the marriage) to the
     * death; {@code survivalExpected}, the Minister satisfied of the contributor's health at the marriage.
     */
    record Marriage(LocalDate date, @Nullable LocalDate cohabitedFrom, boolean survivalExpected) {

        /**
         * s. 63(7): the contributor dies within one year after the marriage and the Minister isn't satisfied; (7.1):
         * unless the periods cohabited during it ((a), from the later of the marriage and the start of living together,
         * to the death) and in a conjugal relationship immediately before it ((b), from that start to the marriage)
         * add up to a year or more. Unbroken, the two run from the start to the death. A year is twelve consecutive
         * months (Interpretation Act s. 37(1)); twelve months after a day run from the next to the same-numbered day,
         * or the month's last (s. 28): the anniversary is within the year after the marriage. (7.1)'s are periods
         * "during which" they cohabited, not months after a day, so their first day counts: a cohabitation begun on a
         * day is a year on the day before its anniversary (twelve months after the day before it began).
         */
        boolean barsSurvivorPension(LocalDate died) {
            boolean withinYear = !died.isAfter(date.plusYears(1));
            LocalDate during = cohabitedFrom == null || cohabitedFrom.isBefore(date) ? date : cohabitedFrom;
            LocalDate before = cohabitedFrom != null && cohabitedFrom.isBefore(date) ? cohabitedFrom : during;
            // (b)'s period ends where (a)'s begins, so the aggregate is the one period from before to the death.
            boolean yearOrMore = !died.isBefore(before.minusDays(1).plusYears(1));
            return withinYear && !survivalExpected && !yearOrMore;
        }
    }

    /**
     * A division of unadjusted pensionable earnings (s. 55, 55.1) for the years {@code from} to {@code to}, those of
     * the period of cohabitation (Regulations s. 78.1(1): from the year of the marriage or of starting to cohabit, none
     * in the year of the divorce or of starting to live apart), with the other person's earnings, birth date, the first
     * month their retirement pension was payable (empty: none) and their disabilities, and the month it took place in
     * (s. 46(6), Regulations s. 54.2(1): the month the judgment's information or the application is received; the
     * earnings attributed and the benefits adjusted from the month after, s. 55.2(9), Regulations s. 54.2(2)). Empty:
     * the request's convention (the owner's, 2026-12-11), not the law's: before the contributor reached 65 and before
     * the first payment, in the record throughout.
     */
    record Division(
            Year from,
            Year to,
            LocalDate spouseBirthDate,
            Map<Year, BigDecimal> spouseEarnings,
            @Nullable YearMonth spousePensionFrom,
            List<Disabled> spouseDisabilities,
            @Nullable YearMonth tookPlace) {
        Division {
            requireNonNull(from);
            requireNonNull(to);
            requireNonNull(spouseBirthDate);
            spouseEarnings = Map.copyOf(spouseEarnings);
            spouseDisabilities = List.copyOf(spouseDisabilities);
        }

        Division withTookPlace(@Nullable YearMonth month) {
            return new Division(
                    from, to, spouseBirthDate, spouseEarnings, spousePensionFrom, spouseDisabilities, month);
        }

        /** Its earnings attributed for a benefit for {@code month}: from the month after it took place, s. 55.2(9). */
        boolean inRecordFor(YearMonth month) {
            return tookPlace == null || tookPlace.isBefore(month);
        }

        /** The spouse's months a disability pension was payable for: after the one deemed, to {@code ceases}. */
        boolean spouseExcluded(YearMonth month) {
            return spouseDisabilities.stream()
                    .anyMatch(d -> month.isAfter(d.deemed()) && (d.ceases() == null || !month.isAfter(d.ceases())));
        }
    }

    /** A run of months, {@code to} included; empty {@code to}: still. */
    record Months(YearMonth from, @Nullable YearMonth to) {
        Months {
            requireNonNull(from);
        }

        boolean includes(YearMonth month) {
            return !month.isBefore(from) && (to == null || !month.isAfter(to));
        }
    }

    /**
     * A disability (s. 42(2)): the month deemed disabled ((b)), the month s. 51.3 deems for s. 51.1 and 51.2 (the same
     * unless the application came more than 15 months after it), which s. 44(1)(b)(ii) and (h)(ii) read too, the month
     * the contributor ceases to be disabled (s. 70(1)(a); empty: not before 65) and the month the application was made
     * (empty: the month deemed).
     */
    record Disabled(
            YearMonth deemed,
            YearMonth became,
            @Nullable YearMonth ceases,
            @Nullable YearMonth applied) {
        Disabled {
            requireNonNull(deemed);
            requireNonNull(became);
        }

        static Disabled of(YearMonth deemed, @Nullable YearMonth ceases) {
            return new Disabled(deemed, deemed, ceases, null);
        }

        YearMonth application() {
            return applied != null ? applied : deemed;
        }
    }

    /**
     * A disability pension payable from {@code first} to {@code last}: the months after the one deemed disabled to the
     * last are those excluded by reason of disability (s. 49(c), 12(1)(b)).
     */
    record Run(YearMonth deemed, YearMonth became, YearMonth first, YearMonth last) {
        Run {
            requireNonNull(deemed);
            requireNonNull(became);
            requireNonNull(first);
            requireNonNull(last);
        }

        boolean excludes(YearMonth month) {
            return month.isAfter(deemed) && !month.isAfter(last);
        }
    }

    /**
     * The survivor's own disability pension (s. 56) as the request gives it: deemed disabled in {@code deemed}, paid
     * from {@code first} to {@code last}, its flat rate (s. 56(2)) and the retirement pension's parts it's 75% of (s.
     * 56(3), (3.1), (3.2)), in the dollars of {@code first}'s year.
     */
    @Builder(toBuilder = true)
    record OwnDisability(
            YearMonth deemed,
            YearMonth first,
            YearMonth last,
            BigDecimal flatRate,
            BigDecimal base,
            BigDecimal firstAdditional,
            BigDecimal secondAdditional) {
        OwnDisability {
            requireNonNull(deemed);
            requireNonNull(first);
            requireNonNull(last);
        }

        /** s. 56(1), to the cent. */
        BigDecimal monthly() {
            return cents(flatRate.add(DISABILITY_RETIREMENT_SHARE.multiply(
                    base.add(firstAdditional).add(secondAdditional), MC)));
        }
    }

    /**
     * A month of the survivor's pension, the survivor's own disability pension then payable (s. 58(6) to (7); 0 without
     * one), s. 46(5)(a)'s reduction of the survivor's pension (0 without an own retirement pension payable) and the
     * survivor's own retirement pension payable for the month, s. 46(5) applied (0 before its first payment).
     */
    record SurvivorPayment(
            YearMonth month,
            BigDecimal monthly,
            BigDecimal disability,
            BigDecimal reduction,
            BigDecimal retirementPension) {
        SurvivorPayment(YearMonth month, BigDecimal monthly) {
            this(month, monthly, cents(BigDecimal.ZERO));
        }

        SurvivorPayment(YearMonth month, BigDecimal monthly, BigDecimal disability) {
            this(month, monthly, disability, cents(BigDecimal.ZERO), cents(BigDecimal.ZERO));
        }

        SurvivorPayment with(BigDecimal monthly, BigDecimal disability) {
            return new SurvivorPayment(month, monthly, disability, reduction, retirementPension);
        }
    }

    /**
     * s. 44(1)(d), 58(1), (2), each month from the one after the death to {@code until} (s. 2(2)'s 65). With the
     * survivor's own pension under s. 58(2)(a), (c), the base's ceiling is one year's MPEA (the later of the year first
     * qualified, {@link #firstQualified}, and the year the own pension commenced), {@link #ceiling}'s from it, the own
     * parts each adjusted from the year given ({@link #ownPart}); an amount the survivor's own base already passes adds
     * nothing; the flat rate is whole under 65. Under (b) and (d): under 65 only the base
     * portion with the flat rate, to the amount bringing their whole own pension to the ceiling; from 65 the base
     * portion to the amount bringing their own base to it, the additional portions (s. 58(3.1), (3.4)) at 60% whole.
     */
    static List<SurvivorPayment> survivorPension(
            Case c, Wages wages, LocalDate died, YearMonth asked, Survivor survivor, YearMonth until) {
        return byMonth(c, on -> survivorPensionOn(on, wages, died, asked, survivor, until), SurvivorPayment::month);
    }

    private static List<SurvivorPayment> survivorPensionOn(
            Case c, Wages wages, LocalDate died, YearMonth asked, Survivor survivor, YearMonth until) {
        YearMonth death = YearMonth.from(died);
        YearMonth firstPayment = retirementStart(c, wages, asked, death);
        YearMonth dividedIn = survivor.effectiveDividedWhileSeparatedIn();
        if (!survivorQualification(c, wages, death, firstPayment).qualifies()
                || (survivor.marriage() != null && survivor.marriage().barsSurvivorPension(died))
                || survivor.dividedWhileSeparated()
                || (dividedIn != null && !dividedIn.isAfter(death))) {
            return List.of();
        }
        YearMonth lastMonth = dividedIn != null && dividedIn.isBefore(until) ? dividedIn : until;
        var portion = portion(c, wages, death, firstPayment);
        YearMonth reach65 = reaches(YearMonth.from(survivor.birthDate()), STANDARD_AGE);
        var own = survivor.own();
        var payments = new ArrayList<SurvivorPayment>();
        // s. 58(1)'s amount for each month, as if no retirement pension were payable (s. 46(5)'s "full amount").
        var full = new ArrayList<BigDecimal>();
        List<Object> lastEvent = null;
        for (YearMonth month = death.plusMonths(1); !month.isAfter(lastMonth); month = month.plusMonths(1)) {
            Year year = Year.of(month.getYear());
            boolean older = !month.isBefore(reach65);
            // s. 58(3): the portions are raised from the year of death for the months from an event (a) to (e) (the
            // pension's start, 65, the own pension's start, a disability, a rework of the own pension); in a later year
            // with none the amount in pay is adjusted as every benefit is (s. 45(2), Regulations s. 62: the ratio to
            // three decimals, the amount to the cent). (e)'s month "the survivor has had an adjustment ... pursuant to
            // subsection 55.2(9)" is read as the first one the reworked pension is paid for, the month after the
            // division (s. 55.2(9): "paid effective the month following"), not the division's own.
            List<Object> event = List.of(
                    older,
                    own != null && !month.isBefore(own.firstPayment()),
                    !month.isBefore(SURVIVOR_PENSION_FOR_ALL) || older || payableBefore2019(survivor, death, month),
                    month.isBefore(SURVIVOR_PENSION_FOR_ALL) && !older ? monthsUnder45(survivor, death, month) : 0L,
                    own == null ? 0L : own.reworksBy(month));
            if (event.equals(lastEvent)) {
                SurvivorPayment before = payments.getLast();
                Year was = Year.of(before.month().getYear());
                BigDecimal ratio = Planner.pensionIndex(c, portion.year(), year)
                        .divide(Planner.pensionIndex(c, portion.year(), was), MC)
                        // The quotient of two indexes can put an exact half a hair under it: within 10⁻¹² is exact.
                        .setScale(12, RoundingMode.HALF_UP)
                        .setScale(3, RoundingMode.HALF_UP);
                payments.add(new SurvivorPayment(
                        month,
                        was.equals(year)
                                ? before.monthly()
                                : cents(before.monthly().multiply(ratio))));
                full.add(
                        was.equals(year) ? full.getLast() : cents(full.getLast().multiply(ratio)));
                continue;
            }
            lastEvent = event;
            BigDecimal rate = older ? SURVIVOR_65_RATE : SURVIVOR_UNDER_65_RATE;
            BigDecimal index = Planner.pensionIndex(c, portion.year(), year);
            // s. 58(3): each portion raised is an amount of its own, to the cent (Regulations s. 62(2)), as ESDC's
            // maximums for a survivor's pension begun in January are.
            BigDecimal base = cents(portion.base().multiply(index, MC)).multiply(rate, MC);
            BigDecimal first = cents(portion.first().multiply(index, MC)).multiply(rate, MC);
            BigDecimal second = cents(portion.second().multiply(index, MC)).multiply(rate, MC);
            BigDecimal flat = older ? BigDecimal.ZERO : Planner.flatRate(c, year);
            boolean ownPayable = own != null && !month.isBefore(own.firstPayment());
            if (month.isBefore(SURVIVOR_PENSION_FOR_ALL) && !older && !payableBefore2019(survivor, death, month)) {
                payments.add(new SurvivorPayment(month, cents(BigDecimal.ZERO)));
                full.add(cents(BigDecimal.ZERO));
                continue;
            }
            // s. 58(1)(a)(ii): reduced for age before 2019, under 65.
            BigDecimal kept = month.isBefore(SURVIVOR_PENSION_FOR_ALL) && !older
                    ? BigDecimal.ONE
                            .subtract(BigDecimal.valueOf(monthsUnder45(survivor, death, month))
                                    .divide(BigDecimal.valueOf(120), MC))
                            .max(BigDecimal.ZERO)
                    : BigDecimal.ONE;
            // Each part's share to the cent, as ESDC's maximums are its parts' (published/cpp-estimate): the Act rounds
            // no initial amount, and the parts are amounts of their own (s. 58(1)(a)(ii)(A) to (C)).
            BigDecimal withoutOwn = cents(base.multiply(kept, MC))
                    .add(cents(first.multiply(kept, MC)))
                    .add(cents(second.multiply(kept, MC)))
                    .add(flat);
            full.add(withoutOwn);
            if (!ownPayable) {
                payments.add(new SurvivorPayment(month, withoutOwn));
                continue;
            }
            base = cents(base);
            first = cents(first);
            second = cents(second);
            BigDecimal amount;
            // s. 58(2) combines it with the own pension's parts as they stand in the month (s. 55.2(9)).
            var standing = own.asAt(month);
            if (standing.base().add(standing.first()).add(standing.second()).signum() > 0) {
                BigDecimal ownBase = ownPart(c, standing.base(), own.indexedFrom(), year);
                BigDecimal ownFirst = ownPart(c, standing.first(), own.indexedFrom(), year);
                BigDecimal ownSecond = ownPart(c, standing.second(), own.indexedFrom(), year);
                Year ceilingYear = Year.of(Math.max(
                        firstQualified(survivor, death).getYear(),
                        own.firstPayment().getYear()));
                boolean offsetPension = !own.firstPayment().isBefore(OWN_PENSION_OFFSET_FROM)
                        && (!older || survivor.birthDate().getYear() >= OWN_PENSION_OFFSET_BORN_FROM);
                if (offsetPension) {
                    BigDecimal ceiling = ceiling(c, mpea(survivor.birthDate(), wages, ceilingYear), ceilingYear, year);
                    amount = offset(base, ownBase)
                            .min(ceiling.subtract(ownBase))
                            .max(BigDecimal.ZERO)
                            .add(offset(first, ownFirst))
                            .add(offset(second, ownSecond));
                } else {
                    BigDecimal ceiling = ceiling(c, oldCeilingAverage(wages, ceilingYear), ceilingYear, year);
                    amount = older
                            ? base.min(ceiling.subtract(ownBase))
                                    .max(BigDecimal.ZERO)
                                    .add(first)
                                    .add(second)
                            : base.min(ceiling.subtract(ownPart(
                                            c,
                                            standing.base()
                                                    .add(standing.first())
                                                    .add(standing.second()),
                                            own.indexedFrom(),
                                            year)))
                                    .max(BigDecimal.ZERO);
                }
            } else {
                amount = base.add(first).add(second);
            }
            payments.add(new SurvivorPayment(month, cents(amount.add(flat))));
        }
        for (int i = 0; i < payments.size(); i++) {
            var p = payments.get(i);
            BigDecimal paid = p.monthly().add(postRetirementDisabilityExcess(c, survivor, reach65, p.month()));
            BigDecimal reduction = reduction(survivor, p.month(), full.get(i), paid);
            payments.set(
                    i,
                    new SurvivorPayment(
                            p.month(),
                            paid,
                            cents(BigDecimal.ZERO),
                            reduction,
                            ownRetirementPension(c, survivor, reach65, p.month(), reduction)));
        }
        for (var disability : survivor.disabilityPensions()) {
            withDisabilityPension(c, wages, death, portion, survivor, disability, payments);
        }
        return payments;
    }

    /**
     * s. 46(5)(a), "the amount by which the survivor's pension has been reduced" from "its full amount under subsection
     * 58(2)": the whole of s. 58(1)'s amount for the month ({@code full}) less s. 58(2)'s ({@code paid}, a
     * post-retirement disability benefit's excess included), not below nil, in each month an own retirement pension is
     * payable. "Receives" a survivor's pension is read to take in a month s. 58(2) brings to nil: the condition is the
     * reduction itself.
     */
    private static BigDecimal reduction(Survivor survivor, YearMonth month, BigDecimal full, BigDecimal paid) {
        var own = survivor.own();
        if (own == null || month.isBefore(own.firstPayment())) {
            return cents(BigDecimal.ZERO);
        }
        return full.subtract(paid).max(BigDecimal.ZERO).setScale(2, RoundingMode.UNNECESSARY);
    }

    /**
     * s. 46(1), (3.1), (5), 45(2): the survivor's own retirement pension for the month. A downward factor applies to
     * the basic amount less the reduction times the ratio of the Pension Index for the year the pension commenced to
     * the month's year's, at most the basic amount; a factor of 1 or more to the whole. The ratio is not s. 45(2)'s, so
     * it isn't rounded; the request gives the basic amount in indexedFrom's dollars, so that year stands in for the
     * commencement's. The amount is then to the cent and adjusted from that year (s. 45(2)). The basic amount and the
     * factor are the pension's as it stands in the month ("at that time"), a rework's from its first month.
     */
    private static BigDecimal ownRetirementPension(
            Case c, Survivor survivor, YearMonth reach65, YearMonth month, BigDecimal reduction) {
        var own = survivor.own();
        if (own == null || month.isBefore(own.firstPayment())) {
            return cents(BigDecimal.ZERO);
        }
        Year year = Year.of(month.getYear());
        var standing = own.asAt(month);
        BigDecimal basic = standing.base().add(standing.first()).add(standing.second());
        BigDecimal factor = standing.adjustmentFactor() != null
                ? standing.adjustmentFactor()
                : adjustmentFactor(own.firstPayment(), reach65);
        BigDecimal reduced = reduction
                .divide(Planner.pensionIndex(c, own.indexedFrom(), year), MC)
                .min(basic);
        BigDecimal amount = factor.compareTo(BigDecimal.ONE) < 0
                ? basic.subtract(reduced).multiply(factor, MC).add(reduced)
                : basic.multiply(factor, MC);
        return cents(ownPart(c, cents(amount), own.indexedFrom(), year));
    }

    /** The survivor's place in the estimate's request, where its refusals are reported. */
    private static final String SURVIVOR_PATH = "starts.death.survivor.";

    /**
     * What the law refuses of the survivor's own factor and post-retirement disability benefit, by the field's path.
     * The factor: above the most any of s. 46(3), (3.1), (4) gives ({@link CppLaw#MOST_ADJUSTMENT_FACTOR}). A run: with no retirement pension, or from before its first payment
     * (s. 44(1)(h): "a beneficiary of a retirement pension"); from before February 2019 (s. 70.01: the month next
     * following one after December 2018 at the earliest); to after the month of reaching 65 (s. 70.02(b), s. 2(2)).
     * What no law gives (a factor of 0 or less, a run ending before it starts, runs out of order) is the request's shape,
     * validation's alone, and not drawn.
     */
    static SortedSet<String> survivorRefusals(Survivor survivor) {
        var refused = new TreeSet<String>();
        var own = survivor.own();
        if (own != null
                && own.adjustmentFactor() != null
                && own.adjustmentFactor().compareTo(MOST_ADJUSTMENT_FACTOR) > 0) {
            refused.add(SURVIVOR_PATH + "retirementPension.adjustmentFactor");
        }
        YearMonth reach65 = reaches(YearMonth.from(survivor.birthDate()), STANDARD_AGE);
        var runs = survivor.postRetirementDisabilityBenefits();
        for (int i = 0; i < runs.size(); i++) {
            var run = runs.get(i);
            String path = SURVIVOR_PATH + "postRetirementDisabilityBenefits[" + i + "].";
            if (own == null
                    || run.from().isBefore(own.firstPayment())
                    || run.from().isBefore(POST_RETIREMENT_DISABILITY_FROM.plusMonths(1))) {
                refused.add(path + "firstPayment");
            }
            if (requireNonNull(run.to()).isAfter(reach65)) {
                refused.add(path + "lastPayment");
            }
        }
        return refused;
    }

    /**
     * s. 58(2)(a)(i)(A): under 65, beside an own pension commenced after 1997, in a month a post-retirement disability
     * benefit is payable, the greater of it and the flat rate in the flat rate's place: the benefit's excess (s. 59.2,
     * the month's year's) over the year's flat rate added to what the survivor's pension is without it. The benefit's
     * start or end is none of s. 58(3)(a) to (e)'s events, so the rest is as it was.
     */
    private static BigDecimal postRetirementDisabilityExcess(
            Case c, Survivor survivor, YearMonth reach65, YearMonth month) {
        var own = survivor.own();
        if (own == null
                || month.isBefore(own.firstPayment())
                || own.firstPayment().isBefore(OWN_PENSION_OFFSET_FROM)
                || !month.isBefore(reach65)
                || !survivor.postRetirementDisabilityBenefitIn(month)) {
            return BigDecimal.ZERO;
        }
        Year year = Year.of(month.getYear());
        return Planner.postRetirementDisabilityBenefit(c, year)
                .subtract(Planner.flatRate(c, year))
                .max(BigDecimal.ZERO);
    }

    /**
     * s. 58(6) to (7): the survivor's own disability pension in the months it's payable among the survivor's pension's.
     * The year "the survivor's pension or the disability pension commenced to be payable, whichever is the later" is
     * that of the first month both are. Each part under (6) is the survivor's pension's with only that part (s. 58(3)'s
     * portion raised to the year, at 37.5%, before 2019 reduced for age, to the cent) against the disability pension's
     * with only it (75% of it, adjusted as a benefit from its first year); the ceiling's MPEA is that year's,
     * unadjusted in it. Under (7) the disability pension is paid in full and the survivor's pension is what brings the
     * two to (6)'s aggregate. Each later year's is that year's adjusted as a benefit is (s. 45(2)); in a month the
     * survivor's pension pays nothing the disability pension is paid in full.
     */
    private static void withDisabilityPension(
            Case c,
            Wages wages,
            YearMonth death,
            Portion portion,
            Survivor survivor,
            OwnDisability disability,
            List<SurvivorPayment> payments) {
        Year commenced = Year.of(disability.first().getYear());
        BigDecimal fullMonthly = disability.monthly();
        SurvivorPayment both = payments.stream()
                .filter(p -> !p.month().isBefore(disability.first())
                        && !p.month().isAfter(disability.last())
                        && p.monthly().signum() > 0)
                .findFirst()
                .orElse(null);
        Year from = both == null ? commenced : Year.of(both.month().getYear());
        BigDecimal combined = BigDecimal.ZERO;
        boolean full = false;
        if (both != null) {
            BigDecimal index = Planner.pensionIndex(c, portion.year(), from);
            BigDecimal kept = BigDecimal.ONE;
            if (both.month().isBefore(SURVIVOR_PENSION_FOR_ALL)) {
                kept = BigDecimal.ONE
                        .subtract(BigDecimal.valueOf(monthsUnder45(survivor, death, both.month()))
                                .divide(BigDecimal.valueOf(120), MC))
                        .max(BigDecimal.ZERO);
            }
            BigDecimal spBase = survivorsPart(portion.base(), index, kept);
            BigDecimal spFirst = survivorsPart(portion.first(), index, kept);
            BigDecimal spSecond = survivorsPart(portion.second(), index, kept);
            BigDecimal spFlat = Planner.flatRate(c, from);
            BigDecimal dpFlat = adjusted(c, disability.flatRate(), commenced, from);
            BigDecimal dpBase = disabilityPart(c, disability.base(), commenced, from);
            BigDecimal dpFirst = disabilityPart(c, disability.firstAdditional(), commenced, from);
            BigDecimal dpSecond = disabilityPart(c, disability.secondAdditional(), commenced, from);
            BigDecimal fullThen = adjusted(c, fullMonthly, commenced, from);
            BigDecimal aggregate;
            if (!death.isBefore(DISABILITY_COMBINED_FROM)
                    || !disability.deemed().isBefore(DISABILITY_COMBINED_FROM)) {
                BigDecimal ceiling = DISABILITY_COMBINED_CEILING_SHARE
                        .multiply(BASE_RATE, MC)
                        .multiply(mpea(survivor.birthDate(), wages, from), MC)
                        .divide(TWELVE, MC);
                aggregate = spFlat.max(dpFlat)
                        .add(greaterAndShare(spBase, dpBase).min(ceiling))
                        .add(greaterAndShare(spFirst, dpFirst))
                        .add(greaterAndShare(spSecond, dpSecond))
                        .max(fullThen);
                full = survivor.fullDisabilityPension();
            } else {
                BigDecimal ceiling =
                        BASE_RATE.multiply(oldCeilingAverage(wages, from), MC).divide(TWELVE, MC);
                BigDecimal dpEarnings = disabilityPart(
                        c,
                        disability.base().add(disability.firstAdditional()).add(disability.secondAdditional()),
                        commenced,
                        from);
                aggregate = spFlat.max(dpFlat)
                        .add(spBase.add(spFirst).add(spSecond).add(dpEarnings).min(ceiling));
            }
            combined =
                    cents(aggregate.subtract(full ? fullThen : both.monthly()).max(BigDecimal.ZERO));
        }
        for (int i = 0; i < payments.size(); i++) {
            var p = payments.get(i);
            if (p.month().isBefore(disability.first()) || p.month().isAfter(disability.last())) {
                continue;
            }
            Year year = Year.of(p.month().getYear());
            BigDecimal inFull = adjusted(c, fullMonthly, commenced, year);
            if (both == null || p.month().isBefore(both.month()) || p.monthly().signum() == 0) {
                payments.set(i, p.with(p.monthly(), inFull));
            } else if (full) {
                payments.set(i, p.with(adjusted(c, combined, from, year), inFull));
            } else {
                payments.set(i, p.with(p.monthly(), adjusted(c, combined, from, year)));
            }
        }
    }

    /** s. 58(1)(a)(ii), (a.1)(ii) with only the part, to the cent. */
    private static BigDecimal survivorsPart(BigDecimal part, BigDecimal index, BigDecimal kept) {
        return cents(cents(part.multiply(index, MC))
                .multiply(SURVIVOR_UNDER_65_RATE, MC)
                .multiply(kept, MC));
    }

    /** s. 56(1)(b), adjusted as a benefit from the year it commenced to {@code year}. */
    private static BigDecimal disabilityPart(Case c, BigDecimal part, Year commenced, Year year) {
        return adjusted(c, DISABILITY_RETIREMENT_SHARE.multiply(part, MC), commenced, year);
    }

    /** s. 58(6)(a)(ii)(A), (b), (c). */
    private static BigDecimal greaterAndShare(BigDecimal survivors, BigDecimal disability) {
        return survivors.max(disability).add(DISABILITY_COMBINED_LESSER_SHARE.multiply(survivors.min(disability), MC));
    }

    /**
     * s. 58(9): the month after the first the survivor met s. 44(1)(d)'s criteria (the contributor's qualifying period
     * is the case's, checked before). After 2018, (ii): the death's month, or January 2019 for an earlier death. Before,
     * (i): the death's month where (A) or (B)(I), (II) hold then, else the first month disabled ((III)) or of having
     * reached 65 (s. 2(2)), whichever comes first. The application (s. 60) and the bars of s. 44.2 and 63(7) are no
     * criteria of s. 44(1). For a survivor reaching 65 before 2019 this is the month after the first one paid (s.
     * 72(a)(iii), s. 2(2) excepting it): a December's birthday-month-after puts the year qualified after the year paid.
     */
    static YearMonth firstQualified(Survivor survivor, YearMonth death) {
        return criteriaFirstMet(survivor, death).plusMonths(1);
    }

    private static YearMonth criteriaFirstMet(Survivor survivor, YearMonth death) {
        if (!death.isBefore(SURVIVOR_PENSION_FOR_ALL)) {
            return death;
        }
        YearMonth birthMonth = YearMonth.from(survivor.birthDate());
        YearMonth reach65 = reaches(birthMonth, STANDARD_AGE);
        if (!death.isBefore(reach65)
                || !death.isBefore(reaches(birthMonth, SURVIVOR_LEAST_AGE))
                || survivor.withDependentChildren(death)) {
            return death;
        }
        YearMonth latest = min(reach65, SURVIVOR_PENSION_FOR_ALL);
        for (YearMonth month = death; month.isBefore(latest); month = month.plusMonths(1)) {
            if (survivor.disabledIn(month)) {
                return month;
            }
        }
        return latest;
    }

    /**
     * s. 44(1)(d)(i)(B), before 2019 (s. 2(2)'s 35); (III)'s disabled is in the month paid, and s. 72(a)(ii) pays from
     * the month after the one they became a survivor who is disabled (the death's, disabled then), the month s. 58(9)
     * has them first qualified. s. 72 sets the one commencement: a later spell after a recovery is paid from its first
     * month.
     */
    private static boolean payableBefore2019(Survivor survivor, YearMonth death, YearMonth month) {
        YearMonth reach35 = reaches(YearMonth.from(survivor.birthDate()), SURVIVOR_LEAST_AGE);
        return !death.isBefore(reach35)
                || survivor.withDependentChildren(death)
                || (survivor.disabledIn(month) && !month.isBefore(firstQualified(survivor, death)));
    }

    /**
     * s. 58(1)(a)(ii): the reductions added, the second one for each time the survivor ceases to be (iii) or (iv), with
     * no "unless".
     */
    private static long monthsUnder45(Survivor survivor, YearMonth death, YearMonth month) {
        YearMonth reach45 = reaches(YearMonth.from(survivor.birthDate()), SURVIVOR_UNREDUCED_AGE);
        long months = 0;
        if (!survivor.withDependentChildren(death) && !survivor.disabledIn(month)) {
            months += Math.max(0, death.until(reach45, ChronoUnit.MONTHS));
        }
        for (YearMonth m = death.plusMonths(1); !m.isAfter(month); m = m.plusMonths(1)) {
            YearMonth before = m.minusMonths(1);
            boolean ceasesWithChildren = survivor.withDependentChildren(before)
                    && !survivor.withDependentChildren(m)
                    && !survivor.disabledIn(m);
            boolean ceasesDisabled =
                    survivor.disabledIn(before) && !survivor.disabledIn(m) && !survivor.withDependentChildren(m);
            if (ceasesWithChildren || ceasesDisabled) {
                months += Math.max(0, m.until(reach45, ChronoUnit.MONTHS));
            }
        }
        return months;
    }

    /** s. 58(2)(b)(ii)(B), (d)(i)(B). */
    private static BigDecimal oldCeilingAverage(Wages wages, Year year) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i <= OLD_CEILING_PRECEDING_YEARS; i++) {
            sum = sum.add(wages.ympe(year.minusYears(i)));
        }
        return sum.divide(BigDecimal.valueOf(OLD_CEILING_PRECEDING_YEARS + 1L), MC);
    }

    /**
     * s. 58(2): a part of the survivor's own pension "adjusted in accordance with subsection 45(2)", as given in
     * {@code given}'s dollars, adjusted year by year to {@code year} (Regulations s. 62). A year before the one it's
     * given in has it deflated by the Pension Index, unrounded: the planner's, for an estimate of a later year.
     */
    private static BigDecimal ownPart(Case c, BigDecimal part, Year given, Year year) {
        return year.isBefore(given)
                ? part.multiply(Planner.pensionIndex(c, given, year), MC)
                : adjusted(c, part, given, year);
    }

    /**
     * s. 58(2): "a benefit of 25% of 1/12 of" {@code average} "adjusted in accordance with subsection 45(2) as if the
     * benefit had commenced to be payable in" {@code commenced}: unrounded in that year (the Act rounds no basic
     * amount, Regulations s. 62(1)(a) only each adjustment's product), then adjusted year by year. A month before that
     * year (a survivor qualifying the month after the first one paid, {@link #firstQualified}) has it taken back by the
     * Pension Index, unrounded, as {@link #ownPart}: s. 45(2) runs only forward.
     */
    private static BigDecimal ceiling(Case c, BigDecimal average, Year commenced, Year year) {
        BigDecimal benefit = BASE_RATE.multiply(average, MC).divide(TWELVE, MC);
        return year.isBefore(commenced)
                ? benefit.multiply(Planner.pensionIndex(c, commenced, year), MC)
                : adjustedUnrounded(c, benefit, commenced, year);
    }

    /** s. 58(2): C − D. */
    private static BigDecimal offset(BigDecimal portion, BigDecimal own) {
        return portion.subtract(portion.multiply(OWN_PENSION_OFFSET, MC).min(own.multiply(OWN_PENSION_OFFSET, MC)));
    }

    /** From its first payment to {@code until}; s. 68: none after the death's, none for a death before the first. */
    static List<Year> yearsInPay(Case c, YearMonth asked, YearMonth death, YearMonth until) {
        YearMonth firstPayment = retirementStart(c, Wages.of(c), asked, death);
        YearMonth last = min(death, until);
        var years = new ArrayList<Year>();
        for (int year = indexedFrom(c, firstPayment).getValue();
                !last.isBefore(firstPayment) && year <= last.getYear();
                year++) {
            years.add(Year.of(year));
        }
        return years;
    }

    /**
     * The other spouse in an assignment (s. 65.1): a contributor on their own case (its growth the contributor's); or,
     * with no case, one who has never contributed (s. 65.1(7)(a)), until contributorFrom. No death: not by the end.
     * {@code election}: the month a contributor makes an election to stop in (s. 12(1)(c)(ii)); empty: none.
     */
    @Builder(toBuilder = true)
    record Spouse(
            LocalDate birthDate,
            @Nullable Case record,
            @Nullable YearMonth firstPayment,
            @Nullable YearMonth contributorFrom,
            @Nullable YearMonth death,
            @Nullable YearMonth election) {
        Spouse {
            requireNonNull(birthDate);
        }
    }

    /**
     * @param cohabitedFrom   the month of the marriage or of starting to cohabit; empty: throughout the joint
     *                        contributory period
     * @param livingApartFrom the month they commence to live separate and apart; empty: none
     * @param divorced        empty: none
     */
    @Builder(toBuilder = true)
    record Sharing(
            YearMonth approved,
            @Nullable YearMonth cohabitedFrom,
            @Nullable YearMonth livingApartFrom,
            @Nullable YearMonth divorced) {
        Sharing {
            requireNonNull(approved);
        }
    }

    /** s. 65.1(9)(a), (b), (c). */
    record Portions(BigDecimal base, BigDecimal first, BigDecimal second) {
        static final Portions NONE = new Portions(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        BigDecimal total() {
            return base.add(first).add(second);
        }
    }

    record AssignedMonth(
            YearMonth month,
            Portions toSpouse,
            Portions toContributor,
            BigDecimal contributorPaid,
            BigDecimal spousePaid) {}

    /**
     * @param ceases the month it ceases with (s. 65.1(11)); empty: no end given
     * @param months each month from the one it commences with to the one it ceases with or {@code until}
     */
    record Assignment(
            int joint,
            int firstJoint,
            int secondJoint,
            int cohabitation,
            YearMonth commences,
            @Nullable YearMonth ceases,
            @Nullable Pension spousePension,
            List<AssignedMonth> months) {}

    /**
     * Pension sharing (CPP Act s. 65.1, (6) and (7) where a pension is payable to both; Regulations s. 78.2), the
     * contributor dead in {@code death} (empty: not by {@code until}). (9)'s parts are before the start-age adjustment
     * (s. 46(3.1) is not named), each raised every January as s. 45(2) and Regulations s. 62 adjust a benefit. The
     * period of cohabitation "does not include any months that are not within their joint contributory period"
     * (Regulations s. 78.2): the first, the one (8) defines by that name; so for the additional parts its months can
     * pass their periods', and the portion half the part and more, as the text has it. s. 65.1(1) assigns "a portion of
     * a contributor's retirement pension": what's assigned of a month's pension is at most that pension.
     */
    static Assignment assignment(
            Case c, YearMonth asked, @Nullable YearMonth death, Spouse spouse, Sharing sharing, YearMonth until) {
        var wages = Wages.of(c);
        YearMonth firstPayment = retirementStart(c, wages, asked, death);
        var own = pension(c, wages, firstPayment);
        // s. 12(1): the spouse's months received are read as their own pension reads them, an election included.
        Case other = spouse.record() == null ? null : contributory(spouse.record(), spouse.election(), spouse.death());
        YearMonth spouseFirst = other == null
                ? null
                : retirementStart(other, Wages.of(other), requireNonNull(spouse.firstPayment()), spouse.death());
        var spousePension = other == null ? null : pension(other, Wages.of(other), requireNonNull(spouseFirst));

        YearMonth elder18 = min(
                reaches(YearMonth.from(c.birthDate()), CONTRIBUTORY_AGE),
                reaches(YearMonth.from(spouse.birthDate()), CONTRIBUTORY_AGE));
        YearMonth jointFrom = max(CONTRIBUTORY_PERIOD_START, elder18);
        YearMonth firstFrom = max(FIRST_ADDITIONAL_START, elder18);
        YearMonth secondFrom = max(SECOND_ADDITIONAL_START, elder18);
        YearMonth ownEnd = periodEnd(c, firstPayment);
        YearMonth end;
        Function<YearMonth, Boolean> excluded;
        if (other == null) {
            YearMonth reach70 = reaches(YearMonth.from(spouse.birthDate()), NON_CONTRIBUTOR_END_AGE);
            end = max(ownEnd, min(reach70, sharing.approved()));
            excluded = _ -> false;
        } else {
            end = max(ownEnd, periodEnd(other, requireNonNull(spouseFirst)));
            var ownOut = excludedMonths(c, wages, firstPayment);
            var spouseOut = excludedMonths(other, Wages.of(other), spouseFirst);
            excluded = m -> ownOut.contains(m) && spouseOut.contains(m);
        }
        int joint = monthsIn(jointFrom, end, excluded);
        int firstJoint = monthsIn(firstFrom, end, _ -> false);
        int secondJoint = monthsIn(secondFrom, end, _ -> false);
        YearMonth cohabitedFrom = sharing.cohabitedFrom() == null ? jointFrom : max(jointFrom, sharing.cohabitedFrom());
        YearMonth cohabitedTo = sharing.livingApartFrom() == null
                ? end
                : min(end, sharing.livingApartFrom().minusMonths(1));
        int cohabitation = monthsIn(cohabitedFrom, cohabitedTo, excluded);

        YearMonth commences = sharing.approved().plusMonths(1);
        var ends = new ArrayList<YearMonth>();
        if (death != null) {
            ends.add(death);
        }
        if (spouse.death() != null) {
            ends.add(spouse.death());
        }
        if (sharing.livingApartFrom() != null) {
            ends.add(sharing.livingApartFrom().plusMonths(MONTHS_AFTER_SEPARATION));
        }
        if (other == null && spouse.contributorFrom() != null) {
            ends.add(spouse.contributorFrom());
        }
        if (sharing.divorced() != null) {
            ends.add(sharing.divorced());
        }
        YearMonth ceases = ends.stream().min(Comparator.naturalOrder()).orElse(null);
        YearMonth last = ceases == null || until.isBefore(ceases) ? until : ceases;

        var months = new ArrayList<AssignedMonth>();
        for (YearMonth m = commences; !m.isAfter(last); m = m.plusMonths(1)) {
            Year year = Year.of(m.getYear());
            // s. 65.1(9) with 55.2(9): the pensions as a division after their start reworks them, from the month after.
            var ownNow = own.inPayAt(m);
            BigDecimal ownPaid = adjusted(c, ownNow.nominal(), indexedFrom(c, firstPayment), year);
            Portions toSpouse = portions(
                    c, ownNow, indexedFrom(c, firstPayment), year, cohabitation, joint, firstJoint, secondJoint);
            BigDecimal spousePaid = BigDecimal.ZERO;
            Portions toContributor = Portions.NONE;
            if (other != null && spousePension != null) {
                Year spouseFrom = indexedFrom(other, requireNonNull(spouseFirst));
                var spouseNow = spousePension.inPayAt(m);
                spousePaid = adjusted(other, spouseNow.nominal(), spouseFrom, year);
                toContributor =
                        portions(other, spouseNow, spouseFrom, year, cohabitation, joint, firstJoint, secondJoint);
            }
            BigDecimal assigned = toSpouse.total().min(ownPaid);
            BigDecimal assignedBack = toContributor.total().min(spousePaid);
            // Paid at the cent: what moves rounded half up, so the two payments add up to the two pensions.
            BigDecimal moved = cents(assignedBack.subtract(assigned));
            months.add(new AssignedMonth(m, toSpouse, toContributor, ownPaid.add(moved), spousePaid.subtract(moved)));
        }
        return new Assignment(joint, firstJoint, secondJoint, cohabitation, commences, ceases, spousePension, months);
    }

    /** s. 65.1(9), each part as adjusted in {@code year}. */
    private static Portions portions(
            Case c, Pension p, Year from, Year year, int cohabitation, int joint, int firstJoint, int secondJoint) {
        return new Portions(
                portion(adjusted(c, p.base(), from, year), cohabitation, joint),
                portion(adjusted(c, p.firstAdditional(), from, year), cohabitation, firstJoint),
                portion(adjusted(c, p.secondAdditional(), from, year), cohabitation, secondJoint));
    }

    /** A part whose joint period has no months is nil. */
    private static BigDecimal portion(BigDecimal part, int cohabitation, int months) {
        return months == 0
                ? BigDecimal.ZERO
                : part.multiply(SHARE_RATE)
                        .multiply(BigDecimal.valueOf(cohabitation))
                        .divide(BigDecimal.valueOf(months), MC);
    }

    /**
     * s. 45(2), Regulations s. 62, from {@code from} to {@code year}: the ratio to three decimals, the amount to the
     * cent (the case's prices standing in for the Pension Index, never falling, s. 43(2)).
     */
    private static BigDecimal adjusted(Case c, BigDecimal monthly, Year from, Year year) {
        return adjustedUnrounded(c, cents(monthly), from, year);
    }

    /** As {@link #adjusted}, the amount in {@code from} as it is: unrounded there, to the cent from the year after. */
    private static BigDecimal adjustedUnrounded(Case c, BigDecimal monthly, Year from, Year year) {
        BigDecimal amount = monthly;
        BigDecimal reached = BigDecimal.ONE;
        BigDecimal index = BigDecimal.ONE;
        for (Year y = from.plusYears(1); !y.isAfter(year); y = y.plusYears(1)) {
            reached = reached.multiply(Planner.pensionGrowth(c, y), MC);
            BigDecimal next = index.max(reached);
            // The quotient of two indexes can put an exact half a hair under it: within 10⁻¹² is exact.
            amount = cents(amount.multiply(
                    next.divide(index, MC).setScale(12, RoundingMode.HALF_UP).setScale(3, RoundingMode.HALF_UP)));
            index = next;
        }
        return amount;
    }

    /** s. 49(c), (d). Service Canada's estimate has no record: none. */
    private static Set<YearMonth> excludedMonths(Case c, Wages wages, YearMonth firstPayment) {
        var out = new HashSet<YearMonth>();
        if (c.serviceCanada() != null) {
            return out;
        }
        YearMonth birthMonth = YearMonth.from(c.birthDate());
        YearMonth start = max(CONTRIBUTORY_PERIOD_START, reaches(birthMonth, CONTRIBUTORY_AGE));
        YearMonth end = periodEnd(c, firstPayment);
        var read = payable(c, wages, firstPayment, null);
        var unadjusted = new Unadjusted(
                read, wages, start, end, reaches(birthMonth, LATEST_AGE).minusMonths(1));
        for (YearMonth m = start; !m.isAfter(end); m = m.plusMonths(1)) {
            if (read.excluded(m) || (read.recipient(m) && unadjusted.atOrUnderExemption(Year.of(m.getYear())))) {
                out.add(m);
            }
        }
        return out;
    }

    private static int monthsIn(YearMonth from, YearMonth to, Function<YearMonth, Boolean> excluded) {
        int months = 0;
        for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) {
            if (!excluded.apply(m)) {
                months++;
            }
        }
        return months;
    }

    /**
     * s. 44(1)(c), 57. (1.2)'s "has not received a retirement pension or a disability pension": a retirement pension
     * first paid for a month after the death's, and no disability pension paid for a month to the death's, each month's
     * on the record as it stood for that month (s. 55.2(9): one a division makes payable is paid from the month after
     * it, "in no case ... in respect of the month in which the division takes place or any prior month"); the
     * retirement pension's start likewise (s. 70(2) deems one only from a disability pension so paid). Unrounded: the
     * API writes it to the cent.
     */
    static BigDecimal deathBenefit(
            Case given, Wages wages, YearMonth death, YearMonth asked, boolean survivorPensionPayable) {
        // A lump sum on the record as it stood at the death: a division after it pays no benefit for a month before.
        Case c = asFor(given, death);
        // What was paid, month by month on the record as it stood then: the given case, its divisions at their months.
        YearMonth firstPayment = retirementStart(given, wages, asked, death);
        if (!survivorQualification(c, wages, death, firstPayment).qualifies()) {
            return BigDecimal.ZERO;
        }
        if (death.getYear() > 2018) {
            boolean received = !firstPayment.isAfter(death)
                    || (c.serviceCanada() == null && receivedDisabilityPension(given, wages, death, firstPayment));
            return death.getYear() > 2024 && !received && !survivorPensionPayable
                    ? DEATH_BENEFIT_ADDITIONAL
                    : DEATH_BENEFIT;
        }
        var portion = portion(c, wages, death, firstPayment);
        // s. 57(2)(c)(ii)'s product, as it is: the Act rounds neither it nor the lesser.
        BigDecimal pension =
                portion.base().multiply(Planner.pensionIndex(c, portion.year(), Year.of(death.getYear())), MC);
        BigDecimal lesser = pension.multiply(DEATH_BENEFIT_PENSION_MONTHS)
                .min(DEATH_BENEFIT_YMPE_SHARE.multiply(wages.ympe(Year.of(death.getYear()))));
        return death.getYear() > 1997 ? lesser.min(DEATH_BENEFIT_CAP) : lesser;
    }

    /** s. 57(1.2)(c): {@link #disabilityBenefits}' months are each paid on the record as it stood for the month. */
    private static boolean receivedDisabilityPension(Case c, Wages wages, YearMonth death, YearMonth firstPayment) {
        return disabilityBenefits(c, wages, firstPayment, death).stream()
                .anyMatch(b -> b.type() == BenefitType.DISABILITY_PENSION
                        && !requireNonNull(b.first()).isAfter(death));
    }

    /** s. 44(1)(b), (h). */
    enum BenefitType {
        DISABILITY_PENSION,
        POST_RETIREMENT_DISABILITY_BENEFIT,
        NONE
    }

    /**
     * s. 44(2) or (4), over the contributory period ending with the month deemed disabled.
     *
     * @param counted           the calendar years wholly or partly in the contributory period
     * @param contributed       of them, those with base contributions on earnings not under the basic exemption
     * @param contributedOfLast those of the last six
     */
    record DisabilityQualification(int counted, int contributed, int contributedOfLast, boolean qualifies) {}

    /**
     * A disability pension: s. 69, 70(1), its parts s. 56(3) to (5)'s, {@code flatRate} s. 56(2)'s in the year it
     * commences, {@code monthly} s. 56(1)'s, {@code inPay} each year's (s. 45(2)), and {@code retirementFrom} s.
     * 70(2)'s. A post-retirement disability benefit: s. 70.01, 70.02, each year's amount s. 59.2's. None: the
     * qualification counted, where one was.
     */
    @Builder(toBuilder = true)
    record DisabilityBenefit(
            BenefitType type,
            YearMonth deemed,
            @Nullable DisabilityQualification qualification,
            @Nullable YearMonth first,
            @Nullable YearMonth last,
            @Nullable Parts parts,
            BigDecimal flatRate,
            BigDecimal monthly,
            NavigableMap<YearMonth, BigDecimal> inPay,
            @Nullable YearMonth retirementFrom) {
        DisabilityBenefit {
            requireNonNull(type);
            requireNonNull(deemed);
            requireNonNull(flatRate);
            requireNonNull(monthly);
            inPay = CppModel.inPay(inPay);
        }

        static DisabilityBenefit none(YearMonth deemed, @Nullable DisabilityQualification qualification) {
            return DisabilityBenefit.builder()
                    .type(BenefitType.NONE)
                    .deemed(deemed)
                    .qualification(qualification)
                    .flatRate(BigDecimal.ZERO)
                    .monthly(BigDecimal.ZERO)
                    .inPay(Collections.emptyNavigableMap())
                    .build();
        }
    }

    /**
     * The case read for a retirement pension first paid in {@code firstPayment}, the contributor dying in {@code death}
     * (empty: none asked): its runs the disability pensions payable (s. 49(c), 12(1)(b)), each for at least one month
     * on the record as it stood for the month, whatever record the case reads: s. 51(1)'s B and 13(1)(a) tie the
     * months excluded by reason of disability to a benefit that "first became payable", and s. 55.2(9) pays none a
     * division alone makes payable for its month or before. One paid from the month after a division excludes its
     * whole run from the month after the one deemed, as an ordinary pension's unpaid waiting months are.
     */
    static Case payable(Case c, Wages wages, YearMonth firstPayment, @Nullable YearMonth death) {
        if (c.disabilities().isEmpty() || c.serviceCanada() != null) {
            return c;
        }
        var runs = new ArrayList<Run>();
        for (var b : disabilityBenefits(c, wages, firstPayment, death)) {
            if (b.type() == BenefitType.DISABILITY_PENSION) {
                var d = c.disabilities().stream()
                        .filter(x -> x.deemed().equals(b.deemed()))
                        .findFirst()
                        .orElseThrow();
                runs.add(new Run(b.deemed(), d.became(), requireNonNull(b.first()), requireNonNull(b.last())));
            }
        }
        return c.toBuilder().runs(runs).build();
    }

    /**
     * s. 12(1): of the months received, those whose income is contributory salary and wages but for a disability's
     * exclusion: from the month 18 is reached ((a); s. 2(2), the month after the birthday's) to the one before 70 is
     * ((d)), to the month an election to stop is made in ((c), in effect from the next, s. 12(1.1)(b)), and to the
     * month of death (with which the contributory period ends, s. 49(b)(ii)).
     */
    static Case contributory(Case c, @Nullable YearMonth election, @Nullable YearMonth death) {
        YearMonth birth = YearMonth.from(c.birthDate());
        YearMonth from = reaches(birth, CONTRIBUTORY_AGE);
        YearMonth last = reaches(birth, LATEST_AGE).minusMonths(1);
        if (election != null && election.isBefore(last)) {
            last = election;
        }
        if (death != null && death.isBefore(last)) {
            last = death;
        }
        var kept = new TreeMap<YearMonth, BigDecimal>();
        for (var e : c.received().entrySet()) {
            if (!e.getKey().isBefore(from) && !e.getKey().isAfter(last)) {
                kept.put(e.getKey(), e.getValue());
            }
        }
        var years = new TreeSet<Year>();
        if (c.receivedIn() != null) {
            years.addAll(c.receivedIn());
        }
        c.received().keySet().forEach(m -> years.add(Year.from(m)));
        return c.toBuilder()
                .received(kept)
                .receivedIn(years)
                .electedToStop(election)
                .death(death)
                .build();
    }

    /**
     * s. 59.1: each year's contributory salary and wages and self-employed earnings from the one the pension is first
     * paid in, where positive.
     */
    static Map<Year, BigDecimal> postRetirementEarnings(Case read, YearMonth firstPayment) {
        var years = new TreeSet<Year>();
        read.received().keySet().forEach(m -> years.add(Year.of(m.getYear())));
        years.addAll(read.selfEmployed().keySet());
        var earned = new TreeMap<Year, BigDecimal>();
        for (Year year : years) {
            if (year.getValue() < firstPayment.getYear()) {
                continue;
            }
            BigDecimal emp = read.received(year, null);
            BigDecimal se = read.contributorySelfEmployed(year);
            BigDecimal sum = (emp == null ? BigDecimal.ZERO : emp).add(se);
            if (sum.signum() > 0) {
                earned.put(year, sum);
            }
        }
        return earned;
    }

    /**
     * s. 70(2): the pension asked from {@code firstPayment} commences instead the month after the 65th birthday's, if
     * earlier (s. 2(2) excepts s. 70, the same month s. 2(2) has 65 reached for s. 46 and 67).
     */
    static YearMonth retirementStart(Case c, Wages wages, YearMonth firstPayment, @Nullable YearMonth death) {
        YearMonth start = firstPayment;
        if (c.serviceCanada() != null) {
            return start;
        }
        for (var b : disabilityBenefits(c, wages, firstPayment, death)) {
            if (b.retirementFrom() != null && b.retirementFrom().isBefore(start)) {
                start = b.retirementFrom();
            }
        }
        return start;
    }

    /**
     * Each of the case's disabilities, in order, and what it gives a contributor whose retirement pension is first paid
     * in {@code firstPayment}, dying in {@code death} (empty: none asked): a disability pension for its months before
     * the retirement pension, a post-retirement disability benefit for those after, both, or none.
     * <p>
     * A disability pension: s. 44(1)(b), 69, 70(1). s. 2(2) excepts s. 70, so s. 70(1)(c) is the 65th birthday's month;
     * s. 44(1)(b)'s "has not reached" is s. 2(2)'s, the month after it. A disability deemed in or after the retirement
     * pension's first month gives none ("to whom no retirement pension is payable"; s. 66.1(1.1): no cancellation in
     * favour of it then); one before, whose months run past the pension's start, only to the month before (a
     * cancellation under s. 66.1 the request would show as a later first payment).
     * <p>
     * A post-retirement disability benefit: s. 44(1)(h), 59.2, 70.01, 70.02, for the months the retirement pension is
     * payable; s. 70.02(b) is s. 2(2)'s month, the one after the birthday's, s. 2(2) not excepting it as it does s. 70.
     */
    static List<DisabilityBenefit> disabilityBenefits(
            Case c, Wages wages, YearMonth firstPayment, @Nullable YearMonth death) {
        // Paid month by month on the record as it stood for the month, whatever record c reads (s. 55.2(9)).
        Case given = c.asGiven();
        if (given.serviceCanada() != null) {
            // Service Canada's estimate has no record: the planner's, nothing to count.
            return List.of();
        }
        var epochs = epochs(given);
        var merged = new ArrayList<DisabilityBenefit>();
        var runs = new ArrayList<Run>();
        for (var d : given.disabilities()) {
            var before = List.copyOf(merged);
            var earlierRuns = List.copyOf(runs);
            // s. 55.2(9): a benefit no earlier record paid becomes payable no sooner than the month its record stands
            // from, so its year (s. 51(1)'s G, C, s. 56(2)) is that month's.
            var each = new ArrayList<List<DisabilityBenefit>>();
            var paidBefore = EnumSet.noneOf(BenefitType.class);
            for (var on : epochs) {
                var ofEpoch = disabilityBenefitsOn(
                        on.c().toBuilder().runs(earlierRuns).build(),
                        d,
                        before,
                        wages,
                        firstPayment,
                        death,
                        paidBefore.contains(BenefitType.DISABILITY_PENSION) ? null : on.from(),
                        paidBefore.contains(BenefitType.POST_RETIREMENT_DISABILITY_BENEFIT) ? null : on.from());
                each.add(ofEpoch);
                for (var b : ofEpoch) {
                    if (b.type() != BenefitType.NONE && paidIn(b, on)) {
                        paidBefore.add(b.type());
                    }
                }
            }
            var of = epochs.size() == 1 ? each.getFirst() : merged(d, epochs, each);
            merged.addAll(of);
            // s. 49(c), 51(1)'s B, 13(1)(a): a disability's months are excluded only by a pension payable for one.
            for (var b : of) {
                if (b.type() == BenefitType.DISABILITY_PENSION) {
                    runs.add(new Run(d.deemed(), d.became(), requireNonNull(b.first()), requireNonNull(b.last())));
                }
            }
        }
        return merged;
    }

    /** Whether {@code b} is paid for a month of {@code epoch}'s. */
    private static boolean paidIn(DisabilityBenefit b, Epoch epoch) {
        YearMonth first = requireNonNull(b.first());
        YearMonth last = requireNonNull(b.last());
        return (epoch.to() == null || first.isBefore(epoch.to()))
                && (epoch.from() == null || !last.isBefore(epoch.from()));
    }

    /** {@code d}'s benefits paid in each epoch's months, each run from its first month paid to its last. */
    private static List<DisabilityBenefit> merged(Disabled d, List<Epoch> epochs, List<List<DisabilityBenefit>> each) {
        var merged = new ArrayList<DisabilityBenefit>();
        boolean paid = false;
        for (var type : List.of(BenefitType.DISABILITY_PENSION, BenefitType.POST_RETIREMENT_DISABILITY_BENEFIT)) {
            DisabilityBenefit firstPaid = null;
            var amounts = new TreeMap<YearMonth, BigDecimal>();
            for (int k = 0; k < epochs.size(); k++) {
                var epoch = epochs.get(k);
                for (var b : each.get(k)) {
                    if (b.type() == type) {
                        for (YearMonth m = requireNonNull(b.first());
                                !m.isAfter(requireNonNull(b.last()));
                                m = m.plusMonths(1)) {
                            if (epoch.covers(m)) {
                                amounts.put(
                                        m,
                                        requireNonNull(b.inPay().floorEntry(m)).getValue());
                                if (amounts.firstKey().equals(m)) {
                                    firstPaid = b;
                                }
                            }
                        }
                    }
                }
            }
            if (firstPaid != null) {
                merged.add(firstPaid.toBuilder()
                        .first(amounts.firstKey())
                        .last(amounts.lastKey())
                        .inPay(amounts)
                        .build());
                paid = true;
            }
        }
        if (!paid) {
            // None in any month: the minimum qualifying period as counted at the time deemed disabled (s. 44(1)(b),
            // (2)(b)(ii)), on the record as it stood then: a division in that month is attributed from the next
            // (Regulations s. 54.2(2)).
            YearMonth month = d.deemed();
            for (int k = 0; k < epochs.size(); k++) {
                if (epochs.get(k).covers(month)) {
                    each.get(k).stream()
                            .findFirst()
                            .ifPresent(b -> merged.add(DisabilityBenefit.none(d.deemed(), b.qualification())));
                }
            }
        }
        return merged;
    }

    /**
     * {@code d}'s benefits on the record {@code c} reads, its runs the earlier disabilities' pensions payable and
     * {@code before} their benefits; each benefit payable from {@code pensionFrom} or {@code benefitFrom} at the
     * earliest (empty: as the Act has it).
     */
    private static List<DisabilityBenefit> disabilityBenefitsOn(
            Case earlier,
            Disabled d,
            List<DisabilityBenefit> before,
            Wages wages,
            YearMonth firstPayment,
            @Nullable YearMonth death,
            @Nullable YearMonth pensionFrom,
            @Nullable YearMonth benefitFrom) {
        YearMonth birthMonth = YearMonth.from(earlier.birthDate());
        YearMonth reach65 = reaches(birthMonth, STANDARD_AGE);
        YearMonth birthday65 = birthMonth.plusYears(STANDARD_AGE);
        var benefits = new ArrayList<DisabilityBenefit>();
        boolean alive = death == null || !d.deemed().isAfter(death);
        if (!alive || !d.deemed().isBefore(reach65)) {
            benefits.add(DisabilityBenefit.none(d.deemed(), null));
            return benefits;
        }
        DisabilityQualification counted = null;
        boolean paid = false;
        if (d.deemed().isBefore(firstPayment)) {
            // The planner's: one deemed before 1998 is the request's approved disability pension (CppLaw).
            boolean approved = d.deemed().getYear() < MINIMUM_QUALIFYING_PERIOD_FROM.getValue();
            var q = approved ? null : qualified(earlier, wages, d, previousCessation(before, false), false);
            counted = q;
            boolean waived = before.stream().anyMatch(b -> receivedWithin(b, d.deemed(), false));
            YearMonth first = d.deemed().plusMonths(waived ? 1 : DISABILITY_WAITING_MONTHS);
            if (pensionFrom != null) {
                first = max(first, pensionFrom);
            }
            YearMonth last =
                    min(d.ceases() == null ? birthday65 : min(d.ceases(), birthday65), firstPayment.minusMonths(1));
            if (death != null) {
                last = min(last, death);
            }
            boolean qualifies = q == null ? !d.deemed().isBefore(CONTRIBUTORY_PERIOD_START) : q.qualifies();
            if (qualifies && !first.isAfter(last)) {
                Year commences = Year.of(first.getYear());
                int least = d.deemed().getYear() == 1997 ? DISABILITY_MONTHS_1997 : DISABILITY_MONTHS;
                // s. 56(5); s. 51(1)(b), (c): no s. 51.1 or 51.2 value for a disability pension.
                var parts = parts(
                        earlier.toBuilder()
                                .paying(new Run(d.deemed(), d.became(), first, last))
                                .build(),
                        wages,
                        d.deemed(),
                        commences,
                        first,
                        least,
                        false,
                        d.deemed());
                BigDecimal flatRate = Planner.disabilityFlatRate(earlier, commences);
                BigDecimal monthly = cents(flatRate.add(DISABILITY_RETIREMENT_SHARE.multiply(
                        parts.base().add(parts.first()).add(parts.second()))));
                var inPay = new TreeMap<Year, BigDecimal>();
                for (Year y = commences; !y.isAfter(Year.of(last.getYear())); y = y.plusYears(1)) {
                    inPay.put(y, adjusted(earlier, monthly, commences, y));
                }
                boolean at65 = last.equals(birthday65) && (death == null || death.isAfter(last));
                benefits.add(DisabilityBenefit.builder()
                        .type(BenefitType.DISABILITY_PENSION)
                        .deemed(d.deemed())
                        .qualification(q)
                        .first(first)
                        .last(last)
                        .parts(parts)
                        .flatRate(flatRate)
                        .monthly(monthly)
                        .inPay(inPay(first, inPay))
                        .retirementFrom(at65 ? birthday65.plusMonths(1) : null)
                        .build());
                paid = true;
            }
        }
        YearMonth beneficiary = max(d.deemed(), firstPayment);
        boolean disabledAsBeneficiary = beneficiary.isBefore(reach65)
                && (d.ceases() == null || !d.ceases().isBefore(beneficiary))
                && (death == null || !death.isBefore(beneficiary));
        if (!d.deemed().isBefore(POST_RETIREMENT_DISABILITY_FROM) && disabledAsBeneficiary) {
            var q = qualified(earlier, wages, d, previousCessation(before, true), true);
            counted = counted == null ? q : counted;
            boolean waived = before.stream().anyMatch(b -> receivedWithin(b, d.deemed(), true));
            YearMonth first = max(d.deemed().plusMonths(waived ? 1 : DISABILITY_WAITING_MONTHS), firstPayment);
            if (benefitFrom != null) {
                first = max(first, benefitFrom);
            }
            YearMonth last = d.ceases() == null ? reach65 : min(d.ceases(), reach65);
            if (death != null) {
                last = min(last, death);
            }
            if (q.qualifies() && !first.isAfter(last)) {
                var inPay = new TreeMap<Year, BigDecimal>();
                for (Year y = Year.of(first.getYear()); !y.isAfter(Year.of(last.getYear())); y = y.plusYears(1)) {
                    inPay.put(y, Planner.postRetirementDisabilityBenefit(earlier, y));
                }
                benefits.add(DisabilityBenefit.builder()
                        .type(BenefitType.POST_RETIREMENT_DISABILITY_BENEFIT)
                        .deemed(d.deemed())
                        .qualification(q)
                        .first(first)
                        .last(last)
                        .flatRate(BigDecimal.ZERO)
                        .monthly(inPay.firstEntry().getValue())
                        .inPay(inPay(first, inPay))
                        .build());
                paid = true;
            }
        }
        if (!paid) {
            benefits.add(DisabilityBenefit.none(d.deemed(), counted));
        }
        return benefits;
    }

    /** s. 44(2)(a)(ii) (a disability pension); (4)(c) (either). */
    private static @Nullable YearMonth previousCessation(List<DisabilityBenefit> before, boolean postRetirement) {
        YearMonth latest = null;
        for (var b : before) {
            YearMonth last = b.last();
            if (counts(b, postRetirement) && last != null && (latest == null || last.isAfter(latest))) {
                latest = last;
            }
        }
        return latest;
    }

    private static boolean counts(DisabilityBenefit b, boolean postRetirement) {
        return b.type() == BenefitType.DISABILITY_PENSION
                || (postRetirement && b.type() == BenefitType.POST_RETIREMENT_DISABILITY_BENEFIT);
    }

    /** s. 69, 70.01: a disability pension, or for the post-retirement benefit either. */
    private static boolean receivedWithin(DisabilityBenefit b, YearMonth deemed, boolean postRetirement) {
        if (!counts(b, postRetirement)) {
            return false;
        }
        YearMonth from = deemed.minusYears(DISABILITY_WAITING_WAIVED_YEARS);
        YearMonth last = min(requireNonNull(b.last()), deemed.minusMonths(1));
        return !last.isBefore(requireNonNull(b.first())) && !last.isBefore(from);
    }

    /**
     * At the month deemed disabled, or else at the earlier month s. 51.3 deems (s. 44(1)(b)(ii), (h)(ii)), that period
     * also ending after 2018 for the post-retirement benefit ((h)(i)), or else without the case's divisions ((b)(iii),
     * (h)(iii)); the one counted at the month deemed where none.
     */
    private static DisabilityQualification qualified(
            Case earlier, Wages wages, Disabled d, @Nullable YearMonth cessation, boolean postRetirement) {
        // S.C. 2007, c. 11, s. 36: (i.1) for an application from March 2008, for one under (1)(b)(ii) only if deemed
        // so from December 2006; s. 44(4)(b) has no such provision.
        boolean longYears = postRetirement || !d.application().isBefore(DISABILITY_LONG_YEARS_APPLIED_FROM);
        var atDeemed = disabilityQualification(earlier, wages, d.deemed(), cessation, postRetirement, false, longYears);
        if (atDeemed.qualifies()) {
            return atDeemed;
        }
        boolean earlierMonth = d.became().isBefore(d.deemed())
                && (!postRetirement || !d.became().isBefore(POST_RETIREMENT_DISABILITY_FROM));
        if (earlierMonth) {
            boolean lateLongYears =
                    postRetirement || (longYears && !d.became().isBefore(DISABILITY_LONG_YEARS_LATE_FROM));
            var atBecame =
                    disabilityQualification(earlier, wages, d.became(), cessation, postRetirement, true, lateLongYears);
            if (atBecame.qualifies()) {
                return atBecame;
            }
            if (!postRetirement && familyAllowanceDeemed(earlier, wages, d.became(), cessation, longYears)) {
                return new DisabilityQualification(
                        atDeemed.counted(), atDeemed.contributed(), atDeemed.contributedOfLast(), true);
            }
        }
        // (b)(iii), (h)(iii).
        if (!earlier.divisions().isEmpty()) {
            var undivided = disabilityQualification(
                    earlier.toBuilder().divisions(null).build(),
                    wages,
                    d.deemed(),
                    cessation,
                    postRetirement,
                    false,
                    longYears);
            if (undivided.qualifies()) {
                return undivided;
            }
        }
        return atDeemed;
    }

    /**
     * s. 44(2.2). The child: a run including that month whose child's seventh birthday's next month (s. 2(2)) is in the
     * year; the year's earnings and exemption on its months in the period from 18 (or 1966) not excluded; "had they
     * become disabled" in any month of the year before, s. 44(2.1)'s proration then.
     */
    private static boolean familyAllowanceDeemed(
            Case earlier, Wages wages, YearMonth became, @Nullable YearMonth cessation, boolean longYears) {
        int year = became.getYear();
        boolean seven = false;
        for (var run : earlier.familyAllowance()) {
            YearMonth born = earlier.childrenBorn().get(run);
            if (run.includes(became)
                    && born != null
                    && reaches(born, FAMILY_ALLOWANCE_DEEMED_AGE).getYear() == year) {
                seven = true;
            }
        }
        if (!seven) {
            return false;
        }
        YearMonth start =
                max(CONTRIBUTORY_PERIOD_START, reaches(YearMonth.from(earlier.birthDate()), CONTRIBUTORY_AGE));
        YearMonth december = YearMonth.of(year, 12);
        var unadjusted = new Unadjusted(earlier, wages, start, december, december);
        int counted = unadjusted.counted(Year.of(year));
        if (counted == 0
                || unadjusted
                                .base(Year.of(year))
                                .compareTo(Unadjusted.prorated(exemptionWithoutLimit(wages, Year.of(year)), counted))
                        >= 0) {
            return false;
        }
        for (int month = 1; month <= 12; month++) {
            YearMonth m = YearMonth.of(year - 1, month);
            boolean late = longYears && !m.isBefore(DISABILITY_LONG_YEARS_LATE_FROM);
            if (!m.isBefore(start)
                    && disabilityQualification(earlier, wages, m, cessation, false, true, late)
                            .qualifies()) {
                return true;
            }
        }
        return false;
    }

    /**
     * s. 44(2), (5) (or (4), (5)(a) from 18, {@code postRetirement}). (ii)'s years after the month of cessation are
     * each calendar year after the one it ceased in. The exemption is s. 19's on s. 20(1)'s without (2) (the published
     * Year's Basic Exemption before 1998, which s. 20(2) didn't limit), prorated by the year's months in the period not
     * excluded (s. 19(a)). For a late applicant ({@code late}, s. 44(1)(b)(ii)), s. 44(2.1). (i.1) only where
     * {@code longYears}.
     */
    static DisabilityQualification disabilityQualification(
            Case earlier,
            Wages wages,
            YearMonth disabled,
            @Nullable YearMonth cessation,
            boolean postRetirement,
            boolean late,
            boolean longYears) {
        YearMonth reach18 = reaches(YearMonth.from(earlier.birthDate()), CONTRIBUTORY_AGE);
        YearMonth start = postRetirement ? reach18 : max(CONTRIBUTORY_PERIOD_START, reach18);
        var years = new ArrayList<Boolean>();
        var yearsAfterCessation = new ArrayList<Boolean>();
        if (!disabled.isBefore(start)) {
            var unadjusted =
                    new Unadjusted(earlier, wages, max(CONTRIBUTORY_PERIOD_START, start), disabled, disabled, disabled);
            for (Year y = Year.of(start.getYear()); !y.isAfter(Year.of(disabled.getYear())); y = y.plusYears(1)) {
                boolean contributes;
                if (y.getValue() < CONTRIBUTORY_PERIOD_START.getYear()) {
                    // Before the Plan: in a post-retirement benefit's period from 18, a year with no contributions.
                    contributes = false;
                } else {
                    int counted = unadjusted.counted(y);
                    if (counted == 0) {
                        continue;
                    }
                    Ratio base = unadjusted.base(y);
                    Ratio ybe = Ratio.of(basicExemption(y));
                    Ratio threshold = late && y.getValue() == disabled.getYear() && base.compareTo(ybe) < 0
                            ? Unadjusted.prorated(basicExemption(y), counted)
                            : Unadjusted.prorated(exemptionWithoutLimit(wages, y), counted);
                    boolean under = base.compareTo(threshold) < 0;
                    if (under && unadjusted.recipientMonths(y) == counted) {
                        continue;
                    }
                    contributes = base.signum() > 0 && !under;
                }
                years.add(contributes);
                if (cessation != null && y.getValue() > cessation.getYear()) {
                    yearsAfterCessation.add(contributes);
                }
            }
        }
        int contributed = (int) years.stream().filter(b -> b).count();
        int ofLast = (int) years.subList(Math.max(0, years.size() - DISABILITY_LAST_YEARS), years.size()).stream()
                .filter(b -> b)
                .count();
        boolean recent = ofLast >= DISABILITY_OF_LAST_YEARS;
        boolean longRecord =
                longYears && contributed >= DISABILITY_LONG_YEARS && ofLast >= DISABILITY_OF_LAST_YEARS_LONG;
        boolean sinceCessation = cessation != null && !yearsAfterCessation.contains(false);
        return new DisabilityQualification(years.size(), contributed, ofLast, recent || longRecord || sinceCessation);
    }

    /** s. 20(1) without (2); before 1998, the published. */
    private static BigDecimal exemptionWithoutLimit(Wages wages, Year year) {
        if (year.getValue() <= 1997) {
            return basicExemption(year);
        }
        return wages.ympe(year)
                .multiply(EXEMPTION_YMPE_SHARE)
                .divide(ROUNDING_MULTIPLE, 0, RoundingMode.FLOOR)
                .multiply(ROUNDING_MULTIPLE);
    }

    /**
     * s. 42(1) "child", dying in {@code death} (empty: not by the end), and the months they attend a school or
     * university (s. 42(1) "dependent child" (b), Regulations s. 66).
     */
    @Builder(toBuilder = true)
    record Child(LocalDate birthDate, @Nullable YearMonth death, List<School> school) {
        Child {
            requireNonNull(birthDate);
            school = List.copyOf(school);
        }
    }

    /** A run of months at school, {@code to} included. */
    record School(YearMonth from, YearMonth to, boolean partTime) {
        School {
            requireNonNull(from);
            requireNonNull(to);
        }
    }

    enum ChildBenefitType {
        DISABLED_CONTRIBUTORS_CHILD,
        ORPHAN
    }

    /** s. 75(2): who is presumed to have decision-making responsibility for a child. */
    enum Responsible {
        CONTRIBUTOR,
        SURVIVOR
    }

    /**
     * A run of months a child's benefit is payable at one rate, for the {@code child}-th child (s. 59(2)): paid to
     * {@code presumedResponsible} (none: as the Minister directs) until {@code paidToChildFrom}, then to the child (s.
     * 75(1)).
     */
    @Builder(toBuilder = true)
    record ChildBenefit(
            ChildBenefitType type,
            int child,
            @Nullable Responsible presumedResponsible,
            @Nullable YearMonth paidToChildFrom,
            YearMonth first,
            YearMonth last,
            boolean partTime,
            NavigableMap<YearMonth, BigDecimal> inPay) {
        ChildBenefit {
            requireNonNull(type);
            requireNonNull(first);
            requireNonNull(last);
            inPay = CppModel.inPay(inPay);
        }
    }

    /**
     * The months a child's benefit can be payable for, from {@code from} to {@code to} (empty: the child's own end).
     */
    private record Window(
            ChildBenefitType type, YearMonth from, @Nullable YearMonth to) {}

    /**
     * The disabled contributor's child's benefit (s. 44(1)(e), 74(2)(a), 76(1)) and the orphan's benefit (s. 44(1)(f),
     * (3), 74(2)(b), 76(2)), the retirement pension asked from {@code asked} (as one start has it), the contributor
     * dying in {@code death} (empty: none asked); (c)'s disabled child of s. 42(1) "dependent child" is in neither
     * definition. The disabled contributor's child's benefit runs past a cessation at 65 (the disability pension's
     * month of the 65th birthday, s. 70 excepted from s. 2(2); the post-retirement benefit's the month after, s. 70.02)
     * while the contributor is disabled and alive, the orphan's benefit taking over at the death (s. 76(3)).
     * Applications are taken as made in time (s. 74(2)'s twelve months before one), and no adoption or parenting time
     * ends one (s. 76(1)(d), (e)). Each is paid as s. 75 has it, a {@code survivor} at the death or not.
     */
    static List<ChildBenefit> childBenefits(
            Case c, Wages wages, YearMonth asked, @Nullable YearMonth death, boolean survivor, List<Child> children) {
        var epochs = epochs(c);
        if (epochs.size() == 1) {
            return childBenefitsOn(c, wages, asked, death, survivor, children);
        }
        var each = epochs.stream()
                .map(on -> childBenefitsOn(on.c(), wages, asked, death, survivor, children))
                .toList();
        // Each run's months each from the record as divided for the month; a run a division's month cuts, one.
        var clipped = new ArrayList<ChildBenefit>();
        for (int k = 0; k < epochs.size(); k++) {
            var epoch = epochs.get(k);
            for (var b : each.get(k)) {
                var amounts = new TreeMap<YearMonth, BigDecimal>();
                for (YearMonth m = b.first(); !m.isAfter(b.last()); m = m.plusMonths(1)) {
                    if (epoch.covers(m)) {
                        amounts.put(m, requireNonNull(b.inPay().floorEntry(m)).getValue());
                    }
                }
                if (!amounts.isEmpty()) {
                    clipped.add(b.toBuilder()
                            .first(amounts.firstKey())
                            .last(amounts.lastKey())
                            .inPay(amounts)
                            .build());
                }
            }
        }
        clipped.sort(Comparator.comparingInt(ChildBenefit::child).thenComparing(ChildBenefit::first));
        // Joined only where a division's month cut a run: runs the record ends apart (at 18, say) stay apart.
        var starts = new HashSet<YearMonth>();
        epochs.forEach(epoch -> {
            if (epoch.from() != null) {
                starts.add(epoch.from());
            }
        });
        var merged = new ArrayList<ChildBenefit>();
        for (var b : clipped) {
            var before = merged.isEmpty() ? null : merged.getLast();
            if (before != null
                    && before.child() == b.child()
                    && before.type() == b.type()
                    && before.partTime() == b.partTime()
                    && before.last().plusMonths(1).equals(b.first())
                    && starts.contains(b.first())) {
                var amounts = new TreeMap<>(before.inPay());
                amounts.putAll(b.inPay());
                merged.set(
                        merged.size() - 1,
                        before.toBuilder().last(b.last()).inPay(amounts).build());
            } else {
                merged.add(b);
            }
        }
        return merged;
    }

    private static List<ChildBenefit> childBenefitsOn(
            Case c, Wages wages, YearMonth asked, @Nullable YearMonth death, boolean survivor, List<Child> children) {
        if (children.isEmpty()) {
            return List.of();
        }
        YearMonth firstPayment = retirementStart(c, wages, asked, death);
        YearMonth birthMonth = YearMonth.from(c.birthDate());
        YearMonth birthday65 = birthMonth.plusYears(STANDARD_AGE);
        YearMonth reach65 = reaches(birthMonth, STANDARD_AGE);
        var windows = new ArrayList<Window>();
        for (var b : disabilityBenefits(c, wages, firstPayment, death)) {
            if (b.type() == BenefitType.NONE) {
                continue;
            }
            var d = c.disabilities().stream()
                    .filter(x -> x.deemed().equals(b.deemed()))
                    .findFirst()
                    .orElseThrow();
            YearMonth last = requireNonNull(b.last());
            YearMonth at65 = b.type() == BenefitType.DISABILITY_PENSION ? birthday65 : reach65;
            boolean for65 = last.equals(at65)
                    && (d.ceases() == null || d.ceases().isAfter(at65))
                    && (death == null || death.isAfter(at65));
            YearMonth to = last;
            if (for65) {
                to = d.ceases() == null ? death : death == null ? d.ceases() : min(d.ceases(), death);
            }
            windows.add(new Window(ChildBenefitType.DISABLED_CONTRIBUTORS_CHILD, requireNonNull(b.first()), to));
        }
        if (death != null && survivorQualification(c, wages, death, asked).qualifies()) {
            windows.add(new Window(ChildBenefitType.ORPHAN, death.plusMonths(1), null));
        }
        var benefits = new ArrayList<ChildBenefit>();
        for (int k = 0; k < children.size(); k++) {
            var child = children.get(k);
            YearMonth born = YearMonth.from(child.birthDate());
            YearMonth end = born.plusYears(STUDENT_CHILD_AGE);
            if (child.death() != null) {
                end = min(end, child.death());
            }
            for (var w : windows) {
                YearMonth to = w.to() == null ? end : min(w.to(), end);
                ChildBenefit.ChildBenefitBuilder run = null;
                YearMonth runLast = null;
                Boolean runPartTime = null;
                for (YearMonth m = max(w.from(), born.plusMonths(1)); !m.isAfter(to); m = m.plusMonths(1)) {
                    Boolean partTime = dependent(child, m);
                    if (run != null && (partTime == null || !partTime.equals(runPartTime))) {
                        benefits.add(childRun(c, run, born, runLast, runPartTime));
                        run = null;
                    }
                    if (partTime != null && run == null) {
                        run = ChildBenefit.builder()
                                .type(w.type())
                                .child(k)
                                .presumedResponsible(presumedResponsible(w.type(), survivor))
                                .first(m);
                        runPartTime = partTime;
                    }
                    runLast = m;
                }
                if (run != null) {
                    benefits.add(childRun(c, run, born, requireNonNull(runLast), requireNonNull(runPartTime)));
                }
            }
        }
        return benefits;
    }

    /**
     * Whether the child is a dependent child in {@code month} (s. 42(1)) and, if so, a part-time student (b)(ii): under
     * 18 through the 18th birthday's month (s. 2(2)), then to the 25th's while at school; null when not one.
     */
    private static @Nullable Boolean dependent(Child child, YearMonth month) {
        YearMonth born = YearMonth.from(child.birthDate());
        if (!month.isAfter(born.plusYears(DEPENDENT_CHILD_AGE))) {
            return false;
        }
        if (month.isAfter(born.plusYears(STUDENT_CHILD_AGE))) {
            return null;
        }
        var school = child.school().stream()
                .filter(s -> !month.isBefore(s.from()) && !month.isAfter(s.to()))
                .toList();
        if (school.isEmpty()) {
            return null;
        }
        // Full-time where any run of the month is.
        return school.stream().allMatch(School::partTime);
    }

    /**
     * s. 75(2): "in the absence of any evidence to the contrary" the contributor for a disabled contributor's child (a)
     * and "the survivor, if any" for an orphan (b); parenting time, which (a) and (b) except, isn't in a case.
     */
    private static @Nullable Responsible presumedResponsible(ChildBenefitType type, boolean survivor) {
        if (type == ChildBenefitType.DISABLED_CONTRIBUTORS_CHILD) {
            return Responsible.CONTRIBUTOR;
        }
        return survivor ? Responsible.SURVIVOR : null;
    }

    /**
     * s. 75(1) reaches a child who "has not reached 18 years of age": from the month 18 is reached (s. 2(2)) the benefit
     * is paid to the child.
     */
    private static ChildBenefit childRun(
            Case c, ChildBenefit.ChildBenefitBuilder run, YearMonth born, YearMonth last, boolean partTime) {
        var built = run.last(last)
                .partTime(partTime)
                .inPay(Collections.emptyNavigableMap())
                .build();
        YearMonth adult = reaches(born, DEPENDENT_CHILD_AGE);
        YearMonth paidToChild = adult.isAfter(last) ? null : max(adult, built.first());
        var inPay = new TreeMap<Year, BigDecimal>();
        for (Year y = Year.of(built.first().getYear()); !y.isAfter(Year.of(last.getYear())); y = y.plusYears(1)) {
            BigDecimal full = Planner.childBenefit(c, y);
            inPay.put(y, partTime ? cents(full.multiply(PART_TIME_STUDENT_SHARE)) : full);
        }
        return built.toBuilder()
                .paidToChildFrom(paidToChild)
                .inPay(inPay(built.first(), inPay))
                .build();
    }

    /**
     * s. 59.1(1), (1.1), (3), (5), the first's A phased in for 2019 to 2022 (s. 59.1(3)(a) to (d)), payable from the
     * next January (s. 76.1), on {@code earnings}, the contributory salary and wages in {@code year}: F is 1 (all
     * contributed under this Act, none under a provincial plan); E the adjustment for the age on that year's January 1,
     * as for a pension payable then (s. 46(3.1)), 70's from 70 (s. 59.1(7)). Each portion to the cent, as Canada.ca's
     * maximum new benefit is its portions'.
     *
     * <p>A is the least of the earnings, those contributed on plus the basic exemption, and the maximum pensionable
     * earnings (s. 53(1), 53.1(1)), nil at or under the exemption; the contributions being on the earnings over the
     * exemption up to the maximum less it (s. 8(1), (1.1)), the middle term is the least of the other two. s. 53.2's is
     * the earnings up to the additional maximum less the maximum. The maximums are s. 17's and 17.1's, the exemption s.
     * 19's:
     * <ul>
     *   <li>In the year of an election under s. 12(1)(c)(ii) (to exclude pay after 65 while the pension is payable), s.
     *       17(b), 17.1(b) and 19(b), "despite paragraph (a)": the months "in the year before the election is made".
     *       The election is made in a month and has effect from the first day of the next (s. 12(1.1)(b)), but a month
     *       is before the election only if it ends before it is made: the month it's made in isn't, though its pay is
     *       still contributory. "Before the election is made" is not "before it has effect", words s. 19(d)(i)(B)(I)
     *       uses for the months "for which an election ... has effect" (and s. 17(c)'s months "after the election is
     *       revoked", by the same measure, are those after the month of the revocation, its effect's, s. 12(1.1)(c)).
     *       An election made in January leaves no month: the maximums are nil and the year earns nothing. s. 13(1)(b)'s
     *       for self-employed earnings, deemed made on the first day of its month (s. 13(1.1)(e)), counts the same
     *       months. The months excluded by reason of disability that s. 17(b) subtracts are none: the contributory
     *       period ended with the pension (s. 49(b)(iii)). {@code election} is that month, the earnings the pay through
     *       it (s. 12(1)(c) leaves out what follows).</li>
     *   <li>Otherwise s. 17(a), 17.1(a), 19(a): the months before reaching 70 (deemed reached the month after the
     *       birthday's, s. 2(2), the birthday's month counted, (a)), none from 70 (s. 12(1)(d)).</li>
     *   <li>In the year the pension becomes payable, the exemption is s. 19(d)'s, "despite paragraphs (a) to (c)". Its
     *       months after reaching 70 are from the birthday itself, s. 2(2) excepting s. 19(d), a month after it only if
     *       it begins after it, so never the birthday's. Without an election the earnings pass the YMPE so prorated
     *       where they pass the Year's (in the year of 70, the months before 70's), as under s. 19(a); with one, where
     *       they pass the months' to the end of the one it's made in, a month more than s. 19(b) counts, so an election
     *       can make earnings pass it that wouldn't have.</li>
     * </ul>
     * In the year the pension becomes payable, A is the greater of zero and A less the YMPE (the YAMPE for the second,
     * as s. 59.1(6) reads) × the months before it ÷ 12 (s. 59.1(2), (4), (6)): the earnings the pension's prorated
     * maximum didn't take. s. 53(2)'s maximums, prorated to those months "for the purposes of subsection (1)", aren't
     * the ones s. 59.1 takes: with them every such A would be nil, and s. 59.1(2) to (6) would say nothing.
     *
     * @param election the month an election under s. 12(1)(c)(ii) is made in {@code year}; null: none made in it
     */
    static BigDecimal postRetirementBenefit(
            Case c, Wages wages, Year year, BigDecimal earnings, YearMonth asked, @Nullable YearMonth election) {
        return postRetirementBenefit(c, wages, year, earnings, asked, election, null, _ -> false);
    }

    static BigDecimal postRetirementBenefit(
            Case c,
            Wages wages,
            Year year,
            BigDecimal earnings,
            YearMonth asked,
            @Nullable YearMonth election,
            @Nullable YearMonth death,
            java.util.function.Predicate<YearMonth> disabled) {
        if (election != null && election.getYear() != year.getValue()) {
            throw new IllegalArgumentException("The election " + election + " isn't made in " + year);
        }
        if (death != null && death.getYear() < year.getValue()) {
            return BigDecimal.ZERO;
        }
        YearMonth made = election;
        YearMonth firstPayment = retirementStart(c, wages, asked, death);
        YearMonth birth = YearMonth.from(c.birthDate());
        YearMonth maxEnd = reaches(birth, LATEST_AGE).minusMonths(1);
        if (made != null && made.minusMonths(1).isBefore(maxEnd)) {
            maxEnd = made.minusMonths(1);
        }
        if (death != null && death.getYear() == year.getValue() && death.isBefore(maxEnd)) {
            maxEnd = death;
        }
        if (year.atMonth(12).isBefore(maxEnd)) {
            maxEnd = year.atMonth(12);
        }
        int months = 0;
        for (YearMonth m = year.atMonth(1); !m.isAfter(maxEnd); m = m.plusMonths(1)) {
            if (!disabled.test(m)) {
                months++;
            }
        }
        boolean pensionYear = year.getValue() == firstPayment.getYear();
        int before = pensionYear ? firstPayment.getMonthValue() - 1 : 0;
        int disabledBefore = 0;
        if (pensionYear) {
            for (int m = 1; m <= before; m++) {
                if (disabled.test(year.atMonth(m))) {
                    disabledBefore++;
                }
            }
        }
        BigDecimal ympe = wages.ympe(year);
        Ratio earningsRatio = Ratio.of(earnings);
        Ratio exemption = pensionYear
                ? pensionYearExemption(year, ympe, earningsRatio, before, disabledBefore, made, birth, death)
                : Unadjusted.prorated(basicExemption(year), months);
        if (months == 0 || earningsRatio.compareTo(exemption) <= 0) {
            return BigDecimal.ZERO;
        }
        Ratio maximum = Unadjusted.prorated(ympe, months);
        Ratio base = earningsRatio.min(maximum);
        Ratio second = year.isBefore(Year.of(SECOND_ADDITIONAL_START.getYear()))
                ? Ratio.ZERO
                : earningsRatio
                        .min(Unadjusted.prorated(wages.yampe(year), months))
                        .minus(maximum)
                        .atLeastZero();
        if (pensionYear) {
            base = base.minus(Unadjusted.prorated(ympe, before)).atLeastZero();
            second =
                    second.minus(Unadjusted.prorated(wages.yampe(year), before)).atLeastZero();
        }
        Ratio first = year.isBefore(Year.of(FIRST_ADDITIONAL_START.getYear()))
                ? Ratio.ZERO
                : base.times(Ratio.of(FIRST_ADDITIONAL_PHASE_IN.getOrDefault(year, BigDecimal.ONE)));
        Year paid = year.plusYears(1);
        Ratio share = exactMpea(c.birthDate(), wages, paid)
                .times(Ratio.of(adjustmentFactor(paid.atMonth(1), reaches(birth, STANDARD_AGE))))
                .dividedBy(Ratio.of(ympe))
                .dividedBy(12);
        return cents(base.times(Ratio.of(PRB_BASE_RATE)).times(share))
                .add(cents(first.times(Ratio.of(PRB_FIRST_ADDITIONAL_RATE)).times(share)))
                .add(cents(second.times(Ratio.of(PRB_SECOND_ADDITIONAL_RATE)).times(share)));
    }

    /** With no election in the year. */
    static BigDecimal postRetirementBenefit(Case c, Wages wages, Year year, BigDecimal earnings, YearMonth asked) {
        return postRetirementBenefit(c, wages, year, earnings, asked, null);
    }

    /** s. 59.1, 76.1, 45(2): a post-retirement benefit in pay each January from the next year to {@code lastYear}. */
    static NavigableMap<YearMonth, BigDecimal> postRetirementBenefitInPay(
            Case c, BigDecimal monthly, Year earnedYear, Year lastYear) {
        Year first = earnedYear.plusYears(1);
        if (monthly.signum() <= 0 || lastYear.isBefore(first)) {
            return Collections.emptyNavigableMap();
        }
        var byYear = new TreeMap<Year, BigDecimal>();
        for (Year y = first; !y.isAfter(lastYear); y = y.plusYears(1)) {
            byYear.put(y, adjusted(c, monthly, first, y));
        }
        return inPay(first.atMonth(1), byYear);
    }

    /**
     * s. 19(d) (see {@link #postRetirementBenefit}): the exemption in the year the pension becomes payable, {@code
     * before} months into it, the months after reaching 70 those from the deemed reaching (s. 2(2)(b)), which are those
     * after the birthday's month.
     */
    private static Ratio pensionYearExemption(
            Year year,
            BigDecimal ympe,
            Ratio earnings,
            int before,
            int disabledBefore,
            @Nullable YearMonth made,
            YearMonth birth,
            @Nullable YearMonth death) {
        int preStart = Math.max(0, before - disabledBefore);
        Ratio exemption = Unadjusted.prorated(basicExemption(year), preStart);
        Ratio over = earnings.minus(Unadjusted.prorated(ympe, preStart));
        if (over.signum() <= 0) {
            return exemption;
        }
        int payable = 12 - before;
        int hasEffect = made == null ? 0 : 12 - made.getMonthValue();
        int after70 = months(year, reaches(birth, LATEST_AGE), year.atMonth(12));
        int afterDeath = death == null
                ? 0
                : death.getYear() < year.getValue()
                        ? 12
                        : death.getYear() == year.getValue() ? months(year, death.plusMonths(1), year.atMonth(12)) : 0;
        int increaseMonths = Math.max(0, payable - Math.max(hasEffect, Math.max(after70, afterDeath)));
        return exemption.plus(
                Unadjusted.prorated(basicExemption(year), increaseMonths).min(over));
    }

    /** Each part to the cent, before the adjustment. */
    record Parts(BigDecimal mpea, BigDecimal base, BigDecimal first, BigDecimal second) {}

    record Qualification(int contributed, int counted, boolean qualifies) {}

    /**
     * s. 44(3), for the death benefit and the survivor's pension, over s. 49's contributory period (to the earliest of
     * the month before reaching 70, the month of death and the month before the pension; less (c)'s and (d)'s months):
     * a year counts where any month of it is left. A year has base contributions where its earnings are over s. 19's
     * exemption, prorated by the months after reaching 18, before reaching 70, to the death and, in the year the
     * pension becomes payable, before it ((a), (d)).
     */
    @SuppressWarnings("unused")
    static Qualification survivorQualification(Case given, Wages wages, YearMonth death, YearMonth asked) {
        // As the record stood at the death; a later division's from the month after, in the survivor's pension.
        Case c = asFor(given, death);
        YearMonth firstPayment = retirementStart(c, wages, asked, death);
        if (c.serviceCanada() != null) {
            // The planner's: an estimate has no record to count, so its contributor is taken to qualify.
            return new Qualification(0, 0, true);
        }
        return qualificationFor(payable(c, wages, firstPayment, death), wages, death, firstPayment);
    }

    private static Qualification qualificationFor(Case c, Wages wages, YearMonth death, YearMonth firstPayment) {
        YearMonth birthMonth = YearMonth.from(c.birthDate());
        YearMonth reach18 = reaches(birthMonth, CONTRIBUTORY_AGE);
        YearMonth reach70 = reaches(birthMonth, LATEST_AGE);
        YearMonth start = max(CONTRIBUTORY_PERIOD_START, reach18);
        YearMonth end = min(min(reach70.minusMonths(1), death), firstPayment.minusMonths(1));
        // "the year in which the contributor reaches 65": the birthday's, s. 2(2)'s deeming excepting s. 44(3)(a).
        int year65 = birthMonth.getYear() + STANDARD_AGE;
        var unadjusted = new Unadjusted(c, wages, start, end, min(reach70.minusMonths(1), death));
        int contributed = 0;
        int counted = 0;
        for (Year y = Year.of(start.getYear()); !y.isAfter(Year.of(end.getYear())); y = y.plusYears(1)) {
            // s. 49(c): the months excluded by reason of disability are out of the period.
            if (unadjusted.counted(y) == 0) {
                continue;
            }
            // s. 19(a) and (d): the exemption prorated by the months after 18, before 70, to the death, not excluded
            // and, in the year the pension becomes payable, before it: the months in the period.
            boolean contributes = !unadjusted.atOrUnderExemption(y);
            // s. 49(d): with no contribution, a recipient's months are out of the period too; the year counts while any
            // other is in it.
            if (!contributes && (unadjusted.recipientMonths(y) == unadjusted.counted(y) || y.getValue() > year65)) {
                continue;
            }
            counted++;
            if (contributes) {
                contributed++;
            }
        }
        boolean qualifies = contributed >= SURVIVOR_ENOUGH_YEARS
                || (contributed >= SURVIVOR_LEAST_YEARS && contributed * SURVIVOR_SHARE_OF_YEARS >= counted);
        return new Qualification(contributed, counted, qualifies);
    }

    /**
     * A benefit's parts on s. 51(1)'s B: (b) the MPEA of {@code mpeaYear}, or where a month after the 60th birthday was
     * excluded by reason of disability (a), the MPEA of the year the benefit that caused it first became payable × the
     * Pension Index's ratio from that year to the year this one becomes payable in; the parts the MPEA of
     * {@code mpeaYear}'s.
     *
     * @param payable      the month the benefit is first payable, which sets s. 48(4)'s percentage
     * @param least        s. 48(1)'s divisor at least and s. 48(2)'s floor: the basic number ({@link #BASIC_NUMBER}),
     *                     or in its place s. 57(3) and 48(2)(a)(ii)'s 36 months for a survivor's, s. 56(4) and
     *                     48(2)(a)(i)'s 48 for a disability pension
     * @param dropIns      s. 51(1)(b), (c): a month excluded by reason of disability takes s. 51.1's or 51.2's value
     *                     (not for a disability pension)
     * @param contributing the last month contributions are made in (the 70th birthday's, or the month of death)
     */
    // None are known today (the enum is empty); kept for the next difference the comparison finds.
    @SuppressWarnings("unused")
    private static Parts parts(
            Case c,
            Wages wages,
            YearMonth end,
            Year mpeaYear,
            YearMonth payable,
            int least,
            boolean dropIns,
            YearMonth contributing) {
        var base = base(c, wages, end, mpeaYear, payable, contributing);
        return partsFrom(c, wages, base, end, payable, least, dropIns);
    }

    private static Parts partsFrom(
            Case c, Wages wages, Base base, YearMonth end, YearMonth payable, int least, boolean dropIns) {
        boolean after65 = !end.isBefore(reaches(YearMonth.from(c.birthDate()), STANDARD_AGE));
        Ratio ampe = averageMonthlyPensionableEarnings(
                base.blocks(),
                payable,
                after65,
                base.basic(),
                least == BASIC_NUMBER ? base.basic() : least,
                BASIC_NUMBER_OF_CONTRIBUTORY_MONTHS);

        var disability = dropIns ? new Disability(c, wages, base.unadjusted(), base.start(), end) : null;
        var first = additionalBlocks(
                c,
                wages,
                base.unadjusted(),
                disability,
                base.b(),
                max(FIRST_ADDITIONAL_START, base.start()),
                end,
                true);
        var second = additionalBlocks(
                c,
                wages,
                base.unadjusted(),
                disability,
                base.b(),
                max(SECOND_ADDITIONAL_START, base.start()),
                end,
                false);

        return new Parts(
                base.mpea().decimal(MC),
                cents(Ratio.of(BASE_RATE).times(ampe)),
                cents(Ratio.of(FIRST_ADDITIONAL_RATE).times(additionalMonthly(first))),
                cents(Ratio.of(SECOND_ADDITIONAL_RATE).times(additionalMonthly(second))));
    }

    /**
     * The base contributory period's months by year and kind ({@link #parts}).
     *
     * @param mpea     the MPEA of {@link #parts}' {@code mpeaYear}
     * @param b        s. 51(1)'s B
     * @param start    the contributory period's first month (s. 49)
     * @param blocks   the months in the period, each on B
     * @param basic    s. 42(1)'s basic number of contributory months, less the disability months
     * @param disabled s. 49(c)'s months excluded by reason of disability
     */
    private record Base(
            Ratio mpea, Ratio b, Unadjusted unadjusted, YearMonth start, List<Block> blocks, int basic, int disabled) {}

    private static Base base(
            Case c, Wages wages, YearMonth end, Year mpeaYear, YearMonth payable, YearMonth contributing) {
        YearMonth birthMonth = YearMonth.from(c.birthDate());
        YearMonth reach65 = reaches(birthMonth, STANDARD_AGE);
        // s. 49: from reaching 18 (or 1966).
        YearMonth start = max(CONTRIBUTORY_PERIOD_START, reaches(birthMonth, CONTRIBUTORY_AGE));
        Ratio mpea = exactMpea(c.birthDate(), wages, mpeaYear);
        Ratio b = mpea;
        if (c.birthDate().isAfter(DISABLED_AFTER_60_BORN_AFTER) && !payable.isBefore(DISABLED_AFTER_60_PENSION_FROM)) {
            YearMonth after60 = birthMonth.plusYears(DISABLED_AFTER_60_AGE).plusMonths(1);
            var first = c.runs().stream()
                    .filter(r -> !r.last().isBefore(max(after60, r.deemed().plusMonths(1))) && !after60.isAfter(end))
                    .map(Run::first)
                    .min(Comparator.naturalOrder());
            if (first.isPresent()) {
                Year from = Year.of(first.get().getYear());
                b = exactMpea(c.birthDate(), wages, from).times(Ratio.of(Planner.pensionIndex(c, from, mpeaYear)));
            }
        }

        var unadjusted = new Unadjusted(c, wages, start, end, contributing);
        var blocks = new ArrayList<Block>();
        int disabled = 0;
        for (Year y = Year.of(start.getYear()); !y.isAfter(Year.of(end.getYear())); y = y.plusYears(1)) {
            // s. 49(c): the months excluded by reason of disability are out of the contributory period.
            disabled += months(y, start, end) - unadjusted.counted(y);
            int counted = unadjusted.counted(y);
            if (counted == 0) {
                continue;
            }
            // s. 49(d): a family allowance recipient's months in a year with unadjusted earnings at or under the
            // exemption are out of the contributory period.
            boolean out = unadjusted.atOrUnderExemption(y);
            // s. 51(1), 52(1): the year's earnings spread over its months not excluded, × the MPEA ÷ the year's YMPE.
            Ratio perMonth = unadjusted.base(y).dividedBy(counted).times(b).dividedBy(Ratio.of(wages.ympe(y)));
            int[][] monthsOfKind = new int[2][2];
            YearMonth lastOfYear = min(end, y.atMonth(12));
            for (YearMonth m = max(start, y.atMonth(1)); !m.isAfter(lastOfYear); m = m.plusMonths(1)) {
                if (!c.excluded(m)) {
                    monthsOfKind[c.recipient(m) ? 1 : 0][m.isBefore(reach65) ? 0 : 1]++;
                }
            }
            for (boolean recipient : List.of(false, true)) {
                if (recipient && out) {
                    continue;
                }
                for (boolean after : List.of(false, true)) {
                    int months = monthsOfKind[recipient ? 1 : 0][after ? 1 : 0];
                    if (months > 0) {
                        blocks.add(new Block(y, perMonth, months, recipient, after ? months : 0));
                    }
                }
            }
        }
        // s. 42(1) "basic number of contributory months".
        int basic = Math.max(0, BASIC_NUMBER_OF_CONTRIBUTORY_MONTHS - disabled);
        return new Base(mpea, b, unadjusted, start, blocks, basic, disabled);
    }

    /**
     * For each division in force at {@code firstPayment}, the years whose combined base or first-additional earnings
     * exceed s. 55.2(8)(a)'s twice-exemption threshold, and whether s. 46(2)'s former-disability protection applied at
     * each step of {@link #pension}.
     */
    record DivisionState(
            List<Set<Year>> baseDivided, List<Set<Year>> firstDivided, List<Boolean> disabilityProtected) {}

    static DivisionState divisionState(Case c, YearMonth firstPayment) {
        if (c.serviceCanada() != null || c.divisions().isEmpty()) {
            return new DivisionState(List.of(), List.of(), List.of());
        }
        var wages = Wages.of(c);
        var read = contributory(c, null, null);
        YearMonth reach65 = reaches(YearMonth.from(read.birthDate()), STANDARD_AGE);
        YearMonth recordFor = min(firstPayment, reach65);
        var protectedSteps = new ArrayList<Boolean>();
        protectedSteps.add(startPartsDetail(divided(read, d -> d.inRecordFor(recordFor)), wages, firstPayment)
                .disabilityProtected());
        var after65 = inOrder(read, reach65, firstPayment);
        var taken = new HashSet<Integer>();
        for (int i : after65) {
            taken.add(i);
            protectedSteps.add(startPartsDetail(
                            dividedBy(read, j -> read.divisions().get(j).inRecordFor(recordFor) || taken.contains(j)),
                            wages,
                            firstPayment)
                    .disabilityProtected());
        }
        Case atStart = payable(asFor(read, firstPayment), wages, firstPayment, null);
        YearMonth start = max(CONTRIBUTORY_PERIOD_START, reaches(YearMonth.from(read.birthDate()), CONTRIBUTORY_AGE));
        YearMonth end = periodEnd(read, firstPayment);
        var unadjusted = new Unadjusted(
                atStart,
                wages,
                start,
                end,
                reaches(YearMonth.from(read.birthDate()), LATEST_AGE).minusMonths(1));
        return new DivisionState(
                unadjusted.dividedYears(Unadjusted.Part.BASE),
                unadjusted.dividedYears(Unadjusted.Part.FIRST),
                List.copyOf(protectedSteps));
    }

    /**
     * The months in the contributory period of the retirement pension first paid in {@code firstPayment}, as
     * {@link #estimate} reads the case, and of them those s. 48(2)(a) names by year: a family allowance recipient's
     * whose pensionable earnings are below the average "calculated without regard to subsections (3) and (4)".
     */
    record ChildRearing(int months, Map<Year, Integer> named) {}

    static ChildRearing childRearing(Case c, YearMonth firstPayment) {
        if (c.serviceCanada() != null) {
            return new ChildRearing(0, Map.of());
        }
        var wages = Wages.of(c);
        var read = contributory(c, null, null);
        var base = base(
                payable(read, wages, firstPayment, null),
                wages,
                periodEnd(read, firstPayment),
                Year.of(firstPayment.getYear()),
                firstPayment,
                reaches(YearMonth.from(c.birthDate()), LATEST_AGE).minusMonths(1));
        var byYear = new TreeMap<Year, Integer>();
        for (Block b : named(base.blocks(), base.basic())) {
            byYear.merge(b.year(), b.months(), Integer::sum);
        }
        return new ChildRearing(months(base.blocks()), byYear);
    }

    /**
     * The additional pensionable earnings by month (s. 51(1)(b), (c)): the year's additional unadjusted earnings spread
     * over its months in the additional contributory period (s. 52.1(1), 52.2(1): no month is excluded from it), × the
     * MPEA ÷ the year's YMPE, the first's phased in (51(1.1)); a month excluded by reason of disability the greatest of
     * (i) its value × the YMPE ÷ 12, (ii) the highest value of the 72 months before the month deemed disabled, so, and
     * (iii) its own, × B the same.
     */
    private static List<Block> additionalBlocks(
            Case c,
            Wages wages,
            Unadjusted unadjusted,
            @Nullable Disability disability,
            Ratio mpea,
            YearMonth periodStart,
            YearMonth end,
            boolean firstPart) {
        var blocks = new ArrayList<Block>();
        for (Year y = Year.of(periodStart.getYear()); !y.isAfter(Year.of(end.getYear())); y = y.plusYears(1)) {
            int months = months(y, periodStart, end);
            if (months == 0) {
                continue;
            }
            Ratio phaseIn =
                    Ratio.of(firstPart ? FIRST_ADDITIONAL_PHASE_IN.getOrDefault(y, BigDecimal.ONE) : BigDecimal.ONE);
            Ratio upe = firstPart ? unadjusted.firstAdditional(y) : unadjusted.secondAdditional(y);
            Ratio own = upe.dividedBy(months);
            var byValue = new LinkedHashMap<Ratio, Integer>();
            Ratio ympe = Ratio.of(wages.ympe(y));
            Ratio ownValue = own.times(mpea).dividedBy(ympe).times(phaseIn);
            YearMonth lastOfYear = min(end, y.atMonth(12));
            for (YearMonth m = max(periodStart, y.atMonth(1)); !m.isAfter(lastOfYear); m = m.plusMonths(1)) {
                Ratio value = ownValue;
                if (disability != null) {
                    var d = c.disability(m);
                    if (d.isPresent()) {
                        Ratio deemed = disability.value(d.get(), firstPart).max(disability.earlier(d.get(), firstPart));
                        Ratio earnings = deemed.times(ympe).dividedBy(12).max(own);
                        value = earnings.times(mpea).dividedBy(ympe).times(phaseIn);
                    }
                }
                byValue.merge(value, 1, Integer::sum);
            }
            for (var each : byValue.entrySet()) {
                blocks.add(new Block(y, each.getKey(), each.getValue(), false, 0));
            }
        }
        return blocks;
    }

    /**
     * s. 48(1) to (4): each deduction takes the lowest months. The child-rearing months below the average "may be
     * deducted" (2): the model deducts them where that raises the pension.
     *
     * @param basic   s. 48(3)'s floor, the basic number
     * @param least   s. 48(1)'s divisor at least and s. 48(2)'s floor: the basic number, or 36 for a survivor's
     * @param dropout s. 48(4)'s floor, 120
     */
    // s. 48(4)'s 120 named where it applies, as the Act does.
    @SuppressWarnings("SameParameterValue")
    private static Ratio averageMonthlyPensionableEarnings(
            List<Block> blocks, YearMonth firstPayment, boolean after65, int basic, int least, int dropout) {
        var candidates = named(blocks, least);
        int limit = Math.max(0, months(blocks) - least);
        return afterChildRearing(blocks, firstPayment, after65, basic, least, dropout)
                .max(afterChildRearing(
                        dropLowest(blocks, candidates, limit), firstPayment, after65, basic, least, dropout));
    }

    /**
     * s. 48(2)(a): the months "during which he was a family allowance recipient and during which his pensionable
     * earnings were less than his average monthly pensionable earnings calculated without regard to subsections (3) and
     * (4)", that average s. 48(1)'s over the whole period.
     */
    private static List<Block> named(List<Block> blocks, int least) {
        Ratio average = divide(total(blocks), Math.max(months(blocks), least));
        return blocks.stream()
                .filter(b -> b.childRearing() && b.perMonth().compareTo(average) < 0)
                .toList();
    }

    private static Ratio afterChildRearing(
            List<Block> blocks, YearMonth firstPayment, boolean after65, int basic, int least, int dropout) {
        List<Block> remaining = blocks;
        int months = months(remaining);
        if (after65 && months > basic) {
            int after = remaining.stream().mapToInt(Block::after65).sum();
            remaining = dropLowest(remaining, remaining, Math.min(after, months - basic));
            months = months(remaining);
        }
        if (months > dropout) {
            // s. 48(4): a fraction of a month is a complete month.
            int share = dropoutShare(firstPayment)
                    .multiply(BigDecimal.valueOf(months))
                    .setScale(0, RoundingMode.CEILING)
                    .intValueExact();
            remaining = dropLowest(remaining, remaining, Math.min(share, months - dropout));
            months = months(remaining);
        }
        return divide(total(remaining), Math.max(months, least));
    }

    /** Nothing over no months (a contributory period all disability) is nothing. */
    private static Ratio divide(Ratio total, int months) {
        return months == 0 ? Ratio.ZERO : total.dividedBy(months);
    }

    /** s. 48.1, 48.2. */
    private static Ratio additionalMonthly(List<Block> blocks) {
        int months = months(blocks);
        List<Block> kept =
                months <= ADDITIONAL_MONTHS ? blocks : dropLowest(blocks, blocks, months - ADDITIONAL_MONTHS);
        return total(kept).dividedBy(ADDITIONAL_MONTHS);
    }

    /** Removes {@code count} months, the lowest of {@code from}'s first. */
    private static List<Block> dropLowest(List<Block> blocks, List<Block> from, int count) {
        var order = new ArrayList<>(from);
        order.sort(Comparator.comparing(Block::perMonth));
        var dropped = new HashMap<Block, Integer>();
        int left = count;
        for (Block b : order) {
            if (left == 0) {
                break;
            }
            int take = Math.min(left, b.months());
            dropped.put(b, take);
            left -= take;
        }
        var result = new ArrayList<Block>();
        for (Block b : blocks) {
            int take = dropped.getOrDefault(b, 0);
            if (take < b.months()) {
                result.add(new Block(
                        b.year(),
                        b.perMonth(),
                        b.months() - take,
                        b.childRearing(),
                        Math.min(b.after65(), b.months() - take)));
            }
        }
        return result;
    }

    private static int months(List<Block> blocks) {
        return blocks.stream().mapToInt(Block::months).sum();
    }

    private static Ratio total(List<Block> blocks) {
        return blocks.stream().map(Block::total).reduce(Ratio.ZERO, Ratio::plus);
    }

    /** s. 42(1) "Maximum Pensionable Earnings Average". */
    static BigDecimal mpea(Case c, Wages wages, Year year) {
        return mpea(c.birthDate(), wages, year);
    }

    static BigDecimal mpea(LocalDate birthDate, Wages wages, Year year) {
        return exactMpea(birthDate, wages, year).decimal(MC);
    }

    private static Ratio exactMpea(LocalDate birthDate, Wages wages, Year year) {
        int previous = year.getValue() < 1998 || birthDate.getYear() < 1933 ? 2 : year.getValue() == 1998 ? 3 : 4;
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i <= previous; i++) {
            sum = sum.add(wages.ympe(year.minusYears(i)));
        }
        return Ratio.of(sum).dividedBy(previous + 1L);
    }

    /** s. 46(3.1), Regulations s. 78.3, 78.4. */
    private static BigDecimal adjustmentFactor(YearMonth firstPayment, YearMonth reach65) {
        long months = reach65.until(firstPayment, ChronoUnit.MONTHS);
        if (months == 0) {
            return BigDecimal.ONE;
        }
        if (months < 0) {
            return BigDecimal.ONE.subtract(
                    BigDecimal.valueOf(Math.min(-months, ADJUSTMENT_MONTHS)).multiply(reductionPerMonth(firstPayment)));
        }
        return BigDecimal.ONE.add(
                BigDecimal.valueOf(Math.min(months, ADJUSTMENT_MONTHS)).multiply(increasePerMonth(firstPayment)));
    }

    /** The year's months from {@code from} to {@code to}, inclusive. */
    private static int months(Year year, YearMonth from, YearMonth to) {
        YearMonth first = max(from, year.atMonth(1));
        YearMonth last = to.isBefore(year.atMonth(12)) ? to : year.atMonth(12);
        return last.isBefore(first) ? 0 : (int) first.until(last, ChronoUnit.MONTHS) + 1;
    }

    private static YearMonth max(YearMonth a, YearMonth b) {
        return a.isAfter(b) ? a : b;
    }

    private static YearMonth min(YearMonth a, YearMonth b) {
        return a.isBefore(b) ? a : b;
    }

    /**
     * As ESDC pays: each part to the cent, half up (the Act and Regulations set no rounding of the initial amount). The
     * months' earnings are divided at 34 digits first, so an exact half cent (21 of 448 months at the YMPE: the MPEA ÷
     * 1,024) can come out a hair under it: what's within 10⁻²⁰ of a cent's digit is taken as exact.
     */
    static BigDecimal cents(BigDecimal amount) {
        // One of 20 places or fewer is itself at 20 places: rounded as it stands.
        return amount.scale() <= 20
                ? amount.setScale(2, RoundingMode.HALF_UP)
                : amount.setScale(20, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * A year's unadjusted pensionable earnings in the three parts (s. 53, 53.1, 53.2), with the child-rearing
     * attributions to the additional parts (s. 53.3 to 53.6).
     */
    private static final class Unadjusted {
        private final Case c;
        private final Wages wages;
        private final YearMonth start;
        private final YearMonth end;
        private final YearMonth contributing;
        private final Map<Year, Ratio> first = new HashMap<>();
        private final Map<Year, Ratio> second = new HashMap<>();
        private final Map<Year, Integer> countedByYear = new HashMap<>();
        private final Map<Year, BigDecimal> record;
        private final @Nullable YearMonth receivedThrough;

        /**
         * @param contributing the last month contributions are made in (s. 12(1)(d), 17, 17.1: the 70th birthday's, or
         *                     the month of death): the second additional's maximums aren't prorated for the pension
         */
        Unadjusted(Case c, Wages wages, YearMonth start, YearMonth end, YearMonth contributing) {
            this(c, wages, start, end, contributing, null);
        }

        /**
         * @param receivedThrough the last month whose income received counts (empty: the year's last). s. 44(2)(a)
         *                        counts base contributions made "during the contributor's contributory period", which
         *                        (2)(b)(ii) ends with the month deemed disabled: none on what's received after it, in
         *                        the year deemed, counts toward the minimum qualifying period. So whether a disability
         *                        pension is payable doesn't read the months its payment would exclude (s. 12(1)(b)).
         *                        Self-employed earnings, the year's, are prorated to the months through it, the year's
         *                        contributory period ending then by reason of disability (s. 13(1)(a)(ii)(B)).
         */
        Unadjusted(
                Case c,
                Wages wages,
                YearMonth start,
                YearMonth end,
                YearMonth contributing,
                @Nullable YearMonth receivedThrough) {
            this.receivedThrough = receivedThrough;
            this.c = c;
            this.record = c.record();
            this.wages = wages;
            this.start = start;
            this.end = end;
            this.contributing = contributing;
        }

        /** The year's months in the period not excluded by reason of disability (s. 49(c)). */
        int counted(Year year) {
            return countedByYear.computeIfAbsent(year, y -> notExcluded(y, start, end));
        }

        private int notExcluded(Year year, YearMonth from, YearMonth to) {
            int count = 0;
            YearMonth last = min(to, year.atMonth(12));
            for (YearMonth m = max(from, year.atMonth(1)); !m.isAfter(last); m = m.plusMonths(1)) {
                if (!c.excluded(m)) {
                    count++;
                }
            }
            return count;
        }

        /** Of {@link #counted}, those a family allowance recipient. */
        int recipientMonths(Year year) {
            int count = 0;
            YearMonth last = min(end, year.atMonth(12));
            for (YearMonth m = max(start, year.atMonth(1)); !m.isAfter(last); m = m.plusMonths(1)) {
                if (!c.excluded(m) && c.recipient(m)) {
                    count++;
                }
            }
            return count;
        }

        /**
         * s. 53(1) (s. 53.1(1) the same, s. 8(1.1)): the contributions being on the earnings over s. 19's exemption (s.
         * 8(1), 16), (b) is the earnings up to the maximum, so the least is the earnings or the maximum. The exemption
         * is prorated by the months in the period in the year of 18, 70, death, a disability's start or end ((a)) and,
         * before the pension, in the year it becomes payable ((d), increased only where the earnings pass the YMPE so
         * prorated); the maximum likewise (s. 17, 53(2)). The year the pension starts counts all the year's earnings,
         * as s. 53(1)(a), 53.1(1)(a) and 53.2(1)(a) take the year's.
         */
        Ratio base(Year year) {
            return divided(year, ownBase(year), Part.BASE);
        }

        private Ratio ownBase(Year year) {
            int months = counted(year);
            BigDecimal seContributory = c.contributorySelfEmployed(year, receivedThrough);
            if (months > 0 && seContributory.signum() > 0 && year.getValue() >= 2025) {
                return seUnadjusted(year, months, seContributory)[0];
            }
            Ratio earnings = Ratio.of(earnings(year));
            if (months == 0 || earnings.compareTo(prorated(basicExemption(year), months)) <= 0) {
                return Ratio.ZERO;
            }
            return earnings.min(prorated(wages.ympe(year), months));
        }

        /**
         * Independent s. 10 + s. 53(1)(b)(i)(B) / 53.1(1)(b)(i)(B) / 53.2(1)(b)(iii) for years with self-employed
         * earnings from 2025 onward (Schedules 1 and 2: the year's base rate, 1% and 4% an employee, twice them
         * self-employed).
         * Reading, s. 10(1.2): beside a salary the second additional contribution follows the Act's words (the
         * self-employed earnings alone, up to the additional maximum, over the maximum, minus the salary a second
         * additional contribution was made on), where T1 Schedule 8 Part 5's lines 31 to 42 measure the band the two
         * reach together.
         */
        private Ratio[] seUnadjusted(Year year, int months, BigDecimal seContributory) {
            BigDecimal emp = employmentEarnings(year);
            BigDecimal total = emp.add(seContributory);
            Ratio maximum = prorated(wages.ympe(year), months);
            Ratio exemption = prorated(basicExemption(year), months);
            Ratio totalRatio = Ratio.of(total);
            if (totalRatio.compareTo(exemption) <= 0) {
                return new Ratio[] {Ratio.ZERO, Ratio.ZERO, Ratio.ZERO};
            }
            int maxMonths = maxMonthsForYear(year);
            BigDecimal b = twelfthsCents(wages.ympe(year), maxMonths);
            BigDecimal d = twelfthsCents(wages.yampe(year), maxMonths);
            // s. 19(d)'s year is the one the pension becomes payable in: the month after the period's last, so a
            // period ending with December leaves its year to (a) alone; a disability MQP check (receivedThrough !=
            // null)
            // ends by reason of disability, not a retirement pension starting.
            boolean pensionYear = receivedThrough == null
                    && end.getYear() == year.getValue()
                    && end.getMonthValue() < 12
                    && (c.death() == null || !end.equals(c.death()))
                    && end.isBefore(
                            reaches(YearMonth.from(c.birthDate()), LATEST_AGE).minusMonths(1));
            BigDecimal e = pensionYear
                    ? pensionYearExemptionCents(year, total, months, emp.signum() > 0)
                    : twelfthsCents(basicExemption(year), maxMonths);
            BigDecimal empBaseRate = employeeBaseRate(year);
            BigDecimal empFirstRate = new BigDecimal("0.01");
            BigDecimal empSecondRate = new BigDecimal("0.04");
            BigDecimal seBaseRate = empBaseRate.multiply(BigDecimal.TWO);
            BigDecimal seFirstRate = new BigDecimal("0.02");
            BigDecimal seSecondRate = new BigDecimal("0.08");
            BigDecimal empBasePay = BigDecimal.ZERO;
            BigDecimal empFirstPay = BigDecimal.ZERO;
            BigDecimal empSecondPay = BigDecimal.ZERO;
            BigDecimal seL30;
            BigDecimal seL42;
            if (emp.signum() <= 0) {
                BigDecimal l4 = d.min(seContributory);
                seL42 = l4.subtract(b).max(BigDecimal.ZERO);
                seL30 = l4.subtract(seL42).subtract(e).max(BigDecimal.ZERO);
            } else {
                BigDecimal empBand1 = emp.min(b).subtract(e).max(BigDecimal.ZERO);
                empBasePay = centsHalfUp(empBand1.multiply(empBaseRate));
                empFirstPay = centsHalfUp(empBand1.multiply(empFirstRate));
                empSecondPay =
                        centsHalfUp(emp.min(d).subtract(b).max(BigDecimal.ZERO).multiply(empSecondRate));
                BigDecimal l10 = empBasePay.add(empFirstPay);
                BigDecimal l19 = b.subtract(e).max(BigDecimal.ZERO);
                BigDecimal l20 = l10.divide(empBaseRate.add(empFirstRate), 2, RoundingMode.HALF_UP);
                BigDecimal l21 = l19.subtract(l20).max(BigDecimal.ZERO);
                BigDecimal l22 = seContributory.min(l21);
                BigDecimal l25 = BigDecimal.ZERO;
                BigDecimal l29 = BigDecimal.ZERO;
                if (emp.compareTo(e) < 0) {
                    l25 = e.subtract(emp).max(BigDecimal.ZERO);
                    BigDecimal l28 = seContributory.subtract(l19).max(BigDecimal.ZERO);
                    l29 = l25.subtract(l28).max(BigDecimal.ZERO);
                }
                seL30 = l22.subtract(l29).max(BigDecimal.ZERO);
                BigDecimal l35 = empSecondPay.divide(empSecondRate, 2, RoundingMode.HALF_UP);
                seL42 = seContributory
                        .min(d)
                        .subtract(b)
                        .max(BigDecimal.ZERO)
                        .subtract(l35)
                        .max(BigDecimal.ZERO);
            }
            BigDecimal seBaseReq = centsHalfUp(seL30.multiply(seBaseRate));
            BigDecimal seFirstReq = centsHalfUp(seL30.multiply(seFirstRate));
            BigDecimal seSecondReq = centsHalfUp(seL42.multiply(seSecondRate));
            Ratio empBaseEarn = Ratio.of(empBasePay).dividedBy(Ratio.of(empBaseRate));
            Ratio empFirstEarn = Ratio.of(empFirstPay).dividedBy(Ratio.of(empFirstRate));
            Ratio empSecondEarn = Ratio.of(empSecondPay).dividedBy(Ratio.of(empSecondRate));
            Ratio seBaseEarn = Ratio.of(seBaseReq).dividedBy(Ratio.of(seBaseRate));
            Ratio seFirstEarn = Ratio.of(seFirstReq).dividedBy(Ratio.of(seFirstRate));
            Ratio seSecondEarn = Ratio.of(seSecondReq).dividedBy(Ratio.of(seSecondRate));
            Ratio baseUpe =
                    totalRatio.min(empBaseEarn.plus(seBaseEarn).plus(exemption)).min(maximum);
            Ratio firstUpe = totalRatio
                    .min(empFirstEarn.plus(seFirstEarn).plus(exemption))
                    .min(maximum);
            Ratio additional = prorated(wages.yampe(year), months);
            Ratio overMax = totalRatio.min(additional).minus(maximum).atLeastZero();
            Ratio secondUpe = overMax.min(empSecondEarn.plus(seSecondEarn)).min(additional.minus(maximum));
            return new Ratio[] {baseUpe, firstUpe, secondUpe};
        }

        private int maxMonthsForYear(Year year) {
            YearMonth birth = YearMonth.from(c.birthDate());
            YearMonth from = reaches(birth, CONTRIBUTORY_AGE);
            YearMonth to = reaches(birth, LATEST_AGE).minusMonths(1);
            if (receivedThrough != null && receivedThrough.isBefore(to)) {
                to = receivedThrough;
            }
            if (c.death() != null && c.death().isBefore(to)) {
                to = c.death();
            }
            if (c.electedToStop() != null) {
                if (c.electedToStop().getYear() < year.getValue()) {
                    return 0;
                }
                if (c.electedToStop().getYear() == year.getValue()) {
                    to = min(to, c.electedToStop().minusMonths(1));
                }
            }
            return notExcluded(year, from, to);
        }

        private BigDecimal pensionYearExemptionCents(Year year, BigDecimal total, int before, boolean hasEmployment) {
            BigDecimal yearly = basicExemption(year);
            BigDecimal baseEx = twelfthsCents(yearly, before);
            BigDecimal maxBefore = twelfthsCents(wages.ympe(year), before);
            if (total.compareTo(maxBefore) <= 0) {
                return baseEx;
            }
            int lastPaid = c.death() != null && c.death().getYear() == year.getValue()
                    ? c.death().getMonthValue()
                    : 12;
            int payable = Math.max(0, lastPaid - before);
            int after = 0;
            YearMonth endAfter = reaches(YearMonth.from(c.birthDate()), LATEST_AGE);
            if (c.death() != null && c.death().plusMonths(1).isBefore(endAfter)) {
                endAfter = c.death().plusMonths(1);
            }
            if (c.electedToStop() != null) {
                YearMonth stop = hasEmployment ? c.electedToStop().plusMonths(1) : c.electedToStop();
                if (stop.isBefore(endAfter)) {
                    endAfter = stop;
                }
            }
            if (endAfter.getYear() <= year.getValue()) {
                YearMonth firstAfter = max(year.atMonth(1), endAfter);
                after = months(year, firstAfter, year.atMonth(12));
            }
            int increasing = Math.max(0, payable - after);
            return baseEx.add(twelfthsCents(yearly, increasing).min(total.subtract(maxBefore)));
        }

        private static BigDecimal twelfthsCents(BigDecimal amount, int months) {
            return amount.multiply(BigDecimal.valueOf(months)).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
        }

        private static BigDecimal centsHalfUp(BigDecimal amount) {
            return amount.setScale(2, RoundingMode.HALF_UP);
        }

        private enum Part {
            BASE,
            FIRST,
            SECOND
        }

        /**
         * s. 55.2(5), (5.1), (5.2), with (8), (8.1), (8.2)'s no division: (a) for the base and the first additional,
         * not the second; (c) the contributor's pension falling after their own period; (d) the base's alone. Of a
         * year divided in part, each one's earnings for the months divided are their share of the year's by the
         * months they were earned in (the contributor's counted months; the other's from 18 to 70, before their
         * retirement pension, not excluded).
         */
        private Ratio divided(Year year, Ratio own, Part part) {
            Ratio amount = own;
            for (var d : c.divisions()) {
                if (year.isBefore(d.from()) || year.isAfter(d.to())) {
                    continue;
                }
                int spouseMonths = 0;
                for (int m = 1; m <= 12; m++) {
                    YearMonth month = year.atMonth(m);
                    if (within18To70(d.spouseBirthDate(), month)
                            && (d.spousePensionFrom() == null || month.isBefore(d.spousePensionFrom()))
                            && !d.spouseExcluded(month)) {
                        spouseMonths++;
                    }
                }
                Ratio spouse = spouseUnadjusted(d, year, spouseMonths, part);
                if (part != Part.SECOND
                        && amount.plus(spouse)
                                        .compareTo(
                                                Ratio.of(basicExemption(year)).times(2))
                                <= 0) {
                    continue;
                }
                int divided = 0;
                for (int m = 1; m <= 12; m++) {
                    YearMonth month = year.atMonth(m);
                    boolean in = !month.isBefore(start)
                            && !month.isAfter(end)
                            && within18To70(c.birthDate(), month)
                            && within18To70(d.spouseBirthDate(), month)
                            && (d.spousePensionFrom() == null || month.isBefore(d.spousePensionFrom()))
                            && (part != Part.BASE || (!c.excluded(month) && !d.spouseExcluded(month)));
                    if (in) {
                        divided++;
                    }
                }
                if (divided == 0) {
                    continue;
                }
                Ratio ownShare = share(amount, counted(year), divided);
                Ratio spouseShare = share(spouse, spouseMonths, divided);
                amount = amount.minus(ownShare).plus(ownShare.plus(spouseShare).dividedBy(2));
            }
            return amount;
        }

        /** For each division in {@code c}, the years in {@code [start, end]} that pass s. 55.2(8)(a). */
        List<Set<Year>> dividedYears(Part part) {
            var perDivision = new ArrayList<Set<Year>>();
            for (int i = 0; i < c.divisions().size(); i++) {
                perDivision.add(new TreeSet<>());
            }
            for (Year y = Year.of(start.getYear()); !y.isAfter(Year.of(end.getYear())); y = y.plusYears(1)) {
                Ratio amount;
                if (part == Part.FIRST && y.isBefore(Year.of(FIRST_ADDITIONAL_START.getYear()))) {
                    continue;
                }
                int months = counted(y);
                BigDecimal seContributory = c.contributorySelfEmployed(y, receivedThrough);
                if (part == Part.FIRST) {
                    amount = months > 0 && seContributory.signum() > 0 && y.getValue() >= 2025
                            ? seUnadjusted(y, months, seContributory)[1]
                            : ownBase(y);
                } else {
                    amount = ownBase(y);
                }
                for (int i = 0; i < c.divisions().size(); i++) {
                    var d = c.divisions().get(i);
                    if (y.isBefore(d.from()) || y.isAfter(d.to())) {
                        continue;
                    }
                    int spouseMonths = 0;
                    for (int m = 1; m <= 12; m++) {
                        YearMonth month = y.atMonth(m);
                        if (within18To70(d.spouseBirthDate(), month)
                                && (d.spousePensionFrom() == null || month.isBefore(d.spousePensionFrom()))
                                && !d.spouseExcluded(month)) {
                            spouseMonths++;
                        }
                    }
                    Ratio spouse = spouseUnadjusted(d, y, spouseMonths, part);
                    if (amount.plus(spouse)
                                    .compareTo(Ratio.of(basicExemption(y)).times(2))
                            <= 0) {
                        continue;
                    }
                    perDivision.get(i).add(y);
                    int divided = 0;
                    for (int m = 1; m <= 12; m++) {
                        YearMonth month = y.atMonth(m);
                        boolean in = !month.isBefore(start)
                                && !month.isAfter(end)
                                && within18To70(c.birthDate(), month)
                                && within18To70(d.spouseBirthDate(), month)
                                && (d.spousePensionFrom() == null || month.isBefore(d.spousePensionFrom()))
                                && (part != Part.BASE || (!c.excluded(month) && !d.spouseExcluded(month)));
                        if (in) {
                            divided++;
                        }
                    }
                    if (divided > 0) {
                        Ratio ownShare = share(amount, months, divided);
                        Ratio spouseShare = share(spouse, spouseMonths, divided);
                        amount = amount.minus(ownShare)
                                .plus(ownShare.plus(spouseShare).dividedBy(2));
                    }
                }
            }
            return perDivision.stream().map(Set::copyOf).toList();
        }

        private static Ratio share(Ratio earned, int earnedMonths, int months) {
            if (earnedMonths == 0) {
                return Ratio.ZERO;
            }
            return months >= earnedMonths ? earned : earned.times(months).dividedBy(earnedMonths);
        }

        /** s. 2(2): 18 reached the month after the birthday's, and 70 likewise. */
        private static boolean within18To70(LocalDate birthDate, YearMonth month) {
            YearMonth birth = YearMonth.from(birthDate);
            return !month.isBefore(reaches(birth, CONTRIBUTORY_AGE)) && month.isBefore(reaches(birth, LATEST_AGE));
        }

        /**
         * The other person's year's part, as s. 53, 53.1, 53.2 have it on their months from 18 to 70, before their
         * retirement pension, not excluded.
         */
        private Ratio spouseUnadjusted(Division d, Year year, int months, Part part) {
            Ratio earnings =
                    Ratio.of(months == 0 ? BigDecimal.ZERO : d.spouseEarnings().getOrDefault(year, BigDecimal.ZERO));
            Ratio maximum = prorated(wages.ympe(year), months);
            if (part == Part.SECOND) {
                if (year.isBefore(Year.of(SECOND_ADDITIONAL_START.getYear()))) {
                    return Ratio.ZERO;
                }
                return earnings.min(prorated(wages.yampe(year), months))
                        .minus(maximum)
                        .atLeastZero();
            }
            if (months == 0 || earnings.compareTo(prorated(basicExemption(year), months)) <= 0) {
                return Ratio.ZERO;
            }
            return earnings.min(maximum);
        }

        /**
         * At or under s. 19's exemption: a family allowance recipient's months out of the period (s. 49(d)) and, after
         * the year of the 65th birthday, out of the minimum qualifying period's count (s. 44(3)(a)).
         */
        boolean atOrUnderExemption(Year year) {
            return base(year).compareTo(prorated(basicExemption(year), counted(year))) <= 0;
        }

        /** s. 53.1(1): the same least; s. 53.3, 53.5: replaced by a child-rearing attribution when greater. */
        Ratio firstAdditional(Year year) {
            Ratio known = first.get(year);
            if (known != null) {
                return known;
            }
            Ratio amount = ownFirstAdditional(year);
            for (var child : c.familyAllowance()) {
                Ratio attributed = attributed(child, year, true);
                if (attributed != null) {
                    amount = amount.max(attributed);
                }
            }
            first.put(year, amount);
            return amount;
        }

        private Ratio ownFirstAdditional(Year year) {
            if (year.isBefore(Year.of(FIRST_ADDITIONAL_START.getYear()))) {
                return Ratio.ZERO;
            }
            int months = counted(year);
            BigDecimal seContributory = c.contributorySelfEmployed(year, receivedThrough);
            Ratio own = months > 0 && seContributory.signum() > 0 && year.getValue() >= 2025
                    ? seUnadjusted(year, months, seContributory)[1]
                    : ownBase(year);
            return divided(year, own, Part.FIRST);
        }

        /**
         * s. 53.2(1): the earnings up to the additional maximum over the maximum pensionable earnings, both prorated
         * (s. 53.2(2)); s. 53.4, 53.6: replaced by a child-rearing attribution when greater.
         */
        Ratio secondAdditional(Year year) {
            Ratio known = second.get(year);
            if (known != null) {
                return known;
            }
            Ratio amount = ownSecondAdditional(year);
            for (var child : c.familyAllowance()) {
                Ratio attributed = attributed(child, year, false);
                if (attributed != null) {
                    amount = amount.max(attributed);
                }
            }
            second.put(year, amount);
            return amount;
        }

        private Ratio ownSecondAdditional(Year year) {
            return divided(year, undividedSecondAdditional(year), Part.SECOND);
        }

        private Ratio undividedSecondAdditional(Year year) {
            if (months(year, max(SECOND_ADDITIONAL_START, start), end) == 0) {
                return Ratio.ZERO;
            }
            int months = notExcluded(year, max(SECOND_ADDITIONAL_START, start), end);
            BigDecimal seContributory = c.contributorySelfEmployed(year, receivedThrough);
            if (months > 0 && seContributory.signum() > 0 && year.getValue() >= 2025) {
                return seUnadjusted(year, months, seContributory)[2];
            }
            // (b), those a second additional contribution was made on, is over the year's maximum up to its additional,
            // prorated for 18, 70, death and disability only (s. 17, 17.1); (a) and (c)'s maximums are prorated by the
            // months not excluded.
            Ratio earnings = Ratio.of(earnings(year));
            Ratio maximum = prorated(wages.ympe(year), months);
            Ratio additional = prorated(wages.yampe(year), months);
            int contributory = notExcluded(year, start, contributing);
            Ratio contributed = earnings.min(prorated(wages.yampe(year), contributory))
                    .minus(prorated(wages.ympe(year), contributory))
                    .atLeastZero();
            return earnings.min(additional)
                    .minus(maximum)
                    .atLeastZero()
                    .min(contributed)
                    .min(additional.minus(maximum));
        }

        /**
         * The amount s. 53.3(1) (first) or 53.4(1) (second) attributes for {@code year} for the child whose months
         * {@code child} are, where the year is one they were a family allowance recipient for it and the amount is
         * greater than the year's own (53.1, 53.2) and, for the first, its basic exemption (s. 19, in the year the
         * pension becomes payable 53.3(3)'s); null otherwise.
         */
        private @Nullable Ratio attributed(Months child, Year year, boolean firstAdditional) {
            YearMonth periodStart = max(firstAdditional ? FIRST_ADDITIONAL_START : SECOND_ADDITIONAL_START, start);
            int months = months(year, periodStart, end);
            boolean during = false;
            for (int month = 1; month <= 12 && !during; month++) {
                during = child.includes(year.atMonth(month));
            }
            if (months == 0 || !during) {
                return null;
            }
            Ratio amount = attribution(child, year, months, periodStart, firstAdditional);
            Ratio own = firstAdditional ? ownFirstAdditional(year) : ownSecondAdditional(year);
            boolean overExemption =
                    !firstAdditional || amount.compareTo(prorated(basicExemption(year), counted(year))) > 0;
            return amount.compareTo(own) > 0 && overExemption ? amount : null;
        }

        /**
         * s. 53.3(1), 53.4(1): [(M1 × A + ... + M5 × E + M6 × F + Q) ÷ R] × T for the child the contributor became a
         * family allowance recipient for in {@code child}'s first month: A to E the five years before that year, each
         * its unadjusted earnings ÷ its YMPE (the first's; the second's ÷ the YAMPE less the YMPE), prorated in the
         * year the period begins (53.3(5), 53.4(4)), by its months in the period (M1 at most 12 − M6); M6 the months in
         * the period that year before that month, by F (becameYearShare); Q (the first's only) 0.4 for each month of 36
         * the M's fall short of, R their sum or 36, the greater; T the YMPE (or the difference) for the year
         * attributed; prorated in a year the period begins or ends (53.3(4), 53.4(3)).
         */
        private Ratio attribution(Months child, Year year, int months, YearMonth periodStart, boolean firstAdditional) {
            YearMonth became = child.from();
            Year becameYear = Year.of(became.getYear());
            int m6 = becameYear.getValue() < periodStart.getYear()
                    ? 0
                    : months(becameYear, periodStart, min(end, became.minusMonths(1)));
            Ratio weighted = Ratio.ZERO;
            int counted = 0;
            for (int back = ATTRIBUTION_YEARS; back >= 1; back--) {
                Year y = becameYear.minusYears(back);
                int m = months(y, periodStart, end);
                if (back == ATTRIBUTION_YEARS) {
                    m = Math.min(m, 12 - m6);
                }
                if (m == 0) {
                    continue;
                }
                // 53.3(5), 53.4(4): the year the period begins has its maximums prorated.
                int share = y.getValue() == periodStart.getYear() ? months(y, periodStart, end) : 12;
                Ratio ratio = firstAdditional
                        ? firstAdditional(y).dividedBy(prorated(wages.ympe(y), share))
                        : secondAdditional(y).dividedBy(prorated(band(y), share));
                weighted = weighted.plus(ratio.times(m));
                counted += m;
            }
            if (m6 > 0) {
                weighted = weighted.plus(
                        becameYearShare(child, becameYear, m6, firstAdditional).times(m6));
                counted += m6;
            }
            if (firstAdditional && counted < ATTRIBUTION_MONTHS) {
                weighted = weighted.plus(Ratio.of(ATTRIBUTION_FLOOR).times(ATTRIBUTION_MONTHS - counted));
            }
            Ratio maximum = Ratio.of(firstAdditional ? wages.ympe(year) : band(year));
            Ratio amount =
                    weighted.dividedBy(Math.max(ATTRIBUTION_MONTHS, counted)).times(maximum);
            return prorated(amount, months);
        }

        /**
         * F: (a) "where an amount has been previously attributed by this section for the year in which the contributor
         * became a family allowance recipient with respect to the child, that amount", read as the share of that year's
         * T it is, as A to E are shares (the dollars themselves beside them would make no sense), the greatest of those
         * for the children they became a recipient for earlier; (b)(ii) the lesser of 1 and G/[H × (M6/12)], G the
         * year's own unadjusted earnings, H its YMPE (or the difference).
         */
        private Ratio becameYearShare(Months child, Year becameYear, int m6, boolean firstAdditional) {
            Ratio earlier = null;
            for (var other : c.familyAllowance()) {
                if (other.from().isBefore(child.from())) {
                    Ratio attributed = attributed(other, becameYear, firstAdditional);
                    if (attributed != null && (earlier == null || attributed.compareTo(earlier) > 0)) {
                        earlier = attributed;
                    }
                }
            }
            BigDecimal maximum = firstAdditional ? wages.ympe(becameYear) : band(becameYear);
            if (earlier != null) {
                return earlier.dividedBy(Ratio.of(maximum));
            }
            Ratio own = firstAdditional ? ownFirstAdditional(becameYear) : ownSecondAdditional(becameYear);
            return Ratio.ONE.min(own.dividedBy(prorated(maximum, m6)));
        }

        private BigDecimal band(Year year) {
            return wages.yampe(year).subtract(wages.ympe(year));
        }

        /** s. 12(1)(b) and s. 13: employment + contributory self-employed earnings for {@code year}. */
        private BigDecimal earnings(Year year) {
            if (months(year, start, end) > 0 && counted(year) == 0) {
                return BigDecimal.ZERO;
            }
            return employmentEarnings(year).add(c.contributorySelfEmployed(year, receivedThrough));
        }

        private BigDecimal employmentEarnings(Year year) {
            BigDecimal received = c.received(year, receivedThrough);
            return received != null ? received : record.getOrDefault(year, BigDecimal.ZERO);
        }

        static Ratio prorated(BigDecimal amount, int months) {
            return prorated(Ratio.of(amount), months);
        }

        static Ratio prorated(Ratio amount, int months) {
            return months == 12 ? amount : amount.times(months).dividedBy(12);
        }
    }

    /**
     * The value s. 51.1 (first additional) and 51.2 (second) give each month excluded by reason of disability, one for
     * a disability's months: [(M1 × A + ... + M6 × F + M7 × G) ÷ R] × 0.7, A to F each year's unadjusted earnings ÷ its
     * YMPE (prorated in the year the additional period begins, 51.1(2), 51.2(2)) or any value found for a month of it,
     * the greater, over the six years before the one the contributor became disabled in (s. 51.3), and G the lesser of
     * 1 and that year's ÷ the YMPE × M7 ÷ 12, or any value found for a month of it, the greater; M1 to M7 each year's
     * months in the additional period (M7 the year's to the month disabled, M1 at most 12 − M7), R their sum, at least
     * 1.
     */
    private static final class Disability {
        private final Case c;
        private final Wages wages;
        private final Unadjusted unadjusted;
        private final YearMonth start;
        private final YearMonth end;
        private final Map<Run, Ratio> first = new HashMap<>();
        private final Map<Run, Ratio> second = new HashMap<>();

        Disability(Case c, Wages wages, Unadjusted unadjusted, YearMonth start, YearMonth end) {
            this.c = c;
            this.wages = wages;
            this.unadjusted = unadjusted;
            this.start = start;
            this.end = end;
        }

        Ratio value(Run d, boolean firstPart) {
            var values = firstPart ? first : second;
            Ratio known = values.get(d);
            if (known != null) {
                return known;
            }
            Ratio value = formula(d, firstPart);
            values.put(d, value);
            return value;
        }

        /** s. 51(1)(b)(ii), (c)(ii): before s. 42(2)(b)'s month (s. 51.3 deems only for 51.1 and 51.2). */
        Ratio earlier(Run d, boolean firstPart) {
            Ratio highest = Ratio.ZERO;
            for (YearMonth m = d.deemed().minusMonths(DROP_IN_EARLIER_MONTHS);
                    m.isBefore(d.deemed());
                    m = m.plusMonths(1)) {
                var other = c.disability(m);
                if (other.isPresent() && !other.get().equals(d) && inPeriod(m, firstPart)) {
                    highest = highest.max(value(other.get(), firstPart));
                }
            }
            return highest;
        }

        private boolean inPeriod(YearMonth m, boolean firstPart) {
            YearMonth periodStart = max(firstPart ? FIRST_ADDITIONAL_START : SECOND_ADDITIONAL_START, start);
            return !m.isBefore(periodStart) && !m.isAfter(end);
        }

        /** The greatest value found for a month of {@code year} (an earlier disability's), nil with none. */
        private Ratio foundIn(Year year, Run d, boolean firstPart) {
            Ratio highest = Ratio.ZERO;
            for (YearMonth m = year.atMonth(1); !m.isAfter(year.atMonth(12)); m = m.plusMonths(1)) {
                var other = c.disability(m);
                if (other.isPresent() && other.get().deemed().isBefore(d.deemed()) && inPeriod(m, firstPart)) {
                    highest = highest.max(value(other.get(), firstPart));
                }
            }
            return highest;
        }

        private Ratio formula(Run d, boolean firstPart) {
            YearMonth periodStart = max(firstPart ? FIRST_ADDITIONAL_START : SECOND_ADDITIONAL_START, start);
            Year onset = Year.of(d.became().getYear());
            int m7 = onset.getValue() < periodStart.getYear() ? 0 : months(onset, periodStart, min(end, d.became()));
            Ratio sum = Ratio.ZERO;
            int r = 0;
            for (int back = DROP_IN_YEARS; back >= 1; back--) {
                Year y = onset.minusYears(back);
                int m = months(y, periodStart, end);
                if (back == DROP_IN_YEARS) {
                    m = Math.min(m, 12 - m7);
                }
                if (m == 0) {
                    continue;
                }
                int share = y.getValue() == periodStart.getYear() ? months(y, periodStart, end) : 12;
                Ratio ratio = upe(y, firstPart)
                        .dividedBy(Unadjusted.prorated(wages.ympe(y), share))
                        .max(foundIn(y, d, firstPart));
                sum = sum.plus(ratio.times(m));
                r += m;
            }
            if (m7 > 0) {
                // G: "the lesser of 1 and ... H/[I × (M7/12)]", or a value found for a month of the year.
                Ratio g = Ratio.ONE
                        .min(upe(onset, firstPart).dividedBy(Unadjusted.prorated(wages.ympe(onset), m7)))
                        .max(foundIn(onset, d, firstPart));
                sum = sum.plus(g.times(m7));
                r += m7;
            }
            return sum.dividedBy(Math.max(1, r)).times(Ratio.of(DROP_IN_SHARE));
        }

        private Ratio upe(Year year, boolean firstPart) {
            return firstPart ? unadjusted.firstAdditional(year) : unadjusted.secondAdditional(year);
        }
    }

    /** s. 20(2) after 1997. */
    private static BigDecimal basicExemption(Year year) {
        return year.getValue() > 1997 ? BASIC_EXEMPTION_AFTER_1997 : requireNonNull(BASIC_EXEMPTION.get(year));
    }

    /**
     * The YMPE and YAMPE: published to {@link CppLaw#LAST_PUBLISHED}; after, the planner's wage growth (the case's
     * wages) in s. 18's and 18.1's chain, from that year's YMPE before rounding (T4127).
     */
    static final class Wages {
        private final Growth growth;
        private final Map<Year, BigDecimal> ympe = new HashMap<>();

        Wages(BigDecimal inflationRate) {
            this(Growth.constant(inflationRate));
        }

        Wages(Growth growth) {
            this.growth = growth;
        }

        static Wages of(Case c) {
            return new Wages(c.wages());
        }

        BigDecimal ympe(Year year) {
            BigDecimal published = YMPE.get(year);
            if (published != null) {
                return published;
            }
            if (year.isBefore(LAST_PUBLISHED)) {
                throw new IllegalArgumentException("No YMPE before 1966: " + year);
            }
            return ympe.computeIfAbsent(year, y -> {
                BigDecimal unrounded = LAST_PUBLISHED_YMPE_BEFORE_ROUNDING;
                BigDecimal rounded = requireNonNull(YMPE.get(LAST_PUBLISHED));
                for (Year at = LAST_PUBLISHED.plusYears(1); !at.isAfter(y); at = at.plusYears(1)) {
                    unrounded = unrounded.multiply(growth.in(at), MC);
                    rounded = rounded.max(belowHundred(unrounded));
                }
                return rounded;
            });
        }

        BigDecimal yampe(Year year) {
            BigDecimal published = YAMPE.get(year);
            return published != null ? published : belowHundred(YAMPE_FACTOR.multiply(ympe(year)));
        }

        private static BigDecimal belowHundred(BigDecimal amount) {
            return amount.divide(ROUNDING_MULTIPLE, 0, RoundingMode.FLOOR).multiply(ROUNDING_MULTIPLE);
        }
    }

    /** Exact dollars rounded once to the cent, half up. */
    static BigDecimal cents(Ratio exact) {
        return new BigDecimal(exact.numerator()).divide(new BigDecimal(exact.denominator()), 2, RoundingMode.HALF_UP);
    }

    /**
     * What the law leaves to the planner, taken as the engine states it (docs/model/cpp.md, How it works; the request's
     * {@code inflationRate}, {@code prices}; {@code BreakEven}): a real amount is the nominal one ÷ the prices' growth
     * from the as-of year to the year it starts; in pay a pension is indexed each January by the Pension Index's ratio
     * (its published ones, CppLaw, after them the case's prices standing in for it), to three decimals, never below 1
     * (s. 43(2)), the amount to the cent (s. 45(2), Regulations s. 62); a real stream stays level. A later start breaks
     * even in the first month its running total, from the earlier start's first payment to the 100th birthday's month,
     * reaches the earlier's; totals within a millionth of a dollar are a tie, which reaches it in the window's last
     * month too, though the model's division leaves the later's just under.
     */
    static final class Planner {
        private static final int LAST_AGE = 100;
        private static final BigDecimal TIE = new BigDecimal("0.000001");

        private Planner() {}

        static BigDecimal real(Case c, Pension p) {
            return cents(p.unrounded().divide(index(c, Year.of(p.firstPayment().getYear())), MC));
        }

        /**
         * The Pension Index's ratio from {@code from} to {@code to} (s. 43), {@link #pensionGrowth} each year's:
         * forward, the highest they reached since {@code from}, since a year's index lower than the year before's is
         * taken to be that one (s. 43(2)), so never below 1; an earlier year's, their deflation.
         */
        static BigDecimal pensionIndex(Case c, Year from, Year to) {
            if (to.isBefore(from)) {
                BigDecimal fallen = BigDecimal.ONE;
                for (Year y = to.plusYears(1); !y.isAfter(from); y = y.plusYears(1)) {
                    fallen = fallen.multiply(pensionGrowth(c, y), MC);
                }
                return BigDecimal.ONE.divide(fallen, MC);
            }
            BigDecimal highest = BigDecimal.ONE;
            BigDecimal reached = BigDecimal.ONE;
            for (Year y = from.plusYears(1); !y.isAfter(to); y = y.plusYears(1)) {
                reached = reached.multiply(pensionGrowth(c, y), MC);
                highest = highest.max(reached);
            }
            return highest;
        }

        /**
         * A year's growth of the Pension Index over the year before's: its published ratio (CppLaw), after the last the
         * case's prices standing in for the CPI.
         */
        static BigDecimal pensionGrowth(Case c, Year year) {
            BigDecimal published = PENSION_INDEX_RATIOS.get(year);
            return published != null ? published : c.prices().in(year);
        }

        /** s. 58(1.1), adjusted as s. 45(2) and Regulations s. 62 adjust a benefit; a year before 1986 has 1986's. */
        static BigDecimal flatRate(Case c, Year year) {
            return adjusted(c, FLAT_RATE_1986, FLAT_RATE_YEAR, year);
        }

        /** s. 56(2), commencing in {@code year}, as {@link #flatRate}; a year before 1987 has 1986's. */
        static BigDecimal disabilityFlatRate(Case c, Year year) {
            Year from = Year.of(1987);
            if (year.isBefore(from)) {
                return DISABILITY_FLAT_RATE_1986;
            }
            return adjusted(c, cents(DISABILITY_FLAT_RATE_1987.multiply(pensionGrowth(c, from), MC)), from, year);
        }

        /** s. 59(1), as {@link #flatRate}; a year before 1992 has 1991's. */
        static BigDecimal childBenefit(Case c, Year year) {
            Year from = Year.of(1992);
            if (year.isBefore(from)) {
                return CHILD_BENEFIT_1991;
            }
            return adjusted(
                    c,
                    cents(CHILD_BENEFIT_1991.multiply(pensionGrowth(c, from), MC))
                            .add(CHILD_BENEFIT_1992_ADDED),
                    from,
                    year);
        }

        /** s. 59.2, as {@link #flatRate}. */
        static BigDecimal postRetirementDisabilityBenefit(Case c, Year year) {
            Year from = Year.of(POST_RETIREMENT_DISABILITY_FROM.getYear());
            return adjusted(c, cents(POST_RETIREMENT_DISABILITY_2019.multiply(pensionGrowth(c, from), MC)), from, year);
        }

        static BigDecimal index(Case c, Year year) {
            return c.prices().between(c.asOfYear(), year);
        }

        static @Nullable BreakEven breakEven(
                Case c, YearMonth birthMonth, Pension earlier, Pension later, Stream nominal) {
            var earlierStream = stream(c, earlier, nominal);
            var laterStream = stream(c, later, nominal);
            BigDecimal earlierTotal = BigDecimal.ZERO;
            BigDecimal laterTotal = BigDecimal.ZERO;
            YearMonth until = birthMonth.plusYears(LAST_AGE);
            boolean nearlyBefore = false;
            for (YearMonth month = earlier.firstPayment(); !month.isAfter(until); month = month.plusMonths(1)) {
                earlierTotal = earlierTotal.add(earlierStream.apply(month));
                laterTotal = laterTotal.add(laterStream.apply(month));
                boolean nearly = laterTotal.subtract(earlierTotal).abs().compareTo(TIE) < 0;
                // A tie the model's division leaves just under in the window's last month still reaches the
                // earlier's there: no month after it is left for the tie to fall in.
                boolean reaches = laterTotal.compareTo(earlierTotal) >= 0 || (nearly && month.equals(until));
                if (laterTotal.signum() > 0 && reaches) {
                    long months = birthMonth.until(month, ChronoUnit.MONTHS) + 1;
                    return BreakEven.builder()
                            .age(BigDecimal.valueOf(months).divide(TWELVE, MathContext.DECIMAL64))
                            .month(month)
                            .tie(nearly || nearlyBefore)
                            .build();
                }
                nearlyBefore = nearly;
            }
            return null;
        }

        private static Function<YearMonth, BigDecimal> stream(Case c, Pension p, Stream kind) {
            if (kind == Stream.REAL) {
                BigDecimal index = index(c, Year.of(p.firstPayment().getYear()));
                BigDecimal real = p.unrounded().divide(index, MC);
                return m -> m.isBefore(p.firstPayment())
                        ? BigDecimal.ZERO
                        : p.changes().isEmpty() ? real : p.unroundedAt(m).divide(index, MC);
            }
            if (!p.changes().isEmpty()) {
                // A division after the start changes it from the month after (s. 46(4), 55.2(9)).
                var amounts = new HashMap<YearMonth, BigDecimal>();
                Year from = Year.of(p.firstPayment().getYear());
                return m -> {
                    if (m.isBefore(p.firstPayment())) {
                        return BigDecimal.ZERO;
                    }
                    var change = p.changes().floorKey(m);
                    YearMonth key = change == null || change.getYear() < m.getYear() ? m.withMonth(1) : change;
                    return amounts.computeIfAbsent(key, k -> adjusted(c, p.unroundedAt(m), from, Year.from(m)));
                };
            }
            // Each Pension Index the highest prices reached (s. 43(2)).
            var byYear = new ArrayList<BigDecimal>();
            BigDecimal amount = p.nominal();
            BigDecimal reached = BigDecimal.ONE;
            BigDecimal index = BigDecimal.ONE;
            for (int year = p.firstPayment().getYear(); year <= c.birthDate().getYear() + LAST_AGE; year++) {
                if (year > p.firstPayment().getYear()) {
                    reached = reached.multiply(pensionGrowth(c, Year.of(year)), MC);
                    BigDecimal next = index.max(reached);
                    amount = cents(amount.multiply(next.divide(index, MC).setScale(3, RoundingMode.HALF_UP)));
                    index = next;
                }
                byYear.add(amount);
            }
            int first = p.firstPayment().getYear();
            return m -> m.isBefore(p.firstPayment()) ? BigDecimal.ZERO : byYear.get(m.getYear() - first);
        }
    }

    /** A pension's monthly amounts over time: real (level), or nominal as the law indexes them. */
    enum Stream {
        REAL,
        NOMINAL
    }
}
