package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.registered.FhsaCalculator;
import com.jagsits.financial.personal.registered.FhsaRules;
import com.jagsits.financial.personal.registered.RespCalculator;
import com.jagsits.financial.personal.registered.RespRules;
import com.jagsits.financial.personal.registered.RrspCalculator;
import com.jagsits.financial.personal.registered.RrspRequest;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.registered.TfsaCalculator;
import com.jagsits.financial.personal.tax.InstalmentReminder;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.AccountStage;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.FhsaAccount;
import com.jagsits.financial.planning.account.RrspAccount;
import com.jagsits.financial.planning.account.TfsaAccount;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

final class HouseholdState {

    final AccountPlan plan;
    final Map<AccountId, HouseholdLedger> ledgers = new LinkedHashMap<>();

    final HouseholdLedger cashFlowAccount;
    final Map<PersonId, PersonLedger> people = new LinkedHashMap<>();
    /** All taxpayers plus any dependant who holds a TFSA/FHSA/RRSP or earns employment income. */
    final List<Person> trackedRoomPeople;

    final TfsaRoomBook tfsa;
    final FhsaRoomBook fhsa;
    final RespBook resp;
    final RrspRoomBook rrsp;
    final SpousalLoanBook spousalLoans;
    final HouseholdDebtBook debts;
    /** Un-transferred child benefits received per child dependant (ITA s. 122.61, exempt from s. 74.1(2)). */
    final Map<PersonId, Money> childBenefitsPool = new HashMap<>();

    final Map<Year, ResidenceCosts> residenceCosts = new HashMap<>();
    final BaseYearIncomes baseYearIncomes;
    /** What the GIS calculator adjusts once a base year's income is determined, and what is being recovered. */
    final GisAdjustments gisAdjustments = new GisAdjustments();
    /**
     * What reworking earlier returns between years added to them (a superficial loss the corporations' year showed),
     * paid with the next balance: reported with the next year, which takes it.
     */
    private Money reassessed = Money.ZERO;

    void reassessed(Money more) {
        reassessed = reassessed.plus(more);
    }

    Money takeReassessed() {
        var taken = reassessed;
        reassessed = Money.ZERO;
        return taken;
    }

    /** The benefits' overpayments reworks found, reported with the year that takes them, as reassessed is. */
    private final Map<PersonId, BenefitOverpayments> overpayments = new LinkedHashMap<>();

    void overpaid(Map<PersonId, BenefitOverpayments> more) {
        more.forEach((id, overpaid) -> overpayments.merge(id, overpaid, BenefitOverpayments::plus));
    }

    Map<PersonId, BenefitOverpayments> takeOverpayments() {
        var taken = Map.copyOf(overpayments);
        overpayments.clear();
        return taken;
    }

    /**
     * Cross-year s. 53(1)(f) cost-base additions for an earlier loss year already applied during the next year once
     * the 30-day superficial-loss window closed, keyed by loss year.
     */
    private final Map<Year, Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>>> priorCostAdded =
            new HashMap<>();

    Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>> priorCostAdded(Year lossYear) {
        return priorCostAdded.computeIfAbsent(lossYear, _ -> new LinkedHashMap<>());
    }

    Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>> takePriorCostAdded(Year lossYear) {
        var taken = priorCostAdded.remove(lossYear);
        return taken == null ? Map.of() : taken;
    }

    /**
     * Per-year, per-(account, legal owner, asset kind) attribution weights computed by the spousal attribution
     * calculator for capital losses (ITA ss. 74.2(1)(b), (e), 75(2)), used by {@link SuperficialRework} on cross-year
     * reassessments.
     */
    private final Map<Year, Map<LossAttributionKey, Map<PersonId, Money>>> lossAttribution = new HashMap<>();

    void recordLossAttribution(
            Year year, AccountId account, PersonId owner, boolean bond, Map<PersonId, Money> weights) {
        if (weights.isEmpty()) {
            return;
        }
        lossAttribution
                .computeIfAbsent(year, _ -> new HashMap<>())
                .put(
                        LossAttributionKey.builder()
                                .account(account)
                                .owner(owner)
                                .bond(bond)
                                .build(),
                        Collections.unmodifiableMap(new LinkedHashMap<>(weights)));
    }

