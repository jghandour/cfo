package com.jagsits.financial.planning.household.income;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.planning.household.income.DefaultIncomeProjector.add;
import static java.util.Collections.max;
import static java.util.Collections.min;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord;
import com.jagsits.financial.personal.benefit.cpp.CppEstimateRequest;
import com.jagsits.financial.personal.benefit.cpp.CppInPay;
import com.jagsits.financial.personal.benefit.cpp.CppOneStartResponse;
import com.jagsits.financial.personal.benefit.cpp.CppPensionSource;
import com.jagsits.financial.personal.benefit.cpp.CppRules;
import com.jagsits.financial.personal.benefit.cpp.CppServiceCanadaEstimate;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.*;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * The CPP is worked out on the plan's request (CppRequests' cppPension) completed with the plan's salaries,
 * the earnings after it starts and a death's survivor's own pension; the OAS on its schedule. For a couple, the
 * survivor's pension and death benefit the deceased's CPP gives, and CPP sharing as it assigns it.
 */
@RequiredArgsConstructor
final class GovernmentPensionSchedule {

    private final IncomeTables tables;
    private final CppCalculator cppCalculator;
    private final CppRules cppRules;
    private final OasRules oasRules;
    private final BenefitPaymentDates paymentDates;

    /** The month after its plan date, held to the ages (PlanDate.firstPensionMonth). */
    List<LifeEvent> starts(Timeline timeline, LifeEvents known) {
        var starts = new ArrayList<LifeEvent>();
        for (var person : timeline.people()) {
            person.findCpp()
                    .ifPresent(cpp -> starts.add(LifeEvent.PensionStart.builder()
                            .personId(person.getId())
                            .pension(LifeEvent.Pension.CPP)
                            .date(paymentDates.paymentDate(cpp.getStarts()
                                    .firstPensionMonth(
                                            known,
                                            age -> cppRules.firstPaymentAt(person.getBirthDate(), age),
                                            cppRules.earliestAge(),
                                            cppRules.latestAge(),
                                            cppRules.standardAge())))
                            .build()));
            person.findOas().ifPresent(oas -> {
                Year year = timeline.getStartYear();
                starts.add(LifeEvent.PensionStart.builder()
                        .personId(person.getId())
                        .pension(LifeEvent.Pension.OAS)
                        .date(paymentDates.paymentDate(oas.getStarts()
                                .firstPensionMonth(
                                        known,
                                        age -> oasRules.firstPaymentAt(person.getBirthDate(), age),
                                        oasRules.earliestAge(year),
                                        oasRules.latestAge(year),
                                        oasRules.earliestAge(year))))
                        .build());
            });
        }
        return starts;
    }

    /**
     * What booking the pensions gives the rest of the year: what each year's checks read that paid nothing, and the
     * months each person's CPP excludes from their contributory period by reason of disability (s. 49(c)), which
     * contribute nothing (s. 12(1)(b)); a person with none isn't in it. {@code deathBenefits}: by the
     * deceased, the CPP death benefit paid to their estate and what it pays on of it (survivorPensions).
     * {@code cppRequests}: each person's CPP request as the projection asked it.
     */
    @Builder(toBuilder = true)
    record Booked(
            Map<Year, TablesUsed> checked,
            Map<PersonId, Predicate<YearMonth>> excludedByDisability,
            Map<PersonId, IncomeProjector.EstateDeathBenefit> deathBenefits,
            Map<PersonId, CppEstimateRequest> cppRequests,
            Map<PersonId, YearMonth> electedToStop,
            Map<PersonId, YearMonth> retirementPensionFirstPayment) {

        Booked {
            checked = Map.copyOf(checked);
            excludedByDisability = Map.copyOf(excludedByDisability);
            deathBenefits = Map.copyOf(deathBenefits);
            cppRequests = Map.copyOf(cppRequests);
            electedToStop = Map.copyOf(electedToStop);
            retirementPensionFirstPayment = Map.copyOf(retirementPensionFirstPayment);
        }

        Predicate<YearMonth> excludedByDisability(PersonId person) {
            return excludedByDisability.getOrDefault(person, _ -> false);
        }

        Optional<YearMonth> findElectedToStop(PersonId person) {
            return Optional.ofNullable(electedToStop.get(person));
        }

        Optional<YearMonth> findRetirementPensionFirstPayment(PersonId person) {
            return Optional.ofNullable(retirementPensionFirstPayment.get(person));
        }
    }

