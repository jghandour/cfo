package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.debt.RevolvingFacility;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.property.Property;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Live state for dynamic household credit facilities (LOC, PLOC, HELOC) inside the year-by-year household simulation:
 * borrowing via {@link DebtSource}, monthly interest accrual/capitalization, floating PLOC/HELOC LTV caps, pledged
 * account withdrawal guards, PLOC margin calls, and property-sale / death settlement.
 */
final class HouseholdDebtBook {

    private final Map<DebtId, Entry> entries = new LinkedHashMap<>();
    private final Map<AccountId, List<Entry>> byPledgedAccount = new LinkedHashMap<>();
    private final Map<PropertyId, Property> propertiesById = new LinkedHashMap<>();
    private final Map<Year, Map<PropertyId, Money>> propertyValues;
    private final Map<Year, Map<PropertyId, Money>> staticPropertyEncumbrances;
    private final Map<PropertyId, Money> staticPropertyPayoffsAtSale;
    private final Timeline timeline;
    private final LifeEvents events;
    private final AccountId cashFlowAccountId;

    HouseholdDebtBook(
            List<Debt> dynamicDebts,
            Set<DebtId> drawnIds,
            @Nullable Rate primeRate,
            List<Property> properties,
            Map<Year, Map<PropertyId, Money>> propertyValues,
            Map<Year, Map<PropertyId, Money>> staticPropertyEncumbrances,
            Map<PropertyId, Money> staticPropertyPayoffsAtSale,
            AccountId cashFlowAccountId,
            Timeline timeline,
            LifeEvents events) {
        this.propertyValues = propertyValues;
        this.staticPropertyEncumbrances = staticPropertyEncumbrances;
        this.staticPropertyPayoffsAtSale = staticPropertyPayoffsAtSale;
        this.cashFlowAccountId = cashFlowAccountId;
        this.timeline = timeline;
        this.events = events;
        for (var p : properties) {
            propertiesById.put(p.getId(), p);
        }
        LocalDate planStart = timeline.startDate();
        LocalDate planLastDay = Years.lastDay(timeline.getLastYear());
        for (var debt : dynamicDebts) {
            LocalDate scheduleStart =
                    debt.findAdvanced().flatMap(d -> d.findDay(events)).orElse(planStart);
            @Nullable
            LocalDate salePayoffDate = debt.findSecuredByPropertyId()
                    .flatMap(events::findSale)
                    .filter(d -> !d.isAfter(planLastDay))
                    .orElse(null);
            var facility = new RevolvingFacility(debt, primeRate, scheduleStart, planStart);
            var entry = new Entry(debt, facility, drawnIds.contains(debt.getId()), salePayoffDate);
            entries.put(debt.getId(), entry);
            debt.findSecuredByAccountId()
                    .ifPresent(id -> byPledgedAccount
                            .computeIfAbsent(id, _ -> new ArrayList<>())
                            .add(entry));
        }
    }

    boolean isEmpty() {
        return entries.isEmpty();
    }

    void startYear(Year year) {
        LocalDate planStart = timeline.startDate();
        for (var entry : entries.values()) {
            entry.facility.startYear(year, planStart);
        }
    }

    List<HouseholdFlow.Scheduled> scheduledEvents(Year year) {
        if (entries.isEmpty()) {
            return List.of();
        }
        LocalDate planStart = timeline.startDate();
        LocalDate yearEnd = Years.lastDay(year);
        var flows = new ArrayList<HouseholdFlow.Scheduled>();
        for (var entry : entries.values()) {
            if (entry.facility.isClosed()) {
                continue;
            }
            LocalDate lastDay = entry.salePayoffDate != null && entry.salePayoffDate.isBefore(yearEnd)
                    ? entry.salePayoffDate
                    : yearEnd;
            for (var date : entry.facility.paymentDates(year, planStart, lastDay)) {
                flows.add(HouseholdFlow.DynamicDebtEvent.builder()
                        .date(date)
                        .debtId(entry.debt.getId())
                        .salePayoff(false)
                        .build());
            }
            if (entry.salePayoffDate != null && Year.from(entry.salePayoffDate).equals(year)) {
                flows.add(HouseholdFlow.DynamicDebtEvent.builder()
                        .date(entry.salePayoffDate)
                        .debtId(entry.debt.getId())
                        .salePayoff(true)
                        .build());
            }
        }
        return flows;
    }

