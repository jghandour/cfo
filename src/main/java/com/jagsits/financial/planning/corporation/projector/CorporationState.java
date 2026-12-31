package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.corporate.tax.DividendOnShares;
import com.jagsits.financial.corporate.tax.InstalmentFrequency;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.T2Schedule33;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.planning.account.AccountLedger;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.PersonsExcludedDividends;
import com.jagsits.financial.planning.debt.CorporateDebt;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.SlipsBeforeStart;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.property.Property;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

final class CorporationState {
    private final Corporation corporation;
    /** LocalDate.MAX: never. */
    private final LocalDate closes;

    private List<AccountLedger> cash = new ArrayList<>();

    private final AccountId cashFlowAccountId;
    private final FundingPolicy funding;
    private List<AccountLedger> investments = new ArrayList<>();
    private List<AccountLedger> loanLedgers = new ArrayList<>();
    private CorporateDebtBook debtBook;
    private final BiFunction<PropertyId, LocalDate, @Nullable Money> propertyValue;
    private final BiFunction<PropertyId, LocalDate, CorporatePlan.@Nullable PropertyBasis> propertyBasis;
    private final BiFunction<CorporationId, LocalDate, Money> staticDebtBalance;
    private final Money startBankDebts;
    private final Map<AccountId, Money> owedBy = new LinkedHashMap<>();
    /** Each debt account's borrower. */
    private final Map<AccountId, PersonId> borrowers = new LinkedHashMap<>();
    /** A rework of last year moves it. */
    private CorporateBalances balances;
    /**
     * Safe income on hand (ITA s. 55(2.1)(c)) at the year's start, kept only when openingSafeIncome is set on the
     * corporation: the plan's opening, then each year's closing from its return's account.
     */
    private @Nullable Money safeIncomeOnHand;

    private CorporateHolders holders;
    /**
     * What the plan gives of its holders, which {@link CorporateHolders#of} completes with the parents' costs of what
     * closed holders passed them and the shares it distributes at their cost to it, as the wind-ups that passed them
     * give them.
     */
    private final CorporateHolders.Facts holderFacts;
    /** Each holder the plan names whose shares of it passed on: each holding's, the winding-up that passed it. */
    private final Map<CorporationId, List<Delivery>> deliveries;
    /** The shares it distributes on its winding-up, each passed it on a holder's winding-up with that one's. */
    private final List<Distributed> distributed;
    /** Each delivery's cost to its holder, as the wind-up gave it; an earlier year's kept. */
    private Map<Delivery, Money> delivered = Map.of();
    /**
     * The dividends each corporate holder has received on its shares in the plan's years (s. 112(3)(b)), each with its
     * day's facts for s. 112(3.01).
     */
    private final Map<CorporationId, List<DividendOnShares>> dividendsOnShares = new HashMap<>();
    /** Of {@link #dividendsOnShares}, each class's, of those declared on one (s. 112(3)(b): "on the share"). */
    private final Map<CorporationId, Map<ShareClassId, List<DividendOnShares>>> dividendsOnClasses = new HashMap<>();
    /** What each person received on its shares in the plan's years (s. 112(3)(a)); none: it doesn't close. */
    private final PersonsDividendsOnShares personsDividends;
    /** Paid with last year's balance. */
    private Money reassessedTax = Money.ZERO;
    /**
     * What other corporations' losses carried back changed of its returns (its Part IV on their refunds, s. 186(1)(b)),
     * assessed this year, as their refunds are: its rows stay as filed.
     */
    private Money payersCarryBackTax = Money.ZERO;

    /** Their notices of reassessment, assessed this year as payersCarryBackTax is. */
    private final List<CorporateYear.Reassessment> reassessedByPayers = new ArrayList<>();

    private @Nullable InstalmentFrequency lastFrequency;

    /** Its taxation year it closed last, none before it closes one: what {@link #lastClosed} gives. */
    private @Nullable TaxYear lastClosedYear;

    private @Nullable CorporateTax lastClosedTax;

    /** That year's return as it stands, where it was reworked or reassessed since it was filed; none: as filed. */
    private @Nullable CorporateTax lastClosedAssessed;

    private @Nullable CorporateBalances lastClosedFrom;
    private List<CorporateFlow> lastClosedBooked = List.of();
    /** The closing wind-up result of {@link #lastClosedYear}, if it closed on a wind-up; none otherwise. */
    private @Nullable WindUpPaidOut lastClosedWindUp;
    /** Every taxation year closed so far, updated on reassessment, for cross-year-end payer lookups. */
    private final Map<TaxYear, ClosedYear> closedYears = new LinkedHashMap<>();

    /** The parent its losses carried forward went to as it wound up into it (s. 88(1.1), (1.2)); none: its own. */
    private @Nullable CorporationState lossesPassedTo;
    /** The day its winding-up into {@link #lossesPassedTo} was, its closing; none while it hasn't passed them. */
    private @Nullable LocalDate lossesPassedOn;
    /**
     * The first day of its taxation year open now: its first year's in the plan, then the day after each year it
     * closed.
     */
    private LocalDate openYearStart;
    /**
     * A wound-up subsidiary's reworks that moved the losses passed it while its open year began on or before the
     * winding-up: the parent's for its years beginning after it (s. 88(1.1)), so they wait for its next opening.
     */
    private final List<PassedLossesMove> passedLossesWaiting = new ArrayList<>();

    private HstMethod.@Nullable Carry hstCarried;

    private final List<WindUpYear.LifeInsurancePolicy> closingPolicies;
    private final Market market;

    private final LossHarvesting lossHarvesting;
    private final TradeRecord trades;
    private final InterCorporateLoanBook loanBook;
    /**
     * What other owners' superficial losses add to the cost base of what it bought (s. 53(1)(f)), by the day each is
     * added on (the 30-day period's end): the year's, as far as taken, which each of its runs adds on its day.
     */
    private final TreeMap<LocalDate, Map<PropertyTrades.Held, Money>> costAdded = new TreeMap<>();
    /**
     * What those additions left in the cost base of what it held at its last year's end, by holding (s. 53(1)(f)): in
     * its cost base, never in its books, so a later year's sales' statements' gains are more by their part of it.
     */
    private Map<PropertyTrades.Held, Money> costHeld = Map.of();

    /**
     * What the plan gives of a corporation's state, fixed through a run.
     *
     * @param excluded    what s. 112(3.01) leaves out of a person's capital dividends at a closing
     * @param deliveries  each holder the plan names whose shares of it passed on: each holding's, the winding-up that
     *     passed it
     * @param distributed the shares it distributes on its winding-up, each passed it on a holder's winding-up with
     *     that one's
     * @param closingPolicies its life insurance policies on its closing day
     */
    @Builder(toBuilder = true)
    record Facts(
            CorporateHolders.Facts holders,
            PersonsExcludedDividends excluded,
            Map<CorporationId, List<Delivery>> deliveries,
            List<Distributed> distributed,
            List<WindUpYear.LifeInsurancePolicy> closingPolicies) {

        Facts {
            requireNonNull(holders);
            requireNonNull(excluded);
            deliveries = unmodifiableMap(new LinkedHashMap<>(deliveries));
            distributed = List.copyOf(distributed);
            closingPolicies = List.copyOf(closingPolicies);
        }
    }

    CorporationState(
            Facts facts,
            CorporatePolicies policies,
            Market market,
            TradeRecord trades,
            InterCorporateLoanBook loanBook) {
        this(
                facts,
                policies,
                market,
                trades,
                loanBook,
                new CorporateDebtBook(
                        facts.holders().corporation(),
                        null,
                        CorporatePlan.NO_PROPERTY_VALUE,
                        CorporatePlan.NO_PROPERTY_ENCUMBRANCE,
                        facts.holders().planStart(),
                        LocalDate.MAX,
                        facts.holders().events()),
                CorporatePlan.NO_PROPERTY_VALUE,
                CorporatePlan.NO_PROPERTY_BASIS,
                CorporatePlan.NO_STATIC_DEBT_BALANCE);
    }

    CorporationState(
            Facts facts,
            CorporatePolicies policies,
            Market market,
            TradeRecord trades,
            InterCorporateLoanBook loanBook,
            CorporateDebtBook debtBook,
            BiFunction<PropertyId, LocalDate, @Nullable Money> propertyValue,
            BiFunction<PropertyId, LocalDate, CorporatePlan.@Nullable PropertyBasis> propertyBasis,
            BiFunction<CorporationId, LocalDate, Money> staticDebtBalance) {
        var c = facts.holders().corporation();
        var closingDay = facts.holders().closingDay();
        corporation = c;
        this.trades = trades;
        this.loanBook = loanBook;
        this.debtBook = debtBook;
        this.propertyValue = propertyValue;
        this.propertyBasis = propertyBasis;
        this.staticDebtBalance = staticDebtBalance;
        this.market = market;
        this.lossHarvesting = policies.lossHarvesting();
        this.funding = policies.funding().getOrDefault(c.getId(), CorporateFundingOrder.of(c));
        this.closes = closingDay == null ? LocalDate.MAX : closingDay;
        this.openYearStart = c.taxYearContaining(facts.holders().planStart()).start();
        this.safeIncomeOnHand = c.findOpeningSafeIncome().orElse(null);
        this.deliveries = Map.copyOf(facts.deliveries());
        this.distributed = List.copyOf(facts.distributed());
        this.closingPolicies = List.copyOf(facts.closingPolicies());
        // Kept for every corporation: its closing, a freeze's redemptions and its holders' deaths count them.
        personsDividends = new PersonsDividendsOnShares(
                c, facts.holders().shareholdersOnDay(), facts.holders().events(), facts.excluded());
        holderFacts = facts.holders();
        holders = CorporateHolders.of(
                holderFacts,
                Map.of(),
                this.distributed.stream().map(Distributed::shares).toList());
        for (var account : c.getAccounts()) {
            switch (account) {
                case CashAccount cashAccount -> cash.add(AccountLedger.of(cashAccount));
                case NonRegisteredAccount investmentAccount -> investments.add(AccountLedger.of(investmentAccount));
                case ShareholderLoanAccount loan -> loanLedgers.add(AccountLedger.of(loan));
                case DueFromShareholderAccount debt -> {
                    owedBy.put(debt.getId(), debt.openingValue());
                    borrowers.put(debt.getId(), debt.getShareholderId());
                }
                default -> {}
            }
        }
        cashFlowAccountId = cash.stream()
                .filter(l -> l.account().isCashFlowAccount())
                .findFirst()
                .orElseThrow(() ->
                        new IllegalStateException("Normalization flags a cash-flow account (CorporationNormalizer)"))
                .account()
                .getId();
        Money loans = sum(loanLedgers, AccountLedger::balance);
        var held = AllowanceAssets.of(investments);
        var startLoans = loanBook.openingBalances(c.getId());
        LocalDate startDate = holderFacts.planStart();
        var events = holderFacts.events();
        // Its bank debts already advanced at the start, loans and advances to it (s. 181.2(3)(c)).
        Money debts = c.getDebts().isEmpty()
                ? Money.ZERO
                : c.getDebts().stream()
                        .filter(d -> Corporation.heldBefore(d.findAdvanced().orElse(null), startDate, events))
                        .map(CorporateDebt::getBalance)
                        .collect(Money.summing());
        startBankDebts = debts;
        Money startRealProperty = openingRealPropertyCarryingValue(c, startDate, events);
        balances = CorporateBalances.builder()
                .cash(sum(cash, AccountLedger::balance))
                .value(sum(investments, l -> l.portfolio().value()))
                .costBase(sum(investments, l -> l.portfolio().costBase()))
                .opening(c.getOpening())
                .precedingYear(c.findOpening().isPresent())
                .remittancesDue(unpaidRemittances(c))
                .taxInstalmentsDue(unpaidInstalments(c))
                .payrollTaxOwing(Money.ZERO)
                .salariesOwing(Money.ZERO)
                .shareholderLoans(loans)
                .dueFromShareholders(Money.sum(owedBy.values()))
                .startBalanceSheet(c.getOpening()
                        .findBalanceSheet()
                        .orElseGet(() -> T2Schedule33.balanceSheetFor(
                                        c.getOpening().getTaxableCapital(),
                                        loans.plus(startLoans.principalPayable())
                                                .plus(debts),
                                        held.shares(),
                                        held.corporateDebt(),
                                        held.financialInstitutionDebt())
                                .toBuilder()
                                .loansToOtherCorporations(startLoans.principalReceivable())
                                .build()
                                .retaining(c.getOpening()
                                        .getTaxableCapital()
                                        .minus(loans)
                                        .minus(startLoans.principalPayable())
                                        .minus(debts)
                                        .plus(held.shares())
                                        .plus(held.corporateDebt())
                                        .plus(held.financialInstitutionDebt())
                                        .plus(startLoans.principalReceivable()))))
                .startNetAssets(sum(cash, AccountLedger::balance)
                        .plus(sum(investments, l -> l.portfolio().value()))
                        .plus(Money.sum(owedBy.values()))
                        .plus(startLoans.receivableTotal())
                        .minus(c.getOpening().lastYearBalance())
                        .minus(Money.sum(unpaidRemittances(c).values()))
                        .minus(Money.sum(unpaidInstalments(c).values()))
                        .minus(loans)
                        .minus(startLoans.payableTotal()))
                .startShareholderLoans(loans)
                .held(held)
                .startHeld(held)
                .interCorporateLoans(startLoans)
                .startInterCorporateLoans(startLoans)
                .realPropertyCarryingValue(startRealProperty)
                .startRealPropertyCarryingValue(startRealProperty)
                .build();
    }

