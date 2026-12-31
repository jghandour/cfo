package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.debt.DebtYear;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/** Shared by runs ({@link PreparedPlans}), so nothing in it changes. */
@Builder(toBuilder = true)
record PreparedPlan(
        PlanBasis basis,
        PlanIncomes incomes,
        RealPropertySales.Result realPropertySales,
        Map<Year, Map<PropertyId, Money>> projectedPropertyValues,
        Map<Year, Map<PropertyId, Money>> propertyValues,
        Map<Year, Map<DebtId, DebtYear>> debtYears,
        Map<CorporationId, Map<Year, Map<DebtId, DebtYear>>> corporateDebtYears,
        Map<Year, Map<PropertyId, Money>> encumbrances,
        Map<PropertyId, Money> mortgagePayoffsAtSale,
        Map<Year, Map<PropertyId, Money>> mortgageInterestByProperty,
        Map<PropertyId, Money> mortgageAdvancesByProperty,
        Map<PersonId, Money> estateDebtPayoffs) {

    PreparedPlan {
        requireNonNull(basis);
        requireNonNull(incomes);
        requireNonNull(realPropertySales);
        projectedPropertyValues = projectedPropertyValues == null
                ? Map.of()
                : unmodifiableMap(new LinkedHashMap<>(projectedPropertyValues));
        propertyValues = unmodifiableMap(new LinkedHashMap<>(propertyValues));
        debtYears = unmodifiableMap(new LinkedHashMap<>(debtYears));
        corporateDebtYears =
                corporateDebtYears == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(corporateDebtYears));
        encumbrances = unmodifiableMap(new LinkedHashMap<>(encumbrances));
        mortgagePayoffsAtSale =
                mortgagePayoffsAtSale == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(mortgagePayoffsAtSale));
        mortgageInterestByProperty = mortgageInterestByProperty == null
                ? Map.of()
                : unmodifiableMap(new LinkedHashMap<>(mortgageInterestByProperty));
        mortgageAdvancesByProperty = mortgageAdvancesByProperty == null
                ? Map.of()
                : unmodifiableMap(new LinkedHashMap<>(mortgageAdvancesByProperty));
        estateDebtPayoffs =
                estateDebtPayoffs == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(estateDebtPayoffs));
    }
}
