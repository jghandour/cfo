package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.id.TransferId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.estate.PropertyAtDeath;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.budget.Transfer;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.projector.CorporatePlan;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.property.Property;
import com.jagsits.financial.planning.property.ResidenceDesignations;
import com.jagsits.financial.realty.LandTransferTaxCalculator;
import com.jagsits.financial.realty.RealPropertyCalculator;
import com.jagsits.financial.realty.RealPropertyCalculator.Building;
import com.jagsits.financial.realty.RealPropertyCalculator.ChangeOfUse;
import com.jagsits.financial.realty.RealPropertyCalculator.DepreciableClass;
import com.jagsits.financial.realty.RealPropertyCalculator.DispositionKind;
import com.jagsits.financial.realty.RealPropertyCalculator.Rental;
import com.jagsits.financial.realty.RealPropertyCalculator.ResidenceCandidate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Processes real-property rentals, CCA, changes of use, sales, and deaths in chronological order across the plan's
 * timeline: tracks the family unit's principal residence designations ({@link ResidenceDesignations}), s. 40(4) and
 * s. 70(6)(e) spousal rollovers, depreciable building UCC, T776 rental income/expenses and CCA through
 * {@link RealPropertyCalculator}, and death dispositions through {@link PropertyAtDeathCalculator}.
 */
final class RealPropertySales {

    private RealPropertySales() {}

    private static final class BuildingState {
        Money capitalCost;
        int classNumber;
        Money ucc;
        boolean ccaAllowedAfter1984;

        BuildingState(Money capitalCost, int classNumber, Money ucc, boolean ccaAllowedAfter1984) {
            this.capitalCost = capitalCost;
            this.classNumber = classNumber;
            this.ucc = ucc;
            this.ccaAllowedAfter1984 = ccaAllowedAfter1984;
        }
    }

    @Builder
    private record TimelineEvent(
            LocalDate date,
            boolean sale,
            @Nullable PropertyId propertyId,
            @Nullable PersonId personId) {}

    @Builder(toBuilder = true)
    record Result(
            Map<Year, Map<PersonId, Money>> realEstateGainsAtDeath,
            Map<Year, Map<PersonId, Money>> rentalIncomeByYear,
            Map<Year, Map<PersonId, Money>> homeBuyersAmountByYear,
            Map<Year, Map<PersonId, List<PersonalTaxRequest.T2125>>> flippedPropertyForms,
            Map<PropertyId, NavigableMap<LocalDate, CorporatePlan.PropertyBasis>> corporatePropertyBases,
            RealPropertyFlows flows,
            TablesUsed tablesUsed) {
        Result {
            realEstateGainsAtDeath = Maps.copyOf(realEstateGainsAtDeath);
            rentalIncomeByYear = rentalIncomeByYear == null ? Map.of() : Maps.copyOf(rentalIncomeByYear);
            homeBuyersAmountByYear = homeBuyersAmountByYear == null ? Map.of() : Maps.copyOf(homeBuyersAmountByYear);
            flippedPropertyForms = flippedPropertyForms == null ? Map.of() : copyFlippedForms(flippedPropertyForms);
            corporatePropertyBases =
                    corporatePropertyBases == null ? Map.of() : copyPropertyBases(corporatePropertyBases);
            requireNonNull(flows);
            requireNonNull(tablesUsed);
        }

        private static Map<Year, Map<PersonId, List<PersonalTaxRequest.T2125>>> copyFlippedForms(
                Map<Year, Map<PersonId, List<PersonalTaxRequest.T2125>>> given) {
            if (given.isEmpty()) {
                return Map.of();
            }
            var copy = new LinkedHashMap<Year, Map<PersonId, List<PersonalTaxRequest.T2125>>>();
            given.forEach((year, byPerson) -> {
                var inner = new LinkedHashMap<PersonId, List<PersonalTaxRequest.T2125>>();
                byPerson.forEach((id, list) -> inner.put(id, List.copyOf(list)));
                copy.put(year, Collections.unmodifiableMap(inner));
            });
            return Collections.unmodifiableMap(copy);
        }

        private static Map<PropertyId, NavigableMap<LocalDate, CorporatePlan.PropertyBasis>> copyPropertyBases(
                Map<PropertyId, NavigableMap<LocalDate, CorporatePlan.PropertyBasis>> given) {
            if (given.isEmpty()) {
                return Map.of();
            }
            var copy = new LinkedHashMap<PropertyId, NavigableMap<LocalDate, CorporatePlan.PropertyBasis>>();
            given.forEach((id, byDate) -> copy.put(id, Collections.unmodifiableNavigableMap(new TreeMap<>(byDate))));
            return Collections.unmodifiableMap(copy);
        }
    }

    @Builder(toBuilder = true)
    record Inputs(
            DatedPlan plan,

            @SharedMutable("transient internal parameter object read once by RealPropertySales.project")
            Map<Year, Map<PropertyId, Money>> projectedValues,

            @SharedMutable("transient internal parameter object read once by RealPropertySales.project")
            Map<PropertyId, Money> mortgagePayoffsAtSale,

            @SharedMutable("transient internal parameter object read once by RealPropertySales.project")
            Map<Year, Map<PropertyId, Money>> mortgageInterestByProperty,

            @SharedMutable("transient internal parameter object read once by RealPropertySales.project")
            Map<PropertyId, Money> mortgageAdvancesByProperty,

            AccountId cashFlowAccountId,
            PropertyAtDeathCalculator propertyAtDeath,
            Money separateClassCost,
            RealPropertyCalculator realPropertyCalculator,
            LandTransferTaxCalculator landTransferTaxCalculator,
            PersonalTaxRules taxRules) {
        Inputs {
            requireNonNull(plan);
            requireNonNull(projectedValues);
            requireNonNull(mortgagePayoffsAtSale);
            requireNonNull(mortgageInterestByProperty);
            requireNonNull(mortgageAdvancesByProperty);
            requireNonNull(cashFlowAccountId);
            requireNonNull(propertyAtDeath);
            requireNonNull(separateClassCost);
            requireNonNull(realPropertyCalculator);
            requireNonNull(landTransferTaxCalculator);
            requireNonNull(taxRules);
        }
    }

    static Result project(Inputs request) {
        var planRequest = request.plan().request();
        boolean anyCorporateProperties = planRequest.getCorporations().stream()
                .anyMatch(c -> !c.getProperties().isEmpty());
        if (planRequest.getProperties().isEmpty() && !anyCorporateProperties) {
            return emptyResult();
        }
        return new Projection(request, anyCorporateProperties).run();
    }

    private static Result emptyResult() {
        return Result.builder()
                .realEstateGainsAtDeath(Map.of())
                .rentalIncomeByYear(Map.of())
                .homeBuyersAmountByYear(Map.of())
                .flows(RealPropertyFlows.builder()
                        .proceeds(List.of())
                        .gains(List.of())
                        .purchases(List.of())
                        .rentalCash(List.of())
                        .rentalIncome(List.of())
                        .build())
                .tablesUsed(TablesUsed.NONE)
                .build();
    }

    private static final class Projection {
        private final ProjectionRequest request;
        private final List<Property> properties;
        private final List<Taxpayer> taxpayers;
        private final LifeEvents events;
        private final Timeline timeline;
        private final Market market;
        private final LocalDate startDate;
        private final Year startYear;
        private final LocalDate endDate;
        private final boolean anyFlagged;
        private final boolean anyRentalsOrBuildings;
        private final boolean anyCorporateProperties;

        private final Map<Year, Map<PropertyId, Money>> projectedValues;
        private final Map<PropertyId, Money> mortgagePayoffsAtSale;
        private final Map<Year, Map<PropertyId, Money>> mortgageInterestByProperty;
        private final Map<PropertyId, Money> mortgageAdvancesByProperty;
        private final AccountId cashFlowAccountId;
        private final PropertyAtDeathCalculator propertyAtDeath;
        private final Money separateClassCost;
        private final RealPropertyCalculator realPropertyCalculator;
        private final LandTransferTaxCalculator landTransferTaxCalculator;
        private final PersonalTaxRules taxRules;

        private final ResidenceDesignations designations;
        private final Map<PropertyId, Money> costs = new HashMap<>();
        private final Map<PropertyId, LocalDate> acquisitionDates = new HashMap<>();
        private final Map<PropertyId, BuildingState> buildings = new HashMap<>();
        private final Map<PropertyId, LocalDate> rentedFromDates = new HashMap<>();
        private final Map<PropertyId, LocalDate> rentedUntilDates = new HashMap<>();
        private final Map<PropertyId, Property> byId = new LinkedHashMap<>();
        private final Map<Year, List<TimelineEvent>> eventsByYear = new LinkedHashMap<>();
        private final Set<PropertyId> soldProperties = new HashSet<>();
        private final Set<PropertyId> unpurchasedProperties = new HashSet<>();
        private final Set<PropertyId> convertedToRental = new HashSet<>();
        private final Map<PropertyId, LocalDate> section45Sub2ElectedOn = new HashMap<>();

        private final Map<Year, Map<PersonId, Money>> deathGains = new LinkedHashMap<>();
        private final Map<Year, Map<PersonId, Money>> rentalIncomeByYear = new LinkedHashMap<>();
        private final Map<Year, Map<PersonId, Money>> homeBuyersAmountByYear = new LinkedHashMap<>();
        private final Map<Year, Map<PersonId, List<PersonalTaxRequest.T2125>>> flippedPropertyForms =
                new LinkedHashMap<>();
        private final List<RealPropertyFlows.Proceeds> proceedsFlows = new ArrayList<>();
        private final List<RealPropertyFlows.Gain> gainFlows = new ArrayList<>();
        private final List<RealPropertyFlows.Purchase> purchaseFlows = new ArrayList<>();
        private final List<RealPropertyFlows.PurchaseTransfer> purchaseTransferFlows = new ArrayList<>();
        private final List<RealPropertyFlows.RentalCash> rentalCashFlows = new ArrayList<>();
        private final List<RealPropertyFlows.RentalIncome> rentalIncomeFlows = new ArrayList<>();
        private final List<RealPropertyFlows.CorporateProceeds> corpProceedsFlows = new ArrayList<>();
        private final List<RealPropertyFlows.CorporateGain> corpGainFlows = new ArrayList<>();
        private final List<RealPropertyFlows.CorporatePurchase> corpPurchaseFlows = new ArrayList<>();
        private final List<RealPropertyFlows.CorporateRentalCash> corpRentalCashFlows = new ArrayList<>();
        private final List<RealPropertyFlows.CorporateRentalIncome> corpRentalIncomeFlows = new ArrayList<>();
        private final List<RealPropertyFlows.CorporateBusinessIncome> corpBusinessIncomeFlows = new ArrayList<>();
        private final Map<PropertyId, NavigableMap<LocalDate, CorporatePlan.PropertyBasis>> corpPropertyBases =
                new LinkedHashMap<>();
        private TablesUsed tables = TablesUsed.NONE;