    /**
     * Each year's losses with what {@code added} gives it and less what {@code taken} does; none left, the year goes.
     */
    private static <K extends Comparable<? super K>> SortedMap<K, Money> moved(
            Map<K, Money> losses, Map<K, Money> added, Map<K, Money> taken) {
        var moved = new TreeMap<>(losses);
        added.forEach((year, amount) -> moved.merge(year, amount, Money::plus));
        taken.forEach((year, amount) -> moved.merge(year, amount.negate(), Money::plus));
        moved.values().removeIf(amount -> !amount.isGreaterThan(Money.ZERO));
        return moved;
    }

    CorporateBalances balances() {
        return balances;
    }

    /**
     * The taxation year it closed last, as its associates outside its cohort read it while their own years ending in
     * the same calendar year are still open (s. 125(3), Schedule 23's one agreement for the calendar year): its days,
     * its return and the balances it opened from (its last return's figures, s. 125(5.1)); and as a holder whose
     * year ends on another day reads it, the flows it booked: the dividends it paid the holder, each on its day and as
     * its close left its type (s. 186(1)(b): "its taxation year in which it paid the dividend").
     *
     * @param tax its return as filed
     * @param assessed its return as it stands: as reworked or reassessed since (a group's agreement at the calendar
     *     year's last close), else as filed
     */
    @Builder(toBuilder = true)
    record ClosedYear(
            TaxYear taxYear,
            CorporateTax tax,
            CorporateTax assessed,
            CorporateBalances openedFrom,
            List<CorporateFlow> booked,
            @Nullable WindUpPaidOut windUp) {

        ClosedYear {
            booked = List.copyOf(booked);
        }

        /**
         * Its taxation years that ended in the calendar year before this one did, as a second taxation year ending in
         * this one's calendar year reads them (s. 125(5.1)(a)(iii), (b) E; s. 248(1) "balance-due day" (d)(i)(C)(II)):
         * the figures of the return this year opened from, its taxable capital from its balance sheet as this year
         * opened (Schedule 33); every one nil where this was its first taxation year.
         */
        Opening.PrecedingCalendarYear precedingCalendarYear() {
            return openedFrom.precedingYear()
                    ? openedFrom.requestOpening().asPrecedingCalendarYear()
                    : Opening.PrecedingCalendarYear.NONE;
        }
    }

    /** Its taxation year closed last; none before it has closed one. */
    @Nullable
    ClosedYear lastClosed() {
        if (lastClosedYear == null || lastClosedTax == null || lastClosedFrom == null) {
            return null;
        }
        return ClosedYear.builder()
                .taxYear(lastClosedYear)
                .tax(lastClosedTax)
                .assessed(lastClosedAssessed != null ? lastClosedAssessed : lastClosedTax)
                .openedFrom(lastClosedFrom)
                .booked(lastClosedBooked)
                .windUp(lastClosedWindUp)
                .build();
    }

    /** Its closed taxation year containing {@code day}, if that taxation year has already closed. */
    @Nullable
    ClosedYear closedContaining(LocalDate day) {
        for (var closed : closedYears.values()) {
            if (closed.taxYear().contains(day)) {
                return closed;
            }
        }
        return null;
    }

    /** Every taxation year closed so far, in closing order. */
    Collection<ClosedYear> closedYears() {
        return Collections.unmodifiableCollection(closedYears.values());
    }

    Corporation corporation() {
        return corporation;
    }

    LocalDate closes() {
        return closes;
    }

    TaxYear taxYearEndingIn(Year y) {
        return corporation.taxYearEndingIn(y);
    }

    /** Its last taxation year closed, which its loans' ledgers are as of the end of; none before its first close. */
    Optional<TaxYear> findLastClosedYear() {
        return Optional.ofNullable(lastClosedYear);
    }

    TaxYear taxYearContaining(LocalDate day) {
        return corporation.taxYearContaining(day);
    }

    InterCorporateLoanBook loanBook() {
        return loanBook;
    }

    LossHarvesting lossHarvesting() {
        return lossHarvesting;
    }

    /**
     * Given up to its parent as it winds up into it under s. 88(1) on {@code day}, its closing: the parent's for its
     * taxation years beginning after the winding-up began (s. 88(1.1), (1.2)), which the parent's own return gives its
     * next opening. Its losses go with their years' inclusion rates, those its own subsidiaries' rows carry with them
     * (its own at the next tier).
     */
    void passLosses(CorporationState parent, LocalDate day) {
        lossesPassedTo = parent;
        lossesPassedOn = day;
        var opening = balances.opening();
        opening(opening.toBuilder()
                .netCapitalLosses(Map.of())
                .netCapitalLossInclusionRates(Map.of())
                .nonCapitalLosses(Money.ZERO)
                .nonCapitalLossesByYear(Map.of())
                .woundUpSubsidiaries(opening.getWoundUpSubsidiaries().stream()
                        .map(row -> row.toBuilder()
                                .netCapitalLosses(Map.of())
                                .netCapitalLossInclusionRates(Map.of())
                                .nonCapitalLosses(Map.of())
                                .build())
                        .toList())
                .build());
    }

    /** Inputs to {@link #prepare(PrepareInputs)}. */
    @Builder(toBuilder = true)
    record PrepareInputs(
            TaxYear taxYear,
            Timeline timeline,
            Market market,
            CorporateHst corporateHst,
            Function<TaxYear, List<HstRequests.AssociateYear>> hstAssociates,

            @ByCalendarYear("payroll is settled on calendar years")
            @SharedMutable("transient read-once parameter record")
            Map<Year, CorporatePayrolls.Paid> paid,

            RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache,
            @Nullable LocalDate endsOn) {
        PrepareInputs {
            requireNonNull(taxYear);
            requireNonNull(timeline);
            requireNonNull(market);
            requireNonNull(corporateHst);
            requireNonNull(hstAssociates);
            requireNonNull(paid);
            requireNonNull(instalmentsCache);
        }
    }

    /**
     * Its year begun, what doesn't read the year's flows: its ledgers' year started, its business income and HST, its
     * opening day. {@link Prepared#open} opens it with the year's flows; {@link Prepared#inputs} gives a year's inputs
     * with the flows known so far, for its run to go day by day before the year's flows are all known.
     */
    Prepared prepare(PrepareInputs inputs) {
        var taxYear = inputs.taxYear();
        var timeline = inputs.timeline();
        var market = inputs.market();
        var paid = inputs.paid();
        var endsOn = inputs.endsOn();
        reassessedTax = Money.ZERO;
        payersCarryBackTax = Money.ZERO;
        reassessedByPayers.clear();
        cash.forEach(AccountLedger::startYear);
        investments.forEach(AccountLedger::startYear);
        // Last year's were added by its runs; those known as the year starts are its first run's from its start.
        costAdded.clear();
        takeCostAdded(taxYear, endsOn);
        Factor index = market.prices().at(Year.from(taxYear.end()));
        // A wind-up's short year earns to the day before it.
        LocalDate accruesTo = endsOn != null && endsOn.minusDays(1).isBefore(closes) ? endsOn.minusDays(1) : closes;
        Money businessIncome = BusinessAccruals.income(corporation, accruesTo, taxYear, timeline, market);
        LocalDate yearStart = taxYear.start();
        LocalDate opened = timeline.startDate().isAfter(yearStart) ? timeline.startDate() : yearStart;
        var hst = inputs.corporateHst()
                .kept(CorporateHst.Inputs.builder()
                        .corporation(corporation)
                        .taxYear(taxYear)
                        .market(market)
                        .businessIncome(businessIncome)
                        .closes(accruesTo)
                        .carried(hstCarried)
                        .associates(inputs.hstAssociates())
                        .build());
        LocalDate closingDay = endsOn == null && taxYear.contains(closes) ? closes : null;
        var payrollTax = PayrollTaxFlows.of(PayrollTaxFlows.Inputs.builder()
                .taxYear(taxYear)
                .opened(opened)
                .planStart(timeline.startDate())
                .id(corporation.getId())
                .payrolls(paid)
                .lastYearOwing(balances.payrollTaxOwing())
                .lastYearOwingDue(balances.payrollTaxOwingDue())
                .closingDay(closingDay)
                .build());
        loanLedgers.forEach(AccountLedger::startYear);
        return new Prepared(
                taxYear,
                timeline,
                market,
                List.copyOf(paid.values()),
                inputs.instalmentsCache(),
                endsOn,
                closingDay,
                index,
                accruesTo,
                businessIncome,
                opened,
                yearStart,
                hst,
                payrollTax,
                balances.payrollTaxOwing(),
                balances.payrollTaxOwingDue());
    }

