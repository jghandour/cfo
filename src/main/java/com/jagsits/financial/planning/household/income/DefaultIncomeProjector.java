package com.jagsits.financial.planning.household.income;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.payroll.PayPeriodRequest;
import com.jagsits.financial.payroll.PayrollCalculator;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppRules;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.personal.tax.TaxpayerIncome;
import com.jagsits.financial.planning.common.AmountRule;
import com.jagsits.financial.planning.common.AmountTables;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.person.CppPension;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Payments before the projection start aren't deposited, but the start year's paid then are on its return (ITA s. 3:
 * its slips are the year's) with what was deducted and withheld from them: its pays (the T4), its CPP and OAS pensions,
 * the dividends and other incomes from outside the plan; a plan corporation's dividends before the start are on neither
 * its books nor the return. Its salary paid then counts as earned income for next year's RRSP room. Dividends are paid
 * in full and aren't earned income.
 * <p>
 * Each employer deducts CPP, EI and income tax from its pays as CRA's payroll deductions formulas give them (T4127,
 * through the payroll calculator), each pay to the cent, up to the year's maximums on its own pays; each salary payment
 * deposits its net pay, never below nil. Salary paid into an RRSP is deducted with the employer's next pay, or is a pay
 * of its own when none follows it, and goes in as what the calculator deducts of it, the pay's cash bearing the tax,
 * CPP and EI first; what the cash can't bear isn't contributed. What a pay couldn't deduct the employer remits and
 * bears, recovered from a later pay or, its 12 months over, the employee's benefit (CPP Act s. 21(4), EI Act s. 82(6),
 * ITA s. 6(1)(a)), carried from year to year while the employee lives. The return claims the year's CPP and EI as the year's T4s require them, on their
 * pensionable and insurable earnings (boxes 26 and 24), and refunds what the pays deducted past it (Schedule 8,
 * T2204). The YMPE, YAMPE and EI maximum grow with the plan's wages from the reference year; the CPP basic
 * exemption is fixed.
 */
class DefaultIncomeProjector implements IncomeProjector {

    private final IncomeTables tables;
    private final PayrollDeductionCalculator payrollDeductions;
    private final PayrollCalculator payrollCalculator;
    private final AmountTables amountTables;
    private final GovernmentPensionSchedule pensions;

    DefaultIncomeProjector(
            IncomeTables tables,
            CppCalculator cppCalculator,
            CppRules cppRules,
            PayrollDeductionCalculator payrollDeductions,
            OasRules oasRules,
            PayrollCalculator payrollCalculator,
            BenefitPaymentDates paymentDates,
            AmountTables amountTables) {
        this.tables = tables;
        this.payrollDeductions = payrollDeductions;
        this.payrollCalculator = payrollCalculator;
        this.amountTables = amountTables;
        this.pensions = new GovernmentPensionSchedule(tables, cppCalculator, cppRules, oasRules, paymentDates);
    }

    @Override
    public List<LifeEvent> pensionStarts(Timeline timeline, LifeEvents known) {
        return pensions.starts(timeline, known);
    }

    @Override
    public List<IncomeYear> project(IncomePlan plan) {
        var incomes = plan.incomes();
        var employments = IncomeEmployment.of(incomes, plan.rrspAccounts());
        var scheduled = new ScheduledPays();
        for (var income : incomes) {
            var employment = getRequired(employments, income.getId());
            scheduledPays(plan, income, employment, scheduled)
                    .ifPresent(owed -> arrears(plan, income, employment, owed, scheduled));
        }
        var booked = pensions(plan, employments, scheduled.byYear());
        var payrolls = new PayrollYears(plan, employments, scheduled, booked);
        return plan.timeline().years().map(payrolls::year).toList();
    }

    /**
     * The income's pays on its schedule, each what its payer could pay of what it asked. A salary its payer couldn't
     * pay is still owed (ITA s. 5 taxes it when received): asked again with the next pay, and after the last on each
     * December 31 while the person lives ({@link #arrears}).
     *
     * @return what's still owed after its last pay, if any
     */
    private Optional<Owed> scheduledPays(
            IncomePlan plan, Income income, IncomeEmployment employment, ScheduledPays scheduled) {
        var timeline = plan.timeline();
        var person = timeline.getPerson(income.getPersonId());
        LocalDate start = income.getStartDate();
        LocalDate end = income.getEndDate();
        var type = income.paymentType();
        var perYear = paymentsByYear(income.getFrequency(), start, end, timeline);
        var caps = plan.paidCaps().getOrDefault(income.getId(), Map.of());
        var nonEligible = plan.nonEligibleShares().getOrDefault(income.getId(), Map.of());
        boolean owedOn = employment.findPayerId().isPresent() && type == IncomePayment.Type.SALARY;
        Money owed = Money.ZERO;
        LocalDate lastPay = null;
        var target = income.getAmount().rule(amountTables, plan.market());
        var paysMade = new HashMap<Year, Integer>();
        for (var date : dates(income.getFrequency(), start, end, plan.events().getDeath(person.getId()), timeline)) {
            var year = Year.from(date);
            int pays = perYear.getOrDefault(year, 1);
            // Paid at the cent, the year's estimate exact.
            Money gross = target.payment(year, paysMade.merge(year, 1, Integer::sum), pays);
            Money asked = gross.plus(owed);
            // What its payer can pay rounded down, as the payer pays it (CorporateYearRun): a dividend declared and
            // paid to the cent, the payer's books and the slip alike, as a salary is.
            Money paid = asked.min(caps.getOrDefault(date, asked).roundedTo(Money.CENT, RoundingMode.DOWN));
            owed = owedOn ? asked.minus(paid) : Money.ZERO;
            lastPay = date;
            Money retyped = retyped(type, asked, paid, nonEligible.getOrDefault(date, Ratio.ZERO));
            if (retyped.isPositive()) {
                add(
                        scheduled.byYear(),
                        IncomePayment.builder()
                                .date(date)
                                .incomeId(income.getId())
                                .personId(person.getId())
                                .type(IncomePayment.Type.NON_ELIGIBLE_DIVIDEND)
                                .gross(retyped)
                                .net(retyped)
                                .toAccountId(income.getToAccountId())
                                .tables(TablesUsed.NONE)
                                .build());
            }
            Money paidGross = paid.minus(retyped);
            add(
                    scheduled.byYear(),
                    IncomePayment.builder()
                            .date(date)
                            .incomeId(income.getId())
                            .personId(person.getId())
                            .type(type)
                            .gross(paidGross)
                            .net(paidGross)
                            .toAccountId(income.getToAccountId())
                            .tables(target.tables(Year.from(date)))
                            .annualWage(owedOn ? annualWage(income.getFrequency(), target, year) : null)
                            .claimGross(owedOn ? asked : null)
                            .build());
            scheduled.owedPart(income.getId(), date, paidGross.minus(gross));
        }
        if (lastPay == null || !owed.isPositive()) {
            return Optional.empty();
        }
        return Optional.of(Owed.builder()
                .lastPay(lastPay)
                .amount(owed)
                .annualWage(annualWage(income.getFrequency(), target, Year.from(lastPay)))
                .build());
    }

    private static Money annualWage(Frequency frequency, AmountRule.Scheduled target, Year year) {
        return switch (target) {
            case AmountRule.Yearly y -> y.payment(year, 1, 1);
            case AmountRule.PerPayment p -> p.payment(year, 1, 1).times(frequency.getPaymentsPerYear());
        };
    }