    List<DebtSource> drawdownSources(Function<AccountId, HouseholdLedger> ledgerLookup, AccountMoves moves) {
        if (entries.isEmpty()) {
            return List.of();
        }
        var sources = new ArrayList<DebtSource>();
        for (var entry : entries.values()) {
            if (!entry.drawn) {
                continue;
            }
            sources.add(new DebtSource(
                    entry.debt,
                    entry.facility,
                    date -> collateralValue(entry.debt, date, ledgerLookup),
                    date -> otherPropertyDebt(entry.debt, date),
                    moves));
        }
        return sources;
    }

    /** Non-null cap whenever {@code accountId} is pledged to a dynamic PLOC. */
    @Nullable
    Money pledgedDrawableCap(AccountId accountId, Money accountBalance) {
        var pledged = byPledgedAccount.get(accountId);
        if (pledged == null || pledged.isEmpty()) {
            return null;
        }
        Money cap = accountBalance.atLeastZero();
        for (var entry : pledged) {
            cap = cap.min(entry.facility.pledgedAccountDrawableCap(accountBalance));
        }
        return cap;
    }

    void handleEvent(HouseholdFlow.DynamicDebtEvent event, HouseholdBooks books) {
        var entry = getRequired(entries, event.debtId());
        if (entry.facility.isClosed()) {
            return;
        }
        LocalDate date = event.date();
        if (event.salePayoff()) {
            Money due = entry.facility.balance();
            if (due.isPositive()) {
                AccountId fromId = entry.debt.findFromAccountId().orElse(cashFlowAccountId);
                Money paid = books.funding.payExcluding(
                        due, books.ledger(fromId), entry.debt.getId(), date, FlowOrigin.SCHEDULED);
                Money applied = entry.facility.payoff(paid);
                if (applied.isPositive()) {
                    ActiveHolders holders = activeHolders(entry.debt, date);
                    books.booked.book(HouseholdFlow.DebtPayment.builder()
                            .date(date)
                            .amount(applied)
                            .interestPaid(Money.ZERO)
                            .principalPaid(applied)
                            .fromAccountId(fromId)
                            .debtId(entry.debt.getId())
                            .ownerId(holders.ownerId())
                            .coOwnerId(holders.coOwnerId())
                            .interestDeductible(false)
                            .build());
                }
            }
            entry.facility.close();
            return;
        }

        // Check PLOC margin call before period accrual.
        checkMarginCall(entry, date, books);

        // Accrue period interest (capitalizing when configured) and pay cash portion.
        @Nullable Money collateral = collateralValue(entry.debt, date, books::ledger);
        Money otherDebt = otherPropertyDebt(entry.debt, date);
        var due = entry.facility.accruePeriod(date, collateral, otherDebt);
        if (due.total().isPositive()) {
            AccountId fromId = entry.debt.findFromAccountId().orElse(cashFlowAccountId);
            Money funded = books.funding.payExcluding(
                    due.total(), books.ledger(fromId), entry.debt.getId(), date, FlowOrigin.SCHEDULED);
            var applied = entry.facility.recordPayment(funded, due);
            if (applied.totalPaid().isPositive()) {
                ActiveHolders holders = activeHolders(entry.debt, date);
                books.booked.book(HouseholdFlow.DebtPayment.builder()
                        .date(date)
                        .amount(applied.totalPaid())
                        .interestPaid(applied.interestPaid())
                        .principalPaid(applied.principalPaid())
                        .fromAccountId(fromId)
                        .debtId(entry.debt.getId())
                        .ownerId(holders.ownerId())
                        .coOwnerId(holders.coOwnerId())
                        .interestDeductible(entry.debt.isInterestDeductible())
                        .build());
            }
        }

        // Check annual prepayment anniversary.
        Money prepay = entry.facility.annualPrepaymentDue(date, Years.lastDay(timeline.getLastYear()));
        if (prepay.isPositive()) {
            AccountId fromId = entry.debt.findFromAccountId().orElse(cashFlowAccountId);
            Money funded = books.funding.payExcluding(
                    prepay, books.ledger(fromId), entry.debt.getId(), date, FlowOrigin.SCHEDULED);
            entry.facility.recordPrincipalPayment(funded);
            if (funded.isPositive()) {
                ActiveHolders holders = activeHolders(entry.debt, date);
                books.booked.book(HouseholdFlow.DebtPayment.builder()
                        .date(date)
                        .amount(funded)
                        .interestPaid(Money.ZERO)
                        .principalPaid(funded)
                        .fromAccountId(fromId)
                        .debtId(entry.debt.getId())
                        .ownerId(holders.ownerId())
                        .coOwnerId(holders.coOwnerId())
                        .interestDeductible(false)
                        .build());
            }
        }

        // Re-check margin call if capitalized interest pushed LTV over maintenance.
        checkMarginCall(entry, date, books);
    }