        Projection(Inputs input, boolean anyCorporateProperties) {
            var plan = input.plan();
            this.request = plan.request();
            this.properties = request.getProperties();
            this.taxpayers = request.getTaxpayers();
            this.events = plan.events();
            this.timeline = plan.timeline();
            this.market = plan.market();
            this.startDate = timeline.startDate();
            this.startYear = timeline.getStartYear();
            this.endDate = Years.lastDay(timeline.getLastYear());
            this.anyFlagged = properties.stream().anyMatch(Property::isPrincipalResidence);
            this.anyRentalsOrBuildings = properties.stream()
                    .anyMatch(p -> p.findRental().isPresent()
                            || p.findBuilding().isPresent()
                            || p.findPurchase()
                                    .flatMap(Property.Purchase::findBuildingShareOfCost)
                                    .isPresent());
            this.anyCorporateProperties = anyCorporateProperties;
            this.projectedValues = input.projectedValues();
            this.mortgagePayoffsAtSale = input.mortgagePayoffsAtSale();
            this.mortgageInterestByProperty = input.mortgageInterestByProperty();
            this.mortgageAdvancesByProperty = input.mortgageAdvancesByProperty();
            this.cashFlowAccountId = input.cashFlowAccountId();
            this.propertyAtDeath = input.propertyAtDeath();
            this.separateClassCost = input.separateClassCost();
            this.realPropertyCalculator = input.realPropertyCalculator();
            this.landTransferTaxCalculator = input.landTransferTaxCalculator();
            this.taxRules = input.taxRules();

            var openingDesignated = new HashSet<Year>();
            for (var t : taxpayers) {
                openingDesignated.addAll(t.getOpening().getPrincipalResidenceYearsDesignated());
            }
            this.designations = new ResidenceDesignations(openingDesignated);
        }

        Result run() {
            initializeProperties();
            indexTimelineEvents();
            for (Year year : timeline.years().toList()) {
                processYear(year);
            }
            if (anyCorporateProperties) {
                for (var corp : request.getCorporations()) {
                    if (!corp.getProperties().isEmpty()) {
                        new CorporateProjection(corp).run();
                    }
                }
            }
            return buildResult();
        }

        private void initializeProperties() {
            for (var p : properties) {
                costs.put(p.getId(), p.getAdjustedCostBase());
                LocalDate acquired =
                        p.findAcquired().flatMap(d -> d.findDay(events)).orElse(startDate);
                acquisitionDates.put(p.getId(), acquired);
                byId.put(p.getId(), p);
                p.findBuilding()
                        .ifPresent(b -> buildings.put(
                                p.getId(),
                                new BuildingState(
                                        b.getCapitalCost(),
                                        b.getClassNumber(),
                                        b.getUndepreciatedCapitalCost(),
                                        b.getUndepreciatedCapitalCost().isLessThan(b.getCapitalCost()))));
                p.findRental().ifPresent(r -> {
                    r.findRentedFrom()
                            .flatMap(d -> d.findDay(events))
                            .ifPresent(d -> rentedFromDates.put(p.getId(), d));
                    r.findRentedUntil()
                            .flatMap(d -> d.findDay(events))
                            .ifPresent(d -> rentedUntilDates.put(p.getId(), d));
                });
                events.findPurchase(p.getId()).ifPresent(_ -> unpurchasedProperties.add(p.getId()));
            }
        }

        /** Indexes sales and deaths by year so rentals, changes of use, sales, and deaths run chronologically. */
        private void indexTimelineEvents() {
            for (var p : properties) {
                events.findSale(p.getId()).ifPresent(saleDate -> {
                    if (!saleDate.isBefore(startDate) && !saleDate.isAfter(endDate)) {
                        eventsByYear
                                .computeIfAbsent(Year.from(saleDate), _ -> new ArrayList<>())
                                .add(TimelineEvent.builder()
                                        .date(saleDate)
                                        .sale(true)
                                        .propertyId(p.getId())
                                        .build());
                    }
                });
            }
            for (var t : taxpayers) {
                LocalDate deathDate = events.getDeath(t.getId());
                if (!deathDate.isBefore(startDate) && !deathDate.isAfter(endDate)) {
                    eventsByYear
                            .computeIfAbsent(Year.from(deathDate), _ -> new ArrayList<>())
                            .add(TimelineEvent.builder()
                                    .date(deathDate)
                                    .sale(false)
                                    .personId(t.getId())
                                    .build());
                }
            }
            eventsByYear
                    .values()
                    .forEach(list -> list.sort(comparing(TimelineEvent::date).thenComparing(e -> !e.sale())));
        }

        private void processYear(Year year) {
            processPurchases(year);

            var yearEvents = eventsByYear.getOrDefault(year, List.of());
            if (anyRentalsOrBuildings) {
                var soldThisYear = new HashSet<PropertyId>();
                for (var ev : yearEvents) {
                    if (ev.sale() && ev.propertyId() != null) {
                        soldThisYear.add(ev.propertyId());
                    }
                }
                processAnnualRentals(year, soldThisYear);
            }

            for (var ev : yearEvents) {
                if (ev.sale()) {
                    processSale(ev);
                } else {
                    processDeath(year, ev);
                }
            }
        }

        private void processPurchases(Year year) {
            for (var property : properties) {
                var purchaseDateOpt = events.findPurchase(property.getId());
                if (purchaseDateOpt.isEmpty()
                        || !Year.from(purchaseDateOpt.get()).equals(year)) {
                    continue;
                }
                processPurchase(year, property, purchaseDateOpt.get());
            }
        }

        private void processPurchase(Year year, Property property, LocalDate purchaseDate) {
            var holders = holdersBeforeSale(property, year);
            if (holders.isEmpty()) {
                unpurchasedProperties.remove(property.getId());
                return;
            }
            var purchase =
                    property.findPurchase().orElse(Property.Purchase.builder().build());
            Money purchasePrice = saleDayValue(property, purchaseDate);
            Province province = property.getProvinceOrState() != null
                    ? property.getProvinceOrState()
                            .findProvince()
                            .orElse(timeline.getPerson(property.getOwnerId()).provinceIn(year))
                    : timeline.getPerson(property.getOwnerId()).provinceIn(year);
            var ltt = landTransferTaxCalculator.calculate(
                    LandTransferTaxRequests.forPurchase(province, purchaseDate, purchasePrice, purchase));
            tables = tables.plus(ltt.engine().tablesUsed());
            Money totalAcquisitionCost = purchasePrice.plus(ltt.payable()).plus(purchase.getOtherClosingCosts());
            costs.put(property.getId(), totalAcquisitionCost);
            acquisitionDates.put(property.getId(), purchaseDate);
            purchase.findBuildingShareOfCost().ifPresent(share -> {
                Money bCost = totalAcquisitionCost.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                buildings.put(property.getId(), new BuildingState(bCost, 1, bCost, false));
            });

            Money mortgageAdvance = mortgageAdvancesByProperty.getOrDefault(property.getId(), Money.ZERO);
            Money netCash = totalAcquisitionCost.minus(mortgageAdvance).atLeastZero();
            int holderCount = holders.size();
            var cashShares = equalShares(netCash, holderCount);
            AccountId fromAccount = purchase.findFromAccountId().orElse(cashFlowAccountId);
            for (var entry : purchase.getFhsaQualifyingWithdrawals().entrySet()) {
                purchaseTransferFlows.add(RealPropertyFlows.PurchaseTransfer.builder()
                        .date(purchaseDate)
                        .amount(entry.getValue())
                        .fromAccountId(entry.getKey())
                        .toAccountId(fromAccount)
                        .transferId(TransferId.of(
                                "purchase-fhsa-" + property.getId().value() + "-"
                                        + entry.getKey().value()))
                        .fhsaQualifyingWithdrawal(true)
                        .build());
            }
            for (var entry : purchase.getHomeBuyersPlanWithdrawals().entrySet()) {
                purchaseTransferFlows.add(RealPropertyFlows.PurchaseTransfer.builder()
                        .date(purchaseDate)
                        .amount(entry.getValue())
                        .fromAccountId(entry.getKey())
                        .toAccountId(fromAccount)
                        .transferId(
                                TransferId.of("purchase-hbp-" + property.getId().value() + "-"
                                        + entry.getKey().value()))
                        .rrspWithdrawal(Transfer.RrspWithdrawal.HomeBuyersPlan.builder()
                                .qualifyingHomeAcquired(purchaseDate)
                                .build())
                        .build());
            }
            for (int i = 0; i < holderCount; i++) {
                purchaseFlows.add(RealPropertyFlows.Purchase.builder()
                        .date(purchaseDate)
                        .amount(cashShares.get(i))
                        .fromAccountId(fromAccount)
                        .propertyId(property.getId())
                        .personId(holders.get(i))
                        .build());
            }

            // Home buyers' amount (ITA s. 118.05, T1 line 31270): HOME purchase by qualifying first-time buyers.
            if (property.getType() == Property.Type.HOME) {
                var qualifyingHolders = holders.stream()
                        .filter(holderId -> isFirstTimeHomeBuyer(purchaseDate, property.getId(), holderId))
                        .toList();
                if (!qualifyingHolders.isEmpty()) {
                    Money homeBuyersAmount = taxRules.homeBuyersAmount(year);
                    tables = tables.plus(taxRules.tablesUsed(year));
                    var creditShares = equalShares(homeBuyersAmount, qualifyingHolders.size());
                    for (int i = 0; i < qualifyingHolders.size(); i++) {
                        homeBuyersAmountByYear
                                .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                                .merge(qualifyingHolders.get(i), creditShares.get(i), Money::plus);
                    }
                }
            }
            unpurchasedProperties.remove(property.getId());
        }

        /** Annual rental operations and changes of use for properties not sold this year. */
        private void processAnnualRentals(Year year, Set<PropertyId> soldThisYear) {
            for (var property : properties) {
                if (soldProperties.contains(property.getId())
                        || unpurchasedProperties.contains(property.getId())
                        || soldThisYear.contains(property.getId())) {
                    continue;
                }
                var rental = property.findRental().orElse(null);
                if (rental == null) {
                    continue;
                }
                processAnnualRental(year, property, rental);
            }
        }