    @Nullable
    Map<PersonId, Money> lossAttributionWeights(Year year, AccountId account, PersonId owner, boolean bond) {
        var forYear = lossAttribution.get(year);
        if (forYear == null) {
            return null;
        }
        return forYear.get(LossAttributionKey.builder()
                .account(account)
                .owner(owner)
                .bond(bond)
                .build());
    }

    @Builder(toBuilder = true)
    private record LossAttributionKey(AccountId account, PersonId owner, boolean bond) {
        private LossAttributionKey {
            requireNonNull(account);
            requireNonNull(owner);
        }
    }

    HouseholdState(
            AccountPlan plan,
            TfsaCalculator tfsaCalculator,
            FhsaCalculator fhsaCalculator,
            FhsaRules fhsaRules,
            RespCalculator respCalculator,
            RespRules respRules,
            RrspRules rrspRules,
            RrspCalculator rrspCalculator,
            TaxPaymentSchedule taxSchedule,
            PersonalTaxRules taxRules,
            SpousalAttributionCalculator spousalAttributionCalculator) {
        this.plan = plan;
        this.baseYearIncomes = new BaseYearIncomes(taxRules);
        var holds = plan.drawdown().spousalAttributionAllowed()
                ? Map.<Spouses, List<DatePeriod>>of()
                : holds(plan, rrspRules, rrspCalculator);
        for (var account : plan.accounts()) {
            // A plan that becomes a spousal plan is held as the owner's spousal plans from that spouse are.
            var heldFor = new HashMap<PersonId, List<DatePeriod>>();
            holds.forEach((spouses, periods) -> {
                if (spouses.annuitant().equals(account.getOwnerId())) {
                    heldFor.put(spouses.contributor(), periods);
                }
            });
            ledgers.put(
                    account.getId(),
                    HouseholdLedger.of(
                            account,
                            account.findAttributedTo()
                                    .map(contributor -> heldFor.getOrDefault(contributor, List.of()))
                                    .orElse(List.of()),
                            heldFor,
                            account.priorContributions()));
        }
        cashFlowAccount = getRequired(
                ledgers, CashAccount.getCashFlowAccount(plan.accounts()).getId());
        var timeline = plan.timeline();
        Year startYear = Year.from(timeline.startDate());
        timeline.people().forEach(p -> {
            var opening = p.getOpening();
            opening.findYearBefore()
                    .ifPresent(b -> baseYearIncomes.filed(startYear.minusYears(1), p.getId(), prePlanAssessed(b)));
            opening.findTwoYearsBefore()
                    .ifPresent(b -> baseYearIncomes.filed(startYear.minusYears(2), p.getId(), prePlanAssessed(b)));
            // Last year's balance is paid on the first balance-due day.
            people.put(
                    p.getId(),
                    new PersonLedger(
                            opening.getTaxOwing(),
                            taxSchedule.opening(
                                    p,
                                    timeline.getStartYear().minusYears(1),
                                    InstalmentReminder.Facts.builder()
                                            .instalmentBases(opening.findInstalmentBases()
                                                    .orElse(InstalmentBases.NONE))
                                            .netTaxOwing(opening.getNetTaxOwing())
                                            .netTaxOwingLastYear(opening.findNetTaxOwingYearBefore()
                                                    .orElse(Money.ZERO))
                                            .dateOfDeath(plan.events().getDeath(p.getId()))
                                            .build()),
                            opening.getNetTaxOwing()));
        });
        plan.dependants()
                .forEach(d -> people.put(
                        d.getId(), new PersonLedger(Money.ZERO, TaxPaymentSchedule.InstalmentPlan.NONE, Money.ZERO)));
        var registeredDependantIds = new HashSet<PersonId>();
        for (var account : plan.accounts()) {
            if (account instanceof TfsaAccount || account instanceof FhsaAccount || account instanceof RrspAccount) {
                account.findOwnerId().ifPresent(registeredDependantIds::add);
            }
        }
        plan.earnings()
                .earned()
                .values()
                .forEach(byPerson -> byPerson.forEach((id, amt) -> {
                    if (amt.isPositive()) {
                        registeredDependantIds.add(id);
                    }
                }));
        var tracked = new ArrayList<Person>(timeline.people());
        for (var dep : plan.dependants()) {
            if (registeredDependantIds.contains(dep.getId())) {
                tracked.add(dep);
            }
        }
        this.trackedRoomPeople = List.copyOf(tracked);
        Function<Year, Province> householdProvince = y -> timeline.people().stream()
                .filter(p -> plan.events().isAlive(p.getId(), y))
                .findFirst()
                .orElseGet(timeline.people()::getFirst)
                .provinceIn(y);
        tfsa = new TfsaRoomBook(
                tfsaCalculator, plan.market().indexation(), plan.events(), trackedRoomPeople, timeline.getStartYear());
        fhsa = new FhsaRoomBook(
                fhsaCalculator,
                fhsaRules,
                plan.events(),
                trackedRoomPeople,
                householdProvince,
                plan.accounts(),
                timeline.getStartYear());
        resp = new RespBook(
                respCalculator,
                respRules,
                InflationIndexRequest.of(plan.market().prices()),
                plan.events(),
                taxRules,
                plan.market().indexation(),
                plan.accounts(),
                plan.dependants(),
                timeline.people(),
                timeline.getStartYear());
        rrsp = new RrspRoomBook(
                plan.earnings(),
                plan.events(),
                householdProvince,
                rrspCalculator,
                InflationIndexRequest.of(plan.market().wages()),
                trackedRoomPeople,
                timeline.getStartYear());
        spousalLoans = new SpousalLoanBook(
                plan.spousalLoans(), timeline.startDate(), plan.events(), spousalAttributionCalculator);
        spousalLoans.seedOpeningBalances(ledgers);
        debts = new HouseholdDebtBook(
                plan.dynamicDebts(),
                plan.drawnDebtIds(),
                plan.primeRate(),
                plan.properties(),
                plan.propertyValues(),
                plan.staticPropertyEncumbrances(),
                plan.staticPropertyPayoffsAtSale(),
                cashFlowAccount.account().getId(),
                timeline,
                plan.events());
    }

