package com.jagsits.financial.planning.household.projector;

import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableSet;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.AccountLedger;
import com.jagsits.financial.planning.account.AccountStage;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.investment.PropertyTrades;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

final class HouseholdLedger extends AccountLedger {

    /** When it may not be drawn on, in date order: while a spousal withdrawal would be attributed, if it's held. */
    private final List<DatePeriod> held = new ArrayList<>();
    /** contributor → when the owner's spousal plans from them are held, for a plan that becomes one of them. */
    private final Map<PersonId, List<DatePeriod>> heldFor;
    /**
     * Its own contributor's always, and each one whose spousal plan moved money into it (s. 146(1) "spousal or
     * common-law partner plan" (a)(ii), (b)), from the day after the transfer (a day's withdrawals come before its
     * transfers).
     */
    private final Map<PersonId, LocalDate> spousalFrom = new LinkedHashMap<>();

    private final Map<Year, Money> contributionsByYear = new HashMap<>();
    private final Map<Year, Money> attributedByYear = new HashMap<>();
    /**
     * Last year's growth with its investment income (a LIF may pay out at least that much).
     */
    private Money lastGrowth = Money.ZERO;

    private @Nullable BookedFlows booked;

    private AccountStage stage = AccountStage.ENTERED;
    /**
     * RRIF or LIF minimum, LIF maximum: null when the account has none this year (a minimum of zero is one).
     */
    private @Nullable Money minimum;

    private @Nullable Money maximum;
    /**
     * A LIF's maximum as a share of what it holds when each payment is made (PBSR s. 20.1(1)(d.1)): null when it has
     * none this year.
     */
    private @Nullable Rate maximumShare;

    private TablesUsed limitTables = TablesUsed.NONE;
    private Map<PersonId, Money> attributed = Map.of();
    /** None for a registered one, whose money out is its holder's. */
    private final @Nullable Funders funders;

    private @Nullable OwnerCosts ownerCosts;

    private HouseholdLedger(Account account, List<DatePeriod> held, Map<PersonId, List<DatePeriod>> heldFor) {
        super(account);
        this.held.addAll(held);
        this.heldFor = heldFor;
        account.findAttributedTo().ifPresent(contributor -> spousalFrom.put(contributor, LocalDate.MIN));
        this.funders = account.taxesIncome() ? new Funders(account.holderShares(), balance()) : null;
        this.ownerCosts = account.findCoOwnerId().isPresent() && account.taxesGains()
                ? findPortfolio()
                        .map(p -> new OwnerCosts(account.holderShares(), p))
                        .orElse(null)
                : null;
    }

    /**
     * @param heldFor contributor → when the owner's spousal plans from them are held, if they are
     */
    static HouseholdLedger of(
            Account account,
            List<DatePeriod> held,
            Map<PersonId, List<DatePeriod>> heldFor,
            Map<Year, Money> priorContributions) {
        var ledger = new HouseholdLedger(account, held, heldFor);
        ledger.contributionsByYear.putAll(priorContributions);
        ledger.startYear();
        return ledger;
    }

    @Override
    public void startYear() {
        startYear(List.of(LocalDate.MAX));
    }

    private void startYear(List<LocalDate> ends) {
        super.startYear();
        minimum = null;
        maximum = null;
        maximumShare = null;
        limitTables = TablesUsed.NONE;
        attributed = Map.of();
        if (funders != null) {
            funders.startYear(ends);
        }
    }

    /** @param ends where the year is cut for attribution ({@link Funders#startYear}) */
    void startYear(BookedFlows booked, AccountStage stage, List<LocalDate> ends) {
        startYear(ends);
        this.booked = booked;
        this.stage = stage;
    }

    AccountStage stage() {
        return stage;
    }

    TaxCharacter withdrawalCharacter() {
        return account().withdrawalCharacter(stage);
    }

    private BookedFlows booked() {
        if (booked == null) {
            throw new IllegalStateException("No year open on " + account().getId());
        }
        return booked;
    }

    /**
     * Closes the year: its growth is remembered for next year (none in the year it converts: the fund it becomes
     * earned nothing in its first fiscal year, entered into on its last day), and a spousal RRSP's contributions for
     * attribution.
     */
    void endYear(Year year) {
        lastGrowth = stage == AccountStage.CONVERTING ? Money.ZERO : growth().plus(received());
        if (account().findAttributedTo().isPresent() && !contributions().isZero()) {
            contributionsByYear.merge(year, contributions(), Money::plus);
        }
    }

