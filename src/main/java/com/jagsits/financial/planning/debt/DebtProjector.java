package com.jagsits.financial.planning.debt;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.property.Property;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Projects household and corporate debts (lines of credit, PLOCs, HELOCs, loans): scheduled payments, year-end
 * balances, and real-property encumbrances.
 */
public interface DebtProjector {

    default Result project(List<Debt> debts, AccountId cashFlowAccountId, Timeline timeline) {
        return project(Inputs.builder()
                .debts(debts)
                .cashFlowAccountId(cashFlowAccountId)
                .timeline(timeline)
                .properties(List.of())
                .taxpayers(List.of())
                .build());
    }

    default Result project(
            List<Debt> debts,
            AccountId cashFlowAccountId,
            Timeline timeline,
            @Nullable LifeEvents events,
            List<Property> properties,
            List<Taxpayer> taxpayers) {
        return project(Inputs.builder()
                .debts(debts)
                .cashFlowAccountId(cashFlowAccountId)
                .timeline(timeline)
                .events(events)
                .properties(properties)
                .taxpayers(taxpayers)
                .build());
    }

    Result project(Inputs inputs);

    @Builder(toBuilder = true)
    record Inputs(
            List<Debt> debts,
            AccountId cashFlowAccountId,
            Timeline timeline,
            @Nullable LifeEvents events,
            List<Property> properties,
            List<Taxpayer> taxpayers,
            @Nullable Rate primeRate) {

        public static InputsBuilder builder() {
            return new InputsBuilder().properties(List.of()).taxpayers(List.of());
        }

        public Inputs {
            requireNonNull(cashFlowAccountId);
            requireNonNull(timeline);
            debts = List.copyOf(debts);
            properties = List.copyOf(properties);
            taxpayers = List.copyOf(taxpayers);
        }
    }

    default CorporateResult projectCorporate(
            Map<CorporationId, List<CorporateDebt>> debtsByCorporation,
            Function<CorporationId, @Nullable LocalDate> closingDate,
            Timeline timeline) {
        return projectCorporate(debtsByCorporation, closingDate, timeline, null, null);
    }

    default CorporateResult projectCorporate(
            Map<CorporationId, List<CorporateDebt>> debtsByCorporation,
            Function<CorporationId, @Nullable LocalDate> closingDate,
            Timeline timeline,
            @Nullable LifeEvents events) {
        return projectCorporate(debtsByCorporation, closingDate, timeline, events, null);
    }

    CorporateResult projectCorporate(
            Map<CorporationId, List<CorporateDebt>> debtsByCorporation,
            Function<CorporationId, @Nullable LocalDate> closingDate,
            Timeline timeline,
            @Nullable LifeEvents events,
            @Nullable Rate primeRate);

    @Builder(toBuilder = true)
    record Result(
            List<DebtPayment> payments,
            Map<Year, Map<DebtId, DebtYear>> years,
            Map<Year, Map<PropertyId, Money>> encumbrances,
            Map<PropertyId, Money> payoffsAtSale,
            Map<Year, Map<PropertyId, Money>> interestByBorrowedProperty,
            Map<PropertyId, Money> mortgageAdvancesByProperty,
            Map<PersonId, Money> estatePayoffs) {

        public static final Result NONE = Result.builder()
                .payments(List.of())
                .years(Map.of())
                .encumbrances(Map.of())
                .payoffsAtSale(Map.of())
                .interestByBorrowedProperty(Map.of())
                .mortgageAdvancesByProperty(Map.of())
                .estatePayoffs(Map.of())
                .build();

        public Result {
            payments = List.copyOf(payments);
            years = unmodifiableMap(new LinkedHashMap<>(years));
            encumbrances = unmodifiableMap(new LinkedHashMap<>(encumbrances));
            payoffsAtSale = payoffsAtSale == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(payoffsAtSale));
            interestByBorrowedProperty = interestByBorrowedProperty == null
                    ? Map.of()
                    : unmodifiableMap(new LinkedHashMap<>(interestByBorrowedProperty));
            mortgageAdvancesByProperty = mortgageAdvancesByProperty == null
                    ? Map.of()
                    : unmodifiableMap(new LinkedHashMap<>(mortgageAdvancesByProperty));
            estatePayoffs = estatePayoffs == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(estatePayoffs));
        }

        public Map<DebtId, DebtYear> year(Year year) {
            return years.getOrDefault(year, Map.of());
        }
    }

    @Builder(toBuilder = true)
    record CorporateResult(
            List<CorporateDebtPayment> payments,
            Map<CorporationId, Map<Year, Map<DebtId, DebtYear>>> years,
            Map<PropertyId, Money> payoffsAtSale,
            Map<Year, Map<PropertyId, Money>> interestByBorrowedProperty,
            Map<PropertyId, Money> mortgageAdvancesByProperty) {

        public static final CorporateResult NONE = CorporateResult.builder()
                .payments(List.of())
                .years(Map.of())
                .payoffsAtSale(Map.of())
                .interestByBorrowedProperty(Map.of())
                .mortgageAdvancesByProperty(Map.of())
                .build();

        public CorporateResult {
            payments = List.copyOf(payments);
            years = unmodifiableMap(new LinkedHashMap<>(years));
            payoffsAtSale = payoffsAtSale == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(payoffsAtSale));
            interestByBorrowedProperty = interestByBorrowedProperty == null
                    ? Map.of()
                    : unmodifiableMap(new LinkedHashMap<>(interestByBorrowedProperty));
            mortgageAdvancesByProperty = mortgageAdvancesByProperty == null
                    ? Map.of()
                    : unmodifiableMap(new LinkedHashMap<>(mortgageAdvancesByProperty));
        }

        public Map<DebtId, DebtYear> year(CorporationId corporationId, Year year) {
            return years.getOrDefault(corporationId, Map.of()).getOrDefault(year, Map.of());
        }
    }
}
