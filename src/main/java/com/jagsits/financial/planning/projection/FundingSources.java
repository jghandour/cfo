package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * Where a year's money came from (nominal).
 *
 * @param income             salary, dividends and other income, gross (CPP and OAS excluded)
 * @param governmentPensions CPP, OAS and GIS
 * @param childBenefits      the Canada child benefit (with the child disability benefit) and the province's
 * @param salesTaxCredits    the Canada Groceries and Essentials Benefit and the province's sales tax credit
 * @param accountWithdrawals drawn from accounts to cover shortfalls (gross of withholding)
 * @param corporateFunding   dividends corporations paid on a payment's behalf (the funding order); declared ones are
 *                           income, top-ups planned withdrawals
 * @param plannedWithdrawals withdrawn by fill rules on December 31
 * @param requiredWithdrawals withdrawn by the accounts' own rules: RRIF and LIF minimums, LIF maximums, locked-in small
 *                           balances, distributions paid out
 * @param shareholderLoanRepayments shareholder loans corporations repaid: scheduled, drawn on demand for a payment,
 *                           called at a death
 * @param taxRefunds         personal tax refunded: last year's balance, a final return's, a loss carried back
 * @param deathBenefits      life insurance death benefits paid to the household
 * @param borrowing          drawn from revolving household credit facilities (LOC, PLOC, HELOC) to cover shortfalls;
 *                           omitted when none
 */
@With
@Builder(toBuilder = true)
record FundingSources(
        @Planner Money income,
        @Planner Money governmentPensions,
        @Planner Money childBenefits,
        @Planner Money salesTaxCredits,
        @Planner Money accountWithdrawals,
        @Planner Money corporateFunding,
        @Planner Money plannedWithdrawals,
        @Planner Money requiredWithdrawals,
        @Planner Money shareholderLoanRepayments,
        @Planner Money taxRefunds,
        @Planner Money deathBenefits,
        @Planner @Nullable Money borrowing) {

    FundingSources {
        requireNonNull(income);
        requireNonNull(governmentPensions);
        requireNonNull(childBenefits);
        requireNonNull(salesTaxCredits);
        requireNonNull(accountWithdrawals);
        requireNonNull(corporateFunding);
        requireNonNull(plannedWithdrawals);
        requireNonNull(requiredWithdrawals);
        requireNonNull(shareholderLoanRepayments);
        requireNonNull(taxRefunds);
        requireNonNull(deathBenefits);
    }

    FundingSources deflate(Factor inflationFactor) {
        return FundingSources.builder()
                .income(income.deflate(inflationFactor))
                .governmentPensions(governmentPensions.deflate(inflationFactor))
                .childBenefits(childBenefits.deflate(inflationFactor))
                .salesTaxCredits(salesTaxCredits.deflate(inflationFactor))
                .accountWithdrawals(accountWithdrawals.deflate(inflationFactor))
                .corporateFunding(corporateFunding.deflate(inflationFactor))
                .plannedWithdrawals(plannedWithdrawals.deflate(inflationFactor))
                .requiredWithdrawals(requiredWithdrawals.deflate(inflationFactor))
                .shareholderLoanRepayments(shareholderLoanRepayments.deflate(inflationFactor))
                .taxRefunds(taxRefunds.deflate(inflationFactor))
                .deathBenefits(deathBenefits.deflate(inflationFactor))
                .borrowing(borrowing == null ? null : borrowing.deflate(inflationFactor))
                .build();
    }
}
