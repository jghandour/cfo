package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.estate.EstateIncomeTaxRequest;
import com.jagsits.financial.estate.T3Schedule1Totals;
import com.jagsits.financial.estate.T3Step5;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.time.Year;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A trust's year: its T3, the estate income tax calculator's, and its cash.
 *
 * @param schedule1     its T3's Schedule 1 totals, the calculator's: its investments' capital gains distributed (their T3
 *                      slips) and, with them, its dispositions' as the capital property calculator gives its Schedule
 *                      1 lines 3 and 4 and a rollout's suspended loss released (s. 40(3.4)(b))
 * @param step5         its T3's Step 5, the calculator's: the instalments paid in the year (line 51) and the balance
 *                      owing or refund (line 78)
 * @param taxPaid       the cash the year paid of the T3 before's balance (its step5's line 78 less a loss carry-back's refund; a refund, negative), on
 *                      that return's balance-due day in this year
 * @param balanceDueDay this year's T3's, when its tax is paid
 * @param cash          at the year end, outside its investments: what it received less what it paid (without any
 *                      investments, its cash earns nothing in the plan)
 * @param investments   its investments' value at the year end (TrustInvestments)
 * @param suspendedLossesRealized a rollout's loss suspended (s. 40(3.4)(a)) and realized in the year, the trust's part
 *                      of it (s. 75(2)'s parts its contributors'), in its line 21; none when nil
 * @param request       the calculator's request its T3 is the answer to (Fill from plan's)
 * @param paidOut       what it paid out of its investments' income at the year end (TrustInvestments)
 * @param retypedOfContributors what s. 75(2) makes its contributors' of what its payers retyped from capital since
 *                      its payouts were decided (TrustPayouts.Decided.ofRetyped): their income no money comes with,
 *                      which the household's books get with the trusts' next round
 * @param warnings      what it paid dependants, which leaves the plan
 * @param investmentIncome what its investments earned from an account's holdings and paid each person, for s. 74.3's
 *                      weighing of the next round's dividends (TrustInvestmentIncome)
 * @param lossCarryBack the year's net capital loss carried back to the earlier T3s it refiles (T3A), by year, and
 *                      their tax refunded; none when nothing was
 * @param distributedCosts in its rollout's year, each beneficiary's cost of what it distributed them, by corporation
 *                      (s. 107(2)(b), (2.1)(b))
 */
@Builder(toBuilder = true)
public record TrustYear(
        @JsonIgnore TrustId trustId,
        Year year,
        GraduatedRateEstateTax tax,
        T3Schedule1Totals schedule1,
        T3Step5 step5,
        @Planner Money taxPaid,

        @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"balance-due day\"", name = "Balance-due day")
        DueDay balanceDueDay,

        @Planner @JsonIgnore Money openingCash,
        @Planner @JsonIgnore Money openingInvestments,
        @Planner Money cash,
        @Planner Money investments,

        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties") @Nullable
        Money suspendedLossesRealized,

        @JsonIgnore EstateIncomeTaxRequest request,
        @JsonIgnore List<TrustInvestments.Payout> paidOut,
        @JsonIgnore List<HouseholdFlow.DeemedIncome> attributedGains,
        @JsonIgnore List<HouseholdFlow.Scheduled> retypedOfContributors,
        @JsonIgnore List<Warning> warnings,
        @JsonIgnore TrustInvestmentIncome.ByTransferor investmentIncome,

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses") @Nullable
        LossCarryBack lossCarryBack,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "107(2)(b)",
                name = "Beneficiary's cost of the property distributed")
        @JsonIgnore
        Map<PersonId, Map<CorporationId, Money>> distributedCosts)
        implements Deflatable<TrustYear> {

    public TrustYear {
        requireNonNull(trustId);
        requireNonNull(year);
        requireNonNull(tax);
        requireNonNull(schedule1);
        requireNonNull(step5);
        requireNonNull(taxPaid);
        requireNonNull(balanceDueDay);
        requireNonNull(openingCash);
        requireNonNull(openingInvestments);
        requireNonNull(cash);
        requireNonNull(investments);
        requireNonNull(request);
        paidOut = List.copyOf(paidOut);
        attributedGains = List.copyOf(attributedGains);
        retypedOfContributors = List.copyOf(retypedOfContributors);
        warnings = List.copyOf(warnings);
        requireNonNull(investmentIncome);
        distributedCosts = Map.copyOf(distributedCosts);
    }

    @Override
    public TrustYear deflate(Factor inflationFactor) {
        return toBuilder()
                .tax(tax.deflate(inflationFactor))
                .schedule1(schedule1.deflate(inflationFactor))
                .step5(step5.deflate(inflationFactor))
                .taxPaid(taxPaid.deflate(inflationFactor))
                .openingCash(openingCash.deflate(inflationFactor))
                .openingInvestments(openingInvestments.deflate(inflationFactor))
                .cash(cash.deflate(inflationFactor))
                .investments(investments.deflate(inflationFactor))
                .suspendedLossesRealized(Deflatable.deflateNullable(suspendedLossesRealized, inflationFactor))
                .lossCarryBack(Deflatable.deflateNullable(lossCarryBack, inflationFactor))
                .build();
    }
}