    /**
     * Adds each person's CPP and OAS payments, and the supplements paid before the start, to byYear (which already holds
     * the year's salaries, for CPP earnings).
     */
    Booked addTo(Map<Year, List<IncomePayment>> byYear, IncomeProjector.IncomePlan plan, EmployeeBenefits benefits) {
        return new Booking(byYear, plan, benefits).run();
    }

    /**
     * Non-cash, pensionable for CPP.
     *
     * @param payers a salary's payer, a plan corporation
     * @param rrspAccounts a salary paid into one is deducted with the employer's next pay, as part of it
     * @param bonuses the bonuses to a salary, each a pay of its own, given no benefits
     */
    @Builder(toBuilder = true)
    record EmployeeBenefits(
            Map<Year, Map<PersonId, Map<CorporationId, Money>>> given,
            Map<IncomeId, CorporationId> payers,
            Set<AccountId> rrspAccounts,
            Set<IncomeId> bonuses) {

        EmployeeBenefits {
            given = Map.copyOf(given);
            payers = Map.copyOf(payers);
            rrspAccounts = Set.copyOf(rrspAccounts);
            bonuses = Set.copyOf(bonuses);
        }

        /**
         * Each employer's given with its pays from the projection's start, spread evenly over them (as they're withheld
         * on), by the month each pay is received in; none from an employer that pays no salary in the year.
         */
        Map<YearMonth, Money> byMonth(Taxpayer person, Year year, List<IncomePayment> payments, Timeline timeline) {
            var byMonth = new HashMap<YearMonth, Money>();
            for (var entry : given.getOrDefault(year, Map.of())
                    .getOrDefault(person.getId(), Map.of())
                    .entrySet()) {
                var pays = payments.stream()
                        .filter(p -> p.personId().equals(person.getId()) && p.type() == IncomePayment.Type.SALARY)
                        .filter(p -> !p.date().isBefore(timeline.startDate())
                                && !rrspAccounts.contains(p.toAccountId())
                                && p.findIncomeId().filter(bonuses::contains).isEmpty())
                        .filter(p -> p.findIncomeId()
                                .map(payers::get)
                                .filter(entry.getKey()::equals)
                                .isPresent())
                        .toList();
                var counts = new HashMap<YearMonth, Integer>();
                pays.forEach(p -> counts.merge(YearMonth.from(p.date()), 1, Integer::sum));
                counts.forEach((month, count) -> byMonth.merge(
                        month,
                        entry.getValue()
                                .times(count)
                                .dividedBy(pays.size())
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                        Money::plus));
            }
            return byMonth;
        }
    }

    /** The month the person elects to stop contributing in (CPT30 or Schedule 8), where the plan has them. */
    Optional<YearMonth> electedToStop(Taxpayer person, LifeEvents events, Predicate<Year> hasEmploymentIn) {
        return CppElection.findMade(person, events, cppRules, hasEmploymentIn);
    }

    @Builder(toBuilder = true)
    private record Combined(Money amount, TablesUsed tables) {

        Combined {
            requireNonNull(amount);
            requireNonNull(tables);
        }
    }

    @Builder(toBuilder = true)
    private record CalculatedCpp(CppEstimateRequest request, CppOneStartResponse response) {

        CalculatedCpp {
            requireNonNull(request);
            requireNonNull(response);
        }
    }

    @RequiredArgsConstructor
    private final class Booking {
        private final Map<Year, List<IncomePayment>> byYear;
        private final IncomeProjector.IncomePlan plan;
        private final EmployeeBenefits benefits;

        private final Map<Year, TablesUsed> checked = new HashMap<>();
        private final Map<PersonId, CalculatedCpp> cpp = new HashMap<>();

        Booked run() {
            calculateCppPensions();
            for (var person : plan.timeline().people()) {
                var pension = cpp.get(person.getId());
                if (pension != null) {
                    cppPayments(person, pension);
                }
                oasPayments(person);
                supplementsBeforeStart(person);
            }
            var deathBenefits = survivorPensions();
            if (plan.cppSharing()) {
                plan.events().unions().forEach(this::shareCpp);
            }
            return buildBooked(deathBenefits);
        }