    /**
     * The part of its taxation year the run covers, from the day it opened to its end or a wind-up's day: the days
     * over the year's own (a February 29 counted where the year holds one, whichever calendar year it opened in).
     */
    static Factor yearFactor(TaxYear taxYear, LocalDate opened, @Nullable LocalDate endsOn) {
        LocalDate runEnds = endsOn != null ? endsOn : taxYear.end().plusDays(1);
        if (endsOn == null && !opened.isAfter(taxYear.start())) {
            return Factor.ONE;
        }
        return Factor.of(BigDecimal.valueOf(ChronoUnit.DAYS.between(opened, runEnds))
                .divide(BigDecimal.valueOf(taxYear.days()), Money.MC));
    }

    /** Restores a previously saved {@link Prepared} bound to this corporation state and the restoring run's market. */
    Prepared restorePrepared(
            Prepared.Saved saved,
            Timeline timeline,
            Market market,
            RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache) {
        var prepared = new Prepared(
                saved.taxYear,
                timeline,
                market,
                saved.payrolls,
                instalmentsCache,
                saved.endsOn,
                saved.closingDay,
                saved.index,
                saved.accruesTo,
                saved.businessIncome,
                saved.opened,
                saved.yearStart,
                saved.hst,
                saved.payrollTax,
                saved.lastYearPayrollTaxOwing,
                saved.lastYearPayrollTaxOwingDue);
        prepared.taxPayments = saved.taxPayments;
        return prepared;
    }

    /** A year begun ({@link #prepare}), to be opened with its flows. */
    final class Prepared {
        private final TaxYear taxYear;
        private final Timeline timeline;
        private final Market market;
        /** Each calendar year's payroll its days touch, as far as decided ({@link #paid}). */
        private List<CorporatePayrolls.Paid> payrolls;

        private final RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments>
                instalmentsCache;
        private final @Nullable LocalDate endsOn;
        private final @Nullable LocalDate closingDay;
        private final Factor index;
        private final LocalDate accruesTo;
        private final Money businessIncome;
        private final LocalDate opened;
        private final LocalDate yearStart;
        private final HstMethod.Kept hst;
        private PayrollTaxFlows.Owed payrollTax;
        /** What last year's payroll tax return left owing as the year opened, and the day it was due. */
        private final Money lastYearPayrollTaxOwing;

        private final @Nullable LocalDate lastYearPayrollTaxOwingDue;
        private @Nullable List<CorporateFlow> taxPayments;
        /**
         * Its accruals, worked out once: they read none of the year's flows, which each quote and advance gives anew.
         */
        private @Nullable List<CorporateFlow> accrualsCache;

        Saved save() {
            return new Saved(
                    taxYear,
                    List.copyOf(payrolls),
                    endsOn,
                    closingDay,
                    index,
                    accruesTo,
                    businessIncome,
                    opened,
                    yearStart,
                    hst,
                    payrollTax,
                    lastYearPayrollTaxOwing,
                    lastYearPayrollTaxOwingDue,
                    taxPayments == null ? null : List.copyOf(taxPayments));
        }

        @RequiredArgsConstructor(access = lombok.AccessLevel.PRIVATE)
        static final class Saved {
            private final TaxYear taxYear;
            private final List<CorporatePayrolls.Paid> payrolls;
            private final @Nullable LocalDate endsOn;
            private final @Nullable LocalDate closingDay;
            private final Factor index;
            private final LocalDate accruesTo;
            private final Money businessIncome;
            private final LocalDate opened;
            private final LocalDate yearStart;
            private final HstMethod.Kept hst;
            private final PayrollTaxFlows.Owed payrollTax;
            private final Money lastYearPayrollTaxOwing;
            private final @Nullable LocalDate lastYearPayrollTaxOwingDue;
            private final @Nullable List<CorporateFlow> taxPayments;
        }

        private Prepared(
                TaxYear taxYear,
                Timeline timeline,
                Market market,
                List<CorporatePayrolls.Paid> payrolls,
                RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache,
                @Nullable LocalDate endsOn,
                @Nullable LocalDate closingDay,
                Factor index,
                LocalDate accruesTo,
                Money businessIncome,
                LocalDate opened,
                LocalDate yearStart,
                HstMethod.Kept hst,
                PayrollTaxFlows.Owed payrollTax,
                Money lastYearPayrollTaxOwing,
                @Nullable LocalDate lastYearPayrollTaxOwingDue) {
            this.taxYear = taxYear;
            this.timeline = timeline;
            this.market = market;
            this.payrolls = payrolls;
            this.instalmentsCache = instalmentsCache;
            this.endsOn = endsOn;
            this.closingDay = closingDay;
            this.index = index;
            this.accruesTo = accruesTo;
            this.businessIncome = businessIncome;
            this.opened = opened;
            this.yearStart = yearStart;
            this.hst = hst;
            this.payrollTax = payrollTax;
            this.lastYearPayrollTaxOwing = lastYearPayrollTaxOwing;
            this.lastYearPayrollTaxOwingDue = lastYearPayrollTaxOwingDue;
        }

        /**
         * A calendar year's payroll its days touch, decided after it was prepared: a year open across the household's
         * years (a June 30 year opened July 1) learns its second calendar year's as the household's year starts. Its
         * remittances and the payroll tax it books and pays are worked out again with it (PayrollTaxFlows.of), from
         * what last year's return left as the year opened.
         */
        void paid(CorporatePayrolls.Paid paid) {
            var byYear = new LinkedHashMap<Year, CorporatePayrolls.Paid>();
            payrolls.forEach(p -> byYear.put(p.year(), p));
            byYear.put(paid.year(), paid);
            payrolls = List.copyOf(byYear.values());
            payrollTax = PayrollTaxFlows.of(PayrollTaxFlows.Inputs.builder()
                    .taxYear(taxYear)
                    .opened(opened)
                    .planStart(timeline.startDate())
                    .id(corporation.getId())
                    .payrolls(byYear)
                    .lastYearOwing(lastYearPayrollTaxOwing)
                    .lastYearOwingDue(lastYearPayrollTaxOwingDue)
                    .closingDay(closingDay)
                    .build());
        }

        /**
         * Its year opened with its flows: what other owners' superficial losses add to the cost base of what it bought
         * on days of the year (s. 53(1)(f)) taken first, the household's year filing them as it ends. Its first round
         * goes on from {@code advanced} where that run, begun as the year started, applied the year's first days as
         * these flows give them and nothing more was taken since; else it runs from the start, adding each on its day.
         */
        OpenCorporateYear open(List<CorporateFlow.Scheduled> flows, @Nullable CorporateYearRun advanced) {
            boolean taken = takeCostAdded(taxYear, endsOn);
            var inputs = inputs(flows);
            return new OpenCorporateYear(
                    CorporationState.this,
                    corporation,
                    inputs,
                    payrollTax.checked(),
                    holders,
                    taxPayments(inputs),
                    taken ? null : advanced);
        }

        /** Clears cached tax payments after the preceding year's return is reopened on reassessment. */
        void dropTaxPayments() {
            taxPayments = null;
        }

        /**
         * Its first round's tax payments, estimated as the year starts: worked out once, as nothing they read of the
         * inputs (its opening and whether it closes) moves with the year's flows.
         */
        List<CorporateFlow> taxPayments(CorporateYearInputs inputs) {
            var estimated = taxPayments;
            if (estimated == null) {
                estimated = CorporateTaxPayments.estimated(
                                corporation, balances, inputs, lastFrequency, instalmentsCache, null)
                        .orElse(List.of());
                taxPayments = estimated;
            }
            return estimated;
        }

        /**
         * The tax payments the year's return requires as far as this run knows them as the year starts: its opening's
         * (last year's tax and balance), and the year's own dividend refund and tax as the last run's return found them
         * (s. 157(2.1), (3)(b)). What a day's CDA is quoted with.
         */
        List<CorporateFlow> taxPayments(CorporateYearInputs inputs, CorporateTax yearsOwn) {
            return CorporateTaxPayments.estimated(
                            corporation, balances, inputs, lastFrequency, instalmentsCache, yearsOwn)
                    .orElse(List.of());
        }

        private List<CorporateFlow> accruals() {
            var worked = accrualsCache;
            if (worked == null) {
                worked = List.copyOf(MonthlyAccruals.of(MonthlyAccruals.Inputs.builder()
                        .corporation(corporation)
                        .closes(accruesTo)
                        .taxYear(taxYear)
                        .timeline(timeline)
                        .market(market)
                        .businessIncome(businessIncome)
                        .hst(hst)
                        .build()));
                accrualsCache = worked;
            }
            return worked;
        }

        /**
         * The year valued as though it ended on {@code day}, a day inside it (the household's December 31): its run
         * through that day, a copy of {@code advanced} where that run applied its first days as these flows give them,
         * else one begun for this from its start, neither read by anything else; nothing of the state is written
         * ({@link CorporationState#valued} gives its row). What other owners' superficial losses add to its cost base
         * since it was prepared isn't taken (open takes it, at its close).
         *
         * @param key the key its first round runs with; none where it isn't run day by day: the first key
         */
        OpenCorporateYear valued(
                List<CorporateFlow.Scheduled> flows,
                @Nullable CorporateYearRun advanced,
                OpenCorporateYear.@Nullable RunKey key,
                LocalDate day) {
            var id = corporation.getId();
            var whole = inputs(flows);
            var runKey = key != null
                    ? key
                    : OpenCorporateYear.firstKey(
                            taxPayments(whole), loanBook.flowsFor(id, taxYear), loanBook.closingOwedByBorrower(id));
            CorporateYearRun run = null;
            if (advanced != null) {
                var copy = advanced.copy();
                if (copy.replan(OpenCorporateYear.flows(whole, id, runKey))) {
                    run = copy;
                }
            }
            if (run == null) {
                run = OpenCorporateYear.begin(CorporationState.this, whole, id, runKey);
            }
            // What a year ending that day owes of its payroll after it, as inputs works a year's from its own last day:
            // the remittances of its pays through the day due after it, the payroll tax its December 31 books less the
            // instalments paid by then (the return's balance and the instalments due after), and anything of last
            // year's due after it. The run's flows through the day are the same either way: only what is due after the
            // day moves from a flow to an amount owing.
            var valuedYear = taxYear.toBuilder().end(day).build();
            var through = flows.stream()
                    .filter(f -> f.corporationId().equals(id)
                            && !f.date().isAfter(day)
                            && !((f instanceof CorporateFlow.Dividend || f instanceof CorporateFlow.Payroll)
                                    && f.date().isBefore(opened)))
                    .toList();
            var remittancesDue =
                    new TreeMap<>(PayrollRemittances.of(valuedYear, id, through, balances.remittancesDue(), payrolls)
                            .owing());
            var byYear = new LinkedHashMap<Year, CorporatePayrolls.Paid>();
            payrolls.forEach(p -> byYear.put(p.year(), p));
            var tax = PayrollTaxFlows.of(PayrollTaxFlows.Inputs.builder()
                    .taxYear(valuedYear)
                    .opened(opened)
                    .planStart(timeline.startDate())
                    .id(id)
                    .payrolls(byYear)
                    .lastYearOwing(lastYearPayrollTaxOwing)
                    .lastYearOwingDue(lastYearPayrollTaxOwingDue)
                    .build());
            tax.instalmentsOwing().forEach((due, amount) -> remittancesDue.merge(due, amount, Money::plus));
            if (lastYearPayrollTaxOwingDue != null
                    && lastYearPayrollTaxOwingDue.isAfter(day)
                    && !lastYearPayrollTaxOwing.isZero()) {
                remittancesDue.merge(lastYearPayrollTaxOwingDue, lastYearPayrollTaxOwing, Money::plus);
            }
            var valued = whole.toBuilder()
                    .valuedOn(day)
                    .yearFactor(yearFactor(taxYear, opened, day.plusDays(1)))
                    .remittancesDue(remittancesDue)
                    .payrollTaxOwing(tax.owing())
                    .payrollTaxOwingDue(tax.owingDue())
                    .build();
            return new OpenCorporateYear(
                    CorporationState.this, corporation, valued, payrollTax.checked(), holders, runKey, run);
        }