    PersonId ownerId() {
        return account().getOwnerId();
    }

    boolean isTaxableTo(PersonId person) {
        return account().findTaxableOwner().filter(person::equals).isPresent();
    }

    void passTo(PersonId heir) {
        replaceAccount(account().withSoleOwner(heir));
        ownerCosts = null;
        if (funders != null) {
            funders.passedTo(heir, balance());
        }
    }

    Optional<OwnerCosts> findOwnerCosts() {
        if (ownerCosts != null) {
            ownerCosts.reconcile(portfolio());
        }
        return Optional.ofNullable(ownerCosts);
    }

    /**
     * Applies an ITA s. 53(1)(f) cost-base addition to {@code held}, keeping a joint account's {@link OwnerCosts}
     * synchronized with the acquiring co-owner rather than splitting across co-owners in {@link OwnerCosts#reconcile}.
     */
    void addToCostBase(PropertyTrades.Held held, @Nullable PersonId owner, Money amount) {
        if (!account().taxesGains() || amount.isZero()) {
            return;
        }
        var costs = findOwnerCosts();
        var added = portfolio().addToCostBase(held, amount);
        if (costs.isPresent() && owner != null && account().holderShares().containsKey(owner)) {
            for (int i = 0; i < added.length; i++) {
                if (!added[i].isZero()) {
                    costs.get().add(owner, i, added[i]);
                }
            }
        }
    }