    /**
     * A salary still owed after its last pay, asked each December 31 after it while the person lives; after the death,
     * the estate's claim, paid to the heirs as the corporation can while an heir lives, or while the plan runs where
     * the estate leaves the household.
     */
    private static void arrears(
            IncomePlan plan, Income income, IncomeEmployment employment, Owed after, ScheduledPays scheduled) {
        var events = plan.events();
        var person = plan.timeline().getPerson(income.getPersonId());
        var caps = plan.paidCaps().getOrDefault(income.getId(), Map.of());
        LocalDate death = events.getDeath(person.getId());
        var heirs = heirs(person.getId(), death, events, plan.timeline());
        LocalDate last = heirs.isEmpty()
                ? events.estateLeavesHousehold(person.getId()) ? events.getLastDeath() : death
                : heirs.stream().map(events::getDeath).max(naturalOrder()).orElseThrow();
        var payer = employment.findPayerId().orElseThrow();
        LocalDate payerCloses = events.findClosing(payer).orElse(null);
        Money owed = after.amount();
        for (var date : arrearsDates(after.lastPay(), last, payerCloses, plan.timeline())) {
            // An attempt not yet made is asked whole, and the rest carried as if it paid nothing: the run says what it
            // could pay. A payer an earlier estate has wound up pays nothing, as a closed one.
            Money claim = owed;
            Money cap = events.dissolvedOn(payer, date) ? Money.ZERO : caps.get(date);
            Money paid = cap == null ? owed : owed.min(cap);
            if (cap != null) {
                owed = owed.minus(paid);
            }
            if (paid.isPositive()) {
                if (date.isAfter(death)) {
                    scheduled
                            .byYear()
                            .computeIfAbsent(Year.from(date), _ -> new ArrayList<>())
                            .add(IncomePayment.builder()
                                    .date(date)
                                    .incomeId(income.getId())
                                    .personId(person.getId())
                                    .heirs(heirs)
                                    .type(IncomePayment.Type.SALARY_OWED_AT_DEATH)
                                    .gross(paid)
                                    .net(paid)
                                    .toAccountId(income.getToAccountId())
                                    .annualWage(after.annualWage())
                                    .claimGross(claim)
                                    .build());
                } else {
                    add(
                            scheduled.byYear(),
                            IncomePayment.builder()
                                    .date(date)
                                    .incomeId(income.getId())
                                    .personId(person.getId())
                                    .type(income.paymentType())
                                    .gross(paid)
                                    .net(paid)
                                    .toAccountId(income.getToAccountId())
                                    .tables(TablesUsed.NONE)
                                    .annualWage(after.annualWage())
                                    .claimGross(claim)
                                    .build());
                    scheduled.owedPart(income.getId(), date, paid);
                }
            }
            if (!owed.isPositive()) {
                break;
            }
        }
    }

    /** The household's CPP and OAS pensions, and the benefits given with a plan corporation's pays, among the pays. */
    private GovernmentPensionSchedule.Booked pensions(
            IncomePlan plan, Map<IncomeId, IncomeEmployment> employments, Map<Year, List<IncomePayment>> byYear) {
        var payers = new HashMap<IncomeId, CorporationId>();
        employments.forEach((id, employment) -> employment.findPayerId().ifPresent(payer -> payers.put(id, payer)));
        var givenBenefits = GovernmentPensionSchedule.EmployeeBenefits.builder()
                .given(plan.employeeBenefits())
                .payers(payers)
                .rrspAccounts(plan.rrspAccounts())
                .bonuses(employments.keySet().stream()
                        .filter(id -> getRequired(employments, id).isBonus())
                        .collect(toSet()))
                .build();
        return pensions.addTo(byYear, plan, givenBenefits);
    }

    /** A salary still owed after its last pay, its date. */
    @Builder(toBuilder = true)
    private record Owed(LocalDate lastPay, Money amount, Money annualWage) {

        Owed {
            requireNonNull(lastPay);
            requireNonNull(amount);
            requireNonNull(annualWage);
        }
    }

    /**
     * The incomes' pays, whole calendar years including before the projection start, and each salary payment's part
     * that's owed from earlier pays: not ordinary remuneration for its pay period, so its CPP takes no share of the
     * basic exemption (CPP Regulations s. 5(3)), and T4127 takes it as a non-periodic payment.
     */
    private static final class ScheduledPays {

        private final Map<Year, List<IncomePayment>> byYear = new HashMap<>();
        private final Map<IncomeId, Map<LocalDate, Money>> arrears = new HashMap<>();

        Map<Year, List<IncomePayment>> byYear() {
            return byYear;
        }

        Map<IncomeId, Map<LocalDate, Money>> arrears() {
            return arrears;
        }

        void owedPart(IncomeId incomeId, LocalDate date, Money part) {
            if (part.isPositive()) {
                arrears.computeIfAbsent(incomeId, _ -> new HashMap<>()).put(date, part);
            }
        }
    }

    /**
     * The household's years of payroll, in order: each employer's year for its employees' pays, the year's return's
     * CPP and EI, and each pay's deposit. What a year leaves is the next one's: each salary's last pay, the CPP and EI
     * not recovered, the T4s filed.
     */
    private final class PayrollYears {

        private final IncomePlan plan;
        private final Map<IncomeId, IncomeEmployment> employments;
        private final Map<Year, List<IncomePayment>> byYear;
        private final GovernmentPensionSchedule.Booked booked;
        private final PayrollRequests requests;
        /** Each employer's salaries, by employee: what their T4 names. */
        private final Map<Employer, Map<PersonId, List<IncomeId>>> salaries = new HashMap<>();
        /**
         * Each salary's last pay of the year before, as its payroll gave it, or before the plan's first year as the
         * plan gives it: the pay period a January bonus can fall in.
         */
        private final Map<IncomeId, PayrollRequests.LastPay> lastPays = new HashMap<>();
        /**
         * Each employer's employees' CPP and EI not deducted and not recovered after the year before's last pay, its
         * payroll's, with the last pay they were paid: the next year's request's (CPP Act s. 21(4), EI Act s. 82(6)).
         */
        private final Map<Employer, Map<PersonId, NotRecovered>> carried = new HashMap<>();
        /**
         * Each employee's return of the year before as its T4s filed it: what a pay recovering its EI premiums not
         * deducted amends (EI Act s. 82(6), T4001).
         */
        private final Map<PersonId, FiledEarnings> filedLastYear = new HashMap<>();
        /** Cached CPP stop-contributing month per person (independent of calendar year). */
        private final Map<PersonId, Optional<java.time.YearMonth>> electedToStopCache = new HashMap<>();

        PayrollYears(
                IncomePlan plan,
                Map<IncomeId, IncomeEmployment> employments,
                ScheduledPays scheduled,
                GovernmentPensionSchedule.Booked booked) {
            this.plan = plan;
            this.employments = employments;
            this.byYear = scheduled.byYear();
            this.booked = booked;
            this.requests = new PayrollRequests(
                    plan.timeline().startDate(),
                    plan.rrspAccounts(),
                    plan.groupRrspAccounts(),
                    scheduled.arrears(),
                    employments,
                    plan.excludedEmployment());
            var incomes = plan.incomes();
            incomes.stream()
                    .filter(i -> i.paymentType() == IncomePayment.Type.SALARY)
                    .forEach(i -> salaries.computeIfAbsent(employer(i.getId()), _ -> new HashMap<>())
                            .computeIfAbsent(i.getPersonId(), _ -> new ArrayList<>())
                            .add(i.getId()));
            incomes.forEach(i -> i.findLastPayLastYear()
                    .ifPresent(last -> lastPays.put(
                            i.getId(),
                            PayrollRequests.LastPay.builder()
                                    .date(last.getPayDate())
                                    .regular(last.getRegularRemuneration())
                                    .build())));
            incomes.forEach(this::carryNotRecoveredAtStart);
        }

        /**
         * The first year's are the plan's: what each salary's employer failed to deduct before it, an employer's
         * salaries to one person together in their pays' date order, booked as if paid on the last of them (no pay of
         * the plan was).
         */
        private void carryNotRecoveredAtStart(Income income) {
            var entries = income.deductionsNotRecovered();
            if (entries.isEmpty()) {
                return;
            }
            var last = IncomePayment.builder()
                    .date(entries.stream()
                            .map(PayPeriodRequest.DeductionNotRecovered::getPayDate)
                            .max(Comparator.naturalOrder())
                            .orElseThrow())
                    .incomeId(income.getId())
                    .personId(income.getPersonId())
                    .type(IncomePayment.Type.SALARY)
                    .gross(Money.ZERO)
                    .net(Money.ZERO)
                    .toAccountId(income.getToAccountId())
                    .build();
            carried.computeIfAbsent(employer(income.getId()), _ -> new HashMap<>())
                    .merge(
                            income.getPersonId(),
                            NotRecovered.builder()
                                    .entries(entries)
                                    .lastPay(last)
                                    .build(),
                            NotRecovered::with);
        }

