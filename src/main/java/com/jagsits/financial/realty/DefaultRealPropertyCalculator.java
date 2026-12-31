package com.jagsits.financial.realty;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.realty.RealPropertyCalculator.Building;
import com.jagsits.financial.realty.RealPropertyCalculator.ChangeOfUseResult;
import com.jagsits.financial.realty.RealPropertyCalculator.DepreciableClass;
import com.jagsits.financial.realty.RealPropertyCalculator.DepreciableClassResult;
import com.jagsits.financial.realty.RealPropertyCalculator.DesignationBox;
import com.jagsits.financial.realty.RealPropertyCalculator.Disposition;
import com.jagsits.financial.realty.RealPropertyCalculator.DispositionKind;
import com.jagsits.financial.realty.RealPropertyCalculator.Owner;
import com.jagsits.financial.realty.RealPropertyCalculator.OwnerType;
import com.jagsits.financial.realty.RealPropertyCalculator.PrincipalResidenceExemption;
import com.jagsits.financial.realty.RealPropertyCalculator.Property;
import com.jagsits.financial.realty.RealPropertyCalculator.PropertyDisposition;
import com.jagsits.financial.realty.RealPropertyCalculator.PropertyType;
import com.jagsits.financial.realty.RealPropertyCalculator.RealProperty;
import com.jagsits.financial.realty.RealPropertyCalculator.RealPropertyRequest;
import com.jagsits.financial.realty.RealPropertyCalculator.RentalSummary;
import com.jagsits.financial.realty.RealPropertyCalculator.RolledOverFrom;
import com.jagsits.financial.realty.RealPropertyCalculator.T776Summary;
import com.jagsits.financial.realty.RealPropertyDispositions.DepreciableClassDispositionRequest;
import com.jagsits.financial.realty.RealPropertyDispositions.DepreciableItem;
import com.jagsits.financial.realty.RealPropertyDispositions.SubjacentLand;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Pure real-property calculator: every designation, CCA claim, and change-of-use election is taken from the request.
 */
@RequiredArgsConstructor
final class DefaultRealPropertyCalculator {

    private static final int DAYS_IN_FULL_YEAR = 365;

    private final RealPropertyDispositions dispositions;
    private final RealPropertyRules rules;
    private final TablesUsed tablesUsed;
    private final String engineVersion;

    @Builder
    record ClassPreCca(
            DepreciableClass cls,
            Money additions,
            Money proceedsOfDispositions,
            Money uccAdjustment,
            Money baseForCca,
            Money maximumCca,
            Money recapture,
            Money terminalLoss,
            Money closingUccBeforeCca) {}

    @Builder
    record RentalAndClassAnalysis(
            List<RentalSummary> rentalSummaries,
            Money grossRentalIncome,
            Money netBeforeAdjustments,
            Money coOwnerNetIncome,
            Money coOwnerOtherExpenses,
            List<ClassPreCca> classesPreCca,
            Money totalRecapture,
            Money totalTerminalLoss,
            @Nullable Money ccaRentalLimit,
            Map<String, Money> landReallocated,
            Map<String, Money> adjustedBuildingProceeds,
            List<ValidationError> refusals) {

        RentalAndClassAnalysis {
            rentalSummaries = List.copyOf(rentalSummaries);
            classesPreCca = List.copyOf(classesPreCca);
            landReallocated = Maps.copyOf(landReallocated);
            adjustedBuildingProceeds = Maps.copyOf(adjustedBuildingProceeds);
            refusals = List.copyOf(refusals);
        }
    }

    @Builder
    private record IncomePortion(Money proceeds, Money gain) {}

    @Builder
    private record DispositionOutcome(
            PropertyDisposition disposition,
            Money realEstateProceeds,
            Money realEstateGain,
            Money personalUseGain,
            Money flippedPropertyBusinessIncome) {}

