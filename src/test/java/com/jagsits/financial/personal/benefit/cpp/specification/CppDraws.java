package com.jagsits.financial.personal.benefit.cpp.specification;

import com.jagsits.financial.common.specification.Generators;
import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.Combinators;
import com.jagsits.financial.common.specification.property.Tuple;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The comparison's draws, arbitraries on the shared draws (common.specification.Generators): the cases, each drawn in
 * stages (a flatMap from its birth, inflation and last age, drawn without edge cases), and the facts a property adds to a case (a survivor, a marriage, a pension sharing, children),
 * each a record of what was drawn that the property builds from. Nothing here is of the law but its ranges.
 */
// DataFlowIssue: a combination passes each draw its arbitrary makes, and a nullable one is checked before it is used.
@SuppressWarnings("DataFlowIssue")
final class CppDraws {

    /**
     * Every year the estimate offers: the as-of year a generated case is drawn in, whose dollars its real amounts are
     * in and from which its projected years are indexed.
     */
    private static final List<Year> OFFERED = CppEngine.offeredYears();

    private CppDraws() {}

    /** An arbitrary drawn for each case, without edge cases: the shared draws weigh their own regions. */
    private static <T> Arbitrary<T> at(Arbitrary<T> arbitrary) {
        return arbitrary.withoutEdgeCases();
    }

    static Arbitrary<Integer> ints(int min, int max) {
        return Generators.between(min, max);
    }

    /** A birth date in the 26 years from {@code firstYear}, any day of the month up to the 28th. */
    static Arbitrary<LocalDate> birthIn(int firstYear) {
        return Combinators.combine(ints(firstYear, firstYear + 25), ints(1, 12), ints(1, 28))
                .as(LocalDate::of);
    }

    // ---- the cases

    /** The case's first draws: its birth date, inflation, last age of work, family allowance runs and as-of year. */
    private record Base(LocalDate birth, BigDecimal rate, int lastAge, int runs, Year asOf) {}

    /** A year's earnings by kind (see {@link #amount}) and the number the kind takes. */
    record Yearly(int kind, int n) {}

