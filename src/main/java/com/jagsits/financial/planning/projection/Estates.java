package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.estate.ProbateCalculator;
import com.jagsits.financial.estate.ProbateCalculator.Probate;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.household.projector.EstateAssets;
import com.jagsits.financial.planning.household.projector.ProbateTax;
import com.jagsits.financial.planning.household.projector.RealEstateAtDeath;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.property.Property;
import com.jagsits.financial.planning.shareholder.SharesAtLastDeath;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

final class Estates {

    private Estates() {}

    /**
     * An estate's own T3 for its first taxation year, on the CPP death benefit it's paid and the will's gifts to
     * charities it gives.
     *
     * @param paidOn what it pays on of it to its heirs in the plan
     * @param charitableGiftsByWill the will's gifts to charities, which the estate pays (Taxpayer.charitableGiftsByWill)
     * @param withShares whether it's the shares at death calculator's T3, the wind-up's dividends on it with the
     *     benefit (PlanEstates): its tax is then the whole, the shares' estateTax only its dividends' part, so the tax
     *     is taken off once
     */
    @Builder
    record EstateReturn(
            Money cppDeathBenefit,
            Money paidOn,
            Money charitableGiftsByWill,
            @Nullable GraduatedRateEstateTax tax,
            boolean withShares) {

        static final EstateReturn NONE = EstateReturn.builder()
                .cppDeathBenefit(Money.ZERO)
                .paidOn(Money.ZERO)
                .charitableGiftsByWill(Money.ZERO)
                .build();

        EstateReturn {
            requireNonNull(cppDeathBenefit);
            requireNonNull(paidOn);
            requireNonNull(charitableGiftsByWill);
        }

        /** What the estate keeps of the benefit after its tax. */
        Money afterTax() {
            Money kept = cppDeathBenefit.minus(paidOn);
            return tax == null ? kept : kept.minus(tax.totalTax());
        }

        /** The tax on {@code shares} not on this return: their final return's, and the estate's where it's another. */
        Money sharesTaxBesides(SharesAtLastDeath.Shares shares) {
            return withShares ? shares.finalReturnTax() : shares.tax();
        }
    }