    /**
     * Checks all PLOCs for year-end margin calls, settles any death-year debt payoffs, and closes the year's
     * {@link DebtYear} rows.
     */
    void yearEnd(Year year, LocalDate december31, HouseholdBooks books) {
        if (entries.isEmpty()) {
            return;
        }
        Year lastYear = timeline.getLastYear();
        var debtYears = new LinkedHashMap<DebtId, DebtYear>();
        var encumbrances = new LinkedHashMap<PropertyId, Money>();
        var estatePayoffs = new LinkedHashMap<PersonId, Money>();
        for (var entry : entries.values()) {
            checkMarginCall(entry, december31, books);
            Money balanceBeforeDeath = entry.facility.balance();
            if (balanceBeforeDeath.isPositive()) {
                entry.debt
                        .findSecuredByPropertyId()
                        .ifPresent(p -> encumbrances.merge(p, balanceBeforeDeath, Money::plus));
            }
            if (!year.equals(lastYear) && balanceBeforeDeath.isPositive() && !entry.facility.isClosed()) {
                settleDeathYear(entry, year, december31, books, estatePayoffs);
            }
            @Nullable Money collateral = collateralValue(entry.debt, december31, books::ledger);
            Money otherDebt = otherPropertyDebt(entry.debt, december31);
            debtYears.put(entry.debt.getId(), entry.facility.closeYear(december31, collateral, otherDebt));
        }
        books.report.dynamicDebts(debtYears, encumbrances, estatePayoffs);
    }