        IncomeYear year(Year year) {
            var all = byYear.getOrDefault(year, List.of());
            var hires = new LinkedHashMap<Employer, List<PayrollRequests.EmployeePays>>();
            var earned = new LinkedHashMap<PersonId, Earned>();
            for (var person : plan.timeline().people()) {
                earned.put(person.getId(), employee(year, person, all, hires));
            }
            var payrolls = new Payrolls();
            hires.forEach((employer, hired) -> payrolls.add(employer, payroll(employer, hired)));
            lastPays.putAll(payrolls.lastPays);
            carried.clear();
            carried.putAll(payrolls.notRecovered);
            var returns = onReturns(year, all, earned, payrolls);
            var payments = deposits(all, payrolls, returns);
            // The start year's payments before the start are on its return, with what they deducted and withheld: its
            // slips are the year's (ITA s. 3; Schedule 8's pensionable earnings, line 43700's tax deducted).
            var startDate = plan.timeline().startDate();
            var paidBeforeStart = new ArrayList<IncomePayment>();
            var fromStart = new ArrayList<IncomePayment>(payments.size());
            var byIncome = new LinkedHashMap<IncomeId, Money>();
            var planIncomes = plan.incomes();
            for (int i = 0; i < planIncomes.size(); i++) {
                byIncome.put(planIncomes.get(i).getId(), Money.ZERO);
            }
            Money totalIncome = Money.ZERO;
            for (int i = 0; i < payments.size(); i++) {
                var p = payments.get(i);
                if (p.date().isBefore(startDate)) {
                    paidBeforeStart.add(p);
                } else {
                    fromStart.add(p);
                    totalIncome = totalIncome.plus(p.gross());
                    var incomeId = p.incomeId();
                    if (incomeId != null) {
                        byIncome.merge(incomeId, p.gross(), Money::plus);
                    }
                }
            }
            return IncomeYear.builder()
                    .year(year)
                    .payments(fromStart)
                    .paidBeforeStart(paidBeforeStart)
                    .income(byIncome)
                    .totalIncome(totalIncome)
                    .byPerson(returns.byPerson())
                    .checked(
                            booked.checked().getOrDefault(year, TablesUsed.NONE).plus(returns.selfEmployedTables()))
                    .payrolls(payrolls.corporatePayrolls)
                    .deathBenefits(deathBenefitsIn(booked, plan.events(), year))
                    .cppRequests(booked.cppRequests())
                    .t4s(payrolls.t4s)
                    .lapsedBenefits(payrolls.lapsed)
                    .yearBeforeAmended(returns.yearBeforeAmended())
                    .selfEmployedCpp(returns.selfEmployedCpp())
                    .cppElectedToStop(booked.electedToStop())
                    .cppRetirementPensionFirstPayment(booked.retirementPensionFirstPayment())
                    .build();
        }

        /**
         * The person's year of earnings and pensions, and each employer's pays to them, its payroll's request
         * ({@code hires}, added to).
         */
        private Earned employee(
                Year year,
                Taxpayer person,
                List<IncomePayment> all,
                Map<Employer, List<PayrollRequests.EmployeePays>> hires) {
            var events = plan.events();
            var startDate = plan.timeline().startDate();
            var id = person.getId();
            var electedToStop = electedToStopCache
                    .computeIfAbsent(
                            id,
                            pid -> booked.findElectedToStop(pid)
                                    .or(() -> pensions.electedToStop(person, events, y -> {
                                        var yearPays = byYear.getOrDefault(y, List.of());
                                        for (int i = 0; i < yearPays.size(); i++) {
                                            var p = yearPays.get(i);
                                            if (p.personId().equals(pid)
                                                    && p.type() == IncomePayment.Type.SALARY
                                                    && p.gross().isPositive()) {
                                                return true;
                                            }
                                        }
                                        return false;
                                    })))
                    .orElse(null);
            var contributor = PayrollDeductionCalculator.Contributor.builder()
                    .birthDate(person.getBirthDate())
                    .dateOfDeath(events.getDeath(id))
                    .electedToStop(electedToStop)
                    .disabledMonths(PayrollRequests.disabledMonths(year, booked.excludedByDisability(id)))
                    .build();
            Money employment = Money.ZERO;
            Money salaryAllYear = Money.ZERO;
            Money cppDisability = Money.ZERO;
            Map<Employer, Money> paidBy = null;
            Money cpp = Money.ZERO;
            Money oas = Money.ZERO;
            List<IncomePayment> salaryOrOwed = null;
            for (int i = 0; i < all.size(); i++) {
                var p = all.get(i);
                if (!p.personId().equals(id)) {
                    continue;
                }
                var type = p.type();
                if (type == IncomePayment.Type.SALARY) {
                    salaryAllYear = salaryAllYear.plus(p.gross());
                    if (salaryOrOwed == null) {
                        salaryOrOwed = new ArrayList<>();
                    }
                    salaryOrOwed.add(p);
                } else if (type == IncomePayment.Type.SALARY_OWED_AT_DEATH) {
                    if (salaryOrOwed == null) {
                        salaryOrOwed = new ArrayList<>();
                    }
                    salaryOrOwed.add(p);
                } else if (type == IncomePayment.Type.CPP_DISABILITY) {
                    cppDisability = cppDisability.plus(p.gross());
                }
                if (p.date().isBefore(startDate)) {
                    continue;
                }
                if (type == IncomePayment.Type.SALARY) {
                    employment = employment.plus(p.gross());
                    if (paidBy == null) {
                        paidBy = new LinkedHashMap<>();
                    }
                    paidBy.merge(employer(p.getIncomeId()), p.gross(), Money::plus);
                } else if (type == IncomePayment.Type.CPP
                        || type == IncomePayment.Type.CPP_SURVIVOR
                        || type == IncomePayment.Type.CPP_POST_RETIREMENT
                        || type == IncomePayment.Type.CPP_DISABILITY
                        || type == IncomePayment.Type.CPP_POST_RETIREMENT_DISABILITY) {
                    cpp = cpp.plus(p.gross());
                } else if (type == IncomePayment.Type.OAS) {
                    oas = oas.plus(p.gross());
                }
            }
            var benefitsBy =
                    plan.employeeBenefits().getOrDefault(year, Map.of()).getOrDefault(id, Map.of());
            Money benefits = Money.ZERO;
            Map<Employer, Money> givesBenefits = null;
            if (!benefitsBy.isEmpty()) {
                for (var entry : benefitsBy.entrySet()) {
                    var amount = entry.getValue();
                    benefits = benefits.plus(amount);
                    if (paidBy != null && amount.isPositive()) {
                        var employer =
                                Employer.builder().corporationId(entry.getKey()).build();
                        if (paidBy.containsKey(employer)) {
                            if (givesBenefits == null) {
                                givesBenefits = new HashMap<>();
                            }
                            givesBenefits.put(employer, amount);
                        }
                    }
                }
            }
            // Each employer deducts from its own pays, up to the year's maximums on them (CPP Regulations s. 5, EI
            // Regulations s. 3; T4127): its pays from January, those before the start counting toward them.
            Map<Employer, List<IncomePayment>> byEmployer = null;
            if (salaryOrOwed != null) {
                if (salaryOrOwed.size() > 1) {
                    salaryOrOwed.sort(comparing(IncomePayment::date));
                }
                byEmployer = new LinkedHashMap<>();
                for (int i = 0; i < salaryOrOwed.size(); i++) {
                    var p = salaryOrOwed.get(i);
                    byEmployer
                            .computeIfAbsent(employer(p.getIncomeId()), _ -> new ArrayList<>())
                            .add(p);
                }
            }
            // What an earlier pay couldn't deduct is recovered only from a later payment of remuneration "made to the
            // employee" (CPP Act s. 21(4), EI Act s. 82(6)): none is after the death (what's owed then is paid to the
            // estate), so the year after it carries nothing. Until then, an employer that pays them nothing in the year
            // is still asked for it while what it couldn't deduct can lapse in it: a benefit with no pay (a pay of its
            // own, the calculator's).
            Map<Employer, List<PayPeriodRequest.DeductionNotRecovered>> carriedFor = null;
            if (!carried.isEmpty()) {
                var death = contributor.dateOfDeath();
                boolean living = death == null || !Year.from(death).isBefore(year);
                if (living) {
                    for (var entry : carried.entrySet()) {
                        var entries = entry.getValue().get(id);
                        if (entries != null) {
                            if (carriedFor == null) {
                                carriedFor = new HashMap<>();
                            }
                            if (byEmployer == null) {
                                byEmployer = new LinkedHashMap<>();
                            }
                            carriedFor.put(entry.getKey(), entries.entries());
                            byEmployer.putIfAbsent(entry.getKey(), List.of());
                        }
                    }
                }
            }
            if (byEmployer != null) {
                var finalGivesBenefits = givesBenefits;
                var finalCarriedFor = carriedFor;
                byEmployer.forEach((employer, pays) -> hires.computeIfAbsent(employer, _ -> new ArrayList<>())
                        .add(requests.employee(
                                        year,
                                        person,
                                        contributor,
                                        pays,
                                        finalGivesBenefits == null
                                                ? Money.ZERO
                                                : finalGivesBenefits.getOrDefault(employer, Money.ZERO),
                                        lastPays)
                                .withDeductionsNotRecovered(
                                        finalCarriedFor == null
                                                ? List.of()
                                                : finalCarriedFor.getOrDefault(employer, List.of()))));
            }
            return Earned.builder()
                    .employment(employment)
                    .earned(salaryAllYear.plus(benefits))
                    .contributor(contributor)
                    .contributionsStop(person.findCpp()
                            .filter(CppPension::isStopsContributing)
                            .isPresent())
                    .cpp(cpp)
                    .cppDisability(cppDisability)
                    .oas(oas)
                    .build();
        }

