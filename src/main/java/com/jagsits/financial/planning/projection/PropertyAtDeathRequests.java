package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparingInt;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.estate.PassesTo;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.ChildOrGrandchildTransfer;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.SpouseTransfer;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.AccountLedger;
import com.jagsits.financial.planning.account.AccountStage;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.projector.DeathDispositions;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.property.Property;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The single request-building seam from the projection to {@link PropertyAtDeathCalculator}: the estate page request,
 * registered plans, non-registered/TFSA/FHSA accounts, and real estate at a taxpayer's death.
 */
final class PropertyAtDeathRequests {

    private static final Rate HALF = Rate.of("0.5");

    private PropertyAtDeathRequests() {}

    /**
     * What the person holds today, as the projection disposes of it at their death (the plan's date): each registered
     * plan (an RRSP or LIRA, or a RRIF or LIF, by its stage in the year of death), TFSA and non-registered account they
     * hold at today's value and cost, and each property at their share; to a spouse who outlives that year as the
     * projection passes it (held alone, or the spouse its other holder), the spouse transferring a plan to their RRSP,
     * or the RRIF it has become, where they have one; the plan's principal residence designated for every year owned
     * while resident in Canada, any other home or cottage for none, the years owned from the start
     * (docs/model/estates.md). Cash accounts have nothing to dispose of. The values are today's, not the death's.
     */
    static PropertyAtDeathRequest pageRequest(Taxpayer person, DatedPlan dated, Money separateClassCost) {
        var plan = dated.request();
        var events = dated.events();
        LocalDate death = events.getDeath(person.getId());
        Year year = Year.from(death);
        var spouse = events.findSpouseAtDeath(person.getId(), year)
                .filter(s -> events.isAlive(s, year.plusYears(1)))
                .flatMap(plan::findTaxpayer);
        var indexation = dated.market().indexation();
        var request = PropertyAtDeathRequest.builder()
                .dateOfDeath(death)
                .inflationRate(indexation.rate())
                .prices(indexation.findRate().isPresent() ? null : InflationIndexRequest.of(indexation))
                .residentInCanadaImmediatelyBeforeDeath(resident(person, death));
        spouse.ifPresent(s -> request.spouse(PropertyAtDeathCalculator.Spouse.builder()
                .residentInCanadaImmediatelyBeforeDeath(resident(s, death))
                .birthDate(s.getBirthDate())
                .build()));
        var spouseId = spouse.map(Taxpayer::getId);
        // What they held alone under a will: to the spouse unless the province's succession law revokes the gift.
        var byWill = spouseId.filter(
                _ -> events.findSpouseByWill(person.getId(), year).isPresent());
        // The spouse's RRSP the plan ranks first to take a rollover, an RRSP or a RRIF by the year of death.
        var transferTo = spouseId.flatMap(id -> plan.getAccounts().stream()
                        .filter(a -> a.findOwnerId().filter(id::equals).isPresent()
                                && a.rolloverRank().isPresent())
                        .min(comparingInt(a -> a.rolloverRank().orElseThrow())))
                .map(a ->
                        a.isRetirementIncomeFund(stageIn(events, a, year)) ? SpouseTransfer.RRIF : SpouseTransfer.RRSP);
        var children = new LinkedHashMap<PersonId, PropertyAtDeathCalculator.ChildOrGrandchild>();
        var properties = new ArrayList<PropertyAtDeathCalculator.Property>();
        var classPool = new DepreciableClassPool(separateClassCost);
        var usedIds = new HashSet<String>();
        for (var account : plan.getAccounts()) {
            var shares = account.holderShares();
            if (!shares.containsKey(person.getId())) {
                continue;
            }
            var namedBeneficiary = account.findBeneficiaryId();
            var childBeneficiary = namedBeneficiary
                    .flatMap(plan::findDependant)
                    .filter(d -> d.getType() == Dependant.Type.CHILD
                            && d.isAliveIn(year)
                            && !d.getBirthDate().isAfter(death));
            // Held alone, as it passes: a named beneficiary overrides the default; otherwise under a will to the
            // will's spouse, by a designation to the spouse.
            boolean toSpouse = namedBeneficiary.isPresent()
                    ? spouseId.filter(namedBeneficiary.get()::equals).isPresent()
                    : (shares.size() == 1
                            ? (account.getPassesBy() == PassesBy.OUTSIDE_ESTATE ? spouseId : byWill).isPresent()
                            : spouseId.filter(shares::containsKey).isPresent());
            var property = PropertyAtDeathCalculator.Property.builder()
                    .id(account.getId().value())
                    .fairMarketValue(account.openingValue().atLeastZero());
            switch (account.getType()) {
                case RRSP, SPOUSAL_RRSP, GROUP_RRSP, LIRA, RRIF, SPOUSAL_RRIF, LIF -> {
                    // As the projection has it in the year of death: converted before it, a fund.
                    var planProp = property.type(
                            account.isRetirementIncomeFund(stageIn(events, account, year))
                                    ? PropertyAtDeathCalculator.Type.RRIF
                                    : PropertyAtDeathCalculator.Type.RRSP);
                    if (toSpouse) {
                        planProp.passesTo(PassesTo.SPOUSE).spouseTransfersTo(transferTo.orElse(null));
                    } else if (childBeneficiary.isPresent()) {
                        var child = childBeneficiary.get();
                        registerChild(children, child, year);
                        planProp.passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                .childOrGrandchildId(child.getId().value())
                                .childOrGrandchildTransfersTo(childTransferTo(plan, events, child, year)
                                        .orElse(null));
                    } else {
                        planProp.passesTo(PassesTo.ESTATE);
                    }
                    addUnique(properties, usedIds, planProp.build());
                }
                case TFSA ->
                    addUnique(
                            properties,
                            usedIds,
                            property.type(PropertyAtDeathCalculator.Type.TFSA)
                                    .passesTo(toSpouse ? PassesTo.SUCCESSOR : PassesTo.ESTATE)
                                    .build());
                case FHSA -> {
                    var fhsaProp = property.type(PropertyAtDeathCalculator.Type.FHSA);
                    boolean spouseFhsaSuccessor = toSpouse
                            && spouse.filter(s -> resident(s, death)
                                            && !death.isBefore(s.getBirthDate().plusYears(18))
                                            && year.getValue()
                                                            - s.getBirthDate().getYear()
                                                    <= 71)
                                    .isPresent();
                    if (spouseFhsaSuccessor) {
                        fhsaProp.passesTo(PassesTo.SUCCESSOR);
                    } else if (toSpouse) {
                        fhsaProp.passesTo(PassesTo.SPOUSE);
                    } else if (childBeneficiary.isPresent()) {
                        var child = childBeneficiary.get();
                        registerChild(children, child, year);
                        fhsaProp.passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                .childOrGrandchildId(child.getId().value());
                    } else {
                        fhsaProp.passesTo(PassesTo.ESTATE);
                    }
                    addUnique(properties, usedIds, fhsaProp.build());
                }
                case NON_REGISTERED ->
                    capitalProperty(
                                    property.type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                            .deceasedShare(getRequired(shares, person.getId()))
                                            .passesTo(toSpouse ? PassesTo.SPOUSE : PassesTo.ESTATE),
                                    account,
                                    toSpouse)
                            .forEach(p -> addUnique(properties, usedIds, p));
                case RESP, SAVINGS, CHEQUING, SHAREHOLDER_LOAN, DUE_FROM_SHAREHOLDER -> {}
            }
        }
        Year start = Year.from(plan.getStartDate());
        for (var property : plan.getProperties()) {
            var holders = Stream.concat(Stream.of(property.getOwnerId()), Stream.ofNullable(property.getCoOwnerId()))
                    .toList();
            int holderIndex = holders.indexOf(person.getId());
            if (holderIndex < 0) {
                continue;
            }
            boolean toSpouse = holders.size() == 1
                    ? byWill.isPresent()
                    : spouseId.filter(holders::contains).isPresent();
            Year acquiredYear = property.findAcquired()
                    .flatMap(d -> d.findDay(events))
                    .map(Year::from)
                    .orElse(start);
            var partialIncome = partialIncomeShare(property);
            var building = property.findBuilding();
            boolean rentedByDeath = property.findRental()
                    .flatMap(Property.Rental::findRentedFrom)
                    .flatMap(d -> d.findDay(events))
                    .map(d -> !d.isAfter(death))
                    .orElse(true);
            if (partialIncome.isPresent() && building.isPresent() && rentedByDeath) {
                Money value = property.getValue();
                Money cost = property.getAdjustedCostBase();
                Money buildingCost = building.get().getCapitalCost();
                Money buildingValue = buildingShareOf(value, buildingCost, cost);
                Money ucc = building.get().getUndepreciatedCapitalCost();
                Money uccShare = holders.size() == 1
                        ? ucc
                        : ucc.sharedAtTheCent(Collections.nCopies(holders.size(), BigDecimal.ONE))
                                .get(holderIndex);
                String classId = classPool.assign(
                        property.getId(),
                        building.get().getClassNumber(),
                        buildingCost.min(cost),
                        deceasedShare(holders.size()),
                        partialIncome.get(),
                        uccShare);
                addUnique(
                        properties,
                        usedIds,
                        partialIncomeResidence(
                                        RealEstate.builder()
                                                .property(property)
                                                .person(person)
                                                .start(acquiredYear)
                                                .death(year)
                                                .value(value)
                                                .cost(cost)
                                                .holders(holders.size())
                                                .toSpouse(toSpouse)
                                                .designated(designatedYears(property, person, acquiredYear, year))
                                                .build(),
                                        partialIncome.get(),
                                        classId,
                                        buildingCost,
                                        buildingValue)
                                .build());
            } else {
                addUnique(
                        properties,
                        usedIds,
                        realEstate(RealEstate.builder()
                                        .property(property)
                                        .person(person)
                                        .start(acquiredYear)
                                        .death(year)
                                        .value(property.getValue())
                                        .cost(property.getAdjustedCostBase())
                                        .holders(holders.size())
                                        .toSpouse(toSpouse)
                                        .designated(defaultDesignatedYears(property, person, acquiredYear, year))
                                        .build())
                                .build());
            }
        }
        return request.childrenOrGrandchildren(List.copyOf(children.values()))
                .properties(properties)
                .depreciableClasses(classPool.build())
                .build();
    }

