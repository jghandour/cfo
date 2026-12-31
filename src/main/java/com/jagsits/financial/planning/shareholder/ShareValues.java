package com.jagsits.financial.planning.shareholder;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.*;
import com.jagsits.financial.corporate.tax.CdaDay;
import com.jagsits.financial.corporate.tax.CorporateInvestmentIncome;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.IssuedShares;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.projector.ClosingFreezeClasses;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporateTaxRequests;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.investment.SuspendedLoss;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What the corporations' shares are worth at a year end: each one wound up the day after (the corporate tax
 * calculator's wind-up from its year-end net assets, investments, notional accounts and suspended losses, with its
 * subsidiaries in the same request: its share of what each pays out, by its shares; a subsidiary's payout doesn't
 * depend on its parent, so it's worked out first), its payout shared among its shares. A subsidiary winding up into it
 * under s. 88(1), every share its, distributes its property to it where that pays its holders more
 * (docs/model/shares-at-death.md, Conventions).
 */
final class ShareValues {

    private final CorporateTaxCalculator corporateTax;
    private final List<Corporation> corporations;
    private final CorporationsYear year;
    private final Year windUpYear;
    private final Map<CorporationId, FrozenShares> frozen;
    private final LawChanges lawChanges;

    private final WindUpLosses windUpLosses;
    /**
     * The wind-up's own year as the corporations ran to it past the plan's end (WindUpLosses.runTo), its taxation year
     * ending on the wind-up day: the wind-up takes its income and what it holds then. None: wound up from the year
     * end's figures, the day after.
     */
    private final @Nullable CorporationsYear ranTo;

    /**
     * Wound up as they stood immediately before the year's deaths, at the end of its last day (s. 70(5)(a)): each one's
     * year of the deaths, as asked, a corporation closing that day as it stood before its closing
     * (CorporationsYear.BeforeClosing), its holders' without what it paid them up. False: as the year end left them.
     */
    private final boolean atTheDeaths;

    /**
     * Each corporation's life insurance policies still in force at the wind-up (their insured alive then), at their
     * figures that day: its wind-up disposes of them (s. 148(7), 84(2)(a); s. 88(1)(a)(iii) to a parent). None for the
     * value immediately before a death, which takes the policies as they stood then (SharesAtLastDeath).
     */
    private final Map<CorporationId, List<WindUpYear.LifeInsurancePolicy>> policiesAtTheWindUp;

    ShareValues(
            CorporateTaxCalculator corporateTax,
            List<Corporation> corporations,
            CorporationsYear year,
            Year windUpYear,
            Map<CorporationId, FrozenShares> frozen,
            LawChanges lawChanges,
            WindUpLosses windUpLosses,
            @Nullable CorporationsYear ranTo) {
        this(corporateTax, corporations, year, windUpYear, frozen, lawChanges, windUpLosses, ranTo, Map.of());
    }

    /** With each corporation's policies still in force at the wind-up ({@link #policiesAtTheWindUp}). */
    ShareValues(
            CorporateTaxCalculator corporateTax,
            List<Corporation> corporations,
            CorporationsYear year,
            Year windUpYear,
            Map<CorporationId, FrozenShares> frozen,
            LawChanges lawChanges,
            WindUpLosses windUpLosses,
            @Nullable CorporationsYear ranTo,
            Map<CorporationId, List<WindUpYear.LifeInsurancePolicy>> policiesAtTheWindUp) {
        this(
                corporateTax,
                corporations,
                year,
                windUpYear,
                frozen,
                lawChanges,
                windUpLosses,
                ranTo,
                false,
                policiesAtTheWindUp);
    }

    private ShareValues(
            CorporateTaxCalculator corporateTax,
            List<Corporation> corporations,
            CorporationsYear year,
            Year windUpYear,
            Map<CorporationId, FrozenShares> frozen,
            LawChanges lawChanges,
            WindUpLosses windUpLosses,
            @Nullable CorporationsYear ranTo,
            boolean atTheDeaths,
            Map<CorporationId, List<WindUpYear.LifeInsurancePolicy>> policiesAtTheWindUp) {
        this.corporateTax = corporateTax;
        this.corporations = corporations;
        this.year = year;
        this.windUpYear = windUpYear;
        this.frozen = frozen;
        this.lawChanges = lawChanges;
        this.windUpLosses = windUpLosses;
        this.ranTo = ranTo;
        this.atTheDeaths = atTheDeaths;
        this.policiesAtTheWindUp = Map.copyOf(policiesAtTheWindUp);
    }

    /**
     * The corporations as they stood immediately before the year's deaths, on its last day, wound up in it: the value
     * where one of them closes that day (CorporationsYear.BeforeClosing; docs/model/shares-at-death.md, Conventions).
     */
    static ShareValues atTheDeaths(
            CorporateTaxCalculator corporateTax,
            List<Corporation> corporations,
            CorporationsYear year,
            Map<CorporationId, FrozenShares> frozen,
            LawChanges lawChanges,
            WindUpLosses windUpLosses) {
        return new ShareValues(
                corporateTax, corporations, year, year.year(), frozen, lawChanges, windUpLosses, null, true, Map.of());
    }

    private List<WindUpYear.LifeInsurancePolicy> policiesAtTheWindUp(Corporation corporation) {
        return policiesAtTheWindUp.getOrDefault(corporation.getId(), List.of());
    }

    /** The wind-ups' associates the request doesn't hold, worked out once, when a wind-up first asks (associates()). */
    private @Nullable WindUpAssociates associates;
    /** Each corporation's year before any route or carry-back: what {@link WindUpGroups} works the wind-ups from. */
    private final Map<CorporationId, CorporateTaxYear> routeFreeYears = new HashMap<>();

    private @Nullable WindUpGroups groups;

    /** The up to three filed years before {@code windUpYear}, worked out once when a wind-up first asks. */
    private @Nullable List<CorporateTaxRequest> precedingYears;

    TablesUsed tables() {
        return groups == null ? TablesUsed.NONE : groups.tables();
    }

    Year windUpYear() {
        return windUpYear;
    }

    /** The s. 88(1) subsidiaries that could distribute their property to their parent, in the plan's order. */
    List<CorporationId> distributable() {
        return groups().distributable().stream()
                .filter(id -> !holdsUnsoldRealProperty(id))
                .toList();
    }

    WindUpPaidOut windUp(Corporation corporation) {
        return groups().windUp(corporation.getId());
    }

    /**
     * The corporation's group route-free, each subsidiary before its parent: its years before any route is written
     * (no {@code payoutShare}, no property distributed) and before any carry-back, as the shares at death calculator
     * takes them with the routes and the preceding years it is given.
     */
    Map<CorporationId, CorporateTaxYear> routeFreeGroup(Corporation corporation) {
        var group = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        addRouteFree(corporation, group);
        return group;
    }

    /**
     * The wind-ups' associates outside the shares at death request of these years, as it takes them: the members of
     * their groups it doesn't hold, with the figures the wind-ups here add for them.
     */
    List<SharesAtDeathCalculator.OutsideAssociate> outsideAssociates(Collection<CorporateTaxYear> request) {
        return associates().outside(request);
    }

    /**
     * The years the wind-ups' losses carry back to, as the calculator files them: the filed calendar years before the
     * wind-up's, each corporation's year in them kept where it is one of its three taxation years before the wind-up's
     * (s. 111(1)(a): "the 3 taxation years immediately preceding"), as the calculator counts them from its wind-up row
     * ({@link CorporateTaxYear#isPrecededBy}); a corporation whose year ends after a year end in the
     * wind-up's calendar year has one of those years three calendar years back no longer among them. An entry left
     * with no corporation is dropped.
     */
    List<CorporateTaxRequest> precedingYears() {
        if (precedingYears == null) {
            var rows = new HashMap<CorporationId, CorporateTaxYear>();
            corporations.forEach(c -> rows.put(c.getId(), routeFree(c)));
            var kept = new ArrayList<CorporateTaxRequest>();
            for (var entry : windUpLosses.precedingYears(windUpYear)) {
                var within = entry.getCorporations().stream()
                        .filter(c -> {
                            var row = rows.get(c.getId());
                            return row == null || row.isPrecededBy(windUpYear, c, entry.getYear());
                        })
                        .toList();
                if (!within.isEmpty()) {
                    kept.add(within.size() == entry.getCorporations().size() ? entry : entry.withCorporations(within));
                }
            }
            precedingYears = List.copyOf(kept);
        }
        return precedingYears;
    }

    private void addRouteFree(Corporation corporation, Map<CorporationId, CorporateTaxYear> group) {
        if (group.containsKey(corporation.getId())) {
            return;
        }
        subsidiaries(corporation).forEach(subsidiary -> addRouteFree(subsidiary, group));
        group.put(corporation.getId(), routeFree(corporation));
    }

    private WindUpGroups groups() {
        if (groups == null) {
            var byId = new HashMap<CorporationId, Corporation>();
            corporations.forEach(c -> byId.put(c.getId(), c));
            // Real property cannot be distributed in kind under ITA s. 88(1)(a)(iii) (docs/model/README.md, Scope):
            // disallow the in-kind route for any subsidiary holding unsold real property so WindUpGroups evaluates a
            // taxable disposition instead of taxing recapture inside the subsidiary on an in-kind route.
            Map<CorporationId, Boolean> routes = null;
            for (var c : corporations) {
                if (holdsUnsoldRealProperty(c.getId())) {
                    if (routes == null) {
                        routes = new HashMap<>();
                    }
                    routes.put(c.getId(), Boolean.FALSE);
                }
            }
            groups = new WindUpGroups(
                    corporateTax,
                    windUpYear,
                    lawChanges,
                    corporations.stream().map(Corporation::getId).toList(),
                    id -> routeFree(getRequired(byId, id)),
                    this::precedingYears,
                    associates()::given,
                    routes == null ? Map.of() : routes,
                    false);
        }
        return groups;
    }

    private boolean holdsUnsoldRealProperty(CorporationId id) {
        if (ranTo != null) {
            return getRequired(ranTo.closing(), id).realProperty().isPositive();
        }
        var valued = year.valued().get(id);
        if (valued != null) {
            return valued.row().realProperty().isPositive();
        }
        if (atTheDeaths && year.beforeClosing().containsKey(id)) {
            return false;
        }
        return getRequired(year.closing(), id).realProperty().isPositive();
    }

    private CorporateTaxYear routeFree(Corporation corporation) {
        var known = routeFreeYears.get(corporation.getId());
        if (known != null) {
            return known;
        }
        var subsidiaries = new ArrayList<Subsidiary>();
        for (var subsidiary : subsidiaries(corporation)) {
            subsidiaries.add(subsidiary(subsidiary, corporation, routeFree(subsidiary)));
        }
        var built = routeFree(corporation, subsidiaries);
        routeFreeYears.put(corporation.getId(), built);
        return built;
    }