        private void processAnnualRental(Year year, Property property, Property.Rental rental) {
            var holders = holdersBeforeSale(property, year);
            if (holders.isEmpty()) {
                return;
            }
            LocalDate rentedFrom = rentedFromDates.get(property.getId());
            LocalDate rentedUntil = rentedUntilDates.get(property.getId());
            boolean startsThisYear = rentedFrom != null && rentedFrom.getYear() == year.getValue();
            boolean endsThisYear = rentedUntil != null && rentedUntil.getYear() == year.getValue();
            int rentedMonths = rentedMonthsInYear(year, rentedFrom, rentedUntil, null);
            if (rentedMonths == 0 && !startsThisYear && !endsThisYear) {
                return;
            }

            ChangeOfUse changeOfUse =
                    changeOfUseForYear(property, rental, startsThisYear, endsThisYear, rentedFrom, rentedUntil);
            Money mortgageInterest =
                    mortgageInterestByProperty.getOrDefault(year, Map.of()).getOrDefault(property.getId(), Money.ZERO);
            Factor growthFactor = rentalGrowthFactor(rental, startDate, year, market);
            int holderCount = holders.size();
            Rental calcRental = buildCalcRental(rental, growthFactor, rentedMonths, mortgageInterest, holderCount);
            Money cashNetAnnual = annualNetRentalCash(rental, growthFactor, rentedMonths);

            Money totalCost = getRequired(costs, property.getId());
            var costShares = equalShares(totalCost, holderCount);
            var bState = buildings.get(property.getId());
            var buildingCostShares = bState != null ? equalShares(bState.capitalCost, holderCount) : List.<Money>of();
            var buildingUccShares = bState != null ? equalShares(bState.ucc, holderCount) : List.<Money>of();
            var couFmvShares =
                    changeOfUse != null ? equalShares(changeOfUse.getFairMarketValue(), holderCount) : List.<Money>of();
            var couBuildingFmvShares = changeOfUse != null
                            && changeOfUse.findBuildingFairMarketValue().isPresent()
                    ? equalShares(changeOfUse.findBuildingFairMarketValue().get(), holderCount)
                    : List.<Money>of();
            var holderCashShares = rentedMonths > 0 && !cashNetAnnual.isZero()
                    ? equalShares(cashNetAnnual, holderCount)
                    : List.<Money>of();
            String classId = property.getId().value() + "-bldg";
            Money newTotalUcc = Money.ZERO;
            boolean anyCcaClaimed = false;
            boolean couNotElected = false;
            @Nullable Money couNewAcb = null;
            @Nullable Money couNewBuildingCost = null;

            for (int holderIdx = 0; holderIdx < holderCount; holderIdx++) {
                var holderId = holders.get(holderIdx);
                var holder = taxpayer(holderId);
                LocalDate acq = getRequired(acquisitionDates, property.getId());
                var rolledOver = designations.findRolledOver(property.getId()).orElse(null);

                @Nullable Building calcBuilding = null;
                @Nullable DepreciableClass calcClass = null;
                boolean plannedFlip = isPlannedFlippedAtGain(property, acq, totalCost, null);
                if (bState != null && !plannedFlip && (!startsThisYear || bState.ucc.isPositive())) {
                    calcBuilding = Building.builder()
                            .capitalCost(buildingCostShares.get(holderIdx))
                            .classId(classId)
                            .build();
                    calcClass = DepreciableClass.builder()
                            .id(classId)
                            .classNumber(bState.classNumber)
                            .undepreciatedCapitalCost(buildingUccShares.get(holderIdx))
                            .build();
                }

                @Nullable
                ChangeOfUse holderCou = changeOfUse == null
                        ? null
                        : changeOfUse.toBuilder()
                                .fairMarketValue(couFmvShares.get(holderIdx))
                                .buildingFairMarketValue(
                                        couBuildingFmvShares.isEmpty() ? null : couBuildingFmvShares.get(holderIdx))
                                .build();

                boolean personalUseAtCou = startsThisYear && property.getType().isPersonalUse();
                var req = RealPropertyRequests.forPropertyYear(RealPropertyRequests.PropertyYear.builder()
                        .year(year)
                        .property(property)
                        .acquisitionDate(acq)
                        .costShare(costShares.get(holderIdx))
                        .personalUse(personalUseAtCou)
                        .ordinarilyInhabited(personalUseAtCou)
                        .incomeUseShare(rental.findIncomeUseShare().orElse(Rate.ONE))
                        .building(calcBuilding)
                        .depreciableClass(calcClass)
                        .rental(rentedMonths > 0 ? calcRental : null)
                        .changeOfUse(holderCou)
                        .rolledOver(rolledOver)
                        .nonResidentYears(
                                nonResidentYears(rolledOver != null ? rolledOver.acquisitionDate() : acq, year, holder))
                        .familyUnitYearsDesignated(designations.spentYears())
                        .policy(request.getRealPropertyPolicy())
                        .build());

                var resp = realPropertyCalculator.calculate(req);
                tables = tables.plus(resp.engine().tablesUsed());

                if (!resp.classes().isEmpty()) {
                    var clsRes = resp.classes().getFirst();
                    newTotalUcc = newTotalUcc.plus(clsRes.closingUndepreciatedCapitalCost());
                    if (clsRes.capitalCostAllowanceClaimed().isPositive()) {
                        anyCcaClaimed = true;
                    }
                }
                if (resp.t776() != null && !resp.t776().netRentalIncome().isZero()) {
                    recordRentalIncome(
                            year,
                            Years.lastDay(year),
                            property.getId(),
                            holderId,
                            resp.t776().netRentalIncome());
                }
                if (!resp.changeOfUseResults().isEmpty()) {
                    var couRes = resp.changeOfUseResults().getFirst();
                    if (!couRes.elected()) {
                        couNotElected = true;
                        couNewAcb = changeOfUse != null ? changeOfUse.getFairMarketValue() : null;
                        if (couRes.newBuildingCapitalCost() != null) {
                            couNewBuildingCost = couNewBuildingCost == null
                                    ? couRes.newBuildingCapitalCost()
                                    : couNewBuildingCost.plus(couRes.newBuildingCapitalCost());
                        }
                        var deemed = couRes.deemedDisposition();
                        if (deemed != null) {
                            if (deemed.flippedProperty()
                                    && deemed.businessIncome().isPositive()) {
                                recordFlippedProperty(year, holderId, property, deemed);
                            } else if (!deemed.capitalGain().isZero()) {
                                gainFlows.add(RealPropertyFlows.Gain.builder()
                                        .date(changeOfUse != null ? changeOfUse.getDate() : Years.lastDay(year))
                                        .amount(deemed.capitalGain())
                                        .propertyId(property.getId())
                                        .personId(holderId)
                                        .build());
                            }
                        }
                    }
                }
                if (rentedMonths > 0 && !cashNetAnnual.isZero()) {
                    recordMonthlyRentalCash(
                            year, property, holderId, holderCashShares.get(holderIdx), rentedMonths, null);
                }
            }

            if (bState != null) {
                bState.ucc = newTotalUcc;
                if (anyCcaClaimed) {
                    bState.ccaAllowedAfter1984 = true;
                }
            }
            if (couNotElected && changeOfUse != null) {
                if (couNewAcb != null) {
                    costs.put(property.getId(), couNewAcb);
                }
                acquisitionDates.put(property.getId(), changeOfUse.getDate());
                if (changeOfUse.isToIncome()) {
                    convertedToRental.add(property.getId());
                    section45Sub2ElectedOn.remove(property.getId());
                    if (couNewBuildingCost != null && bState == null) {
                        buildings.put(
                                property.getId(), new BuildingState(couNewBuildingCost, 1, couNewBuildingCost, false));
                    }
                } else {
                    convertedToRental.remove(property.getId());
                    buildings.remove(property.getId());
                }
            } else if (changeOfUse != null) {
                if (changeOfUse.isToIncome()) {
                    section45Sub2ElectedOn.put(property.getId(), changeOfUse.getDate());
                } else {
                    convertedToRental.remove(property.getId());
                }
            }
        }

        private @Nullable ChangeOfUse changeOfUseForYear(
                Property property,
                Property.Rental rental,
                boolean startsThisYear,
                boolean endsThisYear,
                @Nullable LocalDate rentedFrom,
                @Nullable LocalDate rentedUntil) {
            if (startsThisYear && rentedFrom != null) {
                return ChangeOfUse.builder()
                        .date(rentedFrom)
                        .toIncome(true)
                        .fairMarketValue(saleDayValue(property, rentedFrom))
                        .election(rental.findChangeOfUseElection().orElse(null))
                        .build();
            }
            if (endsThisYear && rentedUntil != null) {
                Money fmv = saleDayValue(property, rentedUntil);
                var bState = buildings.get(property.getId());
                Money buildingFmv = bState != null
                        ? buildingShareOf(fmv, bState.capitalCost, getRequired(costs, property.getId()), null)
                        : null;
                return ChangeOfUse.builder()
                        .date(rentedUntil)
                        .toIncome(false)
                        .fairMarketValue(fmv)
                        .buildingFairMarketValue(buildingFmv)
                        .election(rental.findChangeOfUseElection().orElse(null))
                        .capitalCostAllowanceAllowedAfter1984(bState != null && bState.ccaAllowedAfter1984)
                        .build();
            }
            return null;
        }