    /**
     * Each person's real estate at their death: by how it passes (a property's owners alive that year hold it, else,
     * after their deaths, whoever outlived them; held with a survivor it passes outside the estate, otherwise by its
     * passesBy), valued at the year end, and its gain (realEstateGainsAtDeath).
     */
    static Map<PersonId, RealEstateAtDeath> realEstateAtDeath(
            List<Taxpayer> taxpayers,
            List<Property> properties,
            LifeEvents events,
            Map<Year, Map<PropertyId, Money>> propertyValues,
            Map<Year, Map<PropertyId, Money>> encumbrances,
            Map<Year, Map<PersonId, Money>> gains) {
        var estates = new LinkedHashMap<PersonId, RealEstateAtDeath>();
        for (var person : taxpayers) {
            Year year = Year.from(events.getDeath(person.getId()));
            var heldAssets = new ArrayList<EstateAssets.Asset>();
            for (var property : properties) {
                var holders = holders(property, taxpayers, events, year);
                if (!holders.contains(person.getId())) {
                    continue;
                }
                boolean survivor = holders.stream().anyMatch(p -> events.isAlive(p, year.plusYears(1)));
                PassesBy by = holders.size() > 1 && survivor ? PassesBy.OUTSIDE_ESTATE : property.getPassesBy();
                Money value = propertyValues.getOrDefault(year, Map.of()).getOrDefault(property.getId(), Money.ZERO);
                Money encumbrance =
                        encumbrances.getOrDefault(year, Map.of()).getOrDefault(property.getId(), Money.ZERO);
                heldAssets.add(EstateAssets.OfRealEstate.builder()
                        .name(property.displayName())
                        .provinceOrState(property.getProvinceOrState())
                        .passesBy(by)
                        .value(value.dividedBy(holders.size()).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .encumbrances(
                                encumbrance.dividedBy(holders.size()).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .build());
            }
            var held = EstateAssets.builder().assets(heldAssets).build();
            if (!held.isEmpty()) {
                estates.put(
                        person.getId(),
                        RealEstateAtDeath.builder()
                                .assets(held)
                                .gain(gains.getOrDefault(year, Map.of()).getOrDefault(person.getId(), Money.ZERO))
                                .build());
            }
        }
        return estates;
    }

    /**
     * Each death's gains on real estate, by the deceased, as the property at death calculator works them out: their
     * share of each property they hold (as realEstateAtDeath shares it) at its year-end value and its cost (its value at
     * the start without one), passing to a spouse who outlives the year where the spouse is its only other holder or it
     * was the deceased's alone and the will's gift to them stands (s. 70(6), at its cost unless elected out under s.
     * 70(6.2)), else deemed sold (s. 70(5)). A home or cottage is a residence
     * (personal-use property: s. 46(1)'s $1,000, no loss, s. 40(2)(g)(iii)); the plan's principal residence designated
     * for every year owned while resident in Canada at any time in it (s. 40(2)(b)), any other for none; a rental or land capital property, its loss allowed.
     * Whoever takes a share holds it after at the calculator's recipient cost, so a later death taxes only what it
     * gained since.
     */
    static Map<Year, Map<PersonId, Money>> realEstateGainsAtDeath(
            List<Taxpayer> taxpayers,
            List<Property> properties,
            LifeEvents events,
            Map<Year, Map<PropertyId, Money>> propertyValues,
            Year startYear,
            PropertyAtDeathCalculator calculator) {
        var gains = new LinkedHashMap<Year, Map<PersonId, Money>>();
        var costs = new HashMap<PropertyId, Money>();
        properties.forEach(p -> costs.put(p.getId(), p.getAdjustedCostBase()));
        for (var person : taxpayers.stream()
                .sorted(comparing(p -> events.getDeath(p.getId())))
                .toList()) {
            LocalDate death = events.getDeath(person.getId());
            Year year = Year.from(death);
            var spouse =
                    events.findSpouseAtDeath(person.getId(), year).filter(p -> events.isAlive(p, year.plusYears(1)));
            var byWill = spouse.filter(
                    _ -> events.findSpouseByWill(person.getId(), year).isPresent());
            var held = new ArrayList<Property>();
            var asked = new ArrayList<PropertyAtDeathCalculator.Property>();
            for (var property : properties) {
                var holders = holders(property, taxpayers, events, year);
                if (!holders.contains(person.getId())) {
                    continue;
                }
                // Held alone, it passes to the spouse by the plan's will where the province's succession law leaves the
                // will's gift to them; held with the spouse (a property has two holders at most), the deceased's share
                // vests in them by survivorship (s. 70(6)); held with anyone else, it doesn't pass to the spouse.
                boolean toSpouse = holders.size() == 1
                        ? byWill.isPresent()
                        : spouse.filter(holders::contains).isPresent();
                Money value = propertyValues.getOrDefault(year, Map.of()).getOrDefault(property.getId(), Money.ZERO);
                held.add(property);
                asked.add(PropertyAtDeathRequests.realEstate(PropertyAtDeathRequests.RealEstate.builder()
                                .property(property)
                                .person(person)
                                .start(startYear)
                                .death(year)
                                .value(value)
                                .cost(getRequired(costs, property.getId()))
                                .holders(holders.size())
                                .toSpouse(toSpouse)
                                .designated(PropertyAtDeathRequests.defaultDesignatedYears(
                                        property, person, startYear, year))
                                .build())
                        .build());
            }
            if (asked.isEmpty()) {
                continue;
            }
            var spouseTaxpayer = spouse.map(id -> taxpayers.stream()
                            .filter(t -> t.getId().equals(id))
                            .findFirst()
                            .orElseThrow())
                    .orElse(null);
            var dispositions = calculator
                    .calculate(PropertyAtDeathRequests.forRealEstate(death, person, spouseTaxpayer, asked))
                    .properties();
            for (int i = 0; i < held.size(); i++) {
                var disposition = dispositions.get(i);
                var id = held.get(i).getId();
                costs.put(
                        id,
                        getRequired(costs, id)
                                .minus(disposition.adjustedCostBase())
                                .plus(disposition.recipientCost()));
                if (!disposition.capitalGain().isZero()) {
                    gains.computeIfAbsent(year, _ -> new LinkedHashMap<>())
                            .merge(person.getId(), disposition.capitalGain(), Money::plus);
                }
            }
        }
        return gains;
    }

    /** The day the estate winds the corporations up: the plan's corporationsWoundUpDaysAfterLastDeath after it. */
    static LocalDate corporationsWoundUp(ProjectionRequest plan, Timeline timeline) {
        return Years.lastDay(timeline.getLastYear()).plusDays(plan.getCorporationsWoundUpDaysAfterLastDeath());
    }

    /**
     * The probate calculator's tax on an estate, each thing it holds asked as the return lists it (an account by its
     * type, ProbateRequests.probateAccount; a property real estate where it's situated, with no encumbrance,
     * the plan having none; private-company shares, and what is owed to the estate, other assets under the primary will), at the deceased's
     * share of its value: an account overdrawn is a debt, not property, and a debt doesn't come off (the province's probate statute, ProvincialProbate.value), so it's
     * at nil.
     */
    static ProbateTax probate(ProbateCalculator calculator) {
        return new ProbateTax() {
            @Override
            public ProbateTax.Assessed on(
                    Province province, EstateAssets assets, Money owedToEstate, ProbateTax.Grant grant) {
                var probate = calculator.calculate(ProbateRequests.forEstate(province, assets, owedToEstate, grant));
                return ProbateTax.Assessed.builder()
                        .tax(probate.tax())
                        .paid(requireNonNull(probate.deposited()))
                        .returnDue(probate.provincial().findReturnDue().orElse(null))
                        .tables(probate.engine().tablesUsed())
                        .build();
            }

            @Override
            public TablesUsed tablesUsed(Year year) {
                return calculator.tablesUsed(year);
            }
        };
    }

    /**
     * Inputs to {@link #of}.
     *
     * @param shares the last death's private-company shares (SharesAtLastDeath), by the deceased
     * @param earlierShares an earlier death's taxed with no one to inherit them, by year
     * @param realEstateGains realEstateGainsAtDeath's
     * @param returns by the deceased, their estate's own T3, where it keeps the CPP death benefit
     * @param corporations the plan corporations' years, what each borrower owes them at the year end
     * @param reworked by the deceased whose estate left the household, what reworking their returns since leaves it
     *     to pay
     * @param afterRun by year and deceased, what the carry-backs decided after the run on the final returns as filed
     *     with the gains the death deems changed of the tax the run filed (HouseholdTax#estatesAfterRun): the last
     *     death's what CRA owes the estate, an earlier one's leaving the household its to pay, as a reassessment
     */
    @Builder(toBuilder = true)
    record Inputs(
            @SharedMutable("transient internal parameter object read once by Estates.of")
            List<Taxpayer> taxpayers,

            LifeEvents events,

            @SharedMutable("transient internal parameter object read once by Estates.of")
            List<AccountsYear> years,

            @SharedMutable("transient internal parameter object read once by Estates.of")
            Map<PersonId, SharesAtLastDeath.Shares> shares,

            @SharedMutable("transient internal parameter object read once by Estates.of")
            Map<Year, SharesAtLastDeath.Result> earlierShares,

            @SharedMutable("transient internal parameter object read once by Estates.of")
            Map<PersonId, Money> firstDeathSharesGains,

            @SharedMutable("transient internal parameter object read once by Estates.of")
            Map<Year, Map<PersonId, Money>> realEstateGains,

            ProbateCalculator probateCalculator,

            @SharedMutable("transient internal parameter object read once by Estates.of")
            Map<PersonId, EstateReturn> returns,

            @SharedMutable("transient internal parameter object read once by Estates.of")
            List<CorporationsYear> corporations,

            @SharedMutable("transient internal parameter object read once by Estates.of")
            Map<PersonId, Money> reworked,

            @SharedMutable("transient internal parameter object read once by Estates.of")
            Map<Year, Map<PersonId, Money>> afterRun,

            @SharedMutable("transient internal parameter object read once by Estates.of")
            Map<PersonId, Money> estateDebtPayoffs) {
        Inputs {
            requireNonNull(taxpayers);
            requireNonNull(events);
            requireNonNull(years);
            requireNonNull(shares);
            requireNonNull(earlierShares);
            requireNonNull(firstDeathSharesGains);
            requireNonNull(realEstateGains);
            requireNonNull(probateCalculator);
            requireNonNull(returns);
            requireNonNull(corporations);
            requireNonNull(reworked);
            requireNonNull(afterRun);
            requireNonNull(estateDebtPayoffs);
        }
    }

    static List<Estate> of(Inputs request) {
        var taxpayers = request.taxpayers();
        var events = request.events();
        var years = request.years();
        var shares = request.shares();
        var earlierShares = request.earlierShares();
        var firstDeathSharesGains = request.firstDeathSharesGains();
        var realEstateGains = request.realEstateGains();
        var probateCalculator = request.probateCalculator();
        var returns = request.returns();
        var corporations = request.corporations();
        var reworked = request.reworked();
        var afterRun = request.afterRun();
        var estateDebtPayoffs = request.estateDebtPayoffs();
        var estates = new ArrayList<Estate>();
        for (var accounts : years) {
            Year year = accounts.year();
            for (var person : taxpayers) {
                if (!events.diesIn(person.getId(), year)) {
                    continue;
                }
                var assets = accounts.estates().getOrDefault(person.getId(), EstateAssets.NONE);
                var held = (year.equals(years.getLast().year())
                                ? shares
                                : earlierShares
                                        .getOrDefault(year, SharesAtLastDeath.Result.NONE)
                                        .shares())
                        .getOrDefault(person.getId(), SharesAtLastDeath.Shares.NONE);
                boolean last = year.equals(years.getLast().year());
                boolean leaves = !last && events.estateLeavesHousehold(person.getId());
                boolean includeShares = last || leaves || !held.value().isZero();
                // What CRA owes on the final return is a debt to the deceased, property at the death (in the
                // value of the estate the province's probate statute taxes): at a first death the household pays its
                // probate with the refund (DeathsAtYearEnd.probateOnRefund); where the estate holds shares or leaves
                // the household, the shares under the primary will join it here too, the owed net of what they and
                // post-run carry-backs add to that return.
                Money owed = accounts.balances()
                        .getOrDefault(person.getId(), Money.ZERO)
                        .plus(includeShares ? held.finalReturnTax() : Money.ZERO)
                        .plus(includeShares ? afterRun(afterRun, year, person.getId()) : Money.ZERO)
                        .negate()
                        .atLeastZero();
                // So too what the province owes on its top-up to the GIS (ProvincialGisAdjustment.determine).
                Money supplementOwed = accounts.supplementsOwed().getOrDefault(person.getId(), Money.ZERO);
                // Its grant's dates, and the tax with what's owed (with nothing owed, at a first death, the tax
                // DeathsAtYearEnd.payProbate paid).
                var assessed = probateCalculator.calculate(ProbateRequests.forEstate(
                        person.provinceIn(year),
                        withShares(assets, includeShares, held),
                        owed.plus(supplementOwed),
                        ProbateTax.Grant.of(person, events.getDeath(person.getId()))));
                Money probate = assessed.tax();
                var estateReturn = returns.getOrDefault(person.getId(), EstateReturn.NONE);
                // What the deceased owes the plan's corporations at the death's year end (interest for the year paid
                // after it, s. 12(3)) the estate pays before its gifts, as it does the final return's balance.
                Money owedToCorporations = leaves ? owedToCorporations(corporations, year, person.getId()) : Money.ZERO;
                Money afterTaxEstate = leaves
                        ? afterTaxEstate(
                                        assets.byPassing(),
                                        owed.plus(supplementOwed),
                                        accounts.balances().getOrDefault(person.getId(), Money.ZERO),
                                        probate)
                                .plus(held.toHeirs().minus(estateReturn.sharesTaxBesides(held)))
                                .plus(estateReturn.afterTax())
                                .minus(estateReturn.charitableGiftsByWill())
                                .minus(owedToCorporations)
                                // Household debts not passing with a property to a surviving spouse or co-owner are
                                // repaid by the estate before its gifts.
                                .minus(estateDebtPayoffs.getOrDefault(person.getId(), Money.ZERO))
                                // A reassessment of their returns since, the legal representative's to pay (ITA s.
                                // 159(1), (2)), as the final return's balance was.
                                .minus(reworked.getOrDefault(person.getId(), Money.ZERO))
                                // What deciding its carry-backs after the run on the return with the shares' gain
                                // changed of its tax (HouseholdTax#estatesAfterRun).
                                .minus(afterRun(afterRun, year, person.getId()))
                        : null;
                estates.add(estate(EstateData.builder()
                        .personId(person.getId())
                        .year(year)
                        .values(assets.byPassing())
                        .refund(owed)
                        .provincialGisSupplementOwed(supplementOwed)
                        .probate(assessed)
                        .shares(held)
                        .firstDeathSharesGain(firstDeathSharesGains.getOrDefault(person.getId(), Money.ZERO))
                        .realEstateGain(
                                realEstateGains.getOrDefault(year, Map.of()).getOrDefault(person.getId(), Money.ZERO))
                        .estateReturn(estateReturn)
                        .owedToCorporations(owedToCorporations.isPositive() ? owedToCorporations : null)
                        .afterTaxEstate(afterTaxEstate)
                        .build()));
            }
        }
        return estates;
    }

    private static Money afterRun(Map<Year, Map<PersonId, Money>> afterRun, Year year, PersonId deceased) {
        return afterRun.getOrDefault(year, Map.of()).getOrDefault(deceased, Money.ZERO);
    }

    /** What the deceased owes the plan's corporations at the year's end (as they stood then), on their debt accounts. */
    private static Money owedToCorporations(List<CorporationsYear> corporations, Year year, PersonId deceased) {
        return corporations.stream()
                .filter(c -> c.year().equals(year))
                .flatMap(c -> c.atYearEnd().corporations().values().stream())
                .map(CorporateYear::dueFromEachShareholder)
                .map(each -> each.getOrDefault(deceased, Money.ZERO))
                .collect(Money.summing());
    }

    /**
     * An estate leaving the household: what the will gives (no one in the household takes it) with what CRA and the
     * province owe the deceased, less the final return's balance owing, which the estate pays (ITA s. 159), and its
     * probate.
     */
    private static Money afterTaxEstate(Map<PassesBy, Money> values, Money owed, Money balance, Money probate) {
        return values.getOrDefault(PassesBy.PRIMARY_WILL, Money.ZERO)
                .atLeastZero()
                .plus(values.getOrDefault(PassesBy.SECONDARY_WILL, Money.ZERO).atLeastZero())
                .plus(owed)
                .minus(balance.atLeastZero())
                .minus(probate);
    }

    /**
     * Who holds it in the year: its owners alive, else the household's taxpayers alive but one whom an owner's will
     * would have given it to, its gift revoked by the province's succession law (it went to an heir outside the plan).
     * None: it has left the household.
     */
    private static List<PersonId> holders(Property property, List<Taxpayer> taxpayers, LifeEvents events, Year year) {
        var purchased = events.findPurchase(property.getId());
        if (purchased.isPresent() && Year.from(purchased.get()).isAfter(year)) {
            return List.of();
        }
        var sold = events.findSale(property.getId());
        if (sold.isPresent() && !Year.from(sold.get()).isAfter(year)) {
            return List.of();
        }
        var owners = new ArrayList<PersonId>();
        owners.add(property.getOwnerId());
        if (property.getCoOwnerId() != null) {
            owners.add(property.getCoOwnerId());
        }
        var alive = owners.stream().filter(p -> events.isAlive(p, year)).toList();
        return !alive.isEmpty()
                ? alive
                : taxpayers.stream()
                        .map(Taxpayer::getId)
                        .filter(p ->
                                events.isAlive(p, year) && owners.stream().noneMatch(o -> events.revokesGiftsTo(o, p)))
                        .toList();
    }

    /** The properties' values each year the household holds them: none once one has left it. */
    static Map<Year, Map<PropertyId, Money>> heldValues(
            List<Taxpayer> taxpayers,
            List<Property> properties,
            LifeEvents events,
            Map<Year, Map<PropertyId, Money>> values) {
        if (properties.isEmpty()) {
            return Map.of();
        }
        var householdIds = new HashSet<PropertyId>(properties.size());
        for (var property : properties) {
            householdIds.add(property.getId());
        }
        boolean onlyHousehold = true;
        for (var byProperty : values.values()) {
            if (byProperty.size() > householdIds.size() || !householdIds.containsAll(byProperty.keySet())) {
                onlyHousehold = false;
                break;
            }
        }
        if (onlyHousehold
                && events.unions().stream()
                        .allMatch(u -> u.giftsToPartnerRevoked().isEmpty())
                && properties.stream()
                        .noneMatch(p -> events.findSale(p.getId()).isPresent()
                                || events.findPurchase(p.getId()).isPresent())) {
            return values;
        }
        var held = new LinkedHashMap<Year, Map<PropertyId, Money>>();
        values.forEach((year, byProperty) -> {
            var kept = new LinkedHashMap<PropertyId, Money>();
            for (var property : properties) {
                var value = byProperty.get(property.getId());
                if (value != null && !holders(property, taxpayers, events, year).isEmpty()) {
                    kept.put(property.getId(), value);
                }
            }
            held.put(year, kept);
        });
        return held;
    }

    @Builder(toBuilder = true)
    private record EstateData(
            PersonId personId,
            Year year,

            @SharedMutable("transient internal parameter object read once by Estates.estate")
            Map<PassesBy, Money> values,

            Money refund,
            Money provincialGisSupplementOwed,
            Probate probate,
            SharesAtLastDeath.Shares shares,
            Money firstDeathSharesGain,
            Money realEstateGain,
            EstateReturn estateReturn,
            @Nullable Money owedToCorporations,
            @Nullable Money afterTaxEstate) {
        private EstateData {
            requireNonNull(personId);
            requireNonNull(year);
            requireNonNull(values);
            requireNonNull(refund);
            requireNonNull(provincialGisSupplementOwed);
            requireNonNull(probate);
            requireNonNull(shares);
            requireNonNull(firstDeathSharesGain);
            requireNonNull(realEstateGain);
            requireNonNull(estateReturn);
        }
    }

    private static Estate estate(EstateData data) {
        var values = data.values();
        var shares = data.shares();
        var estateReturn = data.estateReturn();
        Money sharesValue = shares.toHeirs();
        Money sharesPrimary = shares.primaryWillToHeirs();
        return Estate.builder()
                .personId(data.personId())
                .date(Years.lastDay(data.year()))
                .primaryWill(values.getOrDefault(PassesBy.PRIMARY_WILL, Money.ZERO)
                        .atLeastZero()
                        .plus(sharesPrimary))
                .secondaryWill(values.getOrDefault(PassesBy.SECONDARY_WILL, Money.ZERO)
                        .atLeastZero()
                        .plus(sharesValue.minus(sharesPrimary)))
                .outsideEstate(
                        values.getOrDefault(PassesBy.OUTSIDE_ESTATE, Money.ZERO).atLeastZero())
                .refund(data.refund())
                .provincialGisSupplementOwed(data.provincialGisSupplementOwed())
                .probate(data.probate())
                .shares(sharesValue)
                .sharesGain(shares.gain().plus(data.firstDeathSharesGain()))
                .taxOnShares(shares.tax())
                .sharesFinalReturnTax(shares.finalReturnTax())
                .sharesEstateTax(shares.estateTax())
                .realEstateGain(data.realEstateGain())
                .sharesWay(shares.findWay().orElse(null))
                .cppDeathBenefit(
                        estateReturn.tax() == null
                                        || !estateReturn.cppDeathBenefit().isPositive()
                                ? null
                                : estateReturn.cppDeathBenefit())
                .charitableGiftsByWill(
                        estateReturn.charitableGiftsByWill().isPositive() ? estateReturn.charitableGiftsByWill() : null)
                .estateReturn(estateReturn.tax())
                .estateReturnWithShares(estateReturn.withShares())
                .owedToCorporations(data.owedToCorporations())
                .afterTaxEstate(data.afterTaxEstate())
                .build();
    }

    private static EstateAssets withShares(EstateAssets assets, boolean includeShares, SharesAtLastDeath.Shares held) {
        if (!includeShares || held.value().isZero()) {
            return assets;
        }
        return assets.plus(EstateAssets.builder()
                .assets(List.of(
                        EstateAssets.OfShares.builder()
                                .passesBy(PassesBy.PRIMARY_WILL)
                                .value(held.primaryWill())
                                .build(),
                        EstateAssets.OfShares.builder()
                                .passesBy(PassesBy.SECONDARY_WILL)
                                .value(held.value().minus(held.primaryWill()))
                                .build()))
                .build());
    }
}