        /** The year's inputs with these flows. */
        CorporateYearInputs inputs(List<CorporateFlow.Scheduled> flows) {
            CorporationId id = corporation.getId();
            // Its start year's dividends and salaries before the plan's start were paid from what the opening
            // reflects: its return takes them, but they aren't run.
            List<CorporateFlow.Scheduled> paidBeforeStart = null;
            var own = new ArrayList<CorporateFlow.Scheduled>();
            for (int i = 0; i < flows.size(); i++) {
                var f = flows.get(i);
                if (!f.corporationId().equals(id)) {
                    continue;
                }
                if ((f instanceof CorporateFlow.Dividend || f instanceof CorporateFlow.Payroll)
                        && f.date().isBefore(opened)) {
                    if (paidBeforeStart == null) {
                        paidBeforeStart = new ArrayList<>();
                    }
                    paidBeforeStart.add(f);
                } else {
                    own.add(f);
                }
            }
            var cashFlows = new ArrayList<>(accruals());
            var remitted = PayrollRemittances.of(taxYear, id, own, balances.remittancesDue(), payrolls);
            cashFlows.addAll(remitted.flows());
            cashFlows.addAll(payrollTax.flows());
            LocalDate runEnds = endsOn != null ? endsOn : taxYear.end().plusDays(1);
            boolean closing =
                    (endsOn == null ? taxYear : taxYear.toBuilder().end(endsOn).build()).contains(closes);
            cashFlows.addAll(CorporateTaxPayments.lastYears(id, balances.taxInstalmentsDue(), runEnds, closing));
            SortedMap<LocalDate, Money> remittancesDue;
            if (remitted.owing().isEmpty() && payrollTax.instalmentsOwing().isEmpty()) {
                remittancesDue = Collections.emptySortedMap();
            } else {
                var due = new TreeMap<>(remitted.owing());
                payrollTax.instalmentsOwing().forEach((d, amount) -> due.merge(d, amount, Money::plus));
                remittancesDue = due;
            }
            return CorporateYearInputs.builder()
                    .taxYear(taxYear)
                    .opened(opened)
                    .openingCash(sum(cash, AccountLedger::opening))
                    .planned(cashFlows)
                    .paidBeforeStart(paidBeforeStart == null ? List.of() : paidBeforeStart)
                    .beforeStart(
                            opened.isAfter(yearStart)
                                    ? BusinessAccruals.beforeStart(
                                            corporation, accruesTo, taxYear, opened, market, hst.beforeStart())
                                    : BusinessAccruals.BeforeStart.NONE)
                    .slipsBeforeStart(slipsBeforeStart(opened, yearStart))
                    .remittancesDue(remittancesDue)
                    .payrollTaxOwing(payrollTax.owing())
                    .payrollTaxOwingDue(payrollTax.owingDue())
                    .payrollTaxInstalmentsBeforeStart(payrollTax.instalmentsBeforeStart())
                    .hstIneligible(hst.ineligible())
                    .hstCarry(hst.carry())
                    .index(index)
                    .yearFactor(yearFactor(taxYear, opened, endsOn))
                    .closes(closes)
                    .endsOn(endsOn)
                    .build();
        }
    }

    List<WindUpYear.LifeInsurancePolicy> closingPolicies() {
        return closingPolicies;
    }

    /**
     * What its accounts earned before the plan's start, in its start year (the run opening after January 1): their
     * slips, or none entered, what their opening holdings' yields pay ({@link AccountLedger#slipsBeforeStart}).
     */
    private Map<AccountId, SlipsBeforeStart> slipsBeforeStart(LocalDate opened, LocalDate yearStart) {
        if (!opened.isAfter(yearStart)) {
            return Map.of();
        }
        var slips = new LinkedHashMap<AccountId, SlipsBeforeStart>();
        for (int i = 0; i < cash.size(); i++) {
            var ledger = cash.get(i);
            ledger.slipsBeforeStart(yearStart, opened, market)
                    .ifPresent(s -> slips.put(ledger.account().getId(), s));
        }
        for (int i = 0; i < investments.size(); i++) {
            var ledger = investments.get(i);
            ledger.slipsBeforeStart(yearStart, opened, market)
                    .ifPresent(s -> slips.put(ledger.account().getId(), s));
        }
        return slips;
    }

    /**
     * Its holders, the parents' costs of the shares closed holders passed them those the closed holders' wind-ups give
     * ({@code woundUp}, a round's answers of those winding up in the year), and the shares it distributes passed it the
     * same: each passed holding's cost its holder's {@code sharesReceived} of it in turn (s. 88(1)(c)).
     */
    CorporateHolders holdersReceiving(Map<CorporationId, CorporateTax> woundUp) {
        if (deliveries.isEmpty() && distributed.stream().allMatch(d -> d.delivery() == null)) {
            return holders;
        }
        // A closing's figures last; an earlier year's kept.
        var delivered = new LinkedHashMap<>(this.delivered);
        Stream.concat(
                        deliveries.values().stream().flatMap(List::stream),
                        distributed.stream().flatMap(d -> Stream.ofNullable(d.delivery())))
                .forEach(d -> d.cost(woundUp).ifPresent(cost -> delivered.put(d, cost)));
        this.delivered = Map.copyOf(delivered);
        var received = new LinkedHashMap<CorporationId, List<Money>>();
        deliveries.forEach((holder, each) -> {
            if (each.stream().allMatch(delivered::containsKey)) {
                received.put(holder, each.stream().map(delivered::get).toList());
            }
        });
        holders = CorporateHolders.of(
                holderFacts,
                received,
                distributed.stream()
                        .map(d -> Optional.ofNullable(d.delivery())
                                .map(delivered::get)
                                .map(d.shares()::withAdjustedCostBase)
                                .orElse(d.shares()))
                        .toList());
        return holders;
    }

    /**
     * Shares of {@code heldId} that {@code fromId}'s winding-up passed to {@code toId}: its {@code sharesReceived} of
     * them at their place among those it distributes ({@code windUp.sharesDistributed}).
     */
    @Builder
    record Delivery(CorporationId fromId, CorporationId toId, CorporationId heldId, int position) {

        /** The holder's cost of them as the wind-up gives it; none: not wound up in these answers. */
        Optional<Money> cost(Map<CorporationId, CorporateTax> woundUp) {
            return Optional.ofNullable(woundUp.get(fromId))
                    .map(CorporateTax::getWindUp)
                    .flatMap(w -> w.shareholders().stream()
                            .filter(s -> s.corporationId().equals(toId))
                            .findFirst())
                    .map(s -> s.sharesReceived().stream()
                            .filter(r -> r.corporationId().equals(heldId))
                            .toList())
                    .filter(r -> position < r.size())
                    .map(r -> r.get(position).cost());
        }
    }

    /**
     * Shares it distributes on its winding-up at their cost amount to it, its adjusted cost base as entered; passed it
     * on a holder's winding-up ({@code delivery}), their cost the one that wind-up gives.
     */
    @Builder
    record Distributed(
            WindUpYear.SharesDistributed shares, @Nullable Delivery delivery) {}

    /** What each person received on its shares in the plan's years. */
    PersonsDividendsOnShares personsDividends() {
        return personsDividends;
    }

    /** What a holder has received on its shares in the plan's years before this one, each with its day's facts. */
    List<DividendOnShares> dividendsOnShares(CorporationId holder) {
        return dividendsOnShares.getOrDefault(holder, List.of());
    }

    /** Of {@link #dividendsOnShares(CorporationId)}, each class's, of those declared on one. */
    Map<ShareClassId, List<DividendOnShares>> dividendsOnClasses(CorporationId holder) {
        return dividendsOnClasses.getOrDefault(holder, Map.of());
    }

    /**
     * What s. 112(3)(b) reads of each holder's dividends on its shares, were they disposed of: its holdings by the day
     * it last acquired them, each with those received on them in the plan's years through this one and their day's
     * facts; the calculator decides which count.
     */
    Map<CorporationId, CorporationsYear.OnShares> dividendsOnShares() {
        var received = new LinkedHashMap<CorporationId, CorporationsYear.OnShares>();
        for (var holder : holders.holders()) {
            var byClass = holders.holdings(holder, this::dividendsOnShares, this::dividendsOnClasses);
            received.put(
                    holder,
                    CorporationsYear.OnShares.builder()
                            .holdings(byClass.stream()
                                    .map(h -> Subsidiary.Holding.builder()
                                            .shares(h.getShares())
                                            .ownedSince(h.findOwnedSince().orElse(null))
                                            .dividends(h.getDividends())
                                            .build())
                                    .toList())
                            .byClass(byClass)
                            .build());
        }
        return received;
    }

    /**
     * Takes what other owners' superficial losses add to the cost base of what it bought dated in its year {@code y}
     * or before into the year's (s. 53(1)(f)), its year ending the day before {@code endsOn} where it winds up; returns
     * whether any was waiting.
     */
    private boolean takeCostAdded(TaxYear taxYear, @Nullable LocalDate endsOn) {
        var owned = investments.stream().map(l -> l.account().getId()).collect(toSet());
        var taken = trades.take(owned, endsOn != null ? endsOn : taxYear.end().plusDays(1));
        taken.forEach((held, days) -> days.forEach((day, amount) ->
                costAdded.computeIfAbsent(day, _ -> new LinkedHashMap<>()).merge(held, amount, Money::plus)));
        return !taken.isEmpty();
    }

    /** The investments its account holds (each a holding of its rows). */
    List<Investment> investmentsOf(AccountId account) {
        return investments.stream()
                .filter(l -> l.account().getId().equals(account))
                .flatMap(l -> l.portfolio().investments().stream())
                .toList();
    }