        private Booked buildBooked(Map<PersonId, IncomeProjector.EstateDeathBenefit> deathBenefits) {
            var excluded = new HashMap<PersonId, Predicate<YearMonth>>();
            var requests = new HashMap<PersonId, CppEstimateRequest>();
            var elected = new HashMap<PersonId, YearMonth>();
            var firstPayments = new HashMap<PersonId, YearMonth>();
            cpp.forEach((id, pension) -> {
                if (!pension.response().disabilities().isEmpty()) {
                    excluded.put(id, excludedByDisability(pension.response()));
                }
                requests.put(id, pension.request());
                pension.request().getStarts().findElectedToStop().ifPresent(m -> elected.put(id, m));
                firstPayments.put(id, pension.response().pension().firstPayment());
            });
            return Booked.builder()
                    .checked(checked)
                    .excludedByDisability(excluded)
                    .deathBenefits(deathBenefits)
                    .cppRequests(requests)
                    .electedToStop(elected)
                    .retirementPensionFirstPayment(firstPayments)
                    .build();
        }

        /**
         * Each person's CPP from the calculator, their request completed: the last to die first, so that a
         * contributor's survivor's pension reads the survivor's own retirement pension.
         */
        private void calculateCppPensions() {
            var byDeath = plan.timeline().people().stream()
                    .sorted(comparing((Taxpayer person) -> plan.events().getDeath(person.getId()))
                            .reversed())
                    .toList();
            for (var person : byDeath) {
                var request = plan.cppPensions().get(person.getId());
                if (request != null) {
                    cpp.put(person.getId(), cppPension(person, request));
                }
            }
        }

        /**
         * Each month's salary and the taxable benefits their employers give with it (ITA s. 6), the income from
         * pensionable employment received in it (CPP Act s. 12(1)): which of it is contributory is the CPP
         * calculator's.
         */
        private Map<YearMonth, Money> received(Taxpayer person) {
            var received = new TreeMap<YearMonth, Money>();
            byYear.forEach((year, payments) -> {
                payments.stream()
                        .filter(p -> p.personId().equals(person.getId()) && p.type() == IncomePayment.Type.SALARY)
                        .forEach(p -> received.merge(YearMonth.from(p.date()), p.gross(), Money::plus));
                benefits.byMonth(person, year, payments, plan.timeline())
                        .forEach((month, given) -> received.merge(month, given, Money::plus));
            });
            return received;
        }

        /**
         * Their CPP on the plan's own start, its source's record completed with the income received each month (which of
         * it is contributory, and the post-retirement earnings from the start the law has, are the calculator's), their
         * election to stop and their survivor's own pensions.
         */
        private CalculatedCpp cppPension(Taxpayer person, CppEstimateRequest request) {
            var one = request.getStarts().getOneStart();
            var received = received(person);
            CppPensionSource source = switch (request.getSource()) {
                case CppEarningsRecord record -> {
                    var mergedIncome = new TreeMap<>(record.getIncomeReceived());
                    mergedIncome.putAll(received);
                    var mergedSelfEmployed = new TreeMap<>(record.getSelfEmployedEarnings());
                    mergedSelfEmployed.putAll(selfEmployedFor(person.getId(), record));
                    yield record.toBuilder()
                            .incomeReceived(mergedIncome)
                            .selfEmployedEarnings(mergedSelfEmployed)
                            .build();
                }
                case CppServiceCanadaEstimate estimate -> {
                    var mergedIncome = new TreeMap<>(estimate.getIncomeReceived());
                    mergedIncome.putAll(received);
                    yield estimate.toBuilder().incomeReceived(mergedIncome).build();
                }
            };
            Predicate<Year> hasEmploymentIn = year -> received.entrySet().stream()
                    .anyMatch(e ->
                            Year.from(e.getKey()).equals(year) && e.getValue().isPositive());
            var death =
                    one.findDeath().orElseThrow(() -> new IllegalArgumentException("The projection's CPP has a death"));
            var own = plan.events().findSurvivor(person.getId()).map(cpp::get).map(CalculatedCpp::response);
            var survivor = death.findSurvivor().map(given -> {
                var disabilities = new ArrayList<>(given.getDisabilityPensions());
                own.map(CppOneStartResponse::disabilityPensions).ifPresent(disabilities::addAll);
                return given.toBuilder()
                        .retirementPension(
                                own.map(CppOneStartResponse::retirementPension).orElse(null))
                        .disabilityPensions(disabilities)
                        .build();
            });
            var completed = request.toBuilder()
                    .source(source)
                    .starts(one.toBuilder()
                            .death(survivor.map(death::withSurvivor).orElse(death))
                            .electedToStop(electedToStop(person, plan.events(), hasEmploymentIn)
                                    .orElse(null))
                            .build())
                    .build();
            var response = switch (cppCalculator.calculate(completed)) {
                case CppOneStartResponse started -> started;
                case CppCalculator.EachAgeResponse _ ->
                    throw new IllegalStateException("A ONE_START request's response");
            };
            return CalculatedCpp.builder().request(completed).response(response).build();
        }

