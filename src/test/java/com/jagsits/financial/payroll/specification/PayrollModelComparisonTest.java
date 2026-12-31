package com.jagsits.financial.payroll.specification;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.specification.BoundaryRegions;
import com.jagsits.financial.common.specification.CollectsDifferences;
import com.jagsits.financial.common.specification.Differences;
import com.jagsits.financial.common.specification.property.*;
import com.jagsits.financial.payroll.specification.PayrollModel.Authorized;
import com.jagsits.financial.payroll.specification.PayrollModel.Case;
import com.jagsits.financial.payroll.specification.PayrollModel.Frequency;
import com.jagsits.financial.payroll.specification.PayrollModel.NonPeriodic;
import com.jagsits.financial.payroll.specification.PayrollModel.YearToDate;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Employee;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Employer;
import com.jagsits.financial.payroll.specification.PayrollYearModel.HealthTax;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Opening;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Paid;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Remitting;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The one comparison (docs/testing.md, A calculator, complete, (13)): each request a pay (one employee paid it and the
 * year's later pays, PayrollDraws.employer) or an employer's year of payroll, each pay with the year to date its
 * earlier pays make, drawn with its inputs, and the whole response compared by its JSON paths with the model's,
 * following it nowhere. Generated requests number the pom's
 * {@code specification.cases}.
 */
class PayrollModelComparisonTest implements WithAssertions {

    /**
     * The weights of the kinds of request: pays, employers' years in the years drawn, in 2025, and self-employed
     * returns.
     */
    private static final int PAYS = 3;

    private static final int EMPLOYERS = 2;

    private static final int EMPLOYERS_IN_2025 = 1;

    private static final int SELF_EMPLOYED = 1;

    /**
     * {@code -Dspecification.survey=N}: N requests' differences tallied by field (an index left out), each with the
     * first request that shows it, and the sets of fields that differ together. The requests are drawn from a seed, 1
     * unless {@code -Dspecification.survey.seed=S} gives another, so a run, and each request's number in it, is the
     * same every time. {@code -Dspecification.survey.show=F} (fields as tallied, comma-separated,
     * {@code employees[].pays[].bonusTax}) prints every request any of them differs in, with its length (the smallest
     * sorts to the top) and its number; {@code -Dspecification.survey.from=K} compares from the Kth (the first is 0),
     * so one request is rerun with {@code survey=K+1}; {@code -Dspecification.survey.paths=P} (a path prefix,
     * {@code employees[0].pays[19].}) prints, for each request shown, both sides' every field under it. Give the test
     * JVM {@code -Xmx3g} in {@code -DargLine} (which replaces the build's): 600 requests ran out of memory without it;
     * 400 take about three minutes.
     */
    @SuppressWarnings("unused")
    @BeforeAll
    static void survey() {
        String cases = System.getProperty("specification.survey");
        if (cases == null) {
            return;
        }
        long n = Long.parseLong(cases);
        var fields = new TreeMap<String, Integer>();
        var example = new TreeMap<String, String>();
        var together = new TreeMap<String, Integer>();
        Stream<Request> drawn = drawn(Long.getLong("specification.survey.seed", 1));
        long from = Long.getLong("specification.survey.from", 0);
        long index = 0;
        for (Request r : (Iterable<Request>) drawn.limit(n)::iterator) {
            if (index++ < from) {
                continue;
            }
            var differing = new TreeSet<String>();
            for (String d : r.differences()) {
                String field = d.substring(0, d.indexOf(':')).replaceAll("\\[\\d+]", "[]");
                if (differing.add(field)) {
                    fields.merge(field, 1, Integer::sum);
                }
                example.putIfAbsent(field, d + "  " + r);
            }
            String show = System.getProperty("specification.survey.show");
            if (show != null && Stream.of(show.split(",")).anyMatch(differing::contains)) {
                System.out.println(
                        "SHOW " + r.toString().length() + " #" + (index - 1) + " " + r.differences() + "  " + r);
                String paths = System.getProperty("specification.survey.paths");
                if (paths != null && r instanceof EmployerYear(Employer e)) {
                    Map<String, String> model = PayrollYearModel.paths(PayrollYearModel.calculate(e));
                    Map<String, String> engine = PayrollEngine.calculateYear(e);
                    var all = new TreeSet<String>(model.keySet());
                    all.addAll(engine.keySet());
                    all.stream()
                            .filter(field -> field.startsWith(paths))
                            .forEach(field -> System.out.println(
                                    "PATH " + field + ": model " + model.get(field) + ", engine " + engine.get(field)));
                }
            }
            if (!differing.isEmpty()) {
                together.merge(String.join(", ", differing), 1, Integer::sum);
            }
        }
        System.out.println("SURVEY " + n + " requests, offered years " + PayrollDraws.OFFERED);
        fields.forEach((field, count) ->
                System.out.println("SURVEY " + field + ": " + count + " requests  e.g. " + example.get(field)));
        together.forEach((fieldsDiffering, count) ->
                System.out.println("SURVEY together, " + count + " requests: " + fieldsDiffering));
    }

    /** The requests drawn one after another from {@code seed}. */
    private static Stream<Request> drawn(long seed) {
        return requests().sampleStream(seed);
    }

    /**
     * The statutory regions the draws must reach (docs/testing.md, Reference models: the comparison): pay-period
     * withholding, bonuses and retroactive increases, 2025's 14.5% rate, each of the five authorized deduction fields,
     * T2204's {@code eiPremiumsNotDeducted} on {@code onReturn}, divergent {@code wages} vs {@code prices} indexation,
     * accelerated remitting, Ontario EHT associated groups, business/establishment cessations, short-of-cash pays and
     * lapses, self-employed Schedule 8 Parts 4 & 5 (plus zero/loss earnings), CPT30 and Schedule 8 elections and
     * revocations, and day-1 / month-end birth and death date boundaries.
     */
    private static final BoundaryRegions REGIONS = BoundaryRegions.of(
            "pay-period withholding",
            "bonus",
            "retroactive increase",
            "2025",
            "authorized child care",
            "authorized support",
            "authorized employment expenses",
            "authorized commission expenses",
            "authorized rrsp",
            "self-employed ei not deducted",
            "divergent wages",
            "accelerated remitter",
            "ontario eht associated group",
            "ceased business or establishment",
            "short of cash or lapse",
            "schedule 8 part 4",
            "schedule 8 part 5",
            "self-employed loss or zero",
            "cpt30 election",
            "cpt30 revocation",
            "schedule 8 election or revocation",
            "birth date day-1",
            "birth date month-end",
            "death date day-1",
            "death date month-end");

    @SuppressWarnings("unused")
    @AfterAll
    static void allBoundaryRegionsHit() {
        System.out.println("PayrollModelComparisonTest boundary regions: " + REGIONS.snapshot());
        REGIONS.assertAllHitWhenCasesAtLeast(1_000);
    }

    @Property
    @CollectsDifferences
    void agreesWithTheModel(@ForAll("requests") Request r) {
        regions(r).forEach(REGIONS::hit);
        Differences.of(r.differences());
    }

    /** The statutory regions {@code r} reaches, each once. */
    private static Set<String> regions(Request r) {
        var hit = new LinkedHashSet<String>();
        switch (r) {
            case Pay(Case c) -> {
                hit.add("pay-period withholding");
                if (c.year().equals(PayrollLaw.FIRST_PUBLISHED)) {
                    hit.add("2025");
                }
                if (c.bonus().signum() > 0) {
                    hit.add(
                            c.nonPeriodic() instanceof NonPeriodic.RetroactiveIncrease
                                    ? "retroactive increase"
                                    : "bonus");
                }
                recordAuthorizedRegions(c.authorized(), hit);
                if (c.year().isAfter(PayrollLaw.LAST_PUBLISHED)
                        && c.wageInflation() != null
                        && c.wageInflation().compareTo(c.inflation()) != 0) {
                    hit.add("divergent wages");
                }
                if (c.cppElectedToStop() != null) {
                    hit.add("cpt30 election");
                }
                if (c.cppElectionRevoked() != null) {
                    hit.add("cpt30 revocation");
                }
                recordBirthBoundaryRegions(c.birthDate(), c.year(), hit);
                recordDeathBoundaryRegions(c.dateOfDeath(), c.year(), hit);
            }
            case EmployerYear(Employer e) -> {
                if (e.year().equals(PayrollLaw.FIRST_PUBLISHED)) {
                    hit.add("2025");
                }
                if (e.year().isAfter(PayrollLaw.LAST_PUBLISHED)
                        && e.wageInflation() != null
                        && e.wageInflation().compareTo(e.inflation()) != 0) {
                    hit.add("divergent wages");
                }
                String remitterType = PayrollYearModel.type(e.remitting(), e.year());
                if (PayrollYearModel.THRESHOLD_1_TYPE.equals(remitterType)
                        || PayrollYearModel.THRESHOLD_2_TYPE.equals(remitterType)) {
                    hit.add("accelerated remitter");
                }
                if (!e.healthTax().groups().isEmpty()) {
                    hit.add("ontario eht associated group");
                }
                if (e.remitting().ceasedBusiness() != null || e.healthTax().ceasedEstablishment() != null) {
                    hit.add("ceased business or establishment");
                }
                for (Employee emp : e.employees()) {
                    recordAuthorizedRegions(emp.authorized(), hit);
                    if (emp.cppElectedToStop() != null) {
                        hit.add("cpt30 election");
                    }
                    if (emp.cppElectionRevoked() != null) {
                        hit.add("cpt30 revocation");
                    }
                    if (!emp.notRecovered().isEmpty()) {
                        hit.add("short of cash or lapse");
                    }
                    recordBirthBoundaryRegions(emp.birthDate(), e.year(), hit);
                    recordDeathBoundaryRegions(emp.dateOfDeath(), e.year(), hit);
                    for (Paid p : emp.pays()) {
                        if (p.bonus().signum() > 0) {
                            hit.add(
                                    p.nonPeriodic() instanceof NonPeriodic.RetroactiveIncrease
                                            ? "retroactive increase"
                                            : "bonus");
                        }
                        if (p.benefits().compareTo(p.grossPay().add(p.arrears()).add(p.bonus())) > 0) {
                            hit.add("short of cash or lapse");
                        }
                    }
                }
            }
            case SelfEmployedReturn(PayrollReturnModel.SelfEmployedCase c) -> {
                if (c.year().equals(PayrollLaw.FIRST_PUBLISHED)) {
                    hit.add("2025");
                }
                boolean hasEmployment =
                        c.slips().stream().anyMatch(s -> s.pensionable().signum() > 0);
                boolean hasEmploymentOrDeducted = hasEmployment
                        || c.slips().stream()
                                .anyMatch(s ->
                                        s.cpp().signum() > 0 || s.secondCpp().signum() > 0);
                if (c.slips().stream().anyMatch(s -> s.eiNotDeducted().signum() > 0)) {
                    hit.add("self-employed ei not deducted");
                }
                if (c.selfEmployedEarnings().signum() <= 0) {
                    hit.add("self-employed loss or zero");
                } else if (!hasEmploymentOrDeducted) {
                    hit.add("schedule 8 part 4");
                } else {
                    hit.add("schedule 8 part 5");
                }
                if (hasEmployment) {
                    if (c.electedToStop() != null) {
                        hit.add("cpt30 election");
                    }
                    if (c.electionRevoked() != null) {
                        hit.add("cpt30 revocation");
                    }
                } else if (c.electedToStop() != null || c.electionRevoked() != null) {
                    hit.add("schedule 8 election or revocation");
                }
                recordBirthBoundaryRegions(c.birthDate(), c.year(), hit);
                recordDeathBoundaryRegions(c.dateOfDeath(), c.year(), hit);
            }
        }
        return hit;
    }

    private static void recordAuthorizedRegions(Authorized authorized, Set<String> hit) {
        if (authorized.childCare().signum() > 0) {
            hit.add("authorized child care");
        }
        if (authorized.support().signum() > 0) {
            hit.add("authorized support");
        }
        if (authorized.employmentExpenses().signum() > 0) {
            hit.add("authorized employment expenses");
        }
        if (authorized.commissionExpenses().signum() > 0) {
            hit.add("authorized commission expenses");
        }
        if (authorized.rrsp().signum() > 0) {
            hit.add("authorized rrsp");
        }
    }

    /** Birth-date day-1 and month-end boundaries at CPP transition ages (18, 65, 70) in {@code year}. */
    private static void recordBirthBoundaryRegions(@Nullable LocalDate birth, Year year, Set<String> hit) {
        if (birth == null) {
            return;
        }
        int age = year.getValue() - birth.getYear();
        if (age != 18 && age != 65 && age != 70) {
            return;
        }
        if (birth.getDayOfMonth() == 1) {
            hit.add("birth date day-1");
        }
        if (birth.getDayOfMonth() == birth.lengthOfMonth()) {
            hit.add("birth date month-end");
        }
    }

    /** Death-date day-1 and month-end boundaries for deaths occurring in {@code year}. */
    private static void recordDeathBoundaryRegions(@Nullable LocalDate death, Year year, Set<String> hit) {
        if (death == null || death.getYear() != year.getValue()) {
            return;
        }
        if (death.getDayOfMonth() == 1) {
            hit.add("death date day-1");
        }
        if (death.getDayOfMonth() == death.lengthOfMonth()) {
            hit.add("death date month-end");
        }
    }

    /** A request the calculator takes: a pay, or an employer's year. */
    sealed interface Request {
        List<String> differences();
    }

    record Pay(Case c) implements Request {
        @Override
        public List<String> differences() {
            return PayrollModelComparisonTest.differences(c);
        }
    }

    record EmployerYear(Employer e) implements Request {
        @Override
        public List<String> differences() {
            return PayrollModelComparisonTest.differences(e);
        }
    }

    record SelfEmployedReturn(PayrollReturnModel.SelfEmployedCase c) implements Request {
        @Override
        public List<String> differences() {
            return PayrollModelComparisonTest.differences(c);
        }
    }

    /**
     * Every kind of request, weighted: pays; employers' years in the years drawn (or {@code -Dspecification.year}'s
     * alone); employers' years in the first published, 2025, with T4127's two editions (a pay's federal rate by its
     * date); and self-employed returns (Schedule 8 Parts 4 and 5, CPP Act ss. 10 and 13).
     */
    @Provide
    static Arbitrary<Request> requests() {
        return Arbitraries.frequencyOf(
                Tuple.of(PAYS, PayrollDraws.pays().map(Pay::new)),
                Tuple.of(EMPLOYERS, employers().map(EmployerYear::new)),
                Tuple.of(
                        EMPLOYERS_IN_2025,
                        PayrollYearDraws.employers(PayrollLaw.FIRST_PUBLISHED).map(EmployerYear::new)),
                Tuple.of(SELF_EMPLOYED, selfEmployed().map(SelfEmployedReturn::new)));
    }

    /**
     * Self-employed returns: Schedule 8 Part 4 (no T4s) and Part 5 (1 or 2 T4s with varied deductions including
     * {@code eiPremiumsNotDeducted}), across turning 18, turning 70, death (earnings unprorated, maximums prorated),
     * disability, CPT30 / Schedule 8 elections and revocations, and day-1 / month-end birth and death dates.
     */
    static Arbitrary<PayrollReturnModel.SelfEmployedCase> selfEmployed() {
        Arbitrary<Year> years = Arbitraries.of(PayrollDraws.OFFERED);
        Arbitrary<BigDecimal> inflations = Arbitraries.bigDecimals()
                .between(new BigDecimal("-0.01"), new BigDecimal("0.06"))
                .ofScale(4);
        Arbitrary<Integer> ages = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.of(17, 18, 70, 71)),
                Tuple.of(3, Arbitraries.integers().between(65, 69)),
                Tuple.of(2, Arbitraries.integers().between(19, 64)));
        Arbitrary<Integer> birthMonths = Arbitraries.integers().between(1, 12);
        Arbitrary<Integer> slipCounts = Arbitraries.frequencyOf(
                Tuple.of(3, Arbitraries.just(0)), Tuple.of(3, Arbitraries.just(1)), Tuple.of(1, Arbitraries.just(2)));
        Arbitrary<BigDecimal> seEarnings = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(1, PayrollDraws.money(0, 10_000).map(BigDecimal::negate)),
                Tuple.of(4, PayrollDraws.money(0, 120_000)));
        return Combinators.combine(years, inflations, ages, birthMonths, slipCounts, seEarnings)
                .flatAs((year, inflation, age, birthMonth, slipCount, se) -> {
                    Arbitrary<LocalDate> births =
                            boundaryDayInMonth(year.minusYears(age).atMonth(birthMonth));
                    Arbitrary<List<PayrollReturnModel.Slip>> slips = slipCount == 0
                            ? Arbitraries.just(List.of())
                            : selfEmployedSlip().list().ofSize(slipCount);
                    Arbitrary<@Nullable LocalDate> deaths = Arbitraries.frequencyOf(
                            Tuple.of(3, Arbitraries.just((LocalDate) null)),
                            Tuple.of(
                                    1,
                                    Arbitraries.integers()
                                            .between(1, 12)
                                            .flatMap(m -> boundaryDayInMonth(year.atMonth(m)))));
                    Arbitrary<Set<Integer>> disabled = Arbitraries.frequencyOf(
                            Tuple.of(4, Arbitraries.just(Set.of())),
                            Tuple.of(
                                    1,
                                    Arbitraries.integers()
                                            .between(1, 12)
                                            .set()
                                            .ofMinSize(1)
                                            .ofMaxSize(6)));
                    return Combinators.combine(births, slips, deaths, disabled)
                            .flatAs((birth, slipList, death, disabledMonths) -> {
                                boolean hasEmployment = slipList.stream()
                                                .map(PayrollReturnModel.Slip::pensionable)
                                                .reduce(BigDecimal.ZERO, BigDecimal::add)
                                                .signum()
                                        > 0;
                                return electionChoice(year, birth, hasEmployment)
                                        .map(choice -> PayrollReturnModel.SelfEmployedCase.builder()
                                                .year(year)
                                                .inflation(inflation)
                                                .birthDate(birth)
                                                .dateOfDeath(death)
                                                .electedToStop(choice[0])
                                                .electionRevoked(choice[1])
                                                .disabledMonths(disabledMonths)
                                                .slips(slipList)
                                                .selfEmployedEarnings(se)
                                                .build());
                            });
                });
    }

    /** Day 1, month-end, or a mid-month/arbitrary day of {@code ym} (exercising CPT30 vs Schedule 8 boundaries). */
    private static Arbitrary<LocalDate> boundaryDayInMonth(YearMonth ym) {
        return Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(ym.atDay(1))),
                Tuple.of(2, Arbitraries.just(ym.atEndOfMonth())),
                Tuple.of(
                        1, Arbitraries.integers().between(1, ym.lengthOfMonth()).map(ym::atDay)));
    }

    private static Arbitrary<PayrollReturnModel.Slip> selfEmployedSlip() {
        Arbitrary<BigDecimal> insurable = Arbitraries.frequencyOf(
                Tuple.of(1, PayrollDraws.money(0, 2_500)), Tuple.of(4, PayrollDraws.money(0, 80_000)));
        Arbitrary<BigDecimal> eiNotDeducted = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)), Tuple.of(1, PayrollDraws.money(1, 500)));
        return Combinators.combine(
                        PayrollDraws.money(0, 100_000),
                        insurable,
                        PayrollDraws.money(0, 5_000),
                        PayrollDraws.money(0, 600),
                        PayrollDraws.money(0, 1_500),
                        eiNotDeducted)
                .as((pensionable, ins, cpp, secondCpp, ei, notDeducted) -> PayrollReturnModel.Slip.builder()
                        .pensionable(pensionable)
                        .insurable(ins)
                        .cpp(cpp)
                        .secondCpp(secondCpp)
                        .ei(ei)
                        .eiNotDeducted(notDeducted)
                        .build());
    }

    /** Valid CPT30 or Schedule 8 election/revocation month for {@code year}, or none. */
    private static Arbitrary<@Nullable YearMonth[]> electionChoice(Year year, LocalDate birth, boolean hasEmployment) {
        YearMonth earliest = hasEmployment
                ? YearMonth.from(birth.plusYears(65).plusDays(1))
                : YearMonth.from(birth.plusYears(65)).plusMonths(1);
        YearMonth latest =
                hasEmployment ? YearMonth.from(birth.plusYears(70).minusDays(1)) : YearMonth.from(birth.plusYears(70));
        YearMonth firstInYear = year.atMonth(1).isBefore(earliest) ? earliest : year.atMonth(1);
        YearMonth lastInYear = year.atMonth(12).isAfter(latest) ? latest : year.atMonth(12);
        var options = new ArrayList<@Nullable YearMonth[]>();
        options.add(new YearMonth[] {null, null});
        if (!firstInYear.isAfter(lastInYear)) {
            for (int m = firstInYear.getMonthValue(); m <= lastInYear.getMonthValue(); m++) {
                options.add(new YearMonth[] {year.atMonth(m), null});
                if (year.getValue() > earliest.getYear()) {
                    options.add(new YearMonth[] {null, year.atMonth(m)});
                }
            }
        }
        if (earliest.getYear() < year.getValue()) {
            options.add(new YearMonth[] {earliest, null});
        }
        return Arbitraries.of(options);
    }

    /** The years drawn, or {@code -Dspecification.year}'s alone. */
    static Arbitrary<Employer> employers() {
        String year = System.getProperty("specification.year");
        Year in = year == null ? null : Year.of(Integer.parseInt(year));
        return Arbitraries.frequencyOf(
                Tuple.of(2, PayrollYearDraws.employers(in)),
                Tuple.of(1, PayrollYearDraws.employers(in, e -> PayrollYearDraws.pastTheCash(e))));
    }

    /**
     * CPP Act s. 10(1), (1.1), (1.2) on a 2026 return with a salary: B $74,600, D $85,000, E $3,500, MCE $71,100.
     *
     * <p>Salary $50,000 (box 16 $2,766.75 = $46,500 × 5.95%, box 16A $0), self-employed earnings $80,000: (1) and (1.1)
     * on the lesser of $80,000 (the exemption all deducted) and $71,100 − $46,500 = $24,600: $2,435.40 base (9.9%),
     * $492.00 first additional (2%); (1.2) on ($80,000 to $85,000, over $74,600) $5,400 − $0 = $5,400: $432.00 (8%),
     * where Part 5's lines 33 to 42 give the $10,400 band the two reach together, $832.00. Payable $3,359.40.
     *
     * <p>Salary $80,000 (box 16 $4,230.45 = $71,100 × 5.95%, box 16A $216.00 = $5,400 × 4%), self-employed earnings
     * $80,000: (1) and (1.1) on $71,100 − $71,100 = $0; (1.2) on $5,400 − $216.00 ÷ 4% = $0: nothing, where lines 33 to
     * 42 give $10,400 − $5,400 = $5,000, $400.00.
     */
    @Test
    void selfEmployedBesideASalary() {
        var alongside = PayrollReturnModel.SelfEmployedCase.builder()
                .year(Year.of(2026))
                .inflation(BigDecimal.ZERO)
                .birthDate(LocalDate.parse("1986-06-15"))
                .electedToStop(null)
                .electionRevoked(null)
                .disabledMonths(Set.of())
                .selfEmployedEarnings(amount("80000"));
        var belowTheMaximum = alongside
                .slips(List.of(PayrollReturnModel.Slip.builder()
                        .pensionable(amount("50000"))
                        .insurable(amount("50000"))
                        .cpp(amount("2766.75"))
                        .secondCpp(BigDecimal.ZERO)
                        .ei(amount("815.00"))
                        .build()))
                .build();
        var aboveTheMaximum = alongside
                .slips(List.of(PayrollReturnModel.Slip.builder()
                        .pensionable(amount("80000"))
                        .insurable(amount("68900"))
                        .cpp(amount("4230.45"))
                        .secondCpp(amount("216.00"))
                        .ei(amount("1123.07"))
                        .build()))
                .build();

        var below = PayrollReturnModel.onReturn(belowTheMaximum);
        var above = PayrollReturnModel.onReturn(aboveTheMaximum);

        assertThat(List.of(
                        below.requiredBase(),
                        below.requiredFirst(),
                        below.requiredSecond(),
                        below.selfEmployedPayable()))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(amount("2435.40"), amount("492.00"), amount("432.00"), amount("3359.40"));
        assertThat(List.of(
                        above.requiredBase(),
                        above.requiredFirst(),
                        above.requiredSecond(),
                        above.selfEmployedPayable()))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        assertThat(differences(belowTheMaximum)).isEmpty();
        assertThat(differences(aboveTheMaximum)).isEmpty();
    }

    /** CPP Regulations s. 5(5), (7), alone and with a bonus. */
    @Test
    void periodExemptions() {
        var cases = new ArrayList<Case>();
        for (Frequency f : Frequency.values()) {
            BigDecimal exemption = PayrollLaw.PERIOD_EXEMPTION.get(f.pays);
            for (BigDecimal delta : cents(-1, 0, 1)) {
                for (String bonus : List.of("0", "500")) {
                    cases.add(base(f).grossPay(exemption.add(delta))
                            .bonus(new BigDecimal(bonus))
                            .build());
                }
            }
        }
        sweep(cases);
    }

    /** CPP Regulations ss. 5(8), 5.1(1), (3); SOR/97-33 s. 3(5). */
    @Test
    void maximums() {
        var cases = new ArrayList<Case>();
        for (Year year : years()) {
            for (Frequency f : List.of(Frequency.WEEKLY, Frequency.MONTHLY)) {
                var probe = base(f).year(year).grossPay(new BigDecimal("3000")).inflation(new BigDecimal("0.025"));
                var t = PayrollModel.tables(probe.build());
                BigDecimal maxCpp = PayrollModel.cents(t.maximumCpp(12));
                BigDecimal maxSecond = PayrollModel.cents(t.maximumSecondCpp(12));
                BigDecimal maxEi = t.maximumPremium();
                for (BigDecimal delta : cents(-1, 0, 1)) {
                    BigDecimal pay = new BigDecimal("3000");
                    BigDecimal c = PayrollModel.cents(pay.subtract(PayrollLaw.PERIOD_EXEMPTION.get(f.pays))
                            .multiply(t.cppRate()));
                    cases.add(probe.ytd(ytd().pensionable(pay.multiply(BigDecimal.TEN))
                                    .cpp(maxCpp.subtract(c).add(delta))
                                    .ei(maxEi.subtract(new BigDecimal("48.90")).add(delta))
                                    .build())
                            .build());
                    cases.add(probe.ytd(ytd().pensionable(t.ympe().subtract(pay).add(delta))
                                    .cpp(maxCpp)
                                    .ei(maxEi)
                                    .build())
                            .build());
                    cases.add(probe.ytd(ytd().pensionable(t.ympe().add(delta))
                                    .cpp(maxCpp)
                                    .secondCpp(maxSecond
                                            .subtract(new BigDecimal("120"))
                                            .add(delta))
                                    .ei(maxEi)
                                    .build())
                            .build());
                }
            }
        }
        sweep(cases);
    }

    /**
     * A year's pay a cent and a dollar either side of each threshold of the year's tables: the federal and Ontario
     * brackets, the BPAF's range, the health premium's steps and caps, the YMPE, YAMPE and maximum insurable earnings,
     * the Employer Health Tax's rate steps and $5,000,000, and Reg. 103(1)'s $5,000.
     */
    @Test
    void annualThresholds() {
        var cases = new ArrayList<Case>();
        for (Year year : years()) {
            var probe = base(Frequency.YEARLY).year(year).inflation(new BigDecimal("0.0275"));
            var t = PayrollModel.tables(probe.build());
            var thresholds = new ArrayList<BigDecimal>();
            thresholds.addAll(t.federalThresholds());
            thresholds.addAll(t.ontarioThresholds());
            Stream.of("20000", "25000", "36000", "38000", "48000", "48600", "72000", "72600", "200000", "200600")
                    .map(BigDecimal::new)
                    .forEach(thresholds::add);
            thresholds.addAll(List.of(t.ympe(), t.yampe(), t.maximumInsurableEarnings(), PayrollLaw.EHT_THRESHOLD));
            PayrollLaw.EHT_RATES.forEach(r -> thresholds.add(r.upTo()));
            for (BigDecimal threshold : thresholds) {
                for (BigDecimal delta : cents(-100, -1, 0, 1, 100)) {
                    cases.add(probe.grossPay(threshold.add(delta)).build());
                    cases.add(probe.frequency(Frequency.MONTHLY)
                            .grossPay(threshold.add(delta).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP))
                            .build());
                }
            }
        }
        sweep(cases);
    }

    /**
     * Inflation rates whose ratio less 1 falls on a half thousandth, up and down (ITA s. 117.1(1), Taxation Act, 2007
     * s. 23(3): "to the higher"), and on either side of one, over the projected years: every indexed amount, the YMPE's
     * floor at last year's (CPP Act s. 18(3)) and the EI maximum's fall (EI Act s. 4 has no floor), and Ontario's
     * indexed thresholds passing its fixed $150,000 (s. 6(1)'s bands then overlap).
     */
    @Test
    void indexing() {
        var cases = new ArrayList<Case>();
        for (Year year : years()) {
            for (String rate :
                    List.of("0.0125", "-0.0125", "0.0005", "-0.0005", "0.012499", "-0.012501", "0.06", "-0.02")) {
                for (String annual : List.of("30000", "75000", "160000", "260000", "2000000")) {
                    cases.add(base(Frequency.MONTHLY)
                            .year(year)
                            .inflation(new BigDecimal(rate))
                            .grossPay(new BigDecimal(annual).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP))
                            .dependants(1)
                            .build());
                }
            }
        }
        sweep(cases);
    }

    /** A bonus whose year is a cent either side of the flat rates' $5,000 (Reg. 103(1); T4127's 15%). */
    @Test
    void flatRates() {
        var cases = new ArrayList<Case>();
        for (Frequency f : List.of(Frequency.MONTHLY, Frequency.BIWEEKLY)) {
            for (String regular : List.of("0", "100", "300")) {
                BigDecimal annual = new BigDecimal(regular).multiply(BigDecimal.valueOf(f.pays));
                for (BigDecimal delta : cents(-1, 0, 1, 2000)) {
                    BigDecimal bonus =
                            new BigDecimal("5000").subtract(annual).add(delta).max(new BigDecimal("1"));
                    cases.add(base(f).grossPay(new BigDecimal(regular))
                            .bonus(bonus)
                            .build());
                    cases.add(base(f).grossPay(new BigDecimal(regular))
                            .bonus(bonus)
                            .ytd(ytd().remuneration(BigDecimal.ZERO).build())
                            .build());
                }
            }
        }
        sweep(cases);
    }

    /**
     * Born in each month, reaching 18 or 70 in the year, paid on each frequency with a pay date in each month: the
     * CPP months (CPP Act ss. 2(2), 12(1)(a), (d), 17(a)) from the birth date and given.
     */
    @Test
    void birthdays() {
        var cases = new ArrayList<Case>();
        for (int age : List.of(17, 18, 19, 69, 70, 71)) {
            for (int month = 1; month <= 12; month++) {
                LocalDate birth = LocalDate.of(2026 - age, month, 15);
                for (Frequency f : List.of(Frequency.WEEKLY, Frequency.BIWEEKLY, Frequency.MONTHLY)) {
                    for (int payMonth : List.of(1, month, Math.min(12, month + 1))) {
                        cases.add(base(f).age(null)
                                .birthDate(birth)
                                .payDate(LocalDate.of(2026, payMonth, 10))
                                .grossPay(new BigDecimal("4100"))
                                .build());
                    }
                    cases.add(base(f).age(null)
                            .birthDate(birth)
                            .grossPay(new BigDecimal("4100"))
                            .build());
                }
            }
        }
        sweep(cases);
    }

    /**
     * Schedule I as typed: each pay period's subparagraphs follow on to the cent and each is a whole number of its
     * increments, so every payment from the first range to the last falls in exactly one range.
     */
    @Test
    void scheduleIAsTyped() {
        var failures = new ArrayList<String>();
        PayrollLaw.SCHEDULE_I.forEach((period, ranges) -> {
            for (int i = 0; i < ranges.size(); i++) {
                var r = ranges.get(i);
                BigDecimal width = r.upTo().add(new BigDecimal("0.01")).subtract(r.from());
                if (width.remainder(r.increment()).signum() != 0) {
                    failures.add(period + " " + r + ": not whole ranges");
                }
                if (i > 0
                        && ranges.get(i - 1).upTo().add(new BigDecimal("0.01")).compareTo(r.from()) != 0) {
                    failures.add(period + " " + r + ": doesn't follow on");
                }
            }
        });
        assertThat(failures).isEmpty();
    }

    /**
     * Line 30000 at an exact half cent (seed 4482685378963912487 under -Plong-running, then 2027 at -0.4434%
     * inflation), worked from s. 118(1.1) before the engine ran, and again on 2027's published amounts (2026-12-16,
     * the pay and the pensionable months moved to reach the half cent again): $117,434.52 semi-annually with $192.29
     * of benefits and 5 pensionable months, the T4's $235,253.62 less the enhanced contributions' $483.33 (1% of
     * $30,500 and 4% of $4,458.34), line 23600 $234,770.29. B = C − D × E, E unrounded: 16,879 − 1,665 × (234,770.29 −
     * 186,157) ÷ (265,203 − 186,157) = 16,879 − 1,023.975 = 15,855.025, written 15,855.03. Line 35000: 14% ×
     * (15,855.03 + 1,448.75 + 1,161.12 + 1,540) = 2,800.686, 2,800.69 (2,800.68 with the half cent down); Part A's
     * 51,990.97 less it, line 42000 49,190.28; with ON428's 31,180.04, line 43500 80,370.32. Withheld (s. 106(1), the
     * year as paid and listed, the owner, 2026-12-16): CPP's months are January to May, so July's pay is no
     * contributory salary and wages (CPP Act s. 12(1)) and deducts no enhanced CPP (s. 100(3)(e)), nor bears the CPP
     * credit (ITA s. 118.7). January's year: its payment, $117,626.81 less its $483.33 enhanced CPP, $117,143.48, and
     * July's at its rate, $117,626.81, $234,770.29 (taking July's as January's, $234,286.96, before 2026-12-16's
     * round two); its pensionable earnings January's alone, the base CPP still the 5 months' maximum, $1,448.75: the
     * tax as the return's, Part A $51,990.97 less 14% × (15,855.03 + 1,448.75 + 1,161.12 + 1,540) = $49,190.284, ×
     * $117,143.48 ÷ $234,770.29 = $24,544.51. July's year the same, January's as paid and its own: × $117,626.81, $24,645.78.
     * With T4127's provincial $15,540.35 and $15,696.65, the T4's 80,427.29: 56.97 refunded. Both sides agree, the
     * model multiplying before it divides.
     */
    @Test
    void theBasicPersonalAmountAtAHalfCent() {
        Case c = base(Frequency.SEMI_ANNUALLY)
                .year(Year.of(2027))
                .inflation(new BigDecimal("-0.004434"))
                .grossPay(new BigDecimal("117434.52"))
                .benefits(new BigDecimal("192.29"))
                .authorizedPaysLeft(1)
                .age(null)
                .birthDate(LocalDate.parse("2013-12-15"))
                .pensionableMonths(5)
                .build();
        assertThat(PayrollEngine.calculateYear(PayrollDraws.employer(c)))
                .containsEntry("employees[0].t1.totalPayable", "80370.32")
                .containsEntry("employees[0].t4.incomeTaxDeducted", "80427.29")
                .containsEntry("employees[0].t1.refund", "56.97");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * Reg. 103(3) by hand: $1,000 weekly, raised from $900, paid $1,000 for the 10 weeks before, after $22,500 paid
     * (so the year is over s. 103(1)'s $5,000: a pay given alone is its year's only pay). The new rate as s.
     * 100(3) deems it, $1,000 less the first additional share of s. 5(2)'s ($1,000 − $67.30) × 5.95% = $55.50, $9.33:
     * $990.67, in Schedule I s. 1(b)'s range with mid-point $988; × 52 = $51,376; s. 117(2)'s 14% $7,192.64 less 14% ×
     * (s. 2's mid-point $15,537, EI $837.4288, base CPP ($51,376 − $3,500) × 4.95% = $2,369.862) = $4,568.4393; ÷ 52,
     * $87.85. The previous rate, $900 less $8.33 (of $49.55): $891.67, mid-point $894; $46,488; $6,508.32 less 14% ×
     * ($15,537 + $757.7544 + $2,127.906) = $3,929.1475; ÷ 52, $75.55. ($87.85 − $75.55) × 10 = $123.00. As a bonus, s.
     * 103(2) would give another figure: the kinds differ.
     */
    @Test
    void retroactiveIncreaseByHand() {
        Case retroactive = base(Frequency.WEEKLY)
                .grossPay(new BigDecimal("1000"))
                .bonus(new BigDecimal("1000"))
                .nonPeriodic(new NonPeriodic.RetroactiveIncrease(new BigDecimal("900"), 10))
                .ytd(ytd().remuneration(new BigDecimal("22500"))
                        .pensionable(new BigDecimal("22500"))
                        .cpp(new BigDecimal("1238.75"))
                        .ei(new BigDecimal("366.75"))
                        .build())
                .build();
        Case bonus = retroactive.toBuilder().nonPeriodic(NonPeriodic.BONUS).build();
        assertThat(PayrollModel.pay(retroactive).federalBonusTax()).isEqualByComparingTo("123.00");
        assertThat(PayrollModel.pay(bonus).federalBonusTax()).isNotEqualByComparingTo("123.00");
    }

    /**
     * Reg. 103(3) beside a lapse's benefit: the same increase, after the same $22,500, paid with $50 of an earlier
     * payment's CPP never recovered. The benefit is no rate of remuneration, new or previous ("the amount determined
     * under section 102 in respect of the new rate ... minus ... the previous rate"), paid once with this pay: both
     * rates are those above, $990.67 and $891.67, the new rate's CPP on its $1,000 alone, so ($87.85 − $75.55) × 10 =
     * $123.00 again, while the pay's own s. 102 amount takes the benefit.
     */
    @Test
    void retroactiveIncreaseBesideALapsesBenefit() {
        Case retroactive = base(Frequency.WEEKLY)
                .grossPay(new BigDecimal("1000"))
                .bonus(new BigDecimal("1000"))
                .nonPeriodic(new NonPeriodic.RetroactiveIncrease(new BigDecimal("900"), 10))
                .ytd(ytd().remuneration(new BigDecimal("22500"))
                        .pensionable(new BigDecimal("22500"))
                        .cpp(new BigDecimal("1238.75"))
                        .ei(new BigDecimal("366.75"))
                        .build())
                .build();
        Case lapsing = retroactive.toBuilder()
                .benefits(new BigDecimal("50"))
                .lapsedBenefit(new BigDecimal("50"))
                .build();
        assertThat(PayrollModel.pay(lapsing).federalBonusTax()).isEqualByComparingTo("123.00");
        assertThat(PayrollModel.pay(lapsing).tax().federalPerPay())
                .isGreaterThan(PayrollModel.pay(retroactive).tax().federalPerPay());
    }

    /**
     * Reg. 103(3) beside arrears, worked from the provisions before the model ran: weekly, 2026, $1,000 a week raised
     * from $900 for 10 weeks ($1,000 of increase) paid with $900 of an earlier week's pay missed then, $22,500 of
     * pensionable pay to date (so the year is over s. 103(1)'s $5,000). Each rate is a week's pay at it, and the
     * arrears, paid once, are neither: the new rate is $1,000 less the first additional share of s. 5(2)'s ($1,000 −
     * $67.30) × 5.95% = $55.50 (CPP Regulations s. 5(3)'s $900 × 5.95% = $53.55 on the arrears is theirs), $9.33:
     * $990.67, Schedule I mid-point $988, × 52 = $51,376; 14% is $7,192.64, less 14% × ($15,537 + EI $837.4288 + base
     * CPP $2,369.862) = $4,568.4393; ÷ 52 = $87.8546, $87.85 (s. 102(1)(i)'s five cents). The previous rate, $900 less
     * $8.33 (of ($900 − $67.30) × 5.95% = $49.55): $891.67, mid-point $894, $46,488; $6,508.32 less 14% × ($15,537 +
     * $757.7544 + $2,127.906) = $3,929.1475; ÷ 52 = $75.5605, $75.55. ($87.85 − $75.55) × 10 = $123.00, as with no
     * arrears; s. 102(1) withholds on the arrears with the pay.
     */
    @Test
    void retroactiveIncreaseBesideArrears() {
        Case retroactive = base(Frequency.WEEKLY)
                .grossPay(new BigDecimal("1000"))
                .bonus(new BigDecimal("1000"))
                .nonPeriodic(new NonPeriodic.RetroactiveIncrease(new BigDecimal("900"), 10))
                .ytd(ytd().remuneration(new BigDecimal("22500"))
                        .pensionable(new BigDecimal("22500"))
                        .cpp(new BigDecimal("1238.75"))
                        .ei(new BigDecimal("366.75"))
                        .build())
                .build();
        Case withArrears =
                retroactive.toBuilder().arrears(new BigDecimal("900")).build();
        assertThat(PayrollModel.pay(withArrears).federalBonusTax()).isEqualByComparingTo("123.00");
        assertThat(PayrollModel.pay(retroactive).federalBonusTax()).isEqualByComparingTo("123.00");
        assertThat(PayrollModel.pay(withArrears).tax().federalPerPay())
                .isGreaterThan(PayrollModel.pay(retroactive).tax().federalPerPay());
    }

    /**
     * Reg. 103(3)'s two rates alike, each a pay period's pay at its rate, never this payment (worked by hand, from a
     * 20,000-case comparison's try, moved from August 6 to the year's first pay so that its 25 later pays are listed
     * after it): biweekly 2026, age 24, a TD1 claim of $15,434.24, $12,564.97 and $375.75 of taxable benefits on
     * January 8 with a $2,190.68 increase from $11,469.63 for 2 periods, the employer stating it deducted none of the
     * pay's $896.28 of CPP, and an earlier pay's $66.80 lapsing into a benefit with it (another's $19.52 of second
     * additional CPP recovered). The new rate, $12,940.72, less the first additional share of what s. 5(2) would deduct
     * from a period's only payment of it, ($12,940.72 − $134.61) × 5.95% = $761.96, $128.06: $12,812.66 (not the nil
     * this payment had deducted). The previous, $11,845.38, less the share of ($11,845.38 − $134.61) × 5.95% = $696.79,
     * $117.11: $11,728.27. Both past Schedule I, so s. 106(1)(b) on the year: this payment as s. 100(3) left it,
     * $13,007.52 less the $19.52 recovered, $12,988.00, the increase $2,190.68 and the 25 pays listed after it at
     * $12,812.66, $335,495.18; its tax, s. 117(2) on it $84,689.4594 less 14% × ($15,434.24 + CPP and EI at their
     * maximums $3,519.45 and $1,123.07 + $1,501) = $81,668.573. The new rate's proportion $3,118.9469, $3,118.95; the
     * previous's $2,854.9772, $2,854.98; × 2 = $527.94.
     */
    @Test
    void retroactiveIncreaseRatesAsTheirOwnPeriodsPay() {
        Employer drawn = PayrollDraws.employer(base(Frequency.BIWEEKLY)
                .grossPay(new BigDecimal("12564.97"))
                .benefits(new BigDecimal("375.75"))
                .bonus(new BigDecimal("2190.68"))
                .nonPeriodic(new NonPeriodic.RetroactiveIncrease(new BigDecimal("11469.63"), 2))
                .age(24)
                .federalClaim(new BigDecimal("15434.24"))
                .dependants(2)
                .payDate(LocalDate.parse("2026-01-08"))
                .cppNotDeducted(new BigDecimal("896.28"))
                .build());
        Employee employee = drawn.employees().getFirst().toBuilder()
                .deductionsNotRecovered(List.of(
                        new PayrollYearModel.NotRecovered(
                                LocalDate.parse("2025-01-08"),
                                new BigDecimal("19.52"),
                                new BigDecimal("130.08"),
                                null,
                                new BigDecimal("19.52")),
                        new PayrollYearModel.NotRecovered(
                                LocalDate.parse("2025-01-07"),
                                new BigDecimal("32.43"),
                                new BigDecimal("34.37"),
                                null,
                                BigDecimal.ZERO)))
                .build();
        Employer e = drawn.toBuilder().employees(List.of(employee)).build();
        PayrollModel.Pay pay = payOfTheEmployee(e, 0);
        assertThat(pay.federal().regular().remuneration()).isEqualByComparingTo("335495.18");
        assertThat(pay.federal().regular().annualTax()).isEqualByComparingTo("81668.573");
        assertThat(pay.federalBonusTax()).isEqualByComparingTo("527.94");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * An undated weekly year whose CPP months are its last two (18, two months given), a retroactive increase with its
     * first pay: the year's pays from January deduct no CPP until November, and a year of the pay is over Reg.
     * 103(1)'s $5,000, so s. 103(3) withholds on the increase, not the 10%.
     */
    @Test
    void undatedPayFromALateCppMonth() {
        sweep(List.of(base(Frequency.WEEKLY)
                .grossPay(new BigDecimal("405.18"))
                .bonus(new BigDecimal("228.78"))
                .nonPeriodic(new NonPeriodic.RetroactiveIncrease(new BigDecimal("162.76"), 9))
                .rpp(new BigDecimal("31.27"))
                .age(18)
                .pensionableMonths(2)
                .dependants(1)
                .additionalTax(new BigDecimal("53.55"))
                .build()));
    }

    /**
     * s. 106(1) on a quarterly $100 that $2,000 of support leaves below nil (s. 100(3)(d)): nothing is withheld from
     * it, and a $60,000 bonus's s. 103(2) amount is s. 106(1)'s on the assumed pay less that nil.
     */
    @Test
    void aPaymentBelowNilWithholdsNothing() {
        Case regular = base(Frequency.QUARTERLY)
                .grossPay(new BigDecimal("100"))
                .support(new BigDecimal("2000"))
                .build();
        sweep(List.of(
                regular, regular.toBuilder().bonus(new BigDecimal("60000")).build()));
        assertThat(PayrollModel.pay(regular).tax().federalPerPay()).isEqualByComparingTo("0");
    }

    /**
     * s. 106(1)'s expected remuneration reads the year's later pays each as s. 100(3) deems it, the enhanced CPP
     * deducted from it; each later pay period is its own period's payment, so its own A and B (CPP Regulations s.
     * 5(2)), never a later payment of this pay's period. Semi-annual, 2026, $1,507.91 then $1,750 paid June 22, and
     * December 22's pay listed after (worked by hand): the first deducts no CPP (under the $1,750 exemption), deemed
     * $1,507.91; this one deducts s. 5(2)'s period figure on $3,257.91, ($3,257.91 − $1,750) × 5.95% = $89.72, less
     * nil, its enhanced part $15.08, deemed $1,734.92; December's, one payment of the period's $3,257.91 with the whole
     * exemption, the same $89.72 and $15.08, deemed $3,242.83. The year: $6,485.66 (first found at try 1705 of a
     * 2,000-case comparison, seed 1382630150940206735, when each other pay was taken at this payment's $1,750 alone).
     * At the first payment the later period is December's alone, the $1,750 being a later payment of its own period:
     * $1,507.91 and December at its rate, $3,015.82 (the model had $4,523.73, each later payment another period).
     */
    @Test
    void theYearsOtherPaysAreEachTheirOwnPeriods() {
        Employer drawn = PayrollDraws.employer(base(Frequency.SEMI_ANNUALLY)
                .grossPay(new BigDecimal("1750"))
                .payDate(LocalDate.parse("2026-06-22"))
                .build());
        Employee employee = drawn.employees().getFirst();
        var pays = new ArrayList<>(employee.pays());
        assertThat(pays).hasSize(2);
        pays.addFirst(
                pays.getFirst().toBuilder().grossPay(new BigDecimal("1507.91")).build());
        Employer e = drawn.toBuilder()
                .employees(List.of(employee.toBuilder().pays(pays).build()))
                .build();
        assertThat(payOfTheEmployee(e, 0).federal().regular().remuneration()).isEqualByComparingTo("3015.82");
        assertThat(payOfTheEmployee(e, 1).federal().regular().remuneration()).isEqualByComparingTo("6485.66");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * s. 106(1)'s year for a later payment of a pay period, worked from the provisions before the model ran:
     * semi-annual, 2026, age 40, $20,000 then $35,000 paid June 30, nothing before, December 30's pay listed after. The
     * period is the unit (s. 102(1)(c), s. 106(1)(b)), so the year is the period's earlier payment as paid, this one,
     * and the later period at the period's $55,000. The first payment: CPP Regulations s. 5(2)'s ($20,000 − $1,750) ×
     * 5.95% = $1,085.88, its first additional share $182.50 (s. 100(3)(e)), $19,817.50. This one: s. 5(2)'s period
     * figure on $55,000, $3,168.38, less $1,085.88, $2,082.50, its share $350.00, $34,650.00. The other period (the
     * convention: one $55,000 payment on the year to date before the period's first): $3,168.38, its share $532.50,
     * $54,467.50. The aggregate $108,935.00 (December's own figures, worked as given, aren't this payment's to read).
     * The tax expected on it: s. 117(2)'s 14% × $58,523 + 20.5% × $50,412 = $18,527.68, less 14% × (the basic personal
     * amount $16,452, base CPP ($110,000 − $3,500) × 4.95% at most $3,519.45, EI $110,000 × 1.63% at most $1,123.07,
     * the Canada employment amount $1,501) = $3,163.3728: $15,364.3072. This payment's proportion, $34,650 ×
     * $15,364.3072 ÷ $108,935 = $4,887.0725, $4,887.07 (each other period at $35,000 alone, $70,000, gave another
     * figure). At the first payment, the period's later payment is no later period: the year is its own $19,817.50 and
     * December's period at its rate, $39,635.00 (the model had $59,452.50, June's $35,000 counted as another period).
     */
    @Test
    void aLaterPaymentOfAPeriodExpectsThePeriodsWholePay() {
        Employer drawn = PayrollDraws.employer(base(Frequency.SEMI_ANNUALLY)
                .grossPay(new BigDecimal("35000"))
                .payDate(LocalDate.parse("2026-06-30"))
                .build());
        Employee employee = drawn.employees().getFirst();
        var pays = new ArrayList<>(employee.pays());
        assertThat(pays).hasSize(2);
        pays.addFirst(
                pays.getFirst().toBuilder().grossPay(new BigDecimal("20000")).build());
        Employer e = drawn.toBuilder()
                .employees(List.of(employee.toBuilder().pays(pays).build()))
                .build();
        var worked = PayrollYearModel.calculate(e).employees().getFirst().pays();
        assertThat(worked.getFirst().pay().federal().deemedRegular()).isEqualByComparingTo("19817.50");
        assertThat(worked.getFirst().pay().federal().regular().remuneration()).isEqualByComparingTo("39635.00");
        PayrollModel.Pay second = worked.get(1).pay();
        assertThat(second.federal().deemedRegular()).isEqualByComparingTo("34650.00");
        assertThat(second.federal().regular().remuneration()).isEqualByComparingTo("108935.00");
        assertThat(second.federal().regular().annualTax()).isEqualByComparingTo("15364.3072");
        assertThat(second.tax().federalPerPay()).isEqualByComparingTo("4887.07");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * CPP Regulations s. 5(3) on a payment off a pay day, worked before the model ran: none of it is "ordinary
     * remuneration" (s. 3), so its "portion ... that is not a qualifying payment of remuneration" (s. 5(1), (3)) is the
     * whole of it, one product rounded once: $10 of salary and a $10 bonus, $20 × 5.95% = $1.19, where each rounded
     * alone ($0.595, $0.60) gives $1.20 (tries 1634 and 1796 of a 2,000-case comparison, seed 3438005891645019605: the
     * engine a cent apart).
     */
    @Test
    void aPaymentOffAPayDayIsOnePortion() {
        Employer drawn = PayrollDraws.employer(base(Frequency.MONTHLY)
                .grossPay(BigDecimal.TEN)
                .bonus(BigDecimal.TEN)
                .payDate(LocalDate.parse("2026-03-20"))
                .build());
        Employee employee = drawn.employees().getFirst();
        var pays = new ArrayList<>(employee.pays());
        pays.set(0, pays.getFirst().toBuilder().notOnPayDay(true).build());
        Employer e = drawn.toBuilder()
                .employees(List.of(employee.toBuilder().pays(pays).build()))
                .build();
        assertThat(PayrollYearModel.calculate(e)
                        .employees()
                        .getFirst()
                        .pays()
                        .getFirst()
                        .pay()
                        .cpp())
                .isEqualByComparingTo("1.19");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * s. 106(1)'s expected remuneration below nil at a half cent: $100 semi-monthly for ten months (20 pays, no CPP at
     * 73, exempt from EI) less $1,000.01 of authorized deductions over the year's last 8 pays, annualized $2,500.025
     * (ITA s. 153(1.1)): $2,000 − $2,500.025 = −$500.025, written −$500.03 as every response figure is, its half cent
     * away from nil (the model had rounded it to the higher, −$500.02; try 3818 of the 20,000-case comparison).
     */
    @Test
    void anExpectedRemunerationBelowNilAtAHalfCent() {
        Case c = base(Frequency.SEMI_MONTHLY_FOR_TEN_MONTHS)
                .grossPay(new BigDecimal("100"))
                .authorized(Authorized.ofSupport(new BigDecimal("1000.01")))
                .authorizedPaysLeft(8)
                .age(73)
                .eiExempt(true)
                .build();
        assertThat(PayrollEngine.calculateYear(PayrollDraws.employer(c)))
                .containsEntry("employees[0].pays[0].tax.expectedRemuneration", "-500.03");
        assertThat(differences(c)).isEmpty();
    }

    /**
     * s. 103(2)'s assumed remuneration exactly at a Schedule I range's start: $3,000 semi-monthly less s. 100(3.1)'s
     * share of a $50 northern deduction, with a $6,122 bonus ÷ 24, is $3,253.00, the range from $3,253 (mid-point
     * $3,266), where at DECIMAL64 it was $3,252.99999999999967, the range below.
     */
    @Test
    void anAssumedPayAtARangesStart() {
        Case c = base(Frequency.SEMI_MONTHLY)
                .grossPay(new BigDecimal("3000"))
                .northern(new BigDecimal("50"))
                .bonus(new BigDecimal("6122"))
                .age(75)
                .build();
        var assumed = new PayrollModel.PeriodPayment(
                        new BigDecimal("72000").subtract(new BigDecimal("50")), BigDecimal.valueOf(24))
                .withBonus(new BigDecimal("6122"));
        assertThat(PayrollModel.midpoint(requireNonNull(PayrollModel.scheduleI(Frequency.SEMI_MONTHLY)), assumed))
                .isEqualByComparingTo("3266");
        sweep(List.of(c));
    }

    /**
     * s. 106(1)'s expected tax on the basic personal amount as line 30000 writes it, to the cent: a bonus's s. 103(2)
     * amount is a per-pay difference × the pays, so a fraction of a cent in the expected tax turned a pay's cent and
     * twelve cents of the bonus (May's $1,073.13 on $22,614.11 monthly, 2025: $207.72 against $207.84).
     */
    @Test
    void bonusOnTheBasicPersonalAmountAsWritten() {
        var pays = new ArrayList<Paid>();
        for (int m = 1; m <= 12; m++) {
            pays.add(Paid.builder()
                    .date(LocalDate.of(2025, m, 21))
                    .grossPay(new BigDecimal("22614.11"))
                    .arrears(BigDecimal.ZERO)
                    .benefits(BigDecimal.ZERO)
                    .bonus(m == 4 ? new BigDecimal("1822.02") : m == 5 ? new BigDecimal("1073.13") : BigDecimal.ZERO)
                    .nonPeriodic(NonPeriodic.BONUS)
                    .rpp(new BigDecimal("1772.94"))
                    .bonusRpp(m == 5 ? new BigDecimal("112.67") : BigDecimal.ZERO)
                    .support(new BigDecimal("612.84"))
                    .unionDues(BigDecimal.ZERO)
                    .owedAtDeath(false)
                    .build());
        }
        var e = Employer.builder()
                .year(Year.of(2025))
                .inflation(new BigDecimal("0.029310"))
                .employees(List.of(Employee.builder()
                        .frequency(Frequency.MONTHLY)
                        .birthDate(LocalDate.parse("1991-03-16"))
                        .disabledMonths(Set.of())
                        .additionalTax(new BigDecimal("38.98"))
                        .northern(BigDecimal.ZERO)
                        .authorized(Authorized.NONE)
                        .pays(pays)
                        .build()))
                .remitting(Remitting.builder()
                        .compliant(true)
                        .associatedMonthly(Map.of())
                        .build())
                .healthTax(HealthTax.builder()
                        .eligible(true)
                        .groups(List.of())
                        .otherPaid(List.of())
                        .build())
                .build();
        assertThat(differences(e)).isEmpty();
    }

    /**
     * O. Reg. 138/17 s. 2(1)'s "such amount, if any": a bonus nearly all into a plan adds less to A than its CPP and EI
     * add to the credits, so T4127's TB for Ontario is below nil, and nothing is withheld from it; the federal part
     * ($57.20) and the regular pay's stand (February 9, 2025: $107.90). Its $9,686.36 of cash bears the tax, CPP, EI
     * and F whole, and of F3's $8,994.58 only $8,585.58 (the most that fits with its own tax), $409.00 not deducted.
     */
    @Test
    void aBonusWhoseOntarioTaxIsBelowNilWithholdsNothing() {
        String[][] rows = {
            {"2025-01-05", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-01-12", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-01-19", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-01-26", "0", "0", "1411.88", "0", "0"},
            {"2025-02-02", "604.59", "318.34", "1400.05", "36.42", "0"},
            {"2025-02-09", "604.59", "318.34", "9081.77", "36.42", "8994.58"},
            {"2025-02-16", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-02-23", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-03-02", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-03-09", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-03-16", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-03-23", "604.59", "318.34", "1857.11", "36.42", "0"},
            {"2025-03-30", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-04-06", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-04-13", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-04-20", "604.59", "318.34", "7002.05", "36.42", "0"},
            {"2025-04-27", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-05-04", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-05-11", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-05-18", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-05-25", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-06-01", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-06-08", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-06-15", "604.59", "318.34", "0", "36.42", "0"},
            {"2025-06-22", "604.59", "318.34", "0", "36.42", "0"},
        };
        var pays = new ArrayList<Paid>();
        for (String[] r : rows) {
            pays.add(Paid.builder()
                    .date(LocalDate.parse(r[0]))
                    .grossPay(amount(r[1]))
                    .arrears(BigDecimal.ZERO)
                    .benefits(amount(r[2]))
                    .bonus(amount(r[3]))
                    .nonPeriodic(NonPeriodic.BONUS)
                    .rpp(amount(r[4]))
                    .bonusRpp(amount(r[5]))
                    .support(BigDecimal.ZERO)
                    .unionDues(BigDecimal.ZERO)
                    .owedAtDeath(false)
                    .build());
        }
        var e = Employer.builder()
                .year(Year.of(2025))
                .inflation(amount("0.036027"))
                .employees(List.of(Employee.builder()
                        .frequency(Frequency.WEEKLY)
                        .birthDate(LocalDate.parse("2007-01-18"))
                        .disabledMonths(Set.of())
                        .federalClaim(amount("983.96"))
                        .additionalTax(BigDecimal.ZERO)
                        .northern(BigDecimal.ZERO)
                        .authorized(Authorized.NONE)
                        .yearToDate(Opening.builder()
                                .factors(new YearToDate(
                                        amount("67487.08"),
                                        amount("67265.31"),
                                        amount("2356.30"),
                                        amount("120.96"),
                                        amount("805.19"),
                                        amount("4329.81"),
                                        amount("150.17"),
                                        amount("2131.49"),
                                        null,
                                        null,
                                        null,
                                        null,
                                        BigDecimal.ZERO))
                                .incomeTax(amount("15819.46"))
                                .build())
                        .pays(pays)
                        .build()))
                .remitting(Remitting.builder()
                        .compliant(true)
                        .associatedMonthly(Map.of())
                        .build())
                .healthTax(HealthTax.builder()
                        .eligible(true)
                        .groups(List.of())
                        .otherPaid(List.of())
                        .build())
                .build();
        assertThat(differences(e)).isEmpty();
    }

    /**
     * An opening year to date's earlier bonuses without what CPP they bore stay left out through a pay that deducts no
     * CPP, the next that does taking them at the year's rates: turning 18 on February 19, 2029, February's pay deducts
     * none (CPP Act s. 12(1)'s months after the 18th birthday), March's reads the opening's $4,256.35 of bonuses at the
     * rates, February's bonus with them: the year's earlier bonuses nearly all into a plan, (B1 − F4 − F5BYTD) is the
     * CPP and EI they bore ($544.63 of March's bonus; carried as February's nil, $542.92).
     */
    @Test
    void earlierBonusesLeftOutThroughAPayWithoutCpp() {
        var pays = new ArrayList<Paid>();
        for (int m = 2; m <= 3; m++) {
            pays.add(Paid.builder()
                    .date(LocalDate.of(2029, m, 25))
                    .grossPay(amount("4800.00"))
                    .arrears(BigDecimal.ZERO)
                    .benefits(BigDecimal.ZERO)
                    .bonus(amount(m == 2 ? "1200.00" : "2500.00"))
                    .nonPeriodic(NonPeriodic.BONUS)
                    .rpp(BigDecimal.ZERO)
                    .bonusRpp(amount(m == 2 ? "1150.00" : "0"))
                    .support(BigDecimal.ZERO)
                    .unionDues(BigDecimal.ZERO)
                    .owedAtDeath(false)
                    .build());
        }
        var e = Employer.builder()
                .year(Year.of(2029))
                .inflation(amount("0.02"))
                .employees(List.of(Employee.builder()
                        .frequency(Frequency.MONTHLY)
                        .birthDate(LocalDate.parse("2011-02-19"))
                        .disabledMonths(Set.of())
                        .additionalTax(BigDecimal.ZERO)
                        .northern(BigDecimal.ZERO)
                        .authorized(Authorized.NONE)
                        .yearToDate(Opening.builder()
                                .factors(new YearToDate(
                                        amount("9056.35"),
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO,
                                        amount("145.00"),
                                        amount("4256.35"),
                                        BigDecimal.ZERO,
                                        amount("4200.00"),
                                        amount("4800.00"),
                                        null,
                                        null,
                                        null,
                                        BigDecimal.ZERO))
                                .incomeTax(amount("1500.00"))
                                .build())
                        .pays(pays)
                        .build()))
                .remitting(Remitting.builder()
                        .compliant(true)
                        .associatedMonthly(Map.of())
                        .build())
                .healthTax(HealthTax.builder()
                        .eligible(true)
                        .groups(List.of())
                        .otherPaid(List.of())
                        .build())
                .build();
        assertThat(differences(e)).isEmpty();
    }

    /**
     * Reg. 103(2) reads "the amount of regular remuneration paid ... in the pay period in which the [bonus] is paid",
     * not the remuneration paid with it, so a bonus paid on June 28 after June 25's pay of the same monthly period is
     * withheld on as if paid with that pay: its federal part is s. 102 on June's $6,000 less its $300 RPP contribution
     * and $40 dues (s. 100(3)(a), (b)) with the bonus less its $2,000 RRSP contribution (F3, s. 100(3)(c)) ÷ 12, less
     * s. 102 on June's alone, × 12, the same figure, and T4127's A with it the same (12 × $5,660 + $8,000). Age 75, no
     * CPP, so neither payment bears enhanced CPP. Left out, the June 28 bonus is withheld on as one with no regular pay
     * in its period: s. 102 on $666.67 a month, below Schedule I's first range, less on none, nothing.
     */
    @Test
    void aBonusPaidOnItsOwnTakesItsPeriodsRegularPay() {
        PayrollModel.RegularPay june = PayrollModel.RegularPay.builder()
                .grossPay(amount("6000.00"))
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .rpp(amount("300.00"))
                .support(BigDecimal.ZERO)
                .unionDues(amount("40.00"))
                .enhancedCpp(BigDecimal.ZERO)
                .build();
        var with = new ArrayList<Paid>();
        var apart = new ArrayList<Paid>();
        var unknown = new ArrayList<Paid>();
        for (int m = 1; m <= 12; m++) {
            Paid pay = monthly(LocalDate.of(2026, m, 25), june);
            if (m == 6) {
                with.add(pay.toBuilder()
                        .bonus(amount("10000.00"))
                        .bonusRpp(amount("2000.00"))
                        .build());
                Paid bonus = bonusAlone(LocalDate.parse("2026-06-28"), "10000.00", "2000.00", june);
                apart.addAll(List.of(pay, bonus));
                unknown.addAll(
                        List.of(pay, bonus.toBuilder().periodRegular(null).build()));
            } else {
                with.add(pay);
                apart.add(pay);
                unknown.add(pay);
            }
        }
        Employer together = employer(Year.of(2026), Frequency.MONTHLY, null, with);
        Employer onItsOwn = employer(Year.of(2026), Frequency.MONTHLY, null, apart);
        Employer leftOut = employer(Year.of(2026), Frequency.MONTHLY, null, unknown);
        PayrollModel.Pay paidWith = payOfTheEmployee(together, 5);
        PayrollModel.Pay paidApart = payOfTheEmployee(onItsOwn, 6);
        assertThat(paidApart.federalBonusTax()).isEqualByComparingTo(paidWith.federalBonusTax());
        assertThat(paidApart.annualTaxableIncomeWithBonus())
                .isEqualByComparingTo(paidWith.annualTaxableIncomeWithBonus())
                .isEqualByComparingTo("75920");
        assertThat(paidApart.federalBonusTax()).isPositive();
        assertThat(payOfTheEmployee(leftOut, 6).federalBonusTax()).isEqualByComparingTo("0");
        assertThat(differences(together)).isEmpty();
        assertThat(differences(onItsOwn)).isEmpty();
        assertThat(differences(leftOut)).isEmpty();
    }

    /**
     * A bonus paid on Friday, January 2, 2026, the last day of the bi-weekly period from December 20, 2025, whose
     * salary was paid on Wednesday, December 31, 2025 (the year's first salary on January 14): s. 103(2)(a)(i) reads
     * the regular remuneration "paid ... in the pay period in which the [bonus] is paid", with no "in the year", so
     * December's $2,000 less the $18.65 of enhanced CPP deducted from it (s. 100(3)(e): 1% of $2,000 less the period's
     * $134.61 exemption) is the regular pay; (a)(ii)'s and (c)'s pay periods are those "in the taxation year ... in
     * which the payment is made", 2026's 26 (from the period ending January 2, CPP Regulations s. 5(6)), and the rates
     * 2026's. The bonus of $5,000 bears CPP of $297.50 without an exemption (s. 5(3)), $50.00 of it enhanced, so the
     * payment is $4,950: s. 102 on $1,981.35 + $4,950 ÷ 26 ($2,171.73) is at Schedule I's mid-point $2,167, less s. 102
     * on $1,981.35, at $1,975 (bi-weekly ranges $24 wide from $1,939), so $4,992 more notional remuneration, all in
     * 2026's 14% bracket (to $58,522.50), less 14% of the EI (1.63%) and base CPP (4.95%) on it, the personal credits'
     * mid-point the same: $652.90 a year, $25.11 a pay; each pay's s. 102 figure rounded to five cents, $25.10 × 26 =
     * $652.60. Left out, the bonus is withheld on as one in a period with no regular pay, the year's later pays at its
     * rate, none, so its $5,000 is all the year is expected to pay (s. 103(1): "not to exceed $5,000"), 10% of $4,950.
     */
    @Test
    void aJanuaryBonusInDecembersPayPeriod() {
        PayrollModel.RegularPay december = PayrollModel.RegularPay.builder()
                .grossPay(amount("2000.00"))
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .rpp(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .enhancedCpp(amount("18.65"))
                .build();
        var pays = new ArrayList<Paid>();
        pays.add(bonusAlone(LocalDate.parse("2026-01-02"), "5000.00", "0", december));
        for (LocalDate d = LocalDate.parse("2026-01-14"); d.getYear() == 2026; d = d.plusDays(14)) {
            pays.add(monthly(d, december));
        }
        Employer e = employer(Year.of(2026), Frequency.BIWEEKLY, LocalDate.parse("2026-01-02"), pays);
        var year = PayrollYearModel.employee(e, e.employees().getFirst());
        assertThat(year.periods()).isEqualTo(26);
        PayrollModel.Pay bonus = year.pays().getFirst().pay();
        assertThat(bonus.f5b()).isEqualByComparingTo("50.00");
        assertThat(bonus.federal().regular().perPay()).isEqualByComparingTo("0");
        assertThat(bonus.federalBonusTax()).isEqualByComparingTo("652.60");
        Employer leftOut = e.toBuilder()
                .employees(List.of(e.employees().getFirst().toBuilder()
                        .pays(pays.stream()
                                .map(p -> p.toBuilder().periodRegular(null).build())
                                .toList())
                        .build()))
                .build();
        assertThat(PayrollYearModel.employee(leftOut, leftOut.employees().getFirst())
                        .pays()
                        .getFirst()
                        .pay()
                        .federalBonusTax())
                .isEqualByComparingTo("495.00");
        assertThat(differences(e)).isEmpty();
        assertThat(differences(leftOut)).isEmpty();
    }

    /**
     * s. 106(1)'s year for a bonus paid on its own is the year's, whichever payment it's applied to, worked from the
     * provisions before the model ran: quarterly, 2026, age 40, a $10,000 bonus on February 1 in a period whose
     * $20,000 was paid on another day (its enhanced CPP 1% × ($20,000 − $875), $191.25), and $20,000 on May 1, August 1
     * and November 1. The bonus bears CPP on all of it (CPP Regulations s. 5(3)), its first additional share $100, so
     * its payment is $9,900 (s. 100(3)(e)). The year: nothing paid before, the three later periods at the period's
     * $19,808.75, and the bonus, $69,326.25 (not the $9,900 alone, the later pays at the bonus pay's own nil regular
     * pay); its tax 14% × $58,523 + 20.5% × $10,803.25 = $10,407.88625, less 14% × ($16,452 + base CPP ($70,000 −
     * $3,500) × 4.95% + EI at most $1,123.07 + $1,501) = $3,131.4948: $7,276.39145 (the comparison found the model
     * reporting the bonus's payment alone).
     */
    @Test
    void aBonusAlonesYearIsItsPeriodsYear() {
        PayrollModel.RegularPay period = PayrollModel.RegularPay.builder()
                .grossPay(amount("20000.00"))
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .rpp(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .enhancedCpp(amount("191.25"))
                .build();
        var pays = new ArrayList<Paid>();
        pays.add(bonusAlone(LocalDate.parse("2026-02-01"), "10000.00", "0", period));
        for (int m = 5; m <= 11; m += 3) {
            pays.add(monthly(LocalDate.of(2026, m, 1), period));
        }
        Employer e = employer(Year.of(2026), Frequency.QUARTERLY, null, pays);
        PayrollModel.Determination bonus = payOfTheEmployee(e, 0).federal().regular();
        assertThat(bonus.notional()).isFalse();
        assertThat(bonus.remuneration()).isEqualByComparingTo("69326.25");
        assertThat(bonus.annualTax()).isEqualByComparingTo("7276.39145");
        assertThat(bonus.perPay()).isEqualByComparingTo("0");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * s. 100(3) on an opening year to date that gives deductions and no remuneration: each payment is "the balance
     * remaining after the deducting or withholding" of what's deducted "from the payment", never more than it, so what
     * the year has paid is at least nil: nil remuneration with $3,076.70 of CPP and $2,144.34 of RPP contributions is
     * nil paid (the model had −$2,693.09 on a case the comparison drew).
     */
    @Test
    void whatTheYearHasPaidIsNeverBelowNil() {
        YearToDate opening = ytd().cpp(amount("3076.70")).build();
        assertThat(PayrollModel.regularPaid(
                        opening,
                        PayrollModel.tables(Year.of(2026), BigDecimal.ZERO),
                        amount("2144.34"),
                        BigDecimal.ZERO))
                .isEqualByComparingTo("0");
    }

    /**
     * A June bonus of $10,000 on a monthly $5,000 (2026, age 40), $4,000 of it a non-cash benefit (an employer's
     * contribution to a group RRSP the employee can't withdraw, T4001): CPP on the whole bonus (CPP Act s. 12(1), CPP
     * Regulations s. 5(3): $10,000 × 5.95%, $595.00, with s. 5(2)'s ($5,000 − $291.66) × 5.95%, $280.15, on the pay),
     * EI on $6,000 of it (SOR/97-33 s. 2(3)(a): "earnings does not include ... any non-cash benefit"; s. 3(3), (4):
     * $11,000 × 1.63%, $179.30, where all in cash $15,000's $244.50), and the cash it leaves without the $4,000. The
     * year's box 24 is $66,000 (twelve pays' $5,000 and the bonus's $6,000), box 18 eleven pays' $81.50 and $179.30,
     * $1,075.80, where all in cash box 24 is 2026's maximum insurable earnings, $68,900 (s. 3(5)), and box 18 its
     * premium, $1,123.07 ($68,900 × 1.63%), the last pay's cut to it. With F3
     * $4,000 too (Reg. 100(3)(c): the premium the employer believes deductible, withheld from the bonus), its tax is
     * less, its CPP and EI the same.
     */
    @Test
    void aBonusWithANonCashBenefit() {
        Employer cash = withJuneBonus("0", "0");
        Employer nonCash = withJuneBonus("4000.00", "0");
        Employer groupRrsp = withJuneBonus("4000.00", "4000.00");
        PayrollModel.Pay inCash = payOfTheEmployee(cash, 5);
        PayrollModel.Pay partly = payOfTheEmployee(nonCash, 5);
        assertThat(partly.cpp()).isEqualByComparingTo(inCash.cpp()).isEqualByComparingTo("875.15");
        assertThat(partly.pensionable()).isEqualByComparingTo("15000.00");
        assertThat(inCash.insurable()).isEqualByComparingTo("15000.00");
        assertThat(inCash.ei()).isEqualByComparingTo("244.50");
        assertThat(partly.insurable()).isEqualByComparingTo("11000.00");
        assertThat(partly.ei()).isEqualByComparingTo("179.30");
        assertThat(partly.bonusEi()).isEqualByComparingTo("97.80");
        var t4 = PayrollYearModel.employee(nonCash, nonCash.employees().getFirst())
                .t4();
        assertThat(t4.box24()).isEqualByComparingTo("66000.00");
        assertThat(t4.box18()).isEqualByComparingTo("1075.80");
        assertThat(t4.box14()).isEqualByComparingTo("70000.00");
        var t4InCash =
                PayrollYearModel.employee(cash, cash.employees().getFirst()).t4();
        assertThat(t4InCash.box24()).isEqualByComparingTo("68900.00");
        assertThat(t4InCash.box18()).isEqualByComparingTo("1123.07");
        BigDecimal leftInCash = amount("11000.00")
                .subtract(partly.cpp())
                .subtract(partly.secondCpp())
                .subtract(partly.ei())
                .subtract(partly.incomeTax());
        assertThat(PayrollYearModel.paths(PayrollYearModel.calculate(nonCash)).get("employees[0].pays[5].netPay"))
                .isEqualTo(PayrollModel.money(leftInCash));
        PayrollModel.Pay deducted = payOfTheEmployee(groupRrsp, 5);
        assertThat(deducted.cpp()).isEqualByComparingTo(partly.cpp());
        assertThat(deducted.ei()).isEqualByComparingTo(partly.ei());
        assertThat(deducted.bonusTax()).isLessThan(partly.bonusTax());
        assertThat(differences(cash)).isEmpty();
        assertThat(differences(nonCash)).isEmpty();
        assertThat(differences(groupRrsp)).isEmpty();
    }

    /**
     * Reg. 106(1)'s "tax that may reasonably be expected to be payable under the Act" credits the EI premiums the year
     * may reasonably be expected to bear (ITA s. 118.7), and none is payable on a non-cash benefit (SOR/97-33 s.
     * 2(3)(a)): a quarterly $11,000 (2026, age 40, s. 106(1)(a), Schedule I having no quarterly period) with a $3,000
     * bonus in March, $1,000 of it non-cash, expects $46,000 insurable, $749.80 of EI, where all in cash $47,000's
     * $766.10, so the year's expected tax is 14% of the $16.30 more, $2.282 (unrounded, s. 106 naming no rounding),
     * at the bonus's pay and at the next, whose year to date has the bonus.
     */
    @Test
    void aBonussNonCashPartIsNoInsurableEarningsTheYearExpects() {
        PayrollModel.RegularPay salary = PayrollModel.RegularPay.builder()
                .grossPay(amount("11000.00"))
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .rpp(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .enhancedCpp(BigDecimal.ZERO)
                .build();
        var inCash = new ArrayList<Paid>();
        var partly = new ArrayList<Paid>();
        for (int q = 1; q <= 4; q++) {
            Paid pay = monthly(LocalDate.of(2026, 3 * q, 28), salary);
            Paid bonus = pay.toBuilder()
                    .bonus(amount("3000.00"))
                    .pensionPlan(BigDecimal.ZERO)
                    .build();
            inCash.add(q == 1 ? bonus : pay);
            partly.add(
                    q == 1 ? bonus.toBuilder().bonusNonCash(amount("1000.00")).build() : pay);
        }
        Employer cash = employer(Year.of(2026), Frequency.QUARTERLY, null, inCash);
        Employer nonCash = employer(Year.of(2026), Frequency.QUARTERLY, null, partly);
        for (int k = 0; k < 2; k++) {
            var allInCash = payOfTheEmployee(cash, k).federal().regular();
            var withNonCash = payOfTheEmployee(nonCash, k).federal().regular();
            assertThat(allInCash.notional()).isFalse();
            assertThat(withNonCash.annualTax().subtract(allInCash.annualTax())).isEqualByComparingTo("2.282");
        }
        assertThat(payOfTheEmployee(nonCash, 0).ei()).isEqualByComparingTo("211.90");
    }

    /** A bonus's non-cash part a cent more than the bonus is refused on its field, the part being "of the bonus". */
    @Test
    void aNonCashBenefitMoreThanTheBonusIsRefused() {
        Employer over = withJuneBonus("10000.01", "0");
        assertThat(PayrollYearModel.paths(PayrollYearModel.calculate(over)))
                .containsExactlyEntriesOf(Map.of("refused", "employees[0].pays[5].bonusNonCashBenefit"));
        assertThat(differences(over)).isEmpty();
        assertThat(differences(withJuneBonus("10000.00", "0"))).isEmpty();
    }

    /**
     * An employer's contribution to a group RRSP (T4130: a taxable benefit, pensionable, the employee unable to draw
     * it in cash, not insurable) is F as Reg. 100(3)(c) lets it be, the employer believing it deductible, but paid to
     * the plan, not deducted from the cash: a monthly $5,000 (2026, age 40, paid December 18) with a $500 contribution
     * has CPP on the pay and the benefit, ($5,500 − $291.66, the month's share of $3,500 to the cent below) × 5.95% =
     * $309.90, EI on the cash, $5,000 × 1.63% = $81.50, and income tax $723.77 (worked by hand); what's deducted from the cash, $309.90 + $81.50 + $723.77 =
     * $1,115.17, leaves $3,884.83, and the employer pays $5,000, the $500 to the plan, $309.90 and $81.50 × 1.4 =
     * $114.10: $5,924.00. The same F taken from the cash withholds the same, and leaves $500 less ($3,384.83), costing
     * $500 less ($5,424.00).
     */
    @Test
    void anEmployersContributionToAGroupRrsp() {
        Paid pay = Paid.builder()
                .date(LocalDate.parse("2026-12-18"))
                .grossPay(amount("5000.00"))
                .arrears(BigDecimal.ZERO)
                .benefits(amount("500.00"))
                .bonus(BigDecimal.ZERO)
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(amount("500.00"))
                .bonusRpp(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .owedAtDeath(false)
                .build();
        Employer deducted = aged40(employer(Year.of(2026), Frequency.MONTHLY, null, List.of(pay)));
        Employer paidToThePlan = aged40(employer(
                Year.of(2026),
                Frequency.MONTHLY,
                null,
                List.of(pay.toBuilder().employerPaid(amount("500.00")).build())));
        Map<String, String> stub = PayrollYearModel.paths(PayrollYearModel.calculate(paidToThePlan));
        assertThat(stub)
                .containsEntry("employees[0].pays[0].cpp", "309.90")
                .containsEntry("employees[0].pays[0].eiPremiums", "81.50")
                .containsEntry("employees[0].pays[0].incomeTax", "723.77")
                .containsEntry("employees[0].pays[0].totalDeductions", "1115.17")
                .containsEntry("employees[0].pays[0].netPay", "3884.83")
                .containsEntry("employees[0].pays[0].employerEi", "114.10")
                .containsEntry("employees[0].pays[0].employerCost", "5924.00");
        Map<String, String> fromTheCash = PayrollYearModel.paths(PayrollYearModel.calculate(deducted));
        assertThat(fromTheCash)
                .containsEntry("employees[0].pays[0].incomeTax", "723.77")
                .containsEntry("employees[0].pays[0].totalDeductions", "1615.17")
                .containsEntry("employees[0].pays[0].netPay", "3384.83")
                .containsEntry("employees[0].pays[0].employerCost", "5424.00");
        assertThat(differences(deducted)).isEmpty();
        assertThat(differences(paidToThePlan)).isEmpty();
    }

    /**
     * The same of a bonus's F3: the $10,000 June bonus of a monthly $5,000 (2026, age 40), $4,000 of it the employer's
     * contribution to a group RRSP (its non-cash part and its F3), withholds as when the $4,000 is withheld from the
     * bonus (CPP $875.15, EI on the $11,000 in cash, $179.30), but its deductions are the CPP, EI and tax alone: the
     * pay leaves the $11,000 in cash less them, and costs the $11,000, the $4,000 paid the plan and the employer's CPP
     * and EI.
     */
    @Test
    void anEmployersContributionToAGroupRrspFromABonus() {
        Employer deducted = withJuneBonus("4000.00", "4000.00");
        Employer paidToThePlan = juneBonusPaying(deducted, BigDecimal.ZERO, amount("4000.00"));
        PayrollModel.Pay withheld = payOfTheEmployee(deducted, 5);
        PayrollModel.Pay pay = payOfTheEmployee(paidToThePlan, 5);
        assertThat(pay.cpp()).isEqualByComparingTo(withheld.cpp()).isEqualByComparingTo("875.15");
        assertThat(pay.ei()).isEqualByComparingTo(withheld.ei()).isEqualByComparingTo("179.30");
        assertThat(pay.incomeTax()).isEqualByComparingTo(withheld.incomeTax());
        BigDecimal deductions = pay.cpp().add(pay.secondCpp()).add(pay.ei()).add(pay.incomeTax());
        Map<String, String> stub = PayrollYearModel.paths(PayrollYearModel.calculate(paidToThePlan));
        assertThat(stub)
                .containsEntry("employees[0].pays[5].totalDeductions", PayrollModel.money(deductions))
                .containsEntry(
                        "employees[0].pays[5].netPay",
                        PayrollModel.money(amount("11000.00").subtract(deductions)))
                .containsEntry(
                        "employees[0].pays[5].employerCost",
                        PayrollModel.money(
                                amount("15000.00").add(pay.employerCpp()).add(pay.employerEi())));
        assertThat(differences(paidToThePlan)).isEmpty();
    }

    /**
     * The premiums paid the plan are of F (F3) and of the benefit they're paid as (the taxable benefits, the bonus's
     * non-cash part): a cent more than either is refused on the premiums' field.
     */
    @Test
    void premiumsPaidThePlanMoreThanTheirContributionsOrBenefitAreRefused() {
        Employer bonus = withJuneBonus("4000.00", "5000.00");
        Map<String, Employer> over = Map.of(
                "employees[0].pays[5].employerPaidRegisteredPlanContributions",
                juneBonusPaying(bonus, amount("0.01"), BigDecimal.ZERO),
                "employees[0].pays[5].bonusEmployerPaidRegisteredPlanContributions",
                juneBonusPaying(bonus, BigDecimal.ZERO, amount("4000.01")));
        over.forEach((field, e) -> {
            assertThat(PayrollYearModel.paths(PayrollYearModel.calculate(e)))
                    .containsExactlyEntriesOf(Map.of("refused", field));
            assertThat(differences(e)).isEmpty();
        });
        Employer overF = juneBonusPaying(withJuneBonus("4000.00", "3999.99"), BigDecimal.ZERO, amount("4000.00"));
        assertThat(PayrollYearModel.paths(PayrollYearModel.calculate(overF)))
                .containsExactlyEntriesOf(
                        Map.of("refused", "employees[0].pays[5].bonusEmployerPaidRegisteredPlanContributions"));
        assertThat(differences(overF)).isEmpty();
        assertThat(differences(juneBonusPaying(bonus, BigDecimal.ZERO, amount("4000.00"))))
                .isEmpty();
    }

    /**
     * A pay period's two payments paid on different days (PayPeriodRequest's payDay; CPP Regulations s. 3: the pay
     * period is "the usual period for which an employee is paid on a pay day"), worked before the model ran: monthly,
     * 2026, age 40, nothing claimed; $2,000 paid January 15 for the period whose pay day is January 28, then $18,000 on
     * January 28, and $20,000 on the 28th of each month after. CPP (s. 5(2), one A and one B the period, B = $3,500 ÷
     * 12 = $291.66): ($2,000 − $291.66) × 5.95% = $101.6462, $101.65; the period's ($20,000 − $291.66) × 5.95% =
     * $1,172.6462, $1,172.65, less $101.65, $1,071.00. The second payment's federal tax is s. 106(1)'s, $17,820 × 12
     * being past Schedule I: the year expected is the period's earlier payment as s. 100(3)(e) leaves it ($2,000 − its
     * enhanced CPP $101.65 × 1/5.95, $17.08), this payment's ($18,000 − $1,071.00 × 1/5.95, $180.00) and the eleven
     * pays listed after it, each at the period's $20,000 as one payment ($20,000 − $1,172.65 × 1/5.95, $197.08):
     * $1,982.92 + $17,820 + 11 × $19,802.92 = $237,635.04. Its tax (s. 117(2): $58,523 at 14%, $58,522 at 20.5%,
     * $64,395 at 26%, $56,195.04 at 29%, $53,229.4916) less 14% of the basic personal amount ($16,452 − $1,623 ×
     * $56,195.04 ÷ $77,042 = $15,268.17), the base CPP ($3,519.45, the maximum), EI ($1,123.07, the maximum) and the
     * Canada employment amount ($1,501): $53,229.4916 − 14% × $21,411.69 = $50,231.855 (written $50,231.86; s. 106(1)
     * names no rounding, so the share is taken of it whole); this payment's share $50,231.855 × $17,820 ÷ $237,635.04 =
     * $3,766.8333, $3,766.83.
     */
    @Test
    void aPayPeriodsTwoPaymentsOnDifferentDays() {
        var pays = new ArrayList<Paid>();
        pays.add(monthly(LocalDate.parse("2026-01-15"), salary("2000")).toBuilder()
                .payDay(LocalDate.parse("2026-01-28"))
                .build());
        pays.add(monthly(LocalDate.parse("2026-01-28"), salary("18000")));
        for (int m = 2; m <= 12; m++) {
            pays.add(monthly(LocalDate.of(2026, m, 28), salary("20000")));
        }
        Employer e = aged40(employer(Year.of(2026), Frequency.MONTHLY, null, pays));
        assertThat(payOfTheEmployee(e, 0).cpp()).isEqualByComparingTo("101.65");
        PayrollModel.Pay second = payOfTheEmployee(e, 1);
        assertThat(second.cpp()).isEqualByComparingTo("1071.00");
        PayrollModel.Determination federal = second.federal().regular();
        assertThat(federal.notional()).isFalse();
        assertThat(federal.remuneration()).isEqualByComparingTo("237635.04");
        assertThat(federal.annualTax()).isEqualByComparingTo("50231.855");
        assertThat(federal.perPay()).isEqualByComparingTo("3766.83");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * An employee insurable to June and excluded from July (EI Act s. 5(2)(b): a holding past 40% from then), $10,000
     * monthly on the 25th, 2026, worked before the model ran: each insurable pay's premium $10,000 × 1.63% = $163.00
     * (s. 82(1), SOR/97-33 s. 3), none on an excluded pay (s. 67: premiums on insurable earnings alone); the year's
     * insurable earnings $60,000 (T4 box 24, under the $68,900 maximum the twelve pays would have reached) and premiums
     * 6 × $163.00 = $978.00 (box 18).
     */
    @Test
    void insurableToJuneExcludedFromJuly() {
        var pays = new ArrayList<Paid>();
        for (int m = 1; m <= 12; m++) {
            pays.add(monthly(LocalDate.of(2026, m, 25), salary("10000")).toBuilder()
                    .eiExempt(m > 6)
                    .build());
        }
        Employer e = aged40(employer(Year.of(2026), Frequency.MONTHLY, null, pays));
        var year = PayrollYearModel.employee(e, e.employees().getFirst());
        assertThat(year.pays().stream().map(p -> p.pay().ei().setScale(2).toPlainString()))
                .containsExactly(
                        "163.00", "163.00", "163.00", "163.00", "163.00", "163.00", "0.00", "0.00", "0.00", "0.00",
                        "0.00", "0.00");
        assertThat(year.t4().box24()).isEqualByComparingTo("60000.00");
        assertThat(year.t4().box18()).isEqualByComparingTo("978.00");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * A pay period's earlier payment received before the 18th birthday's month takes none of its exemption (try 925 of
     * a 2,000-case comparison), worked before the model was corrected: semi-annual, 2026, born March 3, 2008, so CPP
     * from April (CPP Act s. 12(1)(a)); $1,750 paid January 25 and $1,749.79 April 27, both for the period whose pay
     * day is June 2. CPP Regulations s. 3: "remuneration" has the meaning of "contributory salary and wages" in the
     * Act's s. 12, and ordinary remuneration is remuneration paid on a pay day for the period; s. 5(1)'s qualifying
     * payment is ordinary remuneration. January's $1,750 is no contributory salary and wages, so no remuneration, no
     * part of s. 5(2)'s A, and B ($1,750, s. 5(5)(a)(ix)) is set against A alone: April's ($1,749.79 − $1,750) × 5.95%
     * is below nil, $0, and no cent under s. 5(7) ($1,749.79 doesn't exceed $1,750). The Act's year agrees: $1,749.79
     * of contributory salary and wages against 9/12 × $3,500 = $2,625, nil. (The model had $1,749.79 × 5.95% = $104.11,
     * January's payment taking the period's B.)
     */
    @Test
    void aPeriodsPaymentBeforeTheContributoryMonthsTakesNoneOfItsExemption() {
        LocalDate payDay = LocalDate.parse("2026-06-02");
        Paid january = monthly(LocalDate.parse("2026-01-25"), salary("1750")).toBuilder()
                .payDay(payDay)
                .build();
        Paid april = monthly(LocalDate.parse("2026-04-27"), salary("1749.79")).toBuilder()
                .payDay(payDay)
                .build();
        Employer e = employer(Year.of(2026), Frequency.SEMI_ANNUALLY, null, List.of(january, april));
        e = e.toBuilder()
                .employees(List.of(e.employees().getFirst().toBuilder()
                        .age(null)
                        .birthDate(LocalDate.parse("2008-03-03"))
                        .build()))
                .build();
        assertThat(payOfTheEmployee(e, 0).cpp()).isEqualByComparingTo("0");
        assertThat(payOfTheEmployee(e, 1).cpp()).isEqualByComparingTo("0");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * A year to date insurable before the first pay given, which is excluded (EI Act s. 5(2)(b): a holding past 40%
     * from March): January to March's $15,000 paid, CPP ($15,000 − 3 × $291.66) × 5.95% = $840.44 on it, and its
     * insurable earnings given, January and February's $10,000, with $163.00 of premiums ($10,000 × 1.63%) deducted
     * from them. Box 18 holds the premiums deducted in the year and box 24 the insurable earnings they were deducted on
     * (RC4120), the same employment's, so both stand as given: $10,000.00 and $163.00, the monthly $5,000 pays after
     * adding none.
     */
    @Test
    void anInsurableYearToDateBeforeAnExcludedFirstPay() {
        var pays = new ArrayList<Paid>();
        for (int m = 4; m <= 12; m++) {
            pays.add(monthly(LocalDate.of(2026, m, 25), salary("5000")).toBuilder()
                    .eiExempt(true)
                    .build());
        }
        Employer e = aged40(employer(Year.of(2026), Frequency.MONTHLY, null, pays));
        Employee employee = e.employees().getFirst().toBuilder()
                .yearToDate(Opening.builder()
                        .factors(YearToDate.NONE.toBuilder()
                                .remuneration(amount("15000"))
                                .pensionable(amount("15000"))
                                .cpp(amount("840.44"))
                                .ei(amount("163.00"))
                                .build())
                        .incomeTax(BigDecimal.ZERO)
                        .insurable(amount("10000"))
                        .build())
                .build();
        e = e.toBuilder().employees(List.of(employee)).build();
        var year = PayrollYearModel.employee(e, employee);
        assertThat(year.t4().box24()).isEqualByComparingTo("10000.00");
        assertThat(year.t4().box18()).isEqualByComparingTo("163.00");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * s. 106(1)'s year after a raise (the owner, 2026-12-16), worked from the provisions before the model ran:
     * quarterly, 2026, age 40, $10,000 in March and June, then $30,000 in September and December. At September's, the
     * year is what was paid as s. 100(3) left it, this payment, and December's at its rate: $10,000 + $10,000 + $30,000
     * + $30,000, not four of $30,000. Each less its enhanced CPP (s. 100(3)(e)): March's and June's ($10,000 − $875) ×
     * 5.95% = $542.94, its first additional share $91.25, $9,908.75; September's ($30,000 − $875) × 5.95% = $1,732.94,
     * $291.25, $29,708.75, and December's the same (no second additional: $50,000 is under the $74,600 maximum).
     * The year: $79,235.00.
     */
    @Test
    void theYearAfterARaiseIsWhatWasPaidAndThePaysListedAfter() {
        var pays = new ArrayList<Paid>();
        for (int q = 1; q <= 4; q++) {
            pays.add(monthly(LocalDate.of(2026, 3 * q, 28), salary(q <= 2 ? "10000" : "30000")));
        }
        Employer e = aged40(employer(Year.of(2026), Frequency.QUARTERLY, null, pays));
        assertThat(payOfTheEmployee(e, 2).federal().regular().remuneration()).isEqualByComparingTo("79235.00");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * s. 100(3)(e) on a bonus already paid, worked from the provisions before the model ran: quarterly $11,000 (2026, age 40) on March 27, June 26, September 25
     * and December 18, March's with a $3,000 bonus, $1,000 of it non-cash. March's CPP: CPP Regulations s. 5(2) on the
     * pay, ($11,000 − $875) × 5.95% = $602.44, its first additional share $101.25; s. 5(3) on the bonus, $3,000 ×
     * 5.95% = $178.50, its share $30.00 (T4127's F5B, the pay's $131.25 shared by size, is $28.13). So March's bonus
     * is in June's year at $2,970.00 as the employer deducted from it, not $2,971.87. June's year: March's $10,898.75
     * and $2,970.00, June's $10,898.75 and September's and December's at its rate, $46,565.00. Its tax: 14% ×
     * $46,565.00 less 14% × (the basic personal amount $16,452, base CPP ($47,000 − $3,500) × 4.95% = $2,153.25, EI on
     * the insurable $46,000 at 1.63% = $749.80, the Canada employment amount $1,501), $3,599.253; June's share ×
     * $10,898.75 ÷ $46,565.00, $842.42.
     */
    @Test
    void aBonusPaidEntersTheYearLessTheEnhancedCppDeductedFromIt() {
        var pays = new ArrayList<Paid>();
        for (String date : List.of("2026-03-27", "2026-06-26", "2026-09-25", "2026-12-18")) {
            pays.add(monthly(LocalDate.parse(date), salary("11000")));
        }
        pays.set(
                0,
                pays.getFirst().toBuilder()
                        .bonus(amount("3000.00"))
                        .bonusNonCash(amount("1000.00"))
                        .pensionPlan(BigDecimal.ZERO)
                        .build());
        Employer e = aged40(employer(Year.of(2026), Frequency.QUARTERLY, null, pays));
        PayrollModel.Pay march = payOfTheEmployee(e, 0);
        assertThat(march.f5b()).isEqualByComparingTo("28.13");
        assertThat(march.federal().enhancedOnBonus()).isEqualByComparingTo("30.00");
        PayrollModel.Pay june = payOfTheEmployee(e, 1);
        assertThat(june.federal().regular().remuneration()).isEqualByComparingTo("46565.00");
        assertThat(june.federal().regular().annualTax()).isEqualByComparingTo("3599.253");
        assertThat(june.tax().federalPerPay()).isEqualByComparingTo("842.42");
        assertThat(differences(e)).isEmpty();
    }

    /**
     * s. 106(1)'s CPP credit on the pays CPP covers alone (ITA s. 118.7; CPP Act s. 12(1)(d): no income received after
     * 70), worked from the provisions before the model ran: quarterly $10,000 (2026) on January 30, April 30, July 30
     * and October 30, born March 10, 1956, so CPP's months January to March. January's pay deducts ($10,000 − $875) ×
     * 5.95% = $542.94, its first additional share $91.25, $9,908.75; April's, July's and October's deduct none, each
     * $10,000. At January's the year is $9,908.75 + 3 × $10,000 = $39,908.75 (each later pay at January's own
     * $9,908.75 gave $39,635.00), its pensionable earnings January's $10,000 alone (not $40,000), its base CPP
     * ($10,000 − 3/12 × $3,500) × 4.95% = $451.6875, EI $40,000 × 1.63% = $652.00. The tax: 14% × $39,908.75 less 14% ×
     * ($16,452 + $451.6875 + $652.00 + $1,501), $2,919.28875; January's share × $9,908.75 ÷ $39,908.75, $724.82. At
     * April's the same year (January's as paid, April's $10,000 and two more), April's share × $10,000, $731.49.
     */
    @Test
    void theLaterPaysCppDoesntCoverBearNoCppCredit() {
        var pays = new ArrayList<Paid>();
        for (int m = 1; m <= 10; m += 3) {
            pays.add(monthly(LocalDate.of(2026, m, 30), salary("10000")));
        }
        Employer e = employer(Year.of(2026), Frequency.QUARTERLY, null, pays);
        e = e.toBuilder()
                .employees(List.of(e.employees().getFirst().toBuilder()
                        .age(null)
                        .birthDate(LocalDate.parse("1956-03-10"))
                        .build()))
                .build();
        PayrollModel.Pay january = payOfTheEmployee(e, 0);
        assertThat(january.cpp()).isEqualByComparingTo("542.94");
        assertThat(january.federal().regular().remuneration()).isEqualByComparingTo("39908.75");
        assertThat(january.federal().regular().annualTax()).isEqualByComparingTo("2919.28875");
        assertThat(january.tax().federalPerPay()).isEqualByComparingTo("724.82");
        PayrollModel.Pay april = payOfTheEmployee(e, 1);
        assertThat(april.cpp()).isEqualByComparingTo("0");
        assertThat(april.federal().regular().remuneration()).isEqualByComparingTo("39908.75");
        assertThat(april.tax().federalPerPay()).isEqualByComparingTo("731.49");
        assertThat(differences(e)).isEmpty();
    }

    /** A regular pay of {@code gross} alone. */
    private static PayrollModel.RegularPay salary(String gross) {
        return PayrollModel.RegularPay.builder()
                .grossPay(amount(gross))
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .rpp(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .enhancedCpp(BigDecimal.ZERO)
                .build();
    }

    /** The employer's one employee aged 40. */
    private static Employer aged40(Employer e) {
        return e.toBuilder()
                .employees(List.of(e.employees().getFirst().toBuilder().age(40).build()))
                .build();
    }

    /** {@link #withJuneBonus}'s year, the June pay's premiums paid the plan by the employer as given. */
    private static Employer juneBonusPaying(Employer e, BigDecimal employerPaid, BigDecimal bonusEmployerPaid) {
        Employee employee = e.employees().getFirst();
        var pays = new ArrayList<>(employee.pays());
        pays.set(
                5,
                pays.get(5).toBuilder()
                        .employerPaid(employerPaid)
                        .bonusEmployerPaid(bonusEmployerPaid)
                        .build());
        return e.toBuilder()
                .employees(List.of(employee.toBuilder().pays(pays).build()))
                .build();
    }

    /** A year of a monthly $5,000 (2026, age 40) with a $10,000 bonus in June, its non-cash part and its F3. */
    private static Employer withJuneBonus(String nonCash, String rrsp) {
        PayrollModel.RegularPay salary = PayrollModel.RegularPay.builder()
                .grossPay(amount("5000.00"))
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .rpp(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .enhancedCpp(BigDecimal.ZERO)
                .build();
        var pays = new ArrayList<Paid>();
        for (int m = 1; m <= 12; m++) {
            Paid pay = monthly(LocalDate.of(2026, m, 25), salary);
            pays.add(
                    m == 6
                            ? pay.toBuilder()
                                    .bonus(amount("10000.00"))
                                    .bonusNonCash(amount(nonCash))
                                    .bonusRpp(amount(rrsp))
                                    .pensionPlan(BigDecimal.ZERO)
                                    .build()
                            : pay);
        }
        Employer e = employer(Year.of(2026), Frequency.MONTHLY, null, pays);
        return e.toBuilder()
                .employees(List.of(e.employees().getFirst().toBuilder().age(40).build()))
                .build();
    }

    /** The k-th pay of the employer's one employee. */
    private static PayrollModel.Pay payOfTheEmployee(Employer e, int k) {
        return PayrollYearModel.employee(e, e.employees().getFirst())
                .pays()
                .get(k)
                .pay();
    }

    /** A pay of {@code regular}'s figures on {@code date}, its contributions to an RPP. */
    private static Paid monthly(LocalDate date, PayrollModel.RegularPay regular) {
        return Paid.builder()
                .date(date)
                .grossPay(regular.grossPay())
                .arrears(regular.arrears())
                .benefits(regular.benefits())
                .bonus(BigDecimal.ZERO)
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(regular.rpp())
                .bonusRpp(BigDecimal.ZERO)
                .pensionPlan(regular.rpp())
                .support(regular.support())
                .unionDues(regular.unionDues())
                .owedAtDeath(false)
                .build();
    }

    /** A bonus paid on its own on {@code date}, its contributions to an RRSP, in {@code period}'s pay period. */
    private static Paid bonusAlone(
            LocalDate date, String bonus, String rrsp, PayrollModel.@Nullable RegularPay period) {
        return Paid.builder()
                .date(date)
                .grossPay(BigDecimal.ZERO)
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .bonus(amount(bonus))
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(BigDecimal.ZERO)
                .bonusRpp(amount(rrsp))
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .owedAtDeath(false)
                .periodRegular(period)
                .build();
    }

    /**
     * All five {@code PayPeriodRequest.AuthorizedDeductions} fields on withholding and the return, including T691's
     * minimum tax add-back on salaried employment expenses (s. 127.52(1)(j)(i)) vs exemption for commission employee
     * expenses under s. 8(1)(f).
     */
    @Test
    void authorizedDeductionsAndMinimumTax() {
        Case allFive = base(Frequency.MONTHLY)
                .grossPay(amount("10000"))
                .authorized(Authorized.builder()
                        .childCare(amount("4000"))
                        .support(amount("3000"))
                        .employmentExpenses(amount("5000"))
                        .commissionExpenses(amount("2000"))
                        .rrsp(amount("6000"))
                        .build())
                .build();
        Case salariedAmt = base(Frequency.YEARLY)
                .grossPay(amount("400000"))
                .authorized(Authorized.builder()
                        .childCare(amount("10000"))
                        .support(BigDecimal.ZERO)
                        .employmentExpenses(amount("350000"))
                        .commissionExpenses(BigDecimal.ZERO)
                        .rrsp(BigDecimal.ZERO)
                        .build())
                .build();
        Case commissionNoAmt = salariedAmt.toBuilder()
                .authorized(salariedAmt.authorized().toBuilder()
                        .commissionExpenses(amount("350000"))
                        .build())
                .build();
        sweep(List.of(allFive, salariedAmt, commissionNoAmt));
        Employer salariedYear = PayrollDraws.employer(salariedAmt);
        Employer commissionYear = PayrollDraws.employer(commissionNoAmt);
        BigDecimal salariedTax = requireNonNull(PayrollYearModel.calculate(salariedYear)
                        .employees()
                        .getFirst()
                        .t1())
                .totalPayable();
        BigDecimal commissionTax = requireNonNull(PayrollYearModel.calculate(commissionYear)
                        .employees()
                        .getFirst()
                        .t1())
                .totalPayable();
        assertThat(salariedTax).isGreaterThan(commissionTax);
    }

    /**
     * Divergent {@code wages} vs {@code prices} indexation past the last published year: CPP YMPE/YAMPE and EI maximum
     * insurable earnings grow at {@code wageInflation}, while tax brackets, credits and EHT grow at {@code inflation}.
     */
    @Test
    void divergentWageIndexation() {
        Case divergent = base(Frequency.MONTHLY)
                .year(PayrollLaw.LAST_PUBLISHED.plusYears(5))
                .inflation(new BigDecimal("0.02"))
                .wageInflation(new BigDecimal("0.05"))
                .grossPay(amount("12000"))
                .build();
        Case sameRate = divergent.toBuilder().wageInflation(null).build();
        sweep(List.of(divergent, sameRate));
        assertThat(PayrollModel.tables(divergent).ympe())
                .isGreaterThan(PayrollModel.tables(sameRate).ympe());
        assertThat(PayrollModel.tables(divergent).maximumInsurableEarnings())
                .isGreaterThan(PayrollModel.tables(sameRate).maximumInsurableEarnings());
        assertThat(PayrollModel.tables(divergent).federalThresholds())
                .isEqualTo(PayrollModel.tables(sameRate).federalThresholds());
    }

    /**
     * {@code PayrollDeductionCalculator.onReturn} with non-zero {@code eiPremiumsNotDeducted}: line 31200 credits what
     * the pays required (capped at required premiums), while line 45000 refunds only amounts deducted (EI Act s. 96).
     */
    @Test
    void selfEmployedEiPremiumsNotDeducted() {
        var aboveThreshold = PayrollReturnModel.SelfEmployedCase.builder()
                .year(WORKED)
                .inflation(BigDecimal.ZERO)
                .birthDate(LocalDate.parse("1986-06-01"))
                .disabledMonths(Set.of())
                .slips(List.of(PayrollReturnModel.Slip.builder()
                        .pensionable(amount("40000"))
                        .insurable(amount("40000"))
                        .cpp(amount("2000"))
                        .secondCpp(BigDecimal.ZERO)
                        .ei(amount("400"))
                        .eiNotDeducted(amount("252"))
                        .build()))
                .selfEmployedEarnings(amount("15000"))
                .build();
        var belowThreshold = aboveThreshold.toBuilder()
                .slips(List.of(PayrollReturnModel.Slip.builder()
                        .pensionable(amount("1500"))
                        .insurable(amount("1500"))
                        .cpp(BigDecimal.ZERO)
                        .secondCpp(BigDecimal.ZERO)
                        .ei(amount("10"))
                        .eiNotDeducted(amount("14.45"))
                        .build()))
                .build();
        assertThat(differences(aboveThreshold)).isEmpty();
        assertThat(differences(belowThreshold)).isEmpty();
        assertThat(PayrollReturnModel.onReturn(aboveThreshold).eiPremiums()).isEqualByComparingTo("652.00");
        assertThat(PayrollReturnModel.onReturn(belowThreshold).eiOverpayment()).isEqualByComparingTo("10.00");
        assertThat(PayrollReturnModel.onReturn(belowThreshold).eiPremiums()).isEqualByComparingTo("14.45");
    }

    /**
     * Day-1 and month-end birth and death date boundaries across CPT30 (with employment) and Schedule 8 (self-employed
     * only) at ages 18, 65 and 70.
     */
    @Test
    void dayOneAndMonthEndBirthAndDeathBoundaries() {
        var cases = List.of(
                // Born Jan 1, turning 70: Schedule 8 allows January election/revocation (s. 13(1.2)(c)), CPT30 ends Dec
                // prior.
                PayrollReturnModel.SelfEmployedCase.builder()
                        .year(WORKED)
                        .inflation(BigDecimal.ZERO)
                        .birthDate(LocalDate.parse("1956-01-01"))
                        .dateOfDeath(LocalDate.parse("2026-01-01"))
                        .electedToStop(YearMonth.parse("2026-01"))
                        .disabledMonths(Set.of())
                        .slips(List.of())
                        .selfEmployedEarnings(amount("50000"))
                        .build(),
                // Born Dec 31, turning 65: CPT30 and Schedule 8 both start Jan of the next year.
                PayrollReturnModel.SelfEmployedCase.builder()
                        .year(WORKED)
                        .inflation(BigDecimal.ZERO)
                        .birthDate(LocalDate.parse("1961-12-31"))
                        .dateOfDeath(LocalDate.parse("2026-12-31"))
                        .disabledMonths(Set.of())
                        .slips(List.of(PayrollReturnModel.Slip.builder()
                                .pensionable(amount("50000"))
                                .insurable(amount("50000"))
                                .cpp(amount("2766.75"))
                                .secondCpp(BigDecimal.ZERO)
                                .ei(amount("815.00"))
                                .eiNotDeducted(BigDecimal.ZERO)
                                .build()))
                        .selfEmployedEarnings(amount("25000"))
                        .build(),
                // Born May 1, turning 65: CPT30 allows May election; Schedule 8 starts June.
                PayrollReturnModel.SelfEmployedCase.builder()
                        .year(WORKED)
                        .inflation(BigDecimal.ZERO)
                        .birthDate(LocalDate.parse("1961-05-01"))
                        .electedToStop(YearMonth.parse("2026-05"))
                        .disabledMonths(Set.of())
                        .slips(List.of(PayrollReturnModel.Slip.builder()
                                .pensionable(amount("50000"))
                                .insurable(amount("50000"))
                                .cpp(amount("2000"))
                                .secondCpp(BigDecimal.ZERO)
                                .ei(amount("815.00"))
                                .eiNotDeducted(BigDecimal.ZERO)
                                .build()))
                        .selfEmployedEarnings(amount("25000"))
                        .build(),
                // Born May 31, turning 18 with month-end death.
                PayrollReturnModel.SelfEmployedCase.builder()
                        .year(WORKED)
                        .inflation(BigDecimal.ZERO)
                        .birthDate(LocalDate.parse("2008-05-31"))
                        .dateOfDeath(LocalDate.parse("2026-08-31"))
                        .disabledMonths(Set.of())
                        .slips(List.of())
                        .selfEmployedEarnings(amount("30000"))
                        .build());
        for (var c : cases) {
            assertThat(differences(c)).as("%s", c).isEmpty();
        }
    }

    /** One employee aged 75 (monthly) or 40, nothing claimed; the employer compliant and its payroll tax eligible. */
    private static Employer employer(Year year, Frequency f, @Nullable LocalDate periodEnd, List<Paid> pays) {
        return Employer.builder()
                .year(year)
                .inflation(BigDecimal.ZERO)
                .employees(List.of(Employee.builder()
                        .frequency(f)
                        .periodEnd(periodEnd)
                        .age(f == Frequency.MONTHLY ? 75 : 40)
                        .disabledMonths(Set.of())
                        .additionalTax(BigDecimal.ZERO)
                        .northern(BigDecimal.ZERO)
                        .authorized(Authorized.NONE)
                        .pays(pays)
                        .build()))
                .remitting(Remitting.builder()
                        .compliant(true)
                        .associatedMonthly(Map.of())
                        .build())
                .healthTax(HealthTax.builder()
                        .eligible(true)
                        .groups(List.of())
                        .otherPaid(List.of())
                        .build())
                .build();
    }

    private static BigDecimal amount(String amount) {
        return new BigDecimal(amount);
    }

    private void sweep(List<Case> cases) {
        var failures = new ArrayList<String>();
        for (Case c : cases) {
            differences(c).forEach(d -> failures.add(d + "  " + c));
        }
        assertThat(failures).as("of %s cases", cases.size()).isEmpty();
    }

    static List<String> differences(Case c) {
        return differences(PayrollDraws.employer(c));
    }

    static List<String> differences(PayrollReturnModel.SelfEmployedCase c) {
        return comparePaths(PayrollReturnModel.paths(PayrollReturnModel.onReturn(c)), PayrollEngine.onReturn(c));
    }

    /** By employer, the whole response by its JSON paths, each side's fields the other lacks flagged. */
    static List<String> differences(Employer given) {
        Employer e = given;
        return comparePaths(PayrollYearModel.paths(PayrollYearModel.calculate(e)), PayrollEngine.calculateYear(e));
    }

    private static List<String> comparePaths(Map<String, String> model, Map<String, String> engine) {
        var differences = new ArrayList<String>();
        model.forEach((field, value) -> {
            if (!agrees(value, engine.get(field))) {
                differences.add(field + ": model " + value + ", engine " + engine.get(field));
            }
        });
        engine.keySet().stream()
                .filter(field -> !model.containsKey(field))
                .forEach(field -> differences.add(field + ": model none, engine " + engine.get(field)));
        return differences;
    }

    /**
     * Exactly (docs/testing.md, Reference models: the comparison): an amount, the model's written at its line's
     * precision, or a rate or a count, as a number; what isn't one (a type, a date) as text.
     */
    static boolean agrees(String model, @Nullable String engine) {
        if (engine == null) {
            return false;
        }
        var amounts = amounts(model, engine);
        if (amounts == null) {
            return model.equals(engine);
        }
        return amounts[0].compareTo(amounts[1]) == 0;
    }

    private static BigDecimal @Nullable [] amounts(String model, String engine) {
        try {
            return new BigDecimal[] {new BigDecimal(model), new BigDecimal(engine)};
        } catch (NumberFormatException notAnAmount) {
            return null;
        }
    }

    private List<Year> years() {
        return PayrollDraws.OFFERED.stream()
                .filter(y -> y.getValue() <= PayrollLaw.LAST_PUBLISHED.getValue() + 8 || y.getValue() % 10 == 0)
                .toList();
    }

    private static List<BigDecimal> cents(int... values) {
        return java.util.Arrays.stream(values)
                .mapToObj(v -> BigDecimal.valueOf(v, 2))
                .toList();
    }

    private static YearToDate.YearToDateBuilder ytd() {
        return YearToDate.NONE.toBuilder();
    }

    /** The year the cases worked by hand are of, and a probe's unless it sets its own. */
    static final Year WORKED = Year.of(2026);

    static Case.CaseBuilder base(Frequency frequency) {
        return Case.builder()
                .year(WORKED)
                .inflation(BigDecimal.ZERO)
                .frequency(frequency)
                .grossPay(BigDecimal.ZERO)
                .arrears(BigDecimal.ZERO)
                .bonus(BigDecimal.ZERO)
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(BigDecimal.ZERO)
                .bonusRpp(BigDecimal.ZERO)
                .bonusNonCash(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .authorized(Authorized.NONE)
                .northern(BigDecimal.ZERO)
                .age(40)
                .disabledMonths(Set.of())
                .additionalTax(BigDecimal.ZERO)
                .ytd(YearToDate.NONE);
    }
}