    CorporateYearRun startRun(CorporateYearInputs inputs, CorporateYearRun.Holds holds) {
        var floors = new LinkedHashMap<AccountLedger, Money>();
        cash.forEach(l -> floors.put(
                l, l.account().minimumBalance().times(inputs.index()).toMoney(Precision.CENTS, RoundingMode.HALF_UP)));
        return new CorporateYearRun(
                corporation.getId(),
                inputs.filedTaxYear(),
                inputs.opened(),
                floors,
                cashFlowAccountId,
                investments,
                loanLedgers,
                funding,
                corporation.getTopUp(),
                market,
                trades,
                inputs.runEnds(),
                inputs.closing() ? closes : null,
                costAdded,
                costHeld,
                holds,
                debtBook.copy());
    }

    @Builder(toBuilder = true)
    record CarriedBack(LossCarryBack lossCarryBack, ReassessmentChange notional) {

        CarriedBack {
            requireNonNull(lossCarryBack);
            requireNonNull(notional);
        }
    }

    /**
     * Reworked with them: its Part IV on the payer's dividends, its share of the payer's refund (s. 186(1)(b)), and
     * what that changes of its own refunds.
     *
     * @param tax what the reworked years' returns add to its net tax, owed with the balance (negative: refunded)
     * @param closing what they change of the year's closing RDTOH and GRIP
     * @param notices the reworked years' notices of reassessment, their balances adding to {@code tax}
     */
    @Builder(toBuilder = true)
    record ByPayers(Money tax, ReassessmentChange closing, List<CorporateYear.Reassessment> notices) {

        static final ByPayers NONE = ByPayers.builder()
                .tax(Money.ZERO)
                .closing(ReassessmentChange.NONE)
                .notices(List.of())
                .build();

        ByPayers {
            requireNonNull(tax);
            requireNonNull(closing);
            notices = List.copyOf(notices);
        }

        boolean isNone() {
            return tax.isZero() && closing.leavesPools() && notices.isEmpty();
        }

        ByPayers plus(ByPayers other) {
            var both = new ArrayList<>(notices);
            both.addAll(other.notices);
            return ByPayers.builder()
                    .tax(tax.plus(other.tax))
                    .closing(closing.plus(other.closing))
                    .notices(both)
                    .build();
        }
    }

    /**
     * Its Part IV on a payer's dividends reworked (s. 186(1)(b)), assessed this year and owed with the balance; its
     * accounts are worked out again from last year's return ({@link #reopened}).
     */
    void reworkedByPayers(ByPayers change) {
        payersCarryBackTax = payersCarryBackTax.plus(change.tax());
        reassessedByPayers.addAll(change.notices());
        owe(change.tax());
    }

    /**
     * Last year's return reworked: its extra tax is owed with the balance and its losses move by what it changed (its
     * Schedule 4's closing, a carry-back cut to what it now has among them), so what the plan added since stays; the
     * rest of its opening is worked out again from the return ({@link #reopened}). Wound up into a parent, the losses
     * are the parent's (s. 88(1.1), (1.2)), so theirs move.
     */
    void reworked(Year year, CorporateTax before, CorporateTax after) {
        reworked(firstClosedIn(year), before, after);
    }

    void reworked(TaxYear taxYear, CorporateTax before, CorporateTax after) {
        Money more = after.netTax().minus(before.netTax());
        reassessedTax = reassessedTax.plus(more);
        // Original Part III tax is paid on the election day (ITA s. 184(2)), not carried in opening.partIIITaxOwing;
        // any reassessment change to net tax (including Part III tax) is owed with the balance.
        owe(more);
        if (lossesPassedTo == null) {
            lossesMoved(before, after);
        } else {
            var passer = lastPasser();
            requireNonNull(passer.lossesPassedTo)
                    .passedLossesMoved(before, after, requireNonNull(passer.lossesPassedOn));
        }
    }

    private TaxYear firstClosedIn(Year year) {
        for (var closed : closedYears.keySet()) {
            if (Year.from(closed.end()).equals(year)) {
                return closed;
            }
        }
        return corporation.taxYearEndingIn(year);
    }

    /** Of the subsidiaries its losses passed through, the one that passed them to their holder: it or one below it. */
    private CorporationState lastPasser() {
        var next = lossesPassedTo;
        return next == null || next.lossesPassedTo == null ? this : next.lastPasser();
    }

    private void lossesMoved(CorporateTax before, CorporateTax after) {
        lossesMoved(before, after, (losses, own) -> losses);
    }

    /** Its opening's losses moved by what {@code after} carries forward past {@code before}, each on {@code keys}. */
    private void lossesMoved(CorporateTax before, CorporateTax after, OnKeys keys) {
        var was = balances.opening();
        var capital = was.getNetCapitalLosses();
        var nonCapital = was.getNonCapitalLossesByYear();
        opening(was.toBuilder()
                .netCapitalLosses(moved(
                        capital,
                        keys.on(after.netCapitalLosses(), capital),
                        keys.on(before.netCapitalLosses(), capital)))
                .nonCapitalLosses(
                        was.getNonCapitalLosses().plus(after.nonCapitalLosses().minus(before.nonCapitalLosses())))
                .nonCapitalLossesByYear(moved(
                        nonCapital,
                        keys.on(after.nonCapitalLossesByYear(), nonCapital),
                        keys.on(before.nonCapitalLossesByYear(), nonCapital)))
                .build());
    }

    /** Losses keyed by the taxation year each arose in, put on another corporation's keys. */
    @FunctionalInterface
    private interface OnKeys {
        Map<LocalDate, Money> on(Map<LocalDate, Money> losses, Map<LocalDate, Money> own);
    }

    /**
     * A subsidiary's losses, keyed by its taxation years' last days, on its own: each on its key ending in the same
     * calendar year, else its year ending in that calendar year, as the plan counts its years until the windows count
     * taxation years.
     */
    private Map<LocalDate, Money> onOwnYears(Map<LocalDate, Money> losses, Map<LocalDate, Money> own) {
        var keyed = new LinkedHashMap<LocalDate, Money>();
        losses.forEach((arose, amount) -> {
            Year inYear = Year.from(arose);
            LocalDate key = own.keySet().stream()
                    .filter(k -> Year.from(k).equals(inYear))
                    .findFirst()
                    .orElseGet(() -> taxYearEndingIn(inYear).end());
            keyed.merge(key, amount, Money::plus);
        });
        return keyed;
    }

    /**
     * A wound-up subsidiary's year reworked after its losses passed to it: while its opening still carries them as the
     * subsidiaries' (Schedule 4 lines 105 and 205), its own year reworked with the subsidiary's takes them again from
     * the subsidiary's return ({@link #reopened}, the calculator's rows), and that rework moves its row ({@link
     * #reworked}); once they're its own, its own losses move. They're its own for its taxation years beginning after
     * the winding-up began (s. 88(1.1): "any taxation year commencing after the commencement of the winding-up"), the
     * subsidiary's closing {@code passedOn}: where its open year began on or before it, they move its next opening, as
     * its return for the open year carries them there ({@link #close}).
     */
    private void passedLossesMoved(CorporateTax before, CorporateTax after, LocalDate passedOn) {
        if (!openYearStart.isAfter(passedOn)) {
            passedLossesWaiting.add(
                    PassedLossesMove.builder().before(before).after(after).build());
            return;
        }
        passedLossesMoved(before, after);
    }

    private void passedLossesMoved(CorporateTax before, CorporateTax after) {
        if (balances.opening().getWoundUpSubsidiaries().isEmpty()) {
            lossesMoved(before, after, this::onOwnYears);
        }
    }

    /** A subsidiary's return reworked, waiting for the parent's next opening. */
    @Builder(toBuilder = true)
    private record PassedLossesMove(CorporateTax before, CorporateTax after) {}

    /**
     * What a carry-back cut by a rework gave back is repaid with the balance (the losses come back in its pools with
     * the return's Schedule 4, {@link #reworked}); its GRIP gets back what it took through the loss year's B, worked
     * out again ({@link #reopened}).
     */
    void notCarriedBack(Money repaid) {
        owe(repaid);
    }

    /**
     * This year's opening as last year's return now stands once reworked, the calculator's next opening: the other
     * years' moves are in the reworked return already (its opening change), so none is added. What the plan changed of
     * it since the return was filed stays: the losses and tax owing as {@link #reworked} moved them (the payers' tax, a
     * refund repaid). The subsidiaries wound up into it are the return's, as their own returns now stand.
     */
    void reopened(TaxYear reworked, CorporateTax now) {
        var was = balances.opening();
        if (reworked.equals(lastClosedYear)) {
            lastClosedAssessed = now;
        }
        var priorClosed = closedYears.get(reworked);
        if (priorClosed != null) {
            closedYears.put(reworked, priorClosed.toBuilder().assessed(now).build());
        }
        var next = NextOpening.of(now, NextOpening.Changes.reworked(reworked.contains(closes)));
        balances = balances.toBuilder()
                .opening(next.toBuilder()
                        .netCapitalLosses(was.getNetCapitalLosses())
                        .nonCapitalLosses(was.getNonCapitalLosses())
                        .nonCapitalLossesByYear(was.getNonCapitalLossesByYear())
                        .taxOwing(was.getTaxOwing())
                        .partIIITaxOwing(was.getPartIIITaxOwing())
                        .build())
                .build();
    }

    private void opening(Opening opening) {
        balances = balances.toBuilder().opening(opening).build();
    }

    private void owe(Money more) {
        var was = balances.opening();
        opening(was.withTaxOwing(was.getTaxOwing().plus(more)));
    }

    @Nullable
    Money safeIncomeOnHand() {
        return safeIncomeOnHand;
    }

    /** Closes its taxation year, reported in the calendar year {@code y} it ends in (s. 249(1.1)). */
    CorporateYear close(Year y, OpenCorporateYear year, CorporateTax tax, CarriedBack carriedBack, ByPayers byPayers) {
        return close(y, year, tax, null, carriedBack, byPayers);
    }