    Map<PersonId, Money> costBaseByOwner() {
        var owners = findOwnerCosts();
        var byOwner = new HashMap<PersonId, Money>();
        account()
                .holderShares()
                .forEach((owner, share) -> byOwner.put(
                        owner,
                        owners.map(o -> o.costOf(owner))
                                .orElseGet(
                                        () -> costBase().times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))));
        return byOwner;
    }

    Optional<Funders> findFunders() {
        return Optional.ofNullable(funders);
    }

    Funders getFunders() {
        return findFunders()
                .orElseThrow(() ->
                        new IllegalStateException("No funders for " + account().getId()));
    }

    Map<HouseholdFlow.Funder, Ratio> fundedBy() {
        return funders != null ? funders.composition() : Funders.by(ownerId());
    }

    /** Each owner's part, who funded it by share. */
    Map<PersonId, Map<HouseholdFlow.Funder, Ratio>> fundedByOwner() {
        return funders != null ? funders.compositionByOwner() : Map.of(ownerId(), Funders.by(ownerId()));
    }

    Money costBase() {
        return findPortfolio().map(Portfolio::costBase).orElseGet(this::balance);
    }

    boolean isHeld(LocalDate date) {
        for (int i = 0; i < held.size(); i++) {
            var p = held.get(i);
            if (!date.isBefore(p.getFrom()) && date.isBefore(p.getTo())) {
                return true;
            }
        }
        return false;
    }

    /** The times it's held that reach into the year, in date order, each from no earlier than the year's start. */
    List<DatePeriod> heldIn(Year year) {
        LocalDate start = year.atDay(1);
        LocalDate next = year.plusYears(1).atDay(1);
        return held.stream()
                .filter(p -> p.getFrom().isBefore(next) && p.getTo().isAfter(start))
                .map(p -> p.getFrom().isBefore(start) ? p.withFrom(start) : p)
                .toList();
    }

    Money lastGrowth() {
        return lastGrowth;
    }

    Money taxFreeOut() {
        return booked().taxFreeOut(account().getId());
    }

    Money contributions() {
        return deposited().minus(booked().taxFreeIn(account().getId()));
    }

    Money deposited() {
        return booked().deposited(account().getId());
    }

    Money received() {
        return booked().earnings().received(account().getId());
    }

    Money withdrawn() {
        return booked().withdrawn(account().getId());
    }

    Money movedOut() {
        return withdrawn()
                .plus(taxFreeOut())
                .plus(booked().toEstate(account().getId()))
                .plus(booked().toTrust(account().getId()));
    }

    Money growth() {
        return balance().minus(opening()).minus(deposited()).minus(received()).plus(movedOut());
    }

    Money out(HouseholdFlow.Reason reason) {
        return booked().out(account().getId(), reason);
    }

    Optional<Money> findMinimum() {
        return Optional.ofNullable(minimum);
    }

    void setMinimum(Money minimum) {
        this.minimum = minimum;
    }

    Optional<Money> findMaximum() {
        return Optional.ofNullable(maximum);
    }

    void setMaximum(Money maximum) {
        this.maximum = maximum;
    }

    void setMaximumShare(Rate share) {
        this.maximumShare = share;
    }

    void limitedBy(TablesUsed tables) {
        limitTables = limitTables.plus(tables);
    }

    TablesUsed limitTables() {
        return limitTables;
    }

    /** Exempt from withholding; none for RRSPs. */
    Money minimumLeft() {
        return findMinimum().map(m -> m.minus(withdrawn()).atLeastZero()).orElse(Money.ZERO);
    }

    /**
     * The rest of a LIF's yearly maximum, or its share of the balance where the maximum is one; the balance for other
     * accounts.
     */
    Money maximumLeft() {
        Money balance = balance().atLeastZero();
        return findMaximum()
                .map(m -> m.minus(withdrawn()).atLeastZero())
                .orElseGet(() -> maximumShare == null
                        ? balance
                        : balance.times(maximumShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    Map<Year, Money> contributionsByYear() {
        return contributionsByYear;
    }

    Map<Year, Money> attributedByYear() {
        return attributedByYear;
    }

    Map<PersonId, Money> attributed() {
        return attributed;
    }

    void setAttributed(Map<PersonId, Money> byContributor) {
        attributed = unmodifiableMap(new LinkedHashMap<>(byContributor));
    }

    Set<PersonId> spousalTo() {
        return unmodifiableSet(spousalFrom.keySet());
    }

    boolean isSpousalTo(PersonId contributor, LocalDate date) {
        var from = spousalFrom.get(contributor);
        return from != null && date.isAfter(from);
    }

    /**
     * It becomes a spousal plan of each spouse that one is (s. 146(1) "spousal or common-law partner plan" (a)(ii),
     * (b)), and is held as their spousal plans are.
     */
    void receivedFrom(HouseholdLedger from, LocalDate date) {
        for (var contributor : from.spousalFrom.keySet()) {
            if (spousalFrom.putIfAbsent(contributor, date) == null) {
                held.addAll(heldFor.getOrDefault(contributor, List.of()));
                held.sort(comparing(DatePeriod::getFrom));
            }
        }
    }

    Snapshot snapshot() {
        return new Snapshot(
                super.copy(),
                new ArrayList<>(held),
                new LinkedHashMap<>(spousalFrom),
                new HashMap<>(contributionsByYear),
                new HashMap<>(attributedByYear),
                lastGrowth,
                funders == null ? null : funders.snapshot(),
                ownerCosts == null ? null : ownerCosts.snapshot());
    }

    void restore(Snapshot snapshot) {
        super.restoreFrom(snapshot.accountLedger);
        held.clear();
        held.addAll(snapshot.held);
        spousalFrom.clear();
        spousalFrom.putAll(snapshot.spousalFrom);
        contributionsByYear.clear();
        contributionsByYear.putAll(snapshot.contributionsByYear);
        attributedByYear.clear();
        attributedByYear.putAll(snapshot.attributedByYear);
        lastGrowth = snapshot.lastGrowth;
        if (funders != null) {
            funders.restore(requireNonNull(snapshot.funders));
        }
        if (snapshot.ownerCosts == null) {
            ownerCosts = null;
        } else if (ownerCosts != null) {
            ownerCosts.restore(snapshot.ownerCosts);
        } else {
            ownerCosts = OwnerCosts.fromSnapshot(snapshot.ownerCosts);
        }
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final AccountLedger accountLedger;
        private final List<DatePeriod> held;
        private final Map<PersonId, LocalDate> spousalFrom;
        private final Map<Year, Money> contributionsByYear;
        private final Map<Year, Money> attributedByYear;
        private final Money lastGrowth;
        private final Funders.@Nullable Snapshot funders;
        private final OwnerCosts.@Nullable Snapshot ownerCosts;
    }
}