        /** Each plan year's net self-employment earnings for {@code personId}, omitting any year already in {@code record}. */
        private Map<Year, Money> selfEmployedFor(PersonId personId, CppEarningsRecord record) {
            var result = new TreeMap<Year, Money>();
            plan.selfEmploymentIncome().forEach((year, byPerson) -> {
                Money amount = byPerson.get(personId);
                if (amount != null && !record.getEarnings().containsKey(year)) {
                    result.put(year, amount);
                }
            });
            return result;
        }

        private void cppPayments(Taxpayer person, CalculatedCpp pension) {
            var response = pension.response();
            var estimate = response.pension();
            benefitDates(estimate.firstPayment(), person)
                    .forEach(date -> addPayment(
                            date,
                            person,
                            IncomePayment.Type.CPP,
                            CppInPay.at(response.inPay(), YearMonth.from(date)),
                            estimate.tables().plus(paymentDates.tablesUsed())));
            postRetirementBenefits(person, response);
            disabilityBenefits(person, response, besideSurvivorPension(person));
            childBenefits(person, response);
        }

        /**
         * To the one the calculator presumes to have decision-making responsibility for the child (s. 75(2): the
         * person, or for an orphan their survivor) while alive; from 18 it's paid to the child (s. 75(1)), booked to
         * them all the same (the planner's: the child has no accounts in the plan). None once they've died, or with no
         * one presumed (outside the plan).
         */
        private void childBenefits(Taxpayer person, CppOneStartResponse response) {
            if (response.children().isEmpty()) {
                return;
            }
            var timeline = plan.timeline();
            var events = plan.events();
            var survivor = events.findSurvivor(person.getId()).map(timeline::getPerson);
            var read =
                    response.pension().tables().plus(tables.cppPensionTables()).plus(paymentDates.tablesUsed());
            for (var benefit : response.children()) {
                var payee = benefit.findPresumedResponsible().flatMap(responsible -> switch (responsible) {
                    case CONTRIBUTOR -> Optional.of(person);
                    case SURVIVOR -> survivor;
                });
                for (YearMonth month = benefit.firstPayment();
                        !month.isAfter(benefit.lastPayment());
                        month = month.plusMonths(1)) {
                    Year year = Year.from(month);
                    if (year.isBefore(timeline.getStartYear()) || year.isAfter(timeline.getLastYear())) {
                        continue;
                    }
                    LocalDate date = paymentDates.paymentDate(month);
                    LocalDate first = month.atDay(1);
                    var recipient =
                            payee.filter(p -> !events.getDeath(p.getId()).isBefore(first));
                    Money amount = CppInPay.at(benefit.inPay(), month);
                    recipient.ifPresent(r -> addPayment(date, r, IncomePayment.Type.CPP_CHILD, amount, read));
                }
            }
        }

        private void disabilityBenefits(
                Taxpayer person, CppOneStartResponse response, Function<YearMonth, Optional<Combined>> combined) {
            for (var benefit : response.disabilities()) {
                switch (benefit) {
                    case CppCalculator.DisabilityPension p ->
                        disabilityPayments(
                                person,
                                DisabilitySeries.builder()
                                        .first(p.firstPayment())
                                        .last(p.lastPayment())
                                        .inPay(p.inPay())
                                        .read(p.tables())
                                        .build(),
                                combined,
                                IncomePayment.Type.CPP_DISABILITY);
                    case CppCalculator.PostRetirementDisabilityBenefit p ->
                        disabilityPayments(
                                person,
                                DisabilitySeries.builder()
                                        .first(p.firstPayment())
                                        .last(p.lastPayment())
                                        .inPay(p.inPay())
                                        .read(p.tables())
                                        .build(),
                                _ -> Optional.empty(),
                                IncomePayment.Type.CPP_POST_RETIREMENT_DISABILITY);
                    case CppCalculator.NoDisabilityBenefit none -> {
                        if (!Year.from(none.deemed()).isBefore(plan.timeline().getStartYear())) {
                            checked.merge(Year.from(none.deemed()), none.tables(), TablesUsed::plus);
                        }
                    }
                }
            }
        }