    /**
     * Closes its taxation year, keeping {@code windUp} on {@link ClosedYear} when the year closes on a wind-up so a
     * parent closing in a later cohort can read what s. 88(1) passed it.
     */
    CorporateYear close(
            Year y,
            OpenCorporateYear year,
            CorporateTax tax,
            @Nullable WindUpPaidOut windUp,
            CarriedBack carriedBack,
            ByPayers byPayers) {
        if (safeIncomeOnHand != null) {
            // Its account kept by the calculator: next year opens with its closing.
            safeIncomeOnHand = requireNonNull(tax.safeIncomeOnHand()).closing();
        }
        lastFrequency = tax.payments().frequency();
        payersCarryBackTax = payersCarryBackTax.plus(byPayers.tax());
        reassessedByPayers.addAll(byPayers.notices());
        var inputs = year.inputs();
        hstCarried = inputs.hstCarry();
        var done = year.run();
        costHeld = done.costAddedLeft();
        var booked = done.booked();
        for (var holder : holders.holders()) {
            for (var dividend : booked.dividendsTo(holder)) {
                var received = holders.facts().dividend(holder, dividend.date(), dividend.amount());
                dividendsOnShares
                        .computeIfAbsent(holder, _ -> new ArrayList<>())
                        .add(received);
                dividend.findShareClassId()
                        .ifPresent(k -> dividendsOnClasses
                                .computeIfAbsent(holder, _ -> new HashMap<>())
                                .computeIfAbsent(k, _ -> new ArrayList<>())
                                .add(received));
            }
        }
        personsDividends.close(inputs.taxYear(), booked, year.retyped());
        var opening = balances;
        lastClosedYear = inputs.taxYear();
        lastClosedTax = tax;
        lastClosedAssessed = null;
        lastClosedFrom = opening;
        lastClosedBooked = booked.flows();
        lastClosedWindUp = windUp;
        closedYears.put(
                lastClosedYear,
                ClosedYear.builder()
                        .taxYear(lastClosedYear)
                        .tax(tax)
                        .assessed(tax)
                        .openedFrom(opening)
                        .booked(lastClosedBooked)
                        .windUp(windUp)
                        .build());
        cash = done.cashLedgers();
        investments = done.investmentLedgers();
        done.fileDeniedLosses();
        loanLedgers = done.loanLedgers();
        debtBook = done.debtBook();
        Money owedToIt = owedAtYearEnd(booked);
        owedBy.replaceAll((id, owed) -> owedAtYearEnd(owed, id, booked));
        LocalDate endDay = inputs.filedTaxYear().end();
        var propertySummary = realPropertySummaryOn(endDay);
        Money bankDebts = bankDebtsOn(endDay, done);
        balances = CorporateBalances.builder()
                .cash(sum(cash, AccountLedger::balance))
                .value(sum(investments, l -> l.portfolio().value()))
                .costBase(sum(investments, l -> l.portfolio().costBase()))
                .opening(NextOpening.of(
                        tax,
                        NextOpening.Changes.builder()
                                .reassessed(carriedBack.notional().plus(byPayers.closing()))
                                .closing(inputs.closing())
                                .carryBackRefund(carriedBack.lossCarryBack().refund())
                                .payersTax(byPayers.tax())
                                .instalmentsOverpaid(inputs.closing() ? Money.ZERO : year.instalmentsOverpaid(tax))
                                .build()))
                .precedingYear(true)
                .remittancesDue(inputs.remittancesDue())
                .taxInstalmentsDue(CorporateTaxPayments.paidAfter(tax, inputs))
                .payrollTaxOwing(inputs.payrollTaxOwing())
                .payrollTaxOwingDue(inputs.payrollTaxOwingDue())
                .salariesOwing(booked.salariesOwing())
                .shareholderLoans(sum(loanLedgers, AccountLedger::balance))
                .dueFromShareholders(owedToIt)
                .startBalanceSheet(opening.startBalanceSheet())
                .startNetAssets(opening.startNetAssets())
                .startShareholderLoans(opening.startShareholderLoans())
                .held(AllowanceAssets.of(investments))
                .startHeld(opening.startHeld())
                .statedCapitalRemoved(opening.statedCapitalRemoved().plus(booked.statedCapitalRemoved()))
                .debtRepaid(netDebtRepaidOn(endDay, done, opening, booked))
                .capitalIssued(opening.capitalIssued().plus(booked.capitalIssued()))
                .interCorporateLoans(loanBook.balanceSheetValuesAt(corporation.getId(), endDay))
                .startInterCorporateLoans(opening.startInterCorporateLoans())
                .realPropertyCarryingValue(propertySummary.carryingValue())
                .startRealPropertyCarryingValue(opening.startRealPropertyCarryingValue())
                .build();
        openYearStart = inputs.taxYear().end().plusDays(1);
        passedLossesWaiting.forEach(move -> passedLossesMoved(move.before(), move.after()));
        passedLossesWaiting.clear();
        return CorporateYearReport.of(
                y,
                CorporateYearReport.Closed.builder()
                        .corporation(corporation)
                        .inputs(inputs)
                        .run(done)
                        .opening(opening)
                        .closing(balances)
                        .cash(cash)
                        .investments(investments)
                        .loans(loanLedgers)
                        .owedByEach(owedByEach())
                        .checked(year.checked())
                        .reassessedTax(reassessedTax)
                        .payersCarryBackTax(payersCarryBackTax)
                        .reassessedByPayers(CorporateYear.Reassessment.merged(reassessedByPayers))
                        .closingPayouts(year.closingPayouts())
                        .closingLoans(year.closingLoans())
                        .interCorporateLoanBusinessDeduction(
                                loanBook.deductibleFromBusiness(corporation.getId(), inputs.filedTaxYear()))
                        .interestFromCorporations(
                                loanBook.hasLoansAsLender(corporation.getId())
                                        ? loanBook.lenderInterestIncome(corporation.getId(), inputs.filedTaxYear())
                                        : null)
                        .realProperty(propertySummary.fairMarketValue())
                        .realPropertyCostBase(propertySummary.windUpCostBase())
                        .realPropertyRecapture(propertySummary.windUpRecapture())
                        .bankDebts(bankDebts)
                        .build(),
                tax,
                CorporateTaxPayments.settledAtClose(tax, inputs),
                carriedBack.toBuilder()
                        .notional(carriedBack.notional().plus(byPayers.closing()))
                        .build());
    }

    /**
     * Its taxation year still open as it stood at the end of the day it is valued on ({@link Prepared#valued}), the
     * household's December 31: the row a close that day would give, from the run through it and the tax the calculator
     * works for a year ending on it (asked, never filed: Owner's question 2, docs/model/corporations.md). It owes that
     * tax less the instalments the run paid by the day (the return's balance, less what the run's instalments paid past
     * those it requires, with those it requires after the day), what of last year's tax isn't paid by the day
     * ({@link #lastYearsTaxUnpaid}), and of its payroll what a year ending that day owes after it (the valued inputs').
     * No loss is carried back (no return is filed), no payer's rework is assessed, and nothing of the state is written:
     * its ledgers are the run's own copies, its loans and what its shareholders owe it as the run's solvency reads
     * them.
     */
    CorporateYear valued(Year y, OpenCorporateYear year, CorporateTax tax) {
        var inputs = year.inputs();
        var run = year.run();
        var booked = run.booked();
        var valuedCash = run.cashLedgers();
        var valuedInvestments = run.investmentLedgers();
        var valuedLoans = run.loanLedgers();
        var ownTax = NextOpening.of(
                tax,
                NextOpening.Changes.builder()
                        .reassessed(ReassessmentChange.NONE)
                        .closing(false)
                        .carryBackRefund(Money.ZERO)
                        .payersTax(Money.ZERO)
                        .instalmentsOverpaid(year.instalmentsOverpaid(tax))
                        .build());
        // Last year's tax not yet paid on the day is owed with the open year's own.
        var instalmentsDue = new TreeMap<>(CorporateTaxPayments.paidAfter(tax, inputs));
        balances.taxInstalmentsDue()
                .tailMap(inputs.runEnds())
                .forEach((due, amount) -> instalmentsDue.merge(due, amount, Money::plus));
        LocalDate endDay = inputs.filedTaxYear().end();
        var propertySummary = realPropertySummaryOn(endDay);
        Money bankDebts = bankDebtsOn(endDay, run);
        var closing = balances.toBuilder()
                .cash(sum(valuedCash, AccountLedger::balance))
                .value(sum(valuedInvestments, l -> l.portfolio().value()))
                .costBase(sum(valuedInvestments, l -> l.portfolio().costBase()))
                .opening(ownTax.withTaxOwing(ownTax.getTaxOwing().plus(lastYearsBalanceUnpaid(year))))
                .precedingYear(true)
                .remittancesDue(inputs.remittancesDue())
                .taxInstalmentsDue(instalmentsDue)
                .payrollTaxOwing(inputs.payrollTaxOwing())
                .payrollTaxOwingDue(inputs.payrollTaxOwingDue())
                .salariesOwing(booked.salariesOwing())
                .shareholderLoans(loansAtYearEnd(booked))
                .dueFromShareholders(owedAtYearEnd(booked))
                .held(AllowanceAssets.of(valuedInvestments))
                .statedCapitalRemoved(balances.statedCapitalRemoved().plus(booked.statedCapitalRemoved()))
                .debtRepaid(netDebtRepaidOn(endDay, run, balances, booked))
                .capitalIssued(balances.capitalIssued().plus(booked.capitalIssued()))
                .interCorporateLoans(loanBook.balanceSheetValuesAt(corporation.getId(), endDay))
                .realPropertyCarryingValue(propertySummary.carryingValue())
                .build();
        return CorporateYearReport.of(
                y,
                CorporateYearReport.Closed.builder()
                        .corporation(corporation)
                        .inputs(inputs)
                        .run(run)
                        .opening(balances)
                        .closing(closing)
                        .cash(valuedCash)
                        .investments(valuedInvestments)
                        .loans(valuedLoans)
                        .owedByEach(owedByEach(booked))
                        .checked(year.checked())
                        .reassessedTax(Money.ZERO)
                        .payersCarryBackTax(Money.ZERO)
                        .reassessedByPayers(List.of())
                        .closingPayouts(List.of())
                        .closingLoans(List.of())
                        .interCorporateLoanBusinessDeduction(
                                loanBook.deductibleFromBusiness(corporation.getId(), inputs.filedTaxYear()))
                        .interestFromCorporations(
                                loanBook.hasLoansAsLender(corporation.getId())
                                        ? loanBook.lenderInterestIncome(corporation.getId(), inputs.filedTaxYear())
                                        : null)
                        .realProperty(propertySummary.fairMarketValue())
                        .realPropertyCostBase(propertySummary.windUpCostBase())
                        .realPropertyRecapture(propertySummary.windUpRecapture())
                        .bankDebts(bankDebts)
                        .build(),
                tax,
                Money.ZERO,
                CarriedBack.builder()
                        .lossCarryBack(LossCarryBack.builder()
                                .netCapitalLosses(Map.of())
                                .nonCapitalLosses(Map.of())
                                .refund(Money.ZERO)
                                .build())
                        .notional(ReassessmentChange.NONE)
                        .build());
    }

    /** What the opening owed of last year's tax balance that the valued year's run hasn't paid by the day it values. */
    private Money lastYearsBalanceUnpaid(OpenCorporateYear year) {
        Money paid = year.booked().stream()
                .filter(CorporateFlow.TaxBalance.class::isInstance)
                .map(CorporateFlow::amount)
                .collect(Money.summing());
        return balances.opening().lastYearBalance().minus(paid);
    }

    /**
     * What a year valued while open ({@link #valued}) still owes of last year's tax on the day: its balance not yet
     * paid (a year ending in the months before the day, its balance-due day after it; negative, a refund not yet
     * received) and last year's instalments whose day is after it. The row's tax owing and instalments owing hold it
     * with the open year's own; a wind-up from the row tells them apart by this (ShareValues).
     */
    Money lastYearsTaxUnpaid(OpenCorporateYear year) {
        return lastYearsBalanceUnpaid(year)
                .plus(Money.sum(balances.taxInstalmentsDue()
                        .tailMap(year.inputs().runEnds())
                        .values()));
    }