        /** One employer's year of payroll for its employees' pays, with the request it was worked from. */
        private EmployerYear payroll(Employer employer, List<PayrollRequests.EmployeePays> hired) {
            var market = plan.market();
            var given = withPeriodsRegular(hired, market);
            var request = PayrollRequests.year(
                    given.stream().map(PayrollRequests.EmployeePays::employee).toList(),
                    market.indexation(),
                    market.wages());
            return EmployerYear.builder()
                    .request(request)
                    .year(payrollYear(
                            payrollCalculator.calculate(request),
                            employer,
                            given,
                            salaries.getOrDefault(employer, Map.of()),
                            plan.rrspAccounts(),
                            carried.getOrDefault(employer, Map.of())))
                    .build();
        }

        /** Each person's year of income for the return, its CPP and EI on their T4s, and the year before's amended. */
        private Returns onReturns(Year year, List<IncomePayment> all, Map<PersonId, Earned> earned, Payrolls payrolls) {
            var wages = plan.market().wages();
            var lapsedBy = new HashMap<PersonId, Money>();
            payrolls.lapsed.forEach(b -> lapsedBy.merge(b.employeeId(), b.amount(), Money::plus));
            var byPerson = new LinkedHashMap<PersonId, PersonIncome>();
            var payTables = new HashMap<PersonId, TablesUsed>();
            var yearBeforeAmended = new LinkedHashMap<PersonId, IncomeProjector.YearBeforeAmended>();
            var selfEmployedCpp = new LinkedHashMap<PersonId, TaxpayerIncome.SelfEmployedCpp>();
            var selfEmployedTables = new TablesUsed[] {TablesUsed.NONE};
            var selfEmployedForYear = plan.selfEmploymentIncome().getOrDefault(year, Map.of());
            earned.forEach((id, person) -> {
                var slips = payrolls.onSlips.getOrDefault(id, List.of());
                boolean hasBusiness = selfEmployedForYear.containsKey(id);
                Money selfEmployed = hasBusiness ? selfEmployedForYear.getOrDefault(id, Money.ZERO) : Money.ZERO;
                PayrollDeductionCalculator.ReturnContributions onReturn;
                boolean noContributions = slips.isEmpty() && !hasBusiness;
                if (noContributions) {
                    onReturn = PayrollDeductionCalculator.ReturnContributions.NONE;
                } else {
                    Money contributorySum = Money.ZERO;
                    for (int i = 0; i < slips.size(); i++) {
                        contributorySum = contributorySum.plus(slips.get(i).pensionableEarnings());
                    }
                    Money contributory = contributorySum;
                    boolean hasEmployment = contributory.isPositive();
                    Money lineOne = hasBusiness
                            ? payrollDeductions.pensionableSelfEmploymentEarnings(
                                    year, person.contributor(), hasEmployment, selfEmployed, wages)
                            : Money.ZERO;
                    var pensionFirst = booked.findRetirementPensionFirstPayment(id)
                            .filter(month -> Year.from(month).equals(year));
                    Money exemption = hasBusiness && selfEmployed.isPositive()
                            ? pensionFirst
                                    .map(first -> payrollDeductions.basicExemptionInPensionYear(
                                            year,
                                            person.contributor(),
                                            hasEmployment,
                                            first,
                                            contributory.plus(lineOne.atLeastZero()),
                                            wages))
                                    .orElse(null)
                            : null;
                    Money employerExemption = !hasEmployment || !hasBusiness || !selfEmployed.isPositive()
                            ? null
                            : pensionFirst
                                    .map(first -> payrollDeductions.basicExemptionInPensionYear(
                                            year, person.contributor(), true, first, contributory, wages))
                                    .orElse(null);
                    onReturn = hasBusiness
                            ? payrollDeductions.onReturn(
                                    year,
                                    person.contributor(),
                                    slips,
                                    selfEmployed,
                                    PayrollDeductionCalculator.BasicExemptions.builder()
                                            .combined(exemption)
                                            .employer(employerExemption)
                                            .build(),
                                    wages)
                            : payrollDeductions.onReturn(year, person.contributor(), slips, wages);
                    if (hasBusiness) {
                        selfEmployedCpp.put(
                                id,
                                selfEmployed.isPositive()
                                        ? TaxpayerIncome.SelfEmployedCpp.builder()
                                                .earnings(lineOne)
                                                .required(onReturn.selfEmployedRequired())
                                                .credit(onReturn.selfEmployedBaseCpp())
                                                .deduction(onReturn.selfEmployedDeduction())
                                                .payable(onReturn.selfEmployedPayable())
                                                .build()
                                        : TaxpayerIncome.SelfEmployedCpp.NONE.toBuilder()
                                                .earnings(lineOne)
                                                .build());
                    }
                }
                var filed = filedLastYear.get(id);
                var recovered = payrolls.recoveredBy.getOrDefault(id, Map.of());
                if (filed != null && filed.year().plusYears(1).equals(year) && !recovered.isEmpty()) {
                    var amended = payrollDeductions.onReturn(
                            filed.year(), filed.contributor(), filed.amended(recovered), wages);
                    yearBeforeAmended.put(
                            id,
                            IncomeProjector.YearBeforeAmended.builder()
                                    .year(filed.year())
                                    .eiPremiums(amended.eiPremiums()
                                            .minus(filed.onReturn().eiPremiums()))
                                    .eiOverpayment(amended.eiOverpayment()
                                            .minus(filed.onReturn().eiOverpayment()))
                                    .build());
                }
                filedLastYear.put(
                        id,
                        FiledEarnings.builder()
                                .year(year)
                                .contributor(person.contributor())
                                .slips(payrolls.slipsBy.getOrDefault(id, Map.of()))
                                .onReturn(onReturn)
                                .build());
                // Contributions that stop on an election also read the pension rules (the standard age).
                TablesUsed tablesRead = payrollDeductions
                        .tablesUsed(year)
                        .plus(person.contributionsStop() ? tables.cppPensionTables() : TablesUsed.NONE);
                payTables.put(id, tablesRead);
                if (hasBusiness) {
                    selfEmployedTables[0] = selfEmployedTables[0].plus(tablesRead);
                }
                TaxableAmounts payDeductions = noContributions
                        ? TaxableAmounts.NONE
                        : TaxableAmounts.of(TaxCharacter.CPP_CONTRIBUTION, onReturn.baseCpp())
                                .plus(TaxCharacter.CPP_ENHANCED_CONTRIBUTION, onReturn.enhancedCpp())
                                .plus(TaxCharacter.CPP_OVERPAYMENT, onReturn.cppOverpayment())
                                .plus(TaxCharacter.EI_PREMIUM, onReturn.eiPremiums())
                                .plus(TaxCharacter.EI_OVERPAYMENT, onReturn.eiOverpayment())
                                .plus(TaxCharacter.EI_PREMIUM_NOT_REFUNDED, onReturn.eiNotRefunded());
                byPerson.put(
                        id,
                        PersonIncome.builder()
                                .employmentIncome(person.employment().plus(lapsedBy.getOrDefault(id, Money.ZERO)))
                                .earnedIncome(person.earned().plus(lapsedBy.getOrDefault(id, Money.ZERO)))
                                .cppDisability(person.cppDisability())
                                .payDeductions(payDeductions)
                                .cpp(person.cpp())
                                .oas(person.oas())
                                .pensionAdjustment(pensionAdjustment(plan.incomes(), all, id))
                                .build());
            });
            return Returns.builder()
                    .byPerson(byPerson)
                    .payTables(payTables)
                    .yearBeforeAmended(yearBeforeAmended)
                    .selfEmployedCpp(selfEmployedCpp)
                    .selfEmployedTables(selfEmployedTables[0])
                    .build();
        }