    RealProperty calculate(Elected<RealPropertyRequest> elected) {
        var request = elected.request();
        if (request.findFamilyUnit().isPresent()) {
            throw new InvalidRequestException(List.of(ValidationError.builder()
                    .field("familyUnit")
                    .message("familyUnit is an election input and is not accepted by the pure calculator")
                    .build()));
        }
        var owner = request.getOwner();
        var analysis = analyzeRentalsAndClasses(request);
        var refusals = new ArrayList<ValidationError>(analysis.refusals());

        var classResults =
                new ArrayList<DepreciableClassResult>(analysis.classesPreCca().size());
        Money totalCcaClaimed = Money.ZERO;
        for (int i = 0; i < analysis.classesPreCca().size(); i++) {
            var pre = analysis.classesPreCca().get(i);
            Money claimed = pre.cls().findCapitalCostAllowanceClaimed().orElse(Money.ZERO);
            if (claimed.isGreaterThan(pre.maximumCca())) {
                refusals.add(ValidationError.builder()
                        .field("depreciableClasses[" + i + "].capitalCostAllowanceClaimed")
                        .message("CCA claimed (" + claimed + ") exceeds maximum allowed (" + pre.maximumCca()
                                + ") under Reg. 1100")
                        .build());
            }
            totalCcaClaimed = totalCcaClaimed.plus(claimed);
            classResults.add(DepreciableClassResult.builder()
                    .classId(pre.cls().getId())
                    .classNumber(pre.cls().getClassNumber())
                    .openingUndepreciatedCapitalCost(pre.cls().getUndepreciatedCapitalCost())
                    .additions(pre.additions())
                    .proceedsOfDispositions(pre.proceedsOfDispositions())
                    .uccAdjustment(pre.uccAdjustment())
                    .baseForCca(pre.baseForCca())
                    .maximumCapitalCostAllowance(pre.maximumCca())
                    .capitalCostAllowanceClaimed(claimed)
                    .recapturedCapitalCostAllowance(pre.recapture())
                    .terminalLoss(pre.terminalLoss())
                    .closingUndepreciatedCapitalCost(
                            pre.closingUccBeforeCca().minus(claimed).atLeastZero())
                    .build());
        }
        if (analysis.ccaRentalLimit() != null && totalCcaClaimed.isGreaterThan(analysis.ccaRentalLimit())) {
            refusals.add(ValidationError.builder()
                    .field("depreciableClasses")
                    .message("total CCA claimed (" + totalCcaClaimed
                            + ") exceeds net rental income before CCA (" + analysis.ccaRentalLimit()
                            + ") under Reg. 1100(11)")
                    .build());
        }

        var results = new ArrayList<PropertyDisposition>();
        var changeOfUseResults = new ArrayList<ChangeOfUseResult>();
        Money realEstateProceeds = Money.ZERO;
        Money realEstateGain = Money.ZERO;
        Money personalUseGain = Money.ZERO;
        Money flippedPropertyBusinessIncome = Money.ZERO;
        int designatedProperties = 0;
        @Nullable PrincipalResidenceExemption singleDesignated = null;

        for (int i = 0; i < request.getProperties().size(); i++) {
            var property = request.getProperties().get(i);
            var changeOfUse = property.findChangeOfUse().orElse(null);
            if (changeOfUse != null) {
                boolean isElected =
                        Boolean.TRUE.equals(changeOfUse.findElection().orElse(false));
                if (isElected) {
                    changeOfUseResults.add(ChangeOfUseResult.builder()
                            .propertyId(property.getId())
                            .toIncome(changeOfUse.isToIncome())
                            .elected(true)
                            .build());
                    continue;
                }
                var deemed = effectiveDisposition(property);
                if (deemed != null) {
                    Money landReallocated = analysis.landReallocated().getOrDefault(property.getId(), Money.ZERO);
                    @Nullable
                    Money adjBuilding = analysis.adjustedBuildingProceeds().get(property.getId());
                    var outcome = isFlippedPropertyGain(property, deemed, rules)
                            ? disposeFlipped(property, deemed)
                            : dispose(property, deemed, owner, landReallocated, adjBuilding);
                    var deemedResult = outcome.disposition();
                    results.add(deemedResult);
                    realEstateProceeds = realEstateProceeds.plus(outcome.realEstateProceeds());
                    realEstateGain = realEstateGain.plus(outcome.realEstateGain());
                    personalUseGain = personalUseGain.plus(outcome.personalUseGain());
                    flippedPropertyBusinessIncome =
                            flippedPropertyBusinessIncome.plus(outcome.flippedPropertyBusinessIncome());
                    var pre = deemedResult.principalResidenceExemption();
                    if (pre != null && !pre.yearsDesignated().isEmpty()) {
                        designatedProperties++;
                        singleDesignated = pre;
                    }
                    @Nullable
                    Money newBuildingCost =
                            changeOfUse.isToIncome() ? section13Sub7BBuildingCost(property, changeOfUse) : null;
                    changeOfUseResults.add(ChangeOfUseResult.builder()
                            .propertyId(property.getId())
                            .toIncome(changeOfUse.isToIncome())
                            .elected(false)
                            .deemedProceeds(changeOfUse.getFairMarketValue())
                            .newAdjustedCostBase(changeOfUse.getFairMarketValue())
                            .newBuildingCapitalCost(newBuildingCost)
                            .deemedDisposition(deemedResult)
                            .build());
                }
                continue;
            }

            var disposition = property.findDisposition().orElse(null);
            if (disposition == null) {
                continue;
            }
            Money landReallocated = analysis.landReallocated().getOrDefault(property.getId(), Money.ZERO);
            @Nullable Money adjBuilding = analysis.adjustedBuildingProceeds().get(property.getId());
            var outcome = isFlippedPropertyGain(property, disposition, rules)
                    ? disposeFlipped(property, disposition)
                    : dispose(property, disposition, owner, landReallocated, adjBuilding);
            var result = outcome.disposition();
            results.add(result);
            realEstateProceeds = realEstateProceeds.plus(outcome.realEstateProceeds());
            realEstateGain = realEstateGain.plus(outcome.realEstateGain());
            personalUseGain = personalUseGain.plus(outcome.personalUseGain());
            flippedPropertyBusinessIncome = flippedPropertyBusinessIncome.plus(outcome.flippedPropertyBusinessIncome());
            var pre = result.principalResidenceExemption();
            if (pre != null && !pre.yearsDesignated().isEmpty()) {
                designatedProperties++;
                singleDesignated = pre;
            }
        }
        if (!refusals.isEmpty()) {
            throw new InvalidRequestException(refusals);
        }

        boolean hasRentalActivity = !analysis.rentalSummaries().isEmpty()
                || analysis.totalRecapture().isGreaterThan(Money.ZERO)
                || analysis.totalTerminalLoss().isGreaterThan(Money.ZERO)
                || totalCcaClaimed.isGreaterThan(Money.ZERO);
        Money netRentalIncome = analysis.coOwnerNetIncome()
                .minus(analysis.coOwnerOtherExpenses())
                .plus(analysis.totalRecapture())
                .minus(analysis.totalTerminalLoss())
                .minus(totalCcaClaimed);

        @Nullable
        T776Summary t776 = (owner.getType() == OwnerType.INDIVIDUAL && hasRentalActivity)
                ? T776Summary.builder()
                        .rentals(analysis.rentalSummaries())
                        .grossRentalIncome(analysis.grossRentalIncome())
                        .netBeforeAdjustments(analysis.netBeforeAdjustments())
                        .coOwnerNetIncome(analysis.coOwnerNetIncome())
                        .coOwnerOtherExpenses(analysis.coOwnerOtherExpenses())
                        .recapturedCapitalCostAllowance(analysis.totalRecapture())
                        .terminalLoss(analysis.totalTerminalLoss())
                        .capitalCostAllowance(totalCcaClaimed)
                        .netRentalIncome(netRentalIncome)
                        .build()
                : null;
        @Nullable
        Money corporateRentalIncome =
                (owner.getType() == OwnerType.CORPORATION && hasRentalActivity) ? netRentalIncome : null;

        DesignationBox box = designationBox(designatedProperties, singleDesignated);
        return RealProperty.builder()
                .engine(Engine.of(engineVersion, tablesUsed))
                .year(request.getYear())
                .ownerType(owner.getType())
                .dispositions(results)
                .realEstateProceeds(realEstateProceeds)
                .realEstateGain(realEstateGain)
                .personalUseGain(personalUseGain)
                .designationBox(box)
                .flippedPropertyBusinessIncome(flippedPropertyBusinessIncome)
                .t776(t776)
                .corporateRentalIncome(corporateRentalIncome)
                .classes(classResults)
                .changeOfUseResults(changeOfUseResults)
                .build();
    }

