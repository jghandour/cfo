package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import lombok.Builder;

/**
 * One dependant's accounts, flows, and tax rolled up for a single projected year.
 *
 * @param opening            opening balance across accounts owned by the dependant
 * @param cash               closing balance of cash accounts owned by the dependant
 * @param registered         closing balance of registered accounts owned by the dependant
 * @param nonRegistered      closing balance of non-registered / in-trust accounts owned by the dependant
 * @param closing            total closing balance across accounts owned by the dependant
 * @param deposits           deposits, gifts, and transfers into accounts owned by the dependant
 * @param withdrawals        withdrawals from accounts owned by the dependant
 * @param growth             investment growth across accounts owned by the dependant
 * @param accountIncome      interest and distributions earned inside accounts owned by the dependant
 * @param dividends          corporate and entered dividends received by the dependant
 * @param trustDistributions trust income payouts allocated to the dependant
 * @param income             total income on the dependant's return for the year
 * @param tax                total tax payable on the dependant's return for the year
 */
@Builder(toBuilder = true)
public record DependantYear(
        @Planner Money opening,
        @Planner Money cash,
        @Planner Money registered,
        @Planner Money nonRegistered,
        @Planner Money closing,
        @Planner Money deposits,
        @Planner Money withdrawals,
        @Planner Money growth,
        @Planner Money accountIncome,
        @Planner Money dividends,
        @Planner Money trustDistributions,
        @Planner Money income,
        @Planner Money tax)
        implements Deflatable<DependantYear> {

    public DependantYear {
        requireNonNull(opening);
        requireNonNull(cash);
        requireNonNull(registered);
        requireNonNull(nonRegistered);
        requireNonNull(closing);
        requireNonNull(deposits);
        requireNonNull(withdrawals);
        requireNonNull(growth);
        requireNonNull(accountIncome);
        requireNonNull(dividends);
        requireNonNull(trustDistributions);
        requireNonNull(income);
        requireNonNull(tax);
    }

    /** Combined dividends and trust distributions received by the dependant in the year. */
    @JsonProperty
    @Planner
    public Money totalDistributions() {
        return dividends.plus(trustDistributions);
    }

    @Override
    public DependantYear deflate(Factor inflationFactor) {
        return DependantYear.builder()
                .opening(opening.deflate(inflationFactor))
                .cash(cash.deflate(inflationFactor))
                .registered(registered.deflate(inflationFactor))
                .nonRegistered(nonRegistered.deflate(inflationFactor))
                .closing(closing.deflate(inflationFactor))
                .deposits(deposits.deflate(inflationFactor))
                .withdrawals(withdrawals.deflate(inflationFactor))
                .growth(growth.deflate(inflationFactor))
                .accountIncome(accountIncome.deflate(inflationFactor))
                .dividends(dividends.deflate(inflationFactor))
                .trustDistributions(trustDistributions.deflate(inflationFactor))
                .income(income.deflate(inflationFactor))
                .tax(tax.deflate(inflationFactor))
                .build();
    }
}