        /**
         * Each pay deposits what's left of it after what was deducted from it; the year's CPP and EI, by what the
         * return makes of them, shared out over the pays in date order, those before the start among them
         * (PayDeductionShares).
         */
        private List<IncomePayment> deposits(List<IncomePayment> all, Payrolls payrolls, Returns returns) {
            var paid = payrolls.paid;
            if (paid.isEmpty() && payrolls.alone.isEmpty() && payrolls.intoRrsp.isEmpty()) {
                if (all.size() <= 1) {
                    return all;
                }
                var sorted = new ArrayList<>(all);
                sorted.sort(comparing(IncomePayment::date));
                return sorted;
            }
            var inOrder = new ArrayList<IncomePayment>(all.size() + payrolls.alone.size());
            inOrder.addAll(all);
            inOrder.addAll(payrolls.alone);
            inOrder.sort(comparing(IncomePayment::date));
            var shares = new HashMap<PersonId, PayDeductionShares>();
            returns.byPerson()
                    .forEach((id, person) -> shares.put(
                            id,
                            new PayDeductionShares(
                                    person.payDeductions(),
                                    inOrder.stream()
                                            .filter(p -> p.personId().equals(id))
                                            .map(paid::get)
                                            .filter(Objects::nonNull)
                                            .map(PayPart::deducted)
                                            .toList())));
            var payments = new ArrayList<IncomePayment>(inOrder.size());
            for (int i = 0; i < inOrder.size(); i++) {
                var p = inOrder.get(i);
                var part = paid.get(p);
                if (part == null) {
                    // An RRSP pay deducted with a pay deposits what the pay sent into the RRSP.
                    var deposit = payrolls.intoRrsp.get(p);
                    payments.add(deposit == null ? p : p.withNet(deposit));
                    continue;
                }
                payments.add(p.withNet(part.net())
                        .withTaxWithheld(part.tax())
                        .withEmployerContributions(part.employer())
                        .withDeductionsBorne(part.borne())
                        .withDeductions(getRequired(shares, p.personId()).next(part.deducted()))
                        .withTables(
                                p.tables().plus(part.tables()).plus(getRequired(returns.payTables(), p.personId()))));
            }
            return payments;
        }

        private Employer employer(IncomeId incomeId) {
            return getRequired(employments, incomeId).employer();
        }
    }

    /**
     * @param payTables what each person's pays' deductions read
     * @param yearBeforeAmended by person, the year before's return as the year's pays amend it
     */
    @Builder(toBuilder = true)
    private record Returns(
            Map<PersonId, PersonIncome> byPerson,
            Map<PersonId, TablesUsed> payTables,
            Map<PersonId, IncomeProjector.YearBeforeAmended> yearBeforeAmended,
            Map<PersonId, TaxpayerIncome.SelfEmployedCpp> selfEmployedCpp,
            TablesUsed selfEmployedTables) {

        Returns {
            byPerson = unmodifiableMap(new LinkedHashMap<>(byPerson));
            payTables = Map.copyOf(payTables);
            yearBeforeAmended = unmodifiableMap(new LinkedHashMap<>(yearBeforeAmended));
            selfEmployedCpp = unmodifiableMap(new LinkedHashMap<>(selfEmployedCpp));
            requireNonNull(selfEmployedTables);
        }
    }

    /** An employer's year of payroll and the payroll calculator's request it was worked from. */
    @Builder(toBuilder = true)
    private record EmployerYear(PayrollRequest request, PayrollYear year) {

        EmployerYear {
            requireNonNull(request);
            requireNonNull(year);
        }
    }

    /** The year's payrolls, every employer's, in turn. */
    private static final class Payrolls {

        private final IdentityHashMap<IncomePayment, PayPart> paid = new IdentityHashMap<>();
        private final IdentityHashMap<IncomePayment, Money> intoRrsp = new IdentityHashMap<>();
        /** Each plan corporation's request. */
        private final Map<CorporationId, PayrollRequest> corporatePayrolls = new LinkedHashMap<>();

        private final Map<PersonId, List<PayrollDeductionCalculator.T4Earnings>> onSlips = new HashMap<>();
        private final List<IncomeProjector.EmployeeT4> t4s = new ArrayList<>();
        private final Map<IncomeId, PayrollRequests.LastPay> lastPays = new HashMap<>();
        private final List<IncomeProjector.LapsedBenefit> lapsed = new ArrayList<>();
        private final List<IncomePayment> alone = new ArrayList<>();
        private final Map<Employer, Map<PersonId, NotRecovered>> notRecovered = new HashMap<>();
        private final Map<PersonId, Map<Employer, PayrollDeductionCalculator.T4Earnings>> slipsBy = new HashMap<>();
        private final Map<PersonId, Map<Employer, Money>> recoveredBy = new HashMap<>();

        void add(Employer employer, EmployerYear employerYear) {
            var payroll = employerYear.year();
            lastPays.putAll(payroll.lastPays());
            paid.putAll(payroll.paid());
            lapsed.addAll(payroll.lapsed());
            alone.addAll(payroll.alone());
            if (!payroll.notRecovered().isEmpty()) {
                notRecovered.put(employer, payroll.notRecovered());
            }
            intoRrsp.putAll(payroll.intoRrsp());
            t4s.addAll(payroll.t4s());
            payroll.earnings()
                    .forEach((id, slips) ->
                            onSlips.computeIfAbsent(id, _ -> new ArrayList<>()).addAll(slips));
            payroll.earnings()
                    .forEach(
                            (id, slips) -> slips.forEach(slip -> slipsBy.computeIfAbsent(id, _ -> new LinkedHashMap<>())
                                    .put(employer, slip)));
            payroll.eiRecoveredYearBefore()
                    .forEach((id, amount) -> recoveredBy
                            .computeIfAbsent(id, _ -> new LinkedHashMap<>())
                            .put(employer, amount));
            if (employer.corporationId() != null) {
                corporatePayrolls.put(employer.corporationId(), employerYear.request());
            }
        }
    }