    /**
     * For each annuitant and contributor, when a withdrawal from a spousal plan between them would be attributed: in a
     * year whose premium years (RrspRules.spousalPremiumYears) hold one the contributor paid to any of the annuitant's
     * spousal plans from them, at the times the calculator says s. 146(8.3) reaches them (while they're spouses not
     * living apart after a breakdown, HouseholdIncome.spousePeriods, and not while either is a non-resident; s.
     * 146(8.7)), through the year the contributor dies. A year with nothing contributed paid no premium.
     */
    private static Map<Spouses, List<DatePeriod>> holds(AccountPlan plan, RrspRules rules, RrspCalculator calculator) {
        var depositYears = depositYears(plan);
        var premiumYears = new LinkedHashMap<Spouses, TreeSet<Year>>();
        for (var account : plan.accounts()) {
            account.findAttributedTo().ifPresent(contributor -> {
                var years = premiumYears.computeIfAbsent(
                        Spouses.builder()
                                .annuitant(account.getOwnerId())
                                .contributor(contributor)
                                .build(),
                        _ -> new TreeSet<>());
                account.priorContributions().forEach((year, amount) -> {
                    if (amount.isPositive()) {
                        years.add(year);
                    }
                });
                years.addAll(depositYears.getOrDefault(account.getId(), Set.of()));
            });
        }
        var holds = new LinkedHashMap<Spouses, List<DatePeriod>>();
        premiumYears.forEach((spouses, years) -> {
            if (!years.isEmpty()) {
                holds.put(spouses, held(plan, rules, calculator, spouses, years));
            }
        });
        return holds;
    }