        private void disabilityPayments(
                Taxpayer person,
                DisabilitySeries series,
                Function<YearMonth, Optional<Combined>> combined,
                IncomePayment.Type type) {
            var dated = series.read().plus(tables.cppPensionTables()).plus(paymentDates.tablesUsed());
            for (var date : benefitDates(series.first(), person)) {
                if (YearMonth.from(date).isAfter(series.last())) {
                    continue;
                }
                var beside = combined.apply(YearMonth.from(date));
                Money amount =
                        beside.map(Combined::amount).orElseGet(() -> CppInPay.at(series.inPay(), YearMonth.from(date)));
                // s. 58(6) can leave nothing of it beside the survivor's pension.
                if (amount.isPositive()) {
                    addPayment(
                            date,
                            person,
                            type,
                            amount,
                            beside.map(b -> dated.plus(b.tables())).orElse(dated));
                }
            }
        }

        @Builder(toBuilder = true)
        private record DisabilitySeries(
                YearMonth first,
                YearMonth last,

                @SharedMutable("transient read-once parameter record")
                NavigableMap<YearMonth, Money> inPay,

                TablesUsed read) {
            DisabilitySeries {
                requireNonNull(first);
                requireNonNull(last);
                requireNonNull(inPay);
                requireNonNull(read);
            }
        }

        private void addPayment(
                LocalDate date, Taxpayer person, IncomePayment.Type type, Money gross, TablesUsed read) {
            add(
                    byYear,
                    IncomePayment.builder()
                            .date(date)
                            .personId(person.getId())
                            .type(type)
                            .gross(gross)
                            .net(gross)
                            .toAccountId(plan.cashFlowAccountId())
                            .tables(read)
                            .build());
        }

        /**
         * As a deceased spouse's CPP combined it with the survivor's pension (s. 58(6) to (7)), for each month that
         * response holds; empty for the others, where it's paid in full.
         */
        private Function<YearMonth, Optional<Combined>> besideSurvivorPension(Taxpayer person) {
            var events = plan.events();
            LocalDate died = events.getDeath(person.getId());
            var deaths = plan.timeline().people().stream()
                    .filter(deceased -> {
                        LocalDate death = events.getDeath(deceased.getId());
                        return death.isBefore(died)
                                && events.findSurvivor(deceased.getId())
                                        .filter(person.getId()::equals)
                                        .isPresent();
                    })
                    .flatMap(deceased -> Optional.ofNullable(cpp.get(deceased.getId())).stream())
                    .flatMap(deceased -> deceased.response().findDeath().stream())
                    .toList();
            return month -> deaths.stream()
                    .flatMap(death -> death.findSurvivorPayment(month).stream()
                            .map(p -> Combined.builder()
                                    .amount(p.disabilityPension())
                                    .tables(death.tables())
                                    .build()))
                    .findFirst();
        }

        private void oasPayments(Taxpayer person) {
            if (person.findOas().isEmpty()) {
                return;
            }
            var oas = getRequired(plan.oasPensions(), person.getId());
            benefitDates(firstMonth(person, LifeEvent.Pension.OAS), person).forEach(date -> {
                Year year = Year.from(date);
                Money amount = oas.payment(YearMonth.from(date)).paid();
                if (!amount.isPositive()) {
                    checked.merge(year, oasRules.tablesUsed(year), TablesUsed::plus);
                    return;
                }
                addPayment(
                        date,
                        person,
                        IncomePayment.Type.OAS,
                        amount,
                        oasRules.tablesUsed(year).plus(paymentDates.tablesUsed()));
            });
        }

        /**
         * The GIS and the Allowance the start year paid before the start, as the plan gives them (the plan pays none on
         * a base year before it): one payment the day before the start, on the year's return alone.
         */
        private void supplementsBeforeStart(Taxpayer person) {
            Money paid = person.getOpening().getNetSupplementsPaidBeforeStart();
            if (paid.isPositive()) {
                addPayment(
                        plan.timeline().startDate().minusDays(1),
                        person,
                        IncomePayment.Type.NET_FEDERAL_SUPPLEMENTS,
                        paid,
                        TablesUsed.NONE);
            }
        }

