package com.jagsits.financial.planning.optimization;

import static java.util.Comparator.comparingInt;

import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.*;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * The household's sources for a shortfall (drawdown.sources) in another order: a group of them (or of corporations'
 * pools) moved to the front or the back, the rest as the plan lists them, the cash-flow account first. Each order
 * offered is its rule and the sources it makes, so a page applies it as it is.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class SourceOrder implements DecisionVariable {

    @NotEmpty
    List<@NotNull @Valid Order> orders;

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Order {

        @NotNull
        Rule rule;

        @NotEmpty
        @Builder.Default
        List<@NotNull @Valid FundingEntry> sources = List.of();
    }

    public enum Rule {
        CORPORATIONS_FIRST(Group.CORPORATION, true),
        CORPORATIONS_LAST(Group.CORPORATION, false),
        NON_REGISTERED_FIRST(Group.NON_REGISTERED, true),
        REGISTERED_FIRST(Group.REGISTERED, true),
        TAX_FREE_LAST(Group.TAX_FREE, false),
        BORROWING_FIRST(Group.BORROWING, true),
        BORROWING_LAST(Group.BORROWING, false),
        WITHOUT_BORROWING(Group.BORROWING, false),
        CAPITAL_DIVIDENDS_FIRST(Set.of(DividendPool.CAPITAL_DIVIDEND_ACCOUNT), true),
        RDTOH_RECOVERY_FIRST(Set.of(DividendPool.ERDTOH, DividendPool.NERDTOH), true);

        private final @Nullable Group group;

        @SuppressWarnings("ImmutableEnumChecker") // always a Set.of, so immutable
        private final Set<DividendPool> pools;

        private final boolean first;

        Rule(Group group, boolean first) {
            this.group = group;
            this.pools = Set.of();
            this.first = first;
        }

        Rule(Set<DividendPool> pools, boolean first) {
            this.group = null;
            this.pools = pools;
            this.first = first;
        }

        List<FundingEntry> reorder(List<FundingEntry> sources, ProjectionRequest plan) {
            if (this == WITHOUT_BORROWING) {
                return sources.stream()
                        .filter(s -> !(s instanceof FundingEntry.Debt))
                        .toList();
            }
            return sources.stream()
                    .sorted(comparingInt(
                            s -> Group.of(s, plan) == Group.CASH_FLOW ? 0 : moves(s, plan) ? (first ? 1 : 3) : 2))
                    .toList();
        }

        private boolean moves(FundingEntry source, ProjectionRequest plan) {
            return group != null
                    ? Group.of(source, plan) == group
                    : switch (source) {
                        case FundingEntry.Account _, FundingEntry.Debt _ -> false;
                        case FundingEntry.Dividends dividends -> pools.contains(dividends.getPool());
                    };
        }
    }

    static List<FundingEntry> inGroups(List<FundingEntry> sources, ProjectionRequest plan, List<Group> order) {
        return sources.stream()
                .sorted(comparingInt(s -> {
                    var of = Group.of(s, plan);
                    return of == Group.CASH_FLOW ? -1 : order.indexOf(of);
                }))
                .toList();
    }

    /**
     * What a source is to tax: a corporation (taxable dividends), a non-registered account or cash (only its growth
     * taxed), a registered one (each withdrawal income), or a tax-free one (a TFSA, a loan repaid).
     */
    enum Group {
        CASH_FLOW,
        BORROWING,
        CORPORATION,
        NON_REGISTERED,
        REGISTERED,
        TAX_FREE;

        static Group of(FundingEntry source, ProjectionRequest plan) {
            return switch (source) {
                case FundingEntry.Dividends _ -> CORPORATION;
                case FundingEntry.Debt _ -> BORROWING;
                case FundingEntry.Account account
                when plan.findCashFlowAccount()
                        .filter(a -> a.getId().equals(account.getAccountId()))
                        .isPresent() -> CASH_FLOW;
                // A shareholder loan, the corporation's account: with the corporations.
                case FundingEntry.Account account ->
                    plan.getAccounts().stream()
                            .filter(a -> a.getId().equals(account.getAccountId()))
                            .findFirst()
                            .map(a -> a.taxedOnWithdrawal()
                                    ? REGISTERED
                                    : a.taxesGains() || a.paysInterest() ? NON_REGISTERED : TAX_FREE)
                            .orElse(CORPORATION);
            };
        }
    }

    @Override
    public int size() {
        return orders.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withDrawdown(
                        plan.getDrawdown().withSources(orders.get(choice - 1).getSources())))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withOrders(choice == 0 ? List.of() : List.of(orders.get(choice - 1)));
    }

    static Optional<Offer> open(ProjectionRequest plan) {
        return plan.getDrawdown().findSources().flatMap(sources -> {
            var seen = new HashSet<>(List.of(sources));
            var orders = Arrays.stream(Rule.values())
                    .map(r -> Order.builder()
                            .rule(r)
                            .sources(r.reorder(sources, plan))
                            .build())
                    .filter(o -> seen.add(o.getSources()))
                    .toList();
            return orders.isEmpty()
                    ? Optional.empty()
                    : Optional.of(Offer.builder()
                            .values(SourceOrder.builder().orders(orders).build())
                            .own(SourceOrder.builder().orders(List.of()).build())
                            .build());
        });
    }
}
