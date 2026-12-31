package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toUnmodifiableSet;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.planning.property.Property;
import com.jagsits.financial.planning.property.ResidenceDesignations;
import com.jagsits.financial.realty.RealPropertyCalculator;
import com.jagsits.financial.realty.RealPropertyCalculator.Building;
import com.jagsits.financial.realty.RealPropertyCalculator.ChangeOfUse;
import com.jagsits.financial.realty.RealPropertyCalculator.DepreciableClass;
import com.jagsits.financial.realty.RealPropertyCalculator.Disposition;
import com.jagsits.financial.realty.RealPropertyCalculator.DispositionKind;
import com.jagsits.financial.realty.RealPropertyCalculator.FlippedPropertyEvent;
import com.jagsits.financial.realty.RealPropertyCalculator.Owner;
import com.jagsits.financial.realty.RealPropertyCalculator.OwnerType;
import com.jagsits.financial.realty.RealPropertyCalculator.PropertyType;
import com.jagsits.financial.realty.RealPropertyCalculator.RealPropertyRequest;
import com.jagsits.financial.realty.RealPropertyCalculator.Rental;
import com.jagsits.financial.realty.RealPropertyCalculator.ResidenceCandidate;
import com.jagsits.financial.realty.RealPropertyCalculator.RolledOverFrom;
import com.jagsits.financial.realty.RealPropertyPolicy;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** The single request-building seam from the projection to {@link RealPropertyCalculator}. */
final class RealPropertyRequests {

    private RealPropertyRequests() {}

    @Builder(toBuilder = true)
    record PropertyYear(
            Year year,
            Property property,
            LocalDate acquisitionDate,
            Money costShare,
            boolean personalUse,
            boolean ordinarilyInhabited,
            @Nullable Rate incomeUseShare,
            @Nullable Building building,
            @Nullable DepreciableClass depreciableClass,
            @Nullable Rental rental,
            @Nullable ChangeOfUse changeOfUse,
            @Nullable Disposition disposition,
            @Nullable List<Year> explicitYears,
            ResidenceDesignations.@Nullable RolledOverHistory rolledOver,
            Set<Year> nonResidentYears,
            Set<Year> familyUnitYearsDesignated,
            @Nullable List<ResidenceCandidate> familyUnit,
            RealPropertyPolicy policy) {
        PropertyYear {
            requireNonNull(year);
            requireNonNull(property);
            requireNonNull(acquisitionDate);
            requireNonNull(costShare);
            explicitYears = explicitYears == null ? null : List.copyOf(explicitYears);
            nonResidentYears = Set.copyOf(nonResidentYears);
            familyUnitYearsDesignated = Set.copyOf(familyUnitYearsDesignated);
            familyUnit = familyUnit == null ? null : List.copyOf(familyUnit);
            requireNonNull(policy);
        }
    }

    @Builder(toBuilder = true)
    record CorporatePropertyYear(
            Year year,
            Property property,
            LocalDate acquisitionDate,
            Money cost,
            @Nullable Rate incomeUseShare,
            @Nullable Building building,
            @Nullable DepreciableClass depreciableClass,
            @Nullable Rental rental,
            @Nullable Disposition disposition,
            @Nullable Integer taxationYearDays,
            RealPropertyPolicy policy) {
        CorporatePropertyYear {
            requireNonNull(year);
            requireNonNull(property);
            requireNonNull(acquisitionDate);
            requireNonNull(cost);
            requireNonNull(policy);
        }
    }

    static RealPropertyRequest forPropertyYear(PropertyYear request) {
        var property = request.property();
        var rolledOver = request.rolledOver();
        var explicitYears = request.explicitYears();
        var calcProp = RealPropertyCalculator.Property.builder()
                .id(property.getId().value())
                .type(toRealtyType(property.getType()))
                .personalUse(request.personalUse())
                .acquisitionDate(request.acquisitionDate())
                .adjustedCostBase(request.costShare())
                .ordinarilyInhabited(request.ordinarilyInhabited())
                .locatedInCanada(property.getProvinceOrState() == null
                        || property.getProvinceOrState().isCanada())
                .incomeUseShare(request.incomeUseShare())
                .building(request.building())
                .rental(request.rental())
                .changeOfUse(request.changeOfUse())
                .disposition(request.disposition())
                .yearsDesignated(
                        explicitYears == null
                                ? null
                                : explicitYears.stream().map(Year::getValue).toList())
                .rolledOverFrom(
                        rolledOver == null
                                ? null
                                : RolledOverFrom.builder()
                                        .acquisitionDate(rolledOver.acquisitionDate())
                                        .deemedPrincipalResidenceYears(
                                                List.copyOf(rolledOver.deemedPrincipalResidenceYears()))
                                        .build())
                .build();

        var depreciableClass = request.depreciableClass();
        return RealPropertyRequest.builder()
                .year(request.year())
                .owner(Owner.builder()
                        .type(OwnerType.INDIVIDUAL)
                        .nonResidentYears(request.nonResidentYears())
                        .build())
                .properties(List.of(calcProp))
                .depreciableClasses(depreciableClass == null ? List.of() : List.of(depreciableClass))
                .familyUnitYearsDesignated(request.familyUnitYearsDesignated().stream()
                        .map(Year::getValue)
                        .collect(toUnmodifiableSet()))
                .familyUnit(request.familyUnit())
                .policy(request.policy())
                .build();
    }

    static RealPropertyRequest forCorporatePropertyYear(CorporatePropertyYear request) {
        var property = request.property();
        var calcProp = RealPropertyCalculator.Property.builder()
                .id(property.getId().value())
                .type(toRealtyType(property.getType()))
                .personalUse(false)
                .acquisitionDate(request.acquisitionDate())
                .adjustedCostBase(request.cost())
                .ordinarilyInhabited(false)
                .locatedInCanada(property.getProvinceOrState() == null
                        || property.getProvinceOrState().isCanada())
                .incomeUseShare(request.incomeUseShare())
                .building(request.building())
                .rental(request.rental())
                .disposition(request.disposition())
                .build();

        var depreciableClass = request.depreciableClass();
        return RealPropertyRequest.builder()
                .year(request.year())
                .taxationYearDays(request.taxationYearDays())
                .owner(Owner.builder().type(OwnerType.CORPORATION).build())
                .properties(List.of(calcProp))
                .depreciableClasses(depreciableClass == null ? List.of() : List.of(depreciableClass))
                .policy(request.policy())
                .build();
    }

    static Disposition disposition(
            LocalDate date,
            Money proceedsShare,
            Money outlaysShare,
            @Nullable Money buildingProceedsShare,
            DispositionKind kind,
            @Nullable FlippedPropertyEvent flippedPropertyEvent) {
        return Disposition.builder()
                .date(date)
                .proceedsOfDisposition(proceedsShare)
                .outlaysAndExpenses(outlaysShare)
                .buildingProceeds(buildingProceedsShare)
                .kind(kind)
                .flippedPropertyEvent(flippedPropertyEvent)
                .build();
    }

    private static PropertyType toRealtyType(Property.Type type) {
        return switch (type) {
            case HOME, COTTAGE, RENTAL -> PropertyType.HOUSING_UNIT;
            case LAND -> PropertyType.LAND;
        };
    }
}