    private CorporateTaxYear routeFree(Corporation corporation, List<Subsidiary> subsidiaries) {
        if (ranTo != null) {
            return ranToWindUp(ranTo, corporation, subsidiaries);
        }
        var valued = year.valued().get(corporation.getId());
        if (valued != null) {
            if (atTheDeaths) {
                return stoodAtTheDeathsValued(valued, corporation, subsidiaries);
            }
            return openYearWoundUp(valued, corporation, subsidiaries);
        }
        if (atTheDeaths) {
            return stoodAtTheDeaths(corporation, subsidiaries);
        }
        var closing = getRequired(year.closing(), corporation.getId());
        var shares = shares(corporation);
        // Wound up and dissolved the day after its year end, its last taxation year that day alone: a corporation's
        // taxation year is its fiscal period (s. 249(1)(a)), its final return's ending on its dissolution (T4012,
        // line 078).
        LocalDate dayAfter = windUpYear.atDay(1);
        return CorporateTaxYear.builder()
                .id(corporation.getId())
                .name(corporation.getName())
                .province(corporation.getProvince())
                .taxYearStart(dayAfter)
                .taxYearEnd(dayAfter)
                // The wind-up's year's (s. 256(1): "in a taxation year"), the holdings after the year's deaths;
                // no agreement filed for it (s. 125(3)).
                .notAtArmsLengthPersons(year.nextYearNotAtArmsLengthPersons(corporation.getId()))
                .associatedGroup(windUpYearGroup(year, corporation.getId()))
                .opening(closing.nextOpening())
                .investmentIncome(CorporateInvestmentIncome.builder()
                        .rentalIncome(closing.realPropertyRecapture())
                        .capitalGains(SuspendedLoss.total(realized(corporation)).negate())
                        .schedule6(lossesRealized(realized(corporation)))
                        .build())
                // What it holds at the cent, as a request read from JSON has it.
                .windUp(WindUpYear.builder()
                        .cash(closing.netAssets().minus(closing.portfolio()).minus(closing.bankDebts()))
                        .investments(closing.portfolio().plus(closing.realProperty()))
                        .investmentsCostBase(closing.adjustedCostBase().plus(closing.realPropertyCostBase()))
                        .subsidiaries(subsidiaries)
                        .lifeInsurancePolicies(policiesAtTheWindUp(corporation))
                        .shareClasses(shares.classes())
                        .shareholders(shares.holders())
                        .otherShareholders(shares.others())
                        .build())
                .build()
                // Its statements had the suspended losses it realizes when it sold the property (s. 40(3.4)(b)).
                .withDisposalsOnTheStatements(Money.ZERO);
    }

    /**
     * The corporations of the wind-ups' groups the request doesn't hold: the day after, those of the year just closed in
     * the groups its returns name for the wind-ups' year, their figures for it; run to the wind-up day, the run's, their
     * figures for the year before it.
     */
    private WindUpAssociates associates() {
        if (associates == null) {
            associates = windUpAssociates();
        }
        return associates;
    }

    private WindUpAssociates windUpAssociates() {
        if (atTheDeaths) {
            var shares = new LinkedHashMap<CorporationId, Rate>();
            year.closing().forEach((id, row) -> shares.put(id, filedShare(row)));
            var rows = new LinkedHashMap<CorporationId, CorporateTaxYear>();
            var filed = year.taxRequest();
            if (filed != null) {
                filed.getCorporations().forEach(c -> rows.put(c.getId(), c));
            }
            year.valued().forEach((id, v) -> {
                if (!rows.containsKey(id)) {
                    rows.put(id, v.asked());
                    shares.put(id, filedShare(v.row()));
                }
            });
            return WindUpAssociates.ranTo(CorporateTaxRequests.of(year.year(), rows.values()), shares);
        }
        if (ranTo == null) {
            var nextOpenings = new LinkedHashMap<CorporationId, Opening>();
            year.filedClosing().forEach((id, row) -> nextOpenings.put(id, row.nextOpening()));
            var members = new LinkedHashMap<CorporationId, CorporateTaxYear>();
            var filed = year.taxRequest();
            if (filed != null) {
                filed.getCorporations()
                        .forEach(c -> members.put(
                                c.getId(),
                                c.toBuilder()
                                        .associatedGroup(windUpYearGroup(year, c.getId()))
                                        .build()));
            }
            year.valued().forEach((id, v) -> {
                if (!members.containsKey(id)) {
                    var asked = v.asked();
                    members.put(
                            id,
                            asked.toBuilder()
                                    .associatedGroup(windUpYearGroup(year, id))
                                    .build());
                    var openOpening = asked.hasPrecedingYear()
                            ? asked.getOpening().withPrecedingCalendarYear(null)
                            : Opening.builder().build();
                    nextOpenings.put(id, openOpening);
                }
            });
            return WindUpAssociates.dayAfter(List.copyOf(members.values()), nextOpenings);
        }
        var shares = new LinkedHashMap<CorporationId, Rate>();
        ranTo.closing().forEach((id, row) -> shares.put(id, filedShare(row)));
        return WindUpAssociates.ranTo(requireNonNull(ranTo.taxRequest()), shares);
    }

    /** Its percentage of its associated group's business limit as the run's year filed it (Schedule 23, column 5). */
    private static Rate filedShare(CorporateYear row) {
        var columns = row.tax().smallBusinessDeduction().businessLimit().schedule23();
        return columns == null ? Rate.ZERO : columns.percentage();
    }

    /**
     * Its associated group in the year after {@code closed}, the day-after wind-up's (s. 256(1)): the group its return
     * for {@code closed} (or its December 31 valuation where open then) names for its next year
     * (Associations.nextYearGroupOf, the holdings after the year's deaths); none: alone.
     */
    private static @Nullable String windUpYearGroup(CorporationsYear closed, CorporationId corporation) {
        var valued = closed.valued().get(corporation);
        if (valued != null) {
            return valued.asked()
                    .findNextYear()
                    .map(NextYear::getAssociatedGroup)
                    .orElse(null);
        }
        var request = closed.taxRequest();
        return request == null
                ? null
                : request.getCorporations().stream()
                        .filter(c -> c.getId().equals(corporation))
                        .findFirst()
                        .flatMap(CorporateTaxYear::findNextYear)
                        .map(NextYear::getAssociatedGroup)
                        .orElse(null);
    }

    /**
     * Wound up the day after a December 31 inside its taxation year (a year ending on another day), its control not
     * acquired by the death (s. 249(4) ends no year; the plans where it would are refused, docs/model/README.md,
     * Scope): its last taxation year is the open one, from its first day (the day after its last year end) to the
     * wind-up's day, a taxation year being a fiscal period (s. 249(1)(a)) and its final return's ending on its
     * dissolution (T4012, line 078). The year as valued on December 31 ({@link CorporationsYear.Valued}): its request's
     * row, the open year's income and dividends through that day from the opening its last return left, ending on the
     * wind-up's day, with the wind-up of what it holds then, its cash before the year's own tax and the instalments it
     * paid (as {@link #ranToWindUp}; what it still owes of its last year's tax that day stays a debt paid out of that
     * cash, and losses still suspended on December 31 are realized on the wind-up, s. 40(3.4)(b)(v)(B)).
     */
    private CorporateTaxYear openYearWoundUp(
            CorporationsYear.Valued valued, Corporation corporation, List<Subsidiary> subsidiaries) {
        var row = valued.row();
        var asked = valued.asked();
        var income = asked.getInvestmentIncome();
        var shares = shares(corporation);
        var suspended = realized(corporation);
        return asked.toBuilder()
                .taxYearEnd(windUpYear.atDay(1))
                // Asked as a year ending December 31, the second in that calendar year; ending on the wind-up's day it
                // is the first to end in its own, the last return's figures the preceding calendar year's (s.
                // 125(5.1)) and no earlier year's limit to be the lesser of (s. 125(5)(a)).
                .opening(asked.hasPrecedingYear() ? asked.getOpening().withPrecedingCalendarYear(null) : null)
                .firstYearBusinessLimit(null)
                // The wind-up's year's group (after the deaths) and no agreement filed for it (s. 125(3));
                // WindUpGroups adds outsideAssociates for the wind-up year's group.
                .associatedGroup(windUpYearGroup(year, corporation.getId()))
                .outsideAssociates(null)
                .businessLimitShare(null)
                // The wind-up's year's (s. 256(1): "in a taxation year"), the holdings after the year's deaths.
                .notAtArmsLengthPersons(year.nextYearNotAtArmsLengthPersons(corporation.getId()))
                .investmentIncome(
                        suspended.isEmpty() && row.realPropertyRecapture().isZero()
                                ? income
                                : income.toBuilder()
                                        .rentalIncome(income.getRentalIncome().plus(row.realPropertyRecapture()))
                                        .capitalGains(
                                                suspended.isEmpty()
                                                        ? income.getCapitalGains()
                                                        : income.getCapitalGains()
                                                                .minus(SuspendedLoss.total(suspended)))
                                        .schedule6(
                                                suspended.isEmpty()
                                                        ? income.findSchedule6().orElse(null)
                                                        : income.findSchedule6()
                                                                .map(parts -> parts.plus(lossesRealized(suspended)))
                                                                .orElse(null))
                                        .build())
                // What it holds at the cent, as a request read from JSON has it.
                .windUp(WindUpYear.builder()
                        // Before the open year's own tax; last year's still unpaid that day stays owed out of it.
                        .cash(row.netAssets()
                                .minus(row.portfolio())
                                .minus(row.bankDebts())
                                .plus(row.taxOwing())
                                .plus(row.taxInstalmentsOwing())
                                .minus(valued.lastYearsTaxOwing()))
                        .taxPaid(row.taxInstalments())
                        .investments(row.portfolio().plus(row.realProperty()))
                        .investmentsCostBase(row.adjustedCostBase().plus(row.realPropertyCostBase()))
                        .subsidiaries(subsidiaries)
                        .lifeInsurancePolicies(policiesAtTheWindUp(corporation))
                        .shareClasses(shares.classes())
                        .shareholders(shares.holders())
                        .otherShareholders(shares.others())
                        .build())
                .build()
                // Its statements as asked: they had the suspended losses it realizes when it sold the property.
                .withDisposalsOnTheStatements(asked.disposalsOnTheStatements());
    }