    private static void addUnique(
            List<PropertyAtDeathCalculator.Property> properties,
            Set<String> usedIds,
            PropertyAtDeathCalculator.Property property) {
        String id = property.getId();
        if (usedIds.add(id)) {
            properties.add(property);
            return;
        }
        int suffix = 2;
        while (!usedIds.add(id + "/" + suffix)) {
            suffix++;
        }
        properties.add(property.withId(id + "/" + suffix));
    }

    private static void registerChild(
            Map<PersonId, PropertyAtDeathCalculator.ChildOrGrandchild> children, Dependant child, Year year) {
        children.computeIfAbsent(
                child.getId(),
                _ -> PropertyAtDeathCalculator.ChildOrGrandchild.builder()
                        .id(child.getId().value())
                        .birthDate(child.getBirthDate())
                        .age(child.ageIn(year))
                        .infirm(child.isInfirmIn(year))
                        .build());
    }

    private static Optional<ChildOrGrandchildTransfer> childTransferTo(
            ProjectionRequest plan, LifeEvents events, Dependant child, Year year) {
        if (!child.isInfirmIn(year)) {
            return Optional.empty();
        }
        return plan.getAccounts().stream()
                .filter(a -> a.findOwnerId().filter(child.getId()::equals).isPresent()
                        && a.rolloverRank().isPresent())
                .min(comparingInt(a -> a.rolloverRank().orElseThrow()))
                .flatMap(a -> {
                    boolean fund = a.isRetirementIncomeFund(stageIn(events, a, year));
                    if (fund) {
                        return Optional.of(ChildOrGrandchildTransfer.RRIF);
                    }
                    return child.ageIn(year) <= 71 ? Optional.of(ChildOrGrandchildTransfer.RRSP) : Optional.empty();
                });
    }

