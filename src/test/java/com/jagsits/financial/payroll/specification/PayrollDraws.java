package com.jagsits.financial.payroll.specification;

import static com.jagsits.financial.common.specification.Generators.between;
import static com.jagsits.financial.common.specification.Generators.centsUpTo;
import static com.jagsits.financial.common.specification.Generators.chance;
import static com.jagsits.financial.common.specification.Generators.near;
import static com.jagsits.financial.common.specification.Generators.partOf;
import static com.jagsits.financial.common.specification.Generators.sometimes;

import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.Combinators;
import com.jagsits.financial.common.specification.property.Tuple;
import com.jagsits.financial.payroll.specification.PayrollModel.Authorized;
import com.jagsits.financial.payroll.specification.PayrollModel.Case;
import com.jagsits.financial.payroll.specification.PayrollModel.Frequency;
import com.jagsits.financial.payroll.specification.PayrollModel.NonPeriodic;
import com.jagsits.financial.payroll.specification.PayrollModel.RegularPay;
import com.jagsits.financial.payroll.specification.PayrollModel.YearToDate;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Employee;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Employer;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Group;
import com.jagsits.financial.payroll.specification.PayrollYearModel.HealthTax;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Opening;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Paid;
import com.jagsits.financial.payroll.specification.PayrollYearModel.PastYear;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Remitting;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The comparison's pays, drawn stage by stage, each stage from the case so far (a flatMap): the year, the frequency, the pay and its bonus; the employee's age; the year to date; the
 * rest of the pay's facts. Amounts from the shared draws (common.specification.Generators); each stage without edge
 * cases ({@link #at}).
 */
// DataFlowIssue: a combination passes each draw its arbitrary makes, and a nullable one is checked before it is used.
@SuppressWarnings("DataFlowIssue")
final class PayrollDraws {

    private PayrollDraws() {}

    /** Every year the calculator offers from the model's first: published and projected. */
    static final List<Year> OFFERED = PayrollEngine.offeredYears().stream()
            .filter(year -> !year.isBefore(PayrollLaw.FIRST_PUBLISHED))
            .toList();

    static Arbitrary<Case> pays() {
        return pay().flatMap(c -> at(age(c)))
                .flatMap(c -> at(yearToDate(c)))
                .flatMap(c -> at(withoutRegularPay(c)))
                .flatMap(c -> at(deductions(c)))
                .flatMap(c -> at(revocation(c)))
                .flatMap(c -> at(claims(c)))
                .flatMap(c -> at(earlierDeductions(c)))
                .flatMap(c -> at(periodsRegularPay(c)))
                .flatMap(c -> at(atScheduleTop(c)))
                .flatMap(c -> at(extraPeriodBand(c)))
                .flatMap(c -> at(notDeducted(c)))
                .flatMap(c -> at(sourcesNotDeducted(c)));
    }

    /**
     * A time in four of the bi-weekly and monthly pays, a pay at Schedule I's top with little cash (section 2 of the
     * design: the CPP a short pay deducts, where more deducted carries the payment into Schedule I): no bonus or
     * arrears, its gross pay and taxable benefits within 2% (the enhanced CPP's reach and more) of the last range's top
     * (Schedule I s. 1, PayrollLaw.SCHEDULE_I: $7,218.99 bi-weekly, $15,604.99 monthly), its gross pay, the cash, a few
     * dollars either side of the tax, CPP and EI on the pay, the rest a taxable benefit.
     */
    private static Arbitrary<Case> atScheduleTop(Case c) {
        PayrollLaw.PayPeriod period = switch (c.frequency()) {
            case BIWEEKLY -> PayrollLaw.PayPeriod.BI_WEEKLY;
            case MONTHLY -> PayrollLaw.PayPeriod.MONTHLY_12;
            default -> null;
        };
        if (period == null) {
            return Arbitraries.just(c);
        }
        BigDecimal top = Objects.requireNonNull(PayrollLaw.SCHEDULE_I.get(period))
                .getLast()
                .upTo();
        Arbitrary<Case> atTop = Combinators.combine(
                        near(top, top.multiply(new BigDecimal("0.02")).setScale(2, RoundingMode.DOWN)),
                        between(-500, 500))
                .as((payment, off) -> {
                    Case bare = c.toBuilder()
                            .arrears(BigDecimal.ZERO)
                            .bonus(BigDecimal.ZERO)
                            .bonusRpp(BigDecimal.ZERO)
                            .bonusNonCash(BigDecimal.ZERO)
                            .bonusEmployerPaid(null)
                            .periodRegular(null)
                            .grossPay(payment)
                            .benefits(BigDecimal.ZERO)
                            .build();
                    PayrollModel.Pay whole = PayrollModel.pay(bare);
                    BigDecimal gross = whole.incomeTax()
                            .add(whole.cpp())
                            .add(whole.secondCpp())
                            .add(whole.ei())
                            .add(BigDecimal.valueOf(off, 2))
                            .max(BigDecimal.ZERO)
                            .min(payment);
                    return bare.toBuilder()
                            .grossPay(gross)
                            .benefits(payment.subtract(gross))
                            .build();
                });
        return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(c)), Tuple.of(1, atTop));
    }

    /**
     * A time in eight of the weekly and bi-weekly pays (no death given, whose date bounds the pay's), a pay day of a
     * year of 53 or 27 (the schedule from January 1) and its ordinary remuneration (gross pay, taxable benefits)
     * {@link #nearTheBand} of CPP Regulations s. 5(6), its arrears as drawn. A bonus paid on its own given its
     * period's regular pay paid on another day ({@link #periodsRegularPay}) keeps it: with gross pay of its own, the
     * request gives the period two regular pays, which it refuses (PayrollYearModel.periodRegularRefused), the
     * comparison's one draw of that refusal.
     */
    private static Arbitrary<Case> extraPeriodBand(Case c) {
        int days;
        switch (c.frequency()) {
            case WEEKLY -> days = 7;
            case BIWEEKLY -> days = 14;
            default -> {
                return Arbitraries.just(c);
            }
        }
        if (c.dateOfDeath() != null) {
            return Arbitraries.just(c);
        }
        int n = c.frequency().pays + 1;
        LocalDate first = LocalDate.of(c.year().getValue(), 1, 1);
        Arbitrary<Case> band = Combinators.combine(
                        between(0, n - 1), nearTheBand(PayrollLaw.PERIOD_EXEMPTION.get(c.frequency().pays), n))
                .as((k, regular) -> {
                    // Arrears as drawn beside it, s. 5(3)'s (PayrollModel.pay).
                    Case.CaseBuilder b = c.toBuilder().payDate(first.plusDays((long) k * days));
                    return c.benefits().compareTo(regular) <= 0
                            ? b.grossPay(regular.subtract(c.benefits())).build()
                            : b.grossPay(regular).benefits(BigDecimal.ZERO).build();
                });
        return Arbitraries.frequencyOf(Tuple.of(7, Arbitraries.just(c)), Tuple.of(1, band));
    }

    /**
     * A period's ordinary remuneration near s. 5(6)'s band in a year of {@code n} pays: from the year's share of the
     * exemption ($3,500 ÷ n, cents dropped) to the period's ({@code exemption}, s. 5(5)), each exactly, a few dollars
     * either side of each, between them, far below, or an ordinary pay.
     */
    static Arbitrary<BigDecimal> nearTheBand(BigDecimal exemption, int n) {
        BigDecimal share = PayrollLaw.YEARS_BASIC_EXEMPTION.divide(BigDecimal.valueOf(n), 2, RoundingMode.DOWN);
        BigDecimal three = BigDecimal.valueOf(3);
        return Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(share)),
                Tuple.of(1, Arbitraries.just(exemption)),
                Tuple.of(
                        2,
                        centsUpTo(BigDecimal.valueOf(6))
                                .map(d -> share.subtract(three).add(d))),
                Tuple.of(
                        2,
                        centsUpTo(BigDecimal.valueOf(6))
                                .map(d -> exemption.subtract(three).add(d))),
                Tuple.of(2, centsUpTo(exemption.subtract(share)).map(share::add)),
                Tuple.of(1, centsUpTo(share.divide(BigDecimal.TWO, 2, RoundingMode.DOWN))),
                Tuple.of(1, money(200, 4_000)));
    }

    /**
     * A time in four, the employer states what the pay didn't deduct of the lines the employee directs (T4127's F2, U1,
     * F and F3; the year's later pays leave it out): each line {@link #notDeducted(BigDecimal)}.
     */
    private static Arbitrary<Case> notDeducted(Case c) {
        Arbitrary<Case> stated = Combinators.combine(
                        notDeducted(c.support()),
                        notDeducted(c.unionDues()),
                        notDeducted(c.rpp().subtract(c.paidRpp())),
                        notDeducted(c.bonusRpp().subtract(c.paidBonusRpp())))
                .as((support, dues, rpp, bonusRpp) -> c.toBuilder()
                        .supportNotDeducted(support)
                        .unionDuesNotDeducted(dues)
                        .rppNotDeducted(rpp)
                        .bonusRppNotDeducted(bonusRpp)
                        .build());
        return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(c)), Tuple.of(1, stated));
    }

    /**
     * A time in four, the employer states what the pay didn't deduct of its CPP (C, C2) and EI (the year's later pays
     * leave it out): each line {@link #sourceNotDeducted(BigDecimal)} of the pay's line as the model works it.
     */
    private static Arbitrary<Case> sourcesNotDeducted(Case c) {
        Arbitrary<Case> stated = Arbitraries.lazy(() -> {
            PayrollModel.Pay full = PayrollModel.pay(c);
            return Combinators.combine(
                            sourceNotDeducted(full.cpp()),
                            sourceNotDeducted(full.secondCpp()),
                            sourceNotDeducted(full.ei()))
                    .as((cpp, second, ei) -> c.toBuilder()
                            .cppNotDeducted(cpp)
                            .secondNotDeducted(second)
                            .eiNotDeducted(ei)
                            .build());
        });
        return Arbitraries.frequencyOf(Tuple.of(3, Arbitraries.just(c)), Tuple.of(1, stated));
    }

    /**
     * What the employer states it didn't deduct of a source line worked at {@code line}: left out half the time; else
     * nil, the whole line, any cent of it, or now and then past it (PayPeriodRequest's at most the line: refused).
     */
    static Arbitrary<@Nullable BigDecimal> sourceNotDeducted(BigDecimal line) {
        return Arbitraries.frequencyOf(
                Tuple.of(8, Arbitraries.<@Nullable BigDecimal>just(null)),
                Tuple.of(1, Arbitraries.<@Nullable BigDecimal>just(BigDecimal.ZERO)),
                Tuple.of(2, Arbitraries.<@Nullable BigDecimal>just(line)),
                Tuple.of(4, centsUpTo(line).map(a -> a)),
                Tuple.of(1, money(0, 50).map(a -> line.add(a).add(new BigDecimal("0.01")))));
    }

    /**
     * What the employer states it didn't deduct of a line whose cash part is {@code directed}: left out a third of the
     * time; else nil, the whole line, or any cent of it (PayPeriodRequest's at most what's directed).
     */
    static Arbitrary<@Nullable BigDecimal> notDeducted(BigDecimal directed) {
        return Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.<@Nullable BigDecimal>just(null)),
                Tuple.of(1, Arbitraries.<@Nullable BigDecimal>just(BigDecimal.ZERO)),
                Tuple.of(1, Arbitraries.<@Nullable BigDecimal>just(directed)),
                Tuple.of(2, centsUpTo(directed).map(a -> a)));
    }

    /**
     * Half the time a bonus paid on its own (no regular pay of its own) is in a period whose regular pay was paid on
     * another day: that pay, its I and its deductions, given ({@link RegularPay}).
     */
    private static Arbitrary<Case> periodsRegularPay(Case c) {
        boolean onItsOwn = c.bonus().signum() > 0
                && c.nonPeriodic() instanceof NonPeriodic.Bonus
                && c.grossPay().add(c.arrears()).signum() == 0;
        if (!onItsOwn) {
            return Arbitraries.just(c);
        }
        Arbitrary<Case> given = regularPay(c.frequency())
                .map(r ->
                        c.toBuilder().benefits(BigDecimal.ZERO).periodRegular(r).build());
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(c)), Tuple.of(1, given));
    }

    /**
     * A period's regular pay at {@code f}: its gross pay (up to $20,000), now and then arrears and taxable benefits,
     * its contributions, support and dues each now and then, and its enhanced CPP as CPP Regulations s. 5(2) would
     * have deducted it below the maximum (the first additional rate on what's above the period's exemption), none a
     * time in four (a maximum reached before it).
     */
    static Arbitrary<RegularPay> regularPay(Frequency f) {
        return money(1, 20_000)
                .flatMap(gross -> at(Combinators.combine(
                                sometimes(10, partOf(gross, 100)),
                                sometimes(5, money(0, 400)),
                                sometimes(3, partOf(gross, 12)),
                                sometimes(8, partOf(gross, 20)),
                                sometimes(5, partOf(gross, 3)),
                                chance(3, 1))
                        .as((arrears, benefits, rpp, support, dues, maximum) -> RegularPay.builder()
                                .grossPay(gross)
                                .arrears(arrears)
                                .benefits(benefits)
                                .rpp(rpp)
                                .support(support)
                                .unionDues(dues)
                                .enhancedCpp(
                                        maximum
                                                ? BigDecimal.ZERO
                                                : PayrollModel.cents(gross.add(arrears)
                                                        .add(benefits)
                                                        .subtract(PayrollLaw.PERIOD_EXEMPTION.get(f.pays))
                                                        .max(BigDecimal.ZERO)
                                                        .multiply(PayrollLaw.FIRST_ADDITIONAL_RATE)))
                                .build())));
    }

    /**
     * The request a pay is: one employee paid this pay and the year's later pays at its rate (no bonus or arrears, the
     * same deductions and facts, the same T4127's PR; a bonus paid on its own on another day of its period, at that
     * period's regular pay), with the case's year to date; undated, an undated employee's
     * pays, the year's first or, after a year to date, its last, as many as the year to date leaves of a year of the pay
     * (none without regular pay). The employer remits quarterly where it may, compliant, with the case's average as
     * the second year before's; its payroll tax eligible, the case's group (at least the employer's own remuneration,
     * a group under it refused) where it gives an allocation or a group.
     */
    static Employer employer(Case c) {
        LocalDate date = c.payDate();
        boolean toDate = !c.ytd().equals(YearToDate.NONE);
        var dates = new ArrayList<LocalDate>();
        if (date == null) {
            dates.addAll(PayrollYearModel.undatedDates(
                    c.year(), PayrollModel.yearsPays(c), undatedLaterPays(c) + 1, toDate));
        } else {
            dates.add(date);
            PayrollModel.payDates(c).stream().filter(d -> d.isAfter(date)).forEach(dates::add);
        }
        var pays = new ArrayList<Paid>();
        RegularPay apart = c.periodRegular();
        for (int k = 0; k < dates.size(); k++) {
            var later = Paid.builder()
                    .date(dates.get(k))
                    .grossPay(c.grossPay())
                    .arrears(BigDecimal.ZERO)
                    .benefits(c.benefits())
                    .bonus(BigDecimal.ZERO)
                    .nonPeriodic(NonPeriodic.BONUS)
                    .rpp(c.rpp())
                    .bonusRpp(BigDecimal.ZERO)
                    .support(c.support())
                    .unionDues(c.unionDues())
                    .owedAtDeath(c.owedAtDeath())
                    .authorizedPaysLeft(c.authorizedPaysLeft());
            if (k == 0) {
                pays.add(later.arrears(c.arrears())
                        .bonus(c.bonus())
                        .nonPeriodic(c.nonPeriodic())
                        .bonusRpp(c.bonusRpp())
                        .bonusNonCash(c.bonusNonCash())
                        .periodRegular(apart)
                        .supportNotDeducted(c.supportNotDeducted())
                        .unionDuesNotDeducted(c.unionDuesNotDeducted())
                        .rppNotDeducted(c.rppNotDeducted())
                        .bonusRppNotDeducted(c.bonusRppNotDeducted())
                        .cppNotDeducted(c.cppNotDeducted())
                        .secondNotDeducted(c.secondNotDeducted())
                        .eiNotDeducted(c.eiNotDeducted())
                        .build());
            } else if (apart != null) {
                // A bonus paid on its own on another day of its period: the year's later pays at that period's pay.
                pays.add(later.grossPay(apart.grossPay())
                        .benefits(apart.benefits())
                        .rpp(apart.rpp())
                        .support(apart.support())
                        .unionDues(apart.unionDues())
                        .build());
            } else {
                pays.add(later.build());
            }
        }
        var employee = Employee.builder()
                .frequency(c.frequency())
                .age(c.age())
                .birthDate(c.birthDate())
                .dateOfDeath(c.dateOfDeath())
                .pensionableMonths(c.pensionableMonths())
                .cppElectedToStop(c.cppElectedToStop())
                .cppElectionRevoked(c.cppElectionRevoked())
                .cppStopped(c.cppStopped())
                .disabledMonths(c.disabledMonths())
                .federalClaim(c.federalClaim())
                .provincialClaim(c.provincialClaim())
                .dependants(c.dependants())
                .additionalTax(c.additionalTax())
                .northern(c.northern())
                .authorized(c.authorized())
                .yearToDate(
                        toDate
                                ? Opening.builder()
                                        .factors(c.ytd())
                                        .incomeTax(BigDecimal.ZERO)
                                        .build()
                                : null)
                .undated(date == null)
                .pays(pays.stream()
                        .map(p -> p.toBuilder().eiExempt(c.eiExempt()).build())
                        .toList())
                .payPeriodsInYear(c.payPeriodsInYear())
                .build();
        BigDecimal average = c.averageMonthlyWithholding();
        return Employer.builder()
                .year(c.year())
                .inflation(c.inflation())
                .wageInflation(c.wageInflation())
                .employees(List.of(employee))
                .remitting(Remitting.builder()
                        .secondBefore(
                                average == null
                                        ? null
                                        : PastYear.builder()
                                                .required(average)
                                                .months(1)
                                                .build())
                        .compliant(true)
                        .remitsQuarterly(true)
                        .associatedMonthly(Map.of())
                        .build())
                .healthTax(HealthTax.builder()
                        .eligible(true)
                        .groups(group(c, employee))
                        .otherPaid(List.of())
                        .build())
                .build();
    }

    /**
     * The pays an undated case's year has left after it: a year of the pay less this one and the whole pays its year
     * to date's remuneration (IYTD, else the pensionable earnings) stands for.
     */
    private static int undatedLaterPays(Case c) {
        int p = PayrollModel.yearsPays(c);
        BigDecimal regular = c.grossPay().add(c.benefits());
        if (regular.signum() <= 0) {
            return 0;
        }
        YearToDate ytd = c.ytd();
        BigDecimal paid = ytd.remuneration() == null ? ytd.pensionable() : ytd.remuneration();
        int before = paid.divide(regular, 0, RoundingMode.FLOOR)
                .min(BigDecimal.valueOf(p - 1))
                .intValueExact();
        return p - 1 - before;
    }

    private static List<Group> group(Case c, Employee employee) {
        BigDecimal allocated = c.payrollTaxExemption();
        BigDecimal remuneration = c.payrollTaxGroupRemuneration();
        if (allocated == null && remuneration == null) {
            return List.of();
        }
        BigDecimal own = Objects.requireNonNull(employee.opening().remuneration());
        for (Paid paid : employee.pays()) {
            own = own.add(paid.grossPay())
                    .add(paid.arrears())
                    .add(paid.benefits())
                    .add(paid.bonus());
        }
        return List.of(Group.builder()
                .remuneration(remuneration == null ? own : remuneration.max(own))
                .allocated(allocated == null ? BigDecimal.ZERO : allocated)
                .build());
    }

    /**
     * The year to date's deductions from its earlier bonuses and FYTD, last: whether the CPP months leave the year any
     * CPP to have deducted from them, and EI any premium, needs the rest of the case.
     */
    private static Arbitrary<Case> earlierDeductions(Case c) {
        if (c.ytd().equals(YearToDate.NONE)) {
            return Arbitraries.just(c);
        }
        boolean contributes = !c.cppStopped() && !PayrollModel.cppMonths(c).isEmpty();
        return earlierDeductions(c.ytd(), contributes, !c.eiExempt())
                .map(ytd -> c.toBuilder().ytd(ytd).build());
    }

    /**
     * A stage drawn for each case, without edge cases: the shared draws weigh their own regions.
     */
    private static <T> Arbitrary<T> at(Arbitrary<T> arbitrary) {
        return arbitrary.withoutEdgeCases();
    }

    /** Any cent from {@code from} to {@code to}. */
    static Arbitrary<BigDecimal> money(long from, long to) {
        return centsUpTo(BigDecimal.valueOf(to - from)).map(a -> a.add(BigDecimal.valueOf(from)));
    }

    /** The year (the last published a third of the time), the frequency, the pay and its bonus. */
    private static Arbitrary<Case> pay() {
        Arbitrary<Year> year = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(PayrollLaw.LAST_PUBLISHED)), Tuple.of(2, Arbitraries.of(OFFERED)));
        Arbitrary<BigDecimal> annual = Arbitraries.frequencyOf(
                Tuple.of(1, money(0, 6_000)),
                Tuple.of(2, money(6_000, 60_000)),
                Tuple.of(2, money(60_000, 100_000)),
                Tuple.of(2, money(100_000, 300_000)),
                Tuple.of(1, money(300_000, 1_500_000)),
                Tuple.of(1, money(3_000_000, 6_500_000)),
                Tuple.of(1, money(20_000, 80_000)));
        // Each frequency alike but the hourly's and the daily's, a quarter as often: their 2,000 and 240 pays a year,
        // worked up to the pay compared, cost each case 40 to 100 times a weekly one's (2026-12-08: drawn alike, they
        // took the comparison from 7.2 s to 55.7 s at 2,000 cases); a quarter still draws hundreds of each at 20,000.
        Arbitrary<Frequency> frequency = Arbitraries.frequencyOf(Arrays.stream(Frequency.values())
                .map(f -> Tuple.of(f == Frequency.HOURLY || f == Frequency.DAILY ? 1 : 4, Arbitraries.just(f)))
                .toArray(Tuple.Tuple2[]::new));
        Arbitrary<BigDecimal> bonus =
                sometimes(3, Arbitraries.frequencyOf(Tuple.of(1, money(1, 3_000)), Tuple.of(1, money(1, 60_000))));
        return Combinators.combine(
                        year,
                        frequency,
                        annual,
                        bonus,
                        between(-20_000, 59_999).map(i -> BigDecimal.valueOf(i, 6)),
                        chance(3, 1))
                .as((y, f, a, b, inflation, noInflation) -> PayrollModelComparisonTest.base(f)
                        .year(y)
                        .inflation(noInflation ? BigDecimal.ZERO : inflation)
                        .grossPay(a.divide(BigDecimal.valueOf(f.pays), 2, RoundingMode.HALF_UP))
                        .bonus(b)
                        .build())
                .flatMap(c -> at(divergentWageInflation(c.year(), c.inflation())
                        .map(w -> c.toBuilder().wageInflation(w).build())))
                .flatMap(c -> at(payPeriods(c)))
                .flatMap(c -> at(bonusFacts(c)));
    }

    /**
     * Past the last published year, half the time a wage growth rate distinct from {@code inflation} (so CPP YMPE/YAMPE
     * and EI maximum insurable earnings index independently from tax brackets and credits), half the time {@code null}
     * (defaulting to {@code inflation}).
     */
    static Arbitrary<@Nullable BigDecimal> divergentWageInflation(Year year, BigDecimal inflation) {
        if (!year.isAfter(PayrollLaw.LAST_PUBLISHED)) {
            return Arbitraries.just(null);
        }
        Arbitrary<@Nullable BigDecimal> divergent = between(-20_000, 59_999)
                .map(i -> BigDecimal.valueOf(i, 6))
                .map(w -> w.compareTo(inflation) == 0 ? w.add(new BigDecimal("0.005")) : w);
        return Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.<@Nullable BigDecimal>just(null)), Tuple.of(1, divergent));
    }

    /**
     * Half the time no tax services office letter; half the time one with one or more of the five authorized deduction
     * fields populated (with commissionEmployeeExpenses within employmentExpenses).
     */
    static Arbitrary<Authorized> authorizedDeductions() {
        Arbitrary<BigDecimal> employment = sometimes(
                3, Arbitraries.frequencyOf(Tuple.of(3, money(1, 12_000)), Tuple.of(1, money(10_000, 100_000))));
        Arbitrary<Authorized> letter = Combinators.combine(
                        sometimes(3, money(1, 12_000)),
                        sometimes(3, money(1, 12_000)),
                        employment,
                        sometimes(3, money(1, 12_000)))
                .as(Tuple::of)
                .flatMap(t -> {
                    BigDecimal emp = t.get3();
                    Arbitrary<BigDecimal> commission = emp.signum() == 0
                            ? Arbitraries.just(BigDecimal.ZERO)
                            : Arbitraries.frequencyOf(
                                    Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)),
                                    Tuple.of(1, Arbitraries.just(emp)),
                                    Tuple.of(2, partOf(emp, 100)));
                    return at(commission.map(comm -> Authorized.builder()
                            .childCare(t.get1())
                            .support(t.get2())
                            .employmentExpenses(emp)
                            .commissionExpenses(comm)
                            .rrsp(t.get4())
                            .build()));
                });
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(Authorized.NONE)), Tuple.of(1, letter));
    }

    /** A date in {@code year}, weighing day-1 and month-end dates beside arbitrary days (CPT30 / CPP boundaries). */
    static Arbitrary<LocalDate> boundaryDateInYear(int year) {
        return boundaryDateBetween(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
    }

    /** A date in {@code [from, to]}, weighing day-1 and month-end dates in the range beside arbitrary days. */
    static Arbitrary<LocalDate> boundaryDateBetween(LocalDate from, LocalDate to) {
        int span = (int) ChronoUnit.DAYS.between(from, to);
        Arbitrary<LocalDate> any = between(0, span).map(from::plusDays);
        var boundaries = new ArrayList<LocalDate>();
        YearMonth ym = YearMonth.from(from);
        YearMonth endYm = YearMonth.from(to);
        while (!ym.isAfter(endYm)) {
            LocalDate first = ym.atDay(1);
            if (!first.isBefore(from) && !first.isAfter(to)) {
                boundaries.add(first);
            }
            LocalDate last = ym.atEndOfMonth();
            if (!last.isBefore(from) && !last.isAfter(to)) {
                boundaries.add(last);
            }
            ym = ym.plusMonths(1);
        }
        if (boundaries.isEmpty()) {
            return any;
        }
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.of(boundaries)), Tuple.of(1, any));
    }

    /**
     * T4127's P: half the hourly and daily pays give the hours or days paid for.
     */
    private static Arbitrary<Case> payPeriods(Case c) {
        return switch (c.frequency()) {
            case HOURLY, DAILY ->
                sometimes(2, between(1, c.frequency().pays * 3 / 2).map(BigDecimal::valueOf))
                        .map(n -> n.signum() == 0
                                ? c
                                : c.toBuilder().payPeriodsInYear(n.intValue()).build());
            default -> Arbitraries.just(c);
        };
    }

    /**
     * The bonus's contributions, up to all of it, a third of the time; a retroactive increase a quarter of the time,
     * half of those paid with arrears up to a period's pay (Reg. 103(3)'s rates take neither); its non-cash part ({@link #nonCash}), more than the bonus now and then (refused).
     */
    private static Arbitrary<Case> bonusFacts(Case c) {
        if (c.bonus().signum() == 0) {
            return Arbitraries.just(c);
        }
        Arbitrary<NonPeriodic> kind = Arbitraries.frequencyOf(
                Tuple.of(3, Arbitraries.just(NonPeriodic.BONUS)),
                Tuple.of(
                        1,
                        Combinators.combine(partOf(c.grossPay(), 100), between(1, c.frequency().pays))
                                .as(NonPeriodic.RetroactiveIncrease::new)));
        return Combinators.combine(sometimes(3, partOf(c.bonus(), 100)), kind)
                .as((rpp, k) -> c.toBuilder().bonusRpp(rpp).nonPeriodic(k).build())
                .flatMap(b -> at(
                        b.nonPeriodic() instanceof NonPeriodic.RetroactiveIncrease
                                ? sometimes(2, partOf(b.grossPay(), 100))
                                        .map(a -> b.toBuilder().arrears(a).build())
                                : Arbitraries.just(b)))
                .flatMap(b -> at(nonCash(b.bonus(), b.bonusRpp(), true)
                        .map(n -> b.toBuilder().bonusNonCash(n).build())));
    }

    /**
     * A bonus's non-cash part, from nil to all of it: none half the time, else a part of it drawn on its own (with F3
     * or without), its F3 (an employer's contribution to a group RRSP it believes deductible, Reg. 100(3)(c)) or the
     * whole bonus; where {@code over}, now and then up to $50 more than the bonus, which the request refuses.
     */
    static Arbitrary<BigDecimal> nonCash(BigDecimal bonus, BigDecimal rpp, boolean over) {
        if (bonus.signum() == 0) {
            return Arbitraries.just(BigDecimal.ZERO);
        }
        Arbitrary<BigDecimal> within = Arbitraries.frequencyOf(
                Tuple.of(10, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(5, partOf(bonus, 100)),
                Tuple.of(3, Arbitraries.just(rpp)),
                Tuple.of(2, Arbitraries.just(bonus)));
        if (!over) {
            return within;
        }
        return Arbitraries.frequencyOf(
                Tuple.of(20, within),
                Tuple.of(1, money(0, 50).map(m -> bonus.add(m).add(new BigDecimal("0.01")))));
    }

    /**
     * The age reached in the year (a teenager, about 70, past 71, else 19 to 67), given as an age or as a birth date
     * (the 18th and 70th birthdays' years by date, CPP's months needing it); an election to stop CPP only where the law
     * allows one, CPT30's months: from the day after the 65th birthday to the day before the 70th.
     */
    private static Arbitrary<Case> age(Case c) {
        Arbitrary<Integer> reached = Arbitraries.frequencyOf(
                Tuple.of(1, between(14, 18)),
                Tuple.of(1, between(68, 71)),
                Tuple.of(1, between(71, 90)),
                Tuple.of(3, between(19, 67)));
        int y = c.year().getValue();
        return reached.flatMap(r -> at(Combinators.combine(chance(1, 1), boundaryDateInYear(y - r))
                        .as((byAge, birth) -> byAge && r != 18 && r != 70
                                ? c.toBuilder().age(r).birthDate(null).build()
                                : c.toBuilder().age(null).birthDate(birth).build())))
                .flatMap(a -> at(election(a)));
    }

    /**
     * An election to stop made in the year half the time, in CPT30's months (from the day after the 65th birthday to the
     * day before the 70th: the form's "at least 65 years of age, but under 70"); or,
     * a time in four of the rest from the 66th, one made in an earlier year and in effect all this one ({@code
     * cppStopped}): it's made "after they reach sixty-five" (CPP Act s. 12(1)(c)), so the 65th birthday is in an
     * earlier year, and with one in effect none is made in the year, which only a revocation in it would allow and s.
     * 12(1.1)(f) forbids.
     */
    private static Arbitrary<Case> election(Case c) {
        LocalDate birth = c.birthDate();
        int reached = birth == null ? c.age() : c.year().getValue() - birth.getYear();
        if (reached < 65 || reached > 70) {
            return Arbitraries.just(c);
        }
        int low = birth == null
                ? 1
                : firstElectionMonthIn(c.year(), birth.plusYears(65).plusDays(1));
        int high = birth == null
                ? 12
                : lastElectionMonthIn(c.year(), birth.plusYears(70).minusDays(1));
        Arbitrary<@Nullable Integer> elected = low > high
                ? Arbitraries.just(null)
                : Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(null)), Tuple.of(1, between(low, high)));
        return Combinators.combine(elected, chance(3, stoppedAllYear(c.year(), reached, birth) ? 1 : 0))
                .as((e, stopped) -> c.toBuilder()
                        .cppElectedToStop(e)
                        .cppStopped(e == null && stopped)
                        .build());
    }

    /**
     * The first month of {@code year} an election can be made in, CPT30's first ({@code day} the day after the 65th
     * birthday): its month in its year, 1 in a later year, 13 (none) in an earlier.
     */
    static int firstElectionMonthIn(Year year, LocalDate day) {
        int y = year.getValue();
        return day.getYear() < y ? 1 : day.getYear() > y ? 13 : day.getMonthValue();
    }

    /**
     * The last month of {@code year} an election can be made in, CPT30's last ({@code day} the day before the 70th
     * birthday, "under 70"): its month in its year, 12 in an earlier year, 0 (none) in a later.
     */
    static int lastElectionMonthIn(Year year, LocalDate day) {
        int y = year.getValue();
        return day.getYear() > y ? 12 : day.getYear() < y ? 0 : day.getMonthValue();
    }

    /**
     * From 64 to 71, an election made in an earlier year revoked in the year (CPT30 Part D), in a month the model takes
     * ({@link PayrollYearModel#lastRevocationMonth}: the ages and the death), the last of them a time in four: half the
     * time where one is in effect ({@code cppStopped}), else a time in four, none beside one made in the year; after a
     * year to date, before the first pay's month (the year to date then holds only what was paid after it). Now and then
     * one refused ({@link #refusedRevocation}). No month is excluded by disability beside one: a disability pension
     * isn't payable past 65.
     */
    private static Arbitrary<Case> revocation(Case c) {
        int reached = c.ageReached();
        if (reached < 64 || reached > 71) {
            return Arbitraries.just(c);
        }
        int allowed = PayrollYearModel.lastRevocationMonth(c.year(), c.age(), c.birthDate(), c.dateOfDeath());
        int last = c.ytd().equals(YearToDate.NONE) ? allowed : Math.min(allowed, firstPayMonth(c) - 1);
        Case cleared = c.toBuilder().disabledMonths(Set.of()).build();
        Arbitrary<Case> refused = refusedRevocation(cleared, allowed);
        if (last < 1 || c.cppElectedToStop() != null) {
            return Arbitraries.frequencyOf(Tuple.of(30, Arbitraries.just(c)), Tuple.of(1, refused));
        }
        Arbitrary<Case> revoked = revokedMonth(last)
                .map(m -> cleared.toBuilder()
                        .cppElectionRevoked(c.year().atMonth(m))
                        .cppStopped(false)
                        .build());
        return c.cppStopped()
                ? Arbitraries.frequencyOf(
                        Tuple.of(10, Arbitraries.just(c)), Tuple.of(10, revoked), Tuple.of(1, refused))
                : Arbitraries.frequencyOf(
                        Tuple.of(15, Arbitraries.just(c)), Tuple.of(5, revoked), Tuple.of(1, refused));
    }

    /** A revocation's month from January to {@code last}, {@code last} itself a time in four. */
    static Arbitrary<Integer> revokedMonth(int last) {
        return Arbitraries.frequencyOf(Tuple.of(3, between(1, last)), Tuple.of(1, Arbitraries.just(last)));
    }

    /**
     * A revocation the request refuses: in the next year; in a month past {@code allowed} (an age outside CPT30's, or
     * after the death); beside cppStopped; or, for an employee given by age, beside an election made in the year.
     */
    private static Arbitrary<Case> refusedRevocation(Case c, int allowed) {
        var kinds = new ArrayList<Arbitrary<Case>>();
        kinds.add(between(1, 12)
                .map(m -> c.toBuilder()
                        .cppElectionRevoked(c.year().plusYears(1).atMonth(m))
                        .build()));
        if (allowed < 12) {
            kinds.add(between(allowed + 1, 12)
                    .map(m -> c.toBuilder()
                            .cppElectionRevoked(c.year().atMonth(m))
                            .build()));
        }
        if (allowed >= 1) {
            kinds.add(between(1, allowed)
                    .map(m -> c.toBuilder()
                            .cppElectionRevoked(c.year().atMonth(m))
                            .cppStopped(true)
                            .cppElectedToStop(null)
                            .build()));
            if (c.birthDate() == null) {
                kinds.add(Combinators.combine(between(1, allowed), between(1, 12))
                        .as((m, e) -> c.toBuilder()
                                .cppElectionRevoked(c.year().atMonth(m))
                                .cppElectedToStop(e)
                                .cppStopped(false)
                                .build()));
            }
        }
        return Arbitraries.oneOf(kinds);
    }

    /** The month of the case's pay, or of the first of its employer's undated pays after a year to date. */
    private static int firstPayMonth(Case c) {
        LocalDate date = c.payDate();
        if (date != null) {
            return date.getMonthValue();
        }
        return PayrollYearModel.undatedDates(c.year(), PayrollModel.yearsPays(c), undatedLaterPays(c) + 1, true)
                .getFirst()
                .getMonthValue();
    }

    /**
     * Whether an election made in an earlier year has effect all this one (cppStopped): it's made "after they reach
     * sixty-five" (CPP Act s. 12(1)(c)), from CPT30's first month, in effect from the next (s. 12(1.1)(b)), so from the
     * 66th but where that's this year's February (a December 31 birthday).
     */
    static boolean stoppedAllYear(Year year, int reached, @Nullable LocalDate birth) {
        return reached > 65
                && (birth == null
                        || !YearMonth.from(birth.plusYears(65).plusDays(1))
                                .plusMonths(1)
                                .isAfter(year.atMonth(1)));
    }

    /**
     * Half the time a year to date: the pays before, a third of the time earlier bonuses with their enhanced CPP (up to
     * 5% of them) and contributions (up to all that's left), the deductions so far.
     */
    private static Arbitrary<Case> yearToDate(Case c) {
        int p = PayrollModel.yearsPays(c);
        Arbitrary<YearToDate> some = sometimes(3, money(0, 20_000))
                .flatMap(bonuses -> at(partOf(bonuses.multiply(new BigDecimal("0.05")), 100)
                        .flatMap(enhanced -> at(Combinators.combine(
                                        between(0, p - 1),
                                        Arbitraries.frequencyOf(
                                                Tuple.of(2, Arbitraries.<@Nullable BigDecimal>just(null)),
                                                Tuple.of(1, money(0, 80_000))),
                                        money(0, 4_400),
                                        money(0, 450),
                                        money(0, 1_200),
                                        partOf(bonuses.subtract(enhanced).max(BigDecimal.ZERO), 100))
                                .as((before, remuneration, cpp, second, ei, rpp) -> new YearToDate(
                                        remuneration,
                                        c.grossPay()
                                                .multiply(BigDecimal.valueOf(before))
                                                .add(bonuses),
                                        cpp,
                                        second,
                                        ei,
                                        bonuses,
                                        enhanced,
                                        rpp,
                                        null,
                                        null,
                                        null,
                                        null,
                                        BigDecimal.ZERO))))));
        return Arbitraries.frequencyOf(Tuple.of(1, Arbitraries.just(YearToDate.NONE)), Tuple.of(1, some))
                .map(ytd -> c.toBuilder().ytd(ytd).build());
    }

    /**
     * Half the time each: the CPP and the EI deducted from the earlier bonuses, the registered plan contributions
     * deducted from the earlier pays' regular pay (FYTD), and the support deducted from them (F2, s. 100(3)(d)), up to
     * $5,000. The CPP is of D and the EI of D1, so at most them, and at most their rates on the bonuses (5.95%, EI's
     * under 1.7%), a maximum having cut them at times; nil where the year has no CPP months (CPP Act s. 12(1): no
     * contributory salary and wages to deduct it from) or the employment isn't insurable.
     */
    static Arbitrary<YearToDate> earlierDeductions(YearToDate ytd, boolean contributes, boolean insurable) {
        BigDecimal bonuses = ytd.bonuses();
        int none = bonuses.signum() == 0 ? 1 : 0;
        BigDecimal cpp =
                contributes ? bonuses.multiply(new BigDecimal("0.0595")).min(ytd.cpp()) : BigDecimal.ZERO;
        BigDecimal ei = insurable ? bonuses.multiply(new BigDecimal("0.017")).min(ytd.ei()) : BigDecimal.ZERO;
        return Combinators.combine(
                        orNone(none, partOf(cpp, 100)),
                        orNone(none, partOf(ei, 100)),
                        orNone(0, money(0, 10_000)),
                        orNone(0, money(0, 5_000)))
                .as((bonusesCpp, bonusesEi, plans, support) -> ytd.toBuilder()
                        .bonusesCpp(bonusesCpp)
                        .bonusesEi(bonusesEi)
                        .registeredPlans(plans)
                        .support(support)
                        .build())
                .flatMap(PayrollDraws::deductedOfTheBonuses);
    }

    /**
     * Now and then less deducted from the earlier bonuses than they required (a pay short of cash): of a given CPP or
     * EI, one time in three a part as what was deducted (YearToDate's bonusesCppDeducted, bonusesEiDeducted).
     */
    private static Arbitrary<YearToDate> deductedOfTheBonuses(YearToDate ytd) {
        return Combinators.combine(deductedOf(ytd.bonusesCpp()), deductedOf(ytd.bonusesEi()))
                .as((cpp, ei) -> ytd.toBuilder()
                        .bonusesCppDeducted(cpp)
                        .bonusesEiDeducted(ei)
                        .build());
    }

    private static Arbitrary<@Nullable BigDecimal> deductedOf(@Nullable BigDecimal required) {
        if (required == null || required.signum() == 0) {
            return Arbitraries.just(null);
        }
        return Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.<@Nullable BigDecimal>just(null)),
                Tuple.of(1, partOf(required, 100).map(a -> a)));
    }

    /** {@code amount} half the time, else none; never where {@code never} isn't 0. */
    private static Arbitrary<@Nullable BigDecimal> orNone(int never, Arbitrary<BigDecimal> amount) {
        return never != 0
                ? Arbitraries.just(null)
                : Arbitraries.frequencyOf(
                        Tuple.of(1, Arbitraries.<@Nullable BigDecimal>just(null)), Tuple.of(1, amount.map(a -> a)));
    }

    /**
     * A fifth of the bonuses paid with no regular pay in their period, after a year to date whose last pay had one
     * three times in four.
     */
    private static Arbitrary<Case> withoutRegularPay(Case c) {
        if (c.bonus().signum() == 0) {
            return Arbitraries.just(c);
        }
        boolean toDate = !c.ytd().equals(YearToDate.NONE);
        return Combinators.combine(chance(4, 1), chance(1, 3)).as((none, recent) -> {
            if (!none) {
                return c;
            }
            var ytd = toDate && recent
                    ? c.ytd().toBuilder().mostRecentPay(c.grossPay()).build()
                    : c.ytd();
            return c.toBuilder().grossPay(BigDecimal.ZERO).ytd(ytd).build();
        });
    }

    /** The pay's deductions and the employer's figures, each now and then. */
    private static Arbitrary<Case> deductions(Case c) {
        BigDecimal gross = c.grossPay();
        int p = PayrollModel.yearsPays(c);
        Arbitrary<@Nullable Integer> paysLeft =
                Arbitraries.frequencyOf(Tuple.of(9, Arbitraries.just(null)), Tuple.of(1, between(1, p)));
        return Combinators.combine(
                        sometimes(3, partOf(gross, 12)),
                        sometimes(8, partOf(gross, 20)),
                        sometimes(5, partOf(gross, 3)),
                        sometimes(5, money(0, 600)),
                        at(authorizedDeductions()),
                        paysLeft,
                        sometimes(10, money(0, 12_000)))
                .as((rpp, support, dues, benefits, authorized, left, northern) -> c.toBuilder()
                        .rpp(rpp)
                        .support(support)
                        .unionDues(dues)
                        .benefits(benefits)
                        .authorized(authorized)
                        .authorizedPaysLeft(left)
                        .northern(northern)
                        .build())
                .flatMap(d -> at(pensionableMonths(d)));
    }

    /**
     * CPP's months given a sixth of the time; the pay date half the time; pay owed at the death one time in 20, its
     * death given half the time where the months aren't (in the year, on or before the pay's date, or a time in five
     * in the year before).
     */
    private static Arbitrary<Case> pensionableMonths(Case c) {
        Arbitrary<@Nullable Integer> months =
                Arbitraries.frequencyOf(Tuple.of(5, Arbitraries.just(null)), Tuple.of(1, between(0, 12)));
        Arbitrary<@Nullable LocalDate> payDate = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(null)),
                Tuple.of(
                        1,
                        between(0, 364)
                                .map(d ->
                                        LocalDate.of(c.year().getValue(), 1, 1).plusDays(d))));
        return Combinators.combine(months, payDate, chance(9, 1), chance(19, 1))
                .as((m, date, exempt, owed) -> c.toBuilder()
                        .pensionableMonths(m)
                        .payDate(date)
                        .disabledMonths(Set.of())
                        .eiExempt(exempt)
                        .owedAtDeath(owed)
                        .build())
                .flatMap(d -> at(death(d)));
    }

    private static Arbitrary<Case> death(Case c) {
        if (!c.owedAtDeath() || c.pensionableMonths() != null) {
            return Arbitraries.just(c);
        }
        int y = c.year().getValue();
        LocalDate date = c.payDate();
        LocalDate last = date == null ? LocalDate.of(y, 12, 31) : date;
        Arbitrary<@Nullable LocalDate> death = Arbitraries.frequencyOf(
                Tuple.of(5, Arbitraries.<@Nullable LocalDate>just(null)),
                Tuple.of(4, boundaryDateBetween(LocalDate.of(y, 1, 1), last).map(d -> d)),
                Tuple.of(1, boundaryDateInYear(y - 1).map(d -> d)));
        return death.map(d -> c.toBuilder().dateOfDeath(d).build());
    }

    /** The TD1 claims, the additional tax, and the employer's remitting and payroll tax facts. */
    private static Arbitrary<Case> claims(Case c) {
        return Combinators.combine(
                        optional(4, money(0, 30_000)),
                        optional(4, money(0, 25_000)),
                        Arbitraries.frequencyOf(Tuple.of(4, Arbitraries.just(0)), Tuple.of(1, between(1, 4))),
                        sometimes(10, money(0, 200)),
                        optional(4, money(0, 150_000)),
                        optional(4, money(0, 1_200_000)),
                        optional(6, money(0, 8_000_000)))
                .as((federal, provincial, dependants, additional, average, exemption, group) -> c.toBuilder()
                        .federalClaim(federal)
                        .provincialClaim(provincial)
                        .dependants(dependants)
                        .additionalTax(additional)
                        .averageMonthlyWithholding(average)
                        .payrollTaxExemption(exemption)
                        .payrollTaxGroupRemuneration(group)
                        .build());
    }

    /** {@code amount} one time in {@code oneIn}, else none. */
    private static Arbitrary<@Nullable BigDecimal> optional(int oneIn, Arbitrary<BigDecimal> amount) {
        return Arbitraries.frequencyOf(
                Tuple.of(oneIn - 1, Arbitraries.<@Nullable BigDecimal>just(null)), Tuple.of(1, amount.map(a -> a)));
    }
}
