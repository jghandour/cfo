package com.jagsits.financial.planning.household.income;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.payroll.PayPeriodRequest;
import com.jagsits.financial.payroll.PayrollCalculator;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.planning.business.PayrollYearRequests;
import com.jagsits.financial.planning.common.AmountRule;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * The plan's salaries as each employer's year of payroll, the payroll calculator's request: an employee's pays from
 * January, those before the projection start counting toward the year's maximums, each with what's paid with it.
 * Not {@code planning.projection.PayrollRequests}, which maps the plan for the payroll page's Fill from plan: this side
 * can't see the corporation model that one reads.
 */
@RequiredArgsConstructor
final class PayrollRequests {

    private final LocalDate startDate;
    private final Set<AccountId> rrspAccounts;
    private final Set<AccountId> groupRrspAccounts;
    /** A salary payment's part that's owed from earlier pays, by its date. */
    private final Map<IncomeId, Map<LocalDate, Money>> arrears;

    /** Each income's employment, by the income. */
    private final Map<IncomeId, IncomeEmployment> employments;

    private final IncomeProjector.ExcludedEmployment excludedEmployment;

    /**
     * @param pays the pays the request takes, in order: a pay into an RRSP deducted with a later one isn't among them
     * @param periodPays each bonus's salary's pay in the bonus's pay period, by identity (as two pays alike, one
     *     salary's, on one day, of one amount, are equal records but each its own pay): its stub gives the bonus's
     *     {@code payPeriodRegularRemuneration}
     * @param lastPays each salary's last pay of the year, by the salary: the period a bonus early next year can fall in
     * @param intoRrsp each pay's RRSP pays deducted with it (not a group RRSP's), by identity, in order
     */
    @Builder(toBuilder = true)
    record EmployeePays(
            PersonId personId,
            List<IncomePayment> pays,
            Map<IncomePayment, IncomePayment> periodPays,
            Map<IncomeId, IncomePayment> lastPays,
            Map<IncomePayment, List<IncomePayment>> intoRrsp,
            PayrollRequest.Employee employee) {

        // By identity on purpose: two pays alike are each their own; kept unmodifiable as a Map.
        @SuppressWarnings("IdentityHashMapUsage")
        EmployeePays {
            requireNonNull(personId);
            pays = List.copyOf(pays);
            periodPays = Collections.unmodifiableMap(new IdentityHashMap<>(periodPays));
            lastPays = Map.copyOf(lastPays);
            intoRrsp = Collections.unmodifiableMap(new IdentityHashMap<>(intoRrsp));
            requireNonNull(employee);
        }

        /**
         * These pays with the earlier payments' CPP and EI not deducted and not recovered as of the first of them, the
         * year before's payroll's (CPP Act s. 21(4), EI Act s. 82(6)).
         */
        EmployeePays withDeductionsNotRecovered(List<PayPeriodRequest.DeductionNotRecovered> notRecovered) {
            return toBuilder()
                    .employee(employee.toBuilder()
                            .deductionsNotRecovered(notRecovered)
                            .build())
                    .build();
        }

        /**
         * What each RRSP pay deducted with a pay deposits: all of them where the payroll calculator deducted the pay's
         * premiums ({@code deducted}, in the pays' order: {@link #premiumsDeducted}), none where it didn't, the
         * calculator taking a premium no one states the deduction of whole or not at all. What wasn't deducted isn't
         * contributed: the plan pays the RRSP only through the pay, and the money stays in the pay's net pay.
         */
        IdentityHashMap<IncomePayment, Money> intoRrspSent(List<Money> deducted) {
            var sent = new IdentityHashMap<IncomePayment, Money>();
            for (int k = 0; k < pays.size(); k++) {
                var into = intoRrsp.getOrDefault(pays.get(k), List.of());
                boolean taken = !into.stream()
                        .map(IncomePayment::gross)
                        .collect(Money.summing())
                        .isGreaterThan(deducted.get(k));
                for (var q : into) {
                    sent.put(q, taken ? q.gross() : Money.ZERO);
                }
            }
            return sent;
        }

        /**
         * The RRSP premiums a pay's stub deducted from its cash, as far as it bore them: its F and F3 less those the
         * employer pays the plan itself.
         */
        static Money premiumsDeducted(PayrollCalculator.PayPeriodDeductions stub) {
            return stub.registeredPlanContributions()
                    .plus(stub.bonusRegisteredPlanContributions())
                    .minus(stub.employerPaidPremiums());
        }

        /**
         * These pays with each bonus's pay period's regular remuneration (Income Tax Regulations s. 103(2)(a)(i)) as
         * the payroll calculator gave that pay ({@code stubs}, in the pays' order).
         */
        EmployeePays withPeriodsRegular(List<PayrollCalculator.PayPeriodDeductions> stubs) {
            var requests = employee.getPays();
            var given = new ArrayList<PayPeriodRequest>();
            for (int k = 0; k < pays.size(); k++) {
                var period = periodPays.get(pays.get(k));
                given.add(
                        period == null
                                ? requests.get(k)
                                : requests.get(k).withPayPeriodRegularRemuneration(regular(indexOf(period), stubs)));
            }
            return toBuilder()
                    .employee(employee.toBuilder().pays(given).build())
                    .build();
        }

        /** Each salary's last pay of the year as the payroll calculator gave it ({@code stubs}, in the pays' order). */
        Map<IncomeId, LastPay> lastPays(List<PayrollCalculator.PayPeriodDeductions> stubs) {
            var last = new HashMap<IncomeId, LastPay>();
            lastPays.forEach((salary, pay) -> last.put(
                    salary,
                    LastPay.builder()
                            .date(pay.date())
                            .regular(regular(indexOf(pay), stubs))
                            .build()));
            return last;
        }

        // Identity on purpose: two pays alike, one salary's, on one day, of one amount, are each their own.
        @SuppressWarnings("ReferenceEquality")
        private int indexOf(IncomePayment pay) {
            return IntStream.range(0, pays.size())
                    .filter(k -> pays.get(k) == pay)
                    .findFirst()
                    .orElseThrow();
        }

        /**
         * The k-th pay's regular remuneration as it was paid, and what s. 100(3) took off it as its stub has it: its F,
         * F2, U1 and F5A as deducted.
         */
        private PayPeriodRequest.RegularRemuneration regular(int k, List<PayrollCalculator.PayPeriodDeductions> stubs) {
            var request = employee.getPays().get(k);
            var stub = stubs.get(k);
            return PayPeriodRequest.RegularRemuneration.builder()
                    .grossPay(request.getGrossPay())
                    .arrears(request.getArrears())
                    .taxableBenefits(request.getTaxableBenefits())
                    .registeredPlanContributions(stub.registeredPlanContributions())
                    .supportPayments(stub.supportPayments())
                    .unionDues(stub.unionDues())
                    .enhancedCpp(stub.enhancedCpp())
                    .build();
        }
    }

