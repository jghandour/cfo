package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A year's summary amounts, nominal or in startDate dollars (real): what flowed (written flat beside the rest) and what
 * was held at year end. Spending paid by corporations is the part of spending not drawn from the household; sources say
 * where the year's money came from (fills' December 31 withdrawals among them); dividends are the household's by type;
 * tax withheld is at source (pay, RRSP and RRIF withdrawals), that from the start year's pays before the start
 * withheld before it and apart, as no money moved in the plan; pay overpayments are the CPP and EI pays deducted past
 * what the year's pay requires, which the return refunds with the tax withheld; instalments are a share of last year's
 * net tax owing, those due before the start (in its year) paid before it and apart, as no money moved in the plan; tax
 * settled is last year's balance paid on April 30 (refunds negative; in the last year, this year's); tax owing is the
 * year-end balance (negative: a refund due); cash is chequing (or plain household cash); account balances are the
 * accounts' closing balances; shareholder loans are what corporations owe the household (in its net worth), none when
 * there are no loans; owed to corporations is what the household owes them (DUE_FROM_SHAREHOLDER, off its net worth),
 * none without such accounts; in the last year, the workers benefit advance after the plan is the next January's
 * (ITA s. 122.72(1), (4)), on the year's line 41500 but paid after the plan, which the balance settled nets (none when
 * there's none).
 */
@Builder(toBuilder = true)
public record YearAmounts(
        @JsonUnwrapped FlowAmounts flows,
        @Planner Money spendingPaidByCorporations,
        FundingSources sources,
        Dividends dividends,
        @Planner Money taxWithheld,

        @Statute(act = Act.INCOME_TAX_ACT, section = "153(1)", name = "Withholding")
        Money taxWithheldBeforeStart,

        @Planner Money payrollDeductionsBeforeStart,

        @Planner Money payOverpayments,
        @Planner Money taxInstalments,

        @Statute(act = Act.INCOME_TAX_ACT, section = "156(1)", name = "Individuals' quarterly instalments")
        Money taxInstalmentsBeforeStart,

        @Planner Money taxSettled,
        @Planner Money taxOwing,
        @Planner Money cashBalance,
        @Planner Money accountBalances,
        NetWorth netWorth,
        @Planner @Nullable Money shareholderLoans,
        @Planner @Nullable Money owedToCorporations,
        @Planner @Nullable Money debts,
        @Planner @Nullable Money workersBenefitAdvanceAfterPlan)
        implements Deflatable<YearAmounts> {

    public YearAmounts {
        requireNonNull(flows);
        requireNonNull(spendingPaidByCorporations);
        requireNonNull(sources);
        requireNonNull(dividends);
        requireNonNull(taxWithheld);
        requireNonNull(taxWithheldBeforeStart);
        requireNonNull(payrollDeductionsBeforeStart);
        requireNonNull(payOverpayments);
        requireNonNull(taxInstalments);
        requireNonNull(taxInstalmentsBeforeStart);
        requireNonNull(taxSettled);
        requireNonNull(taxOwing);
        requireNonNull(cashBalance);
        requireNonNull(accountBalances);
        requireNonNull(netWorth);
    }

    @Override
    public YearAmounts deflate(Factor inflationFactor) {
        return toBuilder()
                .flows(flows.deflate(inflationFactor))
                .spendingPaidByCorporations(spendingPaidByCorporations.deflate(inflationFactor))
                .sources(sources.deflate(inflationFactor))
                .dividends(dividends.deflate(inflationFactor))
                .taxWithheld(taxWithheld.deflate(inflationFactor))
                .taxWithheldBeforeStart(taxWithheldBeforeStart.deflate(inflationFactor))
                .payrollDeductionsBeforeStart(payrollDeductionsBeforeStart.deflate(inflationFactor))
                .payOverpayments(payOverpayments.deflate(inflationFactor))
                .taxInstalments(taxInstalments.deflate(inflationFactor))
                .taxInstalmentsBeforeStart(taxInstalmentsBeforeStart.deflate(inflationFactor))
                .taxSettled(taxSettled.deflate(inflationFactor))
                .taxOwing(taxOwing.deflate(inflationFactor))
                .cashBalance(cashBalance.deflate(inflationFactor))
                .accountBalances(accountBalances.deflate(inflationFactor))
                .netWorth(netWorth.deflate(inflationFactor))
                .shareholderLoans(Deflatable.deflateNullable(shareholderLoans, inflationFactor))
                .owedToCorporations(Deflatable.deflateNullable(owedToCorporations, inflationFactor))
                .debts(Deflatable.deflateNullable(debts, inflationFactor))
                .workersBenefitAdvanceAfterPlan(
                        Deflatable.deflateNullable(workersBenefitAdvanceAfterPlan, inflationFactor))
                .build();
    }
}
