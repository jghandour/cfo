package com.jagsits.financial.payroll.specification;

import static com.jagsits.financial.common.specification.Generators.all;
import static com.jagsits.financial.common.specification.Generators.between;
import static com.jagsits.financial.common.specification.Generators.centsUpTo;
import static com.jagsits.financial.common.specification.Generators.chance;
import static com.jagsits.financial.common.specification.Generators.partOf;
import static com.jagsits.financial.common.specification.Generators.sometimes;
import static com.jagsits.financial.payroll.specification.PayrollDraws.money;

import com.jagsits.financial.common.specification.Generators;
import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.Combinators;
import com.jagsits.financial.common.specification.property.Tuple;
import com.jagsits.financial.payroll.specification.PayrollModel.Frequency;
import com.jagsits.financial.payroll.specification.PayrollModel.NonPeriodic;
import com.jagsits.financial.payroll.specification.PayrollModel.YearToDate;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Employee;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Employer;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Group;
import com.jagsits.financial.payroll.specification.PayrollYearModel.HealthTax;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Member;
import com.jagsits.financial.payroll.specification.PayrollYearModel.NotRecovered;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Opening;
import com.jagsits.financial.payroll.specification.PayrollYearModel.OtherEmployer;
import com.jagsits.financial.payroll.specification.PayrollYearModel.OtherPaid;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Paid;
import com.jagsits.financial.payroll.specification.PayrollYearModel.PastYear;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Remitting;
import com.jagsits.financial.payroll.specification.PayrollYearModel.WoundUp;
import com.jagsits.financial.payroll.specification.PayrollYearModel.WoundUpClass;
import com.jagsits.financial.payroll.specification.PayrollYearModel.WoundUpHolding;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/**
 * The comparison's employers' years, drawn stage by stage, each stage from the employer so far (a flatMap): the year
 * and its employees, each on a schedule from a drawn first pay, employed for a run of it, paid at a rate that may
 * change, with an occasional missed pay paid as arrears with the next, bonuses and retroactive increases; the remitting
 * facts, the years before given by month at times; the Employer Health Tax's facts, its groups' other members last.
 * Amounts from the shared draws (common.specification.Generators), each stage without edge cases ({@link #at}).
 */
// DataFlowIssue: a combination passes each draw its arbitrary makes, and a nullable one is checked before it is used.
@SuppressWarnings("DataFlowIssue")
final class PayrollYearDraws {

    private PayrollYearDraws() {}

    /** The years drawn: the year after the first published through the projected ones after the last. */
    static final List<Year> YEARS = IntStream.rangeClosed(
                    PayrollLaw.FIRST_PUBLISHED.plusYears(1).getValue(), PayrollLaw.LAST_PUBLISHED.getValue() + 14)
            .mapToObj(Year::of)
            .toList();

    private static final List<Frequency> FREQUENCIES = List.of(
            Frequency.WEEKLY,
            Frequency.WEEKLY,
            Frequency.BIWEEKLY,
            Frequency.BIWEEKLY,
            Frequency.SEMI_MONTHLY,
            Frequency.MONTHLY,
            Frequency.QUARTERLY,
            Frequency.SEMI_ANNUALLY,
            Frequency.YEARLY);

    /** Employers in {@code in}, or in YEARS (the last published a third of the time) where it's none. */
    static Arbitrary<Employer> employers(@Nullable Year in) {
        return employers(in, Arbitraries::just);
    }

    /**
     * Employers in {@code in}, each changed by {@code change} before its remittances' and payroll tax's years and
     * groups are drawn to fit its remuneration ({@link #pastTheCash}'s).
     */
    static Arbitrary<Employer> employers(
            @Nullable Year in, java.util.function.Function<Employer, Arbitrary<Employer>> change) {
        Arbitrary<Year> year = in != null
                ? Arbitraries.just(in)
                : Arbitraries.frequencyOf(
                        Tuple.of(1, Arbitraries.just(YEARS.getFirst())), Tuple.of(2, Arbitraries.of(YEARS)));
        Arbitrary<Integer> count = Arbitraries.frequencyOf(Tuple.of(3, between(1, 3)), Tuple.of(1, between(1, 6)));
        return Combinators.combine(year, count, chance(3, 1), between(-20_000, 59_999))
                .as(Tuple::of)
                .flatMap(t -> {
                    BigDecimal inflation = t.get3() ? BigDecimal.ZERO : BigDecimal.valueOf(t.get4(), 6);
                    return at(Combinators.combine(
                                    all(t.get2(), i -> employee(t.get1())),
                                    remitting(t.get1()),
                                    healthTax(t.get1()),
                                    PayrollDraws.divergentWageInflation(t.get1(), inflation))
                            .as((employees, remitting, healthTax, wageInflation) -> Employer.builder()
                                    .year(t.get1())
                                    .inflation(inflation)
                                    .wageInflation(wageInflation)
                                    .employees(employees)
                                    .remitting(remitting)
                                    .healthTax(healthTax)
                                    .build()));
                })
                .flatMap(e -> at(change.apply(e)))
                .flatMap(e -> at(notDeducted(e)))
                .flatMap(e -> at(sourcesNotDeducted(e)))
                .flatMap(e -> at(byMonth(e)))
                .flatMap(e -> at(healthTaxYears(e)));
    }

    /**
     * What the employer states it didn't deduct of the lines each pay's employee directs (T4127's F2, U1, F and F3):
     * left out most of the time; a time in four, on about half the pays, each line stated or not
     * (PayrollDraws.notDeducted), whether the cash is short or not ({@link #pastTheCash}'s); a time in twelve, one
     * pay's support raised past its cash and stated deducted whole, which both sides refuse.
     */
    private static Arbitrary<Employer> notDeducted(Employer e) {
        List<Integer> paid = IntStream.range(0, e.employees().size())
                .filter(i -> !e.employees().get(i).pays().isEmpty())
                .boxed()
                .toList();
        if (paid.isEmpty()) {
            return Arbitraries.just(e);
        }
        Arbitrary<Employer> stated = all(
                        e.employees().size(), i -> at(stated(e.employees().get(i))))
                .map(employees -> e.toBuilder().employees(employees).build());
        Arbitrary<Employer> pastIt = Arbitraries.of(paid)
                .flatMap(i -> at(Combinators.combine(
                                between(0, e.employees().get(i).pays().size() - 1), money(0, 2_000))
                        .as((k, over) -> {
                            Employee employee = e.employees().get(i);
                            var pays = new ArrayList<>(employee.pays());
                            Paid pay = pays.get(k);
                            pays.set(
                                    k,
                                    pay.toBuilder()
                                            .support(pay.grossPay()
                                                    .add(pay.arrears())
                                                    .add(pay.cashBonus())
                                                    .add(over))
                                            .supportNotDeducted(BigDecimal.ZERO)
                                            .build());
                            var employees = new ArrayList<>(e.employees());
                            employees.set(i, employee.toBuilder().pays(pays).build());
                            return e.toBuilder().employees(employees).build();
                        })));
        return Arbitraries.frequencyOf(Tuple.of(8, Arbitraries.just(e)), Tuple.of(3, stated), Tuple.of(1, pastIt));
    }