    private static Map<PersonId, IncomeProjector.EstateDeathBenefit> deathBenefitsIn(
            GovernmentPensionSchedule.Booked booked, LifeEvents events, Year year) {
        var each = new LinkedHashMap<PersonId, IncomeProjector.EstateDeathBenefit>();
        booked.deathBenefits().forEach((deceased, amount) -> {
            if (events.diesIn(deceased, year)) {
                each.put(deceased, amount);
            }
        });
        return each;
    }

    private static Money pensionAdjustment(List<Income> incomes, List<IncomePayment> year, PersonId personId) {
        Money total = Money.ZERO;
        for (var income : incomes) {
            if (!income.getPersonId().equals(personId)
                    || income.pensionAdjustment().isZero()) {
                continue;
            }
            long pays = year.stream()
                    .filter(p -> income.getId().equals(p.incomeId()))
                    .count();
            long perYear = Math.max(1, income.getFrequency().getPaymentsPerYear());
            total = total.plus(income.pensionAdjustment()
                    .proRata(BigDecimal.valueOf(Math.min(pays, perYear)), BigDecimal.valueOf(perYear))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
        return total;
    }

    /**
     * What of a payment its payer pays as non-eligible, at {@code share} of what it asked. An eligible dividend's is the
     * share of what's paid: each eligible dividend paid elects its share of the excess (ITA s. 89(1) "excessive
     * eligible dividend designation" (a), 185.1(2)). A capital dividend's is what's paid past its capital part, the
     * rest of what it asked, the CDA it was found to have that day: a capital dividend only as far as the CDA
     * immediately before it became payable (s. 83(2)), its excess a separate taxable dividend (s. 184(3)(c)).
     */
    private static Money retyped(IncomePayment.Type type, Money asked, Money paid, Ratio share) {
        if (!share.isPositive()) {
            return Money.ZERO;
        }
        // At the cent, as what it's part of.
        if (type == IncomePayment.Type.CAPITAL_DIVIDEND) {
            return paid.minus(paid.min(asked.minus(asked.times(share))));
        }
        return paid.times(share);
    }

    private static List<LocalDate> dates(
            Frequency frequency, LocalDate start, LocalDate end, LocalDate death, Timeline timeline) {
        LocalDate planEnd = Years.lastDay(timeline.getLastYear());
        LocalDate last = death.isBefore(planEnd) ? death : planEnd;
        LocalDate until = end.isBefore(last) ? end : last;
        return frequency
                .paymentDates(start)
                .takeWhile(date -> !date.isAfter(until))
                .filter(date -> !Year.from(date).isBefore(timeline.getStartYear()))
                .toList();
    }

    /** A limit is spread over them. */
    private static Map<Year, Integer> paymentsByYear(
            Frequency frequency, LocalDate start, LocalDate end, Timeline timeline) {
        LocalDate planEnd = Years.lastDay(timeline.getLastYear());
        LocalDate until = end.isBefore(planEnd) ? end : planEnd;
        var counts = new HashMap<Year, Integer>();
        frequency
                .paymentDates(start)
                .takeWhile(date -> !date.isAfter(until))
                .forEach(date -> counts.merge(Year.from(date), 1, Integer::sum));
        return counts;
    }

    /**
     * When a salary still owed after its last pay is asked again: each December 31 after it within the projection
     * years, and on the payer's closing day if it closes sooner, until {@code last} (the employee's death, or their
     * surviving spouse's).
     */
    private static List<LocalDate> arrearsDates(
            LocalDate lastPay, LocalDate last, @Nullable LocalDate payerCloses, Timeline timeline) {
        LocalDate planEnd = Years.lastDay(timeline.getLastYear());
        LocalDate until = last.isBefore(planEnd) ? last : planEnd;
        if (payerCloses != null && payerCloses.isBefore(until)) {
            until = payerCloses;
        }
        var dates = new ArrayList<LocalDate>();
        for (var date = Years.lastDay(Year.from(lastPay));
                !date.isAfter(until);
                date = Years.lastDay(Year.from(date).plusYears(1))) {
            if (date.isAfter(lastPay)) {
                dates.add(date);
            }
        }
        if (payerCloses != null
                && payerCloses.isAfter(lastPay)
                && !payerCloses.isAfter(until)
                && !dates.contains(payerCloses)) {
            dates.add(payerCloses);
            dates.sort(naturalOrder());
        }
        return dates;
    }

    /**
     * Who a salary owed at the death passes to from the estate, as the plan's succession has it (docs/model/estates.md):
     * the spouse who takes by the will; with none, the taxpayers who outlive the death to whom the succession law
     * leaves the will's gifts, in equal shares (as real estate with no spouse to take it); none where the estate leaves
     * the household.
     */
    private static List<PersonId> heirs(PersonId deceased, LocalDate death, LifeEvents events, Timeline timeline) {
        if (events.estateLeavesHousehold(deceased)) {
            return List.of();
        }
        var spouse = events.findSpouseByWill(deceased, Year.from(death)).filter(s -> events.isAliveAfter(s, death));
        return spouse.map(List::of)
                .orElseGet(() -> timeline.people().stream()
                        .map(Taxpayer::getId)
                        .filter(p -> events.isAliveAfter(p, death) && !events.revokesGiftsTo(deceased, p))
                        .toList());
    }

    static void add(Map<Year, List<IncomePayment>> byYear, IncomePayment payment) {
        byYear.computeIfAbsent(Year.from(payment.date()), _ -> new ArrayList<>())
                .add(payment);
    }

    /**
     * The employer's employees' pays with each bonus's pay period's regular remuneration as the payroll calculator gives
     * that pay (Income Tax Regulations s. 103(2)(a)(i)): the year's payroll worked once without them, a regular pay's
     * deductions not reading a later bonus's.
     */
    private List<PayrollRequests.EmployeePays> withPeriodsRegular(
            List<PayrollRequests.EmployeePays> employees, Market market) {
        if (employees.stream().allMatch(e -> e.periodPays().isEmpty())) {
            return employees;
        }
        var response = payrollCalculator.calculate(PayrollRequests.year(
                employees.stream().map(PayrollRequests.EmployeePays::employee).toList(),
                market.indexation(),
                market.wages()));
        var given = new ArrayList<PayrollRequests.EmployeePays>();
        for (int k = 0; k < employees.size(); k++) {
            given.add(employees
                    .get(k)
                    .withPeriodsRegular(response.employees().get(k).pays()));
        }
        return given;
    }

    /**
     * One employer's year of payroll for its employees' pays, as the payroll calculator gives it: each pay with what it
     * withheld and the CPP and EI it required (deducted or not: boxes 16 and 16A hold the CPP required, box 18 only the
     * EI deducted), the employer's CPP and EI on it and the employee's it bore, and what it deposits: its net pay
     * (never below nil), with, where the pay is itself into an RRSP, the premiums it deducted for it; its RRSP pays
     * what it deducted for them. A lapse after the year's last pay is a pay of its own, the calculator's, paying
     * nothing but what the employer remits on it. Each lapse's benefit is the employee's with its pay; each employee's
     * earnings for the return are the T4's pays'; what's left unrecovered after the year is the next year's.
     *
     * @param notRecovered what the year before's payroll left unrecovered, by employee, with their last pay then
     */
    private PayrollYear payrollYear(
            PayrollCalculator.PayrollResponse response,
            Employer employer,
            List<PayrollRequests.EmployeePays> employees,
            Map<PersonId, List<IncomeId>> salaries,
            Set<AccountId> rrspAccounts,
            Map<PersonId, NotRecovered> notRecovered) {
        var paid = new IdentityHashMap<IncomePayment, PayPart>();
        var intoRrsp = new IdentityHashMap<IncomePayment, Money>();
        var earnings = new HashMap<PersonId, List<PayrollDeductionCalculator.T4Earnings>>();
        var t4s = new ArrayList<IncomeProjector.EmployeeT4>();
        var lastPays = new HashMap<IncomeId, PayrollRequests.LastPay>();
        var lapsed = new ArrayList<IncomeProjector.LapsedBenefit>();
        var alone = new ArrayList<IncomePayment>();
        var carried = new HashMap<PersonId, NotRecovered>();
        var recoveredYearBefore = new HashMap<PersonId, Money>();
        for (int k = 0; k < employees.size(); k++) {
            var employee = employees.get(k);
            var year = response.employees().get(k);
            var stubs = year.pays();
            if (year.eiPremiumsRecoveredYearBefore().isPositive()) {
                recoveredYearBefore.merge(employee.personId(), year.eiPremiumsRecoveredYearBefore(), Money::plus);
            }
            earnings.computeIfAbsent(employee.personId(), _ -> new ArrayList<>())
                    .add(onReturn(year));
            t4s.add(IncomeProjector.EmployeeT4.builder()
                    .employeeId(employee.personId())
                    .payerId(employer.corporationId())
                    .incomeIds(salaries.getOrDefault(employee.personId(), List.of()))
                    .slip(year.t4())
                    .eiPremiumsNotDeducted(year.eiPremiumsNotDeducted())
                    .build());
            intoRrsp.putAll(employee.intoRrspSent(stubs.stream()
                    .map(PayrollRequests.EmployeePays::premiumsDeducted)
                    .toList()));
            var pays = employee.pays();
            var before = notRecovered.get(employee.personId());
            @Nullable IncomePayment last = pays.isEmpty() ? before == null ? null : before.lastPay() : pays.getLast();
            // Each stub is its pay's by date, those of a day in order; one with no pay left on its date is a lapse's
            // pay of its own.
            var byDate = new HashMap<LocalDate, ArrayDeque<IncomePayment>>();
            pays.forEach(p ->
                    byDate.computeIfAbsent(p.date(), _ -> new ArrayDeque<>()).add(p));
            for (var stub : stubs) {
                LocalDate date = requireNonNull(stub.payDate(), "A projected pay is dated");
                @Nullable
                IncomePayment given = Optional.ofNullable(byDate.get(date))
                        .map(ArrayDeque::poll)
                        .orElse(null);
                IncomePayment pay;
                if (given != null) {
                    pay = given;
                } else {
                    pay = lapseAlone(stub, employee.personId(), requireNonNull(last, "A lapse with no pay before it"));
                    alone.add(pay);
                }
                Money benefit = stub.deductionsNotRecoveredBenefit().stream()
                        .map(PayrollCalculator.Lapsed::amount)
                        .collect(Money.summing());
                if (benefit.isPositive()) {
                    lapsed.add(IncomeProjector.LapsedBenefit.builder()
                            .date(pay.date())
                            .employeeId(employee.personId())
                            .payerId(employer.corporationId())
                            .incomeId(pay.incomeId())
                            .amount(benefit)
                            .build());
                }
                // A pay itself into an RRSP (one of its own, or a bonus into one) deposits there what it deducted for
                // it, with the premiums the employer pays the plan itself.
                Money deposit = rrspAccounts.contains(pay.toAccountId())
                        ? stub.netPay()
                                .plus(stub.registeredPlanContributions())
                                .plus(stub.bonusRegisteredPlanContributions())
                        : stub.netPay();
                paid.put(
                        pay,
                        PayPart.builder()
                                .deducted(PayrollDeductionCalculator.Deducted.builder()
                                        .cpp(stub.cpp())
                                        .secondAdditionalCpp(stub.secondAdditionalCpp())
                                        .eiPremiums(stub.eiPremiums())
                                        .eiPremiumsNotDeducted(Money.ZERO)
                                        .build())
                                .net(deposit)
                                .tax(stub.incomeTax())
                                .employer(stub.employerCpp().plus(stub.employerEi()))
                                .borne(stub.employerCost()
                                        .minus(stub.cashPay())
                                        .minus(stub.employerPaidPremiums())
                                        .minus(stub.employerCpp())
                                        .minus(stub.employerEi()))
                                .tables(stub.tables())
                                .build());
            }
            if (!year.deductionsNotRecovered().isEmpty() && last != null) {
                carried.put(
                        employee.personId(),
                        NotRecovered.builder()
                                .entries(year.deductionsNotRecovered())
                                .lastPay(last)
                                .build());
            }
            lastPays.putAll(employee.lastPays(stubs));
        }
        return PayrollYear.builder()
                .paid(paid)
                .intoRrsp(intoRrsp)
                .earnings(earnings)
                .t4s(t4s)
                .lastPays(lastPays)
                .lapsed(lapsed)
                .alone(alone)
                .notRecovered(carried)
                .eiRecoveredYearBefore(recoveredYearBefore)
                .build();
    }

    /**
     * A pay of its own for what lapses after the year's last pay given (or in a year with none), the payroll
     * calculator's: on the lapse's last day, paying nothing, booked to the employee's last pay's salary and account.
     */
    private static IncomePayment lapseAlone(
            PayrollCalculator.PayPeriodDeductions stub, PersonId employeeId, IncomePayment last) {
        return IncomePayment.builder()
                .date(requireNonNull(stub.payDate(), "A projected pay is dated"))
                .incomeId(last.incomeId())
                .personId(employeeId)
                .type(IncomePayment.Type.SALARY)
                .gross(Money.ZERO)
                .net(Money.ZERO)
                .toAccountId(last.toAccountId())
                .build();
    }

    /**
     * An employee's CPP and EI not deducted and not recovered after an employer's year (CPP Act s. 21(4), EI Act s.
     * 82(6)), its payroll's, and the last pay they were paid: what a lapse's pay of its own is booked to.
     */
    @Builder(toBuilder = true)
    private record NotRecovered(List<PayPeriodRequest.DeductionNotRecovered> entries, IncomePayment lastPay) {

        NotRecovered {
            entries = List.copyOf(entries);
            requireNonNull(lastPay);
        }

        /** These with another salary's of the same employer, in their pays' date order, booked to the later last pay. */
        NotRecovered with(NotRecovered other) {
            var together = new ArrayList<>(entries);
            together.addAll(other.entries);
            together.sort(comparing(PayPeriodRequest.DeductionNotRecovered::getPayDate));
            return builder()
                    .entries(together)
                    .lastPay(other.lastPay.date().isAfter(lastPay.date()) ? other.lastPay : lastPay)
                    .build();
        }
    }

    /**
     * What the return reads of the employer's T4: its pays' pensionable and insurable earnings (T4127's PI and IE, boxes
     * 26 and 24), what they deducted (boxes 16, 16A and 18) and the EI they didn't, the year's from January (Schedule 8,
     * T2204).
     */
    private static PayrollDeductionCalculator.T4Earnings onReturn(PayrollCalculator.EmployeeYear year) {
        var stubs = year.pays();
        return PayrollDeductionCalculator.T4Earnings.builder()
                .pensionableEarnings(stubs.stream()
                        .map(PayrollCalculator.PayPeriodDeductions::pensionableEarnings)
                        .collect(Money.summing()))
                .insurableEarnings(stubs.stream()
                        .map(PayrollCalculator.PayPeriodDeductions::insurableEarnings)
                        .collect(Money.summing()))
                .deducted(PayrollDeductionCalculator.Deducted.builder()
                        .cpp(stubs.stream()
                                .map(PayrollCalculator.PayPeriodDeductions::cpp)
                                .collect(Money.summing()))
                        .secondAdditionalCpp(stubs.stream()
                                .map(PayrollCalculator.PayPeriodDeductions::secondAdditionalCpp)
                                .collect(Money.summing()))
                        .eiPremiums(year.t4().eiPremiums())
                        .eiPremiumsNotDeducted(year.eiPremiumsNotDeducted())
                        .build())
                .build();
    }

    /**
     * A person's year of earnings and their pensions.
     *
     * @param contributor        what the year's CPP months read, for the return's
     * @param contributionsStop  whether their contributions stop on an election (which reads the pension rules)
     */
    @Builder(toBuilder = true)
    private record Earned(
            Money employment,
            Money earned,
            PayrollDeductionCalculator.Contributor contributor,
            boolean contributionsStop,
            Money cpp,
            Money cppDisability,
            Money oas) {

        Earned {
            requireNonNull(employment);
            requireNonNull(earned);
            requireNonNull(contributor);
            requireNonNull(cpp);
            requireNonNull(cppDisability);
            requireNonNull(oas);
        }
    }

    /**
     * @param earnings each employee's pensionable and insurable earnings for the return
     * @param t4s each employee's T4
     * @param intoRrsp what each RRSP pay deducted with a pay deposits, by identity
     * @param lapsed each lapse's benefit, with its pay
     * @param alone the pays of their own for what lapses after the year's last pay
     * @param notRecovered what's left unrecovered after the year, by employee: the next year's
     * @param eiRecoveredYearBefore by employee, the year before's EI premiums not deducted that the year's pays
     *     recovered (EI Act s. 82(6))
     */
    @Builder(toBuilder = true)
    private record PayrollYear(
            IdentityHashMap<IncomePayment, PayPart> paid,
            IdentityHashMap<IncomePayment, Money> intoRrsp,
            Map<PersonId, List<PayrollDeductionCalculator.T4Earnings>> earnings,
            List<IncomeProjector.EmployeeT4> t4s,
            Map<IncomeId, PayrollRequests.LastPay> lastPays,
            List<IncomeProjector.LapsedBenefit> lapsed,
            List<IncomePayment> alone,
            Map<PersonId, NotRecovered> notRecovered,
            Map<PersonId, Money> eiRecoveredYearBefore) {

        PayrollYear {
            paid = new IdentityHashMap<>(paid);
            intoRrsp = new IdentityHashMap<>(intoRrsp);
            earnings = Map.copyOf(earnings);
            t4s = List.copyOf(t4s);
            lastPays = Map.copyOf(lastPays);
            lapsed = List.copyOf(lapsed);
            alone = List.copyOf(alone);
            notRecovered = Map.copyOf(notRecovered);
            eiRecoveredYearBefore = Map.copyOf(eiRecoveredYearBefore);
        }
    }

    /**
     * An employee's return of a year as its T4s filed it: each employer's T4 earnings, what the CPP months read, and the
     * return's CPP and EI lines on them.
     */
    @Builder(toBuilder = true)
    private record FiledEarnings(
            Year year,
            PayrollDeductionCalculator.Contributor contributor,
            Map<Employer, PayrollDeductionCalculator.T4Earnings> slips,
            PayrollDeductionCalculator.ReturnContributions onReturn) {

        FiledEarnings {
            requireNonNull(year);
            requireNonNull(contributor);
            slips = unmodifiableMap(new LinkedHashMap<>(slips));
            requireNonNull(onReturn);
        }

        /**
         * The T4s with each employer's box 18 amended by the premiums the next year's pays recovered of those it didn't
         * deduct (T4001): deducted now, no longer not deducted.
         */
        List<PayrollDeductionCalculator.T4Earnings> amended(Map<Employer, Money> recovered) {
            var amended = new ArrayList<PayrollDeductionCalculator.T4Earnings>();
            slips.forEach((employer, slip) -> {
                Money more = recovered.getOrDefault(employer, Money.ZERO);
                var deducted = slip.deducted();
                amended.add(slip.toBuilder()
                        .deducted(deducted.toBuilder()
                                .eiPremiums(deducted.eiPremiums().plus(more))
                                .eiPremiumsNotDeducted(deducted.eiPremiumsNotDeducted()
                                        .minus(more)
                                        .atLeastZero())
                                .build())
                        .build());
            });
            return amended;
        }
    }

    /**
     * @param net what the pay deposits: its net pay, with the premiums it deducted where it's itself into an RRSP
     * @param borne the employee's CPP and EI the employer remits without deducting them, less what the pay recovers
     * @param tables what its deductions and withholding read
     */
    @Builder(toBuilder = true)
    private record PayPart(
            PayrollDeductionCalculator.Deducted deducted,
            Money net,
            Money tax,
            Money employer,
            Money borne,
            TablesUsed tables) {

        PayPart {
            requireNonNull(deducted);
            requireNonNull(net);
            requireNonNull(tax);
            requireNonNull(employer);
            requireNonNull(borne);
            requireNonNull(tables);
        }
    }

    /**
     * A person's year of CPP and EI as the return makes of them (contributions, overpayments, premiums not refunded),
     * shared over their pays in date order: each pay's CPP among the CPP's parts and its EI among the EI's, each by what's
     * left of the parts, at the cent by the largest remainder (docs/model/conventions.md, Splitting an amount at the
     * cent: a tie to the larger part, then the parts' order), so each pay's parts add up to what it deducted (the
     * payroll calculator's stub), and the year's,
     * the last pay that deducts taking what's left, to the return's figures. A part is never more than what's left of it,
     * so never below nil.
     */
    private static final class PayDeductionShares {

        private static final Set<TaxCharacter> CPP = EnumSet.of(
                TaxCharacter.CPP_CONTRIBUTION, TaxCharacter.CPP_ENHANCED_CONTRIBUTION, TaxCharacter.CPP_OVERPAYMENT);
        private static final Set<TaxCharacter> EI =
                EnumSet.of(TaxCharacter.EI_PREMIUM, TaxCharacter.EI_OVERPAYMENT, TaxCharacter.EI_PREMIUM_NOT_REFUNDED);

        private final Map<TaxCharacter, Money> left = new EnumMap<>(TaxCharacter.class);
        private int cppPaysLeft;
        private int eiPaysLeft;

        PayDeductionShares(TaxableAmounts year, List<PayrollDeductionCalculator.Deducted> pays) {
            year.byCharacter().forEach((character, amount) -> {
                if (!CPP.contains(character) && !EI.contains(character)) {
                    throw new IllegalStateException("Not a pay's deduction: " + character);
                }
                left.put(character, amount);
            });
            cppPaysLeft = (int) pays.stream().filter(d -> cpp(d).isPositive()).count();
            eiPaysLeft =
                    (int) pays.stream().filter(d -> d.eiPremiums().isPositive()).count();
        }

        /** The next pay's parts, in date order. */
        TaxableAmounts next(PayrollDeductionCalculator.Deducted deducted) {
            var parts = TaxableAmounts.NONE;
            Money cpp = cpp(deducted);
            if (cpp.isPositive()) {
                parts = parts.plus(shared(CPP, cpp, --cppPaysLeft == 0));
            }
            if (deducted.eiPremiums().isPositive()) {
                parts = parts.plus(shared(EI, deducted.eiPremiums(), --eiPaysLeft == 0));
            }
            return parts;
        }

        private TaxableAmounts shared(Set<TaxCharacter> group, Money amount, boolean last) {
            var weights = new EnumMap<TaxCharacter, WorkingMoney>(TaxCharacter.class);
            left.forEach((character, amountLeft) -> {
                if (group.contains(character) && amountLeft.isPositive()) {
                    weights.put(character, amountLeft.toWorking());
                }
            });
            if (weights.isEmpty()) {
                return TaxableAmounts.NONE;
            }
            Map<TaxCharacter, Money> parts;
            if (last) {
                parts = new EnumMap<>(TaxCharacter.class);
                for (var character : weights.keySet()) {
                    parts.put(character, getRequired(left, character));
                }
            } else {
                parts = amount.min(weights.keySet().stream()
                                .map(c -> getRequired(left, c))
                                .collect(Money.summing()))
                        .sharedAmongByFigures(weights);
            }
            var shares = TaxableAmounts.NONE;
            for (var entry : parts.entrySet()) {
                left.merge(entry.getKey(), entry.getValue(), Money::minus);
                shares = shares.plus(entry.getKey(), entry.getValue());
            }
            return shares;
        }

        private static Money cpp(PayrollDeductionCalculator.Deducted deducted) {
            return deducted.cpp().plus(deducted.secondAdditionalCpp());
        }
    }
}