        /**
         * Paid from the January after the year that earned it, indexed as the pension is; those already in pay at the
         * start, from its January.
         */
        private void postRetirementBenefits(Taxpayer person, CppOneStartResponse response) {
            var timeline = plan.timeline();
            for (var benefit : response.postRetirementBenefits()) {
                Year year = benefit.year();
                if (!year.isBefore(timeline.getLastYear())) {
                    // Earned in the plan's last year, paid from the January after it.
                    continue;
                }
                var read = tables.cpp().used(year).plus(benefit.tables());
                if (!benefit.monthly().isPositive()) {
                    // The calculator gives a year's benefit only for earnings: these earned none.
                    checked.merge(year, read, TablesUsed::plus);
                    continue;
                }
                var dated = read.plus(paymentDates.tablesUsed());
                benefitDates(year.plusYears(1).atMonth(1), person)
                        .forEach(date -> addPayment(
                                date,
                                person,
                                IncomePayment.Type.CPP_POST_RETIREMENT,
                                CppInPay.at(benefit.inPay(), YearMonth.from(date)),
                                dated));
            }
            if (!response.postRetirementBenefitsInPay().isEmpty()) {
                benefitDates(timeline.getStartYear().atMonth(1), person)
                        .forEach(date -> addPayment(
                                date,
                                person,
                                IncomePayment.Type.CPP_POST_RETIREMENT,
                                CppInPay.at(response.postRetirementBenefitsInPay(), YearMonth.from(date)),
                                paymentDates.tablesUsed()));
            }
        }

        /**
         * The survivor's pension (s. 44(1)(d)), and the death benefit, paid to the estate (s. 71(1)) the month after the
         * death, its income (ITA s. 56(1)(a.1)): the estate passes it on to its heirs in the plan as it receives it (the
         * owner's convention, docs/model/estates.md), so it pays it to them in its year (s. 104(6)(b), (13)(a)); where
         * no heir in the plan takes it (no one in the household outlives the year, or the estate leaves the household)
         * the estate keeps it. Returned by the deceased. Neither for a contributor short of the minimum qualifying
         * period, where what the check read goes with the month after the death.
         */
        private Map<PersonId, IncomeProjector.EstateDeathBenefit> survivorPensions() {
            var timeline = plan.timeline();
            var events = plan.events();
            var deathBenefits = new HashMap<PersonId, IncomeProjector.EstateDeathBenefit>();
            for (var deceased : timeline.people()) {
                LocalDate death = events.getDeath(deceased.getId());
                var pension = cpp.get(deceased.getId());
                if (pension == null || Year.from(death).isAfter(timeline.getLastYear())) {
                    continue;
                }
                var died = pension.response()
                        .findDeath()
                        .orElseThrow(
                                () -> new IllegalStateException("A CPP pension asked with a death has what it leaves"));
                var qualification = died.qualification();
                if (!qualification.qualifies()) {
                    checked.merge(Year.from(death.plusMonths(1)), qualification.tables(), TablesUsed::plus);
                    continue;
                }
                var read = died.tables().plus(paymentDates.tablesUsed());
                deathBenefit(deceased, died.deathBenefit(), read).ifPresent(benefit -> {
                    deathBenefits.put(deceased.getId(), benefit);
                    if (benefit.paidTo().isEmpty()) {
                        checked.merge(Year.from(death), died.tables(), TablesUsed::plus);
                    }
                });
                var survivorId = events.findSurvivor(deceased.getId());
                if (survivorId.isEmpty()) {
                    continue;
                }
                var survivor = timeline.getPerson(survivorId.get());
                var dates = benefitDates(YearMonth.from(death).plusMonths(1), survivor);
                // None where s. 63(7) pays none.
                for (var date : died.survivorPension().isEmpty() ? List.<LocalDate>of() : dates) {
                    Money amount = died.survivorPension(YearMonth.from(date));
                    if (amount.isPositive()) {
                        addPayment(date, survivor, IncomePayment.Type.CPP_SURVIVOR, amount, read);
                    }
                }
            }
            return deathBenefits;
        }