    /**
     * Its open taxation year as it stood immediately before the year's deaths on December 31 (s. 70(5)(a)), where
     * another corporation closed that day: as {@link #stoodAtTheDeaths}, from its December 31 valuation rather than a
     * closed row, keeping last year's unpaid tax owed out of cash as {@link #openYearWoundUp} does.
     */
    private CorporateTaxYear stoodAtTheDeathsValued(
            CorporationsYear.Valued valued, Corporation corporation, List<Subsidiary> subsidiaries) {
        var row = valued.row();
        var asked = valued.asked();
        var shares = shares(corporation);
        var income = asked.getInvestmentIncome();
        var columns = row.tax().smallBusinessDeduction().businessLimit().schedule23();
        var paidUp = year.paidUpTo(corporation.getId());
        Money sharesGains = paidUp.stream()
                .filter(CorporateFlow.SharesDisposed.class::isInstance)
                .map(CorporateFlow::amount)
                .collect(Money.summing());
        Money sharesLessDividends = paidUp.stream()
                .filter(CorporateFlow.SharesDisposed.class::isInstance)
                .map(CorporateFlow.SharesDisposed.class::cast)
                .map(CorporateFlow.SharesDisposed::lessDividendsReceived)
                .collect(Money.summing());
        Money paidUpCash = paidUp.stream()
                .filter(f -> f instanceof CorporateFlow.Dividend || f instanceof CorporateFlow.CapitalReturned)
                .map(CorporateFlow::amount)
                .collect(Money.summing());
        Money cash = row.netAssets()
                .minus(row.portfolio())
                .minus(row.bankDebts())
                .plus(row.taxOwing())
                .plus(row.taxInstalmentsOwing())
                .minus(valued.lastYearsTaxOwing());
        var schedule6 = income.findSchedule6().orElse(null);
        return asked.toBuilder()
                .businessLimitShare(asked.getAssociatedGroup() == null || columns == null ? null : columns.percentage())
                .outsideAssociates(null)
                .investmentIncome(income.toBuilder()
                        .rentalIncome(income.getRentalIncome().plus(row.realPropertyRecapture()))
                        .capitalGains(income.getCapitalGains()
                                .minus(sharesGains)
                                .minus(SuspendedLoss.total(realized(corporation))))
                        .schedule6(
                                schedule6 == null
                                        ? null
                                        : withoutClosingsShares(
                                                        schedule6,
                                                        year.sharesGainsOf(corporation.getId())
                                                                .orElse(sharesGains),
                                                        sharesGains)
                                                .plus(lossesRealized(realized(corporation))))
                        .build())
                .capitalDividendAccountDays(withoutClosings(asked.getCapitalDividendAccountDays(), null, paidUp))
                .balanceSheet(paidUp.isEmpty() ? asked.findBalanceSheet().orElse(null) : null)
                .subsidiaryDistributions(asked.getSubsidiaryDistributions().stream()
                        .filter(d -> !year.beforeClosing().containsKey(d.getCorporationId()))
                        .toList())
                .windUp(WindUpYear.builder()
                        .cash(cash.minus(paidUpCash))
                        .taxPaid(row.taxInstalments())
                        .investments(row.portfolio().plus(row.realProperty()))
                        .investmentsCostBase(row.adjustedCostBase().plus(row.realPropertyCostBase()))
                        .subsidiaries(subsidiaries)
                        .shareClasses(shares.classes())
                        .shareholders(shares.holders())
                        .otherShareholders(shares.others())
                        .build())
                .build()
                .withDisposalsOnTheStatements(
                        asked.disposalsOnTheStatements().minus(sharesGains.minus(sharesLessDividends)));
    }

    /**
     * Its wind-up's year as run to the wind-up day: the year as filed, its income and opening, with the wind-up of what
     * it holds then, its cash before the year's own tax (the run's balance owing for it added back, s. 157(1)(b)) and
     * the instalments it paid (s. 157(1)), the losses still suspended realized; in a named associated group, its
     * percentage of the group's business limit as filed (s. 125(3)), the request holding only its wind-up's group.
     */
    private CorporateTaxYear ranToWindUp(CorporationsYear ran, Corporation corporation, List<Subsidiary> subsidiaries) {
        var row = getRequired(ran.closing(), corporation.getId());
        var shares = shares(corporation);
        var filed = requireNonNull(ran.taxRequest()).getCorporations().stream()
                .filter(c -> c.getId().equals(corporation.getId()))
                .findFirst()
                .orElseThrow();
        var income = filed.getInvestmentIncome();
        var columns = row.tax().smallBusinessDeduction().businessLimit().schedule23();
        return filed.toBuilder()
                .businessLimitShare(filed.getAssociatedGroup() == null || columns == null ? null : columns.percentage())
                .outsideAssociates(null)
                .investmentIncome(income.toBuilder()
                        .rentalIncome(income.getRentalIncome().plus(row.realPropertyRecapture()))
                        .capitalGains(income.getCapitalGains().minus(SuspendedLoss.total(realized(corporation))))
                        .schedule6(income.findSchedule6()
                                .map(parts -> parts.plus(lossesRealized(realized(corporation))))
                                .orElse(null))
                        .build())
                // What it holds at the cent, as a request read from JSON has it.
                .windUp(WindUpYear.builder()
                        .cash(row.netAssets()
                                .minus(row.portfolio())
                                .minus(row.bankDebts())
                                .plus(row.taxOwing())
                                .plus(row.taxInstalmentsOwing()))
                        .taxPaid(row.taxInstalments())
                        .investments(row.portfolio().plus(row.realProperty()))
                        .investmentsCostBase(row.adjustedCostBase().plus(row.realPropertyCostBase()))
                        .subsidiaries(subsidiaries)
                        .lifeInsurancePolicies(policiesAtTheWindUp(corporation))
                        .shareClasses(shares.classes())
                        .shareholders(shares.holders())
                        .otherShareholders(shares.others())
                        .build())
                .build()
                // Its statements as filed: they had the suspended losses it realizes when it sold the property.
                .withDisposalsOnTheStatements(filed.disposalsOnTheStatements());
    }

    /**
     * Its year of the deaths as it stood at the end of its last day, immediately before them (s. 70(5)(a)), wound up
     * then: the year as asked, its income and opening, with the wind-up of what it held, its cash before the year's own
     * tax and the instalments it paid (as {@link #ranToWindUp}). Closing that day, what it held and the year's gains
     * before its closing sold it, its capital dividend account without that sale and what it paid up (the closing's
     * CorporationsYear.BeforeClosing); holding one closing that day, without what that paid it up: the cash, the
     * capital dividends received and its gain on the shares disposed of (s. 88(1)(b), 84(2)), and the distribution
     * (Income Tax Regulations s. 5301(6)), which the value's wind-up makes instead.
     */
    private CorporateTaxYear stoodAtTheDeaths(Corporation corporation, List<Subsidiary> subsidiaries) {
        var row = getRequired(year.closing(), corporation.getId());
        var shares = shares(corporation);
        var askedRequest = requireNonNull(year.askedRequest());
        var closingInAsked = Set.copyOf(askedRequest.getCorporations().stream()
                .filter(c -> c.findWindUp().isPresent())
                .map(CorporateTaxYear::getId)
                .toList());
        var asked = askedRequest.getCorporations().stream()
                .filter(c -> c.getId().equals(corporation.getId()))
                .findFirst()
                .orElseThrow();
        var income = asked.getInvestmentIncome();
        var columns = row.tax().smallBusinessDeduction().businessLimit().schedule23();
        var before = year.beforeClosing().get(corporation.getId());
        var paidUp = year.paidUpTo(corporation.getId());
        // asked already excludes share gains/losses and s. 112(3)(b) statement reductions from payers winding up in
        // askedRequest (CorporateTaxRequests leaves them for WindingUp to add); before.capitalGains() still includes
        // all paid-up share disposals booked on the holder before its own closing sale.
        Money sharesGains = paidUp.stream()
                .filter(CorporateFlow.SharesDisposed.class::isInstance)
                .map(CorporateFlow.SharesDisposed.class::cast)
                .filter(s -> before != null || !closingInAsked.contains(s.corporationId()))
                .map(CorporateFlow.SharesDisposed::amount)
                .collect(Money.summing());
        Money sharesLessDividendsInAsked = paidUp.stream()
                .filter(CorporateFlow.SharesDisposed.class::isInstance)
                .map(CorporateFlow.SharesDisposed.class::cast)
                .filter(s -> !closingInAsked.contains(s.corporationId()))
                .map(CorporateFlow.SharesDisposed::lessDividendsReceived)
                .collect(Money.summing());
        Money capitalGains = before == null ? income.getCapitalGains() : before.capitalGains();
        var schedule6 = before == null ? income.findSchedule6().orElse(null) : before.schedule6();
        // Closing, its closing's wind-up's cash (before its last tax, with its instalments paid) less what the sale
        // brought in.
        var closing = before == null ? null : requireNonNull(asked.getWindUp());
        Money paidUpCash = paidUp.stream()
                .filter(f -> f instanceof CorporateFlow.Dividend || f instanceof CorporateFlow.CapitalReturned)
                .map(CorporateFlow::amount)
                .collect(Money.summing());
        Money cash = before == null || closing == null
                ? row.netAssets()
                        .minus(row.portfolio())
                        .minus(row.bankDebts())
                        .plus(row.taxOwing())
                        .plus(row.taxInstalmentsOwing())
                : closing.getCash().minus(before.investments());
        return asked.toBuilder()
                .businessLimitShare(asked.getAssociatedGroup() == null || columns == null ? null : columns.percentage())
                .investmentIncome(income.toBuilder()
                        .rentalIncome(
                                before == null
                                        ? income.getRentalIncome().plus(row.realPropertyRecapture())
                                        : income.getRentalIncome())
                        .capitalGains(capitalGains.minus(sharesGains).minus(SuspendedLoss.total(realized(corporation))))
                        .schedule6(
                                schedule6 == null
                                        ? null
                                        : withoutClosingsShares(
                                                        schedule6,
                                                        year.sharesGainsOf(corporation.getId())
                                                                .orElse(sharesGains),
                                                        sharesGains)
                                                .plus(lossesRealized(realized(corporation))))
                        .build())
                .capitalDividendAccountDays(withoutClosings(asked.getCapitalDividendAccountDays(), before, paidUp))
                // Its year-end balance sheet is after the closing, which it then didn't stand as: its taxable capital
                // the request's own (taxableCapital, else its opening's).
                .balanceSheet(
                        before == null && paidUp.isEmpty()
                                ? asked.findBalanceSheet().orElse(null)
                                : null)
                .subsidiaryDistributions(asked.getSubsidiaryDistributions().stream()
                        .filter(d -> !year.beforeClosing().containsKey(d.getCorporationId()))
                        .toList())
                // What it holds at the cent, as a request read from JSON has it.
                .windUp(WindUpYear.builder()
                        .cash(cash.minus(paidUpCash))
                        .taxPaid(closing == null ? row.taxInstalments() : closing.getTaxPaid())
                        .investments(before == null ? row.portfolio().plus(row.realProperty()) : before.investments())
                        .investmentsCostBase(
                                before == null
                                        ? row.adjustedCostBase().plus(row.realPropertyCostBase())
                                        : before.investmentsCostBase())
                        .subsidiaries(subsidiaries)
                        .shareClasses(shares.classes())
                        .shareholders(shares.holders())
                        .otherShareholders(shares.others())
                        .build())
                .build()
                // Its statements as asked, less what its gains leave out: its closing's own sale, and the shares
                // paid up, the statements' loss on them in full (before s. 112(3)(b)); the suspended losses it
                // realizes they had when it sold the property.
                .withDisposalsOnTheStatements(asked.disposalsOnTheStatements()
                        .plus(capitalGains.minus(sharesGains).minus(income.getCapitalGains()))
                        .plus(sharesLessDividendsInAsked));
    }

    /**
     * Its Schedule 6 parts without its gains on the shares of corporations closing on the year's last day ({@code
     * closings}): its gains on shares as booked are one row of Part 1 in dollars ({@code row}, those gains among them),
     * so that row is written again without them, not each taken off in dollars of its own.
     */
    static T2Schedule6Parts withoutClosingsShares(T2Schedule6Parts parts, Money row, Money closings) {
        if (closings.isZero()) {
            return parts;
        }
        return parts.withShares(parts.getShares()
                .minus(row.roundedToDollar())
                .plus(row.minus(closings).roundedToDollar()));
    }

