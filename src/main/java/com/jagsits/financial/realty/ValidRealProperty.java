package com.jagsits.financial.realty;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.realty.RealPropertyCalculator.DepreciableClass;
import com.jagsits.financial.realty.RealPropertyCalculator.OwnerType;
import com.jagsits.financial.realty.RealPropertyCalculator.Property;
import com.jagsits.financial.realty.RealPropertyCalculator.PropertyType;
import com.jagsits.financial.realty.RealPropertyCalculator.RealPropertyRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@Documented
@Constraint(validatedBy = ValidRealProperty.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidRealProperty {

    String message() default "invalid real property request";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidRealProperty, RealPropertyRequest> {

        private static final int PRINCIPAL_RESIDENCES_FROM = 1982;
        private static final Set<Integer> SUPPORTED_BUILDING_CLASSES = Set.of(1, 3, 6);

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable RealPropertyRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getYear() == null || request.getOwner() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            int requestYear = request.getYear().getValue();
            if (requestYear < PRINCIPAL_RESIDENCES_FROM) {
                violations.at("must not be before " + PRINCIPAL_RESIDENCES_FROM, "year");
            }
            boolean isCorp = request.getOwner().getType() == OwnerType.CORPORATION;
            if (!isCorp && request.getOwner().isPrincipalBusinessRealProperty()) {
                violations.at(
                        "principalBusinessRealProperty applies only to corporations (Reg. 1100(12))",
                        "owner",
                        "principalBusinessRealProperty");
            }
            var days = request.findTaxationYearDays().orElse(null);
            if (days != null && (days < 1 || days > 365)) {
                violations.at("must be between 1 and 365 (Reg. 1100(3))", "taxationYearDays");
            }

            var classIds = validateClasses(request, requestYear, violations);
            var propertiesById = new HashMap<String, Property>();
            for (var property : request.getProperties()) {
                if (property != null && property.getId() != null) {
                    propertiesById.putIfAbsent(property.getId(), property);
                }
            }

            var propertyValidator = new PropertyValidator(
                    request.getYear(),
                    isCorp,
                    classIds,
                    propertiesById,
                    request.getFamilyUnitYearsDesignated(),
                    violations);
            for (int i = 0; i < request.getProperties().size(); i++) {
                var property = request.getProperties().get(i);
                if (property == null) {
                    violations.at("must not be null", "properties", i);
                    continue;
                }
                propertyValidator.validate(property, i);
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static Set<String> validateClasses(
                RealPropertyRequest request, int requestYear, Violations violations) {
            var classIds = new HashSet<String>();
            for (int i = 0; i < request.getDepreciableClasses().size(); i++) {
                DepreciableClass cls = request.getDepreciableClasses().get(i);
                if (cls == null) {
                    violations.at("must not be null", "depreciableClasses", i);
                    continue;
                }
                if (cls.getId() != null && !classIds.add(cls.getId())) {
                    violations
                            .parameter("id", cls.getId())
                            .at("duplicate class id: {id}", "depreciableClasses", i, "id");
                }
                if (!SUPPORTED_BUILDING_CLASSES.contains(cls.getClassNumber())) {
                    violations
                            .parameter("classNumber", cls.getClassNumber())
                            .at(
                                    "unsupported building CCA class {classNumber} (expected 1, 3, or 6)",
                                    "depreciableClasses",
                                    i,
                                    "classNumber");
                }
                for (int j = 0; j < cls.getAdditions().size(); j++) {
                    var addition = cls.getAdditions().get(j);
                    if (addition == null) {
                        violations.at("must not be null", "depreciableClasses", i, "additions", j);
                        continue;
                    }
                    if (addition.getAvailableForUse() != null
                            && addition.getAvailableForUse().getYear() != requestYear) {
                        violations
                                .parameter("year", requestYear)
                                .at(
                                        "must be in taxation year {year}",
                                        "depreciableClasses",
                                        i,
                                        "additions",
                                        j,
                                        "availableForUse");
                    }
                }
            }
            return classIds;
        }

        @RequiredArgsConstructor
        private static final class PropertyValidator {

            private final Year requestYear;
            private final boolean isCorp;
            private final Set<String> classIds;
            private final Map<String, Property> propertiesById;
            private final Set<Integer> familyUnitUsed;
            private final Violations violations;
            private final Set<String> ids = new HashSet<>();
            private final Set<Year> requestDesignatedYears = new HashSet<>();

            @SuppressWarnings("ConstantValue")
            private void validate(Property property, int index) {
                if (property.getId() != null && !ids.add(property.getId())) {
                    violations
                            .parameter("id", property.getId())
                            .at("duplicate property id: {id}", "properties", index, "id");
                }
                var incomeUseShare = property.findIncomeUseShare().orElse(null);
                if (incomeUseShare != null
                        && (incomeUseShare.compareTo(Rate.ZERO) < 0 || incomeUseShare.compareTo(Rate.ONE) > 0)) {
                    violations.at("must be between 0 and 1", "properties", index, "incomeUseShare");
                }
                var building = property.findBuilding().orElse(null);
                if (building != null) {
                    var classId = building.findClassId().orElse(null);
                    if (classId != null && !classIds.contains(classId)) {
                        violations
                                .parameter("id", classId)
                                .at("unknown depreciable class id: {id}", "properties", index, "building", "classId");
                    }
                    var landId = building.findSubjacentLandId().orElse(null);
                    if (landId != null) {
                        var land = propertiesById.get(landId);
                        if (land == null) {
                            violations
                                    .parameter("id", landId)
                                    .at(
                                            "unknown subjacent land property id: {id}",
                                            "properties",
                                            index,
                                            "building",
                                            "subjacentLandId");
                        } else if (land.getType() != PropertyType.LAND) {
                            violations
                                    .parameter("id", landId)
                                    .at(
                                            "subjacent land property must have type LAND: {id}",
                                            "properties",
                                            index,
                                            "building",
                                            "subjacentLandId");
                        }
                    }
                }
                var rental = property.findRental().orElse(null);
                if (rental != null && rental.getCoOwnerShare() != null) {
                    if (rental.getCoOwnerShare().compareTo(Rate.ZERO) <= 0
                            || rental.getCoOwnerShare().compareTo(Rate.ONE) > 0) {
                        violations.at(
                                "must be greater than 0 and at most 1", "properties", index, "rental", "coOwnerShare");
                    }
                }
                var acquisitionDate = property.getAcquisitionDate();
                if (acquisitionDate == null) {
                    return;
                }
                if (property.getType() == PropertyType.HOUSING_UNIT
                        && acquisitionDate.getYear() < PRINCIPAL_RESIDENCES_FROM) {
                    violations.at(
                            "principal residences acquired before " + PRINCIPAL_RESIDENCES_FROM
                                    + " are not supported (ITA s. 40(6))",
                            "properties",
                            index,
                            "acquisitionDate");
                }
                var rolledOver = property.findRolledOverFrom().orElse(null);
                if (rolledOver != null) {
                    if (isCorp) {
                        violations.at(
                                "a corporation cannot hold a spousal rollover", "properties", index, "rolledOverFrom");
                    } else if (rolledOver.getAcquisitionDate() != null) {
                        if (property.getType() == PropertyType.HOUSING_UNIT
                                && rolledOver.getAcquisitionDate().getYear() < PRINCIPAL_RESIDENCES_FROM) {
                            violations.at(
                                    "principal residences acquired before " + PRINCIPAL_RESIDENCES_FROM
                                            + " are not supported (ITA s. 40(6))",
                                    "properties",
                                    index,
                                    "rolledOverFrom",
                                    "acquisitionDate");
                        }
                        if (acquisitionDate.isBefore(rolledOver.getAcquisitionDate())) {
                            violations.at(
                                    "must not be after acquisitionDate",
                                    "properties",
                                    index,
                                    "rolledOverFrom",
                                    "acquisitionDate");
                        }
                    }
                }
                var disposition = property.findDisposition().orElse(null);
                if (disposition != null) {
                    if (disposition.getDate() != null) {
                        if (disposition.getDate().getYear() != requestYear.getValue()) {
                            violations
                                    .parameter("year", requestYear.getValue())
                                    .at("must be in taxation year {year}", "properties", index, "disposition", "date");
                        }
                        if (disposition.getDate().isBefore(acquisitionDate)) {
                            violations.at(
                                    "must not be before acquisitionDate", "properties", index, "disposition", "date");
                        }
                    }
                    var buildingProceeds = disposition.findBuildingProceeds().orElse(null);
                    if (buildingProceeds != null
                            && disposition.getProceedsOfDisposition() != null
                            && buildingProceeds.isGreaterThan(disposition.getProceedsOfDisposition())) {
                        violations.at(
                                "must not exceed proceedsOfDisposition",
                                "properties",
                                index,
                                "disposition",
                                "buildingProceeds");
                    }
                }
                var changeOfUse = property.findChangeOfUse().orElse(null);
                if (changeOfUse != null) {
                    if (disposition != null) {
                        violations.at(
                                "cannot specify both disposition and changeOfUse on the same property in the same year",
                                "properties",
                                index,
                                "changeOfUse");
                    }
                    if (changeOfUse.getDate() != null) {
                        if (changeOfUse.getDate().getYear() != requestYear.getValue()) {
                            violations
                                    .parameter("year", requestYear.getValue())
                                    .at("must be in taxation year {year}", "properties", index, "changeOfUse", "date");
                        }
                        if (changeOfUse.getDate().isBefore(acquisitionDate)) {
                            violations.at(
                                    "must not be before acquisitionDate", "properties", index, "changeOfUse", "date");
                        }
                    }
                    if (!changeOfUse.isToIncome()
                            && Boolean.TRUE.equals(changeOfUse.findElection().orElse(null))) {
                        if (isCorp || property.getType() != PropertyType.HOUSING_UNIT) {
                            violations.at(
                                    "ITA s. 45(3) election applies only when a property becomes an individual's principal"
                                            + " residence",
                                    "properties",
                                    index,
                                    "changeOfUse",
                                    "election");
                        } else if (changeOfUse.isCapitalCostAllowanceAllowedAfter1984()) {
                            violations.at(
                                    "ITA s. 45(3) election cannot be made when CCA was allowed after 1984 (ITA s. 45(4))",
                                    "properties",
                                    index,
                                    "changeOfUse",
                                    "election");
                        }
                    }
                }

                var effectiveDisposition = DefaultRealPropertyCalculator.effectiveDisposition(property);
                var designated = property.findYearsDesignated().orElse(null);
                if (designated != null && !designated.isEmpty()) {
                    if (isCorp) {
                        violations.at(
                                "a corporation cannot designate a principal residence (ITA s. 40(2)(b))",
                                "properties",
                                index,
                                "yearsDesignated");
                    } else if (property.getType() != PropertyType.HOUSING_UNIT) {
                        violations.at(
                                "only a housing unit can be designated as a principal residence (ITA s. 54)",
                                "properties",
                                index,
                                "yearsDesignated");
                    } else if (effectiveDisposition == null || effectiveDisposition.getDate() == null) {
                        violations.at(
                                "yearsDesignated may only be given when the property is disposed of",
                                "properties",
                                index,
                                "yearsDesignated");
                    } else {
                        var eligible =
                                DefaultRealPropertyCalculator.eligibleDesignationYears(property, effectiveDisposition);
                        var seen = new HashSet<Integer>();
                        for (var year : designated) {
                            if (year == null) {
                                violations.at("must not contain null", "properties", index, "yearsDesignated");
                            } else if (!seen.add(year)) {
                                violations
                                        .parameter("year", year)
                                        .at(
                                                "duplicate designated year: {year}",
                                                "properties",
                                                index,
                                                "yearsDesignated");
                            } else if (!eligible.contains(year)) {
                                violations
                                        .parameter("year", year)
                                        .at(
                                                "year {year} is not eligible for designation on this property",
                                                "properties",
                                                index,
                                                "yearsDesignated");
                            } else if (familyUnitUsed.contains(year) || !requestDesignatedYears.add(Year.of(year))) {
                                violations
                                        .parameter("year", year)
                                        .at(
                                                "year {year} is already designated to another property in the family unit"
                                                        + " (ITA s. 54)",
                                                "properties",
                                                index,
                                                "yearsDesignated");
                            }
                        }
                    }
                }
            }
        }
    }
}