    private static List<DatePeriod> held(
            AccountPlan plan,
            RrspRules rules,
            RrspCalculator calculator,
            Spouses spouses,
            NavigableSet<Year> premiums) {
        var annuitant = plan.timeline().getPerson(spouses.annuitant());
        Year dies = Year.from(plan.events().getDeath(spouses.contributor()));
        Year first = Stream.of(premiums.first(), plan.timeline().getStartYear(), Year.from(annuitant.getBirthDate()))
                .max(naturalOrder())
                .orElseThrow();
        var held = new ArrayList<DatePeriod>();
        for (Year year = first; !year.isAfter(dies); year = year.plusYears(1)) {
            var counted = rules.spousalPremiumYears(year);
            if (counted.stream().noneMatch(premiums::contains)) {
                if (year.isAfter(premiums.last())) {
                    break;
                }
                continue;
            }
            var together =
                    HouseholdIncome.spousePeriods(plan.events(), year, spouses.annuitant(), spouses.contributor());
            if (together.isEmpty()) {
                continue;
            }
            var spousal = RrspRequest.SpousalPlans.builder()
                    .contributorDiesInYear(year.equals(dies))
                    .separateAndApartPeriods(HouseholdIncome.separateAndApart(year, together));
            spousal.nonResidentPeriods(HouseholdIncome.nonResident(
                    year, plan.timeline().people(), List.of(spouses.annuitant(), spouses.contributor())));
            var request = RrspRequests.spousalYear(annuitant, year, spousal.build(), List.of(), List.of());
            for (var period : calculator.calculate(request).spousalAttributionPeriods()) {
                if (!held.isEmpty() && held.getLast().getTo().equals(period.getFrom())) {
                    held.set(held.size() - 1, held.getLast().withTo(period.getTo()));
                } else {
                    held.add(period);
                }
            }
        }
        return List.copyOf(held);
    }

    @Builder(toBuilder = true)
    private record Spouses(PersonId annuitant, PersonId contributor) {
        private Spouses {
            requireNonNull(annuitant);
            requireNonNull(contributor);
        }
    }

    /**
     * Each account's years a payment names it to receive, a transfer from another of its owner's plans that moves
     * directly (no premium) aside, and one known up front to move nothing: one pass over the plan's payments, not one
     * an account. One whose amount is worked out on its day (a balance) counts.
     */
    private static Map<AccountId, Set<Year>> depositYears(AccountPlan plan) {
        var accounts = plan.accounts().stream().collect(toMap(Account::getId, identity()));
        var years = new HashMap<AccountId, Set<Year>>();
        for (var payment : plan.flows()) {
            if (payment.isAmountKnown() && !payment.amount().isPositive()) {
                continue;
            }
            Year year = Year.from(payment.date());
            payment.findDepositedInto()
                    .filter(to -> payment.findTransferredFrom()
                            .filter(from -> getRequired(accounts, from)
                                    .transfersDirectlyTo(
                                            getRequired(accounts, to),
                                            stage(plan.events(), from, year),
                                            stage(plan.events(), to, year)))
                            .isEmpty())
                    .ifPresent(id ->
                            years.computeIfAbsent(id, _ -> new HashSet<>()).add(year));
        }
        return years;
    }

    private static AssessedIncome prePlanAssessed(Taxpayer.BaseYearIncome b) {
        return AssessedIncome.builder()
                .netIncome(b.getNetIncome())
                .adjustedIncome(b.effectiveAdjustedIncome())
                .workersBenefit(Money.ZERO)
                .workersBenefitDisabilitySupplement(Money.ZERO)
                .gisIncome(GisRequest.BaseYearReturn.builder()
                        .netIncome(b.getNetIncome())
                        .build())
                .build();
    }

    private static AccountStage stage(LifeEvents events, AccountId id, Year year) {
        return events.isConverted(id, year) ? AccountStage.CONVERTED : AccountStage.ENTERED;
    }