    /**
     * Stated capital remaining: its classes' accounts, the consideration for the shares the plan issued added (its
     * corporations statute's), less what redemptions deducted and the closing
     * returned, which may return what the plan's issue added.
     */
    Money remainingStatedCapital() {
        return corporation
                .statedCapital()
                .plus(balances.capitalIssued())
                .minus(balances.statedCapitalRemoved())
                .atLeastZero();
    }

    /** Stated capital remaining, this year's booked issues and deductions included. */
    Money remainingStatedCapital(CorporateBookedFlows booked) {
        return corporation
                .statedCapital()
                .plus(balances.capitalIssued())
                .plus(booked.capitalIssued())
                .minus(balances.statedCapitalRemoved())
                .minus(booked.statedCapitalRemoved())
                .atLeastZero();
    }

    /** What its shareholder loan account is owed now. */
    Money loanOwed(AccountId loanAccountId) {
        return loanLedgers.stream()
                .filter(loan -> loan.account().getId().equals(loanAccountId))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No loan account " + loanAccountId))
                .balance();
    }

    /** What each borrower owes it now, on their debt accounts. */
    private Map<PersonId, Money> owedByEach() {
        var each = new LinkedHashMap<PersonId, Money>();
        owedBy.forEach((id, owed) -> each.merge(getRequired(borrowers, id), owed, Money::plus));
        return each;
    }

    /** What each borrower owes it at the end of a valued run, without mutating {@link #owedBy}. */
    private Map<PersonId, Money> owedByEach(CorporateBookedFlows booked) {
        var each = new LinkedHashMap<PersonId, Money>();
        owedBy.forEach(
                (id, owed) -> each.merge(getRequired(borrowers, id), owedAtYearEnd(owed, id, booked), Money::plus));
        return each;
    }

    Money owedAtYearEnd(CorporateBookedFlows booked) {
        return owedBy.entrySet().stream()
                .map(e -> owedAtYearEnd(e.getValue(), e.getKey(), booked))
                .collect(Money.summing());
    }

    /** What's owed on a debt account at the year end: lent, less repaid, and the interest accrued unpaid (s. 12(3)). */
    private static Money owedAtYearEnd(Money owed, AccountId debtAccountId, CorporateBookedFlows booked) {
        return owed.plus(booked.lentToShareholders(debtAccountId))
                .minus(booked.shareholderRepaid(debtAccountId))
                .plus(booked.interestReceivable(debtAccountId));
    }

    Money loansAtYearEnd(CorporateBookedFlows booked) {
        return loanLedgers.stream().map(loan -> owedAtYearEnd(loan, booked)).collect(Money.summing());
    }

    /** Each shareholder loan account with a positive balance owed at closing, in account order. */
    Map<AccountId, Money> loansOwedAtClosing(CorporateBookedFlows booked) {
        var owed = new LinkedHashMap<AccountId, Money>();
        for (var loan : loanLedgers) {
            Money balance = owedAtYearEnd(loan, booked);
            if (balance.isPositive()) {
                owed.put(loan.account().getId(), balance);
            }
        }
        return owed;
    }

    PersonId loanShareholder(AccountId loanAccountId) {
        return loanLedgers.stream()
                .filter(loan -> loan.account().getId().equals(loanAccountId))
                .findFirst()
                .map(loan -> ((ShareholderLoanAccount) loan.account()).getShareholderId())
                .orElseThrow(() -> new NoSuchElementException("No loan account " + loanAccountId));
    }

    private static Money owedAtYearEnd(AccountLedger loan, CorporateBookedFlows booked) {
        return loan.balance()
                .plus(booked.loanCredits(loan.account().getId()))
                .minus(booked.loanRepayments(loan.account().getId()));
    }

    private static <T> Money sum(List<T> ledgers, Function<T, Money> amount) {
        return ledgers.stream().map(amount).collect(Money.summing());
    }

    /**
     * The payroll remittances and payroll tax owing at the start, by the day each is due: paid then, as last year's
     * are.
     */
    private static SortedMap<LocalDate, Money> unpaidRemittances(Corporation c) {
        var due = new TreeMap<LocalDate, Money>();
        c.getUnpaidRemittances().forEach(r -> due.merge(r.getDueDate(), r.getAmount(), Money::plus));
        c.getPayrollTaxBefore().getAmountsOwing().forEach(o -> due.merge(o.getDueDate(), o.getAmount(), Money::plus));
        return due;
    }

    @Builder(toBuilder = true)
    record RealPropertySummary(
            Money fairMarketValue, Money windUpCostBase, Money windUpRecapture, Money carryingValue) {

        static final RealPropertySummary ZERO = RealPropertySummary.builder()
                .fairMarketValue(Money.ZERO)
                .windUpCostBase(Money.ZERO)
                .windUpRecapture(Money.ZERO)
                .carryingValue(Money.ZERO)
                .build();

        RealPropertySummary {
            requireNonNull(fairMarketValue);
            requireNonNull(windUpCostBase);
            requireNonNull(windUpRecapture);
            requireNonNull(carryingValue);
        }
    }

    /** Carrying value (cost / UCC) of corporate real property held immediately before the plan starts. */
    private static Money openingRealPropertyCarryingValue(Corporation c, LocalDate startDate, LifeEvents events) {
        if (c.getProperties().isEmpty()) {
            return Money.ZERO;
        }
        Money total = Money.ZERO;
        for (var property : c.getProperties()) {
            if (!Corporation.heldBefore(property.findAcquired().orElse(null), startDate, events)) {
                continue;
            }
            total = total.plus(carryingValueOf(property, property.getAdjustedCostBase()));
        }
        return total;
    }

    /** Carrying value (land cost + building UCC where depreciable, else cost base) for Schedule 33 (s. 181.2(3)). */
    private static Money carryingValueOf(Property property, Money costBase) {
        var building = property.findBuilding();
        if (building.isEmpty()) {
            return costBase;
        }
        return carryingValueOf(
                costBase, building.get().getCapitalCost(), building.get().getUndepreciatedCapitalCost());
    }

    private static Money carryingValueOf(Money costBase, @Nullable Money buildingCost, @Nullable Money buildingUcc) {
        if (buildingCost == null || buildingUcc == null) {
            return costBase;
        }
        Money accumDep = buildingCost.minus(buildingUcc).atLeastZero();
        return costBase.minus(accumDep).atLeastZero();
    }

