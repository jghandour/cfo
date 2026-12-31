package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.corporate.tax.RdtohRecovery;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.funding.DividendCapacity.Tranche;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * The GRIP is shared by its own pool and the dividends that recover the ERDTOH, and a pool listed again gets nothing.
 * Whatever fits no tranche is non-eligible.
 */
@RequiredArgsConstructor
final class DividendTranches {

    private final Balances balances;
    private final Set<DividendPool> taken = EnumSet.noneOf(DividendPool.class);
    private Money eligible = Money.ZERO;

    Tranche next(DividendPool pool, int run) {
        var tranche = taken.add(pool) ? tranche(pool) : Tranche.of(pool.type(), Money.ZERO);
        if (pool.type() == DividendType.ELIGIBLE) {
            eligible = eligible.plus(tranche.amount());
        }
        return tranche.toBuilder().run(run).build();
    }

    private Tranche tranche(DividendPool pool) {
        Money grip = balances.grip().minus(eligible).atLeastZero();
        return switch (pool) {
            case CAPITAL_DIVIDEND_ACCOUNT -> balances.capital();
            case GENERAL_RATE_INCOME_POOL -> Tranche.of(DividendType.ELIGIBLE, grip);
            case ERDTOH ->
                Tranche.of(
                        DividendType.ELIGIBLE,
                        grip.min(balances.recovery().eligible()).atLeastZero());
            case NERDTOH ->
                Tranche.of(
                        DividendType.NON_ELIGIBLE,
                        balances.recovery().nonEligible().atLeastZero());
            case NON_ELIGIBLE -> Tranche.of(DividendType.NON_ELIGIBLE, balances.assets());
        };
    }

    /**
     * No CDA: the capital tranche, the net assets, the GRIP and the RDTOH's recovery (the calculator's, not the
     * accounts').
     *
     * @param grip     the GRIP at the year's end, before the year's eligible dividends, which they're measured against
     *     (s. 89(1) "excessive eligible dividend designation" (a) B; PoolAdditions)
     * @param recovery the taxable dividends that recover each RDTOH at the year's end (s. 129(1)(a)), the calculator's
     *     (CorporateTaxRules)
     */
    @Builder(toBuilder = true)
    record Balances(Money assets, Tranche capital, Money grip, RdtohRecovery recovery) {

        Balances {
            requireNonNull(assets);
            requireNonNull(capital);
            requireNonNull(grip);
            requireNonNull(recovery);
        }

        /** A dividend recovering the RDTOH leaves that much less to recover; the GRIP pays its own and the ERDTOH's. */
        Balances less(PoolDividends dividends) {
            Money cda = dividends.taken(DividendPool.CAPITAL_DIVIDEND_ACCOUNT);
            Money erdtoh = dividends.taken(DividendPool.ERDTOH);
            return toBuilder()
                    .assets(assets.minus(dividends.total()))
                    .capital(capital.toBuilder()
                            .amount(capital.amount().minus(cda).atLeastZero())
                            .build())
                    .grip(grip.minus(dividends.taken(DividendPool.GENERAL_RATE_INCOME_POOL))
                            .minus(erdtoh)
                            .atLeastZero())
                    .recovery(recovery.toBuilder()
                            .eligible(recovery.eligible().minus(erdtoh))
                            .nonEligible(recovery.nonEligible().minus(dividends.taken(DividendPool.NERDTOH)))
                            .build())
                    .build();
        }

        /**
         * Less the year's declared dividends: an eligible dividend's part elected non-eligible takes the GRIP as an
         * eligible one does, the designation made (s. 89(1) "excessive eligible dividend designation" (a); the election
         * deems the excess a separate dividend, s. 185.1(2)(b)).
         */
        Balances lessDeclared(List<CorporateFlow.Scheduled> declared) {
            Money eligible = declaredOf(declared, DividendType.ELIGIBLE);
            Money capitalDividends = declaredOf(declared, DividendType.CAPITAL);
            Money total = declared.stream().map(CorporateFlow::amount).collect(Money.summing());
            return toBuilder()
                    .assets(assets.minus(total))
                    .capital(capital.toBuilder()
                            .amount(capital.amount().minus(capitalDividends).atLeastZero())
                            .build())
                    .grip(grip.minus(eligible).atLeastZero())
                    .build();
        }

        private static Money declaredOf(List<CorporateFlow.Scheduled> declared, DividendType type) {
            return declared.stream()
                    .filter(f -> f.character().getDividendType() == type
                            || (type == DividendType.ELIGIBLE && f instanceof CorporateFlow.Dividend d && d.elected()))
                    .map(CorporateFlow::amount)
                    .collect(Money.summing());
        }
    }
}