    /** A salary's last pay of a year: its date, and its regular remuneration as the payroll calculator gave it. */
    @Builder(toBuilder = true)
    record LastPay(LocalDate date, PayPeriodRequest.RegularRemuneration regular) {

        LastPay {
            requireNonNull(date);
            requireNonNull(regular);
        }
    }

    /** The employer's year: its employees' pays, the plan's prices and wages. */
    static PayrollRequest year(List<PayrollRequest.Employee> employees, InflationIndex prices, InflationIndex wages) {
        return PayrollYearRequests.year(employees, prices, wages);
    }

    /**
     * The person's pays from one employer in the year, in order, with what their CPP months read: their birth date, a
     * death in the year or before, an election to stop (its month in the year it's made, every pay stopped in the years
     * after) and the months their CPP excludes by reason of disability; the employer's {@code benefits} given with its
     * pays from the projection start, spread evenly (T4130) as a yearly figure is ({@link AmountRule.Yearly}: by the
     * running total, at the cent). A one-time salary paid while a regular one is
     * being paid is no ordinary remuneration ({@code notOnPayDay}, CPP Regulations s. 3), even on a regular pay day,
     * being paid for no pay period's employment, so takes no share of the basic exemption (s. 5(3)); paid where none
     * is, its share is s. 5(5)(c)'s on the days it's paid for ({@code daysInPayPeriod}). The employee's pay period is
     * the most frequent regular salary's being paid: another regular salary of the employer's at a longer frequency,
     * paid while a more frequent one is, is paid for its own longer period, not the pay period's employment, so is
     * {@code notOnPayDay} too; paid where none is, it's the usual period's.
     * With no pays, the death in the year is the employee's ({@code dateOfDeath}).
     * <p>
     * A pay into an RRSP is deducted with the employer's next pay, as part of it: its premium T4127's F, the whole pay,
     * of which the payroll calculator deducts what the pay's cash bears after its tax, CPP and EI
     * ({@link EmployeePays#intoRrspSent}), pensionable, and insurable unless it's into a group RRSP. With no pay after
     * it, it's a pay of its own on its own pay day (CPP Regulations s. 5(5): its frequency's share of the basic
     * exemption). A salary payment's part owed from earlier pays is the pay's arrears: the remuneration of the period
     * it's paid in (Income Tax Regulations s. 102(1), not a bonus under s. 103). A salary owed at the death and paid to
     * the heir is a pay owed at the death, all of it arrears, given no benefits.
     * <p>
     * A bonus is a non-periodic payment of its salary's employer (Income Tax Regulations s. 103(1), (2)), a pay of its
     * own on its own date with no gross pay, the payroll calculator's bonus paid alone, at the salary's pay periods (s.
     * 103(2)(a)(ii), T4127's P), after the salary's pay of the same day. Its s. 103(2)(a)(i) regular remuneration is
     * the salary's pay in its pay period: one of the year's ({@link EmployeePays#periodPays}, its stub's to come), or
     * the year before's last ({@code lastYear}, its stub's given: the year before's payroll's, or before the plan's
     * first year the plan's). One into an RRSP is its premium, T4127's F3, of which the calculator deducts what it
     * bears after its CPP, EI and tax, as a salary's pay into one is; one into a group RRSP is the employer's
     * contribution, its non-cash benefit too (pensionable, not insurable), as a salary's pay into one is a taxable
     * benefit. A bonus owed at the death is one too. No benefits are spread over a bonus, nor an RRSP pay deducted with
     * it.
     */
    EmployeePays employee(
            Year year,
            Taxpayer person,
            PayrollDeductionCalculator.Contributor contributor,
            List<IncomePayment> pays,
            Money benefits,
            Map<IncomeId, LastPay> lastYear) {
        var death = Optional.ofNullable(contributor.dateOfDeath())
                .filter(d -> !Year.from(d).isAfter(year));
        var regular = pays.stream()
                .filter(p -> !rrspAccounts.contains(p.toAccountId()) && !isBonus(p))
                .toList();
        var carried = new IdentityHashMap<IncomePayment, List<IncomePayment>>();
        var alone = Collections.newSetFromMap(new IdentityHashMap<IncomePayment, Boolean>());
        var periodPays = new IdentityHashMap<IncomePayment, IncomePayment>();
        var lastYears = new IdentityHashMap<IncomePayment, PayPeriodRequest.RegularRemuneration>();
        for (var p : pays) {
            if (isBonus(p)) {
                carried.put(p, new ArrayList<>());
                payPeriodsPay(p, regular)
                        .ifPresentOrElse(
                                with -> periodPays.put(p, with),
                                () -> lastYearsPeriod(p, lastYear).ifPresent(r -> lastYears.put(p, r)));
                continue;
            }
            if (!rrspAccounts.contains(p.toAccountId())) {
                carried.computeIfAbsent(p, _ -> new ArrayList<>());
                continue;
            }
            var with =
                    regular.stream().filter(r -> !r.date().isBefore(p.date())).findFirst();
            if (with.isPresent()) {
                carried.computeIfAbsent(with.get(), _ -> new ArrayList<>()).add(p);
            } else {
                alone.add(p);
                carried.put(p, new ArrayList<>());
            }
        }
        var payDates = pays.stream()
                .filter(carried::containsKey)
                .sorted(comparing(IncomePayment::date).thenComparing(this::isBonus))
                .toList();
        int benefitPays = benefits.isPositive()
                ? (int) payDates.stream()
                        .filter(p -> !p.date().isBefore(startDate) && !owedAtDeath(p) && !isBonus(p))
                        .count()
                : 0;
        // Shared as a yearly figure over its pays is: by the running total, at the cent.
        var benefitRule = AmountRule.Yearly.builder()
                .yearly(_ -> benefits)
                .read(_ -> TablesUsed.NONE)
                .build();
        // The employee's pay days are the regular salaries' (CPP Regulations s. 3: "the day on which remuneration
        // ordinarily is paid"): a one-time salary paid while one is being paid, on or after one of its pays (this
        // year's, or the year before's last) and on or before another this year, is paid on none of its pay days, so
        // takes no share of the basic exemption (s. 5(3)). Paid where none is, its day is its pay day and its pay
        // period the period it's paid for, the employee ordinarily paid at no frequency (s. 5(5)(c)).
        var regularPays = payDates.stream()
                .filter(p -> !isBonus(p) && employment(p).frequency().isRecurring())
                .toList();
        var regularDays = regularPays.stream().map(IncomePayment::date).collect(Collectors.toCollection(TreeSet::new));
        boolean paidLastYear = regularPays.stream().anyMatch(p -> lastYear.containsKey(p.getIncomeId()));
        Predicate<IncomePayment> offPayDays =
                p -> (paidLastYear || regularDays.floor(p.date()) != null) && regularDays.ceiling(p.date()) != null;
        // The usual period the employee is paid for on a pay day (CPP Regulations s. 3, "pay period") is the most
        // frequent regular salary's being paid then; another regular salary of the employer's, paid at a longer
        // frequency while a more frequent one is being paid (on or after one of its pays, this year's or the year
        // before's last, and on or before another this year), is paid for employment in its own longer period, not in
        // the pay period, so is no ordinary remuneration either, on or off a pay day (s. 5(3)). Paid where none is,
        // its period is the usual one.
        var daysByFrequency = new HashMap<Frequency, TreeSet<LocalDate>>();
        var lastYearByFrequency = new HashSet<Frequency>();
        regularPays.forEach(p -> {
            var frequency = employment(p).frequency();
            daysByFrequency.computeIfAbsent(frequency, _ -> new TreeSet<>()).add(p.date());
            if (lastYear.containsKey(p.getIncomeId())) {
                lastYearByFrequency.add(frequency);
            }
        });
        Predicate<IncomePayment> otherPeriods = p -> !isBonus(p)
                && employment(p).frequency().isRecurring()
                && daysByFrequency.entrySet().stream()
                        .anyMatch(e -> e.getKey().getPaymentsPerYear()
                                        > employment(p).frequency().getPaymentsPerYear()
                                && (lastYearByFrequency.contains(e.getKey())
                                        || e.getValue().floor(p.date()) != null)
                                && e.getValue().ceiling(p.date()) != null);
        var payDays = payDays(regularPays, otherPeriods);
        int benefitsGiven = 0;
        var requests = new ArrayList<PayPeriodRequest>();
        var intoRrsp = new IdentityHashMap<IncomePayment, List<IncomePayment>>();
        for (var p : payDates) {
            Money benefit = Money.ZERO;
            if (!p.date().isBefore(startDate) && !owedAtDeath(p) && !isBonus(p) && benefitsGiven < benefitPays) {
                benefitsGiven++;
                benefit = benefitRule.payment(year, benefitsGiven, benefitPays);
            }
            boolean groupAlone = alone.contains(p) && groupRrspAccounts.contains(p.toAccountId());
            boolean bonusAlone = isBonus(p);
            boolean oneTime = !employment(p).frequency().isRecurring();
            boolean offPayDay = (oneTime && offPayDays.test(p)) || otherPeriods.test(p);
            Money owedPart = bonusAlone
                    ? Money.ZERO
                    : owedAtDeath(p)
                            ? p.gross()
                            : arrears.getOrDefault(p.getIncomeId(), Map.of()).getOrDefault(p.date(), Money.ZERO);
            Money gross = groupAlone || bonusAlone ? Money.ZERO : p.gross().minus(owedPart);
            Money bonus = bonusAlone ? p.gross() : Money.ZERO;
            Money intoPlans = alone.contains(p) ? p.gross() : Money.ZERO;
            Money employerPaid = Money.ZERO;
            for (var q : getRequired(carried, p)) {
                intoPlans = intoPlans.plus(q.gross());
                if (groupRrspAccounts.contains(q.toAccountId())) {
                    benefit = benefit.plus(q.gross());
                    employerPaid = employerPaid.plus(q.gross());
                } else {
                    gross = gross.plus(q.gross());
                    intoRrsp.computeIfAbsent(p, _ -> new ArrayList<>()).add(q);
                }
            }
            if (groupAlone) {
                benefit = benefit.plus(p.gross());
                employerPaid = employerPaid.plus(p.gross());
            }
            Money bonusPremiums = bonusAlone && rrspAccounts.contains(p.toAccountId()) ? bonus : Money.ZERO;
            Money bonusNonCash = bonusAlone && groupRrspAccounts.contains(p.toAccountId()) ? bonus : Money.ZERO;
            requests.add(PayrollYearRequests.pay(year, contributor.birthDate(), contributor.electedToStop())
                    .frequency(payPeriods(employment(p).frequency()))
                    .payDate(p.date())
                    .payDay(payDays.get(p))
                    .grossPay(gross)
                    .arrears(groupAlone ? Money.ZERO : owedPart)
                    .bonus(bonus)
                    .bonusRegisteredPlanContributions(bonusPremiums)
                    .bonusNonCashBenefit(bonusNonCash)
                    .bonusEmployerPaidRegisteredPlanContributions(bonusPremiums.min(bonusNonCash))
                    .taxableBenefits(benefit)
                    .registeredPlanContributions(intoPlans)
                    .employerPaidRegisteredPlanContributions(employerPaid)
                    .age(year.getValue() - person.getBirthDate().getYear())
                    .dateOfDeath(death.orElse(null))
                    .province(employment(p).findProvinceOfEmployment().orElseGet(() -> person.provinceIn(year)))
                    .eiExempt(eiExempt(person, p))
                    .owedAtDeath(owedAtDeath(p))
                    .notOnPayDay(offPayDay)
                    // A bonus's is no pay period's: it takes no share of the exemption (s. 5(3)).
                    .daysInPayPeriod(
                            oneTime && !offPayDay && !bonusAlone ? employment(p).getDaysInPayPeriod() : null)
                    .payPeriodRegularRemuneration(lastYears.get(p))
                    .build());
        }
        var lastPays = new HashMap<IncomeId, IncomePayment>();
        regular.stream().filter(p -> !owedAtDeath(p)).forEach(p -> lastPays.put(p.getIncomeId(), p));
        return EmployeePays.builder()
                .personId(person.getId())
                .pays(payDates)
                .periodPays(periodPays)
                .lastPays(lastPays)
                .intoRrsp(intoRrsp)
                .employee(PayrollRequest.Employee.builder()
                        .name(person.getName())
                        .disabledMonths(contributor.disabledMonths())
                        // With no pays, the death is the employee's: what's outstanding lapses at it.
                        .dateOfDeath(
                                requests.isEmpty()
                                        ? death.filter(d -> Year.from(d).equals(year))
                                                .orElse(null)
                                        : null)
                        .pays(requests)
                        .build())
                .build();
    }

