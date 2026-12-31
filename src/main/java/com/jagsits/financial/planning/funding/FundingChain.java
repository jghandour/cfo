package com.jagsits.financial.planning.funding;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The paying source first; then its cash-flow account (cash); then its other sources by the funding policy; then
 * minimum balances; what a payment has left is a shortfall. Balances never go negative, and a transfer moves only what
 * was funded (what it couldn't move isn't owed). The paying source and the cash-flow account withdraw with the
 * payment's origin, the others as the strategy's. A day's payments are funded together ({@link #day}): what they still
 * need after their own sources is drawn by the policy at once, as one withdrawal from each source (and its withholding
 * tier), as a household tops up for the day's bills.
 */
@RequiredArgsConstructor
public final class FundingChain {

    private final Sources sources;
    private final FundingPolicy policy;
    private final FundingContext context;
    private final Limits limits;
    private Money shortfall = Money.ZERO;

    public interface Sources {

        /** A short payment's first stop. */
        FundingSource cashFlowAccount();

        List<? extends FundingSource> accounts();

        List<? extends FundingSource> others();

        FundingSource source(FundingSourceId id);
    }

    @FunctionalInterface
    public interface Limits {

        Limits NONE = _ -> {};

        void apply(Map<FundingSourceId, Offer> offers);
    }

    public interface Day {

        default void pay(Money amount, FundingSource payer, FlowOrigin origin) {
            pay(amount, payer, origin, _ -> {});
        }

        /**
         * A payment: `funded` takes what pays it as it's funded (from its source and the cash-flow account at once,
         * the policy's share once the day is drawn).
         */
        void pay(Money amount, FundingSource payer, FlowOrigin origin, Consumer<Money> funded);

        /**
         * A payment made only as far as it's funded: what's left isn't a shortfall, it isn't paid (a dividend a
         * corporation can't pay).
         */
        void payAsFunded(Money amount, FundingSource payer, FlowOrigin origin, Consumer<Money> funded);

        /**
         * A transfer into `target`, which never funds it: `received` takes what reaches the target as it's funded (from
         * its source and the cash-flow account at once, so the day's next payments can use it; the policy's share once
         * the day is drawn).
         */
        void transfer(Money amount, FundingSource payer, FundingSource target, Consumer<Money> received);
    }

    public void day(LocalDate date, Consumer<Day> payments) {
        var needs = new ArrayList<Need>();
        payments.accept(new Day() {
            @Override
            public void pay(Money amount, FundingSource payer, FlowOrigin origin, Consumer<Money> funded) {
                if (amount.isPositive()) {
                    needs.add(fromOwnSources(new Need(amount, payer, null, null, origin, funded, true), date));
                }
            }

            @Override
            public void payAsFunded(Money amount, FundingSource payer, FlowOrigin origin, Consumer<Money> funded) {
                if (amount.isPositive()) {
                    needs.add(fromOwnSources(new Need(amount, payer, null, null, origin, funded, false), date));
                }
            }

            @Override
            public void transfer(Money amount, FundingSource payer, FundingSource target, Consumer<Money> received) {
                if (amount.isPositive()) {
                    needs.add(fromOwnSources(
                            new Need(amount, payer, target, null, FlowOrigin.SCHEDULED, received, false), date));
                }
            }
        });
        fund(needs, date);
    }

    public Money pay(Money amount, FundingSource payer, LocalDate date, FlowOrigin origin) {
        return payExcluding(amount, payer, null, date, origin);
    }

    /** Pays {@code amount} while excluding {@code excludedId} from policy funding (e.g. a debt funding its own interest). */
    public Money payExcluding(
            Money amount,
            FundingSource payer,
            @Nullable FundingSourceId excludedId,
            LocalDate date,
            FlowOrigin origin) {
        if (!amount.isPositive()) {
            return Money.ZERO;
        }
        var need = fromOwnSources(new Need(amount, payer, null, excludedId, origin, _ -> {}, true), date);
        if (need.remaining().isPositive()) {
            fund(List.of(need), date);
        }
        return need.funded;
    }