    /**
     * What the employer states it didn't deduct of each pay's CPP (C, C2) and EI: left out most of the time; a time in
     * four, on about half the pays, each line stated or not (PayrollDraws.sourceNotDeducted) of the pay's line as the
     * model works it with nothing stated (a statement moves the later pays' lines, so a whole line stated may be past
     * one: refused), whether the cash is short or not ({@link #pastTheCash}'s).
     */
    private static Arbitrary<Employer> sourcesNotDeducted(Employer e) {
        if (e.employees().stream().allMatch(employee -> employee.pays().isEmpty())) {
            return Arbitraries.just(e);
        }
        Arbitrary<Employer> stated = Arbitraries.lazy(() -> all(
                        e.employees().size(),
                        i -> at(sourcesStated(e, e.employees().get(i))))
                .map(employees -> e.toBuilder().employees(employees).build()));
        return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(e)), Tuple.of(1, stated));
    }

    /** {@code employee}'s pays, about half of them stating what the employer didn't deduct of the CPP and EI. */
    private static Arbitrary<Employee> sourcesStated(Employer e, Employee employee) {
        if (employee.pays().isEmpty()) {
            return Arbitraries.just(employee);
        }
        List<PayrollYearModel.PayResult> worked = PayrollYearModel.employee(
                        e.toBuilder().year(PayrollYearModel.requestYear(e)).build(), employee)
                .pays();
        List<Integer> order = IntStream.range(0, employee.pays().size())
                .boxed()
                .sorted(Comparator.comparing(k -> employee.pays().get(k).date()))
                .toList();
        return all(employee.pays().size(), k -> {
                    Paid paid = employee.pays().get(k);
                    PayrollModel.Pay pay = worked.get(order.indexOf(k)).pay();
                    Arbitrary<Paid> stated = Combinators.combine(
                                    PayrollDraws.sourceNotDeducted(pay.cpp()),
                                    PayrollDraws.sourceNotDeducted(pay.secondCpp()),
                                    PayrollDraws.sourceNotDeducted(pay.ei()))
                            .as((cpp, second, ei) -> paid.toBuilder()
                                    .cppNotDeducted(cpp)
                                    .secondNotDeducted(second)
                                    .eiNotDeducted(ei)
                                    .build());
                    return at(chance(1, 1).flatMap(s -> s ? stated : Arbitraries.just(paid)));
                })
                .map(pays -> employee.toBuilder().pays(pays).build());
    }

    /** {@code e}'s pays, about half of them with what the employer states it didn't deduct. */
    private static Arbitrary<Employee> stated(Employee e) {
        return all(
                        e.pays().size(),
                        k -> at(chance(1, 1)
                                .flatMap(s -> s
                                        ? stated(e.pays().get(k))
                                        : Arbitraries.just(e.pays().get(k)))))
                .map(pays -> e.toBuilder().pays(pays).build());
    }

    private static Arbitrary<Paid> stated(Paid p) {
        return Combinators.combine(
                        PayrollDraws.notDeducted(p.support()),
                        PayrollDraws.notDeducted(p.unionDues()),
                        PayrollDraws.notDeducted(p.rpp().subtract(Objects.requireNonNull(p.employerPaid()))),
                        PayrollDraws.notDeducted(p.bonusRpp().subtract(Objects.requireNonNull(p.bonusEmployerPaid()))))
                .as((support, dues, rpp, bonusRpp) -> p.toBuilder()
                        .supportNotDeducted(support)
                        .unionDuesNotDeducted(dues)
                        .rppNotDeducted(rpp)
                        .bonusRppNotDeducted(bonusRpp)
                        .build());
    }

    /**
     * {@code e} with pays short of cash: some employees' pays given a large non-cash benefit (every pay, or one in a
     * few, so the pays between have cash to recover from); and, after the first published year, earlier payments'
     * amounts not recovered, dated so their 12 months end near the first pay (a few days before it, refused, to some
     * months after); now and then an employee paid nothing in the year but its lapses ({@link #lapsesAlone}), or
     * nothing at all (refused). A request with no pays takes its inflation from the request's prices (PayrollEngine).
     */
    static Arbitrary<Employer> pastTheCash(Employer e) {
        boolean earlier = e.year().isAfter(PayrollLaw.FIRST_PUBLISHED);
        return all(
                        e.employees().size(),
                        i -> at(
                                earlier
                                        ? Arbitraries.frequencyOf(
                                                Tuple.of(
                                                        10,
                                                        shortOfCash(
                                                                e.employees().get(i), true)),
                                                Tuple.of(
                                                        2,
                                                        lapsesAlone(
                                                                e.year(),
                                                                e.employees().get(i))),
                                                Tuple.of(
                                                        1,
                                                        nothingAtAll(
                                                                e.employees().get(i))),
                                                Tuple.of(
                                                        2,
                                                        estatePayOnPayDay(
                                                                e.employees().get(i))))
                                        : Arbitraries.frequencyOf(
                                                Tuple.of(
                                                        4,
                                                        shortOfCash(
                                                                e.employees().get(i), false)),
                                                Tuple.of(
                                                        1,
                                                        estatePayOnPayDay(
                                                                e.employees().get(i))))))
                .map(employees -> e.toBuilder().employees(employees).build());
    }

    /**
     * An employee paid nothing in the year whose earlier payments' amounts lapse in it (PayrollRequest's pays: "Empty
     * only where deductionsNotRecovered lapse in the year"): one to three, dated in the year before (a few on one day),
     * now and then a later one dated in the year or lapsing before or after it (refused); the first always lapses in
     * the year, which, with no pays, it gives the request.
     */
    private static Arbitrary<Employee> lapsesAlone(Year year, Employee e) {
        LocalDate start = LocalDate.of(year.getValue() - 1, 1, 1);
        int days = start.lengthOfYear();
        Arbitrary<Integer> inTheYearBefore = between(0, days - 1);
        Arbitrary<Integer> day = Arbitraries.frequencyOf(
                Tuple.of(12, inTheYearBefore), Tuple.of(1, between(-3, -1)), Tuple.of(1, between(days, days + 3)));
        // The first lapses in the drawn year: with no pays, the request's year is its (requestYear), and the employer's
        // facts (its cessations, the years subject to the payroll tax) were drawn for this one.
        Arbitrary<NotRecovered> first = lapse(start, inTheYearBefore);
        Arbitrary<NotRecovered> later = lapse(start, day);
        // A third of the time a death, the employee's own (no pay to give it): mostly in the year, now and then in the
        // year before or after it (refused at dateOfDeath).
        LocalDate yearStart = LocalDate.of(year.getValue(), 1, 1);
        int yearDays = year.length();
        Arbitrary<@Nullable LocalDate> death = orNone(
                2,
                1,
                Arbitraries.frequencyOf(
                                Tuple.of(10, between(0, yearDays - 1)),
                                Tuple.of(1, between(-30, -1)),
                                Tuple.of(1, between(yearDays, yearDays + 30)))
                        .map(yearStart::plusDays));
        return Combinators.combine(
                        at(first), between(0, 2).flatMap(n -> at(all(n, k -> at(later)))), chance(2, 1), death)
                .as((firstEntry, laterEntries, again, died) -> {
                    var all = new ArrayList<NotRecovered>();
                    all.add(firstEntry);
                    all.addAll(laterEntries);
                    if (again) {
                        all.add(all.getFirst().toBuilder()
                                .cpp(all.getFirst().ei())
                                .second(null)
                                .ei(all.getFirst().cpp())
                                .build());
                    }
                    return nothingPaid(e)
                            .deductionsNotRecovered(all)
                            .dateOfDeath(died)
                            .build();
                });
    }

    /**
     * Of an earlier payment's CPP not deducted, its C2 (the request's secondAdditionalCpp): one time in four some, up
     * to $40.
     */
    private static Arbitrary<BigDecimal> secondNotDeducted() {
        return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(BigDecimal.ZERO)), Tuple.of(1, money(0, 40)));
    }

    /** An earlier payment's amounts, dated {@code day} days after {@code start}. */
    private static Arbitrary<NotRecovered> lapse(LocalDate start, Arbitrary<Integer> day) {
        return Combinators.combine(
                        day,
                        Arbitraries.frequencyOf(
                                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)), Tuple.of(4, money(0, 300))),
                        Arbitraries.frequencyOf(
                                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)), Tuple.of(3, money(0, 150))),
                        secondNotDeducted())
                .as((d, cpp, ei, second) -> NotRecovered.builder()
                        .payDate(start.plusDays(d))
                        .cpp(cpp.add(second))
                        .second(second)
                        .ei(ei)
                        .build());
    }

    /** An employee paid nothing and owed nothing: refused (PayrollRequest's pays). */
    private static Arbitrary<Employee> nothingAtAll(Employee e) {
        return Arbitraries.just(nothingPaid(e).build());
    }

    /**
     * {@code e} paid nothing: the facts each pay gives (PayPeriodRequest's age or birth date, death, CPP months and
     * election, EI exemption, TD1 claims) none, as a request with no pays can't say them; the employee's own
     * (disabled months) kept.
     */
    private static Employee.EmployeeBuilder nothingPaid(Employee e) {
        return e.toBuilder()
                .age(40)
                .birthDate(null)
                .dateOfDeath(null)
                .pensionableMonths(null)
                .cppElectedToStop(null)
                .cppElectionRevoked(null)
                .cppStopped(false)
                .federalClaim(null)
                .provincialClaim(null)
                .dependants(0)
                .additionalTax(BigDecimal.ZERO)
                .northern(BigDecimal.ZERO)
                .authorized(PayrollModel.Authorized.NONE)
                .pays(List.of())
                .yearToDate(null)
                .periodEnd(null)
                .undated(false)
                .deductionsNotRecovered(List.of())
                .deathOfItsOwn(false);
    }

    private static Arbitrary<Employee> shortOfCash(Employee e, boolean earlier) {
        // A bonus paid alone names its period's regular pay, which a benefit added to that pay would change.
        if (e.pays().isEmpty() || e.pays().stream().anyMatch(p -> p.periodRegular() != null)) {
            return Arbitraries.just(e);
        }
        Arbitrary<BigDecimal> benefit = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(3, money(200, 5_000)),
                Tuple.of(1, money(5_000, 40_000)));
        LocalDate first =
                e.pays().stream().map(Paid::date).min(LocalDate::compareTo).orElseThrow();
        Arbitrary<List<NotRecovered>> notRecovered = earlier
                ? Arbitraries.frequencyOf(
                        Tuple.of(2, Arbitraries.just(List.of())),
                        Tuple.of(1, between(1, 3).flatMap(n -> at(all(n, k -> at(notRecovered(first, k)))))))
                : Arbitraries.just(List.of());
        // Now and then a death after the year's last pay, so an amount a lapse's pay of its own leaves not deducted
        // lapses again at it (CPP Act s. 21(4): no payment is made to the employee after the death).
        LocalDate last =
                e.pays().stream().map(Paid::date).max(LocalDate::compareTo).orElseThrow();
        int toYearEnd = last.lengthOfYear() - last.getDayOfYear();
        Arbitrary<@Nullable Integer> deathAfter = e.dateOfDeath() == null && !e.undated() && toYearEnd > 0
                ? orNone(5, 1, between(1, toYearEnd))
                : Arbitraries.just(null);
        // An entry dated in the year is a payment the year to date holds, so of its D, D2 and D1: mostly within them,
        // one time in eight as drawn, now and then past them (refused).
        Arbitrary<Boolean> withinTheYearToDate =
                Arbitraries.frequencyOf(Tuple.of(7, Arbitraries.just(true)), Tuple.of(1, Arbitraries.just(false)));
        return Combinators.combine(benefit, between(1, 4), notRecovered, deathAfter, withinTheYearToDate)
                .as((b, every, drawn, d, within) -> {
                    List<NotRecovered> entries = within ? withinTheYearToDate(e, first.getYear(), drawn) : drawn;
                    var pays = new ArrayList<Paid>();
                    for (int k = 0; k < e.pays().size(); k++) {
                        Paid paid = e.pays().get(k);
                        pays.add(
                                k % every == 0
                                        ? paid.toBuilder()
                                                .benefits(paid.benefits().add(b))
                                                .build()
                                        : paid);
                    }
                    return e.toBuilder()
                            .pays(pays)
                            .deductionsNotRecovered(entries)
                            .dateOfDeath(d == null ? e.dateOfDeath() : last.plusDays(d))
                            .build();
                })
                .flatMap(drawn -> earlier ? at(lapseAtTheIncrease(drawn)) : Arbitraries.just(drawn));
    }

    /**
     * Half the time an employee paid a retroactive increase has an earlier payment's amounts lapse with it (s. 103(3)'s
     * rates beside a lapse's benefit): the pays from the increase on, so none before recovers them, and an entry whose
     * 12 months end the day before it.
     */
    private static Arbitrary<Employee> lapseAtTheIncrease(Employee e) {
        int r = IntStream.range(0, e.pays().size())
                .filter(k -> e.pays().get(k).nonPeriodic() instanceof NonPeriodic.RetroactiveIncrease)
                .findFirst()
                .orElse(-1);
        if (r < 0
                || (e.dateOfDeath() != null
                        && !e.dateOfDeath().isAfter(e.pays().get(r).date()))) {
            return Arbitraries.just(e);
        }
        LocalDate day = e.pays().get(r).date();
        Arbitrary<Employee> lapsing = Combinators.combine(money(1, 300), money(0, 150), secondNotDeducted())
                .as((cpp, ei, second) -> {
                    var entries = new ArrayList<>(e.deductionsNotRecovered());
                    entries.add(NotRecovered.builder()
                            .payDate(day.minusDays(1).minusMonths(12))
                            .cpp(cpp.add(second))
                            .second(second)
                            .ei(ei)
                            .build());
                    return e.toBuilder()
                            .pays(List.copyOf(e.pays().subList(r, e.pays().size())))
                            .deductionsNotRecovered(entries)
                            .build();
                });
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(e)), Tuple.of(1, lapsing));
    }

    /**
     * The entries dated in the pays' {@code year} taken down to what the year to date holds of them, in their order
     * (each of D, D2 and D1 what's left of it after the year's listed before); one left with nothing is dropped.
     */
    private static List<NotRecovered> withinTheYearToDate(Employee e, int year, List<NotRecovered> entries) {
        YearToDate before = e.opening();
        BigDecimal cpp = before.cpp();
        BigDecimal second = before.secondCpp();
        BigDecimal ei = before.ei();
        var within = new ArrayList<NotRecovered>();
        for (NotRecovered n : entries) {
            if (n.payDate().getYear() != year) {
                within.add(n);
                continue;
            }
            BigDecimal c = n.baseCpp().min(cpp).max(BigDecimal.ZERO);
            BigDecimal c2 = n.secondCpp().min(second).max(BigDecimal.ZERO);
            BigDecimal premium = n.ei().min(ei).max(BigDecimal.ZERO);
            cpp = cpp.subtract(c);
            second = second.subtract(c2);
            ei = ei.subtract(premium);
            if (c.add(c2).signum() > 0 || premium.signum() > 0) {
                within.add(n.toBuilder().cpp(c.add(c2)).second(c2).ei(premium).build());
            }
        }
        return within;
    }

    /**
     * An earlier payment's amounts, its 12 months ending {@code k} times about a month after the first pay, or near it.
     */
    private static Arbitrary<NotRecovered> notRecovered(LocalDate first, int k) {
        return Combinators.combine(
                        Arbitraries.frequencyOf(Tuple.of(1, between(-3, 3)), Tuple.of(3, between(k * 25, k * 25 + 60))),
                        Arbitraries.frequencyOf(
                                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)), Tuple.of(4, money(0, 300))),
                        Arbitraries.frequencyOf(
                                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)), Tuple.of(3, money(0, 150))),
                        secondNotDeducted())
                .as((days, cpp, ei, second) -> NotRecovered.builder()
                        .payDate(first.minusMonths(12).plusDays(days))
                        .cpp(cpp.add(second))
                        .second(second)
                        .ei(ei)
                        .build());
    }

    private static <T> Arbitrary<T> at(Arbitrary<T> arbitrary) {
        return arbitrary.withoutEdgeCases();
    }

    /** {@code value} with weight {@code present} against {@code absent} for none. */
    private static <T> Arbitrary<@Nullable T> orNone(int absent, int present, Arbitrary<T> value) {
        return Arbitraries.frequencyOf(
                Tuple.of(absent, Arbitraries.<@Nullable T>just(null)), Tuple.of(present, value.map(v -> v)));
    }

    // The employees.

    /** What a pay draws: missed (paid as arrears with the next), a bonus, and what it is. */
    private record PayDraw(
            boolean missed,
            BigDecimal bonus,
            boolean retroactive,
            int periods,
            boolean alone,
            boolean owedAtDeath,
            BigDecimal bonusRpp,
            BigDecimal bonusNonCash,
            BigDecimal bonusEmployerPaid) {}

    /**
     * The run of a schedule an employee is paid for, the rate, a raise, and the pay's deductions: of them, {@code
     * employerPaid} the RRSP premiums the employer pays a group RRSP itself, of the pay's F and its taxable benefits.
     */
    private record Terms(
            List<LocalDate> schedule,
            int first,
            int last,
            BigDecimal rate,
            int raiseAt,
            BigDecimal raised,
            BigDecimal rpp,
            Plan plan,
            BigDecimal dues,
            BigDecimal benefits,
            BigDecimal support,
            BigDecimal employerPaid) {

        Terms withEmployerPaid(BigDecimal f, BigDecimal taxableBenefits, BigDecimal paid) {
            return new Terms(
                    schedule, first, last, rate, raiseAt, raised, f, plan, dues, taxableBenefits, support, paid);
        }
    }

    /** Where an employee's registered plan contributions go: an RRSP, an RPP, or an RPP from the regular pay alone. */
    private enum Plan {
        RRSP,
        RPP,
        RPP_FROM_REGULAR_PAY
    }

    /** The weights of an employee paid on dated pays and on undated ones (the request's one pay each 12/P months). */
    private static final int DATED = 5;

    private static final int UNDATED = 1;

    private static Arbitrary<Employee> employee(Year year) {
        return Combinators.combine(
                        Arbitraries.of(FREQUENCIES),
                        // A time in eight January 1: a weekly or bi-weekly year of 53 or 27 (CPP Regulations s. 5(6)).
                        Arbitraries.frequencyOf(
                                Tuple.of(7, between(0, year.length() - 1)), Tuple.of(1, Arbitraries.just(0))),
                        Arbitraries.frequencyOf(
                                Tuple.of(DATED, Arbitraries.just(false)), Tuple.of(UNDATED, Arbitraries.just(true))))
                .as((f, day, undated) -> Tuple.of(
                        f,
                        PayrollModel.payDates(PayrollYearModel.probe(year, BigDecimal.ZERO).toBuilder()
                                .frequency(f)
                                .payDate(
                                        undated
                                                ? null
                                                : LocalDate.of(year.getValue(), 1, 1)
                                                        .plusDays(day))
                                .build()),
                        undated))
                .flatMap(t -> at(terms(t.get1(), t.get2())
                        .flatMap(terms -> at(pays(terms)
                                .flatMap(pays ->
                                        t.get3() ? Arbitraries.just(pays) : at(apart(year, t.get1(), terms, pays)))
                                .flatMap(pays ->
                                        at(person(year, t.get1(), pays, terms).map(e -> t.get3() ? undated(e) : e)))))))
                .flatMap(e -> at(yearToDate(year, e)))
                .map(e -> e.undated() ? PayrollYearModel.dated(year, e) : e)
                .flatMap(e -> at(notOnPayDay(e)))
                .flatMap(e -> at(besideTheRegularPays(e)))
                .flatMap(e -> at(samePayDay(e)))
                .flatMap(e -> at(earlierInPeriod(e)))
                .flatMap(e -> at(smallArrears(e)))
                .flatMap(e -> at(deathOfItsOwn(e)));
    }

    /**
     * One time in five, one of the pays paid on a day that isn't the employee's pay day (PayPeriodRequest's
     * notOnPayDay, as a one-time salary beside the regular one): no share of the basic exemption (CPP Regulations s. 3,
     * s. 5(3)).
     */
    private static Arbitrary<Employee> notOnPayDay(Employee e) {
        if (e.pays().isEmpty()) {
            return Arbitraries.just(e);
        }
        return orNone(4, 1, between(0, e.pays().size() - 1)).map(k -> {
            if (k == null) {
                return e;
            }
            var pays = new ArrayList<>(e.pays());
            pays.set(k, pays.get(k).toBuilder().notOnPayDay(true).build());
            return e.toBuilder().pays(pays).build();
        });
    }

    /**
     * One time in six, one or two payments off a pay day (PayPeriodRequest's notOnPayDay: a one-time salary beside the
     * regular pays), each on a day of the year from the first pay's to the last's that no pay is on, $100 to $20,000 of
     * gross pay, a time in four with a bonus up to $3,000: none of them a pay period, so neither the year's later
     * periods as the pays before them read them nor, worked themselves, at their own rate (Reg. 103(1), s. 106(1):
     * PayrollModel.LaterRate); each insurable as the pay before it is, and owed at the death where that pay is.
     */
    private static Arbitrary<Employee> besideTheRegularPays(Employee e) {
        if (e.pays().isEmpty() || e.undated()) {
            return Arbitraries.just(e);
        }
        LocalDate first =
                e.pays().stream().map(Paid::date).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate last =
                e.pays().stream().map(Paid::date).max(Comparator.naturalOrder()).orElseThrow();
        int days = (int) java.time.temporal.ChronoUnit.DAYS.between(first, last);
        Arbitrary<Paid> one = Combinators.combine(between(0, days), money(100, 20_000), sometimes(4, money(1, 3_000)))
                .as((d, gross, bonus) -> onePay(first.plusDays(d), gross).toBuilder()
                        .bonus(bonus)
                        .notOnPayDay(true)
                        .build());
        return chance(5, 1)
                .flatMap(some -> !some
                        ? Arbitraries.just(e)
                        : between(1, 2).flatMap(m -> at(all(m, i -> at(one)))).map(added -> {
                            var pays = new ArrayList<>(e.pays());
                            for (Paid p : added) {
                                // Off a pay day, so never on a pay's day (those are pay days, PayPeriodRequest).
                                if (pays.stream().anyMatch(q -> q.date().equals(p.date()))) {
                                    continue;
                                }
                                int at = IntStream.range(0, pays.size())
                                        .filter(j -> pays.get(j).date().isAfter(p.date()))
                                        .findFirst()
                                        .orElse(pays.size());
                                Paid before = pays.get(Math.max(0, at - 1));
                                pays.add(
                                        at,
                                        p.toBuilder()
                                                .eiExempt(before.eiExempt())
                                                .owedAtDeath(before.owedAtDeath())
                                                .build());
                            }
                            return e.toBuilder().pays(pays).build();
                        }));
    }

    /**
     * One time in eight, a pay with a gross pay given small arrears beside it, up to 5% of it, or up to $50 (CPP
     * Regulations s. 5(3)'s portion, a few cents of rounding beside s. 5(2)'s).
     */
    private static Arbitrary<Employee> smallArrears(Employee e) {
        List<Integer> paid = IntStream.range(0, e.pays().size())
                .filter(k -> e.pays().get(k).grossPay().signum() > 0)
                .boxed()
                .toList();
        if (paid.isEmpty()) {
            return Arbitraries.just(e);
        }
        return chance(7, 1)
                .flatMap(some -> !some
                        ? Arbitraries.just(e)
                        : Arbitraries.of(paid).flatMap(k -> {
                            Paid pay = e.pays().get(k);
                            return Arbitraries.frequencyOf(
                                            Tuple.of(1, partOf(pay.grossPay(), 5)), Tuple.of(1, money(0, 50)))
                                    .map(more -> {
                                        var pays = new ArrayList<>(e.pays());
                                        pays.set(
                                                k,
                                                pay.toBuilder()
                                                        .arrears(pay.arrears().add(more))
                                                        .build());
                                        return e.toBuilder().pays(pays).build();
                                    });
                        }));
    }

    /**
     * One time in ten, one or two more pays on one of the pays' days, before it or after it as often (PayPeriodRequest:
     * pays dated the same day are one pay period's payments, in the order given; after it, the day's pay as drawn, its
     * arrears, taxable benefits, a lapse's benefit, a retroactive increase or the regular pay a bonus names, the
     * period's earlier payment), each its gross pay, two times in three near CPP Regulations s. 5(6)'s band
     * where the year has 27 or 53 periods, else under, at or over the period's exemption (PayrollDraws.nearTheBand),
     * else $5,000 to $60,000 (s. 106(1)'s year for a later payment of a period, past Schedule I or with none), a
     * time in four with a bonus: the period's A paid in parts (s. 5(2)), beside the day's pay as drawn (off a pay day,
     * with a bonus, CPP stopped); off a pay day where the day's pay is, so the pays on a pay day keep to one schedule.
     */
    private static Arbitrary<Employee> samePayDay(Employee e) {
        if (e.pays().isEmpty() || e.undated()) {
            return Arbitraries.just(e);
        }
        Frequency f = e.frequency();
        Arbitrary<Paid> extra = Combinators.combine(
                        Arbitraries.frequencyOf(
                                Tuple.of(
                                        2,
                                        PayrollDraws.nearTheBand(
                                                PayrollLaw.PERIOD_EXEMPTION.get(f.pays),
                                                yearsPays(f, e.pays().getFirst().date()))),
                                Tuple.of(1, money(5_000, 60_000))),
                        sometimes(4, money(1, 3_000)))
                .as((gross, bonus) -> onePay(e.pays().getFirst().date(), gross).toBuilder()
                        .bonus(bonus)
                        .build());
        return chance(9, 1)
                .flatMap(more -> !more
                        ? Arbitraries.just(e)
                        : Combinators.combine(
                                        between(0, e.pays().size() - 1),
                                        between(1, 2).flatMap(m -> at(all(m, i -> at(extra)))),
                                        chance(1, 1))
                                .as((k, added, after) -> {
                                    var pays = new ArrayList<>(e.pays());
                                    LocalDate day = pays.get(k).date();
                                    // Beside pay owed at a death, owed at it too (else refused,
                                    // PaidAfterDeathOnlyIfOwed).
                                    boolean owed = pays.get(k).owedAtDeath();
                                    pays.addAll(
                                            after ? k + 1 : k,
                                            added.stream()
                                                    .map(p -> p.toBuilder()
                                                            .date(day)
                                                            .owedAtDeath(owed)
                                                            .eiExempt(
                                                                    pays.get(k).eiExempt())
                                                            // Parts of a payment off a pay day are off it too: the
                                                            // pays on a pay day keep to the one schedule.
                                                            .notOnPayDay(
                                                                    pays.get(k).notOnPayDay())
                                                            .build())
                                                    .toList());
                                    return e.toBuilder().pays(pays).build();
                                }));
    }

    /**
     * One time in eight, a second regular salary of the employee's frequency paid on an earlier day of one to three of
     * the pay periods of the regular pays given (PayPeriodRequest's payDay, that pay's date; CPP Regulations s. 3: the
     * period's payments share its one A and B, s. 5(2), the first paid taking the period's share of the exemption): a
     * day back from the pay day as far as its own next date on the frequency stays after the pay day, in the year;
     * its gross pay two times in three near s. 5(6)'s band or under, at or over the period's exemption
     * (PayrollDraws.nearTheBand), else $5,000 to $60,000 (s. 106(1)'s year with the period's earlier payment, past
     * Schedule I or with none); insurable as the period's pay is; never before the first pay drawn (what the year to
     * date and the earlier amounts not recovered were drawn against). A time in ten one paid a day before that, in an
     * earlier period (refused).
     */
    private static Arbitrary<Employee> earlierInPeriod(Employee e) {
        if (e.pays().isEmpty() || e.undated() || !PayrollModel.dated(e.frequency())) {
            return Arbitraries.just(e);
        }
        Frequency f = e.frequency();
        List<Integer> regular = IntStream.range(0, e.pays().size())
                .filter(k -> {
                    Paid p = e.pays().get(k);
                    return p.grossPay().signum() > 0
                            && !p.notOnPayDay()
                            && !p.owedAtDeath()
                            && p.periodRegular() == null
                            && p.payDay() == null
                            && daysBack(f, p.date()) > 0;
                })
                .boxed()
                .toList();
        if (regular.isEmpty()) {
            return Arbitraries.just(e);
        }
        Arbitrary<BigDecimal> gross = Arbitraries.frequencyOf(
                Tuple.of(
                        2,
                        PayrollDraws.nearTheBand(
                                PayrollLaw.PERIOD_EXEMPTION.get(f.pays),
                                yearsPays(f, e.pays().getFirst().date()))),
                Tuple.of(1, money(5_000, 60_000)));
        LocalDate first =
                e.pays().stream().map(Paid::date).min(Comparator.naturalOrder()).orElseThrow();
        Arbitrary<Paid> one = Combinators.combine(Arbitraries.of(regular), at(gross), between(0, 400), chance(9, 1))
                .as((k, amount, d, outside) -> {
                    Paid on = e.pays().get(k);
                    int back = daysBack(f, on.date());
                    LocalDate paid = max(first, on.date().minusDays(1L + d % back));
                    LocalDate before = on.date().minusDays(back + 1L);
                    return onePay(outside && !before.isBefore(first) ? before : paid, amount).toBuilder()
                            .payDay(on.date())
                            .eiExempt(on.eiExempt())
                            .build();
                });
        return chance(7, 1)
                .flatMap(more -> !more
                        ? Arbitraries.just(e)
                        : between(1, 3).flatMap(m -> at(all(m, i -> at(one)))).map(added -> {
                            var pays = new ArrayList<>(e.pays());
                            for (Paid p : added) {
                                int at = IntStream.range(0, pays.size())
                                        .filter(j -> pays.get(j).date().isAfter(p.date()))
                                        .findFirst()
                                        .orElse(pays.size());
                                pays.add(at, p);
                            }
                            return e.toBuilder().pays(pays).build();
                        }));
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    /**
     * How many days before the pay day {@code day} a payment of its period may be paid: the most whose own next date on
     * the frequency is after the pay day, in its year (PayrollYearModel.payDayRefused).
     */
    private static int daysBack(Frequency f, LocalDate day) {
        int back = 0;
        while (back < 400
                && day.minusDays(back + 1L).getYear() == day.getYear()
                && PayrollYearModel.nextOnFrequency(f, day.minusDays(back + 1L)).isAfter(day)) {
            back++;
        }
        return back;
    }

    /** The pays in {@code date}'s year on {@code f}'s schedule through it (27 or 53 where they fall so), else f's. */
    private static int yearsPays(Frequency f, LocalDate date) {
        int dated = PayrollModel.payDates(PayrollYearModel.probe(Year.of(date.getYear()), BigDecimal.ZERO).toBuilder()
                        .frequency(f)
                        .payDate(date)
                        .build())
                .size();
        return dated == 0 ? f.pays : dated;
    }

    /**
     * Pay owed at a death paid to the estate on a pay day after it (the year's last pay, the death up to a period
     * before it), a few cents of cash and the rest a taxable benefit, its ordinary remuneration near CPP Regulations s.
     * 5(6)'s band or under, at or over the period's exemption (PayrollDraws.nearTheBand): its CPP not deducted can't be
     * recovered after the death (CPP Act s. 21(4)), so it lapses that day, a pay of its own on a pay day already paid,
     * the period's A paid in a second part (s. 5(2)).
     */
    private static Arbitrary<Employee> estatePayOnPayDay(Employee e) {
        if (e.pays().isEmpty()
                || e.undated()
                || e.pays().stream().anyMatch(p -> p.periodRegular() != null)
                || !(e.frequency() == Frequency.WEEKLY || e.frequency() == Frequency.BIWEEKLY)) {
            return Arbitraries.just(e);
        }
        int k = e.pays().size() - 1;
        Paid last = e.pays().get(k);
        LocalDate before = e.pays().stream()
                .map(Paid::date)
                .filter(d -> d.isBefore(last.date()))
                .max(LocalDate::compareTo)
                .orElse(last.date().minusDays(e.frequency() == Frequency.WEEKLY ? 7 : 14));
        int gap = (int) (last.date().toEpochDay() - before.toEpochDay());
        return Combinators.combine(
                        between(1, Math.max(1, gap - 1)),
                        centsUpTo(new BigDecimal("0.10")),
                        PayrollDraws.nearTheBand(
                                PayrollLaw.PERIOD_EXEMPTION.get(e.frequency().pays),
                                yearsPays(e.frequency(), last.date())))
                .as((died, cash, regular) -> {
                    var pays = new ArrayList<>(e.pays());
                    BigDecimal gross = cash.min(regular);
                    pays.set(
                            k,
                            last.toBuilder()
                                    .grossPay(gross)
                                    .arrears(BigDecimal.ZERO)
                                    .benefits(regular.subtract(gross))
                                    .bonus(BigDecimal.ZERO)
                                    .nonPeriodic(NonPeriodic.BONUS)
                                    .rpp(BigDecimal.ZERO)
                                    .bonusRpp(BigDecimal.ZERO)
                                    .bonusNonCash(BigDecimal.ZERO)
                                    .employerPaid(BigDecimal.ZERO)
                                    .bonusEmployerPaid(BigDecimal.ZERO)
                                    .pensionPlan(BigDecimal.ZERO)
                                    .support(BigDecimal.ZERO)
                                    .unionDues(BigDecimal.ZERO)
                                    .owedAtDeath(true)
                                    .notOnPayDay(false)
                                    .build());
                    return e.toBuilder()
                            .pays(pays)
                            .dateOfDeath(last.date().minusDays(died))
                            .build();
                });
    }

    /**
     * One time in ten where pays give a death, the death given as the employee's own too (PayrollRequest.Employee's
     * dateOfDeath): refused, each pay giving it.
     */
    private static Arbitrary<Employee> deathOfItsOwn(Employee e) {
        if (e.pays().isEmpty() || e.dateOfDeath() == null) {
            return Arbitraries.just(e);
        }
        return chance(9, 1).map(given -> e.toBuilder().deathOfItsOwn(given).build());
    }

    /**
     * An employee whose pays are given undated: no period's end to count the periods from, and no date of death, which
     * a pay's own date would have to place.
     */
    private static Employee undated(Employee e) {
        return e.toBuilder().undated(true).periodEnd(null).dateOfDeath(null).build();
    }

    /**
     * A quarter of the time, what the employer paid and deducted before the first pay given: the pensionable earnings
     * and the remuneration, up to $20,000 more (none a third of the time, the pensionable earnings then standing for
     * it); a third of the time earlier bonuses with their enhanced CPP (up to 5% of them) and contributions (up to all
     * that's left); the CPP deducted (an employee whose listed pays have none may have had it before), the EI (none
     * where the employment isn't insurable), the most recent pay half the time, the income tax. Where the first pay is
     * excluded (EI Act s. 5(2)), half the time the year to date was insurable all the same (a holding that changed
     * before the first pay given), its insurable earnings then given with its premiums.
     */
    private static Arbitrary<Employee> yearToDate(Year year, Employee e) {
        if (revokedFromTheFirstPay(year, e)) {
            return Arbitraries.just(e);
        }
        Arbitrary<Boolean> insured = e.firstExempt() ? chance(1, 1) : Arbitraries.just(true);
        return insured.flatMap(i -> at(yearToDate(year, e, i)));
    }

    /** {@link #yearToDate(Year, Employee)}'s, the year to date insurable or not ({@code insured}). */
    private static Arbitrary<Employee> yearToDate(Year year, Employee e, boolean insured) {
        Arbitrary<Opening> some = sometimes(3, money(0, 20_000))
                .flatMap(bonuses -> at(partOf(bonuses.multiply(new BigDecimal("0.05")), 100)
                        .flatMap(enhanced -> at(Combinators.combine(
                                        orNone(1, 2, money(0, 20_000)),
                                        money(0, 80_000),
                                        money(0, 4_000),
                                        money(0, 390),
                                        insured ? money(0, 1_050) : Arbitraries.just(BigDecimal.ZERO),
                                        partOf(bonuses.subtract(enhanced).max(BigDecimal.ZERO), 100),
                                        orNone(1, 1, money(0, 10_000)),
                                        money(0, 25_000))
                                .as((remuneration, pensionable, cpp, second, ei, rpp, recent, tax) -> Opening.builder()
                                        .factors(new YearToDate(
                                                remuneration == null
                                                        ? null
                                                        : remuneration
                                                                .add(pensionable)
                                                                .add(bonuses),
                                                pensionable.add(bonuses),
                                                cpp,
                                                second,
                                                ei,
                                                bonuses,
                                                enhanced,
                                                rpp,
                                                recent,
                                                null,
                                                null,
                                                null,
                                                BigDecimal.ZERO))
                                        .incomeTax(tax)
                                        .build())))))
                .flatMap(o -> at(boxes(o, insured && e.firstExempt())))
                .flatMap(o -> at(earlierDeductions(year, e, o, insured)))
                .flatMap(o -> at(paidInMonths(o, e.pays().getFirst().date().getMonthValue())));
        return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.<@Nullable Opening>just(null)), Tuple.of(1, some))
                .map(opening -> e.toBuilder().yearToDate(opening).build());
    }

    /**
     * Whether the election is revoked in the year in or after the month of the first pay a year to date would leave
     * (undated pays then the year's last): a year to date given after a revocation holds only what was paid after it,
     * so none is drawn with one before or in it.
     */
    private static boolean revokedFromTheFirstPay(Year year, Employee e) {
        YearMonth revoked = e.cppElectionRevoked();
        if (revoked == null || revoked.getYear() != year.getValue()) {
            return false;
        }
        LocalDate first = e.undated()
                ? PayrollYearModel.undatedDates(
                                year,
                                PayrollYearModel.periods(e, year),
                                e.pays().size(),
                                true)
                        .getFirst()
                : e.pays().stream()
                        .map(Paid::date)
                        .min(Comparator.naturalOrder())
                        .orElseThrow();
        return revoked.getMonthValue() >= first.getMonthValue();
    }

    /**
     * PayrollDraws' CPP and EI on the earlier bonuses and FYTD, the FYTD with F4 at least box 20's (an RPP's
     * contributions are of the registered plans').
     */
    private static Arbitrary<Opening> earlierDeductions(Year year, Employee e, Opening o, boolean insured) {
        BigDecimal box20 = o.rpp();
        BigDecimal least = box20 == null
                ? BigDecimal.ZERO
                : box20.subtract(o.factors().bonusesRpp()).max(BigDecimal.ZERO);
        boolean contributes = !e.cppStopped()
                && !PayrollModel.cppMonths(PayrollYearModel.base(year, BigDecimal.ZERO, e))
                        .isEmpty();
        return PayrollDraws.earlierDeductions(o.factors(), contributes, insured)
                .map(f -> o.toBuilder()
                        .factors(
                                f.registeredPlans() == null || box20 == null
                                        ? f
                                        : f.toBuilder()
                                                .registeredPlans(least.add(f.registeredPlans()))
                                                .build())
                        .build());
    }

    /**
     * A third of the time the months its remuneration was paid in: split over January to a month up to the first
     * given pay's.
     */
    private static Arbitrary<Opening> paidInMonths(Opening o, int firstMonth) {
        BigDecimal remuneration = Objects.requireNonNullElse(
                o.factors().remuneration(), o.factors().pensionable());
        return Arbitraries.frequencyOf(Tuple.of(2, Arbitraries.just(0)), Tuple.of(1, between(1, firstMonth)))
                .flatMap(months -> months == 0
                        ? Arbitraries.just(o)
                        : at(Generators.split(remuneration, months)
                                .map(parts ->
                                        o.toBuilder().byMonth(byMonthOf(parts)).build())));
    }

    /**
     * RC4120's boxes of the year to date the factors don't give, each left out a third of the time: its insurable
     * earnings (up to its remuneration), the RPP contributions and union dues deducted (up to $5,000 and $2,000).
     */
    private static Arbitrary<Opening> boxes(Opening o, boolean insurableGiven) {
        BigDecimal remuneration = Objects.requireNonNullElse(
                o.factors().remuneration(), o.factors().pensionable());
        Arbitrary<@Nullable BigDecimal> insurableEarnings =
                insurableGiven ? partOf(remuneration, 100).map(v -> v) : orNone(1, 2, partOf(remuneration, 100));
        return Combinators.combine(insurableEarnings, orNone(1, 2, money(0, 5_000)), orNone(1, 2, money(0, 2_000)))
                .as((insurable, rpp, dues) -> o.toBuilder()
                        .insurable(insurable)
                        .rpp(rpp)
                        .unionDues(dues)
                        .build());
    }

    private static Arbitrary<Terms> terms(Frequency f, List<LocalDate> schedule) {
        int n = schedule.size();
        Arbitrary<BigDecimal> annual = Arbitraries.frequencyOf(
                Tuple.of(1, money(0, 6_000)),
                Tuple.of(3, money(20_000, 80_000)),
                Tuple.of(2, money(60_000, 120_000)),
                Tuple.of(2, money(100_000, 300_000)),
                Tuple.of(1, money(300_000, 1_500_000)),
                Tuple.of(1, money(1_500_000, 4_000_000)));
        // In a weekly or bi-weekly year of 53 or 27, a time in four a rate near s. 5(6)'s band (PayrollDraws).
        boolean extra = (f == Frequency.WEEKLY || f == Frequency.BIWEEKLY) && n == f.pays + 1;
        Arbitrary<BigDecimal> annualOrBand = !extra
                ? annual
                : Arbitraries.frequencyOf(
                        Tuple.of(3, annual),
                        Tuple.of(
                                1,
                                PayrollDraws.nearTheBand(PayrollLaw.PERIOD_EXEMPTION.get(f.pays), n)
                                        .map(r -> r.multiply(BigDecimal.valueOf(f.pays)))));
        return Arbitraries.frequencyOf(Tuple.of(2, Arbitraries.just(0)), Tuple.of(1, between(0, n - 1)))
                .flatMap(first -> at(Arbitraries.frequencyOf(
                                Tuple.of(2, Arbitraries.just(n - 1)), Tuple.of(1, between(first, n - 1)))
                        .flatMap(last -> at(Combinators.combine(
                                        annualOrBand,
                                        Arbitraries.frequencyOf(
                                                Tuple.of(3, Arbitraries.just(-1)), Tuple.of(1, between(first, last))))
                                .as(Tuple::of)
                                .flatMap(a -> {
                                    BigDecimal rate =
                                            a.get1().divide(BigDecimal.valueOf(f.pays), 2, RoundingMode.HALF_UP);
                                    // A raise up to a fifth of the rate, a time in four up to three times it (s.
                                    // 106(1)'s year: the pays before as paid, the later ones at the new rate).
                                    Arbitrary<BigDecimal> raises = Arbitraries.frequencyOf(
                                            Tuple.of(3, partOf(rate, 20)),
                                            Tuple.of(1, partOf(rate.multiply(BigDecimal.valueOf(3)), 100)));
                                    return at(Combinators.combine(
                                                    raises,
                                                    sometimes(3, partOf(rate, 10)),
                                                    sometimes(5, partOf(rate, 3)),
                                                    sometimes(5, money(0, 400)),
                                                    sometimes(10, partOf(rate, 15)),
                                                    Arbitraries.of(Plan.class))
                                            .as((raise, rpp, dues, benefits, support, plan) -> new Terms(
                                                    schedule,
                                                    first,
                                                    last,
                                                    rate,
                                                    a.get2(),
                                                    rate.add(raise),
                                                    rpp,
                                                    plan,
                                                    dues,
                                                    benefits,
                                                    support,
                                                    BigDecimal.ZERO))
                                            .flatMap(terms -> at(groupRrsp(terms))));
                                })))));
    }

    /**
     * Where the contributions go to an RRSP, two times in five the employer pays some of them to a group RRSP itself
     * (T4130: a taxable benefit, F as Reg. 100(3)(c) lets it be): a contribution of its own of up to 8% of the rate (F
     * and the benefits that much more), all the F the benefits cover, or a part of it.
     */
    private static Arbitrary<Terms> groupRrsp(Terms t) {
        if (t.plan() != Plan.RRSP) {
            return Arbitraries.just(t);
        }
        BigDecimal covered = t.rpp().min(t.benefits());
        return Arbitraries.frequencyOf(
                Tuple.of(6, Arbitraries.just(t)),
                Tuple.of(
                        2,
                        partOf(t.rate(), 8)
                                .map(g -> t.withEmployerPaid(
                                        t.rpp().add(g), t.benefits().add(g), g))),
                Tuple.of(1, Arbitraries.just(t.withEmployerPaid(t.rpp(), t.benefits(), covered))),
                Tuple.of(1, partOf(covered, 100).map(g -> t.withEmployerPaid(t.rpp(), t.benefits(), g))));
    }

    /** Of the bonus's F3 and its non-cash part, what the employer pays a group RRSP itself: none, all or a part. */
    private static Arbitrary<BigDecimal> bonusGroupRrsp(Plan plan, BigDecimal bonusRpp, BigDecimal nonCash) {
        BigDecimal covered = bonusRpp.min(nonCash);
        if (plan == Plan.RPP || covered.signum() == 0) {
            return Arbitraries.just(BigDecimal.ZERO);
        }
        return Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(1, Arbitraries.just(covered)),
                Tuple.of(1, partOf(covered, 100)));
    }

    /** Each pay of the run drawn, then put together in order (a missed pay's gross carried to the next as arrears). */
    private static Arbitrary<List<Paid>> pays(Terms t) {
        return all(t.last() - t.first() + 1, i -> payDraw(t, t.first() + i)).map(draws -> {
            var pays = new ArrayList<Paid>();
            BigDecimal owed = BigDecimal.ZERO;
            for (int i = 0; i < draws.size(); i++) {
                int k = t.first() + i;
                PayDraw d = draws.get(i);
                BigDecimal gross = t.raiseAt() >= 0 && k >= t.raiseAt() ? t.raised() : t.rate();
                if (k < t.last() && d.missed()) {
                    owed = owed.add(gross);
                    continue;
                }
                BigDecimal bonus = d.bonus();
                NonPeriodic kind = NonPeriodic.BONUS;
                if (retroactive(t, k, d)) {
                    kind = new NonPeriodic.RetroactiveIncrease(t.rate(), d.periods());
                    bonus = t.raised().subtract(t.rate()).multiply(BigDecimal.valueOf(d.periods()));
                }
                boolean alone = bonus.signum() > 0 && owed.signum() == 0 && d.alone();
                BigDecimal rpp = alone ? BigDecimal.ZERO : t.rpp();
                BigDecimal bonusRpp = bonus.signum() > 0 ? d.bonusRpp() : BigDecimal.ZERO;
                BigDecimal bonusNonCash = bonus.signum() > 0 ? d.bonusNonCash() : BigDecimal.ZERO;
                BigDecimal bonusEmployerPaid = bonus.signum() > 0 ? d.bonusEmployerPaid() : BigDecimal.ZERO;
                pays.add(Paid.builder()
                        .date(t.schedule().get(k))
                        .grossPay(alone ? BigDecimal.ZERO : gross)
                        .arrears(owed)
                        .benefits(alone ? BigDecimal.ZERO : t.benefits())
                        .bonus(bonus)
                        .nonPeriodic(kind)
                        .rpp(rpp)
                        .bonusRpp(bonusRpp)
                        .bonusNonCash(bonusNonCash)
                        .employerPaid(alone ? BigDecimal.ZERO : t.employerPaid())
                        .bonusEmployerPaid(bonusEmployerPaid)
                        .pensionPlan(
                                switch (t.plan()) {
                                    case RRSP -> BigDecimal.ZERO;
                                    case RPP -> rpp.add(bonusRpp);
                                    case RPP_FROM_REGULAR_PAY -> rpp;
                                })
                        .support(alone ? BigDecimal.ZERO : t.support())
                        .unionDues(alone ? BigDecimal.ZERO : t.dues())
                        .owedAtDeath(k == t.last() && d.owedAtDeath())
                        .build());
                owed = BigDecimal.ZERO;
            }
            return pays.isEmpty() ? List.of(onePay(t.schedule().get(t.first()), t.rate())) : List.copyOf(pays);
        });
    }

    /**
     * Bonuses paid apart from their period's regular pay, on a later day of the period (before the schedule's next
     * date): a fourth of the bonuses with a regular pay, split into that pay and the bonus alone; and, where the
     * employee is paid from the schedule's first date and it isn't January 1, a time in eight a bonus in January in
     * the period of December's pay, before the year's first. Each with its period's regular pay given half the time
     * (that pay's figures, December's at the year's rate), else left out.
     */
    private static Arbitrary<List<Paid>> apart(Year year, Frequency f, Terms t, List<Paid> pays) {
        LocalDate firstDate = t.schedule().getFirst();
        boolean january = t.first() == 0 && firstDate.getDayOfYear() > 1;
        Arbitrary<@Nullable Paid> leading = !january
                ? Arbitraries.<@Nullable Paid>just(null)
                : orNone(
                        7,
                        1,
                        Combinators.combine(between(0, firstDate.getDayOfYear() - 2), money(1, 40_000), chance(1, 1))
                                .as(Tuple::of)
                                .flatMap(d -> at(sometimes(4, partOf(d.get2(), 100))
                                        .map(rpp -> alone(
                                                t,
                                                year.atDay(1).plusDays(d.get1()),
                                                d.get2(),
                                                rpp,
                                                BigDecimal.ZERO,
                                                BigDecimal.ZERO,
                                                d.get3()
                                                        ? regular(
                                                                f,
                                                                t.rate(),
                                                                BigDecimal.ZERO,
                                                                t.benefits(),
                                                                t.rpp(),
                                                                t.support(),
                                                                t.dues())
                                                        : null)))));
        Arbitrary<List<List<Paid>>> each = all(pays.size(), i -> split(year, f, t, pays.get(i)));
        return Combinators.combine(leading, each).as((lead, parts) -> {
            var out = new ArrayList<Paid>();
            if (lead != null) {
                out.add(lead);
            }
            parts.forEach(out::addAll);
            return List.copyOf(out);
        });
    }

    /** The pay, or, a fourth of the time where it has a bonus and a regular pay, it and its bonus apart. */
    private static Arbitrary<List<Paid>> split(Year year, Frequency f, Terms t, Paid pay) {
        LocalDate next = t.schedule().stream()
                .filter(d -> d.isAfter(pay.date()))
                .findFirst()
                .orElse(year.atDay(year.length()).plusDays(1));
        int gap = (int) java.time.temporal.ChronoUnit.DAYS.between(pay.date(), next);
        boolean splits = pay.bonus().signum() > 0
                && pay.nonPeriodic() instanceof NonPeriodic.Bonus
                && pay.grossPay().signum() > 0
                && !pay.owedAtDeath()
                && gap > 1;
        if (!splits) {
            return Arbitraries.just(List.of(pay));
        }
        Arbitrary<List<Paid>> split = Combinators.combine(between(1, gap - 1), chance(1, 1))
                .as((days, given) -> {
                    Paid regular = pay.toBuilder()
                            .bonus(BigDecimal.ZERO)
                            .bonusRpp(BigDecimal.ZERO)
                            .bonusNonCash(BigDecimal.ZERO)
                            .bonusEmployerPaid(BigDecimal.ZERO)
                            .pensionPlan(t.plan() == Plan.RRSP ? BigDecimal.ZERO : pay.rpp())
                            .build();
                    return List.of(
                            regular,
                            alone(
                                    t,
                                    pay.date().plusDays(days),
                                    pay.bonus(),
                                    pay.bonusRpp(),
                                    Objects.requireNonNull(pay.bonusNonCash()),
                                    Objects.requireNonNull(pay.bonusEmployerPaid()),
                                    given
                                            ? regular(
                                                    f,
                                                    pay.grossPay(),
                                                    pay.arrears(),
                                                    pay.benefits(),
                                                    pay.rpp(),
                                                    pay.support(),
                                                    pay.unionDues())
                                            : null));
                });
        return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(List.of(pay))), Tuple.of(1, split));
    }

    /** A bonus paid on its own on {@code date}, its contributions to the plan as the employee's go. */
    private static Paid alone(
            Terms t,
            LocalDate date,
            BigDecimal bonus,
            BigDecimal bonusRpp,
            BigDecimal bonusNonCash,
            BigDecimal bonusEmployerPaid,
            PayrollModel.@Nullable RegularPay regular) {
        return Paid.builder()
                .date(date)
                .grossPay(BigDecimal.ZERO)
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .bonus(bonus)
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(BigDecimal.ZERO)
                .bonusRpp(bonusRpp)
                .bonusNonCash(bonusNonCash)
                .bonusEmployerPaid(bonusEmployerPaid)
                .pensionPlan(t.plan() == Plan.RPP ? bonusRpp : BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .periodRegular(regular)
                .build();
    }

    /**
     * A period's regular pay as the bonus's request gives it, its enhanced CPP as CPP Regulations s. 5(2) would have
     * deducted it below the maximum (the first additional rate on what's above the period's exemption).
     */
    private static PayrollModel.RegularPay regular(
            Frequency f,
            BigDecimal gross,
            BigDecimal arrears,
            BigDecimal benefits,
            BigDecimal rpp,
            BigDecimal support,
            BigDecimal dues) {
        BigDecimal exemption = Objects.requireNonNull(PayrollLaw.PERIOD_EXEMPTION.get(f.pays));
        return PayrollModel.RegularPay.builder()
                .grossPay(gross)
                .arrears(arrears)
                .benefits(benefits)
                .rpp(rpp)
                .support(support)
                .unionDues(dues)
                .enhancedCpp(PayrollModel.cents(gross.add(arrears)
                        .add(benefits)
                        .subtract(exemption)
                        .max(BigDecimal.ZERO)
                        .multiply(PayrollLaw.FIRST_ADDITIONAL_RATE)))
                .build();
    }

    private static boolean retroactive(Terms t, int k, PayDraw d) {
        return d.bonus().signum() > 0 && k == t.raiseAt() && d.retroactive();
    }

    /**
     * A pay's draws: missed one time in 25, a bonus one in 12 (up to $3,000 or $40,000), at the raise half the time a
     * retroactive increase instead; on its own a fifth of the time, the year's last owed at death one in 12, its
     * contributions up to all of it a quarter of the time, its non-cash part (PayrollDraws.nonCash, within it), and of
     * those what the employer pays a group RRSP itself ({@link #bonusGroupRrsp}).
     */
    private static Arbitrary<PayDraw> payDraw(Terms t, int k) {
        Arbitrary<BigDecimal> bonus =
                sometimes(12, Arbitraries.frequencyOf(Tuple.of(1, money(1, 3_000)), Tuple.of(1, money(1, 40_000))));
        return Combinators.combine(
                        chance(24, 1),
                        bonus,
                        chance(1, 1),
                        between(1, Math.max(1, k - t.first() + 1)),
                        chance(4, 1),
                        chance(11, 1))
                .as((missed, b, retro, periods, alone, death) -> new PayDraw(
                        missed, b, retro, periods, alone, death, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
                .flatMap(d -> {
                    BigDecimal paid = retroactive(t, k, d)
                            ? t.raised().subtract(t.rate()).multiply(BigDecimal.valueOf(d.periods()))
                            : d.bonus();
                    return at(sometimes(4, partOf(paid, 100))
                            .flatMap(rpp -> at(PayrollDraws.nonCash(paid, rpp, false)
                                    .flatMap(nonCash -> at(bonusGroupRrsp(t.plan(), rpp, nonCash)
                                            .map(group -> new PayDraw(
                                                    d.missed(),
                                                    d.bonus(),
                                                    d.retroactive(),
                                                    d.periods(),
                                                    d.alone(),
                                                    d.owedAtDeath(),
                                                    rpp,
                                                    nonCash,
                                                    group)))))));
                });
    }

    /**
     * The pays' EI exemption (PayPeriodRequest's eiExempt, EI Act s. 5(2)): insurable all year ten times in twelve,
     * excluded all year once, and once insurable or excluded until one of the pays' days and the other from it (a
     * holding that changes in the year, s. 5(2)(b)); pays of one day alike.
     */
    private static Arbitrary<List<Paid>> exemptions(List<Paid> pays) {
        List<LocalDate> days = pays.stream().map(Paid::date).distinct().sorted().toList();
        Arbitrary<LocalDate> from =
                days.size() < 2 ? Arbitraries.just(LocalDate.MAX) : Arbitraries.of(days.subList(1, days.size()));
        return Arbitraries.frequencyOf(
                        Tuple.of(10, Arbitraries.just(Tuple.of(false, LocalDate.MAX))),
                        Tuple.of(1, Arbitraries.just(Tuple.of(true, LocalDate.MAX))),
                        Tuple.of(1, Combinators.combine(chance(1, 1), from).as(Tuple::of)))
                .map(t -> pays.stream()
                        .map(p -> p.toBuilder()
                                .eiExempt(t.get1() ^ !p.date().isBefore(t.get2()))
                                .build())
                        .toList());
    }

    private static Paid onePay(LocalDate date, BigDecimal gross) {
        return Paid.builder()
                .date(date)
                .grossPay(gross)
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .bonus(BigDecimal.ZERO)
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(BigDecimal.ZERO)
                .bonusRpp(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .build();
    }

    /**
     * The employee: the age reached (a teenager, 64 to 71, else 20 to 63) as an age or a birth date (the 18th and 70th
     * birthdays' years by date, CPP's months needing it), an election to stop CPP only where the law allows one, or one
     * made in an earlier year revoked ({@link #revocation}); disability months to or from a month one time in eight;
     * the period's end before the first pay a time in four; the TD1's claims and the deductions a tax services office
     * authorizes.
     */
    private static Arbitrary<Employee> person(Year year, Frequency f, List<Paid> pays, Terms t) {
        // The period's end from the first pay on the schedule; given where a bonus is paid off it (apart), so a pay's
        // own date never stands for the schedule.
        LocalDate first = pays.stream()
                .map(Paid::date)
                .filter(t.schedule()::contains)
                .findFirst()
                .orElse(t.schedule().get(t.first()));
        boolean offSchedule = pays.stream().anyMatch(p -> !t.schedule().contains(p.date()));
        // The 18th and 70th birthdays' years a time in eight more (CPP Act s. 12(1)(a), (d): s. 106(1)'s year expects
        // the CPP credit on the pays CPP covers alone).
        Arbitrary<Integer> reached = Arbitraries.frequencyOf(
                Tuple.of(1, between(15, 19)),
                Tuple.of(1, between(64, 71)),
                Tuple.of(1, Arbitraries.of(18, 70)),
                Tuple.of(5, between(20, 63)));
        Arbitrary<Set<Integer>> disabled = Arbitraries.frequencyOf(
                Tuple.of(7, Arbitraries.just(Set.<Integer>of())),
                Tuple.of(1, Combinators.combine(between(1, 12), chance(1, 1)).as((month, upTo) -> {
                    var months = new TreeSet<Integer>();
                    for (int m = upTo ? 1 : month; m <= (upTo ? month : 12); m++) {
                        months.add(m);
                    }
                    return Set.copyOf(months);
                })));
        Arbitrary<Employee> facts = Combinators.combine(
                        disabled,
                        Arbitraries.frequencyOf(
                                Tuple.of(3, Arbitraries.<@Nullable Integer>just(null)), Tuple.of(1, between(0, 6))),
                        at(exemptions(pays)),
                        orNone(3, 1, money(0, 30_000)),
                        orNone(3, 1, money(0, 25_000)),
                        Arbitraries.frequencyOf(Tuple.of(4, Arbitraries.just(0)), Tuple.of(1, between(1, 3))))
                .as((months, shift, exempt, federal, provincial, dependants) -> Employee.builder()
                        .frequency(f)
                        .periodEnd(shift == null ? (offSchedule ? first : null) : first.minusDays(shift))
                        .disabledMonths(months)
                        .federalClaim(federal)
                        .provincialClaim(provincial)
                        .dependants(dependants)
                        .pays(exempt)
                        .build());
        return Combinators.combine(
                        facts,
                        sometimes(10, money(0, 100)),
                        sometimes(12, money(0, 8_000)),
                        at(PayrollDraws.authorizedDeductions()),
                        reached,
                        chance(1, 1))
                .flatAs((e, additional, northern, authorized, r, byAge) ->
                        at(PayrollDraws.boundaryDateInYear(year.getValue() - r).map(birth -> {
                            var b = e.toBuilder()
                                    .additionalTax(additional)
                                    .northern(northern)
                                    .authorized(authorized);
                            return byAge && r != 18 && r != 70
                                    ? b.age(r).build()
                                    : b.birthDate(birth).build();
                        })))
                .flatMap(e -> at(election(year, e)))
                .flatMap(e -> at(death(e)))
                .flatMap(e -> at(revocation(year, e)));
    }

    /** As PayrollDraws' election: one made in the year, or from the 66th one made before and in effect all year. */
    private static Arbitrary<Employee> election(Year year, Employee e) {
        LocalDate birth = e.birthDate();
        int reached = birth == null ? e.age() : year.getValue() - birth.getYear();
        if (reached < 65 || reached > 70) {
            return Arbitraries.just(e);
        }
        int low = birth == null
                ? 1
                : PayrollDraws.firstElectionMonthIn(year, birth.plusYears(65).plusDays(1));
        int high = birth == null
                ? 12
                : PayrollDraws.lastElectionMonthIn(year, birth.plusYears(70).minusDays(1));
        Arbitrary<@Nullable Integer> elected = low > high ? Arbitraries.just(null) : orNone(1, 1, between(low, high));
        return Combinators.combine(elected, chance(3, PayrollDraws.stoppedAllYear(year, reached, birth) ? 1 : 0))
                .as((m, stopped) -> e.toBuilder()
                        .cppElectedToStop(m)
                        .cppStopped(m == null && stopped)
                        .build());
    }

    /**
     * As PayrollDraws' revocation, over the year's pays: an election made in an earlier year revoked in a month the
     * ages and the death allow, the last of them a time in four (in the 70th birthday's year its month, none after it),
     * pays before, in and after it; no month excluded by disability beside it. Now and then one refused: in the next
     * year, past the months allowed, or beside cppStopped.
     */
    private static Arbitrary<Employee> revocation(Year year, Employee e) {
        LocalDate birth = e.birthDate();
        int reached = birth == null ? Objects.requireNonNull(e.age()) : year.getValue() - birth.getYear();
        if (reached < 64 || reached > 71) {
            return Arbitraries.just(e);
        }
        int allowed = PayrollYearModel.lastRevocationMonth(year, e.age(), birth, e.dateOfDeath());
        Employee cleared = e.toBuilder().disabledMonths(Set.of()).build();
        var kinds = new ArrayList<Arbitrary<Employee>>();
        kinds.add(between(1, 12)
                .map(m -> cleared.toBuilder()
                        .cppElectionRevoked(year.plusYears(1).atMonth(m))
                        .build()));
        if (allowed < 12) {
            kinds.add(between(allowed + 1, 12)
                    .map(m -> cleared.toBuilder()
                            .cppElectionRevoked(year.atMonth(m))
                            .build()));
        }
        if (allowed >= 1) {
            kinds.add(between(1, allowed)
                    .map(m -> cleared.toBuilder()
                            .cppElectionRevoked(year.atMonth(m))
                            .cppElectedToStop(null)
                            .cppStopped(true)
                            .build()));
        }
        Arbitrary<Employee> refused = Arbitraries.oneOf(kinds);
        if (allowed < 1 || e.cppElectedToStop() != null) {
            return Arbitraries.frequencyOf(Tuple.of(30, Arbitraries.just(e)), Tuple.of(1, refused));
        }
        Arbitrary<Employee> revoked = PayrollDraws.revokedMonth(allowed)
                .map(m -> cleared.toBuilder()
                        .cppElectionRevoked(year.atMonth(m))
                        .cppStopped(false)
                        .build());
        return e.cppStopped()
                ? Arbitraries.frequencyOf(
                        Tuple.of(10, Arbitraries.just(e)), Tuple.of(10, revoked), Tuple.of(1, refused))
                : Arbitraries.frequencyOf(
                        Tuple.of(15, Arbitraries.just(e)), Tuple.of(5, revoked), Tuple.of(1, refused));
    }

    /**
     * Where the year's last pay is owed at the death, the death given half the time: after the pay before it, up to
     * its date.
     */
    private static Arbitrary<Employee> death(Employee e) {
        List<Paid> pays = e.pays();
        Paid last = pays.getLast();
        if (!last.owedAtDeath()) {
            return Arbitraries.just(e);
        }
        LocalDate from = pays.size() > 1
                ? pays.get(pays.size() - 2).date().plusDays(1)
                : LocalDate.of(last.date().getYear(), 1, 1);
        int days = (int) java.time.temporal.ChronoUnit.DAYS.between(from, last.date());
        if (days < 0) {
            // An undated schedule's pays share their month's first day: no death drawn (undated clears it anyway).
            return Arbitraries.just(e);
        }
        return orNone(1, 1, PayrollDraws.boundaryDateBetween(from, last.date()))
                .map(d -> e.toBuilder().dateOfDeath(d).build());
    }

    // The remitting.

    /** Averages either side of $3,000, $25,000 and $100,000, or none; a new employer only with no years before. */
    private static Arbitrary<Remitting> remitting(Year year) {
        Arbitrary<Map<Integer, BigDecimal>> associated = Arbitraries.frequencyOf(
                Tuple.of(5, Arbitraries.just(Map.<Integer, BigDecimal>of())),
                Tuple.of(1, all(12, m -> money(0, 1_500)).map(PayrollYearDraws::byMonthOf)));
        return Combinators.combine(
                        pastYear(),
                        pastYear(),
                        chance(1, 1),
                        between(1, 12),
                        associated,
                        Arbitraries.of(false, true),
                        chance(1, 3),
                        Arbitraries.of(false, true))
                .as((second, first, isNew, from, monthly, elects, compliant, quarterly) -> Remitting.builder()
                        .secondBefore(second)
                        .firstBefore(first)
                        .electsPrecedingYear(elects)
                        .compliant(compliant)
                        .remitsQuarterly(quarterly)
                        .newEmployerFrom(second == null && first == null && isNew ? from : null)
                        .associatedMonthly(monthly)
                        .build())
                .flatMap(r -> at(orNone(4, 1, between(1, year.length()))
                        .map(day -> r.toBuilder()
                                .ceasedBusiness(day == null ? null : year.atDay(day))
                                .build())));
    }

    private static Map<Integer, BigDecimal> byMonthOf(List<BigDecimal> amounts) {
        var months = new TreeMap<Integer, BigDecimal>();
        for (int m = 1; m <= amounts.size(); m++) {
            months.put(m, amounts.get(m - 1));
        }
        return months;
    }

    private static Arbitrary<@Nullable PastYear> pastYear() {
        Arbitrary<Integer> months =
                Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(0)), Tuple.of(9, between(1, 12)));
        Arbitrary<BigDecimal> average = Arbitraries.frequencyOf(
                Tuple.of(1, money(0, 6_000)),
                Tuple.of(1, money(20_000, 30_000)),
                Tuple.of(1, money(90_000, 110_000)),
                Tuple.of(1, money(0, 200_000)));
        return orNone(
                1,
                3,
                Combinators.combine(months, average)
                        .as((m, a) -> PastYear.builder()
                                .required(a.multiply(BigDecimal.valueOf(Math.max(1, m))))
                                .months(m)
                                .build()));
    }

    /** Each year before, a time in three, given in part or whole by month. */
    private static Arbitrary<Employer> byMonth(Employer e) {
        var remitting = e.remitting();
        return Combinators.combine(
                        byMonth(remitting.secondBefore(), e.year()), byMonth(remitting.firstBefore(), e.year()))
                .as((second, first) -> e.toBuilder()
                        .remitting(remitting.toBuilder()
                                .secondBefore(second)
                                .firstBefore(first)
                                .build())
                        .build());
    }

    /**
     * The employer's own amounts, its associated corporations', or both, in some of the months its total was for (an
     * amount of nil now and then), the rest left in the total, at about its average; now and then another employer
     * given apart, associated two years after or not, its property acquired some years before or after (by election or
     * amalgamation, or on a winding-up under ITA s. 88(1)).
     */
    private static Arbitrary<@Nullable PastYear> byMonth(@Nullable PastYear year, Year employerYear) {
        if (year == null) {
            return Arbitraries.<@Nullable PastYear>just(null);
        }
        Arbitrary<BigDecimal> average = year.months() == 0
                ? money(0, 6_000)
                : Arbitraries.just(year.required().divide(BigDecimal.valueOf(year.months()), 2, RoundingMode.HALF_UP));
        Arbitrary<PastYear> given = Combinators.combine(
                        average,
                        Arbitraries.shuffle(IntStream.rangeClosed(1, 12).boxed().toList()),
                        Arbitraries.frequencyOf(
                                Tuple.of(2, Arbitraries.just(0)), Tuple.of(1, between(0, year.months()))),
                        all(
                                12,
                                m -> Combinators.combine(between(0, 3), between(0, 100))
                                        .as(Tuple::of)),
                        otherEmployer(employerYear))
                .as((a, months, kept, kinds, other) -> {
                    int count = Math.max(1, year.months() - kept);
                    var own = new TreeMap<Integer, BigDecimal>();
                    var associated = new TreeMap<Integer, BigDecimal>();
                    for (int i = 0; i < count; i++) {
                        int month = months.get(i);
                        BigDecimal share = a.multiply(
                                        BigDecimal.valueOf(kinds.get(i).get2(), 2))
                                .setScale(2, RoundingMode.HALF_UP);
                        switch (kinds.get(i).get1()) {
                            case 0 -> own.put(month, a);
                            case 1 -> associated.put(month, a);
                            case 2 -> {
                                own.put(month, share);
                                associated.put(month, a.subtract(share));
                            }
                            default -> own.put(month, BigDecimal.ZERO);
                        }
                    }
                    return PastYear.builder()
                            .required(a.multiply(BigDecimal.valueOf(kept)))
                            .months(kept)
                            .remitted(own)
                            .associated(associated)
                            .others(other == null ? List.of() : List.of(other))
                            .build();
                });
        return Arbitraries.frequencyOf(Tuple.of(2, Arbitraries.just(year)), Tuple.of(1, given.map(y -> y)));
    }

    private record Transfer(
            @Nullable Year acquired, @Nullable WoundUp woundUp) {}

    private static Arbitrary<@Nullable OtherEmployer> otherEmployer(Year employerYear) {
        Arbitrary<Transfer> transfer = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(new Transfer(null, null))),
                Tuple.of(
                        2,
                        between(employerYear.getValue() - 3, employerYear.getValue() + 1)
                                .map(y -> new Transfer(Year.of(y), null))),
                Tuple.of(3, woundUp(employerYear).map(w -> new Transfer(null, w))));
        return orNone(
                2,
                1,
                Combinators.combine(
                                Arbitraries.shuffle(
                                        IntStream.rangeClosed(1, 12).boxed().toList()),
                                between(1, 12),
                                all(12, m -> money(0, 40_000)),
                                Arbitraries.of(false, true),
                                transfer)
                        .as((months, count, amounts, associated, tie) -> {
                            var remitted = new TreeMap<Integer, BigDecimal>();
                            for (int i = 0; i < count; i++) {
                                remitted.put(months.get(i), amounts.get(i));
                            }
                            return OtherEmployer.builder()
                                    .remitted(remitted)
                                    .associated(associated)
                                    .acquired(tie.acquired())
                                    .woundUp(tie.woundUp())
                                    .build();
                        }));
    }

    /**
     * A winding-up under Reg. 108(1.3)(c) / ITA s. 88(1): 100% owned, 90% owned with an arm's-length minority (split
     * across two holdings) or unlisted minority, multi-class qualifying, 95% owned with a non-arm's-length minority
     * (failing s. 88(1)), 89% owned of a single class, or <90% of a second class (failing s. 88(1)).
     */
    private static Arbitrary<WoundUp> woundUp(Year employerYear) {
        return Combinators.combine(
                        between(employerYear.getValue() - 3, employerYear.getValue() + 1), between(0, 6), between(1, 5))
                .as((y, variant, scale) -> {
                    Year woundUpYear = Year.of(y);
                    BigDecimal s = BigDecimal.valueOf(scale);
                    var builder = WoundUp.builder()
                            .year(woundUpYear)
                            .employerId("employer")
                            .notAtArmsLengthPersons(Set.of());
                    return switch (variant) {
                        case 0 ->
                            builder.shareClasses(List.of(new WoundUpClass(
                                            "common", BigDecimal.valueOf(100).multiply(s))))
                                    .shareholders(List.of(new WoundUpHolding(
                                            "employer",
                                            "common",
                                            BigDecimal.valueOf(100).multiply(s))))
                                    .build();
                        case 1 ->
                            builder.shareClasses(List.of(new WoundUpClass(
                                            "common", BigDecimal.valueOf(100).multiply(s))))
                                    .shareholders(List.of(
                                            new WoundUpHolding(
                                                    "employer",
                                                    "common",
                                                    BigDecimal.valueOf(60).multiply(s)),
                                            new WoundUpHolding(
                                                    "employer",
                                                    "common",
                                                    BigDecimal.valueOf(30).multiply(s)),
                                            new WoundUpHolding(
                                                    "minority",
                                                    "common",
                                                    BigDecimal.valueOf(10).multiply(s))))
                                    .build();
                        case 2 ->
                            builder.shareClasses(List.of(new WoundUpClass(
                                            "common", BigDecimal.valueOf(100).multiply(s))))
                                    .shareholders(List.of(new WoundUpHolding(
                                            "employer",
                                            "common",
                                            BigDecimal.valueOf(90).multiply(s))))
                                    .build();
                        case 3 ->
                            builder.shareClasses(List.of(
                                            new WoundUpClass(
                                                    "common",
                                                    BigDecimal.valueOf(100).multiply(s)),
                                            new WoundUpClass(
                                                    "preferred",
                                                    BigDecimal.valueOf(200).multiply(s))))
                                    .shareholders(List.of(
                                            new WoundUpHolding(
                                                    "employer",
                                                    "common",
                                                    BigDecimal.valueOf(100).multiply(s)),
                                            new WoundUpHolding(
                                                    "employer",
                                                    "preferred",
                                                    BigDecimal.valueOf(180).multiply(s)),
                                            new WoundUpHolding(
                                                    "minority",
                                                    "preferred",
                                                    BigDecimal.valueOf(20).multiply(s))))
                                    .build();
                        case 4 ->
                            builder.shareClasses(List.of(new WoundUpClass(
                                            "common", BigDecimal.valueOf(100).multiply(s))))
                                    .shareholders(List.of(
                                            new WoundUpHolding(
                                                    "employer",
                                                    "common",
                                                    BigDecimal.valueOf(95).multiply(s)),
                                            new WoundUpHolding(
                                                    "related",
                                                    "common",
                                                    BigDecimal.valueOf(5).multiply(s))))
                                    .notAtArmsLengthPersons(Set.of("related"))
                                    .build();
                        case 5 ->
                            builder.shareClasses(List.of(new WoundUpClass(
                                            "common", BigDecimal.valueOf(100).multiply(s))))
                                    .shareholders(List.of(
                                            new WoundUpHolding(
                                                    "employer",
                                                    "common",
                                                    BigDecimal.valueOf(89).multiply(s)),
                                            new WoundUpHolding(
                                                    "minority",
                                                    "common",
                                                    BigDecimal.valueOf(11).multiply(s))))
                                    .build();
                        default ->
                            builder.shareClasses(List.of(
                                            new WoundUpClass(
                                                    "common",
                                                    BigDecimal.valueOf(100).multiply(s)),
                                            new WoundUpClass(
                                                    "preferred",
                                                    BigDecimal.valueOf(100).multiply(s))))
                                    .shareholders(List.of(
                                            new WoundUpHolding(
                                                    "employer",
                                                    "common",
                                                    BigDecimal.valueOf(100).multiply(s)),
                                            new WoundUpHolding(
                                                    "employer",
                                                    "preferred",
                                                    BigDecimal.valueOf(85).multiply(s)),
                                            new WoundUpHolding(
                                                    "minority",
                                                    "preferred",
                                                    BigDecimal.valueOf(15).multiply(s))))
                                    .build();
                    };
                });
    }

    // The Employer Health Tax.

    private static Arbitrary<HealthTax> healthTax(Year year) {
        int length = year.length();
        Arbitrary<Group> group = Combinators.combine(
                        money(0, 8_000_000), orNone(3, 1, between(1, length)), money(0, 1_200_000))
                .as((remuneration, days, allocated) -> Group.builder()
                        .remuneration(remuneration)
                        .highestDays(days)
                        .allocated(allocated)
                        .build());
        Arbitrary<OtherPaid> other = Combinators.combine(between(1, length), money(0, 200_000))
                .as((day, amount) ->
                        OtherPaid.builder().paid(year.atDay(day)).amount(amount).build());
        return Combinators.combine(
                        Arbitraries.frequencyOf(Tuple.of(2, Arbitraries.just(0)), Tuple.of(1, between(1, 2)))
                                .flatMap(n -> at(all(n, i -> group))),
                        chance(1, 11),
                        orNone(3, 1, between(1, length)),
                        Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(0)), Tuple.of(1, between(1, 2)))
                                .flatMap(n -> at(all(n, i -> other))),
                        orNone(4, 1, between(1, length)))
                .as((groups, eligible, days, otherPaid, ceasedDay) -> {
                    LocalDate ceased = ceasedDay == null ? null : year.atDay(ceasedDay);
                    return HealthTax.builder()
                            .eligible(eligible)
                            .establishmentDays(
                                    ceased != null && days != null
                                            ? Integer.valueOf(Math.min(days, ceased.getDayOfYear()))
                                            : days)
                            .groups(groups)
                            .otherPaid(otherPaid)
                            .ceasedEstablishment(ceased)
                            .build();
                });
    }

    /**
     * The instalments' rate's remuneration, either side of the rate's brackets, an estimate in the first two years and
     * last year's after (none, the year's own, at times); the years before subject to the tax (in its first two years
     * none, last year, or one before a gap; after them a pair two years back or longer ago, with a gap since at
     * times); each group's other members (none, or up to three, one not eligible now and then), the agreement fitted
     * within what the group may allocate three times in four, else as drawn (refused where it's over).
     */
    private static Arbitrary<Employer> healthTaxYears(Employer e) {
        Year y = e.year();
        Arbitrary<@Nullable BigDecimal> base = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.<@Nullable BigDecimal>just(null)),
                Tuple.of(1, money(0, 450_000).map(m -> m)),
                Tuple.of(1, money(1_000_000, 8_000_000).map(m -> m)));
        int groups = e.healthTax().groups().size();
        return Combinators.combine(
                        chance(2, 1),
                        base,
                        between(0, 2),
                        Arbitraries.of(false, true),
                        all(groups, i -> members(y)),
                        all(groups, i -> chance(1, 3)))
                .as((firstOrSecond, b, early, pair, members, fitted) -> {
                    Set<Year> subject = firstOrSecond
                            ? switch (early) {
                                case 0 -> Set.of();
                                case 1 -> Set.of(y.minusYears(1));
                                default -> Set.of(y.minusYears(2), y.minusYears(4));
                            }
                            : pair
                                    ? Set.of(y.minusYears(2), y.minusYears(1))
                                    : Set.of(y.minusYears(5), y.minusYears(4), y.minusYears(1));
                    var withMembers = new ArrayList<Group>();
                    for (int j = 0; j < groups; j++) {
                        withMembers.add(e.healthTax().groups().get(j).toBuilder()
                                .members(members.get(j))
                                .build());
                    }
                    return withinAvailable(
                            holdingTheMembers(e.toBuilder()
                                    .healthTax(e.healthTax().toBuilder()
                                            .yearsSubjectToTax(subject)
                                            .estimatedRemuneration(firstOrSecond ? b : null)
                                            .priorYearRemuneration(firstOrSecond ? null : b)
                                            .groups(withMembers)
                                            .build())
                                    .build()),
                            fitted);
                });
    }

    /**
     * A group's other members as its agreement lists them: each one's remuneration (within the exemption's threshold or
     * not), days of its establishment at times, eligibility, and what it's allocated (one not eligible isn't in the
     * group, s. 2.1(0.1), so none).
     */
    private static Arbitrary<List<Member>> members(Year year) {
        Arbitrary<Member> member = Combinators.combine(
                        chance(1, 5),
                        Arbitraries.frequencyOf(Tuple.of(1, money(0, 1_500_000)), Tuple.of(1, money(0, 6_000_000))),
                        orNone(2, 1, between(1, year.length())),
                        money(0, 600_000))
                .as((eligible, remuneration, days, allocated) -> Member.builder()
                        .remuneration(remuneration)
                        .days(days)
                        .eligible(eligible)
                        .allocated(eligible ? allocated : BigDecimal.ZERO)
                        .build());
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(0)), Tuple.of(1, between(1, 3)))
                .flatMap(n -> at(all(n, i -> member)));
    }

    /**
     * Each group whose agreement is to fit: the employer's allocation, then each member's in turn, cut to what's left
     * of the group's total available (s. 2.1(4.0.2)), as the model works it; a group without members isn't checked.
     */
    private static Employer withinAvailable(Employer e, List<Boolean> fitted) {
        var available = PayrollYearModel.calculate(e).healthTax().totalAvailable();
        var groups = new ArrayList<Group>();
        for (int j = 0; j < e.healthTax().groups().size(); j++) {
            Group g = e.healthTax().groups().get(j);
            BigDecimal most = available.get(j);
            if (!fitted.get(j) || most == null || g.members().isEmpty()) {
                groups.add(g);
                continue;
            }
            // To the cent below: the engine's total is to the cent.
            BigDecimal allocated = g.allocated().min(most).setScale(2, RoundingMode.DOWN);
            BigDecimal left = most.subtract(allocated);
            var members = new ArrayList<Member>();
            for (Member m : g.members()) {
                BigDecimal share = m.allocated().min(left).setScale(2, RoundingMode.DOWN);
                left = left.subtract(share);
                members.add(m.toBuilder().allocated(share).build());
            }
            groups.add(g.toBuilder().allocated(allocated).members(members).build());
        }
        return e.toBuilder()
                .healthTax(e.healthTax().toBuilder().groups(groups).build())
                .build();
    }

    /**
     * Its groups as a request may give them: each one's remuneration at least the employer's own and the eligible
     * members' together, and its most days at least the employer's and each eligible member's, a group being only
     * employers eligible at some time in the year (s. 2.1(0.1); a contradiction is refused, which the cases don't
     * draw), the drawn figure where it's more.
     */
    private static Employer holdingTheMembers(Employer e) {
        var h = e.healthTax();
        if (h.groups().isEmpty()) {
            return e;
        }
        BigDecimal own =
                h.eligible() ? PayrollYearModel.calculate(e).healthTax().remuneration() : BigDecimal.ZERO;
        int length = e.year().length();
        int days = !h.eligible()
                ? 0
                : h.establishmentDays() != null
                        ? h.establishmentDays()
                        : h.ceasedEstablishment() != null
                                ? h.ceasedEstablishment().getDayOfYear()
                                : length;
        return e.toBuilder()
                .healthTax(h.toBuilder()
                        .groups(h.groups().stream()
                                .map(g -> {
                                    var eligible = g.members().stream()
                                            .filter(Member::eligible)
                                            .toList();
                                    BigDecimal together = eligible.stream()
                                            .map(Member::remuneration)
                                            .reduce(own, BigDecimal::add);
                                    int most = eligible.stream()
                                            .mapToInt(m -> m.days() == null ? length : m.days())
                                            .reduce(days, Math::max);
                                    return g.toBuilder()
                                            .remuneration(g.remuneration().max(together))
                                            .highestDays(
                                                    g.highestDays() == null ? null : Math.max(g.highestDays(), most))
                                            .build();
                                })
                                .toList())
                        .build())
                .build();
    }
}
