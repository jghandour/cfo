package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.SubsidiaryPropertyDistributed;
import com.jagsits.financial.corporate.tax.T2Schedule33;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The counterparties among the cohort: while every year ends December 31, the cohort is every corporation's year. Where
 * the calendar year's associated groups hold a corporation whose year ends on another day ({@link Across}), what the
 * cohort's request reads of it: its percentage of the group's business limit, a stand-in row, its figures for the
 * grinds and the instalments.
 */
@RequiredArgsConstructor
final class CohortCounterparties implements Counterparties {

    private final Map<CorporationId, OpenCorporateYear> open;
    private final @Nullable Across across;

    CohortCounterparties(Map<CorporationId, OpenCorporateYear> open) {
        this(open, null);
    }

    /**
     * The calendar year's associated groups over the cohort and the corporations outside it whose taxation years end in
     * the same calendar year (s. 249(1.1)), and what the cohort reads of each of those.
     *
     * @param groups  the groups, the cohort's members named, each group's members outside the cohort among them
     * @param members by id, each corporation outside the cohort that's in one of the groups
     * @param paid    by member of the cohort, what the corporations outside it paid it in its taxation year
     */
    @Builder(toBuilder = true)
    record Across(
            CorporateTaxRequests.Groups groups,
            Map<CorporationId, Outside> members,
            Map<CorporationId, List<PaidAcross>> paid,
            @Nullable Map<CorporationId, Map<TaxYear, TrustPayer>> trustPayers,
            @Nullable Map<TaxYear, List<TrustReceipt>> externalTrustReceipts,
            @Nullable Map<CorporationId, List<SubsidiaryPropertyDistributed>> distributedAcross) {
        Across {
            members = Map.copyOf(members);
            paid = Map.copyOf(paid);
            trustPayers = trustPayers == null ? Map.of() : Map.copyOf(trustPayers);
            externalTrustReceipts = externalTrustReceipts == null ? Map.of() : Map.copyOf(externalTrustReceipts);
            distributedAcross = distributedAcross == null ? Map.of() : Map.copyOf(distributedAcross);
        }
    }

    /**
     * A corporation outside the cohort, its taxation year ending in the calendar year.
     *
     * @param filed   its return for the year: as filed where it closed earlier in the calendar year, else as the plan's
     *     last run filed it; none in the first run before it closes
     * @param openedFrom the balances its year opened from: its last return's figures
     * @param standIn  where none is filed: its row as its open year runs to its end with the flows known so far, for
     *     the group's agreement to read its business income
     * @param filedRow where it closed earlier in the calendar year: its row as filed
     */
    @Builder(toBuilder = true)
    record Outside(
            @Nullable CorporateTax filed,
            Supplier<CorporateBalances> openedFrom,
            @Nullable CorporateTaxYear standIn,
            @Nullable CorporateTaxYear filedRow,
            boolean prePlan,
            @Nullable Rate prePlanShare,
            Opening.@Nullable PrecedingCalendarYear prePlanPreceding) {
        CorporateBalances balances() {
            return openedFrom.get();
        }
    }

    @Override
    public TaxYear taxYear(CorporationId id) {
        return year(id).taxYear();
    }

    @Override
    public Optional<WindUpYear> findWindUp(CorporationId id) {
        return Optional.ofNullable(year(id).windUp());
    }

    @Override
    public Dividends dividendsDesignatedTo(CorporationId payer, CorporationId holder) {
        return year(payer).dividendsDesignatedTo(holder);
    }

    @Override
    public Dividends dividendsDesignatedButPaidUpTo(CorporationId payer, CorporationId holder) {
        return year(payer).dividendsDesignatedButPaidUpTo(holder);
    }

    @Override
    public Optional<LocalDate> paidUpDayTo(CorporationId payer, CorporationId holder) {
        return year(payer).paidUpDayTo(holder);
    }

    @Override
    public Dividends paidUpTo(CorporationId payer, CorporationId holder) {
        return year(payer).paidUpTo(holder);
    }

    @Override
    public List<CorporateFlow> paidTo(CorporationId payer, CorporationId holder) {
        return year(payer).paidTo(holder);
    }

    @Override
    public List<CorporateFlow> paidButPaidUpTo(CorporationId payer, CorporationId holder) {
        return year(payer).paidButPaidUpTo(holder);
    }

    @Override
    public List<PaidAcross> paidAcrossTo(CorporationId holder) {
        return across == null ? List.of() : across.paid().getOrDefault(holder, List.of());
    }

    @Override
    public boolean givesSafeIncomeOnHand(CorporationId payer) {
        return year(payer).safeIncomeOnHand() != null;
    }

