package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.estate.PropertyAtDeath.CcaClass;
import com.jagsits.financial.estate.PropertyAtDeath.Disposition;
import com.jagsits.financial.estate.PropertyAtDeath.Income;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.realty.RealPropertyDispositions;
import com.jagsits.financial.realty.RealPropertyDispositions.DepreciableClassDispositionRequest;
import com.jagsits.financial.realty.RealPropertyDispositions.DepreciableItem;
import com.jagsits.financial.realty.RealPropertyDispositions.SubjacentLand;
import java.math.RoundingMode;
import java.time.Year;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultPropertyAtDeathCalculator implements PropertyAtDeathCalculator {

    /** s. 46(1): a personal-use property's cost base and proceeds are each at least this. */
    private final PersonalTaxRules personalTaxRules;

    private final PropertyAtDeathRules rules;
    private final RealPropertyDispositions realty;
    private final String engineVersion;

    @Override
    public PropertyAtDeath calculate(PropertyAtDeathRequest asked) {
        var request = withIncomeUseParts(asked);
        Year year = request.getYear();
        var children = childrenStatus(request, year);
        var depreciable = depreciableClasses(request);
        var dispositions = request.getProperties().stream()
                .map(property -> switch (property.getType()) {
                    case DEPRECIABLE_PROPERTY -> depreciable.disposition(property.getId());
                    case CAPITAL_PROPERTY ->
                        dispose(request, property, depreciable.landReallocated(property.getId()), children);
                    default -> dispose(request, property, Money.ZERO, children);
                })
                .toList();
        TablesUsed used = request.getChildrenOrGrandchildren().isEmpty()
                ? tablesUsed(year)
                : tablesUsed(year).plus(rules.financialDependencyTablesUsed(year));
        return PropertyAtDeath.builder()
                .engine(Engine.of(engineVersion, used))
                .year(year)
                .properties(dispositions)
                .depreciableClasses(depreciable.classes())
                .finalReturn(
                        finalReturn(year, dispositions, depreciable.classes().values()))
                .spouse(spouse(request, dispositions))
                .childrenOrGrandchildren(childrenOrGrandchildren(request, dispositions, children))
                .build();
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return personalTaxRules.tablesUsed(year);
    }

    /**
     * A residence used partly to earn income is three properties, under its id: its building's income share,
     * depreciable property at that share of the building's capital cost and value (s. 13(7)(c)), on the land's income
     * share, capital property at that share of the land's cost (the residence's less the building's) and value; and
     * the rest, the residence at the rest of its cost and value (s. 45(1)(b)).
     */
    private PropertyAtDeathRequest withIncomeUseParts(PropertyAtDeathRequest request) {
        return request.withProperties(request.getProperties().stream()
                .flatMap(property -> property.findIncomeUseShare()
                        .map(share -> incomeUseParts(property, share))
                        .orElse(Stream.of(property)))
                .toList());
    }

    private Stream<Property> incomeUseParts(Property residence, Rate share) {
        var split = realty.splitIncomeUse(
                residence.getFairMarketValue(),
                residence.getAdjustedCostBase(),
                residence.findBuildingFairMarketValue().orElseThrow(),
                residence.getCapitalCost(),
                share);
        var personal = residence.toBuilder()
                .fairMarketValue(split.personalValue())
                .adjustedCostBase(split.personalCost())
                .incomeUseShare(null)
                .buildingFairMarketValue(null)
                .classId(null)
                .capitalCost(null)
                .capitalGainsWithinThreeYears(Money.ZERO)
                .build();
        var building = Property.builder()
                .id(residence.getId())
                .type(Type.DEPRECIABLE_PROPERTY)
                .fairMarketValue(split.buildingValue())
                .deceasedShare(residence.getDeceasedShare())
                .passesTo(residence.getPassesTo())
                .childOrGrandchildId(residence.findChildOrGrandchildId().orElse(null))
                .vestedIndefeasibly(residence.isVestedIndefeasibly())
                .subsection70_5Elected(residence.isSubsection70_5Elected())
                .classId(residence.getClassId())
                .building(true)
                .capitalCost(split.buildingCost())
                .subjacentLandId(residence.getId())
                .build();
        var land = Property.builder()
                .id(residence.getId())
                .type(Type.CAPITAL_PROPERTY)
                .fairMarketValue(split.landValue())
                .adjustedCostBase(split.landCost())
                .deceasedShare(residence.getDeceasedShare())
                .passesTo(residence.getPassesTo())
                .childOrGrandchildId(residence.findChildOrGrandchildId().orElse(null))
                .vestedIndefeasibly(residence.isVestedIndefeasibly())
                .subsection70_5Elected(residence.isSubsection70_5Elected())
                .capitalGainsWithinThreeYears(residence
                        .getCapitalGainsWithinThreeYears()
                        .times(share)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
        return Stream.of(personal, building, land);
    }

    /** @param reallocated what s. 13(21.1)(a) moved from land's proceeds to its building's */
    private Disposition dispose(
            PropertyAtDeathRequest request, Property property, Money reallocated, Map<String, ChildStatus> children) {
        Money value = valueOf(property);
        var disposition = disposition(property, value);
        return switch (property.getType()) {
            case CAPITAL_PROPERTY, PRINCIPAL_RESIDENCE ->
                capitalProperty(request, property, value, reallocated, disposition);
            case DEPRECIABLE_PROPERTY ->
                throw new IllegalStateException("Disposed of with its class: " + property.getId());
            case RRSP -> rrsp(property, value, disposition, children);
            case RRIF -> rrif(property, value, disposition, children);
            // s. 146.2: nothing is income at the death; a successor holder holds it on as their own TFSA.
            case TFSA ->
                disposition
                        .rolledOver(property.getPassesTo() == PassesTo.SUCCESSOR)
                        .build();
            case FHSA -> fhsa(property, value, disposition);
        };
    }

    /** The deceased's interest's value, written to the cent as Schedule 3's proceeds and the slips' boxes have it. */
    private static Money valueOf(Property property) {
        return property.getFairMarketValue()
                .times(property.getDeceasedShare())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private Disposition.DispositionBuilder disposition(Property property, Money value) {
        PassesTo passesTo = property.getPassesTo();
        boolean toSpouse =
                passesTo == PassesTo.SPOUSE || passesTo == PassesTo.SPOUSE_TRUST || passesTo == PassesTo.SUCCESSOR;
        return Disposition.builder()
                .propertyId(property.getId())
                .type(property.getType())
                .passesTo(passesTo)
                .fairMarketValue(value)
                .deemedProceeds(Money.ZERO)
                .adjustedCostBase(Money.ZERO)
                .principalResidenceExemption(Money.ZERO)
                .capitalGain(Money.ZERO)
                .recipientCost(Money.ZERO)
                .recipientCapitalCost(Money.ZERO)
                .depreciationDeemedAllowed(Money.ZERO)
                .rolledOver(false)
                .rrspDeemedReceived(Money.ZERO)
                .refundOfPremiums(Money.ZERO)
                .rrifDeemedReceived(Money.ZERO)
                .designatedBenefit(Money.ZERO)
                .eligibleAmount(Money.ZERO)
                .toEstate(passesTo == PassesTo.ESTATE ? value : Money.ZERO)
                .toSpouse(toSpouse ? value : Money.ZERO)
                .toChildOrGrandchild(passesTo == PassesTo.CHILD_OR_GRANDCHILD ? value : null);
    }

    /**
     * Deemed sold at its value immediately before the death (s. 70(5)(a)), or at its adjusted cost base where it
     * passes to the spouse or a spouse trust and vests in them, both resident in Canada, unless the legal representative
     * elects out (s. 70(6), (6.2)). A residence is personal-use property: its gain is worked out with its cost base and
     * proceeds each at least $1,000 (s. 46(1), for Subdivision C only, so the recipient's cost is the proceeds before
     * it), reduced by its years designated (s. 40(2)(b)), and its loss is nil (s. 40(2)(g)(iii)). Land under a building
     * whose proceeds s. 13(21.1)(a) raised has its own lowered as much, to nil at most ("the amount, if any, by which"
     * (iii) exceeds (iv)); disposed of under s. 70(5)(a), it is acquired
     * at them (s. 70(5)(d)(ii)), rolled over at its adjusted cost base still (s. 70(6)(d)(ii): s. 13(21.1)(a) leaves the
     * cost to the purchaser of the land as it would be without it).
     */
    private Disposition capitalProperty(
            PropertyAtDeathRequest request,
            Property property,
            Money value,
            Money reallocated,
            Disposition.DispositionBuilder disposition) {
        Money cost = costOf(property);
        boolean rolledOver = rollsOver(request, property);
        Money proceeds = (rolledOver ? cost : value).minus(reallocated).atLeastZero();
        Money gain = proceeds.minus(cost);
        Money exemption = Money.ZERO;
        if (property.getType() == Type.PRINCIPAL_RESIDENCE) {
            var personalUse = realty.personalUseGain(
                    proceeds,
                    cost,
                    rules.personalUseFloor(),
                    property.findYearsOwned().orElseThrow(),
                    property.findDesignatedYears().map(List::size).orElse(0),
                    property.findResidentInCanadaInAcquisitionYear().orElse(true));
            exemption = personalUse.exemption();
            gain = personalUse.capitalGain();
        }
        return disposition
                .deemedProceeds(proceeds)
                .adjustedCostBase(cost)
                .principalResidenceExemption(exemption)
                .capitalGain(gain)
                .recipientCost(rolledOver ? cost : proceeds)
                .rolledOver(rolledOver)
                .build();
    }

    /** The deceased's interest's adjusted cost base, written to the cent as Schedule 3's column has it. */
    private static Money costOf(Property property) {
        return property.getAdjustedCostBase()
                .times(property.getDeceasedShare())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * The deceased's depreciable property, class by class: all of each class disposed of, its properties in the
     * request's order (the legal representative's to choose, T4011: each one's cost amount of what's left of the class).
     */
    private Depreciated depreciableClasses(PropertyAtDeathRequest request) {
        var dispositions = new HashMap<String, Disposition>();
        var reallocated = new HashMap<String, Money>();
        var classes = new LinkedHashMap<String, CcaClass>();
        for (var depreciableClass : request.getDepreciableClasses()) {
            var properties = request.getProperties().stream()
                    .filter(p -> p.getType() == Type.DEPRECIABLE_PROPERTY
                            && p.getClassId().equals(depreciableClass.getId()))
                    .toList();
            classes.put(
                    depreciableClass.getId(),
                    depreciate(request, depreciableClass, properties, dispositions, reallocated));
        }
        return Depreciated.builder()
                .dispositions(dispositions)
                .landReallocated(reallocated)
                .classes(classes)
                .build();
    }

    /**
     * Each property's proceeds take the lesser of them and its capital cost off the class (s. 13(21) "undepreciated
     * capital cost" F); what's left once all of it is disposed of is recaptured where negative (s. 13(1)), else a
     * terminal loss (s. 20(16)).
     */
    private CcaClass depreciate(
            PropertyAtDeathRequest request,
            DepreciableClass depreciableClass,
            List<Property> properties,
            Map<String, Disposition> dispositions,
            Map<String, Money> reallocated) {
        var items = properties.stream()
                .map(property -> {
                    var land = property.findSubjacentLandId()
                            .map(id -> request.getProperties().stream()
                                    .filter(p -> p.getType() == Type.CAPITAL_PROPERTY
                                            && p.getId().equals(id))
                                    .findFirst()
                                    .orElseThrow())
                            .map(l -> SubjacentLand.builder()
                                    .id(l.getId())
                                    .fairMarketValue(valueOf(l))
                                    .adjustedCostBase(costOf(l))
                                    .capitalGainsWithinThreeYears(l.getCapitalGainsWithinThreeYears())
                                    .build())
                            .orElse(null);
                    return DepreciableItem.builder()
                            .id(property.getId())
                            .fairMarketValue(valueOf(property))
                            .capitalCost(capitalCost(property))
                            .outlaysAndExpenses(Money.ZERO)
                            .rolledOver(rollsOver(request, property))
                            .subjacentLandOwnedNotAtArmsLength(property.isSubjacentLandOwnedNotAtArmsLength())
                            .subjacentLand(land)
                            .build();
                })
                .toList();
        Money totalClassCapitalCost =
                Money.sum(items.stream().map(DepreciableItem::capitalCost).toList());
        var disposed = realty.disposeDepreciableClass(DepreciableClassDispositionRequest.builder()
                .undepreciatedCapitalCost(depreciableClass.getUndepreciatedCapitalCost())
                .additions(depreciableClass.getAdditions())
                .totalClassCapitalCost(totalClassCapitalCost)
                .items(items)
                .build());
        disposed.landReallocated().forEach((landId, amount) -> reallocated.merge(landId, amount, Money::plus));
        for (int i = 0; i < properties.size(); i++) {
            var property = properties.get(i);
            var item = disposed.items().get(i);
            Money capitalCost = capitalCost(property);
            dispositions.put(
                    property.getId(),
                    disposition(property, valueOf(property))
                            .deemedProceeds(item.deemedProceeds())
                            .adjustedCostBase(capitalCost)
                            .capitalGain(item.capitalGain())
                            .recipientCost(item.recipientCost())
                            .recipientCapitalCost(item.recipientCapitalCost())
                            .depreciationDeemedAllowed(item.depreciationDeemedAllowed())
                            .rolledOver(item.rolledOver())
                            .build());
        }
        return CcaClass.builder()
                .classNumber(depreciableClass.getClassNumber())
                .incomeFrom(depreciableClass.getIncomeFrom())
                .businessName(depreciableClass.findBusinessName().orElse(null))
                .undepreciatedCapitalCost(depreciableClass.getUndepreciatedCapitalCost())
                .additions(depreciableClass.getAdditions())
                .proceedsOfDispositions(disposed.proceedsOfDispositions())
                .undepreciatedCapitalCostAfter(disposed.undepreciatedCapitalCostAfter())
                .recapturedCapitalCostAllowance(disposed.recapturedCapitalCostAllowance())
                .terminalLoss(disposed.terminalLoss())
                .build();
    }

    /** The deceased's interest's capital cost, written to the cent as T776's and T2125's Area B have it. */
    private static Money capitalCost(Property property) {
        return property.getCapitalCost()
                .times(property.getDeceasedShare())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static boolean rollsOver(PropertyAtDeathRequest request, Property property) {
        boolean toSpouse = switch (property.getPassesTo()) {
            case SPOUSE ->
                request.findSpouse()
                        .map(PropertyAtDeathCalculator.Spouse::isResidentInCanadaImmediatelyBeforeDeath)
                        .orElse(false);
            case SPOUSE_TRUST -> true;
            case ESTATE, SUCCESSOR, CHILD_OR_GRANDCHILD -> false;
        };
        return toSpouse
                && request.isResidentInCanadaImmediatelyBeforeDeath()
                && property.isVestedIndefeasibly()
                && !property.isSubsection70_5Elected();
    }

    /**
     * Its value deemed received by the deceased immediately before the death (s. 146(8.8)), less what is paid to a
     * qualifying survivor (the spouse or a financially dependent child or grandchild, s. 146(1)(b)) as a refund of
     * premiums (s. 146(8.9)): their income instead.
     */
    private static Disposition rrsp(
            Property property,
            Money value,
            Disposition.DispositionBuilder disposition,
            Map<String, ChildStatus> children) {
        boolean qualifying = property.getPassesTo() == PassesTo.SPOUSE
                || (property.getPassesTo() == PassesTo.CHILD_OR_GRANDCHILD
                        && childStatus(property, children).dependent());
        Money refund = qualifying ? value : Money.ZERO;
        return disposition
                .rrspDeemedReceived(value)
                .refundOfPremiums(refund)
                .rolledOver(qualifying)
                .build();
    }

    /**
     * A successor annuitant takes the fund on, so the deceased was not its last annuitant and nothing is deemed
     * received; otherwise its value is the deceased's (s. 146.3(6)), less a designated benefit paid to the spouse or a
     * financially dependent child or grandchild (s. 146.3(1), (6.2): all of it, at the value at death). The spouse or
     * infirm child or grandchild may transfer its eligible amount (s. 60(l)(v)(B.2)): the benefit less the year's
     * minimum amount not yet received (s. 146.3(6.11), D = A; s. 257 floors at nil; nil for a non-infirm child).
     */
    private static Disposition rrif(
            Property property,
            Money value,
            Disposition.DispositionBuilder disposition,
            Map<String, ChildStatus> children) {
        return switch (property.getPassesTo()) {
            case SUCCESSOR -> disposition.rolledOver(true).build();
            case SPOUSE ->
                disposition
                        .rrifDeemedReceived(value)
                        .designatedBenefit(value)
                        .eligibleAmount(value.minus(unpaidMinimum(property)).atLeastZero())
                        .rolledOver(true)
                        .build();
            case CHILD_OR_GRANDCHILD -> {
                var status = childStatus(property, children);
                if (!status.dependent()) {
                    yield disposition.rrifDeemedReceived(value).build();
                }
                Money eligible = status.child().isInfirm()
                        ? value.minus(unpaidMinimum(property)).atLeastZero()
                        : Money.ZERO;
                yield disposition
                        .rrifDeemedReceived(value)
                        .designatedBenefit(value)
                        .eligibleAmount(eligible)
                        .rolledOver(true)
                        .build();
            }
            case ESTATE, SPOUSE_TRUST -> disposition.rrifDeemedReceived(value).build();
        };
    }

    private static Money unpaidMinimum(Property property) {
        Money minimum = property.getMinimumAmount();
        return minimum.minus(property.getReceivedInTheYear().min(minimum));
    }

    private static ChildStatus childStatus(Property property, Map<String, ChildStatus> children) {
        return getRequired(children, property.findChildOrGrandchildId().orElseThrow());
    }

    private Map<String, ChildStatus> childrenStatus(PropertyAtDeathRequest request, Year year) {
        if (request.getChildrenOrGrandchildren().isEmpty()) {
            return Map.of();
        }
        var inflation = request.inflationIndex();
        var statuses = new LinkedHashMap<String, ChildStatus>();
        for (var child : request.getChildrenOrGrandchildren()) {
            boolean dependent = child.findFinanciallyDependent()
                    .orElseGet(() -> child.financiallyDependentAgainst(
                            rules.financialDependencyThreshold(year, inflation, child.isInfirm())));
            statuses.put(
                    child.getId(),
                    ChildStatus.builder().child(child).dependent(dependent).build());
        }
        return statuses;
    }

    private Income finalReturn(Year year, List<Disposition> dispositions, Collection<CcaClass> classes) {
        Money gains = sum(dispositions, Disposition::capitalGain);
        return Income.NONE.toBuilder()
                .totalCapitalGains(gains)
                .taxableCapitalGains(gains.times(personalTaxRules.capitalGainsInclusionRate(year))
                        .atLeastZero()
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .rentalIncome(netIncome(classes, IncomeFrom.RENTAL))
                .businessIncome(netIncome(classes, IncomeFrom.BUSINESS))
                .professionalIncome(netIncome(classes, IncomeFrom.PROFESSION))
                .commissionIncome(netIncome(classes, IncomeFrom.COMMISSION))
                .rrspIncome(sum(dispositions, Disposition::rrspDeemedReceived)
                        .minus(sum(dispositions, Disposition::refundOfPremiums)))
                .otherIncome(sum(dispositions, Disposition::rrifDeemedReceived)
                        .minus(sum(dispositions, Disposition::designatedBenefit)))
                .build();
    }

    /**
     * The recaptures less the terminal losses of the classes whose property earned income from the source, what they
     * add to its statement's net income (T776 lines 9947, 9948; T2125 lines 8230, 9270).
     */
    private static Money netIncome(Collection<CcaClass> classes, IncomeFrom source) {
        var from = classes.stream().filter(c -> c.incomeFrom() == source).toList();
        return sum(from, CcaClass::recapturedCapitalCostAllowance).minus(sum(from, CcaClass::terminalLoss));
    }

    /** The spouse's income from what is paid them, and the transfers s. 60(l) lets them deduct. */
    private static Income spouse(PropertyAtDeathRequest request, List<Disposition> dispositions) {
        Money rrspIncome = Money.ZERO;
        Money pensionIncome = Money.ZERO;
        Money toRrsp = Money.ZERO;
        Money toRrif = Money.ZERO;
        Money spouseFhsa = Money.ZERO;
        for (int i = 0; i < dispositions.size(); i++) {
            var property = request.getProperties().get(i);
            if (property.getPassesTo() != PassesTo.SPOUSE) {
                continue;
            }
            var disposition = dispositions.get(i);
            if (property.getType() == PropertyAtDeathCalculator.Type.FHSA) {
                if (disposition.fhsaBeneficiaryDistribution() != null) {
                    spouseFhsa = spouseFhsa.plus(disposition.fhsaBeneficiaryDistribution());
                }
                continue;
            }
            rrspIncome = rrspIncome.plus(disposition.refundOfPremiums());
            pensionIncome = pensionIncome.plus(disposition.designatedBenefit());
            var transfer = property.findSpouseTransfersTo();
            if (transfer.isEmpty()) {
                continue;
            }
            Money transferable = disposition.refundOfPremiums().plus(disposition.eligibleAmount());
            if (transfer.get() == SpouseTransfer.RRSP) {
                toRrsp = toRrsp.plus(transferable);
            } else {
                toRrif = toRrif.plus(transferable);
            }
        }
        return Income.NONE.toBuilder()
                .rrspIncome(rrspIncome)
                .pensionIncome(pensionIncome)
                .rrspDeduction(toRrsp)
                .otherDeductions(toRrif)
                .fhsaOtherIncome(spouseFhsa.isZero() ? null : spouseFhsa)
                .build();
    }

    /**
     * Each child or grandchild's income from what was paid to them as a qualifying survivor (T4RSP box 28 on line 12900;
     * T4RIF box 22 on line 13000; T4FHSA box 24 on line 12906) and their s. 60(l) transfer deductions (line 20800 for
     * RRSP, line 23200 for RRIF or qualifying annuity).
     */
    private static Map<String, Income> childrenOrGrandchildren(
            PropertyAtDeathRequest request, List<Disposition> dispositions, Map<String, ChildStatus> children) {
        if (request.getChildrenOrGrandchildren().isEmpty()) {
            return Map.of();
        }
        var byId = new LinkedHashMap<String, Income>();
        for (var child : request.getChildrenOrGrandchildren()) {
            byId.put(child.getId(), childIncome(child, request, dispositions, children));
        }
        return byId;
    }

    private static Income childIncome(
            ChildOrGrandchild child,
            PropertyAtDeathRequest request,
            List<Disposition> dispositions,
            Map<String, ChildStatus> children) {
        Money rrspIncome = Money.ZERO;
        Money otherIncome = Money.ZERO;
        Money fhsaIncome = Money.ZERO;
        Money toRrsp = Money.ZERO;
        Money toOther = Money.ZERO;
        Money term18Paid = Money.ZERO;
        Money totalNotionalEligible = Money.ZERO;
        boolean infirm = child.isInfirm();
        boolean dependent = getRequired(children, child.getId()).dependent();
        for (int i = 0; i < dispositions.size(); i++) {
            var property = request.getProperties().get(i);
            if (property.getPassesTo() != PassesTo.CHILD_OR_GRANDCHILD
                    || !child.getId().equals(property.findChildOrGrandchildId().orElse(null))) {
                continue;
            }
            var disposition = dispositions.get(i);
            if (property.getType() == PropertyAtDeathCalculator.Type.FHSA) {
                if (disposition.fhsaBeneficiaryDistribution() != null) {
                    fhsaIncome = fhsaIncome.plus(disposition.fhsaBeneficiaryDistribution());
                }
                continue;
            }
            rrspIncome = rrspIncome.plus(disposition.refundOfPremiums());
            otherIncome = otherIncome.plus(disposition.designatedBenefit());
            if (!dependent) {
                continue;
            }
            if (property.getType() == Type.RRIF) {
                totalNotionalEligible = totalNotionalEligible.plus(disposition
                        .designatedBenefit()
                        .minus(unpaidMinimum(property))
                        .atLeastZero());
            }
            var transfer = property.findChildOrGrandchildTransfersTo();
            if (transfer.isEmpty()) {
                continue;
            }
            if (infirm) {
                Money transferable = disposition.refundOfPremiums().plus(disposition.eligibleAmount());
                if (transfer.get() == ChildOrGrandchildTransfer.RRSP) {
                    toRrsp = toRrsp.plus(transferable);
                } else {
                    toOther = toOther.plus(transferable);
                }
            } else {
                // s. 60(l)(v)(B.1)(I): non-infirm child under 18 transferring to a term-to-18 annuity.
                term18Paid = term18Paid.plus(disposition.refundOfPremiums()).plus(disposition.designatedBenefit());
            }
        }
        if (!infirm && dependent) {
            Money included = rrspIncome.plus(otherIncome);
            // s. 60(l)(v)(B.1)(III): less (total designated benefits - total notional s. 146.3(6.11) eligible amounts).
            Money limit =
                    included.minus(otherIncome.minus(totalNotionalEligible)).atLeastZero();
            toOther = term18Paid.min(included).min(limit);
        }
        return Income.NONE.toBuilder()
                .rrspIncome(rrspIncome)
                .otherIncome(otherIncome)
                .rrspDeduction(toRrsp)
                .otherDeductions(toOther)
                .fhsaOtherIncome(fhsaIncome.isZero() ? null : fhsaIncome)
                .build();
    }

    /**
     * An FHSA at death (ITA s. 146.6(13), (14), (7), (8)): a successor holder takes over tax-free; a spouse who
     * transfers directly to their FHSA/RRSP/RRIF pays no tax; otherwise the distribution is taxed to the beneficiary
     * (spouse or estate) on T4FHSA box 24 / T1 line 12906, never on the deceased's final return.
     */
    private static Disposition fhsa(Property property, Money value, Disposition.DispositionBuilder disposition) {
        if (property.getPassesTo() == PassesTo.SUCCESSOR) {
            return disposition.rolledOver(true).build();
        }
        if (property.getPassesTo() == PassesTo.SPOUSE
                && property.findSpouseTransfersTo().isPresent()) {
            return disposition.rolledOver(true).build();
        }
        return disposition
                .rolledOver(false)
                .fhsaBeneficiaryDistribution(value.isZero() ? null : value)
                .build();
    }

    private static <T> Money sum(List<T> items, Function<T, Money> amount) {
        return Money.sum(items.stream().map(amount).toList());
    }

    /** The depreciable property's dispositions by id, what s. 13(21.1) took off each land's proceeds, and each class. */
    @Builder(toBuilder = true)
    private record Depreciated(
            Map<String, Disposition> dispositions, Map<String, Money> landReallocated, Map<String, CcaClass> classes) {

        Depreciated {
            dispositions = Map.copyOf(dispositions);
            landReallocated = Map.copyOf(landReallocated);
            classes = unmodifiableMap(new LinkedHashMap<>(classes));
        }

        Disposition disposition(String id) {
            return getRequired(dispositions, id);
        }

        Money landReallocated(String id) {
            return landReallocated.getOrDefault(id, Money.ZERO);
        }
    }

    @Builder(toBuilder = true)
    private record ChildStatus(ChildOrGrandchild child, boolean dependent) {}
}