    static PropertyAtDeathRequest forPlans(DeathDispositions.Death death, List<DeathDispositions.Plan> plans) {
        return request(death)
                .properties(plans.stream()
                        .map(plan -> {
                            var childId = plan.findChildBeneficiaryId().orElse(null);
                            PassesTo passesTo = plan.toSpouse()
                                    ? PassesTo.SPOUSE
                                    : childId != null ? PassesTo.CHILD_OR_GRANDCHILD : PassesTo.ESTATE;
                            return PropertyAtDeathCalculator.Property.builder()
                                    .id(plan.id())
                                    .type(
                                            plan.fund()
                                                    ? PropertyAtDeathCalculator.Type.RRIF
                                                    : PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(plan.balance())
                                    .passesTo(passesTo)
                                    .spouseTransfersTo(
                                            plan.spouseTransfers()
                                                    ? plan.toFund() ? SpouseTransfer.RRIF : SpouseTransfer.RRSP
                                                    : null)
                                    .childOrGrandchildId(childId)
                                    .minimumAmount(plan.minimum())
                                    .receivedInTheYear(plan.received())
                                    .build();
                        })
                        .toList())
                .build();
    }

    static AccountRequest forAccount(DeathDispositions.Death death, DeathDispositions.Held held) {
        var holdings = held.holdings();
        var properties = new ArrayList<PropertyAtDeathCalculator.Property>();
        var parts = new ArrayList<List<Rate>>();
        for (int i = 0; i < holdings.size(); i++) {
            var holding = holdings.get(i);
            var property = accountProperty(held, holding, i);
            Rate elected = held.toSpouse() && !held.tfsa() && !held.fhsa() ? holding.elected() : Rate.ZERO;
            if (!elected.isPositive() || elected.equals(Rate.ONE)) {
                properties.add(
                        property.subsection70_5Elected(elected.isPositive()).build());
                parts.add(List.of(Rate.ONE));
            } else {
                // Part of the holding's units elected, each unit a property (s. 248(1)): two dispositions.
                properties.add(property.deceasedShare(holding.share().times(elected.complement()))
                        .subsection70_5Elected(false)
                        .build());
                properties.add(accountProperty(held, holding, i)
                        .id(held.id() + "/" + i + "/elected")
                        .deceasedShare(holding.share().times(elected))
                        .subsection70_5Elected(true)
                        .build());
                parts.add(List.of(elected.complement(), elected));
            }
        }
        return AccountRequest.builder()
                .request(request(death).properties(properties).build())
                .parts(parts)
                .build();
    }

    static PropertyAtDeathRequest forRealEstate(
            LocalDate death,
            Taxpayer person,
            @Nullable Taxpayer spouse,
            List<PropertyAtDeathCalculator.Property> properties) {
        return forRealEstate(death, person, spouse, properties, List.of());
    }

    static PropertyAtDeathRequest forRealEstate(
            LocalDate death,
            Taxpayer person,
            @Nullable Taxpayer spouse,
            List<PropertyAtDeathCalculator.Property> properties,
            List<PropertyAtDeathCalculator.DepreciableClass> depreciableClasses) {
        var request = PropertyAtDeathRequest.builder()
                .dateOfDeath(death)
                .residentInCanadaImmediatelyBeforeDeath(resident(person, death))
                .properties(properties)
                .depreciableClasses(depreciableClasses);
        if (spouse != null) {
            request.spouse(PropertyAtDeathCalculator.Spouse.builder()
                    .residentInCanadaImmediatelyBeforeDeath(resident(spouse, death))
                    .birthDate(spouse.getBirthDate())
                    .build());
        }
        return request.build();
    }

    @Builder(toBuilder = true)
    record DepreciableBuilding(
            Property property,
            String propertyId,
            String classId,
            Money buildingValue,
            Money buildingCapitalCost,
            int holders,
            boolean toSpouse,
            @Nullable String subjacentLandId) {

        DepreciableBuilding {
            requireNonNull(property);
            requireNonNull(propertyId);
            requireNonNull(classId);
            requireNonNull(buildingValue);
            requireNonNull(buildingCapitalCost);
        }
    }

    static PropertyAtDeathCalculator.Property.PropertyBuilder depreciableBuilding(DepreciableBuilding building) {
        return PropertyAtDeathCalculator.Property.builder()
                .id(building.propertyId())
                .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                .fairMarketValue(building.buildingValue())
                .adjustedCostBase(Money.ZERO)
                .capitalCost(building.buildingCapitalCost())
                .building(true)
                .classId(building.classId())
                .subjacentLandId(building.subjacentLandId())
                .deceasedShare(deceasedShare(building.holders()))
                .passesTo(building.toSpouse() ? PassesTo.SPOUSE : PassesTo.ESTATE)
                .subsection70_5Elected(
                        building.toSpouse() && building.property().isElectOutOfSpousalRollover());
    }

    static Rate deceasedShare(int holders) {
        return holders == 1 ? Rate.ONE : Rate.of(BigDecimal.ONE.divide(BigDecimal.valueOf(holders), Money.MC));
    }

    /**
     * Assigns CCA class IDs and aggregates pooled non-separate rental classes per Reg. 1101(1), 1100(14)(a), and
     * 1101(1ac): a rental building used principally (> 50%) to earn rent whose deceased income-use capital cost is at
     * least {@code separateClassCost} gets its own class; all other buildings of the same class number pool into one
     * class with their deceased UCC shares summed.
     */
    static final class DepreciableClassPool {
        private final Money separateClassCost;
        private final List<PropertyAtDeathCalculator.DepreciableClass> separate = new ArrayList<>();
        private final Map<Integer, Money> pooledUccByClass = new LinkedHashMap<>();

        DepreciableClassPool(Money separateClassCost) {
            this.separateClassCost = requireNonNull(separateClassCost);
        }

        String assign(
                PropertyId propertyId,
                int classNumber,
                Money buildingCapitalCost,
                Rate deceasedShare,
                Rate incomeUseShare,
                Money uccShare) {
            boolean ownClass = incomeUseShare.compareTo(HALF) > 0
                    && !buildingCapitalCost
                            .times(deceasedShare)
                            .times(incomeUseShare)
                            .isLessThan(separateClassCost.toWorking());
            if (ownClass) {
                String classId = propertyId.value() + "-bldg";
                separate.add(depreciableClass(classId, classNumber, uccShare));
                return classId;
            }
            pooledUccByClass.merge(classNumber, uccShare, Money::plus);
            return "rental-class-" + classNumber;
        }

        List<PropertyAtDeathCalculator.DepreciableClass> build() {
            if (pooledUccByClass.isEmpty()) {
                return List.copyOf(separate);
            }
            var all = new ArrayList<PropertyAtDeathCalculator.DepreciableClass>(
                    separate.size() + pooledUccByClass.size());
            all.addAll(separate);
            pooledUccByClass.forEach(
                    (classNumber, ucc) -> all.add(depreciableClass("rental-class-" + classNumber, classNumber, ucc)));
            return List.copyOf(all);
        }
    }

    static PropertyAtDeathCalculator.DepreciableClass depreciableClass(
            String classId, int classNumber, Money uccShare) {
        return PropertyAtDeathCalculator.DepreciableClass.builder()
                .id(classId)
                .incomeFrom(PropertyAtDeathCalculator.IncomeFrom.RENTAL)
                .businessName(null)
                .classNumber(String.valueOf(classNumber))
                .undepreciatedCapitalCost(uccShare)
                .additions(Money.ZERO)
                .build();
    }

    @Builder(toBuilder = true)
    record RealEstate(
            Property property,
            Taxpayer person,
            Year start,
            Year death,
            Money value,
            Money cost,
            int holders,
            boolean toSpouse,
            List<Year> designated) {
        RealEstate {
            requireNonNull(property);
            requireNonNull(person);
            requireNonNull(start);
            requireNonNull(death);
            requireNonNull(value);
            requireNonNull(cost);
            designated = List.copyOf(designated);
        }
    }

    /**
     * A home or cottage's default principal-residence designation: every year owned while resident in Canada for the
     * plan's principal residence, none for any other property.
     */
    static List<Year> defaultDesignatedYears(Property property, Taxpayer person, Year start, Year death) {
        return property.getType().isPersonalUse() ? designatedYears(property, person, start, death) : List.of();
    }

    static Optional<Rate> partialIncomeShare(Property property) {
        if (!property.getType().isPersonalUse()) {
            return Optional.empty();
        }
        return property.findRental()
                .flatMap(Property.Rental::findIncomeUseShare)
                .filter(share -> share.isPositive() && share.compareTo(Rate.ONE) < 0);
    }

    static PropertyAtDeathCalculator.Property.PropertyBuilder partialIncomeResidence(
            RealEstate estate,
            Rate incomeUseShare,
            String classId,
            Money buildingCapitalCost,
            Money buildingFairMarketValue) {
        return realEstate(estate)
                .incomeUseShare(incomeUseShare)
                .classId(classId)
                .capitalCost(buildingCapitalCost.min(estate.cost()))
                .buildingFairMarketValue(buildingFairMarketValue.min(estate.value()));
    }

    static PropertyAtDeathCalculator.Property.PropertyBuilder realEstate(RealEstate estate) {
        var property = estate.property();
        boolean residence = property.getType().isPersonalUse();
        int owned = yearsOwned(estate.start(), estate.death());
        Year acquisitionYear = estate.death().minusYears(owned - 1L);
        int holders = estate.holders();
        boolean toSpouse = estate.toSpouse();
        return PropertyAtDeathCalculator.Property.builder()
                .id(property.getId().value())
                .type(
                        residence
                                ? PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE
                                : PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                .fairMarketValue(estate.value())
                .adjustedCostBase(estate.cost())
                .deceasedShare(
                        holders == 1 ? Rate.ONE : Rate.of(BigDecimal.ONE.divide(BigDecimal.valueOf(holders), Money.MC)))
                .passesTo(toSpouse ? PassesTo.SPOUSE : PassesTo.ESTATE)
                .subsection70_5Elected(toSpouse && property.isElectOutOfSpousalRollover())
                .yearsOwned(residence ? owned : null)
                .designatedYears(residence ? estate.designated() : null)
                .residentInCanadaInAcquisitionYear(
                        residence ? ResidenceInCanada.of(estate.person()).residentAtAnyTimeIn(acquisitionYear) : null);
    }

    @Builder
    record AccountRequest(PropertyAtDeathRequest request, List<List<Rate>> parts) {
        AccountRequest {
            parts = List.copyOf(parts);
        }
    }

    private static PropertyAtDeathCalculator.Property.PropertyBuilder accountProperty(
            DeathDispositions.Held held, DeathDispositions.Holding holding, int i) {
        var childId = held.findChildBeneficiaryId().orElse(null);
        PassesTo passesTo = held.toSpouse()
                ? (held.tfsa() || held.fhsa() ? PassesTo.SUCCESSOR : PassesTo.SPOUSE)
                : childId != null ? PassesTo.CHILD_OR_GRANDCHILD : PassesTo.ESTATE;
        return PropertyAtDeathCalculator.Property.builder()
                .id(held.id() + "/" + i)
                .type(
                        held.fhsa()
                                ? PropertyAtDeathCalculator.Type.FHSA
                                : held.tfsa()
                                        ? PropertyAtDeathCalculator.Type.TFSA
                                        : PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                .fairMarketValue(holding.value())
                .adjustedCostBase(holding.cost())
                .deceasedShare(holding.share())
                .passesTo(passesTo)
                .childOrGrandchildId(childId);
    }

    private static PropertyAtDeathRequest.PropertyAtDeathRequestBuilder request(DeathDispositions.Death death) {
        var request = PropertyAtDeathRequest.builder()
                .dateOfDeath(death.date())
                .residentInCanadaImmediatelyBeforeDeath(death.resident());
        death.findIndexation()
                .ifPresent(indexation -> request.inflationRate(indexation.rate())
                        .prices(indexation.findRate().isPresent() ? null : InflationIndexRequest.of(indexation)));
        death.findSpouseResident()
                .ifPresent(resident -> request.spouse(PropertyAtDeathCalculator.Spouse.builder()
                        .residentInCanadaImmediatelyBeforeDeath(resident)
                        .birthDate(death.spouseBirthDate())
                        .build()));
        if (!death.children().isEmpty()) {
            int deathYear = death.date().getYear();
            request.childrenOrGrandchildren(death.children().stream()
                    .map(c -> PropertyAtDeathCalculator.ChildOrGrandchild.builder()
                            .id(c.id())
                            .birthDate(c.birthDate())
                            .age(deathYear - c.birthDate().getYear())
                            .infirm(c.infirm())
                            .previousYearIncome(c.previousYearIncome())
                            .build())
                    .toList());
        }
        return request;
    }

    /**
     * A non-registered account's non-cash holdings as one property, or, where some of their units are elected out of
     * the spousal rollover and some not (s. 70(6.2)), two: those rolled over (its id) and those elected
     * ({@code <id>/elected}). Cash holdings inside the account are skipped: legal tender has no capital gain or loss.
     */
    private static List<PropertyAtDeathCalculator.Property> capitalProperty(
            PropertyAtDeathCalculator.Property.PropertyBuilder property, Account account, boolean toSpouse) {
        var portfolio = AccountLedger.of(account).findPortfolio();
        if (portfolio.isEmpty()) {
            Money cost = account.openingValue().atLeastZero();
            return List.of(
                    property.adjustedCostBase(cost).subsection70_5Elected(false).build());
        }
        var held = portfolio.get();
        var investments = held.investments();
        int nonCashCount = 0;
        Money totalValue = Money.ZERO;
        Money totalCost = Money.ZERO;
        boolean anyElected = false;
        boolean allElected = true;
        Money electedValue = Money.ZERO;
        Money electedCost = Money.ZERO;
        for (int i = 0; i < investments.size(); i++) {
            if (held.isCashAt(i)) {
                continue;
            }
            nonCashCount++;
            Money holdingValue = held.valueAt(i);
            Money holdingCost = held.costBaseAt(i);
            totalValue = totalValue.plus(holdingValue);
            totalCost = totalCost.plus(holdingCost);
            Rate share = toSpouse
                    ? investments.get(i).findElectedOutOfSpousalRolloverShare().orElse(Rate.ZERO)
                    : Rate.ZERO;
            if (share.isPositive()) {
                anyElected = true;
                electedValue =
                        electedValue.plus(holdingValue.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                electedCost = electedCost.plus(holdingCost.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            }
            if (!Rate.ONE.equals(share)) {
                allElected = false;
            }
        }
        if (nonCashCount == 0) {
            return List.of();
        }
        totalValue = totalValue.atLeastZero();
        totalCost = totalCost.atLeastZero();
        if (!anyElected || allElected) {
            return List.of(property.fairMarketValue(totalValue)
                    .adjustedCostBase(totalCost)
                    .subsection70_5Elected(anyElected)
                    .build());
        }
        var all = property.fairMarketValue(totalValue).build();
        return List.of(
                all.toBuilder()
                        .fairMarketValue(totalValue.minus(electedValue))
                        .adjustedCostBase(totalCost.minus(electedCost))
                        .subsection70_5Elected(false)
                        .build(),
                all.toBuilder()
                        .id(all.getId() + "/elected")
                        .fairMarketValue(electedValue)
                        .adjustedCostBase(electedCost)
                        .subsection70_5Elected(true)
                        .build());
    }

    private static Money buildingShareOf(Money totalValue, Money buildingCost, Money totalCost) {
        if (!totalCost.isPositive()) {
            return totalValue;
        }
        Money cappedBuilding = buildingCost.min(totalCost);
        return totalValue.proRata(cappedBuilding, totalCost).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static AccountStage stageIn(LifeEvents events, Account account, Year year) {
        if (events.convertsIn(account.getId(), year)) {
            return AccountStage.CONVERTING;
        }
        return events.isConverted(account.getId(), year) ? AccountStage.CONVERTED : AccountStage.ENTERED;
    }

    /**
     * The years owned the plan knows of: from its start to the death (a planner's convention, docs/model/estates.md:
     * the plan has no acquisition date).
     */
    private static int yearsOwned(Year start, Year death) {
        return Math.max(1, death.getValue() - start.getValue() + 1);
    }

    /**
     * The plan's principal residence is designated for every year owned during which the deceased was resident in
     * Canada at any time (s. 40(2)(b)'s B counts no other), any other residence for none (a planner's convention,
     * docs/model/estates.md).
     */
    private static List<Year> designatedYears(Property property, Taxpayer person, Year start, Year death) {
        if (!property.isPrincipalResidence()) {
            return List.of();
        }
        var residence = ResidenceInCanada.of(person);
        var owned = new ArrayList<Year>();
        for (Year y = death.minusYears(yearsOwned(start, death) - 1L); !y.isAfter(death); y = y.plusYears(1)) {
            owned.add(y);
        }
        return owned.stream().filter(residence::residentAtAnyTimeIn).toList();
    }

    private static boolean resident(Taxpayer person, LocalDate day) {
        return ResidenceInCanada.of(person).residentImmediatelyBefore(day);
    }
}