    @Override
    public boolean distributedSubstantiallyAllTo(
            CorporationId subsidiary, CorporationId parent, Ratio substantiallyAll) {
        return year(subsidiary).distributedSubstantiallyAllTo(parent, substantiallyAll);
    }

    @Override
    public List<CorporateFlow> booked(CorporationId id) {
        return year(id).booked();
    }

    @Override
    public boolean deductsSmallBusiness(CorporationId id, Map<CorporationId, CorporateTax> taxes) {
        var outside = outside(id);
        if (outside != null) {
            var filed = outside.filed();
            return (filed != null && filed.federal().smallBusinessDeduction().isPositive())
                    || outside.balances().opening().isSmallBusinessDeductionClaimed();
        }
        var tax = taxes.get(id);
        var year = open.get(id);
        return (tax != null && tax.federal().smallBusinessDeduction().isPositive())
                || (year != null && year.balances().opening().isSmallBusinessDeductionClaimed());
    }

    @Override
    public Money sharesGains(CorporationId holder) {
        return year(holder).run().booked().sharesGains();
    }

    /**
     * Its last return's, the year before's as filed: the year it opened from. A member valued on a December 31 inside
     * its year, asked as a year ending that day: its years' that ended in the calendar year before (its last return's
     * ended in this one).
     */
    @Override
    public Money filedAdjustedAggregateInvestmentIncome(CorporationId id) {
        var outside = outside(id);
        if (outside != null && outside.prePlan()) {
            var preceding = outside.prePlanPreceding();
            return preceding == null ? Money.ZERO : preceding.getAdjustedAggregateInvestmentIncome();
        }
        var preceding = precedingCalendarYearOfValued(id);
        if (preceding.isPresent()) {
            return preceding.get().getAdjustedAggregateInvestmentIncome();
        }
        var balances = balancesOf(id);
        return balances.precedingYear()
                ? balances.lastReturn().adjustedAggregateInvestmentIncomeOfItsCalendarYear()
                : Money.ZERO;
    }

    /** Its last return's balance sheet's (Schedule 33), else the taxable capital it gives. */
    @Override
    public Money filedTaxableCapital(CorporationId id) {
        var outside = outside(id);
        if (outside != null && outside.prePlan()) {
            var preceding = outside.prePlanPreceding();
            return preceding == null ? Money.ZERO : preceding.getTaxableCapital();
        }
        var preceding = precedingCalendarYearOfValued(id);
        if (preceding.isPresent()) {
            return preceding.get().getTaxableCapital();
        }
        var balances = balancesOf(id);
        if (!balances.precedingYear()) {
            return Money.ZERO;
        }
        var lastReturn = balances.lastReturn();
        return lastReturn
                .findBalanceSheet()
                .map(b -> T2Schedule33.of(b).taxableCapitalEmployedInCanada())
                .orElse(lastReturn.getTaxableCapital());
    }

    @Override
    public Optional<Money> filedTaxableIncomeLastYear(CorporationId id) {
        return filedLastYearFigure(
                id,
                Opening::findTaxableIncome,
                Opening.PrecedingCalendarYear::findTaxableIncome,
                Opening.WoundUpSubsidiary::getTaxableIncome);
    }

    @Override
    public Optional<Money> filedBusinessLimitLastYear(CorporationId id) {
        return filedLastYearFigure(
                id,
                Opening::findBusinessLimit,
                Opening.PrecedingCalendarYear::findBusinessLimit,
                Opening.WoundUpSubsidiary::getBusinessLimit);
    }

    private Optional<Money> filedLastYearFigure(
            CorporationId id,
            Function<Opening, Optional<Money>> fromOpening,
            Function<Opening.PrecedingCalendarYear, Optional<Money>> fromPreceding,
            Function<Opening.WoundUpSubsidiary, Money> fromSubsidiary) {
        var outside = outside(id);
        if (outside != null && outside.prePlan()) {
            var preceding = outside.prePlanPreceding();
            return preceding == null ? Optional.of(Money.ZERO) : fromPreceding.apply(preceding);
        }
        var preceding = precedingCalendarYearOfValued(id);
        if (preceding.isPresent()) {
            return fromPreceding.apply(preceding.get());
        }
        var balances = balancesOf(id);
        if (!balances.precedingYear()) {
            return Optional.of(Money.ZERO);
        }
        var lastReturn = balances.lastReturn();
        return fromOpening
                .apply(lastReturn)
                .map(own -> own.plus(lastReturn.getWoundUpSubsidiaries().stream()
                        .map(fromSubsidiary)
                        .collect(Money.summing())));
    }