    /** Returns what was funded (the caller puts it in the target). */
    public Money transfer(Money amount, FundingSource payer, FundingSource target, LocalDate date) {
        if (!amount.isPositive()) {
            return Money.ZERO;
        }
        var need = fromOwnSources(new Need(amount, payer, target, null, FlowOrigin.SCHEDULED, _ -> {}, false), date);
        if (need.remaining().isPositive()) {
            fund(List.of(need), date);
        }
        return need.funded;
    }

    public Money shortfall() {
        return shortfall;
    }

    /**
     * Draws `amount` ahead into the cash-flow account from the other sources by the policy (never from minimum
     * balances); returns what it drew. What it can't draw isn't a shortfall: a payment's own day draws for it.
     */
    public Money drawAhead(Money amount, LocalDate date) {
        if (!amount.isPositive()) {
            return Money.ZERO;
        }
        var cashFlowAccount = sources.cashFlowAccount();
        return fromPolicy(amount, source -> same(source, cashFlowAccount), date);
    }

    private Need fromOwnSources(Need need, LocalDate date) {
        var cashFlowAccount = sources.cashFlowAccount();
        var payerOffer = need.payer.offer(date);
        if (payerOffer.open()) {
            need.funded(need.payer
                    .withdraw(need.remaining(), payerOffer.maximum(), date, need.origin)
                    .net());
        }
        if (need.remaining().isPositive() && !same(need.payer, cashFlowAccount) && !need.excludes(cashFlowAccount)) {
            need.funded(cashFlowAccount
                    .withdraw(need.remaining(), cashFlowAccount.offer(date).maximum(), date, need.origin)
                    .net());
        }
        return need;
    }

    /**
     * Funds what the needs have left: from the other sources by the policy, together, never from a short need's paying
     * source or target; then each from minimum balances.
     */
    private void fund(List<Need> needs, LocalDate date) {
        if (needs.isEmpty()) {
            return;
        }
        ArrayList<Need> unfunded = null;
        Money totalNeeded = Money.ZERO;
        for (int i = 0; i < needs.size(); i++) {
            var need = needs.get(i);
            Money rem = need.remaining();
            if (rem.isPositive()) {
                if (unfunded == null) {
                    unfunded = new ArrayList<>(needs.size());
                }
                unfunded.add(need);
                totalNeeded = totalNeeded.plus(rem);
            }
        }
        if (unfunded != null) {
            var excludedIds = HashSet.<FundingSourceId>newHashSet(unfunded.size() * 2);
            for (int i = 0; i < unfunded.size(); i++) {
                var need = unfunded.get(i);
                excludedIds.add(need.payer.id());
                if (need.target != null) {
                    excludedIds.add(need.target.id());
                }
                if (need.excluded != null) {
                    excludedIds.add(need.excluded);
                }
            }
            Predicate<FundingSource> excluded = source -> excludedIds.contains(source.id());
            Money drawn = fromPolicy(totalNeeded, excluded, date);
            for (int i = 0; i < unfunded.size(); i++) {
                var need = unfunded.get(i);
                Money share = drawn.min(need.remaining());
                need.funded(share);
                drawn = drawn.minus(share);
            }
        }
        for (int i = 0; i < needs.size(); i++) {
            var need = needs.get(i);
            fromReserves(need, date);
            if (!need.remaining().isPositive()) {
                need.funded(need.remaining());
            }
            if (need.owed) {
                shortfall = shortfall.plus(need.remaining());
            }
        }
    }