    /**
     * The pay day of the pay period each pay of another regular salary of a frequency is a payment of, where it's paid
     * on another day (CPP Regulations s. 3: "pay day", "pay period"): the employee's pay period is that of the salary of
     * the frequency whose pays fall latest in the cycle (a convention), so each pay of another is a payment of the
     * period ending on that salary's next pay day after it, where one falls within the pay's own next period; none where
     * none does (its own period's). The latest is the salary leaving the fewest of the others' pays without one, so the
     * year has no more pay periods than it must, whatever the order the salaries are listed in; a tie goes to the salary
     * whose first pay of the year is latest, then by its id. A pay owed at the death, into an RRSP or paid for its own
     * longer period ({@code notOnPayDay}) is no pay period's of the year.
     */
    private IdentityHashMap<IncomePayment, LocalDate> payDays(
            List<IncomePayment> regularPays, Predicate<IncomePayment> otherPeriods) {
        var byFrequency = new HashMap<Frequency, List<IncomePayment>>();
        regularPays.stream()
                .filter(p -> !owedAtDeath(p) && !rrspAccounts.contains(p.toAccountId()) && !otherPeriods.test(p))
                .forEach(p -> byFrequency
                        .computeIfAbsent(employment(p).frequency(), _ -> new ArrayList<>())
                        .add(p));
        var payDays = new IdentityHashMap<IncomePayment, LocalDate>();
        byFrequency.forEach((frequency, pays) -> {
            var salaries = pays.stream()
                    .map(IncomePayment::getIncomeId)
                    .distinct()
                    .sorted(comparing(IncomeId::value))
                    .toList();
            if (salaries.size() < 2) {
                return;
            }
            var latest = new IdentityHashMap<IncomePayment, LocalDate>();
            LocalDate latestFirst = LocalDate.MIN;
            for (var salary : salaries) {
                var named = payDaysOf(frequency, pays, salary);
                LocalDate first = pays.stream()
                        .filter(p -> p.getIncomeId().equals(salary))
                        .map(IncomePayment::date)
                        .min(naturalOrder())
                        .orElseThrow();
                if (named.size() > latest.size() || (named.size() == latest.size() && first.isAfter(latestFirst))) {
                    latest = named;
                    latestFirst = first;
                }
            }
            payDays.putAll(latest);
        });
        return payDays;
    }