    @Override
    public Optional<Money> filedTaxableIncomeThisYear(CorporationId id) {
        var outside = outside(id);
        if (outside == null) {
            return Optional.empty();
        }
        if (outside.prePlan()) {
            return outside.balances().lastReturn().findTaxableIncome();
        }
        var filed = outside.filed();
        return filed == null ? Optional.empty() : Optional.of(filed.taxableIncome());
    }

    @Override
    public Optional<Money> filedTaxableCapitalThisYear(CorporationId id) {
        var outside = outside(id);
        if (outside == null) {
            return Optional.empty();
        }
        if (outside.prePlan()) {
            var lastReturn = outside.balances().lastReturn();
            return Optional.of(lastReturn
                    .findBalanceSheet()
                    .map(b -> T2Schedule33.of(b).taxableCapitalEmployedInCanada())
                    .orElse(lastReturn.getTaxableCapital()));
        }
        var filed = outside.filed();
        if (filed == null) {
            return Optional.empty();
        }
        var schedule33 = filed.schedule33();
        return Optional.of(
                schedule33 != null
                        ? schedule33.taxableCapitalEmployedInCanada()
                        : filed.nextOpening().getTaxableCapital());
    }

    @Override
    public Optional<CorporateTaxRequests.Groups> groupsAcross() {
        return across == null ? Optional.empty() : Optional.of(across.groups());
    }

    /** Its Schedule 23 percentage (column 5) as filed; nil where its return has none (a group of one). */
    @Override
    public Optional<Rate> agreedShare(CorporationId id) {
        var outside = getRequired(requireNonNull(across).members(), id);
        if (outside.prePlan()) {
            return Optional.ofNullable(outside.prePlanShare());
        }
        var filed = outside.filed();
        if (filed == null) {
            return Optional.empty();
        }
        var columns = filed.smallBusinessDeduction().businessLimit().schedule23();
        return Optional.of(columns == null ? Rate.ZERO : columns.percentage());
    }

    @Override
    public boolean isPrePlan(CorporationId id) {
        var outside = outside(id);
        return outside != null && outside.prePlan();
    }

    @Override
    public CorporateTaxYear standIn(CorporationId id) {
        return requireNonNull(getRequired(requireNonNull(across).members(), id).standIn());
    }

    @Override
    public Optional<CorporateTaxYear> filedRow(CorporationId id) {
        var outside = outside(id);
        return outside == null ? Optional.empty() : Optional.ofNullable(outside.filedRow());
    }

    @Override
    public boolean hasYearEndingIn(CorporationId id) {
        return open.containsKey(id) || (across != null && across.members().containsKey(id));
    }

    @Override
    public Optional<TrustPayer> trustPayer(CorporationId payer, LocalDate paidOn) {
        var inCohort = open.get(payer);
        if (inCohort != null && inCohort.taxYear().contains(paidOn)) {
            return Optional.empty();
        }
        if (across == null || across.trustPayers() == null) {
            return Optional.empty();
        }
        var byYear = across.trustPayers().get(payer);
        if (byYear == null) {
            return Optional.empty();
        }
        for (var entry : byYear.entrySet()) {
            if (entry.getKey().contains(paidOn)) {
                return Optional.of(entry.getValue());
            }
        }
        return Optional.empty();
    }

    @Override
    public List<TrustReceipt> externalTrustReceipts(TaxYear trustYear) {
        if (across == null || across.externalTrustReceipts() == null) {
            return List.of();
        }
        return across.externalTrustReceipts().getOrDefault(trustYear, List.of());
    }

    @Override
    public List<SubsidiaryPropertyDistributed> distributedAcrossTo(CorporationId parent) {
        if (across == null || across.distributedAcross() == null) {
            return List.of();
        }
        return across.distributedAcross().getOrDefault(parent, List.of());
    }

    /** The balances its year opened from: a corporation outside the cohort's, as its {@link Outside} gives them. */
    private CorporateBalances balancesOf(CorporationId id) {
        var outside = outside(id);
        return outside != null ? outside.balances() : year(id).balances();
    }

    /** A member of the cohort valued while open, asked as a second year ending in the calendar year: see its year. */
    private Optional<Opening.PrecedingCalendarYear> precedingCalendarYearOfValued(CorporationId id) {
        return outside(id) == null ? year(id).findPrecedingCalendarYear() : Optional.empty();
    }

    private @Nullable Outside outside(CorporationId id) {
        return across == null ? null : across.members().get(id);
    }

    private OpenCorporateYear year(CorporationId id) {
        return getRequired(open, id);
    }
}
