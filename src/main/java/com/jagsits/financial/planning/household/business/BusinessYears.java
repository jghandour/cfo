package com.jagsits.financial.planning.household.business;

import static java.util.Collections.unmodifiableMap;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.T2125Lines;
import com.jagsits.financial.planning.budget.BudgetProjector.BudgetYear;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.budget.Payment;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.person.Timeline;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Deterministic pre-run schedule of every sole proprietorship's monthly accruals, T2125 statements, net self-employment
 * income, RRSP business income/loss, work-space-in-home carry-forwards (line 7O -> next year's 7L), and cessations.
 * Delegates all T2125 arithmetic to {@link PersonalTaxRules#t2125}.
 */
public final class BusinessYears {

    public static final BusinessYears NONE = new BusinessYears(
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            List.of(),
            List.of(),
            List.of(),
            TablesUsed.NONE);

    private final Map<Year, Map<PersonId, List<PersonalTaxRequest.T2125>>> formsByYear;
    private final Map<Year, Map<PersonId, List<T2125Lines>>> linesByYear;
    private final Map<Year, Map<PersonId, Money>> netIncomeByYear;
    private final Map<Year, Map<PersonId, Map<BusinessId, Money>>> netIncomeByBusiness;
    private final Map<Year, Map<PersonId, Money>> rrspBusinessIncomeByYear;
    private final Map<Year, Map<PersonId, Money>> rrspBusinessLossByYear;
    private final List<MonthAccrual> accruals;
    private final List<CostPayment> costPayments;
    private final List<BusinessEnd> ends;
    private final TablesUsed tablesUsed;

    private BusinessYears(
            Map<Year, Map<PersonId, List<PersonalTaxRequest.T2125>>> formsByYear,
            Map<Year, Map<PersonId, List<T2125Lines>>> linesByYear,
            Map<Year, Map<PersonId, Money>> netIncomeByYear,
            Map<Year, Map<PersonId, Map<BusinessId, Money>>> netIncomeByBusiness,
            Map<Year, Map<PersonId, Money>> rrspBusinessIncomeByYear,
            Map<Year, Map<PersonId, Money>> rrspBusinessLossByYear,
            List<MonthAccrual> accruals,
            List<CostPayment> costPayments,
            List<BusinessEnd> ends,
            TablesUsed tablesUsed) {
        this.formsByYear = formsByYear;
        this.linesByYear = linesByYear;
        this.netIncomeByYear = netIncomeByYear;
        this.netIncomeByBusiness = netIncomeByBusiness;
        this.rrspBusinessIncomeByYear = rrspBusinessIncomeByYear;
        this.rrspBusinessLossByYear = rrspBusinessLossByYear;
        this.accruals = List.copyOf(accruals);
        this.costPayments = List.copyOf(costPayments);
        this.ends = List.copyOf(ends);
        this.tablesUsed = requireNonNull(tablesUsed);
    }

    /** Computes a proprietorship's HST for a calendar fiscal year (coordinated with associates in {@code projection}). */
    @FunctionalInterface
    public interface HstLookup {
        HstLookup NONE = (_, _, _, _, _) -> HstMethod.Kept.NONE;

        HstMethod.Kept kept(
                Business business,
                TaxYear taxYear,
                Money businessIncome,
                LocalDate closes,
                HstMethod.@Nullable Carry carried);
    }

    /** A month's cash income, net HST kept (positive: deposit; negative: outflow), and running costs at month end. */
    @Builder(toBuilder = true)
    public record MonthAccrual(
            LocalDate date,
            BusinessId businessId,
            PersonId ownerId,
            AccountId toAccountId,
            Money income,
            Money hstKept,
            List<BusinessAccruals.Cost> costs) {

        public MonthAccrual {
            requireNonNull(date);
            requireNonNull(businessId);
            requireNonNull(ownerId);
            requireNonNull(toAccountId);
            requireNonNull(income);
            requireNonNull(hstKept);
            costs = List.copyOf(costs);
        }
    }

    @Builder(toBuilder = true)
    private record DatedConvention(LocalDate date, Money amount) {
        private DatedConvention {
            requireNonNull(date);
            requireNonNull(amount);
        }
    }

    /** A scheduled running cost paid on its date from the owner's funding chain. */
    @Builder(toBuilder = true)
    public record CostPayment(
            LocalDate date, BusinessId businessId, PersonId ownerId, Money amount, TaxCharacter character) {

        public CostPayment {
            requireNonNull(date);
            requireNonNull(businessId);
            requireNonNull(ownerId);
            requireNonNull(amount);
            requireNonNull(character);
        }
    }

    /** Inputs to {@link #of(Inputs)}. */
    @Builder(toBuilder = true)
    public record Inputs(
            List<Business> businesses,
            List<BudgetYear> budgetYears,
            Timeline timeline,
            LifeEvents events,
            Market market,
            PersonalTaxRules taxRules,
            HstLookup hstLookup) {

        public static InputsBuilder builder() {
            return new InputsBuilder().budgetYears(List.of()).hstLookup(HstLookup.NONE);
        }

        public Inputs {
            businesses = List.copyOf(businesses);
            budgetYears = List.copyOf(budgetYears);
            requireNonNull(timeline);
            requireNonNull(events);
            requireNonNull(market);
            requireNonNull(taxRules);
            requireNonNull(hstLookup);
        }
    }

    public static BusinessYears of(
            List<Business> businesses,
            List<BudgetYear> budgetYears,
            Timeline timeline,
            LifeEvents events,
            Market market,
            PersonalTaxRules taxRules) {
        return of(Inputs.builder()
                .businesses(businesses)
                .budgetYears(budgetYears)
                .timeline(timeline)
                .events(events)
                .market(market)
                .taxRules(taxRules)
                .hstLookup(HstLookup.NONE)
                .build());
    }

    public static BusinessYears of(Inputs inputs) {
        List<Business> businesses = inputs.businesses();
        List<BudgetYear> budgetYears = inputs.budgetYears();
        Timeline timeline = inputs.timeline();
        LifeEvents events = inputs.events();
        Market market = inputs.market();
        PersonalTaxRules taxRules = inputs.taxRules();
        HstLookup hstLookup = inputs.hstLookup();
        if (businesses.isEmpty()) {
            return NONE;
        }
        var budgetByYear = new LinkedHashMap<Year, BudgetYear>();
        budgetYears.forEach(by -> budgetByYear.put(by.year(), by));

        var formsByYear = new LinkedHashMap<Year, Map<PersonId, List<PersonalTaxRequest.T2125>>>();
        var linesByYear = new LinkedHashMap<Year, Map<PersonId, List<T2125Lines>>>();
        var netIncomeByYear = new LinkedHashMap<Year, Map<PersonId, Money>>();
        var netIncomeByBusiness = new LinkedHashMap<Year, Map<PersonId, Map<BusinessId, Money>>>();
        var rrspIncomeByYear = new LinkedHashMap<Year, Map<PersonId, Money>>();
        var rrspLossByYear = new LinkedHashMap<Year, Map<PersonId, Money>>();
        var accruals = new ArrayList<MonthAccrual>();
        var costPayments = new ArrayList<CostPayment>();
        var ends = new ArrayList<BusinessEnd>();
        TablesUsed tablesUsed = TablesUsed.NONE;

        LocalDate planEnd = Years.lastDay(timeline.getLastYear());
        Year startYear = timeline.getStartYear();

        for (var business : businesses) {
            var ownerId = business.getOwnerId();
            LocalDate death = events.getDeath(ownerId);
            LocalDate cap = death.isBefore(planEnd) ? death : planEnd;
            LocalDate closes = business.getBusinessIncome()
                    .findEndDate()
                    .filter(e -> e.isBefore(cap))
                    .orElse(cap);
            LocalDate starts = business.getBusinessIncome().findStartDate().orElse(startYear.atDay(1));
            Business activeBusiness = clampAccruedRunningCosts(business, starts);

            if (!closes.isBefore(timeline.startDate()) && !starts.isAfter(closes)) {
                ends.add(BusinessEnd.builder()
                        .personId(ownerId)
                        .businessId(business.getId())
                        .lastDay(closes)
                        .build());
            }

            Money workSpaceCarryIn = business.getWorkSpaceInHomeCarriedForward();
            HstMethod.@Nullable Carry hstCarried = null;

            for (Year year : timeline.years().toList()) {
                TaxYear taxYear = TaxYear.calendar(year);
                boolean active = !closes.isBefore(taxYear.start()) && !starts.isAfter(taxYear.end());

                Money grossSales = Money.ZERO;
                Money meals = Money.ZERO;
                Money longHaulMeals = Money.ZERO;
                Money otherExpenses = Money.ZERO;
                Money workSpaceExpenses = Money.ZERO;
                int conventionsBeforeStart = 0;
                var yearConventions = new ArrayList<DatedConvention>();

                if (year.equals(startYear)
                        && timeline.startDate().isAfter(taxYear.start())
                        && (business.findBeforeStart().isPresent() || starts.isBefore(timeline.startDate()))) {
                    TaxYear beforeWindow = business.findBeforeStart().isEmpty() && starts.isAfter(taxYear.start())
                            ? taxYear.toBuilder().start(starts).build()
                            : taxYear;
                    var before = BusinessAccruals.beforeStart(
                            activeBusiness, closes, beforeWindow, timeline.startDate(), market, Money.ZERO);
                    conventionsBeforeStart = before.conventions();
                    for (var entry : before.amounts().entrySet()) {
                        Money amt = entry.getValue();
                        switch (entry.getKey()) {
                            case BUSINESS_INCOME -> grossSales = grossSales.plus(amt);
                            case DEDUCTIBLE_EXPENSE -> otherExpenses = otherExpenses.plus(amt);
                            case MEALS_AND_ENTERTAINMENT -> meals = meals.plus(amt);
                            case LONG_HAUL_TRUCK_DRIVER_MEALS -> longHaulMeals = longHaulMeals.plus(amt);
                            default -> {}
                        }
                    }
                }

                Money yearIncome = BusinessAccruals.income(activeBusiness, closes, taxYear, timeline, market);
                HstMethod.Kept hst = hstLookup.kept(business, taxYear, yearIncome, closes, hstCarried);
                hstCarried = hst.carry();
                tablesUsed = tablesUsed.plus(hst.tables());
                var months = BusinessAccruals.months(BusinessAccruals.MonthsInputs.builder()
                        .owner(activeBusiness)
                        .closes(closes)
                        .taxYear(taxYear)
                        .timeline(timeline)
                        .market(market)
                        .yearIncome(yearIncome)
                        .hst(hst)
                        .build());
                for (var month : months) {
                    grossSales = grossSales.plus(month.income());
                    boolean anyCost = false;
                    for (var cost : month.costs()) {
                        if (cost.amount().isPositive()) {
                            anyCost = true;
                        }
                        switch (cost.character()) {
                            case DEDUCTIBLE_EXPENSE -> otherExpenses = otherExpenses.plus(cost.amount());
                            case MEALS_AND_ENTERTAINMENT -> meals = meals.plus(cost.amount());
                            case LONG_HAUL_TRUCK_DRIVER_MEALS -> longHaulMeals = longHaulMeals.plus(cost.amount());
                            default -> {}
                        }
                    }
                    if (month.income().isPositive() || !month.hstKept().isZero() || anyCost) {
                        accruals.add(MonthAccrual.builder()
                                .date(month.end())
                                .businessId(business.getId())
                                .ownerId(ownerId)
                                .toAccountId(business.getToAccountId())
                                .income(month.income())
                                .hstKept(month.hstKept())
                                .costs(month.costs())
                                .build());
                    }
                }
                for (var cost : BusinessAccruals.scheduledCosts(activeBusiness, closes, taxYear, timeline, market)) {
                    if (cost.date().isBefore(starts)) {
                        continue;
                    }
                    if (cost.convention() && cost.character() == TaxCharacter.DEDUCTIBLE_EXPENSE) {
                        yearConventions.add(DatedConvention.builder()
                                .date(cost.date())
                                .amount(cost.amount())
                                .build());
                    } else {
                        switch (cost.character()) {
                            case DEDUCTIBLE_EXPENSE -> otherExpenses = otherExpenses.plus(cost.amount());
                            case MEALS_AND_ENTERTAINMENT -> meals = meals.plus(cost.amount());
                            case LONG_HAUL_TRUCK_DRIVER_MEALS -> longHaulMeals = longHaulMeals.plus(cost.amount());
                            default -> {}
                        }
                    }
                    costPayments.add(CostPayment.builder()
                            .date(cost.date())
                            .businessId(business.getId())
                            .ownerId(ownerId)
                            .amount(cost.amount())
                            .character(cost.character())
                            .build());
                }

                Money salesTaxCollected = hst.collected();
                Money quickCollected = hst.quickCollected();
                Money quickRemitted = hst.quickRemitted();
                Money forgoneItcs = hst.forgoneInputTaxCredits();
                if (year.equals(startYear)
                        && timeline.startDate().isAfter(taxYear.start())
                        && business.findBeforeStart().isPresent()) {
                    Money fiscalYear = BusinessAccruals.fiscalYearIncome(business, closes, taxYear, market);
                    Rate share = fiscalYear.isZero() ? Rate.ZERO : yearIncome.shareOf(fiscalYear);
                    salesTaxCollected = part(salesTaxCollected, share);
                    quickCollected = part(quickCollected, share);
                    quickRemitted = part(quickRemitted, share);
                    forgoneItcs = part(forgoneItcs, share);
                }
                grossSales = grossSales.plus(salesTaxCollected);
                otherExpenses = otherExpenses.plus(forgoneItcs);

                var budgetYear = budgetByYear.get(year);
                if (budgetYear != null) {
                    for (var payment : budgetYear.payments()) {
                        if (payment instanceof Payment.Expense expense
                                && expense.businessPart() != null
                                && expense.businessPart().getBusinessId().equals(business.getId())
                                && !expense.date().isBefore(starts)
                                && !expense.date().isAfter(closes)) {
                            Expense.BusinessPart part = expense.businessPart();
                            Money share = expense.amount()
                                    .times(part.getShare())
                                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                            if (!share.isPositive()) {
                                continue;
                            }
                            if (part.isWorkSpaceInHome()) {
                                workSpaceExpenses = workSpaceExpenses.plus(share);
                            } else if (part.getCategory() == ExpenseCategory.CONVENTION) {
                                if (TaxCharacter.businessExpense(
                                                part.getCategory(), business.expensesDeductibleFrom(expense.date()))
                                        == TaxCharacter.DEDUCTIBLE_EXPENSE) {
                                    yearConventions.add(DatedConvention.builder()
                                            .date(expense.date())
                                            .amount(share)
                                            .build());
                                }
                            } else {
                                switch (TaxCharacter.businessExpense(
                                        part.getCategory(), business.expensesDeductibleFrom(expense.date()))) {
                                    case DEDUCTIBLE_EXPENSE -> otherExpenses = otherExpenses.plus(share);
                                    case MEALS_AND_ENTERTAINMENT -> meals = meals.plus(share);
                                    case LONG_HAUL_TRUCK_DRIVER_MEALS -> longHaulMeals = longHaulMeals.plus(share);
                                    default -> {}
                                }
                            }
                        }
                    }
                }

                if (!yearConventions.isEmpty()) {
                    yearConventions.sort(comparing(DatedConvention::date));
                    int remaining = Math.max(0, BusinessAccruals.MAX_CONVENTIONS_PER_YEAR - conventionsBeforeStart);
                    for (int i = 0; i < Math.min(remaining, yearConventions.size()); i++) {
                        otherExpenses =
                                otherExpenses.plus(yearConventions.get(i).amount());
                    }
                }

                boolean hasActivity = active
                        || !grossSales.isZero()
                        || !meals.isZero()
                        || !longHaulMeals.isZero()
                        || !otherExpenses.isZero()
                        || !workSpaceExpenses.isZero();
                if (!hasActivity) {
                    continue;
                }

                var form = PersonalTaxRequest.T2125
                        .builder()
                        .name(business.getName())
                        .type(business.getType())
                        .grossSales(grossSales)
                        .salesTaxAndAdjustments(salesTaxCollected)
                        .quickMethodTaxCollected(quickCollected)
                        .quickMethodTaxRemitted(quickRemitted)
                        .mealsAndEntertainment(meals)
                        .longHaulTruckDriverMeals(longHaulMeals)
                        .otherExpenses(otherExpenses)
                        .workSpaceInHomeExpenses(workSpaceExpenses)
                        .workSpaceInHomeCarriedForward(workSpaceCarryIn)
                        .build();
                var lines = taxRules.t2125(year, form);
                workSpaceCarryIn = lines.workSpaceInHomeCarryForward();

                formsByYear
                        .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                        .computeIfAbsent(ownerId, _ -> new ArrayList<>())
                        .add(form);
                linesByYear
                        .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                        .computeIfAbsent(ownerId, _ -> new ArrayList<>())
                        .add(lines);
                netIncomeByYear
                        .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                        .merge(ownerId, lines.netIncome(), Money::plus);
                netIncomeByBusiness
                        .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                        .computeIfAbsent(ownerId, _ -> new LinkedHashMap<>())
                        .put(business.getId(), lines.netIncome());
                if (lines.netIncome().isPositive()) {
                    rrspIncomeByYear
                            .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                            .merge(ownerId, lines.netIncome(), Money::plus);
                } else if (lines.netIncome().isNegative()) {
                    rrspLossByYear
                            .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                            .merge(ownerId, lines.netIncome().negate(), Money::plus);
                }
            }
        }

        return new BusinessYears(
                freezeNestedLists(formsByYear),
                freezeNestedLists(linesByYear),
                freezeNestedMaps(netIncomeByYear),
                freezeTripleMaps(netIncomeByBusiness),
                freezeNestedMaps(rrspIncomeByYear),
                freezeNestedMaps(rrspLossByYear),
                accruals,
                costPayments,
                ends,
                tablesUsed);
    }

    /** Clamps accrued (unscheduled) running costs so none accrue before the sole proprietorship starts. */
    private static Business clampAccruedRunningCosts(Business business, LocalDate starts) {
        if (business.getRunningCosts().isEmpty()) {
            return business;
        }
        return business.withRunningCosts(business.getRunningCosts().stream()
                .map(cost ->
                        cost.findFrequency().isEmpty() && cost.getStartDate().isBefore(starts)
                                ? cost.withStarts(PlanDate.of(starts))
                                : cost)
                .toList());
    }

    private static Money part(Money amount, Rate share) {
        return share.compareTo(Rate.ONE) >= 0
                ? amount
                : amount.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    public TablesUsed tablesUsed() {
        return tablesUsed;
    }

    /**
     * Merges additional standalone Form T2125 statements (such as flipped-property business income under ITA s. 12(12))
     * into this schedule, updating T2125 forms, T2125 lines, net self-employment income, and RRSP earned income.
     */
    public BusinessYears plusAdditionalForms(
            Map<Year, Map<PersonId, List<PersonalTaxRequest.T2125>>> additionalForms, PersonalTaxRules taxRules) {
        if (additionalForms.isEmpty()) {
            return this;
        }
        var mergedForms = copyNestedLists(formsByYear);
        var mergedLines = copyNestedLists(linesByYear);
        var mergedNet = copyNestedMaps(netIncomeByYear);
        var mergedRrspIncome = copyNestedMaps(rrspBusinessIncomeByYear);
        var mergedRrspLoss = copyNestedMaps(rrspBusinessLossByYear);
        TablesUsed mergedTables = tablesUsed;

        for (var yearEntry : additionalForms.entrySet()) {
            Year year = yearEntry.getKey();
            mergedTables = mergedTables.plus(taxRules.tablesUsed(year));
            for (var personEntry : yearEntry.getValue().entrySet()) {
                PersonId personId = personEntry.getKey();
                for (var form : personEntry.getValue()) {
                    var lines = taxRules.t2125(year, form);
                    mergedForms
                            .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                            .computeIfAbsent(personId, _ -> new ArrayList<>())
                            .add(form);
                    mergedLines
                            .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                            .computeIfAbsent(personId, _ -> new ArrayList<>())
                            .add(lines);
                    mergedNet
                            .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                            .merge(personId, lines.netIncome(), Money::plus);
                    if (lines.netIncome().isPositive()) {
                        mergedRrspIncome
                                .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                                .merge(personId, lines.netIncome(), Money::plus);
                    } else if (lines.netIncome().isNegative()) {
                        mergedRrspLoss
                                .computeIfAbsent(year, _ -> new LinkedHashMap<>())
                                .merge(personId, lines.netIncome().negate(), Money::plus);
                    }
                }
            }
        }
        return new BusinessYears(
                freezeNestedLists(mergedForms),
                freezeNestedLists(mergedLines),
                freezeNestedMaps(mergedNet),
                netIncomeByBusiness,
                freezeNestedMaps(mergedRrspIncome),
                freezeNestedMaps(mergedRrspLoss),
                accruals,
                costPayments,
                ends,
                mergedTables);
    }

    private static <T> Map<Year, Map<PersonId, List<T>>> copyNestedLists(Map<Year, Map<PersonId, List<T>>> source) {
        var out = new LinkedHashMap<Year, Map<PersonId, List<T>>>();
        source.forEach((year, byPerson) -> {
            var inner = new LinkedHashMap<PersonId, List<T>>();
            byPerson.forEach((id, list) -> inner.put(id, new ArrayList<>(list)));
            out.put(year, inner);
        });
        return out;
    }

    private static Map<Year, Map<PersonId, Money>> copyNestedMaps(Map<Year, Map<PersonId, Money>> source) {
        var out = new LinkedHashMap<Year, Map<PersonId, Money>>();
        source.forEach((year, byPerson) -> out.put(year, new LinkedHashMap<>(byPerson)));
        return out;
    }

    public boolean isEmpty() {
        return linesByYear.isEmpty() && accruals.isEmpty() && costPayments.isEmpty();
    }

    public List<PersonalTaxRequest.T2125> forms(Year year, PersonId personId) {
        return formsByYear.getOrDefault(year, Map.of()).getOrDefault(personId, List.of());
    }

    public List<T2125Lines> lines(Year year, PersonId personId) {
        return linesByYear.getOrDefault(year, Map.of()).getOrDefault(personId, List.of());
    }

    public Money netIncome(Year year, PersonId personId) {
        return netIncomeByYear.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }

    public Map<Year, Map<PersonId, Money>> netIncomeByYear() {
        return netIncomeByYear;
    }

    public Map<Year, Map<PersonId, Map<BusinessId, Money>>> netIncomeByBusiness() {
        return netIncomeByBusiness;
    }

    public Map<Year, Map<PersonId, Money>> rrspBusinessIncomeByYear() {
        return rrspBusinessIncomeByYear;
    }

    public Map<Year, Map<PersonId, Money>> rrspBusinessLossByYear() {
        return rrspBusinessLossByYear;
    }

    public List<MonthAccrual> accruals() {
        return accruals;
    }

    public List<CostPayment> costPayments() {
        return costPayments;
    }

    public List<BusinessEnd> ends() {
        return ends;
    }

    private static <T> Map<Year, Map<PersonId, List<T>>> freezeNestedLists(Map<Year, Map<PersonId, List<T>>> source) {
        var out = new LinkedHashMap<Year, Map<PersonId, List<T>>>();
        source.forEach((year, byPerson) -> {
            var inner = new LinkedHashMap<PersonId, List<T>>();
            byPerson.forEach((id, list) -> inner.put(id, List.copyOf(list)));
            out.put(year, unmodifiableMap(inner));
        });
        return unmodifiableMap(out);
    }

    private static Map<Year, Map<PersonId, Money>> freezeNestedMaps(Map<Year, Map<PersonId, Money>> source) {
        var out = new LinkedHashMap<Year, Map<PersonId, Money>>();
        source.forEach((year, byPerson) -> out.put(year, unmodifiableMap(new LinkedHashMap<>(byPerson))));
        return unmodifiableMap(out);
    }

    private static Map<Year, Map<PersonId, Map<BusinessId, Money>>> freezeTripleMaps(
            Map<Year, Map<PersonId, Map<BusinessId, Money>>> source) {
        var out = new LinkedHashMap<Year, Map<PersonId, Map<BusinessId, Money>>>();
        source.forEach((year, byPerson) -> {
            var inner = new LinkedHashMap<PersonId, Map<BusinessId, Money>>();
            byPerson.forEach((id, byBiz) -> inner.put(id, unmodifiableMap(new LinkedHashMap<>(byBiz))));
            out.put(year, unmodifiableMap(inner));
        });
        return unmodifiableMap(out);
    }
}