    /**
     * Each other salary's pay with {@code salary}'s next pay day after it, where one falls within the pay's own next
     * period.
     */
    private static IdentityHashMap<IncomePayment, LocalDate> payDaysOf(
            Frequency frequency, List<IncomePayment> pays, IncomeId salary) {
        var days = pays.stream()
                .filter(p -> p.getIncomeId().equals(salary))
                .map(IncomePayment::date)
                .collect(Collectors.toCollection(TreeSet::new));
        var named = new IdentityHashMap<IncomePayment, LocalDate>();
        pays.stream().filter(p -> !p.getIncomeId().equals(salary)).forEach(p -> {
            var day = days.ceiling(p.date());
            var next = frequency.paymentDates(p.date()).skip(1).findFirst().orElseThrow();
            if (day != null && day.isAfter(p.date()) && day.isBefore(next)) {
                named.put(p, day);
            }
        });
        return named;
    }
    /**
     * The salary's pay in the pay period the bonus is paid in (Income Tax Regulations s. 103(2)(a)(i): "the amount of
     * regular remuneration paid ... in the pay period in which the remuneration is paid"; s. 100(1)'s pay period a
     * week, two weeks, a month...): a salary's pay periods start on its pay days, its schedule stepping from its start,
     * so the period runs from a pay to the salary's next (after its last, a period of its frequency on). Empty where
     * the salary has no pay of the year in it: the bonus is paid alone.
     */
    private Optional<IncomePayment> payPeriodsPay(IncomePayment bonus, List<IncomePayment> regular) {
        var salary = employment(bonus).getBonusToId();
        var salaryPays = regular.stream()
                .filter(r -> r.getIncomeId().equals(salary) && owedAtDeath(r) == owedAtDeath(bonus))
                .toList();
        IncomePayment period = null;
        for (var r : salaryPays) {
            if (r.date().isAfter(bonus.date())) {
                return Optional.ofNullable(period);
            }
            period = r;
        }
        if (period == null) {
            return Optional.empty();
        }
        return bonus.date().isBefore(periodEnd(salary, period.date())) ? Optional.of(period) : Optional.empty();
    }