    private void checkMarginCall(Entry entry, LocalDate date, HouseholdBooks books) {
        if (entry.debt.getType() != Debt.Type.PORTFOLIO_LINE_OF_CREDIT) {
            return;
        }
        var accountId = entry.debt.findSecuredByAccountId().orElse(null);
        if (accountId == null) {
            return;
        }
        var pledgedLedger = books.ledger(accountId);
        Money cashNeeded = entry.facility.marginCallCashNeeded(pledgedLedger.balance());
        if (!cashNeeded.isPositive()) {
            return;
        }
        // Step 1: Cure from non-pledged cash accounts first (cash-flow account, then other cash accounts).
        Money totalPaid = Money.ZERO;
        Money remainingCashNeed = cashNeeded;
        var cashLedgers = new ArrayList<HouseholdLedger>();
        cashLedgers.add(books.ledger(cashFlowAccountId));
        for (var ledger : books.ledgers()) {
            if (ledger.account() instanceof CashAccount cash
                    && !cash.getId().equals(cashFlowAccountId)
                    && !cash.getId().equals(accountId)
                    && !(cash.findCoOwnerId().isEmpty() && books.isDependant(cash.getOwnerId()))) {
                cashLedgers.add(ledger);
            }
        }
        ActiveHolders holders = activeHolders(entry.debt, date);
        for (var cashLedger : cashLedgers) {
            if (!remainingCashNeed.isPositive()) {
                break;
            }
            Money floor = cashLedger
                    .account()
                    .minimumBalance()
                    .times(books.context.inflationFactor())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money avail = cashLedger.balance().minus(floor).atLeastZero();
            Money take = avail.min(remainingCashNeed);
            if (take.isPositive()) {
                books.moves()
                        .withdraw(
                                cashLedger,
                                take,
                                Money.ZERO,
                                date,
                                HouseholdFlow.Reason.MARGIN_CALL,
                                FlowOrigin.STRATEGY);
                entry.facility.recordMarginCallPayment(take);
                books.booked.book(HouseholdFlow.DebtPayment.builder()
                        .date(date)
                        .amount(take)
                        .interestPaid(Money.ZERO)
                        .principalPaid(take)
                        .fromAccountId(cashLedger.account().getId())
                        .debtId(entry.debt.getId())
                        .ownerId(holders.ownerId())
                        .coOwnerId(holders.coOwnerId())
                        .interestDeductible(false)
                        .build());
                totalPaid = totalPaid.plus(take);
                remainingCashNeed = remainingCashNeed.minus(take);
            }
        }
        // Step 2: If still above maintenance LTV, force-liquidate the pledged account.
        Money saleNeeded = entry.facility.marginCallSaleNeeded(pledgedLedger.balance());
        if (saleNeeded.isPositive()) {
            books.moves()
                    .withdraw(
                            pledgedLedger,
                            saleNeeded,
                            Money.ZERO,
                            date,
                            HouseholdFlow.Reason.MARGIN_CALL,
                            FlowOrigin.STRATEGY);
            entry.facility.recordMarginCallPayment(saleNeeded);
            books.booked.book(HouseholdFlow.DebtPayment.builder()
                    .date(date)
                    .amount(saleNeeded)
                    .interestPaid(Money.ZERO)
                    .principalPaid(saleNeeded)
                    .fromAccountId(pledgedLedger.account().getId())
                    .debtId(entry.debt.getId())
                    .ownerId(holders.ownerId())
                    .coOwnerId(holders.coOwnerId())
                    .interestDeductible(false)
                    .build());
            totalPaid = totalPaid.plus(saleNeeded);
        }
        if (totalPaid.isPositive()) {
            books.warnings.marginCall(entry.debt, totalPaid);
        }
    }

    private void settleDeathYear(
            Entry entry, Year year, LocalDate date, HouseholdBooks books, Map<PersonId, Money> estatePayoffs) {
        Debt debt = entry.debt;
        Money balance = entry.facility.balance();
        @Nullable
        Property securedProperty =
                debt.findSecuredByPropertyId().map(propertiesById::get).orElse(null);
        if (securedProperty != null) {
            // If secured property passes to an estate leaving the household, settle out of estate.
            PersonId propOwner = securedProperty.getOwnerId();
            @Nullable PersonId propCoOwner = securedProperty.getCoOwnerId();
            boolean ownerDies = events.diesIn(propOwner, year);
            boolean coOwnerDies = propCoOwner != null && events.diesIn(propCoOwner, year);
            boolean ownerAliveAfter = events.isAlive(propOwner, year.plusYears(1));
            boolean coOwnerAliveAfter = propCoOwner != null && events.isAlive(propCoOwner, year.plusYears(1));
            if ((ownerDies || coOwnerDies) && !ownerAliveAfter && !coOwnerAliveAfter) {
                var dying = new ArrayList<PersonId>(2);
                if (ownerDies) {
                    dying.add(propOwner);
                }
                if (coOwnerDies && propCoOwner != null) {
                    dying.add(propCoOwner);
                }
                boolean hasSpouseByWill = dying.size() == 1
                        && events.findSpouseByWill(dying.getFirst(), year)
                                .filter(s -> events.isAlive(s, year.plusYears(1)))
                                .isPresent();
                if (!hasSpouseByWill) {
                    entry.facility.close();
                    settleHolders(entry, dying, balance, date, books, estatePayoffs);
                }
            }
            return;
        }
        PersonId owner = debt.getOwnerId();
        @Nullable PersonId coOwner = debt.findCoOwnerId().orElse(null);
        if (coOwner == null) {
            if (events.diesIn(owner, year)) {
                entry.facility.close();
                settleHolders(entry, List.of(owner), balance, date, books, estatePayoffs);
            }
            return;
        }
        boolean ownerDies = events.diesIn(owner, year);
        boolean coOwnerDies = events.diesIn(coOwner, year);
        if (ownerDies && coOwnerDies) {
            entry.facility.close();
            settleHolders(entry, List.of(owner, coOwner), balance, date, books, estatePayoffs);
        } else if (ownerDies || coOwnerDies) {
            PersonId deceased = ownerDies ? owner : coOwner;
            PersonId other = ownerDies ? coOwner : owner;
            if (!events.isAlive(other, year)) {
                entry.facility.close();
                settleHolders(entry, List.of(deceased), balance, date, books, estatePayoffs);
            } else if (events.estateLeavesHousehold(deceased)) {
                Money half = balance.dividedBy(2).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                estatePayoffs.merge(deceased, half, Money::plus);
                entry.facility.settleOffEstate(half);
            }
        }
    }

