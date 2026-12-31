package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What flowed in a year, as opposed to what was held at its end: a year reports these beside its balances, and the
 * plan's totals are the years' added up. Income is gross (CPP and OAS in it); payroll deductions are CPP and EI taken
 * from pay; transfers what actually reached accounts; withdrawals what other accounts paid when a payment's account ran
 * short; probate what the survivor paid on a first death's estate; charitableGiftsByWill what its will gave charities,
 * paid out of what passes to the survivor (empty where none; the last death's come off the after-tax estate); shortfall
 * what nothing could pay; corporate tax is after dividend refunds, all corporations. The tax on the last death's
 * private-company shares (sharesFinalReturnTax and sharesEstateTax, as the estate's) and on real estate at a death
 * (realEstateFinalReturnTax) isn't paid from the accounts: the estate owes it after the death, out of what the shares
 * pay or the property sells for; so is reassessedTax, what reworking earlier returns for a superficial loss found since
 * adds to their tax, in the year it's assessed (paid with the next balance, with the workers benefit it takes away, or
 * owed by the estate after the last year). corporateTax is the corporations' returns as filed; corporateReassessedTax
 * what reworking them since added, in the year it's assessed (paid with that year's balance). trustTax is the plan's
 * trusts' T3s for the year (line 50), paid from their own cash on the next year's balance-due day.
 */
