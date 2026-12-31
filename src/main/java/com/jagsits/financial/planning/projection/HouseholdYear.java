package com.jagsits.financial.planning.projection;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.personal.benefit.child.ChildBenefits;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCredits;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.planning.account.AccountYear;
import com.jagsits.financial.planning.budget.GroupTotals;
import com.jagsits.financial.planning.common.GiftCarryBack;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.household.funding.DividendSplit;
import com.jagsits.financial.planning.household.loan.SpousalLoanYear;
import com.jagsits.financial.planning.household.projector.BenefitOverpayments;
import com.jagsits.financial.planning.household.projector.PersonRoom;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The household's side of a projected year, beside its corporations'.
 *
 * @param corporatePaidByGroup the part of each group's expenses corporations pay, directly or reimbursed (only groups
 *                             with such expenses)
 * @param taxableBenefits      by person: corporation-paid spending that is a taxable benefit to them
 * @param deemedInterest       by person: interest the corporate attribution rule deems them to receive (s. 74.4(2), in
 *                             T1 line 12100)
 * @param lifeInsurance        premiums and death benefit paid (policies with neither are left out)
 * @param corporateFunding     by corporation: the dividends it paid the household, by type: declared, top-ups and on
 *                             a payment's behalf
 * @param dividends            by person: dividends received by type and payer (people who received none are left out)
 * @param properties           value on December 31 (not in netWorth)
 * @param provinces            each living taxpayer's province of residence (on December 31)
 * @param incomeBands          each living taxpayer's taxable income targets that apply in the year (none: left out)
 * @param overpayments         by person: a rework's overpayment of the benefits paid on the year it reassessed, as
 *                             the notice of redetermination shows it, each benefit's (ITA s. 160.1(1); each
 *                             province's own), owed with the next balance (none: left out)
 * @param lossCarryBacks       by person: the year's losses carried back to earlier returns and the tax they give back,
 *                             as they stand now (none: left out)
 * @param lossCarryBackRefundRepaid by person: of the refund those losses first gave (paid with the year's balance),
 *                             what a rework since took back (the next January's, a loss found smaller), the years
 *                             they went to reassessed again: in a later year's reassessedTax (none: left out)
 * @param giftCarryBacks       by person: their final return's gifts of the year carried back to the year before and
 *                             the tax that gives back, paid with the final return's balance (none: left out)
 * @param spousalLoans         by loan id: each active direct spousal prescribed-rate loan's balance, accrued interest
 *                             settled, and s. 74.5(2) qualification for the year (none: left out)
 * @param dependants           by dependant id: each dependant's rolled-up accounts, flows, and tax for the year (none:
 *                             left out)
 */
@Builder(toBuilder = true)
public record HouseholdYear(
        @Planner @Nullable NominalAndReal<Map<IncomeId, Money>> income,
        Map<PersonId, NominalAndReal<GovernmentPensions>> governmentPensions,
        @Nullable Map<PersonId, NominalAndReal<ChildBenefits>> childBenefits,
        @Nullable Map<PersonId, NominalAndReal<SalesTaxCredits>> salesTaxCredits,
        @Nullable Map<PersonId, NominalAndReal<BenefitOverpayments>> overpayments,
        @Planner @Nullable NominalAndReal<Map<ExpenseId, Money>> spending,
        @Nullable NominalAndReal<GroupTotals> spendingByGroup,
        @Nullable NominalAndReal<GroupTotals> corporatePaidByGroup,

        @Statute(act = Act.INCOME_TAX_ACT, section = "6(1)(a)", name = "Value of benefits")
        @Statute(act = Act.INCOME_TAX_ACT, section = "15(1)", name = "Benefit conferred on shareholder")
        @Nullable
        NominalAndReal<Map<PersonId, Money>> taxableBenefits,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(2)", name = "Transfers and loans to corporations") @Nullable
        NominalAndReal<Map<PersonId, Money>> deemedInterest,

        Map<PolicyId, NominalAndReal<LifeInsuranceYear>> lifeInsurance,
        @Planner @Nullable NominalAndReal<Map<TransferId, Money>> transfers,
        @Nullable NominalAndReal<GroupTotals> transfersByGroup,
        Map<AccountId, NominalAndReal<AccountYear>> accounts,
        Map<PersonId, NominalAndReal<PersonRoom>> contributionRoom,
        Map<PersonId, NominalAndReal<PersonalTax>> taxes,
        @Nullable Map<PersonId, NominalAndReal<PersonalTax>> dependantTaxes,
        Map<CorporationId, NominalAndReal<DividendSplit>> corporateFunding,
        @Nullable Map<PersonId, NominalAndReal<PersonDividends>> dividends,
        @Planner @Nullable NominalAndReal<Map<PropertyId, Money>> properties,
        @Planner @Nullable Map<DebtId, NominalAndReal<DebtYear>> debts,
        @Nullable Map<PersonId, Province> provinces,
        @Nullable Map<PersonId, NominalAndReal<IncomeBand>> incomeBands,
        @Nullable Map<PersonId, NominalAndReal<LossCarryBack>> lossCarryBacks,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "152(6)(c)",
                name = "Reassessment where certain deductions claimed")
        @Nullable
        NominalAndReal<Map<PersonId, Money>> lossCarryBackRefundRepaid,

        @Nullable Map<PersonId, NominalAndReal<GiftCarryBack>> giftCarryBacks,

        @Nullable Map<SpousalLoanId, NominalAndReal<SpousalLoanYear>> spousalLoans,
        @Nullable Map<PersonId, NominalAndReal<DependantYear>> dependants,

        @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(7)", name = "Educational assistance payments in income")
        @JsonIgnore
        Map<PersonId, Money> respEap,

        @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(7.1)", name = "Accumulated income payments in income")
        @JsonIgnore
        Map<PersonId, Money> respAip) {

    public HouseholdYear {
        governmentPensions = Maps.copyOf(governmentPensions);
        childBenefits = childBenefits == null ? null : Maps.copyOf(childBenefits);
        salesTaxCredits = salesTaxCredits == null ? null : Maps.copyOf(salesTaxCredits);
        overpayments = overpayments == null ? null : Maps.copyOf(overpayments);
        lifeInsurance = Maps.copyOf(lifeInsurance);
        accounts = Maps.copyOf(accounts);
        contributionRoom = Maps.copyOf(contributionRoom);
        taxes = Maps.copyOf(taxes);
        dependantTaxes = dependantTaxes == null ? null : Maps.copyOf(dependantTaxes);
        corporateFunding = Maps.copyOf(corporateFunding);
        dividends = dividends == null ? null : Maps.copyOf(dividends);
        debts = debts == null ? null : Maps.copyOf(debts);
        provinces = provinces == null ? null : Maps.copyOf(provinces);
        incomeBands = incomeBands == null ? null : Maps.copyOf(incomeBands);
        lossCarryBacks = lossCarryBacks == null ? null : Maps.copyOf(lossCarryBacks);
        giftCarryBacks = giftCarryBacks == null ? null : Maps.copyOf(giftCarryBacks);
        spousalLoans = spousalLoans == null ? null : Maps.copyOf(spousalLoans);
        dependants = dependants == null ? null : Maps.copyOf(dependants);
        respEap = respEap == null ? Map.of() : Map.copyOf(respEap);
        respAip = respAip == null ? Map.of() : Map.copyOf(respAip);
    }
}