    private void settleHolders(
            Entry entry,
            List<PersonId> deceasedHolders,
            Money balance,
            LocalDate date,
            HouseholdBooks books,
            Map<PersonId, Money> estatePayoffs) {
        Money remaining = balance;
        AccountId fromId = entry.debt.findFromAccountId().orElse(cashFlowAccountId);
        for (int i = 0; i < deceasedHolders.size(); i++) {
            PersonId holder = deceasedHolders.get(i);
            Money share = i == deceasedHolders.size() - 1
                    ? remaining
                    : balance.dividedBy(deceasedHolders.size()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            remaining = remaining.minus(share);
            if (!share.isPositive()) {
                continue;
            }
            if (events.estateLeavesHousehold(holder)) {
                estatePayoffs.merge(holder, share, Money::plus);
                entry.facility.settleOffEstate(share);
            } else {
                Money paid = books.funding.payExcluding(
                        share, books.ledger(fromId), entry.debt.getId(), date, FlowOrigin.SCHEDULED);
                Money applied = entry.facility.payoff(paid);
                if (applied.isPositive()) {
                    books.booked.book(HouseholdFlow.DebtPayment.builder()
                            .date(date)
                            .amount(applied)
                            .interestPaid(Money.ZERO)
                            .principalPaid(applied)
                            .fromAccountId(fromId)
                            .debtId(entry.debt.getId())
                            .ownerId(holder)
                            .coOwnerId(null)
                            .interestDeductible(false)
                            .build());
                }
            }
        }
    }

    /**
     * Resolves the legal obligor(s) on {@code date} (ITA s. 20(1)(c)(i)): while all original debt holder(s) are alive,
     * the debt's own owner and co-owner; once a holder dies, a secured debt passes with its property to the property's
     * living holder(s), and a co-owned unsecured debt continues with its surviving co-owner.
     */
    private ActiveHolders activeHolders(Debt debt, LocalDate date) {
        PersonId owner = debt.getOwnerId();
        @Nullable PersonId coOwner = debt.findCoOwnerId().orElse(null);
        boolean ownerAlive = !events.getDeath(owner).isBefore(date);
        boolean coOwnerAlive = coOwner == null || !events.getDeath(coOwner).isBefore(date);
        if (ownerAlive && coOwnerAlive) {
            return ActiveHolders.builder().ownerId(owner).coOwnerId(coOwner).build();
        }
        @Nullable
        Property securedProperty =
                debt.findSecuredByPropertyId().map(propertiesById::get).orElse(null);
        if (securedProperty != null) {
            var propOwners = new ArrayList<PersonId>(2);
            propOwners.add(securedProperty.getOwnerId());
            if (securedProperty.getCoOwnerId() != null) {
                propOwners.add(securedProperty.getCoOwnerId());
            }
            var aliveProp = propOwners.stream()
                    .filter(p -> !events.getDeath(p).isBefore(date))
                    .toList();
            var holders = !aliveProp.isEmpty()
                    ? aliveProp
                    : timeline.people().stream()
                            .map(Taxpayer::getId)
                            .filter(p -> !events.getDeath(p).isBefore(date)
                                    && propOwners.stream().noneMatch(o -> events.revokesGiftsTo(o, p)))
                            .toList();
            if (!holders.isEmpty()) {
                return ActiveHolders.builder()
                        .ownerId(holders.getFirst())
                        .coOwnerId(holders.size() > 1 ? holders.get(1) : null)
                        .build();
            }
        }
        if (coOwner != null) {
            if (ownerAlive) {
                return ActiveHolders.builder().ownerId(owner).coOwnerId(null).build();
            }
            if (coOwnerAlive) {
                return ActiveHolders.builder().ownerId(coOwner).coOwnerId(null).build();
            }
        }
        return ActiveHolders.builder().ownerId(owner).coOwnerId(coOwner).build();
    }

    @Builder
    private record ActiveHolders(PersonId ownerId, @Nullable PersonId coOwnerId) {}

    private @Nullable Money collateralValue(
            Debt debt, LocalDate date, Function<AccountId, HouseholdLedger> ledgerLookup) {
        if (debt.getType() == Debt.Type.PORTFOLIO_LINE_OF_CREDIT) {
            return debt.findSecuredByAccountId()
                    .map(id -> ledgerLookup.apply(id).balance())
                    .orElse(null);
        }
        if (debt.getType() == Debt.Type.HELOC) {
            return debt.findSecuredByPropertyId()
                    .map(propId -> propertyValues
                            .getOrDefault(Year.from(date), Map.of())
                            .get(propId))
                    .orElse(null);
        }
        return null;
    }

    private Money otherPropertyDebt(Debt debt, LocalDate date) {
        if (debt.getType() != Debt.Type.HELOC) {
            return Money.ZERO;
        }
        var propId = debt.findSecuredByPropertyId().orElse(null);
        if (propId == null) {
            return Money.ZERO;
        }
        var saleDate = events.findSale(propId).orElse(null);
        Money staticOther;
        if (saleDate != null && Year.from(date).equals(Year.from(saleDate))) {
            staticOther =
                    date.isBefore(saleDate) ? staticPropertyPayoffsAtSale.getOrDefault(propId, Money.ZERO) : Money.ZERO;
        } else {
            staticOther = staticPropertyEncumbrances
                    .getOrDefault(Year.from(date), Map.of())
                    .getOrDefault(propId, Money.ZERO);
        }
        Money dynamicOther = Money.ZERO;
        for (var other : entries.values()) {
            if (!other.debt.getId().equals(debt.getId())
                    && other.debt
                            .findSecuredByPropertyId()
                            .filter(propId::equals)
                            .isPresent()) {
                dynamicOther = dynamicOther.plus(other.facility.balance());
            }
        }
        return staticOther.plus(dynamicOther);
    }

    @RequiredArgsConstructor
    private static final class Entry {
        final Debt debt;
        final RevolvingFacility facility;
        final boolean drawn;
        final @Nullable LocalDate salePayoffDate;
    }

    Snapshot snapshot() {
        if (entries.isEmpty()) {
            return Snapshot.EMPTY;
        }
        var facilities = new LinkedHashMap<DebtId, RevolvingFacility>(entries.size());
        entries.forEach((id, entry) -> facilities.put(id, entry.facility.copy()));
        return new Snapshot(facilities);
    }

    void restore(Snapshot snapshot) {
        if (entries.isEmpty()) {
            return;
        }
        entries.forEach((id, entry) -> entry.facility.restoreFrom(getRequired(snapshot.facilities, id)));
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private static final Snapshot EMPTY = new Snapshot(Map.of());

        private final Map<DebtId, RevolvingFacility> facilities;
    }
}
