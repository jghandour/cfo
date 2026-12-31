package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.AccountGrowth;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.investment.Distributions;
import com.jagsits.financial.planning.investment.Portfolio;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;

final class HouseholdGrowth {

    private final Map<AccountId, HouseholdLedger> ledgers;
    private final Function<PersonId, HouseholdLedger> cashAccountOf;
    private final Set<PersonId> dependantIds;
    private final BookedFlows booked;
    private final IdenticalProperties identical;
    private final boolean anyRocSecurity;
    private final AccountGrowth<HouseholdFlow> growth;

    HouseholdGrowth(
            Market market,
            Map<AccountId, HouseholdLedger> ledgers,
            Function<PersonId, HouseholdLedger> cashAccountOf,
            Set<PersonId> dependantIds,
            BookedFlows booked,
            IdenticalProperties identical) {
        this.ledgers = ledgers;
        this.cashAccountOf = cashAccountOf;
        this.dependantIds = dependantIds;
        this.booked = booked;
        this.identical = identical;
        this.anyRocSecurity = ledgers.values().stream()
                .filter(l -> l.account().taxesGains())
                .flatMap(l -> l.findPortfolio().stream())
                .filter(Portfolio::holdsSecurities)
                .flatMap(p -> p.investments().stream())
                .anyMatch(i -> i.findSecurity().isPresent()
                        && i.getYields().getReturnOfCapitalRate().isPositive());
        this.growth = new AccountGrowth<>(market, new GrowthFlows(ledgers));
    }

    void grow(LocalDate from, LocalDate to) {
        if (!from.isBefore(to)) {
            return;
        }
        if (anyRocSecurity) {
            poolBeforeRoc();
        }
        Map<HouseholdLedger, Money> values = null;
        Map<HouseholdLedger, Money> costs = null;
        for (var ledger : ledgers.values()) {
            var funders = ledger.findFunders();
            if (funders.isPresent() && !funders.get().isOwn()) {
                if (values == null) {
                    values = new LinkedHashMap<>();
                }
                if (costs == null) {
                    costs = new HashMap<>();
                }
                values.put(ledger, ledger.balance());
                costs.put(ledger, ledger.costBase());
            }
        }
        var produced = growth.grow(
                ledgers.values(), ledger -> cashAccountOf.apply(ledger.account().getOwnerId()), from, to);
        for (int i = 0; i < produced.size(); i++) {
            booked.book(produced.get(i));
        }
        LocalDate reinvestedOn = to.minusDays(1);
        // ledgers is insertion-ordered (LinkedHashMap), keeping same-day reinvested acquisitions deterministic for
        // capitalPropertyCache.
        for (var ledger : ledgers.values()) {
            var portfolio = ledger.findPortfolio();
            if (portfolio.isPresent()) {
                booked.reinvestedProperties(ledger.account().getId(), portfolio.get(), reinvestedOn);
            }
        }
        if (values != null || !produced.isEmpty()) {
            fundGrowth(produced, values, costs, from, to);
        }
    }

    /**
     * Pools identical securities across an owner's taxable accounts before applying ROC distributions (ITA ss. 47(1),
     * 53(2)(h)(i.1), 40(3)), so one account's low unpooled ACB does not trigger a spurious s. 40(3) capital gain while
     * the owner's pooled ACB for that security is positive.
     */
    private void poolBeforeRoc() {
        var countsByOwner = new HashMap<PersonId, Map<String, Integer>>();
        var rocSecuritiesByOwner = new HashMap<PersonId, Set<String>>();
        for (var ledger : ledgers.values()) {
            if (!ledger.account().taxesGains()) {
                continue;
            }
            var opt = ledger.findPortfolio();
            if (opt.isEmpty() || !opt.get().holdsSecurities()) {
                continue;
            }
            var portfolio = opt.get();
            var investments = portfolio.investments();
            var holders = ledger.account().holderShares().keySet();
            for (int i = 0; i < investments.size(); i++) {
                var investment = investments.get(i);
                var security = investment.findSecurity();
                if (security.isEmpty() || !portfolio.valueAt(i).isPositive()) {
                    continue;
                }
                boolean hasRoc = investment.getYields().getReturnOfCapitalRate().isPositive();
                for (var owner : holders) {
                    countsByOwner.computeIfAbsent(owner, _ -> new HashMap<>()).merge(security.get(), 1, Integer::sum);
                    if (hasRoc) {
                        rocSecuritiesByOwner
                                .computeIfAbsent(owner, _ -> new HashSet<>())
                                .add(security.get());
                    }
                }
            }
        }
        rocSecuritiesByOwner.forEach((owner, securities) -> {
            var counts = countsByOwner.getOrDefault(owner, Map.of());
            if (securities.stream().anyMatch(s -> counts.getOrDefault(s, 0) >= 2)) {
                identical.average(owner);
            }
        });
    }

