package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TransferId;
import com.jagsits.financial.planning.budget.Transfer;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.investment.PropertyTrades;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class AccountMoves {

    @FunctionalInterface
    interface WithdrawalHook {
        void onWithdraw(HouseholdLedger from, Money balanceBefore, Money amount, LocalDate date);
    }

    private final HouseholdLedger cashFlowAccount;
    private final BookedFlows booked;
    private final IdenticalProperties identical;
    private final WithholdingTax withholding;
    private final SpousalLoanBook spousalLoans;
    private final HouseholdDebtBook debts;
    private @Nullable WithdrawalHook onPaymentWithdrawal;
    private boolean drawingAhead;

    void onPaymentWithdrawal(WithdrawalHook hook) {
        this.onPaymentWithdrawal = hook;
    }

    HouseholdLedger cashFlowAccount() {
        return cashFlowAccount;
    }

    BookedFlows booked() {
        return booked;
    }

    void drawingAhead(boolean drawing) {
        drawingAhead = drawing;
    }

    void withdraw(HouseholdLedger from, Money amount, LocalDate date, HouseholdFlow.Reason reason, FlowOrigin origin) {
        withdraw(from, amount, Money.ZERO, date, reason, origin);
    }

    void withdraw(
            HouseholdLedger from,
            Money gross,
            Money withheld,
            LocalDate date,
            HouseholdFlow.Reason reason,
            FlowOrigin origin) {
        // A draw that rounds to nothing (a balance or a share left by rounding) moves nothing and books no flow.
        if (gross.isZero()) {
            return;
        }
        identical.averageBeforeSale(from);
        var before = properties(from);
        Money balanceBefore = from.balance();
        Money gain = debitMeasured(from, gross, date);
        traded(from, before, date);
        booked.book(HouseholdFlow.Withdrawal.builder()
                .date(date)
                .amount(gross)
                .fromAccountId(from.account().getId())
                .reason(reason)
                .origin(origin)
                .character(from.withdrawalCharacter())
                .tables(from.limitTables())
                .build());
        realizedOnSale(from, gain, date, origin);
        if (reason == HouseholdFlow.Reason.PAYMENT && onPaymentWithdrawal != null) {
            onPaymentWithdrawal.onWithdraw(from, balanceBefore, gross, date);
        }
        if (!withheld.isZero()) {
            booked.book(HouseholdFlow.Withholding.builder()
                    .date(date)
                    .amount(withheld)
                    .fromAccountId(from.account().getId())
                    .personId(from.ownerId())
                    .tables(withholding.tablesUsed(from.ownerId(), date))
                    .build());
        }
    }

    /**
     * Donates securities in-kind from {@code from} up to {@code e.amount()} (ITA s. 38(a.1)), funding any shortfall in
     * cash from the cash-flow account. Positive gains go to {@link HouseholdFlow.GiftedSecuritiesGain} (0% regular
     * inclusion, 30% AMT inclusion); capital losses (s. 38(b)) go through ordinary {@link HouseholdFlow.RealizedGain}.
     */
    void giftInKind(HouseholdFlow.Expense e, HouseholdLedger from, PaymentFunding.Day funds) {
        booked.book(e);
        Money nonCash = from.findPortfolio().map(Portfolio::nonCashValue).orElse(Money.ZERO);
        Money inKind = e.amount().min(drawableBalance(from)).min(nonCash).roundedTo(Money.CENT, RoundingMode.FLOOR);
        if (inKind.isPositive()) {
            identical.averageBeforeSale(from);
            var accountId = from.account().getId();
            var before = properties(from);
            var owners = from.account().holderShares().keySet();
            boolean jointCosts = from.account().findCoOwnerId().isPresent();
            var costsBefore = jointCosts
                    ? from.findOwnerCosts()
                            .map(c -> ownersCosts(from, c, owners))
                            .orElse(null)
                    : null;
            Money beforeBalance = from.balance();
            from.portfolio().withdrawInKind(inKind);
            spousalLoans.withdrawn(accountId, beforeBalance, inKind, e.date());
            var costsAfter = jointCosts
                    ? from.findOwnerCosts()
                            .map(c -> ownersCosts(from, c, owners))
                            .orElse(null)
                    : null;
            var result = booked.giftedInKindProperties(
                    accountId,
                    from.portfolio(),
                    before,
                    e.date(),
                    from.account().holderShares(),
                    BookedFlows.OwnersCosts.builder()
                            .before(costsBefore)
                            .after(costsAfter)
                            .build());
            booked.book(HouseholdFlow.Withdrawal.builder()
                    .date(e.date())
                    .amount(inKind)
                    .fromAccountId(accountId)
                    .reason(HouseholdFlow.Reason.GIFT_IN_KIND)
                    .origin(e.origin())
                    .character(TaxCharacter.NON_TAXABLE)
                    .build());
            if (result.giftedTotal().isPositive()) {
                from.findFunders().ifPresent(funders -> funders.soldGifted(e.date(), byPerson(result.giftedByOwner())));
                booked.book(HouseholdFlow.GiftedSecuritiesGain.builder()
                        .date(e.date())
                        .amount(result.giftedTotal())
                        .accountId(accountId)
                        .origin(e.origin())
                        .build());
            }
            if (!result.ordinaryGains().isZero() || !result.ordinaryBondsGains().isZero()) {
                from.findFunders()
                        .ifPresent(funders -> funders.soldGains(
                                e.date(), byPerson(result.ordinaryByOwner()), byPerson(result.ordinaryBondsByOwner())));
                realized(
                        from,
                        result.ordinaryGains(),
                        result.ordinaryBondsGains(),
                        e.date(),
                        GainSource.SALE,
                        e.origin());
            }
        }
        Money cashRemainder = e.amount().minus(inKind);
        if (cashRemainder.isPositive()) {
            funds.pay(cashRemainder, cashFlowAccount, e.origin());
        }
    }

    private static Map<PersonId, Money> byPerson(Map<PartyId, Money> byParty) {
        var byPerson = new LinkedHashMap<PersonId, Money>();
        byParty.forEach((party, amount) -> party.findPerson().ifPresent(person -> byPerson.put(person, amount)));
        return byPerson;
    }

    private void realizedOnSale(HouseholdLedger from, Money gain, LocalDate date, FlowOrigin origin) {
        if (from.account().taxesGains()) {
            realized(from, gain, onBonds, date, GainSource.SALE, origin);
        }
    }

    private void realized(
            HouseholdLedger ledger, Money gain, Money bondsGain, LocalDate date, GainSource source, FlowOrigin origin) {
        if (!gain.isZero()) {
            booked.book(HouseholdFlow.RealizedGain.builder()
                    .date(date)
                    .amount(gain)
                    .accountId(ledger.account().getId())
                    .source(source)
                    .origin(origin)
                    .onBonds(bondsGain.compareTo(Money.ZERO) == 0 ? null : bondsGain)
                    .build());
        }
    }

    void credit(HouseholdLedger ledger, Money amount, LocalDate date, Map<HouseholdFlow.Funder, Ratio> by) {
        var before = properties(ledger);
        Money value = ledger.balance();
        ledger.credit(amount);
        ledger.findFunders().ifPresent(funders -> funders.deposited(value, amount, by, ledger::received));
        traded(ledger, before, date);
    }

    // The last trade's gain on bonds (Schedule 3 line 15300), of the gain it realized.
    private Money onBonds = Money.ZERO;

    /** Returns the gain it realized, each funder's part of it kept for attribution. */
    private Money debitMeasured(HouseholdLedger from, Money amount, LocalDate date) {
        Money bonds = bondsCostLessValue(from);
        Money gain = debit(from, amount, date);
        onBonds = bondsCostLessValue(from).minus(bonds);
        return gain;
    }

    /** {@code trade}'s gain, the part on bonds kept as onBonds. */
    private Money measured(HouseholdLedger ledger, Supplier<Money> trade) {
        Money bonds = bondsCostLessValue(ledger);
        Money gain = trade.get();
        onBonds = bondsCostLessValue(ledger).minus(bonds);
        return gain;
    }

    private static Money bondsCostLessValue(HouseholdLedger ledger) {
        return ledger.findPortfolio().map(Portfolio::bondsCostLessValue).orElse(Money.ZERO);
    }

    /**
     * A joint account's last sale, each holder's cost base it took off each property (their own, which s. 47 may
     * have averaged apart): the capital property request's each part's; none for an account with one owner.
     */
    private Map<PropertyTrades.Held, Map<PersonId, Money>> ownersCostSold = Map.of();

    private Money debit(HouseholdLedger from, Money amount, LocalDate date) {
        var costs = from.findOwnerCosts();
        if (costs.isEmpty() || from.account().findCoOwnerId().isEmpty()) {
            ownersCostSold = Map.of();
            return debitAll(from, amount, date);
        }
        var owners = from.account().holderShares().keySet();
        var before = ownersCosts(from, costs.get(), owners);
        Money gain = debitAll(from, amount, date);
        var removed = new HashMap<PropertyTrades.Held, Map<PersonId, Money>>();
        ownersCosts(from, costs.get(), owners)
                .forEach((held, byOwner) -> byOwner.forEach((owner, cost) ->
                        removed.computeIfAbsent(held, _ -> new HashMap<>()).merge(owner, cost.negate(), Money::plus)));
        before.forEach((held, byOwner) -> byOwner.forEach((owner, cost) ->
                removed.computeIfAbsent(held, _ -> new HashMap<>()).merge(owner, cost, Money::plus)));
        ownersCostSold = removed;
        return gain;
    }

    /** Each holder's own cost base of each property of a joint account (a switched part its own property). */
    private static Map<PropertyTrades.Held, Map<PersonId, Money>> ownersCosts(
            HouseholdLedger ledger, OwnerCosts costs, Set<PersonId> owners) {
        var byProperty = new HashMap<PropertyTrades.Held, Map<PersonId, Money>>();
        for (var owner : owners) {
            PropertyTrades.costs(ledger.account().getId(), ledger.portfolio(), i -> costs.costAt(owner, i))
                    .forEach((held, cost) -> byProperty
                            .computeIfAbsent(held, _ -> new HashMap<>())
                            .put(owner, cost));
        }
        return byProperty;
    }

    private Money debitAll(HouseholdLedger from, Money amount, LocalDate date) {
        Money beforeBalance = from.balance();
        var funders = from.findFunders();
        if (!from.account().taxesGains() || funders.isEmpty()) {
            Money gain = from.debit(amount);
            spousalLoans.withdrawn(from.account().getId(), beforeBalance, amount, date);
            return gain;
        }
        var portfolio = from.findPortfolio();
        Money bondsValue = portfolio.map(Portfolio::bondsValue).orElse(Money.ZERO);
        Money bondsCost = portfolio.map(Portfolio::bondsCostBase).orElse(Money.ZERO);
        if (from.account().findCoOwnerId().isEmpty()) {
            Money cost = from.costBase();
            Money gain = from.debit(amount);
            spousalLoans.withdrawn(from.account().getId(), beforeBalance, amount, date);
            funders.get()
                    .sold(
                            amount,
                            Map.of(from.ownerId(), cost.minus(from.costBase())),
                            bondsValue.minus(
                                    portfolio.map(Portfolio::bondsValue).orElse(Money.ZERO)),
                            bondsCost.minus(
                                    portfolio.map(Portfolio::bondsCostBase).orElse(Money.ZERO)),
                            date);
            return gain;
        }
        var before = from.costBaseByOwner();
        Money gain = from.debit(amount);
        spousalLoans.withdrawn(from.account().getId(), beforeBalance, amount, date);
        var after = from.costBaseByOwner();
        var removed = new HashMap<PersonId, Money>();
        before.forEach((owner, cost) -> removed.put(owner, cost.minus(after.getOrDefault(owner, Money.ZERO))));
        funders.get()
                .sold(
                        amount,
                        removed,
                        bondsValue.minus(portfolio.map(Portfolio::bondsValue).orElse(Money.ZERO)),
                        bondsCost.minus(portfolio.map(Portfolio::bondsCostBase).orElse(Money.ZERO)),
                        date);
        return gain;
    }

    /** Each property an account's portfolio holds: a holding naming no security its own account's. */
    static Map<PropertyTrades.Held, PropertyTrades.Position> properties(HouseholdLedger ledger) {
        return ledger.findPortfolio()
                .map(portfolio -> PropertyTrades.positions(ledger.account().getId(), portfolio))
                .orElse(Map.of());
    }

    private void traded(
            HouseholdLedger ledger, Map<PropertyTrades.Held, PropertyTrades.Position> before, LocalDate date) {
        if (!before.isEmpty()) {
            booked.tradedProperties(
                    ledger.account().getId(),
                    ledger.portfolio(),
                    before,
                    date,
                    ledger.account().taxesGains(),
                    ownersCostSold);
        }
        ownersCostSold = Map.of();
    }

    void deposit(
            HouseholdLedger to,
            Money amount,
            LocalDate date,
            HouseholdFlow.Reason reason,
            FlowOrigin origin,
            Map<HouseholdFlow.Funder, Ratio> by) {
        if (amount.isZero()) {
            return;
        }
        credit(to, amount, date, by);
        booked.book(HouseholdFlow.Deposit.of(
                date, amount, to.account().getId(), reason, origin, to.account().depositCharacter()));
    }

    void transferTaxFree(
            HouseholdLedger from,
            HouseholdLedger to,
            Money amount,
            LocalDate date,
            HouseholdFlow.Reason reason,
            FlowOrigin origin) {
        transferTaxFree(
                from,
                to,
                amount,
                date,
                TransferDetails.builder().reason(reason).origin(origin).build());
    }

    void transferDirectly(
            HouseholdLedger from, HouseholdLedger to, Money amount, LocalDate date, TransferId transferId) {
        if (!amount.isZero()) {
            to.receivedFrom(from, date);
        }
        transferTaxFree(
                from,
                to,
                amount,
                date,
                TransferDetails.builder()
                        .reason(HouseholdFlow.Reason.DIRECT_TRANSFER)
                        .origin(FlowOrigin.SCHEDULED)
                        .transferId(transferId)
                        .build());
    }

    void transferRrspPlan(
            HouseholdLedger from,
            HouseholdLedger to,
            Money amount,
            LocalDate date,
            TransferId transferId,
            Transfer.RrspWithdrawal rrspWithdrawal) {
        var reason = switch (rrspWithdrawal) {
            case Transfer.RrspWithdrawal.HomeBuyersPlan _ -> HouseholdFlow.Reason.HOME_BUYERS_PLAN;
            case Transfer.RrspWithdrawal.LifelongLearningPlan _ -> HouseholdFlow.Reason.LIFELONG_LEARNING_PLAN;
        };
        var plan = HouseholdFlow.RrspPlanWithdrawal.builder()
                .personId(from.account().findOwnerId().orElseThrow())
                .spousal(!from.spousalTo().isEmpty())
                .program(rrspWithdrawal)
                .build();
        transferTaxFree(
                from,
                to,
                amount,
                date,
                TransferDetails.builder()
                        .reason(reason)
                        .origin(FlowOrigin.SCHEDULED)
                        .transferId(transferId)
                        .rrspPlanWithdrawal(plan)
                        .build());
    }

    void transferFhsaQualifying(
            HouseholdLedger from, HouseholdLedger to, Money amount, LocalDate date, TransferId transferId) {
        transferTaxFree(
                from,
                to,
                amount,
                date,
                TransferDetails.builder()
                        .reason(HouseholdFlow.Reason.FHSA_QUALIFYING_WITHDRAWAL)
                        .origin(FlowOrigin.SCHEDULED)
                        .transferId(transferId)
                        .build());
    }

    private void transferTaxFree(
            HouseholdLedger from, HouseholdLedger to, Money amount, LocalDate date, TransferDetails details) {
        if (amount.isZero()) {
            return;
        }
        identical.averageBeforeSale(from);
        var by = from.fundedBy();
        var before = properties(from);
        Money gain = debitMeasured(from, amount, date);
        traded(from, before, date);
        credit(to, amount, date, by);
        booked.book(HouseholdFlow.TaxFreeTransfer.builder()
                .date(date)
                .amount(amount)
                .fromAccountId(from.account().getId())
                .toAccountId(to.account().getId())
                .reason(details.reason())
                .origin(details.origin())
                .tables(from.limitTables())
                .transferId(details.transferId())
                .rrspPlanWithdrawal(details.rrspPlanWithdrawal())
                .build());
        realizedOnSale(from, gain, date, details.origin());
    }

    @Builder(toBuilder = true)
    private record TransferDetails(
            HouseholdFlow.Reason reason,
            FlowOrigin origin,
            @Nullable TransferId transferId,
            HouseholdFlow.@Nullable RrspPlanWithdrawal rrspPlanWithdrawal) {
        TransferDetails {
            requireNonNull(reason);
            requireNonNull(origin);
        }
    }

    /**
     * A deposit into the cash-flow account and the payment's withdrawal from it, the balance unchanged; drawn ahead
     * (the monthly top-up), it stays there, funded `by` them.
     */
    void passThrough(Money amount, LocalDate date, Map<HouseholdFlow.Funder, Ratio> by) {
        passThrough(amount, Money.ZERO, amount, date, by);
    }

    /**
     * {@code deposited}: what of it came into the cash-flow account as flows already booked (a trust's payouts);
     * {@code passed}: what of it goes on to the payment, the rest kept in the cash-flow account.
     */
    void passThrough(Money amount, Money deposited, Money passed, LocalDate date, Map<HouseholdFlow.Funder, Ratio> by) {
        if (amount.isZero()) {
            return;
        }
        if (drawingAhead) {
            credit(cashFlowAccount, deposited, date, by);
            deposit(
                    cashFlowAccount,
                    amount.minus(deposited),
                    date,
                    HouseholdFlow.Reason.TOP_UP,
                    FlowOrigin.STRATEGY,
                    by);
            return;
        }
        var cash = cashFlowAccount.account();
        if (!amount.minus(deposited).isZero()) {
            booked.book(HouseholdFlow.Deposit.of(
                    date,
                    amount.minus(deposited),
                    cash.getId(),
                    HouseholdFlow.Reason.PASSED_THROUGH,
                    FlowOrigin.STRATEGY,
                    cash.depositCharacter()));
        }
        booked.book(HouseholdFlow.Withdrawal.builder()
                .date(date)
                .amount(passed)
                .fromAccountId(cash.getId())
                .reason(HouseholdFlow.Reason.PASSED_THROUGH)
                .origin(FlowOrigin.STRATEGY)
                .character(TaxCharacter.NON_TAXABLE)
                .build());
        // What isn't passed on stays: the balance holds it.
        if (amount.isGreaterThan(passed)) {
            credit(cashFlowAccount, amount.minus(passed), date, by);
        }
    }

    void taxAtDeath(
            HouseholdLedger from, Money amount, LocalDate date, HouseholdFlow.TaxedAtDeath.TaxedAtDeathBuilder flow) {
        taxAtDeath(from, amount, date, flow, cashFlowAccount, from.fundedBy());
    }

    void taxAtDeath(
            HouseholdLedger from,
            Money amount,
            LocalDate date,
            HouseholdFlow.TaxedAtDeath.TaxedAtDeathBuilder flow,
            HouseholdLedger target,
            Map<HouseholdFlow.Funder, Ratio> by) {
        if (amount.isZero()) {
            return;
        }
        Money gain = debitMeasured(from, amount, date);
        booked.book(flow.date(date)
                .amount(amount)
                .fromAccountId(from.account().getId())
                .character(from.withdrawalCharacter().atDeath())
                .build());
        realizedOnSale(from, gain, date, FlowOrigin.MANDATORY);
        deposit(target, amount, date, HouseholdFlow.Reason.TAXED_AT_DEATH, FlowOrigin.MANDATORY, by);
    }

    /**
     * Out of the household to the deceased's estate: the death's own disposition (s. 70(5)) already taxed, the household
     * disposes of nothing.
     */
    void toEstate(HouseholdLedger from, Money amount, PersonId deceased, LocalDate date) {
        if (amount.isZero()) {
            return;
        }
        debit(from, amount, date);
        booked.book(HouseholdFlow.ToEstate.builder()
                .date(date)
                .amount(amount)
                .fromAccountId(from.account().getId())
                .personId(deceased)
                .build());
    }

    private Money drawableBalance(HouseholdLedger from) {
        Money balance = from.balance().atLeastZero();
        Money pledgedCap = debts.pledgedDrawableCap(from.account().getId(), balance);
        return pledgedCap == null ? balance : balance.min(pledgedCap);
    }

    /**
     * What the account gives a trust, out of the household, its cost base averaged first as before a sale (s. 47(1)),
     * each owner's share their own transfer: the settlor's at its cost, no gain (s. 73(1)); anyone else's a gift at its
     * value, their gain realized as a sale's and the trust's cost that value (s. 69(1)(b)(ii), (c)). The trust's
     * holdings are what left the account's portfolio, by owner, all of it a copy.
     */
    void toTrust(HouseholdLedger from, HouseholdFlow.ToTrust transfer) {
        identical.averageBeforeSale(from);
        Money balance = from.balance();
        Money drawable = drawableBalance(from);
        Money amount = transfer.findRequested().map(drawable::min).orElse(drawable);
        if (!amount.isPositive()) {
            return;
        }
        var before = from.findPortfolio().map(Portfolio::copy);
        var fundedBy = from.fundedByOwner();
        var settlor = transfer.findAtCostFor();
        var settlorsCosts = settlor.flatMap(s -> from.findOwnerCosts().map(c -> costsOf(from, c, s, amount, balance)))
                .orElse(List.of());
        if (settlor.isEmpty()) {
            var properties = properties(from);
            Money gain = debitMeasured(from, amount, transfer.date());
            traded(from, properties, transfer.date());
            realizedOnSale(from, gain, transfer.date(), FlowOrigin.SCHEDULED);
        } else {
            coOwnersSold(from, settlor.get(), amount, transfer.date());
            transferredAtCost(from, settlor.get(), amount, transfer.date());
        }
        var holdings = before.map(b -> amount.compareTo(balance) == 0 ? b : b.takenOut(from.portfolio()))
                .map(given -> byOwner(given, from.account().holderShares(), settlor.orElse(null), settlorsCosts))
                .orElse(null);
        booked.book(transfer.toBuilder()
                .amount(amount)
                .holdings(holdings)
                .fundedBy(fundedBy)
                .build());
    }

    /**
     * What the account gave, each owner's share at the trust's cost: the settlor's at the settlor's own adjusted cost
     * base (s. 73(1)(b); a joint account's owners each hold their units at a cost of their own, OwnerCosts), anyone
     * else's at its fair market value (s. 69(1)(c)).
     */
    private static Map<PersonId, Portfolio> byOwner(
            Portfolio given, Map<PersonId, Rate> owners, @Nullable PersonId settlor, List<Money> settlorsCosts) {
        var result = new LinkedHashMap<PersonId, Portfolio>();
        owners.forEach((owner, share) -> {
            var part = share.compareTo(Rate.ONE) == 0 ? given.copy() : given.share(share);
            if (!owner.equals(settlor)) {
                part.disposeAtValue(Rate.ONE);
            } else {
                for (int i = 0; i < settlorsCosts.size(); i++) {
                    part.setCostBaseAt(i, settlorsCosts.get(i));
                }
            }
            result.put(owner, part);
        });
        return result;
    }

    /** Of the owner's own cost base of each holding, the part {@code amount} of {@code balance} takes; none, empty. */
    private static List<Money> costsOf(
            HouseholdLedger ledger, OwnerCosts costs, PersonId owner, Money amount, Money balance) {
        var result = new ArrayList<Money>();
        for (int i = 0; i < ledger.portfolio().investments().size(); i++) {
            result.add(costs.costAt(owner, i).proRata(amount, balance).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
        return result;
    }

    /**
     * A joint account's transfer to the settlor's alter ego or joint trust: each co-owner's share of what leaves is their
     * own gift to it, sold at its fair market value (s. 69(1)(b)(ii)) from their own cost base, the gain theirs alone, its
     * funders' parts kept for s. 74.2 (Funders); none where the settlor holds the account alone.
     */
    private void coOwnersSold(HouseholdLedger from, PersonId settlor, Money amount, LocalDate date) {
        var owners = from.account().holderShares();
        if (owners.size() == 1 || !from.account().taxesGains()) {
            return;
        }
        for (var owner : owners.entrySet()) {
            if (!owner.getKey().equals(settlor)) {
                coOwnerSold(from, owner.getKey(), owner.getValue(), amount, date);
            }
        }
    }

    /**
     * The settlor's share at its cost (s. 73(1)): the account's own debit, no gain to share; their units of each property
     * disposed of for their own cost base, so the superficial loss rules' record sees them leave (s. 54).
     */
    private void transferredAtCost(HouseholdLedger from, PersonId settlor, Money amount, LocalDate date) {
        var portfolio = from.portfolio();
        Money balance = from.balance();
        Rate share = getRequired(from.account().holderShares(), settlor);
        var account = from.account().getId();
        var values = PropertyTrades.costs(account, portfolio, i -> ownersValueAt(from, share, i, amount, balance));
        var costs =
                PropertyTrades.costs(account, portfolio, i -> ownersCostAt(from, settlor, share, i, amount, balance));
        from.debit(amount);
        spousalLoans.withdrawn(from.account().getId(), balance, amount, date);
        booked.ownerTransferredPropertiesAtCost(settlor, account, from.portfolio(), values, costs, date);
    }

    /** Of an owner's {@code share} of holding {@code i}, the value {@code amount} of {@code balance} takes. */
    private static Money ownersValueAt(HouseholdLedger from, Rate share, int i, Money amount, Money balance) {
        return from.portfolio()
                .valueAt(i)
                .times(share)
                .proRata(amount, balance)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * Of an owner's {@code share} of holding {@code i}, the cost base {@code amount} of {@code balance} takes: a joint
     * owner's own (OwnerCosts), else their share of the holding's.
     */
    private static Money ownersCostAt(
            HouseholdLedger from, PersonId owner, Rate share, int i, Money amount, Money balance) {
        Money own = from.findOwnerCosts()
                .map(costs -> costs.costAt(owner, i))
                .orElseGet(() ->
                        from.portfolio().costBaseAt(i).times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        return own.proRata(amount, balance).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private void coOwnerSold(HouseholdLedger from, PersonId owner, Rate share, Money amount, LocalDate date) {
        var portfolio = from.portfolio();
        Money balance = from.balance();
        int holdings = portfolio.investments().size();
        var values = new Money[holdings];
        var owns = new Money[holdings];
        var gains = new ArrayList<Money>();
        for (int i = 0; i < holdings; i++) {
            values[i] = ownersValueAt(from, share, i, amount, balance);
            owns[i] = ownersCostAt(from, owner, share, i, amount, balance);
            gains.add(values[i].minus(owns[i]));
        }
        var account = from.account().getId();
        booked.ownerSoldProperties(
                owner,
                PropertyTrades.costs(account, portfolio, i -> values[i]),
                PropertyTrades.costs(account, portfolio, i -> owns[i]),
                date,
                from.account().holderShares().keySet());
        if (from.findFunders().isPresent()) {
            recordSoldBy(from.getFunders(), portfolio, owner, i -> values[i], i -> owns[i], date);
        }
        bookOwnerGain(from, owner, gains, date, GainSource.SALE, FlowOrigin.SCHEDULED);
    }

    void averageIdentical(HouseholdLedger ledger) {
        identical.averageBeforeSale(ledger);
    }

    void averageIdentical(PersonId owner) {
        identical.average(owner);
    }

    void realize(HouseholdLedger ledger, Function<Portfolio, Money> sale, LocalDate date) {
        var before = properties(ledger);
        Money gain = measured(ledger, () -> sale.apply(ledger.portfolio()));
        if (ledger.account().taxesGains()) {
            if (!before.isEmpty()) {
                booked.realizedPropertiesInPlace(ledger.account().getId(), ledger.portfolio(), before, date);
            }
            realizedInPlace(ledger, gain, date);
            realized(ledger, gain, onBonds, date, GainSource.ON_PURPOSE, FlowOrigin.SCHEDULED);
        }
    }

    void rebalance(HouseholdLedger ledger, LocalDate date) {
        identical.averageBeforeSale(ledger);
        var before = properties(ledger);
        Money gain = measured(ledger, () -> ledger.portfolio().rebalance());
        traded(ledger, before, date);
        if (ledger.account().taxesGains()) {
            realizedInPlace(ledger, gain, date);
            realized(ledger, gain, onBonds, date, GainSource.REBALANCED, FlowOrigin.SCHEDULED);
        }
    }

    /**
     * A loss harvested: the units sold and the similar fund bought (a different property, docs/model/projection.md),
     * booked as trades so the superficial loss test sees the sale (s. 54).
     */
    Money harvest(HouseholdLedger ledger, Function<Portfolio, Money> sale, LocalDate date) {
        identical.averageBeforeSale(ledger);
        var before = properties(ledger);
        Money loss = measured(ledger, () -> sale.apply(ledger.portfolio()));
        traded(ledger, before, date);
        realizedInPlace(ledger, loss, date);
        realized(ledger, loss, onBonds, date, GainSource.LOSS_HARVESTED, FlowOrigin.SCHEDULED);
        return loss;
    }

    private void realizedInPlace(HouseholdLedger ledger, Money gain, LocalDate date) {
        ledger.findFunders().ifPresent(funders -> funders.realized(gain, onBonds, date));
    }

    /**
     * Deemed sold at its value immediately before the death (ITA s. 70(5)(a)), each holding's gain the property at
     * death calculator's, a joint owner's at their own cost: each funder's part of each owner's gain as a sale's, for
     * s. 74.2(1) to attribute while the funder is a living spouse; the holdings then at their value, the recipient's
     * cost.
     */
    void taxAsSoldAtDeath(HouseholdLedger ledger, List<Money> gains, LocalDate date) {
        var before = properties(ledger);
        Money value = ledger.balance();
        var costs = ledger.costBaseByOwner();
        var ownerCosts = ledger.account().findCoOwnerId().flatMap(_ -> ledger.findOwnerCosts());
        var owners = ledger.account().holderShares();
        var ownersCostSold =
                ownerCosts.map(c -> ownersCosts(ledger, c, owners.keySet())).orElse(Map.of());
        Money bondsValue = ledger.findPortfolio().map(Portfolio::bondsValue).orElse(Money.ZERO);
        Money bondsCost = ledger.findPortfolio().map(Portfolio::bondsCostBase).orElse(Money.ZERO);
        ownerCosts.ifPresent(c -> owners.forEach((owner, share) -> atValue(ledger.portfolio(), c, owner, share)));
        ledger.portfolio().disposeAtValue(Rate.ONE);
        onBonds = onBonds(ledger.portfolio(), gains);
        if (!before.isEmpty() && ledger.account().taxesGains()) {
            booked.disposedPropertiesAtDeath(
                    ledger.account().getId(), ledger.portfolio(), before, date, ownersCostSold);
        }
        ledger.findFunders().ifPresent(funders -> funders.sold(value, costs, bondsValue, bondsCost, date));
        realized(ledger, Money.sum(gains), onBonds, date, GainSource.DEATH, FlowOrigin.MANDATORY);
    }

    /** A deceased joint owner's share deemed sold at its value, each holding's gain the calculator's. */
    void taxShareAsSoldAtDeath(HouseholdLedger ledger, Rate share, PersonId owner, List<Money> gains, LocalDate date) {
        var costs = ledger.findOwnerCosts();
        var portfolio = ledger.portfolio();
        var values = new LinkedHashMap<PropertyTrades.Held, Money>();
        PropertyTrades.positions(ledger.account().getId(), portfolio)
                .forEach((held, position) ->
                        values.put(held, position.value().times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP)));
        var costsBefore = PropertyTrades.costs(
                ledger.account().getId(),
                portfolio,
                i -> costs.map(c -> c.costAt(owner, i))
                        .orElse(portfolio.costBaseAt(i).times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP)));
        if (ledger.findFunders().isPresent()) {
            recordSoldBy(
                    ledger.getFunders(),
                    portfolio,
                    owner,
                    i -> portfolio.valueAt(i).times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                    i -> costs.map(c -> c.costAt(owner, i))
                            .orElseGet(() -> portfolio
                                    .costBaseAt(i)
                                    .times(share)
                                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)),
                    date);
        }
        costs.ifPresentOrElse(c -> atValue(portfolio, c, owner, share), () -> portfolio.disposeAtValue(share));
        if (ledger.account().taxesGains()) {
            booked.ownerDisposedAtDeath(owner, values, costsBefore, date);
        }
        bookOwnerGain(ledger, owner, gains, date, GainSource.DEATH, FlowOrigin.MANDATORY);
    }

    /**
     * Part of a deceased holder's interest in each holding deemed sold at its value (s. 70(5)(a)), the units their legal
     * representative elected out of the spousal rollover (s. 70(6.2)), the rest rolled over at its cost (s. 70(6)):
     * each holding's part sold ({@code sold}, of their interest) and gain the calculator's, theirs: the account's gain
     * held alone, theirs alone held jointly (as a joint owner's share sold at death is); their units then at their value
     * and their cost together, the spouse's cost.
     */
    void taxPartsAsSoldAtDeath(
            HouseholdLedger ledger, PersonId owner, List<Rate> sold, List<Money> gains, LocalDate date) {
        var account = ledger.account();
        boolean joint = account.findCoOwnerId().isPresent();
        var costs = joint ? ledger.findOwnerCosts() : Optional.<OwnerCosts>empty();
        var portfolio = ledger.portfolio();
        Rate share = getRequired(account.holderShares(), owner);
        IntFunction<Money> valueAt = i ->
                portfolio.valueAt(i).times(share.times(sold.get(i))).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        IntFunction<Money> costAt = i -> costs.map(
                        c -> c.costAt(owner, i).times(sold.get(i)).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .orElseGet(() -> portfolio
                        .costBaseAt(i)
                        .times(share.times(sold.get(i)))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        var values = PropertyTrades.values(account.getId(), portfolio, valueAt);
        var costsBefore = PropertyTrades.costs(account.getId(), portfolio, costAt);
        var valuesSold = new ArrayList<Money>();
        var costsSold = new ArrayList<Money>();
        for (int i = 0; i < sold.size(); i++) {
            valuesSold.add(valueAt.apply(i));
            costsSold.add(costAt.apply(i));
        }
        var funders = ledger.findFunders();
        if (funders.isPresent() && joint) {
            recordSoldBy(funders.get(), portfolio, owner, valuesSold::get, costsSold::get, date);
        } else if (funders.isPresent()) {
            Money bondsValue = Money.ZERO;
            Money bondsCost = Money.ZERO;
            for (int i = 0; i < sold.size(); i++) {
                if (portfolio.isBondAt(i)) {
                    bondsValue = bondsValue.plus(valuesSold.get(i));
                    bondsCost = bondsCost.plus(costsSold.get(i));
                }
            }
            funders.get().sold(Money.sum(valuesSold), Map.of(owner, Money.sum(costsSold)), bondsValue, bondsCost, date);
        }
        costs.ifPresentOrElse(
                c -> {
                    for (int i = 0; i < sold.size(); i++) {
                        c.set(
                                owner,
                                i,
                                c.costAt(owner, i).minus(costsSold.get(i)).plus(valuesSold.get(i)),
                                portfolio);
                    }
                },
                () -> portfolio.disposeAtValue(i -> share.times(sold.get(i))));
        if (account.taxesGains()) {
            booked.ownerDisposedAtDeath(owner, values, costsBefore, date);
        }
        if (joint) {
            bookOwnerGain(ledger, owner, gains, date, GainSource.DEATH, FlowOrigin.MANDATORY);
        } else {
            onBonds = onBonds(portfolio, gains);
            realized(ledger, Money.sum(gains), onBonds, date, GainSource.DEATH, FlowOrigin.MANDATORY);
        }
    }

    /** Records an owner's unit sale or death disposition in {@code funders} before its balances/costs update. */
    private static void recordSoldBy(
            Funders funders,
            Portfolio portfolio,
            PersonId owner,
            IntFunction<Money> valueAt,
            IntFunction<Money> costAt,
            LocalDate date) {
        Money proceeds = Money.ZERO;
        Money cost = Money.ZERO;
        Money bondsProceeds = Money.ZERO;
        Money bondsCost = Money.ZERO;
        for (int i = 0; i < portfolio.investments().size(); i++) {
            Money holdingValue = valueAt.apply(i);
            Money ownCost = costAt.apply(i);
            proceeds = proceeds.plus(holdingValue);
            cost = cost.plus(ownCost);
            if (portfolio.isBondAt(i)) {
                bondsProceeds = bondsProceeds.plus(holdingValue);
                bondsCost = bondsCost.plus(ownCost);
            }
        }
        funders.soldBy(owner, proceeds, cost, bondsProceeds, bondsCost, date);
    }

    private void bookOwnerGain(
            HouseholdLedger ledger,
            PersonId owner,
            List<Money> gains,
            LocalDate date,
            GainSource source,
            FlowOrigin origin) {
        Money gain = Money.sum(gains);
        Money gainOnBonds = onBonds(ledger.portfolio(), gains);
        if (!gain.isZero() || !gainOnBonds.isZero()) {
            booked.book(HouseholdFlow.RealizedGain.builder()
                    .date(date)
                    .amount(gain)
                    .accountId(ledger.account().getId())
                    .source(source)
                    .origin(origin)
                    .taxedTo(owner)
                    .onBonds(gainOnBonds.compareTo(Money.ZERO) == 0 ? null : gainOnBonds)
                    .build());
        }
    }

    /** The owner's share of each holding now at its value, their cost. */
    private static void atValue(Portfolio portfolio, OwnerCosts costs, PersonId owner, Rate share) {
        for (int i = 0; i < portfolio.investments().size(); i++) {
            costs.set(
                    owner,
                    i,
                    portfolio.valueAt(i).times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                    portfolio);
        }
    }

    private static Money onBonds(Portfolio portfolio, List<Money> gains) {
        Money bonds = Money.ZERO;
        for (int i = 0; i < gains.size(); i++) {
            if (portfolio.isBondAt(i)) {
                bonds = bonds.plus(gains.get(i));
            }
        }
        return bonds;
    }
}