    /**
     * For a bonus with no pay of the year in its pay period: the salary's last pay of the year before where the bonus
     * falls in its period (s. 103(2)(a)(i) has no "in the year"), as the year before's payroll gave it.
     */
    private Optional<PayPeriodRequest.RegularRemuneration> lastYearsPeriod(
            IncomePayment bonus, Map<IncomeId, LastPay> lastYear) {
        var salary = employment(bonus).getBonusToId();
        return Optional.ofNullable(lastYear.get(salary))
                .filter(_ -> !owedAtDeath(bonus))
                .filter(last -> bonus.date().isBefore(periodEnd(salary, last.date())))
                .map(LastPay::regular);
    }

    /**
     * The end of a salary's pay period from its pay on {@code paid}: its next pay day, the period's first day after.
     */
    private LocalDate periodEnd(IncomeId salary, LocalDate paid) {
        return payPeriods(getRequired(employments, salary).frequency())
                .paymentDates(paid)
                .skip(1)
                .findFirst()
                .orElseThrow();
    }

    /**
     * The pay's employment isn't insurable: where its payer is a plan corporation, excluded by EI Act s. 5(2)(b) or (i)
     * on the pay's day ({@link IncomeProjector.ExcludedEmployment}); or stated so ({@code eiExempt}: a payer outside the
     * plan, or persons not related who don't deal at arm's length in fact).
     */
    private boolean eiExempt(Taxpayer person, IncomePayment p) {
        var employment = employment(p);
        return employment.eiExempt()
                || employment
                        .findPayerId()
                        .filter(payer -> excludedEmployment.excluded(
                                person.getId(), payer, p.date(), employment.deemedAtArmsLength()))
                        .isPresent();
    }

    private boolean isBonus(IncomePayment p) {
        return employment(p).isBonus();
    }

    private IncomeEmployment employment(IncomePayment p) {
        return getRequired(employments, p.getIncomeId());
    }

    private static boolean owedAtDeath(IncomePayment p) {
        return p.type() == IncomePayment.Type.SALARY_OWED_AT_DEATH;
    }

    /** The months of {@code year} a disability excludes from the contributory period (s. 12(1)(b)), in order. */
    static Set<Integer> disabledMonths(Year year, Predicate<YearMonth> excludedByDisability) {
        return IntStream.rangeClosed(1, 12)
                .filter(month -> excludedByDisability.test(year.atMonth(month)))
                .boxed()
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /** A single salary payment is the year's one pay period (T4127's P of 1), as a yearly salary's is. */
    private static Frequency payPeriods(Frequency frequency) {
        return frequency.isRecurring() ? frequency : Frequency.YEARLY;
    }
}
