package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.cpp.CppEstimateRequest;
import com.jagsits.financial.personal.benefit.oas.OasOneStartResponse;
import com.jagsits.financial.planning.budget.BudgetProjector.BudgetYear;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.projector.CorporatePlan;
import com.jagsits.financial.planning.household.business.BusinessYears;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * @param plan                  with the incomes its class dividends pay
 * @param tosiFreeThroughTrusts as tosiFree, for what trusts pay their beneficiaries out of the corporations' dividends
 *                              (Tosi.freeThroughTrusts); none without a trust
 * @param cppPensions personId → their CPP request as the plan has it (CppRequests' cppPension), for each
 *                    person with CPP
 * @param oasPensions personId → their OAS pension on the plan's start, with its schedule (OasRequests'
 *                    oasPension), for each person with OAS
 */
@Builder(toBuilder = true)
record PlanBasis(
        DatedPlan plan,
        List<BudgetYear> budgetYears,
        ClassDividendPayouts payouts,
        LifeInsuranceFlows lifeInsurance,
        ShareholderDebtFlows debts,
        DebtFlows householdDebts,
        Map<CorporationId, TosiFree> tosiFree,
        Map<CorporationId, TosiFree> tosiFreeThroughTrusts,
        Associations associations,
        Map<PersonId, CppEstimateRequest> cppPensions,
        Map<PersonId, OasOneStartResponse> oasPensions,
        DependantIncomes dependantIncomes,
        BusinessYears businessYears,
        @Nullable BiFunction<CorporationId, TaxYear, HstMethod.AssociateSupply> extraHstAssociates) {

    PlanBasis {
        requireNonNull(plan);
        budgetYears = List.copyOf(budgetYears);
        requireNonNull(payouts);
        requireNonNull(lifeInsurance);
        requireNonNull(debts);
        requireNonNull(householdDebts);
        tosiFree = unmodifiableMap(new LinkedHashMap<>(tosiFree));
        tosiFreeThroughTrusts = unmodifiableMap(new LinkedHashMap<>(tosiFreeThroughTrusts));
        requireNonNull(associations);
        cppPensions = unmodifiableMap(new LinkedHashMap<>(cppPensions));
        oasPensions = unmodifiableMap(new LinkedHashMap<>(oasPensions));
        requireNonNull(dependantIncomes);
        businessYears = businessYears == null ? BusinessYears.NONE : businessYears;
        extraHstAssociates = extraHstAssociates == null ? CorporatePlan.NO_EXTRA_HST_ASSOCIATES : extraHstAssociates;
    }

    BiFunction<CorporationId, TaxYear, HstMethod.AssociateSupply> extraHstAssociatesOrNone() {
        return extraHstAssociates == null ? CorporatePlan.NO_EXTRA_HST_ASSOCIATES : extraHstAssociates;
    }
}