        /**
         * The death benefit as the estate receives it and pays it on, the month after the death (the planner's: with the
         * month's benefit payments), in equal shares to its heirs in the plan (Estates' heirs): the spouse the will
         * gives it to, else, by the plan's convention, every taxpayer who outlives the year but a spouse whose gifts
         * the province's succession law revoked. None where it isn't paid within the plan, the heirs outliving its end.
         */
        private Optional<IncomeProjector.EstateDeathBenefit> deathBenefit(
                Taxpayer deceased, Money amount, TablesUsed read) {
            if (!amount.isPositive()) {
                return Optional.empty();
            }
            var events = plan.events();
            LocalDate death = events.getDeath(deceased.getId());
            var heirs = events.estateLeavesHousehold(deceased.getId()) ? List.<Taxpayer>of() : heirs(deceased);
            var kept = IncomeProjector.EstateDeathBenefit.builder()
                    .amount(amount)
                    .paidTo(Map.of())
                    .build();
            if (heirs.isEmpty()) {
                return Optional.of(kept);
            }
            LocalDate paid = paymentDates.paymentDate(YearMonth.from(death).plusMonths(1));
            if (Year.from(paid).isAfter(plan.timeline().getLastYear())) {
                return Optional.empty();
            }
            var paidTo = new LinkedHashMap<PersonId, Money>();
            Money share = amount.dividedBy(heirs.size()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            for (var heir : heirs) {
                byYear.computeIfAbsent(Year.from(paid), _ -> new ArrayList<>())
                        .add(IncomePayment.builder()
                                .date(paid)
                                .personId(heir.getId())
                                .deceasedId(deceased.getId())
                                .type(IncomePayment.Type.CPP_DEATH_BENEFIT)
                                .gross(share)
                                .net(share)
                                .toAccountId(plan.cashFlowAccountId())
                                .tables(read)
                                .build());
                paidTo.put(heir.getId(), share);
            }
            return Optional.of(kept.toBuilder().paidTo(paidTo).build());
        }

        private List<Taxpayer> heirs(Taxpayer deceased) {
            var timeline = plan.timeline();
            var events = plan.events();
            Year year = Year.from(events.getDeath(deceased.getId()));
            var spouse =
                    events.findSpouseByWill(deceased.getId(), year).filter(id -> events.isAlive(id, year.plusYears(1)));
            if (spouse.isPresent()) {
                return List.of(timeline.getPerson(spouse.get()));
            }
            return timeline.people().stream()
                    .filter(p -> events.isAlive(p.getId(), year.plusYears(1))
                            && !events.revokesGiftsTo(deceased.getId(), p.getId()))
                    .toList();
        }

        /**
         * As the calculator assigns it (CPP Act s. 65.1): for a couple with the CPP of both in the plan (s. 65.1(6)) or
         * of one (the other, with none in the plan, never a contributor: (7)), approved in the first month the
         * circumstances exist while they're spouses (the planner's), the cohabitation from the union's (Regulations s.
         * 78.2), ceasing with a death, the twelfth month after a separation, or a divorce (s. 65.1(11)).
         */
        private void shareCpp(LifeEvent.Union union) {
            boolean firstContributes = cpp.containsKey(union.first());
            boolean secondContributes = cpp.containsKey(union.second());
            if (!firstContributes && !secondContributes) {
                return;
            }
            var timeline = plan.timeline();
            var events = plan.events();
            var contributorId = firstContributes ? union.first() : union.second();
            var spouseId = firstContributes ? union.second() : union.first();
            var contributor = getRequired(cpp, contributorId);
            var other = firstContributes && secondContributes ? getRequired(cpp, spouseId) : null;
            var spouse = timeline.getPerson(spouseId);
            // On the start the calculator found (s. 70(2)'s where it deems one).
            var one = contributor.request().getStarts().getOneStart().toBuilder()
                    .firstPayment(contributor.response().pension().firstPayment())
                    .build();
            YearMonth spouseDies = YearMonth.from(events.getDeath(spouseId));
            CppCalculator.AssignmentSpouse assigned = other == null
                    ? CppCalculator.NonContributingSpouse.builder()
                            .birthDate(spouse.getBirthDate())
                            .death(spouseDies)
                            .build()
                    : CppCalculator.ContributingSpouse.builder()
                            .birthDate(spouse.getBirthDate())
                            .source(other.request().getSource())
                            .firstPayment(other.response().pension().firstPayment())
                            .death(spouseDies)
                            .electedToStop(other.request()
                                    .getStarts()
                                    .findElectedToStop()
                                    .orElse(null))
                            .build();
            YearMonth circumstances = cppRules.sharingCircumstancesFrom(one.getFirstPayment(), assigned);
            YearMonth approved = union.date().equals(LocalDate.MIN)
                    ? circumstances
                    : max(List.of(circumstances, YearMonth.from(union.date())));
            if (events.findSpouseOn(contributorId, approved.atEndOfMonth())
                    .filter(spouseId::equals)
                    .isEmpty()) {
                return;
            }
            var assignment = CppCalculator.Assignment.builder()
                    .approved(approved)
                    .spouse(assigned)
                    .cohabitedFrom(
                            union.cohabitedFrom().equals(LocalDate.MIN) ? null : YearMonth.from(union.cohabitedFrom()))
                    .livingApartFrom(
                            events.findSeparation(union).map(YearMonth::from).orElse(null))
                    .divorced(events.findDivorce(union).map(YearMonth::from).orElse(null))
                    .build();
            var response = switch (cppCalculator.calculate(contributor.request().toBuilder()
                    .starts(one.toBuilder()
                            .death(CppCalculator.Death.builder()
                                    .date(events.getDeath(contributorId))
                                    .build())
                            .assignment(assignment)
                            .build())
                    .build())) {
                case CppOneStartResponse started -> started;
                case CppCalculator.EachAgeResponse _ ->
                    throw new IllegalStateException("A ONE_START request's response");
            };
            var shared = response.findAssignment()
                    .orElseThrow(() -> new IllegalStateException("A CPP pension asked with an assignment has it"));
            YearMonth last = shared.findCeases()
                    .filter(ceases -> ceases.isBefore(one.getScheduleUntil()))
                    .orElse(one.getScheduleUntil());
            var read = contributor
                    .response()
                    .pension()
                    .tables()
                    .plus(
                            other == null
                                    ? TablesUsed.NONE
                                    : other.response().pension().tables())
                    .plus(tables.cppPensionTables())
                    .plus(paymentDates.tablesUsed());
            if (shared.inPay().isEmpty()) {
                return;
            }
            for (YearMonth month = shared.inPay().firstKey(); !month.isAfter(last); month = month.plusMonths(1)) {
                if (Year.from(month).isBefore(timeline.getStartYear())) {
                    continue;
                }
                var paid = CppInPay.at(shared.inPay(), month);
                LocalDate date = paymentDates.paymentDate(month);
                var payments = byYear.computeIfAbsent(Year.from(date), _ -> new ArrayList<>());
                payments.removeIf(p -> p.type() == IncomePayment.Type.CPP
                        && p.date().equals(date)
                        && (p.personId().equals(contributorId) || p.personId().equals(spouseId)));
                assigned(date, contributorId, paid.contributorPaid(), read).ifPresent(payments::add);
                assigned(date, spouseId, paid.spousePaid(), read).ifPresent(payments::add);
            }
        }

        private Optional<IncomePayment> assigned(LocalDate date, PersonId personId, Money paid, TablesUsed read) {
            return paid.isPositive()
                    ? Optional.of(IncomePayment.builder()
                            .date(date)
                            .personId(personId)
                            .type(IncomePayment.Type.CPP)
                            .gross(paid)
                            .net(paid)
                            .toAccountId(plan.cashFlowAccountId())
                            .tables(read)
                            .build())
                    : Optional.empty();
        }

        private List<LocalDate> benefitDates(YearMonth first, Taxpayer person) {
            var timeline = plan.timeline();
            Year last =
                    min(List.of(timeline.getLastYear(), Year.from(plan.events().getDeath(person.getId()))));
            var dates = new ArrayList<LocalDate>();
            for (var month = first; !Year.from(month.atDay(1)).isAfter(last); month = month.plusMonths(1)) {
                if (!Year.from(month.atDay(1)).isBefore(timeline.getStartYear())) {
                    dates.add(paymentDates.paymentDate(month));
                }
            }
            return dates;
        }

        private YearMonth firstMonth(Taxpayer person, LifeEvent.Pension pension) {
            return YearMonth.from(plan.events().getPensionStart(person.getId(), pension));
        }
    }

    /**
     * s. 49(c): the months the calculator's disability pensions exclude, after the month deemed disabled to the last
     * each is payable.
     */
    private static Predicate<YearMonth> excludedByDisability(CppOneStartResponse response) {
        return month -> response.disabilities().stream().anyMatch(b -> b.excludes(month));
    }
}