    /**
     * What growing put into each account that taxes its income, for attribution: its income reinvested (what a
     * portfolio's cost base rose by, a cash account's interest), its owners' own; then the distributions other accounts
     * paid out into it, their owners'.
     */
    private void fundGrowth(
            List<HouseholdFlow> produced,
            @org.jspecify.annotations.Nullable Map<HouseholdLedger, Money> values,
            @org.jspecify.annotations.Nullable Map<HouseholdLedger, Money> costs,
            LocalDate from,
            LocalDate until) {
        Map<HouseholdLedger, Money> paidOut = null;
        Map<HouseholdLedger, Money> paidIn = null;
        List<HouseholdFlow.Withdrawal> payments = null;
        for (int i = 0; i < produced.size(); i++) {
            var flow = produced.get(i);
            switch (flow) {
                case HouseholdFlow.Withdrawal w
                when w.reason() == HouseholdFlow.Reason.PAID_OUT -> {
                    if (paidOut == null) {
                        paidOut = new HashMap<>();
                    }
                    if (payments == null) {
                        payments = new ArrayList<>();
                    }
                    paidOut.merge(getRequired(ledgers, w.fromAccountId()), w.amount(), Money::plus);
                    payments.add(w);
                }
                case HouseholdFlow.Deposit d
                when d.reason() == HouseholdFlow.Reason.PAID_OUT -> {
                    if (paidIn == null) {
                        paidIn = new HashMap<>();
                    }
                    paidIn.merge(getRequired(ledgers, d.toAccountId()), d.amount(), Money::plus);
                }
                default -> {}
            }
        }
        if (values == null && payments == null) {
            return;
        }
        Map<HouseholdLedger, Money> grown = null;
        if (values != null) {
            var nonNullCosts = java.util.Objects.requireNonNull(costs);
            if (payments != null) {
                grown = new HashMap<>(values.size());
            }
            for (var entry : values.entrySet()) {
                var ledger = entry.getKey();
                var value = entry.getValue();
                var funders = ledger.getFunders();
                Money out = paidOut == null ? Money.ZERO : paidOut.getOrDefault(ledger, Money.ZERO);
                Money in = paidIn == null ? Money.ZERO : paidIn.getOrDefault(ledger, Money.ZERO);
                Money after = ledger.balance().plus(out).minus(in);
                Money cost = getRequired(nonNullCosts, ledger);
                Money reinvested =
                        ledger.findPortfolio().isPresent() ? ledger.costBase().minus(cost) : after.minus(value);
                Money earned = reinvested.atLeastZero().plus(out);
                if (earned.isPositive()) {
                    funders.earned(earned, from, until);
                }
                if (reinvested.isPositive()) {
                    funders.reinvested(after, reinvested);
                }
                if (grown != null) {
                    grown.put(ledger, after);
                }
            }
        }
        if (payments != null) {
            if (grown == null) {
                grown = new HashMap<>();
            }
            for (int i = 0; i < payments.size(); i++) {
                var payment = payments.get(i);
                var source = getRequired(ledgers, payment.fromAccountId());
                var to = cashAccountOf.apply(source.ownerId());
                var toFunders = to.findFunders();
                if (toFunders.isPresent()) {
                    var funderShares = dependantIds.contains(source.ownerId())
                                    && !source.ownerId().equals(to.ownerId())
                            ? to.account().holderShares()
                            : source.account().holderShares();
                    Money value = grown.getOrDefault(to, to.balance());
                    toFunders.get().deposited(value, payment.amount(), Funders.byShares(funderShares), to::received);
                    grown.put(to, value.plus(payment.amount()));
                }
            }
        }
    }

    /**
     * What growing the accounts produced, as the household's flows: inside a registered account none of it is taxed;
     * paid-out distributions leave the account (not a sale, no gain realized) for the cash-flow account.
     */
    // Not a record: the conventions build records through a builder (ConventionRulesTest), and this is built by its one
    // caller.
    @SuppressWarnings("ClassCanBeRecord")
    @RequiredArgsConstructor
    private static final class GrowthFlows implements AccountGrowth.Flows<HouseholdFlow> {

        private final Map<AccountId, HouseholdLedger> ledgers;

        @Override
        public HouseholdFlow earned(AccountId account, Distributions.Earning earning, LocalDate date) {
            return HouseholdFlow.InvestmentIncome.builder()
                    .date(date)
                    .amount(earning.net())
                    .accountId(account)
                    .gross(earning.gross())
                    .withheld(earning.withheld())
                    .character(earning.character())
                    .build();
        }

        @Override
        public HouseholdFlow earnedUntaxed(AccountId account, Money amount, LocalDate date) {
            return HouseholdFlow.InvestmentIncome.of(date, amount, account, TaxCharacter.NON_TAXABLE);
        }

        /**
         * A return of capital past the cost base: only a fund's units and shares pay one, so it's on Schedule 3's line
         * 13200 with them, never on bonds'.
         */
        @Override
        public HouseholdFlow realized(AccountId account, Money gain, LocalDate date) {
            return HouseholdFlow.RealizedGain.builder()
                    .date(date)
                    .amount(gain)
                    .accountId(account)
                    .source(GainSource.RETURN_OF_CAPITAL)
                    .origin(FlowOrigin.MANDATORY)
                    .build();
        }

        @Override
        public List<HouseholdFlow> paidOut(AccountId from, AccountId to, Money amount, LocalDate date) {
            return List.of(
                    HouseholdFlow.Withdrawal.builder()
                            .date(date)
                            .amount(amount)
                            .fromAccountId(from)
                            .reason(HouseholdFlow.Reason.PAID_OUT)
                            .origin(FlowOrigin.MANDATORY)
                            .character(TaxCharacter.NON_TAXABLE)
                            .build(),
                    HouseholdFlow.Deposit.of(
                            date,
                            amount,
                            to,
                            HouseholdFlow.Reason.PAID_OUT,
                            FlowOrigin.MANDATORY,
                            getRequired(ledgers, to).account().depositCharacter()));
        }
    }
}