    /**
     * Its capital dividend account's days without what closings on the year's last day added then: its own closing's
     * gain on its sale ({@code before}; the days leave out what a closing pays up), and what one paid it up (capital
     * dividends received, its gain on the shares disposed of); a day left with nothing, dropped.
     */
    private static List<CdaDay> withoutClosings(
            List<CdaDay> days, CorporationsYear.@Nullable BeforeClosing before, List<CorporateFlow> paidUp) {
        var byDay = new TreeMap<LocalDate, CdaDay>();
        days.forEach(d -> byDay.put(d.getDate(), d));
        if (before != null) {
            byDay.computeIfPresent(
                    before.day(),
                    (_, d) -> d.withCapitalGains(d.getCapitalGains().minus(before.gainOnSale())));
        }
        for (var flow : paidUp) {
            if (flow instanceof CorporateFlow.Dividend d && d.type() == DividendType.CAPITAL) {
                byDay.computeIfPresent(
                        d.date(),
                        (_, day) -> day.withCapitalDividendsReceived(
                                day.getCapitalDividendsReceived().minus(d.amount())));
            } else if (flow instanceof CorporateFlow.SharesDisposed s) {
                byDay.computeIfPresent(
                        s.date(),
                        (_, day) -> day.withCapitalGains(day.getCapitalGains().minus(s.amount())));
            }
        }
        return byDay.values().stream()
                .filter(d -> !d.equals(emptyDay(d.getDate())))
                .toList();
    }

    private static CdaDay emptyDay(LocalDate date) {
        return CdaDay.builder().date(date).build();
    }

    /** The holder's dividends on the subsidiary's shares without those its closing paid it up on its winding-up. */
    private static CorporationsYear.OnShares withoutPaidUp(
            CorporationsYear.OnShares onShares, List<CorporateFlow> paidUp, CorporationId subsidiary) {
        var left = new ArrayList<CorporateFlow.Dividend>();
        paidUp.stream()
                .filter(f -> f instanceof CorporateFlow.Dividend && subsidiary.equals(f.corporationId()))
                .map(CorporateFlow.Dividend.class::cast)
                .forEach(left::add);
        if (left.isEmpty()) {
            return onShares;
        }
        var holdings = new ArrayList<Subsidiary.Holding>();
        var fromHoldings = new ArrayList<>(left);
        for (var holding : onShares.holdings()) {
            holdings.add(holding.toBuilder()
                    .dividends(notPaidUp(holding.getDividends(), fromHoldings))
                    .build());
        }
        // The same holdings by class, the same dividends on them.
        var byClass = new ArrayList<WindUpYear.Holding>();
        var fromClasses = new ArrayList<>(left);
        for (var holding : onShares.byClass()) {
            byClass.add(holding.toBuilder()
                    .dividends(notPaidUp(holding.getDividends(), fromClasses))
                    .build());
        }
        return onShares.toBuilder().holdings(holdings).byClass(byClass).build();
    }

    /** {@code dividends} but those {@code left} paid up, each taken once: a received one of its day and amount is it. */
    private static List<DividendOnShares> notPaidUp(
            List<DividendOnShares> dividends, List<CorporateFlow.Dividend> left) {
        var kept = new ArrayList<DividendOnShares>();
        for (var dividend : dividends) {
            var match = left.stream()
                    .filter(d ->
                            d.date().equals(dividend.getDate()) && d.amount().equals(dividend.getAmount()))
                    .findFirst();
            if (match.isPresent()) {
                left.remove(match.get());
            } else {
                kept.add(dividend);
            }
        }
        return kept;
    }

    /**
     * Its shares immediately before the winding-up, as the wind-up takes them (s. 84(2), 88(1)): each class with
     * shares issued, its issued shares, paid-up capital and redemption value (one class of one share each where none
     * are entered, IssuedShares), the plan's corporations holding it with their persons not at arm's length then, and a
     * freeze's two classes (windUpShares).
     */
    private WindUpShares shares(Corporation corporation) {
        // In effect from its year's January 1: at the deaths, wound up on their year's last day, one of that year has
        // happened (s. 70(5)(a), immediately before them); else one of the year before the wind-up's.
        Year frozenBy = atTheDeaths ? windUpYear : windUpYear.minusYears(1);
        var freeze = corporation.findFreeze().filter(f -> !f.getYear().isAfter(frozenBy));
        // Those not at arm's length with each holder in the wind-up's year: the run's own, else the next year's.
        // At the deaths, the year's own.
        Function<CorporationId, List<PartyId>> notAtArmsLength = atTheDeaths
                ? year::notAtArmsLengthPersons
                : ranTo == null ? year::nextYearNotAtArmsLengthPersons : ranTo::notAtArmsLengthPersons;
        // Each corporate holder's holdings with the dividends on them, before the plan and in its years (s. 112(3)).
        // At the deaths, without what a closing that day paid them up (as its subsidiary entry's).
        Function<CorporationId, List<WindUpYear.Holding>> inThePlan = holder -> {
            var onShares = woundUpFrom().dividendsOnShares(corporation.getId(), holder);
            return (atTheDeaths ? withoutPaidUp(onShares, year.paidUpTo(holder), corporation.getId()) : onShares)
                    .byClass();
        };
        return windUpShares(
                corporation, freeze.orElse(null), frozen.get(corporation.getId()), notAtArmsLength, inThePlan);
    }

