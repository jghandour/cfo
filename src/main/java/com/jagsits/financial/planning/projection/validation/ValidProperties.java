package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Subdivision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.FhsaAccount;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Relationship;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.property.Property;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.util.function.SingletonSupplier;

/**
 * Validates property acquisition/sale dates and terms:
 * <ul>
 *   <li>A HOME or COTTAGE acquired before 1982 is refused (ITA s. 40(6)).</li>
 *   <li>{@code sale} may only be given when {@code sold} is given.</li>
 *   <li>{@code sale.proceedsToAccountId}, when given, must belong to an owner of the property (or be joint between
 *       them).</li>
 * </ul>
 */
@Documented
@Constraint(validatedBy = ValidProperties.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidProperties {

    String message() default "invalid property configuration";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidProperties, ProjectionRequest> {

        private static final int PRINCIPAL_RESIDENCES_FROM = 1982;
        private static final Set<Integer> SUPPORTED_BUILDING_CLASSES = Set.of(1, 3, 6);
        private static final String CORPORATE_ACCOUNT_REF_MESSAGE =
                "must not be set on a corporate property (corporate real estate cash flows use the corporation's"
                        + " cash-flow account)";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            var violations = new Violations(context);
            var ids = PlanIds.of(context);
            var calendar = SingletonSupplier.of(() -> buildCalendar(request));
            LocalDate startDate = request.getStartDate();
            if (request.getProperties() != null) {
                for (int i = 0; i < request.getProperties().size(); i++) {
                    var property = request.getProperties().get(i);
                    if (property == null) {
                        continue;
                    }
                    if (property.findOwnerId().isEmpty()) {
                        violations.at("must not be null", "properties", i, "ownerId");
                    }
                    LocalDate acquiredDate = resolveDay(property.findAcquired().orElse(null), calendar);
                    LocalDate soldDate = resolveDay(property.findSold().orElse(null), calendar);
                    if (property.getType() != null
                            && property.getType().isPersonalUse()
                            && acquiredDate != null
                            && acquiredDate.getYear() < PRINCIPAL_RESIDENCES_FROM) {
                        violations.at(
                                "principal residences acquired before " + PRINCIPAL_RESIDENCES_FROM
                                        + " are not supported (ITA s. 40(6))",
                                "properties",
                                i,
                                "acquired");
                    }
                    validateCommonTerms(property, startDate, acquiredDate, soldDate, violations, "properties", i);
                    var sale = property.findSale().orElse(null);
                    if (sale != null && sale.findProceedsToAccountId().isPresent()) {
                        var targetId = sale.findProceedsToAccountId().get();
                        if (!ids.accounts().contains(targetId)) {
                            violations.at("must be an account id", "properties", i, "sale", "proceedsToAccountId");
                        } else if (request.getAccounts() != null) {
                            var account = request.getAccounts().stream()
                                    .filter(a -> a != null && Objects.equals(a.getId(), targetId))
                                    .findFirst()
                                    .orElse(null);
                            if (account != null) {
                                if (account instanceof com.jagsits.financial.planning.account.RespAccount) {
                                    violations.at(
                                            "cannot deposit into an RESP account; use a transfer to contribute to an RESP",
                                            "properties",
                                            i,
                                            "sale",
                                            "proceedsToAccountId");
                                } else {
                                    var holders = account.holderShares().keySet();
                                    boolean ownedByPropertyOwner = property.findOwnerId()
                                                    .filter(holders::contains)
                                                    .isPresent()
                                            || (property.getCoOwnerId() != null
                                                    && holders.contains(property.getCoOwnerId()));
                                    if (!ownedByPropertyOwner) {
                                        violations.at(
                                                "must belong to an owner of the property",
                                                "properties",
                                                i,
                                                "sale",
                                                "proceedsToAccountId");
                                    }
                                }
                            }
                        }
                    }
                    var rental = property.findRental().orElse(null);
                    if (rental != null && rental.findRentsToAccountId().isPresent()) {
                        var rentsTargetId = rental.findRentsToAccountId().get();
                        if (!ids.accounts().contains(rentsTargetId)) {
                            violations.at("must be an account id", "properties", i, "rental", "rentsToAccountId");
                        } else if (request.getAccounts() != null
                                && request.getAccounts().stream()
                                        .anyMatch(a -> a instanceof com.jagsits.financial.planning.account.RespAccount
                                                && Objects.equals(a.getId(), rentsTargetId))) {
                            violations.at(
                                    "cannot deposit into an RESP account; use a transfer to contribute to an RESP",
                                    "properties",
                                    i,
                                    "rental",
                                    "rentsToAccountId");
                        }
                    }
                    var purchase = property.findPurchase().orElse(null);
                    if (purchase != null) {
                        if (purchase.findFromAccountId().isPresent()
                                && !ids.accounts()
                                        .contains(purchase.findFromAccountId().get())) {
                            violations.at("must be an account id", "properties", i, "purchase", "fromAccountId");
                        }
                        validatePurchaseProvincial(
                                property,
                                purchase,
                                resolveOwnerProvince(request, property, acquiredDate),
                                violations,
                                "properties",
                                i,
                                "purchase",
                                "provincial");
                        if (!purchase.getFhsaQualifyingWithdrawals().isEmpty()) {
                            if (property.getType() != null && property.getType() != Property.Type.HOME) {
                                violations.at(
                                        "FHSA qualifying withdrawals are only allowed for a HOME purchase (ITA s."
                                                + " 146.6(1))",
                                        "properties",
                                        i,
                                        "purchase",
                                        "fhsaQualifyingWithdrawals");
                            }
                            for (var fhsaId :
                                    purchase.getFhsaQualifyingWithdrawals().keySet()) {
                                boolean isFhsa = request.getAccounts() != null
                                        && request.getAccounts().stream()
                                                .anyMatch(a -> a != null
                                                        && Objects.equals(a.getId(), fhsaId)
                                                        && a instanceof FhsaAccount);
                                if (!isFhsa) {
                                    violations.at(
                                            "must be an FHSA account",
                                            "properties",
                                            i,
                                            "purchase",
                                            "fhsaQualifyingWithdrawals");
                                }
                            }
                        }
                        if (!purchase.getHomeBuyersPlanWithdrawals().isEmpty()) {
                            if (property.getType() != null && property.getType() != Property.Type.HOME) {
                                violations.at(
                                        "Home Buyers' Plan withdrawals are only allowed for a HOME purchase (ITA s."
                                                + " 146.01(1))",
                                        "properties",
                                        i,
                                        "purchase",
                                        "homeBuyersPlanWithdrawals");
                            }
                            for (var rrspId :
                                    purchase.getHomeBuyersPlanWithdrawals().keySet()) {
                                boolean isRrsp = request.getAccounts() != null
                                        && request.getAccounts().stream()
                                                .anyMatch(a -> a != null
                                                        && Objects.equals(a.getId(), rrspId)
                                                        && a.becomesRrif());
                                if (!isRrsp) {
                                    violations.at(
                                            "must be an RRSP account",
                                            "properties",
                                            i,
                                            "purchase",
                                            "homeBuyersPlanWithdrawals");
                                }
                            }
                        }
                    }
                }
            }
            if (request.getCorporations() != null) {
                for (int cIdx = 0; cIdx < request.getCorporations().size(); cIdx++) {
                    var corp = request.getCorporations().get(cIdx);
                    if (corp == null || corp.getProperties() == null) {
                        continue;
                    }
                    @Nullable
                    LocalDate closingDate =
                            corp.isDistributedOnWindingUp() && corp.findCloses().isPresent()
                                    ? resolveClosingDay(corp.findCloses().get(), calendar)
                                    : null;
                    for (int pIdx = 0; pIdx < corp.getProperties().size(); pIdx++) {
                        var property = corp.getProperties().get(pIdx);
                        if (property == null) {
                            continue;
                        }
                        if (property.getType() != null && property.getType().isPersonalUse()) {
                            violations.at(
                                    "a corporation cannot hold a HOME or COTTAGE (shareholder benefit, ITA s. 15(1))",
                                    "corporations",
                                    cIdx,
                                    "properties",
                                    pIdx,
                                    "type");
                        }
                        if (property.findOwnerId().isPresent()) {
                            violations.at(
                                    "must not be set on a corporate property",
                                    "corporations",
                                    cIdx,
                                    "properties",
                                    pIdx,
                                    "ownerId");
                        }
                        if (property.getCoOwnerId() != null) {
                            violations.at(
                                    "must not be set on a corporate property",
                                    "corporations",
                                    cIdx,
                                    "properties",
                                    pIdx,
                                    "coOwnerId");
                        }
                        if (property.isPrincipalResidence()) {
                            violations.at(
                                    "a corporation cannot designate a principal residence (ITA s. 40(2)(b))",
                                    "corporations",
                                    cIdx,
                                    "properties",
                                    pIdx,
                                    "principalResidence");
                        }
                        if (property.isElectOutOfSpousalRollover()) {
                            violations.at(
                                    "must not be set on a corporate property",
                                    "corporations",
                                    cIdx,
                                    "properties",
                                    pIdx,
                                    "electOutOfSpousalRollover");
                        }
                        LocalDate acquiredDate =
                                resolveDay(property.findAcquired().orElse(null), calendar);
                        LocalDate soldDate = resolveDay(property.findSold().orElse(null), calendar);
                        validateCommonTerms(
                                property,
                                startDate,
                                acquiredDate,
                                soldDate,
                                violations,
                                "corporations",
                                cIdx,
                                "properties",
                                pIdx);
                        var sold = property.findSold().orElse(null);
                        if (corp.isDistributedOnWindingUp()
                                && corp.findCloses().isPresent()
                                && (sold == null
                                        || (closingDate != null
                                                && soldDate != null
                                                && soldDate.isAfter(closingDate)))) {
                            violations.at(
                                    "in-kind distribution of corporate real estate on winding-up under ITA s."
                                            + " 88(1)(a) is not supported; sell the property on or before closing or"
                                            + " omit distributedOnWindingUp",
                                    "corporations",
                                    cIdx,
                                    "properties",
                                    pIdx);
                        }
                        var sale = property.findSale().orElse(null);
                        if (sale != null && sale.findProceedsToAccountId().isPresent()) {
                            violations.at(
                                    CORPORATE_ACCOUNT_REF_MESSAGE,
                                    "corporations",
                                    cIdx,
                                    "properties",
                                    pIdx,
                                    "sale",
                                    "proceedsToAccountId");
                        }
                        var rental = property.findRental().orElse(null);
                        if (rental != null && rental.findRentsToAccountId().isPresent()) {
                            violations.at(
                                    CORPORATE_ACCOUNT_REF_MESSAGE,
                                    "corporations",
                                    cIdx,
                                    "properties",
                                    pIdx,
                                    "rental",
                                    "rentsToAccountId");
                        }
                        var purchase = property.findPurchase().orElse(null);
                        if (purchase != null) {
                            if (purchase.findFromAccountId().isPresent()) {
                                violations.at(
                                        CORPORATE_ACCOUNT_REF_MESSAGE,
                                        "corporations",
                                        cIdx,
                                        "properties",
                                        pIdx,
                                        "purchase",
                                        "fromAccountId");
                            }
                            if (!purchase.getFhsaQualifyingWithdrawals().isEmpty()) {
                                violations.at(
                                        "FHSA qualifying withdrawals do not apply to a corporation",
                                        "corporations",
                                        cIdx,
                                        "properties",
                                        pIdx,
                                        "purchase",
                                        "fhsaQualifyingWithdrawals");
                            }
                            if (!purchase.getHomeBuyersPlanWithdrawals().isEmpty()) {
                                violations.at(
                                        "Home Buyers' Plan withdrawals do not apply to a corporation",
                                        "corporations",
                                        cIdx,
                                        "properties",
                                        pIdx,
                                        "purchase",
                                        "homeBuyersPlanWithdrawals");
                            }
                            validatePurchaseProvincial(
                                    property,
                                    purchase,
                                    corp.findProvince().orElse(null),
                                    violations,
                                    "corporations",
                                    cIdx,
                                    "properties",
                                    pIdx,
                                    "purchase",
                                    "provincial");
                        }
                    }
                }
            }
            if (request.getPeople() != null) {
                for (int i = 0; i < request.getPeople().size(); i++) {
                    if (request.getPeople().get(i) instanceof Taxpayer taxpayer) {
                        var home = taxpayer.findProvincialHome().orElse(null);
                        if (home != null && !matchesResidences(request, taxpayer, home.province())) {
                            violations.at(
                                    "must match a province in the taxpayer's residences",
                                    "people",
                                    i,
                                    "provincialHome");
                        }
                    }
                }
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static void validateCommonTerms(
                Property property,
                @Nullable LocalDate startDate,
                @Nullable LocalDate acquiredDate,
                @Nullable LocalDate soldDate,
                Violations violations,
                Object... prefix) {
            var sold = property.findSold().orElse(null);
            var sale = property.findSale().orElse(null);
            if (sale != null && sold == null) {
                at(violations, "sale terms require sold date", prefix, "sale");
            }
            if (sold != null) {
                @Nullable LocalDate effectiveAcq = property.findAcquired().isPresent() ? acquiredDate : startDate;
                if (soldDate != null && effectiveAcq != null && soldDate.isBefore(effectiveAcq)) {
                    at(violations, "must not be before acquired", prefix, "sold");
                }
            }
            if (sale != null && sale.findBuildingShareOfValue().isPresent()) {
                Rate share = sale.findBuildingShareOfValue().get();
                if (share.compareTo(Rate.ZERO) < 0 || share.compareTo(Rate.ONE) > 0) {
                    at(violations, "must be between 0 and 1", prefix, "sale", "buildingShareOfValue");
                }
            }
            var building = property.findBuilding().orElse(null);
            if (building != null && !SUPPORTED_BUILDING_CLASSES.contains(building.getClassNumber())) {
                violations.parameter("classNumber", building.getClassNumber());
                at(
                        violations,
                        "unsupported building CCA class {classNumber} (expected 1, 3, or 6)",
                        prefix,
                        "building",
                        "classNumber");
            }
            var rental = property.findRental().orElse(null);
            if (rental != null && rental.findIncomeUseShare().isPresent()) {
                Rate share = rental.findIncomeUseShare().get();
                if (share.compareTo(Rate.ZERO) < 0 || share.compareTo(Rate.ONE) > 0) {
                    at(violations, "must be between 0 and 1", prefix, "rental", "incomeUseShare");
                }
            }
            var purchase = property.findPurchase().orElse(null);
            if (purchase != null) {
                if (property.findAcquired().isEmpty()) {
                    at(violations, "purchase terms require acquired date", prefix, "purchase");
                }
                if (purchase.findBuildingShareOfCost().isPresent()) {
                    Rate share = purchase.findBuildingShareOfCost().get();
                    if (share.compareTo(Rate.ZERO) < 0 || share.compareTo(Rate.ONE) > 0) {
                        at(violations, "must be between 0 and 1", prefix, "purchase", "buildingShareOfCost");
                    }
                }
            }
            boolean datedPurchase = property.findAcquired().isPresent()
                    && (acquiredDate == null || (startDate != null && !acquiredDate.isBefore(startDate)));
            if ((datedPurchase || sold != null)
                    && property.getProvinceOrState() != null
                    && property.getProvinceOrState().findProvince().isEmpty()) {
                at(violations, unsupportedSubdivisionMessage(property.getProvinceOrState()), prefix, "provinceOrState");
            }
        }

        private static void at(Violations violations, String message, Object[] prefix, Object... tail) {
            Object[] path = new Object[prefix.length + tail.length];
            System.arraycopy(prefix, 0, path, 0, prefix.length);
            System.arraycopy(tail, 0, path, prefix.length, tail.length);
            violations.at(message, path);
        }

        @SuppressWarnings("ConstantValue")
        private static @Nullable Province resolveOwnerProvince(
                ProjectionRequest request, Property property, @Nullable LocalDate acquiredDate) {
            var ownerId = property.findOwnerId().orElse(null);
            if (ownerId == null || request.getPeople() == null) {
                return null;
            }
            var targetOwnerId = ownerId;
            Taxpayer owner = request.getTaxpayers().stream()
                    .filter(t -> t != null && targetOwnerId.equals(t.getId()))
                    .findFirst()
                    .orElse(null);
            if (owner == null) {
                return null;
            }
            LocalDate date = acquiredDate != null ? acquiredDate : request.getStartDate();
            return findSafeProvince(owner, date).orElse(Province.DEFAULT);
        }

        @SuppressWarnings("ConstantValue")
        private static boolean matchesResidences(
                ProjectionRequest request, Taxpayer taxpayer, @Nullable Province homeProvince) {
            if (homeProvince == null) {
                return false;
            }
            if (taxpayer.getResidences() != null && !taxpayer.getResidences().isEmpty()) {
                Set<Province> listed = taxpayer.getResidences().stream()
                        .filter(Objects::nonNull)
                        .map(Residence::province)
                        .filter(Objects::nonNull)
                        .collect(toSet());
                if (!listed.isEmpty()) {
                    return listed.contains(homeProvince);
                }
            }
            LocalDate start = request.getStartDate();
            Province fallback = spouseProvinceAtStart(request, taxpayer, start).orElse(Province.DEFAULT);
            return homeProvince == fallback;
        }

        @SuppressWarnings("ConstantValue")
        private static Optional<Province> spouseProvinceAtStart(
                ProjectionRequest request, Taxpayer taxpayer, @Nullable LocalDate start) {
            if (start == null
                    || taxpayer.getId() == null
                    || request.getRelationships() == null
                    || request.getPeople() == null) {
                return Optional.empty();
            }
            LocalDate on = start;
            return request.getRelationships().stream()
                    .filter(Objects::nonNull)
                    .flatMap(r -> Relationship.findUnion(r).stream())
                    .filter(u -> u.getPersonIds() != null && u.getPersonIds().contains(taxpayer.getId()))
                    .filter(u -> u.findStartDate().filter(on::isBefore).isEmpty()
                            && u.findEndDate().filter(e -> !e.isAfter(on)).isEmpty())
                    .flatMap(u -> u.getPersonIds().stream().filter(id -> id != null && !id.equals(taxpayer.getId())))
                    .flatMap(id -> request.getTaxpayers().stream().filter(t -> t != null && id.equals(t.getId())))
                    .findFirst()
                    .flatMap(spouse -> findSafeProvince(spouse, on));
        }

        @SuppressWarnings("ConstantValue")
        private static Optional<Province> findSafeProvince(Taxpayer taxpayer, @Nullable LocalDate date) {
            if (date == null || taxpayer.getResidences() == null) {
                return Optional.empty();
            }
            Residence latest = null;
            Residence first = null;
            for (var residence : taxpayer.getResidences()) {
                if (residence == null || residence.from() == null || residence.province() == null) {
                    continue;
                }
                if (!residence.from().isAfter(date)
                        && (latest == null || residence.from().isAfter(latest.from()))) {
                    latest = residence;
                }
                if (first == null || residence.from().isBefore(first.from())) {
                    first = residence;
                }
            }
            return Optional.ofNullable(latest != null ? latest : first).map(Residence::province);
        }

        private static void validatePurchaseProvincial(
                Property property,
                Property.Purchase purchase,
                @Nullable Province fallbackProvince,
                Violations violations,
                Object... path) {
            var provincial = purchase.findProvincial().orElse(null);
            if (provincial == null) {
                return;
            }
            if (property.getProvinceOrState() != null) {
                var resolved = property.getProvinceOrState().findProvince().orElse(null);
                if (resolved == null) {
                    violations.at("must match a modelled Canadian province matching provinceOrState", path);
                } else if (provincial.province() != resolved) {
                    violations.parameter("province", resolved).at("must match property province {province}", path);
                }
            } else if (fallbackProvince != null && provincial.province() != fallbackProvince) {
                violations.parameter("province", fallbackProvince).at("must match property province {province}", path);
            }
        }

        private static String unsupportedSubdivisionMessage(Subdivision subdivision) {
            return subdivision.name().startsWith("CA_")
                    ? "dated purchase or sale of real estate in this Canadian province or territory is not yet"
                            + " supported"
                    : "dated purchase or sale of real estate outside Canada is not yet supported";
        }

        private static @Nullable LocalDate resolveDay(
                @Nullable PlanDate planDate, SingletonSupplier<LifeEvents> calendar) {
            if (planDate == null) {
                return null;
            }
            if (planDate instanceof PlanDate.Date d) {
                return d.findDate().orElse(null);
            }
            if (!isComplete(planDate)) {
                return null;
            }
            try {
                return planDate.findDay(calendar.obtain()).orElse(null);
            } catch (NoSuchElementException _) {
                return null;
            }
        }

        private static @Nullable LocalDate resolveClosingDay(
                @Nullable PlanDate closes, SingletonSupplier<LifeEvents> calendar) {
            if (closes == null) {
                return null;
            }
            if (closes instanceof PlanDate.Date d) {
                return d.findDate().orElse(null);
            }
            if (!isComplete(closes) || closes.followed() instanceof PlanDate.Closing) {
                return null;
            }
            return resolveClosingDay(closes, calendar.obtain());
        }

        private static @Nullable LocalDate resolveClosingDay(@Nullable PlanDate closes, LifeEvents calendar) {
            if (closes == null) {
                return null;
            }
            if (closes instanceof PlanDate.Date d) {
                return d.findDate().orElse(null);
            }
            if (!isComplete(closes) || closes.followed() instanceof PlanDate.Closing) {
                return null;
            }
            try {
                return closes.findLastDay(calendar).orElse(null);
            } catch (NoSuchElementException _) {
                return null;
            }
        }

        @SuppressWarnings("ConstantValue")
        private static boolean isComplete(PlanDate planDate) {
            return switch (planDate) {
                case PlanDate.Date d -> d.findDate().isPresent();
                case PlanDate.Age a -> a.getPersonId() != null && a.getAge() != null;
                case PlanDate.YoungestDependantAge y -> y.getAge() != null;
                case PlanDate.PensionStart p -> p.getPersonId() != null && p.getPension() != null;
                case PlanDate.Death d -> d.getPersonId() != null;
                case PlanDate.Retirement r -> r.getPersonId() != null;
                case PlanDate.FirstDeath _, PlanDate.LastDeath _ -> true;
                case PlanDate.Conversion c -> c.getAccountId() != null;
                case PlanDate.Closing c -> c.getCorporationId() != null;
                case PlanDate.Sale s -> s.getPropertyId() != null;
                case PlanDate.YearAfter y -> y.getEvent() != null && isComplete(y.getEvent());
            };
        }

        @SuppressWarnings("ConstantValue")
        private static LifeEvents buildCalendar(ProjectionRequest request) {
            var events = new ArrayList<LifeEvent>();
            var seenPeople = new HashSet<PersonId>();
            if (request.getPeople() != null) {
                for (var person : request.getPeople()) {
                    if (person == null || person.getId() == null || !seenPeople.add(person.getId())) {
                        continue;
                    }
                    switch (person) {
                        case Taxpayer taxpayer -> events.addAll(taxpayer.ownEvents());
                        case Dependant dependant -> {
                            if (dependant.getBirthDate() != null) {
                                var parents = dependant.getType() == Dependant.Type.PARENT_OR_GRANDPARENT
                                        ? List.<PersonId>of()
                                        : request.getTaxpayers().stream()
                                                .filter(t -> t != null && t.getId() != null)
                                                .map(Taxpayer::getId)
                                                .toList();
                                events.add(LifeEvent.Birth.builder()
                                        .personId(dependant.getId())
                                        .parents(parents)
                                        .date(dependant.getBirthDate())
                                        .build());
                            }
                        }
                    }
                }
            }
            var peopleEvents = LifeEvents.of(events);
            var seenCorps = new HashSet<CorporationId>();
            if (request.getCorporations() != null) {
                for (var corp : request.getCorporations()) {
                    if (corp == null || corp.getId() == null || !seenCorps.add(corp.getId())) {
                        continue;
                    }
                    LocalDate closingDay = resolveClosingDay(corp.findCloses().orElse(null), peopleEvents);
                    if (closingDay != null) {
                        events.add(LifeEvent.CorporationClosing.builder()
                                .corporationId(corp.getId())
                                .date(closingDay)
                                .build());
                    }
                }
            }
            var withClosings = LifeEvents.of(events);
            var seenProps = new HashSet<PropertyId>();
            addPropertySaleEvents(request.getProperties(), withClosings, seenProps, events);
            if (request.getCorporations() != null) {
                for (var corp : request.getCorporations()) {
                    if (corp != null) {
                        addPropertySaleEvents(corp.getProperties(), withClosings, seenProps, events);
                    }
                }
            }
            return LifeEvents.of(events);
        }

        @SuppressWarnings("ConstantValue")
        private static void addPropertySaleEvents(
                @Nullable List<Property> properties,
                LifeEvents withClosings,
                Set<PropertyId> seenProps,
                List<LifeEvent> events) {
            if (properties == null) {
                return;
            }
            for (var property : properties) {
                if (property == null || property.getId() == null || !seenProps.add(property.getId())) {
                    continue;
                }
                var sold = property.findSold().orElse(null);
                if (sold == null || !isComplete(sold)) {
                    continue;
                }
                try {
                    sold.findDay(withClosings)
                            .ifPresent(day -> events.add(LifeEvent.Sale.builder()
                                    .propertyId(property.getId())
                                    .date(day)
                                    .build()));
                } catch (NoSuchElementException _) {
                    // Reported by KnownEventReferences.
                }
            }
        }
    }
}