        private void processSale(TimelineEvent ev) {
            var property = getRequired(byId, requireNonNull(ev.propertyId()));
            Year saleYear = Year.from(ev.date());
            var holders = holdersBeforeSale(property, saleYear);
            if (holders.isEmpty()) {
                soldProperties.add(property.getId());
                return;
            }
            Money saleValue = saleDayValue(property, ev.date());
            var sale = property.findSale().orElse(Property.Sale.builder().build());
            Money commission = saleValue.times(sale.getCommissionRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money totalOutlays = commission.plus(sale.getOtherSellingCosts());
            Money totalCost = getRequired(costs, property.getId());
            int holderCount = holders.size();
            var proceedsShares = equalShares(saleValue, holderCount);
            var costShares = equalShares(totalCost, holderCount);
            var outlaysShares = equalShares(totalOutlays, holderCount);
            var payoffShares =
                    equalShares(mortgagePayoffsAtSale.getOrDefault(property.getId(), Money.ZERO), holderCount);

            var bState = buildings.get(property.getId());
            var buildingProceedsShares = bState != null
                    ? equalShares(
                            buildingShareOf(
                                    saleValue,
                                    bState.capitalCost,
                                    totalCost,
                                    sale.findBuildingShareOfValue().orElse(null)),
                            holderCount)
                    : List.<Money>of();
            var buildingCostShares = bState != null ? equalShares(bState.capitalCost, holderCount) : List.<Money>of();
            var buildingUccShares = bState != null ? equalShares(bState.ucc, holderCount) : List.<Money>of();

            var rental = property.findRental().orElse(null);
            int rentedMonths = rental != null
                    ? rentedMonthsInYear(
                            saleYear,
                            rentedFromDates.get(property.getId()),
                            rentedUntilDates.get(property.getId()),
                            ev.date())
                    : 0;
            Money mortgageInterest = mortgageInterestByProperty
                    .getOrDefault(saleYear, Map.of())
                    .getOrDefault(property.getId(), Money.ZERO);
            Factor growthFactor = rental != null ? rentalGrowthFactor(rental, startDate, saleYear, market) : Factor.ONE;
            @Nullable
            Rental calcRental = (rental != null && rentedMonths > 0)
                    ? buildCalcRental(rental, growthFactor, rentedMonths, mortgageInterest, holderCount)
                    : null;
            Money cashNetAnnual = (rental != null && rentedMonths > 0)
                    ? annualNetRentalCash(rental, growthFactor, rentedMonths)
                    : Money.ZERO;
            var holderCashShares = rental != null && rentedMonths > 0 && !cashNetAnnual.isZero()
                    ? equalShares(cashNetAnnual, holderCount)
                    : List.<Money>of();

            boolean eligibleResidence =
                    property.getType().isPersonalUse() && !convertedToRental.contains(property.getId());
            boolean s45Sub2Capped = eligibleResidence && isBeyondSection45Sub2Cap(property.getId(), saleYear);
            List<Year> chosenYearsForPair = null;
            boolean usePolicy = eligibleResidence && !anyFlagged && !s45Sub2Capped;
            String classId = property.getId().value() + "-bldg";

            for (int holderIdx = 0; holderIdx < holderCount; holderIdx++) {
                var holderId = holders.get(holderIdx);
                var holder = taxpayer(holderId);
                LocalDate acq = getRequired(acquisitionDates, property.getId());
                var rolledOver = designations.findRolledOver(property.getId()).orElse(null);

                List<Year> explicitYears = null;
                if (eligibleResidence) {
                    if (chosenYearsForPair != null) {
                        explicitYears = chosenYearsForPair;
                    } else if (property.isPrincipalResidence()) {
                        explicitYears = openEligibleResidentYears(property.getId(), acq, rolledOver, saleYear, holder);
                    } else if (anyFlagged) {
                        explicitYears = List.of();
                    } else if (s45Sub2Capped) {
                        explicitYears = openEligibleResidentYears(property.getId(), acq, rolledOver, saleYear, holder);
                    }
                }

                List<ResidenceCandidate> familyUnit = usePolicy && chosenYearsForPair == null
                        ? buildFamilyUnitCandidates(property.getId(), saleYear)
                        : null;

                @Nullable Building calcBuilding = null;
                @Nullable DepreciableClass calcClass = null;
                if (bState != null) {
                    calcBuilding = Building.builder()
                            .capitalCost(buildingCostShares.get(holderIdx))
                            .classId(classId)
                            .build();
                    calcClass = DepreciableClass.builder()
                            .id(classId)
                            .classNumber(bState.classNumber)
                            .undepreciatedCapitalCost(buildingUccShares.get(holderIdx))
                            .build();
                }

                Money proceedsShare = proceedsShares.get(holderIdx);
                Money outlaysShare = outlaysShares.get(holderIdx);
                Money netProceedsShare = proceedsShare
                        .minus(outlaysShare)
                        .minus(payoffShares.get(holderIdx))
                        .atLeastZero();

                var req = RealPropertyRequests.forPropertyYear(RealPropertyRequests.PropertyYear.builder()
                        .year(saleYear)
                        .property(property)
                        .acquisitionDate(acq)
                        .costShare(costShares.get(holderIdx))
                        .personalUse(eligibleResidence)
                        .ordinarilyInhabited(eligibleResidence)
                        .incomeUseShare(
                                rental != null ? rental.findIncomeUseShare().orElse(Rate.ONE) : null)
                        .building(calcBuilding)
                        .depreciableClass(calcClass)
                        .rental(calcRental)
                        .disposition(RealPropertyRequests.disposition(
                                ev.date(),
                                proceedsShare,
                                outlaysShare,
                                buildingProceedsShares.isEmpty() ? null : buildingProceedsShares.get(holderIdx),
                                DispositionKind.SALE,
                                sale.findFlippedPropertyEvent().orElse(null)))
                        .explicitYears(explicitYears)
                        .rolledOver(rolledOver)
                        .nonResidentYears(nonResidentYears(
                                rolledOver != null ? rolledOver.acquisitionDate() : acq, saleYear, holder))
                        .familyUnitYearsDesignated(designations.spentYears())
                        .familyUnit(familyUnit)
                        .policy(request.getRealPropertyPolicy())
                        .build());

                var response = realPropertyCalculator.calculate(req);
                tables = tables.plus(response.engine().tablesUsed());
                var disp = response.dispositions().getFirst();
                if (chosenYearsForPair == null && disp.principalResidenceExemption() != null) {
                    chosenYearsForPair = disp.principalResidenceExemption().yearsDesignated().stream()
                            .map(Year::of)
                            .toList();
                }

                AccountId target = sale.findProceedsToAccountId().orElse(cashFlowAccountId);
                proceedsFlows.add(RealPropertyFlows.Proceeds.builder()
                        .date(ev.date())
                        .amount(netProceedsShare)
                        .toAccountId(target)
                        .propertyId(property.getId())
                        .personId(holderId)
                        .build());
                if (disp.flippedProperty() && disp.businessIncome().isPositive()) {
                    recordFlippedProperty(saleYear, holderId, property, disp);
                } else if (!disp.capitalGain().isZero()) {
                    gainFlows.add(RealPropertyFlows.Gain.builder()
                            .date(ev.date())
                            .amount(disp.capitalGain())
                            .propertyId(property.getId())
                            .personId(holderId)
                            .build());
                }
                if (response.t776() != null
                        && !response.t776().netRentalIncome().isZero()) {
                    recordRentalIncome(
                            saleYear,
                            ev.date(),
                            property.getId(),
                            holderId,
                            response.t776().netRentalIncome());
                }
                if (rental != null && rentedMonths > 0 && !cashNetAnnual.isZero()) {
                    recordMonthlyRentalCash(
                            saleYear, property, holderId, holderCashShares.get(holderIdx), rentedMonths, ev.date());
                }
            }
            if (chosenYearsForPair != null && !chosenYearsForPair.isEmpty()) {
                designations.recordDesignated(chosenYearsForPair);
            }
            buildings.remove(property.getId());
            soldProperties.add(property.getId());
        }

        private void processDeath(Year year, TimelineEvent ev) {
            new DeathBatch(year, taxpayer(requireNonNull(ev.personId())), ev.date()).run();
        }

        @Builder(toBuilder = true)
        private record HeldAtDeath(
                Property property,
                List<Year> designatedYears,
                boolean rolledOver,
                List<Year> openYearsForRollover,
                LocalDate effectiveAcquisition) {

            HeldAtDeath {
                requireNonNull(property);
                designatedYears = List.copyOf(designatedYears);
                openYearsForRollover = List.copyOf(openYearsForRollover);
                requireNonNull(effectiveAcquisition);
            }
        }

        private final class DeathBatch {
            private final Year year;
            private final Taxpayer person;
            private final LocalDate death;
            private final @Nullable PersonId spouse;
            private final @Nullable PersonId byWill;
            private final List<HeldAtDeath> held = new ArrayList<>();
            private final List<PropertyAtDeathCalculator.Property> asked = new ArrayList<>();
            private final PropertyAtDeathRequests.DepreciableClassPool classPool =
                    new PropertyAtDeathRequests.DepreciableClassPool(separateClassCost);
            private final Map<PropertyId, List<Integer>> askedIndexByProperty = new HashMap<>();
            private int responseIndex;

            DeathBatch(Year year, Taxpayer person, LocalDate death) {
                this.year = year;
                this.person = person;
                this.death = death;
                var foundSpouse = events.findSpouseAtDeath(person.getId(), year)
                        .filter(p -> events.isAlive(p, year.plusYears(1)));
                this.spouse = foundSpouse.orElse(null);
                this.byWill = foundSpouse
                        .filter(_ ->
                                events.findSpouseByWill(person.getId(), year).isPresent())
                        .orElse(null);
            }

            void run() {
                for (var property : properties) {
                    collectProperty(property);
                }
                if (asked.isEmpty()) {
                    return;
                }
                var spouseTaxpayer = spouse != null ? Projection.this.taxpayer(spouse) : null;
                var padResult = propertyAtDeath.calculate(
                        PropertyAtDeathRequests.forRealEstate(death, person, spouseTaxpayer, asked, classPool.build()));

                // Any recapture or terminal loss from depreciable rental buildings at death goes to T1 line 12600.
                Money deathRentalAdj = Money.ZERO;
                for (var cls : padResult.depreciableClasses().values()) {
                    deathRentalAdj = deathRentalAdj
                            .plus(cls.recapturedCapitalCostAllowance())
                            .minus(cls.terminalLoss());
                }
                if (!deathRentalAdj.isZero()) {
                    recordRentalIncome(year, death, held.getFirst().property().getId(), person.getId(), deathRentalAdj);
                }

                applyDispositions(padResult.properties());
            }

            private void collectProperty(Property property) {
                if (soldProperties.contains(property.getId()) || unpurchasedProperties.contains(property.getId())) {
                    return;
                }
                var holders = holdersBeforeSale(property, year);
                int holderIndex = holders.indexOf(person.getId());
                if (holderIndex < 0) {
                    return;
                }
                boolean toSpouse = holders.size() == 1 ? byWill != null : spouse != null && holders.contains(spouse);
                Money value = projectedValues.getOrDefault(year, Map.of()).getOrDefault(property.getId(), Money.ZERO);
                LocalDate acq = getRequired(acquisitionDates, property.getId());
                var rolledOver = designations.findRolledOver(property.getId()).orElse(null);
                LocalDate effectiveAcq = rolledOver != null ? rolledOver.acquisitionDate() : acq;

                List<Year> designatedYears = List.of();
                List<Year> openYears = List.of();
                if (property.getType().isPersonalUse() && !convertedToRental.contains(property.getId())) {
                    openYears = openEligibleResidentYears(property.getId(), acq, rolledOver, year, person);
                    designatedYears =
                            designatedYears(property, holders.size(), holderIndex, toSpouse, value, openYears);
                }

                var heldItem = HeldAtDeath.builder()
                        .property(property)
                        .designatedYears(designatedYears)
                        .rolledOver(toSpouse && !property.isElectOutOfSpousalRollover())
                        .openYearsForRollover(openYears)
                        .effectiveAcquisition(effectiveAcq)
                        .build();
                held.add(heldItem);

                addAskedProperty(heldItem, holders.size(), holderIndex, toSpouse, value);
            }

            private List<Year> designatedYears(
                    Property property,
                    int holderCount,
                    int holderIndex,
                    boolean toSpouse,
                    Money value,
                    List<Year> openYears) {
                if (property.isPrincipalResidence()) {
                    return openYears;
                }
                if (anyFlagged || (toSpouse && !property.isElectOutOfSpousalRollover())) {
                    return List.of();
                }
                LocalDate acq = getRequired(acquisitionDates, property.getId());
                var rolledOver = designations.findRolledOver(property.getId()).orElse(null);
                LocalDate effectiveAcq = rolledOver != null ? rolledOver.acquisitionDate() : acq;
                var familyUnit = buildFamilyUnitCandidates(property.getId(), year);
                Money shareValue = equalShares(value, holderCount).get(holderIndex);
                Money shareCost = equalShares(getRequired(costs, property.getId()), holderCount)
                        .get(holderIndex);
                var preResp = realPropertyCalculator.calculate(
                        RealPropertyRequests.forPropertyYear(RealPropertyRequests.PropertyYear.builder()
                                .year(year)
                                .property(property)
                                .acquisitionDate(acq)
                                .costShare(shareCost)
                                .personalUse(true)
                                .ordinarilyInhabited(true)
                                .disposition(RealPropertyRequests.disposition(
                                        death, shareValue, Money.ZERO, null, DispositionKind.DEATH, null))
                                .rolledOver(rolledOver)
                                .nonResidentYears(nonResidentYears(effectiveAcq, year, person))
                                .familyUnitYearsDesignated(designations.spentYears())
                                .familyUnit(familyUnit)
                                .policy(request.getRealPropertyPolicy())
                                .build()));
                tables = tables.plus(preResp.engine().tablesUsed());
                var pre = preResp.dispositions().getFirst().principalResidenceExemption();
                if (pre == null) {
                    return List.of();
                }
                var allowed = Set.copyOf(openYears);
                return pre.yearsDesignated().stream()
                        .map(Year::of)
                        .filter(allowed::contains)
                        .toList();
            }

            private void addAskedProperty(
                    HeldAtDeath item, int holderCount, int holderIndex, boolean toSpouse, Money value) {
                var property = item.property();
                Year effectiveStartYear = Year.from(item.effectiveAcquisition());
                var designatedYears = item.designatedYears();
                var bState = buildings.get(property.getId());
                Money totalCost = getRequired(costs, property.getId());
                var partialIncome = PropertyAtDeathRequests.partialIncomeShare(property);
                LocalDate rentedFrom = rentedFromDates.get(property.getId());
                boolean rentedByDeath = rentedFrom == null || !rentedFrom.isAfter(death);
                if (bState != null && partialIncome.isPresent() && rentedByDeath) {
                    Money buildingVal = buildingShareOf(value, bState.capitalCost, totalCost, null);
                    Money uccShare = equalShares(bState.ucc, holderCount).get(holderIndex);
                    String classId = classPool.assign(
                            property.getId(),
                            bState.classNumber,
                            bState.capitalCost.min(totalCost),
                            PropertyAtDeathRequests.deceasedShare(holderCount),
                            partialIncome.get(),
                            uccShare);
                    askedIndexByProperty.put(
                            property.getId(), List.of(responseIndex, responseIndex + 1, responseIndex + 2));
                    responseIndex += 3;
                    asked.add(PropertyAtDeathRequests.partialIncomeResidence(
                                    PropertyAtDeathRequests.RealEstate.builder()
                                            .property(property)
                                            .person(person)
                                            .start(effectiveStartYear)
                                            .death(year)
                                            .value(value)
                                            .cost(totalCost)
                                            .holders(holderCount)
                                            .toSpouse(toSpouse)
                                            .designated(designatedYears)
                                            .build(),
                                    partialIncome.get(),
                                    classId,
                                    bState.capitalCost,
                                    buildingVal)
                            .build());
                    return;
                }
                if (bState != null && (!property.getType().isPersonalUse() || rentedByDeath)) {
                    Money buildingVal = buildingShareOf(value, bState.capitalCost, totalCost, null);
                    Money landVal = value.minus(buildingVal).atLeastZero();
                    Money landCost = totalCost.minus(bState.capitalCost).atLeastZero();
                    Money uccShare = equalShares(bState.ucc, holderCount).get(holderIndex);
                    String classId = classPool.assign(
                            property.getId(),
                            bState.classNumber,
                            bState.capitalCost,
                            PropertyAtDeathRequests.deceasedShare(holderCount),
                            Rate.ONE,
                            uccShare);
                    var indices = new ArrayList<Integer>();
                    @Nullable String landId = null;
                    if (landCost.isPositive() || landVal.isPositive()) {
                        landId = property.getId().value();
                        indices.add(responseIndex++);
                        asked.add(PropertyAtDeathRequests.realEstate(PropertyAtDeathRequests.RealEstate.builder()
                                        .property(property)
                                        .person(person)
                                        .start(effectiveStartYear)
                                        .death(year)
                                        .value(landVal)
                                        .cost(landCost)
                                        .holders(holderCount)
                                        .toSpouse(toSpouse)
                                        .designated(List.of())
                                        .build())
                                .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                .yearsOwned(null)
                                .designatedYears(null)
                                .residentInCanadaInAcquisitionYear(null)
                                .build());
                    }
                    indices.add(responseIndex++);
                    asked.add(PropertyAtDeathRequests.depreciableBuilding(
                                    PropertyAtDeathRequests.DepreciableBuilding.builder()
                                            .property(property)
                                            .propertyId(property.getId().value() + "/building")
                                            .classId(classId)
                                            .buildingValue(buildingVal)
                                            .buildingCapitalCost(bState.capitalCost)
                                            .holders(holderCount)
                                            .toSpouse(toSpouse)
                                            .subjacentLandId(landId)
                                            .build())
                            .build());
                    askedIndexByProperty.put(property.getId(), indices);
                    return;
                }
                askedIndexByProperty.put(property.getId(), List.of(responseIndex++));
                asked.add(PropertyAtDeathRequests.realEstate(PropertyAtDeathRequests.RealEstate.builder()
                                .property(property)
                                .person(person)
                                .start(effectiveStartYear)
                                .death(year)
                                .value(value)
                                .cost(totalCost)
                                .holders(holderCount)
                                .toSpouse(toSpouse)
                                .designated(designatedYears)
                                .build())
                        .build());
            }

            private void applyDispositions(List<PropertyAtDeath.Disposition> dispositions) {
                for (var item : held) {
                    var prop = item.property();
                    var id = prop.getId();
                    for (int idx : getRequired(askedIndexByProperty, id)) {
                        var disposition = dispositions.get(idx);
                        Money recipientBasis = disposition.type() == PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY
                                        && item.rolledOver()
                                        && disposition.recipientCapitalCost() != null
                                ? disposition.recipientCapitalCost()
                                : disposition.recipientCost();
                        costs.put(
                                id,
                                getRequired(costs, id)
                                        .minus(disposition.adjustedCostBase())
                                        .plus(recipientBasis));
                        if (!disposition.capitalGain().isZero()) {
                            deathGains
                                    .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                                    .merge(person.getId(), disposition.capitalGain(), Money::plus);
                        }
                        if (disposition.type() == PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY) {
                            var bState = buildings.get(id);
                            if (bState != null) {
                                if (item.rolledOver()) {
                                    // s. 70(6)(e): carry capital cost, UCC (= recipientCost), and deemed CCA flag
                                    if (disposition.recipientCapitalCost() != null) {
                                        bState.capitalCost = bState.capitalCost
                                                .minus(disposition.adjustedCostBase())
                                                .plus(disposition.recipientCapitalCost());
                                    }
                                    if (disposition.depreciationDeemedAllowed() != null
                                            && disposition
                                                    .depreciationDeemedAllowed()
                                                    .isPositive()) {
                                        bState.ccaAllowedAfter1984 = true;
                                    }
                                } else {
                                    buildings.remove(id);
                                }
                            }
                        }
                    }
                    if (prop.getType().isPersonalUse()) {
                        if (item.rolledOver()) {
                            designations.recordRollover(id, item.effectiveAcquisition(), item.openYearsForRollover());
                        } else if (!item.designatedYears().isEmpty()) {
                            designations.recordDesignated(item.designatedYears());
                        }
                    }
                }
            }
        }

        private void recordRentalIncome(
                Year year, LocalDate date, PropertyId propertyId, PersonId personId, Money netRental) {
            rentalIncomeFlows.add(RealPropertyFlows.RentalIncome.builder()
                    .date(date)
                    .amount(netRental)
                    .propertyId(propertyId)
                    .personId(personId)
                    .build());
            rentalIncomeByYear
                    .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                    .merge(personId, netRental, Money::plus);
        }

        private void recordMonthlyRentalCash(
                Year year,
                Property property,
                PersonId holderId,
                Money holderCashShare,
                int rentedMonths,
                @Nullable LocalDate cutoffDate) {
            var propertyId = property.getId();
            var rental = property.findRental().orElseThrow();
            LocalDate rentedFrom = rentedFromDates.get(propertyId);
            var monthlyCashShares = equalShares(holderCashShare, rentedMonths);
            AccountId target = rental.findRentsToAccountId().orElse(cashFlowAccountId);
            int firstMonth = firstRentedMonth(year, rentedFrom);
            for (int m = 0; m < rentedMonths; m++) {
                LocalDate cashDate = LocalDate.of(year.getValue(), firstMonth + m, 1);
                if (!cashDate.isBefore(startDate) && (cutoffDate == null || !cashDate.isAfter(cutoffDate))) {
                    rentalCashFlows.add(RealPropertyFlows.RentalCash.builder()
                            .date(cashDate)
                            .amount(monthlyCashShares.get(m))
                            .accountId(target)
                            .propertyId(propertyId)
                            .personId(holderId)
                            .build());
                }
            }
        }

        private boolean isPlannedFlippedAtGain(
                Property property, LocalDate acq, Money cost, @Nullable LocalDate closingDate) {
            if (property.getType() == Property.Type.LAND) {
                return false;
            }
            if (property.getProvinceOrState() != null
                    && !property.getProvinceOrState().isCanada()) {
                return false;
            }
            LocalDate plannedSale = events.findSale(property.getId()).orElse(closingDate);
            if (plannedSale == null || !realPropertyCalculator.isFlippedHoldingPeriod(acq, plannedSale)) {
                return false;
            }
            var sale = property.findSale().orElse(Property.Sale.builder().build());
            if (sale.findFlippedPropertyEvent().isPresent()) {
                return false;
            }
            Money saleValue = saleDayValue(property, plannedSale);
            Money commission = saleValue.times(sale.getCommissionRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money totalOutlays = commission.plus(sale.getOtherSellingCosts());
            return saleValue.minus(cost).minus(totalOutlays).isGreaterThan(Money.ZERO);
        }

        private void recordFlippedProperty(
                Year year, PersonId holderId, Property property, RealPropertyCalculator.PropertyDisposition disp) {
            String name = property.getName() != null && !property.getName().isBlank()
                    ? property.getName()
                    : property.getId().value();
            var form = PersonalTaxRequest.T2125
                    .builder()
                    .name(name)
                    .type(PersonalTaxRequest.T2125.Type.BUSINESS)
                    .grossSales(disp.proceedsOfDisposition())
                    .purchases(disp.adjustedCostBase())
                    .otherExpenses(disp.outlaysAndExpenses())
                    .build();
            flippedPropertyForms
                    .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                    .computeIfAbsent(holderId, _ -> new ArrayList<>())
                    .add(form);
        }

        private Result buildResult() {
            return Result.builder()
                    .realEstateGainsAtDeath(deathGains)
                    .rentalIncomeByYear(rentalIncomeByYear)
                    .homeBuyersAmountByYear(homeBuyersAmountByYear)
                    .flippedPropertyForms(flippedPropertyForms)
                    .corporatePropertyBases(corpPropertyBases)
                    .flows(RealPropertyFlows.builder()
                            .proceeds(proceedsFlows)
                            .gains(gainFlows)
                            .purchases(purchaseFlows)
                            .purchaseTransfers(purchaseTransferFlows)
                            .rentalCash(rentalCashFlows)
                            .rentalIncome(rentalIncomeFlows)
                            .corporateProceeds(corpProceedsFlows)
                            .corporateGains(corpGainFlows)
                            .corporatePurchases(corpPurchaseFlows)
                            .corporateRentalCash(corpRentalCashFlows)
                            .corporateRentalIncome(corpRentalIncomeFlows)
                            .corporateBusinessIncome(corpBusinessIncomeFlows)
                            .build())
                    .tablesUsed(tables)
                    .build();
        }

        private Taxpayer taxpayer(PersonId id) {
            return taxpayers.stream()
                    .filter(t -> t.getId().equals(id))
                    .findFirst()
                    .orElseThrow();
        }

        /**
         * ITA s. 118.05(1): qualifying home purchased by an individual who (nor their spouse or common-law partner)
         * owned a home they occupied in the period beginning at the start of the fourth preceding calendar year before
         * the acquisition.
         */
        private boolean isFirstTimeHomeBuyer(
                LocalDate purchaseDate, PropertyId purchasedPropertyId, PersonId holderId) {
            Year purchaseYear = Year.from(purchaseDate);
            Year windowStart = purchaseYear.minusYears(4);
            var relevantPeople = new HashSet<PersonId>();
            relevantPeople.add(holderId);
            events.findSpouseOn(holderId, purchaseDate).ifPresent(relevantPeople::add);

            for (var personId : relevantPeople) {
                var taxpayer = taxpayers.stream()
                        .filter(t -> t.getId().equals(personId))
                        .findFirst()
                        .orElse(null);
                if (taxpayer != null) {
                    var ownedSince = taxpayer.getOpening().findHomeOwnedSince().orElse(null);
                    if (ownedSince != null && !ownedSince.isBefore(windowStart)) {
                        return false;
                    }
                }
            }
            for (var other : properties) {
                if (other.getId().equals(purchasedPropertyId)
                        || other.getType() != Property.Type.HOME
                        || unpurchasedProperties.contains(other.getId())) {
                    continue;
                }
                var otherSold = events.findSale(other.getId()).orElse(null);
                if (otherSold != null && Year.from(otherSold).isBefore(windowStart)) {
                    continue;
                }
                Year checkYear = otherSold != null && Year.from(otherSold).isBefore(purchaseYear)
                        ? Year.from(otherSold)
                        : purchaseYear;
                boolean ownedByRelevant = relevantPeople.contains(other.getOwnerId())
                        || (other.getCoOwnerId() != null && relevantPeople.contains(other.getCoOwnerId()))
                        || holdersBeforeSale(other, checkYear).stream().anyMatch(relevantPeople::contains);
                if (ownedByRelevant) {
                    return false;
                }
            }
            return true;
        }

        private Money saleDayValue(Property property, LocalDate saleDate) {
            Year saleYear = Year.from(saleDate);
            Money opening = saleYear.equals(startYear)
                    ? property.getValue()
                    : projectedValues
                            .getOrDefault(saleYear.minusYears(1), Map.of())
                            .getOrDefault(property.getId(), property.getValue());
            LocalDate from = saleYear.equals(startYear) ? startDate : saleYear.atDay(1);
            var growth = property.getGrowth().between(from, saleDate, market);
            return opening.times(growth).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        private List<PersonId> holdersBeforeSale(Property property, Year year) {
            var owners = new ArrayList<PersonId>(2);
            owners.add(property.getOwnerId());
            if (property.getCoOwnerId() != null) {
                owners.add(property.getCoOwnerId());
            }
            var alive = owners.stream().filter(p -> events.isAlive(p, year)).toList();
            return !alive.isEmpty()
                    ? alive
                    : taxpayers.stream()
                            .map(Taxpayer::getId)
                            .filter(p -> events.isAlive(p, year)
                                    && owners.stream().noneMatch(o -> events.revokesGiftsTo(o, p)))
                            .toList();
        }

        /**
         * ITA s. 45(2) & s. 54 "principal residence" (d): at most 4 non-inhabited rental years following a s. 45(2)
         * election may be designated as a principal residence (absent a s. 54.1 employer relocation, out of scope).
         * If {@code rentedFrom} is January 1, the property was not ordinarily inhabited in that year either, so that
         * year counts as year 1 of the 4-year cap.
         */
        private boolean isBeyondSection45Sub2Cap(PropertyId propertyId, Year year) {
            LocalDate electedOn = section45Sub2ElectedOn.get(propertyId);
            if (electedOn == null) {
                return false;
            }
            int firstNonInhabitedYear = electedOn.getDayOfYear() == 1 ? electedOn.getYear() : electedOn.getYear() + 1;
            if (year.getValue() < firstNonInhabitedYear) {
                return false;
            }
            LocalDate rentedUntil = rentedUntilDates.get(propertyId);
            if (rentedUntil != null && year.getValue() >= rentedUntil.getYear()) {
                return false;
            }
            return year.getValue() >= firstNonInhabitedYear + 4;
        }

        private List<Year> openEligibleResidentYears(
                PropertyId propertyId,
                LocalDate acquisitionDate,
                ResidenceDesignations.@Nullable RolledOverHistory rolledOver,
                Year dispositionYear,
                Taxpayer person) {
            var residence = ResidenceInCanada.of(person);
            var years = new ArrayList<Year>();
            int start = rolledOver != null ? rolledOver.acquisitionDate().getYear() : acquisitionDate.getYear();
            int ownStart = acquisitionDate.getYear();
            int end = dispositionYear.getValue();
            for (int y = start; y <= end; y++) {
                Year current = Year.of(y);
                boolean eligible = y >= ownStart
                        || (rolledOver != null
                                && rolledOver.deemedPrincipalResidenceYears().contains(current));
                if (eligible
                        && !isBeyondSection45Sub2Cap(propertyId, current)
                        && !designations.spentYears().contains(current)
                        && residence.residentAtAnyTimeIn(current)) {
                    years.add(current);
                }
            }
            return years;
        }

        private List<ResidenceCandidate> buildFamilyUnitCandidates(PropertyId excludeId, Year year) {
            var candidates = new ArrayList<ResidenceCandidate>();
            for (var other : properties) {
                if (other.getId().equals(excludeId)
                        || soldProperties.contains(other.getId())
                        || !other.getType().isPersonalUse()
                        || convertedToRental.contains(other.getId())) {
                    continue;
                }
                if (holdersBeforeSale(other, year).isEmpty()) {
                    continue;
                }
                Money val = projectedValues.getOrDefault(year, Map.of()).getOrDefault(other.getId(), other.getValue());
                Money cost = getRequired(costs, other.getId());
                LocalDate acq = designations
                        .findRolledOver(other.getId())
                        .map(ResidenceDesignations.RolledOverHistory::acquisitionDate)
                        .orElseGet(() -> getRequired(acquisitionDates, other.getId()));
                var eligible = new ArrayList<Year>();
                for (int y = acq.getYear(); y <= year.getValue(); y++) {
                    Year candidateYear = Year.of(y);
                    if (!designations.spentYears().contains(candidateYear)
                            && !isBeyondSection45Sub2Cap(other.getId(), candidateYear)) {
                        eligible.add(candidateYear);
                    }
                }
                candidates.add(ResidenceCandidate.builder()
                        .propertyId(other.getId().value())
                        .acquisitionDate(acq)
                        .projectedGain(val.minus(cost).atLeastZero())
                        .eligibleYears(eligible)
                        .build());
            }
            return candidates;
        }

        private final class CorporateProjection {
            private final Corporation corp;
            private final CorporationId corpId;
            private final @Nullable LocalDate closingDate;
            private final Map<PropertyId, Money> corpCosts = new HashMap<>();
            private final Map<PropertyId, LocalDate> corpAcqDates = new HashMap<>();
            private final Map<PropertyId, BuildingState> corpBuildings = new HashMap<>();
            private final Set<PropertyId> corpSold = new HashSet<>();
            private final Set<PropertyId> corpUnpurchased = new HashSet<>();

            CorporateProjection(Corporation corp) {
                this.corp = corp;
                this.corpId = corp.getId();
                this.closingDate = events.findClosing(corpId).orElse(null);
            }

            void run() {
                initializeCorporateProperties();
                LocalDate corpEnd = closingDate != null && closingDate.isBefore(endDate) ? closingDate : endDate;
                for (TaxYear fullTaxYear = corp.taxYearContaining(startDate);
                        !fullTaxYear.start().isAfter(corpEnd);
                        fullTaxYear = corp.taxYearAfter(fullTaxYear)) {
                    processTaxYear(fullTaxYear);
                }
            }

            private void initializeCorporateProperties() {
                for (var p : corp.getProperties()) {
                    corpCosts.put(p.getId(), p.getAdjustedCostBase());
                    corpAcqDates.put(
                            p.getId(),
                            p.findAcquired().flatMap(d -> d.findDay(events)).orElse(startDate));
                    p.findBuilding()
                            .ifPresent(b -> corpBuildings.put(
                                    p.getId(),
                                    new BuildingState(
                                            b.getCapitalCost(),
                                            b.getClassNumber(),
                                            b.getUndepreciatedCapitalCost(),
                                            b.getUndepreciatedCapitalCost().isLessThan(b.getCapitalCost()))));
                    events.findPurchase(p.getId()).ifPresent(_ -> corpUnpurchased.add(p.getId()));
                    if (!corpUnpurchased.contains(p.getId())) {
                        recordBasis(p.getId(), getRequired(corpAcqDates, p.getId()), p.getAdjustedCostBase());
                    }
                }
            }

            private void processTaxYear(TaxYear fullTaxYear) {
                boolean closingThisTaxYear = closingDate != null && fullTaxYear.contains(closingDate);
                LocalDate taxYearStart = fullTaxYear.start();
                LocalDate taxYearEnd = closingThisTaxYear && closingDate != null ? closingDate : fullTaxYear.end();
                LocalDate effectiveEnd = taxYearEnd.isAfter(endDate) ? endDate : taxYearEnd;
                Year taxYearEndYear = Year.from(effectiveEnd);
                int days = (int) (ChronoUnit.DAYS.between(taxYearStart, effectiveEnd) + 1);
                @Nullable Integer taxationYearDays = days > 0 && days < 365 ? days : null;

                for (var property : corp.getProperties()) {
                    if (corpSold.contains(property.getId())) {
                        continue;
                    }
                    processCorporatePurchase(property, taxYearStart, effectiveEnd);
                    if (corpUnpurchased.contains(property.getId())) {
                        continue;
                    }
                    processCorporatePropertyYear(
                            property, taxYearStart, effectiveEnd, taxYearEndYear, taxationYearDays, closingThisTaxYear);
                }
            }

            private void processCorporatePurchase(Property property, LocalDate taxYearStart, LocalDate effectiveEnd) {
                var purchaseDateOpt = events.findPurchase(property.getId());
                if (purchaseDateOpt.isEmpty()
                        || !corpUnpurchased.contains(property.getId())
                        || purchaseDateOpt.get().isBefore(taxYearStart)
                        || purchaseDateOpt.get().isAfter(effectiveEnd)) {
                    return;
                }
                LocalDate purchaseDate = purchaseDateOpt.get();
                var purchase = property.findPurchase()
                        .orElse(Property.Purchase.builder().build());
                Money purchasePrice = saleDayValue(property, purchaseDate);
                Province province = property.getProvinceOrState() != null
                        ? property.getProvinceOrState().findProvince().orElse(corp.getProvince())
                        : corp.getProvince();
                var ltt = landTransferTaxCalculator.calculate(
                        LandTransferTaxRequests.forPurchase(province, purchaseDate, purchasePrice, purchase));
                tables = tables.plus(ltt.engine().tablesUsed());
                Money totalAcqCost = purchasePrice.plus(ltt.payable()).plus(purchase.getOtherClosingCosts());
                corpCosts.put(property.getId(), totalAcqCost);
                corpAcqDates.put(property.getId(), purchaseDate);
                purchase.findBuildingShareOfCost().ifPresent(share -> {
                    Money bCost = totalAcqCost.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                    corpBuildings.put(property.getId(), new BuildingState(bCost, 1, bCost, false));
                });
                recordBasis(property.getId(), purchaseDate, totalAcqCost);
                Money mortgageAdvance = mortgageAdvancesByProperty.getOrDefault(property.getId(), Money.ZERO);
                Money netCash = totalAcqCost.minus(mortgageAdvance).atLeastZero();
                if (netCash.isPositive()) {
                    corpPurchaseFlows.add(RealPropertyFlows.CorporatePurchase.builder()
                            .date(purchaseDate)
                            .amount(netCash)
                            .corporationId(corpId)
                            .propertyId(property.getId())
                            .build());
                }
                corpUnpurchased.remove(property.getId());
            }

            private void processCorporatePropertyYear(
                    Property property,
                    LocalDate taxYearStart,
                    LocalDate effectiveEnd,
                    Year taxYearEndYear,
                    @Nullable Integer taxationYearDays,
                    boolean closingThisTaxYear) {
                // Determine sale date: explicit sale in this taxation year, or forced wind-up sale on closingDate.
                @Nullable
                LocalDate saleDate = events.findSale(property.getId())
                        .filter(d -> !d.isBefore(taxYearStart) && !d.isAfter(effectiveEnd))
                        .orElse(null);
                if (saleDate == null && closingThisTaxYear) {
                    saleDate = closingDate;
                }

                LocalDate acq = getRequired(corpAcqDates, property.getId());
                var rental = property.findRental().orElse(null);
                @Nullable
                LocalDate rentedFrom = rental != null
                        ? rental.findRentedFrom()
                                .flatMap(d -> d.findDay(events))
                                .orElse(null)
                        : null;
                @Nullable
                LocalDate effectiveRentedFrom = rentedFrom == null
                        ? (acq.isAfter(taxYearStart) ? acq : null)
                        : (acq.isAfter(rentedFrom) ? acq : rentedFrom);
                @Nullable
                LocalDate rentedUntil = rental != null
                        ? rental.findRentedUntil()
                                .flatMap(d -> d.findDay(events))
                                .orElse(null)
                        : null;
                var rentedYearMonths = rental != null
                        ? rentedYearMonthsInPeriod(
                                taxYearStart, effectiveEnd, effectiveRentedFrom, rentedUntil, saleDate)
                        : List.<YearMonth>of();
                int rentedMonths = rentedYearMonths.size();
                if (saleDate == null && rentedMonths == 0) {
                    return;
                }

                Money totalCost = getRequired(corpCosts, property.getId());
                var bState = corpBuildings.get(property.getId());
                String classId = property.getId().value() + "-bldg";

                @Nullable Building calcBuilding = null;
                @Nullable DepreciableClass calcClass = null;
                boolean plannedFlip = isPlannedFlippedAtGain(property, acq, totalCost, closingDate);
                if (bState != null && !plannedFlip) {
                    calcBuilding = Building.builder()
                            .capitalCost(bState.capitalCost)
                            .classId(classId)
                            .build();
                    calcClass = DepreciableClass.builder()
                            .id(classId)
                            .classNumber(bState.classNumber)
                            .undepreciatedCapitalCost(bState.ucc)
                            .build();
                }

                Money mortgageInterest = mortgageInterestForPeriod(
                        property.getId(), taxYearStart, effectiveEnd, mortgageInterestByProperty);
                Factor growthFactor =
                        rental != null ? rentalGrowthFactor(rental, startDate, taxYearStart, market) : Factor.ONE;
                @Nullable
                Rental calcRental = (rental != null && rentedMonths > 0)
                        ? buildCalcRental(rental, growthFactor, rentedMonths, mortgageInterest, 1)
                        : null;
                Money cashNetAnnual = (rental != null && rentedMonths > 0)
                        ? annualNetRentalCash(rental, growthFactor, rentedMonths)
                        : Money.ZERO;

                RealPropertyCalculator.@Nullable Disposition calcDisp = null;
                Money netProceeds = Money.ZERO;
                if (saleDate != null) {
                    var sale =
                            property.findSale().orElse(Property.Sale.builder().build());
                    Money saleValue = saleDayValue(property, saleDate);
                    Money commission =
                            saleValue.times(sale.getCommissionRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                    Money totalOutlays = commission.plus(sale.getOtherSellingCosts());
                    Money payoff = mortgagePayoffsAtSale.getOrDefault(property.getId(), Money.ZERO);
                    netProceeds = saleValue.minus(totalOutlays).minus(payoff).atLeastZero();
                    @Nullable
                    Money buildingProceeds = bState != null
                            ? buildingShareOf(
                                    saleValue,
                                    bState.capitalCost,
                                    totalCost,
                                    sale.findBuildingShareOfValue().orElse(null))
                            : null;
                    calcDisp = RealPropertyRequests.disposition(
                            saleDate,
                            saleValue,
                            totalOutlays,
                            buildingProceeds,
                            DispositionKind.SALE,
                            sale.findFlippedPropertyEvent().orElse(null));
                }

                var req = RealPropertyRequests.forCorporatePropertyYear(
                        RealPropertyRequests.CorporatePropertyYear.builder()
                                .year(taxYearEndYear)
                                .property(property)
                                .acquisitionDate(acq)
                                .cost(totalCost)
                                .incomeUseShare(
                                        rental != null
                                                ? rental.findIncomeUseShare().orElse(Rate.ONE)
                                                : null)
                                .building(calcBuilding)
                                .depreciableClass(calcClass)
                                .rental(calcRental)
                                .disposition(calcDisp)
                                .taxationYearDays(taxationYearDays)
                                .policy(request.getRealPropertyPolicy())
                                .build());
                var response = realPropertyCalculator.calculate(req);
                tables = tables.plus(response.engine().tablesUsed());

                if (rental != null && rentedMonths > 0 && !cashNetAnnual.isZero()) {
                    var monthlyCashShares = equalShares(cashNetAnnual, rentedMonths);
                    for (int m = 0; m < rentedMonths; m++) {
                        LocalDate cashDate = rentedYearMonths.get(m).atDay(1);
                        if (saleDate != null && cashDate.isAfter(saleDate)) {
                            cashDate = saleDate;
                        }
                        if (!cashDate.isBefore(startDate) && !cashDate.isAfter(effectiveEnd)) {
                            corpRentalCashFlows.add(RealPropertyFlows.CorporateRentalCash.builder()
                                    .date(cashDate)
                                    .amount(monthlyCashShares.get(m))
                                    .corporationId(corpId)
                                    .propertyId(property.getId())
                                    .build());
                        }
                    }
                }

                Money corpNetRental = response.corporateRentalIncome();
                if (corpNetRental != null && !corpNetRental.isZero()) {
                    LocalDate incomeDate = saleDate != null ? saleDate : effectiveEnd;
                    corpRentalIncomeFlows.add(RealPropertyFlows.CorporateRentalIncome.builder()
                            .date(incomeDate)
                            .amount(corpNetRental)
                            .corporationId(corpId)
                            .propertyId(property.getId())
                            .build());
                }

                if (saleDate != null) {
                    if (netProceeds.isPositive()) {
                        corpProceedsFlows.add(RealPropertyFlows.CorporateProceeds.builder()
                                .date(saleDate)
                                .amount(netProceeds)
                                .corporationId(corpId)
                                .propertyId(property.getId())
                                .build());
                    }
                    if (!response.dispositions().isEmpty()) {
                        var disp = response.dispositions().getFirst();
                        if (disp.flippedProperty() && disp.businessIncome().isPositive()) {
                            corpBusinessIncomeFlows.add(RealPropertyFlows.CorporateBusinessIncome.builder()
                                    .date(saleDate)
                                    .amount(disp.businessIncome())
                                    .corporationId(corpId)
                                    .propertyId(property.getId())
                                    .build());
                        } else if (!disp.capitalGain().isZero()) {
                            corpGainFlows.add(RealPropertyFlows.CorporateGain.builder()
                                    .date(saleDate)
                                    .amount(disp.capitalGain())
                                    .corporationId(corpId)
                                    .propertyId(property.getId())
                                    .build());
                        }
                    }
                    corpSold.add(property.getId());
                    corpBuildings.remove(property.getId());
                } else if (bState != null && !response.classes().isEmpty()) {
                    var clsOut = response.classes().getFirst();
                    bState.ucc = clsOut.closingUndepreciatedCapitalCost();
                    if (clsOut.capitalCostAllowanceClaimed().isPositive()) {
                        bState.ccaAllowedAfter1984 = true;
                        recordBasis(property.getId(), effectiveEnd, totalCost);
                    }
                }
            }

            private void recordBasis(PropertyId propertyId, LocalDate date, Money adjustedCostBase) {
                var bState = corpBuildings.get(propertyId);
                corpPropertyBases
                        .computeIfAbsent(propertyId, _ -> new TreeMap<>())
                        .put(
                                date,
                                CorporatePlan.PropertyBasis.builder()
                                        .adjustedCostBase(adjustedCostBase)
                                        .buildingCapitalCost(bState != null ? bState.capitalCost : null)
                                        .buildingUcc(bState != null ? bState.ucc : null)
                                        .build());
            }
        }
    }

    private static List<Money> equalShares(Money total, int count) {
        if (count == 1) {
            return List.of(total);
        }
        return total.sharedAtTheCent(Collections.nCopies(count, BigDecimal.ONE));
    }

    private static Money mortgageInterestForPeriod(
            PropertyId propertyId,
            LocalDate periodStart,
            LocalDate periodEnd,
            Map<Year, Map<PropertyId, Money>> mortgageInterestByProperty) {
        Money total = Money.ZERO;
        for (int y = periodStart.getYear(); y <= periodEnd.getYear(); y++) {
            Year calYear = Year.of(y);
            Money yearInterest =
                    mortgageInterestByProperty.getOrDefault(calYear, Map.of()).getOrDefault(propertyId, Money.ZERO);
            if (yearInterest.isZero()) {
                continue;
            }
            LocalDate calStart = calYear.atDay(1);
            LocalDate calEnd = Years.lastDay(calYear);
            if (!periodStart.isAfter(calStart) && !periodEnd.isBefore(calEnd)) {
                total = total.plus(yearInterest);
            } else {
                LocalDate overlapStart = periodStart.isAfter(calStart) ? periodStart : calStart;
                LocalDate overlapEnd = periodEnd.isBefore(calEnd) ? periodEnd : calEnd;
                int overlapDays = (int) (ChronoUnit.DAYS.between(overlapStart, overlapEnd) + 1);
                if (overlapDays > 0) {
                    total = total.plus(yearInterest
                            .proRata(BigDecimal.valueOf(overlapDays), BigDecimal.valueOf(calYear.length()))
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                }
            }
        }
        return total;
    }

    private static List<YearMonth> rentedYearMonthsInPeriod(
            LocalDate periodStart,
            LocalDate periodEnd,
            @Nullable LocalDate rentedFrom,
            @Nullable LocalDate rentedUntil,
            @Nullable LocalDate soldDate) {
        LocalDate effectiveStart = periodStart;
        if (rentedFrom != null && rentedFrom.isAfter(effectiveStart)) {
            effectiveStart = rentedFrom;
        }
        LocalDate effectiveEnd = periodEnd;
        if (rentedUntil != null && rentedUntil.isBefore(effectiveEnd)) {
            effectiveEnd = rentedUntil;
        }
        if (soldDate != null && soldDate.isBefore(effectiveEnd)) {
            effectiveEnd = soldDate;
        }
        if (effectiveStart.isAfter(effectiveEnd)) {
            return List.of();
        }
        YearMonth first = YearMonth.from(effectiveStart);
        YearMonth last = YearMonth.from(effectiveEnd);
        var months = new ArrayList<YearMonth>();
        for (YearMonth ym = first; !ym.isAfter(last); ym = ym.plusMonths(1)) {
            if (!ym.atDay(1).isBefore(periodStart)) {
                months.add(ym);
            }
        }
        return months;
    }

    private static Factor rentalGrowthFactor(Property.Rental rental, LocalDate startDate, Year year, Market market) {
        return rentalGrowthFactor(rental, startDate, year.atDay(1), market);
    }

    private static Factor rentalGrowthFactor(
            Property.Rental rental, LocalDate startDate, LocalDate periodStart, Market market) {
        if (!periodStart.isAfter(startDate)) {
            return Factor.ONE;
        }
        var growth = rental.findGrowth().orElseGet(com.jagsits.financial.planning.common.Growth::inflation);
        return growth.between(startDate, periodStart, market);
    }

    private static Money scaleAmount(Money base, Factor growthFactor, int months) {
        if (base.isZero() || months <= 0) {
            return Money.ZERO;
        }
        return base.times(growthFactor).proRata(months, 12).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static Rental buildCalcRental(
            Property.Rental rental, Factor growthFactor, int months, Money mortgageInterest, int holderCount) {
        Rate coOwnerShare =
                holderCount == 1 ? Rate.ONE : Rate.of(BigDecimal.ONE.divide(BigDecimal.valueOf(holderCount), Money.MC));
        return Rental.builder()
                .grossRents(scaleAmount(rental.getGrossRents(), growthFactor, months))
                .otherIncome(scaleAmount(rental.getOtherIncome(), growthFactor, months))
                .advertising(scaleAmount(rental.getAdvertising(), growthFactor, months))
                .insurance(scaleAmount(rental.getInsurance(), growthFactor, months))
                .interestAndBankCharges(scaleAmount(rental.getInterestAndBankCharges(), growthFactor, months)
                        .plus(mortgageInterest))
                .officeExpenses(scaleAmount(rental.getOfficeExpenses(), growthFactor, months))
                .professionalFees(scaleAmount(rental.getProfessionalFees(), growthFactor, months))
                .managementAndAdministrationFees(
                        scaleAmount(rental.getManagementAndAdministrationFees(), growthFactor, months))
                .repairsAndMaintenance(scaleAmount(rental.getRepairsAndMaintenance(), growthFactor, months))
                .salaries(scaleAmount(rental.getSalaries(), growthFactor, months))
                .propertyTaxes(scaleAmount(rental.getPropertyTaxes(), growthFactor, months))
                .travel(scaleAmount(rental.getTravel(), growthFactor, months))
                .utilities(scaleAmount(rental.getUtilities(), growthFactor, months))
                .motorVehicleExpenses(scaleAmount(rental.getMotorVehicleExpenses(), growthFactor, months))
                .otherExpenses(scaleAmount(rental.getOtherExpenses(), growthFactor, months))
                .coOwnerShare(coOwnerShare)
                .build();
    }

    private static Money annualNetRentalCash(Property.Rental rental, Factor growthFactor, int months) {
        Money gross = scaleAmount(rental.getGrossRents().plus(rental.getOtherIncome()), growthFactor, months);
        Money cashExp = scaleAmount(
                rental.getAdvertising()
                        .plus(rental.getInsurance())
                        .plus(rental.getInterestAndBankCharges())
                        .plus(rental.getOfficeExpenses())
                        .plus(rental.getProfessionalFees())
                        .plus(rental.getManagementAndAdministrationFees())
                        .plus(rental.getRepairsAndMaintenance())
                        .plus(rental.getSalaries())
                        .plus(rental.getPropertyTaxes())
                        .plus(rental.getTravel())
                        .plus(rental.getUtilities())
                        .plus(rental.getMotorVehicleExpenses())
                        .plus(rental.getOtherExpenses()),
                growthFactor,
                months);
        return gross.minus(cashExp);
    }

    private static int rentedMonthsInYear(
            Year year, @Nullable LocalDate rentedFrom, @Nullable LocalDate rentedUntil, @Nullable LocalDate soldDate) {
        int y = year.getValue();
        int startMonth = 1;
        if (rentedFrom != null) {
            if (rentedFrom.getYear() > y) {
                return 0;
            }
            if (rentedFrom.getYear() == y) {
                startMonth = rentedFrom.getMonthValue();
            }
        }
        int endMonth = 12;
        if (rentedUntil != null) {
            if (rentedUntil.getYear() < y) {
                return 0;
            }
            if (rentedUntil.getYear() == y) {
                endMonth = Math.min(endMonth, rentedUntil.getMonthValue());
            }
        }
        if (soldDate != null && soldDate.getYear() == y) {
            endMonth = Math.min(endMonth, soldDate.getMonthValue());
        }
        return Math.max(0, endMonth - startMonth + 1);
    }

    private static int firstRentedMonth(Year year, @Nullable LocalDate rentedFrom) {
        return (rentedFrom != null && rentedFrom.getYear() == year.getValue()) ? rentedFrom.getMonthValue() : 1;
    }

    private static Money buildingShareOf(
            Money totalValue, Money buildingCost, Money totalCost, @Nullable Rate explicitShare) {
        if (explicitShare != null) {
            return totalValue.times(explicitShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        if (!totalCost.isPositive()) {
            return totalValue;
        }
        Money cappedBuilding = buildingCost.min(totalCost);
        return totalValue.proRata(cappedBuilding, totalCost).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static Set<Year> nonResidentYears(LocalDate effectiveAcquisition, Year endYear, Taxpayer person) {
        var residence = ResidenceInCanada.of(person);
        var nonRes = new HashSet<Year>();
        for (int y = effectiveAcquisition.getYear(); y <= endYear.getValue(); y++) {
            Year current = Year.of(y);
            if (!residence.residentAtAnyTimeIn(current)) {
                nonRes.add(current);
            }
        }
        return nonRes;
    }
}