    Snapshot snapshot() {
        var ledgerSnapshots = new LinkedHashMap<AccountId, HouseholdLedger.Snapshot>(ledgers.size());
        ledgers.forEach((id, ledger) -> ledgerSnapshots.put(id, ledger.snapshot()));
        var peopleSnapshots = new LinkedHashMap<PersonId, PersonLedger.Snapshot>(people.size());
        people.forEach((id, person) -> peopleSnapshots.put(id, person.snapshot()));
        return new Snapshot(
                ledgerSnapshots,
                peopleSnapshots,
                tfsa.snapshot(),
                fhsa.snapshot(),
                resp.snapshot(),
                rrsp.snapshot(),
                spousalLoans.snapshot(),
                debts.snapshot(),
                new HashMap<>(childBenefitsPool),
                new HashMap<>(residenceCosts),
                baseYearIncomes.snapshot(),
                gisAdjustments.snapshot(),
                reassessed,
                new LinkedHashMap<>(overpayments),
                copyPriorCostAdded(priorCostAdded),
                copyLossAttribution(lossAttribution));
    }

    void restore(Snapshot snapshot) {
        ledgers.forEach((id, ledger) -> ledger.restore(getRequired(snapshot.ledgers, id)));
        people.forEach((id, person) -> person.restore(getRequired(snapshot.people, id)));
        tfsa.restore(snapshot.tfsa);
        fhsa.restore(snapshot.fhsa);
        resp.restore(snapshot.resp);
        rrsp.restore(snapshot.rrsp);
        spousalLoans.restore(snapshot.spousalLoans);
        debts.restore(snapshot.debts);
        childBenefitsPool.clear();
        childBenefitsPool.putAll(snapshot.childBenefitsPool);
        residenceCosts.clear();
        residenceCosts.putAll(snapshot.residenceCosts);
        baseYearIncomes.restore(snapshot.baseYearIncomes);
        gisAdjustments.restore(snapshot.gisAdjustments);
        reassessed = snapshot.reassessed;
        overpayments.clear();
        overpayments.putAll(snapshot.overpayments);
        priorCostAdded.clear();
        priorCostAdded.putAll(copyPriorCostAdded(snapshot.priorCostAdded));
        lossAttribution.clear();
        lossAttribution.putAll(copyLossAttribution(snapshot.lossAttribution));
    }

    private static Map<Year, Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>>> copyPriorCostAdded(
            Map<Year, Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>>> source) {
        var copy = new HashMap<Year, Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>>>(source.size());
        source.forEach((year, byTarget) -> {
            var targets = new LinkedHashMap<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>>(byTarget.size());
            byTarget.forEach((target, byDay) -> targets.put(target, new TreeMap<>(byDay)));
            copy.put(year, targets);
        });
        return copy;
    }

    private static Map<Year, Map<LossAttributionKey, Map<PersonId, Money>>> copyLossAttribution(
            Map<Year, Map<LossAttributionKey, Map<PersonId, Money>>> source) {
        var copy = new HashMap<Year, Map<LossAttributionKey, Map<PersonId, Money>>>(source.size());
        source.forEach((year, byKey) -> copy.put(year, new HashMap<>(byKey)));
        return copy;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final Map<AccountId, HouseholdLedger.Snapshot> ledgers;
        private final Map<PersonId, PersonLedger.Snapshot> people;
        private final TfsaRoomBook.Snapshot tfsa;
        private final FhsaRoomBook.Snapshot fhsa;
        private final RespBook.Snapshot resp;
        private final RrspRoomBook.Snapshot rrsp;
        private final SpousalLoanBook.Snapshot spousalLoans;
        private final HouseholdDebtBook.Snapshot debts;
        private final Map<PersonId, Money> childBenefitsPool;
        private final Map<Year, ResidenceCosts> residenceCosts;
        private final BaseYearIncomes.Snapshot baseYearIncomes;
        private final GisAdjustments.Snapshot gisAdjustments;
        private final Money reassessed;
        private final Map<PersonId, BenefitOverpayments> overpayments;
        private final Map<Year, Map<PropertyTrades.HeldByOwner, SortedMap<LocalDate, Money>>> priorCostAdded;
        private final Map<Year, Map<LossAttributionKey, Map<PersonId, Money>>> lossAttribution;
    }
}