    private CorporatePlan.PropertyBasis fallbackBasisOf(Property property, LocalDate acquired) {
        LocalDate start = holderFacts.planStart();
        var events = holderFacts.events();
        Money acb;
        if (Corporation.heldBefore(property.findAcquired().orElse(null), start, events)) {
            acb = property.getAdjustedCostBase();
        } else {
            Money price = propertyValue.apply(property.getId(), acquired);
            Money base = price != null ? price : property.getValue();
            Money closingCosts = property.findPurchase()
                    .map(Property.Purchase::getOtherClosingCosts)
                    .orElse(Money.ZERO);
            acb = base.plus(closingCosts);
        }
        var building = property.findBuilding();
        if (building.isPresent()) {
            return CorporatePlan.PropertyBasis.builder()
                    .adjustedCostBase(acb)
                    .buildingCapitalCost(building.get().getCapitalCost())
                    .buildingUcc(building.get().getUndepreciatedCapitalCost())
                    .build();
        }
        var share = property.findPurchase().flatMap(Property.Purchase::findBuildingShareOfCost);
        if (share.isPresent()) {
            Money buildingCost = acb.times(share.get()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            return CorporatePlan.PropertyBasis.builder()
                    .adjustedCostBase(acb)
                    .buildingCapitalCost(buildingCost)
                    .buildingUcc(buildingCost)
                    .build();
        }
        return CorporatePlan.PropertyBasis.builder().adjustedCostBase(acb).build();
    }

    /**
     * Unsold corporate real property at the end of {@code day}: FMV, wind-up cost base (excluding denied building
     * capital losses, ITA s. 39(1)(b)(i), and reflecting s. 13(21.1)(a) reallocation), net CCA recapture/terminal loss
     * (ITA ss. 13(1), 20(16)), and balance-sheet carrying value (cost / UCC).
     */
    RealPropertySummary realPropertySummaryOn(LocalDate day) {
        if (!closes.isAfter(day) || corporation.getProperties().isEmpty()) {
            return RealPropertySummary.ZERO;
        }
        var events = holderFacts.events();
        LocalDate start = holderFacts.planStart();
        Money totalFmv = Money.ZERO;
        Money totalWindUpCostBase = Money.ZERO;
        Money totalRecapture = Money.ZERO;
        Money totalCarrying = Money.ZERO;
        for (var property : corporation.getProperties()) {
            LocalDate acquired =
                    property.findAcquired().flatMap(d -> d.findDay(events)).orElse(start);
            if (acquired.isAfter(day)) {
                continue;
            }
            if (events.findSale(property.getId())
                    .filter(sold -> !sold.isAfter(day))
                    .isPresent()) {
                continue;
            }
            var tracked = propertyBasis.apply(property.getId(), day);
            var basis = tracked != null ? tracked : fallbackBasisOf(property, acquired);
            Money acb = basis.adjustedCostBase();
            Money buildingCost = basis.buildingCapitalCost();
            Money buildingUcc = basis.buildingUcc();
            totalCarrying = totalCarrying.plus(carryingValueOf(acb, buildingCost, buildingUcc));
            Money value = propertyValue.apply(property.getId(), day);
            if (value == null) {
                continue;
            }
            Money fmv = value.atLeastZero();
            totalFmv = totalFmv.plus(fmv);
            if (buildingCost != null && buildingUcc != null) {
                Money cappedBuilding = buildingCost.min(acb);
                Money landCost = acb.minus(cappedBuilding);
                var explicitShare = property.findSale().flatMap(Property.Sale::findBuildingShareOfValue);
                Money rawBuildingProceeds;
                if (explicitShare.isPresent()) {
                    rawBuildingProceeds = fmv.times(explicitShare.get()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                } else if (acb.isPositive()) {
                    rawBuildingProceeds =
                            fmv.proRata(cappedBuilding, acb).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                } else {
                    rawBuildingProceeds = fmv;
                }
                Money landProceeds = fmv.minus(rawBuildingProceeds).atLeastZero();
                Money leastOfCosts = buildingCost.min(buildingUcc);
                Money buildingProceeds = rawBuildingProceeds;
                if (rawBuildingProceeds.isLessThan(leastOfCosts) && landProceeds.isPositive()) {
                    // ITA s. 13(21.1)(a): reallocate subjacent land capital gain to offset building terminal loss.
                    buildingProceeds = rawBuildingProceeds
                            .plus(landProceeds)
                            .minus(landProceeds.min(landCost))
                            .min(rawBuildingProceeds.max(leastOfCosts));
                }
                Money cappedProceeds = buildingProceeds.min(buildingCost);
                totalWindUpCostBase = totalWindUpCostBase.plus(landCost).plus(cappedProceeds);
                totalRecapture = totalRecapture.plus(cappedProceeds.minus(buildingUcc));
            } else {
                totalWindUpCostBase = totalWindUpCostBase.plus(acb);
            }
        }
        return RealPropertySummary.builder()
                .fairMarketValue(totalFmv)
                .windUpCostBase(totalWindUpCostBase)
                .windUpRecapture(totalRecapture)
                .carryingValue(totalCarrying)
                .build();
    }

    /** Total remaining principal of corporate bank debts (static + dynamic) at the end of {@code day}. */
    private Money bankDebtsOn(LocalDate day, CorporateYearRun run) {
        if (corporation.getDebts().isEmpty()) {
            return Money.ZERO;
        }
        return staticBankDebtOn(day).plus(run.debtBook().totalBalance());
    }

    /**
     * Net bank debt repaid since the plan's start for Schedule 33 (negative when new debt has been advanced/drawn):
     * uses actual closing balances (covering mortgage advances, property-sale payoffs, and capitalized interest) when
     * the plan supplies {@link #staticDebtBalance}, falling back to booked debt flows otherwise.
     */
    Money netDebtRepaidOn(LocalDate day, CorporateYearRun run, CorporateBalances prior, CorporateBookedFlows booked) {
        if (corporation.getDebts().isEmpty()) {
            return Money.ZERO;
        }
        if (!staticDebtBalance.equals(CorporatePlan.NO_STATIC_DEBT_BALANCE)) {
            return startBankDebts.minus(bankDebtsOn(day, run));
        }
        return prior.debtRepaid().plus(booked.debtRepaid());
    }

    /** Realizable value of corporate real property held at the end of {@code day} (excluding sold/closed). */
    Money realPropertyValueOn(LocalDate day) {
        if (!closes.isAfter(day) || corporation.getProperties().isEmpty()) {
            return Money.ZERO;
        }
        var events = holderFacts.events();
        LocalDate start = holderFacts.planStart();
        Money total = Money.ZERO;
        for (var property : corporation.getProperties()) {
            LocalDate acquired =
                    property.findAcquired().flatMap(d -> d.findDay(events)).orElse(start);
            if (acquired.isAfter(day)) {
                continue;
            }
            if (events.findSale(property.getId())
                    .filter(sold -> !sold.isAfter(day))
                    .isPresent()) {
                continue;
            }
            Money value = propertyValue.apply(property.getId(), day);
            if (value != null && value.isPositive()) {
                total = total.plus(value);
            }
        }
        return total;
    }

    /** Remaining principal of static corporate bank debts on {@code day}. */
    Money staticBankDebtOn(LocalDate day) {
        return staticDebtBalance.apply(corporation.getId(), day);
    }

    /** Realizable net assets for the corporations statute's dividend solvency test / draw-cap as of {@code day}. */
    Money solvencyNetAssets(LocalDate day) {
        return balances.netAssets()
                .plus(realPropertyValueOn(day))
                .minus(staticBankDebtOn(day))
                .minus(debtBook.totalBalance());
    }

    LocalDate planStart() {
        return holderFacts.planStart();
    }

    /**
     * Last year's tax instalments owing at the start, by the day each is due: paid then, as a year's run past its end.
     */
    private static SortedMap<LocalDate, Money> unpaidInstalments(Corporation c) {
        var due = new TreeMap<LocalDate, Money>();
        c.getUnpaidInstalments().forEach(i -> due.merge(i.getDueDate(), i.getAmount(), Money::plus));
        return due;
    }

    Snapshot snapshot() {
        return new Snapshot(
                copyLedgers(cash),
                copyLedgers(investments),
                copyLedgers(loanLedgers),
                debtBook.copy(),
                new LinkedHashMap<>(owedBy),
                balances,
                safeIncomeOnHand,
                holders,
                Map.copyOf(delivered),
                copyDividendsOnShares(dividendsOnShares),
                copyDividendsOnClasses(dividendsOnClasses),
                personsDividends.snapshot(),
                reassessedTax,
                payersCarryBackTax,
                List.copyOf(reassessedByPayers),
                lastFrequency,
                lastClosedYear,
                lastClosedTax,
                lastClosedAssessed,
                lastClosedFrom,
                List.copyOf(lastClosedBooked),
                lastClosedWindUp,
                new LinkedHashMap<>(closedYears),
                lossesPassedTo == null ? null : lossesPassedTo.corporation.getId(),
                lossesPassedOn,
                openYearStart,
                List.copyOf(passedLossesWaiting),
                hstCarried,
                copyCostAdded(costAdded),
                Map.copyOf(costHeld));
    }

    void restore(Snapshot snapshot, Map<CorporationId, CorporationState> allStates) {
        cash = copyLedgers(snapshot.cash);
        investments = copyLedgers(snapshot.investments);
        loanLedgers = copyLedgers(snapshot.loanLedgers);
        debtBook.restoreFrom(snapshot.debtBook);
        owedBy.clear();
        owedBy.putAll(snapshot.owedBy);
        balances = snapshot.balances;
        safeIncomeOnHand = snapshot.safeIncomeOnHand;
        holders = snapshot.holders;
        delivered = snapshot.delivered;
        restoreDividendsOnShares(dividendsOnShares, snapshot.dividendsOnShares);
        restoreDividendsOnClasses(dividendsOnClasses, snapshot.dividendsOnClasses);
        personsDividends.restore(snapshot.personsDividends);
        reassessedTax = snapshot.reassessedTax;
        payersCarryBackTax = snapshot.payersCarryBackTax;
        reassessedByPayers.clear();
        reassessedByPayers.addAll(snapshot.reassessedByPayers);
        lastFrequency = snapshot.lastFrequency;
        lastClosedYear = snapshot.lastClosedYear;
        lastClosedTax = snapshot.lastClosedTax;
        lastClosedAssessed = snapshot.lastClosedAssessed;
        lastClosedFrom = snapshot.lastClosedFrom;
        lastClosedBooked = snapshot.lastClosedBooked;
        lastClosedWindUp = snapshot.lastClosedWindUp;
        closedYears.clear();
        closedYears.putAll(snapshot.closedYears);
        lossesPassedTo = snapshot.lossesPassedTo == null ? null : getRequired(allStates, snapshot.lossesPassedTo);
        lossesPassedOn = snapshot.lossesPassedOn;
        openYearStart = snapshot.openYearStart;
        passedLossesWaiting.clear();
        passedLossesWaiting.addAll(snapshot.passedLossesWaiting);
        hstCarried = snapshot.hstCarried;
        restoreCostAdded(costAdded, snapshot.costAdded);
        costHeld = snapshot.costHeld;
    }

    private static List<AccountLedger> copyLedgers(List<AccountLedger> ledgers) {
        var copy = new ArrayList<AccountLedger>(ledgers.size());
        for (var ledger : ledgers) {
            copy.add(ledger.copy());
        }
        return copy;
    }

    private static Map<CorporationId, List<DividendOnShares>> copyDividendsOnShares(
            Map<CorporationId, List<DividendOnShares>> source) {
        if (source.isEmpty()) {
            return Map.of();
        }
        var copy = new HashMap<CorporationId, List<DividendOnShares>>(source.size());
        source.forEach((id, list) -> copy.put(id, new ArrayList<>(list)));
        return copy;
    }

    private static void restoreDividendsOnShares(
            Map<CorporationId, List<DividendOnShares>> target, Map<CorporationId, List<DividendOnShares>> snapshot) {
        target.clear();
        snapshot.forEach((id, list) -> target.put(id, new ArrayList<>(list)));
    }

    private static Map<CorporationId, Map<ShareClassId, List<DividendOnShares>>> copyDividendsOnClasses(
            Map<CorporationId, Map<ShareClassId, List<DividendOnShares>>> source) {
        if (source.isEmpty()) {
            return Map.of();
        }
        var copy = new HashMap<CorporationId, Map<ShareClassId, List<DividendOnShares>>>(source.size());
        source.forEach((id, byClass) -> {
            var inner = new HashMap<ShareClassId, List<DividendOnShares>>(byClass.size());
            byClass.forEach((shareClass, list) -> inner.put(shareClass, new ArrayList<>(list)));
            copy.put(id, inner);
        });
        return copy;
    }

    private static void restoreDividendsOnClasses(
            Map<CorporationId, Map<ShareClassId, List<DividendOnShares>>> target,
            Map<CorporationId, Map<ShareClassId, List<DividendOnShares>>> snapshot) {
        target.clear();
        snapshot.forEach((id, byClass) -> {
            var inner = new HashMap<ShareClassId, List<DividendOnShares>>(byClass.size());
            byClass.forEach((shareClass, list) -> inner.put(shareClass, new ArrayList<>(list)));
            target.put(id, inner);
        });
    }

    private static NavigableMap<LocalDate, Map<PropertyTrades.Held, Money>> copyCostAdded(
            Map<LocalDate, Map<PropertyTrades.Held, Money>> source) {
        var copy = new TreeMap<LocalDate, Map<PropertyTrades.Held, Money>>();
        source.forEach((day, byHeld) -> copy.put(day, new HashMap<>(byHeld)));
        return copy;
    }

    private static void restoreCostAdded(
            Map<LocalDate, Map<PropertyTrades.Held, Money>> target,
            Map<LocalDate, Map<PropertyTrades.Held, Money>> snapshot) {
        target.clear();
        snapshot.forEach((day, byHeld) -> target.put(day, new HashMap<>(byHeld)));
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final List<AccountLedger> cash;
        private final List<AccountLedger> investments;
        private final List<AccountLedger> loanLedgers;
        private final CorporateDebtBook debtBook;
        private final Map<AccountId, Money> owedBy;
        private final CorporateBalances balances;
        private final @Nullable Money safeIncomeOnHand;
        private final CorporateHolders holders;
        private final Map<Delivery, Money> delivered;
        private final Map<CorporationId, List<DividendOnShares>> dividendsOnShares;
        private final Map<CorporationId, Map<ShareClassId, List<DividendOnShares>>> dividendsOnClasses;
        private final PersonsDividendsOnShares.Snapshot personsDividends;
        private final Money reassessedTax;
        private final Money payersCarryBackTax;
        private final List<CorporateYear.Reassessment> reassessedByPayers;
        private final @Nullable InstalmentFrequency lastFrequency;
        private final @Nullable TaxYear lastClosedYear;
        private final @Nullable CorporateTax lastClosedTax;
        private final @Nullable CorporateTax lastClosedAssessed;
        private final @Nullable CorporateBalances lastClosedFrom;
        private final List<CorporateFlow> lastClosedBooked;
        private final @Nullable WindUpPaidOut lastClosedWindUp;
        private final Map<TaxYear, ClosedYear> closedYears;
        private final @Nullable CorporationId lossesPassedTo;
        private final @Nullable LocalDate lossesPassedOn;
        private final LocalDate openYearStart;
        private final List<PassedLossesMove> passedLossesWaiting;
        private final HstMethod.@Nullable Carry hstCarried;
        private final NavigableMap<LocalDate, Map<PropertyTrades.Held, Money>> costAdded;
        private final Map<PropertyTrades.Held, Money> costHeld;
    }
}