    /** Where one year's earnings sit: kind 0 none, 1 {@code n} dollars, 2 n/1000 of the YMPE, 3 the YMPE, 4 n% of the way
     * from it to the YAMPE, 5 n% of the YAMPE. */
    static BigDecimal amount(Yearly yearly, CppModel.Wages wages, Year year) {
        BigDecimal ympe = wages.ympe(year);
        return switch (yearly.kind()) {
            case 0 -> BigDecimal.ZERO;
            case 1 -> BigDecimal.valueOf(yearly.n());
            case 2 ->
                ympe.multiply(BigDecimal.valueOf(yearly.n()), MathContext.DECIMAL64)
                        .divide(BigDecimal.valueOf(1_000), 0, RoundingMode.HALF_UP);
            case 3 -> ympe;
            case 4 ->
                ympe.add(wages.yampe(year)
                        .subtract(ympe)
                        .multiply(BigDecimal.valueOf(yearly.n()))
                        .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP));
            default ->
                wages.yampe(year)
                        .multiply(BigDecimal.valueOf(yearly.n()))
                        .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
        };
    }

    /** One year's earnings: none, a little, part of the YMPE, the YMPE, between, or past the YAMPE. */
    private static Arbitrary<Yearly> yearly() {
        return Arbitraries.frequencyOf(
                Tuple.of(3, Arbitraries.just(new Yearly(0, 0))),
                Tuple.of(1, ints(0, 3_599).map(n -> new Yearly(1, n))),
                Tuple.of(5, ints(0, 999).map(n -> new Yearly(2, n))),
                Tuple.of(3, Arbitraries.just(new Yearly(3, 0))),
                Tuple.of(2, ints(0, 99).map(n -> new Yearly(4, n))),
                Tuple.of(6, ints(100, 199).map(n -> new Yearly(5, n))));
    }

    static Arbitrary<CppModel.Case> cases(LocalDate firstBirth, LocalDate lastBirth) {
        var leapDays = new ArrayList<LocalDate>();
        for (int y = firstBirth.getYear(); y <= lastBirth.getYear(); y++) {
            if (Year.isLeap(y)) {
                LocalDate feb29 = LocalDate.of(y, 2, 29);
                if (!feb29.isBefore(firstBirth) && !feb29.isAfter(lastBirth)) {
                    leapDays.add(feb29);
                }
            }
        }
        Arbitrary<LocalDate> uniformDates =
                ints(0, (int) firstBirth.until(lastBirth, ChronoUnit.DAYS)).map(firstBirth::plusDays);
        Arbitrary<LocalDate> birthDates = leapDays.isEmpty()
                ? uniformDates
                : Arbitraries.frequencyOf(Tuple.of(49, uniformDates), Tuple.of(1, Arbitraries.of(leapDays)));
        Arbitrary<BigDecimal> inflation = Arbitraries.oneOf(
                Arbitraries.just(BigDecimal.ZERO), ints(-100, 500).map(bp -> BigDecimal.valueOf(bp, 4)));
        return Combinators.combine(birthDates, inflation, ints(18, 71), ints(0, 2), Arbitraries.of(OFFERED))
                .as(Base::new)
                .flatMap(b -> at(rest(b)));
    }

    private static Arbitrary<CppModel.Case> rest(Base b) {
        LocalDate birth = b.birth();
        int firstYear = Math.max(1966, birth.getYear() + 18);
        int years = Math.max(0, birth.getYear() + b.lastAge() - firstYear);
        var wages = new CppModel.Wages(b.rate());
        return Combinators.combine(
                        yearly().list().ofSize(years),
                        familyAllowanceRun(birth).list().ofSize(2),
                        disabilities(birth),
                        future(b),
                        growth(b),
                        serviceCanada(),
                        division(birth).injectNull(0.75),
                        division(birth).injectNull(0.75))
                .as((levels, runs, disabilities, future, growth, serviceCanada, division, second) -> {
                    var earnings = new TreeMap<Year, BigDecimal>();
                    for (int i = 0; i < years; i++) {
                        Year y = Year.of(firstYear + i);
                        BigDecimal amount = amount(levels.get(i), wages, y);
                        if (amount.signum() > 0) {
                            earnings.put(y, amount);
                        }
                    }
                    return CppModel.Case.builder()
                            .birthDate(birth)
                            .earnings(earnings)
                            .familyAllowance(runs.subList(0, b.runs()))
                            .disabilities(disabilities)
                            .future(future)
                            .inflationRate(b.rate())
                            .asOfYear(b.asOf())
                            .pricePath(growth.price())
                            .wagePath(growth.wage())
                            .serviceCanada(serviceCanada)
                            .divisions(divisions(division, second, wages))
                            .build();
                });
    }

    /**
     * Service Canada's estimate in place of the record in a sixth, to $18,000 a year at 65, in multiples of $1,200: a
     * month's twelfth in hundreds of dollars, so its product with a factor (four decimals at most) is whole cents,
     * where one with more digits is held to the engine's ten (Money.SCALE) and an exact half cent from it (equal prices
     * and wages) comes a cent apart.
     */
    private static Arbitrary<@Nullable BigDecimal> serviceCanada() {
        return ints(0, 15).map(k -> BigDecimal.valueOf(1_200L * k)).injectNull(5.0 / 6);
    }

    /** Future earnings in a quarter, to a day from the as-of year to the 70th birthday. */
    private static Arbitrary<CppModel.@Nullable Future> future(Base b) {
        LocalDate from = b.asOf().atDay(1);
        long days = Math.max(1, from.until(b.birth().plusYears(70), ChronoUnit.DAYS));
        return Combinators.combine(ints(0, 149_999), ints(0, 1_000_000_000), Generators.chance(1, 1))
                .as((annual, day, indexed) -> CppModel.Future.builder()
                        .annual(BigDecimal.valueOf(annual))
                        .until(from.plusDays(day % days))
                        .indexed(indexed)
                        .build())
                .injectNull(0.75);
    }

    /** The price and wage paths a case has, if any. */
    record Paths(CppModel.@Nullable Growth price, CppModel.@Nullable Growth wage) {}

    /**
     * Prices and wages: both the inflation in a third of the cases, wages at their own rate in a third, and each its
     * own path of rates from -2% to 8% in a third (a simulation's).
     */
    private static Arbitrary<Paths> growth(Base b) {
        int count = Math.max(0, b.birth().getYear() + 101 - b.asOf().getValue());
        Arbitrary<CppModel.Growth> path = Combinators.combine(
                        ints(-100, 499), ints(-200, 800).list().ofSize(count))
                .as((rate, rates) -> {
                    var byYear = new TreeMap<Year, BigDecimal>();
                    for (int i = 0; i < count; i++) {
                        byYear.put(Year.of(b.asOf().getValue() + 1 + i), BigDecimal.valueOf(rates.get(i), 4));
                    }
                    return new CppModel.Growth(BigDecimal.valueOf(rate, 4), byYear);
                });
        return Arbitraries.oneOf(
                Arbitraries.just(new Paths(null, null)),
                ints(-100, 599).map(bp -> new Paths(null, CppModel.Growth.constant(BigDecimal.valueOf(bp, 4)))),
                Combinators.combine(path, path).as(Paths::new));
    }

    /**
     * A child's months as a family allowance recipient, from 20 to 44 (to 69 in an eighth): whole years from a January
     * in half, else from any month, a year to seven long (a child from its birth to its seventh birthday: 84 months).
     */
    private static Arbitrary<CppModel.Months> familyAllowanceRun(LocalDate birth) {
        return Combinators.combine(
                        Arbitraries.frequencyOf(Tuple.of(7, ints(0, 24)), Tuple.of(1, ints(0, 49))),
                        Generators.chance(1, 1),
                        ints(1, 7),
                        ints(1, 12),
                        ints(0, 83))
                .as((offset, wholeYears, years, month, length) -> {
                    int year = birth.getYear() + 20 + offset;
                    if (wholeYears) {
                        return new CppModel.Months(YearMonth.of(year, 1), YearMonth.of(year + years - 1, 12));
                    }
                    YearMonth from = YearMonth.of(year, month);
                    return new CppModel.Months(from, from.plusMonths(length));
                });
    }

    /** One disability of a case: how much earlier it began, whether it ends, its application, the gap after it. */
    private record DisabilitySpell(
            @Nullable Integer becameBack,
            boolean open,
            int ceasesAfter,
            @Nullable Integer appliedAfter,
            int gap) {}

    /**
     * A disability in a fifth of the cases, deemed from 19 to 54 (to 65 in a third; from 1974), ceasing a month to ten
     * years later (or not before 65 in a quarter), the time s. 51.3 deems a month to 30 earlier in a quarter; a second
     * after it in a third of those, from a month to seven years later (within s. 69's five years or not); their
     * earnings left in (s. 12(1)(b)). Whether each pays is the law's.
     */
    private static Arbitrary<List<CppModel.Disabled>> disabilities(LocalDate birth) {
        Arbitrary<DisabilitySpell> spell = Combinators.combine(
                        ints(1, 30).injectNull(0.75),
                        Generators.chance(3, 1),
                        ints(0, 119),
                        ints(0, 15).injectNull(0.5),
                        ints(1, 84))
                .as(DisabilitySpell::new);
        return Combinators.combine(
                        Arbitraries.frequencyOf(Tuple.of(2, ints(0, 35)), Tuple.of(1, ints(0, 46))),
                        ints(1, 12),
                        Generators.chance(2, 1),
                        spell.list().ofSize(2))
                .as((age, month, two, spells) -> {
                    var disabilities = new ArrayList<CppModel.Disabled>();
                    YearMonth deemed = YearMonth.of(birth.getYear() + 19 + age, month);
                    // From 1974: the calculator refuses an earlier one, the CPP as it stood before 1975 being out of
                    // scope.
                    if (deemed.getYear() < 1974) {
                        return disabilities;
                    }
                    int count = two ? 2 : 1;
                    for (int i = 0; i < count; i++) {
                        var s = spells.get(i);
                        YearMonth became = s.becameBack() == null ? deemed : deemed.minusMonths(s.becameBack());
                        YearMonth ceases = i + 1 == count && s.open() ? null : deemed.plusMonths(s.ceasesAfter());
                        // In half, the application up to 15 months after the month deemed (s. 42(2)(b)): S.C. 2007, c.
                        // 11, s. 36.
                        YearMonth applied = s.appliedAfter() == null ? null : deemed.plusMonths(s.appliedAfter());
                        disabilities.add(new CppModel.Disabled(deemed, became, ceases, applied));
                        if (ceases == null) {
                            break;
                        }
                        deemed = ceases.plusMonths(s.gap());
                    }
                    return disabilities;
                })
                .injectNull(0.8)
                .map(list -> list == null ? List.of() : list);
    }

    private static YearMonth max(YearMonth a, YearMonth b) {
        return a.isAfter(b) ? a : b;
    }

    /**
     * A case's divisions: none, one, or with a quarter of those a second, with another spouse, kept where its years
     * come after the first's.
     */
    private static List<CppModel.Division> divisions(
            @Nullable Function<CppModel.Wages, CppModel.Division> first,
            @Nullable Function<CppModel.Wages, CppModel.Division> second,
            CppModel.Wages wages) {
        if (first == null) {
            return List.of();
        }
        var one = first.apply(wages);
        if (second == null) {
            return List.of(one);
        }
        var two = second.apply(wages);
        return two.from().isAfter(one.to()) ? List.of(one, two) : List.of(one);
    }

    /**
     * A division of unadjusted pensionable earnings (s. 55, 55.1): from a year at 16 to 60 for 1 to 25 years, the other
     * born up to ten years either side, earning nothing, under the exemption, to the YMPE or past the YAMPE each year;
     * their pension from 60 to 70 in a fifth, a disability run in a tenth. A function of the wages, which the case's
     * inflation sets. The month it took place (s. 46(6), Regulations s. 54.2): in a quarter none (where the request
     * can leave it out: its last year before the one 60 is reached in), else in its last year (the last of cohabitation
     * or the year apart); in a quarter in its last year; in half any month from 55 to 80 (before 65, from 65 to any
     * start, at or after it, more than 60 months before a start at 70), not before its last year.
     */
    private static Arbitrary<Function<CppModel.Wages, CppModel.Division>> division(LocalDate birth) {
        Arbitrary<Yearly> year = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(new Yearly(0, 0))),
                Tuple.of(1, ints(0, 3_999).map(n -> new Yearly(1, n))),
                Tuple.of(1, ints(0, 999).map(n -> new Yearly(2, n))),
                Tuple.of(1, Arbitraries.just(new Yearly(3, 0))),
                Tuple.of(1, ints(100, 149).map(n -> new Yearly(5, n))));
        Arbitrary<int[]> disabled = Combinators.combine(ints(0, 1_000_000_000), Generators.chance(1, 1), ints(0, 59))
                .as((month, open, after) -> new int[] {month, open ? 1 : 0, after})
                .injectNull(0.9);
        return Combinators.combine(
                        ints(0, 44),
                        ints(0, 24),
                        ints(-3_650, 3_650),
                        year.list().ofSize(25),
                        ints(60, 70).injectNull(0.8),
                        disabled,
                        Arbitraries.frequencyOf(
                                Tuple.of(1, Arbitraries.just(-1)),
                                Tuple.of(1, ints(1, 12).map(m -> -1 - m)),
                                Tuple.of(2, ints(0, 300))))
                .as((offset, length, spouseDays, years, pensionAge, dis, took) -> wages -> {
                    int from = Math.max(1966, birth.getYear() + 16 + offset);
                    int to = from + length;
                    LocalDate spouse = birth.plusDays(spouseDays);
                    var earnings = new TreeMap<Year, BigDecimal>();
                    for (int y = from; y <= to; y++) {
                        earnings.put(Year.of(y), amount(years.get(y - from), wages, Year.of(y)));
                    }
                    YearMonth pension =
                            pensionAge == null ? null : CppModel.reaches(YearMonth.from(spouse), pensionAge);
                    var disabledRuns = new ArrayList<CppModel.Disabled>();
                    if (dis != null) {
                        YearMonth deemed = YearMonth.of(from, 1).plusMonths(dis[0] % (12L * (to - from + 1)));
                        disabledRuns.add(CppModel.Disabled.of(deemed, dis[1] == 1 ? null : deemed.plusMonths(dis[2])));
                    }
                    YearMonth inLastYear = YearMonth.of(to, took < -1 ? -1 - took : 12);
                    YearMonth tookPlace = took >= 0
                            ? max(CppModel.reaches(YearMonth.from(birth), 55).plusMonths(took), YearMonth.of(to, 1))
                            : took == -1
                                            && to
                                                    < CppModel.reaches(YearMonth.from(birth), CppLaw.EARLIEST_AGE)
                                                            .getYear()
                                    ? null
                                    : inLastYear;
                    return new CppModel.Division(
                            Year.of(from), Year.of(to), spouse, earnings, pension, disabledRuns, tookPlace);
                });
    }

    /**
     * The case with its years from {@code from} given by month instead, each year's earnings spread unevenly over its
     * months (some none): by weights from 1 to 10, a quarter of them nil.
     */
    static Arbitrary<CppModel.Case> byMonth(CppModel.Case c, int from) {
        var given = c.earnings().entrySet().stream()
                .filter(e -> e.getKey().getValue() >= from)
                .toList();
        if (given.isEmpty()) {
            return Arbitraries.just(c);
        }
        return at(Combinators.combine(given.stream()
                        .map(e -> Generators.split(e.getValue(), 12))
                        .toList())
                .as(parts -> {
                    var earnings = new TreeMap<Year, BigDecimal>();
                    c.earnings().forEach((year, amount) -> {
                        if (year.getValue() < from) {
                            earnings.put(year, amount);
                        }
                    });
                    var received = new TreeMap<YearMonth, BigDecimal>();
                    for (int i = 0; i < given.size(); i++) {
                        Year year = given.get(i).getKey();
                        for (int m = 0; m < 12; m++) {
                            if (parts.get(i).get(m).signum() != 0) {
                                received.put(year.atMonth(m + 1), parts.get(i).get(m));
                            }
                        }
                    }
                    return c.toBuilder().earnings(earnings).received(received).build();
                }));
    }

    // ---- what a property adds to a case

    /**
     * A marriage up to 499 days before the death (so within the year before it, or past it, near the anniversary too),
     * the Minister satisfied of the contributor's health or not, the couple living together from the marriage, from up
     * to 399 days before it, or from a day after it by the death ({@code kind} 0, 1, 2; none for 0).
     */
    record MarriageDraw(int before, int kind, int cohabitedBefore, int cohabitedAfter, boolean satisfied) {

        CppModel.Marriage at(LocalDate died) {
            LocalDate married = died.minusDays(before);
            LocalDate cohabited = switch (kind) {
                case 0 -> null;
                case 1 -> married.minusDays(cohabitedBefore);
                default -> married.plusDays(cohabitedAfter % (ChronoUnit.DAYS.between(married, died) + 1));
            };
            return new CppModel.Marriage(married, cohabited, satisfied);
        }
    }

    static Arbitrary<MarriageDraw> marriages() {
        return Combinators.combine(
                        ints(0, 499), ints(0, 2), ints(0, 399), ints(0, 1_000_000_000), Generators.chance(1, 1))
                .as(MarriageDraw::new);
    }

    /** The own disability pensions of a survivor (see {@link CppModelComparisonTest}'s withDisabilityPensions). */
    record PensionDraw(boolean quick, int length, int base, int firstAdditional, int secondAdditional, int gap) {}

    /**
     * What a survivor's own disability pensions draw: where the first is deemed against the death, one or two pensions,
     * whether the survivor's own disabled months are given, their own retirement pension from 65 (a third), and s.
     * 58(7)'s request (absent, granted, or present with non-granted Regulations s. 54.4 / s. 58(7) flag combinations).
     */
    record PensionsDraw(
            int deemedOffset,
            boolean two,
            List<PensionDraw> pensions,
            boolean disabled,
            @Nullable Integer ownBase,
            CppModel.@Nullable FullDisabilityRequest fullRequest) {}

    static Arbitrary<PensionsDraw> pensions() {
        Arbitrary<PensionDraw> pension = Combinators.combine(
                        Generators.chance(4, 1),
                        ints(0, 239),
                        ints(0, 120_000),
                        ints(0, 30_000),
                        ints(0, 30_000),
                        ints(2, 36))
                .as(PensionDraw::new);
        Arbitrary<CppModel.@Nullable FullDisabilityRequest> fullRequest = Arbitraries.frequencyOf(
                        Tuple.of(4, Arbitraries.just(CppModel.FullDisabilityRequest.granted())),
                        Tuple.of(
                                2,
                                Arbitraries.of(
                                        new CppModel.FullDisabilityRequest(false, false, true),
                                        new CppModel.FullDisabilityRequest(true, true, true),
                                        new CppModel.FullDisabilityRequest(true, false, false),
                                        new CppModel.FullDisabilityRequest(false, true, true),
                                        new CppModel.FullDisabilityRequest(false, false, false),
                                        new CppModel.FullDisabilityRequest(true, true, false),
                                        new CppModel.FullDisabilityRequest(false, true, false))))
                .injectNull(0.25);
        return Combinators.combine(
                        ints(-60, 60),
                        Generators.chance(2, 1),
                        pension.list().ofSize(2),
                        Generators.chance(1, 1),
                        ints(0, 149_999).injectNull(2.0 / 3),
                        fullRequest)
                .as(PensionsDraw::new);
    }

    /** The survivor's disabled spells before 2019 (s. 58(1)(a)(ii)): a first from {@code fromOffset}, a second after. */
    record SpellsDraw(int fromOffset, int count, List<SpellDraw> spells) {}

    /** A disabled spell: open, or of {@code length} months, then {@code gap} months before the next. */
    record SpellDraw(boolean open, int length, int gap) {}

    /**
     * What the survivor of a death before 2019 draws: dependent children to any of the 120 months after the death in
     * half, disabled for a run of months in a third (a second spell after a recovery: s. 58(1)(a)(ii)'s reduction for
     * each cessation), their own pension from 60 to 75 in a fifth.
     */
    record Before2019Draw(
            @Nullable Integer childrenMonths,
            @Nullable SpellsDraw disabled,
            int startAge,
            @Nullable Integer ownBase) {}

    static Arbitrary<Before2019Draw> before2019() {
        Arbitrary<SpellDraw> spell = Combinators.combine(Generators.chance(2, 1), ints(0, 47), ints(2, 25))
                .as(SpellDraw::new);
        Arbitrary<SpellsDraw> spells = Combinators.combine(
                        ints(-24, 59), ints(1, 2), spell.list().ofSize(2))
                .as(SpellsDraw::new);
        return Combinators.combine(
                        ints(0, 120).injectNull(0.5),
                        spells.injectNull(2.0 / 3),
                        ints(60, 75),
                        ints(0, 99_999).injectNull(0.8))
                .as(Before2019Draw::new);
    }

    /** One run at school of a child: its months, whether part-time, and the gap after it (a month in a third). */
    record SchoolDraw(int length, boolean partTime, boolean month, int gap) {}

    /**
     * One child of a disabled contributor: born when the contributor is 18 to 50 (one after the death in a tenth),
     * at school in runs from 17 to 26 (or not at all in a quarter), dying in a twentieth.
     */
    record ChildDraw(
            int bornMonths,
            boolean afterDeath,
            int afterDeathMonths,
            int afterDeathDay,
            boolean schooled,
            int firstOffset,
            List<SchoolDraw> spells,
            @Nullable Integer diedMonths) {}

    /** The disabled contributor's death (half), a survivor (half of those) and one to three children. */
    record ChildrenDraw(boolean dies, boolean survivor, List<ChildDraw> children, int count) {}

    static Arbitrary<ChildrenDraw> children() {
        Arbitrary<SchoolDraw> school = Combinators.combine(
                        ints(0, 29), Generators.chance(2, 1), Generators.chance(2, 1), ints(1, 12))
                .as(SchoolDraw::new);
        Arbitrary<ChildDraw> child = Combinators.combine(
                        ints(0, 12 * 33 - 1),
                        Generators.chance(9, 1),
                        ints(0, 8),
                        ints(1, 28),
                        Generators.chance(1, 3),
                        ints(0, 23),
                        school.list().ofMinSize(1).ofMaxSize(12),
                        ints(0, 12 * 25 - 1).injectNull(0.95))
                .as(ChildDraw::new);
        return Combinators.combine(
                        Generators.chance(1, 1),
                        Generators.chance(1, 1),
                        child.list().ofSize(3),
                        ints(1, 3))
                .as(ChildrenDraw::new);
    }

    /** The sharing's facts: its approval, the cohabitation, living apart, a divorce, the contributor's death. */
    record SharingDraw(
            int approvedAfter,
            boolean cohabits,
            int cohabitedDraw,
            @Nullable Integer apart,
            @Nullable Integer divorcedAfter,
            @Nullable Integer death) {}

    /** The spouse's: whether a contributor, their death, their record by month and its election, a later start. */
    record SpouseDraw(
            boolean contributor,
            @Nullable Integer death,
            boolean byMonth,
            int electionYear,
            int electionMonth,
            @Nullable Integer contributorAfter) {}

    static Arbitrary<SharingDraw> sharing() {
        return Combinators.combine(
                        ints(0, 35),
                        Generators.chance(1, 3),
                        ints(0, 1_000_000_000),
                        ints(0, 119).injectNull(0.8),
                        ints(0, 119).injectNull(0.9),
                        ints(0, 119).injectNull(2.0 / 3))
                .as(SharingDraw::new);
    }

    static Arbitrary<SpouseDraw> spouse() {
        return Combinators.combine(
                        Generators.chance(1, 3),
                        ints(0, 119).injectNull(2.0 / 3),
                        Generators.chance(1, 1),
                        ints(0, 1),
                        ints(1, 12),
                        ints(1, 120).injectNull(0.8))
                .as(SpouseDraw::new);
    }

    /** A pension taken by the survivor: its base, first and second additional parts, in cents. */
    record Own(int base, int first, int second) {}

    static Arbitrary<Own> own() {
        return Combinators.combine(ints(0, 150_000), ints(0, 40_000), ints(0, 40_000))
                .as(Own::new);
    }

    /**
     * A run of the survivor's post-retirement disability benefit: from {@code startOffset} months after their own
     * pension's first payment (before it in a share: refused, s. 44(1)(h)), {@code length} months more, then
     * {@code gap} months to the next.
     */
    record BenefitRunDraw(int startOffset, int length, int gap) {}

    /**
     * The survivor's own pension beside a survivor's pension (s. 46(5), 58(2)): their age at the death from 55 to 67
     * (born in November or December in a quarter, so the month of reaching 65 is December or January), their own
     * pension from 60 to 70 with its parts (the base to $2,500, past s. 58(2)'s ceiling in a share, so (c) brings the
     * survivor's pension to nil), the factor given in a third (from 0.300 to 1.500: above 1.42 refused), the amounts
     * given in a later estimate year in a quarter, and none, one or two benefit runs beside an own pension begun before
     * 65, ending by the month of reaching 65 but where its length is the most drawn (refused, s. 70.02(b)).
     */
    record OwnBesideDraw(
            int ageAtDeath,
            boolean lateBirthday,
            int startAge,
            Own own,
            @Nullable Integer factor,
            int laterEstimate,
            int runs,
            List<BenefitRunDraw> benefitRuns) {}

    static Arbitrary<OwnBesideDraw> ownBeside() {
        Arbitrary<BenefitRunDraw> run =
                Combinators.combine(ints(-3, 60), ints(0, 30), ints(1, 12)).as(BenefitRunDraw::new);
        return Combinators.combine(
                        ints(55 * 12, 67 * 12),
                        Generators.chance(3, 1),
                        ints(60, 70),
                        Combinators.combine(ints(0, 250_000), ints(0, 40_000), ints(0, 40_000))
                                .as(Own::new),
                        ints(300, 1500).injectNull(2.0 / 3),
                        Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(0)), Tuple.of(1, ints(1, 3))),
                        Arbitraries.frequencyOf(
                                Tuple.of(2, Arbitraries.just(0)),
                                Tuple.of(1, Arbitraries.just(1)),
                                Tuple.of(1, Arbitraries.just(2))),
                        run.list().ofSize(2))
                .as(OwnBesideDraw::new);
    }

    /**
     * A division of the survivor's own earnings after their pension's start that reworks it (s. 46(4), 55.2(9)): its
     * first month after the one before (the first payment, or the rework before), {@code kind} 0 within the eleven
     * months after it, 1 a January one to four years on, 2 one to 120 months on ({@code after}); its parts in cents,
     * drawn apart from the start's (so above and below them, a part nil in a share), and s. 46(4)'s factor in
     * thousandths: below 1, exactly 1 or above it, to 1.42 (s. 46(3.1)'s most).
     */
    record ReworkDraw(int kind, int after, int base, int first, int second, int factor) {

        /** The month the rework is first paid for, after {@code previous}. */
        YearMonth from(YearMonth previous) {
            return switch (kind) {
                case 0 -> previous.plusMonths(1 + after % 11);
                case 1 -> YearMonth.of(previous.getYear() + 1 + after % 4, 1);
                default -> previous.plusMonths(after);
            };
        }
    }

    /** None, one or two reworks, as often each. */
    static Arbitrary<List<ReworkDraw>> reworks() {
        Arbitrary<Integer> additional =
                Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(0)), Tuple.of(4, ints(0, 40_000)));
        return Combinators.combine(
                        ints(0, 2),
                        ints(1, 120),
                        Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(0)), Tuple.of(6, ints(0, 250_000))),
                        additional,
                        additional,
                        Arbitraries.frequencyOf(
                                Tuple.of(1, Arbitraries.just(1000)),
                                Tuple.of(3, ints(300, 999)),
                                Tuple.of(2, ints(1001, 1420))))
                .as(ReworkDraw::new)
                .list()
                .ofMinSize(0)
                .ofMaxSize(2);
    }

    /** What a long record's disability draws: the birth, the deemed month, the years of full earnings and after. */
    record LongRecordDraw(
            LocalDate birth,
            int deemedYear,
            int deemedMonth,
            int full,
            List<Boolean> later,
            @Nullable Integer becameBack,
            @Nullable Integer appliedAfter) {}

    static Arbitrary<LongRecordDraw> longRecords() {
        return Combinators.combine(
                        birthIn(1940),
                        ints(2004, 2011),
                        ints(1, 12),
                        ints(22, 30),
                        Generators.chance(2, 1).list().ofSize(60),
                        ints(1, 30).injectNull(0.5),
                        ints(0, 15).injectNull(0.25))
                .as(LongRecordDraw::new);
    }

    /** What a family allowance recipient's disability draws (s. 44(2.2)). */
    record FamilyDraw(
            LocalDate birth,
            int childAge,
            int childDays,
            boolean bornGiven,
            @Nullable Integer shortBy,
            int becameMonth,
            int deemedAfter,
            List<Integer> earned) {}

    static Arbitrary<FamilyDraw> families() {
        // -1: no earnings that year
        Arbitrary<Integer> earned =
                Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(-1)), Tuple.of(1, ints(0, 5_999)));
        return Combinators.combine(
                        birthIn(1955),
                        ints(24, 34),
                        ints(0, 364),
                        Generators.chance(1, 3),
                        ints(0, 129).injectNull(0.5),
                        ints(1, 12),
                        ints(16, 40),
                        earned.list().ofSize(45))
                .as(FamilyDraw::new);
    }
}