@Builder(toBuilder = true)
public record FlowAmounts(
        @Planner Money income,
        GovernmentPensions governmentPensions,
        @Planner Money childBenefits,
        @Planner Money salesTaxCredits,
        @Planner Money payrollDeductions,
        @Planner Money spending,
        @Planner Money transfers,
        @Planner Money withdrawals,
        @Planner Money personalTax,
        @Planner Money probate,
        @Planner @Nullable Money charitableGiftsByWill,
        @Planner Money shortfall,
        @Planner Money corporateTax,
        @Planner Money sharesFinalReturnTax,
        @Planner Money sharesEstateTax,
        @Planner Money realEstateFinalReturnTax,
        @Planner Money reassessedTax,
        @Planner Money corporateReassessedTax,
        @Planner Money trustTax,
        @Planner @Nullable Money estateTax)
        implements Deflatable<FlowAmounts> {

    static final FlowAmounts NONE = FlowAmounts.builder()
            .income(Money.ZERO)
            .governmentPensions(GovernmentPensions.NONE)
            .childBenefits(Money.ZERO)
            .salesTaxCredits(Money.ZERO)
            .payrollDeductions(Money.ZERO)
            .spending(Money.ZERO)
            .transfers(Money.ZERO)
            .withdrawals(Money.ZERO)
            .personalTax(Money.ZERO)
            .probate(Money.ZERO)
            .shortfall(Money.ZERO)
            .corporateTax(Money.ZERO)
            .sharesFinalReturnTax(Money.ZERO)
            .sharesEstateTax(Money.ZERO)
            .realEstateFinalReturnTax(Money.ZERO)
            .reassessedTax(Money.ZERO)
            .corporateReassessedTax(Money.ZERO)
            .trustTax(Money.ZERO)
            .build();

    public FlowAmounts {
        requireNonNull(income);
        requireNonNull(governmentPensions);
        requireNonNull(childBenefits);
        requireNonNull(salesTaxCredits);
        requireNonNull(payrollDeductions);
        requireNonNull(spending);
        requireNonNull(transfers);
        requireNonNull(withdrawals);
        requireNonNull(personalTax);
        requireNonNull(probate);
        requireNonNull(shortfall);
        requireNonNull(corporateTax);
        requireNonNull(sharesFinalReturnTax);
        requireNonNull(sharesEstateTax);
        requireNonNull(realEstateFinalReturnTax);
        requireNonNull(reassessedTax);
        requireNonNull(corporateReassessedTax);
        requireNonNull(trustTax);
    }

    /** The last estate's probate isn't a flow: it comes off the after-tax estate. */
    public Money totalTax() {
        return personalTax
                .plus(corporateTax)
                .plus(probate)
                .plus(sharesFinalReturnTax)
                .plus(sharesEstateTax)
                .plus(realEstateFinalReturnTax)
                .plus(reassessedTax)
                .plus(corporateReassessedTax)
                .plus(trustTax)
                .plus(estateTax == null ? Money.ZERO : estateTax);
    }

    FlowAmounts plus(FlowAmounts other) {
        return FlowAmounts.builder()
                .income(income.plus(other.income))
                .governmentPensions(governmentPensions.plus(other.governmentPensions))
                .childBenefits(childBenefits.plus(other.childBenefits))
                .salesTaxCredits(salesTaxCredits.plus(other.salesTaxCredits))
                .payrollDeductions(payrollDeductions.plus(other.payrollDeductions))
                .spending(spending.plus(other.spending))
                .transfers(transfers.plus(other.transfers))
                .withdrawals(withdrawals.plus(other.withdrawals))
                .personalTax(personalTax.plus(other.personalTax))
                .probate(probate.plus(other.probate))
                .charitableGiftsByWill(
                        charitableGiftsByWill == null
                                ? other.charitableGiftsByWill
                                : other.charitableGiftsByWill == null
                                        ? charitableGiftsByWill
                                        : charitableGiftsByWill.plus(other.charitableGiftsByWill))
                .shortfall(shortfall.plus(other.shortfall))
                .corporateTax(corporateTax.plus(other.corporateTax))
                .sharesFinalReturnTax(sharesFinalReturnTax.plus(other.sharesFinalReturnTax))
                .sharesEstateTax(sharesEstateTax.plus(other.sharesEstateTax))
                .realEstateFinalReturnTax(realEstateFinalReturnTax.plus(other.realEstateFinalReturnTax))
                .reassessedTax(reassessedTax.plus(other.reassessedTax))
                .corporateReassessedTax(corporateReassessedTax.plus(other.corporateReassessedTax))
                .trustTax(trustTax.plus(other.trustTax))
                .estateTax(
                        estateTax == null
                                ? other.estateTax
                                : other.estateTax == null ? estateTax : estateTax.plus(other.estateTax))
                .build();
    }

    @Override
    public FlowAmounts deflate(Factor inflationFactor) {
        return FlowAmounts.builder()
                .income(income.deflate(inflationFactor))
                .governmentPensions(governmentPensions.deflate(inflationFactor))
                .childBenefits(childBenefits.deflate(inflationFactor))
                .salesTaxCredits(salesTaxCredits.deflate(inflationFactor))
                .payrollDeductions(payrollDeductions.deflate(inflationFactor))
                .spending(spending.deflate(inflationFactor))
                .transfers(transfers.deflate(inflationFactor))
                .withdrawals(withdrawals.deflate(inflationFactor))
                .personalTax(personalTax.deflate(inflationFactor))
                .probate(probate.deflate(inflationFactor))
                .charitableGiftsByWill(Deflatable.deflateNullable(charitableGiftsByWill, inflationFactor))
                .shortfall(shortfall.deflate(inflationFactor))
                .corporateTax(corporateTax.deflate(inflationFactor))
                .sharesFinalReturnTax(sharesFinalReturnTax.deflate(inflationFactor))
                .sharesEstateTax(sharesEstateTax.deflate(inflationFactor))
                .realEstateFinalReturnTax(realEstateFinalReturnTax.deflate(inflationFactor))
                .reassessedTax(reassessedTax.deflate(inflationFactor))
                .corporateReassessedTax(corporateReassessedTax.deflate(inflationFactor))
                .trustTax(trustTax.deflate(inflationFactor))
                .estateTax(Deflatable.deflateNullable(estateTax, inflationFactor))
                .build();
    }
}