    /**
     * The corporation's shares as a wind-up takes them, under its freeze ({@code freeze} the plan's in effect, {@code
     * frozen} as it took effect; either may be null). A freeze adds two classes. Its frozen shares are a class of their
     * own ({@link #FREEZE}): s. 86(1) exchanges all of each freezor's shares of a class for them, the shares it froze
     * (frozenOf). Their redemption value is the freeze's value left. Each freezor holds them less the part redeemed
     * (a redemption cancels the shares it pays, at their value). Their paid-up capital is the frozen shares' part of
     * their old classes', which those lose with the shares (s. 86(2.1)(a)). They have no right to the remaining
     * property. Its growth shares ({@link #GROWTH}) hold that right; the freeze's subscriptions are their paid-up
     * capital. They're held by those it issued them to on the day once it's in effect, else by its new shares'
     * holders. Every other class takes its right as resolved without the freeze (IssuedShares).
     */
    private static WindUpShares windUpShares(
            Corporation corporation,
            Corporation.@Nullable Freeze freeze,
            @Nullable FrozenShares frozen,
            Function<CorporationId, List<PartyId>> notAtArmsLength,
            Function<CorporationId, List<WindUpYear.Holding>> inThePlan) {
        boolean frozenClasses = freeze != null || frozen != null;
        var frozenOf = frozenOf(corporation, frozen);
        var classes = new ArrayList<WindUpYear.ClassOfShares>();
        for (var k : frozenClasses
                ? IssuedShares.windUpClassesBesideAFreeze(corporation)
                : IssuedShares.windUpClasses(corporation)) {
            BigDecimal frozenShares = frozenOfClass(corporation, frozenOf, k.getId());
            classes.add(frozenShares.signum() == 0 ? k : unfrozenPart(corporation, frozenOf, k, frozenShares));
        }
        boolean entered = corporation.getShareholders().stream()
                .anyMatch(h -> !h.getHoldings().isEmpty());
        var holders = new ArrayList<WindUpYear.Shareholder>();
        var others = new ArrayList<WindUpYear.OtherShareholder>();
        BigDecimal freezeIssued = BigDecimal.ZERO;
        for (var h : corporation.getShareholders()) {
            var holdings = entered
                    ? h.getHoldings()
                    : List.of(Corporation.Holding.builder()
                            .shareClassId(IssuedShares.ONE_CLASS)
                            .shares(BigDecimal.ONE)
                            .build());
            var holder = h.getHolderId().findCorporation();
            if (holder.isPresent()) {
                holders.add(WindUpYear.Shareholder.builder()
                        .corporationId(holder.get())
                        .holdings(withTheirDividends(
                                holdings.stream()
                                        .map(x -> WindUpYear.Holding.builder()
                                                .shareClassId(x.getShareClassId())
                                                .shares(x.getShares())
                                                .adjustedCostBase(x.getAdjustedCostBase())
                                                .dividendsReceived(x.getDividendsReceivedBefore())
                                                .ownedSince(x.findOwnedSince().orElse(null))
                                                .build())
                                        .toList(),
                                inThePlan.apply(holder.get())))
                        .notAtArmsLengthPersons(notAtArmsLength.apply(holder.get()))
                        .build());
            } else if (!holdings.isEmpty()) {
                var held = new ArrayList<WindUpYear.SharesOfAClass>();
                holdings.stream()
                        .filter(x -> unfrozen(x, frozenOf).signum() > 0)
                        .forEach(x -> held.add(WindUpYear.SharesOfAClass.builder()
                                .shareClassId(x.getShareClassId())
                                .shares(unfrozen(x, frozenOf))
                                .build()));
                BigDecimal freezeShares = freezeShares(corporation, frozen, frozenOf, h.getHolderId());
                if (freezeShares.signum() > 0) {
                    freezeIssued = freezeIssued.add(freezeShares);
                    held.add(WindUpYear.SharesOfAClass.builder()
                            .shareClassId(FREEZE)
                            .shares(freezeShares)
                            .build());
                }
                if (!held.isEmpty()) {
                    others.add(other(h.getHolderId(), held));
                }
            }
        }
        if (freezeIssued.signum() > 0) {
            // What the frozen shares took (s. 86(2.1)(a); the stated capital as its corporations statute moves it on a
            // change of shares), less what redemptions cancelled (s. 84(3); s. 35(1)).
            Money frozenPaidUp = frozenPaidUpCapitalOf(corporation, frozenOf, _ -> true)
                    .minus(requireNonNull(frozen).paidUpCapitalRemoved())
                    .atLeastZero();
            Money frozenStated = frozenStatedCapitalOf(corporation, frozenOf, _ -> true)
                    .minus(frozen.statedCapitalRemoved())
                    .atLeastZero();
            classes.add(WindUpYear.ClassOfShares.builder()
                    .id(FREEZE)
                    .remainingProperty(false)
                    .issuedShares(freezeIssued)
                    .redemptionValue(frozen.value())
                    .paidUpCapital(frozenPaidUp)
                    .statedCapital(IssuedShares.statedCapitalApart(frozenStated, frozenPaidUp))
                    .build());
        }
        if (frozenClasses) {
            var newShares = new LinkedHashMap<PartyId, BigDecimal>();
            if (frozen != null) {
                newShares.putAll(frozen.newShares());
            } else {
                requireNonNull(freeze)
                        .getShareholders()
                        .forEach(n -> newShares.merge(n.getHolderId(), n.getShares(), BigDecimal::add));
            }
            classes.add(WindUpYear.ClassOfShares.builder()
                    .id(GROWTH)
                    .remainingProperty(true)
                    .issuedShares(newShares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add))
                    .paidUpCapital(frozen != null ? frozen.subscriptions() : Money.ZERO)
                    .build());
            // A holder of other shares who took new ones too is one holder of both.
            newShares.forEach((holder, shares) -> {
                var growth = WindUpYear.SharesOfAClass.builder()
                        .shareClassId(GROWTH)
                        .shares(shares)
                        .build();
                int i = indexOf(others, holder);
                if (i < 0) {
                    others.add(other(holder, List.of(growth)));
                } else {
                    var held = new ArrayList<>(others.get(i).getHoldings());
                    held.add(growth);
                    others.set(i, other(holder, held));
                }
            });
        }
        return WindUpShares.builder()
                .classes(classes)
                .holders(holders)
                .others(others)
                .build();
    }

    /**
     * A class part of whose shares the freeze froze, as they leave it: its issued shares less those, and its paid-up
     * capital and stated capital account less the frozen shares' part of each (s. 86(2.1)(a); its corporations
     * statute's, on a change of shares).
     */
    private static WindUpYear.ClassOfShares unfrozenPart(
            Corporation corporation,
            Map<Corporation.Holding, BigDecimal> frozenOf,
            WindUpYear.ClassOfShares k,
            BigDecimal frozenShares) {
        Predicate<Corporation.Holding> ofTheClass = h -> h.getShareClassId().equals(k.getId());
        Money paidUpCapital = k.getPaidUpCapital().minus(frozenPaidUpCapitalOf(corporation, frozenOf, ofTheClass));
        Money statedCapital = k.statedCapitalAccount().minus(frozenStatedCapitalOf(corporation, frozenOf, ofTheClass));
        return k.toBuilder()
                .issuedShares(
                        k.findIssuedShares().map(n -> n.subtract(frozenShares)).orElse(null))
                .paidUpCapital(paidUpCapital)
                .statedCapital(IssuedShares.statedCapitalApart(statedCapital, paidUpCapital))
                .build();
    }

    /**
     * The share classes and non-corporate holders of a closing corporation whose estate freeze is in effect on its
     * closing day: its frozen class (redemption value less redemptions through the closing day) and its new growth
     * class; each non-corporate holder's adjusted cost base of each class it holds (the frozen shares the frozen part
     * of the shares exchanged for them, s. 86(1)(b), less what redemptions took; the new shares what was paid for them;
     * a class's own less its frozen part, with what s. 40(3.6)(b) added), and each freezor's exchange as s. 112(7)
     * reads it. A holder dead before the closing's year is their heir, as a closing without a freeze takes them: the
     * heir holds the shares at the cost they had, and, having exchanged nothing, takes no exchange.
     */
    static ClosingFreezeClasses closingFreezeClasses(
            Corporation corporation,
            FrozenShares frozen,
            Shareholders shareholders,
            LifeEvents events,
            LocalDate closingDay) {
        var onDay = corporation.withShareholders(shareholders.on(corporation, closingDay));
        var frozenOnDay = frozen.on(corporation, shareholders, closingDay);
        var built =
                windUpShares(onDay, corporation.findFreeze().orElse(null), frozenOnDay, _ -> List.of(), _ -> List.of());
        var frozenOf = frozenOf(onDay, frozenOnDay);
        var costs = new LinkedHashMap<PartyId, Map<ShareClassId, Money>>();
        var exchanged = new LinkedHashMap<PartyId, ClosingFreezeClasses.Exchanged>();
        Year closingYear = Year.from(closingDay);
        var slots = new LinkedHashMap<PartyId, List<FrozenSlot>>();
        for (var other : built.others()) {
            var holder = other.getHolderId();
            var held = new LinkedHashSet<ShareClassId>();
            other.getHoldings().forEach(x -> held.add(x.getShareClassId()));
            var byClass = new LinkedHashMap<ShareClassId, Money>();
            var frozenShares = new LinkedHashMap<ShareClassId, BigDecimal>();
            var classShares = new LinkedHashMap<ShareClassId, BigDecimal>();
            held(onDay, holder).forEach(h -> {
                BigDecimal frozenOfIt = frozenOf.getOrDefault(h, BigDecimal.ZERO);
                Money frozenCost = partOf(h.getAdjustedCostBase(), frozenOfIt, h.getShares());
                byClass.merge(h.getShareClassId(), h.getAdjustedCostBase().minus(frozenCost), Money::plus);
                byClass.merge(FREEZE, frozenCost, Money::plus);
                frozenShares.merge(h.getShareClassId(), frozenOfIt, BigDecimal::add);
                classShares.merge(h.getShareClassId(), h.getShares(), BigDecimal::add);
            });
            Money oldCost = byClass.getOrDefault(FREEZE, Money.ZERO);
            holder.findPerson()
                    .ifPresent(p -> byClass.computeIfPresent(FREEZE, (_, cost) -> frozenOnDay.frozenCostLeft(p, cost)));
            byClass.merge(GROWTH, frozenOnDay.newSharesCost(holder), Money::plus);
            frozenOnDay
                    .costBaseAdded()
                    .getOrDefault(holder, Map.of())
                    .forEach((k, added) -> byClass.merge(asWoundUp(k), added, Money::plus));
            byClass.keySet().retainAll(held);
            costs.put(holder, byClass);
            BigDecimal issued = holder.findPerson()
                    .map(p -> frozenOnDay.frozenShares().getOrDefault(p, BigDecimal.ZERO))
                    .orElse(BigDecimal.ZERO);
            BigDecimal left = other.getHoldings().stream()
                    .filter(x -> x.getShareClassId().equals(FREEZE))
                    .map(WindUpYear.SharesOfAClass::getShares)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (issued.signum() > 0 && left.signum() > 0) {
                holder.findPerson()
                        .ifPresent(p -> slots.computeIfAbsent(
                                        holderIn(events, holder, closingYear), _ -> new ArrayList<>())
                                .add(FrozenSlot.builder()
                                        .issued(issued)
                                        .left(left)
                                        .part(frozenOnDay.frozen().getOrDefault(p, Money.ZERO))
                                        .valueLeft(frozenOnDay
                                                .valueLeft()
                                                .getOrDefault(p, Collections.emptySortedMap())
                                                .headMap(closingDay.plusDays(1)))
                                        .build()));
                var parts = new LinkedHashMap<ShareClassId, Ratio>();
                frozenShares.forEach((k, n) -> {
                    if (n.signum() > 0) {
                        parts.put(k, Ratio.of(n, getRequired(classShares, k)));
                    }
                });
                Ratio leftPart = Ratio.of(left, issued);
                var leftOn = new TreeMap<LocalDate, Ratio>();
                holder.findPerson().ifPresent(p -> {
                    Money part = frozenOnDay.frozen().getOrDefault(p, Money.ZERO);
                    if (part.isPositive()) {
                        frozenOnDay
                                .valueLeft()
                                .getOrDefault(p, Collections.emptySortedMap())
                                .headMap(closingDay.plusDays(1))
                                .forEach((day, value) -> leftOn.put(day, Ratio.of(value, part)));
                    }
                });
                exchanged.put(
                        holder,
                        ClosingFreezeClasses.Exchanged.builder()
                                .frozenParts(parts)
                                .left(leftPart)
                                .oldCost(partOf(oldCost, left, issued))
                                .leftOn(leftOn)
                                .build());
            }
        }
        var heldBy = new LinkedHashMap<PartyId, Map<ShareClassId, BigDecimal>>();
        for (var other : built.others()) {
            var held = heldBy.computeIfAbsent(
                    holderIn(events, other.getHolderId(), closingYear), _ -> new LinkedHashMap<>());
            other.getHoldings().forEach(x -> held.merge(x.getShareClassId(), x.getShares(), BigDecimal::add));
        }
        var others = new ArrayList<WindUpYear.OtherShareholder>();
        heldBy.forEach((holder, held) -> others.add(other(
                holder,
                held.entrySet().stream()
                        .map(e -> WindUpYear.SharesOfAClass.builder()
                                .shareClassId(e.getKey())
                                .shares(e.getValue())
                                .build())
                        .toList())));
        var costsOfHolders = new LinkedHashMap<PartyId, Map<ShareClassId, Money>>();
        costs.forEach((holder, byClass) -> {
            var of = costsOfHolders.computeIfAbsent(holderIn(events, holder, closingYear), _ -> new LinkedHashMap<>());
            byClass.forEach((k, cost) -> of.merge(k, cost, Money::plus));
        });
        exchanged
                .keySet()
                .removeIf(holder -> !holderIn(events, holder, closingYear).equals(holder));
        return ClosingFreezeClasses.builder()
                .shareClasses(built.classes())
                .otherShareholders(others)
                .frozenClass(FREEZE)
                .growthClass(GROWTH)
                .frozenOn(frozen.year().atDay(1))
                .redeems(frozen.payouts().redeemsShares())
                .costs(costsOfHolders)
                .exchanged(exchanged)
                .frozenHeld(frozenHeld(slots))
                .redemptionDividends(new LinkedHashMap<PartyId, Map<LocalDate, Money>>(frozenOnDay.deemedDividends()))
                .build();
    }

    /**
     * A freezor's frozen shares on the closing day: how many were issued and are left, the part of the freeze's value
     * they were, and what each redemption day left of it.
     */
    @Builder
    private record FrozenSlot(BigDecimal issued, BigDecimal left, Money part, SortedMap<LocalDate, Money> valueLeft) {

        FrozenSlot {
            valueLeft = Maps.copyOfSorted(valueLeft);
        }

        private Money valueOn(LocalDate day) {
            var through = valueLeft.headMap(day.plusDays(1));
            return through.isEmpty() ? part : getRequired(through, through.lastKey());
        }
    }

    /**
     * Each holder's frozen shares, all the freezors' they hold together (their own, a dead freezor's as heir): the
     * part of them left on the closing day, and after each redemption day.
     */
    private static Map<PartyId, ClosingFreezeClasses.FrozenHeld> frozenHeld(Map<PartyId, List<FrozenSlot>> slots) {
        var held = new LinkedHashMap<PartyId, ClosingFreezeClasses.FrozenHeld>();
        slots.forEach((holder, theirs) -> {
            BigDecimal issued = BigDecimal.ZERO;
            BigDecimal left = BigDecimal.ZERO;
            Money part = Money.ZERO;
            var days = new TreeSet<LocalDate>();
            for (var slot : theirs) {
                issued = issued.add(slot.issued());
                left = left.add(slot.left());
                part = part.plus(slot.part());
                days.addAll(slot.valueLeft().keySet());
            }
            var leftOn = new TreeMap<LocalDate, Ratio>();
            if (part.isPositive()) {
                for (var day : days) {
                    Money value = Money.sum(
                            theirs.stream().map(slot -> slot.valueOn(day)).toList());
                    leftOn.put(day, Ratio.of(value, part));
                }
            }
            held.put(
                    holder,
                    ClosingFreezeClasses.FrozenHeld.builder()
                            .left(Ratio.of(left, issued))
                            .leftOn(leftOn)
                            .build());
        });
        return held;
    }

    /**
     * Whose a holder's shares are in the year: a taxpayer's, after a death in an earlier year their heir's; anyone
     * else's (a dependant, who has no death in the plan, a trust) their own.
     */
    private static PartyId holderIn(LifeEvents events, PartyId holder, Year year) {
        return holder.findPerson()
                .filter(p -> events.findDeath(p).isPresent())
                .<PartyId>map(p -> InheritedShares.holderIn(events, p, year))
                .orElse(holder);
    }

    /** A class of the household's funding draws under a freeze as the wind-up names it: the frozen and new shares. */
    private static ShareClassId asWoundUp(ShareClassId k) {
        if (k.equals(Associations.FROZEN)) {
            return FREEZE;
        }
        return k.equals(Associations.NEW_SHARES) ? GROWTH : k;
    }

    @Builder
    private record WindUpShares(
            List<WindUpYear.ClassOfShares> classes,
            List<WindUpYear.Shareholder> holders,
            List<WindUpYear.OtherShareholder> others) {

        WindUpShares {
            classes = List.copyOf(classes);
            holders = List.copyOf(holders);
            others = List.copyOf(others);
        }

        /** A wind-up of nothing but these shares. */
        WindUpYear windUp() {
            return WindUpYear.builder()
                    .cash(Money.ZERO)
                    .shareClasses(classes)
                    .shareholders(holders)
                    .otherShareholders(others)
                    .build();
        }

        /** The holder's shares of each class, as the wind-up lists them. */
        Map<ShareClassId, BigDecimal> held(PartyId holder) {
            var held = new LinkedHashMap<ShareClassId, BigDecimal>();
            holders.stream()
                    .filter(h -> h.getCorporationId().equals(holder))
                    .flatMap(h -> h.getHoldings().stream())
                    .forEach(x -> held.merge(x.getShareClassId(), x.getShares(), BigDecimal::add));
            others.stream()
                    .filter(h -> h.getHolderId().equals(holder))
                    .flatMap(h -> h.getHoldings().stream())
                    .forEach(x -> held.merge(x.getShareClassId(), x.getShares(), BigDecimal::add));
            return held;
        }

        /** The shares of the class its holders hold, every one's. */
        BigDecimal heldOf(ShareClassId shareClass) {
            return Stream.concat(
                            holders.stream()
                                    .flatMap(h -> h.getHoldings().stream()
                                            .filter(x -> x.getShareClassId().equals(shareClass))
                                            .map(WindUpYear.Holding::getShares)),
                            others.stream()
                                    .flatMap(h -> h.getHoldings().stream()
                                            .filter(x -> x.getShareClassId().equals(shareClass))
                                            .map(WindUpYear.SharesOfAClass::getShares)))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    /** A freeze's growth shares, a class of their own. */
    static final ShareClassId GROWTH = ShareClassId.of("growth");

    /** A freeze's frozen shares, a class of their own. */
    static final ShareClassId FREEZE = ShareClassId.of("freeze");

    private static int indexOf(List<WindUpYear.OtherShareholder> others, PartyId holder) {
        for (int i = 0; i < others.size(); i++) {
            if (others.get(i).getHolderId().equals(holder)) {
                return i;
            }
        }
        return -1;
    }

    private static WindUpYear.OtherShareholder other(PartyId holder, List<WindUpYear.SharesOfAClass> holdings) {
        return WindUpYear.OtherShareholder.builder()
                .holderId(holder)
                .kind(WindUpYear.HolderKind.of(holder))
                .holdings(holdings)
                .build();
    }

    /**
     * A subsidiary in its parent's wind-up: the parent's share of its payout, and what the parent's gain or loss on its
     * shares is worked from (s. 54 "proceeds of disposition" (j), 112(3)(b)): their adjusted cost base and paid-up
     * capital, the dividends it received on them before the plan and in the plan's years and whether the wind-up's count,
     * but those s. 112(3.01) leaves out, and whether it winds up into the parent under s. 88(1); distributing its
     * property, the investments it owned when the parent last acquired control of it (s. 88(1)(d)), the part still
     * held.
     */
    private Subsidiary subsidiary(Corporation subsidiary, Corporation parent, CorporateTaxYear woundUp) {
        var onShares = woundUpFrom().dividendsOnShares(subsidiary.getId(), parent.getId());
        if (atTheDeaths) {
            onShares = withoutPaidUp(onShares, year.paidUpTo(parent.getId()), subsidiary.getId());
        }
        var shareholders = subsidiary.getShareholders().stream()
                .filter(h -> h.getHolderId().equals(parent.getId()))
                .toList();
        var holdings =
                shareholders.stream().flatMap(h -> h.getHoldings().stream()).toList();
        // Listed by class on the subsidiary's wind-up, its cost base, paid-up capital and dividends are its holdings'
        // there.
        boolean listed = woundUp.getWindUp().listsByClass(parent.getId());
        return Subsidiary.builder()
                .corporationId(subsidiary.getId())
                .sharesAdjustedCostBase(
                        listed
                                ? null
                                : holdings.stream()
                                        .map(Corporation.Holding::getAdjustedCostBase)
                                        .collect(Money.summing()))
                .sharesPaidUpCapital(listed ? null : paidUpCapitalOf(subsidiary, parent.getId()))
                // The holdings the plan carried have those before the plan with their facts (CorporateHolders).
                .dividendsReceived(
                        listed || !onShares.holdings().isEmpty()
                                ? Money.ZERO
                                : holdings.stream()
                                        .map(Corporation.Holding::getDividendsReceivedBefore)
                                        .collect(Money.summing()))
                .holdings(listed ? List.of() : onShares.holdings())
                .shareholdings(shareholdings(subsidiary, parent))
                .lastAcquiredControl(shareholders.stream()
                        .flatMap(h -> h.findLastAcquiredControl().stream())
                        .findFirst()
                        .map(atControl ->
                                stillHeld(atControl, woundUp.getWindUp().getInvestmentsCostBase()))
                        .orElse(null))
                .build();
    }

    /**
     * The subsidiary's shares as the year's return valued them for its last dividends to the parent (s. 186(4)), the
     * run's up to the wind-up where there's one; none where the parent received none.
     */
    private @Nullable Shareholdings shareholdings(Corporation subsidiary, Corporation parent) {
        var request = (ranTo == null ? year : ranTo).taxRequest();
        if (request == null) {
            return null;
        }
        return request.getCorporations().stream()
                .filter(c -> c.getId().equals(parent.getId()))
                .flatMap(c -> c.getDividendsReceived().stream())
                .filter(d -> subsidiary.getId().equals(d.getFromCorporationId()))
                .flatMap(d -> d.findPayerShareholdings().stream())
                .reduce((_, later) -> later)
                .orElse(null);
    }

    /**
     * The part of the investments owned when control was last acquired the subsidiary still holds, one pool: their cost
     * amount now over then, at most all (s. 88(1)(c): only property "owned by the subsidiary without interruption" since
     * is bumped; (d)(ii)'s A and B read that property's value and cost then).
     */
    private static Subsidiary.LastAcquiredControl stillHeld(Subsidiary.LastAcquiredControl atControl, Money costNow) {
        Money costThen = atControl.getInvestmentsCostAmount();
        if (!costThen.isPositive() || !costNow.isLessThan(costThen)) {
            return atControl;
        }
        return atControl.toBuilder()
                .investmentsFairMarketValue(atControl
                        .getInvestmentsFairMarketValue()
                        .proRata(costNow, costThen)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .investmentsCostAmount(costNow)
                .build();
    }

    /** The year the wind-up is worked from: its own as run to it, else the year end's. */
    private CorporationsYear woundUpFrom() {
        return ranTo != null ? ranTo : year;
    }

    /**
     * The parent it winds up into under s. 88(1), as the calculator finds it from the wind-up's shares (its classes,
     * the plan's corporations holding them with their persons not at arm's length, and the others).
     */
    private Optional<CorporationId> windsUpInto(Corporation subsidiary) {
        var shares = shares(subsidiary);
        return WindUpYear.builder()
                .cash(Money.ZERO)
                .shareClasses(shares.classes())
                .shareholders(shares.holders())
                .otherShareholders(shares.others())
                .build()
                .parent();
    }

    /** Its suspended losses realized, each a row of its property's part of Schedule 6, in dollars. */
    private static T2Schedule6Parts lossesRealized(List<SuspendedLoss> losses) {
        var parts = T2Schedule6Parts.NONE;
        for (var loss : losses) {
            Money row = loss.loss().negate().roundedToDollar();
            parts = parts.plus(
                    switch (loss.type()) {
                        case SHARE -> T2Schedule6Parts.builder().shares(row).build();
                        case BOND -> T2Schedule6Parts.builder().bonds(row).build();
                        case MUTUAL_FUND_UNIT ->
                            T2Schedule6Parts.builder().otherProperties(row).build();
                    });
        }
        return parts;
    }

    private List<SuspendedLoss> realized(Corporation corporation) {
        var passes = passes(corporation);
        return arriving(corporation).stream().filter(passes.negate()).toList();
    }

    private List<SuspendedLoss> arriving(Corporation corporation) {
        var losses = new ArrayList<>(
                getRequired(woundUpFrom().closing(), corporation.getId()).suspendedAtYearEnd());
        subsidiaries(corporation).forEach(subsidiary -> losses.addAll(passedUp(subsidiary)));
        return losses;
    }

    private List<SuspendedLoss> passedUp(Corporation corporation) {
        return arriving(corporation).stream().filter(passes(corporation)).toList();
    }

    /**
     * Whether a subsidiary's winding-up passes a loss to its parent: s. 88(1) applies (the calculator's, from the wind-up's
     * shares), so (v)(B) doesn't realize it at the winding-up, and the parent is the same
     * corporation for s. 40(3.4) (88(1)(e.2), 87(2)(g.3)). Its sale of the property realizes it by (i) only if no one
     * affiliated still holds the property: one holding it but it and the corporations wound up before it passes it up.
     */
    private Predicate<SuspendedLoss> passes(Corporation corporation) {
        if (windsUpInto(corporation).isEmpty()) {
            return _ -> false;
        }
        var woundUp = new HashSet<PartyId>();
        addWithHeld(corporation, woundUp);
        return loss -> loss.heldBy().stream().anyMatch(holder -> !woundUp.contains(holder));
    }

    private void addWithHeld(Corporation corporation, Set<PartyId> woundUp) {
        if (woundUp.add(corporation.getId())) {
            subsidiaries(corporation).forEach(subsidiary -> addWithHeld(subsidiary, woundUp));
        }
    }

    private List<Corporation> subsidiaries(Corporation parent) {
        return corporations.stream()
                .filter(c -> c.getShareholders().stream()
                        .anyMatch(h -> h.getHolderId().equals(parent.getId())))
                .toList();
    }

    /**
     * The corporation's fixed claims on its payout, as its wind-up takes them: each class with shares issued and a
     * redemption value, a freeze's frozen shares among them, in the wind-up's order.
     */
    List<SharesAtDeathCalculator.FixedClaim> fixedClaims(Corporation corporation) {
        var shares = shares(corporation);
        var claims = new ArrayList<SharesAtDeathCalculator.FixedClaim>();
        for (var k : shares.classes()) {
            var value = k.findRedemptionValue();
            if (value.isPresent()
                    && k.findIssuedShares().map(n -> n.signum() > 0).orElse(true)) {
                // The class's redemption value, paid-up capital and holders are on the wind-up's classes.
                claims.add(SharesAtDeathCalculator.FixedClaim.builder()
                        .id(claim(corporation, k.getId()))
                        .corporationId(corporation.getId())
                        .shareClassId(k.getId())
                        .build());
            }
        }
        return claims;
    }

    /**
     * A holder's shares as the shares at death calculator takes them: their part of each fixed claim and of the rest,
     * as the wind-up's classes share its payout, and their paid-up capital.
     */
    SharesAtDeathCalculator.Holding holding(Corporation corporation, PartyId holder, PersonId deceased, Money cost) {
        // At the cent, as the final return's Schedule 3 has them.
        return shares(corporation, holder)
                .holderId(deceased)
                .windUpHolderIds(List.of(holder))
                .sharesAdjustedCostBase(cost)
                .build();
    }

    /**
     * A holder's shares of each class of the corporation as its wind-up lists them, with the class's issued shares and
     * what the holder's shares of it cost (their holdings of one class one pool, s. 47(1)): what a first death's spouse
     * holdings are, class by class. Under a freeze, the frozen shares left cost what's left of their cost (s. 86(1)(b)
     * less what redemptions took), the new shares what was paid for them, and a class's own its holdings' less their
     * frozen part, with what s. 40(3.6)(b) added.
     */
    List<ClassHeld> classesHeld(Corporation corporation, PartyId holder) {
        var woundUp = shares(corporation);
        var freeze = frozen.get(corporation.getId());
        var frozenOf = frozenOf(corporation, freeze);
        var costs = new LinkedHashMap<ShareClassId, Money>();
        held(corporation, holder).forEach(h -> {
            Money frozenCost =
                    partOf(h.getAdjustedCostBase(), frozenOf.getOrDefault(h, BigDecimal.ZERO), h.getShares());
            costs.merge(h.getShareClassId(), h.getAdjustedCostBase().minus(frozenCost), Money::plus);
        });
        if (freeze != null) {
            Money asExchanged = frozenCostOf(corporation, holder, frozenOf);
            holder.findPerson().ifPresent(p -> costs.put(FREEZE, freeze.frozenCostLeft(p, asExchanged)));
            costs.put(GROWTH, freeze.newSharesCost(holder));
            freeze.costBaseAdded()
                    .getOrDefault(holder, Map.of())
                    .forEach((k, added) -> costs.merge(asWoundUp(k), added, Money::plus));
        }
        var held = new ArrayList<ClassHeld>();
        woundUp.held(holder).forEach((k, shares) -> {
            if (shares.signum() <= 0) {
                return;
            }
            var issued = woundUp.classes().stream()
                    .filter(c -> c.getId().equals(k))
                    .findFirst()
                    .flatMap(WindUpYear.ClassOfShares::findIssuedShares)
                    .orElseGet(() -> woundUp.heldOf(k));
            held.add(ClassHeld.builder()
                    .shareClassId(k)
                    .shares(shares)
                    .issuedShares(issued)
                    .adjustedCostBase(costs.getOrDefault(k, Money.ZERO))
                    .build());
        });
        return held;
    }

    /** A holder's shares of a class, the class's issued shares, and what theirs cost them. */
    @Builder(toBuilder = true)
    record ClassHeld(ShareClassId shareClassId, BigDecimal shares, BigDecimal issuedShares, Money adjustedCostBase) {

        ClassHeld {
            requireNonNull(shareClassId);
            requireNonNull(shares);
            requireNonNull(issuedShares);
            requireNonNull(adjustedCostBase);
        }
    }

    /** Another holder's shares as the shares at death calculator takes them, as {@link #holding} does a deceased's. */
    SharesAtDeathCalculator.OtherHolding otherHolding(
            Corporation corporation, PartyId holder, @Nullable CorporationId holderCorporation) {
        var shares = shares(corporation, holder).build();
        var other = SharesAtDeathCalculator.OtherHolding.builder()
                .corporationId(corporation.getId())
                .holderId(holder)
                .holderCorporationId(holderCorporation)
                .fixedClaimShares(shares.getFixedClaimShares());
        if (shares.findShares().isPresent()) {
            other.shares(shares.findShares().orElseThrow())
                    .issuedShares(shares.findIssuedShares().orElseThrow());
        } else {
            other.payoutShare(shares.getPayoutShare());
        }
        return other.build();
    }

    /**
     * The holder's part of the wind-up's classes: of the rest, its shares of the classes with the right to the remaining
     * property over their issued shares (s. 84(2): the rest is theirs by their issued shares); of each class with a
     * redemption value, its shares of it over its issued shares (s. 112(3.2) works share by share: their cost and
     * paid-up capital).
     */
    private SharesAtDeathCalculator.Holding.HoldingBuilder shares(Corporation corporation, PartyId holder) {
        var woundUp = shares(corporation);
        var held = woundUp.held(holder);
        // Its paid-up capital and its fixed claim shares' figures are the wind-up's classes' (the calculator's).
        var holding = SharesAtDeathCalculator.Holding.builder().corporationId(corporation.getId());
        var frozenOf = frozenOf(corporation, frozen.get(corporation.getId()));
        BigDecimal pooled = BigDecimal.ZERO;
        BigDecimal ownPooled = BigDecimal.ZERO;
        var fixedClaimShares = new ArrayList<SharesAtDeathCalculator.FixedClaimShare>();
        for (var k : woundUp.windUp().shareClassesWithRemainingProperty()) {
            BigDecimal issued = k.findIssuedShares().orElseGet(() -> woundUp.heldOf(k.getId()));
            if (issued.signum() <= 0) {
                continue;
            }
            BigDecimal shares = held.getOrDefault(k.getId(), BigDecimal.ZERO);
            if (k.findRemainingProperty().orElse(false)) {
                pooled = pooled.add(issued);
                ownPooled = ownPooled.add(shares);
            }
            if (k.findRedemptionValue().isPresent() && shares.signum() > 0) {
                boolean frozenClass = k.getId().equals(FREEZE);
                var freeze = frozen.get(corporation.getId());
                Money acb;
                if (frozenClass) {
                    Money asExchanged = frozenCostOf(corporation, holder, frozenOf);
                    acb = freeze == null
                            ? asExchanged
                            : holder.findPerson()
                                    .map(p -> freeze.frozenCostLeft(p, asExchanged))
                                    .orElse(asExchanged);
                } else {
                    Money added = freeze == null
                            ? Money.ZERO
                            : freeze.costBaseAdded()
                                    .getOrDefault(holder, Map.of())
                                    .getOrDefault(k.getId(), Money.ZERO);
                    acb = costOf(corporation, holder, c -> c.equals(k.getId())).plus(added);
                }
                fixedClaimShares.add(SharesAtDeathCalculator.FixedClaimShare.builder()
                        .claimId(claim(corporation, k.getId()))
                        .sharesAdjustedCostBase(acb)
                        .build());
            }
        }
        holding.fixedClaimShares(fixedClaimShares);
        if (pooled.signum() > 0) {
            holding.shares(ownPooled).issuedShares(pooled);
        } else {
            holding.payoutShare(Rate.ZERO);
        }
        return holding;
    }

    /** The adjusted cost base of the holder's shares of the classes {@code classes} takes. */
    private static Money costOf(Corporation corporation, PartyId holder, Predicate<ShareClassId> classes) {
        return corporation.getShareholders().stream()
                .filter(s -> s.getHolderId().equals(holder))
                .flatMap(s -> s.getHoldings().stream())
                .filter(h -> classes.test(h.getShareClassId()))
                .map(Corporation.Holding::getAdjustedCostBase)
                .collect(Money.summing());
    }

    /** A holding's part of its class's {@code account} (paid-up or stated capital): by number, at the cent. */
    private static Money capitalOf(
            Corporation corporation, Corporation.Holding holding, Function<Corporation.ShareClass, Money> account) {
        BigDecimal issued = corporation.getShareholders().stream()
                .flatMap(h -> h.getHoldings().stream())
                .filter(h -> h.getShareClassId().equals(holding.getShareClassId()))
                .map(Corporation.Holding::getShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        var shareClass = corporation.getShareClasses().stream()
                .filter(c -> c.getId().equals(holding.getShareClassId()))
                .findFirst();
        if (issued.signum() <= 0 || shareClass.isEmpty()) {
            return Money.ZERO;
        }
        return account.apply(shareClass.get()).times(Ratio.of(holding.getShares(), issued));
    }

    private static boolean isFixed(Corporation corporation, ShareClassId shareClass) {
        return corporation.getShareClasses().stream()
                .anyMatch(
                        c -> c.getId().equals(shareClass) && c.findFixedValue().isPresent());
    }

    /** A class's fixed claim as the shares at death calculator names it; a freeze's frozen shares' "freeze". */
    static String claim(Corporation corporation, ShareClassId shareClass) {
        return corporation.getId().value() + "/" + shareClass.value();
    }

    /** What a holder's shares get of the corporation's wind-up: its parts of the classes as the wind-up shares them. */
    Money valueOf(Corporation corporation, PartyId holder) {
        return valueOf(corporation, holder, null);
    }

    /**
     * The part of valueOf that passes by {@code will} (every part when null): its part of each class shared among its
     * holdings of it by their shares, each passing by its passesBy (a freezor's frozen shares as the holdings they were
     * frozen from), a freeze's growth shares and shares not entered by the secondary will.
     */
    Money valueOf(Corporation corporation, PartyId holder, @Nullable PassesBy will) {
        return valueOf(
                corporation,
                frozen.get(corporation.getId()),
                windUp(corporation).shareClasses(),
                holder,
                will);
    }

    /** The part of {@code windUp} (the corporation's, as the shares at death calculator wound it up) passing by {@code will}. */
    Money valueOf(Corporation corporation, PartyId holder, PassesBy will, WindUpPaidOut windUp) {
        return valueOf(corporation, frozen.get(corporation.getId()), windUp.shareClasses(), holder, will);
    }

    /**
     * The part of {@code paidOut}, paid to the corporation's shares otherwise than by its own wind-up (a post-mortem
     * pipeline's to the estate that sold them), passing by {@code will}: shared among the classes as a wind-up paying it
     * out would (WindUpYear.shareClassesPaid), each passing by its holdings' passesBy.
     */
    Money valueOf(Corporation corporation, PartyId holder, PassesBy will, Money paidOut) {
        var freeze = frozen.get(corporation.getId());
        var shares = windUpShares(corporation, null, freeze, _ -> List.of(), _ -> List.of());
        return valueOf(corporation, freeze, shares.windUp().shareClassesPaid(paidOut), holder, will);
    }

    /**
     * A corporate holder's holdings as the plan has carried them ({@code inThePlan}: by class and by the day it last
     * acquired them, with the dividends received on them before the plan and in its years, which s. 112(3)(b) reads
     * against its loss on each class), where they hold the same shares of each class as {@code entered}; else those
     * entered, with the dividends before the plan alone.
     */
    private static List<WindUpYear.Holding> withTheirDividends(
            List<WindUpYear.Holding> entered, List<WindUpYear.Holding> inThePlan) {
        return !inThePlan.isEmpty() && sharesByClass(inThePlan).equals(sharesByClass(entered)) ? inThePlan : entered;
    }

    private static Map<ShareClassId, BigDecimal> sharesByClass(List<WindUpYear.Holding> holdings) {
        var shares = new HashMap<ShareClassId, BigDecimal>();
        holdings.forEach(h -> shares.merge(h.getShareClassId(), h.getShares().stripTrailingZeros(), BigDecimal::add));
        shares.replaceAll((_, n) -> n.stripTrailingZeros());
        return shares;
    }

    /**
     * What a holder's shares get of {@code paidOut} under the corporation's freeze in effect (none: null), shared among
     * the classes as a wind-up paying it out would (the calculator's, WindUpYear.shareClassesPaid).
     */
    static Money valueOf(Corporation corporation, @Nullable FrozenShares freeze, PartyId holder, Money paidOut) {
        var shares = windUpShares(corporation, null, freeze, _ -> List.of(), _ -> List.of());
        return valueOf(corporation, freeze, shares.windUp().shareClassesPaid(paidOut), holder, null);
    }

    private static Money valueOf(
            Corporation corporation,
            @Nullable FrozenShares freeze,
            List<WindUpPaidOut.ShareClass> paid,
            PartyId holder,
            @Nullable PassesBy will) {
        Money value = Money.ZERO;
        for (var k : paid) {
            for (var part : k.shareholders()) {
                if (part.holderId().equals(holder)) {
                    value = value.plus(
                            will == null
                                    ? part.fundsDistributed()
                                    : passing(corporation, freeze, holder, k.id(), part.fundsDistributed(), will));
                }
            }
        }
        return value;
    }

    /**
     * Of a holder's part of a class, what passes by {@code will}: the part shared among its holdings of the class by
     * their shares at the cent by the largest remainder (docs/model/conventions.md), the frozen class's by their shares
     * frozen; a freeze's growth shares, and shares where none are entered, by the secondary will.
     */
    private static Money passing(
            Corporation corporation,
            @Nullable FrozenShares freeze,
            PartyId holder,
            ShareClassId shareClass,
            Money part,
            PassesBy will) {
        boolean entered = corporation.getShareholders().stream()
                .anyMatch(h -> !h.getHoldings().isEmpty());
        if (shareClass.equals(GROWTH) || !entered) {
            return will == PassesBy.SECONDARY_WILL ? part : Money.ZERO;
        }
        var frozenOf = frozenOf(corporation, freeze);
        var holdings = held(corporation, holder).toList();
        var weights = new LinkedHashMap<Integer, BigDecimal>();
        for (int i = 0; i < holdings.size(); i++) {
            var h = holdings.get(i);
            BigDecimal shares = shareClass.equals(FREEZE)
                    ? frozenOf.getOrDefault(h, BigDecimal.ZERO)
                    : h.getShareClassId().equals(shareClass) ? unfrozen(h, frozenOf) : BigDecimal.ZERO;
            if (shares.signum() > 0) {
                weights.put(i, shares);
            }
        }
        if (weights.isEmpty()) {
            return Money.ZERO;
        }
        return part.sharedAmong(weights).entrySet().stream()
                .filter(e -> holdings.get(e.getKey()).getPassesBy() == will)
                .map(Map.Entry::getValue)
                .collect(Money.summing());
    }

    /**
     * The paid-up capital of a holder's shares, and what they paid for a freeze's new shares. A freezor's preferred
     * shares keep the PUC of the shares they took the place of (s. 86).
     */
    Money paidUpCapitalOf(Corporation corporation, PartyId holder) {
        Money capital = corporation.getPaidUpCapitalOf(holder);
        var freeze = frozen.get(corporation.getId());
        if (freeze != null) {
            capital = capital.plus(freeze.newCostBases().getOrDefault(holder, Money.ZERO));
        }
        return capital;
    }

    /**
     * What a holder's growth shares get of the corporation's wind-up, before any freeze of it: its parts of the classes
     * without a redemption value.
     */
    Money growthValue(Corporation corporation, PersonId holder) {
        return windUp(corporation).shareClasses().stream()
                .filter(k -> !isFixed(corporation, k.id()))
                .flatMap(k -> k.shareholders().stream())
                .filter(part -> part.holderId().equals(holder))
                .map(WindUpPaidOut.ShareClass.Holder::fundsDistributed)
                .collect(Money.summing());
    }

    /**
     * How many of each growth holding's shares are frozen: a freezor's first growth shares in the order they hold them
     * (those received since the freeze after them, Shareholders), as many as they froze; none of anyone else's.
     */
    static Map<Corporation.Holding, BigDecimal> frozenOf(Corporation corporation, @Nullable FrozenShares freeze) {
        var frozenOf = new IdentityHashMap<Corporation.Holding, BigDecimal>();
        if (freeze == null) {
            return frozenOf;
        }
        var left = new HashMap<>(freeze.frozenShares());
        for (var shareholder : corporation.getShareholders()) {
            var freezor = shareholder.getHolderId().findPerson().filter(freeze.parts()::containsKey);
            if (freezor.isEmpty()) {
                continue;
            }
            for (var holding : shareholder.getHoldings()) {
                BigDecimal remaining = left.getOrDefault(freezor.get(), BigDecimal.ZERO);
                if (isGrowth(corporation, holding) && remaining.signum() > 0) {
                    BigDecimal frozenShares = holding.getShares().min(remaining);
                    frozenOf.put(holding, frozenShares);
                    left.put(freezor.get(), remaining.subtract(frozenShares));
                }
            }
        }
        return frozenOf;
    }

    private static BigDecimal unfrozen(Corporation.Holding holding, Map<Corporation.Holding, BigDecimal> frozenOf) {
        return holding.getShares().subtract(frozenOf.getOrDefault(holding, BigDecimal.ZERO));
    }

    private static BigDecimal frozenShares(
            Corporation corporation, PartyId holder, Map<Corporation.Holding, BigDecimal> frozenOf) {
        return held(corporation, holder)
                .map(h -> frozenOf.getOrDefault(h, BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The adjusted cost base of the holder's frozen shares: each holding's by its shares frozen. */
    static Money frozenCostOf(Corporation corporation, PartyId holder, Map<Corporation.Holding, BigDecimal> frozenOf) {
        return held(corporation, holder)
                .filter(frozenOf::containsKey)
                .map(h -> partOf(h.getAdjustedCostBase(), getRequired(frozenOf, h), h.getShares()))
                .collect(Money.summing());
    }

    /**
     * The dividends received before the plan on the holder's frozen shares: each holding's by its shares frozen, the
     * taxable ones as non-eligible (a holding gives them together).
     */
    static Dividends frozenDividendsOf(
            Corporation corporation, PartyId holder, Map<Corporation.Holding, BigDecimal> frozenOf) {
        return held(corporation, holder)
                .filter(frozenOf::containsKey)
                .map(h -> Dividends.builder()
                        .capital(partOf(h.getCapitalDividendsReceivedBefore(), getRequired(frozenOf, h), h.getShares()))
                        .eligible(Money.ZERO)
                        .nonEligible(
                                partOf(h.getTaxableDividendsReceivedBefore(), getRequired(frozenOf, h), h.getShares()))
                        .build())
                .reduce(Dividends.NONE, Dividends::plus);
    }

    /** The paid-up capital of the frozen shares of the holdings {@code which} takes: each holding's by its shares frozen. */
    static Money frozenPaidUpCapitalOf(
            Corporation corporation,
            Map<Corporation.Holding, BigDecimal> frozenOf,
            Predicate<Corporation.Holding> which) {
        return frozenCapitalOf(corporation, frozenOf, which, Corporation.ShareClass::getPaidUpCapital);
    }

    /**
     * The stated capital the frozen shares of the holdings {@code which} takes take with them: each holding's part of
     * its class's account by its shares frozen, as the paid-up capital (its corporations statute's on a change of
     * shares, the changed shares' part of their class's account added to the new class's).
     */
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    static Money frozenStatedCapitalOf(
            Corporation corporation,
            Map<Corporation.Holding, BigDecimal> frozenOf,
            Predicate<Corporation.Holding> which) {
        return frozenCapitalOf(corporation, frozenOf, which, Corporation.ShareClass::statedCapitalAccount);
    }

    private static Money frozenCapitalOf(
            Corporation corporation,
            Map<Corporation.Holding, BigDecimal> frozenOf,
            Predicate<Corporation.Holding> which,
            Function<Corporation.ShareClass, Money> account) {
        return corporation.getShareholders().stream()
                .flatMap(s -> s.getHoldings().stream())
                .filter(h -> frozenOf.containsKey(h) && which.test(h))
                .map(h -> partOf(capitalOf(corporation, h, account), getRequired(frozenOf, h), h.getShares()))
                .collect(Money.summing());
    }

    /** The shares of the class the freeze froze, every freezor's. */
    private static BigDecimal frozenOfClass(
            Corporation corporation, Map<Corporation.Holding, BigDecimal> frozenOf, ShareClassId shareClass) {
        return corporation.getShareholders().stream()
                .flatMap(s -> s.getHoldings().stream())
                .filter(h -> h.getShareClassId().equals(shareClass))
                .map(h -> frozenOf.getOrDefault(h, BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * The freeze's frozen shares the holder holds: its shares frozen, less those its part redeemed has cancelled (a
     * redemption pays the shares it cancels their value, the part as frozen over the shares frozen); none but a
     * freezor's.
     */
    private static BigDecimal freezeShares(
            Corporation corporation,
            @Nullable FrozenShares freeze,
            Map<Corporation.Holding, BigDecimal> frozenOf,
            PartyId holder) {
        var freezor = holder.findPerson();
        if (freeze == null || freezor.isEmpty() || !freeze.frozen().containsKey(freezor.get())) {
            return BigDecimal.ZERO;
        }
        Money frozenPart = getRequired(freeze.frozen(), freezor.get());
        Money left = getRequired(freeze.parts(), freezor.get());
        BigDecimal shares = frozenShares(corporation, holder, frozenOf);
        if (!frozenPart.isPositive() || !left.isPositive()) {
            return BigDecimal.ZERO;
        }
        return sharesLeft(shares, left, frozenPart);
    }

    /** The frozen shares a part has left: the shares times what's left of the part over the part as frozen, exact. */
    static BigDecimal sharesLeft(BigDecimal shares, Money left, Money frozenPart) {
        return left.equals(frozenPart) ? shares : Ratio.of(left, frozenPart).timesCount(shares, Money.MC);
    }

    /** The part of a holding's amount its {@code part} of its {@code shares} have: all of it for all of them. */
    private static Money partOf(Money amount, BigDecimal part, BigDecimal shares) {
        return part.compareTo(shares) == 0 ? amount : amount.times(Ratio.of(part, shares));
    }

    private static Stream<Corporation.Holding> held(Corporation corporation, PartyId holder) {
        return corporation.getShareholders().stream()
                .filter(s -> s.getHolderId().equals(holder))
                .flatMap(s -> s.getHoldings().stream());
    }

    static BigDecimal growthShares(Corporation corporation, PartyId holder) {
        return corporation.getShareholders().stream()
                .filter(h -> h.getHolderId().equals(holder))
                .flatMap(h -> h.getHoldings().stream())
                .filter(holding -> isGrowth(corporation, holding))
                .map(Corporation.Holding::getShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static boolean isGrowth(Corporation corporation, Corporation.Holding holding) {
        return corporation.isGrowthClass(holding.getShareClassId());
    }
}
