package com.jagsits.financial.planning.account;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.investment.AccountEarnings;
import com.jagsits.financial.planning.investment.Portfolio;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * closing = opening + deposits + income − withdrawals + growth. Its type is RRIF, SPOUSAL_RRIF or LIF once converted.
 * Income is what it earned (a cash account's interest, its holdings' distributions net of foreign tax); withdrawals
 * include a forced one, sales and distributions paid out; growth is its return less the income. The rest is zero (left
 * out of the response) or, where an account has none, empty.
 */
@Builder(toBuilder = true)
@With
public record AccountYear(
        AccountType type,
        @Planner Money opening,
        @Planner Money deposits,
        @Planner Money income,
        @Planner Money withdrawals,
        @Planner Money growth,
        @Planner Money closing,
        @Planner @Nullable Money adjustedCostBase,

        @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain") @Nullable
        Money realizedGain,

        @Planner Money harvestedGain,
        @Planner Money harvestedLoss,
        @Planner Money rebalancedGain,
        @Planner Money capitalGainDistributions,
        Map<InvestmentId, Portfolio.Holding> investments,
        @Nullable Personal personal)
        implements Deflatable<AccountYear> {

    public AccountYear {
        requireNonNull(type);
        requireNonNull(opening);
        requireNonNull(deposits);
        requireNonNull(income);
        requireNonNull(withdrawals);
        requireNonNull(growth);
        requireNonNull(closing);
        requireNonNull(harvestedGain);
        requireNonNull(harvestedLoss);
        requireNonNull(rebalancedGain);
        requireNonNull(capitalGainDistributions);
        investments = unmodifiableMap(new LinkedHashMap<>(investments));
    }

    /**
     * Growth is the rest of the change. A year's negative income (rounding dust on an overdrawn balance) is a loss in
     * value, not income.
     */
    public static AccountYearBuilder of(
            AccountLedger ledger, Money deposits, Money withdrawals, AccountEarnings earnings) {
        var account = ledger.account();
        var id = account.getId();
        Money opening = ledger.opening();
        Money closing = ledger.balance();
        Money income = earnings.received(id).atLeastZero();
        boolean gains = account.taxesGains();
        return builder()
                .type(account.getType())
                .opening(opening)
                .deposits(deposits)
                .income(income)
                .withdrawals(withdrawals)
                .growth(closing.minus(opening).minus(deposits).minus(income).plus(withdrawals))
                .closing(closing)
                .adjustedCostBase(gains ? ledger.portfolio().costBase() : null)
                .realizedGain(
                        gains
                                ? earnings.realized(id, GainSource.SALE)
                                        .plus(earnings.realized(id, GainSource.RETURN_OF_CAPITAL))
                                : null)
                .harvestedGain(earnings.realized(id, GainSource.ON_PURPOSE))
                .harvestedLoss(earnings.realized(id, GainSource.LOSS_HARVESTED).negate())
                .rebalancedGain(earnings.realized(id, GainSource.REBALANCED))
                .capitalGainDistributions(earnings.income(id).capitalGains())
                .investments(Map.of());
    }

    /** On its owner's side (where each jurisdiction's rules can be named); none for a corporation's. */
    public interface Personal extends Deflatable<Personal> {

        @JsonProperty
        @Nullable
        Money minimumWithdrawal();

        @JsonProperty
        @Nullable
        Money forcedWithdrawal();

        @JsonProperty
        @Nullable
        List<DatePeriod> lockedPeriods();

        @JsonProperty
        @Nullable
        Money maximumWithdrawal();

        @JsonProperty
        Money unlocked();

        @JsonProperty
        Money transferredDirectly();

        @JsonProperty
        Money rolledOverAtDeath();

        @JsonProperty
        Money taxedAtDeath();

        @JsonProperty
        Money gainAtDeath();
    }

    @Override
    public AccountYear deflate(Factor inflationFactor) {
        return toBuilder()
                .opening(opening.deflate(inflationFactor))
                .deposits(deposits.deflate(inflationFactor))
                .income(income.deflate(inflationFactor))
                .withdrawals(withdrawals.deflate(inflationFactor))
                .growth(growth.deflate(inflationFactor))
                .closing(closing.deflate(inflationFactor))
                .adjustedCostBase(Deflatable.deflateNullable(adjustedCostBase, inflationFactor))
                .realizedGain(Deflatable.deflateNullable(realizedGain, inflationFactor))
                .harvestedGain(harvestedGain.deflate(inflationFactor))
                .harvestedLoss(harvestedLoss.deflate(inflationFactor))
                .rebalancedGain(rebalancedGain.deflate(inflationFactor))
                .capitalGainDistributions(capitalGainDistributions.deflate(inflationFactor))
                .investments(requireNonNull(Deflatable.deflateEach(investments, inflationFactor)))
                .personal(Deflatable.deflateNullable(personal, inflationFactor))
                .build();
    }
}