    private Money fromPolicy(Money amount, Predicate<FundingSource> excluded, LocalDate date) {
        Money remaining = amount;
        // Funding passes: withholding can leave a source short of what was asked, so later ones fill the gap.
        for (int pass = 0; pass <= sources.accounts().size() && remaining.isPositive(); pass++) {
            var offers = new LinkedHashMap<FundingSourceId, Offer>();
            for (var candidate : sources.accounts()) {
                if (excluded.test(candidate)) {
                    continue;
                }
                var offer = candidate.offer(date);
                if (offer.open() && offer.fundable().isPositive()) {
                    offers.put(candidate.id(), offer);
                }
            }
            limits.apply(offers);
            var others = sources.others();
            Map<FundingSourceId, FundingSource> otherSources;
            List<FundingSourceId> otherIds;
            if (others.isEmpty()) {
                otherSources = Map.of();
                otherIds = List.of();
            } else {
                otherSources = HashMap.newHashMap(others.size());
                otherIds = new ArrayList<>(others.size());
                for (int i = 0; i < others.size(); i++) {
                    var other = others.get(i);
                    if (!excluded.test(other)) {
                        var id = other.id();
                        otherSources.put(id, other);
                        otherIds.add(id);
                    }
                }
            }
            var otherOffers = new LinkedHashMap<FundingSourceId, Offer>();
            Money before = remaining;
            var allocation = policy.allocate(
                    remaining,
                    offers,
                    (id, needed) -> {
                        var source = otherSources.get(id);
                        if (source == null) {
                            return null;
                        }
                        var cached = otherOffers.get(id);
                        if (cached != null && !needed.isGreaterThan(cached.fundable())) {
                            return cached;
                        }
                        var offer = source.offer(date, needed);
                        otherOffers.put(id, offer);
                        if (offer.fundable().isPositive()) {
                            offers.put(id, offer);
                        }
                        return offer;
                    },
                    otherIds,
                    context);
            if (pass == 0 && !otherOffers.isEmpty()) {
                refuseBlocked(remaining, offers, otherOffers, allocation, date);
            }
            for (var entry : allocation.entrySet()) {
                var offer = offers.get(entry.getKey());
                Money limit = offer == null ? Money.ZERO : offer.fundable();
                Money wanted = entry.getValue().atLeastZero().min(limit).min(remaining);
                remaining = remaining.minus(sources.source(entry.getKey())
                        .withdraw(wanted, limit, date, FlowOrigin.STRATEGY)
                        .net());
            }
            if (remaining.compareTo(before) >= 0) {
                break;
            }
        }
        return amount.minus(remaining);
    }

    private void fromReserves(Need need, LocalDate date) {
        if (!need.remaining().isPositive()) {
            return;
        }
        var cashFlowAccount = sources.cashFlowAccount();
        var order = new LinkedHashSet<>(List.of(need.payer, cashFlowAccount));
        order.addAll(sources.accounts());
        for (var reserve : order) {
            if (need.excludes(reserve)
                    || !need.remaining().isPositive()
                    || !reserve.offer(date).open()) {
                continue;
            }
            boolean paying = same(reserve, need.payer) || same(reserve, cashFlowAccount);
            need.funded(reserve.spendReserve(need.remaining(), date, paying ? need.origin : FlowOrigin.STRATEGY));
        }
    }

    /**
     * Tells each blocked source what the policy would have taken from it had it all been there: what it was asked and
     * couldn't pay. Asked once per payment (the first pass); a pass after it only fills what withholding left.
     */
    private void refuseBlocked(
            Money remaining,
            Map<FundingSourceId, Offer> offers,
            Map<FundingSourceId, Offer> otherOffers,
            Map<FundingSourceId, Money> allocation,
            LocalDate date) {
        for (var other : sources.others()) {
            var offer = otherOffers.get(other.id());
            if (offer == null) {
                continue;
            }
            Money blocked = offer.blocked();
            if (blocked.isPositive()) {
                var unblocked = new LinkedHashMap<>(offers);
                unblocked.merge(
                        other.id(),
                        offer.withFundable(blocked),
                        (offered, extra) ->
                                offered.withFundable(offered.fundable().plus(extra.fundable())));
                Money refused = policy.allocate(remaining, unblocked, context)
                        .getOrDefault(other.id(), Money.ZERO)
                        .minus(allocation.getOrDefault(other.id(), Money.ZERO));
                if (refused.isPositive()) {
                    other.refused(refused, date);
                }
            }
        }
    }

    private static boolean same(FundingSource a, FundingSource b) {
        return a.id().equals(b.id());
    }

    @RequiredArgsConstructor
    private static final class Need {

        private final Money amount;
        private final FundingSource payer;
        private final @Nullable FundingSource target;
        private final @Nullable FundingSourceId excluded;

        private final FlowOrigin origin;
        private final Consumer<Money> received;
        /**
         * Whether what it has left is a shortfall: a payment owed; not a transfer, nor a payment made as funded.
         */
        private final boolean owed;

        private Money funded = Money.ZERO;

        Money remaining() {
            return amount.minus(funded);
        }

        void funded(Money more) {
            funded = funded.plus(more);
            received.accept(more);
        }

        boolean excludes(FundingSource source) {
            return target != null && same(source, target);
        }
    }
}