    RentalAndClassAnalysis analyzeRentalsAndClasses(RealPropertyRequest request) {
        var rentalSummaries = new ArrayList<RentalSummary>();
        Money grossRentalIncome = Money.ZERO;
        Money netBeforeAdjustments = Money.ZERO;
        Money coOwnerNetIncome = Money.ZERO;
        Money coOwnerOtherExpenses = Money.ZERO;
        var propertiesById = new HashMap<String, Property>();

        for (var property : request.getProperties()) {
            propertiesById.put(property.getId(), property);
            var rental = property.findRental().orElse(null);
            if (rental != null) {
                Money gross = rental.getGrossRents().plus(rental.getOtherIncome());
                Money totalExp = rental.totalExpenses();
                Money personalPortion = rental.findPersonalPortion()
                        .orElseGet(() -> totalExp.times(
                                        property.effectiveIncomeUseShare().complement())
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                Money deductible = totalExp.minus(personalPortion).atLeastZero();
                Money net = gross.minus(deductible);
                Money coOwnerNet = net.times(rental.getCoOwnerShare()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                rentalSummaries.add(RentalSummary.builder()
                        .propertyId(property.getId())
                        .grossRentalIncome(gross)
                        .totalExpenses(totalExp)
                        .personalPortion(personalPortion)
                        .deductibleExpenses(deductible)
                        .netBeforeAdjustments(net)
                        .coOwnerNetIncome(coOwnerNet)
                        .coOwnerOtherExpenses(rental.getCoOwnerOtherExpenses())
                        .build());
                grossRentalIncome = grossRentalIncome.plus(gross);
                netBeforeAdjustments = netBeforeAdjustments.plus(net);
                coOwnerNetIncome = coOwnerNetIncome.plus(coOwnerNet);
                coOwnerOtherExpenses = coOwnerOtherExpenses.plus(rental.getCoOwnerOtherExpenses());
            }
        }

        // Group properties and disposed properties by depreciable class id.
        // Flipped properties disposed at a gain are deemed inventory throughout ownership (ITA s. 12(12)(b),
        // Reg. 1102(1)(b)), so they are not depreciable property.
        var classProperties = new HashMap<String, List<Property>>();
        var classDisposed = new HashMap<String, List<Property>>();
        var flippedClassIds = new HashSet<String>();
        for (var property : request.getProperties()) {
            var building = property.findBuilding().orElse(null);
            if (building == null || building.findClassId().isEmpty()) {
                continue;
            }
            String classId = building.findClassId().get();
            var disp = effectiveDisposition(property);
            if (disp != null && isFlippedPropertyGain(property, disp, rules)) {
                flippedClassIds.add(classId);
                continue;
            }
            classProperties.computeIfAbsent(classId, _ -> new ArrayList<>()).add(property);
            if (isBuildingDisposed(property)) {
                classDisposed.computeIfAbsent(classId, _ -> new ArrayList<>()).add(property);
            }
        }

        var classesPreCca =
                new ArrayList<ClassPreCca>(request.getDepreciableClasses().size());
        var classRefusals = new ArrayList<ValidationError>();
        var landReallocated = new HashMap<String, Money>();
        var adjustedBuildingProceeds = new HashMap<String, Money>();
        Money totalRecapture = Money.ZERO;
        Money totalTerminalLoss = Money.ZERO;

        for (int clsIdx = 0; clsIdx < request.getDepreciableClasses().size(); clsIdx++) {
            var cls = request.getDepreciableClasses().get(clsIdx);
            var allInClass = classProperties.getOrDefault(cls.getId(), List.of());
            var disposedInClass = classDisposed.getOrDefault(cls.getId(), List.of());
            boolean hasFlippedInClass = flippedClassIds.contains(cls.getId());
            if (hasFlippedInClass && !allInClass.isEmpty()) {
                classRefusals.add(ValidationError.builder()
                        .field("depreciableClasses[" + clsIdx + "]")
                        .message("a depreciable class cannot mix a flipped property (ITA s. 12(12)) with other"
                                + " buildings")
                        .build());
                classesPreCca.add(ClassPreCca.builder()
                        .cls(cls)
                        .additions(Money.ZERO)
                        .proceedsOfDispositions(Money.ZERO)
                        .uccAdjustment(Money.ZERO)
                        .baseForCca(Money.ZERO)
                        .maximumCca(Money.ZERO)
                        .recapture(Money.ZERO)
                        .terminalLoss(Money.ZERO)
                        .closingUccBeforeCca(cls.getUndepreciatedCapitalCost())
                        .build());
                continue;
            }
            if (hasFlippedInClass) {
                // Single-property flipped class: deemed inventory throughout ownership (ITA s. 12(12)(b),
                // Reg. 1102(1)(b)), so no additions, CCA, recapture, or terminal loss in the year.
                classesPreCca.add(ClassPreCca.builder()
                        .cls(cls)
                        .additions(Money.ZERO)
                        .proceedsOfDispositions(Money.ZERO)
                        .uccAdjustment(Money.ZERO)
                        .baseForCca(Money.ZERO)
                        .maximumCca(Money.ZERO)
                        .recapture(Money.ZERO)
                        .terminalLoss(Money.ZERO)
                        .closingUccBeforeCca(cls.getUndepreciatedCapitalCost())
                        .build());
                continue;
            }
            Money totalAdditions = Money.ZERO;
            Money riipBonusAdditions = Money.ZERO;
            Money nonRiipAdditions = Money.ZERO;
            for (var addition : cls.getAdditions()) {
                totalAdditions = totalAdditions.plus(addition.getCost());
                int afuYear = addition.getAvailableForUse().getYear();
                if (addition.isReacceleratedInvestmentIncentiveProperty()
                        && afuYear >= rules.getRiipAcquiredFrom()
                        && afuYear < rules.getRiipAvailableBefore()) {
                    if (afuYear < rules.getRiipBonusBefore()) {
                        riipBonusAdditions = riipBonusAdditions.plus(addition.getCost());
                    }
                } else {
                    nonRiipAdditions = nonRiipAdditions.plus(addition.getCost());
                }
            }

            Money proceedsOfDispositions = Money.ZERO;
            Money undepreciatedAfter;
            if (!disposedInClass.isEmpty()) {
                var items = new ArrayList<DepreciableItem>(disposedInClass.size());
                for (var prop : disposedInClass) {
                    items.add(depreciableItem(prop, propertiesById));
                }
                // ITA s. 248(1) "cost amount" (a): prior-year buildings in the class plus current-year additions
                // (without double-counting current-year buildings listed in both properties and class additions).
                Money openingClassCost = Money.ZERO;
                Money currentYearListedCost = Money.ZERO;
                for (var prop : allInClass) {
                    var building = prop.findBuilding().orElseThrow();
                    Money buildingCapitalCost = building.getCapitalCost()
                            .times(prop.effectiveIncomeUseShare())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                    if (Year.from(prop.getAcquisitionDate()).isBefore(request.getYear())) {
                        openingClassCost = openingClassCost.plus(buildingCapitalCost);
                    } else {
                        currentYearListedCost = currentYearListedCost.plus(buildingCapitalCost);
                    }
                }
                Money totalClassCapitalCost = openingClassCost.plus(totalAdditions.max(currentYearListedCost));
                var dispResult = dispositions.disposeDepreciableClass(DepreciableClassDispositionRequest.builder()
                        .undepreciatedCapitalCost(cls.getUndepreciatedCapitalCost())
                        .additions(totalAdditions)
                        .totalClassCapitalCost(totalClassCapitalCost)
                        .items(items)
                        .build());
                proceedsOfDispositions = dispResult.proceedsOfDispositions();
                undepreciatedAfter = dispResult.undepreciatedCapitalCostAfter();
                dispResult.landReallocated().forEach((landId, amt) -> landReallocated.merge(landId, amt, Money::plus));
                for (var itemDisp : dispResult.items()) {
                    adjustedBuildingProceeds.put(itemDisp.id(), itemDisp.deemedProceeds());
                }
            } else {
                undepreciatedAfter = cls.getUndepreciatedCapitalCost().plus(totalAdditions);
            }

            boolean hasPropertyAtYearEnd = cls.findHasPropertyAtYearEnd()
                    .orElseGet(() -> !allInClass.isEmpty()
                            ? (disposedInClass.size() < allInClass.size()
                                    || !cls.getAdditions().isEmpty())
                            : true);

            Money recapture = Money.ZERO;
            Money terminalLoss = Money.ZERO;
            Money uccAdjustment = Money.ZERO;
            Money baseForCca = Money.ZERO;
            Money maxCca = Money.ZERO;
            Money closingBeforeCca = Money.ZERO;

            if (undepreciatedAfter.isLessThan(Money.ZERO)) {
                recapture = undepreciatedAfter.negate();
            } else if (!hasPropertyAtYearEnd) {
                terminalLoss = undepreciatedAfter;
            } else {
                closingBeforeCca = undepreciatedAfter;
                // Reg. 1100(2): A.1(B.1) - 0.5(C)
                Money halfYearBase =
                        nonRiipAdditions.minus(proceedsOfDispositions).atLeastZero();
                Money excessDispositions =
                        proceedsOfDispositions.minus(nonRiipAdditions).atLeastZero();
                Money riipBase = riipBonusAdditions.minus(excessDispositions).atLeastZero();
                Money bonusAdj =
                        riipBase.times(rules.getRiipBonusFactor()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                Money halfYearAdj =
                        halfYearBase.times(rules.getHalfYearFactor()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                uccAdjustment = bonusAdj.minus(halfYearAdj);
                baseForCca = undepreciatedAfter.plus(uccAdjustment).atLeastZero();
                Money fullYearCca = baseForCca
                        .times(rules.ccaRateForClass(cls.getClassNumber()))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                var days = request.findTaxationYearDays().orElse(null);
                Money proratedCca = (days != null && days < DAYS_IN_FULL_YEAR)
                        ? fullYearCca
                                .toWorking()
                                .proRata(days, DAYS_IN_FULL_YEAR)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        : fullYearCca;
                maxCca = proratedCca.min(undepreciatedAfter);
            }
            totalRecapture = totalRecapture.plus(recapture);
            totalTerminalLoss = totalTerminalLoss.plus(terminalLoss);
            classesPreCca.add(ClassPreCca.builder()
                    .cls(cls)
                    .additions(totalAdditions)
                    .proceedsOfDispositions(proceedsOfDispositions)
                    .uccAdjustment(uccAdjustment)
                    .baseForCca(baseForCca)
                    .maximumCca(maxCca)
                    .recapture(recapture)
                    .terminalLoss(terminalLoss)
                    .closingUccBeforeCca(closingBeforeCca)
                    .build());
        }

        Money incomeBeforeCca = coOwnerNetIncome
                .minus(coOwnerOtherExpenses)
                .plus(totalRecapture)
                .minus(totalTerminalLoss);
        @Nullable
        Money ccaRentalLimit = (request.getOwner().getType() == OwnerType.CORPORATION
                        && request.getOwner().isPrincipalBusinessRealProperty())
                ? null
                : incomeBeforeCca.atLeastZero();

        return RentalAndClassAnalysis.builder()
                .rentalSummaries(rentalSummaries)
                .grossRentalIncome(grossRentalIncome)
                .netBeforeAdjustments(netBeforeAdjustments)
                .coOwnerNetIncome(coOwnerNetIncome)
                .coOwnerOtherExpenses(coOwnerOtherExpenses)
                .classesPreCca(classesPreCca)
                .totalRecapture(totalRecapture)
                .totalTerminalLoss(totalTerminalLoss)
                .ccaRentalLimit(ccaRentalLimit)
                .landReallocated(landReallocated)
                .adjustedBuildingProceeds(adjustedBuildingProceeds)
                .refusals(classRefusals)
                .build();
    }

    private static DepreciableItem depreciableItem(Property prop, Map<String, Property> propertiesById) {
        var building = prop.findBuilding().orElseThrow();
        Rate incomeShare = prop.effectiveIncomeUseShare();
        Money buildingCapitalCost =
                building.getCapitalCost().times(incomeShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        var disp = effectiveDisposition(prop);
        Money rawBuildingProceeds;
        Money buildingOutlays;
        Money embeddedLandProceeds = Money.ZERO;
        if (disp != null) {
            // ITA s. 13(21.1)(a) operates on pre-outlay fair market value, scaled by income-earning share
            // (s. 13(7)(c)); ITA s. 13(21) element F subtracts allocable disposition outlays from UCC.
            Money incomeProceeds =
                    disp.getProceedsOfDisposition().times(incomeShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money incomeOutlays =
                    disp.getOutlaysAndExpenses().times(incomeShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            rawBuildingProceeds = disp.findBuildingProceeds()
                    .orElse(disp.getProceedsOfDisposition())
                    .times(incomeShare)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            buildingOutlays = buildingOutlays(incomeOutlays, incomeProceeds, rawBuildingProceeds);
            embeddedLandProceeds = incomeProceeds.minus(rawBuildingProceeds).atLeastZero();
        } else {
            // Elected s. 45(3) to-personal change of use: s. 45(3) suspends only s. 45(1)(a)/(c) and does not affect
            // ITA s. 13(7)(a), which deems the building disposed of at FMV while the taxpayer retains the land.
            var changeOfUse = prop.findChangeOfUse().orElseThrow();
            rawBuildingProceeds = changeOfUse
                    .findBuildingFairMarketValue()
                    .orElse(changeOfUse.getFairMarketValue())
                    .times(incomeShare)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            buildingOutlays = Money.ZERO;
        }

        @Nullable SubjacentLand subjacentLand = null;
        boolean subjacentLandOwnedNotAtArmsLength = false;
        var landId = building.findSubjacentLandId().orElse(null);
        if (landId != null) {
            var landProp = getRequired(propertiesById, landId);
            var landDisp = effectiveDisposition(landProp);
            if (landDisp != null) {
                Rate landIncomeShare = landProp.effectiveIncomeUseShare();
                subjacentLand = SubjacentLand.builder()
                        .id(landId)
                        .fairMarketValue(landDisp.getProceedsOfDisposition()
                                .times(landIncomeShare)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .adjustedCostBase(landProp.getAdjustedCostBase()
                                .times(landIncomeShare)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .capitalGainsWithinThreeYears(Money.ZERO)
                        .build();
            } else {
                subjacentLandOwnedNotAtArmsLength = true;
            }
        } else if (disp == null) {
            subjacentLandOwnedNotAtArmsLength = true;
        } else if (embeddedLandProceeds.isPositive()) {
            Money incomeAcb =
                    prop.getAdjustedCostBase().times(incomeShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            subjacentLand = SubjacentLand.builder()
                    .id(prop.getId())
                    .fairMarketValue(embeddedLandProceeds)
                    .adjustedCostBase(incomeAcb.minus(buildingCapitalCost).atLeastZero())
                    .capitalGainsWithinThreeYears(Money.ZERO)
                    .build();
        }

        return DepreciableItem.builder()
                .id(prop.getId())
                .capitalCost(buildingCapitalCost)
                .fairMarketValue(rawBuildingProceeds)
                .outlaysAndExpenses(buildingOutlays)
                .rolledOver(false)
                .subjacentLand(subjacentLand)
                .subjacentLandOwnedNotAtArmsLength(subjacentLandOwnedNotAtArmsLength)
                .build();
    }

    TablesUsed tablesUsed(Year year) {
        return tablesUsed;
    }

    private DispositionOutcome dispose(
            Property property,
            Disposition disposition,
            Owner owner,
            Money landReallocated,
            @Nullable Money adjustedBuildingProceeds) {
        Rate incomeShare = property.effectiveIncomeUseShare();
        Rate personalShare = incomeShare.complement();

        Money personalProceeds = Money.ZERO;
        Money personalGain = Money.ZERO;
        @Nullable PrincipalResidenceExemption pre = null;
        if (!personalShare.isZero()) {
            personalProceeds = disposition
                    .getProceedsOfDisposition()
                    .times(personalShare)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money personalRawGain = personalRawGain(property, disposition, rules.getPersonalUseFloor());
            if (owner.getType() == OwnerType.INDIVIDUAL && property.getType() == PropertyType.HOUSING_UNIT) {
                LocalDate effectiveAcquisition = effectiveAcquisitionDate(property);
                int yearsOwned = disposition.getDate().getYear() - effectiveAcquisition.getYear() + 1;
                var designated = property.findYearsDesignated().orElse(List.of()).stream()
                        .sorted()
                        .toList();
                boolean designatedAtAnyTime = !designated.isEmpty();
                int residentDesignated =
                        (int) designated.stream().filter(owner::residentIn).count();
                boolean residentInAcquisitionYear = owner.residentIn(effectiveAcquisition.getYear());
                Money exemption = dispositions.principalResidenceExemption(
                        personalRawGain,
                        yearsOwned,
                        residentDesignated,
                        designatedAtAnyTime,
                        residentInAcquisitionYear);
                int numerator = designatedAtAnyTime ? residentDesignated + (residentInAcquisitionYear ? 1 : 0) : 0;
                pre = PrincipalResidenceExemption.builder()
                        .gainBeforeExemption(personalRawGain.atLeastZero())
                        .yearsOwned(yearsOwned)
                        .yearsDesignated(designated)
                        .numerator(numerator)
                        .exemption(exemption)
                        .build();
                personalGain = personalRawGain.minus(exemption).atLeastZero();
            } else {
                personalGain = personalRawGain.atLeastZero();
            }
        }

        IncomePortion income = incomePortion(property, disposition, landReallocated, adjustedBuildingProceeds);
        var propDisp = PropertyDisposition.builder()
                .propertyId(property.getId())
                .type(property.getType())
                .personalUse(property.isPersonalUse())
                .proceedsOfDisposition(personalProceeds.plus(income.proceeds()))
                .adjustedCostBase(property.getAdjustedCostBase())
                .outlaysAndExpenses(disposition.getOutlaysAndExpenses())
                .capitalGain(personalGain.plus(income.gain()))
                .principalResidenceExemption(pre)
                .buildingProceeds(
                        adjustedBuildingProceeds != null
                                ? adjustedBuildingProceeds
                                : disposition
                                        .findBuildingProceeds()
                                        .map(p -> !incomeShare.isZero()
                                                ? p.times(incomeShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                                                : p)
                                        .orElse(null))
                .landReallocated(landReallocated)
                .build();
        return DispositionOutcome.builder()
                .disposition(propDisp)
                .realEstateProceeds(income.proceeds())
                .realEstateGain(income.gain())
                .personalUseGain(personalGain)
                .flippedPropertyBusinessIncome(Money.ZERO)
                .build();
    }

    /**
     * ITA s. 12(12): deemed adventure or concern in the nature of trade; proceeds less cost (s. 10(1.01)) and selling
     * outlays are business income, with losses deemed nil under s. 12(14) and no capital gain or PRE.
     */
    private static DispositionOutcome disposeFlipped(Property property, Disposition disposition) {
        Money proceeds = disposition.getProceedsOfDisposition();
        Money cost = property.getAdjustedCostBase();
        Money outlays = disposition.getOutlaysAndExpenses();
        Money businessIncome = proceeds.minus(cost).minus(outlays).atLeastZero();
        var propDisp = PropertyDisposition.builder()
                .propertyId(property.getId())
                .type(property.getType())
                .personalUse(property.isPersonalUse())
                .proceedsOfDisposition(proceeds)
                .adjustedCostBase(cost)
                .outlaysAndExpenses(outlays)
                .capitalGain(Money.ZERO)
                .flippedProperty(true)
                .businessIncome(businessIncome)
                .build();
        return DispositionOutcome.builder()
                .disposition(propDisp)
                .realEstateProceeds(Money.ZERO)
                .realEstateGain(Money.ZERO)
                .personalUseGain(Money.ZERO)
                .flippedPropertyBusinessIncome(businessIncome)
                .build();
    }

    private static IncomePortion incomePortion(
            Property property,
            Disposition disposition,
            Money landReallocated,
            @Nullable Money adjustedBuildingProceeds) {
        Rate incomeShare = property.effectiveIncomeUseShare();
        if (incomeShare.isZero()) {
            return IncomePortion.builder().proceeds(Money.ZERO).gain(Money.ZERO).build();
        }
        Money incomeProceeds = disposition
                .getProceedsOfDisposition()
                .times(incomeShare)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money incomeAcb =
                property.getAdjustedCostBase().times(incomeShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money incomeOutlays =
                disposition.getOutlaysAndExpenses().times(incomeShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        var building = property.findBuilding().orElse(null);
        if (building == null) {
            Money effectiveProceeds = incomeProceeds.minus(landReallocated).atLeastZero();
            Money gain = effectiveProceeds.minus(incomeAcb).minus(incomeOutlays);
            return IncomePortion.builder()
                    .proceeds(effectiveProceeds)
                    .gain(gain)
                    .build();
        }
        Money rawBuildingProceeds = disposition
                .findBuildingProceeds()
                .orElse(disposition.getProceedsOfDisposition())
                .times(incomeShare)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money effectiveBuildingProceeds =
                adjustedBuildingProceeds != null ? adjustedBuildingProceeds : rawBuildingProceeds;
        Money buildingCost =
                building.getCapitalCost().times(incomeShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money landProceeds =
                incomeProceeds.minus(rawBuildingProceeds).minus(landReallocated).atLeastZero();
        Money landCost = incomeAcb.minus(buildingCost).atLeastZero();
        Money buildingOutlays = buildingOutlays(incomeOutlays, incomeProceeds, rawBuildingProceeds);
        Money landOutlays = incomeOutlays.minus(buildingOutlays);
        // ITA s. 39(1)(b)(i): a taxpayer cannot have a capital loss on depreciable property.
        Money buildingGain = effectiveBuildingProceeds
                .minus(buildingCost)
                .minus(buildingOutlays)
                .atLeastZero();
        Money landGain = landProceeds.minus(landCost).minus(landOutlays);
        return IncomePortion.builder()
                .proceeds(effectiveBuildingProceeds.plus(landProceeds))
                .gain(buildingGain.plus(landGain))
                .build();
    }

    private static Money buildingOutlays(Money incomeOutlays, Money incomeProceeds, Money rawBuildingProceeds) {
        if (incomeOutlays.isZero()) {
            return Money.ZERO;
        }
        if (incomeProceeds.isPositive()) {
            return incomeOutlays
                    .proRata(rawBuildingProceeds, incomeProceeds)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        return incomeOutlays;
    }

    static boolean isFlippedPropertyGain(Property property, Disposition disposition, RealPropertyRules rules) {
        return isFlippedProperty(property, disposition, rules)
                && hasPreExemptionGain(property, disposition, rules.getPersonalUseFloor())
                && disposition
                        .getProceedsOfDisposition()
                        .minus(property.getAdjustedCostBase())
                        .minus(disposition.getOutlaysAndExpenses())
                        .isGreaterThan(Money.ZERO);
    }

    private static boolean hasPreExemptionGain(Property property, Disposition disposition, Money personalUseFloor) {
        Money personalGain = personalRawGain(property, disposition, personalUseFloor);
        Money incomeGain = incomeRawGain(property, disposition);
        return personalGain.plus(incomeGain).isGreaterThan(Money.ZERO);
    }

    private static Money incomeRawGain(Property property, Disposition disposition) {
        Rate incomeShare = property.effectiveIncomeUseShare();
        if (incomeShare.isZero()) {
            return Money.ZERO;
        }
        Money proceeds = disposition
                .getProceedsOfDisposition()
                .times(incomeShare)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money cost = property.getAdjustedCostBase().times(incomeShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money outlays =
                disposition.getOutlaysAndExpenses().times(incomeShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return proceeds.minus(cost).minus(outlays);
    }

    /**
     * ITA s. 13(7)(b): lesser of FMV and (cost + 1/2 * max(0, FMV - cost)) when a personal-use property begins earning
     * income without a s. 45(2) election.
     */
    static Money section13Sub7BBuildingCost(Property property, RealPropertyCalculator.ChangeOfUse changeOfUse) {
        Money buildingFmv = changeOfUse.findBuildingFairMarketValue().orElse(changeOfUse.getFairMarketValue());
        Money buildingCost =
                property.findBuilding().map(Building::getCapitalCost).orElse(property.getAdjustedCostBase());
        Money halfGain = buildingFmv
                .minus(buildingCost)
                .atLeastZero()
                .dividedBy(2)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return buildingFmv.min(buildingCost.plus(halfGain));
    }

    static @Nullable Disposition effectiveDisposition(Property property) {
        var explicit = property.findDisposition().orElse(null);
        if (explicit != null) {
            return explicit;
        }
        var changeOfUse = property.findChangeOfUse().orElse(null);
        if (changeOfUse == null
                || Boolean.TRUE.equals(changeOfUse.findElection().orElse(false))) {
            return null;
        }
        return Disposition.builder()
                .date(changeOfUse.getDate())
                .proceedsOfDisposition(changeOfUse.getFairMarketValue())
                .buildingProceeds(changeOfUse.findBuildingFairMarketValue().orElse(null))
                .kind(DispositionKind.CHANGE_OF_USE)
                .build();
    }

    private static boolean isBuildingDisposed(Property property) {
        if (property.findDisposition().isPresent()) {
            return true;
        }
        var changeOfUse = property.findChangeOfUse().orElse(null);
        // ITA s. 13(7)(a) deems a depreciable building disposed of at FMV on any to-personal change of use;
        // unlike s. 45(2), s. 45(3) suspends only s. 45(1)(a)/(c) and does not affect s. 13(7)(a).
        return changeOfUse != null && !changeOfUse.isToIncome();
    }

    /**
     * Raw pre-exemption gain on the personal-use portion of a property under ss. 45(1)(b) and 46(1); zero when the
     * property is 100% income-earning.
     */
    static Money personalRawGain(Property property, Disposition disposition, Money personalUseFloor) {
        Rate personalShare = property.effectiveIncomeUseShare().complement();
        if (personalShare.isZero()) {
            return Money.ZERO;
        }
        Money proceeds = disposition
                .getProceedsOfDisposition()
                .times(personalShare)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money cost = property.getAdjustedCostBase().times(personalShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money outlays =
                disposition.getOutlaysAndExpenses().times(personalShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return proceeds.max(personalUseFloor).minus(cost.max(personalUseFloor)).minus(outlays);
    }

    boolean isFlippedHoldingPeriod(LocalDate acquisitionDate, LocalDate dispositionDate) {
        return !dispositionDate.isBefore(rules.getFlippedPropertyFrom())
                && ChronoUnit.DAYS.between(acquisitionDate, dispositionDate) < rules.getFlippedPropertyDays();
    }

    static boolean isFlippedProperty(Property property, Disposition disposition, RealPropertyRules rules) {
        return property.getType() == PropertyType.HOUSING_UNIT
                && property.isLocatedInCanada()
                && disposition.getKind() != DispositionKind.DEATH
                && !disposition.getDate().isBefore(rules.getFlippedPropertyFrom())
                && disposition.findFlippedPropertyEvent().isEmpty()
                && ChronoUnit.DAYS.between(property.getAcquisitionDate(), disposition.getDate())
                        < rules.getFlippedPropertyDays();
    }

    static LocalDate effectiveAcquisitionDate(Property property) {
        return property.findRolledOverFrom()
                .map(RolledOverFrom::getAcquisitionDate)
                .orElse(property.getAcquisitionDate());
    }

    static Set<Integer> eligibleDesignationYears(Property property, Disposition disposition) {
        var years = new HashSet<Integer>();
        int dispositionYear = disposition.getDate().getYear();
        var rolledOver = property.findRolledOverFrom().orElse(null);
        if (rolledOver != null) {
            int start = rolledOver.getAcquisitionDate().getYear();
            for (Year y : rolledOver.getDeemedPrincipalResidenceYears()) {
                int yearValue = y.getValue();
                if (yearValue >= start && yearValue <= dispositionYear) {
                    years.add(yearValue);
                }
            }
        }
        if (property.isOrdinarilyInhabited()) {
            for (int y = property.getAcquisitionDate().getYear(); y <= dispositionYear; y++) {
                years.add(y);
            }
        }
        return years;
    }

    private static @Nullable DesignationBox designationBox(
            int designatedProperties, @Nullable PrincipalResidenceExemption singleDesignated) {
        if (designatedProperties == 0) {
            return null;
        }
        if (designatedProperties > 1) {
            return DesignationBox.MULTIPLE_PROPERTIES;
        }
        var pre = singleDesignated;
        if (pre != null && pre.yearsDesignated().size() >= pre.yearsOwned() - 1) {
            return DesignationBox.ALL_OR_ALL_BUT_ONE_YEAR;
        }
        return DesignationBox.SOME_YEARS;
    }
}
