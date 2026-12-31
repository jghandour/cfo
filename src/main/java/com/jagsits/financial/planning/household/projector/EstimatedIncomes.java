package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.business.BusinessEnd;
import java.math.RoundingMode;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The statements of estimated income (OAS Act s. 14(2) to (6), and the province's own for its top-up) a person could
 * file for a half of a payment period, from what the plan schedules each month: each salary's end, the last day its
 * pay is in respect of (a cessation, OAS Regulations s. 13(a)(i), {@link EmploymentEnd}), and each month their pension
 * income is less than the month before's (a reduction, s. 13(b)). Pension income is OAS Regulations s. 14's: in the
 * plan, the CPP's benefits but its death benefit ((e)) and U.S. social security benefits, pension payments under
 * another law than the OAS Act or a province's ((f)); a RRIF's payments are neither an annuity nor a superannuation or
 * pension payment (ITA s. 56(1)(t), apart from s. 56(1)(a)(i)).
 */
@RequiredArgsConstructor
final class EstimatedIncomes {

    static final Set<TaxCharacter> PENSION_INCOME = EnumSet.of(
            TaxCharacter.CPP,
            TaxCharacter.CPP_SURVIVOR,
            TaxCharacter.CPP_POST_RETIREMENT,
            TaxCharacter.CPP_DISABILITY,
            TaxCharacter.US_SOCIAL_SECURITY);

    private static final Set<TaxCharacter> SURVIVOR_AND_DISABILITY =
            EnumSet.of(TaxCharacter.CPP_SURVIVOR, TaxCharacter.CPP_DISABILITY);

    private final List<EmploymentEnd> employmentEnds;
    private final List<BusinessEnd> businessEnds;
    private final Map<Year, Map<PersonId, Map<BusinessId, Money>>> businessNetIncome;
    private final BiFunction<Year, PersonId, Money> selfEmployedCppPayable;
    private final BiFunction<PersonId, Year, Optional<ScheduledIncome>> scheduled;
    private final BiFunction<PersonId, BenefitYear, Optional<GisRequest.BaseYearReturn>> gisBaseCalendarYear;
    private final BiFunction<PersonId, Year, Optional<TaxAtYearEnd.WithoutPension>> withoutPension;
    private final WithPay withPay;
    private final Map<GisYear.PersonMonth, List<GisRequest.EstimatedIncome>> candidatesCache = new HashMap<>();
    private final Map<GisYear.PersonMonth, List<ProvincialEvent>> provincialEventsCache = new HashMap<>();

    /** A year that has run's return worked again with only the pay given ({@link TaxAtYearEnd#withPay}). */
    @FunctionalInterface
    interface WithPay {
        /** None where the projection didn't run the year's return. */
        Optional<TaxAtYearEnd.AsFiled> of(PersonId id, Year year, Pay pay);
    }

    /**
     * Each person's pay of the year, all of it and by salary, and each month their pension income (of it, the CPP
     * survivor's and disability pensions, and the U.S. social security benefits) and OAS pension, as the plan schedules
     * them.
     */
    static Map<PersonId, ScheduledIncome> scheduled(Collection<PersonId> people, List<? extends HouseholdFlow> flows) {
        var pays = new LinkedHashMap<PersonId, Map<IncomeId, Pay>>();
        var total = new LinkedHashMap<PersonId, Pay>();
        var pension = new LinkedHashMap<PersonId, Money[]>();
        var survivorAndDisability = new LinkedHashMap<PersonId, Money[]>();
        var usSocialSecurity = new LinkedHashMap<PersonId, Money[]>();
        var oas = new LinkedHashMap<PersonId, Money[]>();
        var none = List.of(months());
        people.forEach(id -> {
            pays.put(id, new LinkedHashMap<>());
            total.put(id, Pay.NONE);
            pension.put(id, months());
            survivorAndDisability.put(id, months());
            usSocialSecurity.put(id, months());
            oas.put(id, months());
        });
        for (var flow : flows) {
            var person = flow.findIncomeOf().filter(total::containsKey);
            if (person.isEmpty()) {
                continue;
            }
            var character = flow.character();
            if (character == TaxCharacter.EMPLOYMENT) {
                var deducted = deductedFrom(flow, person.get());
                var pay = Pay.builder()
                        .gross(flow.gross())
                        .eiPremiums(deducted.get(TaxCharacter.EI_PREMIUM))
                        .cppContributions(deducted.get(TaxCharacter.CPP_CONTRIBUTION))
                        .enhancedCppContributions(deducted.get(TaxCharacter.CPP_ENHANCED_CONTRIBUTION))
                        .build();
                total.merge(person.get(), pay, Pay::plus);
                flow.findIncomeId()
                        .ifPresent(salary -> getRequired(pays, person.get()).merge(salary, pay, Pay::plus));
            } else if (PENSION_INCOME.contains(character)) {
                add(getRequired(pension, person.get()), flow);
                if (SURVIVOR_AND_DISABILITY.contains(character)) {
                    add(getRequired(survivorAndDisability, person.get()), flow);
                }
                if (character == TaxCharacter.US_SOCIAL_SECURITY) {
                    add(getRequired(usSocialSecurity, person.get()), flow);
                }
            } else if (character == TaxCharacter.OAS) {
                add(getRequired(oas, person.get()), flow);
            }
        }
        var scheduled = new LinkedHashMap<PersonId, ScheduledIncome>();
        people.forEach(id -> scheduled.put(
                id,
                ScheduledIncome.builder()
                        .pay(getRequired(total, id))
                        .pays(getRequired(pays, id))
                        .pension(List.of(getRequired(pension, id)))
                        .survivorAndDisability(List.of(getRequired(survivorAndDisability, id)))
                        .usSocialSecurity(List.of(getRequired(usSocialSecurity, id)))
                        .oasBenefits(List.of(getRequired(oas, id)))
                        .provincialSupplements(none)
                        .build()));
        return scheduled;
    }

    private static void add(Money[] months, HouseholdFlow flow) {
        int month = flow.date().getMonthValue() - 1;
        months[month] = months[month].plus(flow.gross());
    }

    /** A pay's CPP and EI deducted from {@code person}: none where they're another's (the employee who earned it). */
    private static TaxableAmounts deductedFrom(HouseholdFlow pay, PersonId person) {
        return pay.findDeductedFrom().filter(person::equals).isPresent() ? pay.deductions() : TaxableAmounts.NONE;
    }

    private static Money[] months() {
        var months = new Money[12];
        Arrays.fill(months, Money.ZERO);
        return months;
    }

    /**
     * The statements whose event's month the payment period of {@code half} (its January or July) lets them be filed
     * for (s. 14(2) to (6)), and that apply in one of the half's months.
     */
    List<GisRequest.EstimatedIncome> candidates(PersonId id, YearMonth half) {
        var key = GisYear.PersonMonth.of(id, half);
        var cached = candidatesCache.get(key);
        if (cached != null) {
            return cached;
        }
        var period = BenefitYear.of(half);
        if (gisBaseCalendarYear.apply(id, period).isEmpty()) {
            candidatesCache.put(key, List.of());
            return List.of();
        }
        var statements = new ArrayList<GisRequest.EstimatedIncome>();
        YearMonth last = half.plusMonths(5);
        for (var end : employmentEnds) {
            if (end.personId().equals(id)) {
                YearMonth month = YearMonth.from(end.lastDay());
                if (applies(period, month, true, last)) {
                    statement(id, period, month, end.incomeId()).ifPresent(statements::add);
                }
            }
        }
        for (var end : businessEnds) {
            if (end.personId().equals(id)) {
                YearMonth month = YearMonth.from(end.lastDay());
                if (applies(period, month, true, last)) {
                    businessStatement(id, period, month, end.businessId()).ifPresent(statements::add);
                }
            }
        }
        int startYear = period.baseYear().getValue();
        int endYear = last.getYear();
        int endMonth = last.getMonthValue();
        var prevIncome = scheduled.apply(id, Year.of(startYear - 1)).orElse(null);
        for (int y = startYear; y <= endYear; y++) {
            var curIncome = scheduled.apply(id, Year.of(y)).orElse(null);
            int maxM = y == endYear ? endMonth : 12;
            if (curIncome != null) {
                for (int m = 1; m <= maxM; m++) {
                    Money was =
                            m == 1 ? (prevIncome == null ? null : prevIncome.pension(12)) : curIncome.pension(m - 1);
                    if (was != null && was.isPositive() && curIncome.pension(m).isLessThan(was)) {
                        YearMonth month = YearMonth.of(y, m);
                        if (applies(period, month, false, last)) {
                            statement(id, period, month, null).ifPresent(statements::add);
                        }
                    }
                }
            }
            prevIncome = curIncome;
        }
        var result = List.copyOf(statements);
        candidatesCache.put(key, result);
        return result;
    }

    /**
     * The events the person could file the province's own statement of estimated income for in the half, from the base
     * year's January to the half's end: each salary's end, and each month their pension income or their CPP survivor's
     * and disability pensions are less than the month before's. None without the base year's income. Which of them the
     * province's Act gives a statement for is the province's ({@link #provincialStatement}).
     */
    List<ProvincialEvent> provincialEvents(PersonId id, YearMonth half) {
        var key = GisYear.PersonMonth.of(id, half);
        var cached = provincialEventsCache.get(key);
        if (cached != null) {
            return cached;
        }
        var period = BenefitYear.of(half);
        if (gisBaseCalendarYear.apply(id, period).isEmpty()) {
            provincialEventsCache.put(key, List.of());
            return List.of();
        }
        var events = new ArrayList<ProvincialEvent>();
        YearMonth last = half.plusMonths(5);
        for (var end : employmentEnds) {
            if (end.personId().equals(id)) {
                YearMonth month = YearMonth.from(end.lastDay());
                if (!month.isAfter(last)) {
                    events.add(ProvincialEvent.builder()
                            .kind(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                            .month(month)
                            .ceased(end.incomeId())
                            .build());
                }
            }
        }
        int startYear = period.baseYear().getValue();
        int endYear = last.getYear();
        int endMonth = last.getMonthValue();
        var prevIncome = scheduled.apply(id, Year.of(startYear - 1)).orElse(null);
        for (int y = startYear; y <= endYear; y++) {
            var curIncome = scheduled.apply(id, Year.of(y)).orElse(null);
            int maxM = y == endYear ? endMonth : 12;
            if (curIncome != null) {
                for (int m = 1; m <= maxM; m++) {
                    if (reducedInMonth(prevIncome, curIncome, m)) {
                        events.add(ProvincialEvent.builder()
                                .kind(GisRequest.EstimatedIncome.Event.PENSION_REDUCED)
                                .month(YearMonth.of(y, m))
                                .build());
                    }
                }
            }
            prevIncome = curIncome;
        }
        var result = List.copyOf(events);
        provincialEventsCache.put(key, result);
        return result;
    }

    /**
     * The statement the province's Act gives for the event in the half's payment period, where it applies in one of
     * the half's months, its figures from {@link #year}.
     *
     * @param current the calendar year being projected
     */
    Optional<GisRequest.ProvincialEstimatedIncome> provincialStatement(
            PersonId id,
            YearMonth half,
            ProvincialEvent event,
            Year current,
            ProvincialGisSupplement province,
            Expected expected) {
        var period = BenefitYear.of(half);
        YearMonth last = half.plusMonths(5);
        return province.statement(
                        period, event.kind(), event.month(), year -> year(id, year, event.ceased(), current, expected))
                .filter(s -> province.estimate(period, s)
                        .filter(e -> !e.shown().from().isAfter(last))
                        .isPresent());
    }

    /** The year's returns as though without pension income (TaxAtYearEnd), for a year that has run. */
    Optional<TaxAtYearEnd.WithoutPension> withoutPension(PersonId id, Year year) {
        return withoutPension.apply(id, year);
    }

    /**
     * The return of a year that has run as though without any employment income but {@code pay} and without pension
     * income ({@link TaxAtYearEnd#withPay}); none where the projection didn't run it.
     */
    Optional<TaxAtYearEnd.AsFiled> withPay(PersonId id, Year year, Pay pay) {
        return withPay.of(id, year, pay);
    }

    /** The year's scheduled income, as recorded. */
    Optional<ScheduledIncome> scheduledIncome(PersonId id, Year year) {
        return scheduled.apply(id, year);
    }

    /**
     * An event a statement of estimated income is filed for: its kind, its month, and for a cessation the salary that
     * ended.
     */
    @Builder(toBuilder = true)
    record ProvincialEvent(
            GisRequest.EstimatedIncome.Event kind,
            YearMonth month,
            @Nullable IncomeId ceased) {
        ProvincialEvent {
            requireNonNull(kind);
            requireNonNull(month);
        }
    }

    /**
     * A calendar year as a statement filed in {@code current} reads it: its return as though without the salary that
     * ceased and without CPP and U.S. social security benefits as {@code expected} gives it; those benefits as
     * scheduled; its OAS pension as
     * scheduled, with the GIS, the Allowances and the province's top-up as booked for a year that has run, or as
     * {@code expected} gives each month of the current one. None for a year after it.
     */
    private Optional<ProvincialGisSupplement.EstimatedYear> year(
            PersonId id, Year year, @Nullable IncomeId ceased, Year current, Expected expected) {
        if (year.isAfter(current)) {
            return Optional.empty();
        }
        return scheduled.apply(id, year).map(income -> {
            var benefits = income.oasBenefits();
            var provincial = income.provincialSupplements();
            if (year.equals(current)) {
                var months = new ArrayList<Money>(12);
                var provincialMonths = new ArrayList<Money>(12);
                for (int m = 1; m <= 12; m++) {
                    months.add(benefits.get(m - 1).plus(expected.supplements(id, year.atMonth(m))));
                    provincialMonths.add(expected.provincialSupplement(id, year.atMonth(m)));
                }
                benefits = months;
                provincial = provincialMonths;
            }
            return ProvincialGisSupplement.EstimatedYear.builder()
                    .asThough(expected.asThough(id, year, ceased))
                    .oasBenefits(benefits)
                    .provincialSupplements(provincial)
                    .cppBenefits(income.cppBenefits())
                    .cppSurvivorAndDisabilityPensions(income.survivorAndDisability())
                    .usSocialSecurityBenefits(income.usSocialSecurity())
                    .build();
        });
    }

    private static boolean reducedInMonth(@Nullable ScheduledIncome prevYear, ScheduledIncome curYear, int month) {
        Money wasPension = month == 1 ? (prevYear == null ? null : prevYear.pension(12)) : curYear.pension(month - 1);
        if (wasPension != null
                && wasPension.isPositive()
                && curYear.pension(month).isLessThan(wasPension)) {
            return true;
        }
        Money wasSurvivor = month == 1
                ? (prevYear == null ? null : prevYear.survivorAndDisability().get(11))
                : curYear.survivorAndDisability().get(month - 2);
        return wasSurvivor != null
                && ProvincialGisSupplement.EstimatedYear.fell(
                        wasSurvivor, curYear.survivorAndDisability().get(month - 1));
    }

    /** What a statement filed in the current year expects of what the plan hasn't booked yet. */
    interface Expected {

        /** The GIS and the Allowances received in a month of the current year. */
        Money supplements(PersonId id, YearMonth month);

        /** The province's top-up received in a month of the current year. */
        Money provincialSupplement(PersonId id, YearMonth month);

        /**
         * The year's return as though without the salary that ceased (none: every salary kept) and without CPP and
         * U.S. social security benefits: its net income so, and the pay of the salaries that go on.
         */
        ProvincialGisSupplement.YearReturn asThough(PersonId id, Year year, @Nullable IncomeId ceased);
    }

    /**
     * Whether a statement may estimate the year: an event in it or the year before (a salary's end, a fall in their
     * pension income or CPP survivor's and disability pensions), the year after the event's or its own.
     */
    boolean mayEstimate(PersonId id, Year year) {
        for (var end : employmentEnds) {
            Year ended = Year.from(end.lastDay());
            if (end.personId().equals(id) && (ended.equals(year) || ended.equals(year.minusYears(1)))) {
                return true;
            }
        }
        for (var end : businessEnds) {
            Year ended = Year.from(end.lastDay());
            if (end.personId().equals(id) && (ended.equals(year) || ended.equals(year.minusYears(1)))) {
                return true;
            }
        }
        int startYear = year.getValue() - 1;
        int endYear = year.getValue();
        var prevIncome = scheduled.apply(id, Year.of(startYear - 1)).orElse(null);
        for (int y = startYear; y <= endYear; y++) {
            var curIncome = scheduled.apply(id, Year.of(y)).orElse(null);
            if (curIncome != null) {
                for (int m = 1; m <= 12; m++) {
                    if (reducedInMonth(prevIncome, curIncome, m)) {
                        return true;
                    }
                }
            }
            prevIncome = curIncome;
        }
        return false;
    }

    /**
     * The event in the period (s. 14(2) to (4)) or the eighteen months before it (s. 14(5), (6)), applying from a month
     * of the half: s. 14(7)'s for one in the period, the month after a cessation or a loss's own.
     */
    private static boolean applies(BenefitYear period, YearMonth event, boolean ceases, YearMonth last) {
        if (BenefitYear.of(event).equals(period)) {
            return !(ceases ? event.plusMonths(1) : event).isAfter(last);
        }
        return Year.from(event).equals(period.baseYear())
                || (Year.from(event).equals(period.startYear()) && event.isBefore(period.firstMonth()));
    }

    /**
     * The statement's three parts (s. 14(2) to (6), each (a) to (c)): the pension income of the year it estimates in
     * the part its subsection counts (after a cessation's month, from a loss's; all of it for a December cessation's
     * next year, s. 14(3), or an event in the base year, s. 14(5)(a), (6)(a)), the year's pay but the salary that
     * ceased (after a loss, all of it) and the employee's EI premiums and CPP contributions on it, which the calculator
     * takes off (s. 2 "income" (a)(ii), (iii)); the base year's income without employment or pension income the
     * calculator works out from the base year's return.
     *
     * @param ceased the salary that ended; none for a pension's loss
     */
    private Optional<GisRequest.EstimatedIncome> statement(
            PersonId id, BenefitYear period, YearMonth event, @Nullable IncomeId ceased) {
        boolean ceases = ceased != null;
        Year estimated;
        int from;
        if (BenefitYear.of(event).equals(period) && ceases && event.getMonth() == Month.DECEMBER) {
            estimated = Year.from(event).plusYears(1);
            from = 1;
        } else if (Year.from(event).equals(period.baseYear())) {
            estimated = period.startYear();
            from = 1;
        } else {
            estimated = Year.from(event);
            from = ceases ? event.getMonthValue() + 1 : event.getMonthValue();
        }
        return scheduled.apply(id, estimated).map(year -> {
            var goesOn = year.payBut(ceased);
            var business = continuingBusiness(id, estimated, null);
            return GisRequest.EstimatedIncome.builder()
                    .event(
                            ceases
                                    ? GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT
                                    : GisRequest.EstimatedIncome.Event.PENSION_REDUCED)
                    .month(event)
                    .pensionIncome(year.pensionFrom(from))
                    .otherEmploymentIncome(goesOn.gross())
                    .otherBusinessIncome(business.income())
                    .otherBusinessCppContributions(business.cpp())
                    .eiPremiums(goesOn.eiPremiums())
                    .cppContributions(goesOn.cppContributions())
                    .enhancedCppContributions(goesOn.enhancedCppContributions())
                    .build();
        });
    }

    /** Statement of estimated income when a business ceases (OAS Act s. 14(2), (3), (5); Regulations s. 13(a)(ii)). */
    private Optional<GisRequest.EstimatedIncome> businessStatement(
            PersonId id, BenefitYear period, YearMonth event, BusinessId ceasedBusiness) {
        Year estimated;
        int from;
        if (BenefitYear.of(event).equals(period) && event.getMonth() == Month.DECEMBER) {
            estimated = Year.from(event).plusYears(1);
            from = 1;
        } else if (Year.from(event).equals(period.baseYear())) {
            estimated = period.startYear();
            from = 1;
        } else {
            estimated = Year.from(event);
            from = event.getMonthValue() + 1;
        }
        return scheduled.apply(id, estimated).map(year -> {
            var goesOn = year.pay();
            var business = continuingBusiness(id, estimated, ceasedBusiness);
            return GisRequest.EstimatedIncome.builder()
                    .event(GisRequest.EstimatedIncome.Event.CEASED_BUSINESS)
                    .month(event)
                    .pensionIncome(year.pensionFrom(from))
                    .otherEmploymentIncome(goesOn.gross())
                    .otherBusinessIncome(business.income())
                    .otherBusinessCppContributions(business.cpp())
                    .eiPremiums(goesOn.eiPremiums())
                    .cppContributions(goesOn.cppContributions())
                    .enhancedCppContributions(goesOn.enhancedCppContributions())
                    .build();
        });
    }

    private ContinuingBusiness continuingBusiness(PersonId id, Year year, @Nullable BusinessId ceased) {
        var byBiz = businessNetIncome.getOrDefault(year, Map.of()).getOrDefault(id, Map.of());
        if (byBiz.isEmpty()) {
            return ContinuingBusiness.NONE;
        }
        Money total = Money.ZERO;
        Money continuing = Money.ZERO;
        for (var entry : byBiz.entrySet()) {
            total = total.plus(entry.getValue());
            if (ceased == null || !ceased.equals(entry.getKey())) {
                continuing = continuing.plus(entry.getValue());
            }
        }
        Money totalCpp = selfEmployedCppPayable.apply(year, id);
        Money continuingCpp;
        if (ceased == null) {
            continuingCpp = totalCpp;
        } else if (!continuing.isPositive() || !totalCpp.isPositive()) {
            continuingCpp = Money.ZERO;
        } else if (!total.isPositive() || continuing.compareTo(total) >= 0) {
            continuingCpp = totalCpp;
        } else {
            continuingCpp = totalCpp.proRata(continuing, total).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        return ContinuingBusiness.builder()
                .income(continuing)
                .cpp(continuingCpp)
                .build();
    }

    @Builder(toBuilder = true)
    private record ContinuingBusiness(Money income, Money cpp) {
        static final ContinuingBusiness NONE =
                ContinuingBusiness.builder().income(Money.ZERO).cpp(Money.ZERO).build();
    }

    /**
     * A year's pay, all of it and by salary, and by month, January first, its pension income (of it, the CPP
     * survivor's and disability pensions, and the U.S. social security benefits) and its OAS benefits: the pension as scheduled, and once the year's
     * supplements are booked (DefaultAccountProjector), the GIS and the Allowances too, and the province's top-up.
     */
    @Builder(toBuilder = true)
    record ScheduledIncome(
            Pay pay,
            Map<IncomeId, Pay> pays,
            List<Money> pension,
            List<Money> survivorAndDisability,
            List<Money> usSocialSecurity,
            List<Money> oasBenefits,
            List<Money> provincialSupplements) {
        ScheduledIncome {
            requireNonNull(pay);
            pays = Map.copyOf(pays);
            pension = List.copyOf(pension);
            survivorAndDisability = List.copyOf(survivorAndDisability);
            usSocialSecurity = List.copyOf(usSocialSecurity);
            oasBenefits = List.copyOf(oasBenefits);
            provincialSupplements = List.copyOf(provincialSupplements);
        }

        /**
         * With the person's GIS and Allowances among the year's benefits added to their OAS benefits, and the
         * province's top-up.
         */
        ScheduledIncome withSupplements(PersonId id, List<? extends HouseholdFlow> benefits) {
            var months = oasBenefits.toArray(Money[]::new);
            var provincial = provincialSupplements.toArray(Money[]::new);
            for (var flow : benefits) {
                if (flow instanceof HouseholdFlow.Benefit benefit
                        && benefit.personId().equals(id)) {
                    if (benefit.character() == TaxCharacter.NET_FEDERAL_SUPPLEMENTS) {
                        add(months, benefit);
                    } else if (benefit.program() == HouseholdFlow.Benefit.Program.PROVINCIAL_GIS_SUPPLEMENT) {
                        add(provincial, benefit);
                    }
                }
            }
            return toBuilder()
                    .oasBenefits(List.of(months))
                    .provincialSupplements(List.of(provincial))
                    .build();
        }

        Money pension(int month) {
            return pension.get(month - 1);
        }

        /** Each month's CPP benefits but the death benefit: its pension income but the U.S. social security benefits. */
        List<Money> cppBenefits() {
            var months = new ArrayList<Money>(12);
            for (int m = 0; m < 12; m++) {
                months.add(pension.get(m).minus(usSocialSecurity.get(m)));
            }
            return months;
        }

        /** The year's pay but the salary's; all of it without one. */
        Pay payBut(@Nullable IncomeId salary) {
            return salary == null ? pay : pay.minus(findPay(salary).orElse(Pay.NONE));
        }

        Optional<Pay> findPay(IncomeId salary) {
            return Optional.ofNullable(pays.get(salary));
        }

        Money pensionFrom(int month) {
            return Money.sum(pension.subList(month - 1, 12));
        }
    }

    /** A salary's pay over a year: its gross, and the employee's EI premiums and CPP contributions on it. */
    @Builder(toBuilder = true)
    record Pay(Money gross, Money eiPremiums, Money cppContributions, Money enhancedCppContributions) {
        static final Pay NONE = Pay.builder()
                .gross(Money.ZERO)
                .eiPremiums(Money.ZERO)
                .cppContributions(Money.ZERO)
                .enhancedCppContributions(Money.ZERO)
                .build();

        Pay {
            requireNonNull(gross);
            requireNonNull(eiPremiums);
            requireNonNull(cppContributions);
            requireNonNull(enhancedCppContributions);
        }

        Pay plus(Pay other) {
            return Pay.builder()
                    .gross(gross.plus(other.gross))
                    .eiPremiums(eiPremiums.plus(other.eiPremiums))
                    .cppContributions(cppContributions.plus(other.cppContributions))
                    .enhancedCppContributions(enhancedCppContributions.plus(other.enhancedCppContributions))
                    .build();
        }

        Pay minus(Pay other) {
            return Pay.builder()
                    .gross(gross.minus(other.gross))
                    .eiPremiums(eiPremiums.minus(other.eiPremiums))
                    .cppContributions(cppContributions.minus(other.cppContributions))
                    .enhancedCppContributions(enhancedCppContributions.minus(other.enhancedCppContributions))
                    .build();
        }
    }
}
